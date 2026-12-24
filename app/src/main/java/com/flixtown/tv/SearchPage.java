package com.flixtown.tv;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.leanback.widget.BaseGridView;
import androidx.leanback.widget.VerticalGridView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Search ("Spotlight"): a wide search bar, the alphabet on one line under it, All / Movies / TV Shows
 * tabs, and one grid of posters (with names) under them that fills in as you type; Up from its top row goes to the tabs.
 *
 * The keyboard is Flix Town's own, so nothing depends on the TV's system keyboard; letters typed on a
 * remote or keyboard also go straight in (HomeActivity forwards them). Letters are plain text that
 * light up red only when the remote is on them (the app's one focus rule). Left from the first key or
 * the grid's first column leaves the page (HomeActivity opens the menu). Every change updates the grid at once.
 */
final class SearchPage {
    interface Host { void searchFocused(View v); void openTitle(Catalog.Item item); }

    private static final String[] KINDS={"All","Movies","TV Shows"};
    private static final String LETTERS="abcdefghijklmnopqrstuvwxyz",DIGITS="1234567890";
    private static final int RECENT=42,ROW=200,MAX_RESULTS=140,MAX_QUERY=40;

    final FrameLayout root;
    private final Activity a;private final Host host;
    private final TextView field,count,empty;
    private final LinearLayout letters,tabs;private final TextView toggle;
    private final VerticalGridView grid;private final TextView heading;private PosterAdapter posters;
    private final List<Catalog.Item> results=new ArrayList<>();private final int columns,artWidth,artHeight;
    private final List<Catalog.Item> movies=new ArrayList<>(),series=new ArrayList<>();
    private final StringBuilder query=new StringBuilder();
    private int kind;private boolean digits;

    SearchPage(Activity a,Host host){
        this.a=a;this.host=host;
        int safeY=Ui.safeY(a),edge=Ui.dp(a,12),right=Ui.dp(a,12);
        root=new FrameLayout(a);root.setClipChildren(false);root.setClipToPadding(false);root.setVisibility(View.GONE);

        LinearLayout header=Ui.column(a);header.setClipChildren(false);header.setClipToPadding(false);
        FrameLayout.LayoutParams hp=new FrameLayout.LayoutParams(-1,-2);hp.leftMargin=edge;hp.rightMargin=right;hp.topMargin=safeY;
        root.addView(header,hp);

        /* ---- The bar: icon, what is typed, how many results ---- */
        LinearLayout bar=Ui.row(a);bar.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable pill=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xFF201E24,0xFF141317});
        pill.setCornerRadius(Ui.dp(a,28));pill.setStroke(Ui.dp(a,1),0x29FFFFFF);bar.setBackground(pill);Ui.pad(bar,a,22,0,24,0);
        header.addView(bar,new LinearLayout.LayoutParams(-1,Ui.dp(a,56)));
        NavIcon icon=new NavIcon(a,1);bar.addView(icon,new LinearLayout.LayoutParams(Ui.dp(a,24),Ui.dp(a,24)));
        field=Ui.text(a,"",23);field.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        field.setSingleLine(true);field.setEllipsize(TextUtils.TruncateAt.START);
        LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(0,-2,1);fp.leftMargin=Ui.dp(a,14);bar.addView(field,fp);
        count=Ui.text(a,"",14);count.setTextColor(Ui.TEXT_3);bar.addView(count);

        /* ---- The alphabet on one line: ABC/123, the letters, Space, delete, Clear ---- */
        LinearLayout strip=Ui.row(a);strip.setGravity(Gravity.CENTER_VERTICAL);strip.setClipChildren(false);strip.setClipToPadding(false);
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,Ui.dp(a,46));sp.topMargin=Ui.dp(a,10);header.addView(strip,sp);
        toggle=key("123",14,()->{digits=!digits;buildLetters();});toggle.setTextColor(keyText(Ui.TEXT_3));toggle.setLetterSpacing(0.12f);
        strip.addView(toggle,new LinearLayout.LayoutParams(Ui.dp(a,52),-1));
        letters=Ui.row(a);letters.setClipChildren(false);letters.setClipToPadding(false);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,1);lp.leftMargin=Ui.dp(a,6);strip.addView(letters,lp);
        TextView space=key("Space",15,()->{if(query.length()>0&&query.charAt(query.length()-1)!=' ')type(" ");});
        TextView back=key("⌫",17,this::delete);
        TextView clear=key("Clear",15,()->{if(query.length()>0){query.setLength(0);changed();}});
        for(TextView t:new TextView[]{space,back,clear}){t.setBackground(keyBackground(true));Ui.pad(t,a,16,0,16,0);
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,-1);p.leftMargin=Ui.dp(a,6);strip.addView(t,p);}
        buildLetters();
        strip.setVisibility(View.GONE);
        bar.setOnClickListener(v->{
            android.widget.EditText edit=new android.widget.EditText(a); edit.setSingleLine(true);edit.setText(query.toString());edit.setHint("Search movies and TV shows");edit.setSelectAllOnFocus(true);
            android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(a).setTitle("Search").setView(edit).setPositiveButton("Search",(d,w)->{query.setLength(0);query.append(edit.getText().toString());changed();}).setNegativeButton("Cancel",null).create();
            dialog.setOnShowListener(d->{edit.requestFocus();dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);});dialog.show();
        });

        /* ---- All / Movies / TV Shows ---- */
        tabs=Ui.row(a);tabs.setClipChildren(false);tabs.setClipToPadding(false);
        LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(-2,Ui.dp(a,48));tp.topMargin=Ui.dp(a,8);tp.leftMargin=-Ui.dp(a,12);header.addView(tabs,tp);
        buildTabs(-1);

        /* ---- Results: one poster grid that fills in as you type ---- */
        int top=safeY+Ui.dp(a,56+8+48+8);
        heading=Ui.heading(a,"",22);heading.setSingleLine(true);
        FrameLayout.LayoutParams hl=new FrameLayout.LayoutParams(-1,Ui.dp(a,34));hl.leftMargin=edge;hl.topMargin=top;root.addView(heading,hl);
        grid=new VerticalGridView(a);grid.setItemAnimator(null);
        // Cards are clipped to the grid, so a scrolled row never draws over the keyboard and tabs.
        grid.setClipChildren(true);grid.setClipToPadding(true);
        int glow=Ui.dp(a,PosterAdapter.GLOW_DP),side=edge-glow;
        android.util.DisplayMetrics m=a.getResources().getDisplayMetrics();
        int gridSpace=m.widthPixels-Ui.dp(a,NavRail.COLLAPSED_DP)-side-right;
        columns=3;int cardWidth=gridSpace/columns;artWidth=cardWidth-2*glow;artHeight=artWidth*3/2;
        grid.setNumColumns(columns);grid.setHorizontalSpacing(0);grid.setVerticalSpacing(Ui.dp(a,4));
        grid.setPadding(0,Ui.dp(a,6),0,safeY);
        grid.setWindowAlignment(BaseGridView.WINDOW_ALIGN_LOW_EDGE);
        grid.setWindowAlignmentOffsetPercent(BaseGridView.WINDOW_ALIGN_OFFSET_PERCENT_DISABLED);grid.setWindowAlignmentOffset(Ui.dp(a,6));
        grid.setItemAlignmentOffsetPercent(0f);grid.setItemAlignmentOffset(0);
        // Up from the top row always goes back to the tabs (and from there to the keyboard).
        grid.setOnKeyInterceptListener(e->{
            if(e.getAction()==KeyEvent.ACTION_DOWN&&e.getKeyCode()==KeyEvent.KEYCODE_DPAD_UP&&grid.getSelectedPosition()<columns){
                tabs.getChildAt(kind).requestFocus();return true;}
            return false;});
        FrameLayout.LayoutParams rp=new FrameLayout.LayoutParams(-1,-1);rp.leftMargin=side;rp.rightMargin=right-glow;rp.topMargin=top+Ui.dp(a,34);root.addView(grid,rp);
        View fade=new View(a);fade.setBackgroundResource(R.drawable.bottom_fade);
        root.addView(fade,new FrameLayout.LayoutParams(-1,Ui.dp(a,56),Gravity.BOTTOM));
        empty=Ui.text(a,"",18);empty.setTextColor(Ui.TEXT_3);empty.setVisibility(View.GONE);
        FrameLayout.LayoutParams ep=new FrameLayout.LayoutParams(-1,-2);ep.leftMargin=edge;ep.topMargin=top+Ui.dp(a,42);root.addView(empty,ep);
        changed();
    }

    /* ---------------- Keys and tabs ---------------- */

    /** Plain text at rest; the app's red fill and white ring only while the remote is on it. */
    private Drawable keyBackground(boolean surface){
        StateListDrawable states=new StateListDrawable();
        GradientDrawable on=Ui.rounded(Ui.PRIMARY_FOCUS,10,a);on.setStroke(Ui.dp(a,2),0xF2FFFFFF);
        GradientDrawable off=Ui.rounded(surface?Ui.SURFACE:0x00000000,10,a);
        states.addState(new int[]{android.R.attr.state_focused},on);states.addState(new int[]{},off);states.setExitFadeDuration(90);
        return states;
    }
    private static android.content.res.ColorStateList keyText(int rest){
        return new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_focused},{}},new int[]{0xFFFFFFFF,rest});
    }
    private TextView key(String label,int sp,Runnable press){
        TextView t=Ui.text(a,label,sp);t.setGravity(Gravity.CENTER);t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        t.setTextColor(keyText(Ui.TEXT_2));t.setBackground(keyBackground(false));t.setSingleLine(true);
        t.setFocusable(true);t.setFocusableInTouchMode(true);t.setClickable(true);
        t.setOnClickListener(v->press.run());
        t.setOnFocusChangeListener((v,f)->{Ui.focusScale(v,f);if(f)host.searchFocused(v);});
        return t;
    }
    private void buildLetters(){
        boolean hadFocus=letters.hasFocus();
        letters.removeAllViews();
        String set=digits?DIGITS:LETTERS;toggle.setText(digits?"ABC":"123");
        for(int i=0;i<set.length();i++){String k=String.valueOf(set.charAt(i));
            TextView t=key(k,20,()->type(k));letters.addView(t,new LinearLayout.LayoutParams(0,-1,1));}
        if(hadFocus)letters.getChildAt(0).requestFocus();
    }
    private void buildTabs(int focusIndex){
        tabs.removeAllViews();
        for(int i=0;i<KINDS.length;i++){final int which=i;boolean on=i==kind;
            LinearLayout tab=Ui.column(a);tab.setGravity(Gravity.CENTER_HORIZONTAL);tab.setFocusable(true);tab.setFocusableInTouchMode(true);tab.setClickable(true);
            tab.setBackground(keyBackground(false));Ui.pad(tab,a,12,6,12,0);
            TextView label=Ui.heading(a,KINDS[i],22);label.setTextColor(on?Ui.TEXT:Ui.TEXT_3);tab.addView(label);
            View line=new View(a);line.setBackground(Ui.rounded(Ui.GLOW,2,a));line.setVisibility(on?View.VISIBLE:View.INVISIBLE);
            // Sized to the label: a match_parent View inside a wrap_content column would take the whole row.
            LinearLayout.LayoutParams up=new LinearLayout.LayoutParams((int)Math.ceil(label.getPaint().measureText(KINDS[i])),Ui.dp(a,3));up.topMargin=Ui.dp(a,5);tab.addView(line,up);
            tab.setContentDescription("Search "+KINDS[i]+(on?", selected":""));
            tab.setOnFocusChangeListener((v,f)->{Ui.focusScale(v,f);label.setTextColor(f||which==kind?Ui.TEXT:Ui.TEXT_3);
                line.setBackground(Ui.rounded(f?0xFFFFFFFF:Ui.GLOW,2,a));if(f)host.searchFocused(v);});
            tab.setOnClickListener(v->{if(which==kind)return;kind=which;buildTabs(which);changed();});
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,-1);if(i>0)p.leftMargin=Ui.dp(a,14);tabs.addView(tab,p);
        }
        if(focusIndex>=0)tabs.getChildAt(focusIndex).requestFocus();
    }
    private void type(String s){if(query.length()<MAX_QUERY){query.append(s);changed();}}
    private void delete(){if(query.length()>0){query.setLength(query.length()-1);changed();}}

    /* ---------------- Results ---------------- */

    /** New catalog: keep the query and tab, rebuild the grid without moving focus off the keyboard. */
    void setCatalog(List<Catalog.Item> m,List<Catalog.Item> s){movies.clear();movies.addAll(m);series.clear();series.addAll(s);changed();}

    private void changed(){
        String q=query.toString(),needle=q.trim();
        SpannableStringBuilder text=new SpannableStringBuilder(q.isEmpty()?"Search movies and TV shows":q);
        if(q.isEmpty())text.setSpan(new ForegroundColorSpan(Ui.TEXT_3),0,text.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        int caret=q.isEmpty()?0:text.length();text.insert(caret,"|");
        text.setSpan(new ForegroundColorSpan(Ui.GLOW),caret,caret+1,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        field.setText(q.isEmpty()?"Search movies and TV shows":q);

        List<Catalog.Item> m=kind==2?new ArrayList<>():match(movies,needle),s=kind==1?new ArrayList<>():match(series,needle);
        List<Catalog.Item> all=new ArrayList<>();
        if(needle.isEmpty()){all.addAll(m);all.addAll(s);all=Catalog.recent(all,RECENT);}
        else all=ranked(m,s,needle);
        int total=m.size()+s.size();
        count.setText(needle.isEmpty()?"":total==1?"1 result":total+" results");
        heading.setText(needle.isEmpty()?"Recently Added":"Results");

        View focus=a.getCurrentFocus();boolean inGrid=focus!=null&&isIn(grid,focus);
        results.clear();results.addAll(limit(all,MAX_RESULTS));
        if(posters==null){posters=new PosterAdapter(a,results,artWidth,artHeight,true,item->{View f=a.getCurrentFocus();if(f!=null)host.searchFocused(f);});grid.setAdapter(posters);}
        else posters.notifyDataSetChanged();
        if(!results.isEmpty())grid.setSelectedPosition(0);
        heading.setVisibility(results.isEmpty()?View.INVISIBLE:View.VISIBLE);
        empty.setVisibility(results.isEmpty()?View.VISIBLE:View.GONE);
        empty.setText(needle.isEmpty()?"Your titles will appear here once they load.":"No matches for “"+needle+"”. Try fewer letters, or another tab.");
        // Typing from the grid (remote letters) must not strand focus on a card that was just replaced.
        if(inGrid)tabs.getChildAt(kind).requestFocus();
    }
    /** Titles that contain the letters, newest first when nothing is typed; best matches first otherwise. */
    private List<Catalog.Item> match(List<Catalog.Item> source,String needle){
        if(needle.isEmpty())return Catalog.recent(source,ROW);
        String n=needle.toLowerCase(Locale.US);
        List<Catalog.Item> starts=new ArrayList<>(),words=new ArrayList<>(),inside=new ArrayList<>();
        for(Catalog.Item item:source){String t=item.title.toLowerCase(Locale.US);
            if(t.startsWith(n)||t.startsWith("the "+n))starts.add(item);else if(t.contains(" "+n))words.add(item);else if(t.contains(n))inside.add(item);}
        List<Catalog.Item> out=new ArrayList<>(starts);out.addAll(words);out.addAll(inside);return out;
    }
    /** Top Results: movies and shows interleaved by how well the title matches. */
    private List<Catalog.Item> ranked(List<Catalog.Item> m,List<Catalog.Item> s,String needle){
        List<Catalog.Item> out=new ArrayList<>();String n=needle.toLowerCase(Locale.US);
        List<List<Catalog.Item>> lists=new ArrayList<>();lists.add(m);lists.add(s);
        for(int pass=0;pass<3;pass++)for(List<Catalog.Item> list:lists)for(Catalog.Item item:list){
            String t=item.title.toLowerCase(Locale.US);int score=t.startsWith(n)||t.startsWith("the "+n)?0:t.contains(" "+n)?1:2;
            if(score==pass)out.add(item);}
        return out;
    }
    private static List<Catalog.Item> limit(List<Catalog.Item> list,int n){return list.size()>n?new ArrayList<>(list.subList(0,n)):new ArrayList<>(list);}

    /* ---------------- Host calls ---------------- */

    /** Leaving Search starts it fresh next time (opening a title and coming back keeps it: that is another screen). */
    void show(boolean visible){
        if(!visible&&visible()&&(query.length()>0||kind!=0)){query.setLength(0);kind=0;buildTabs(-1);changed();}
        root.setVisibility(visible?View.VISIBLE:View.GONE);}
    boolean visible(){return root.getVisibility()==View.VISIBLE;}
    void focusDefault(){if(letters.getChildCount()>0)letters.getChildAt(0).requestFocus();}
    void refreshText(){if(posters!=null)posters.refreshText();}
    /** Letters and digits typed on a remote or keyboard go straight into the search. */
    boolean typeKey(int keyCode,KeyEvent e){
        if(keyCode==KeyEvent.KEYCODE_DEL){delete();return true;}
        int ch=e.getUnicodeChar();
        if(ch>0&&(Character.isLetterOrDigit(ch)||ch==' ')){
            if(ch==' '){if(query.length()>0&&query.charAt(query.length()-1)!=' ')type(" ");}
            else type(String.valueOf((char)Character.toLowerCase(ch)));
            return true;}
        return false;
    }
    private static boolean isIn(ViewGroup parent,View v){for(Object p=v.getParent();p instanceof View;p=((View)p).getParent())if(p==parent)return true;return false;}
}
