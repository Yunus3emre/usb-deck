package local.usbses;

import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * The connection over the local network; windows/WifiLink.cs is the other end.
 *
 * Both sides prove the key that was handed over by USB (see UsbKey), as on the cable, but unlike the cable the network
 * can be listened to, so everything after the handshake is encrypted:
 *
 *   bridge "HELLO6|clientNonce" → app "AUTH6|serverNonce|serverProof" → bridge "AUTH6|clientProof", then frames of
 *   length (4 bytes) | IV (16) | AES-256-CBC ciphertext | HMAC-SHA256 (32) over counter, length, IV and ciphertext.
 *
 * Each direction has its own keys, derived from the USB key and both nonces, and counts its frames: a frame that was
 * changed, repeated, reordered or sent back ends the connection.
 */
final class WifiLink implements Link {
 static final int MAX_FRAME=8*1024*1024;
 private static final int HANDSHAKE_MS=3000,IV=16,MAC=32;

 private final Socket socket;private final DataInputStream in;private final OutputStream out;
 private final SecretKeySpec readKey,writeKey;private final Mac readMac,writeMac;
 private long readCount=0,writeCount=0;

 private WifiLink(Socket socket,String key,String clientNonce,String serverNonce) throws IOException {
  this.socket=socket;in=new DataInputStream(socket.getInputStream());out=socket.getOutputStream();
  readKey=new SecretKeySpec(UsbKey.wifiMac(key,"bridge-aes",clientNonce,serverNonce),"AES");
  writeKey=new SecretKeySpec(UsbKey.wifiMac(key,"tablet-aes",clientNonce,serverNonce),"AES");
  readMac=mac(UsbKey.wifiMac(key,"bridge-mac",clientNonce,serverNonce));
  writeMac=mac(UsbKey.wifiMac(key,"tablet-mac",clientNonce,serverNonce));
 }

 /** The bridge's side of the key proved: the encrypted link. Anything else: null, and the caller closes the socket. */
 static WifiLink accept(Socket socket,String key,int timeoutMs) throws IOException {
  long deadline=System.nanoTime()+HANDSHAKE_MS*1000000L;
  socket.setTcpNoDelay(true);
  String hello=line(socket,deadline);
  if(hello==null||!hello.startsWith("HELLO6|")||!UsbKey.isHex64(hello.substring(7)))return null;
  String clientNonce=hello.substring(7),serverNonce=UsbKey.nonce();
  OutputStream out=socket.getOutputStream();
  out.write(("AUTH6|"+serverNonce+"|"+UsbKey.wifiProof(key,"server",clientNonce,serverNonce)+"\n").getBytes("US-ASCII"));out.flush();
  String answer=line(socket,deadline);
  if(answer==null||!answer.startsWith("AUTH6|")||!UsbKey.matches(answer.substring(6),UsbKey.wifiProof(key,"client",clientNonce,serverNonce)))return null;
  socket.setSoTimeout(timeoutMs);
  return new WifiLink(socket,key,clientNonce,serverNonce);
 }

 /** One short line of the handshake. Anyone on the network can connect, so its length and its time are limited. */
 private static String line(Socket socket,long deadline) throws IOException {
  InputStream in=socket.getInputStream();StringBuilder s=new StringBuilder();
  while(s.length()<200){
   long left=(deadline-System.nanoTime())/1000000L;if(left<=0)return null;
   socket.setSoTimeout((int)left);
   int c=in.read();if(c<0)return null;if(c=='\n')return s.toString();if(c!='\r')s.append((char)c);
  }
  return null;
 }

 @Override public String read() throws IOException {
  int length;
  try{length=in.readInt();}catch(EOFException closed){return null;}
  if(length<IV+16||length>MAX_FRAME||length%16!=0)throw new IOException("Invalid frame");
  byte[] data=new byte[length],tag=new byte[MAC];in.readFully(data);in.readFully(tag);
  if(!same(tag,tag(readMac,readCount++,data)))throw new IOException("Frame failed its check");
  try{
   Cipher cipher=Cipher.getInstance("AES/CBC/PKCS5Padding");cipher.init(Cipher.DECRYPT_MODE,readKey,new IvParameterSpec(data,0,IV));
   return new String(cipher.doFinal(data,IV,length-IV),"UTF-8");
  }catch(GeneralSecurityException e){throw new IOException("Frame could not be decrypted");}
 }

 @Override public void write(String message) throws IOException {
  try{
   byte[] iv=UsbKey.random(IV);
   Cipher cipher=Cipher.getInstance("AES/CBC/PKCS5Padding");cipher.init(Cipher.ENCRYPT_MODE,writeKey,new IvParameterSpec(iv));
   byte[] body=cipher.doFinal(message.getBytes("UTF-8")),data=Arrays.copyOf(iv,IV+body.length);System.arraycopy(body,0,data,IV,body.length);
   if(data.length>MAX_FRAME)throw new IOException("Message too long");
   byte[] frame=new byte[4+data.length+MAC];
   number(frame,0,data.length,4);System.arraycopy(data,0,frame,4,data.length);System.arraycopy(tag(writeMac,writeCount++,data),0,frame,4+data.length,MAC);
   out.write(frame);out.flush();
  }catch(GeneralSecurityException e){throw new IOException("Frame could not be encrypted");}
 }

 @Override public void close() throws IOException {socket.close();}

 private static Mac mac(byte[] key) throws IOException {
  try{Mac mac=Mac.getInstance("HmacSHA256");mac.init(new SecretKeySpec(key,"HmacSHA256"));return mac;}catch(GeneralSecurityException e){throw new IOException("HMAC unavailable");}
 }
 private static byte[] tag(Mac mac,long count,byte[] data){
  byte[] head=new byte[12];number(head,0,count,8);number(head,8,data.length,4);mac.update(head);return mac.doFinal(data);
 }
 private static void number(byte[] target,int at,long value,int bytes){for(int i=bytes-1;i>=0;i--){target[at+i]=(byte)value;value>>=8;}}
 private static boolean same(byte[] a,byte[] b){if(a.length!=b.length)return false;int diff=0;for(int i=0;i<a.length;i++)diff|=a[i]^b[i];return diff==0;}
}
