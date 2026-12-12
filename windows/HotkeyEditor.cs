using System;
using System.Collections.Generic;
using System.Drawing;
using System.IO;
using System.Linq;
using System.Text;
using System.Web.Script.Serialization;
using System.Windows.Forms;

namespace UsbDeck {
 public class HotkeyEntry {public string Id;public string Name;public List<string> Steps=new List<string>();}
 public class HotkeyConfiguration {public int Version=1;public List<HotkeyEntry> Hotkeys=new List<HotkeyEntry>();}

 /// <summary>
 /// "Uygulamalar.exe /kisayollar": the user's key shortcuts and macros for the tablet's Kısayollar page.
 /// Saved to Kisayollar.json next to the bridge, which picks up the change within a second (see Macro for the steps).
 /// </summary>
 public class HotkeyEditor:Form {
  public const int MaxHotkeys=30;
  readonly string configPath=Path.Combine(AppDomain.CurrentDomain.BaseDirectory,"Kisayollar.json");
  List<HotkeyEntry> entries=new List<HotkeyEntry>();
  readonly ListBox hotkeyList=new ListBox(),stepList=new ListBox();
  readonly TextBox nameBox=new TextBox(),textBox=new TextBox();readonly KeyBox keyBox=new KeyBox();
  readonly CheckBox[] modifiers=new CheckBox[4];readonly NumericUpDown waitBox=new NumericUpDown();
  readonly Label status=new Label();
  string keyName="";bool dirty=false,loading=false;

  // Takes every key, Tab and the arrows included, so they can be recorded.
  sealed class KeyBox:TextBox {protected override bool IsInputKey(Keys key){return true;}}

  public HotkeyEditor(){
   Text="USB Deck — Kısayol tuşları";ClientSize=new Size(880,590);StartPosition=FormStartPosition.CenterScreen;FormBorderStyle=FormBorderStyle.FixedDialog;MaximizeBox=false;Font=new Font("Segoe UI",10);
   Label intro=new Label{Text="Tabletteki Kısayollar sayfasında görünen tuş kısayolları ve makrolar. Tablette dokununca bilgisayarda o an etkin olan pencereye gönderilir.",AutoSize=false};intro.SetBounds(20,14,840,44);Controls.Add(intro);

   AddLabel("Kısayollar",20,64);hotkeyList.SetBounds(20,88,250,370);hotkeyList.IntegralHeight=false;Controls.Add(hotkeyList);
   AddButton("Yeni",20,466,70,delegate{NewHotkey("");});
   AddButton("Kaldır",96,466,74,delegate{int i=hotkeyList.SelectedIndex;if(i<0)return;entries.RemoveAt(i);Changed("Kaldırıldı. Kaydet ile uygula.");RefreshHotkeys(Math.Min(i,entries.Count-1));});
   AddButton("↑",176,466,44,delegate{MoveHotkey(-1);});AddButton("↓",226,466,44,delegate{MoveHotkey(1);});

   AddLabel("Tablette görünen ad:",290,64);nameBox.SetBounds(290,88,400,28);nameBox.MaxLength=40;Controls.Add(nameBox);
   nameBox.TextChanged+=delegate{if(loading)return;var e=Current();if(e==null)return;e.Name=nameBox.Text;Changed("Ad değişti. Kaydet ile uygula.");loading=true;hotkeyList.Items[hotkeyList.SelectedIndex]=Title(e);loading=false;};
   AddLabel("Adımlar (sırayla çalışır):",290,126);stepList.SetBounds(290,150,400,170);stepList.IntegralHeight=false;Controls.Add(stepList);
   AddButton("Yukarı",704,150,156,delegate{MoveStep(-1);});AddButton("Aşağı",704,190,156,delegate{MoveStep(1);});
   AddButton("Adımı kaldır",704,230,156,delegate{var e=Current();int i=stepList.SelectedIndex;if(e==null||i<0)return;e.Steps.RemoveAt(i);Changed("Adım kaldırıldı.");RefreshSteps(Math.Min(i,e.Steps.Count-1));});

   // One row per kind of step.
   AddLabel("Tuş:",290,340);
   string[] names=Macro.Modifiers;
   for(int i=0;i<4;i++){modifiers[i]=new CheckBox{Text=names[i],AutoSize=true};modifiers[i].Location=new Point(340+i*66,338);Controls.Add(modifiers[i]);}
   keyBox.SetBounds(608,336,120,28);keyBox.ReadOnly=true;keyBox.BackColor=SystemColors.Window;keyBox.Text="tuşa bas";keyBox.TextAlign=HorizontalAlignment.Center;Controls.Add(keyBox);
   keyBox.KeyDown+=delegate(object s,KeyEventArgs e){e.SuppressKeyPress=true;e.Handled=true;Record(e);};
   keyBox.KeyUp+=delegate(object s,KeyEventArgs e){if(e.KeyCode==Keys.PrintScreen)Record(e);}; // Print Screen sends only KeyUp
   AddButton("Ekle",738,334,122,AddKey);
   AddLabel("Metin:",290,384);textBox.SetBounds(340,380,388,28);textBox.MaxLength=Macro.MaxText;Controls.Add(textBox);
   AddButton("Ekle",738,378,122,delegate{if(textBox.Text.Length==0)return;AddStep(Macro.TextPrefix+textBox.Text);textBox.Clear();});
   AddLabel("Bekle:",290,428);waitBox.SetBounds(340,424,100,28);waitBox.Minimum=50;waitBox.Maximum=Macro.MaxWait;waitBox.Increment=100;waitBox.Value=300;Controls.Add(waitBox);AddLabel("milisaniye",448,428);
   AddButton("Ekle",738,422,122,delegate{AddStep(Macro.WaitPrefix+(int)waitBox.Value);});
   Label note=new Label{Text="Tuş: kutuya tıklayıp tuşa bas (Ctrl, Shift, Alt kendiliğinden işaretlenir; Win'i elle işaretle). Metin adımları bu bilgisayarda düz metin olarak saklanır: parola yazma.",AutoSize=false,ForeColor=SystemColors.GrayText};note.SetBounds(290,466,570,44);Controls.Add(note);

   status.Text="Kaydet dediğinde tablet birkaç saniye içinde güncellenir.";status.AutoSize=false;status.SetBounds(20,546,560,30);Controls.Add(status);
   AddButton("Kaydet",620,540,115,delegate{Save();});AddButton("Kapat",745,540,115,delegate{Close();});

   hotkeyList.SelectedIndexChanged+=delegate{if(!loading)ShowCurrent();};
   if(File.Exists(configPath)){
    try{var data=new JavaScriptSerializer().Deserialize<HotkeyConfiguration>(File.ReadAllText(configPath,Encoding.UTF8));if(data!=null&&data.Hotkeys!=null)entries=data.Hotkeys.Where(e=>e!=null).ToList();}
    catch(Exception){MessageBox.Show(this,"Kisayollar.json okunamadı; boş liste ile başlanıyor. Kaydedersen eski dosyanın yerine geçer.","USB Deck");}
    foreach(var e in entries)if(e.Steps==null)e.Steps=new List<string>();
   }
   RefreshHotkeys(entries.Count>0?0:-1);
   FormClosing+=delegate(object sender,FormClosingEventArgs e){if(dirty){var result=MessageBox.Show(this,"Değişiklikler kaydedilsin mi?","USB Deck",MessageBoxButtons.YesNoCancel,MessageBoxIcon.Question);if(result==DialogResult.Cancel||(result==DialogResult.Yes&&!Save()))e.Cancel=true;}};
  }

  void AddLabel(string text,int x,int y){var l=new Label{Text=text,AutoSize=true};l.Location=new Point(x,y);Controls.Add(l);}
  void AddButton(string name,int x,int y,int width,Action action){var button=new Button{Text=name};button.SetBounds(x,y,width,34);button.Click+=delegate{action();};Controls.Add(button);}
  void Changed(string message){dirty=true;status.Text=message;}
  HotkeyEntry Current(){int i=hotkeyList.SelectedIndex;return i<0||i>=entries.Count?null:entries[i];}
  static string Title(HotkeyEntry e){return String.IsNullOrWhiteSpace(e.Name)?"(adsız)":e.Name;}
  static string StepText(string step){
   if(step.StartsWith(Macro.TextPrefix,StringComparison.Ordinal))return "Metin yaz: “"+step.Substring(Macro.TextPrefix.Length).Replace("\r","").Replace("\n"," ⏎ ")+"”";
   if(step.StartsWith(Macro.WaitPrefix,StringComparison.Ordinal))return "Bekle: "+step.Substring(Macro.WaitPrefix.Length)+" ms";
   return "Tuş: "+Macro.Describe(new[]{step});
  }

  void Record(KeyEventArgs e){
   modifiers[0].Checked=e.Control;modifiers[1].Checked=e.Shift;modifiers[2].Checked=e.Alt;
   string name=Macro.KeyName((int)e.KeyCode);
   if(name!=null){keyName=name;keyBox.Text=name;}
   else if(e.KeyCode!=Keys.ControlKey&&e.KeyCode!=Keys.ShiftKey&&e.KeyCode!=Keys.Menu&&e.KeyCode!=Keys.LWin&&e.KeyCode!=Keys.RWin)status.Text="Bu tuş kullanılamıyor.";
  }
  void AddKey(){
   var parts=new List<string>();for(int i=0;i<4;i++)if(modifiers[i].Checked)parts.Add(Macro.Modifiers[i]);
   if(keyName.Length>0)parts.Add(keyName);
   if(parts.Count==0){status.Text="Önce kutuya tıklayıp bir tuşa bas.";return;}
   AddStep(String.Join("+",parts));
   keyName="";keyBox.Text="tuşa bas";foreach(var m in modifiers)m.Checked=false;
  }
  void AddStep(string step){
   string problem=Macro.Problem(new[]{step});if(problem!=null){MessageBox.Show(this,problem,"USB Deck");return;}
   var e=Current();if(e==null)e=NewHotkey(step.StartsWith(Macro.TextPrefix,StringComparison.Ordinal)||step.StartsWith(Macro.WaitPrefix,StringComparison.Ordinal)?"":Macro.Describe(new[]{step}));
   if(e==null)return;
   if(e.Steps.Count>=Macro.MaxSteps){MessageBox.Show(this,"Bir kısayolda en fazla "+Macro.MaxSteps+" adım olabilir.","USB Deck");return;}
   var next=new List<string>(e.Steps){step};problem=Macro.Problem(next.ToArray());if(problem!=null){MessageBox.Show(this,problem,"USB Deck");return;}
   e.Steps.Add(step);
   if(String.IsNullOrWhiteSpace(e.Name)&&e.Steps.Count==1&&!step.StartsWith(Macro.TextPrefix,StringComparison.Ordinal)&&!step.StartsWith(Macro.WaitPrefix,StringComparison.Ordinal)){loading=true;nameBox.Text=Macro.Describe(e.Steps.ToArray());e.Name=nameBox.Text;hotkeyList.Items[hotkeyList.SelectedIndex]=Title(e);loading=false;}
   Changed("Adım eklendi. Kaydet ile uygula.");RefreshSteps(e.Steps.Count-1);
  }
  HotkeyEntry NewHotkey(string name){
   if(entries.Count>=MaxHotkeys){MessageBox.Show(this,"En fazla "+MaxHotkeys+" kısayol eklenebilir.","USB Deck");return null;}
   var e=new HotkeyEntry{Id=Guid.NewGuid().ToString("N"),Name=name};entries.Add(e);Changed("Yeni kısayol. Adını yaz ve adım ekle.");RefreshHotkeys(entries.Count-1);nameBox.Focus();return e;
  }
  void MoveHotkey(int direction){int i=hotkeyList.SelectedIndex,target=i+direction;if(i<0||target<0||target>=entries.Count)return;var e=entries[i];entries.RemoveAt(i);entries.Insert(target,e);Changed("Sıra değişti. Kaydet ile uygula.");RefreshHotkeys(target);}
  void MoveStep(int direction){var e=Current();if(e==null)return;int i=stepList.SelectedIndex,target=i+direction;if(i<0||target<0||target>=e.Steps.Count)return;string s=e.Steps[i];e.Steps.RemoveAt(i);e.Steps.Insert(target,s);Changed("Sıra değişti. Kaydet ile uygula.");RefreshSteps(target);}
  void RefreshHotkeys(int selected){
   loading=true;hotkeyList.BeginUpdate();hotkeyList.Items.Clear();foreach(var e in entries)hotkeyList.Items.Add(Title(e));
   hotkeyList.SelectedIndex=selected>=0&&selected<entries.Count?selected:-1;hotkeyList.EndUpdate();loading=false;ShowCurrent();
  }
  void ShowCurrent(){var e=Current();loading=true;nameBox.Text=e==null?"":e.Name;nameBox.Enabled=e!=null;loading=false;RefreshSteps(e!=null&&e.Steps.Count>0?0:-1);}
  void RefreshSteps(int selected){
   var e=Current();stepList.BeginUpdate();stepList.Items.Clear();if(e!=null)foreach(string s in e.Steps)stepList.Items.Add(StepText(s));
   stepList.SelectedIndex=e!=null&&selected>=0&&selected<e.Steps.Count?selected:-1;stepList.EndUpdate();
  }
  bool Save(){
   for(int i=0;i<entries.Count;i++){
    var e=entries[i];string problem=String.IsNullOrWhiteSpace(e.Name)?"Adı boş.":Macro.Problem(e.Steps.ToArray());
    if(problem!=null){RefreshHotkeys(i);MessageBox.Show(this,"“"+Title(e)+"”: "+problem,"USB Deck");return false;}
    e.Name=e.Name.Trim();
   }
   try{
    string json=new JavaScriptSerializer().Serialize(new HotkeyConfiguration{Hotkeys=entries});string temp=configPath+".tmp";
    File.WriteAllText(temp,json,new UTF8Encoding(false));if(File.Exists(configPath))File.Replace(temp,configPath,null);else File.Move(temp,configPath);
    dirty=false;status.Text="Kaydedildi. Tablet birkaç saniye içinde güncellenecek.";return true;
   }catch{MessageBox.Show(this,"Kısayollar kaydedilemedi.","USB Deck");return false;}
  }
 }
}
