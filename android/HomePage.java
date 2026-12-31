package local.usbses;

import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.util.Locale;

/**
 * The first page: what is playing, the sound and microphone, the computer's load and a few one-tap actions.
 * The bridge sends the media and computer state only while this page is open (VIEW:6).
 */
final class HomePage extends Page {
 private static final int[] COLORS={0xff5eead4,0xfff0abfc,0xffc4b5fd,0xff93c5fd,0xfffdba74}; // CPU, GPU, RAM, disk, network
 private static final int TILES=5,NETWORK=4;
 private static final Object PLACEHOLDER=new Object();
 private ImageView cover;private TextView app,title,artist,elapsed,length;private ProgressBar bar;private Button play;
 private final TextView[] values=new TextView[TILES],details=new TextView[TILES];
 private final ProgressBar[] meters=new ProgressBar[TILES];private final GradientDrawable[] fills=new GradientDrawable[TILES];

 HomePage(MainActivity activity){super(activity);}
 int id(){return MainActivity.HOME;}
 String title(){return "Ana sayfa";}
 String icon(){return "HOME";}
 int accent(){return 0xff5eead4;}

 void build(LinearLayout body,LinearLayout tools){
  // A phone stacks the same cards in one scrolling column.
  boolean phone=a.phone;LinearLayout column=body;
  if(phone){scroll=new ScrollView(a);scroll.setVerticalScrollBarEnabled(false);column=new LinearLayout(a);column.setOrientation(1);scroll.addView(column);body.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));}
  LinearLayout top=phone?a.band(column,0,164):a.band(body,1.5f,0);

  // Now playing: artwork, title, artist, progress and the three transport buttons.
  LinearLayout player=a.card(top,1.6f);player.setOrientation(LinearLayout.HORIZONTAL);player.setGravity(Gravity.CENTER_VERTICAL);
  cover=new ImageView(a);cover.setBackground(a.surface(MainActivity.BG));cover.setContentDescription("Albüm kapağı");player.addView(cover,new LinearLayout.LayoutParams(a.dp(phone?96:150),a.dp(phone?96:150)));
  LinearLayout info=new LinearLayout(a);info.setOrientation(1);info.setPadding(a.dp(phone?14:20),0,0,0);if(phone)player.setPadding(a.dp(14),a.dp(8),a.dp(14),a.dp(8));player.addView(info,new LinearLayout.LayoutParams(0,-2,1));
  app=a.text(info,12,MainActivity.MUTED,1);
  title=a.text(info,phone?17:22,Color.WHITE,1);title.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
  artist=a.text(info,phone?14:16,0xffcbd5e1,1);
  bar=new ProgressBar(a,null,android.R.attr.progressBarStyleHorizontal);bar.setMax(1000);LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-1,a.dp(6));bp.setMargins(0,a.dp(phone?6:12),0,a.dp(phone?2:4));info.addView(bar,bp);
  LinearLayout times=new LinearLayout(a);info.addView(times,new LinearLayout.LayoutParams(-1,-2));
  elapsed=a.label("",12);elapsed.setTextColor(MainActivity.MUTED);elapsed.setGravity(Gravity.LEFT);times.addView(elapsed,new LinearLayout.LayoutParams(0,-2,1));
  length=a.label("",12);length.setTextColor(MainActivity.MUTED);length.setGravity(Gravity.RIGHT);times.addView(length,new LinearLayout.LayoutParams(0,-2,1));
  LinearLayout controls=new LinearLayout(a);LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,a.dp(phone?50:62));cp.setMargins(-a.dp(5),a.dp(phone?4:8),-a.dp(5),0);info.addView(controls,cp);
  Button prev=a.button(controls,"","PREV",MainActivity.BG);play=a.button(controls,"","PLAY",MainActivity.BLUE);Button next=a.button(controls,"","NEXT",MainActivity.BG);
  a.symbol(prev,"PREV",24,true);a.symbol(next,"NEXT",24,true);prev.setContentDescription("Önceki parça");next.setContentDescription("Sonraki parça");play.setContentDescription("Oynat / duraklat");

  // Sound: level, − slider +, and the speaker and microphone switches.
  LinearLayout sound=a.card(phone?a.band(column,0,216):top,1);
  a.section(sound,"SES").setPadding(0,0,0,0);
  a.levelLabel=a.label("",30);a.levelLabel.setTypeface(null,Typeface.BOLD);a.levelLabel.setGravity(Gravity.LEFT);sound.addView(a.levelLabel);
  LinearLayout levels=new LinearLayout(a);levels.setGravity(Gravity.CENTER_VERTICAL);sound.addView(levels,new LinearLayout.LayoutParams(-1,0,1));
  Button down=a.iconButton(levels,"DOWN","DOWN",56,MainActivity.BG,"Sesi azalt");a.hold(down,"DOWN");a.audioButtons.add(down);
  a.volumeSlider(levels);
  Button up=a.iconButton(levels,"UP","UP",56,MainActivity.BG,"Sesi artır");a.hold(up,"UP");a.audioButtons.add(up);
  LinearLayout toggles=new LinearLayout(a);LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(-1,a.dp(62));tp.setMargins(-a.dp(5),0,-a.dp(5),0);sound.addView(toggles,tp);
  a.muteButton=a.button(toggles,"","MUTE",MainActivity.TILE);a.muteButton.setTextSize(phone?14:16);a.audioButtons.add(a.muteButton);
  a.micButton=a.button(toggles,"","MIC",MainActivity.TILE);a.micButton.setTextSize(phone?14:16);

  // Computer load: the bar turns amber above 75 % and red above 90 %.
  LinearLayout metrics=phone?a.band(column,0,108):a.band(body,1,0);String[] titles={"İŞLEMCİ","EKRAN KARTI","RAM","DİSK","AĞ"};
  for(int i=0;i<TILES;i++){
   if(phone&&i==3)metrics=a.band(column,0,108); // three, then two
   LinearLayout tile=a.card(metrics,1);tile.setGravity(Gravity.CENTER_VERTICAL);if(phone)tile.setPadding(a.dp(12),a.dp(8),a.dp(12),a.dp(8));
   TextView caption=a.label(titles[i],phone?11:13);caption.setSingleLine(true);caption.setTypeface(null,Typeface.BOLD);caption.setTextColor(COLORS[i]);caption.setGravity(Gravity.LEFT);tile.addView(caption);
   values[i]=a.label("—",phone?23:30);values[i].setSingleLine(true);values[i].setTypeface(null,Typeface.BOLD);values[i].setGravity(Gravity.LEFT);tile.addView(values[i]);
   meters[i]=meter(i);LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(-1,a.dp(6));mp.setMargins(0,a.dp(6),0,a.dp(6));tile.addView(meters[i],mp);
   details[i]=a.text(tile,phone?11:12,MainActivity.MUTED,1);
  }

  LinearLayout quick=phone?a.band(column,0,60):a.band(body,.62f,0);
  String[][] actions={{"Ekran alıntısı","SHOT"},{"Görev Yöneticisi","TASKMGR"},{"Bilgisayarı kilitle","LOCK"},{"Ses çıkışı","PAGE:"+MainActivity.SOUND}};
  for(String[] action:actions){if(phone&&quick.getChildCount()==2)quick=a.band(column,0,60);Button b=a.button(quick,action[0],action[1],MainActivity.TILE);b.setTextSize(phone?14:16);a.symbol(b,action[1],22,false);}
 }

 // A thin bar whose fill colour can change (Android 4.4 has no progress tint).
 private ProgressBar meter(int index){
  ProgressBar meter=new ProgressBar(a,null,android.R.attr.progressBarStyleHorizontal);meter.setMax(100);
  GradientDrawable track=new GradientDrawable();track.setColor(0xff2a3646);track.setCornerRadius(a.dp(3));
  GradientDrawable fill=new GradientDrawable();fill.setColor(COLORS[index]);fill.setCornerRadius(a.dp(3));fills[index]=fill;
  LayerDrawable layers=new LayerDrawable(new Drawable[]{track,new ClipDrawable(fill,Gravity.LEFT,ClipDrawable.HORIZONTAL)});
  layers.setId(0,android.R.id.background);layers.setId(1,android.R.id.progress);meter.setProgressDrawable(layers);return meter;
 }

 void refresh(){showMedia();showComputer();}
 void tick(){showMedia();showComputer();}

 private String clock(int seconds){int h=seconds/3600,m=seconds/60%60,s=seconds%60;return h>0?String.format(Locale.US,"%d:%02d:%02d",h,m,s):String.format(Locale.US,"%d:%02d",m,s);}
 // MB/s from the bridge; below 1 MB/s it reads better in KB/s.
 private String speed(double mb){return mb<1?Math.round(mb*1024)+" KB/sn":a.decimal(mb)+" MB/sn";}

 // The position moves forward between the bridge's updates (players report it only now and then).
 private void showMedia(){
  boolean has=a.connected&&a.media!=null,playing=has&&a.media.optBoolean("Playing");
  String name=has?a.media.optString("Title"):"";
  MainActivity.put(app,has?a.media.optString("App").toUpperCase(new Locale("tr","TR")):"");
  MainActivity.put(title,!a.connected?"Bilgisayar bağlantısı bekleniyor":!has?"Şu anda çalan bir şey yok":name.length()>0?name:"Bilinmeyen parça");
  MainActivity.put(artist,has?a.media.optString("Artist"):a.connected?"Bilgisayarda müzik veya video başlat":"");
  int duration=has?a.media.optInt("Duration",-1):-1;
  if(duration>0&&a.mediaPos>=0){
   double position=a.mediaPos+(playing?a.media.optDouble("Rate",1)*(SystemClock.elapsedRealtime()-a.mediaPosAt)/1000.0:0);
   position=Math.max(0,Math.min(duration,position));
   bar.setVisibility(View.VISIBLE);bar.setProgress((int)(position*1000/duration));MainActivity.put(elapsed,clock((int)position));MainActivity.put(length,clock(duration));
  }else{bar.setVisibility(View.INVISIBLE);MainActivity.put(elapsed,"");MainActivity.put(length,"");}
  a.symbol(play,playing?"PAUSE":"PLAY1",24,true);
  if(has&&a.mediaArt!=null){
   if(cover.getTag()!=a.mediaArt){float ratio=a.mediaArt.getWidth()/(float)a.mediaArt.getHeight();cover.setPadding(0,0,0,0);cover.setScaleType(ratio>.85f&&ratio<1.18f?ImageView.ScaleType.CENTER_CROP:ImageView.ScaleType.FIT_CENTER);cover.setImageBitmap(a.mediaArt);cover.setTag(a.mediaArt);}
  }else if(cover.getTag()!=PLACEHOLDER){
   int inset=a.dp(50);DeckSymbol note=new DeckSymbol("MUSIC");note.setAlpha(110);cover.setPadding(inset,inset,inset,inset);cover.setScaleType(ImageView.ScaleType.FIT_XY);cover.setImageDrawable(note);cover.setTag(PLACEHOLDER);
  }
 }

 private void showComputer(){
  boolean fresh=a.connected&&a.computer.optLong("SampleTime")>0&&SystemClock.elapsedRealtime()-a.computerReceived<8000;
  String[] keys={"Cpu","Gpu","Ram","Disk"};
  for(int i=0;i<TILES;i++){
   int value=-1;String shown="—",detail=!a.connected?"Bağlantı bekleniyor":"Veri bekleniyor…";
   if(fresh&&i<NETWORK){double raw=a.computer.optDouble(keys[i],-1);value=raw<0?-1:(int)Math.round(raw);if(value>=0)shown="%"+value;}
   if(fresh){
    if(i==0)detail=a.computer.optString("CpuName").trim().replaceAll("\\s+"," ");
    if(i==1){double memory=a.computer.optDouble("GpuMemory",-1);detail=value<0?"Kullanım okunamıyor":gpuName()+(memory>=0?" · "+a.decimal(memory)+" GB":"");}
    if(i==2)detail=a.decimal(a.computer.optDouble("RamUsed"))+" / "+a.decimal(a.computer.optDouble("RamTotal"))+" GB";
    if(i==3){double total=a.computer.optDouble("DiskTotal"),free=a.computer.optDouble("DiskFree");detail="Etkinlik"+(total>0?" · "+a.computer.optString("Drive").replace("\\","")+" %"+Math.round((total-free)*100/total)+" dolu":"");}
    if(i==NETWORK){double down=a.computer.optDouble("Download",-1),upload=a.computer.optDouble("Upload",-1);if(down>=0){shown=speed(down);detail="İndirme · Yükleme "+speed(Math.max(0,upload));}else detail="Ağ verisi alınamıyor";}
   }
   MainActivity.put(values[i],shown);MainActivity.put(details[i],detail);
   // Network has no natural 100 %, so its bar stays hidden.
   if(i==NETWORK){meters[i].setVisibility(View.INVISIBLE);continue;}
   int color=value>=90?0xfff87171:value>=75?0xfffbbf24:COLORS[i];
   fills[i].setColor(color);values[i].setTextColor(value>=75?color:Color.WHITE);
   meters[i].setProgress(Math.max(0,value));meters[i].setAlpha(value<0?.25f:1f);meters[i].invalidate();
  }
 }
 // "NVIDIA GeForce RTX 5070" reads as "RTX 5070" in a narrow tile; with several adapters, the last (usually the discrete one).
 private String gpuName(){
  String[] names=a.computer.optString("GpuName").split(" / ");String name=names[names.length-1];
  return name.replace("(TM)","").replace("(R)","").replace("NVIDIA ","").replace("GeForce ","").replace("AMD ","").trim().replaceAll("\\s+"," ");
 }
}
