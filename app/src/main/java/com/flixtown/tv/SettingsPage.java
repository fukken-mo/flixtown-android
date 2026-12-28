package com.flixtown.tv;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.recyclerview.widget.RecyclerView;
import java.util.Locale;

/**
 * The Settings list, shown in the browse grid as a single column so it shares the grid's focus
 * handling (menu hand-off, Left opens the menu, focus kept when returning).
 *
 * Every row is something the app really does. Preferences are stored in the app's preferences
 * and read by the player each time playback starts.
 */
final class SettingsPage extends RecyclerView.Adapter<SettingsPage.Holder> {
    interface Host { void refreshCatalog(); void checkForUpdates(); void signOut(); String updateValue(); String updateDetail();
        /** Opens the renewal screen for an active account (in-app renewal). */
        void openRenewal();
        /** The backend now reports the account as not active: the same path as the startup refresh (renewal screen). */
        void accountEnded(); }

    static final String AUTOPLAY="autoplay_next",AUDIO_LANGUAGE="audio_language",SUBTITLES_ON="subtitles_on",
        SUBTITLE_LANGUAGE="subtitle_language",LAST_REFRESH="last_refresh_at";
    /** Settings survive signing out; everything else about the account does not. */
    static final String[] PLAYBACK_KEYS={AUTOPLAY,AUDIO_LANGUAGE,SUBTITLES_ON,SUBTITLE_LANGUAGE,ViewerOptions.SIZE,ViewerOptions.STYLE,ViewerOptions.SPEED};

    // ISO 639-1 codes; Media3 matches them against the stream's own language tags (en = eng, …).
    static final String[] LANGUAGE_CODES={"en","es","fr","de","it","pt","ar","hi","tr","ru","nl","pl","el","ja","ko","zh"};

    private static final int ACCOUNT=0,REFRESH=1,IMAGES=2,AUTOPLAY_ROW=3,AUDIO=4,SUBTITLES=5,SUBTITLE_LANG=6,UPDATES=7,VERSION=8,SIGN_OUT=9,RENEW=10,REMOTE_GUIDE=11,PROFILES=12;
    private static final int[] ALL_ROWS={ACCOUNT,PROFILES,RENEW,REFRESH,IMAGES,AUTOPLAY_ROW,AUDIO,SUBTITLES,SUBTITLE_LANG,REMOTE_GUIDE,UPDATES,VERSION,SIGN_OUT};
    /** "Renew subscription" is listed only when the panel offers in-app renewal. */
    private int[] ROWS=ALL_ROWS;
    static final int ROW_WIDTH_DP=760,ROW_COLOR=0xFF17161B;

    private final Activity a;private final Host host;private final SharedPreferences prefs;
    private long imageBytes=-1;

    SettingsPage(Activity a,Host host){this.a=a;this.host=host;this.prefs=Api.prefs(a);setHasStableIds(true);ROWS=rows();measureImages();}
    private int[] rows(){
        if(RenewalApi.available(a))return ALL_ROWS;
        int[] out=new int[ALL_ROWS.length-1];int n=0;for(int r:ALL_ROWS)if(r!=RENEW)out[n++]=r;return out;
    }

    @Override public int getItemCount(){return ROWS.length;}
    @Override public long getItemId(int position){return ROWS[position];}

    static final class Holder extends RecyclerView.ViewHolder{
        final TextView group,title,detail,value,avatar;final LinearLayout card,stats;final FrameLayout iconBox;final NavIcon icon;
        final Toggle toggle;final View divider;int row;boolean first,last;
        Holder(View v,TextView group,LinearLayout card,FrameLayout iconBox,NavIcon icon,TextView avatar,TextView title,TextView detail,TextView value,
               Toggle toggle,LinearLayout stats,View divider){
            super(v);this.group=group;this.card=card;this.iconBox=iconBox;this.icon=icon;this.avatar=avatar;this.title=title;this.detail=detail;
            this.value=value;this.toggle=toggle;this.stats=stats;this.divider=divider;}
    }

    /** An on/off switch: a rounded track with a knob, red when on. */
    static final class Toggle extends View {
        private final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private boolean on,focused;
        Toggle(android.content.Context c){super(c);}
        void set(boolean on,boolean focused){this.on=on;this.focused=focused;invalidate();}
        @Override protected void onDraw(android.graphics.Canvas c){
            float w=getWidth(),h=getHeight(),r=h/2f;
            paint.setStyle(android.graphics.Paint.Style.FILL);
            paint.setColor(on?(focused?0xFFFFFFFF:Ui.GLOW):(focused?0x59FFFFFF:0x33FFFFFF));
            c.drawRoundRect(0,0,w,h,r,r,paint);
            float inset=h*0.14f,knob=r-inset,cx=on?w-r:r;
            paint.setColor(on&&focused?Ui.PRIMARY_FOCUS:0xFFFFFFFF);
            c.drawCircle(cx,r,knob,paint);
        }
    }

    @Override public Holder onCreateViewHolder(ViewGroup parent,int type){
        LinearLayout item=new LinearLayout(a);item.setOrientation(LinearLayout.VERTICAL);item.setClipChildren(false);item.setClipToPadding(false);
        item.setLayoutParams(new RecyclerView.LayoutParams(Ui.dp(a,ROW_WIDTH_DP+16),ViewGroup.LayoutParams.WRAP_CONTENT));
        item.setPadding(Ui.dp(a,8),0,Ui.dp(a,8),0);
        TextView group=Ui.text(a,"",13);group.setTextColor(Ui.TEXT_3);group.setLetterSpacing(0.18f);group.setAllCaps(true);
        group.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
        group.setPadding(Ui.dp(a,4),Ui.dp(a,22),0,Ui.dp(a,10));item.addView(group);
        // Rows of one group are joined into one rounded panel, with a hairline between them.
        // The hairline sits on the panel colour, so the panel stays one piece; it starts after the icons.
        View divider=new View(a);
        android.graphics.drawable.LayerDrawable line=new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
            new android.graphics.drawable.ColorDrawable(ROW_COLOR),new android.graphics.drawable.ColorDrawable(0x1AFFFFFF)});
        line.setLayerInset(1,Ui.dp(a,78),0,0,0);divider.setBackground(line);
        LinearLayout.LayoutParams dv=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,Ui.dp(a,1));
        item.addView(divider,dv);

        LinearLayout card=new LinearLayout(a);card.setOrientation(LinearLayout.HORIZONTAL);card.setGravity(Gravity.CENTER_VERTICAL);
        card.setMinimumHeight(Ui.dp(a,64));Ui.pad(card,a,18,10,22,10);
        card.setFocusable(true);card.setFocusableInTouchMode(true);card.setClickable(true);
        item.addView(card,new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout iconBox=new FrameLayout(a);
        LinearLayout.LayoutParams ib=new LinearLayout.LayoutParams(Ui.dp(a,42),Ui.dp(a,42));ib.rightMargin=Ui.dp(a,18);card.addView(iconBox,ib);
        NavIcon icon=new NavIcon(a,0);
        FrameLayout.LayoutParams ip=new FrameLayout.LayoutParams(Ui.dp(a,24),Ui.dp(a,24),Gravity.CENTER);iconBox.addView(icon,ip);
        TextView avatar=Ui.heading(a,"",26);avatar.setGravity(Gravity.CENTER);avatar.setTextColor(0xFFFFFFFF);avatar.setVisibility(View.GONE);
        iconBox.addView(avatar,new FrameLayout.LayoutParams(-1,-1));

        LinearLayout words=Ui.column(a);
        card.addView(words,new LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1f));
        TextView title=Ui.heading(a,"",18);title.setSingleLine(true);title.setEllipsize(TextUtils.TruncateAt.END);words.addView(title);
        TextView detail=Ui.text(a,"",14);detail.setTextColor(Ui.TEXT_3);detail.setMaxLines(2);detail.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams dp=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,ViewGroup.LayoutParams.WRAP_CONTENT);dp.topMargin=Ui.dp(a,2);
        words.addView(detail,dp);
        // Account only: Status, Expiration and Devices as large tiles under the title.
        LinearLayout stats=Ui.row(a);stats.setVisibility(View.GONE);
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.topMargin=Ui.dp(a,12);sp.bottomMargin=Ui.dp(a,4);words.addView(stats,sp);
        TextView value=Ui.text(a,"",15);value.setSingleLine(true);value.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams vp=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,ViewGroup.LayoutParams.WRAP_CONTENT);vp.leftMargin=Ui.dp(a,20);
        card.addView(value,vp);
        Toggle toggle=new Toggle(a);toggle.setVisibility(View.GONE);
        LinearLayout.LayoutParams tg=new LinearLayout.LayoutParams(Ui.dp(a,48),Ui.dp(a,26));tg.leftMargin=Ui.dp(a,20);card.addView(toggle,tg);

        Holder h=new Holder(item,group,card,iconBox,icon,avatar,title,detail,value,toggle,stats,divider);
        card.setOnFocusChangeListener((v,f)->{styleRow(h,f);
            item.setTranslationZ(f?Ui.dp(a,2):0);
            card.animate().scaleX(f?1.012f:1f).scaleY(f?1.012f:1f).setDuration(130).start();});
        card.setOnClickListener(v->onSelect(h));
        return h;
    }

    @Override public void onBindViewHolder(Holder h,int position){
        h.row=ROWS[position];
        String group=groupFor(h.row);
        h.first=position==0||group!=null;h.last=position==ROWS.length-1||groupFor(ROWS[position+1])!=null;
        h.group.setVisibility(group==null?View.GONE:View.VISIBLE);if(group!=null)h.group.setText(group);
        h.divider.setVisibility(h.first?View.GONE:View.VISIBLE);
        h.title.setText(title(h.row));
        String detail=detail(h.row);h.detail.setVisibility(detail.isEmpty()?View.GONE:View.VISIBLE);h.detail.setText(detail);
        boolean toggle=isToggle(h.row);
        h.value.setText(toggle?"":value(h.row));h.value.setVisibility(toggle?View.GONE:View.VISIBLE);h.toggle.setVisibility(toggle?View.VISIBLE:View.GONE);
        boolean account=h.row==ACCOUNT;
        h.icon.setVisibility(account?View.GONE:View.VISIBLE);h.avatar.setVisibility(account?View.VISIBLE:View.GONE);
        h.icon.setType(icon(h.row));
        LinearLayout.LayoutParams ib=(LinearLayout.LayoutParams)h.iconBox.getLayoutParams();
        ib.width=ib.height=Ui.dp(a,account?60:42);ib.gravity=account?Gravity.TOP:Gravity.CENTER_VERTICAL;h.iconBox.setLayoutParams(ib);
        if(account)h.avatar.setText(initial());
        bindStats(h);
        h.card.setContentDescription(h.row==ACCOUNT?accountSummary():title(h.row)+". "+value(h.row));
        styleRow(h,h.card.isFocused());
    }

    private boolean isToggle(int row){return row==AUTOPLAY_ROW||row==SUBTITLES;}
    private boolean toggleOn(int row){return row==AUTOPLAY_ROW?prefs.getBoolean(AUTOPLAY,true):prefs.getBoolean(SUBTITLES_ON,false);}
    private static int icon(int row){
        switch(row){
            case PROFILES:return NavIcon.PEOPLE;case RENEW:return NavIcon.CARD;case REFRESH:return NavIcon.REFRESH;case IMAGES:return NavIcon.PICTURE;
            case AUTOPLAY_ROW:return NavIcon.AUTOPLAY;case AUDIO:return NavIcon.SPEAKER;case SUBTITLES:return NavIcon.CAPTIONS;case SUBTITLE_LANG:return NavIcon.GLOBE;
            case REMOTE_GUIDE:return NavIcon.REMOTE;case UPDATES:return NavIcon.DOWNLOAD;case VERSION:return NavIcon.INFO;case SIGN_OUT:return NavIcon.EXIT;
            default:return NavIcon.PERSON;
        }
    }
    /** The active profile's first letter for the account picture. */
    private String initial(){
        for(ProfileCatalog.Profile p:Profiles.catalog(a).profiles)if(p.id.equals(Profiles.activeId(a))&&p.name!=null&&!p.name.trim().isEmpty())
            return p.name.trim().substring(0,1).toUpperCase(Locale.getDefault());
        return "F";
    }

    /**
     * One panel per group: the first row rounds its top corners, the last its bottom ones. The focused
     * row lifts out of the panel with the app's focus style (red-tinted fill, red edge) on all corners.
     */
    private void styleRow(Holder h,boolean focused){
        float r=Ui.dp(a,16);
        GradientDrawable bg=new GradientDrawable();
        if(focused){bg.setColor(Ui.FOCUS_FILL);bg.setStroke(Ui.dp(a,2),Ui.GLOW);bg.setCornerRadius(Ui.dp(a,14));}
        else{bg.setColor(ROW_COLOR);float t=h.first?r:0,b=h.last?r:0;bg.setCornerRadii(new float[]{t,t,t,t,b,b,b,b});}
        h.card.setBackground(bg);
        LinearLayout.LayoutParams cp=(LinearLayout.LayoutParams)h.card.getLayoutParams();int gap=h.last?Ui.dp(a,4):0;
        if(cp.bottomMargin!=gap){cp.bottomMargin=gap;h.card.setLayoutParams(cp);}
        // Icon tile: a soft square; red while focused.
        boolean account=h.row==ACCOUNT;
        GradientDrawable tile;
        if(account){tile=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xFFE0605C,0xFF8E2A2A});tile.setShape(GradientDrawable.OVAL);}
        else{tile=Ui.rounded(focused?Ui.PRIMARY_FOCUS:0x14FFFFFF,12,a);}
        h.iconBox.setBackground(tile);h.icon.setActive(focused);
        h.title.setTextColor(h.row==SIGN_OUT&&!focused?0xFFF0A29F:Ui.TEXT);
        h.detail.setTextColor(focused?Ui.TEXT_2:Ui.TEXT_3);
        h.value.setTextColor(focused?Ui.TEXT:Ui.TEXT_2);
        if(isToggle(h.row))h.toggle.set(toggleOn(h.row),focused);
    }

    private static String groupFor(int row){
        switch(row){case ACCOUNT:return "Account";case REFRESH:return "Content";case AUTOPLAY_ROW:return "Playback";case REMOTE_GUIDE:return "Help";case UPDATES:return "App";default:return null;}
    }
    private static String title(int row){
        switch(row){
            case ACCOUNT:return "Subscription";
            case RENEW:return "Renew subscription";
            case PROFILES:return "Profiles";
            case REFRESH:return "Check for new movies and shows";
            case IMAGES:return "Clear image cache";
            case AUTOPLAY_ROW:return "Autoplay next episode";
            case AUDIO:return "Preferred audio language";
            case SUBTITLES:return "Subtitles";
            case SUBTITLE_LANG:return "Subtitle language";
            case REMOTE_GUIDE:return "Remote Guide";
            case UPDATES:return "Check for app updates";
            case VERSION:return "App version";
            default:return "Sign out";
        }
    }
    private String detail(int row){
        switch(row){
            case ACCOUNT:{String[] account=AccountStore.read(a);
                return (account==null?"":"Signed in as "+account[0]+"  ·  ")+accountState();}
            case RENEW:return "Add time with Cash App Pay, right here on the TV";
            case PROFILES:return "Switch profile, choose a picture or change a name";
            case REFRESH:{if(StartupRefresh.running())return "Checking now…";
                long at=prefs.getLong(LAST_REFRESH,0);
                if(at<=0)return "Updates your account and the full catalog";
                long now=System.currentTimeMillis();
                return now-at<DateUtils.MINUTE_IN_MILLIS?"Last updated just now":"Last updated "+DateUtils.getRelativeTimeSpanString(at,now,DateUtils.MINUTE_IN_MILLIS);}
            case IMAGES:return imageBytes<0?"Posters and artwork saved on this TV":imageBytes==0?"No artwork is saved on this TV right now":
                "Posters and artwork use "+megabytes(imageBytes)+". They download again as you browse.";
            case AUTOPLAY_ROW:return "Starts the next episode when one ends, with a countdown you can cancel";
            case AUDIO:return "Used when a title has more than one audio track";
            case SUBTITLES:return "Turn on to show subtitles automatically when a title has them";
            case SUBTITLE_LANG:return prefs.getBoolean(SUBTITLES_ON,false)?"Chosen when subtitles start automatically":"Used when subtitles are on";
            case REMOTE_GUIDE:return "Simple remote controls for browsing and watching";
            case UPDATES:return host.updateDetail();
            case VERSION:return "";
            default:return "Removes this account from the TV";
        }
    }
    private String value(int row){
        switch(row){
            case ACCOUNT:return "Check now  ›";
            case RENEW:return "Renew  ›";
            case PROFILES:{for(ProfileCatalog.Profile p:Profiles.catalog(a).profiles)if(p.id.equals(Profiles.activeId(a)))return p.name+"  ›";return "Open  ›";}
            case AUTOPLAY_ROW:return prefs.getBoolean(AUTOPLAY,true)?"On":"Off";
            case SUBTITLES:return prefs.getBoolean(SUBTITLES_ON,false)?"On":"Off";
            case AUDIO:{String code=prefs.getString(AUDIO_LANGUAGE,"");return code.isEmpty()?"Stream default  ›":languageName(code)+"  ›";}
            case SUBTITLE_LANG:{String code=prefs.getString(SUBTITLE_LANGUAGE,"");return code.isEmpty()?"Device language  ›":languageName(code)+"  ›";}
            case VERSION:return BuildConfig.VERSION_NAME;
            case REMOTE_GUIDE:return "Open  ›";
            case UPDATES:return host.updateValue();
            case IMAGES:return imageBytes<=0?"":megabytes(imageBytes);
            default:return "";
        }
    }
    /** When the details were last confirmed by the server, or that this check is running or failed. */
    private String accountState(){
        if(AccountInfo.checking())return "Checking your subscription…";
        long at=AccountInfo.checkedAt(a),now=System.currentTimeMillis();
        String when=at<=0?"":now-at<DateUtils.MINUTE_IN_MILLIS?"just now":DateUtils.getRelativeTimeSpanString(at,now,DateUtils.MINUTE_IN_MILLIS).toString();
        if(AccountInfo.lastCheckFailed(a))return when.isEmpty()?"Couldn't check your subscription. Select to try again.":"Couldn't refresh. Showing details from "+when+".";
        return when.isEmpty()?"Select to check your subscription now.":"Updated "+when;
    }
    /** Large tiles: Status, Expiration (a date or Never) and Devices (max_connections), each only when the server reported it. */
    private void bindStats(Holder h){
        h.stats.removeAllViews();
        if(h.row!=ACCOUNT){h.stats.setVisibility(View.GONE);return;}
        String status=AccountInfo.status(a),expiration=AccountInfo.expiration(a);int connections=AccountInfo.connections(a);
        boolean active=AccountInfo.isActive(status);
        addStat(h.stats,"Status",status.isEmpty()?"Unknown":active?"Active":status,status.isEmpty()?Ui.TEXT_2:active?0xFF6FCF97:0xFFF0A29F,!status.isEmpty());
        if(!expiration.isEmpty())addStat(h.stats,"Expiration",expiration,Ui.TEXT,false);
        if(connections>0)addStat(h.stats,"Devices",String.valueOf(connections),Ui.TEXT,false);
        h.stats.setVisibility(View.VISIBLE);
    }
    private void addStat(LinearLayout stats,String label,String value,int color,boolean dot){
        LinearLayout tile=Ui.column(a);
        GradientDrawable bg=Ui.rounded(0x14FFFFFF,10,a);bg.setStroke(Ui.dp(a,1),0x1FFFFFFF);tile.setBackground(bg);
        Ui.pad(tile,a,16,10,16,12);
        TextView l=Ui.text(a,label,12);l.setTextColor(Ui.TEXT_3);l.setLetterSpacing(0.14f);l.setAllCaps(true);tile.addView(l);
        TextView v=Ui.heading(a,dot?"●  "+value:value,24);v.setTextColor(Ui.TEXT);v.setSingleLine(true);
        if(dot){android.text.SpannableString text=new android.text.SpannableString(v.getText());
            text.setSpan(new android.text.style.ForegroundColorSpan(color),0,text.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);v.setText(text);}
        else v.setTextColor(color);
        LinearLayout.LayoutParams vp=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,ViewGroup.LayoutParams.WRAP_CONTENT);vp.topMargin=Ui.dp(a,2);
        tile.addView(v,vp);
        LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1f);
        if(stats.getChildCount()>0)tp.leftMargin=Ui.dp(a,10);
        stats.addView(tile,tp);
    }
    /** Read aloud by TalkBack and used by the emulator check: "Subscription. Status Active. Expiration Never. Devices 3." */
    private String accountSummary(){
        StringBuilder out=new StringBuilder("Subscription. Status ").append(AccountInfo.status(a).isEmpty()?"Unknown":AccountInfo.status(a)).append('.');
        String expiration=AccountInfo.expiration(a);if(!expiration.isEmpty())out.append(" Expiration ").append(expiration).append('.');
        int connections=AccountInfo.connections(a);if(connections>0)out.append(" Devices ").append(connections).append('.');
        return out.toString();
    }
    /** Settings was opened: ask the server for the current details (account only, quick) and redraw. */
    void checkAccount(boolean force){
        AccountInfo.refresh(a,force,saved->{
            if(a.isFinishing())return;
            refreshStatus();
            if(saved && !AccountInfo.isActive(AccountInfo.status(a)))host.accountEnded();
            else if(force && !saved)android.widget.Toast.makeText(a,"Couldn't reach the server. Showing your last saved details.",android.widget.Toast.LENGTH_SHORT).show();
        });
        if(AccountInfo.checking())notifyItemChanged(indexOf(ACCOUNT));
    }
    static String languageName(String code){
        Locale l=new Locale(code);String name=l.getDisplayLanguage(Locale.getDefault());
        return name.isEmpty()?code:Character.toUpperCase(name.charAt(0))+name.substring(1);
    }
    private static String megabytes(long bytes){
        if(bytes<1024*1024)return bytes<=0?"0 MB":"<1 MB";
        return String.format(Locale.US,"%.0f MB",bytes/1048576.0);
    }

    private void onSelect(Holder h){
        switch(h.row){
            case ACCOUNT:checkAccount(true);break;
            case PROFILES:a.startActivity(new android.content.Intent(a,ProfilesActivity.class));break;
            case RENEW:host.openRenewal();break;
            case REFRESH:host.refreshCatalog();notifyItemChanged(indexOf(REFRESH));break;
            case IMAGES:
                Images.clearCache(new android.os.Handler(android.os.Looper.getMainLooper()),freed->{
                    imageBytes=0;notifyItemChanged(indexOf(IMAGES));
                    android.widget.Toast.makeText(a,freed>0?"Cleared "+megabytes(freed)+" of saved artwork":"There was no saved artwork to clear",android.widget.Toast.LENGTH_SHORT).show();});
                break;
            case AUTOPLAY_ROW:prefs.edit().putBoolean(AUTOPLAY,!prefs.getBoolean(AUTOPLAY,true)).apply();notifyItemChanged(indexOf(AUTOPLAY_ROW));break;
            case SUBTITLES:prefs.edit().putBoolean(SUBTITLES_ON,!prefs.getBoolean(SUBTITLES_ON,false)).apply();
                notifyItemChanged(indexOf(SUBTITLES));notifyItemChanged(indexOf(SUBTITLE_LANG));break;
            case AUDIO:pickLanguage("Preferred audio language","Stream default",AUDIO_LANGUAGE,AUDIO);break;
            case SUBTITLE_LANG:pickLanguage("Subtitle language","Device language ("+Locale.getDefault().getDisplayLanguage()+")",SUBTITLE_LANGUAGE,SUBTITLE_LANG);break;
            case REMOTE_GUIDE:a.startActivity(new android.content.Intent(a,RemoteGuideActivity.class));break;
            case UPDATES:host.checkForUpdates();break;
            case SIGN_OUT:host.signOut();break;
            default:break;   // app version is information only
        }
    }
    private void pickLanguage(String title,String first,String key,int row){
        String[] labels=new String[LANGUAGE_CODES.length+1];labels[0]=first;
        String current=prefs.getString(key,"");int selected=0;
        for(int i=0;i<LANGUAGE_CODES.length;i++){labels[i+1]=languageName(LANGUAGE_CODES[i]);if(LANGUAGE_CODES[i].equals(current))selected=i+1;}
        Ui.picker(a,title,labels,selected,which->{
            prefs.edit().putString(key,which==0?"":LANGUAGE_CODES[which-1]).apply();notifyItemChanged(indexOf(row));});
    }
    private int indexOf(int row){for(int i=0;i<ROWS.length;i++)if(ROWS[i]==row)return i;return 0;}

    /** Checking, up to date, available, downloading, ready or failed. */
    void updateRowChanged(){notifyItemChanged(indexOf(UPDATES));}
    /** Refreshes the rows whose text depends on the account or the last refresh. */
    void refreshStatus(){
        int[] now=rows();if(now.length!=ROWS.length){ROWS=now;notifyDataSetChanged();return;}   // renewal offer appeared or went away
        notifyItemChanged(indexOf(ACCOUNT));notifyItemChanged(indexOf(REFRESH));}
    private void measureImages(){Api.IO.execute(()->{long bytes=Images.diskBytes();
        a.runOnUiThread(()->{imageBytes=bytes;if(!a.isFinishing())notifyItemChanged(indexOf(IMAGES));});});}
}
