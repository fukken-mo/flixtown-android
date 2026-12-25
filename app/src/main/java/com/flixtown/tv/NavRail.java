package com.flixtown.tv;
import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** Always-visible bottom navigation. Remote-key focus is optional; every tab is directly tappable. */
final class NavRail {
    interface Host { void onSelect(String tab); void onClose(); }
    static final int COLLAPSED_DP=0,EXPANDED_DP=0;
    private final String[] tabs;
    private final List<NavIcon> icons=new ArrayList<>();
    private final List<TextView> labels=new ArrayList<>();
    private final List<View> entries=new ArrayList<>();
    private boolean open;
    NavRail(Activity a,FrameLayout root,View dim,String[] tabs,String[] names,int[] iconTypes,Host host){
        this.tabs=tabs;
        LinearLayout bar=new LinearLayout(a);bar.setOrientation(LinearLayout.HORIZONTAL);bar.setGravity(Gravity.CENTER);
        bar.setBackgroundColor(Ui.BG);root.addView(bar,new FrameLayout.LayoutParams(-1,-1));
        for(int i=0;i<tabs.length;i++){
            final String tab=tabs[i];
            LinearLayout entry=new LinearLayout(a);entry.setOrientation(LinearLayout.VERTICAL);entry.setGravity(Gravity.CENTER);
            entry.setMinimumHeight(Ui.dp(a,48));entry.setClickable(true);entry.setFocusable(false);
            entry.setContentDescription(names[i]);entry.setBackgroundResource(R.drawable.nav_item);
            bar.addView(entry,new LinearLayout.LayoutParams(0,-1,1f));
            NavIcon icon=new NavIcon(a,iconTypes[i]);entry.addView(icon,new LinearLayout.LayoutParams(Ui.dp(a,22),Ui.dp(a,22)));
            TextView label=Ui.text(a,names[i],12);label.setGravity(Gravity.CENTER);label.setMaxLines(1);label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            entry.addView(label,new LinearLayout.LayoutParams(-1,-2));
            entry.setOnClickListener(v->host.onSelect(tab));
            entries.add(entry);icons.add(icon);labels.add(label);
        }
    }
    boolean isOpen(){return open;}
    void setSelected(String tab){for(int i=0;i<tabs.length;i++){boolean on=tabs[i].equals(tab);icons.get(i).setActive(on);labels.get(i).setTextColor(on?Ui.GLOW:Ui.TEXT_2);entries.get(i).setSelected(on);}}
    void open(String tab){open=true;for(int i=0;i<tabs.length;i++)if(tabs[i].equals(tab)){entries.get(i).requestFocus();break;}}
    void close(){open=false;}
}
