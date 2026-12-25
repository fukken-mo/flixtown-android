package com.flixtown.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import android.view.MotionEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.os.Bundle;
import android.os.Build;

/**
 * Thin playback progress line. It grows slightly and shows a knob only when focused, so the
 * resting overlay stays minimal. The owner handles Left/Right seeking.
 */
final class ProgressLine extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect=new RectF();
    private final float thin,thick,knob;
    interface ScrubListener {boolean start(float fraction);void move(float fraction);void stop(float fraction,boolean canceled);}
    private ScrubListener listener;
    private boolean dragging,seekable;
    private int pointer=-1;
    private long duration,position,buffered,pending=-1,introStart=-1,introEnd=-1;
    ProgressLine(Context c){
        super(c);float d=c.getResources().getDisplayMetrics().density;
        thin=7*d;thick=10*d;knob=9*d;setFocusable(true);setFocusableInTouchMode(false);setClickable(true);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setOnFocusChangeListener((v,f)->invalidate());
    }
    void setScrubListener(ScrubListener listener){this.listener=listener;}
    void setSeekable(boolean value){if(seekable!=value){seekable=value;invalidate();}}
    private float fraction(float x){float width=getWidth()-2*knob;return width<=0?0:Math.max(0,Math.min(1,(x-knob)/width));}
    @Override public boolean onTouchEvent(MotionEvent event){
        if(listener==null)return super.onTouchEvent(event);
        switch(event.getActionMasked()){
            case MotionEvent.ACTION_DOWN:
                pointer=event.getPointerId(0);dragging=listener.start(fraction(event.getX(0)));
                if(dragging&&getParent()!=null)getParent().requestDisallowInterceptTouchEvent(true);
                invalidate();return true;
            case MotionEvent.ACTION_MOVE:
                int index=event.findPointerIndex(pointer);if(dragging&&index>=0)listener.move(fraction(event.getX(index)));return true;
            case MotionEvent.ACTION_POINTER_UP:
                if(dragging&&event.getPointerId(event.getActionIndex())==pointer){
                    end(fraction(event.getX(event.getActionIndex())),false);
                }return true;
            case MotionEvent.ACTION_UP:
                if(dragging){int i=event.findPointerIndex(pointer);end(fraction(event.getX(i<0?0:i)),false);}
                performClick();return true;
            case MotionEvent.ACTION_CANCEL:
                if(dragging)end(0,true);return true;
        }
        return true;
    }
    private void end(float fraction,boolean canceled){
        dragging=false;pointer=-1;
        if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(false);
        listener.stop(fraction,canceled);invalidate();
    }
    @Override public boolean performClick(){super.performClick();return true;}
    @Override public CharSequence getAccessibilityClassName(){return "android.widget.SeekBar";}
    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info){
        super.onInitializeAccessibilityNodeInfo(info);
        if(duration>0){info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_FLOAT,0f,100f,Math.max(0,Math.min(100,100f*position/duration))));}
        if(seekable&&Build.VERSION.SDK_INT>=24)info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS);
    }
    @Override public boolean performAccessibilityAction(int action,Bundle args){
        if(Build.VERSION.SDK_INT>=24&&action==AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId()&&args!=null&&seekable&&listener!=null){
            float f=Math.max(0,Math.min(1,args.getFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE)/100f));
            if(listener.start(f)){listener.stop(f,false);return true;}
        }
        return super.performAccessibilityAction(action,args);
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
        float h=isFocused()||dragging?thick:thin,cy=getHeight()/2f,left=knob,right=getWidth()-knob,w=right-left;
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
        if(seekable||isFocused()||dragging){float x=left+w*played;if(dragging||isFocused()){paint.setColor(0x66CE4B4A);canvas.drawCircle(x,cy,knob*1.55f,paint);}
            paint.setColor(0xFFFFFFFF);canvas.drawCircle(x,cy,knob,paint);}
    }
}
