using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Runtime.InteropServices;
using System.Security.Cryptography;
using System.Text;

namespace UsbDeck {
 [ComImport, Guid("0BD7A1BE-7A1A-44DB-8397-CC5392387B5E"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
 interface IDeviceCollection { void GetCount(out uint count); void Item(uint index,out IDevice device); }
 [StructLayout(LayoutKind.Sequential)] struct PropertyKey { public Guid format; public uint id; }
 [StructLayout(LayoutKind.Explicit,Size=24)] struct PropertyValue { [FieldOffset(0)] public ushort type; [FieldOffset(8)] public IntPtr text; }
 [ComImport, Guid("886D8EEB-8CF2-4446-8D02-CDBA1DBDCF99"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
 interface IPropertyStore {void GetCount(out uint count); void GetAt(uint index,out PropertyKey key); void GetValue(ref PropertyKey key,out PropertyValue value);}
 [ComImport, Guid("77AA99A0-1BD6-484F-8BC7-2C654C9A9B6F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
 interface ISessionManager {void GetAudioSessionControl(ref Guid id,uint flags,out IntPtr session);void GetSimpleAudioVolume(ref Guid id,uint flags,out IntPtr volume);void GetSessionEnumerator(out ISessionEnumerator enumerator);}
 [ComImport, Guid("E2F5BB11-0570-40CA-ACDD-3AA01277DEE8"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
 interface ISessionEnumerator {void GetCount(out int count);void GetSession(int index,[MarshalAs(UnmanagedType.IUnknown)] out object session);}
 [ComImport, Guid("BFB7FF88-7239-4FC9-8FA2-07C950BE9C6D"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
 interface ISessionControl {
  void GetState(out int state);void GetDisplayName([MarshalAs(UnmanagedType.LPWStr)]out string name);void SetDisplayName([MarshalAs(UnmanagedType.LPWStr)]string name,ref Guid context);
  void GetIconPath([MarshalAs(UnmanagedType.LPWStr)]out string path);void SetIconPath([MarshalAs(UnmanagedType.LPWStr)]string path,ref Guid context);
  void GetGroupingParam(out Guid group);void SetGroupingParam(ref Guid group,ref Guid context);void RegisterAudioSessionNotification(IntPtr callback);void UnregisterAudioSessionNotification(IntPtr callback);
  void GetSessionIdentifier([MarshalAs(UnmanagedType.LPWStr)]out string id);void GetSessionInstanceIdentifier([MarshalAs(UnmanagedType.LPWStr)]out string id);void GetProcessId(out uint pid);
 }
 [ComImport, Guid("87CE5498-68D6-44E5-9215-6DA47EF883D8"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
 interface ISessionVolume {void SetMasterVolume(float level,ref Guid context);void GetMasterVolume(out float level);void SetMute([MarshalAs(UnmanagedType.Bool)]bool mute,ref Guid context);void GetMute([MarshalAs(UnmanagedType.Bool)]out bool mute);}
 // The Windows policy interface has ten entries before SetDefaultEndpoint.
 [ComImport, Guid("F8679F50-850A-41CF-9C72-430F290290C8"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
 interface IPolicy {void Slot1();void Slot2();void Slot3();void Slot4();void Slot5();void Slot6();void Slot7();void Slot8();void Slot9();void Slot10();void SetDefaultEndpoint([MarshalAs(UnmanagedType.LPWStr)]string id,int role);}
 [ComImport, Guid("870AF99C-171D-4F9E-AF0D-E63DF40C2BC9")] class PolicyClient {}
 // Icon is a short id for the program file's icon (see Mixer.IconPath); empty for system sounds.
 public sealed class AppInfo {public string Id;public string Name;public string Icon;public int Volume;public bool Muted;public int Sessions;}
 public sealed class OutputInfo {public string Id;public string Name;public bool Selected;}
 public static class Mixer {
  [DllImport("ole32.dll")] static extern int PropVariantClear(ref PropertyValue value);
  [DllImport("kernel32.dll",SetLastError=true)] static extern IntPtr OpenProcess(uint access,bool inherit,uint pid);
  [DllImport("kernel32.dll",CharSet=CharSet.Unicode,SetLastError=true)] static extern bool QueryFullProcessImageName(IntPtr process,uint flags,StringBuilder path,ref uint size);
  [DllImport("kernel32.dll")] static extern bool CloseHandle(IntPtr handle);
  // What a session's process is called on screen ("Google Chrome" rather than "chrome") and where its program is.
  sealed class Program {public string Process,Name,Path;}
  static readonly Dictionary<uint,Program> programs=new Dictionary<uint,Program>();
  static readonly Dictionary<string,string> iconPaths=new Dictionary<string,string>();
  static string ImagePath(uint pid){
   IntPtr h=OpenProcess(0x1000,false,pid);if(h==IntPtr.Zero)return null; // PROCESS_QUERY_LIMITED_INFORMATION also works for most elevated processes
   try{var path=new StringBuilder(1024);uint size=(uint)path.Capacity;return QueryFullProcessImageName(h,0,path,ref size)?path.ToString():null;}finally{CloseHandle(h);}
  }
  static Program Describe(uint pid,string process){
   lock(programs){
    Program known;if(programs.TryGetValue(pid,out known)&&known.Process==process)return known;
    var p=new Program{Process=process,Name=process,Path=ImagePath(pid)};
    if(p.Path!=null){try{FileVersionInfo info=FileVersionInfo.GetVersionInfo(p.Path);string d=(info.FileDescription??"").Trim(),product=(info.ProductName??"").Trim();
     // Some programs describe themselves as "x64 helper" or leave it empty; the product name is the fallback.
     if(d.Length>1&&d.Length<=40&&!d.EndsWith(".exe",StringComparison.OrdinalIgnoreCase))p.Name=d;else if(product.Length>1&&product.Length<=40)p.Name=product;}catch(Exception){}}
    if(programs.Count>256)programs.Clear();
    programs[pid]=p;return p;
   }
  }
  /** The program file whose icon has this id, as listed by Apps(); null when unknown. */
  public static string IconPath(string icon){lock(iconPaths){string path;return iconPaths.TryGetValue(icon??"",out path)?path:null;}}
  static void Release(object o){if(o!=null&&Marshal.IsComObject(o))Marshal.ReleaseComObject(o);}
  static string Token(string value){using(var hash=SHA256.Create()){return BitConverter.ToString(hash.ComputeHash(Encoding.UTF8.GetBytes(value))).Replace("-","").ToLowerInvariant();}}
  static string DeviceId(IDevice device){string id;device.GetId(out id);return id;}
  static string Name(IDevice device){IPropertyStore store=null;PropertyValue value=new PropertyValue();try{device.OpenPropertyStore(0,out store);PropertyKey key=new PropertyKey{format=new Guid("A45C254E-DF1C-4EFD-8020-67D146A850E0"),id=14};store.GetValue(ref key,out value);return value.type==31?Marshal.PtrToStringUni(value.text):"Ses aygiti";}finally{PropVariantClear(ref value);Release(store);}}
  static void Devices(Action<IDevice> action){IDeviceEnumerator e=null;IDeviceCollection list=null;try{e=(IDeviceEnumerator)new DeviceEnumerator();e.EnumAudioEndpoints(0,1,out list);uint count;list.GetCount(out count);for(uint i=0;i<count;i++){IDevice d=null;try{list.Item(i,out d);action(d);}finally{Release(d);}}}finally{Release(list);Release(e);}}
  public static string[] Defaults(){IDeviceEnumerator e=null;string[] result=new string[3];try{e=(IDeviceEnumerator)new DeviceEnumerator();for(int role=0;role<3;role++){IDevice d=null;try{e.GetDefaultAudioEndpoint(0,role,out d);result[role]=DeviceId(d);}catch(COMException){}finally{Release(d);}}return result;}finally{Release(e);}}
  public static OutputInfo[] Outputs(){var result=new List<OutputInfo>();string current=Defaults()[1];Devices(delegate(IDevice d){string id=DeviceId(d);result.Add(new OutputInfo{Id=Token(id),Name=Name(d),Selected=id==current});});result.Sort(delegate(OutputInfo a,OutputInfo b){return String.Compare(a.Name,b.Name,StringComparison.CurrentCultureIgnoreCase);});return result.ToArray();}
  public static void SelectOutput(string token){string target=null;Devices(delegate(IDevice d){string id=DeviceId(d);if(Token(id)==token)target=id;});if(target==null)throw new InvalidOperationException("Output is no longer available");string[] before=Defaults();IPolicy p=null;try{p=(IPolicy)new PolicyClient();try{for(int role=0;role<3;role++)p.SetDefaultEndpoint(target,role);}catch{for(int role=0;role<3;role++){try{if(before[role]!=null)p.SetDefaultEndpoint(before[role],role);}catch{}}throw;}}finally{Release(p);}}
  public static void RestoreDefaults(string[] ids){if(ids.Length!=3)throw new ArgumentException();IPolicy p=null;try{p=(IPolicy)new PolicyClient();for(int i=0;i<3;i++)if(ids[i]!=null)p.SetDefaultEndpoint(ids[i],i);}finally{Release(p);}}
  static void Sessions(Action<string,Program,ISessionVolume> action){
   Devices(delegate(IDevice d){ISessionManager manager=null;ISessionEnumerator sessions=null;
    try{Guid iid=typeof(ISessionManager).GUID;object obj;d.Activate(ref iid,23,IntPtr.Zero,out obj);manager=(ISessionManager)obj;manager.GetSessionEnumerator(out sessions);int count;sessions.GetCount(out count);
     for(int i=0;i<count;i++){object session=null;try{sessions.GetSession(i,out session);ISessionControl control=(ISessionControl)session;int state;control.GetState(out state);if(state==2)continue;uint pid;control.GetProcessId(out pid);Program program=new Program{Process="System Sounds",Name="Sistem sesleri"};if(pid!=0){try{using(Process process=Process.GetProcessById((int)pid)){program=Describe(pid,process.ProcessName);}}catch(ArgumentException){continue;}catch(InvalidOperationException){continue;}}action(Token(program.Process.ToLowerInvariant()),program,(ISessionVolume)session);}catch(COMException){}finally{Release(session);}}
    }catch(COMException){}finally{Release(sessions);Release(manager);}
   });
  }
  public static AppInfo[] Apps(){var groups=new Dictionary<string,AppInfo>();Sessions(delegate(string id,Program program,ISessionVolume volume){float level;bool muted;volume.GetMasterVolume(out level);volume.GetMute(out muted);AppInfo app;if(!groups.TryGetValue(id,out app)){app=new AppInfo{Id=id,Name=program.Name,Icon="",Muted=true};groups.Add(id,app);}if(app.Icon.Length==0&&program.Path!=null){app.Icon=Token(program.Path.ToLowerInvariant()).Substring(0,16);lock(iconPaths){iconPaths[app.Icon]=program.Path;}}app.Volume=Math.Max(app.Volume,(int)Math.Round(level*100));app.Muted=app.Muted&&muted;app.Sessions++;});var result=new List<AppInfo>(groups.Values);result.Sort(delegate(AppInfo a,AppInfo b){return String.Compare(a.Name,b.Name,StringComparison.CurrentCultureIgnoreCase);});return result.ToArray();}
  public static void SetApp(string token,int percent){if(percent<0||percent>100)throw new ArgumentOutOfRangeException();int changed=0;Sessions(delegate(string id,Program program,ISessionVolume volume){if(id==token){Guid g=Guid.Empty;volume.SetMasterVolume(percent/100f,ref g);changed++;}});if(changed==0)throw new InvalidOperationException("Application audio session ended");}
  public static void MuteApp(string token){AppInfo target=Array.Find(Apps(),delegate(AppInfo a){return a.Id==token;});if(target==null)throw new InvalidOperationException("Application audio session ended");int changed=0;Sessions(delegate(string id,Program program,ISessionVolume volume){if(id==token){Guid g=Guid.Empty;volume.SetMute(!target.Muted,ref g);changed++;}});if(changed==0)throw new InvalidOperationException("Application audio session ended");}
 }
}
