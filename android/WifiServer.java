package local.usbses;

import android.content.Context;
import android.net.wifi.WifiManager;
import android.os.Build;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Collections;

/**
 * Lets the bridge in over the local network while the app is on the screen. It is separate from the USB server on purpose:
 * that one keeps listening on 127.0.0.1 only, and nothing on the network can hold it up.
 *
 * TCP 18766 takes the connection (WifiLink). UDP 18766 answers the bridge's search, so the tablet is found again after
 * the router gives it another address; a search that does not prove the USB key gets no answer.
 */
final class WifiServer {
 static final int PORT=18766;

 interface Host {
  /** Runs a verified connection until it ends. */
  void converse(Link link,boolean wifi);
 }

 private final Context context;private final Host host;
 private volatile boolean running=true;private volatile ServerSocket server;private volatile DatagramSocket finder;private volatile Socket client;
 private WifiManager.MulticastLock broadcasts;private WifiManager.WifiLock awake;

 WifiServer(Context context,Host host){this.context=context.getApplicationContext();this.host=host;}

 void start(){
  WifiManager wifi=(WifiManager)context.getSystemService(Context.WIFI_SERVICE);
  if(wifi!=null){
   // Without the first lock many tablets drop broadcasts; the second keeps the radio quick during a connection.
   broadcasts=wifi.createMulticastLock("usb-deck");broadcasts.setReferenceCounted(false);broadcasts.acquire();
   awake=wifi.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF,"usb-deck");awake.setReferenceCounted(false);
  }
  new Thread(new Runnable(){public void run(){listen();}},"usb-deck-wifi").start();
  new Thread(new Runnable(){public void run(){answer();}},"usb-deck-find").start();
 }

 void stop(){
  running=false;
  try{if(client!=null)client.close();}catch(IOException ignored){}
  try{if(server!=null)server.close();}catch(IOException ignored){}
  if(finder!=null)finder.close();
  if(broadcasts!=null&&broadcasts.isHeld())broadcasts.release();
 }

 private void listen(){
  while(running){
   try{
    server=new ServerSocket();server.setReuseAddress(true);server.bind(new InetSocketAddress(PORT),4);
    while(running){
     Socket socket=server.accept();client=socket;
     try{
      if(!local(socket.getInetAddress()))continue;
      WifiLink link=WifiLink.accept(socket,UsbKey.get(context),4000);
      if(link==null)continue;
      if(awake!=null)awake.acquire();
      try{host.converse(link,true);}finally{if(awake!=null&&awake.isHeld())awake.release();}
     }catch(IOException ignored){}finally{try{socket.close();}catch(IOException ignored){}}
    }
   }catch(IOException e){pause();}finally{try{if(server!=null)server.close();}catch(IOException ignored){}}
  }
 }

 private void answer(){
  while(running){
   try{
    finder=new DatagramSocket(null);finder.setReuseAddress(true);finder.bind(new InetSocketAddress(PORT));
    DatagramPacket packet=new DatagramPacket(new byte[256],256);
    while(running){
     packet.setLength(256);finder.receive(packet);
     if(!local(packet.getAddress()))continue;
     String[] ask=new String(packet.getData(),0,packet.getLength(),"US-ASCII").split("\\|");
     String key=UsbKey.get(context);
     if(ask.length!=3||!ask[0].equals("FIND6")||!UsbKey.isHex64(ask[1])||!UsbKey.matches(ask[2],UsbKey.wifiProof(key,"find",ask[1],"")))continue;
     byte[] reply=("HERE6|"+name()+"|"+UsbKey.wifiProof(key,"here",ask[1],name())).getBytes("US-ASCII");
     try{finder.send(new DatagramPacket(reply,reply.length,packet.getSocketAddress()));}catch(IOException ignored){}
    }
   }catch(IOException e){pause();}finally{if(finder!=null)finder.close();}
  }
 }

 private void pause(){if(running)try{Thread.sleep(2000);}catch(InterruptedException ignored){}}

 /** Private home or office ranges only: on a phone the port would otherwise also face the mobile network. */
 private static boolean local(InetAddress a){return a!=null&&(a.isSiteLocalAddress()||a.isLinkLocalAddress()||a.isLoopbackAddress());}

 /** "Pixel 8", as the computer lists this device. */
 static String name(){String name=(Build.MODEL==null?"":Build.MODEL).replaceAll("[^A-Za-z0-9 ._()+-]","").trim();return name.length()==0?"Android":name.length()>40?name.substring(0,40):name;}

 /** This tablet's address on the local network, or "" while Wi-Fi is off. */
 static String address(){
  String other="";
  try{
   for(NetworkInterface n:Collections.list(NetworkInterface.getNetworkInterfaces())){
    if(!n.isUp()||n.isLoopback())continue;
    for(InetAddress a:Collections.list(n.getInetAddresses())){
     if(!(a instanceof Inet4Address)||!a.isSiteLocalAddress())continue;
     if(n.getName().startsWith("wlan"))return a.getHostAddress();
     other=a.getHostAddress();
    }
   }
  }catch(Exception ignored){}
  return other;
 }
}
