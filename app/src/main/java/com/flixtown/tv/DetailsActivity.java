package com.flixtown.tv;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.leanback.widget.BaseGridView;
import androidx.leanback.widget.HorizontalGridView;
import androidx.recyclerview.widget.RecyclerView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Movie and TV show details.
 *
 * Both start with a full-bleed backdrop behind the title, metadata, synopsis and actions.
 * Movies then show a compact row of round cast portraits and a "More Like This" row of posters
 * that exist in this catalog, all sized to fit one TV screen inside the safe area. TV shows keep
 * the season selector and episode row, followed by the cast. Rows are Leanback grids, so every
 * action, actor and poster is one D-pad press away and each row remembers its position.
 */
public class DetailsActivity extends Activity {
    private static final int SIDE_DP=56,CAST_ROW_DP=92,SECTION_LABEL_DP=38;
    // Fixed heights for the movie layout, so the poster row can be sized once and never overflows.
    private static final int TITLE_DP=54,META_DP=24,SUMMARY_DP=62,ACTIONS_DP=46,CAST_GAP_DP=14,INFO_GAPS_DP=4+8+14;
    private int moreArtWidth,moreArtHeight;
    private String id,kind,title,extension,categoryId;
    private LinearLayout content,episodeArea,seasonContent,castSection,moreSection;
    private HorizontalGridView castRow,moreRow;
    private TextView summary,metaLine,episodePreviewTitle;private ImageView backdrop,episodeBackdrop,nextEpisodeBackdrop;
    private Button episodeMoreInfo,seasonSelector;
    /** One chip per season; {@link #seasonSelector} is the chip of the season shown (episode cards go Up to it). */
    private final List<View> seasonChips=new ArrayList<>();
    private long previewArtGeneration;
    private final android.os.Handler previewHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private Runnable pendingPreview;
    private JSONObject previewEpisode;
    private String seriesPlot="Loading details…",seriesArt="";
    private android.view.ViewTreeObserver.OnGlobalFocusChangeListener previewFocusListener;
    private Button trailerButton,watch,favorite;
    private boolean enrichedCast,movie;
    private final List<JSONObject> castPeople=new ArrayList<>();
    private List<JSONObject> orderedEpisodes;private int seasonIndex;private boolean playedOnOpen;
    /** The episode the page opens on and highlights (see SeriesResume), and its card once shown. */
    private String openEpisodeId="";private View openEpisodeCard;
    /** "resume_now" / "start_over" from Home's Continue Watching menu, for the play-on-open episode only. */
    private String openPlayMode;
    /** This title as the catalog knows it (for its TMDB rating), and the server's details once loaded. */
    private Catalog.Item self;private JSONObject lastInfo;
    private final Runnable ratingChanged=()->{if(!isFinishing() && metaLine!=null)metaLine.setText(previewEpisode!=null?EpisodePreview.meta(previewEpisode):lastInfo!=null?metaText(lastInfo):join(yearText(),Ratings.label(self)));};

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        id=getIntent().getStringExtra("id");kind=getIntent().getStringExtra("kind");title=getIntent().getStringExtra("title");
        extension=getIntent().getStringExtra("extension");categoryId=getIntent().getStringExtra("category");
        if(id==null||kind==null){finish();return;}
        if(title==null)title="";if(categoryId==null)categoryId="";
        movie="movie".equals(kind);
        // Subtitle list ahead of time: the player then attaches the files at once and switching is instant.
        if(movie&&!BuildConfig.DEMO)try{ExternalSubtitles.prefetch(Api.subtitles(this,"movie",id));}catch(Exception ignored){}
        Images.init(this);self=catalogItem();draw();details();cast();if(movie)loadSimilar();
        Ratings.init(this);Ratings.listen(ratingChanged);Ratings.want(self);
    }
    @Override protected void onDestroy(){
        cancelEpisodePreview();
        if(previewFocusListener!=null && content!=null && content.getViewTreeObserver().isAlive())
            content.getViewTreeObserver().removeOnGlobalFocusChangeListener(previewFocusListener);
        Ratings.unlisten(ratingChanged);super.onDestroy();
    }
    @Override public void onWindowFocusChanged(boolean focused){super.onWindowFocusChanged(focused);
        if(!focused)cancelEpisodePreview();
    }
    /** Stored on this detail intent so activity recreation can still recognize its trailer return. */
    String trailerReturnToken(){
        String token=getIntent().getStringExtra("trailer_return_token");
        if(token==null){token=java.util.UUID.randomUUID().toString();getIntent().putExtra("trailer_return_token",token);}
        return token;
    }
    private Catalog.Item catalogItem(){
        for(Catalog.Item i:movie?Catalog.Store.movies:Catalog.Store.series)if(i.id.equals(id))return i;
        JSONObject j=new JSONObject();
        try{j.put(movie?"stream_id":"series_id",id).put("name",title).put("category_id",categoryId).put("year",getIntent().getIntExtra("year",0));}catch(Exception ignored){}
        return new Catalog.Item(j,kind);
    }
    private static String join(String a,String b){return a.isEmpty()?b:b.isEmpty()?a:a+"   ·   "+b;}
    @Override protected void onResume(){super.onResume();Profiles.externalResumed(trailerReturnToken());ScreenAwake.on(this);if(seasonContent!=null)updateWatchedBadges(seasonContent);}
    @Override protected void onPause(){ScreenAwake.off(this);super.onPause();}
    @Override protected void onRestart(){super.onRestart();
        if(orderedEpisodes!=null)resolveFinished(orderedEpisodes);   // back from the player: move past a finished episode
        if(watch!=null)watch.setText(watchLabel());}
    private String resumeKey(){return kind+":"+id;}
    private String watchLabel(){
        if(!movie){if(Api.prefs(this).getString("resume_episode_"+resumeKey(),"").isEmpty())return "▶  Play";
            // "S2 · E4   Title" → "Resume S2:E4": the button says exactly where it will start.
            java.util.regex.Matcher m=java.util.regex.Pattern.compile("^S(\\d+) · E(\\d+)").matcher(Api.prefs(this).getString("resume_label_"+resumeKey(),""));
            return m.find()?"▶  Resume S"+m.group(1)+":E"+m.group(2):"▶  Continue";}
        return Api.prefs(this).getLong("resume_position_"+resumeKey(),0)>=15000?"▶  Resume":"▶  Play";
    }

    /* ---------------- Layout ---------------- */

    private void draw() {
        DisplayMetrics m=getResources().getDisplayMetrics();
        int safeY=Ui.safeY(this),screenH=m.heightPixels;
        FrameLayout shell=new FrameLayout(this);shell.setBackgroundColor(Ui.BG);setContentView(shell);
        backdrop=new ImageView(this);backdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
        shell.addView(backdrop,new FrameLayout.LayoutParams(-1,Math.round(screenH*.70f)));
        // The catalog's "backdrop" falls back to the poster; only real landscape art goes behind the title.
        String extra=getIntent().getStringExtra("backdrop"),poster=getIntent().getStringExtra("poster");
        seriesArt=extra!=null&&!extra.equals(poster)?extra:"";
        showSeriesArt(seriesArt);
        if(!movie){
            // A second image keeps the previous art visible until the next cached/decoded still is ready.
            episodeBackdrop=new ImageView(this);episodeBackdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
            episodeBackdrop.setVisibility(View.INVISIBLE);
            shell.addView(episodeBackdrop,new FrameLayout.LayoutParams(-1,Math.round(screenH*.70f)));
            nextEpisodeBackdrop=new ImageView(this);nextEpisodeBackdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
            nextEpisodeBackdrop.setVisibility(View.INVISIBLE);
            shell.addView(nextEpisodeBackdrop,new FrameLayout.LayoutParams(-1,Math.round(screenH*.70f)));
        }
        View scrim=new View(this);scrim.setBackgroundResource(R.drawable.details_scrim);
        shell.addView(scrim,new FrameLayout.LayoutParams(-1,Math.round(screenH*.72f)));

        content=Ui.column(this);content.setClipChildren(false);content.setClipToPadding(false);
        content.setPadding(Ui.dp(this,SIDE_DP),safeY,Ui.dp(this,48),safeY);
        if(movie){
            // Movies fit on one screen: no scrolling, every row visible at once.
            shell.addView(content,new FrameLayout.LayoutParams(-1,-1));
        }else{
            ScrollView page=new ScrollView(this);page.setVerticalScrollBarEnabled(false);page.setFillViewport(true);
            page.setSmoothScrollingEnabled(true);page.setClipChildren(false);page.setClipToPadding(false);
            shell.addView(page,new FrameLayout.LayoutParams(-1,-1));
            page.addView(content,new FrameLayout.LayoutParams(-1,-2));
        }

        TextView titleView=Ui.display(this,title,40);titleView.setMaxLines(1);titleView.setEllipsize(TextUtils.TruncateAt.END);
        titleView.setShadowLayer(12,0,2,0xAA000000);
        int titleHeight=Ui.dp(this,TITLE_DP);
        if(!movie){
            titleView.setMaxLines(2);
            int lines=titleView.getPaint().measureText(title)>Ui.dp(this,640)?2:1;
            titleHeight=Math.max(titleHeight,Math.round(titleView.getPaint().getFontSpacing()*lines)+titleView.getCompoundPaddingTop()+titleView.getCompoundPaddingBottom());
        }
        content.addView(titleView,new LinearLayout.LayoutParams(Ui.dp(this,640),titleHeight));
        if(!movie){
            episodePreviewTitle=Ui.heading(this,"Series overview",21);
            episodePreviewTitle.setSingleLine(true);episodePreviewTitle.setEllipsize(TextUtils.TruncateAt.END);
            content.addView(episodePreviewTitle,new LinearLayout.LayoutParams(-1,Math.max(Ui.dp(this,30),Math.round(episodePreviewTitle.getPaint().getFontSpacing())+episodePreviewTitle.getCompoundPaddingTop()+episodePreviewTitle.getCompoundPaddingBottom())));
        }
        metaLine=Ui.text(this,join(yearText(),Ratings.label(self)),16);metaLine.setTextColor(Ui.TEXT_2);metaLine.setSingleLine(true);metaLine.setEllipsize(TextUtils.TruncateAt.END);
        int metaHeight=movie?Ui.dp(this,META_DP):Math.max(Ui.dp(this,META_DP),Math.round(metaLine.getPaint().getFontSpacing())+metaLine.getCompoundPaddingTop()+metaLine.getCompoundPaddingBottom());
        LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(Ui.dp(this,640),metaHeight);mp.topMargin=Ui.dp(this,4);content.addView(metaLine,mp);
        summary=Ui.text(this,"Loading details…",15);summary.setTextColor(0xFFD9D4CF);summary.setMaxLines(3);summary.setEllipsize(TextUtils.TruncateAt.END);
        summary.setLineSpacing(0,1.12f);
        int summaryHeight=movie?Ui.dp(this,SUMMARY_DP):Math.max(Ui.dp(this,SUMMARY_DP),
            Math.round(summary.getPaint().getFontSpacing()*1.12f*3)+summary.getCompoundPaddingTop()+summary.getCompoundPaddingBottom());
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(Ui.dp(this,580),summaryHeight);sp.topMargin=Ui.dp(this,8);content.addView(summary,sp);

        LinearLayout actions=Ui.row(this);actions.setGravity(Gravity.CENTER_VERTICAL);actions.setClipChildren(false);actions.setClipToPadding(false);
        LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(-2,-2);ap.topMargin=Ui.dp(this,12);ap.leftMargin=-Ui.dp(this,Ui.HALO);content.addView(actions,ap);
        watch=Ui.primaryButton(this,watchLabel());actions.addView(watch,actionParams(false));
        watch.setOnClickListener(v->{
            if(movie)play(id,extension);
            else if(!Api.prefs(this).getString("resume_episode_series:"+id,"").isEmpty()) resumeSeries();
            else focusFirstEpisode();
        });
        watch.setOnLongClickListener(v->{if(movie){showWatchedMenu(null);return true;}return false;});
        if(movie)watch.setContentDescription("Watch. Hold OK for watched status");
        trailerButton=Ui.button(this,"Trailer");actions.addView(trailerButton,actionParams(true));
        trailerButton.setEnabled(false);trailerButton.setAlpha(.4f);
        trailerButton.setOnClickListener(v->{String url=trailerButton.getTag() instanceof String?(String)trailerButton.getTag():"";
            if(url.startsWith("http") && !url.contains("youtube.com/") && !url.contains("youtu.be/"))playUrl(url,false);
            else if(!url.isEmpty()){
                String token=trailerReturnToken();Profiles.externalLaunched(token);
                try{startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(url.startsWith("http")?url:"https://www.youtube.com/watch?v="+url)));}
                catch(android.content.ActivityNotFoundException e){Profiles.externalResumed(token);android.widget.Toast.makeText(this,"No app is available to open this trailer.",android.widget.Toast.LENGTH_SHORT).show();}
            }
        });
        favorite=Ui.button(this,favoriteLabel());actions.addView(favorite,actionParams(true));
        favorite.setOnClickListener(v->{toggleFavorite();favorite.setText(favoriteLabel());});

        if(!movie){
            episodeMoreInfo=Ui.button(this,"More info");episodeMoreInfo.setId(View.generateViewId());actions.addView(episodeMoreInfo,actionParams(true));
            episodeMoreInfo.setOnClickListener(v->{
                JSONObject ep=previewEpisode;
                Ui.dialog(this,ep==null?title:EpisodePreview.title(ep),ep==null?seriesPlot:EpisodePreview.description(ep),
                    new String[]{"Close"},0,i->{},null);
            });
            // Global focus observation does not replace Ui's existing button focus/glow listeners.
            previewFocusListener=(oldFocus,newFocus)->{
                if(newFocus==null)return;
                // Keep episode context along the explicit card -> season -> More info D-pad route.
                if(newFocus==episodeMoreInfo || seasonChips.contains(newFocus))return;
                if(isEpisodeCard(newFocus))return;
                restoreSeriesPreview();
            };
            content.getViewTreeObserver().addOnGlobalFocusChangeListener(previewFocusListener);
        }
        if(movie){
            castSection=Ui.column(this);castSection.setVisibility(View.INVISIBLE);castSection.setClipChildren(false);
            LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,Ui.dp(this,CAST_ROW_DP));cp.topMargin=Ui.dp(this,CAST_GAP_DP);
            content.addView(castSection,cp);
            castRow=castGrid();castSection.addView(castRow,new LinearLayout.LayoutParams(-1,-1));

            moreSection=Ui.column(this);moreSection.setVisibility(View.GONE);moreSection.setClipChildren(false);
            content.addView(moreSection,new LinearLayout.LayoutParams(-1,-2));
            TextView label=Ui.heading(this,"More Like This",19);label.setGravity(Gravity.BOTTOM);
            label.setPadding(0,0,0,Ui.dp(this,2));
            moreSection.addView(label,new LinearLayout.LayoutParams(-1,Ui.dp(this,SECTION_LABEL_DP)));
            moreRow=new HorizontalGridView(this);configureRow(moreRow,-PosterAdapter.GLOW_DP);
            // Whatever is left of the screen below the fixed blocks (the cast row is always reserved).
            int fixed=Ui.dp(this,TITLE_DP+META_DP+SUMMARY_DP+ACTIONS_DP+INFO_GAPS_DP+CAST_GAP_DP+CAST_ROW_DP+SECTION_LABEL_DP);
            int listHeight=Math.max(Ui.dp(this,120),screenH-2*safeY-fixed);
            moreArtHeight=listHeight-2*Ui.dp(this,PosterAdapter.GLOW_DP)-Ui.dp(this,6);moreArtWidth=moreArtHeight*2/3;
            moreSection.addView(moreRow,new LinearLayout.LayoutParams(-1,listHeight));
        }else{
            // "Episodes" reads as the page's active tab: bold label over a short red underline.
            TextView heading=Ui.heading(this,"Episodes",22);LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-2,-2);hp.topMargin=Ui.dp(this,22);content.addView(heading,hp);
            View underline=new View(this);underline.setBackground(Ui.rounded(Ui.GLOW,2,this));
            LinearLayout.LayoutParams up=new LinearLayout.LayoutParams(Ui.dp(this,34),Ui.dp(this,3));up.topMargin=Ui.dp(this,6);up.bottomMargin=Ui.dp(this,10);content.addView(underline,up);
            episodeArea=Ui.column(this);episodeArea.setClipChildren(false);episodeArea.setClipToPadding(false);
            content.addView(episodeArea);
            TextView loading=Ui.text(this,"Loading episodes…",15);loading.setTextColor(Ui.TEXT_3);episodeArea.addView(loading);
            castSection=Ui.column(this);castSection.setVisibility(View.GONE);castSection.setClipChildren(false);
            TextView castLabel=Ui.heading(this,"Cast",19);castLabel.setPadding(0,Ui.dp(this,16),0,Ui.dp(this,4));castSection.addView(castLabel);
            castRow=castGrid();castSection.addView(castRow,new LinearLayout.LayoutParams(-1,Ui.dp(this,CAST_ROW_DP)));
            content.addView(castSection,new LinearLayout.LayoutParams(-1,-2));
        }
        watch.requestFocus();
    }
    private LinearLayout.LayoutParams actionParams(boolean gap){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,Ui.dp(this,50));
        if(gap)p.leftMargin=Ui.dp(this,8);return p;}
    private String favoriteLabel(){return isFavorite()?"✓  My List":"+  My List";}
    private String yearText(){int year=getIntent().getIntExtra("year",0);return year>1900?String.valueOf(year):"";}
    /** Rows keep the selected item at the left edge, lined up with the text above. */
    private void configureRow(HorizontalGridView row,int edgeOffsetDp){
        row.setClipChildren(false);row.setClipToPadding(false);row.setItemAnimator(null);row.setHorizontalSpacing(0);
        row.setPadding(0,0,Ui.dp(this,8),0);
        // Poster cards carry a glow margin; shift the row left so the artwork lines up with the title.
        if(edgeOffsetDp<0)row.setTranslationX(Ui.dp(this,edgeOffsetDp));
        row.setWindowAlignment(BaseGridView.WINDOW_ALIGN_BOTH_EDGE);
        row.setWindowAlignmentOffsetPercent(BaseGridView.WINDOW_ALIGN_OFFSET_PERCENT_DISABLED);
        row.setWindowAlignmentOffset(row.getPaddingLeft());
        row.setItemAlignmentOffsetPercent(0f);row.setItemAlignmentOffset(0);
    }
    private HorizontalGridView castGrid(){HorizontalGridView g=new HorizontalGridView(this);configureRow(g,0);g.setHorizontalSpacing(Ui.dp(this,6));return g;}

    /* ---------------- Details ---------------- */

    private void details() {
        Api.IO.execute(()->{
            try {
                JSONObject data=Api.get(Api.xtream(this,movie?"get_vod_info":"get_series_info","&"+(movie?"vod_id=":"series_id=")+Api.enc(id)));
                runOnUiThread(()->{if(!isFinishing())renderDetails(data);});
            } catch(Exception e){runOnUiThread(()->{
                if(isFinishing() || isDestroyed())return;
                seriesPlot="Details are unavailable right now. You can still play this title.";
                if(previewEpisode==null)summary.setText(seriesPlot);
            });}
        });
    }
    private void renderDetails(JSONObject data) {
        JSONObject info=data.optJSONObject("info");
        if(info==null)info=new JSONObject();
        lastInfo=info;
        String trailer=info.optString("youtube_trailer","");
        if(!trailer.isEmpty())enableTrailer(trailer);
        String plot=info.optString("plot",info.optString("description","")).trim();
        seriesPlot=plot;
        if(previewEpisode==null){summary.setText(plot);metaLine.setText(metaText(info));}
        String art=firstBackdrop(info);
        if(art!=null){seriesArt=art;showSeriesArt(art);}
        if(!enrichedCast && castPeople.isEmpty()){
            String actorNames=info.optString("cast",info.optString("actors",""));
            if(!actorNames.isEmpty()){
                JSONArray fallback=new JSONArray();
                for(String actorName:actorNames.split(","))if(!actorName.trim().isEmpty()){
                    JSONObject actor=new JSONObject();try{actor.put("name",actorName.trim());}catch(Exception ignored){}fallback.put(actor);
                }
                JSONObject payload=new JSONObject();try{payload.put("cast",fallback);}catch(Exception ignored){}showCast(payload);
            }
        }
        if(movie) {
            JSONObject movieData=data.optJSONObject("movie_data");
            if(movieData!=null)extension=movieData.optString("container_extension",extension);
        } else renderEpisodes(data.optJSONObject("episodes"));
    }
    /** Year · runtime · genre · ★ rating, from whatever the server provides. */
    private String metaText(JSONObject info){
        List<String> parts=new ArrayList<>();
        String date=info.optString("releasedate",info.optString("releaseDate",""));
        String year=date.length()>=4 && date.substring(0,4).matches("\\d{4}")?date.substring(0,4):yearText();
        if(!year.isEmpty())parts.add(year);
        int seconds=info.optInt("duration_secs",0);
        if(seconds<=0){String d=info.optString("duration","");String[] hms=d.split(":");
            try{if(hms.length==3)seconds=Integer.parseInt(hms[0])*3600+Integer.parseInt(hms[1])*60+Integer.parseInt(hms[2]);}catch(Exception ignored){}}
        if(seconds>=60)parts.add(seconds>=3600?(seconds/3600)+"h "+((seconds/60)%60)+"m":(seconds/60)+"m");
        String genre=info.optString("genre","").trim();
        if(!genre.isEmpty()){String[] g=genre.split("[,/]");StringBuilder out=new StringBuilder();
            for(int i=0;i<Math.min(2,g.length);i++){if(out.length()>0)out.append(", ");out.append(g[i].trim());}parts.add(out.toString());}
        // TMDB's rating for this exact title (Ratings), never the provider's own "rating" field.
        String rating=Ratings.label(self);if(!rating.isEmpty())parts.add(rating);
        return TextUtils.join("   ·   ",parts);
    }
    /**
     * Series / movie backdrop. Art that is not real landscape artwork (a poster, a small thumbnail, or the
     * panel's logo placeholder when a title has no artwork) is not shown: the page keeps its plain dark background.
     */
    private void showSeriesArt(String url){
        if(url==null||url.isEmpty()||placeholder(url)){backdrop.setImageDrawable(null);return;}
        int screen=Math.min(1280,getResources().getDisplayMetrics().widthPixels);
        Images.load(backdrop,url,1280,()->{
            android.graphics.drawable.Drawable d=backdrop.getDrawable();
            if(d==null||!FocusArt.suitable(d.getIntrinsicWidth(),d.getIntrinsicHeight(),screen))backdrop.setImageDrawable(null);
        });
    }
    /** The panel's own logo / default images stand in for missing artwork; they are never a title's backdrop. */
    static boolean placeholder(String url){
        String u=url.toLowerCase(Locale.ROOT);int q=u.indexOf('?');if(q>=0)u=u.substring(0,q);
        String file=u.substring(u.lastIndexOf('/')+1);
        if(Catalog.Store.placeholder(url))return true;
        return file.contains("logo")||file.contains("placeholder")||file.startsWith("default")||file.startsWith("no_image")||file.startsWith("noimage")||file.startsWith("no-image");
    }
    private static String firstBackdrop(JSONObject info){
        JSONArray list=info.optJSONArray("backdrop_path");
        String url=list!=null&&list.length()>0?list.optString(0,""):info.optString("backdrop_path","");
        return url.startsWith("http")?url:null;
    }

    /* ---------------- More Like This ---------------- */

    private void loadSimilar(){Api.IO.execute(()->{
        List<Catalog.Item> pool=Catalog.Store.loaded()?Catalog.Store.movies:Catalog.parse(Api.cached(this,"movies"),"movie");
        Catalog.Item self=null;for(Catalog.Item item:pool)if(item.id.equals(id)){self=item;break;}
        if(self==null){JSONObject j=new JSONObject();try{j.put("stream_id",id).put("name",title).put("category_id",categoryId);}catch(Exception ignored){}
            self=new Catalog.Item(j,"movie");}
        List<Catalog.Item> similar=Catalog.similar(self,pool,20);
        runOnUiThread(()->{if(isFinishing()||similar.isEmpty())return;
            moreSection.setVisibility(View.VISIBLE);
            moreRow.setAdapter(new PosterAdapter(this,similar,moreArtWidth,moreArtHeight,false,null));
        });
    });}

    /* ---------------- Episodes (TV shows) ---------------- */

    private void renderEpisodes(JSONObject episodes){
        if(episodes==null){episodeArea.removeAllViews();TextView none=Ui.text(this,"No episodes available yet",15);none.setTextColor(Ui.TEXT_3);episodeArea.addView(none);return;}
        List<String> seasons=new ArrayList<>();
        for(java.util.Iterator<String> keys=episodes.keys();keys.hasNext();) {
            String value=keys.next();if(!"0".equals(value))seasons.add(value);
        }
        seasons.sort((a,b)->Integer.compare(parseSeason(a),parseSeason(b)));
        List<JSONObject> ordered=new ArrayList<>();
        List<String> seasonOf=new ArrayList<>();
        for(String season:seasons){JSONArray list=episodes.optJSONArray(season);if(list!=null)for(int i=0;i<list.length();i++){
            JSONObject episode=list.optJSONObject(i);if(episode==null)continue;
            // Some servers leave "season" out of the episode itself; the list it is in says which season it is.
            if(episode.optInt("season",0)<=0 && parseSeason(season)!=Integer.MAX_VALUE)try{episode.put("season",parseSeason(season));}catch(Exception ignored){}
            ordered.add(episode);seasonOf.add(season);
        }}
        orderedEpisodes=ordered;
        resolveFinished(ordered);
        episodeArea.removeAllViews();
        seasonContent=Ui.column(this);seasonContent.setClipChildren(false);episodeArea.addView(seasonContent);
        if(seasons.isEmpty()){TextView none=Ui.text(this,"No episodes available yet",15);none.setTextColor(Ui.TEXT_3);episodeArea.addView(none,0);return;}
        // Open on the season that holds the episode the viewer is watching (see SeriesResume).
        android.content.SharedPreferences prefs=Api.prefs(this);
        String saved=prefs.getString("resume_episode_"+resumeKey(),"");seasonIndex=0;
        List<String> labels=new ArrayList<>();labels.add(prefs.getString("resume_label_"+resumeKey(),""));labels.addAll(otherListingLabels());
        int open=SeriesResume.pick(ordered,saved,labels,ep->!ep.isEmpty()&&prefs.getBoolean(ViewerOptions.watchedKey("series",id,ep),false));
        openEpisodeId=open<0?"":ordered.get(open).optString("id");openEpisodeCard=null;
        if(open>=0){int at=seasons.indexOf(seasonOf.get(open));if(at>=0)seasonIndex=at;}
        String[] names=new String[seasons.size()];for(int i=0;i<seasons.size();i++)names[i]="Season "+seasons.get(i);
        // One "Season N ▾" button; OK opens a dropdown of seasons under it (SeasonDropdown), with progress per season.
        LinearLayout seasonBar=Ui.row(this);seasonBar.setGravity(Gravity.CENTER_VERTICAL);seasonBar.setClipChildren(false);seasonBar.setClipToPadding(false);
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,Ui.dp(this,50));sp.bottomMargin=Ui.dp(this,4);sp.leftMargin=-Ui.dp(this,Ui.HALO);
        episodeArea.addView(seasonBar,0,sp);
        seasonChips.clear();
        Button pick=Ui.button(this,"");pick.setTextSize(17);pick.setId(View.generateViewId());pick.setPadding(Ui.dp(this,24),0,Ui.dp(this,22),0);
        pick.setNextFocusUpId(episodeMoreInfo.getId());pick.setNextFocusLeftId(pick.getId());pick.setNextFocusRightId(pick.getId());
        seasonBar.addView(pick,new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,-1));
        TextView count=Ui.text(this,"",16);count.setTextColor(Ui.TEXT_3);
        LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-2,-2);cp.leftMargin=Ui.dp(this,10);seasonBar.addView(count,cp);
        seasonSelector=pick;seasonChips.add(pick);
        Runnable label=()->{JSONArray list=episodes.optJSONArray(seasons.get(seasonIndex));int n=list==null?0:list.length();
            pick.setText(names[seasonIndex]+(names.length>1?"   ▾":""));count.setText(n+(n==1?" episode":" episodes"));};
        label.run();
        pick.setOnClickListener(v->{
            if(names.length<2){focusFirstEpisode();return;}
            int[] counts=new int[names.length],watched=new int[names.length];
            for(int i=0;i<names.length;i++){JSONArray list=episodes.optJSONArray(seasons.get(i));if(list==null)continue;counts[i]=list.length();
                for(int e=0;e<list.length();e++){JSONObject ep=list.optJSONObject(e);
                    if(ep!=null&&prefs.getBoolean(ViewerOptions.watchedKey("series",id,ep.optString("id")),false))watched[i]++;}}
            SeasonDropdown.show(this,pick,names,counts,watched,seasonIndex,index->{
                if(index==seasonIndex){pick.requestFocus();return;}
                seasonIndex=index;label.run();showSeason(episodes,seasons.get(index),ordered);pick.requestFocus();
            });
        });
        episodeMoreInfo.setNextFocusDownId(seasonSelector.getId());
        showSeason(episodes,seasons.get(seasonIndex),ordered);
        playOnOpen();
    }
    private void focusFirstEpisode(){
        // "Watch Now" with no saved episode: go to the episode the page suggests (see SeriesResume), else the first.
        if(openEpisodeCard!=null && openEpisodeCard.isAttachedToWindow()){openEpisodeCard.requestFocus();return;}
        if(seasonContent!=null && seasonContent.getChildCount()>0 && seasonContent.getChildAt(0) instanceof HorizontalScrollView){
            View row=((HorizontalScrollView)seasonContent.getChildAt(0)).getChildAt(0);
            if(row instanceof LinearLayout && ((LinearLayout)row).getChildCount()>0)((LinearLayout)row).getChildAt(0).requestFocus();
        }
    }
    private void showWatchedMenu(String episode){
        String key=ViewerOptions.watchedKey(kind,id,episode);boolean watched=Api.prefs(this).getBoolean(key,false);
        Ui.dialog(this,movie?title:"Episode status",watched?"Watched":"Not watched",new String[]{watched?"Mark as unwatched":"Mark as watched","Cancel"},0,i->{
            if(i!=0)return;Api.prefs(this).edit().putBoolean(key,!watched).remove("watched_coverage_"+key).apply();
            android.widget.Toast.makeText(this,watched?"Marked as unwatched":"Marked as watched",android.widget.Toast.LENGTH_SHORT).show();
            // Refresh visible badges in place without rebuilding the row or moving focus.
            if(seasonContent!=null)updateWatchedBadges(seasonContent);
        },null);
    }
    private void updateWatchedBadges(View view){
        if(view instanceof FrameLayout && view.getTag() instanceof JSONObject){
            JSONObject ep=(JSONObject)view.getTag();
            View badge=view.findViewWithTag("episode-watched-badge");
            if(badge!=null)badge.setVisibility(Api.prefs(this).getBoolean(ViewerOptions.watchedKey("series",id,ep.optString("id")),false)?View.VISIBLE:View.GONE);
        }
        if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++)updateWatchedBadges(((ViewGroup)view).getChildAt(i));
    }
    /**
     * Saved labels ("S4 · E5   Title") of other listings of this same show: a catalog can list one show in several
     * categories, each with its own ID, and progress is saved under the listing that was played. Newest first.
     */
    private List<String> otherListingLabels(){
        List<String> out=new ArrayList<>();String me=TitleMatch.normalize(title);if(me.isEmpty())return out;
        java.util.Set<String> same=new java.util.HashSet<>();
        for(Catalog.Item item:Catalog.Store.series)if(!id.equals(item.id)&&me.equals(TitleMatch.normalize(item.title)))same.add("series:"+item.id);
        if(same.isEmpty())return out;
        android.content.SharedPreferences prefs=Api.prefs(this);
        for(String key:prefs.getString("continue_ids","").split(","))
            if(same.contains(key)){String label=prefs.getString("resume_label_"+key,"");if(!label.isEmpty())out.add(label);}
        return out;
    }
    private static int parseSeason(String value){try{return Integer.parseInt(value);}catch(Exception e){return Integer.MAX_VALUE;}}
    private void showSeason(JSONObject seasons,String season,List<JSONObject> ordered){
        restoreSeriesPreview();
        JSONArray list=seasons.optJSONArray(season);seasonContent.removeAllViews();if(list==null)return;
        HorizontalScrollView scroller=new HorizontalScrollView(this);scroller.setHorizontalScrollBarEnabled(false);
        scroller.setClipChildren(false);scroller.setClipToPadding(false);scroller.setPadding(0,Ui.dp(this,8),Ui.dp(this,10),Ui.dp(this,9));
        seasonContent.addView(scroller,new LinearLayout.LayoutParams(-1,Ui.dp(this,162)));
        LinearLayout row=Ui.row(this);row.setClipChildren(false);row.setClipToPadding(false);scroller.addView(row);
        String saved=openEpisodeId;View resume=null;
        for(int i=0;i<list.length();i++){
            JSONObject ep=list.optJSONObject(i);if(ep==null)continue;
            String episodeId=ep.optString("id");String ext=extensionOf(ep,"mp4");
            int index=ordered.indexOf(ep);JSONObject next=index>=0&&index+1<ordered.size()?ordered.get(index+1):null;
            String nextId=next==null?"":next.optString("id");String nextExt=next==null?"mp4":extensionOf(next,"mp4");
            FrameLayout card=episodeCard(ep,ep.optInt("episode_num",i+1),episodeId.equals(saved));
            LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(Ui.dp(this,240),Ui.dp(this,135));bp.setMargins(i==0?0:Ui.dp(this,8),0,Ui.dp(this,12),0);row.addView(card,bp);
            String label=episodeLabel(ep),nextLabel=next==null?"":episodeLabel(next);
            card.setNextFocusUpId(seasonSelector.getId());
            card.setOnLongClickListener(v->{showWatchedMenu(episodeId);return true;});
            card.setOnClickListener(v->{rememberArt(ep);playEpisode(episodeId,ext,nextId,nextExt,label,nextLabel);});
            if(episodeId.equals(saved))resume=card;
        }
        openEpisodeCard=resume;
        // Bring the episode being watched into view (without taking focus away from Watch).
        if(resume!=null){View target=resume;scroller.post(()->scroller.scrollTo(Math.max(0,target.getLeft()-Ui.dp(this,8)),0));}
    }
    /* Preview reads the already-loaded episode payload; focus never causes an API request. */
    private boolean isEpisodeCard(View v){
        return v.getTag() instanceof JSONObject && seasonContent!=null && isInside(v,seasonContent);
    }
    private static boolean isInside(View v,View parent){
        for(android.view.ViewParent p=v.getParent();p!=null;p=p.getParent())if(p==parent)return true;
        return v==parent;
    }
    private void cancelEpisodePreview(){
        if(pendingPreview!=null){previewHandler.removeCallbacks(pendingPreview);pendingPreview=null;}
    }
    private void scheduleEpisodePreview(JSONObject ep,View card){
        cancelEpisodePreview();
        pendingPreview=()->{
            pendingPreview=null;
            if(isFinishing() || isDestroyed() || !card.hasFocus())return;
            previewEpisode=ep;
            episodePreviewTitle.setText(EpisodePreview.title(ep));
            metaLine.setText(EpisodePreview.meta(ep));
            summary.setText(EpisodePreview.description(ep));
            showEpisodeArtwork(ep);
        };
        previewHandler.postDelayed(pendingPreview,250);
    }
    private void showEpisodeArtwork(JSONObject ep){
        final long generation=++previewArtGeneration;
        String art=EpisodePreview.art(ep);
        if(art.isEmpty()){clearEpisodeArtwork();return;}
        if(episodeBackdrop.getVisibility()==View.VISIBLE && art.equals(episodeBackdrop.getTag()))return;
        // Decode into the hidden buffer. The previous still stays visible only while this one loads;
        // if it cannot be loaded, the series backdrop shows instead of another episode's still.
        ImageView target=nextEpisodeBackdrop;
        target.setVisibility(View.INVISIBLE);
        Images.load(target,art,960,()->{
            if(generation!=previewArtGeneration || previewEpisode!=ep || isFinishing() || isDestroyed())return;
            ImageView previous=episodeBackdrop;
            target.setVisibility(View.VISIBLE);previous.setVisibility(View.INVISIBLE);
            episodeBackdrop=target;nextEpisodeBackdrop=previous;
        },()->{
            if(generation!=previewArtGeneration || previewEpisode!=ep || isFinishing() || isDestroyed())return;
            clearEpisodeArtwork();
        });
    }
    private void clearEpisodeArtwork(){
        ++previewArtGeneration;
        if(episodeBackdrop==null)return;
        Images.load(episodeBackdrop,null,960);Images.load(nextEpisodeBackdrop,null,960);
        episodeBackdrop.setVisibility(View.INVISIBLE);nextEpisodeBackdrop.setVisibility(View.INVISIBLE);
    }
    private void restoreSeriesPreview(){
        cancelEpisodePreview();
        if(movie || episodePreviewTitle==null)return;
        previewEpisode=null;
        episodePreviewTitle.setText("Series overview");
        summary.setText(seriesPlot);
        metaLine.setText(lastInfo==null?join(yearText(),Ratings.label(self)):metaText(lastInfo));
        clearEpisodeArtwork();
    }
    private void enableTrailer(String url){trailerButton.setTag(url);trailerButton.setEnabled(true);trailerButton.setAlpha(1f);}
    /** Plays the episode saved for this show, using the loaded episode list to find the next one when possible. */
    private void resumeSeries(){
        if(orderedEpisodes!=null)resolveFinished(orderedEpisodes);
        String key=resumeKey();
        String episode=Api.prefs(this).getString("resume_episode_"+key,"");
        String ext=Api.prefs(this).getString("resume_extension_"+key,"mp4");
        String nextId=Api.prefs(this).getString("resume_next_"+key,""),nextExt=Api.prefs(this).getString("resume_next_ext_"+key,"mp4");
        String label="",nextLabel="";
        if(orderedEpisodes!=null)for(int i=0;i<orderedEpisodes.size();i++){JSONObject ep=orderedEpisodes.get(i);
            if(!episode.equals(ep.optString("id")))continue;
            ext=extensionOf(ep,ext);label=episodeLabel(ep);rememberArt(ep);
            JSONObject next=i+1<orderedEpisodes.size()?orderedEpisodes.get(i+1):null;
            nextId=next==null?"":next.optString("id");nextExt=next==null?"mp4":extensionOf(next,"mp4");
            nextLabel=next==null?"":episodeLabel(next);break;}
        playEpisode(episode,ext,nextId,nextExt,label,nextLabel);
    }
    private static String extensionOf(JSONObject ep,String fallback){JSONObject info=ep.optJSONObject("info");
        String ext=ep.optString("container_extension","");if(ext.isEmpty() && info!=null)ext=info.optString("container_extension","");
        return ext.isEmpty()?fallback:ext;}
    private FrameLayout episodeCard(JSONObject ep,int number,boolean current){
        FrameLayout frame=new FrameLayout(this);frame.setFocusable(true);frame.setFocusableInTouchMode(true);frame.setClickable(true);
        int radius=Ui.dp(this,10);
        frame.setOutlineProvider(new ViewOutlineProvider(){@Override public void getOutline(View v,Outline o){o.setRoundRect(0,0,v.getWidth(),v.getHeight(),radius);}});
        frame.setClipToOutline(true);frame.setBackgroundColor(0xFF17171C);
        ImageView image=new ImageView(this);image.setScaleType(ImageView.ScaleType.CENTER_CROP);image.setAlpha(.75f);
        frame.addView(image,new FrameLayout.LayoutParams(-1,-1));
        JSONObject info=ep.optJSONObject("info");String art=info==null?"":info.optString("movie_image","");
        Images.load(image,art,420);
        View shade=new View(this);shade.setBackgroundResource(R.drawable.card_shade);frame.addView(shade,new FrameLayout.LayoutParams(-1,-1));
        TextView index=Ui.heading(this,String.format(Locale.US,"%02d",number),30);
        Ui.pad(index,this,12,6,0,0);frame.addView(index);
        if(current){TextView badge=Ui.text(this,"Continue",12);badge.setBackground(Ui.rounded(Ui.ACCENT,4,this));Ui.pad(badge,this,8,2,8,2);
            FrameLayout.LayoutParams bp=new FrameLayout.LayoutParams(-2,-2,Gravity.END|Gravity.TOP);bp.setMargins(0,Ui.dp(this,10),Ui.dp(this,10),0);frame.addView(badge,bp);}
        TextView watched=Ui.text(this,"✓ Watched",12);watched.setTag("episode-watched-badge");
        watched.setTextColor(0xFF83E5A7);watched.setBackground(Ui.rounded(0xEE123B27,4,this));Ui.pad(watched,this,7,2,7,2);
        watched.setVisibility(Api.prefs(this).getBoolean(ViewerOptions.watchedKey("series",id,ep.optString("id")),false)?View.VISIBLE:View.GONE);
        FrameLayout.LayoutParams wp=new FrameLayout.LayoutParams(-2,-2,Gravity.END|Gravity.TOP);
        wp.setMargins(0,Ui.dp(this,current?34:10),Ui.dp(this,10),0);frame.addView(watched,wp);
        TextView label=Ui.text(this,ep.optString("title","Episode "+number),15);label.setMaxLines(2);label.setEllipsize(TextUtils.TruncateAt.END);
        Ui.pad(label,this,12,0,12,8);
        frame.addView(label,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));
        // Episodes highlight in the app's red (posters elsewhere keep the white ring).
        GradientDrawable ring=new GradientDrawable();ring.setCornerRadius(radius);ring.setStroke(Ui.dp(this,3),Ui.GLOW);ring.setColor(0);
        frame.setTag(ep);
        frame.setOnFocusChangeListener((v,focused)->{
            if(focused)scheduleEpisodePreview(ep,frame);else cancelEpisodePreview();
            frame.setForeground(focused?ring:null);image.setAlpha(focused?1f:.75f);
            v.animate().scaleX(focused?1.05f:1f).scaleY(focused?1.05f:1f).setDuration(120).start();
        });
        return frame;
    }

    /* ---------------- Cast ---------------- */

    private void cast(){Api.IO.execute(()->{try{
        int year=getIntent().getIntExtra("year",0);
        String endpoint=BuildConfig.PANEL_URL+"tmdb.php?kind="+Api.enc(kind)+"&title="+Api.enc(title)
            +(year>1900?"&year="+year:"");
        JSONObject tmdb=Api.get(endpoint);
        runOnUiThread(()->{if(!isFinishing())showCast(tmdb);});
    }catch(Exception e){android.util.Log.w("FlixTownCast","Cast lookup failed: "+Logs.safe(e));}});}
    private void showCast(JSONObject data){
        String trailer=data.optString("trailer","");if(!trailer.isEmpty() && (trailerButton.getTag()==null || "".equals(trailerButton.getTag())))enableTrailer(trailer);
        JSONArray cast=data.optJSONArray("cast");if(cast==null||cast.length()==0)return;
        boolean hasPortrait=false;
        for(int j=0;j<cast.length();j++){JSONObject person=cast.optJSONObject(j);if(person!=null && person.optString("image","").startsWith("https://")){hasPortrait=true;break;}}
        if(hasPortrait)enrichedCast=true;
        else if(enrichedCast)return;
        castPeople.clear();
        for(int i=0;i<Math.min(15,cast.length());i++){JSONObject actor=cast.optJSONObject(i);if(actor!=null && !actor.optString("name").isEmpty())castPeople.add(actor);}
        if(castPeople.isEmpty())return;
        boolean hadFocus=castRow.hasFocus();
        castRow.setAdapter(new CastAdapter(new ArrayList<>(castPeople)));
        castSection.setVisibility(View.VISIBLE);
        if(hadFocus)castRow.requestFocus();
    }
    private final class CastAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder>{
        private final List<JSONObject> people;
        CastAdapter(List<JSONObject> people){this.people=people;}
        @Override public int getItemCount(){return people.size();}
        @Override public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent,int type){
            LinearLayout card=Ui.column(DetailsActivity.this);card.setFocusable(true);card.setFocusableInTouchMode(true);card.setClickable(true);
            card.setGravity(Gravity.CENTER_HORIZONTAL);card.setClipChildren(false);
            card.setLayoutParams(new RecyclerView.LayoutParams(Ui.dp(DetailsActivity.this,84),ViewGroup.LayoutParams.MATCH_PARENT));
            FrameLayout ring=new FrameLayout(DetailsActivity.this);int pad=Ui.dp(DetailsActivity.this,3);ring.setPadding(pad,pad,pad,pad);
            ring.setBackground(castRing(false));
            LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(Ui.dp(DetailsActivity.this,62),Ui.dp(DetailsActivity.this,62));rp.topMargin=Ui.dp(DetailsActivity.this,4);
            card.addView(ring,rp);
            FrameLayout portrait=new FrameLayout(DetailsActivity.this);portrait.setBackgroundColor(0xFF25212A);
            portrait.setOutlineProvider(new ViewOutlineProvider(){@Override public void getOutline(View v,Outline o){o.setOval(0,0,v.getWidth(),v.getHeight());}});
            portrait.setClipToOutline(true);ring.addView(portrait,new FrameLayout.LayoutParams(-1,-1));
            TextView letter=Ui.heading(DetailsActivity.this,"",24);letter.setTextColor(Ui.TEXT_2);letter.setGravity(Gravity.CENTER);
            portrait.addView(letter,new FrameLayout.LayoutParams(-1,-1));
            ImageView image=new ImageView(DetailsActivity.this);image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            portrait.addView(image,new FrameLayout.LayoutParams(-1,-1));
            TextView name=Ui.text(DetailsActivity.this,"",13);name.setTextColor(Ui.TEXT_2);name.setGravity(Gravity.CENTER);
            name.setSingleLine(true);name.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams np=new LinearLayout.LayoutParams(-1,-2);np.topMargin=Ui.dp(DetailsActivity.this,6);card.addView(name,np);
            card.setOnFocusChangeListener((v,f)->{ring.setBackground(castRing(f));name.setTextColor(f?Ui.TEXT:Ui.TEXT_2);
                ring.animate().scaleX(f?1.08f:1f).scaleY(f?1.08f:1f).setDuration(120).start();});
            card.setTag(new Object[]{letter,image,name});
            return new RecyclerView.ViewHolder(card){};
        }
        @Override public void onBindViewHolder(RecyclerView.ViewHolder holder,int position){
            JSONObject actor=people.get(position);Object[] parts=(Object[])holder.itemView.getTag();
            String actorName=actor.optString("name");int actorId=actor.optInt("id",0);
            ((TextView)parts[0]).setText(actorName.isEmpty()?"?":actorName.substring(0,1).toUpperCase(Locale.ROOT));
            String imageUrl=actor.optString("image","");
            Images.load((ImageView)parts[1],imageUrl.startsWith("http")?imageUrl:null,200);
            ((TextView)parts[2]).setText(actorName);
            holder.itemView.setContentDescription(actorName);
            holder.itemView.setOnClickListener(v->{Intent intent=new Intent(DetailsActivity.this,ActorActivity.class);
                intent.putExtra("actor_id",actorId);intent.putExtra("actor_name",actorName);startActivity(intent);});
        }
    }
    private GradientDrawable castRing(boolean focused){
        GradientDrawable ring=new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);ring.setColor(focused?0x33CE4B4A:0x00000000);
        ring.setStroke(Ui.dp(this,focused?3:1),focused?Ui.CARD_RING:0x40FFFFFF);
        return ring;
    }

    /* ---------------- Playback ---------------- */

    // Continue / Start over is asked by the player itself, so every entry point behaves the same.
    private void play(String streamId,String ext){
        String url=Api.stream(this,"movie",streamId,ext==null||ext.isEmpty()?"mp4":ext);
        playUrl(url,true);
    }
    /** Keeps the episode still for the Continue Watching card on Home. */
    private void rememberArt(JSONObject ep){JSONObject info=ep.optJSONObject("info");String art=info==null?"":info.optString("movie_image","");
        if(art.startsWith("http")||art.startsWith("demo:"))Api.prefs(this).edit().putString("resume_art_"+resumeKey(),art).apply();}
    /** Home's "Watch Now" on a TV show: resume the saved episode, otherwise start the first one. */
    private void playOnOpen(){
        if(!getIntent().getBooleanExtra("play_on_open",false) || playedOnOpen || orderedEpisodes==null || orderedEpisodes.isEmpty())return;
        playedOnOpen=true;
        openPlayMode=getIntent().getStringExtra("play_mode");
        if(!Api.prefs(this).getString("resume_episode_"+resumeKey(),"").isEmpty()){resumeSeries();return;}
        openPlayMode=null;
        JSONObject first=orderedEpisodes.get(0),next=orderedEpisodes.size()>1?orderedEpisodes.get(1):null;
        rememberArt(first);
        playEpisode(first.optString("id"),extensionOf(first,"mp4"),next==null?"":next.optString("id"),next==null?"mp4":extensionOf(next,"mp4"),
            episodeLabel(first),next==null?"":episodeLabel(next));
    }
    /** "S1 · E3  Title" for the player's title area and the Up next card. */
    private static String episodeLabel(JSONObject ep){
        int season=ep.optInt("season",0),number=ep.optInt("episode_num",0);String name=ep.optString("title","").trim();
        StringBuilder out=new StringBuilder();
        if(season>0)out.append("S").append(season).append(" · ");
        if(number>0)out.append("E").append(number);
        if(!name.isEmpty()){if(out.length()>0)out.append("   ");out.append(name);}
        return out.toString();
    }
    private void playEpisode(String streamId,String ext,String nextId,String nextExt,String label,String nextLabel){
        String url=Api.stream(this,"series",streamId,ext==null||ext.isEmpty()?"mp4":ext);
        String next=nextId.isEmpty()?"":Api.stream(this,"series",nextId,nextExt);
        if(!BuildConfig.DEMO)try{ExternalSubtitles.prefetch(Api.subtitles(this,"episode",streamId));}catch(Exception ignored){}
        Catalog.remember(this,new Catalog.Item(itemJson(),kind));
        Intent intent=new Intent(this,PlayerActivity.class);intent.putExtra("url",url);intent.putExtra("title",title);intent.putExtra("next_url",next);
        intent.putExtra("content_kind",kind);intent.putExtra("content_id",id);
        intent.putExtra("episode_id",streamId);intent.putExtra("episode_ext",ext);
        intent.putExtra("next_episode_id",nextId);intent.putExtra("next_episode_ext",nextExt);
        intent.putExtra("subtitle",label);intent.putExtra("next_subtitle",nextLabel);
        addLaterEpisodes(intent,nextId);
        addPreviousEpisodes(intent,streamId);
        if(openPlayMode!=null){intent.putExtra(openPlayMode,true);openPlayMode=null;}
        startActivity(intent);
    }
    /**
     * An episode finished in the player when the one after it was not known (the list had not loaded,
     * or it was past the player's queue): now that the list is here, Continue Watching moves on to the
     * next episode, or the show leaves it if that really was the last one.
     */
    private void resolveFinished(List<JSONObject> ordered){
        String key=resumeKey();android.content.SharedPreferences p=Api.prefs(this);
        if(!p.getBoolean(Catalog.DONE+key,false))return;
        String done=p.getString("resume_episode_"+key,"");
        for(int i=0;i<ordered.size();i++)if(done.equals(ordered.get(i).optString("id"))){
            if(i+1<ordered.size()){JSONObject next=ordered.get(i+1);
                p.edit().putString("resume_episode_"+key,next.optString("id")).putString("resume_extension_"+key,extensionOf(next,"mp4"))
                    .putString("resume_label_"+key,episodeLabel(next)).remove(Catalog.DONE+key).apply();}
            else Catalog.clearProgress(this,kind,id);
            if(watch!=null)watch.setText(watchLabel());
            return;
        }
    }
    /** Earlier episodes from the same ordered list; bounded to keep the Intent small. */
    private void addPreviousEpisodes(Intent intent,String currentId){
        if(orderedEpisodes==null)return;
        int current=-1;for(int i=0;i<orderedEpisodes.size();i++)if(currentId.equals(orderedEpisodes.get(i).optString("id"))){current=i;break;}
        if(current<0)return;
        int from=Math.max(0,current-PlayerActivity.MAX_QUEUE),count=current-from;
        String[] ids=new String[count],exts=new String[count],labels=new String[count];
        for(int i=0;i<count;i++){JSONObject ep=orderedEpisodes.get(from+i);ids[i]=ep.optString("id");exts[i]=extensionOf(ep,"mp4");labels[i]=episodeLabel(ep);}
        intent.putExtra("previous_episode_ids",ids);intent.putExtra("previous_episode_exts",exts);intent.putExtra("previous_episode_labels",labels);
    }
    /** The episodes after the next one, in order, so autoplay continues E2 → E3 → … (the player has no episode list). */
    private void addLaterEpisodes(Intent intent,String nextId){
        if(orderedEpisodes==null)return;                       // list not loaded: the player treats the end as unknown
        if(nextId==null || nextId.isEmpty()){                   // this is the last episode: an empty, complete list
            intent.putExtra("later_episode_ids",new String[0]);intent.putExtra("later_episode_exts",new String[0]);
            intent.putExtra("later_episode_labels",new String[0]);return;}
        int nextIndex=-1;for(int i=0;i<orderedEpisodes.size();i++)if(nextId.equals(orderedEpisodes.get(i).optString("id"))){nextIndex=i;break;}
        if(nextIndex<0)return;
        int max=BuildConfig.DEMO?DemoData.queueLimit(PlayerActivity.MAX_QUEUE):PlayerActivity.MAX_QUEUE;
        int[] w=EpisodeQueue.window(orderedEpisodes.size(),nextIndex,max);int from=w[0],count=w[1];
        if(w[2]==1)intent.putExtra("later_truncated",true);
        String[] ids=new String[count],exts=new String[count],labels=new String[count];
        for(int i=0;i<count;i++){JSONObject ep=orderedEpisodes.get(from+i);
            ids[i]=ep.optString("id");exts[i]=extensionOf(ep,"mp4");labels[i]=episodeLabel(ep);}
        intent.putExtra("later_episode_ids",ids);intent.putExtra("later_episode_exts",exts);intent.putExtra("later_episode_labels",labels);
    }
    private void playUrl(String url,boolean track){
        if(track)Catalog.remember(this,new Catalog.Item(itemJson(),kind));
        Intent i=new Intent(this,PlayerActivity.class);i.putExtra("url",url);i.putExtra("title",title);
        if(track){i.putExtra("content_kind",kind);i.putExtra("content_id",id);}
        startActivity(i);
    }
    private JSONObject itemJson() { JSONObject j=new JSONObject();try {j.put("name",title).put("stream_id",id).put("series_id",id).put("category_id",categoryId);}catch(Exception ignored){}return j; }
    private boolean isFavorite(){return Api.prefs(this).getString("favorites","").contains("|"+kind+":"+id+"|");}
    private void toggleFavorite(){String key="|"+kind+":"+id+"|";String favorites=Api.prefs(this).getString("favorites","");
        Api.prefs(this).edit().putString("favorites",isFavorite()?favorites.replace(key,""):favorites+key).apply();}
}
