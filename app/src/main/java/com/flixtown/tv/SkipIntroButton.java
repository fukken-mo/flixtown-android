package com.flixtown.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.Gravity;
import android.widget.Button;

/**
 * Flix Town's Skip Intro: a pill with a fast-forward glyph and a live "time left" fill.
 *
 * The pill quietly drains from right to left as the intro plays, and a small countdown ("0:42")
 * sits after the label, so viewers see how much intro is left before they decide. At rest it is
 * smoked charcoal with a thin gold edge (the logo rim); focused it fills with Flix Town red behind a
 * white ring and a soft red halo, the app's one focus rule. Everything is drawn with plain shapes
 * (no blur or shadow layers), so it costs nothing on Chromecast-class hardware.
 */
final class SkipIntroButton extends Button {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG),small=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect=new RectF();private final Path glyph=new Path();
    private final float d;
    private float left=1f;      // share of the intro still to play, 0..1
    private String countdown="";

    SkipIntroButton(Context c){
        super(c);d=c.getResources().getDisplayMetrics().density;
        setText("Skip Intro");setAllCaps(false);setTextSize(18);setTextColor(Ui.TEXT);
        setTypeface(Typeface.create("sans-serif",Typeface.BOLD));setLetterSpacing(0.02f);
        setGravity(Gravity.CENTER_VERTICAL|Gravity.START);setSingleLine(true);
        setBackground(null);setStateListAnimator(null);setMinWidth(0);setMinimumWidth(0);setMinHeight(0);setMinimumHeight(0);
        // Room on the left for the glyph and on the right for the countdown.
        setPadding(Math.round(58*d),0,Math.round(72*d),0);
        setFocusable(true);setFocusableInTouchMode(true);setClickable(true);
        small.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));small.setTextSize(14*c.getResources().getDisplayMetrics().scaledDensity);
        setOnFocusChangeListener((v,f)->{animate().scaleX(f?1.06f:1f).scaleY(f?1.06f:1f).setDuration(140).start();invalidate();});
        setContentDescription("Skip intro");
    }

    /** Called with each progress tick while the button is shown. */
    void setRemaining(long remainingMs,long introMs){
        float share=introMs>0?Math.max(0f,Math.min(1f,remainingMs/(float)introMs)):0f;
        long secs=Math.max(0,(remainingMs+999)/1000);
        String text=String.format(java.util.Locale.US,"%d:%02d",secs/60,secs%60);
        if(Math.abs(share-left)>0.002f||!text.equals(countdown)){left=share;countdown=text;
            setContentDescription("Skip intro, "+secs+" seconds left");invalidate();}
    }

    @Override protected void onDraw(Canvas canvas){
        boolean focused=isFocused();float w=getWidth(),h=getHeight(),halo=4*d,r=(h-2*halo)/2f;
        rect.set(halo,halo,w-halo,h-halo);
        if(focused){paint.setStyle(Paint.Style.FILL);paint.setColor(0x47CE4B4A);
            canvas.drawRoundRect(0,0,w,h,h/2f,h/2f,paint);}
        // Pill body.
        paint.setStyle(Paint.Style.FILL);paint.setShader(null);
        if(focused)paint.setColor(Ui.PRIMARY_FOCUS);
        else paint.setShader(new LinearGradient(0,rect.top,0,rect.bottom,0xF2232127,0xF2141317,Shader.TileMode.CLAMP));
        canvas.drawRoundRect(rect,r,r,paint);paint.setShader(null);
        // Intro still to play: a lighter band that drains from right to left.
        if(left>0){canvas.save();canvas.clipRect(rect.left,rect.top,rect.left+(rect.width())*left,rect.bottom);
            paint.setColor(focused?0x2EFFFFFF:0x1FFFFFFF);canvas.drawRoundRect(rect,r,r,paint);canvas.restore();}
        // Edge: white ring when focused, thin gold rim at rest.
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(focused?2.2f*d:1.2f*d);paint.setColor(focused?0xF2FFFFFF:0xB3B99254);
        canvas.drawRoundRect(rect,r,r,paint);
        // Fast-forward glyph: two filled chevrons and a bar, in a small disc.
        float cx=rect.left+r+4*d,cy=h/2f,disc=r-6*d;
        paint.setStyle(Paint.Style.FILL);paint.setColor(focused?0x33FFFFFF:0x29B99254);canvas.drawCircle(cx,cy,disc,paint);
        float s=disc*0.42f;glyph.reset();
        glyph.moveTo(cx-s*1.25f,cy-s);glyph.lineTo(cx-s*0.05f,cy);glyph.lineTo(cx-s*1.25f,cy+s);glyph.close();
        glyph.moveTo(cx-s*0.1f,cy-s);glyph.lineTo(cx+s*1.1f,cy);glyph.lineTo(cx-s*0.1f,cy+s);glyph.close();
        paint.setColor(focused?0xFFFFFFFF:0xFFD8B677);canvas.drawPath(glyph,paint);
        canvas.drawRect(cx+s*1.1f,cy-s,cx+s*1.1f+1.8f*d,cy+s,paint);
        // Countdown after the label.
        if(!countdown.isEmpty()){small.setColor(focused?0xE6FFFFFF:0xFFBDB7B2);
            float tw=small.measureText(countdown),tx=rect.right-r-tw+2*d;
            Paint.FontMetrics fm=small.getFontMetrics();
            small.setColor(focused?0x40FFFFFF:0x33FFFFFF);canvas.drawRect(tx-12*d,cy-9*d,tx-12*d+1*d,cy+9*d,small);
            small.setColor(focused?0xE6FFFFFF:0xFFBDB7B2);canvas.drawText(countdown,tx,cy-(fm.ascent+fm.descent)/2f,small);}
        super.onDraw(canvas);
    }
}
