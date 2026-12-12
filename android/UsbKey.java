package local.usbses;

import android.content.Context;
import android.content.SharedPreferences;
import java.security.SecureRandom;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * The secret shared by this app and the Windows bridge.
 *
 * 127.0.0.1:18765 on the tablet is open to every app, so both ends prove they know this key before any state
 * (clipboard previews included) or command crosses the connection. The app creates the key once; the bridge reads it
 * over adb from {@link UsbKeyProvider}, which only the adb shell can read. The key never travels over the socket:
 * each side sends an HMAC of fresh nonces instead.
 */
final class UsbKey {
 private static final String PREFS="usb", KEY="key", HEX="0123456789abcdef";
 private static final SecureRandom random=new SecureRandom();
 private static String cached;

 private UsbKey(){}

 static synchronized String get(Context context){
  if(cached!=null)return cached;
  SharedPreferences prefs=context.getApplicationContext().getSharedPreferences(PREFS,Context.MODE_PRIVATE);
  String key=prefs.getString(KEY,null);
  if(key==null||!isHex64(key)){key=nonce();prefs.edit().putString(KEY,key).commit();}
  cached=key;
  return key;
 }

 static String nonce(){byte[] bytes=new byte[32];synchronized(random){random.nextBytes(bytes);}return hex(bytes);}

 /** HMAC-SHA256 over the role and both nonces; the same message format as UsbAuth.cs on Windows. */
 static String proof(String keyHex,String role,String clientNonce,String serverNonce){
  try{
   Mac mac=Mac.getInstance("HmacSHA256");
   mac.init(new SecretKeySpec(fromHex(keyHex),"HmacSHA256"));
   return hex(mac.doFinal(("USBDECK5|"+role+"|"+clientNonce+"|"+serverNonce).getBytes("UTF-8")));
  }catch(Exception e){throw new IllegalStateException("HMAC unavailable",e);}
 }

 /** Constant-time comparison, so a wrong answer reveals nothing about the right one. */
 static boolean matches(String a,String b){
  if(a==null||b==null||a.length()!=b.length())return false;
  int diff=0;for(int i=0;i<a.length();i++)diff|=a.charAt(i)^b.charAt(i);
  return diff==0;
 }

 static boolean isHex64(String value){
  if(value==null||value.length()!=64)return false;
  for(int i=0;i<64;i++)if(HEX.indexOf(value.charAt(i))<0)return false;
  return true;
 }

 private static String hex(byte[] bytes){
  char[] out=new char[bytes.length*2];
  for(int i=0;i<bytes.length;i++){out[i*2]=HEX.charAt((bytes[i]>>4)&15);out[i*2+1]=HEX.charAt(bytes[i]&15);}
  return new String(out);
 }

 private static byte[] fromHex(String value){
  if(!isHex64(value))throw new IllegalArgumentException("Invalid key");
  byte[] out=new byte[32];
  for(int i=0;i<32;i++)out[i]=(byte)((HEX.indexOf(value.charAt(i*2))<<4)|HEX.indexOf(value.charAt(i*2+1)));
  return out;
 }
}
