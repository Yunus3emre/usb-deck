using System;
using System.Diagnostics;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.IO;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Threading;
using System.Windows.Forms;

// The bridge's notification-area icon. It runs on its own STA thread with a message loop, because Bridge.ps1's
// main loop blocks on the socket. Turkish text is written as \u escapes so the file compiles the same whatever
// code page Add-Type assumes.
namespace UsbDeck {
 public static class Tray {
  const string ExitEventName=@"Local\UsbDeckBridgeExit";
  static volatile bool connected, exitRequested, stopRequested;
  static volatile string detail="Bağlantı bekleniyor";
  static EventWaitHandle exitSignal;
  static Thread thread;
  static PairForm pairing; // open at most once
  static string folder="", version="";

  /// <summary>True once the user chose Exit in the menu or Durdur.ps1 signalled the exit event.</summary>
  public static bool ExitRequested{get{return exitRequested||(exitSignal!=null&&exitSignal.WaitOne(0));}}

  public static void SetStatus(bool isConnected,string text){connected=isConnected;detail=text??"";}

  public static void Start(string scriptFolder,string appVersion){
   if(thread!=null)return;
   folder=scriptFolder;version=appVersion;
   exitSignal=new EventWaitHandle(false,EventResetMode.ManualReset,ExitEventName);
   exitSignal.Reset();
   thread=new Thread(Run){IsBackground=true,Name="usb-deck-tray"};
   thread.SetApartmentState(ApartmentState.STA);
   thread.Start();
  }

  /// <summary>Removes the icon (otherwise it lingers until the mouse passes over it) and ends the tray thread.</summary>
  public static void Stop(){
   stopRequested=true;
   if(thread!=null)thread.Join(3000);
   if(exitSignal!=null){exitSignal.Dispose();exitSignal=null;}
  }

  static string StartupLink{get{return Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.Startup),"USB Deck.lnk");}}
  public static bool StartupEnabled{get{return File.Exists(StartupLink);}}

  /// <summary>A Startup-folder shortcut to Baslat.vbs, so the bridge starts when this user signs in to Windows.</summary>
  public static void EnableStartup(){
   Type type=Type.GetTypeFromProgID("WScript.Shell");object shell=Activator.CreateInstance(type),link=null;
   try{
    link=type.InvokeMember("CreateShortcut",BindingFlags.InvokeMethod,null,shell,new object[]{StartupLink});
    Type lt=link.GetType();
    lt.InvokeMember("TargetPath",BindingFlags.SetProperty,null,link,new object[]{Path.Combine(Environment.SystemDirectory,"wscript.exe")});
    lt.InvokeMember("Arguments",BindingFlags.SetProperty,null,link,new object[]{"\""+Path.Combine(folder,"Baslat.vbs")+"\""});
    lt.InvokeMember("WorkingDirectory",BindingFlags.SetProperty,null,link,new object[]{folder});
    lt.InvokeMember("Description",BindingFlags.SetProperty,null,link,new object[]{"USB Deck"});
    lt.InvokeMember("Save",BindingFlags.InvokeMethod,null,link,null);
   }finally{if(link!=null)Marshal.ReleaseComObject(link);Marshal.ReleaseComObject(shell);}
  }
  public static void DisableStartup(){if(File.Exists(StartupLink))File.Delete(StartupLink);}

  static void Open(string file,string arguments){try{Process.Start(new ProcessStartInfo(file,arguments??""){UseShellExecute=true,WorkingDirectory=folder});}catch(Exception){}}

  /// <summary>The paired devices, each with a way to remove it.</summary>
  static void ListDevices(ToolStripMenuItem parent){
   parent.DropDownItems.Clear();
   foreach(WifiDevice device in WifiDevices.All()){
    string key=device.Key,name=device.Name;
    var item=new ToolStripMenuItem(name+(WifiDevices.IsBusy(key)?" · bağlı":""));
    var remove=new ToolStripMenuItem("Kaldır");
    remove.Click+=delegate{if(MessageBox.Show(name+" artık Wi-Fi ile bağlanamasın mı?","USB Deck",MessageBoxButtons.YesNo,MessageBoxIcon.Question)==DialogResult.Yes)WifiDevices.Forget(key);};
    item.DropDownItems.Add(remove);parent.DropDownItems.Add(item);
   }
   parent.Enabled=parent.DropDownItems.Count>0;
  }

  static void Run(){
   Icon waiting=MakeIcon(false),linked=MakeIcon(true);
   var icon=new NotifyIcon{Icon=waiting,Text="USB Deck",Visible=true};
   var menu=new ContextMenuStrip();
   var title=new ToolStripMenuItem("USB Deck "+version){Enabled=false};
   var status=new ToolStripMenuItem(detail){Enabled=false};
   var edit=new ToolStripMenuItem("Uygulamaları düzenle");
   edit.Click+=delegate{Open(Path.Combine(folder,"Uygulamalar.exe"),null);};
   var keys=new ToolStripMenuItem("Kısayol tuşlarını düzenle");
   keys.Click+=delegate{Open(Path.Combine(folder,"Uygulamalar.exe"),"/kisayollar");};
   var add=new ToolStripMenuItem("Telefon veya tablet ekle (Wi-Fi)…");
   add.Click+=delegate{if(pairing!=null){pairing.Activate();return;}using(pairing=new PairForm())pairing.ShowDialog();pairing=null;};
   var wifi=new ToolStripMenuItem("Wi-Fi cihazları");
   var log=new ToolStripMenuItem("Günlüğü aç");
   log.Click+=delegate{string path=Path.Combine(folder,"bridge.log");if(File.Exists(path))Open("notepad.exe","\""+path+"\"");};
   var startup=new ToolStripMenuItem("Windows açılınca başlat");
   startup.Click+=delegate{
    try{if(StartupEnabled)DisableStartup();else EnableStartup();}
    catch(Exception){icon.ShowBalloonTip(5000,"USB Deck","Otomatik başlatma ayarı değiştirilemedi.",ToolTipIcon.Warning);}
    startup.Checked=StartupEnabled;
   };
   var quit=new ToolStripMenuItem("Çıkış");
   quit.Click+=delegate{exitRequested=true;status.Text="Kapanıyor…";};
   menu.Items.AddRange(new ToolStripItem[]{title,status,new ToolStripSeparator(),add,wifi,new ToolStripSeparator(),edit,keys,log,startup,new ToolStripSeparator(),quit});
   menu.Opening+=delegate{startup.Checked=StartupEnabled;ListDevices(wifi);};
   icon.ContextMenuStrip=menu;
   icon.DoubleClick+=delegate{Open(Path.Combine(folder,"Uygulamalar.exe"),null);};
   bool shownConnected=false;string shownDetail=null;
   var timer=new System.Windows.Forms.Timer{Interval=500};
   timer.Tick+=delegate{
    if(stopRequested){timer.Stop();icon.Visible=false;icon.Dispose();menu.Dispose();Application.ExitThread();return;}
    bool now=connected;string text=detail;
    if(now!=shownConnected){icon.Icon=now?linked:waiting;shownConnected=now;}
    if(text!=shownDetail){
     string tip="USB Deck "+version+" · "+text;
     icon.Text=tip.Length>63?tip.Substring(0,63):tip; // NotifyIcon.Text is limited to 63 characters
     if(!exitRequested)status.Text=text;
     shownDetail=text;
    }
   };
   timer.Start();
   Application.Run();
   timer.Dispose();waiting.Dispose();linked.Dispose();
  }

  [DllImport("user32.dll")] static extern bool DestroyIcon(IntPtr handle);

  /// <summary>A small tablet outline in the app's colours, with a green (connected) or grey (waiting) dot.</summary>
  static Icon MakeIcon(bool on){
   using(var bitmap=new Bitmap(32,32))using(var g=Graphics.FromImage(bitmap)){
    g.SmoothingMode=SmoothingMode.AntiAlias;g.Clear(Color.Transparent);
    using(var body=Rounded(new RectangleF(2,6,28,20),4))
    using(var fill=new SolidBrush(Color.FromArgb(0x1c,0x27,0x35)))
    using(var pen=new Pen(Color.FromArgb(0x9a,0xcc,0xff),2.5f)){g.FillPath(fill,body);g.DrawPath(pen,body);}
    using(var dot=new SolidBrush(on?Color.FromArgb(0x82,0xcf,0xb0):Color.FromArgb(0x9a,0xaa,0xbb)))
    using(var ring=new Pen(Color.FromArgb(0x10,0x16,0x1f),2f)){g.FillEllipse(dot,17,15,13,13);g.DrawEllipse(ring,17,15,13,13);}
    IntPtr handle=bitmap.GetHicon();
    try{using(var temp=Icon.FromHandle(handle))return (Icon)temp.Clone();}finally{DestroyIcon(handle);}
   }
  }
  static GraphicsPath Rounded(RectangleF r,float radius){
   var p=new GraphicsPath();float d=radius*2;
   p.AddArc(r.Left,r.Top,d,d,180,90);p.AddArc(r.Right-d,r.Top,d,d,270,90);p.AddArc(r.Right-d,r.Bottom-d,d,d,0,90);p.AddArc(r.Left,r.Bottom-d,d,d,90,90);p.CloseFigure();
   return p;
  }
 }
}
