package local.usbses;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** Line icons drawn on a 24×24 grid with Canvas strokes: works on Android 4.4 without emoji fonts or vector resources. */
final class DeckSymbol extends Drawable {
 final String kind;
 private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
 private Canvas c;

 DeckSymbol(String k){kind=k;p.setColor(Color.WHITE);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.8f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);}
 private void line(float... xy){Path path=new Path();path.moveTo(xy[0],xy[1]);for(int i=2;i<xy.length;i+=2)path.lineTo(xy[i],xy[i+1]);c.drawPath(path,p);}
 private void rect(float l,float t,float r,float b){c.drawRect(l,t,r,b,p);}
 /** Draws in color instead of white. */
 DeckSymbol color(int color){p.setColor(color);invalidateSelf();return this;}

 public void draw(Canvas canvas){
  c=canvas;int save=c.save();c.translate(getBounds().left,getBounds().top);c.scale(getBounds().width()/24f,getBounds().height()/24f);
  if(kind.equals("UP")||kind.equals("DOWN")||kind.equals("MUTE")||kind.equals("MUTED")||kind.equals("SPEAKER")){
   line(3,9,7,9,12,5,12,19,7,15,3,15,3,9);
   if(kind.equals("MUTE")||kind.equals("MUTED")){line(16,9,22,15);line(22,9,16,15);}else if(kind.equals("UP")||kind.equals("DOWN")){line(16,12,22,12);if(kind.equals("UP"))line(19,9,19,15);}else{c.drawArc(new RectF(7,4,21,20),-55,110,false,p);}
  }else if(kind.equals("MIC")||kind.equals("MIC_OFF")){
   c.drawRoundRect(new RectF(9,3,15,14),3,3,p);c.drawArc(new RectF(6,6,18,18),0,180,false,p);line(12,18,12,22);line(8,22,16,22);if(kind.equals("MIC_OFF"))line(3,3,21,21);
  }else if(kind.equals("PLAY")){line(4,4,4,20,14,12,4,4);line(18,5,18,19);line(22,5,22,19);
  }else if(kind.equals("PLAY1")){line(7,4,7,20,19,12,7,4);
  }else if(kind.equals("PAUSE")){line(8,5,8,19);line(16,5,16,19);
  }else if(kind.equals("MUSIC")){line(9,18,9,5,20,3,20,16);c.drawCircle(6.5f,18,2.5f,p);c.drawCircle(17.5f,16,2.5f,p);
  }else if(kind.equals("PREV")||kind.equals("NEXT")){if(kind.equals("PREV")){c.translate(24,0);c.scale(-1,1);}line(4,5,4,19,17,12,4,5);line(20,5,20,19);
  }else if(kind.equals("COPY")){rect(8,8,21,21);line(16,4,3,4,3,16);
  }else if(kind.equals("PASTE")){rect(5,5,19,22);rect(9,2,15,7);line(9,12,15,12);line(9,16,15,16);
  }else if(kind.equals("UNDO")){line(8,3,3,8,8,13);line(3,8,15,8);c.drawArc(new RectF(9,8,21,20),-90,180,false,p);line(15,20,10,20);
  }else if(kind.equals("SHOT")){line(3,8,3,3,8,3);line(16,3,21,3,21,8);line(21,16,21,21,16,21);line(8,21,3,21,3,16);c.drawCircle(12,12,4,p);
  }else if(kind.equals("MIXER")){for(int i=0;i<3;i++){int x=5+i*7,y=i==1?15:8;line(x,3,x,y-3);line(x,y+3,x,21);rect(x-2,y-3,x+2,y+3);}
  }else if(kind.equals("OUTPUT")){c.drawArc(new RectF(3,3,21,21),180,180,false,p);rect(3,12,7,21);rect(17,12,21,21);
  }else if(kind.equals("CHECK")){line(4,12,10,18,20,6);
  }else if(kind.equals("PLUS")){line(12,4,12,20);line(4,12,20,12);
  }else if(kind.equals("HOME")){line(3,11,12,3,21,11);line(5,9,5,21,19,21,19,9);rect(10,14,14,21);
  }else if(kind.equals("LOCK")){c.drawRoundRect(new RectF(5,10,19,21),2,2,p);c.drawArc(new RectF(8,3,16,13),180,180,false,p);line(8,8,8,10);line(16,8,16,10);line(12,14,12,17);
  }else if(kind.equals("TASKS")){line(2,12,7,12,10,5,14,19,17,12,22,12);
  }else if(kind.equals("EDIT")){line(4,16,16,4,20,8,8,20,3,21,4,16);line(13,7,17,11);
  }else if(kind.equals("MONITOR")){rect(2,3,22,17);line(12,17,12,22);line(7,22,17,22);line(5,13,8,10,11,12,16,6,19,8);
  }else if(kind.equals("PIN")){line(8,3,16,3);line(9,3,9,9,6,14,18,14,15,9,15,3);line(12,14,12,21);
  }else if(kind.equals("EYE")||kind.equals("EYE_OFF")){Path eye=new Path();eye.moveTo(2,12);eye.quadTo(12,2,22,12);eye.quadTo(12,22,2,12);eye.close();c.drawPath(eye,p);c.drawCircle(12,12,3.2f,p);if(kind.equals("EYE_OFF"))line(4,4,20,20);
  }else if(kind.equals("USB")){line(12,18,12,4);line(9,7,12,4,15,7);line(12,15,7,11.5f,7,10);c.drawCircle(7,8.4f,1.6f,p);line(12,12.5f,17,9.5f,17,8);rect(15.5f,5,18.5f,8);c.drawCircle(12,20,2,p);
  }else if(kind.equals("WIFI")){for(int i=1;i<4;i++){float r=i*5.2f;c.drawArc(new RectF(12-r,18-r,12+r,18+r),-135,90,false,p);}c.drawCircle(12,18,.6f,p);
  }else if(kind.equals("KEYBOARD")){c.drawRoundRect(new RectF(2,6,22,18),2,2,p);for(int i=0;i<4;i++){float x=6+i*4;line(x,10,x+.01f,10);line(x,13,x+.01f,13);}line(8,15.5f,16,15.5f);
  }else if(kind.equals("BOLT")){line(13,2,4,14,12,14,11,22,20,10,12,10,13,2);
  }else if(kind.equals("POWER")){c.drawArc(new RectF(4,5,20,21),-60,300,false,p);line(12,2,12,11);
  }else if(kind.equals("RESTART")){c.drawArc(new RectF(4,4,20,20),-60,-300,false,p);line(16.5f,1.8f,16,5.1f,19.6f,5.6f);
  }else if(kind.equals("MOON")){Path m=new Path();m.moveTo(14,3);m.quadTo(4,4,4,13);m.quadTo(5,21,13,21);m.quadTo(19,21,21,15);m.quadTo(11,17,11,9);m.quadTo(11,5,14,3);c.drawPath(m,p);
  }else if(kind.equals("TRASH")){line(3,6,21,6);line(9,3,15,3);line(6,6,7,21,17,21,18,6);line(10,10,10,17);line(14,10,14,17);
  }else {rect(3,3,9,9);rect(15,3,21,9);rect(3,15,9,21);rect(15,15,21,21);} // GRID
  c.restoreToCount(save);
 }
 public void setAlpha(int a){p.setAlpha(a);invalidateSelf();}
 public void setColorFilter(ColorFilter f){p.setColorFilter(f);invalidateSelf();}
 public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
