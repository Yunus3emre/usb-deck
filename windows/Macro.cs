using System;
using System.Collections.Generic;
using System.Runtime.InteropServices;
using System.Threading;

namespace UsbDeck {
 /// <summary>
 /// The user's own key shortcuts and macros (Kisayollar.json, edited with "Uygulamalar.exe /kisayollar").
 /// One macro is at most MaxSteps steps, each of them one of:
 ///   a key combination  "Ctrl+Shift+Esc", "Win+D", "F5", "MediaPlay"
 ///   text to type       "Metin:Merhaba"   (typed as Unicode, so it does not depend on the keyboard layout)
 ///   a pause            "Bekle:500"       (milliseconds)
 /// Macros run on a background thread, one at a time, so a long one never holds up the tablet's connection.
 /// This file is shared by the bridge and the editor; keep it ASCII (\u escapes) for Windows PowerShell 5.1.
 /// </summary>
 public static class Macro {
  public const int MaxSteps=20,MaxText=500,MaxWait=5000,MaxTotalWait=15000;
  public const string TextPrefix="Metin:",WaitPrefix="Bekle:";
  static readonly Dictionary<string,byte> keys=new Dictionary<string,byte>(StringComparer.OrdinalIgnoreCase);
  static readonly Dictionary<byte,string> names=new Dictionary<byte,string>();
  public static readonly string[] Modifiers={"Ctrl","Shift","Alt","Win"};
  static readonly byte[] modifierKeys={0x11,0x10,0x12,0x5B};
  static int running;

  static Macro(){
   for(char c='A';c<='Z';c++)Add(c.ToString(),(byte)c);
   for(char c='0';c<='9';c++)Add(c.ToString(),(byte)c);
   for(int i=1;i<=24;i++)Add("F"+i,(byte)(0x6F+i));
   Add("Enter",0x0D);Add("Esc",0x1B);Add("Tab",0x09);Add("Space",0x20);Add("Backspace",0x08);Add("Delete",0x2E);Add("Insert",0x2D);
   Add("Home",0x24);Add("End",0x23);Add("PageUp",0x21);Add("PageDown",0x22);Add("Up",0x26);Add("Down",0x28);Add("Left",0x25);Add("Right",0x27);
   Add("PrintScreen",0x2C);Add("Pause",0x13);Add("CapsLock",0x14);Add("NumLock",0x90);Add("ScrollLock",0x91);Add("Menu",0x5D);
   for(int i=0;i<=9;i++)Add("Num"+i,(byte)(0x60+i));
   Add("NumMultiply",0x6A);Add("NumAdd",0x6B);Add("NumSubtract",0x6D);Add("NumDecimal",0x6E);Add("NumDivide",0x6F);
   Add("MediaPlay",0xB3);Add("MediaNext",0xB0);Add("MediaPrev",0xB1);Add("MediaStop",0xB2);Add("VolumeUp",0xAF);Add("VolumeDown",0xAE);Add("VolumeMute",0xAD);
   Add("BrowserBack",0xA6);Add("BrowserForward",0xA7);Add("BrowserRefresh",0xA8);Add("BrowserHome",0xAC);
   // Punctuation keys move around between layouts, so they keep their Windows names.
   Add("Oem1",0xBA);Add("OemPlus",0xBB);Add("OemComma",0xBC);Add("OemMinus",0xBD);Add("OemPeriod",0xBE);Add("Oem2",0xBF);Add("Oem3",0xC0);
   Add("Oem4",0xDB);Add("Oem5",0xDC);Add("Oem6",0xDD);Add("Oem7",0xDE);Add("Oem8",0xDF);Add("Oem102",0xE2);
  }
  static void Add(string name,byte key){keys[name]=key;if(!names.ContainsKey(key))names[key]=name;}

  /// <summary>The name of a virtual key for a combination, or null for keys a macro cannot press (modifiers among them).</summary>
  public static string KeyName(int key){
   if(key==0x10||key==0x11||key==0x12||key==0x5B||key==0x5C||(key>=0xA0&&key<=0xA5))return null;
   string name;return key>0&&key<256&&names.TryGetValue((byte)key,out name)?name:null;
  }

  sealed class Step {public byte[] Keys;public string Text;public int Wait;}

  /// <summary>Why steps cannot run (Turkish, for the editor), or null when they can.</summary>
  public static string Problem(string[] steps){
   if(steps==null||steps.Length==0)return "En az bir adım gerekli.";
   if(steps.Length>MaxSteps)return "En fazla "+MaxSteps+" adım olabilir.";
   int total=0;
   foreach(string s in steps){
    Step step;string problem=Parse(s,out step);if(problem!=null)return problem;total+=step.Wait;
   }
   return total>MaxTotalWait?"Beklemelerin toplamı en fazla "+MaxTotalWait/1000+" saniye olabilir.":null;
  }

  static string Parse(string text,out Step step){
   step=new Step();
   if(text==null)return "Boş adım.";
   if(text.StartsWith(TextPrefix,StringComparison.Ordinal)){
    step.Text=text.Substring(TextPrefix.Length);
    if(step.Text.Length==0)return "Metin adımı boş.";
    return step.Text.Length>MaxText?"Bir metin en fazla "+MaxText+" karakter olabilir.":null;
   }
   if(text.StartsWith(WaitPrefix,StringComparison.Ordinal)){
    int ms;if(!Int32.TryParse(text.Substring(WaitPrefix.Length),out ms)||ms<1||ms>MaxWait)return "Bekleme 1 ile "+MaxWait+" ms arasında olmalı.";
    step.Wait=ms;return null;
   }
   // A combination: any modifiers, then at most one other key ("Win" alone opens Start).
   var pressed=new List<byte>();bool main=false;
   foreach(string raw in text.Split('+')){
    string token=raw.Trim();int m=Array.FindIndex(Modifiers,x=>String.Equals(x,token,StringComparison.OrdinalIgnoreCase));
    if(m>=0){if(pressed.Contains(modifierKeys[m]))return "Aynı tuş iki kez: "+text;pressed.Add(modifierKeys[m]);continue;}
    byte key;if(main||!keys.TryGetValue(token,out key))return "Tanınmayan tuş: "+text;
    pressed.Add(key);main=true;
   }
   step.Keys=pressed.ToArray();return null;
  }

  /// <summary>One line for the tablet: the combination itself, or what the macro does.</summary>
  public static string Describe(string[] steps){
   if(steps.Length==1&&steps[0].StartsWith(TextPrefix,StringComparison.Ordinal))return "Metin yazar";
   if(steps.Length==1)return String.Join(" + ",Array.ConvertAll(steps[0].Split('+'),x=>x.Trim()));
   return "Makro · "+steps.Length+" adım";
  }

  /// <summary>Starts the steps on a background thread; throws InvalidOperationException while another macro runs.</summary>
  public static void Run(string[] steps){
   string problem=Problem(steps);if(problem!=null)throw new ArgumentException(problem);
   var parsed=new List<Step>();foreach(string s in steps){Step step;Parse(s,out step);parsed.Add(step);}
   if(Interlocked.CompareExchange(ref running,1,0)!=0)throw new InvalidOperationException("A macro is already running");
   var thread=new Thread(delegate(){
    try{for(int i=0;i<parsed.Count;i++){if(i>0)Thread.Sleep(40);Play(parsed[i]);}}
    catch(Exception){}
    finally{Interlocked.Exchange(ref running,0);}
   });
   thread.IsBackground=true;thread.Name="usb-deck-macro";thread.Start();
  }

  static void Play(Step step){
   if(step.Wait>0){Thread.Sleep(step.Wait);return;}
   var inputs=new List<Input>();
   if(step.Text!=null){
    string text=step.Text.Replace("\r\n","\n").Replace('\r','\n');
    foreach(char c in text){
     if(c=='\n'){inputs.Add(Key(0x0D,false));inputs.Add(Key(0x0D,true));}
     else{inputs.Add(Unicode(c,false));inputs.Add(Unicode(c,true));}
    }
   }else{
    foreach(byte k in step.Keys)inputs.Add(Key(k,false));
    for(int i=step.Keys.Length-1;i>=0;i--)inputs.Add(Key(step.Keys[i],true));
   }
   Input[] all=inputs.ToArray();
   if(SendInput((uint)all.Length,all,Marshal.SizeOf(typeof(Input)))!=all.Length)throw new InvalidOperationException("SendInput was blocked");
  }

  // Keys that sit in the extended part of the keyboard: without the flag, arrows type digits while NumLock is on.
  static bool Extended(byte k){return (k>=0x21&&k<=0x28)||k==0x2C||k==0x2D||k==0x2E||k==0x5B||k==0x5C||k==0x5D||k==0x6F||k==0x90||(k>=0xA6&&k<=0xB7);}
  static Input Key(byte vk,bool up){
   var i=new Input{Type=1};i.Data.Keyboard.Vk=vk;i.Data.Keyboard.Scan=(ushort)MapVirtualKey(vk,0);
   i.Data.Keyboard.Flags=(up?2u:0u)|(Extended(vk)?1u:0u);return i;
  }
  static Input Unicode(char c,bool up){var i=new Input{Type=1};i.Data.Keyboard.Scan=c;i.Data.Keyboard.Flags=4u|(up?2u:0u);return i;}

  [StructLayout(LayoutKind.Sequential)] struct Input {public uint Type;public InputData Data;}
  // The union is as large as its mouse member, so the struct has the size SendInput expects on 32 and 64 bit.
  [StructLayout(LayoutKind.Explicit)] struct InputData {[FieldOffset(0)] public MouseInput Mouse;[FieldOffset(0)] public KeyboardInput Keyboard;}
  [StructLayout(LayoutKind.Sequential)] struct MouseInput {public int X,Y;public uint Data,Flags,Time;public IntPtr Extra;}
  [StructLayout(LayoutKind.Sequential)] struct KeyboardInput {public ushort Vk,Scan;public uint Flags,Time;public IntPtr Extra;}
  [DllImport("user32.dll",SetLastError=true)] static extern uint SendInput(uint count,Input[] inputs,int size);
  [DllImport("user32.dll")] static extern uint MapVirtualKey(uint code,uint type);
 }
}
