using System;
using System.Collections.Generic;
using System.IO;
using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Security.Cryptography;
using System.Text;
using System.Threading;

// The phones and tablets that may connect over Wi-Fi, and the thread that looks for them on the network
// (android/WifiServer.java answers). A device gets on the list when it connects by USB or when its pairing code is
// typed on this computer; its key never crosses the network.
namespace UsbDeck {
 public sealed class WifiDevice {public string Key="",Name="",Serial="",Address="";}
 public sealed class WifiFound {public WifiDevice Device;public WifiLink Link;}

 public static class WifiDevices {
  const int MaxDevices=8, SearchMs=800, PauseMs=1500;
  static readonly byte[] entropy=Encoding.UTF8.GetBytes("UsbDeck.WifiDevices.v1");
  static readonly object sync=new object();
  static readonly List<WifiDevice> devices=new List<WifiDevice>();
  static readonly HashSet<string> busy=new HashSet<string>(); // keys connected now, by either link
  static readonly Queue<WifiFound> ready=new Queue<WifiFound>();
  static readonly AutoResetEvent wake=new AutoResetEvent(false);
  static volatile bool running;static string file;

  // ---- The list, encrypted for this Windows user (DPAPI) --------------------------------------------------------

  public static void Load(string path){
   lock(sync){
    file=path;devices.Clear();if(!File.Exists(path))return;
    try{
     foreach(string row in Encoding.UTF8.GetString(ProtectedData.Unprotect(File.ReadAllBytes(path),entropy,DataProtectionScope.CurrentUser)).Split('\n')){
      string[] f=row.Split('\t');if(f.Length==4&&UsbAuth.IsHex64(f[0]))devices.Add(new WifiDevice{Key=f[0],Name=f[1],Serial=f[2],Address=f[3]});
     }
    }catch(Exception){} // unreadable (another user, corrupt): devices have to be added again
   }
  }
  static void Save(){
   if(file==null)return;
   var rows=new List<string>();foreach(WifiDevice d in devices)rows.Add(d.Key+"\t"+d.Name+"\t"+d.Serial+"\t"+d.Address);
   Directory.CreateDirectory(Path.GetDirectoryName(file));
   File.WriteAllBytes(file,ProtectedData.Protect(Encoding.UTF8.GetBytes(String.Join("\n",rows.ToArray())),entropy,DataProtectionScope.CurrentUser));
  }
  static string Clean(string text){return (text??"").Replace('\t',' ').Replace('\n',' ').Replace('\r',' ').Trim();}

  public static WifiDevice[] All(){lock(sync)return devices.ToArray();}
  public static bool Knows(string key){lock(sync)return devices.Exists(delegate(WifiDevice d){return d.Key==key;});}
  public static bool IsBusy(string key){lock(sync)return busy.Contains(key);}

  /// <summary>Adds a device or updates what is known about it; empty values keep what was there.</summary>
  public static void Remember(string key,string name,string serial,string address){
   if(!UsbAuth.IsHex64(key))throw new ArgumentException("Invalid key");
   name=Clean(name);serial=Clean(serial);address=Clean(address);
   lock(sync){
    bool changed=false;
    // The app was installed again and has a new key: the old entry can never connect any more.
    if(serial.Length>0)changed=devices.RemoveAll(delegate(WifiDevice d){return d.Serial==serial&&d.Key!=key;})>0;
    WifiDevice found=devices.Find(delegate(WifiDevice d){return d.Key==key;});
    if(found==null){if(devices.Count>=MaxDevices)devices.RemoveAt(0);found=new WifiDevice{Key=key};devices.Add(found);changed=true;}
    if(name.Length>0&&name!=found.Name){found.Name=name;changed=true;}
    if(serial.Length>0&&serial!=found.Serial){found.Serial=serial;changed=true;}
    if(address.Length>0&&address!=found.Address){found.Address=address;changed=true;}
    if(changed)Save();
   }
  }
  public static void Forget(string key){lock(sync){if(devices.RemoveAll(delegate(WifiDevice d){return d.Key==key;})>0)Save();}}

  // ---- Looking for them -----------------------------------------------------------------------------------------

  public static void Start(){if(running)return;running=true;new Thread(Run){IsBackground=true,Name="usb-deck-wifi"}.Start();}
  public static void Stop(){running=false;wake.Set();lock(sync){while(ready.Count>0)ready.Dequeue().Link.Close();}}

  /// <summary>A device that has just connected and proved its key, or null.</summary>
  public static WifiFound Take(){lock(sync)return ready.Count>0?ready.Dequeue():null;}
  /// <summary>While a key is busy it is not looked for: the app serves one connection at a time.</summary>
  public static void SetBusy(string key,bool connected){lock(sync){if(connected)busy.Add(key);else busy.Remove(key);}if(!connected)wake.Set();}

  static void Offer(WifiDevice device,WifiLink link){
   lock(sync){
    if(running&&!busy.Contains(device.Key)&&Knows(device.Key)){busy.Add(device.Key);ready.Enqueue(new WifiFound{Device=device,Link=link});return;}
   }
   link.Close();
  }

  static void Run(){
   while(running){
    try{
     var missing=new List<WifiDevice>();
     foreach(WifiDevice d in All()){
      if(IsBusy(d.Key))continue;
      IPAddress last;WifiLink link=IPAddress.TryParse(d.Address,out last)?WifiLink.Open(last,d.Key):null;
      if(link!=null)Offer(d,link);else missing.Add(d);
     }
     // Not at its last address: the router may have given it another one.
     if(missing.Count>0)foreach(KeyValuePair<WifiDevice,IPEndPoint> hit in Search(missing,false)){
      WifiLink link=WifiLink.Open(hit.Value.Address,hit.Key.Key);if(link==null)continue;
      Remember(hit.Key.Key,hit.Key.Name,"",hit.Value.Address.ToString());Offer(hit.Key,link);
     }
    }catch(Exception){} // the network changed under us, or the list could not be written: try again
    wake.WaitOne(PauseMs);
   }
  }

  /// <summary>
  /// Pairs the device that shows this code. Returns its name, or null when no device on the network has this code;
  /// throws FormatException when the text cannot be a code.
  /// </summary>
  public static string Pair(string code){
   string key=UsbAuth.KeyFromCode(code);
   var wanted=new List<WifiDevice>{new WifiDevice{Key=key}};
   // Some routers do not pass broadcasts from cable to Wi-Fi: then ask every address of the home network.
   for(int round=0;round<4;round++)foreach(KeyValuePair<WifiDevice,IPEndPoint> hit in Search(wanted,round%2==1)){
    WifiLink link=WifiLink.Open(hit.Value.Address,key);if(link==null)continue;
    string name=hit.Key.Name.Length>0?hit.Key.Name:"Android";
    Remember(key,name,"",hit.Value.Address.ToString());Offer(new WifiDevice{Key=key,Name=name},link);return name;
   }
   return null;
  }

  /// <summary>Asks for the devices on every network of this computer; only a device that knows its key answers.</summary>
  static Dictionary<WifiDevice,IPEndPoint> Search(List<WifiDevice> wanted,bool everyAddress){
   var found=new Dictionary<WifiDevice,IPEndPoint>();var sockets=new List<Socket>();string nonce=UsbAuth.Nonce();
   try{
    foreach(NetworkInterface n in NetworkInterface.GetAllNetworkInterfaces()){
     if(n.OperationalStatus!=OperationalStatus.Up||n.NetworkInterfaceType==NetworkInterfaceType.Loopback)continue;
     foreach(UnicastIPAddressInformation u in n.GetIPProperties().UnicastAddresses){
      if(u.Address.AddressFamily!=AddressFamily.InterNetwork||u.IPv4Mask==null)continue;
      var socket=new Socket(AddressFamily.InterNetwork,SocketType.Dgram,ProtocolType.Udp);sockets.Add(socket);
      try{
       socket.EnableBroadcast=true;socket.Bind(new IPEndPoint(u.Address,0));
       foreach(IPAddress target in Targets(u.Address.GetAddressBytes(),u.IPv4Mask.GetAddressBytes(),everyAddress))
        foreach(WifiDevice d in wanted)socket.SendTo(Encoding.ASCII.GetBytes("FIND6|"+nonce+"|"+UsbAuth.WifiProof(d.Key,"find",nonce,"")),new IPEndPoint(target,WifiLink.Port));
      }catch(SocketException){}
     }
    }
    DateTime end=DateTime.UtcNow.AddMilliseconds(SearchMs);var buffer=new byte[512];
    while(found.Count<wanted.Count&&sockets.Count>0){
     int left=(int)(end-DateTime.UtcNow).TotalMilliseconds;if(left<=0)break;
     var answered=new List<Socket>(sockets);Socket.Select(answered,null,null,left*1000);
     foreach(Socket s in answered){
      EndPoint from=new IPEndPoint(IPAddress.Any,0);
      try{
       string[] parts=Encoding.ASCII.GetString(buffer,0,s.ReceiveFrom(buffer,ref from)).Split('|');
       if(parts.Length!=3||parts[0]!="HERE6")continue;
       foreach(WifiDevice d in wanted)if(!found.ContainsKey(d)&&UsbAuth.Matches(parts[2],UsbAuth.WifiProof(d.Key,"here",nonce,parts[1]))){if(d.Name.Length==0)d.Name=Clean(parts[1]);found.Add(d,(IPEndPoint)from);}
      }catch(SocketException){} // an address answered that nobody listens there
     }
    }
   }catch(SocketException){}finally{foreach(Socket s in sockets)s.Close();}
   return found;
  }

  /// <summary>The broadcast address of a network, or each address of it (home-sized networks only).</summary>
  static List<IPAddress> Targets(byte[] ip,byte[] mask,bool every){
   var list=new List<IPAddress>();byte[] all=new byte[4];for(int i=0;i<4;i++)all[i]=(byte)(ip[i]|(byte)~mask[i]);
   if(!every){list.Add(new IPAddress(all));return list;}
   if(mask[0]!=255||mask[1]!=255||mask[2]!=255)return list;
   for(int last=(ip[3]&mask[3])+1;last<all[3];last++)if(last!=ip[3])list.Add(new IPAddress(new byte[]{ip[0],ip[1],ip[2],(byte)last}));
   return list;
  }
 }
}
