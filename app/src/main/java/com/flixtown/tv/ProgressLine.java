package com.flixtown.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/**
 * Thin playback progress line. It grows slightly and shows a knob only when focused, so the
 * resting overlay stays minimal. The owner handles Left/Right seeking.
 */
final class ProgressLine extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect=new RectF();
    private final float thin,thick,knob;
    private long duration,position,buffered,pending=-1,introStart=-1,introEnd=-1;
    ProgressLine(Context c){
        super(c);float d=c.getResources().getDisplayMetrics().density;
        thin=6*d;thick=10*d;knob=11*d;setFocusable(true);setFocusableInTouchMode(true);
        setOnFocusChangeListener((v,f)->invalidate());
    }
    void set(long duration,long position,long buffered){
        if(this.duration==duration && this.position==position && this.buffered==buffered)return;
        this.duration=duration;this.position=position;this.buffered=buffered;invalidate();
    }
    /** The intro, when known: drawn as a short gold segment on the line (−1 for none). */
    void setIntro(long start,long end){if(introStart!=start||introEnd!=end){introStart=start;introEnd=end;invalidate();}}
    /** A seek target that is not applied yet (−1 for none): drawn as a white marker, apart from the playback position. */
    void setPending(long target){if(pending!=target){pending=target;invalidate();}}
    @Override protected void onDraw(Canvas canvas){
        float h=isFocused()?thick:thin,cy=getHeight()/2f,left=knob,right=getWidth()-knob,w=right-left;
        float played=duration>0?Math.max(0,Math.min(1,position/(float)duration)):0;
        float loaded=duration>0?Math.max(played,Math.min(1,buffered/(float)duration)):0;
        rect.set(left,cy-h/2,right,cy+h/2);paint.setColor(0x3DFFFFFF);canvas.drawRoundRect(rect,h,h,paint);
        rect.set(left,cy-h/2,left+w*loaded,cy+h/2);paint.setColor(0x52FFFFFF);canvas.drawRoundRect(rect,h,h,paint);
        rect.set(left,cy-h/2,left+w*played,cy+h/2);paint.setColor(Ui.GLOW);canvas.drawRoundRect(rect,h,h,paint);
        if(introStart>=0 && introEnd>introStart && duration>0){
            float a=left+w*Math.min(1,introStart/(float)duration),b=left+w*Math.min(1,introEnd/(float)duration);
            rect.set(a,cy-h/2-2,Math.max(a+h,b),cy+h/2+2);paint.setColor(0xCCB99254);canvas.drawRoundRect(rect,h,h,paint);
        }
        if(pending>=0 && duration>0){
            float x=left+w*Math.max(0,Math.min(1,pending/(float)duration));
            paint.setColor(0xFFFFFFFF);rect.set(x-thin/2-1,cy-knob*1.4f,x+thin/2+1,cy+knob*1.4f);canvas.drawRoundRect(rect,thin,thin,paint);
            return;
        }
        if(isFocused()){float x=left+w*played;paint.setColor(0x66CE4B4A);canvas.drawCircle(x,cy,knob*1.55f,paint);
            paint.setColor(0xFFFFFFFF);canvas.drawCircle(x,cy,knob,paint);}
    }
}
