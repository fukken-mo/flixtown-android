package com.flixtown.tv;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.leanback.widget.VerticalGridView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Search: Flix Town's own on-screen keyboard on the left and live results on the right, so
 * nothing ever depends on the TV's system keyboard. Every key press updates the results at once.
 *
 * Only two filters: All, Movies, TV Shows (no genres). With nothing typed, the right side shows
 * recently added titles so the page is never empty. Left from the keyboard's first column leaves
 * the page (HomeActivity opens the menu); Right from its last column moves into the results.
 */
final class SearchPage {
    interface Host { void searchFocused(View v); }

    private static final String[] KINDS={"All","Movies","TV Shows"};
    private static final String KEYS="abcdefghijklmnopqrstuvwxyz1234567890";
    private static final int COLUMNS=6,RESULT_COLUMNS=5,MAX_RESULTS=80;

    final FrameLayout root;
    private final Activity a;private final Host host;
    private final TextView field,heading;private final LinearLayout kinds;private final VerticalGridView grid;
    private final TextView empty;
    private final List<Catalog.Item> movies=new ArrayList<>(),series=new ArrayList<>();
    private final StringBuilder query=new StringBuilder();
    private PosterAdapter adapter;private int kind;private View firstKey;
    private final int artWidth,artHeight;

    SearchPage(Activity a,Host host){
        this.a=a;this.host=host;
        DisplayMetrics m=a.getResources().getDisplayMetrics();
        int safeY=Ui.safeY(a),keyboardW=Ui.dp(a,312),gap=Ui.dp(a,32),edge=Ui.dp(a,16);
        root=new FrameLayout(a);root.setClipChildren(false);root.setClipToPadding(false);root.setVisibility(View.GONE);

        /* ---- Left: field, filters, keyboard ---- */
        LinearLayout left=Ui.column(a);left.setClipChildren(false);left.setClipToPadding(false);
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(keyboardW,-1);lp.leftMargin=edge;lp.topMargin=safeY;
        root.addView(left,lp);
        field=Ui.text(a,"",22);field.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        field.setSingleLine(true);field.setEllipsize(TextUtils.TruncateAt.START);field.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable box=Ui.rounded(Ui.SURFACE,12,a);box.setStroke(Ui.dp(a,1),Ui.HAIRLINE);field.setBackground(box);
        Ui.pad(field,a,18,0,18,0);
        left.addView(field,new LinearLayout.LayoutParams(-1,Ui.dp(a,52)));
        kinds=Ui.row(a);kinds.setClipChildren(false);kinds.setClipToPadding(false);
        LinearLayout.LayoutParams kp=new LinearLayout.LayoutParams(-1,Ui.dp(a,42));kp.topMargin=Ui.dp(a,12);kp.leftMargin=-Ui.dp(a,Ui.HALO);
        left.addView(kinds,kp);
        buildKinds(-1);
        LinearLayout keys=Ui.column(a);keys.setClipChildren(false);keys.setClipToPadding(false);
        LinearLayout.LayoutParams ksp=new LinearLayout.LayoutParams(-1,-2);ksp.topMargin=Ui.dp(a,14);left.addView(keys,ksp);
        int keyH=Ui.dp(a,44);
        for(int r=0;r<KEYS.length()/COLUMNS;r++){
            LinearLayout row=Ui.row(a);row.setClipChildren(false);
            for(int c=0;c<COLUMNS;c++){String k=String.valueOf(KEYS.charAt(r*COLUMNS+c));
                Button b=key(k,()->type(k));if(r==0&&c==0)firstKey=b;
                row.addView(b,new LinearLayout.LayoutParams(0,keyH,1));}
            keys.addView(row,new LinearLayout.LayoutParams(-1,keyH+Ui.dp(a,2)));
        }
        LinearLayout last=Ui.row(a);last.setClipChildren(false);
        last.addView(key("Space",()->{if(query.length()>0&&query.charAt(query.length()-1)!=' ')type(" ");}),new LinearLayout.LayoutParams(0,keyH,2));
        last.addView(key("⌫",()->{if(query.length()>0){query.setLength(query.length()-1);changed();}}),new LinearLayout.LayoutParams(0,keyH,2));
        last.addView(key("Clear",()->{if(query.length()>0){query.setLength(0);changed();}}),new LinearLayout.LayoutParams(0,keyH,2));
        keys.addView(last,new LinearLayout.LayoutParams(-1,keyH+Ui.dp(a,2)));

        /* ---- Right: heading and results ---- */
        int rightX=edge+keyboardW+gap;
        int width=m.widthPixels-Ui.dp(a,NavRail.COLLAPSED_DP)-rightX-Ui.dp(a,24);
        int glow=Ui.dp(a,PosterAdapter.GLOW_DP);
        artWidth=width/RESULT_COLUMNS-2*glow;artHeight=artWidth*3/2;
        heading=Ui.heading(a,"",24);heading.setSingleLine(true);heading.setEllipsize(TextUtils.TruncateAt.END);
        FrameLayout.LayoutParams hp=new FrameLayout.LayoutParams(width,Ui.dp(a,52));hp.leftMargin=rightX;hp.topMargin=safeY;
        heading.setGravity(Gravity.CENTER_VERTICAL);root.addView(heading,hp);
        grid=new VerticalGridView(a);grid.setNumColumns(RESULT_COLUMNS);grid.setItemAnimator(null);
        grid.setClipChildren(false);grid.setClipToPadding(false);grid.setVerticalSpacing(Ui.dp(a,4));
        grid.setPadding(0,Ui.dp(a,4),0,safeY);
        FrameLayout.LayoutParams gp=new FrameLayout.LayoutParams(width+Ui.dp(a,8),-1);gp.leftMargin=rightX-glow;gp.topMargin=safeY+Ui.dp(a,58);
        root.addView(grid,gp);
        empty=Ui.text(a,"",17);empty.setTextColor(Ui.TEXT_3);empty.setVisibility(View.GONE);
        FrameLayout.LayoutParams ep=new FrameLayout.LayoutParams(width,-2);ep.leftMargin=rightX;ep.topMargin=safeY+Ui.dp(a,64);root.addView(empty,ep);
        changed();
    }

    /** One keyboard key: charcoal, red when the remote is on it (the app's focus rule). */
    private Button key(String label,Runnable press){
        Button b=Ui.button(a,label);b.setTextSize(label.length()==1?19:15);b.setPadding(0,0,0,0);
        b.setAllCaps(false);b.setOnClickListener(v->press.run());
        b.setOnFocusChangeListener((v,f)->{Ui.focusScale(v,f);if(f)host.searchFocused(v);});
        return b;
    }
    private void buildKinds(int focusIndex){
        kinds.removeAllViews();
        for(int i=0;i<KINDS.length;i++){final int which=i;
            Button b=Ui.button(a,KINDS[i]);b.setTextSize(15);b.setPadding(Ui.dp(a,16),0,Ui.dp(a,16),0);
            if(i==kind)Ui.styleButton(b,Ui.SELECTED);
            b.setOnFocusChangeListener((v,f)->{Ui.focusScale(v,f);if(f)host.searchFocused(v);});
            b.setContentDescription("Search "+KINDS[i]+(i==kind?", selected":""));
            b.setOnClickListener(v->{if(which==kind)return;kind=which;buildKinds(which);changed();});
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,-1);if(i>0)p.leftMargin=Ui.dp(a,4);kinds.addView(b,p);
        }
        if(focusIndex>=0)kinds.getChildAt(focusIndex).requestFocus();
    }
    private void type(String s){if(query.length()<40){query.append(s);changed();}}

    /** New catalog: keep the query, refresh results without moving focus. */
    void setCatalog(List<Catalog.Item> m,List<Catalog.Item> s){movies.clear();movies.addAll(m);series.clear();series.addAll(s);changed();}

    private void changed(){
        String q=query.toString();
        SpannableStringBuilder text=new SpannableStringBuilder(q.isEmpty()?"Search titles":q);
        if(q.isEmpty())text.setSpan(new ForegroundColorSpan(Ui.TEXT_3),0,text.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        int caret=q.isEmpty()?0:text.length();text.insert(caret,"|");
        text.setSpan(new ForegroundColorSpan(Ui.GLOW),caret,caret+1,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        field.setText(text);
        List<Catalog.Item> results=results(q.trim());
        String what=kind==1?"movies":kind==2?"TV shows":"titles";
        heading.setText(q.trim().isEmpty()?"Recently added "+what:results.isEmpty()?"No matches":"Results for “"+q.trim()+"”");
        empty.setVisibility(results.isEmpty()?View.VISIBLE:View.GONE);
        empty.setText(q.trim().isEmpty()?"Your titles will appear here once they load.":"Try fewer letters, or switch between Movies and TV Shows.");
        View focus=a.getCurrentFocus();boolean inGrid=focus!=null&&isIn(grid,focus);
        if(adapter==null){adapter=new PosterAdapter(a,results,artWidth,artHeight,true,null);grid.setAdapter(adapter);}
        else adapter.replace(results);
        if(!results.isEmpty())grid.setSelectedPosition(0);
        if(inGrid && results.isEmpty())focusDefault();
    }
    private List<Catalog.Item> results(String q){
        List<Catalog.Item> source=new ArrayList<>();
        if(kind!=2)source.addAll(movies);if(kind!=1)source.addAll(series);
        if(q.isEmpty())return new ArrayList<>(Catalog.recent(source,40));
        String needle=q.toLowerCase(Locale.US);
        List<Catalog.Item> starts=new ArrayList<>(),words=new ArrayList<>(),inside=new ArrayList<>();
        // Titles that start with the letters first, then a word that does, then anywhere in the title.
        for(Catalog.Item item:source){String t=item.title.toLowerCase(Locale.US);
            if(t.startsWith(needle))starts.add(item);else if(t.contains(" "+needle))words.add(item);else if(t.contains(needle))inside.add(item);}
        List<Catalog.Item> out=new ArrayList<>(starts);out.addAll(words);out.addAll(inside);
        return out.size()>MAX_RESULTS?new ArrayList<>(out.subList(0,MAX_RESULTS)):out;
    }

    void show(boolean visible){root.setVisibility(visible?View.VISIBLE:View.GONE);}
    boolean visible(){return root.getVisibility()==View.VISIBLE;}
    void focusDefault(){if(firstKey!=null)firstKey.requestFocus();}
    void refreshText(){if(adapter!=null)adapter.refreshText();}
    /** Letters and digits typed on a remote or keyboard go straight into the search. */
    boolean typeKey(int keyCode,KeyEvent e){
        int ch=e.getUnicodeChar();
        if(keyCode==KeyEvent.KEYCODE_DEL){if(query.length()>0){query.setLength(query.length()-1);changed();}return true;}
        if(ch>0&&(Character.isLetterOrDigit(ch)||ch==' ')){type(String.valueOf((char)Character.toLowerCase(ch)));return true;}
        return false;
    }
    private static boolean isIn(ViewGroup parent,View v){for(Object p=v.getParent();p instanceof View;p=((View)p).getParent())if(p==parent)return true;return false;}
}
