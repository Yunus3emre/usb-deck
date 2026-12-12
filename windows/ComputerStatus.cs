using System;
using System.IO;
using System.Management;
using System.Runtime.InteropServices;
using System.Threading;
using System.Collections.Generic;
using System.Net.NetworkInformation;
using System.Diagnostics;
namespace UsbDeck {
 public sealed class StatusSnapshot {
  public int Cpu=-1, Ram=-1, Disk=-1, Gpu=-1;
  public double RamUsed, RamTotal, DiskFree, DiskTotal;
  public string CpuName="", GpuName="", Drive="", Clock="", Date="", Uptime=""; // Date: "12 Aralik Cumartesi", for the tablet header (its own calendar may be wrong)
  public long SampleTime;
  public double DiskRead=-1,DiskWrite=-1,Download=-1,Upload=-1,GpuMemory=-1; // GpuMemory: GB of dedicated video memory in use
 }
 public static class ComputerStatus {
  [StructLayout(LayoutKind.Sequential)] struct Memory {public uint Length,Load;public ulong Total,Available,PageTotal,PageAvailable,VirtualTotal,VirtualAvailable,Extended;}
  [DllImport("kernel32.dll")] static extern bool GlobalMemoryStatusEx(ref Memory value);
  [DllImport("kernel32.dll")] static extern bool GetSystemTimes(out long idle,out long kernel,out long user);
  [DllImport("kernel32.dll")] static extern ulong GetTickCount64();
  static Timer timer;static int busy;static long oldIdle,oldTotal;static bool primed;
  static string cpuName="",gpuName="";static int gpuFailures;static DateTime nextGpu=DateTime.MinValue;
  static readonly object gate=new object();static StatusSnapshot latest=new StatusSnapshot();
  static string netId="";static long netIn,netOut,netTicks;
  [DllImport("iphlpapi.dll")] static extern int GetBestInterface(uint destination,out uint index);
  static void Extras(StatusSnapshot s){
   try{using(var q=new ManagementObjectSearcher("SELECT PercentIdleTime,DiskReadBytesPersec,DiskWriteBytesPersec FROM Win32_PerfFormattedData_PerfDisk_LogicalDisk WHERE Name='"+s.Drive.TrimEnd('\\')+"'"))using(var rows=q.Get())foreach(ManagementObject r in rows)using(r){s.Disk=(int)Math.Max(0,Math.Min(100,100-Convert.ToDouble(r["PercentIdleTime"])));s.DiskRead=Convert.ToDouble(r["DiskReadBytesPersec"])/1048576;s.DiskWrite=Convert.ToDouble(r["DiskWriteBytesPersec"])/1048576;}}catch{}
   try{uint best;GetBestInterface(0x01010101,out best);NetworkInterface selected=null;foreach(var n in NetworkInterface.GetAllNetworkInterfaces()){if(n.OperationalStatus!=OperationalStatus.Up||n.NetworkInterfaceType==NetworkInterfaceType.Loopback)continue;var ip=n.GetIPProperties().GetIPv4Properties();if(ip!=null&&ip.Index==best){selected=n;break;}}if(selected==null){netId="";}else{var stats=selected.GetIPv4Statistics();long now=Stopwatch.GetTimestamp();double elapsed=(now-netTicks)/(double)Stopwatch.Frequency;if(netId==selected.Id&&elapsed>0&&stats.BytesReceived>=netIn&&stats.BytesSent>=netOut){s.Download=(stats.BytesReceived-netIn)/elapsed/1048576;s.Upload=(stats.BytesSent-netOut)/elapsed/1048576;}netId=selected.Id;netTicks=now;netIn=stats.BytesReceived;netOut=stats.BytesSent;}}catch{}
  }
  public static StatusSnapshot Read(){lock(gate)return latest;}
  public static void Start(){if(timer==null)timer=new Timer(Sample,null,0,2000);}
  public static void Stop(){if(timer!=null){timer.Dispose();timer=null;}}
  static string DeviceName(string type,string property){try{using(var q=new ManagementObjectSearcher("SELECT "+property+" FROM "+type))using(var rows=q.Get()){var names=new List<string>();foreach(ManagementObject r in rows){using(r){string name=Convert.ToString(r[property]);if(!names.Contains(name))names.Add(name);}}return String.Join(" / ",names.ToArray());}}catch{return "";}}
  static void Sample(object unused){if(Interlocked.Exchange(ref busy,1)!=0)return;try{
   var s=new StatusSnapshot();
   if(cpuName=="")cpuName=DeviceName("Win32_Processor","Name");
   if(gpuName=="")gpuName=DeviceName("Win32_VideoController","Name");
   s.CpuName=cpuName;s.GpuName=gpuName;
   long idle,kernel,user;if(GetSystemTimes(out idle,out kernel,out user)){long total=kernel+user,delta=total-oldTotal;if(primed&&delta>0)s.Cpu=(int)Math.Max(0,Math.Min(100,Math.Round(100.0*(delta-(idle-oldIdle))/delta)));oldIdle=idle;oldTotal=total;primed=true;}
   var m=new Memory();m.Length=(uint)Marshal.SizeOf(typeof(Memory));if(GlobalMemoryStatusEx(ref m)){s.Ram=(int)m.Load;s.RamTotal=m.Total/1073741824.0;s.RamUsed=(m.Total-m.Available)/1073741824.0;}
   try{var d=new DriveInfo(Path.GetPathRoot(Environment.SystemDirectory));s.Drive=d.Name;s.DiskFree=d.TotalFreeSpace/1073741824.0;s.DiskTotal=d.TotalSize/1073741824.0;}catch{}
   Extras(s);
   if(DateTime.UtcNow>=nextGpu){try{
    var totals=new Dictionary<string,double>();
    using(var q=new ManagementObjectSearcher("SELECT Name,UtilizationPercentage FROM Win32_PerfFormattedData_GPUPerformanceCounters_GPUEngine"))using(var rows=q.Get())foreach(ManagementObject r in rows){using(r){string name=Convert.ToString(r["Name"]);int start=name.IndexOf("luid_");if(start<0)continue;string key=name.Substring(start);double value=Convert.ToDouble(r["UtilizationPercentage"]);double old;totals.TryGetValue(key,out old);totals[key]=old+value;}}
    if(totals.Count>0){double max=0;foreach(double value in totals.Values)max=Math.Max(max,value);s.Gpu=(int)Math.Min(100,Math.Round(max));}gpuFailures=0;
    try{using(var q=new ManagementObjectSearcher("SELECT DedicatedUsage FROM Win32_PerfFormattedData_GPUPerformanceCounters_GPUAdapterMemory"))using(var rows=q.Get())foreach(ManagementObject r in rows){using(r){s.GpuMemory=Math.Max(s.GpuMemory,Convert.ToDouble(r["DedicatedUsage"])/1073741824);}}}catch{}
   }catch{gpuFailures++;nextGpu=DateTime.UtcNow.AddSeconds(gpuFailures>2?60:5);}}
   var up=TimeSpan.FromMilliseconds(GetTickCount64());s.Uptime=((int)up.TotalDays)+"d "+up.Hours+"h "+up.Minutes+"m";s.Clock=DateTime.Now.ToString("HH:mm");s.Date=DateTime.Now.ToString("d MMMM dddd",new System.Globalization.CultureInfo("tr-TR"));s.SampleTime=DateTime.UtcNow.Ticks;
   lock(gate)latest=s;
  }catch{}finally{Interlocked.Exchange(ref busy,0);}}
 }
}
