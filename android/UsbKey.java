package local.usbses;

import android.content.Context;
import android.content.SharedPreferences;
import java.security.MessageDigest;
import java.security.SecureRandom;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * The secret shared by this app and the Windows bridge, for the USB link and (see WifiLink) the Wi-Fi link.
 *
 * 127.0.0.1:18765 on the tablet is open to every app, so both ends prove they know this key before any state
 * (clipboard previews included) or command crosses the connection. The app creates the key once; the bridge reads it
 * over adb from {@link UsbKeyProvider}, which only the adb shell can read, or the user types its code there. The key never travels over the socket:
 * each side sends an HMAC of fresh nonces instead.
 */
final class UsbKey {
 private static final String PREFS="usb", CODE="code", HEX="0123456789abcdef", LETTERS="0123456789ABCDEFGHJKMNPQRSTVWXYZ";
 private static final SecureRandom random=new SecureRandom();
 private static String cached;

 private UsbKey(){}

 static synchronized String get(Context context){
  if(cached==null)cached=keyFromCode(code(context));
  return cached;
 }

 /**
  * The key as a code to type on the computer when pairing over Wi-Fi: 16 letters and digits without I, L, O and U,
  * 80 random bits. The key is made from it, so the code is as secret as the key. Versions before 8.0 stored the key.
  */
 static synchronized String code(Context context){
  SharedPreferences prefs=context.getApplicationContext().getSharedPreferences(PREFS,Context.MODE_PRIVATE);
  String code=prefs.getString(CODE,null);
  if(code==null||code.length()!=16){
   StringBuilder s=new StringBuilder();for(byte b:random(16))s.append(LETTERS.charAt(b&31));
   code=s.toString();prefs.edit().putString(CODE,code).remove("key").commit();
  }
  return code;
 }
 static String keyFromCode(String code){
  try{return hex(MessageDigest.getInstance("SHA-256").digest(("USBDECK6|code|"+code).getBytes("US-ASCII")));}catch(Exception e){throw new IllegalStateException("SHA-256 unavailable",e);}
 }

 static String nonce(){return hex(random(32));}
 static byte[] random(int count){byte[] bytes=new byte[count];synchronized(random){random.nextBytes(bytes);}return bytes;}

 /** HMAC-SHA256 over the role and both nonces; the same message format as UsbAuth.cs on Windows. */
 static String proof(String keyHex,String role,String clientNonce,String serverNonce){return hex(mac(keyHex,"USBDECK5|"+role+"|"+clientNonce+"|"+serverNonce));}
 /** The same for Wi-Fi. The other prefix keeps an answer given on one link worthless on the other. */
 static String wifiProof(String keyHex,String role,String clientNonce,String serverNonce){return hex(wifiMac(keyHex,role,clientNonce,serverNonce));}
 static byte[] wifiMac(String keyHex,String role,String clientNonce,String serverNonce){return mac(keyHex,"USBDECK6|"+role+"|"+clientNonce+"|"+serverNonce);}

 private static byte[] mac(String keyHex,String message){
  try{
   Mac mac=Mac.getInstance("HmacSHA256");
   mac.init(new SecretKeySpec(fromHex(keyHex),"HmacSHA256"));
   return mac.doFinal(message.getBytes("UTF-8"));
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
