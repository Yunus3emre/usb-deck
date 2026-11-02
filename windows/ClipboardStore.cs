using System;
using System.Collections.Generic;
using System.Runtime.InteropServices;

namespace UsbDeck {
 public sealed class ClipPreview {public string Id;public string Preview;public int Length;}
 public static class ClipboardStore {
  sealed class Entry {public string Id,Text;}
  static readonly object sync=new object();
  static readonly List<Entry> entries=new List<Entry>();
  public static volatile bool Running=true;
  public static volatile string HistoryStatus="loading";
  public static volatile int Revision=0;
  [DllImport("user32.dll")] public static extern uint GetClipboardSequenceNumber();
  public static void Add(string text){
   if(String.IsNullOrWhiteSpace(text)||text.Length>262144)return;
   lock(sync){Entry found=entries.Find(delegate(Entry e){return e.Text==text;});if(found!=null){if(entries.IndexOf(found)==0)return;entries.Remove(found);}else found=new Entry{Id=Guid.NewGuid().ToString("N"),Text=text};entries.Insert(0,found);
    int total=0;for(int i=0;i<entries.Count;i++){total+=entries[i].Text.Length;if(i>=50||total>1048576){entries.RemoveRange(i,entries.Count-i);break;}}
    Revision++;
   }
  }
  public static ClipPreview[] Snapshot(){lock(sync){var list=new List<ClipPreview>();foreach(Entry e in entries){string preview=e.Text.Length>360?e.Text.Substring(0,360)+"…":e.Text;list.Add(new ClipPreview{Id=e.Id,Preview=preview,Length=e.Text.Length});}return list.ToArray();}}
  public static string Read(string id){lock(sync){Entry found=entries.Find(delegate(Entry e){return e.Id==id;});if(found==null)throw new InvalidOperationException("Clipboard item no longer available");return found.Text;}}
  public static void Remove(string id){lock(sync){if(entries.RemoveAll(delegate(Entry e){return e.Id==id;})>0)Revision++;}}
 }
}
