package local.usbses;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.Layout;
import android.text.SpannableString;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.widget.Button;

/**
 * Draws a top icon and its label as one centred group (Android 4.4 pins top compound icons to the edge).
 * A second text line ("Kopyala\nCtrl + C") is drawn smaller and muted; an empty label centres the icon alone.
 */
final class DeckButton extends Button {
 private StaticLayout cachedLayout;private String cachedText="";private int cachedWidth;private float cachedSize;

 DeckButton(Context context){super(context);setAllCaps(false);setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));}
 private int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}

 @Override protected void onDraw(Canvas canvas){
  Drawable icon=getCompoundDrawables()[1];
  if(icon==null){super.onDraw(canvas);return;} // the pressed look comes from the background (MainActivity.surface)
  int width=Math.max(1,getWidth()-dp(28));TextPaint paint=getPaint();paint.setColor(getCurrentTextColor());
  String content=getText().toString();
  if(cachedLayout==null||cachedWidth!=width||cachedSize!=paint.getTextSize()||!content.equals(cachedText)){
   cachedText=content;cachedWidth=width;cachedSize=paint.getTextSize();SpannableString styled=new SpannableString(content);int split=content.indexOf('\n');
   if(split>=0&&split+1<content.length()){styled.setSpan(new RelativeSizeSpan(.78f),split+1,content.length(),0);styled.setSpan(new ForegroundColorSpan(MainActivity.MUTED),split+1,content.length(),0);}
   cachedLayout=new StaticLayout(styled,paint,width,Layout.Alignment.ALIGN_CENTER,1.15f,0,false);
  }
  int iw=icon.getBounds().width(),ih=icon.getBounds().height(),textHeight=content.length()==0?0:cachedLayout.getHeight(),gap=textHeight==0?0:dp(getHeight()<dp(85)?5:12);
  float top=Math.max(dp(3),(getHeight()-ih-gap-textHeight)/2f);
  int save=canvas.save();if(isPressed())canvas.translate(0,dp(1));
  canvas.save();canvas.translate((getWidth()-iw)/2f,top);icon.draw(canvas);canvas.restore();
  canvas.translate((getWidth()-width)/2f,top+ih+gap);cachedLayout.draw(canvas);canvas.restoreToCount(save);
 }
}
