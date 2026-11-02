using System;
using System.Drawing;
using System.Drawing.Imaging;
using System.IO;
using System.Runtime.InteropServices;
namespace UsbDeck {
 public static class AppIcons {
  [DllImport("user32.dll",CharSet=CharSet.Unicode)] static extern uint PrivateExtractIcons(string path,int index,int width,int height,IntPtr[] icons,uint[] ids,uint count,uint flags);
  [DllImport("user32.dll")] static extern bool DestroyIcon(IntPtr icon);
  public static string Read(string path,int index){
   using(var bitmap=new Bitmap(64,64))using(var graphics=Graphics.FromImage(bitmap))using(var stream=new MemoryStream()){
    graphics.Clear(Color.Transparent);graphics.InterpolationMode=System.Drawing.Drawing2D.InterpolationMode.HighQualityBicubic;
    bool drawn=false;
    if(File.Exists(path)){
     if(Path.GetExtension(path).Equals(".png",StringComparison.OrdinalIgnoreCase)){
      using(var image=Image.FromFile(path)){float scale=Math.Min(64f/image.Width,64f/image.Height);float w=image.Width*scale,h=image.Height*scale;graphics.DrawImage(image,(64-w)/2,(64-h)/2,w,h);drawn=true;}
     }else{
      IntPtr[] icons=new IntPtr[1];uint[] ids=new uint[1];
      try{PrivateExtractIcons(path,index,64,64,icons,ids,1,0);if(icons[0]!=IntPtr.Zero){using(var icon=(Icon)Icon.FromHandle(icons[0]).Clone()){graphics.DrawIcon(icon,new Rectangle(0,0,64,64));drawn=true;}}}finally{if(icons[0]!=IntPtr.Zero)DestroyIcon(icons[0]);}
     }
    }
    if(!drawn)graphics.DrawIcon(SystemIcons.Application,new Rectangle(0,0,64,64));
    bitmap.Save(stream,ImageFormat.Png);return Convert.ToBase64String(stream.ToArray());
   }
  }
 }
}
