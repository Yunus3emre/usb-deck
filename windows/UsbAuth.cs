using System;
using System.Security.Cryptography;
using System.Text;
using System.Text.RegularExpressions;

// Mutual proof of the tablet app's USB key; the same message format as android/UsbKey.java.
namespace UsbDeck {
 public static class UsbAuth {
  public const string KeyUri="content://local.usbses.usb/key";
  static readonly Regex KeyRow=new Regex(@"\bkey=([0-9a-f]{64})\b");
  static readonly Regex AddressColumn=new Regex(@"\baddress=(\d{1,3}(?:\.\d{1,3}){3})\b");
  static readonly Regex NameColumn=new Regex(@"\bname=([^\r\n]*)");
  const string CodeLetters="0123456789ABCDEFGHJKMNPQRSTVWXYZ";
  static readonly Regex Hex64=new Regex("^[0-9a-f]{64}$");

  public static string Nonce(){var bytes=new byte[32];using(var random=RandomNumberGenerator.Create())random.GetBytes(bytes);return Hex(bytes);}

  public static string Proof(string keyHex,string role,string clientNonce,string serverNonce){return Hex(Mac(keyHex,"USBDECK5|"+role+"|"+clientNonce+"|"+serverNonce));}
  /// <summary>The same for Wi-Fi. The other prefix keeps an answer given on one link worthless on the other.</summary>
  public static string WifiProof(string keyHex,string role,string clientNonce,string serverNonce){return Hex(WifiMac(keyHex,role,clientNonce,serverNonce));}
  public static byte[] WifiMac(string keyHex,string role,string clientNonce,string serverNonce){return Mac(keyHex,"USBDECK6|"+role+"|"+clientNonce+"|"+serverNonce);}
  static byte[] Mac(string keyHex,string message){using(var hmac=new HMACSHA256(FromHex(keyHex)))return hmac.ComputeHash(Encoding.UTF8.GetBytes(message));}

  /// <summary>Constant-time comparison.</summary>
  public static bool Matches(string a,string b){
   if(a==null||b==null||a.Length!=b.Length)return false;
   int diff=0;for(int i=0;i<a.Length;i++)diff|=a[i]^b[i];
   return diff==0;
  }

  public static bool IsHex64(string value){return value!=null&&Hex64.IsMatch(value);}

  /// <summary>The key in "adb shell content query" output ("Row: 0 key=…"), or null.</summary>
  public static string ParseKey(string output){if(output==null)return null;var m=KeyRow.Match(output);return m.Success?m.Groups[1].Value:null;}

  /// <summary>The device's own name ("Pixel 8"), the last column of the same output; "" before version 8.0.</summary>
  public static string ParseName(string output){var m=NameColumn.Match(output??"");return m.Success?m.Groups[1].Value.Trim():"";}

  /// <summary>
  /// The key behind the pairing code on the device's screen (16 letters and digits, 80 random bits; see UsbKey.java).
  /// Letters that look like digits count as those digits, and spaces and dashes do not matter.
  /// </summary>
  public static string KeyFromCode(string text){
   var code=new StringBuilder();
   foreach(char typed in (text??"").ToUpperInvariant()){
    char c=typed=='O'?'0':typed=='I'||typed=='L'||typed=='\u0130'||typed=='\u0131'?'1':typed;
    if(c==' '||c=='-'||c=='\u2013')continue;
    if(CodeLetters.IndexOf(c)<0)throw new FormatException("Not a pairing code");
    code.Append(c);
   }
   if(code.Length!=16)throw new FormatException("Not a pairing code");
   using(var sha=SHA256.Create())return Hex(sha.ComputeHash(Encoding.ASCII.GetBytes("USBDECK6|code|"+code)));
  }

  /// <summary>The tablet's Wi-Fi address from the same output; "" while its Wi-Fi is off or before version 8.0.</summary>
  public static string ParseAddress(string output){var m=AddressColumn.Match(output??"");return m.Success?m.Groups[1].Value:"";}

  static string Hex(byte[] bytes){var s=new StringBuilder(bytes.Length*2);foreach(byte b in bytes)s.Append(b.ToString("x2"));return s.ToString();}
  static byte[] FromHex(string value){
   if(!IsHex64(value))throw new ArgumentException("Invalid key");
   var bytes=new byte[32];for(int i=0;i<32;i++)bytes[i]=Convert.ToByte(value.Substring(i*2,2),16);return bytes;
  }
 }
}
