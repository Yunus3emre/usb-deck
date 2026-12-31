using System;
using System.Drawing;
using System.Threading;
using System.Windows.Forms;

// "Add a device over Wi-Fi": takes the code from the phone's or tablet's waiting screen and looks for that device.
// Turkish text is written as \u escapes, as in Tray.cs.
namespace UsbDeck {
 sealed class PairForm : Form {
  readonly TextBox code=new TextBox();readonly Button pair=new Button(),close=new Button();readonly Label state=new Label();
  bool working;

  public PairForm(){
   Text="USB Deck \u00b7 Cihaz ekle";Font=new Font("Segoe UI",10f);AutoScaleMode=AutoScaleMode.Dpi;ClientSize=new Size(460,250);
   FormBorderStyle=FormBorderStyle.FixedDialog;MaximizeBox=false;MinimizeBox=false;StartPosition=FormStartPosition.CenterScreen;TopMost=true;
   var help=new Label{Left=20,Top=16,Width=420,Height=84,Text="1.  Telefon ya da tablet bu bilgisayarla ayn\u0131 a\u011fda olsun.\n2.  Orada USB Deck'i a\u00e7 ve \u201cE\u015fle\u015ftirme kodunu g\u00f6ster\u201de dokun.\n3.  G\u00f6rd\u00fc\u011f\u00fcn kodu buraya yaz:"};
   code.SetBounds(20,104,420,36);code.Font=new Font("Consolas",16f);code.CharacterCasing=CharacterCasing.Upper;code.MaxLength=24;code.TextAlign=HorizontalAlignment.Center;code.AccessibleName="E\u015fle\u015ftirme kodu";
   state.SetBounds(20,148,420,44);
   pair.SetBounds(230,204,100,32);pair.Text="E\u015fle\u015ftir";pair.Click+=delegate{Start();};
   close.SetBounds(340,204,100,32);close.Text="Kapat";close.DialogResult=DialogResult.Cancel;
   Controls.AddRange(new Control[]{help,code,state,pair,close});AcceptButton=pair;CancelButton=close;
  }

  void Start(){
   if(working)return;string typed=code.Text;Working(true);Say("Cihaz a\u011fda aran\u0131yor\u2026",SystemColors.ControlText);
   var search=new Thread(delegate(){
    string name=null,problem=null;
    try{name=WifiDevices.Pair(typed);if(name==null)problem="Bu koda sahip cihaz bulunamad\u0131. USB Deck orada a\u00e7\u0131k m\u0131, cihaz ayn\u0131 a\u011fda m\u0131? Kodu da kontrol et.";}
    catch(FormatException){problem="Kod 16 harf ve rakamdan olu\u015fur; eksik ya da fazla yaz\u0131lm\u0131\u015f.";}
    catch(Exception e){problem="E\u015fle\u015ftirilemedi: "+e.Message;}
    try{BeginInvoke((MethodInvoker)delegate{
     Working(false);
     if(name==null){Say(problem,Color.Firebrick);code.Focus();return;}
     Say(name+" e\u015fle\u015fti. Bundan sonra kendili\u011finden ba\u011flan\u0131r.",Color.SeaGreen);code.Clear();close.Focus();
    });}catch(InvalidOperationException){} // the window was closed meanwhile
   });
   search.IsBackground=true;search.Start();
  }
  void Working(bool on){working=on;pair.Enabled=!on;code.ReadOnly=on;}
  void Say(string text,Color color){state.ForeColor=color;state.Text=text;}
 }
}
