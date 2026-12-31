using System;
using System.IO;
using System.Net.Sockets;
using System.Threading;

namespace UsbDeck {
 /// <summary>A connection to one device that carries one message at a time: UsbLine or WifiLink.</summary>
 public interface ILine {
  void WriteLine(string message);
  /// <summary>The next message, or null once the device has closed the connection.</summary>
  string ReadLine();
  void Close();
 }

 /// <summary>Plain lines through adb's USB tunnel (127.0.0.1 on this computer to 127.0.0.1 on the tablet).</summary>
 public sealed class UsbLine : ILine {
  readonly TcpClient tcp=new TcpClient();readonly StreamReader reader;readonly StreamWriter writer;
  public UsbLine(int port){
   tcp.Connect("127.0.0.1",port);tcp.ReceiveTimeout=3000;tcp.SendTimeout=3000;
   NetworkStream stream=tcp.GetStream();reader=new StreamReader(stream);writer=new StreamWriter(stream){AutoFlush=true};
  }
  public void WriteLine(string message){writer.WriteLine(message);}
  public string ReadLine(){return reader.ReadLine();}
  public void Close(){tcp.Close();}
 }

 /// <summary>
 /// Sends the state to one device and collects its reply on a thread of its own, so Bridge.ps1 can serve several
 /// devices in turn and a phone that walks out of Wi-Fi range does not hold up the tablet on the cable.
 /// Use: Send when Idle, then Take until it returns the reply.
 /// </summary>
 public sealed class Exchange {
  const int IdlePhase=0, BusyPhase=1, RepliedPhase=2, FailedPhase=3;
  readonly ILine line;readonly AutoResetEvent go=new AutoResetEvent(false);
  volatile int phase=IdlePhase;volatile bool closed;string outgoing,reply;

  public Exchange(ILine connection){line=connection;new Thread(Run){IsBackground=true,Name="usb-deck-exchange"}.Start();}

  public bool Idle{get{return phase==IdlePhase;}}
  public bool Failed{get{return phase==FailedPhase;}}
  public void Send(string message){if(phase!=IdlePhase)throw new InvalidOperationException("Still waiting for a reply");outgoing=message;phase=BusyPhase;go.Set();}
  /// <summary>The reply to the last Send, once; null while there is none yet.</summary>
  public string Take(){if(phase!=RepliedPhase)return null;string r=reply;phase=IdlePhase;return r;}
  public void Close(){closed=true;line.Close();go.Set();}

  void Run(){
   while(true){
    go.WaitOne();if(closed)return;
    try{line.WriteLine(outgoing);outgoing=null;reply=line.ReadLine();phase=reply==null?FailedPhase:RepliedPhase;}
    catch(Exception){phase=FailedPhase;}
    if(phase==FailedPhase){line.Close();return;}
   }
  }
 }
}
