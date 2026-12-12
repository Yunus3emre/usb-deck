using System;
using System.Collections.Generic;
using System.Drawing;
using System.IO;
using System.Linq;
using System.Runtime.InteropServices;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading;
using System.Web.Script.Serialization;
using System.Windows.Forms;

namespace UsbDeck {
 public class AppEntry {public string Id;public string Name;public string Path;public string Icon;}
 public class AppConfiguration {public int Version=1;public List<AppEntry> Apps=new List<AppEntry>();}
 public class AppEditor:Form {
  readonly string configPath=System.IO.Path.Combine(AppDomain.CurrentDomain.BaseDirectory,"Applications.json");
  List<AppEntry> entries=new List<AppEntry>();ListView list=new ListView();ImageList images=new ImageList();TextBox nameBox=new TextBox();Label status=new Label();bool dirty=false;
  // "Uygulamalar.exe" edits the tablet's apps; "Uygulamalar.exe /kisayollar" its key shortcuts and macros (HotkeyEditor).
  [STAThread] public static void Main(string[] args){
   Application.EnableVisualStyles();Application.SetCompatibleTextRenderingDefault(false);
   bool hotkeys=args.Any(a=>String.Equals(a,"/kisayollar",StringComparison.OrdinalIgnoreCase));
   using(var mutex=new Mutex(false,hotkeys?"Local\\UsbDeckHotkeyEditor":"Local\\UsbDeckAppEditor")){bool owned;try{owned=mutex.WaitOne(0);}catch(AbandonedMutexException){owned=true;}if(!owned){MessageBox.Show(hotkeys?"Kısayol düzenleyicisi zaten açık.":"Uygulama düzenleyicisi zaten açık.","USB Deck");return;}
    try{Application.Run(hotkeys?(Form)new HotkeyEditor():new AppEditor());}catch(Exception e){MessageBox.Show("Düzenleyici açılamadı: "+e.Message,"USB Deck");}finally{mutex.ReleaseMutex();}
   }
  }
  public AppEditor(){
   Text="USB Deck — Uygulamalar";ClientSize=new Size(800,530);StartPosition=FormStartPosition.CenterScreen;FormBorderStyle=FormBorderStyle.FixedDialog;MaximizeBox=false;Font=new Font("Segoe UI",10);
   var intro=new Label{Text="Ekle ile masaüstü / Başlat menüsü kısayolunu veya .exe dosyasını seç.",AutoSize=false};intro.SetBounds(20,16,760,30);Controls.Add(intro);
   list.SetBounds(20,55,760,285);list.View=View.Details;list.FullRowSelect=true;list.MultiSelect=false;list.HideSelection=false;list.Columns.Add("Uygulama",220);list.Columns.Add("Kısayol / Dosya",510);
   images.ImageSize=new Size(32,32);images.ColorDepth=ColorDepth.Depth32Bit;list.SmallImageList=images;Controls.Add(list);
   var nameLabel=new Label{Text="Tablette görünen ad:"};nameLabel.SetBounds(20,357,175,25);Controls.Add(nameLabel);nameBox.SetBounds(195,351,350,30);nameBox.MaxLength=60;Controls.Add(nameBox);
   AddButton("Adı uygula",555,349,110,delegate{int i=Selected();if(i>=0&&!String.IsNullOrWhiteSpace(nameBox.Text)){entries[i].Name=nameBox.Text.Trim();Changed("Ad değişti. Kaydet ile uygula.");RefreshList(i);}});
   AddButton("Ekle…",20,395,110,AddApps);AddButton("Kaldır",140,395,100,delegate{int i=Selected();if(i>=0){entries.RemoveAt(i);Changed("Listeden kaldırıldı; uygulama bilgisayardan silinmez. Kaydet ile uygula.");RefreshList(Math.Min(i,entries.Count-1));}});
   AddButton("Yukarı",250,395,95,delegate{Move(-1);});AddButton("Aşağı",355,395,95,delegate{Move(1);});AddButton("İkon seç…",460,395,115,ChooseIcon);AddButton("Otomatik ikon",585,395,155,delegate{int i=Selected();if(i>=0){try{entries[i].Icon=IconFor(entries[i].Path);Changed("İkon güncellendi. Kaydet ile uygula.");RefreshList(i);}catch{MessageBox.Show(this,"İkon okunamadı.");}}});
   status.Text="Kaydet dediğinde tablet listesi otomatik güncellenir.";status.SetBounds(20,439,760,30);Controls.Add(status);
   AddButton("Kaydet",535,482,115,delegate{Save();});AddButton("Kapat",665,482,115,delegate{Close();});
   list.SelectedIndexChanged+=delegate{int i=Selected();nameBox.Text=i>=0?entries[i].Name:"";};
   if(File.Exists(configPath)){var data=new JavaScriptSerializer{MaxJsonLength=4194304}.Deserialize<AppConfiguration>(File.ReadAllText(configPath,Encoding.UTF8));if(data!=null&&data.Apps!=null)entries=data.Apps;}
   RefreshList(-1);
   FormClosing+=delegate(object sender,FormClosingEventArgs e){if(dirty){var result=MessageBox.Show(this,"Değişiklikler kaydedilsin mi?","USB Deck",MessageBoxButtons.YesNoCancel,MessageBoxIcon.Question);if(result==DialogResult.Cancel||(result==DialogResult.Yes&&!Save()))e.Cancel=true;}};
  }
  void AddButton(string name,int x,int y,int width,Action action){var button=new Button{Text=name};button.SetBounds(x,y,width,34);button.Click+=delegate{action();};Controls.Add(button);}
  int Selected(){return list.SelectedIndices.Count==0?-1:list.SelectedIndices[0];}
  void Changed(string message){dirty=true;status.Text=message;}
  void RefreshList(int selected){list.BeginUpdate();list.Items.Clear();images.Images.Clear();for(int i=0;i<entries.Count;i++){AppEntry e=entries[i];var row=new ListViewItem(e.Name);row.SubItems.Add(e.Path);try{using(var stream=new MemoryStream(Convert.FromBase64String(e.Icon)))using(var image=Image.FromStream(stream)){images.Images.Add(new Bitmap(image));row.ImageIndex=images.Images.Count-1;}}catch{}list.Items.Add(row);}if(selected>=0&&selected<list.Items.Count){list.Items[selected].Selected=true;list.Items[selected].EnsureVisible();}list.EndUpdate();}
  void Move(int direction){int i=Selected(),target=i+direction;if(i<0||target<0||target>=entries.Count)return;var entry=entries[i];entries.RemoveAt(i);entries.Insert(target,entry);Changed("Sıra değişti. Kaydet ile uygula.");RefreshList(target);}
  void AddApps(){using(var dialog=new OpenFileDialog{Title="Uygulama veya oyun kısayolunu seç",Filter="Uygulama / Kısayol (*.lnk;*.url;*.exe)|*.lnk;*.url;*.exe",DereferenceLinks=false,Multiselect=true,InitialDirectory=Environment.GetFolderPath(Environment.SpecialFolder.Desktop)}){if(dialog.ShowDialog(this)!=DialogResult.OK)return;foreach(string path in dialog.FileNames){if(entries.Count>=48){MessageBox.Show(this,"En fazla 48 uygulama eklenebilir.");break;}if(entries.Any(e=>String.Equals(e.Path,path,StringComparison.OrdinalIgnoreCase)))continue;string extension=System.IO.Path.GetExtension(path).ToLowerInvariant();if(extension!=".exe"&&extension!=".lnk"&&extension!=".url"){MessageBox.Show(this,"Yalnızca .exe, .lnk veya .url dosyaları eklenebilir:\n"+System.IO.Path.GetFileName(path));continue;}try{string name=System.IO.Path.GetFileNameWithoutExtension(path);entries.Add(new AppEntry{Id=Guid.NewGuid().ToString("N"),Name=name.Length>60?name.Substring(0,60):name,Path=path,Icon=IconFor(path)});Changed("Eklendi. Kaydet dediğinde tablette görünecek.");}catch{MessageBox.Show(this,"Bu kısayol okunamadı.");}}RefreshList(entries.Count-1);}}
  void ChooseIcon(){int i=Selected();if(i<0)return;using(var dialog=new OpenFileDialog{Title="İkon seç",Filter="İkon (*.png;*.ico)|*.png;*.ico"}){if(dialog.ShowDialog(this)!=DialogResult.OK)return;try{entries[i].Icon=IconFor(dialog.FileName);Changed("İkon değişti. Kaydet ile uygula.");RefreshList(i);}catch{MessageBox.Show(this,"İkon okunamadı.");}}}
  bool Save(){try{var config=new AppConfiguration{Apps=entries};string json=new JavaScriptSerializer{MaxJsonLength=4194304}.Serialize(config);string temp=configPath+".tmp";File.WriteAllText(temp,json,new UTF8Encoding(false));if(File.Exists(configPath))File.Replace(temp,configPath,null);else File.Move(temp,configPath);dirty=false;status.Text="Kaydedildi. Tablet birkaç saniye içinde güncellenecek.";return true;}catch{MessageBox.Show(this,"Liste kaydedilemedi.");return false;}}
  public static string IconFor(string path){string iconPath=path;int index=0;if(System.IO.Path.GetExtension(path).Equals(".lnk",StringComparison.OrdinalIgnoreCase)){object shell=null,link=null;try{shell=Activator.CreateInstance(Type.GetTypeFromProgID("WScript.Shell"));dynamic sh=shell;link=sh.CreateShortcut(path);dynamic shortcut=link;iconPath=(string)shortcut.TargetPath;string location=(string)shortcut.IconLocation;var m=Regex.Match(location,@"^(.*),(-?\d+)$");if(m.Success&&m.Groups[1].Value.Length>0){iconPath=m.Groups[1].Value.Trim('"');index=Int32.Parse(m.Groups[2].Value);}}finally{if(link!=null)Marshal.ReleaseComObject(link);if(shell!=null)Marshal.ReleaseComObject(shell);}}else if(System.IO.Path.GetExtension(path).Equals(".url",StringComparison.OrdinalIgnoreCase)){foreach(string line in File.ReadAllLines(path)){if(line.StartsWith("IconFile=",StringComparison.OrdinalIgnoreCase))iconPath=line.Substring(9);if(line.StartsWith("IconIndex=",StringComparison.OrdinalIgnoreCase))Int32.TryParse(line.Substring(10),out index);}}return AppIcons.Read(Environment.ExpandEnvironmentVariables(iconPath),index);}
  protected override void Dispose(bool disposing){if(disposing)images.Dispose();base.Dispose(disposing);}
 }
}
