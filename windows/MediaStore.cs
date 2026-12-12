using System;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Imaging;
using System.IO;

// What Windows says is playing (filled by MediaWorker.ps1 on its own thread, read by Bridge.ps1).
namespace UsbDeck {
 public sealed class MediaInfo {
  public string App="",Title="",Artist="",Album="";
  public bool Playing;
  public int Position=-1,Duration=-1; // seconds; -1 when the player does not report a timeline
  public double Rate=1;               // playback speed, so the tablet can move the position between updates
  public int ArtworkId;               // 0 = no artwork for this track
 }
 public static class MediaStore {
  static readonly object sync=new object();
  public static volatile bool Running=true;
  static bool present;
  static string app="",title="",artist="",album="";
  static bool playing;
  static double position=-1,duration=-1,rate=1;
  static long positionAt;
  static int artworkId,nextArtworkId;
  static string artwork="";

  public static bool NeedsArtwork{get{lock(sync)return present&&artworkId==0;}}

  public static void Clear(){lock(sync){present=false;artworkId=0;artwork="";}}

  /// <summary>
  /// Called about once a second. Players report the position only now and then (Chrome every ~40 s), stamped with
  /// when they did and at what speed they play, so Snapshot moves it forward from that. newTrack drops the old
  /// artwork; art (JPEG, base64) replaces it.
  /// </summary>
  public static void Update(string appName,string trackTitle,string trackArtist,string albumTitle,bool isPlaying,double playbackRate,double positionSeconds,double durationSeconds,long updatedUtcTicks,bool newTrack,string art){
   lock(sync){
    present=true;app=appName??"";title=trackTitle??"";artist=trackArtist??"";album=albumTitle??"";playing=isPlaying;
    rate=playbackRate>0&&playbackRate<=16?playbackRate:1;
    position=positionSeconds;duration=durationSeconds;positionAt=updatedUtcTicks;
    if(newTrack){artworkId=0;artwork="";}
    if(!String.IsNullOrEmpty(art)){artwork=art;artworkId=++nextArtworkId;}
   }
  }

  /// <summary>The current track, with the position moved forward to now while playing; null when nothing plays.</summary>
  public static MediaInfo Snapshot(){
   lock(sync){
    if(!present)return null;
    var info=new MediaInfo{App=app,Title=title,Artist=artist,Album=album,Playing=playing,Rate=rate,ArtworkId=artworkId};
    if(duration>0&&position>=0){
     double now=position;
     if(playing&&positionAt>0)now+=rate*Math.Max(0,(DateTime.UtcNow.Ticks-positionAt)/(double)TimeSpan.TicksPerSecond);
     info.Duration=(int)Math.Round(duration);
     info.Position=(int)Math.Min(Math.Floor(now),info.Duration);
    }
    return info;
   }
  }

  /// <summary>The artwork for that id, or "" if it has changed since.</summary>
  public static string Artwork(int id){lock(sync)return id!=0&&id==artworkId?artwork:"";}

  /// <summary>Scales a thumbnail to at most 320 px and encodes it as base64 JPEG.</summary>
  public static string Encode(Stream source){
   using(var image=Image.FromStream(source)){
    float scale=Math.Min(1f,Math.Min(320f/image.Width,320f/image.Height));
    int w=Math.Max(1,(int)Math.Round(image.Width*scale)),h=Math.Max(1,(int)Math.Round(image.Height*scale));
    using(var bitmap=new Bitmap(w,h))using(var g=Graphics.FromImage(bitmap))using(var output=new MemoryStream()){
     g.InterpolationMode=InterpolationMode.HighQualityBicubic;g.Clear(Color.Black);g.DrawImage(image,0,0,w,h);
     ImageCodecInfo jpeg=Array.Find(ImageCodecInfo.GetImageEncoders(),delegate(ImageCodecInfo c){return c.FormatID==ImageFormat.Jpeg.Guid;});
     using(var options=new EncoderParameters(1)){options.Param[0]=new EncoderParameter(System.Drawing.Imaging.Encoder.Quality,85L);bitmap.Save(output,jpeg,options);}
     return Convert.ToBase64String(output.ToArray());
    }
   }
  }
 }
}
