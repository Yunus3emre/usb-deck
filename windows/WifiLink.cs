using System;
using System.IO;
using System.Net;
using System.Net.Sockets;
using System.Security.Cryptography;
using System.Text;

// The connection to a phone or tablet over the local network. android/WifiLink.java is the other end and describes the
// handshake and the frames; WifiDevices.cs finds the device. The computer always opens the connection, so
// Windows Firewall needs no rule for it.
namespace UsbDeck {
 public sealed class WifiLink : ILine {
  public const int Port=18766;
  const int MaxFrame=8*1024*1024, ConnectMs=1000, TimeoutMs=3000;

  /// <summary>Connects to the device at this address; null when nobody is there or it does not know the key.</summary>
  public static WifiLink Open(IPAddress address,string key){
   var tcp=new TcpClient(address.AddressFamily);
   try{
    IAsyncResult pending=tcp.BeginConnect(address,Port,null,null);
    if(!pending.AsyncWaitHandle.WaitOne(ConnectMs)){tcp.Close();return null;}
    tcp.EndConnect(pending);
    tcp.NoDelay=true;tcp.ReceiveTimeout=TimeoutMs;tcp.SendTimeout=TimeoutMs;
    return new WifiLink(tcp,key);
   }catch(Exception){tcp.Close();return null;}
  }

  readonly TcpClient tcp;readonly NetworkStream stream;
  readonly byte[] readKey,writeKey,readMac,writeMac;
  long readCount,writeCount;

  WifiLink(TcpClient client,string key){
   tcp=client;stream=client.GetStream();
   string clientNonce=UsbAuth.Nonce();
   SendLine("HELLO6|"+clientNonce);
   string[] parts=ReceiveLine().Split('|');
   if(parts.Length!=3||parts[0]!="AUTH6"||!UsbAuth.IsHex64(parts[1]))throw new IOException("Invalid handshake");
   string serverNonce=parts[1];
   if(!UsbAuth.Matches(parts[2],UsbAuth.WifiProof(key,"server",clientNonce,serverNonce)))throw new IOException("Key check failed");
   SendLine("AUTH6|"+UsbAuth.WifiProof(key,"client",clientNonce,serverNonce));
   writeKey=UsbAuth.WifiMac(key,"bridge-aes",clientNonce,serverNonce);writeMac=UsbAuth.WifiMac(key,"bridge-mac",clientNonce,serverNonce);
   readKey=UsbAuth.WifiMac(key,"tablet-aes",clientNonce,serverNonce);readMac=UsbAuth.WifiMac(key,"tablet-mac",clientNonce,serverNonce);
  }

  void SendLine(string text){byte[] bytes=Encoding.ASCII.GetBytes(text+"\n");stream.Write(bytes,0,bytes.Length);}
  string ReceiveLine(){
   var s=new StringBuilder();
   while(s.Length<200){int c=stream.ReadByte();if(c<0)throw new EndOfStreamException();if(c=='\n')return s.ToString();s.Append((char)c);}
   throw new IOException("Invalid handshake");
  }

  public void WriteLine(string message){
   byte[] data;
   using(Aes aes=Aes.Create()){
    aes.Key=writeKey;aes.GenerateIV(); // CBC with PKCS7 padding is the default
    byte[] text=Encoding.UTF8.GetBytes(message),body;
    using(ICryptoTransform t=aes.CreateEncryptor())body=t.TransformFinalBlock(text,0,text.Length);
    data=new byte[16+body.Length];Buffer.BlockCopy(aes.IV,0,data,0,16);Buffer.BlockCopy(body,0,data,16,body.Length);
   }
   if(data.Length>MaxFrame)throw new IOException("Message too long");
   byte[] frame=new byte[4+data.Length+32];
   Number(frame,0,data.Length,4);Buffer.BlockCopy(data,0,frame,4,data.Length);Buffer.BlockCopy(Tag(writeMac,writeCount++,data),0,frame,4+data.Length,32);
   stream.Write(frame,0,frame.Length);
  }

  /// <summary>The next message, or null once the tablet has closed the connection.</summary>
  public string ReadLine(){
   byte[] head=new byte[4];
   int first=stream.Read(head,0,4);if(first==0)return null;
   Fill(head,first);
   int length=(head[0]<<24)|(head[1]<<16)|(head[2]<<8)|head[3];
   if(length<32||length>MaxFrame||length%16!=0)throw new IOException("Invalid frame");
   byte[] data=new byte[length],tag=new byte[32];Fill(data,0);Fill(tag,0);
   byte[] expected=Tag(readMac,readCount++,data);int diff=0;for(int i=0;i<32;i++)diff|=tag[i]^expected[i];
   if(diff!=0)throw new IOException("Frame failed its check");
   byte[] iv=new byte[16];Buffer.BlockCopy(data,0,iv,0,16);
   using(Aes aes=Aes.Create())using(ICryptoTransform t=aes.CreateDecryptor(readKey,iv))return Encoding.UTF8.GetString(t.TransformFinalBlock(data,16,length-16));
  }

  public void Close(){tcp.Close();}

  void Fill(byte[] target,int at){while(at<target.Length){int n=stream.Read(target,at,target.Length-at);if(n==0)throw new EndOfStreamException();at+=n;}}
  static byte[] Tag(byte[] key,long count,byte[] data){
   byte[] all=new byte[12+data.Length];Number(all,0,count,8);Number(all,8,data.Length,4);Buffer.BlockCopy(data,0,all,12,data.Length);
   using(var hmac=new HMACSHA256(key))return hmac.ComputeHash(all);
  }
  static void Number(byte[] target,int at,long value,int bytes){for(int i=bytes-1;i>=0;i--){target[at+i]=(byte)value;value>>=8;}}
 }
}
