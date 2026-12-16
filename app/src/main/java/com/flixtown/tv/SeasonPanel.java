package com.flixtown.tv;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Season choice on a show page: a panel on the right over the dimmed page. Each row shows the season,
 * its episode count and how much of it was watched, with a thin progress bar. The season shown has a check;
 * the row the remote is on is the app's red fill with a white edge. Back closes it.
 */
final class SeasonPanel {
    private SeasonPanel(){}

    /** {@code watched[i]} of {@code counts[i]} episodes watched in season {@code names[i]}. */
    static Dialog show(Activity a,String show,String[] names,int[] counts,int[] watched,int selected,Ui.Choice action){
        if(BuildConfig.DEMO)android.util.Log.i("FlixTownQA","picker Seasons: "+TextUtils.join("|",names)+" selected="+selected);
        Dialog dialog=Ui.newDialog(a);
        DisplayMetrics m=a.getResources().getDisplayMetrics();
        FrameLayout root=new FrameLayout(a);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,new int[]{0x00000000,0x6608080B,0xD908080B}));
        root.setOnClickListener(v->dialog.dismiss());

        int width=Math.min(Ui.dp(a,420),m.widthPixels/2);
        LinearLayout panel=Ui.column(a);panel.setClickable(true);panel.setClipChildren(false);panel.setClipToPadding(false);
        panel.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xFA1C1A20,0xFA0E0D11}));
        int side=Ui.dp(a,36),top=Math.max(Ui.safeY(a),Ui.dp(a,40));
        Ui.pad(panel,a,0,0,0,0);panel.setPadding(side,top,Math.max(side,Ui.safeX(a)),Math.max(Ui.safeY(a),Ui.dp(a,24)));
        View edge=new View(a);edge.setBackgroundColor(0x1AFFFFFF);
        root.addView(panel,new FrameLayout.LayoutParams(width,-1,Gravity.END));
        root.addView(edge,new FrameLayout.LayoutParams(Ui.dp(a,1),-1,Gravity.END){{rightMargin=width;}});

        TextView eyebrow=Ui.text(a,show.toUpperCase(java.util.Locale.ROOT),14);eyebrow.setTextColor(Ui.GOLD);eyebrow.setLetterSpacing(.2f);
        eyebrow.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);eyebrow.setSingleLine(true);eyebrow.setEllipsize(TextUtils.TruncateAt.END);
        panel.addView(eyebrow,new LinearLayout.LayoutParams(-1,-2));
        TextView heading=Ui.display(a,"Seasons",32);
        LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,-2);hp.topMargin=Ui.dp(a,4);panel.addView(heading,hp);

        ScrollView scroll=new ScrollView(a);scroll.setVerticalScrollBarEnabled(false);scroll.setClipChildren(false);scroll.setClipToPadding(false);
        scroll.setFadingEdgeLength(Ui.dp(a,32));scroll.setVerticalFadingEdgeEnabled(true);
        LinearLayout list=Ui.column(a);list.setClipChildren(false);list.setClipToPadding(false);Ui.pad(list,a,0,8,0,8);
        scroll.addView(list,new FrameLayout.LayoutParams(-1,-2));
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,0,1);sp.topMargin=Ui.dp(a,20);panel.addView(scroll,sp);

        View[] rows=new View[names.length];
        for(int i=0;i<names.length;i++){final int index=i;final boolean current=i==selected;
            int total=counts[i],seen=Math.min(watched[i],total);
            LinearLayout row=Ui.row(a);row.setGravity(Gravity.CENTER_VERTICAL);row.setFocusable(true);row.setFocusableInTouchMode(true);row.setClickable(true);
            row.setId(View.generateViewId());row.setPadding(0,Ui.dp(a,12),Ui.dp(a,18),Ui.dp(a,12));
            TextView check=Ui.text(a,current?"✓":"",20);check.setGravity(Gravity.CENTER);
            row.addView(check,new LinearLayout.LayoutParams(Ui.dp(a,44),-2));
            LinearLayout text=Ui.column(a);row.addView(text,new LinearLayout.LayoutParams(0,-2,1));
            TextView name=Ui.heading(a,names[i],22);name.setSingleLine(true);text.addView(name);
            String state=total==0?"":seen>=total?"Watched":seen>0?seen+" of "+total+" watched":"Not started";
            String detail=total+(total==1?" episode":" episodes")+(state.isEmpty()?"":" · "+state);
            TextView info=Ui.text(a,detail,15);info.setSingleLine(true);
            LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(-2,-2);ip.topMargin=Ui.dp(a,3);text.addView(info,ip);
            FrameLayout track=new FrameLayout(a);View fill=new View(a);
            float part=total==0?0f:seen/(float)total;
            LinearLayout bar=Ui.row(a);bar.addView(fill,new LinearLayout.LayoutParams(0,-1,part));bar.addView(new View(a),new LinearLayout.LayoutParams(0,-1,1f-part));
            bar.setWeightSum(1f);track.addView(bar,new FrameLayout.LayoutParams(-1,-1));
            LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(-1,Ui.dp(a,4));tp.topMargin=Ui.dp(a,9);text.addView(track,tp);
            Runnable paint=()->{boolean f=row.isFocused();
                GradientDrawable bg=new GradientDrawable();bg.setCornerRadius(Ui.dp(a,12));
                if(f){bg.setColor(Ui.PRIMARY_FOCUS);bg.setStroke(Ui.dp(a,2),0xF2FFFFFF);}else bg.setColor(0);
                row.setBackground(bg);
                check.setTextColor(f?Color.WHITE:Ui.GLOW);name.setTextColor(f?Color.WHITE:Ui.TEXT);
                info.setTextColor(f?0xD9FFFFFF:Ui.TEXT_3);
                track.setBackground(Ui.rounded(f?0x4DFFFFFF:0x24FFFFFF,2,a));fill.setBackground(Ui.rounded(f?Color.WHITE:Ui.GLOW,2,a));};
            paint.run();row.setOnFocusChangeListener((v,f)->{paint.run();Ui.focusScale(v,f);});
            row.setOnClickListener(v->{dialog.dismiss();action.select(index);});
            LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.bottomMargin=Ui.dp(a,6);list.addView(row,rp);
            rows[i]=row;
            if(i==0)row.setNextFocusUpId(row.getId());
            if(i==names.length-1)row.setNextFocusDownId(row.getId());
            row.setNextFocusLeftId(row.getId());row.setNextFocusRightId(row.getId());
        }

        dialog.setContentView(root);
        dialog.show();
        Window window=dialog.getWindow();
        if(window!=null){
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.MATCH_PARENT);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);window.setDimAmount(.3f);
            window.setWindowAnimations(R.style.MenuFade);
        }
        if(BuildConfig.DEMO)Ui.lastShown=dialog;
        FocusRecovery.dialogShown(a,dialog);
        if(rows.length>0){View first=rows[Math.max(0,Math.min(selected,rows.length-1))];Ui.afterLayout(first,first::requestFocus);}
        return dialog;
    }
}
