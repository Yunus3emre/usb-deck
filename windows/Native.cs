using System;
using System.Runtime.InteropServices;

// Default multimedia output and default communications microphone.
namespace UsbDeck {
 [ComImport, Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")] class DeviceEnumerator {}
 [ComImport, Guid("A95664D2-9614-4F35-A746-DE8DB63617E6"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
 interface IDeviceEnumerator {
  void EnumAudioEndpoints(int flow, uint mask, out IDeviceCollection devices);
  void GetDefaultAudioEndpoint(int flow, int role, out IDevice device);
  void GetDevice([MarshalAs(UnmanagedType.LPWStr)] string id, out IDevice device);
 }
 [ComImport, Guid("D666063F-1587-4E43-81F1-B948E807363F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
 interface IDevice {
  void Activate(ref Guid iid, uint context, IntPtr parameters, [MarshalAs(UnmanagedType.IUnknown)] out object result);
  void OpenPropertyStore(uint mode, out IPropertyStore store);
  void GetId([MarshalAs(UnmanagedType.LPWStr)] out string id);
  void GetState(out uint state);
 }
 [ComImport, Guid("5CDF2C82-841E-4546-9722-0CF74078229A"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
 interface IEndpointVolume {
  void RegisterControlChangeNotify(IntPtr callback);
  void UnregisterControlChangeNotify(IntPtr callback);
  void GetChannelCount(out uint count);
  void SetMasterVolumeLevel(float level, ref Guid context);
  void SetMasterVolumeLevelScalar(float level, ref Guid context);
  void GetMasterVolumeLevel(out float level);
  void GetMasterVolumeLevelScalar(out float level);
  void SetChannelVolumeLevel(uint channel, float level, ref Guid context);
  void SetChannelVolumeLevelScalar(uint channel, float level, ref Guid context);
  void GetChannelVolumeLevel(uint channel, out float level);
  void GetChannelVolumeLevelScalar(uint channel, out float level);
  void SetMute([MarshalAs(UnmanagedType.Bool)] bool mute, ref Guid context);
  void GetMute([MarshalAs(UnmanagedType.Bool)] out bool mute);
 }
 public sealed class Endpoint : IDisposable {
  IEndpointVolume volume;
  public Endpoint(bool microphone) {
   IDeviceEnumerator enumerator = null; IDevice device = null;
   try {
    enumerator=(IDeviceEnumerator)new DeviceEnumerator();
    enumerator.GetDefaultAudioEndpoint(microphone?1:0,microphone?2:1,out device);
    Guid iid=typeof(IEndpointVolume).GUID; object obj;
    device.Activate(ref iid,23,IntPtr.Zero,out obj); volume=(IEndpointVolume)obj;
   } finally { if(device!=null)Marshal.ReleaseComObject(device); if(enumerator!=null)Marshal.ReleaseComObject(enumerator); }
  }
  public float Level { get {float value;volume.GetMasterVolumeLevelScalar(out value);return value;} set {Guid id=Guid.Empty;volume.SetMasterVolumeLevelScalar(Math.Max(0,Math.Min(1,value)),ref id);} }
  public bool Muted {get{bool value;volume.GetMute(out value);return value;}set{Guid id=Guid.Empty;volume.SetMute(value,ref id);}}
  public void Dispose(){if(volume!=null){Marshal.ReleaseComObject(volume);volume=null;}}
 }
 public static class Audio {
  public static string State() {
   int level=-1, mute=-1, mic=-1;
   try{using(var e=new Endpoint(false)){level=(int)Math.Round(e.Level*100);mute=e.Muted?1:0;}}catch(COMException){}
   try{using(var e=new Endpoint(true)){mic=e.Muted?1:0;}}catch(COMException){}
   return "POLL2|"+level+"|"+mute+"|"+mic;
  }
  public static void Step(int delta){using(var e=new Endpoint(false)){e.Level+=delta/100f;}}
  public static void Set(int percent){if(percent<0||percent>100)throw new ArgumentOutOfRangeException();using(var e=new Endpoint(false)){e.Level=percent/100f;}}
  public static void Toggle(bool microphone){using(var e=new Endpoint(microphone)){e.Muted=!e.Muted;}}
 }
 // Sleep from the tablet's power panel (restart and shut down go through shutdown.exe, which can be cancelled).
 public static class Power {
  [DllImport("powrprof.dll",SetLastError=true)] static extern bool SetSuspendState(bool hibernate,bool force,bool disableWakeEvents);
  public static void Sleep(){if(!SetSuspendState(false,false,false))throw new InvalidOperationException("Sleep failed");}
 }
 public static class Keys {
  [DllImport("user32.dll")] static extern void keybd_event(byte key,byte scan,uint flags,UIntPtr extra);
  [DllImport("user32.dll")] static extern bool LockWorkStation();
  public static void Lock(){if(!LockWorkStation())throw new InvalidOperationException("Lock failed");}
  public static void Tap(byte key){keybd_event(key,0,0,UIntPtr.Zero);keybd_event(key,0,2,UIntPtr.Zero);}
  public static void Shortcut(byte key){keybd_event(0x11,0,0,UIntPtr.Zero);try{Tap(key);}finally{keybd_event(0x11,0,2,UIntPtr.Zero);}}
  public static void Screenshot(){keybd_event(0x5B,0,0,UIntPtr.Zero);keybd_event(0x10,0,0,UIntPtr.Zero);try{Tap(0x53);}finally{keybd_event(0x10,0,2,UIntPtr.Zero);keybd_event(0x5B,0,2,UIntPtr.Zero);}}
 }
}
