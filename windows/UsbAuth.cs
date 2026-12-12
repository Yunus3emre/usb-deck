using System;
using System.Security.Cryptography;
using System.Text;
using System.Text.RegularExpressions;

// Mutual proof of the tablet app's USB key; the same message format as android/UsbKey.java.
namespace UsbDeck {
 public static class UsbAuth {
  public const string KeyUri="content://local.usbses.usb/key";
  static readonly Regex KeyRow=new Regex(@"\bkey=([0-9a-f]{64})\b");
  static readonly Regex Hex64=new Regex("^[0-9a-f]{64}$");

  public static string Nonce(){var bytes=new byte[32];using(var random=RandomNumberGenerator.Create())random.GetBytes(bytes);return Hex(bytes);}

  public static string Proof(string keyHex,string role,string clientNonce,string serverNonce){
   using(var hmac=new HMACSHA256(FromHex(keyHex)))return Hex(hmac.ComputeHash(Encoding.UTF8.GetBytes("USBDECK5|"+role+"|"+clientNonce+"|"+serverNonce)));
  }

  /// <summary>Constant-time comparison.</summary>
  public static bool Matches(string a,string b){
   if(a==null||b==null||a.Length!=b.Length)return false;
   int diff=0;for(int i=0;i<a.Length;i++)diff|=a[i]^b[i];
   return diff==0;
  }

  public static bool IsHex64(string value){return value!=null&&Hex64.IsMatch(value);}

  /// <summary>The key in "adb shell content query" output ("Row: 0 key=…"), or null.</summary>
  public static string ParseKey(string output){if(output==null)return null;var m=KeyRow.Match(output);return m.Success?m.Groups[1].Value:null;}

  static string Hex(byte[] bytes){var s=new StringBuilder(bytes.Length*2);foreach(byte b in bytes)s.Append(b.ToString("x2"));return s.ToString();}
  static byte[] FromHex(string value){
   if(!IsHex64(value))throw new ArgumentException("Invalid key");
   var bytes=new byte[32];for(int i=0;i<32;i++)bytes[i]=Convert.ToByte(value.Substring(i*2,2),16);return bytes;
  }
 }
}
