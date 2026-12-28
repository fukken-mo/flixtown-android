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
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The Search page's typing header, for other screens (Requests): a wide search bar (icon, what is typed,
 * a count), the alphabet on one line with ABC/123, Space, delete and Clear, and tabs with a red underline.
 * Flix Town's own keys, so nothing depends on the TV's keyboard; remote/keyboard letters go in through
 * {@link #typeKey}. Every change calls {@link Listener#changed}.
 */
final class TypeKeys {
    interface Listener { void changed(String query); void tab(int index); }
    private static final String LETTERS="abcdefghijklmnopqrstuvwxyz",DIGITS="1234567890";
    private static final int MAX_QUERY=40;

    final LinearLayout header,bar,strip,tabs;
    private final Activity a;private final Listener listener;private final String hint;
    private final TextView field,count,toggle;private final LinearLayout letters;
    private final StringBuilder query=new StringBuilder();private final String[] names;
    private boolean digits;private int selected;

    TypeKeys(Activity a,String hint,String[] tabNames,Listener listener){
        this.a=a;this.hint=hint;this.names=tabNames;this.listener=listener;
        header=Ui.column(a);header.setClipChildren(false);header.setClipToPadding(false);
        bar=Ui.row(a);bar.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable pill=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xFF201E24,0xFF141317});
        pill.setCornerRadius(Ui.dp(a,28));pill.setStroke(Ui.dp(a,1),0x29FFFFFF);bar.setBackground(pill);Ui.pad(bar,a,22,0,24,0);
        header.addView(bar,new LinearLayout.LayoutParams(-1,Ui.dp(a,56)));
        NavIcon icon=new NavIcon(a,1);bar.addView(icon,new LinearLayout.LayoutParams(Ui.dp(a,24),Ui.dp(a,24)));
        field=Ui.text(a,"",23);field.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        field.setSingleLine(true);field.setEllipsize(TextUtils.TruncateAt.START);
        LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(0,-2,1);fp.leftMargin=Ui.dp(a,14);bar.addView(field,fp);
        count=Ui.text(a,"",14);count.setTextColor(Ui.TEXT_3);bar.addView(count);

        strip=Ui.row(a);strip.setGravity(Gravity.CENTER_VERTICAL);strip.setClipChildren(false);strip.setClipToPadding(false);
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,Ui.dp(a,46));sp.topMargin=Ui.dp(a,10);header.addView(strip,sp);
        toggle=key("123",14,()->{digits=!digits;buildLetters();});toggle.setTextColor(keyText(Ui.TEXT_3));toggle.setLetterSpacing(0.12f);
        strip.addView(toggle,new LinearLayout.LayoutParams(Ui.dp(a,52),-1));
        letters=Ui.row(a);letters.setClipChildren(false);letters.setClipToPadding(false);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,1);lp.leftMargin=Ui.dp(a,6);strip.addView(letters,lp);
        TextView space=key("Space",15,()->{if(query.length()>0&&query.charAt(query.length()-1)!=' ')type(" ");});
        TextView back=key("⌫",17,this::delete);back.setContentDescription("Delete");
        TextView clear=key("Clear",15,()->{if(query.length()>0){query.setLength(0);changed();}});
        for(TextView t:new TextView[]{space,back,clear}){t.setBackground(keyBackground(true));Ui.pad(t,a,16,0,16,0);
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,-1);p.leftMargin=Ui.dp(a,6);strip.addView(t,p);}
        buildLetters();

        tabs=Ui.row(a);tabs.setClipChildren(false);tabs.setClipToPadding(false);
        LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(-2,Ui.dp(a,48));tp.topMargin=Ui.dp(a,8);tp.leftMargin=-Ui.dp(a,12);header.addView(tabs,tp);
        buildTabs(-1);
        showText();
    }

    String query(){return query.toString();}
    int selected(){return selected;}
    View tab(int i){return tabs.getChildAt(i);}
    void focusKeys(){if(letters.getChildCount()>0)letters.getChildAt(0).requestFocus();}
    void setCount(String text){count.setText(text);}
    /** Shows or hides the bar and the alphabet (the tabs stay). */
    void showTyping(boolean on){bar.setVisibility(on?View.VISIBLE:View.GONE);strip.setVisibility(on?View.VISIBLE:View.GONE);}
    void select(int i,boolean focus){selected=i;buildTabs(focus?i:-1);}
    boolean inKeys(View v){for(Object p=v==null?null:v.getParent();p instanceof View;p=((View)p).getParent())if(p==strip)return true;return false;}

    /** Letters and digits typed on a remote or keyboard go straight in. */
    boolean typeKey(int keyCode,KeyEvent e){
        if(bar.getVisibility()!=View.VISIBLE)return false;
        if(keyCode==KeyEvent.KEYCODE_DEL){delete();return true;}
        int ch=e.getUnicodeChar();
        if(ch>0&&(Character.isLetterOrDigit(ch)||ch==' ')){
            if(ch==' '){if(query.length()>0&&query.charAt(query.length()-1)!=' ')type(" ");}
            else type(String.valueOf((char)Character.toLowerCase(ch)));
            return true;}
        return false;
    }

    private void type(String s){if(query.length()<MAX_QUERY){query.append(s);changed();}}
    private void delete(){if(query.length()>0){query.setLength(query.length()-1);changed();}}
    private void changed(){showText();listener.changed(query.toString());}
    private void showText(){
        String q=query.toString();
        SpannableStringBuilder text=new SpannableStringBuilder(q.isEmpty()?hint:q);
        if(q.isEmpty())text.setSpan(new ForegroundColorSpan(Ui.TEXT_3),0,text.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        int caret=q.isEmpty()?0:text.length();text.insert(caret,"|");
        text.setSpan(new ForegroundColorSpan(Ui.GLOW),caret,caret+1,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        field.setText(text);
    }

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
        t.setOnFocusChangeListener((v,f)->Ui.focusScale(v,f));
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
        for(int i=0;i<names.length;i++){final int which=i;boolean on=i==selected;
            LinearLayout tab=Ui.column(a);tab.setGravity(Gravity.CENTER_HORIZONTAL);tab.setFocusable(true);tab.setFocusableInTouchMode(true);tab.setClickable(true);
            tab.setBackground(keyBackground(false));Ui.pad(tab,a,12,6,12,0);
            TextView label=Ui.heading(a,names[i],22);label.setTextColor(on?Ui.TEXT:Ui.TEXT_3);tab.addView(label);
            View line=new View(a);line.setBackground(Ui.rounded(Ui.GLOW,2,a));line.setVisibility(on?View.VISIBLE:View.INVISIBLE);
            LinearLayout.LayoutParams up=new LinearLayout.LayoutParams((int)Math.ceil(label.getPaint().measureText(names[i])),Ui.dp(a,3));up.topMargin=Ui.dp(a,5);tab.addView(line,up);
            tab.setContentDescription(names[i]);
            tab.setOnFocusChangeListener((v,f)->{Ui.focusScale(v,f);label.setTextColor(f||which==selected?Ui.TEXT:Ui.TEXT_3);
                line.setBackground(Ui.rounded(f?0xFFFFFFFF:Ui.GLOW,2,a));});
            tab.setOnClickListener(v->{if(which==selected)return;listener.tab(which);});
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,-1);if(i>0)p.leftMargin=Ui.dp(a,14);tabs.addView(tab,p);
        }
        if(focusIndex>=0)tabs.getChildAt(focusIndex).requestFocus();
    }
}
