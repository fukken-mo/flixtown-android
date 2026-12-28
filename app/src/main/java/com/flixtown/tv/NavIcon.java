package com.flixtown.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** Lightweight vector navigation marks drawn at TV resolution. */
final class NavIcon extends View {
    private int type;
    private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean active;
    NavIcon(Context context,int type){super(context);this.type=type;setLayerType(View.LAYER_TYPE_SOFTWARE,null);}
    void setActive(boolean value){active=value;invalidate();}
    void setType(int value){if(type!=value){type=value;invalidate();}}
    /** Settings rows (10 and up). */
    static final int PERSON=10,PEOPLE=11,CARD=12,PICTURE=13,AUTOPLAY=14,SPEAKER=15,CAPTIONS=16,GLOBE=17,REMOTE=18,DOWNLOAD=19,INFO=20,EXIT=21,REFRESH=7;
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);
        canvas.save();canvas.scale(getWidth()/32f,getHeight()/32f);
        pen.setStyle(Paint.Style.STROKE);pen.setStrokeWidth(2.5f);pen.setStrokeCap(Paint.Cap.ROUND);
        pen.setStrokeJoin(Paint.Join.ROUND);pen.setColor(active?0xFFFFFFFF:0xFFCBC8D1);
        Path p=new Path();
        switch(type){
            case 0:
                p.moveTo(4,15);p.lineTo(16,5);p.lineTo(28,15);p.moveTo(7,13);p.lineTo(7,27);p.lineTo(25,27);p.lineTo(25,13);p.moveTo(13,27);p.lineTo(13,19);p.lineTo(19,19);p.lineTo(19,27);canvas.drawPath(p,pen);break;
            case 1:
                canvas.drawCircle(14,14,8,pen);canvas.drawLine(20,20,28,28,pen);break;
            case 2:
                canvas.drawRoundRect(4,7,28,25,3,3,pen);canvas.drawLine(9,7,9,25,pen);canvas.drawLine(23,7,23,25,pen);
                pen.setStyle(Paint.Style.FILL);p.moveTo(14,12);p.lineTo(20,16);p.lineTo(14,20);p.close();canvas.drawPath(p,pen);break;
            case 3:
                canvas.drawRoundRect(6,5,26,12,2,2,pen);canvas.drawRoundRect(6,20,26,27,2,2,pen);
                canvas.drawLine(10,12,10,20,pen);canvas.drawLine(22,12,22,20,pen);break;
            case 4:
                for(int i=0;i<10;i++){double a=-Math.PI/2+i*Math.PI/5;float radius=(i%2==0)?12:5.5f;float x=16+(float)Math.cos(a)*radius,y=16+(float)Math.sin(a)*radius;
                    if(i==0)p.moveTo(x,y);else p.lineTo(x,y);}p.close();canvas.drawPath(p,pen);break;
            case 6:   // Requests: a film frame with a plus
                canvas.drawRoundRect(4,7,28,25,3,3,pen);canvas.drawLine(16,11,16,21,pen);canvas.drawLine(11,16,21,16,pen);break;
            case 7:   // Refresh: a circular arrow
                canvas.drawArc(6,6,26,26,-60,290,false,pen);
                p.moveTo(22.5f,3.5f);p.lineTo(21.2f,8.8f);p.lineTo(26.4f,10.2f);canvas.drawPath(p,pen);break;
            case PERSON:
                canvas.drawCircle(16,11,5,pen);p.moveTo(6,27);p.cubicTo(7,20,11,18,16,18);p.cubicTo(21,18,25,20,26,27);canvas.drawPath(p,pen);break;
            case PEOPLE:
                canvas.drawCircle(12,11,4.5f,pen);p.moveTo(3,26);p.cubicTo(4,20,7,18,12,18);p.cubicTo(17,18,20,20,21,26);canvas.drawPath(p,pen);
                canvas.drawArc(18,6.5f,27,15.5f,-120,240,false,pen);canvas.drawLine(23,18.5f,25,18.5f,pen);
                Path q=new Path();q.moveTo(25,18.5f);q.cubicTo(27.5f,19.5f,28.5f,22,29,26);canvas.drawPath(q,pen);break;
            case CARD:
                canvas.drawRoundRect(4,8,28,24,3,3,pen);canvas.drawLine(4,13,28,13,pen);canvas.drawLine(8,19,14,19,pen);break;
            case PICTURE:
                canvas.drawRoundRect(4,6,28,26,3,3,pen);canvas.drawCircle(11,12,2.2f,pen);
                p.moveTo(5,23);p.lineTo(12,17);p.lineTo(17,21);p.lineTo(21,17);p.lineTo(27,22);canvas.drawPath(p,pen);break;
            case AUTOPLAY:
                p.moveTo(6,8);p.lineTo(18,16);p.lineTo(6,24);p.close();canvas.drawPath(p,pen);canvas.drawLine(23,8,23,24,pen);canvas.drawLine(27,8,27,24,pen);break;
            case SPEAKER:
                p.moveTo(5,12);p.lineTo(10,12);p.lineTo(16,7);p.lineTo(16,25);p.lineTo(10,20);p.lineTo(5,20);p.close();canvas.drawPath(p,pen);
                canvas.drawArc(14,10,24,22,-50,100,false,pen);canvas.drawArc(13,5,29,27,-55,110,false,pen);break;
            case CAPTIONS:
                canvas.drawRoundRect(3,7,29,25,4,4,pen);
                canvas.drawArc(7,12,14,20,40,280,false,pen);canvas.drawArc(17,12,24,20,40,280,false,pen);break;
            case GLOBE:
                canvas.drawCircle(16,16,11,pen);canvas.drawOval(11,5,21,27,pen);canvas.drawLine(5,16,27,16,pen);break;
            case REMOTE:
                canvas.drawRoundRect(10,3,22,29,5,5,pen);canvas.drawCircle(16,11,3,pen);
                pen.setStyle(Paint.Style.FILL);canvas.drawCircle(13.5f,19,1.4f,pen);canvas.drawCircle(18.5f,19,1.4f,pen);canvas.drawCircle(16,24,1.4f,pen);break;
            case DOWNLOAD:
                canvas.drawLine(16,5,16,20,pen);p.moveTo(10,14);p.lineTo(16,20);p.lineTo(22,14);canvas.drawPath(p,pen);canvas.drawLine(6,26,26,26,pen);break;
            case INFO:
                canvas.drawCircle(16,16,11,pen);canvas.drawLine(16,14.5f,16,22,pen);pen.setStyle(Paint.Style.FILL);canvas.drawCircle(16,10.2f,1.6f,pen);break;
            case EXIT:
                p.moveTo(14,6);p.lineTo(7,6);p.lineTo(7,26);p.lineTo(14,26);canvas.drawPath(p,pen);
                canvas.drawLine(13,16,27,16,pen);Path r=new Path();r.moveTo(22,11);r.lineTo(27,16);r.lineTo(22,21);canvas.drawPath(r,pen);break;
            default:
                canvas.drawCircle(16,16,8,pen);
                for(int i=0;i<8;i++){double a=i*Math.PI/4;canvas.drawLine(16+(float)Math.cos(a)*10,16+(float)Math.sin(a)*10,16+(float)Math.cos(a)*13,16+(float)Math.sin(a)*13,pen);}
                canvas.drawCircle(16,16,2,pen);break;
        }
        canvas.restore();
    }
}
