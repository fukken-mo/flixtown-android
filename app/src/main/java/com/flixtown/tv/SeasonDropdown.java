package com.flixtown.tv;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Season choice on a show page: a dropdown that opens from the "Season N ▾" button (below it, or above it when
 * the screen has no room underneath). Each row shows the season, its watch state and a thin progress bar;
 * the season shown has a red check, the row the remote is on is the app's red fill. Back closes it.
 */
final class SeasonDropdown {
    private SeasonDropdown(){}
    private static final int ROW_DP=64,GAP_DP=8,VISIBLE_ROWS=5;

    /** {@code watched[i]} of {@code counts[i]} episodes watched in season {@code names[i]}. */
    static Dialog show(Activity a,View anchor,String[] names,int[] counts,int[] watched,int selected,Ui.Choice action){
        if(BuildConfig.DEMO)android.util.Log.i("FlixTownQA","picker Seasons: "+TextUtils.join("|",names)+" selected="+selected);
        Dialog dialog=Ui.newDialog(a);
        int width=Math.max(anchor.getWidth(),Ui.dp(a,320));
        LinearLayout box=Ui.column(a);box.setClipChildren(false);box.setClipToPadding(false);Ui.pad(box,a,8,8,8,8);
        GradientDrawable surface=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xFA25232A,0xFA18171C});
        surface.setCornerRadius(Ui.dp(a,16));surface.setStroke(Ui.dp(a,1),0x24FFFFFF);box.setBackground(surface);

        ScrollView scroll=new ScrollView(a);scroll.setVerticalScrollBarEnabled(false);scroll.setClipChildren(false);scroll.setClipToPadding(false);
        LinearLayout list=Ui.column(a);list.setClipChildren(false);list.setClipToPadding(false);
        scroll.addView(list,new FrameLayout.LayoutParams(-1,-2));
        int shown=Math.min(names.length,VISIBLE_ROWS);
        int listHeight=Ui.dp(a,ROW_DP)*shown+Ui.dp(a,4)*(shown-1);
        box.addView(scroll,new LinearLayout.LayoutParams(-1,listHeight));

        View[] rows=new View[names.length];
        for(int i=0;i<names.length;i++){final int index=i;final boolean current=i==selected;
            int total=counts[i],seen=Math.min(watched[i],total);
            LinearLayout row=Ui.row(a);row.setGravity(Gravity.CENTER_VERTICAL);row.setFocusable(true);row.setFocusableInTouchMode(true);row.setClickable(true);
            row.setId(View.generateViewId());row.setPadding(0,0,Ui.dp(a,16),0);
            TextView check=Ui.text(a,current?"✓":"",18);check.setGravity(Gravity.CENTER);
            row.addView(check,new LinearLayout.LayoutParams(Ui.dp(a,40),-2));
            LinearLayout text=Ui.column(a);row.addView(text,new LinearLayout.LayoutParams(0,-2,1));
            LinearLayout line=Ui.row(a);line.setGravity(Gravity.CENTER_VERTICAL);text.addView(line,new LinearLayout.LayoutParams(-1,-2));
            TextView name=Ui.heading(a,names[i],19);name.setSingleLine(true);line.addView(name,new LinearLayout.LayoutParams(0,-2,1));
            String state=total==0?"":seen>=total?"Watched":seen>0?seen+" of "+total:total+(total==1?" episode":" episodes");
            TextView info=Ui.text(a,state,14);info.setSingleLine(true);line.addView(info,new LinearLayout.LayoutParams(-2,-2));
            FrameLayout track=new FrameLayout(a);View fill=new View(a);
            float part=total==0?0f:seen/(float)total;
            LinearLayout bar=Ui.row(a);bar.setWeightSum(1f);
            bar.addView(fill,new LinearLayout.LayoutParams(0,-1,part));bar.addView(new View(a),new LinearLayout.LayoutParams(0,-1,1f-part));
            track.addView(bar,new FrameLayout.LayoutParams(-1,-1));
            LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(-1,Ui.dp(a,3));tp.topMargin=Ui.dp(a,8);text.addView(track,tp);
            Runnable paint=()->{boolean f=row.isFocused();
                GradientDrawable bg=new GradientDrawable();bg.setCornerRadius(Ui.dp(a,10));
                bg.setColor(f?Ui.PRIMARY_FOCUS:current?0x14FFFFFF:0);row.setBackground(bg);
                check.setTextColor(f?Color.WHITE:Ui.GLOW);name.setTextColor(f?Color.WHITE:current?Ui.TEXT:Ui.TEXT_2);
                info.setTextColor(f?0xD9FFFFFF:Ui.TEXT_3);
                track.setBackground(Ui.rounded(f?0x4DFFFFFF:0x1FFFFFFF,2,a));fill.setBackground(Ui.rounded(f?Color.WHITE:Ui.GLOW,2,a));};
            paint.run();row.setOnFocusChangeListener((v,f)->paint.run());
            row.setOnClickListener(v->{dialog.dismiss();action.select(index);});
            LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,Ui.dp(a,ROW_DP));if(i>0)rp.topMargin=Ui.dp(a,4);list.addView(row,rp);
            rows[i]=row;
            if(i==0)row.setNextFocusUpId(row.getId());
            if(i==names.length-1)row.setNextFocusDownId(row.getId());
            row.setNextFocusLeftId(row.getId());row.setNextFocusRightId(row.getId());
        }

        dialog.setContentView(box);
        dialog.show();
        Window window=dialog.getWindow();
        if(window!=null){
            window.setBackgroundDrawableResource(android.R.color.transparent);
            int height=listHeight+Ui.dp(a,16);
            window.setLayout(width,height);
            int[] at=new int[2];anchor.getLocationOnScreen(at);
            int screenH=a.getResources().getDisplayMetrics().heightPixels,gap=Ui.dp(a,GAP_DP),halo=Ui.dp(a,Ui.HALO);
            int below=at[1]+anchor.getHeight()-halo+gap;
            boolean fitsBelow=below+height<=screenH-Ui.safeY(a);
            WindowManager.LayoutParams lp=window.getAttributes();
            lp.gravity=Gravity.TOP|Gravity.START;lp.x=at[0]+halo;
            lp.y=fitsBelow?below:Math.max(Ui.safeY(a),at[1]+halo-gap-height);
            window.setAttributes(lp);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);window.setDimAmount(.35f);
            window.setWindowAnimations(R.style.MenuFade);
        }
        if(BuildConfig.DEMO)Ui.lastShown=dialog;
        FocusRecovery.dialogShown(a,dialog);
        if(rows.length>0){View first=rows[Math.max(0,Math.min(selected,rows.length-1))];
            Ui.afterLayout(first,()->{first.requestFocus();scroll.scrollTo(0,Math.max(0,first.getTop()-Ui.dp(a,ROW_DP)));});}
        return dialog;
    }
}
