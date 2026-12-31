package local.usbses;

import android.text.SpannableString;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.Gravity;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Recent text copied on the computer; tapping one pastes it into the active text field there.
 * Pinned items stay on top (and on the computer across restarts). Text that looks like a password, a key or a
 * card number is hidden: the bridge sends no preview for it, so it only ever appears on the computer.
 * Previews are sent only while this page is open and are dropped from memory when it closes.
 */
final class ClipboardPage extends Page {
 private String listed="";

 ClipboardPage(MainActivity activity){super(activity);}
 int id(){return MainActivity.CLIPS;}
 String title(){return "Pano";}
 String icon(){return "PASTE";}
 int accent(){return 0xfffdba74;}

 private String signature(){StringBuilder s=new StringBuilder(a.historyStatus);for(int i=0;i<a.clips.length();i++){JSONObject c=a.clips.optJSONObject(i);if(c!=null)s.append(c.optString("Id")).append(c.optBoolean("Pinned")?'P':'-').append(c.optBoolean("Hidden")?'H':'-');}return s.toString();}

 private static String reason(String kind){
  if(kind.equals("password"))return "parola olabilir";
  if(kind.equals("secret"))return "parola veya anahtar içeriyor";
  if(kind.equals("key"))return "gizli anahtar";
  if(kind.equals("card"))return "kart numarası";
  return "sen gizledin";
 }

 void build(LinearLayout body,LinearLayout tools){
  listed=signature();
  String hint=!a.connected?"Bilgisayar bağlantısı bekleniyor":a.historyStatus.equals("loading")?"Windows pano geçmişi yükleniyor…":a.historyStatus.equals("enabled")?"Önce bilgisayarda yazı alanına tıkla, sonra buradaki metne dokun":"Windows geçmişine erişilemiyor · Yardımcı açıkken kopyaladığın metinler görünür";
  TextView caption=a.text(body,a.phone?13:14,MainActivity.MUTED,a.phone?2:1);caption.setText(hint);caption.setPadding(a.dp(6),0,0,a.dp(4));
  scroll=new ScrollView(a);LinearLayout list=new LinearLayout(a);list.setOrientation(1);scroll.addView(list);body.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
  if(a.clips.length()==0){TextView empty=a.label("Kopyaladığın metinler burada görünecek.\nBilgisayarda bir metin seçip Ctrl + C yap.",19);empty.setTextColor(MainActivity.MUTED);empty.setPadding(0,a.dp(60),0,0);list.addView(empty);return;}
  // The bridge lists pinned items first.
  int pinned=0;for(int i=0;i<a.clips.length();i++){JSONObject c=a.clips.optJSONObject(i);if(c!=null&&c.optBoolean("Pinned"))pinned++;}
  if(pinned>0)a.section(list,"SABİTLENENLER");
  for(int i=0;i<a.clips.length();i++){
   JSONObject c=a.clips.optJSONObject(i);if(c==null)continue;
   if(i==pinned)a.section(list,pinned>0?"SON KOPYALANANLAR":"SON "+a.clips.length()+" METİN");
   row(list,c,i);
  }
 }

 private void row(LinearLayout list,JSONObject c,int index){
  String id=c.optString("Id");boolean pinned=c.optBoolean("Pinned"),hidden=c.optBoolean("Hidden");int length=c.optInt("Length");
  LinearLayout row=new LinearLayout(a);row.setGravity(Gravity.CENTER_VERTICAL);LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,a.dp(84));rp.setMargins(0,0,0,a.dp(8));list.addView(row,rp);
  int size=a.phone?44:64;
  Button paste=a.button(row,"","CLIP:"+id,pinned?MainActivity.tint(accent()):MainActivity.TILE);a.symbol(paste,hidden?"LOCK":"PASTE",22,false);
  paste.setTextSize(a.phone?14:16);paste.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL);int side=a.dp(a.phone?12:18);paste.setPadding(side,a.dp(4),side,a.dp(4));paste.setMaxLines(2);paste.setEllipsize(TextUtils.TruncateAt.END);
  if(hidden){
   // "Gizli metin" and, smaller and muted, why it is hidden and how long it is.
   String head="Gizli metin",detail=reason(c.optString("Kind"))+" · "+length+" karakter";SpannableString s=new SpannableString(head+"\n"+detail);
   s.setSpan(new RelativeSizeSpan(.8f),head.length()+1,s.length(),0);s.setSpan(new ForegroundColorSpan(MainActivity.MUTED),head.length()+1,s.length(),0);paste.setText(s);
   paste.setContentDescription("Gizli pano kaydı "+(index+1)+" · yapıştır");
  }else{paste.setText(c.optString("Preview"));paste.setContentDescription("Pano kaydı "+(index+1)+", "+length+" karakter · yapıştır");}
  Button pin=a.iconButton(row,"CLIPPIN:"+id,"PIN",size,pinned?MainActivity.tint(accent()):MainActivity.BG,pinned?"Sabitlemeyi kaldır":"Sabitle");
  if(pinned)((DeckSymbol)pin.getCompoundDrawables()[1]).color(accent());
  Button eye=a.iconButton(row,"CLIPHIDE:"+id,hidden?"EYE":"EYE_OFF",size,MainActivity.BG,hidden?"Metni göster":"Metni gizle");
  Button remove=a.iconButton(row,"CLIPREMOVE:"+id,"TRASH",size,MainActivity.BG,"Pano kaydını kaldır");
  for(Button b:new Button[]{pin,eye,remove})((LinearLayout.LayoutParams)b.getLayoutParams()).setMargins(a.dp(a.phone?4:8),0,b==remove?a.dp(a.phone?2:5):0,0);
 }

 boolean outdated(boolean wasConnected,boolean launchersChanged){return !wasConnected||!listed.equals(signature());}
 void leave(){a.clips=new JSONArray();listed="";}
}
