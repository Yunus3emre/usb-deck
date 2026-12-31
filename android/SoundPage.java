package local.usbses;

import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.*;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import org.json.JSONObject;

/** Everything about sound on one page: the master volume and switches, the output device and each app's volume. */
final class SoundPage extends Page {
 private static class AppRow {LinearLayout view;ImageView icon;TextView name,level;SeekBar seek;Button mute;boolean touching;}
 private final LinkedHashMap<String,AppRow> rows=new LinkedHashMap<String,AppRow>();
 private final ArrayList<Button> outputButtons=new ArrayList<Button>();
 private String listed=""; // the apps and outputs the page was built with

 SoundPage(MainActivity activity){super(activity);}
 int id(){return MainActivity.SOUND;}
 String title(){return "Ses";}
 String icon(){return "SPEAKER";}
 int accent(){return 0xff7cc4ff;}

 void build(LinearLayout body,LinearLayout tools){
  rows.clear();outputButtons.clear();listed=lists();

  // Master volume with − and + (both can be held), and the speaker and microphone switches beside it.
  boolean phone=a.phone;LinearLayout top=a.band(body,0,phone?128:170);
  LinearLayout master=a.card(top,1.8f);
  LinearLayout heading=new LinearLayout(a);heading.setGravity(Gravity.CENTER_VERTICAL);master.addView(heading,new LinearLayout.LayoutParams(-1,-2));
  TextView caption=a.label("ANA SES",13);caption.setTypeface(null,Typeface.BOLD);caption.setTextColor(accent());caption.setGravity(Gravity.LEFT);heading.addView(caption,new LinearLayout.LayoutParams(0,-2,1));
  a.levelLabel=a.label("",32);a.levelLabel.setTypeface(null,Typeface.BOLD);a.levelLabel.setGravity(Gravity.RIGHT);heading.addView(a.levelLabel);
  LinearLayout levels=new LinearLayout(a);levels.setGravity(Gravity.CENTER_VERTICAL);master.addView(levels,new LinearLayout.LayoutParams(-1,0,1));
  Button down=a.iconButton(levels,"DOWN","DOWN",60,MainActivity.BG,"Sesi azalt");a.hold(down,"DOWN");a.audioButtons.add(down);
  a.volumeSlider(levels);
  Button up=a.iconButton(levels,"UP","UP",60,MainActivity.BG,"Sesi artır");a.hold(up,"UP");a.audioButtons.add(up);
  LinearLayout switches;if(phone)switches=a.band(body,0,58);else{switches=a.card(top,1);switches.setPadding(a.dp(12),a.dp(8),a.dp(12),a.dp(8));}
  a.muteButton=a.button(switches,"","MUTE",MainActivity.TILE);a.muteButton.setTextSize(phone?14:17);a.audioButtons.add(a.muteButton);
  a.micButton=a.button(switches,"","MIC",MainActivity.TILE);a.micButton.setTextSize(phone?14:17);

  // Output devices side by side; more than three scroll sideways.
  a.section(body,"ÇIKIŞ CİHAZI");
  if(a.outputs.length()==0){TextView none=a.label(a.connected?"Kullanılabilir ses çıkışı yok.":"Ses çıkışları için bilgisayar bağlantısını bekle.",16);none.setTextColor(MainActivity.MUTED);none.setPadding(0,a.dp(10),0,a.dp(10));body.addView(none);}
  else{
   LinearLayout strip=new LinearLayout(a);boolean wide=a.outputs.length()>(phone?1:3);
   if(wide){HorizontalScrollView side=new HorizontalScrollView(a);side.setHorizontalScrollBarEnabled(false);side.addView(strip);body.addView(side,new LinearLayout.LayoutParams(-1,a.dp(70)));}
   else body.addView(strip,new LinearLayout.LayoutParams(-1,a.dp(70)));
   for(int i=0;i<a.outputs.length();i++){
    JSONObject device=a.outputs.optJSONObject(i);if(device==null)continue;
    Button b=a.button(strip,device.optString("Name"),"OUTPUT:"+device.optString("Id"),MainActivity.TILE);b.setTextSize(phone?14:16);b.setSingleLine(true);b.setEllipsize(TextUtils.TruncateAt.END);b.setPadding(a.dp(16),0,a.dp(16),0);a.symbol(b,"OUTPUT",22,false);
    if(wide){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(a.dp(phone?240:320),-1);p.setMargins(a.dp(5),0,a.dp(5),0);b.setLayoutParams(p);}
    outputButtons.add(b);
   }
  }

  // Each app that has opened a sound session: name, slider, level and a mute switch on one line.
  a.section(body,"UYGULAMALAR");
  scroll=new ScrollView(a);LinearLayout list=new LinearLayout(a);list.setOrientation(1);scroll.addView(list);body.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
  if(a.apps.length()==0){TextView empty=a.label(a.connected?"Henüz ses çıkaran uygulama yok.\nBilgisayarda müzik veya video başlat.":"Uygulamaları görmek için bilgisayar bağlantısını bekle.",18);empty.setTextColor(MainActivity.MUTED);empty.setPadding(0,a.dp(40),0,0);list.addView(empty);}
  for(int i=0;i<a.apps.length();i++){
   JSONObject app=a.apps.optJSONObject(i);if(app==null)continue;
   final String id=app.optString("Id");final AppRow r=new AppRow();
   r.view=new LinearLayout(a);r.view.setGravity(Gravity.CENTER_VERTICAL);r.view.setPadding(a.dp(phone?14:18),0,a.dp(8),0);r.view.setBackground(a.surface(MainActivity.TILE));
   LinearLayout.LayoutParams card=new LinearLayout.LayoutParams(-1,a.dp(phone?112:74));card.setMargins(a.dp(5),a.dp(4),a.dp(5),a.dp(6));list.addView(r.view,card);
   // On a phone the slider gets a line of its own below the name.
   LinearLayout line=r.view;if(phone){r.view.setOrientation(1);line=new LinearLayout(a);line.setGravity(Gravity.CENTER_VERTICAL);r.view.addView(line,new LinearLayout.LayoutParams(-1,-2));}
   // The program's own icon arrives from the bridge shortly after the list; a speaker stands in until then.
   r.icon=new ImageView(a);r.icon.setScaleType(ImageView.ScaleType.FIT_CENTER);LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(a.dp(phone?32:40),a.dp(phone?32:40));ip.setMargins(0,0,a.dp(phone?12:16),0);line.addView(r.icon,ip);
   r.name=a.label("",phone?16:18);r.name.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL);r.name.setSingleLine(true);r.name.setEllipsize(TextUtils.TruncateAt.END);line.addView(r.name,phone?new LinearLayout.LayoutParams(0,-2,1):new LinearLayout.LayoutParams(a.dp(240),-2));
   r.seek=new SeekBar(a);r.seek.setMax(100);r.seek.setContentDescription(app.optString("Name")+" ses seviyesi");r.view.addView(r.seek,phone?new LinearLayout.LayoutParams(-1,a.dp(46)):new LinearLayout.LayoutParams(0,a.dp(56),1));
   r.level=a.label("",phone?15:17);r.level.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);line.addView(r.level,new LinearLayout.LayoutParams(a.dp(64),-2));
   r.mute=a.iconButton(line,"APPMUTE:"+id,"SPEAKER",phone?48:58,MainActivity.BG,app.optString("Name")+" sesini kapat veya aç");
   LinearLayout.LayoutParams mp=(LinearLayout.LayoutParams)r.mute.getLayoutParams();mp.setMargins(a.dp(12),0,0,0);
   r.seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
    public void onStartTrackingTouch(SeekBar s){r.touching=true;}
    public void onProgressChanged(SeekBar s,int value,boolean user){if(user)r.level.setText("%"+value);}
    public void onStopTrackingTouch(SeekBar s){a.send("APPSET:"+id+":"+s.getProgress());r.touching=false;}
   });
   rows.put(id,r);
  }
 }

 private String lists(){return a.signature(a.apps)+"#"+a.signature(a.outputs);}

 void refresh(){
  for(Button b:outputButtons){
   JSONObject d=a.find(a.outputs,((String)b.getTag()).substring(7));boolean ok=a.connected&&d!=null,selected=ok&&d.optBoolean("Selected");
   b.setEnabled(ok);b.setAlpha(ok?1f:.4f);a.paint(b,selected?MainActivity.BLUE:MainActivity.TILE);a.symbol(b,selected?"CHECK":"OUTPUT",22,false);
  }
  for(Map.Entry<String,AppRow> entry:rows.entrySet()){
   AppRow r=entry.getValue();JSONObject app=a.find(a.apps,entry.getKey());boolean ok=a.connected&&app!=null;
   r.seek.setEnabled(ok);r.mute.setEnabled(ok);r.view.setAlpha(ok?1f:.4f);if(app==null)continue;
   boolean muted=app.optBoolean("Muted");
   MainActivity.put(r.name,app.optString("Name"));
   android.graphics.Bitmap icon=a.programIcon(app.optString("Icon"));
   if(icon!=null){if(r.icon.getTag()!=icon){r.icon.setPadding(0,0,0,0);r.icon.setImageBitmap(icon);r.icon.setTag(icon);}}
   else if(r.icon.getTag()==null){int pad=a.dp(6);r.icon.setPadding(pad,pad,pad,pad);r.icon.setImageDrawable(new DeckSymbol("SPEAKER").color(MainActivity.MUTED));r.icon.setTag("placeholder");}
   if(!r.touching){MainActivity.put(r.level,muted?"Kapalı":"%"+app.optInt("Volume"));r.seek.setProgress(app.optInt("Volume"));}
   a.paint(r.mute,muted?MainActivity.RED:MainActivity.BG);a.symbol(r.mute,muted?"MUTED":"SPEAKER",22,true);
  }
 }

 boolean outdated(boolean wasConnected,boolean launchersChanged){
  if(!wasConnected)return true;
  if(a.dragging)return false;
  for(AppRow r:rows.values())if(r.touching)return false;
  return !listed.equals(lists());
 }
}
