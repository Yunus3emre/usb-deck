package local.usbses;

import android.graphics.Color;
import android.view.View;
import android.widget.*;
import org.json.JSONObject;

/**
 * Keyboard shortcuts for the active window on top (the built-in four, then the user's own shortcuts and macros from
 * Kisayollar.json), the computer's apps (added from the PC) below. The whole page scrolls.
 */
final class LaunchPage extends Page {
 private final int columns;
 private static final String[][] SHORTCUTS={{"Kopyala\nCtrl + C","COPY"},{"Yapıştır\nCtrl + V","PASTE"},{"Geri al\nCtrl + Z","UNDO"},{"Ekran alıntısı\nWin + Shift + S","SHOT"}};

 LaunchPage(MainActivity activity){super(activity);columns=activity.phone?3:5;}
 int id(){return MainActivity.LAUNCH;}
 String title(){return "Kısayollar";}
 String icon(){return "GRID";}
 int accent(){return 0xffc4b5fd;}

 void build(LinearLayout body,LinearLayout tools){
  boolean phone=a.phone;int text=phone?14:17,small=phone?13:16;
  if(phone)a.iconButton(tools,"EDITAPPS","EDIT",44,MainActivity.TILE,"Uygulamaları düzenle");
  else{
  Button edit=new DeckButton(a);edit.setText("Uygulamaları düzenle");a.symbol(edit,"EDIT",18,false);edit.setTextSize(14);edit.setTextColor(Color.WHITE);edit.setBackground(a.surface(MainActivity.TILE));edit.setPadding(a.dp(16),0,a.dp(18),0);edit.setTag("EDITAPPS");
  tools.addView(edit,new LinearLayout.LayoutParams(-2,a.dp(50)));a.actionButtons.add(edit);
  edit.setOnClickListener(new View.OnClickListener(){public void onClick(View v){a.activate("EDITAPPS");}});
  }

  scroll=new ScrollView(a);LinearLayout content=new LinearLayout(a);content.setOrientation(1);scroll.addView(content);body.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));

  // Shortcuts act on whatever window is active on the computer; the last tile opens the shortcut editor there.
  a.section(content,"ETKİN PENCERE");
  int count=SHORTCUTS.length+a.hotkeys.length()+1;LinearLayout row=null;
  for(int i=0;i<count;i++){
   if(i%columns==0)row=row(content,phone?116:104);
   if(i<SHORTCUTS.length){Button b=a.button(row,SHORTCUTS[i][0],SHORTCUTS[i][1],MainActivity.TILE);b.setTextSize(text);a.symbol(b,SHORTCUTS[i][1],24,true);continue;}
   if(i==count-1){Button add=a.button(row,a.hotkeys.length()==0?"Kısayol ekle\nkendi tuşların, makrolar":"Kısayol ekle\nveya düzenle","EDITKEYS",MainActivity.BG);add.setTextSize(small);add.setTextColor(MainActivity.MUTED);a.symbol(add,"PLUS",24,true);continue;}
   JSONObject key=a.hotkeys.optJSONObject(i-SHORTCUTS.length);if(key==null){a.spacer(row);continue;}
   Button b=a.button(row,key.optString("Name")+"\n"+key.optString("Detail"),key.optString("Command"),MainActivity.TILE);b.setTextSize(text);a.symbol(b,key.optBoolean("Macro")?"BOLT":"KEYBOARD",24,true);
  }
  pad(row,count);

  a.section(content,"UYGULAMALAR");
  if(a.launchers.length()==0){TextView empty=a.label(a.connected?"Henüz uygulama yok.\nSağ üstteki düğmeyle bilgisayardan ekleyebilirsin.":"Uygulamalar için bilgisayar bağlantısı bekleniyor…",18);empty.setTextColor(MainActivity.MUTED);empty.setPadding(0,a.dp(40),0,0);content.addView(empty);return;}
  // The apps, then an "Ekle" tile that opens the editor on the computer; the last row is padded so tiles line up.
  count=a.launchers.length()+1;
  for(int i=0;i<count;i++){
   if(i%columns==0)row=row(content,phone?122:150);
   if(i==count-1){Button add=a.button(row,"Ekle","EDITAPPS",MainActivity.BG);add.setTextSize(small);add.setTextColor(MainActivity.MUTED);a.symbol(add,"PLUS",30,true);add.setContentDescription("Uygulama ekle");continue;}
   JSONObject app=a.launchers.optJSONObject(i);if(app==null){a.spacer(row);continue;}
   Button b=a.button(row,app.optString("Name"),app.optString("Command"),MainActivity.TILE);b.setTextSize(small);a.appIcon(b,app,phone?44:52);
  }
  pad(row,count);
 }
 private LinearLayout row(LinearLayout parent,int heightDp){LinearLayout row=new LinearLayout(a);LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,a.dp(heightDp));rp.setMargins(0,0,0,a.dp(10));parent.addView(row,rp);return row;}
 private void pad(LinearLayout row,int count){for(int i=count%columns==0?0:columns-count%columns;i>0;i--)a.spacer(row);}

 boolean outdated(boolean wasConnected,boolean launchersChanged){return launchersChanged||(!wasConnected&&a.launchers.length()==0);}
}
