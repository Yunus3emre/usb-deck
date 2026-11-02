package local.usbses;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.os.Handler;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.util.Base64;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.MotionEvent;
import android.view.WindowManager;
import android.widget.*;
import java.net.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.ArrayBlockingQueue;
import org.json.*;

public class MainActivity extends Activity {
 private static final int BG=0xff10161f, TILE=0xff1c2735, BLUE=0xff244666, GREEN=0xff82cfb0, RED=0xff63343f, ACCENT=0xff9accff, MUTED=0xff9aaabb;
 private volatile boolean running=true,connected=false;
 private volatile ServerSocket server;
 private volatile Socket client;
 private final Handler handler=new Handler();
 private final ArrayBlockingQueue<String> commands=new ArrayBlockingQueue<String>(16);
 private final ArrayList<Button> actionButtons=new ArrayList<Button>();
 private final ArrayList<Button> audioButtons=new ArrayList<Button>();
 private TextView status,levelLabel,foot,pageTitle;
 private LinearLayout body,pageTools;
 private Button muteButton,micButton;
 private View[] tabs=new View[9];private TextView[] tabLabels=new TextView[9];
 private SeekBar slider;
 private volatile int page=0;
 private int volume=-1,mute=-1,mic=-1;
 private boolean dragging=false,suppressClick=false;
 private Runnable repeat;
 private String lastState="";
 private Toast toast;
 private JSONArray apps=new JSONArray(),outputs=new JSONArray();
 private JSONArray launchers=new JSONArray();
 private final HashMap<String,Bitmap> appIcons=new HashMap<String,Bitmap>();
 private JSONArray clips=new JSONArray();
 private String historyStatus="loading",clipSignature="";
 private int lastPasteAck=0;
 private final LinkedHashMap<String,AppRow> appRows=new LinkedHashMap<String,AppRow>();
 private final ArrayList<Favorite> favorites=new ArrayList<Favorite>();
 private String listSignature="",focusApp="";
 private int lastError=0;
 private ScrollView mixerScroll;
 private JSONObject computer=new JSONObject();private long computerReceived;
 private TextView[] metricValues=new TextView[4],metricDetails=new TextView[4];
 private ProgressBar[] metricBars=new ProgressBar[4];private TextView computerClock;
 private static class Favorite {String key,name;Favorite(String k,String n){key=k;name=n;}}
 private static class AppRow {LinearLayout view;TextView title;SeekBar seek;Button mute;boolean touching;}

 public void onCreate(Bundle state){
  super.onCreate(state);
  getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
  page=getPreferences(0).getInt("page",0);
  if(page<0||page>8)page=0;loadFavorites();
  LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setPadding(dp(24),dp(12),dp(24),dp(12));root.setBackgroundColor(BG);
  LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);
  LinearLayout identity=new LinearLayout(this);identity.setOrientation(1);identity.setPadding(dp(6),0,0,dp(12));
  TextView title=label("USB DECK",11);title.setTextColor(MUTED);title.setGravity(Gravity.LEFT);identity.addView(title);
  pageTitle=label("",27);pageTitle.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));pageTitle.setGravity(Gravity.LEFT);identity.addView(pageTitle);
  header.addView(identity,new LinearLayout.LayoutParams(0,-2,1));
  pageTools=new LinearLayout(this);pageTools.setGravity(Gravity.CENTER_VERTICAL);header.addView(pageTools);
  status=label("Bağlantı bekleniyor",12);status.setPadding(dp(14),dp(8),dp(14),dp(8));status.setBackground(surface(TILE));header.addView(status);root.addView(header);
  LinearLayout nav=new LinearLayout(this);nav.setPadding(0,dp(10),0,0);
  String[] names={"Ses","Medya","Kısayollar","Uygulamalar","Mikser","Çıkış","Favoriler","Pano","Durum"};
  int[] tabOrder={6,0,1,2,3,4,5,7,8};
  for(int i:tabOrder){
   final int selected=i;FrameLayout tab=new FrameLayout(this);tab.setBackground(surface(TILE));
   ImageView icon=new ImageView(this);String[] pageIcons={"SPEAKER","PLAY","COPY","GRID","MIXER","OUTPUT","STAR","PASTE","MONITOR"};icon.setImageDrawable(new DeckSymbol(pageIcons[i]));FrameLayout.LayoutParams ip=new FrameLayout.LayoutParams(dp(21),dp(21),Gravity.TOP|Gravity.CENTER_HORIZONTAL);ip.topMargin=dp(12);tab.addView(icon,ip);
   TextView tabLabel=label(names[i],12);tabLabel.setTextColor(MUTED);FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-1,dp(20),Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);lp.bottomMargin=dp(7);tab.addView(tabLabel,lp);
   LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(68),1);p.setMargins(dp(3),0,dp(3),0);nav.addView(tab,p);tabs[i]=tab;tabLabels[i]=tabLabel;tab.setContentDescription(names[i]);
   tab.setOnClickListener(new View.OnClickListener(){public void onClick(View v){page=selected;getPreferences(0).edit().putInt("page",page).apply();showPage();}});
  }
  body=new LinearLayout(this);body.setOrientation(1);root.addView(body,new LinearLayout.LayoutParams(-1,0,1));
  foot=label("",12);foot.setTextColor(0xff94a3b8);foot.setPadding(dp(8),dp(10),dp(8),0);root.addView(foot);
  root.addView(nav);
  setContentView(root);showPage();
  handler.postDelayed(new Runnable(){public void run(){if(!running)return;if(page==8)refreshComputer();handler.postDelayed(this,1000);}},1000);
  new Thread(new Runnable(){public void run(){serve();}},"usb-deck").start();
 }
 private int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
 // Canvas strokes work on Android 4.4 without relying on emoji fonts or vector resources.
 private void symbol(Button b,String key,int size,boolean top){
  String kind=key.split(":")[0];
  if(key.startsWith("PAGE:")){String[] pages={"SPEAKER","PLAY","COPY","GRID","MIXER","OUTPUT","STAR","PASTE","MONITOR"};int n=Integer.parseInt(key.substring(5));kind=pages[n];}
  if(kind.equals("APP"))kind="MIXER";
  if(kind.equals("CLIP"))kind="PASTE";
  if(kind.equals("CLIPREMOVE"))kind="TRASH";
  if(kind.equals("EDITAPPS"))kind="EDIT";
  if(kind.equals("LAUNCH"))return;
  String marker=kind+":"+size+":"+top;
  if(marker.equals(b.getTag(0x7f010001)))return;
  b.setTag(0x7f010001,marker);
  android.graphics.drawable.Drawable d=new DeckSymbol(kind);d.setBounds(0,0,dp(size),dp(size));
  b.setCompoundDrawables(top?null:d,top?d:null,null,null);b.setCompoundDrawablePadding(dp(top?8:10));
 }
 private static class DeckSymbol extends android.graphics.drawable.Drawable {
  final String kind;final android.graphics.Paint p=new android.graphics.Paint(3);android.graphics.Canvas c;
  DeckSymbol(String k){kind=k;p.setColor(Color.WHITE);p.setStyle(android.graphics.Paint.Style.STROKE);p.setStrokeWidth(1.8f);p.setStrokeCap(android.graphics.Paint.Cap.ROUND);p.setStrokeJoin(android.graphics.Paint.Join.ROUND);}
  void line(float... xy){android.graphics.Path path=new android.graphics.Path();path.moveTo(xy[0],xy[1]);for(int i=2;i<xy.length;i+=2)path.lineTo(xy[i],xy[i+1]);c.drawPath(path,p);}
  void rect(float l,float t,float r,float b){c.drawRect(l,t,r,b,p);}
  public void draw(android.graphics.Canvas canvas){c=canvas;int save=c.save();c.translate(getBounds().left,getBounds().top);c.scale(getBounds().width()/24f,getBounds().height()/24f);
   if(kind.equals("UP")||kind.equals("DOWN")||kind.equals("MUTE")||kind.equals("MUTED")||kind.equals("SPEAKER")){
    line(3,9,7,9,12,5,12,19,7,15,3,15,3,9);
    if(kind.equals("MUTE")||kind.equals("MUTED")){line(16,9,22,15);line(22,9,16,15);}else if(kind.equals("UP")||kind.equals("DOWN")){line(16,12,22,12);if(kind.equals("UP"))line(19,9,19,15);}else{c.drawArc(new android.graphics.RectF(7,4,21,20),-55,110,false,p);}
   }else if(kind.equals("MIC")||kind.equals("MIC_OFF")){
    c.drawRoundRect(new android.graphics.RectF(9,3,15,14),3,3,p);c.drawArc(new android.graphics.RectF(6,6,18,18),0,180,false,p);line(12,18,12,22);line(8,22,16,22);if(kind.equals("MIC_OFF"))line(3,3,21,21);
   }else if(kind.equals("PLAY")){line(4,4,4,20,14,12,4,4);line(18,5,18,19);line(22,5,22,19);
   }else if(kind.equals("PREV")||kind.equals("NEXT")){if(kind.equals("PREV")){c.translate(24,0);c.scale(-1,1);}line(4,5,4,19,17,12,4,5);line(20,5,20,19);
   }else if(kind.equals("COPY")){rect(8,8,21,21);line(16,4,3,4,3,16);
   }else if(kind.equals("PASTE")){rect(5,5,19,22);rect(9,2,15,7);line(9,12,15,12);line(9,16,15,16);
   }else if(kind.equals("UNDO")){line(8,3,3,8,8,13);line(3,8,15,8);c.drawArc(new android.graphics.RectF(9,8,21,20),-90,180,false,p);line(15,20,10,20);
   }else if(kind.equals("SHOT")){line(3,8,3,3,8,3);line(16,3,21,3,21,8);line(21,16,21,21,16,21);line(8,21,3,21,3,16);c.drawCircle(12,12,4,p);
   }else if(kind.equals("MIXER")){for(int i=0;i<3;i++){int x=5+i*7,y=i==1?15:8;line(x,3,x,y-3);line(x,y+3,x,21);rect(x-2,y-3,x+2,y+3);}
   }else if(kind.equals("OUTPUT")){c.drawArc(new android.graphics.RectF(3,3,21,21),180,180,false,p);rect(3,12,7,21);rect(17,12,21,21);
   }else if(kind.equals("STAR")){android.graphics.Path star=new android.graphics.Path();for(int i=0;i<10;i++){double a=Math.PI*i/5-Math.PI/2;float r=i%2==0?10:4.5f,x=12+(float)Math.cos(a)*r,y=12+(float)Math.sin(a)*r;if(i==0)star.moveTo(x,y);else star.lineTo(x,y);}star.close();c.drawPath(star,p);
   }else if(kind.equals("EDIT")){line(4,16,16,4,20,8,8,20,3,21,4,16);line(13,7,17,11);
   }else if(kind.equals("MONITOR")){rect(2,3,22,17);line(12,17,12,22);line(7,22,17,22);line(5,13,8,10,11,12,16,6,19,8);
   }else if(kind.equals("TRASH")){line(3,6,21,6);line(9,3,15,3);line(6,6,7,21,17,21,18,6);line(10,10,10,17);line(14,10,14,17);
   }else {rect(3,3,9,9);rect(15,3,21,9);rect(3,15,9,21);rect(15,15,21,21);}
   c.restoreToCount(save);
  }
  public void setAlpha(int a){p.setAlpha(a);invalidateSelf();}public void setColorFilter(android.graphics.ColorFilter f){p.setColorFilter(f);invalidateSelf();}public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
 }
 private TextView label(String text,int size){TextView t=new TextView(this);t.setText(text);t.setTextSize(size);t.setTextColor(Color.WHITE);t.setGravity(Gravity.CENTER);return t;}
 private GradientDrawable surface(int color){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(14));d.setStroke(dp(1),color==BLUE?0xff3c6387:0xff2c3949);return d;}
 private void centerButtonIcon(final Button b,int sizeDp){b.setGravity(Gravity.CENTER);}
 // Draw icon and label as one centered group; Android 4.4 pins top compound icons to the edge.
 private class DeckButton extends Button {
  private android.text.StaticLayout cachedLayout;private String cachedText="";private int cachedWidth;private float cachedSize;
  DeckButton(android.content.Context context){super(context);setAllCaps(false);setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));}
  @Override protected void onDraw(android.graphics.Canvas canvas){
   android.graphics.drawable.Drawable icon=getCompoundDrawables()[1];
   if(icon==null){super.onDraw(canvas);if(isPressed())canvas.drawColor(0x157faeff);return;}
   int width=Math.max(1,getWidth()-dp(28));android.text.TextPaint paint=getPaint();paint.setColor(getCurrentTextColor());
   String content=getText().toString();if(cachedLayout==null||cachedWidth!=width||cachedSize!=paint.getTextSize()||!content.equals(cachedText)){cachedText=content;cachedWidth=width;cachedSize=paint.getTextSize();android.text.SpannableString styled=new android.text.SpannableString(content);int split=content.indexOf('\n');if(split>=0&&split+1<content.length()){styled.setSpan(new android.text.style.RelativeSizeSpan(.78f),split+1,content.length(),0);styled.setSpan(new android.text.style.ForegroundColorSpan(MUTED),split+1,content.length(),0);}cachedLayout=new android.text.StaticLayout(styled,paint,width,android.text.Layout.Alignment.ALIGN_CENTER,1.15f,0,false);}android.text.StaticLayout text=cachedLayout;
   int iw=icon.getBounds().width(),ih=icon.getBounds().height(),gap=dp(getHeight()<dp(85)?5:14);
   float top=(getHeight()-ih-gap-text.getHeight())/2f;
   int save=canvas.save();if(isPressed()){canvas.drawColor(0x157faeff);canvas.translate(0,dp(1));}
   canvas.save();canvas.translate((getWidth()-iw)/2f,Math.max(dp(3),top));icon.draw(canvas);canvas.restore();
   canvas.translate((getWidth()-width)/2f,Math.max(dp(3),top)+ih+gap);text.draw(canvas);canvas.restoreToCount(save);
  }
 }
 private void showComputer(){
  computerClock=label("",12);computerClock.setTextColor(MUTED);computerClock.setPadding(0,dp(8),0,dp(8));body.addView(computerClock);
  String[] titles={"İŞLEMCİ","RAM","EKRAN KARTI","DİSK ETKİNLİĞİ"};
  for(int rowIndex=0;rowIndex<2;rowIndex++){LinearLayout r=row();for(int column=0;column<2;column++){
   int i=rowIndex*2+column;LinearLayout card=new LinearLayout(this);card.setOrientation(1);card.setGravity(Gravity.CENTER);card.setPadding(dp(16),dp(10),dp(16),dp(10));card.setBackground(surface(TILE));LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(0,-1,1);cp.setMargins(dp(4),0,dp(4),0);r.addView(card,cp);
   TextView title=label(titles[i],14);title.setTypeface(null,Typeface.BOLD);title.setTextColor(0xffcbd5e1);card.addView(title);
   metricValues[i]=label("—",46);metricValues[i].setTypeface(null,Typeface.BOLD);card.addView(metricValues[i]);
   metricBars[i]=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);metricBars[i].setMax(100);LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-1,dp(8));bp.setMargins(0,dp(4),0,dp(5));card.addView(metricBars[i],bp);
   metricDetails[i]=label("Veri bekleniyor…",12);metricDetails[i].setTextColor(0xffcbd5e1);metricDetails[i].setMaxLines(2);metricDetails[i].setEllipsize(TextUtils.TruncateAt.END);card.addView(metricDetails[i]);
  }}refreshComputer();
 }
 private String decimal(double n){return String.format(new Locale("tr","TR"),"%.1f",n);}
 private void refreshComputer(){
  if(computerClock==null)return;
  boolean fresh=connected&&computer.optLong("SampleTime")>0&&android.os.SystemClock.elapsedRealtime()-computerReceived<8000;
  String[] keys={"Cpu","Ram","Gpu","Disk"};
  for(int i=0;i<4;i++){if(metricValues[i]==null)continue;double raw=fresh?computer.optDouble(keys[i],-1):-1;int value=raw<0?-1:(int)Math.round(raw);String shown=value<0?"—":"%"+value;metricValues[i].setText(shown);metricBars[i].setProgress(Math.max(0,Math.min(100,value)));metricBars[i].setAlpha(value<0?.25f:1f);
   String detail=!connected?"USB bağlantısı bekleniyor":!fresh?"Güncel veri bekleniyor…":"";
   if(fresh){if(i==0)detail=computer.optString("CpuName");if(i==1)detail=decimal(computer.optDouble("RamUsed"))+" / "+decimal(computer.optDouble("RamTotal"))+" GB kullanım";if(i==2)detail=(value<0?"Kullanım verisi alınamıyor · ":"")+computer.optString("GpuName");if(i==3)detail=computer.optString("Drive")+" · Oku "+decimal(computer.optDouble("DiskRead"))+" / Yaz "+decimal(computer.optDouble("DiskWrite"))+" MB/sn";}
   metricDetails[i].setText(detail);
  }
  computerClock.setText(fresh?computer.optString("Clock")+"   ·   Açık kalma süresi: "+computer.optString("Uptime").replace("d "," gün ").replace("h "," sa ").replace("m"," dk"):"BİLGİSAYAR DURUMU");
 }
 private void showPage(){
  stopHold();dragging=false;body.removeAllViews();pageTools.removeAllViews();actionButtons.clear();audioButtons.clear();appRows.clear();mixerScroll=null;slider=null;levelLabel=null;muteButton=null;micButton=null;computerClock=null;
  String[] pageNames={"Ses kontrolü","Medya","Kısayollar","Uygulamalar","Uygulama sesleri","Ses çıkışı","Favoriler","Pano","Bilgisayar durumu"};pageTitle.setText(pageNames[page]);
  if(page!=7){clips=new JSONArray();clipSignature="";}
  for(int i=0;i<9;i++){if(i==page)tabs[i].setBackground(surface(BLUE));else tabs[i].setBackgroundColor(Color.TRANSPARENT);tabs[i].setSelected(i==page);tabs[i].setAlpha(i==page?1f:.7f);tabLabels[i].setTextColor(i==page?ACCENT:MUTED);}
  if(page==0){
   levelLabel=label("",46);levelLabel.setTypeface(null,Typeface.BOLD);body.addView(levelLabel);
   slider=new SeekBar(this);slider.setMax(100);slider.setContentDescription("Bilgisayar ses seviyesi");
   LinearLayout.LayoutParams sliderParams=new LinearLayout.LayoutParams(-1,dp(64));sliderParams.setMargins(dp(8),dp(4),dp(8),dp(8));body.addView(slider,sliderParams);
   slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
    public void onStartTrackingTouch(SeekBar s){dragging=true;}
    public void onProgressChanged(SeekBar s,int value,boolean user){if(user)levelLabel.setText("%"+value);}
    public void onStopTrackingTouch(SeekBar s){send("SET:"+s.getProgress());dragging=false;}
   });
   LinearLayout row=row();Button down=button(row,"Sesi azalt","DOWN",TILE);Button up=button(row,"Sesi artır","UP",BLUE);audioButtons.add(down);audioButtons.add(up);hold(down,"DOWN");hold(up,"UP");
   row=row();muteButton=button(row,"","MUTE",TILE);audioButtons.add(muteButton);micButton=button(row,"","MIC",TILE);
   foot.setText("Hızlı ayar için ses düğmelerine basılı tut");
  } else if(page==1){
   body.addView(new View(this),new LinearLayout.LayoutParams(-1,0,1));
   LinearLayout row=row();button(row,"Önceki parça","PREV",TILE);button(row,"Oynat / duraklat","PLAY",BLUE);button(row,"Sonraki parça","NEXT",TILE);
   LinearLayout.LayoutParams mediaSize=(LinearLayout.LayoutParams)row.getLayoutParams();mediaSize.weight=0;mediaSize.height=dp(240);row.setLayoutParams(mediaSize);body.addView(new View(this),new LinearLayout.LayoutParams(-1,0,1));
   foot.setText("Bilgisayardaki etkin medya uygulamasını kontrol eder");
  } else if(page==2){
   LinearLayout row=row();button(row,"Kopyala\nCtrl + C","COPY",TILE);button(row,"Yapıştır\nCtrl + V","PASTE",TILE);
   row=row();button(row,"Geri al\nCtrl + Z","UNDO",TILE);button(row,"Ekran alıntısı\nWin + Shift + S","SHOT",BLUE);
   foot.setText("Kısayollar bilgisayarda o anda etkin olan pencereye uygulanır");
  } else if(page==3){
   showLaunchers();foot.setText("Yeni uygulama eklemek için bilgisayardan bir kısayol seç");
  } else if(page==4){
   showMixer();foot.setText("Her uygulamanın sesini ayrı ayarla");
  } else if(page==5){
   showOutputs();foot.setText("Seçtiğin çıkış varsayılan olur · Kendi çıkışı seçilmiş uygulamalar ayrı kalabilir");
  } else if(page==6){
   showFavorites();foot.setText("Düzenle ile düğme, uygulama sesi ve ses çıkışı ekleyebilirsin");
  } else if(page==8){
   showComputer();foot.setText("Canlı kullanım · Yaklaşık 2 saniyede yenilenir");
  } else {
   showClipboard();foot.setText("Önce bilgisayardaki yazı alanına tıkla, ardından buradaki metne dokun · Yalnızca metin");
  }
  refresh();
 }
 private LinearLayout row(){LinearLayout r=new LinearLayout(this);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,0,1);p.setMargins(0,dp(5),0,dp(5));body.addView(r,p);return r;}
 private Button button(LinearLayout row,String name,final String command,int color){
  Button b=new DeckButton(this);b.setText(name);b.setTextSize(20);b.setTextColor(Color.WHITE);b.setBackground(surface(color));b.setAllCaps(false);b.setGravity(Gravity.CENTER);b.setPadding(dp(8),dp(8),dp(8),dp(8));
  b.setTag(command);symbol(b,command,32,true);centerButtonIcon(b,32);
  LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-1,1);p.setMargins(dp(5),0,dp(5),0);row.addView(b,p);actionButtons.add(b);
  b.setOnClickListener(new View.OnClickListener(){public void onClick(View v){if(!suppressClick)activate(command);}});
  return b;
 }
 private void send(String command){
  if(!connected)return;
  if(command.startsWith("SET:")||command.startsWith("APPSET:")){String prefix=command.substring(0,command.lastIndexOf(':')+1);for(String old:commands){if(old.startsWith(prefix))commands.remove(old);}}
  if(!commands.offer(command))return;
  if(!(command.equals("UP")||command.equals("DOWN")||command.startsWith("SET:")||command.startsWith("APP")||command.startsWith("CLIP")||command.startsWith("OUTPUT:")||command.equals("MIC")||command.equals("MUTE"))){
   if(toast!=null)toast.cancel();toast=Toast.makeText(this,"Komut gönderildi",Toast.LENGTH_SHORT);toast.show();
  }
 }
 private void message(String text){if(toast!=null)toast.cancel();toast=Toast.makeText(this,text,Toast.LENGTH_SHORT);toast.show();}
 private JSONObject find(JSONArray list,String id){for(int i=0;i<list.length();i++){JSONObject o=list.optJSONObject(i);if(o!=null&&o.optString("Id").equals(id))return o;}return null;}
 private void activate(String command){
  if(command.startsWith("PAGE:")){page=Integer.parseInt(command.substring(5));showPage();return;}
  if(command.startsWith("APP:")){focusApp=command.substring(4);page=4;showPage();return;}
  send(command);if(command.equals("EDITAPPS"))message("Uygulama düzenleyicisi bilgisayarda açılıyor.");
 }
 private JSONObject launcher(String command){for(int i=0;i<launchers.length();i++){JSONObject app=launchers.optJSONObject(i);if(app!=null&&app.optString("Command").equals(command))return app;}return null;}
 private void appIcon(Button button,JSONObject app){
  if(app==null)return;String data=app.optString("Icon");if(data.length()==0)return;
  try{Bitmap bitmap=appIcons.get(data);if(bitmap==null){byte[] bytes=Base64.decode(data,Base64.DEFAULT);bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.length);if(bitmap==null)return;appIcons.put(data,bitmap);}
   BitmapDrawable icon=new BitmapDrawable(getResources(),bitmap);icon.setBounds(0,0,dp(56),dp(56));button.setCompoundDrawables(null,icon,null,null);button.setCompoundDrawablePadding(dp(12));button.setTag(0x7f010002,Integer.valueOf(56));button.requestLayout();
  }catch(IllegalArgumentException ignored){}
 }
 private void showLaunchers(){
  Button edit=new DeckButton(this);edit.setText("Uygulamaları düzenle");symbol(edit,"EDIT",18,true);edit.setTextSize(13);edit.setTextColor(Color.WHITE);edit.setBackground(surface(TILE));edit.setGravity(Gravity.CENTER);edit.setTag("EDITAPPS");LinearLayout.LayoutParams ep=new LinearLayout.LayoutParams(dp(190),dp(48));ep.gravity=Gravity.RIGHT;ep.setMargins(0,0,dp(12),0);pageTools.addView(edit,ep);actionButtons.add(edit);edit.setOnClickListener(new View.OnClickListener(){public void onClick(View v){activate("EDITAPPS");}});
  ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);LinearLayout grid=new LinearLayout(this);grid.setOrientation(1);scroll.addView(grid);body.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
  if(launchers.length()==0){TextView empty=label("Uygulamalar için bilgisayar bağlantısı bekleniyor…",22);empty.setPadding(20,dp(70),20,20);grid.addView(empty);return;}
  LinearLayout r=null;
  for(int i=0;i<launchers.length();i++){
   if(i%3==0){r=new LinearLayout(this);LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,dp(180),launchers.length()<=9?1:0);rp.setMargins(0,0,0,dp(10));grid.addView(r,rp);}
   JSONObject app=launchers.optJSONObject(i);if(app==null)continue;Button b=button(r,app.optString("Name"),app.optString("Command"),TILE);b.setTextSize(21);b.setPadding(12,12,12,12);appIcon(b,app);
  }
  int blanks=(3-launchers.length()%3)%3;for(int i=0;i<blanks;i++)r.addView(new View(this),new LinearLayout.LayoutParams(0,-1,1));
 }
 private String signature(JSONArray list){StringBuilder s=new StringBuilder();for(int i=0;i<list.length();i++){JSONObject o=list.optJSONObject(i);if(o!=null)s.append(o.optString("Id")).append(o.optString("Name"));}return s.toString();}
 private LinearLayout scrolling(){ScrollView scroll=new ScrollView(this);scroll.setFillViewport(false);LinearLayout list=new LinearLayout(this);list.setOrientation(1);scroll.addView(list);body.addView(scroll,new LinearLayout.LayoutParams(-1,-1));mixerScroll=scroll;return list;}
 private void showMixer(){
  listSignature=signature(apps);LinearLayout list=scrolling();
  if(apps.length()==0){TextView empty=label(connected?"Henüz ses uygulaması yok.\nBilgisayarda müzik veya video başlat.":"Uygulamaları görmek için USB bağlantısını bekle.",22);empty.setPadding(20,dp(80),20,20);list.addView(empty);}
  for(int i=0;i<apps.length();i++){
   JSONObject app=apps.optJSONObject(i);if(app==null)continue;final String id=app.optString("Id");final AppRow r=new AppRow();
   r.view=new LinearLayout(this);r.view.setOrientation(1);r.view.setPadding(dp(16),dp(10),dp(16),dp(10));r.view.setBackground(surface(TILE));
   LinearLayout.LayoutParams card=new LinearLayout.LayoutParams(-1,dp(135));card.setMargins(dp(4),dp(5),dp(4),dp(8));list.addView(r.view,card);
   LinearLayout heading=new LinearLayout(this);heading.setGravity(Gravity.CENTER_VERTICAL);r.title=label("",20);r.title.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL);heading.addView(r.title,new LinearLayout.LayoutParams(0,-2,1));
   r.mute=new DeckButton(this);r.mute.setTextSize(13);r.mute.setTextColor(Color.WHITE);r.mute.setAllCaps(false);r.mute.setGravity(Gravity.CENTER);r.mute.setBackground(surface(TILE));symbol(r.mute,"SPEAKER",18,true);heading.addView(r.mute,new LinearLayout.LayoutParams(dp(160),dp(58)));r.view.addView(heading);
   r.mute.setOnClickListener(new View.OnClickListener(){public void onClick(View v){send("APPMUTE:"+id);}});
   r.seek=new SeekBar(this);r.seek.setMax(100);r.seek.setContentDescription(app.optString("Name")+" ses seviyesi");r.view.addView(r.seek,new LinearLayout.LayoutParams(-1,dp(55)));
   r.seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
    public void onStartTrackingTouch(SeekBar s){r.touching=true;}
    public void onProgressChanged(SeekBar s,int value,boolean user){if(user){JSONObject a=find(apps,id);r.title.setText((a==null?"Uygulama":a.optString("Name"))+"  ·  %"+value);}}
    public void onStopTrackingTouch(SeekBar s){send("APPSET:"+id+":"+s.getProgress());r.touching=false;}
   });appRows.put(id,r);
  }
  if(!focusApp.equals("")){final AppRow r=appRows.get(focusApp);if(r!=null){mixerScroll.post(new Runnable(){public void run(){if(mixerScroll!=null)mixerScroll.smoothScrollTo(0,r.view.getTop());}});}else if(connected)message("Bu uygulamanın ses oturumu şu anda açık değil.");focusApp="";}
 }
 private void showOutputs(){
  listSignature=signature(outputs);LinearLayout list=scrolling();
  if(outputs.length()==0){TextView empty=label(connected?"Kullanılabilir ses çıkışı yok.":"Ses çıkışları için USB bağlantısını bekle.",22);empty.setPadding(20,dp(80),20,20);list.addView(empty);}
  for(int i=0;i<outputs.length();i++){
   JSONObject device=outputs.optJSONObject(i);if(device==null)continue;
   LinearLayout r=new LinearLayout(this);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(110));p.setMargins(0,4,0,8);list.addView(r,p);
   Button output=button(r,device.optString("Name"),"OUTPUT:"+device.optString("Id"),TILE);symbol(output,"OUTPUT",30,true);output.setPadding(dp(20),dp(8),dp(20),dp(8));
  }
 }
 private ArrayList<Favorite> choices(){
  ArrayList<Favorite> items=new ArrayList<Favorite>();
  String[][] base={{"UP","Sesi artır"},{"DOWN","Sesi azalt"},{"MUTE","Sesi kapat / aç"},{"MIC","Mikrofon kapat / aç"},{"PLAY","Oynat / duraklat"},{"PREV","Önceki parça"},{"NEXT","Sonraki parça"},{"COPY","Kopyala"},{"PASTE","Yapıştır"},{"UNDO","Geri al"},{"SHOT","Ekran alıntısı"},{"BROWSER","Tarayıcı"},{"FILES","Dosyalar"},{"NOTEPAD","Not Defteri"},{"CALC","Hesap Makinesi"},{"PAGE:4","Uygulama sesleri"},{"PAGE:5","Ses çıkışları"}};
  for(String[] pair:base)items.add(new Favorite(pair[0],pair[1]));
  items.add(new Favorite("PAGE:7","Pano geçmişi"));items.add(new Favorite("PAGE:8","Bilgisayar durumu"));
  for(int i=0;i<launchers.length();i++){JSONObject a=launchers.optJSONObject(i);if(a!=null&&a.optString("Command").startsWith("LAUNCH:"))items.add(new Favorite(a.optString("Command"),a.optString("Name")));}
  for(int i=0;i<apps.length();i++){JSONObject a=apps.optJSONObject(i);if(a!=null)items.add(new Favorite("APP:"+a.optString("Id"),a.optString("Name")+" · ses ayarı"));}
  for(int i=0;i<outputs.length();i++){JSONObject d=outputs.optJSONObject(i);if(d!=null)items.add(new Favorite("OUTPUT:"+d.optString("Id"),d.optString("Name")));}
  for(Favorite f:favorites){boolean exists=false;for(Favorite item:items)if(item.key.equals(f.key))exists=true;if(!exists)items.add(f);}
  return items;
 }
 private void loadFavorites(){
  String saved=getPreferences(0).getString("favorites",null);
  if(saved==null){favorites.add(new Favorite("MUTE","Sesi kapat / aç"));favorites.add(new Favorite("MIC","Mikrofon kapat / aç"));favorites.add(new Favorite("PLAY","Oynat / duraklat"));favorites.add(new Favorite("BROWSER","Tarayıcı"));favorites.add(new Favorite("PAGE:4","Uygulama sesleri"));favorites.add(new Favorite("PAGE:5","Ses çıkışları"));return;}
  try{JSONArray values=new JSONArray(saved);for(int i=0;i<values.length()&&i<8;i++){JSONObject f=values.getJSONObject(i);favorites.add(new Favorite(f.getString("key"),f.getString("name")));}}catch(JSONException ignored){}
 }
 private void editFavorites(){
  final ArrayList<Favorite> items=choices();final boolean[] selected=new boolean[items.size()];String[] labels=new String[items.size()];
  for(int i=0;i<items.size();i++){labels[i]=items.get(i).name;for(Favorite f:favorites)if(f.key.equals(items.get(i).key))selected[i]=true;}
  new AlertDialog.Builder(this).setTitle("Favoriler · en fazla 8").setMultiChoiceItems(labels,selected,new DialogInterface.OnMultiChoiceClickListener(){public void onClick(DialogInterface dialog,int index,boolean checked){selected[index]=checked;}}).setNegativeButton("Vazgeç",null).setPositiveButton("Kaydet",new DialogInterface.OnClickListener(){public void onClick(DialogInterface dialog,int which){
   int count=0;for(boolean v:selected)if(v)count++;if(count>8){message("En fazla 8 favori seçebilirsin.");return;}
   favorites.clear();JSONArray saved=new JSONArray();for(int i=0;i<items.size();i++)if(selected[i]){Favorite f=items.get(i);favorites.add(f);try{JSONObject o=new JSONObject();o.put("key",f.key);o.put("name",f.name);saved.put(o);}catch(JSONException ignored){}}
   getPreferences(0).edit().putString("favorites",saved.toString()).apply();showPage();
  }}).show();
 }
 private void showFavorites(){
  Button edit=new DeckButton(this);edit.setText("Düzenle");symbol(edit,"EDIT",18,true);edit.setTextSize(13);edit.setTextColor(Color.WHITE);edit.setBackground(surface(TILE));edit.setGravity(Gravity.CENTER);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(dp(100),dp(48));p.gravity=Gravity.RIGHT;p.setMargins(0,0,dp(12),0);pageTools.addView(edit,p);edit.setOnClickListener(new View.OnClickListener(){public void onClick(View v){editFavorites();}});
  if(favorites.size()==0){body.addView(label("Düzenle ile ilk favorini ekle.",24));return;}
  int columns=favorites.size()>4?3:2;LinearLayout r=null;for(int i=0;i<favorites.size();i++){if(i%columns==0)r=row();Favorite f=favorites.get(i);Button b=button(r,f.name,f.key,TILE);b.setTextSize(20);appIcon(b,launcher(f.key));if(f.key.equals("UP")||f.key.equals("DOWN"))hold(b,f.key);}for(int i=0;i<(columns-favorites.size()%columns)%columns;i++)r.addView(new View(this),new LinearLayout.LayoutParams(0,-1,1));
 }
 private String clipboardSignature(){StringBuilder s=new StringBuilder(historyStatus);for(int i=0;i<clips.length();i++){JSONObject c=clips.optJSONObject(i);if(c!=null)s.append(c.optString("Id"));}return s.toString();}
 private void showClipboard(){
  clipSignature=clipboardSignature();
  TextView hint=label(!connected?"USB bağlantısı bekleniyor":historyStatus.equals("loading")?"Windows pano geçmişi yükleniyor…":historyStatus.equals("enabled")?"Son "+clips.length()+" metin · Dokunarak yapıştır":"Windows geçmişine erişilemiyor · Yardımcı açıkken kopyaladığın metinler",16);hint.setTextColor(Color.LTGRAY);hint.setPadding(0,0,0,12);body.addView(hint);
  ScrollView scroll=new ScrollView(this);LinearLayout list=new LinearLayout(this);list.setOrientation(1);scroll.addView(list);body.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));mixerScroll=scroll;
  if(clips.length()==0){TextView empty=label("Kopyaladığın metinler burada görünecek.\nBilgisayarda bir metin seçip Ctrl + C yap.",23);empty.setPadding(20,dp(70),20,20);list.addView(empty);}
  for(int i=0;i<clips.length();i++){
   final JSONObject c=clips.optJSONObject(i);if(c==null)continue;final String id=c.optString("Id");
   LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(10),dp(8),dp(10),dp(8));row.setBackground(surface(TILE));LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,dp(125));rp.setMargins(dp(4),0,dp(4),dp(10));list.addView(row,rp);
   Button paste=new DeckButton(this);paste.setText(c.optString("Preview"));symbol(paste,"PASTE",24,false);paste.setTextSize(18);paste.setTextColor(Color.WHITE);paste.setAllCaps(false);paste.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL);paste.setPadding(dp(12),dp(4),dp(12),dp(4));paste.setBackground(surface(TILE));paste.setMaxLines(3);paste.setEllipsize(TextUtils.TruncateAt.END);paste.setTag("CLIP:"+id);paste.setContentDescription("Pano kaydı "+(i+1)+", "+c.optInt("Length")+" karakter");row.addView(paste,new LinearLayout.LayoutParams(0,-1,1));actionButtons.add(paste);
   paste.setOnClickListener(new View.OnClickListener(){public void onClick(View v){send("CLIP:"+id);}});
   LinearLayout right=new LinearLayout(this);right.setOrientation(1);right.setGravity(Gravity.CENTER);row.addView(right,new LinearLayout.LayoutParams(dp(130),-1));TextView length=label(c.optInt("Length")+" karakter",13);length.setTextColor(Color.LTGRAY);right.addView(length);
   Button remove=new DeckButton(this);remove.setText("Kaldır");symbol(remove,"TRASH",16,true);remove.setAllCaps(false);remove.setTextSize(12);remove.setTextColor(Color.WHITE);remove.setBackground(surface(TILE));remove.setGravity(Gravity.CENTER);remove.setTag("CLIPREMOVE:"+id);LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-1,dp(52));bp.setMargins(0,dp(8),0,0);right.addView(remove,bp);actionButtons.add(remove);remove.setOnClickListener(new View.OnClickListener(){public void onClick(View v){send("CLIPREMOVE:"+id);}});
  }
 }
 private void hold(Button b,final String command){
  b.setOnTouchListener(new View.OnTouchListener(){public boolean onTouch(View v,MotionEvent e){
   if(!v.isEnabled())return false;
   switch(e.getActionMasked()){
    case MotionEvent.ACTION_DOWN:
     stopHold();v.setPressed(true);send(command);
     repeat=new Runnable(){public void run(){if(connected){send(command);handler.postDelayed(this,120);}}};
     handler.postDelayed(repeat,400);return true;
    case MotionEvent.ACTION_MOVE:if(e.getX()<0||e.getY()<0||e.getX()>v.getWidth()||e.getY()>v.getHeight()){stopHold();v.setPressed(false);}return true;
    case MotionEvent.ACTION_UP:stopHold();v.setPressed(false);suppressClick=true;v.performClick();suppressClick=false;return true;
    case MotionEvent.ACTION_CANCEL:stopHold();v.setPressed(false);return true;
   }return true;
  }});
 }
 private void stopHold(){if(repeat!=null){handler.removeCallbacks(repeat);repeat=null;}}
 private void refresh(){
  if(page==8)refreshComputer();
  status.setText(connected?"● USB bağlı":"○ Bağlantı bekleniyor");status.setTextColor(connected?GREEN:Color.LTGRAY);
  for(Button b:actionButtons){b.setEnabled(connected);b.setAlpha(connected?1f:.4f);}
  for(Button b:actionButtons){String command=(String)b.getTag();if(command.equals("MIC"))symbol(b,mic==1?"MIC_OFF":"MIC",32,true);if(command.equals("MUTE"))symbol(b,mute==1?"MUTED":"SPEAKER",32,true);
   if(command.startsWith("PAGE:")){b.setEnabled(true);b.setAlpha(1f);}
   if(command.startsWith("LAUNCH:")){JSONObject a=launcher(command);boolean ok=connected&&a!=null&&a.optBoolean("Available",true);b.setEnabled(ok);b.setAlpha(ok?1f:.4f);if(a!=null)b.setText(a.optString("Name"));}
   if(command.startsWith("APP:")){boolean ok=connected&&find(apps,command.substring(4))!=null;b.setEnabled(ok);b.setAlpha(ok?1f:.4f);}
   if(command.startsWith("OUTPUT:")){JSONObject d=find(outputs,command.substring(7));boolean ok=connected&&d!=null;b.setEnabled(ok);b.setAlpha(ok?1f:.4f);b.setBackground(surface(ok&&d.optBoolean("Selected")?BLUE:TILE));if(d!=null)b.setText(d.optString("Name")+(ok&&d.optBoolean("Selected")?"\nSEÇİLİ":""));}
   if(page==6&&command.equals("MUTE")){b.setText(connected&&mute==1?"Ses kapalı · aç":"Sesi kapat / aç");b.setBackground(surface(connected&&mute==1?RED:TILE));b.setEnabled(connected&&volume>=0);}
   if(page==6&&command.equals("MIC")){b.setText(connected&&mic==1?"Mikrofon kapalı · aç":"Mikrofon kapat / aç");b.setBackground(surface(connected&&mic==1?RED:TILE));b.setEnabled(connected&&mic>=0);}
  }
  for(Button b:audioButtons){b.setEnabled(connected&&volume>=0);b.setAlpha(b.isEnabled()?1f:.4f);}
  if(levelLabel!=null&&!dragging)levelLabel.setText(!connected?"SES —":volume<0?"Ses aygıtı bulunamadı":"%"+volume+(mute==1?" · SES KAPALI":""));
  if(slider!=null){slider.setEnabled(connected&&volume>=0);if(!dragging&&volume>=0)slider.setProgress(volume);}
  if(muteButton!=null){muteButton.setText(!connected?"Sesi kapat / aç":mute==1?"Ses kapalı\nAçmak için dokun":"Sesi kapat");muteButton.setBackground(surface(connected&&mute==1?RED:TILE));}
  if(micButton!=null){micButton.setEnabled(connected&&mic>=0);micButton.setAlpha(micButton.isEnabled()?1f:.4f);micButton.setText(!connected?"Mikrofon":mic<0?"Mikrofon bulunamadı":mic==1?"Mikrofon kapalı\nAçmak için dokun":"Mikrofon açık\nKapatmak için dokun");micButton.setBackground(surface(connected&&mic==1?RED:TILE));}
  for(Map.Entry<String,AppRow> entry:appRows.entrySet()){AppRow r=entry.getValue();JSONObject a=find(apps,entry.getKey());boolean ok=connected&&a!=null;r.seek.setEnabled(ok);r.mute.setEnabled(ok);r.view.setAlpha(ok?1f:.4f);if(a!=null){if(!r.touching){r.title.setText(a.optString("Name")+"  ·  %"+a.optInt("Volume")+(a.optBoolean("Muted")?" · KAPALI":""));r.seek.setProgress(a.optInt("Volume"));}r.mute.setText(a.optBoolean("Muted")?"Sesi aç":"Sustur");symbol(r.mute,a.optBoolean("Muted")?"MUTED":"SPEAKER",18,true);r.mute.setBackground(surface(a.optBoolean("Muted")?RED:BLUE));}}
 }
 private void receive(final String line){
  if(line.equals(lastState)&&connected)return;lastState=line;
  try{
   final JSONObject state=new JSONObject(line.substring(6));
   runOnUiThread(new Runnable(){public void run(){boolean wasConnected=connected;connected=true;volume=state.optInt("Volume",-1);mute=state.optInt("Mute",-1);mic=state.optInt("Mic",-1);apps=state.optJSONArray("Apps");outputs=state.optJSONArray("Outputs");if(apps==null)apps=new JSONArray();if(outputs==null)outputs=new JSONArray();
    boolean launchersChanged=false;if(state.has("Launchers")){JSONArray fresh=state.optJSONArray("Launchers");if(fresh==null)fresh=new JSONArray();launchersChanged=!launchers.toString().equals(fresh.toString());launchers=fresh;if(launchersChanged)appIcons.clear();}
    if(state.has("Computer")){JSONObject fresh=state.optJSONObject("Computer");if(fresh!=null){if(fresh.optLong("SampleTime")!=computer.optLong("SampleTime"))computerReceived=android.os.SystemClock.elapsedRealtime();computer=fresh;}}
    historyStatus=state.optString("HistoryStatus","unavailable");if(page==7&&state.has("Clips")){clips=state.optJSONArray("Clips");if(clips==null)clips=new JSONArray();}
    boolean touching=false;for(AppRow r:appRows.values())if(r.touching)touching=true;
    if(page==7&&(!wasConnected||!clipSignature.equals(clipboardSignature()))){final int previousY=mixerScroll==null?0:mixerScroll.getScrollY();showPage();if(mixerScroll!=null)mixerScroll.post(new Runnable(){public void run(){if(page==7&&mixerScroll!=null)mixerScroll.scrollTo(0,previousY);}});}
    else if(((page==3||page==6)&&launchersChanged)||(page==4&&!touching&&(!wasConnected||!listSignature.equals(signature(apps))))||(page==5&&(!wasConnected||!listSignature.equals(signature(outputs)))))showPage();else refresh();
    int ack=state.optInt("PasteAck");if(ack!=lastPasteAck){lastPasteAck=ack;if(wasConnected)message("Yapıştır komutu gönderildi.");}
    int err=state.optInt("ErrorId");if(err!=lastError){lastError=err;if(err!=0)message(state.optString("Error").equals("clipboard")?"Metin yapıştırılamadı. Yazı alanını seçip yeniden dene.":state.optString("Error").equals("launcher")?"Uygulama açılamadı. Bilgisayardan kısayolunu kontrol et.":"İşlem uygulanamadı. Uygulama veya ses aygıtı artık kullanılamıyor olabilir.");}
   }});
  }catch(JSONException ignored){}
 }
 private void disconnected(){connected=false;commands.clear();lastState="";runOnUiThread(new Runnable(){public void run(){stopHold();dragging=false;volume=mute=mic=-1;clips=new JSONArray();clipSignature="";if(page==7)showPage();else refresh();}});}
 private void serve(){
  try{
   server=new ServerSocket(18765,1,InetAddress.getByName("127.0.0.1"));
   while(running){
    try{
     client=server.accept();client.setSoTimeout(4000);
     BufferedReader in=new BufferedReader(new InputStreamReader(client.getInputStream(),"UTF-8"));
     PrintWriter out=new PrintWriter(new OutputStreamWriter(client.getOutputStream(),"UTF-8"),true);
     String line;
     while(running&&(line=in.readLine())!=null){
      if(!line.startsWith("POLL4|"))break;
      receive(line);String command=commands.poll();out.println("VIEW:"+page+"|"+(command==null?"NONE":command));if(out.checkError())break;
     }
    }catch(IOException ignored){}finally{disconnected();try{if(client!=null)client.close();}catch(IOException ignored){}}
   }
  }catch(IOException e){runOnUiThread(new Runnable(){public void run(){status.setText("Uygulamayı yeniden açın");}});}
 }
 protected void onPause(){stopHold();commands.clear();super.onPause();}
 protected void onDestroy(){running=false;stopHold();try{if(client!=null)client.close();}catch(Exception ignored){}try{if(server!=null)server.close();}catch(Exception ignored){}super.onDestroy();}
}
