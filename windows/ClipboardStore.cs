using System;
using System.Collections.Generic;
using System.IO;
using System.Runtime.InteropServices;
using System.Security.Cryptography;
using System.Text;
using System.Text.RegularExpressions;

namespace UsbDeck {
 // Hidden previews carry no text: a hidden item's text never leaves the computer, it is only pasted there.
 // Kind says why an item was hidden on its own: password, secret, key or card; empty when it looks harmless.
 public sealed class ClipPreview {public string Id;public string Preview;public int Length;public bool Pinned;public bool Hidden;public string Kind;}
 public static class ClipboardStore {
  sealed class Entry {public string Id,Text,Kind;public bool Pinned;public int Mask;} // Mask: 0 automatic, 1 hidden, 2 shown
  static readonly object sync=new object();
  static readonly List<Entry> entries=new List<Entry>();
  static string pinFile;
  static readonly byte[] entropy=Encoding.UTF8.GetBytes("UsbDeck.ClipboardPins.v1");
  public static volatile bool Running=true;
  public static volatile string HistoryStatus="loading";
  public static volatile int Revision=0;
  [DllImport("user32.dll")] public static extern uint GetClipboardSequenceNumber();

  /** Why text looks private (a password, a command with a password, a token, a key or a card number), or null. */
  public static string Detect(string text){
   string s=text.Trim();
   if(s.Contains("-----BEGIN")&&s.Contains("PRIVATE KEY"))return "key";
   if(Regex.IsMatch(s,@"(?i)(pass(word|wd)?|pwd|parola|(s|\u015f)ifre|secret|token|api[_-]?key|access[_-]?key|authorization)\s*[:=]\s*\S")||Regex.IsMatch(s,@"(?i)--[a-z-]*pass[a-z-]*[ =]\S")||Regex.IsMatch(s,@"(?i)\bpass:\S"))return "secret";
   if(Regex.IsMatch(s,@"\b(ghp_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,}|sk-[A-Za-z0-9_-]{20,}|AKIA[0-9A-Z]{16}|xox[abpr]-[A-Za-z0-9-]{10,}|eyJ[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,})"))return "secret";
   if(Regex.IsMatch(s,@"^[0-9][0-9 -]{11,22}[0-9]$")){string digits=Regex.Replace(s,"[^0-9]","");if(digits.Length>=13&&digits.Length<=19&&Luhn(digits))return "card";}
   // One word of 8 to 64 characters that mixes letters, digits and symbols, and is not a link, a path or a file name.
   if(s.Length>=8&&s.Length<=64&&!Regex.IsMatch(s,@"\s")&&!s.Contains("://")&&!s.Contains("\\")&&!s.StartsWith("/")&&!Regex.IsMatch(s,@"\.[A-Za-z]{2,4}$")){
    int classes=(Regex.IsMatch(s,"[a-z]")?1:0)+(Regex.IsMatch(s,"[A-Z]")?1:0)+(Regex.IsMatch(s,"[0-9]")?1:0)+(Regex.IsMatch(s,"[^A-Za-z0-9]")?1:0);
    if(classes>=3&&Regex.IsMatch(s,"[0-9]"))return "password";
   }
   return null;
  }
  static bool Luhn(string digits){int sum=0;bool twice=false;for(int i=digits.Length-1;i>=0;i--){int d=digits[i]-'0';if(twice){d*=2;if(d>9)d-=9;}sum+=d;twice=!twice;}return sum%10==0;}
  static bool IsHidden(Entry e){return e.Mask==1||(e.Mask==0&&e.Kind!=null);}

  public static void Add(string text){
   if(String.IsNullOrWhiteSpace(text)||text.Length>262144)return;
   lock(sync){Entry found=entries.Find(delegate(Entry e){return e.Text==text;});if(found!=null){if(entries.IndexOf(found)==0)return;entries.Remove(found);}else found=new Entry{Id=Guid.NewGuid().ToString("N"),Text=text,Kind=Detect(text)};entries.Insert(0,found);
    // Pinned items are kept (at most 20); the others are limited to 50 items and 1 MB.
    int total=0,count=0;for(int i=0;i<entries.Count;i++){if(entries[i].Pinned)continue;int size=entries[i].Text.Length;if(count>=50||total+size>1048576){entries.RemoveAt(i);i--;continue;}total+=size;count++;}
    Revision++;
   }
  }
  /** Pinned items first, then the rest, newest first. */
  public static ClipPreview[] Snapshot(){lock(sync){var pinned=new List<ClipPreview>();var rest=new List<ClipPreview>();foreach(Entry e in entries){bool hidden=IsHidden(e);string preview=hidden?"":e.Text.Length>360?e.Text.Substring(0,360)+"\u2026":e.Text;var p=new ClipPreview{Id=e.Id,Preview=preview,Length=e.Text.Length,Pinned=e.Pinned,Hidden=hidden,Kind=e.Kind??(e.Mask==1?"manual":"")};(e.Pinned?pinned:rest).Add(p);}pinned.AddRange(rest);return pinned.ToArray();}}
  static Entry Find(string id){Entry found=entries.Find(delegate(Entry e){return e.Id==id;});if(found==null)throw new InvalidOperationException("Clipboard item no longer available");return found;}
  public static string Read(string id){lock(sync){return Find(id).Text;}}
  public static void Remove(string id){lock(sync){Entry e=entries.Find(delegate(Entry x){return x.Id==id;});if(e==null)return;entries.Remove(e);Revision++;if(e.Pinned)Save();}}
  public static void TogglePin(string id){lock(sync){Entry e=Find(id);if(!e.Pinned&&entries.FindAll(delegate(Entry x){return x.Pinned;}).Count>=20)throw new InvalidOperationException("Too many pinned items");e.Pinned=!e.Pinned;Revision++;Save();}}
  public static void ToggleHidden(string id){lock(sync){Entry e=Find(id);e.Mask=IsHidden(e)?2:1;Revision++;if(e.Pinned)Save();}}

  // Pinned items survive a restart: they are stored encrypted for this Windows user (DPAPI). Nothing else is written.
  public static void Load(string path){
   lock(sync){
    pinFile=path;if(!File.Exists(path))return;
    try{
     string data=Encoding.UTF8.GetString(ProtectedData.Unprotect(File.ReadAllBytes(path),entropy,DataProtectionScope.CurrentUser));
     foreach(string line in data.Split('\n')){string[] f=line.Split('\t');if(f.Length!=2)continue;string text=Encoding.UTF8.GetString(Convert.FromBase64String(f[1]));if(text.Length==0||entries.Exists(delegate(Entry x){return x.Text==text;}))continue;entries.Add(new Entry{Id=Guid.NewGuid().ToString("N"),Text=text,Kind=Detect(text),Pinned=true,Mask=Int32.Parse(f[0])});}
     Revision++;
    }catch(Exception){} // unreadable (another user, corrupt): start without pins; the next change overwrites it
   }
  }
  static void Save(){
   if(pinFile==null)return;
   var lines=new List<string>();foreach(Entry e in entries)if(e.Pinned)lines.Add(e.Mask+"\t"+Convert.ToBase64String(Encoding.UTF8.GetBytes(e.Text)));
   if(lines.Count==0){if(File.Exists(pinFile))File.Delete(pinFile);return;}
   Directory.CreateDirectory(Path.GetDirectoryName(pinFile));
   string temp=pinFile+".tmp";File.WriteAllBytes(temp,ProtectedData.Protect(Encoding.UTF8.GetBytes(String.Join("\n",lines.ToArray())),entropy,DataProtectionScope.CurrentUser));
   if(File.Exists(pinFile))File.Delete(pinFile);File.Move(temp,pinFile);
  }
 }
}
