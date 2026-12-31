package local.usbses;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.Base64;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.ArrayBlockingQueue;
import org.json.*;

/**
 * USB Deck's only activity: the connection to the Windows bridge, the state it sends, and the frame around the
 * pages (navigation rail on the left, one header line). Each page lives in its own class; see Page.
 */
public class MainActivity extends Activity implements WifiServer.Host {
 // The palette: dark surfaces, BLUE for what is selected or primary, RED for what is switched off, and each page's
 // own accent (Page.accent) for its tab, header icon and captions.
 static final int BG=0xff10161f,RAIL=0xff0b1017,TILE=0xff1c2735,BLUE=0xff244666,GREEN=0xff82cfb0,RED=0xff63343f,AMBER=0xfffbbf24,ACCENT=0xff9accff,MUTED=0xff9aaabb;
 // Page ids are what the bridge receives as VIEW:<id>. They keep the numbers of earlier versions, so the bridge
 // sends the computer and media state for Home (6) and the clipboard previews for Clipboard (7).
 static final int SOUND=0,LAUNCH=3,HOME=6,CLIPS=7;

 /** A phone: upright, the tabs at the bottom, one column. A tablet (600 dp and wider): the landscape deck. */
 boolean phone;
 private volatile boolean running=true;
 volatile boolean connected=false;
 private volatile boolean overWifi=false; // which link the current connection uses
 private volatile String linkNote=null; // why the last connection was refused, shown while disconnected
 private volatile ServerSocket server;
 private volatile Socket client;
 private WifiServer wifi;
 private volatile Link session;private final Object sessionLock=new Object(); // the one connection being served
 private volatile int view=HOME; // the open page's id, reported to the bridge by the serving thread
 final Handler handler=new Handler();
 private final ArrayBlockingQueue<String> commands=new ArrayBlockingQueue<String>(16);

 // State from the bridge.
 int volume=-1,mute=-1,mic=-1;
 JSONArray apps=new JSONArray(),outputs=new JSONArray(),launchers=new JSONArray(),hotkeys=new JSONArray(),clips=new JSONArray();
 JSONObject power=null; // a restart or shutdown under way: {Kind, Seconds}, while the bridge counts it down
 String historyStatus="loading";
 JSONObject computer=new JSONObject();long computerReceived;
 JSONObject media=null;Bitmap mediaArt=null;double mediaPos=-1;long mediaPosAt;private int mediaArtId=0;
 private long clockOffset; // the computer's wall clock minus the tablet's: the tablet's own date can be far off
 private final HashMap<String,Bitmap> appIcons=new HashMap<String,Bitmap>();
 private String lastState="";private int lastPasteAck=0,lastError=0;

 // Controls of the open page that refresh() keeps in step: buttons are enabled only while connected, and the
 // sound controls (shared by Home and Sound) show the volume and the speaker and microphone state.
 final ArrayList<Button> actionButtons=new ArrayList<Button>(),audioButtons=new ArrayList<Button>();
 SeekBar slider;TextView levelLabel;Button muteButton,micButton;boolean dragging=false;
 private boolean suppressClick=false;private Runnable repeat;private Toast toast;

 // Frame.
 private Page[] pages;private Page current;
 private final ArrayList<View> tabs=new ArrayList<View>();private final ArrayList<TextView> tabLabels=new ArrayList<TextView>();private final ArrayList<DeckSymbol> tabIcons=new ArrayList<DeckSymbol>();
 private TextView status,pageTitle,clock,date;private ImageView pageIcon;private LinearLayout body,pageTools;
 // Shown over the page while there is no connection; it waits a moment so a quick reconnect does not flash it.
 private static final String SHOW_CODE="Eşleştirme kodunu göster";private TextView pairingCode;private Button pairingButton;
 private LinearLayout offline;private View offlineRing;private TextView offlineReason;private android.animation.ObjectAnimator pulse;private long offlineSince=SystemClock.elapsedRealtime();
 // Program icons for the Sound page's app list, by the id the bridge gives them.
 private final HashMap<String,Bitmap> programIcons=new HashMap<String,Bitmap>();
 // Header: the microphone at a glance (tap to switch it) and the countdown of a restart or shutdown (tap to cancel).
 private ImageView micBadge;private TextView powerPill;
 // The power panel (lock, sleep, restart, shut down), over everything; the last three ask once more.
 private FrameLayout powerPanel;private LinearLayout powerConfirm;private TextView powerNote,powerQuestion,powerDetail;private Button powerYes;private String powerChoice;
 private final ArrayList<Button> powerButtons=new ArrayList<Button>();
 // Clock mode: a large dimmed clock, from a tap on the header clock or after NIGHT_AFTER without a touch.
 private static final long NIGHT_AFTER=10*60*1000;
 private LinearLayout night,nightBlock;private TextView nightClock,nightDate,nightMedia;private long lastTouch=SystemClock.elapsedRealtime(),nightMinute=-1;private boolean swallow=false;

 public void onCreate(Bundle state){
  super.onCreate(state);
  phone=getResources().getConfiguration().smallestScreenWidthDp<600;
  setRequestedOrientation(phone?android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT:android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
  // The bridge opens the app when the tablet is plugged in: wake the screen and show above a swipe lock screen.
  // Not on a phone, which is carried around: a locked phone must not control the computer.
  if(!phone)getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON|WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON|WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED|WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD);
  // "page" and "favorites" were saved by versions before 7.5; the app always opens on Home.
  getPreferences(0).edit().remove("page").remove("favorites").apply();
  clockOffset=getPreferences(0).getLong("clockOffset",0);
  pages=new Page[]{new HomePage(this),new SoundPage(this),new LaunchPage(this),new ClipboardPage(this)};

  FrameLayout shell=new FrameLayout(this);
  LinearLayout root=new LinearLayout(this);root.setOrientation(phone?1:0);root.setBackgroundColor(BG);shell.addView(root,new FrameLayout.LayoutParams(-1,-1));
  // Navigation rail: in landscape the height is what is scarce, so the tabs sit on the left; on a phone, below.
  LinearLayout rail=new LinearLayout(this);rail.setOrientation(phone?0:1);rail.setGravity(Gravity.CENTER_HORIZONTAL);rail.setBackgroundColor(RAIL);
  if(phone)rail.setPadding(dp(6),dp(6),dp(6),dp(6));
  else{
   rail.setPadding(dp(10),dp(20),dp(10),dp(14));root.addView(rail,new LinearLayout.LayoutParams(dp(112),-1));
   TextView brand=label("USB DECK",12);brand.setTypeface(null,Typeface.BOLD);brand.setTextColor(ACCENT);rail.addView(brand);
   TextView version=label("v"+appVersion(),11);version.setTextColor(MUTED);version.setPadding(0,dp(2),0,dp(26));rail.addView(version);
  }
  for(final Page page:pages){
   LinearLayout tab=new LinearLayout(this);tab.setOrientation(1);tab.setGravity(Gravity.CENTER);tab.setContentDescription(page.title());
   ImageView icon=new ImageView(this);DeckSymbol symbol=new DeckSymbol(page.icon());icon.setImageDrawable(symbol);tab.addView(icon,new LinearLayout.LayoutParams(dp(phone?22:26),dp(phone?22:26)));
   TextView name=label(page.title(),phone?11:12);name.setPadding(0,dp(phone?5:8),0,0);name.setSingleLine(true);tab.addView(name);
   LinearLayout.LayoutParams p=phone?new LinearLayout.LayoutParams(0,dp(58),1):new LinearLayout.LayoutParams(-1,dp(92));if(phone)p.setMargins(dp(2),0,dp(2),0);else p.setMargins(0,0,0,dp(10));rail.addView(tab,p);
   tabs.add(tab);tabLabels.add(name);tabIcons.add(symbol);
   tab.setOnClickListener(new View.OnClickListener(){public void onClick(View v){open(page);}});
  }
  // The power button sits at the foot of the rail, away from the pages (on a phone, last in the row).
  if(!phone)rail.addView(new View(this),new LinearLayout.LayoutParams(1,0,1));
  LinearLayout powerTab=new LinearLayout(this);powerTab.setOrientation(1);powerTab.setGravity(Gravity.CENTER);powerTab.setContentDescription("Güç");
  android.graphics.drawable.StateListDrawable pressed=new android.graphics.drawable.StateListDrawable();pressed.addState(new int[]{android.R.attr.state_pressed},panel(mix(RAIL,Color.WHITE,.08f),RAIL));powerTab.setBackground(pressed);
  ImageView powerIcon=new ImageView(this);powerIcon.setImageDrawable(new DeckSymbol("POWER").color(MUTED));powerTab.addView(powerIcon,new LinearLayout.LayoutParams(dp(phone?22:26),dp(phone?22:26)));
  TextView powerName=label("Güç",phone?11:12);powerName.setTextColor(MUTED);powerName.setPadding(0,dp(phone?5:8),0,0);powerTab.addView(powerName);
  rail.addView(powerTab,phone?new LinearLayout.LayoutParams(0,dp(58),1):new LinearLayout.LayoutParams(-1,dp(86)));
  powerTab.setOnClickListener(new View.OnClickListener(){public void onClick(View v){showPower();}});

  LinearLayout main=new LinearLayout(this);main.setOrientation(1);
  if(phone){main.setPadding(dp(12),dp(10),dp(12),dp(6));root.addView(main,new LinearLayout.LayoutParams(-1,0,1));root.addView(rail,new LinearLayout.LayoutParams(-1,-2));}
  else{main.setPadding(dp(22),dp(14),dp(22),dp(16));root.addView(main,new LinearLayout.LayoutParams(0,-1,1));}
  // One header line: page title, the page's own tools, the computer's clock and the connection.
  LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);header.setPadding(dp(4),0,0,dp(phone?8:14));if(phone)header.setMinimumHeight(dp(56));main.addView(header);
  pageIcon=new ImageView(this);LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(dp(phone?24:28),dp(phone?24:28));ip.setMargins(0,0,dp(phone?10:14),0);header.addView(pageIcon,ip);
  pageTitle=label("",phone?21:26);pageTitle.setSingleLine(true);pageTitle.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));pageTitle.setGravity(Gravity.LEFT);header.addView(pageTitle,new LinearLayout.LayoutParams(0,-2,1));
  pageTools=new LinearLayout(this);pageTools.setGravity(Gravity.CENTER_VERTICAL);header.addView(pageTools);
  powerPill=label("",15);powerPill.setTypeface(null,Typeface.BOLD);powerPill.setTextColor(0xfffca5a5);powerPill.setPadding(dp(18),dp(10),dp(18),dp(10));powerPill.setVisibility(View.GONE);
  GradientDrawable alarm=new GradientDrawable();alarm.setColor(mix(BG,0xfff87171,.18f));alarm.setStroke(dp(1),mix(BG,0xfff87171,.6f));alarm.setCornerRadius(dp(22));powerPill.setBackground(alarm);
  LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(phone?-1:-2,-2);if(phone){pp.setMargins(dp(5),0,dp(5),dp(8));main.addView(powerPill,pp);}else{pp.setMargins(dp(14),0,0,0);header.addView(powerPill,pp);}
  powerPill.setOnClickListener(new View.OnClickListener(){public void onClick(View v){send("POWER:CANCEL");message("Kapatma iptal edildi.");}});
  micBadge=new ImageView(this);micBadge.setPadding(dp(11),dp(11),dp(11),dp(11));micBadge.setVisibility(View.GONE);
  LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(dp(phone?44:46),dp(phone?44:46));mp.setMargins(dp(phone?10:16),0,dp(phone?10:0),0);header.addView(micBadge,mp);
  micBadge.setOnClickListener(new View.OnClickListener(){public void onClick(View v){send("MIC");}});
  LinearLayout time=new LinearLayout(this);time.setOrientation(1);time.setPadding(dp(22),0,dp(18),0);if(!phone)header.addView(time); // a phone shows its own clock
  time.setContentDescription("Saat modu");time.setOnClickListener(new View.OnClickListener(){public void onClick(View v){showNight();}});
  clock=label("",24);clock.setGravity(Gravity.RIGHT);time.addView(clock);
  date=label("",11);date.setTextColor(MUTED);date.setGravity(Gravity.RIGHT);time.addView(date);
  status=label("",phone?12:13);status.setPadding(dp(phone?11:16),dp(phone?7:9),dp(phone?11:16),dp(phone?7:9));header.addView(status);
  FrameLayout stage=new FrameLayout(this);main.addView(stage,new LinearLayout.LayoutParams(-1,0,1));
  body=new LinearLayout(this);body.setOrientation(1);stage.addView(body,new FrameLayout.LayoutParams(-1,-1));
  buildOffline(stage);
  buildPower(shell);buildNight(shell);

  setContentView(shell);tickClock();open(pages[0]);openRequested(getIntent());
  handler.postDelayed(new Runnable(){public void run(){if(!running)return;tickClock();current.tick();showOffline();tickNight();handler.postDelayed(this,1000);}},1000);
  new Thread(new Runnable(){public void run(){serve();}},"usb-deck").start();
 }

 // ---- Pages -------------------------------------------------------------------------------------------

 void open(Page target){
  if(current!=null&&current!=target)current.leave();
  stopHold();dragging=false;body.removeAllViews();pageTools.removeAllViews();actionButtons.clear();audioButtons.clear();slider=null;levelLabel=null;muteButton=null;micButton=null;target.scroll=null;
  current=target;view=target.id();pageTitle.setText(target.title());pageIcon.setImageDrawable(new DeckSymbol(target.icon()).color(target.accent()));
  // The open tab takes its page's colour; the others stay quiet.
  for(int i=0;i<pages.length;i++){
   boolean on=pages[i]==target;int accent=pages[i].accent();View tab=tabs.get(i);
   if(on){GradientDrawable d=new GradientDrawable();d.setColor(mix(RAIL,accent,.16f));d.setCornerRadius(dp(14));d.setStroke(dp(1),mix(RAIL,accent,.5f));tab.setBackground(d);}else{android.graphics.drawable.StateListDrawable s=new android.graphics.drawable.StateListDrawable();s.addState(new int[]{android.R.attr.state_pressed},panel(mix(RAIL,Color.WHITE,.08f),RAIL));tab.setBackground(s);} // visible only while pressed
   tabLabels.get(i).setTextColor(on?accent:MUTED);tabIcons.get(i).color(on?accent:MUTED);
  }
  target.build(body,pageTools);refresh();
 }
 /** The open page's colour. */
 int accent(){return current==null?ACCENT:current.accent();}

 private void buildOffline(FrameLayout stage){
  offline=new LinearLayout(this);offline.setOrientation(1);offline.setGravity(Gravity.CENTER);offline.setBackgroundColor(BG);offline.setClickable(true);offline.setVisibility(View.GONE);
  stage.addView(offline,new FrameLayout.LayoutParams(-1,-1));
  int size=phone?92:120,inset=phone?24:30;
  ImageView ring=new ImageView(this);ring.setImageDrawable(new DeckSymbol(phone?"WIFI":"USB").color(ACCENT));ring.setPadding(dp(inset),dp(inset),dp(inset),dp(inset));
  GradientDrawable circle=new GradientDrawable();circle.setShape(GradientDrawable.OVAL);circle.setColor(mix(BG,ACCENT,.08f));circle.setStroke(dp(2),mix(BG,ACCENT,.6f));ring.setBackground(circle);
  offline.addView(ring,new LinearLayout.LayoutParams(dp(size),dp(size)));if(phone&&getResources().getConfiguration().screenHeightDp<700)ring.setVisibility(View.GONE);offlineRing=ring;
  pulse=android.animation.ObjectAnimator.ofFloat(ring,"alpha",1f,.35f);pulse.setDuration(1100);pulse.setRepeatCount(android.animation.ValueAnimator.INFINITE);pulse.setRepeatMode(android.animation.ValueAnimator.REVERSE);
  TextView title=label("Bilgisayar bekleniyor",phone?24:30);title.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));title.setPadding(0,dp(phone?16:22),0,dp(6));offline.addView(title);
  offlineReason=label("",phone?14:17);offlineReason.setTextColor(MUTED);offline.addView(offlineReason);
  LinearLayout steps=new LinearLayout(this);steps.setOrientation(phone?1:0);LinearLayout.LayoutParams sp=phone?new LinearLayout.LayoutParams(-1,-2):new LinearLayout.LayoutParams(dp(1000),dp(130));sp.setMargins(0,dp(phone?16:26),0,dp(phone?10:18));offline.addView(steps,sp);
  String[] start={"Yardımcıyı başlat","Bilgisayarda USB Deck'i aç; simgesi saatin yanında görünür."};
  String[][] texts=phone?new String[][]{{"Aynı ağa bağlan","Telefon, bilgisayarla aynı modemin Wi-Fi ağında olsun."},start,{"Bir kez eşleştir","O simgeye sağ tıkla, “Telefon veya tablet ekle”yi seç ve aşağıdaki kodu yaz."}}
   :new String[][]{start,{"Kabloyu tak","USB kablosuyla bilgisayara bağla. Tablette USB hata ayıklama açık olmalı."},{"Ya da Wi-Fi kullan","Aynı ağda, simgeye sağ tıkla › Telefon veya tablet ekle; aşağıdaki kodu yaz."}};
  for(int i=0;i<texts.length;i++){
   LinearLayout c=card(steps,1);if(phone){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.setMargins(dp(5),dp(4),dp(5),dp(4));c.setLayoutParams(p);c.setPadding(dp(16),dp(10),dp(16),dp(11));}
   TextView head=label((i+1)+"  "+texts[i][0],phone?16:18);head.setTypeface(null,Typeface.BOLD);head.setTextColor(ACCENT);head.setGravity(Gravity.LEFT);c.addView(head);
   TextView line=text(c,phone?14:15,0xffcbd5e1,3);line.setText(texts[i][1]);line.setPadding(0,dp(phone?3:10),0,0);
  }
  // The pairing code gives access to the computer's deck, so it only shows when asked for.
  final TextView code=label("",phone?23:28);code.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);code.setVisibility(View.GONE);code.setPadding(0,dp(4),0,dp(8));offline.addView(code);pairingCode=code;
  final Button show=new DeckButton(this);show.setText(SHOW_CODE);show.setTextSize(16);show.setTextColor(Color.WHITE);show.setBackground(surface(BLUE));show.setPadding(dp(22),0,dp(22),0);pairingButton=show;
  LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-2,dp(50));cp.setMargins(0,0,0,dp(14));offline.addView(show,cp);
  show.setOnClickListener(new View.OnClickListener(){public void onClick(View v){
   boolean on=code.getVisibility()!=View.VISIBLE;String c=UsbKey.code(MainActivity.this);
   code.setText(on?c.substring(0,4)+"-"+c.substring(4,8)+"-"+c.substring(8,12)+"-"+c.substring(12):"");code.setVisibility(on?View.VISIBLE:View.GONE);show.setText(on?"Kodu gizle":SHOW_CODE);
  }});
  TextView foot=label("Bağlantı kurulunca bu ekran kendiliğinden kapanır.",13);foot.setTextColor(MUTED);offline.addView(foot);
 }
 /** Shows the waiting screen once the link has been down for a moment, and hides it as soon as it is back. */
 private void showOffline(){
  boolean show=!connected&&SystemClock.elapsedRealtime()-offlineSince>2500;
  if(show)offlineReason.setText(linkNote!=null?linkNote:"Bilgisayardaki USB Deck yardımcısından henüz bağlantı gelmedi.");
  if(show==(offline.getVisibility()==View.VISIBLE))return;
  offline.setVisibility(show?View.VISIBLE:View.GONE);
  if(show)pulse.start();else{pulse.cancel();offlineRing.setAlpha(1f);pairingCode.setText("");pairingCode.setVisibility(View.GONE);pairingButton.setText(SHOW_CODE);}
 }

 // ---- Power panel -------------------------------------------------------------------------------------

 private void buildPower(FrameLayout shell){
  powerPanel=new FrameLayout(this);powerPanel.setBackgroundColor(0xe6060a10);powerPanel.setVisibility(View.GONE);
  shell.addView(powerPanel,new FrameLayout.LayoutParams(-1,-1));
  powerPanel.setOnClickListener(new View.OnClickListener(){public void onClick(View v){hidePower();}}); // a tap beside the card closes it
  LinearLayout card=new LinearLayout(this);card.setOrientation(1);card.setPadding(dp(30),dp(26),dp(30),dp(24));card.setBackground(panel(TILE,TILE));card.setClickable(true);
  FrameLayout.LayoutParams place=new FrameLayout.LayoutParams(phone?-1:dp(860),-2,Gravity.CENTER);if(phone){place.setMargins(dp(12),0,dp(12),0);card.setPadding(dp(18),dp(20),dp(18),dp(18));}powerPanel.addView(card,place);
  LinearLayout head=new LinearLayout(this);head.setGravity(Gravity.CENTER_VERTICAL);card.addView(head);
  ImageView icon=new ImageView(this);icon.setImageDrawable(new DeckSymbol("POWER").color(0xfff87171));LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(dp(30),dp(30));ip.setMargins(0,0,dp(14),0);head.addView(icon,ip);
  TextView title=label("Bilgisayarın gücü",phone?21:26);title.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));head.addView(title);
  powerNote=text(card,16,MUTED,2);powerNote.setPadding(0,dp(8),0,0);
  LinearLayout choices=null; // one row of four, or two rows of two on a phone
  String[][] items={{"Kilitle","LOCK","LOCK"},{"Uyku","SLEEP","MOON"},{"Yeniden başlat","RESTART","RESTART"},{"Kapat","SHUTDOWN","POWER"}};
  for(final String[] item:items){
   if(choices==null||(phone&&choices.getChildCount()==2)){int above=choices==null?phone?16:22:10;choices=new LinearLayout(this);LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,dp(phone?104:150));cp.setMargins(-dp(5),dp(above),-dp(5),0);card.addView(choices,cp);}
   Button b=new DeckButton(this);b.setText(item[0]);b.setTextSize(phone?16:18);b.setTextColor(Color.WHITE);b.setBackground(surface(item[1].equals("SHUTDOWN")?RED:BG));symbol(b,item[2],34,true);
   LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(0,-1,1);bp.setMargins(dp(5),0,dp(5),0);choices.addView(b,bp);powerButtons.add(b);
   b.setOnClickListener(new View.OnClickListener(){public void onClick(View v){choosePower(item[1]);}});
  }
  powerConfirm=new LinearLayout(this);powerConfirm.setOrientation(1);powerConfirm.setVisibility(View.GONE);powerConfirm.setPadding(0,dp(22),0,0);card.addView(powerConfirm);
  powerQuestion=text(powerConfirm,phone?18:21,Color.WHITE,phone?2:1);powerDetail=text(powerConfirm,phone?14:15,MUTED,phone?4:2);powerDetail.setPadding(0,dp(6),0,0);
  LinearLayout answers=new LinearLayout(this);answers.setGravity(Gravity.RIGHT);LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(-1,dp(64));ap.setMargins(0,dp(16),-dp(5),0);powerConfirm.addView(answers,ap);
  Button no=new DeckButton(this);no.setText("Vazgeç");no.setTextSize(17);no.setTextColor(Color.WHITE);no.setBackground(surface(BG));
  answers.addView(no,phone?new LinearLayout.LayoutParams(0,-1,1):new LinearLayout.LayoutParams(dp(200),-1));no.setOnClickListener(new View.OnClickListener(){public void onClick(View v){powerConfirm.setVisibility(View.GONE);}});
  powerYes=new DeckButton(this);powerYes.setTextSize(17);powerYes.setTextColor(Color.WHITE);powerYes.setBackground(surface(RED));
  LinearLayout.LayoutParams yp=phone?new LinearLayout.LayoutParams(0,-1,1.4f):new LinearLayout.LayoutParams(dp(280),-1);yp.setMargins(dp(10),0,dp(5),0);answers.addView(powerYes,yp);
  powerYes.setOnClickListener(new View.OnClickListener(){public void onClick(View v){
   String choice=powerChoice;if(choice==null||!connected)return;send("POWER:"+choice);hidePower();
   message(choice.equals("SLEEP")?"Bilgisayar uyku moduna geçiyor.":choice.equals("RESTART")?"Bilgisayar 20 saniye içinde yeniden başlayacak.":"Bilgisayar 20 saniye içinde kapanacak.");
  }});
 }
 private void choosePower(String kind){
  if(!connected)return;
  if(kind.equals("LOCK")){send("LOCK");hidePower();message("Bilgisayar kilitleniyor.");return;}
  powerChoice=kind;boolean sleep=kind.equals("SLEEP");
  put(powerQuestion,sleep?"Bilgisayar uyku moduna geçsin mi?":kind.equals("RESTART")?"Bilgisayar yeniden başlatılsın mı?":"Bilgisayar kapatılsın mı?");
  put(powerDetail,sleep?"Tabletin bağlantısı bilgisayar uyanana kadar kesilir.":"Kaydedilmemiş işler kaybolabilir. 20 saniye içinde başlıktaki kırmızı düğmeyle iptal edebilirsin.");
  put(powerYes,sleep?"Uyku moduna geç":kind.equals("RESTART")?"Yeniden başlat":"Kapat");
  powerConfirm.setVisibility(View.VISIBLE);
 }
 void showPower(){powerChoice=null;powerConfirm.setVisibility(View.GONE);updatePower();powerPanel.setVisibility(View.VISIBLE);}
 private void hidePower(){powerPanel.setVisibility(View.GONE);powerChoice=null;}
 private void updatePower(){
  for(Button b:powerButtons){b.setEnabled(connected);b.setAlpha(connected?1f:.4f);}
  powerYes.setEnabled(connected);
  if(!connected)powerConfirm.setVisibility(View.GONE);
  put(powerNote,!connected?"Bilgisayar bağlantısı yok; bağlantı gelince kullanılabilir.":power!=null?"Bir kapatma zaten sürüyor; başlıktaki kırmızı düğmeyle iptal edebilirsin.":"Bilgisayar için ne yapılsın?");
 }

 // ---- Clock mode --------------------------------------------------------------------------------------

 private void buildNight(FrameLayout shell){
  night=new LinearLayout(this);night.setOrientation(1);night.setGravity(Gravity.CENTER);night.setBackgroundColor(Color.BLACK);night.setVisibility(View.GONE);
  shell.addView(night,new FrameLayout.LayoutParams(-1,-1));
  nightBlock=new LinearLayout(this);nightBlock.setOrientation(1);nightBlock.setGravity(Gravity.CENTER_HORIZONTAL);night.addView(nightBlock);
  nightClock=label("",170);nightClock.setTypeface(Typeface.create("sans-serif-thin",Typeface.NORMAL));nightClock.setTextColor(0xffaab6c4);nightBlock.addView(nightClock);
  nightDate=label("",30);nightDate.setTextColor(0xff657386);nightBlock.addView(nightDate);
  nightMedia=label("",20);nightMedia.setTextColor(0xff4f5b6a);nightMedia.setSingleLine(true);nightMedia.setEllipsize(TextUtils.TruncateAt.END);nightMedia.setPadding(0,dp(34),0,0);
  nightBlock.addView(nightMedia,new LinearLayout.LayoutParams(dp(900),-2));
  TextView hint=label("Çıkmak için ekrana dokun",14);hint.setTextColor(0xff353e4a);hint.setPadding(0,dp(46),0,0);nightBlock.addView(hint);
 }
 /** The large clock, dimmed; the next touch anywhere only closes it. */
 void showNight(){
  if(night.getVisibility()==View.VISIBLE)return;
  hidePower();night.setVisibility(View.VISIBLE);nightMinute=-1;dim(true);tickNight();
 }
 private void hideNight(){night.setVisibility(View.GONE);dim(false);lastTouch=SystemClock.elapsedRealtime();}
 private void dim(boolean on){WindowManager.LayoutParams p=getWindow().getAttributes();p.screenBrightness=on?.08f:WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;getWindow().setAttributes(p);}
 private void tickNight(){
  if(phone)return; // it sleeps like any other app
  if(night.getVisibility()!=View.VISIBLE){if(SystemClock.elapsedRealtime()-lastTouch>NIGHT_AFTER)showNight();return;}
  Locale tr=new Locale("tr","TR");long millis=System.currentTimeMillis()+clockOffset;Date now=new Date(millis);
  put(nightClock,new SimpleDateFormat("HH:mm",tr).format(now));put(nightDate,new SimpleDateFormat("d MMMM EEEE",tr).format(now));
  String song=connected&&media!=null?media.optString("Title"):"",artist=connected&&media!=null?media.optString("Artist"):"";
  put(nightMedia,song.length()==0?"":"Çalıyor: "+song+(artist.length()>0?" · "+artist:""));
  // The block moves a little every minute so the still picture does not mark the screen.
  long minute=millis/60000;
  if(minute!=nightMinute){nightMinute=minute;Random r=new Random(minute);nightBlock.setTranslationX((r.nextFloat()-.5f)*dp(120));nightBlock.setTranslationY((r.nextFloat()-.5f)*dp(90));}
 }
 public boolean dispatchTouchEvent(MotionEvent e){
  lastTouch=SystemClock.elapsedRealtime();
  if(e.getActionMasked()==MotionEvent.ACTION_DOWN&&night.getVisibility()==View.VISIBLE){hideNight();swallow=true;}
  if(swallow){if(e.getActionMasked()==MotionEvent.ACTION_UP||e.getActionMasked()==MotionEvent.ACTION_CANCEL)swallow=false;return true;}
  return super.dispatchTouchEvent(e);
 }
 public void onBackPressed(){
  if(night.getVisibility()==View.VISIBLE){hideNight();return;}
  if(powerPanel.getVisibility()==View.VISIBLE){hidePower();return;}
  super.onBackPressed();
 }
 void open(int id){for(Page p:pages)if(p.id()==id){open(p);return;}}
 // "am start -n local.usbses/.MainActivity --ei page 7" opens a page by its id (Test-Pages.ps1 starts on a quiet one).
 protected void onNewIntent(android.content.Intent intent){super.onNewIntent(intent);openRequested(intent);}
 private void openRequested(android.content.Intent intent){if(intent!=null&&intent.hasExtra("page"))open(intent.getIntExtra("page",HOME));}
 /** Builds the open page again, keeping its scroll position. */
 private void rebuild(){
  final int y=current.scroll==null?0:current.scroll.getScrollY();open(current);
  final ScrollView s=current.scroll;if(s!=null)s.post(new Runnable(){public void run(){s.scrollTo(0,y);}});
 }
 private void tickClock(){
  Locale tr=new Locale("tr","TR");Date now=new Date(System.currentTimeMillis()+clockOffset);
  put(clock,new SimpleDateFormat("HH:mm",tr).format(now));put(date,new SimpleDateFormat("d MMMM EEEE",tr).format(now));
 }
 // versionName from AndroidManifest.xml, so the rail always shows the build that is installed.
 private String appVersion(){try{return getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(android.content.pm.PackageManager.NameNotFoundException e){return "?";}}

 /** Brings the shared controls and the open page in step with the state. */
 void refresh(){
  int tone=connected?GREEN:AMBER;
  put(status,connected?(overWifi?"● Wi-Fi bağlı":"● USB bağlı"):"○ Bağlantı yok");status.setTextColor(tone);
  if(!Integer.valueOf(tone).equals(status.getTag())){status.setTag(tone);GradientDrawable pill=new GradientDrawable();pill.setColor(mix(BG,tone,.12f));pill.setStroke(dp(1),mix(BG,tone,.45f));pill.setCornerRadius(dp(20));status.setBackground(pill);}
  showOffline();
  boolean micShown=connected&&mic>=0;micBadge.setVisibility(micShown?View.VISIBLE:View.GONE);
  if(micShown&&!Integer.valueOf(mic).equals(micBadge.getTag())){
   micBadge.setTag(mic);int micTone=mic==1?0xfff87171:GREEN;micBadge.setImageDrawable(new DeckSymbol(mic==1?"MIC_OFF":"MIC").color(micTone));micBadge.setContentDescription(mic==1?"Mikrofon kapalı":"Mikrofon açık");
   GradientDrawable ring=new GradientDrawable();ring.setShape(GradientDrawable.OVAL);ring.setColor(mix(BG,micTone,.12f));ring.setStroke(dp(1),mix(BG,micTone,.45f));micBadge.setBackground(ring);
  }
  boolean counting=connected&&power!=null;powerPill.setVisibility(counting?View.VISIBLE:View.GONE);
  if(counting)put(powerPill,(power.optString("Kind").equals("RESTART")?"Yeniden başlatılıyor":"Kapanıyor")+" · "+power.optInt("Seconds")+" sn  ·  İptal");
  if(powerPanel.getVisibility()==View.VISIBLE)updatePower();
  for(Button b:actionButtons){
   String command=(String)b.getTag();boolean ok=connected||command.startsWith("PAGE:");
   if(command.startsWith("LAUNCH:")){JSONObject app=launcher(command);ok=connected&&app!=null&&app.optBoolean("Available",true);if(app!=null)put(b,app.optString("Name"));}
   b.setEnabled(ok);b.setAlpha(ok?1f:.4f);
  }
  for(Button b:audioButtons){b.setEnabled(connected&&volume>=0);b.setAlpha(b.isEnabled()?1f:.4f);}
  if(levelLabel!=null&&!dragging)put(levelLabel,!connected?"—":volume<0?"Ses aygıtı yok":"%"+volume);
  if(slider!=null){slider.setEnabled(connected&&volume>=0);if(!dragging&&volume>=0)slider.setProgress(volume);}
  if(muteButton!=null){boolean off=connected&&mute==1;put(muteButton,!connected?"Ses":off?"Ses kapalı":"Ses açık");paint(muteButton,off?RED:TILE);symbol(muteButton,off?"MUTED":"SPEAKER",22,false);}
  if(micButton!=null){boolean off=connected&&mic==1;micButton.setEnabled(connected&&mic>=0);micButton.setAlpha(micButton.isEnabled()?1f:.4f);put(micButton,!connected?"Mikrofon":mic<0?"Mikrofon yok":off?"Mikrofon kapalı":"Mikrofon açık");paint(micButton,off?RED:TILE);symbol(micButton,off?"MIC_OFF":"MIC",22,false);}
  current.refresh();
 }

 // ---- Shared view helpers ---------------------------------------------------------------------------

 int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
 TextView label(String text,int size){TextView t=new TextView(this);t.setText(text);t.setTextSize(size);t.setTextColor(Color.WHITE);t.setGravity(Gravity.CENTER);return t;}
 /** Left-aligned text of at most lines lines, ending in "…". */
 TextView text(LinearLayout parent,int size,int color,int lines){TextView t=label("",size);t.setTextColor(color);t.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL);t.setMaxLines(lines);t.setEllipsize(TextUtils.TruncateAt.END);parent.addView(t,new LinearLayout.LayoutParams(-1,-2));return t;}
 /** A small bold caption above a group ("ÇIKIŞ CİHAZI"). */
 TextView section(LinearLayout parent,String caption){TextView t=label(caption,13);t.setTypeface(null,Typeface.BOLD);t.setTextColor(accent());t.setGravity(Gravity.LEFT);t.setPadding(dp(6),dp(10),0,dp(6));parent.addView(t,new LinearLayout.LayoutParams(-1,-2));return t;}
 /** Sets text only when it differs: setText always lays the view out again, and refresh runs up to ten times a second. */
 static void put(TextView t,CharSequence s){if(!TextUtils.equals(t.getText(),s))t.setText(s);}
 /** Gives v a surface of color, unless it already has one. */
 void paint(View v,int color){Object old=v.getTag(0x7f010002);if(old instanceof Integer&&(Integer)old==color)return;v.setTag(0x7f010002,color);v.setBackground(surface(color));}
 /** a blended toward b by t (0..1), opaque. */
 static int mix(int a,int b,float t){return 0xff000000|(int)(((a>>16)&255)*(1-t)+((b>>16)&255)*t)<<16|(int)(((a>>8)&255)*(1-t)+((b>>8)&255)*t)<<8|(int)((a&255)*(1-t)+(b&255)*t);}
 /** A soft tint of color for selected or highlighted controls (a pinned item, for one). */
 static int tint(int color){return mix(TILE,color,.14f);}
 /** The rounded background of cards and buttons: a faint top light, a thin edge, lighter while pressed. */
 Drawable surface(int color){
  android.graphics.drawable.StateListDrawable s=new android.graphics.drawable.StateListDrawable();
  s.addState(new int[]{android.R.attr.state_pressed},panel(mix(color,Color.WHITE,.12f),color));
  s.addState(new int[0],panel(color,color));
  return s;
 }
 private GradientDrawable panel(int fill,int base){
  GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{mix(fill,Color.WHITE,.035f),fill});d.setCornerRadius(dp(14));
  d.setStroke(dp(1),base==BLUE?0xff3c6387:base==RED?0xff8a4a57:base==RAIL?base:mix(base,0xff8fa3b8,.14f));return d;
 }
 /** A row (or, with heightDp &gt; 0, a fixed-height row) of the body or of a card. */
 LinearLayout band(LinearLayout parent,float weight,int heightDp){LinearLayout r=new LinearLayout(this);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,heightDp>0?dp(heightDp):0,weight);p.setMargins(0,dp(5),0,dp(5));parent.addView(r,p);return r;}
 /** A rounded panel taking weight of a row. */
 LinearLayout card(LinearLayout parent,float weight){
  LinearLayout card=new LinearLayout(this);card.setOrientation(1);card.setPadding(dp(18),dp(14),dp(18),dp(14));card.setBackground(surface(TILE));
  LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-1,weight);p.setMargins(dp(5),0,dp(5),0);parent.addView(card,p);return card;
 }
 /** A button that sends command; it shares its parent's length with its siblings. */
 Button button(LinearLayout parent,String name,final String command,int color){
  Button b=new DeckButton(this);b.setText(name);b.setTextSize(20);b.setTextColor(Color.WHITE);b.setBackground(surface(color));b.setGravity(Gravity.CENTER);b.setPadding(dp(10),dp(8),dp(10),dp(8));b.setTag(command);symbol(b,command,32,true);
  boolean column=parent.getOrientation()==LinearLayout.VERTICAL;
  LinearLayout.LayoutParams p=column?new LinearLayout.LayoutParams(-1,0,1):new LinearLayout.LayoutParams(0,-1,1);if(column)p.setMargins(0,dp(5),0,dp(5));else p.setMargins(dp(5),0,dp(5),0);
  parent.addView(b,p);actionButtons.add(b);
  b.setOnClickListener(new View.OnClickListener(){public void onClick(View v){if(!suppressClick)activate(command);}});
  return b;
 }
 /** An icon-only square button. */
 Button iconButton(LinearLayout parent,String command,String icon,int sizeDp,int color,String description){
  Button b=button(parent,"",command,color);b.setPadding(0,0,0,0);b.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp),dp(sizeDp)));symbol(b,icon,22,true);b.setContentDescription(description);return b;
 }
 /** An empty cell with a button's margins, so the last row of a grid lines up. */
 void spacer(LinearLayout row){View v=new View(this);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-1,1);p.setMargins(dp(5),0,dp(5),0);row.addView(v,p);}
 /** Puts a line icon on a button: above the label (top) or before it. Commands map to their icon. */
 void symbol(Button b,String key,int size,boolean top){
  String kind=key.split(":")[0];
  if(key.startsWith("PAGE:")){int n=Integer.parseInt(key.substring(5));kind=n==SOUND?"OUTPUT":n==LAUNCH?"GRID":n==CLIPS?"PASTE":"HOME";}
  if(kind.equals("TASKMGR"))kind="TASKS";
  if(kind.equals("CLIP"))kind="PASTE";
  if(kind.equals("CLIPREMOVE"))kind="TRASH";
  if(kind.equals("CLIPPIN"))kind="PIN";
  if(kind.equals("CLIPHIDE"))kind="EYE";
  if(kind.equals("EDITAPPS")||kind.equals("EDITKEYS"))kind="EDIT";
  if(kind.equals("HOTKEY"))kind="KEYBOARD";
  if(kind.equals("APPMUTE"))kind="SPEAKER";
  if(kind.equals("LAUNCH")||kind.equals("APPSET"))return;
  String marker=kind+":"+size+":"+top;
  if(marker.equals(b.getTag(0x7f010001)))return;
  b.setTag(0x7f010001,marker);
  Drawable d=new DeckSymbol(kind);d.setBounds(0,0,dp(size),dp(size));
  b.setCompoundDrawables(top?null:d,top?d:null,null,null);b.setCompoundDrawablePadding(dp(top?8:12));
 }
 /** The app's icon from the bridge above its name. */
 void appIcon(Button button,JSONObject app,int sizeDp){
  if(app==null)return;String data=app.optString("Icon");if(data.length()==0)return;
  try{Bitmap bitmap=appIcons.get(data);if(bitmap==null){byte[] bytes=Base64.decode(data,Base64.DEFAULT);bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.length);if(bitmap==null)return;appIcons.put(data,bitmap);}
   BitmapDrawable icon=new BitmapDrawable(getResources(),bitmap);icon.setBounds(0,0,dp(sizeDp),dp(sizeDp));button.setCompoundDrawables(null,icon,null,null);button.setTag(0x7f010001,null);button.requestLayout();
  }catch(IllegalArgumentException ignored){}
 }
 /** A program's icon for the Sound page, once the bridge has sent it; null until then. */
 Bitmap programIcon(String id){return programIcons.get(id);}
 /** The system volume slider; it sends the level once the finger lifts. */
 void volumeSlider(LinearLayout parent){
  slider=new SeekBar(this);slider.setMax(100);slider.setContentDescription("Bilgisayar ses seviyesi");parent.addView(slider,new LinearLayout.LayoutParams(0,dp(56),1));
  slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   public void onStartTrackingTouch(SeekBar s){dragging=true;}
   public void onProgressChanged(SeekBar s,int value,boolean user){if(user&&levelLabel!=null)levelLabel.setText("%"+value);}
   public void onStopTrackingTouch(SeekBar s){send("SET:"+s.getProgress());dragging=false;}
  });
 }
 /** Repeats command while the button is held (volume up and down). */
 void hold(Button b,final String command){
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
 String decimal(double n){return String.format(new Locale("tr","TR"),"%.1f",n);}
 JSONObject find(JSONArray list,String id){for(int i=0;i<list.length();i++){JSONObject o=list.optJSONObject(i);if(o!=null&&o.optString("Id").equals(id))return o;}return null;}
 JSONObject launcher(String command){for(int i=0;i<launchers.length();i++){JSONObject app=launchers.optJSONObject(i);if(app!=null&&app.optString("Command").equals(command))return app;}return null;}
 String signature(JSONArray list){StringBuilder s=new StringBuilder();for(int i=0;i<list.length();i++){JSONObject o=list.optJSONObject(i);if(o!=null)s.append(o.optString("Id")).append(o.optString("Name")).append('|');}return s.toString();}

 // ---- Commands ----------------------------------------------------------------------------------------

 void send(String command){
  if(!connected)return;
  if(command.startsWith("SET:")||command.startsWith("APPSET:")){String prefix=command.substring(0,command.lastIndexOf(':')+1);for(String old:commands){if(old.startsWith(prefix))commands.remove(old);}}
  if(!commands.offer(command))return;
  if(!(command.equals("UP")||command.equals("DOWN")||command.startsWith("SET:")||command.startsWith("APP")||command.startsWith("CLIP")||command.startsWith("OUTPUT:")||command.equals("MIC")||command.equals("MUTE")||command.equals("PLAY")||command.equals("PREV")||command.equals("NEXT")||command.startsWith("EDIT")||command.startsWith("POWER:")))message("Komut gönderildi");
 }
 void message(String text){if(toast!=null)toast.cancel();toast=Toast.makeText(this,text,Toast.LENGTH_SHORT);toast.show();}
 void activate(String command){
  if(command.startsWith("PAGE:")){open(Integer.parseInt(command.substring(5)));return;}
  send(command);if(command.equals("EDITAPPS"))message("Uygulama düzenleyicisi bilgisayarda açılıyor.");if(command.equals("EDITKEYS"))message("Kısayol düzenleyicisi bilgisayarda açılıyor.");
 }

 // ---- Connection --------------------------------------------------------------------------------------

 private void receive(final String line){
  if(line.equals(lastState)&&connected)return;lastState=line;
  try{
   final JSONObject state=new JSONObject(line.substring(6));
   runOnUiThread(new Runnable(){public void run(){
    boolean wasConnected=connected;connected=true;
    volume=state.optInt("Volume",-1);mute=state.optInt("Mute",-1);mic=state.optInt("Mic",-1);
    apps=state.optJSONArray("Apps");outputs=state.optJSONArray("Outputs");if(apps==null)apps=new JSONArray();if(outputs==null)outputs=new JSONArray();
    boolean launchersChanged=false;
    if(state.has("Launchers")){JSONArray fresh=state.optJSONArray("Launchers");if(fresh==null)fresh=new JSONArray();launchersChanged=!launchers.toString().equals(fresh.toString());launchers=fresh;if(launchersChanged)appIcons.clear();}
    if(state.has("Hotkeys")){JSONArray fresh=state.optJSONArray("Hotkeys");if(fresh==null)fresh=new JSONArray();if(!hotkeys.toString().equals(fresh.toString())){hotkeys=fresh;launchersChanged=true;}}
    power=state.optJSONObject("Power");
    JSONObject icons=state.optJSONObject("AppIcons");
    if(icons!=null){Iterator<String> keys=icons.keys();while(keys.hasNext()){String id=keys.next();try{byte[] bytes=Base64.decode(icons.optString(id),Base64.DEFAULT);Bitmap b=BitmapFactory.decodeByteArray(bytes,0,bytes.length);if(b!=null)programIcons.put(id,b);}catch(IllegalArgumentException ignored){}}}
    if(state.has("Computer")){JSONObject fresh=state.optJSONObject("Computer");if(fresh!=null){if(fresh.optLong("SampleTime")!=computer.optLong("SampleTime"))computerReceived=SystemClock.elapsedRealtime();computer=fresh;}}
    if(state.has("Media"))readMedia(state);
    if(state.has("Time")){ // the computer's local time, read in the tablet's time zone: only the difference matters
     try{Date pc=new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss",Locale.US).parse(state.optString("Time"));clockOffset=pc.getTime()-System.currentTimeMillis();getPreferences(0).edit().putLong("clockOffset",clockOffset).apply();tickClock();}catch(ParseException ignored){}
    }
    historyStatus=state.optString("HistoryStatus","unavailable");
    if(current.id()==CLIPS&&state.has("Clips")){clips=state.optJSONArray("Clips");if(clips==null)clips=new JSONArray();}
    if(current.outdated(wasConnected,launchersChanged))rebuild();else refresh();
    int ack=state.optInt("PasteAck");if(ack!=lastPasteAck){lastPasteAck=ack;if(wasConnected)message("Yapıştır komutu gönderildi.");}
    int err=state.optInt("ErrorId");if(err!=lastError){lastError=err;String kind=state.optString("Error");if(err!=0)message(kind.equals("busy")?"Önceki makro hâlâ çalışıyor; bitince yeniden dene.":kind.equals("hotkey")?"Kısayol çalıştırılamadı. Bilgisayardan kısayolu kontrol et.":kind.equals("power")?"Bilgisayar bu işleme izin vermedi.":state.optString("Error").equals("pin")?"En fazla 20 metin sabitlenebilir.":state.optString("Error").equals("clipboard")?"Metin yapıştırılamadı. Yazı alanını seçip yeniden dene.":state.optString("Error").equals("launcher")?"Uygulama açılamadı. Bilgisayardan kısayolunu kontrol et.":"İşlem uygulanamadı. Uygulama veya ses aygıtı artık kullanılamıyor olabilir.");}
   }});
  }catch(JSONException ignored){}
 }
 // Now playing (sent while Home is open); the position is anchored here and moved forward by the page each second.
 private void readMedia(JSONObject state){
  JSONObject fresh=state.optJSONObject("Media");
  if(fresh==null){media=null;mediaPos=-1;return;}
  int position=fresh.optInt("Position",-1);
  if(media==null||position!=media.optInt("Position",-2)||fresh.optBoolean("Playing")!=media.optBoolean("Playing")){mediaPos=position;mediaPosAt=SystemClock.elapsedRealtime();}
  media=fresh;
  int art=fresh.optInt("ArtworkId");
  if(art==0){mediaArt=null;mediaArtId=0;}
  else if(state.has("Artwork")&&art!=mediaArtId){
   mediaArt=null;mediaArtId=art;String data=state.optString("Artwork");
   if(data.length()>0){try{byte[] bytes=Base64.decode(data,Base64.DEFAULT);mediaArt=BitmapFactory.decodeByteArray(bytes,0,bytes.length);}catch(IllegalArgumentException ignored){}}
  }
 }
 private void disconnected(){
  if(connected)offlineSince=SystemClock.elapsedRealtime(); // a refused attempt while already down keeps the first time
  connected=false;commands.clear();lastState="";
  runOnUiThread(new Runnable(){public void run(){stopHold();dragging=false;volume=mute=mic=-1;power=null;media=null;mediaArt=null;mediaArtId=0;mediaPos=-1;clips=new JSONArray();if(current.id()==CLIPS)rebuild();else refresh();}});
 }
 /**
  * Mutual proof of the USB key before anything else crosses the socket (see UsbKey):
  * bridge "HELLO5|clientNonce" → app "AUTH5|serverNonce|serverProof" → bridge "AUTH5|clientProof".
  * The bridge checks serverProof before it sends any state, so an app squatting on this port learns nothing.
  */
 private boolean authenticate(BufferedReader in,PrintWriter out) throws IOException {
  String hello=in.readLine();
  if(hello==null)return false;
  if(hello.startsWith("POLL4|")){linkNote="Bilgisayar yardımcısı eski · Güncelle";return false;}
  if(!hello.startsWith("HELLO5|")||!UsbKey.isHex64(hello.substring(7)))return false;
  String clientNonce=hello.substring(7),serverNonce=UsbKey.nonce(),key=UsbKey.get(this);
  out.println("AUTH5|"+serverNonce+"|"+UsbKey.proof(key,"server",clientNonce,serverNonce));
  if(out.checkError())return false;
  String answer=in.readLine();
  if(answer==null||!answer.startsWith("AUTH5|")||!UsbKey.matches(answer.substring(6),UsbKey.proof(key,"client",clientNonce,serverNonce))){linkNote="Bağlantı doğrulanamadı";return false;}
  return true;
 }
 /**
  * Exchanges state and commands with the bridge until the link ends. Only one link is served at a time: a newly
  * verified one ends the other, so plugging the cable in takes over from Wi-Fi at once.
  */
 @Override public void converse(Link link,boolean throughWifi){
  Link old=session;if(old!=null)try{old.close();}catch(IOException ignored){}
  synchronized(sessionLock){
   session=link;overWifi=throughWifi;linkNote=null;
   try{
    String line;
    while(running&&(line=link.read())!=null){
     if(!line.startsWith("POLL4|"))break;
     receive(line);String command=commands.poll();link.write("VIEW:"+view+"|"+(command==null?"NONE":command));
    }
   }catch(IOException ignored){}finally{session=null;disconnected();}
  }
 }
 /** The USB link: adb forwards the bridge's connection to this port, which listens on the tablet itself only. */
 private void serve(){
  try{
   server=new ServerSocket(18765,1,InetAddress.getByName("127.0.0.1"));
   while(running){
    try{
     client=server.accept();client.setSoTimeout(4000);
     BufferedReader in=new BufferedReader(new InputStreamReader(client.getInputStream(),"UTF-8"));
     PrintWriter out=new PrintWriter(new OutputStreamWriter(client.getOutputStream(),"UTF-8"),true);
     if(authenticate(in,out))converse(new Link.Usb(client,in,out),false);
    }catch(IOException ignored){}finally{try{if(client!=null)client.close();}catch(IOException ignored){}}
   }
  }catch(IOException e){runOnUiThread(new Runnable(){public void run(){status.setText("Uygulamayı yeniden açın");}});}
 }
 // The network port is open only while the app is on the screen, so a phone in a pocket neither listens nor drains.
 protected void onStart(){super.onStart();wifi=new WifiServer(this,this);wifi.start();}
 protected void onStop(){wifi.stop();super.onStop();}
 protected void onPause(){stopHold();commands.clear();super.onPause();}
 protected void onDestroy(){running=false;stopHold();try{if(client!=null)client.close();}catch(Exception ignored){}try{if(server!=null)server.close();}catch(Exception ignored){}super.onDestroy();}
}
