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
import androidx.leanback.widget.HorizontalGridView;
import androidx.leanback.widget.OnChildViewHolderSelectedListener;
import androidx.leanback.widget.VerticalGridView;
import androidx.recyclerview.widget.RecyclerView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Search ("Spotlight"): a wide search bar, the alphabet on one line under it, All / Movies / TV Shows
 * tabs, and results laid out exactly like Home: a row of landscape Top Results, then poster rows.
 *
 * The keyboard is Flix Town's own, so nothing depends on the TV's system keyboard; letters typed on a
 * remote or keyboard also go straight in (HomeActivity forwards them). Letters are plain text that
 * light up red only when the remote is on them (the app's one focus rule). Left from the first key or
 * a row's first card leaves the page (HomeActivity opens the menu). Every change updates the rows at once.
 */
final class SearchPage implements HomeCards.Listener {
    interface Host { void searchFocused(View v); void openTitle(Catalog.Item item); }

    private static final String[] KINDS={"All","Movies","TV Shows"};
    private static final String LETTERS="abcdefghijklmnopqrstuvwxyz",DIGITS="1234567890";
    private static final int TOP=10,ROW=30,MAX_QUERY=40;

    final FrameLayout root;
    private final Activity a;private final Host host;
    private final TextView field,count,empty;
    private final LinearLayout letters,tabs;private final TextView toggle;
    private final VerticalGridView rows;private final RowsAdapter adapter=new RowsAdapter();
    private final List<HomeFeed.Section> sections=new ArrayList<>();
    private final List<Catalog.Item> movies=new ArrayList<>(),series=new ArrayList<>();
    private final StringBuilder query=new StringBuilder();
    private int kind;private boolean digits;

    SearchPage(Activity a,Host host){
        this.a=a;this.host=host;
        int safeY=Ui.safeY(a),edge=Ui.dp(a,16),right=Ui.dp(a,48);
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

        /* ---- All / Movies / TV Shows ---- */
        tabs=Ui.row(a);tabs.setClipChildren(false);tabs.setClipToPadding(false);
        LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(-2,Ui.dp(a,48));tp.topMargin=Ui.dp(a,8);tp.leftMargin=-Ui.dp(a,12);header.addView(tabs,tp);
        buildTabs(-1);

        /* ---- Results: Home-style rows ---- */
        int top=safeY+Ui.dp(a,56+10+46+8+48+8);
        rows=new VerticalGridView(a);rows.setItemAnimator(null);rows.setClipChildren(false);rows.setClipToPadding(false);
        rows.setPadding(0,0,0,safeY);rows.setAdapter(adapter);
        rows.setWindowAlignment(BaseGridView.WINDOW_ALIGN_LOW_EDGE);
        rows.setWindowAlignmentOffsetPercent(BaseGridView.WINDOW_ALIGN_OFFSET_PERCENT_DISABLED);rows.setWindowAlignmentOffset(0);
        rows.setItemAlignmentOffsetPercent(0f);rows.setItemAlignmentOffset(0);
        FrameLayout.LayoutParams rp=new FrameLayout.LayoutParams(-1,-1);rp.topMargin=top;root.addView(rows,rp);
        // Fade the bottom edge so a peeking row reads as "more below".
        View fade=new View(a);fade.setBackgroundResource(R.drawable.bottom_fade);
        root.addView(fade,new FrameLayout.LayoutParams(-1,Ui.dp(a,56),Gravity.BOTTOM));
        empty=Ui.text(a,"",18);empty.setTextColor(Ui.TEXT_3);empty.setVisibility(View.GONE);
        FrameLayout.LayoutParams ep=new FrameLayout.LayoutParams(-1,-2);ep.leftMargin=edge;ep.topMargin=top+Ui.dp(a,8);root.addView(empty,ep);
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

    /** New catalog: keep the query and tab, rebuild the rows without moving focus off the keyboard. */
    void setCatalog(List<Catalog.Item> m,List<Catalog.Item> s){movies.clear();movies.addAll(m);series.clear();series.addAll(s);changed();}

    private void changed(){
        String q=query.toString(),needle=q.trim();
        SpannableStringBuilder text=new SpannableStringBuilder(q.isEmpty()?"Search movies and TV shows":q);
        if(q.isEmpty())text.setSpan(new ForegroundColorSpan(Ui.TEXT_3),0,text.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        int caret=q.isEmpty()?0:text.length();text.insert(caret,"|");
        text.setSpan(new ForegroundColorSpan(Ui.GLOW),caret,caret+1,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        field.setText(text);

        List<Catalog.Item> m=kind==2?new ArrayList<>():match(movies,needle),s=kind==1?new ArrayList<>():match(series,needle);
        List<Catalog.Item> all=new ArrayList<>();
        if(needle.isEmpty()){all.addAll(m);all.addAll(s);all=Catalog.recent(all,TOP);}
        else all=ranked(m,s,needle);
        int total=m.size()+s.size();
        count.setText(needle.isEmpty()?"":total==1?"1 result":total+" results");

        View focus=a.getCurrentFocus();boolean inRows=focus!=null&&isIn(rows,focus);
        sections.clear();
        if(!all.isEmpty())sections.add(new HomeFeed.Section(HomeFeed.WIDE,"top",needle.isEmpty()?"Recently Added":"Top Results",null,limit(all,TOP)));
        if(kind!=2&&!m.isEmpty())sections.add(new HomeFeed.Section(HomeFeed.POSTERS,"movies",kind==1&&!needle.isEmpty()?"More Movies":"Movies",null,limit(m,ROW)));
        if(kind!=1&&!s.isEmpty())sections.add(new HomeFeed.Section(HomeFeed.POSTERS,"series",kind==2&&!needle.isEmpty()?"More TV Shows":"TV Shows",null,limit(s,ROW)));
        for(HomeFeed.Section x:sections)x.adapter=HomeCards.adapter(a,x,this);
        adapter.notifyDataSetChanged();if(!sections.isEmpty())rows.setSelectedPosition(0);
        empty.setVisibility(sections.isEmpty()?View.VISIBLE:View.GONE);
        empty.setText(needle.isEmpty()?"Your titles will appear here once they load.":"No matches for “"+needle+"”. Try fewer letters, or another tab.");
        // Typing from a row (remote letters) must not strand focus on a card that was just replaced.
        if(inRows)tabs.getChildAt(kind).requestFocus();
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

    /* ---------------- HomeCards.Listener ---------------- */

    @Override public void onFocus(Catalog.Item item){View f=a.getCurrentFocus();if(f!=null)host.searchFocused(f);}
    @Override public void onOpen(Catalog.Item item,HomeFeed.Section section){host.openTitle(item);}
    @Override public void onMenu(Catalog.Item item,HomeFeed.Section section){}

    /* ---------------- Rows ---------------- */

    private static final class RowHolder extends RecyclerView.ViewHolder{final TextView title;final HorizontalGridView list;HomeFeed.Section section;
        RowHolder(View v,TextView title,HorizontalGridView list){super(v);this.title=title;this.list=list;}}
    private final class RowsAdapter extends RecyclerView.Adapter<RowHolder>{
        @Override public int getItemCount(){return sections.size();}
        @Override public int getItemViewType(int p){return sections.get(p).type;}
        @Override public RowHolder onCreateViewHolder(ViewGroup parent,int type){
            LinearLayout row=Ui.column(a);row.setClipChildren(false);row.setClipToPadding(false);row.setLayoutParams(new RecyclerView.LayoutParams(-1,-2));
            TextView title=Ui.heading(a,"",22);title.setSingleLine(true);title.setGravity(Gravity.CENTER_VERTICAL);title.setPadding(Ui.dp(a,16),0,0,0);
            row.addView(title,new LinearLayout.LayoutParams(-1,Ui.dp(a,34)));
            HorizontalGridView list=new HorizontalGridView(a);list.setClipChildren(false);list.setClipToPadding(false);list.setItemAnimator(null);
            list.setHorizontalSpacing(Ui.dp(a,2));int pad=Ui.dp(a,16-HomeCards.GLOW);
            list.setPadding(pad,Ui.dp(a,5),Ui.dp(a,40),Ui.dp(a,5));
            list.setWindowAlignment(BaseGridView.WINDOW_ALIGN_BOTH_EDGE);
            list.setWindowAlignmentOffsetPercent(BaseGridView.WINDOW_ALIGN_OFFSET_PERCENT_DISABLED);
            list.setWindowAlignmentOffset(pad);list.setItemAlignmentOffsetPercent(0f);list.setItemAlignmentOffset(0);
            row.addView(list,new LinearLayout.LayoutParams(-1,HomeCards.listHeight(a,type)+Ui.dp(a,10)));
            RowHolder h=new RowHolder(row,title,list);
            list.setOnChildViewHolderSelectedListener(new OnChildViewHolderSelectedListener(){
                @Override public void onChildViewHolderSelected(RecyclerView parent,RecyclerView.ViewHolder child,int position,int sub){
                    if(h.section!=null&&position>=0)h.section.selected=position;}});
            return h;
        }
        @Override public void onBindViewHolder(RowHolder h,int position){
            HomeFeed.Section s=sections.get(position);h.section=null;h.title.setText(s.title);
            if(h.list.getAdapter()!=s.adapter)h.list.setAdapter(s.adapter);
            int keep=Math.min(s.selected,Math.max(0,s.items.size()-1));h.list.setSelectedPosition(keep);h.section=s;
        }
        @Override public void onViewRecycled(RowHolder h){h.section=null;h.list.setAdapter(null);}
    }

    /* ---------------- Host calls ---------------- */

    void show(boolean visible){root.setVisibility(visible?View.VISIBLE:View.GONE);}
    boolean visible(){return root.getVisibility()==View.VISIBLE;}
    void focusDefault(){if(letters.getChildCount()>0)letters.getChildAt(0).requestFocus();}
    void refreshText(){for(HomeFeed.Section s:sections)if(s.adapter!=null)s.adapter.notifyItemRangeChanged(0,s.adapter.getItemCount(),HomeCards.TEXT);}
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
