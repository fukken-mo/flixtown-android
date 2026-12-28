package com.flixtown.tv;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.common.Tracks;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.PlayerView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Media3 player with a minimal TV overlay.
 *
 * Hidden overlay: the video is unobstructed; OK plays/pauses, Left/Right seek 10 seconds,
 * Up/Down show the controls, Back leaves playback. Visible overlay: a title at the top, a small
 * row (play/pause, audio, subtitles) and a thin progress line with elapsed and remaining time.
 * It hides after about 3 seconds without a key press; Back hides it first.
 * Partially watched titles open with a compact Continue / Start over choice.
 */
public class PlayerActivity extends Activity {
    private static final long HIDE_MS=3000,SEEK_STEP_MS=10000,SEEK_COMMIT_MS=450,REPEAT_GAP_MS=150;
    private ExoPlayer player;
    private SkipIntroButton skipIntro; private IntroMarker introMarker; private int introGeneration; private java.util.concurrent.Future<?> introRequest;
    private PlayerView video;
    private FrameLayout root;
    private View controls,card;
    private TextView elapsed,remaining,status,audioLabel,subtitleLabel,cardTitle,cardMessage;
    private LinearLayout cardActions;
    private ProgressLine progressLine;
    private LinearLayout playButton;private PlayerIcon playIcon;
    private String url,nextUrl,title,subtitle,nextSubtitle;
    private String kind,contentId,episodeId,episodeExt,nextEpisodeId,nextEpisodeExt;
    private long position;
    private boolean nextCanceled,promptShown,ended,resumeAsked,cardForNext,cardForError;
    private long pendingSeek=-1,lastRepeatAt;
    private Dialog dialog;
    private SubtitlePlacement subtitles;
    private List<ExternalSubtitles.Track> externalTracks=new ArrayList<>();
    private ExternalSubtitles.Track selectedExternal;private boolean selectExternalPending;
    /** Sidecars attached to the current media item: choosing one of these is a track switch, not a reload. */
    private List<ExternalSubtitles.Track> attachedExternal=new ArrayList<>();private int openGeneration;
    /** How long a video waits for the subtitle list before starting without attached sidecars. */
    private static final long SUBTITLE_WAIT_MS=1200;
    private java.util.concurrent.Future<?> externalRequest;
    private int externalGeneration;private boolean externalLoading,externalUnavailable;

    private long lastSavedAt,holdStartedAt;
    /** Quiet retries of a connection error (see PlaybackRecovery), and where playback was when the last one began. */
    private int recoveryAttempts;private long recoveryFrom;
    private View reportButton,previousButton,nextButton,optionsButton;
    private EpisodeNavigation episodeNavigation;private boolean nextAfterMenu;
    private org.json.JSONObject episodeCatalog;private boolean loadingEpisodes;private int episodeLoadGeneration;
    private boolean reporting,reportWasPlaying,reportFromError,stopping,reportEnded;
    private String lastPlayerError="";private boolean lastErrorNetwork;private int lastHttpStatus;
    /** This title's file types tried so far (see StreamFallback), and the problems already reported automatically. */
    private final List<String> triedTypes=new ArrayList<>();private final java.util.Set<Integer> autoReported=new java.util.HashSet<>();
    /** Audio facts for reports and Playback info (see AudioDiagnostics): reset for every new title. */
    private List<AudioDiagnostics.Track> audioTracks=new ArrayList<>();
    private String audioDecoder="",audioOutput="",audioDevice,pendingAudioNotice;private List<String> audioErrors=new ArrayList<>();
    private boolean audioNoticeShown;
    private ExoPlayer reportPlayer;private Boolean reportRestartReady;

    /** Episodes after the next one (from Details), so autoplay keeps going through the series. */
    static final int MAX_QUEUE=200;
    private String[] laterIds,laterExts,laterLabels;private int laterIndex;private boolean laterTruncated;
    /** True when an empty "next" really is the end of the show (Details sent the complete list of later episodes). */
    private boolean endKnown(){return episodeNavigation!=null?episodeNavigation.completeAfter:laterIds!=null && !laterTruncated;}
    private final Handler handler=new Handler(Looper.getMainLooper());

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);Logs.quietMedia();
        url=getIntent().getStringExtra("url");
        nextUrl=getIntent().getStringExtra("next_url");
        title=getIntent().getStringExtra("title");subtitle=getIntent().getStringExtra("subtitle");nextSubtitle=getIntent().getStringExtra("next_subtitle");
        kind=getIntent().getStringExtra("content_kind");contentId=getIntent().getStringExtra("content_id");
        episodeId=getIntent().getStringExtra("episode_id");episodeExt=getIntent().getStringExtra("episode_ext");
        nextEpisodeId=getIntent().getStringExtra("next_episode_id");nextEpisodeExt=getIntent().getStringExtra("next_episode_ext");
        laterIds=getIntent().getStringArrayExtra("later_episode_ids");laterExts=getIntent().getStringArrayExtra("later_episode_exts");
        laterLabels=getIntent().getStringArrayExtra("later_episode_labels");laterTruncated=getIntent().getBooleanExtra("later_truncated",false);
        if("series".equals(kind) && episodeId!=null && !episodeId.isEmpty()){
            if(state!=null && state.containsKey("navigation_ids")){
                episodeNavigation=new EpisodeNavigation(state.getStringArray("navigation_ids"),state.getStringArray("navigation_exts"),
                    state.getStringArray("navigation_labels"),state.getInt("navigation_index"),state.getBoolean("navigation_complete"));
                EpisodeNavigation.Episode current=episodeNavigation.current();episodeId=current.id;episodeExt=current.extension;subtitle=current.label;
                url=state.getString("current_url",url);nextCanceled=state.getBoolean("next_canceled");
            }else episodeNavigation=EpisodeNavigation.from(getIntent().getStringArrayExtra("previous_episode_ids"),
                getIntent().getStringArrayExtra("previous_episode_exts"),getIntent().getStringArrayExtra("previous_episode_labels"),
                episodeId,episodeExt,subtitle,nextEpisodeId,nextEpisodeExt,nextSubtitle,laterIds,laterExts,laterLabels,laterTruncated);
            syncEpisodeNeighbors();
        }
        if(kind!=null && contentId!=null && !contentId.isEmpty() && !getIntent().getBooleanExtra("start_over",false)){
            String key=kind+":"+contentId;
            position=Api.prefs(this).getLong("resume_position_"+key,0);
            // Series progress is stored per show; only reuse it for the episode it was saved for.
            if("series".equals(kind) && (episodeId==null || !episodeId.equals(Api.prefs(this).getString("resume_episode_"+key,""))))position=0;
        }
        if(position<15000)position=0;
        resumeAsked=position==0 || getIntent().getBooleanExtra("resume_now",false)
            || (state!=null && state.getBoolean("resume_asked",false));
        if(state!=null)position=state.getLong("position",position);
        if(url==null || url.isEmpty()){finish();return;}
        setContentView(R.layout.activity_player);
        root=findViewById(R.id.player_root);
        video=findViewById(R.id.player_view);
        video.setUseController(false);
        video.setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING);
        video.setShutterBackgroundColor(0xFF000000);
        subtitles=new SubtitlePlacement(this,root,video,findViewById(R.id.player_overlay),findViewById(R.id.player_bottom));applySubtitleAppearance();
        buildControls();
        root.requestFocus();
        if(!BuildConfig.DEMO){
            skipIntro=new SkipIntroButton(this);skipIntro.setVisibility(View.GONE);
            FrameLayout.LayoutParams sp=new FrameLayout.LayoutParams(-2,Ui.dp(this,60),Gravity.BOTTOM|Gravity.END);
            sp.rightMargin=Ui.safeX(this);sp.bottomMargin=Ui.dp(this,165);root.addView(skipIntro,sp);
            skipIntro.setOnClickListener(v->{if(player!=null&&introMarker!=null&&introMarker.available(player.getCurrentPosition(),player.getDuration(),player.isCurrentMediaItemSeekable())){
                clearPendingSeek();if(watchCoverage!=null)watchCoverage.discontinuity();player.seekTo(introMarker.endMs);updateIntroButton();
            }});
        }
    }
    private void loadIntro(){
        if(introRequest!=null){introRequest.cancel(true);introRequest=null;}
        final int token=++introGeneration;introMarker=null;updateIntroButton();
        if(BuildConfig.DEMO||!"series".equals(kind))return;
        final String requested=episodeId,endpoint;
        try{endpoint=Api.xtream(this,"get_series_info","&series_id="+Api.enc(contentId));}catch(Exception ignored){return;}
        introRequest=IntroPreview.load(endpoint,requested,marker->runOnUiThread(()->{
            if(token!=introGeneration||stopping||isFinishing()||isDestroyed()||!java.util.Objects.equals(requested,episodeId))return;
            introMarker=marker;updateIntroButton();
        }));
    }
    private void loadExternalSubtitles(){loadExternalSubtitles(null);}
    /** Fetches the sidecar list (from the in-app cache when the details page already asked); then runs once known. */
    private void loadExternalSubtitles(Runnable then){
        if(externalRequest!=null){externalRequest.cancel(true);externalRequest=null;}
        final int generation=++externalGeneration;
        externalTracks=new ArrayList<>();selectedExternal=null;selectExternalPending=false;externalLoading=false;externalUnavailable=false;
        // Test in the side-by-side Preview first. The production variant keeps its existing behavior.
        if(BuildConfig.DEMO){if(then!=null)then.run();return;}
        final String endpoint;
        try{endpoint=Api.subtitles(this,"series".equals(kind)?"episode":"movie","series".equals(kind)?episodeId:contentId);}
        catch(Exception ignored){externalUnavailable=true;if(then!=null)then.run();return;}
        List<ExternalSubtitles.Track> hit=ExternalSubtitles.cached(endpoint);
        if(hit!=null){externalTracks=new ArrayList<>(hit);if(then!=null)then.run();return;}
        externalLoading=true;
        externalRequest=ExternalSubtitles.load(endpoint,(tracks,unavailable)->runOnUiThread(()->{
            if(generation!=externalGeneration||stopping||isFinishing()||isDestroyed())return;
            externalLoading=false;externalUnavailable=unavailable;externalTracks=tracks;
            if(then!=null)then.run();
        }));
    }
    private MediaItem.SubtitleConfiguration sidecar(ExternalSubtitles.Track track){
        return new MediaItem.SubtitleConfiguration.Builder(android.net.Uri.parse(track.url))
            .setId(ExternalSubtitles.ID_PREFIX+track.name).setMimeType(track.mime).setLanguage(track.language)
            .setLabel(track.label()).setRoleFlags(track.hearingImpaired?C.ROLE_FLAG_CAPTION:0).build();
    }
    /** The video plus the attached sidecars (none: the plain video, exactly as before). */
    private MediaItem mediaItem(String address){
        if(attachedExternal.isEmpty())return MediaItem.fromUri(address);
        List<MediaItem.SubtitleConfiguration> subs=new ArrayList<>();
        for(ExternalSubtitles.Track track:attachedExternal)subs.add(sidecar(track));
        return new MediaItem.Builder().setUri(address).setSubtitleConfigurations(subs).build();
    }
    private boolean isAttached(ExternalSubtitles.Track track){
        for(ExternalSubtitles.Track t:attachedExternal)if(t.name.equals(track.name))return true;
        return false;
    }
    /**
     * Opens {@link #url}: prepares as soon as the subtitle list is known (at once when cached, at most
     * {@link #SUBTITLE_WAIT_MS} otherwise) with a few sidecars attached, so picking one later is instant.
     */
    private void openCurrent(long at){
        attachedExternal=new ArrayList<>();
        if(at>0)player.setMediaItem(MediaItem.fromUri(url),at);else player.setMediaItem(MediaItem.fromUri(url));
        loadIntro();
        final int generation=++openGeneration;final boolean[] done={false};
        Runnable go=()->{
            if(done[0]||generation!=openGeneration||player==null||stopping||isFinishing())return;
            done[0]=true;
            String preferred=Api.prefs(this).getString(SettingsPage.SUBTITLE_LANGUAGE,"");
            if(preferred.isEmpty())preferred=Locale.getDefault().getLanguage();
            attachedExternal=ExternalSubtitles.attachable(externalTracks,preferred);
            if(!attachedExternal.isEmpty())player.setMediaItem(mediaItem(url),Math.max(0,player.getCurrentPosition()));
            player.prepare();
            prefetchNextSubtitles();
        };
        loadExternalSubtitles(go);
        if(!done[0])handler.postDelayed(go,SUBTITLE_WAIT_MS);
    }
    /** The next episode's list is fetched while this one plays, so autoplay / Next start with subtitles ready. */
    private void prefetchNextSubtitles(){
        if(BuildConfig.DEMO||!"series".equals(kind)||nextEpisodeId==null||nextEpisodeId.isEmpty())return;
        try{ExternalSubtitles.prefetch(Api.subtitles(this,"episode",nextEpisodeId));}catch(Exception ignored){}
    }
    private void selectExternalSubtitle(ExternalSubtitles.Track track){
        if(player==null)return;
        selectedExternal=track;selectExternalPending=true;
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT,false)
            .setPreferredTextLanguage(track.language).setSelectUndeterminedTextLanguage(true).setIgnoredTextSelectionFlags(0).build());
        Api.prefs(this).edit().putBoolean(SettingsPage.SUBTITLES_ON,true).putString(SettingsPage.SUBTITLE_LANGUAGE,track.language).apply();
        // Already attached when the video opened: switch tracks, no reload.
        if(isAttached(track)){applySelectedExternal(player.getCurrentTracks());return;}
        // Not attached (the list arrived late, or another language): attach it; this once the video reloads.
        long at=Math.max(0,player.getCurrentPosition());boolean ready=player.getPlayWhenReady();
        attachedExternal.add(track);
        if(watchCoverage!=null)watchCoverage.discontinuity();
        player.setMediaItem(mediaItem(url),at);
        player.prepare();player.setPlayWhenReady(ready);
    }
    /** Selects the chosen sidecar as soon as the player lists it. */
    private void applySelectedExternal(Tracks tracks){
        if(!selectExternalPending||selectedExternal==null||player==null)return;
        for(Tracks.Group group:tracks.getGroups())if(group.getType()==C.TRACK_TYPE_TEXT){
            for(int i=0;i<group.length;i++)if((ExternalSubtitles.ID_PREFIX+selectedExternal.name).equals(group.getTrackFormat(i).id)&&group.isTrackSupported(i)){
                selectExternalPending=false;
                player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().clearOverridesOfType(C.TRACK_TYPE_TEXT)
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT,false).addOverride(new TrackSelectionOverride(group.getMediaTrackGroup(),i)).build());
                return;
            }
        }
    }
    /** A sidecar failed to load (or broke playback): play the video without sidecars, once. */
    private boolean recoverExternalSubtitle(){
        if(player==null||(selectedExternal==null&&attachedExternal.isEmpty()))return false;
        boolean chosen=selectedExternal!=null;
        selectedExternal=null;selectExternalPending=false;attachedExternal=new ArrayList<>();
        long at=Math.max(0,player.getCurrentPosition());boolean ready=player.getPlayWhenReady();
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().clearOverridesOfType(C.TRACK_TYPE_TEXT).build());
        player.setMediaItem(MediaItem.fromUri(url),at);player.prepare();player.setPlayWhenReady(ready);
        if(chosen)flash("External subtitles unavailable. Video playback retried without them.");
        return true;
    }
    private void updateIntroButton(){
        if(skipIntro==null)return;
        boolean visible=player!=null&&introMarker!=null&&dialog==null&&!reporting&&!stopping&&resumeAsked
            &&card.getVisibility()!=View.VISIBLE&&player.getPlayerError()==null
            &&introMarker.available(player.getCurrentPosition(),player.getDuration(),player.isCurrentMediaItemSeekable());
        boolean focused=skipIntro.hasFocus(),appearing=visible&&skipIntro.getVisibility()!=View.VISIBLE;
        if(visible)skipIntro.setRemaining(introMarker.endMs-player.getCurrentPosition(),introMarker.endMs-introMarker.startMs);
        // The intro also shows on the progress line (gold), when the marker belongs to this exact file.
        if(progressLine!=null){boolean fits=player!=null&&introMarker!=null&&player.getDuration()>0&&Math.abs(player.getDuration()-introMarker.durationMs)<=2000;
            progressLine.setIntro(fits?introMarker.startMs:-1,fits?introMarker.endMs:-1);}
        skipIntro.setVisibility(visible?View.VISIBLE:View.GONE);
        // Select once on appearance. Later progress updates must respect remote navigation away.
        if(appearing)skipIntro.requestFocus();
        if(!visible&&focused){if(controlsVisible())playButton.requestFocus();else root.requestFocus();}
    }
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);
        out.putBoolean("resume_asked",resumeAsked);out.putLong("position",player!=null?player.getCurrentPosition():position);
        if(episodeNavigation!=null){out.putStringArray("navigation_ids",episodeNavigation.ids());out.putStringArray("navigation_exts",episodeNavigation.extensions());
            out.putStringArray("navigation_labels",episodeNavigation.labels());out.putInt("navigation_index",episodeNavigation.index());
            out.putBoolean("navigation_complete",episodeNavigation.completeAfter);out.putString("current_url",url);out.putBoolean("next_canceled",nextCanceled);}}

    /* ---------------- Controls ---------------- */

    private void buildControls() {
        controls=findViewById(R.id.player_overlay);card=findViewById(R.id.player_card);
        cardTitle=findViewById(R.id.player_card_title);cardMessage=findViewById(R.id.player_card_message);cardActions=findViewById(R.id.player_card_actions);
        ((TextView)findViewById(R.id.player_title)).setText(title==null?"Flix Town":title);
        showSubtitle();
        ((TextView)findViewById(R.id.player_title)).setPadding(0,0,Ui.dp(this,160),0);
        elapsed=findViewById(R.id.player_elapsed);remaining=findViewById(R.id.player_remaining);status=findViewById(R.id.player_status);
        progressLine=new ProgressLine(this);
        ((FrameLayout)findViewById(R.id.player_progress_slot)).addView(progressLine,new FrameLayout.LayoutParams(-1,-1));
        progressLine.setOnKeyListener((v,key,event)->{
            if(event.getAction()==KeyEvent.ACTION_DOWN && (key==KeyEvent.KEYCODE_DPAD_LEFT || key==KeyEvent.KEYCODE_DPAD_RIGHT)){
                seekBy(key==KeyEvent.KEYCODE_DPAD_LEFT?-1:1,event);return true;}
            if(event.getAction()==KeyEvent.ACTION_DOWN && Ui.isSelect(key)){togglePlay();return true;}
            return false;
        });
        Button options=Ui.button(this,"Options");optionsButton=options;
        FrameLayout.LayoutParams op=new FrameLayout.LayoutParams(-2,Ui.dp(this,46),Gravity.TOP|Gravity.END);
        op.topMargin=Ui.dp(this,30);op.rightMargin=Ui.safeX(this);((FrameLayout)controls).addView(options,op);
        options.setOnClickListener(v->showOptions());
        LinearLayout actions=findViewById(R.id.player_actions);
        playButton=controlButton(actions,PlayerIcon.PAUSE,null,this::togglePlay);
        playIcon=(PlayerIcon)playButton.getChildAt(0);
        // One button for both, as on the big streaming apps: the menu shows Audio and Subtitles side by side.
        LinearLayout tracks=controlButton(actions,PlayerIcon.SUBTITLES,"Audio & Subtitles",this::showTracks);audioButton=tracks;subsButton=tracks;
        audioLabel=new TextView(this);subtitleLabel=new TextView(this);   // current choices (read by the QA state line)
        if(reportable()){
            reportButton=controlButton(actions,PlayerIcon.REPORT,"Report",this::showReport);
            reportButton.setContentDescription("Report a problem");
        }
        if(episodeNavigation!=null){
            View spacer=new View(this);
            actions.addView(spacer,new LinearLayout.LayoutParams(0,1,1f));
            LinearLayout episodes=actions;
            previousButton=controlButton(episodes,PlayerIcon.PREVIOUS,"Previous episode",()->navigateEpisode(-1,true));
            previousButton.setContentDescription("Previous episode");
            nextButton=controlButton(episodes,PlayerIcon.NEXT,"Next episode",()->navigateEpisode(1,true));
            nextButton.setContentDescription("Next episode");
            updateEpisodeButtons();
        }
    }
    private void showSubtitle(){TextView sub=findViewById(R.id.player_subtitle);
        sub.setVisibility(subtitle==null||subtitle.isEmpty()?View.GONE:View.VISIBLE);sub.setText(subtitle);}
    /** Small refined control: a round icon button, or an icon + label pill. */
    private LinearLayout controlButton(LinearLayout parent,int icon,String label,Runnable click){
        LinearLayout b=new LinearLayout(this);b.setOrientation(LinearLayout.HORIZONTAL);b.setGravity(Gravity.CENTER);
        b.setFocusable(true);b.setFocusableInTouchMode(true);b.setClickable(true);
        boolean round=label==null;
        boolean compact=episodeNavigation!=null;
        PlayerIcon glyph=new PlayerIcon(this,icon);
        b.addView(glyph,new LinearLayout.LayoutParams(Ui.dp(this,round?26:22),Ui.dp(this,round?26:22)));
        if(!round){TextView t=Ui.text(this,label,compact?15:17);t.setTextColor(Ui.TEXT);t.setSingleLine(true);
            LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(-2,-2);tp.leftMargin=Ui.dp(this,compact?6:8);b.addView(t,tp);
            b.setPadding(Ui.dp(this,compact?12:18),0,Ui.dp(this,compact?12:20),0);}
        Ui.styleButton(b,Ui.SECONDARY);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(round?Ui.dp(this,60):ViewGroup.LayoutParams.WRAP_CONTENT,Ui.dp(this,60));
        if(parent.getChildCount()>0)p.leftMargin=Ui.dp(this,8);
        parent.addView(b,p);
        b.setOnClickListener(v->{click.run();showControls(null);});
        return b;
    }
    private boolean controlsVisible(){return controls.getVisibility()==View.VISIBLE;}
    /** Shows the overlay and focuses {@code target} (or keeps the current control focused). */
    private void showControls(View target){
        if(card.getVisibility()==View.VISIBLE)return;
        controls.setVisibility(View.VISIBLE);if(subtitles!=null)subtitles.controlsChanged();
        if(target!=null)target.requestFocus();
        else if(!controls.hasFocus())playButton.requestFocus();
        updateProgressUi();scheduleHide();
    }
    private void scheduleHide(){handler.removeCallbacks(hideControls);if(dialog==null)handler.postDelayed(hideControls,HIDE_MS);}
    private final Runnable hideControls=()->{
        if(dialog!=null || pendingSeek>=0){scheduleHide();return;}
        if(skipIntro!=null&&skipIntro.hasFocus())return;
        controls.setVisibility(View.GONE);status.setVisibility(View.GONE);if(subtitles!=null)subtitles.controlsChanged();root.requestFocus();
    };
    private void hideNow(){handler.removeCallbacks(hideControls);hideControls.run();}
    private void flash(String text){status.setText(text);status.setVisibility(View.VISIBLE);}

    /* ---------------- Playback actions ---------------- */

    private void togglePlay(){
        if(player==null)return;
        if(player.getPlaybackState()==Player.STATE_IDLE){retry();return;}
        if(player.isPlaying())player.pause();else player.play();
    }
    private void retry(){if(player==null)return;resetRecovery();hideCard();player.prepare();player.play();}
    /** A quiet retry: the same title from where it stopped, keeping play / pause as it was. */
    private final Runnable recoverStream=()->{
        if(player==null||stopping||isFinishing()||reporting||dialog!=null||player.getPlayerError()==null)return;
        player.prepare();
    };
    private void resetRecovery(){recoveryAttempts=0;handler.removeCallbacks(recoverStream);}
    /**
     * Left/Right (and rewind/fast-forward): 10 seconds per press; holding speeds up (see {@link SeekStep}).
     * Presses are combined into one pending target, shown as a time and a white marker on the progress
     * line, and applied once the remote goes quiet. Play/pause is kept; Back cancels a pending target.
     */
    private void seekBy(int direction,KeyEvent event){
        if(player==null)return;
        if(!player.isCurrentMediaItemSeekable()){
            flash("This video can't be skipped forward or back.");if(!controlsVisible())showControls(progressLine);else scheduleHide();qaState();return;}
        long now=SystemClock.uptimeMillis();
        if(event.getRepeatCount()==0)holdStartedAt=now;
        else if(now-lastRepeatAt<REPEAT_GAP_MS)return;
        lastRepeatAt=now;
        long base=pendingSeek>=0?pendingSeek:player.getCurrentPosition();
        long duration=player.getDuration();if(duration==C.TIME_UNSET)duration=0;
        long step=SeekStep.step(event.getRepeatCount()==0?0:now-holdStartedAt);
        pendingSeek=SeekStep.clamp(base+direction*step,duration);
        handler.removeCallbacks(commitSeek);handler.postDelayed(commitSeek,SEEK_COMMIT_MS);
        if(!controlsVisible())showControls(progressLine);else scheduleHide();
        showSeekPreview();updateProgressUi();qaState();
    }
    /** The pending target in the status line ("→ 1:02:30  (+12:00)") and as a marker; playback time stays as is. */
    private void showSeekPreview(){
        if(player==null||pendingSeek<0)return;
        flash("→ "+SeekStep.time(pendingSeek)+"   ("+SeekStep.offset(player.getCurrentPosition(),pendingSeek)+")");
        progressLine.setPending(pendingSeek);
    }
    private void clearPendingSeek(){
        handler.removeCallbacks(commitSeek);pendingSeek=-1;
        if(progressLine!=null)progressLine.setPending(-1);
        if(status!=null)status.setVisibility(View.GONE);
    }
    private final Runnable commitSeek=()->{
        if(pendingSeek<0 || player==null)return;
        long target=pendingSeek;clearPendingSeek();
        player.seekTo(target);updateProgressUi();scheduleHide();qaState();
    };
    /** Player options › Go to time. */
    private void goToTime(){
        if(player==null)return;
        long duration=player.getDuration();
        if(!player.isCurrentMediaItemSeekable()||duration<=0||duration==C.TIME_UNSET){flash("Go to time isn't available for this video.");showControls(optionsButton);return;}
        clearPendingSeek();handler.removeCallbacks(hideControls);
        Dialog opened=GoToTime.show(this,player.getCurrentPosition(),duration,ms->{
            dialog=null;if(player==null)return;player.seekTo(ms);updateProgressUi();showControls(progressLine);});
        dialog=opened;
        opened.setOnDismissListener(d->{if(dialog==opened){dialog=null;continueAfterMenu();showControls(optionsButton);}});
    }
    private void updatePlayIcon(){if(playIcon!=null && player!=null)playIcon.setType(player.isPlaying()||(player.getPlayWhenReady()&&player.getPlaybackState()==Player.STATE_BUFFERING)?PlayerIcon.PAUSE:PlayerIcon.PLAY);}
    private static String time(long ms){
        if(ms<0 || ms==C.TIME_UNSET)return "--:--";
        long seconds=ms/1000;
        return seconds>=3600?String.format(Locale.US,"%d:%02d:%02d",seconds/3600,(seconds/60)%60,seconds%60)
            :String.format(Locale.US,"%d:%02d",seconds/60,seconds%60);
    }
    private void updateProgressUi(){
        if(player==null)return;
        long duration=player.getDuration(),current=pendingSeek>=0?pendingSeek:player.getCurrentPosition();
        boolean known=duration>0 && duration!=C.TIME_UNSET;
        elapsed.setText(time(current));
        remaining.setText(known?"-"+time(Math.max(0,duration-current)):"");
        progressLine.set(known?duration:0,current,player.getBufferedPosition());
    }

    /* ---------------- Lifecycle ---------------- */

    @Override protected void onStart(){
        super.onStart();
        if(url==null)return;
        stopping=false;recoveryAttempts=0;
        // Xtream servers commonly redirect streams to another host, sometimes from http to https.
        DefaultHttpDataSource.Factory http=new DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true).setConnectTimeoutMs(15000).setReadTimeoutMs(20000);
        player=new ExoPlayer.Builder(this,new DefaultRenderersFactory(this).setEnableDecoderFallback(true)
                // The TV's own decoders and Dolby/DTS passthrough first; when the TV can play neither (no Dolby
                // decoder, no soundbar on), the bundled FFmpeg decoder turns the sound into ordinary stereo/PCM.
                .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON))
            .setMediaSourceFactory(new DefaultMediaSourceFactory(new DefaultDataSource.Factory(this,http))).build();
        video.setPlayer(player);listenToAudio(player);
        applyPreferences(this,player);
        player.setPlaybackSpeed(ViewerOptions.speed(Api.prefs(this).getFloat(ViewerOptions.SPEED,1f)));
        player.addListener(new Player.Listener(){
            @Override public void onPlaybackStateChanged(int state){
                if(state==Player.STATE_ENDED){if(reporting){reportEnded=true;return;}ended=true;finishProgress();
                    if(canAutoplayNext())playNext();
                    else finish();}
                updatePlayIcon();
            }
            @Override public void onIsPlayingChanged(boolean playing){
                // Stop Google TV's ambient mode from starting during a movie.
                if(watchCoverage!=null)watchCoverage.discontinuity();
                video.setKeepScreenOn(playing);updatePlayIcon();
            }
            @Override public void onPlayWhenReadyChanged(boolean playWhenReady,int reason){
                if(reporting&&playWhenReady&&player!=null){player.pause();return;}updatePlayIcon();}
            @Override public void onPositionDiscontinuity(Player.PositionInfo oldPosition,Player.PositionInfo newPosition,int reason){
                if(watchCoverage!=null)watchCoverage.discontinuity();
            }
            @Override public void onTracksChanged(Tracks tracks){
                applySelectedExternal(tracks);
                updateTrackLabels();collectAudio(tracks);
            }
            @Override public void onCues(androidx.media3.common.text.CueGroup cueGroup){if(subtitles!=null)subtitles.show(cueGroup.cues);}
            @Override public void onPlayerError(PlaybackException error){
                if(subtitleCaused(error)&&recoverExternalSubtitle())return;
                android.util.Log.w("FlixTownPlayer","Playback failed: "+error.getErrorCodeName()+" "+Logs.safe(error));
                hideNow();
                // Connection problems (including a stream that timed out) are not a format problem.
                boolean network=(error.errorCode>=PlaybackException.ERROR_CODE_IO_UNSPECIFIED && error.errorCode<PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED)
                    || error.errorCode==PlaybackException.ERROR_CODE_TIMEOUT;
                int http=httpStatus(error);
                lastPlayerError=error.getErrorCodeName()+(http>0?" HTTP "+http:"");lastErrorNetwork=network;lastHttpStatus=http;
                if(!reporting && dialog==null && !stopping && !isFinishing() && player!=null){
                    // The server says this file isn't there: ask for another file type at once, never retry the same one.
                    boolean missing=StreamFallback.missingFile(http);
                    if(missing&&tryOtherFileType())return;
                    int action=PlaybackRecovery.decide(network&&!missing,recoveryAttempts,isTailStreamFailure(),canAutoplayNext());
                    android.util.Log.i("FlixTownPlayer","Recovery: "+PlaybackRecovery.name(action)+" after "+recoveryAttempts+" retries at "
                        +player.getCurrentPosition()/1000+" of "+Math.max(0,player.getDuration()/1000)+" s");
                    if(BuildConfig.DEMO)android.util.Log.i("FlixTownQA","playback_recovery action="+PlaybackRecovery.name(action)+" attempt="+recoveryAttempts
                        +" error="+lastPlayerError+" position="+player.getCurrentPosition()/1000+" duration="+player.getDuration()/1000+" episode="+episodeId);
                    if(action==PlaybackRecovery.ADVANCE){ended=true;finishProgress();playNext();return;}
                    if(action==PlaybackRecovery.RETRY){
                        long wait=PlaybackRecovery.retryDelayMs(recoveryAttempts);recoveryAttempts++;recoveryFrom=player.getCurrentPosition();
                        handler.removeCallbacks(recoverStream);handler.postDelayed(recoverStream,wait);
                        if(card.getVisibility()!=View.VISIBLE){showControls(null);flash("Reconnecting to the server…");}
                        return;
                    }
                    if(StreamFallback.couldHelp(network,http)&&tryOtherFileType())return;
                }
                if(!reporting)showPlaybackError();
            }
        });
        if(watchCoverage!=null)watchCoverage.discontinuity();
        player.setPlayWhenReady(reportRestartReady==null?resumeAsked:reportRestartReady);reportRestartReady=null;
        openCurrent(position>0?position:0);
        if(!resumeAsked)askResume();
        handler.post(progress);
    }
    /** Compact Continue / Start over, shown before a partially watched title starts. */
    private void askResume(){
        showCard("Continue watching?",subtitle!=null&&!subtitle.isEmpty()?subtitle:title,
            new String[]{"Continue from "+time(position),"Start over"},0,i->{
                resumeAsked=true;
                if(i==1){position=0;player.seekTo(0);}
                player.play();
            });
    }
    private interface CardChoice{void select(int index);}
    private void showCard(String heading,String message,String[] labels,int focusIndex,CardChoice choice){
        // One card at a time: whatever card was up (for example Up next with its countdown) is replaced
        // completely, so its countdown, Back behaviour and buttons can never mix with the new card.
        cardForNext=false;cardForError=false;
        handler.removeCallbacks(hideControls);controls.setVisibility(View.GONE);if(subtitles!=null)subtitles.controlsChanged();
        cardTitle.setText(heading);cardMessage.setText(message==null?"":message);cardMessage.setVisibility(message==null||message.isEmpty()?View.GONE:View.VISIBLE);
        cardActions.removeAllViews();
        for(int i=0;i<labels.length;i++){final int index=i;
            Button b=i==focusIndex && !Ui.dismissive(labels[i])?Ui.primaryButton(this,labels[i]):Ui.button(this,labels[i]);b.setTextSize(16);
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,Ui.dp(this,48));
            if(i>0)p.leftMargin=Ui.dp(this,10);cardActions.addView(b,p);
            b.setOnClickListener(v->{hideCard();choice.select(index);});
        }
        card.setVisibility(View.VISIBLE);
        cardActions.getChildAt(Math.max(0,Math.min(focusIndex,labels.length-1))).requestFocus();
    }
    private void hideCard(){card.setVisibility(View.GONE);cardForNext=false;cardForError=false;root.requestFocus();
        if(pendingAudioNotice!=null){String n=pendingAudioNotice;pendingAudioNotice=null;handler.post(()->audioNotice(n));}}

    /* ---------------- Customer playback reports ---------------- */

    private boolean reportable(){
        return ("movie".equals(kind)||"series".equals(kind)) && PlaybackReport.id(contentId)>0
            && (!"series".equals(kind)||PlaybackReport.id(episodeId)>0) && !ReportsApi.url(this).isEmpty();
    }
    private boolean canAutoplayNext() {
        return Api.prefs(this).getBoolean("autoplay_next", true)
            && !nextCanceled && nextUrl != null && !nextUrl.isEmpty();
    }

    private boolean isTailStreamFailure() {
        return lastErrorNetwork && "series".equals(kind) && player != null && pendingSeek < 0
            && EpisodeEndRecovery.shouldAdvance(player.getDuration(), player.getCurrentPosition(), lastSavedAt);
    }

    /** The server's HTTP answer behind a playback error, or 0 when there was none. */
    @androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
    /**
     * Whether a player error should drop the sidecars: a chosen external subtitle (as before), a failed request to the
     * subtitle route, or a parsing error while sidecars are attached. Video network errors keep the normal recovery.
     */
    private boolean subtitleCaused(PlaybackException error){
        if(selectedExternal!=null)return true;
        if(attachedExternal.isEmpty())return false;
        for(Throwable c=error;c!=null;c=c.getCause())
            if(c instanceof androidx.media3.datasource.HttpDataSource.HttpDataSourceException){
                android.net.Uri u=((androidx.media3.datasource.HttpDataSource.HttpDataSourceException)c).dataSpec.uri;
                if(u!=null&&u.getPath()!=null&&u.getPath().contains("/api/subtitles/"))return true;
            }
        return error.errorCode>=PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED
            &&error.errorCode<=PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED;
    }
    private static int httpStatus(Throwable error){
        for(Throwable c=error;c!=null;c=c.getCause())
            if(c instanceof androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException)
                return ((androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException)c).responseCode;
        return 0;
    }
    /** "Video won't play": ask the server for this title as another file type, from the same point (see StreamFallback). */
    private boolean tryOtherFileType(){
        if(player==null)return false;
        String current=StreamFallback.type(url);if(current.isEmpty())return false;
        if(!triedTypes.contains(current))triedTypes.add(current);
        List<String> left=StreamFallback.remaining(url,triedTypes);if(left.isEmpty())return false;
        String next=left.get(0);triedTypes.add(next);
        long at=Math.max(0,player.getCurrentPosition());boolean ready=player.getPlayWhenReady();
        android.util.Log.i("FlixTownPlayer","Trying the "+next+" file after "+current+" failed ("+lastPlayerError+")");
        url=StreamFallback.withType(url,next);resetRecovery();
        if(watchCoverage!=null)watchCoverage.discontinuity();
        player.setMediaItem(mediaItem(url),at);player.prepare();player.setPlayWhenReady(ready);
        return true;
    }
    private void resetTitleFailures(){triedTypes.clear();autoReported.clear();lastHttpStatus=0;}
    private void showPlaybackError(){
        // A file or server problem (not the customer's own connection) reaches the panel without anyone reporting it.
        if(StreamFallback.couldHelp(lastErrorNetwork,lastHttpStatus))
            autoReport(PlaybackReport.WONT_PLAY,triedTypes.size()>1?"tried file types: "+android.text.TextUtils.join(", ",triedTypes):"");
        String message=lastErrorNetwork?"The server didn't send the video. Check the connection and try again.":"This video's format isn't supported on this TV.";
        if(reportable())showCard("This title couldn't be played",message,new String[]{"Try again","Report a problem","Back"},0,i->{
            if(i==0)retry();else if(i==1){cardForError=true;showReport();}else finish();});
        else showCard("This title couldn't be played",message,new String[]{"Try again","Back"},0,i->{if(i==0)retry();else finish();});
        cardForError=true;   // after showCard, which starts every card with a clean state
    }
    private void showReport(){
        if(player==null||dialog!=null||reporting||!reportable())return;
        // Capture exactly this episode, before autoplay can change any IDs or track information.
        if(pendingSeek>=0){long target=pendingSeek;clearPendingSeek();player.seekTo(target);}
        reportFromError=cardForError;reportWasPlaying=player.getPlayWhenReady()&&!reportFromError;
        reportPlayer=player;reportEnded=false;reporting=true;player.pause();handler.removeCallbacks(hideControls);
        showReportIssues(reportSnapshot());
    }
    private PlaybackReport reportSnapshot(){
        Format vf=player.getVideoFormat(),af=player.getAudioFormat();
        // Audio: the selected track, or why none is ("none selected: ..."), plus the full detail (tracks, support,
        // decoder, output, this TV's audio capabilities, audio errors). No address, account or file label.
        String audio=audioTracks.isEmpty()?reportFormat(af):AudioDiagnostics.reportField(audioTracks);
        String error=!lastPlayerError.isEmpty()?lastPlayerError:AudioDiagnostics.errorField(audioTracks,audioErrors);
        PlaybackReport snapshot=new PlaybackReport(kind,contentId,episodeId,player.getCurrentPosition(),android.os.Build.VERSION.SDK_INT,
            android.os.Build.MANUFACTURER+" "+android.os.Build.MODEL,reportFormat(vf),audio,error,audioDetail());
        return snapshot;
    }
    /**
     * Sent quietly, once per title and problem, when playback fails or a title has no playable sound, so the
     * panel shows what broke without the customer reporting it. The panel marks it "sent automatically",
     * keeps it out of the customer's "resolved" notices, and merges it with the customer's own report.
     */
    private void autoReport(int issue,String tried){
        if(player==null||autoReported.contains(issue)||!reportable())return;
        String endpoint=ReportsApi.url(this);String[] account=AccountStore.read(this);if(account==null)return;
        final org.json.JSONObject payload;
        try{payload=reportSnapshot().payload(issue,true,tried);}catch(Exception e){return;}
        autoReported.add(issue);
        if(BuildConfig.DEMO)android.util.Log.i("FlixTownQA","auto_report "+PlaybackReport.ISSUES[issue]+(tried.isEmpty()?"":" "+tried));
        Api.IO.execute(()->ReportsApi.submit(endpoint,account,payload));
    }
    private static String reportFormat(Format f){
        if(f==null)return "";
        return (f.sampleMimeType==null?"":f.sampleMimeType)+(f.width>0?" "+f.width+"x"+f.height:"")+(f.channelCount>0?" "+f.channelCount+"ch":"");
    }
    private void showReportIssues(PlaybackReport snapshot){
        Dialog picker=Ui.picker(this,"Report a problem",PlaybackReport.LABELS,-1,issue->confirmReport(snapshot,issue));
        dialog=picker;
        picker.setOnDismissListener(d->handler.post(()->{if(dialog==picker){dialog=null;finishReporting();}}));
    }
    private void confirmReport(PlaybackReport snapshot,int issue){
        dialog=null;
        Dialog confirmation=Ui.dialog(this,"Send report?",PlaybackReport.LABELS[issue]+"\nTitle, playback time and basic device details will be included.",
            new String[]{"Send report","Cancel"},0,i->{dialog=null;if(i==0)sendReport(snapshot,issue);else finishReporting();},null);
        dialog=confirmation;
        confirmation.setOnDismissListener(d->handler.post(()->{if(dialog==confirmation){dialog=null;finishReporting();}}));
    }
    private void sendReport(PlaybackReport snapshot,int issue){
        String endpoint=ReportsApi.url(this);String[] account=AccountStore.read(this);
        final org.json.JSONObject payload;
        try{payload=snapshot.payload(issue);}catch(Exception e){finishReporting();return;}
        // No automatic retry and no title-specific report data saved to disk. A manual retry uses the same UUID.
        Dialog waiting=Ui.message(this,"Sending report…","Please wait.");dialog=waiting;
        waiting.setOnDismissListener(d->handler.post(()->{if(dialog==waiting){dialog=null;finishReporting();}}));
        Api.IO.execute(()->{
            ReportsApi.Reply result=ReportsApi.submit(endpoint,account,payload);
            runOnUiThread(()->{
                if(stopping||isFinishing()||isDestroyed()||!reporting||dialog!=waiting)return;
                dialog=null;waiting.dismiss();
                Dialog answer=Ui.dialog(this,result.ok?"Thank you":"Report not sent",result.message,
                    result.ok?new String[]{"Back to video"}:new String[]{"Try again","Back to video"},0,
                    i->{dialog=null;if(!result.ok&&i==0)sendReport(snapshot,issue);else finishReporting();},null);
                dialog=answer;
                answer.setOnDismissListener(d->handler.post(()->{if(dialog==answer){dialog=null;finishReporting();}}));
            });
        });
    }
    private void finishReporting(){
        if(!reporting)return;
        reporting=false;
        if(stopping||isFinishing()||player==null||player!=reportPlayer)return;
        if(reportFromError||player.getPlayerError()!=null){showPlaybackError();return;}
        if(reportEnded){
            ended=true;finishProgress();
            if(canAutoplayNext())playNext();else finish();
            return;
        }
        if(reportWasPlaying)player.play();
        showControls(reportButton!=null?reportButton:playButton);
    }

    /* ---------------- Keys ---------------- */

    @Override public boolean dispatchKeyEvent(KeyEvent event){
        int key=event.getKeyCode();
        if(skipIntro!=null&&skipIntro.getVisibility()==View.VISIBLE&&dialog==null&&card.getVisibility()!=View.VISIBLE){
            if(skipIntro.hasFocus()){
                if(key==KeyEvent.KEYCODE_BACK||key==KeyEvent.KEYCODE_DPAD_DOWN){if(event.getAction()==KeyEvent.ACTION_DOWN)showControls(playButton);return true;}
                if(key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_LEFT||key==KeyEvent.KEYCODE_DPAD_RIGHT){if(event.getAction()==KeyEvent.ACTION_DOWN)showControls(playButton);return true;}
                if(Ui.isSelect(key))return super.dispatchKeyEvent(event);
            }else if(key==KeyEvent.KEYCODE_DPAD_UP&&event.getAction()==KeyEvent.ACTION_DOWN){skipIntro.requestFocus();return true;}
        }
        if(player==null || dialog!=null)return super.dispatchKeyEvent(event);
        if(key==KeyEvent.KEYCODE_BACK){
            if(event.getAction()!=KeyEvent.ACTION_DOWN || event.getRepeatCount()>0)return true;
            if(loadingEpisodes){episodeLoadGeneration++;loadingEpisodes=false;}
            if(card.getVisibility()==View.VISIBLE){
                if(cardForNext){nextCanceled=true;hideCard();return true;}
                finish();return true;           // Back on Continue/Start over or an error leaves playback
            }
            if(pendingSeek>=0){clearPendingSeek();updateProgressUi();return true;}   // Back first cancels a pending seek
            if(controlsVisible()){hideNow();return true;}
            finish();return true;
        }
        if(event.getAction()!=KeyEvent.ACTION_DOWN)return super.dispatchKeyEvent(event);
        if(card.getVisibility()==View.VISIBLE)return super.dispatchKeyEvent(event);
        switch(key){
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:togglePlay();showControls(null);return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY:player.play();showControls(null);return true;
            case KeyEvent.KEYCODE_MEDIA_PAUSE:player.pause();showControls(null);return true;
            case KeyEvent.KEYCODE_MEDIA_NEXT:case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
                if(episodeNavigation!=null){if(event.getRepeatCount()==0)navigateEpisode(key==KeyEvent.KEYCODE_MEDIA_NEXT?1:-1,true);return true;}
                return super.dispatchKeyEvent(event);
            case KeyEvent.KEYCODE_MEDIA_REWIND:seekBy(-1,event);return true;
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:seekBy(1,event);return true;
        }
        if(!controlsVisible()){
            if(Ui.isSelect(key)){togglePlay();if(!player.getPlayWhenReady())showControls(null);return true;}
            if(key==KeyEvent.KEYCODE_DPAD_LEFT){seekBy(-1,event);return true;}
            if(key==KeyEvent.KEYCODE_DPAD_RIGHT){seekBy(1,event);return true;}
            if(key==KeyEvent.KEYCODE_DPAD_UP || key==KeyEvent.KEYCODE_DPAD_DOWN){showControls(playButton);return true;}
            return super.dispatchKeyEvent(event);
        }
        // Overlay visible: every key keeps it up; D-pad moves between the controls and the progress line.
        scheduleHide();
        View focus=getCurrentFocus();
        boolean onRow=focus!=null && focus.getParent()==playButton.getParent();
        if(key==KeyEvent.KEYCODE_DPAD_UP && onRow){optionsButton.requestFocus();return true;}
        if(key==KeyEvent.KEYCODE_DPAD_DOWN && focus==optionsButton){playButton.requestFocus();return true;}
        if(focus==optionsButton && (key==KeyEvent.KEYCODE_DPAD_LEFT || key==KeyEvent.KEYCODE_DPAD_RIGHT || key==KeyEvent.KEYCODE_DPAD_UP))return true;
        if(key==KeyEvent.KEYCODE_DPAD_DOWN && onRow){progressLine.requestFocus();return true;}
        if(key==KeyEvent.KEYCODE_DPAD_UP && focus==progressLine){playButton.requestFocus();return true;}
        if((key==KeyEvent.KEYCODE_DPAD_UP && onRow) || (key==KeyEvent.KEYCODE_DPAD_DOWN && focus==progressLine))return true;
        if(focus==root){playButton.requestFocus();return true;}
        return super.dispatchKeyEvent(event);
    }

    /** Secondary features live off the main row, with one predictable D-pad route. */
    private void choose(String title,String[] labels,int selected,Ui.Choice action){
        handler.removeCallbacks(hideControls);
        Dialog opened=Ui.picker(this,title,labels,selected,i->{dialog=null;action.select(i);if(dialog==null){continueAfterMenu();showControls(optionsButton);}});dialog=opened;
        opened.setOnDismissListener(d->{if(dialog==opened){dialog=null;continueAfterMenu();showControls(optionsButton);}});
    }
    private WatchCoverage watchCoverage;
    private String coverageEpisode="";
    private long coverageDuration;
    private boolean autoWatchedSuppressed;
    private void observeViewing(){
        if(player==null||!"series".equals(kind)||contentId==null||contentId.isEmpty()||episodeId==null||episodeId.isEmpty())return;
        if(Api.prefs(this).getBoolean(watchedKey(),false)){watchCoverage=null;return;}
        long duration=player.getDuration();if(duration<=0||duration==C.TIME_UNSET)return;
        if(watchCoverage==null||!episodeId.equals(coverageEpisode)||duration!=coverageDuration){
            if(!episodeId.equals(coverageEpisode))autoWatchedSuppressed=false;
            coverageEpisode=episodeId;coverageDuration=duration;
            watchCoverage=new WatchCoverage(duration,Api.prefs(this).getString("watched_coverage_"+watchedKey(),""));
        }
        watchCoverage.sample(player.getCurrentPosition(),android.os.SystemClock.elapsedRealtime(),player.isPlaying(),player.getPlaybackParameters().speed);
    }
    private void saveViewing(long position){
        if(watchCoverage==null||!"series".equals(kind)||!episodeId.equals(coverageEpisode))return;
        android.content.SharedPreferences.Editor edit=Api.prefs(this).edit();
        if(!autoWatchedSuppressed){
            if(watchCoverage.complete(position))edit.putBoolean(watchedKey(),true).remove("watched_coverage_"+watchedKey());
            else edit.putString("watched_coverage_"+watchedKey(),watchCoverage.encode());
        }
        edit.apply();
    }
    private String watchedKey(){return ViewerOptions.watchedKey(kind,contentId,episodeId);}
    private void showOptions(){
        if(player==null||reporting||dialog!=null)return;
        List<String> names=new ArrayList<>();
        if(episodeNavigation!=null)names.add("Episodes");
        names.add("Go to time");names.add("Playback info");names.add("Playback speed");names.add("Subtitle size");names.add("Subtitle appearance");
        boolean canMark=("movie".equals(kind)||episodeNavigation!=null)&&contentId!=null&&!contentId.isEmpty();
        if(canMark)names.add(Api.prefs(this).getBoolean(watchedKey(),false)?"Mark as unwatched":"Mark as watched");
        choose("Player options",names.toArray(new String[0]),0,i->{String name=names.get(i);
            if(name.equals("Episodes"))showEpisodes();
            else if(name.equals("Go to time"))handler.post(this::goToTime);
            else if(name.equals("Playback info"))handler.post(this::showPlaybackInfo);
            else if(name.equals("Playback speed"))choose("Playback speed",new String[]{"0.75×","1× (Normal)","1.25×","1.5×"},ViewerOptions.index(player.getPlaybackParameters().speed,ViewerOptions.SPEEDS),n->{
                if(player==null)return;float speed=ViewerOptions.SPEEDS[n];player.setPlaybackSpeed(speed);Api.prefs(this).edit().putFloat(ViewerOptions.SPEED,speed).apply();});
            else if(name.equals("Subtitle size"))choose("Subtitle size",new String[]{"Small","Normal","Large","Extra large"},ViewerOptions.index(Api.prefs(this).getFloat(ViewerOptions.SIZE,1f),ViewerOptions.SIZES),n->{Api.prefs(this).edit().putFloat(ViewerOptions.SIZE,ViewerOptions.SIZES[n]).apply();applySubtitleAppearance();});
            else if(name.equals("Subtitle appearance"))choose("Subtitle appearance",new String[]{"Original track style","White with outline","White on black","Yellow with outline"},Math.max(0,Math.min(3,Api.prefs(this).getInt(ViewerOptions.STYLE,0))),n->{Api.prefs(this).edit().putInt(ViewerOptions.STYLE,n).apply();applySubtitleAppearance();});
            else {boolean watched=!Api.prefs(this).getBoolean(watchedKey(),false);Api.prefs(this).edit().putBoolean(watchedKey(),watched).remove("watched_coverage_"+watchedKey()).apply();coverageEpisode=episodeId;watchCoverage=null;autoWatchedSuppressed=!watched;flash(watched?"Marked as watched":"Marked as unwatched");}
        });
    }
    private void showEpisodes(){
        if(episodeNavigation==null||loadingEpisodes)return;
        if(episodeCatalog!=null){showEpisodeSeasons();return;}
        loadingEpisodes=true;final int loadToken=++episodeLoadGeneration;flash("Loading episodes…");
        Api.IO.execute(()->{org.json.JSONObject data=null;
            try{data=Api.get(Api.xtream(this,"get_series_info","&series_id="+Api.enc(contentId))).optJSONObject("episodes");}catch(Exception ignored){}
            final org.json.JSONObject loaded=data;
            runOnUiThread(()->{if(loadToken!=episodeLoadGeneration)return;loadingEpisodes=false;if(stopping||isFinishing()||isDestroyed())return;
                if(reporting||dialog!=null){episodeCatalog=loaded;return;}
                if(loaded==null){flash("Unable to load all episodes. Showing the loaded episodes.");showLoadedEpisodes();return;}
                episodeCatalog=loaded;showEpisodeSeasons();});});
    }
    private void showLoadedEpisodes(){
        String[] ids=episodeNavigation.ids(),labels=episodeNavigation.labels();
        for(int i=0;i<labels.length;i++){if(labels[i].isEmpty())labels[i]="Episode "+(i+1);
            if(Api.prefs(this).getBoolean(ViewerOptions.watchedKey("series",contentId,ids[i]),false))labels[i]+=" · Watched";}
        choose("Loaded episodes",labels,episodeNavigation.index(),n->navigateToEpisode(n,true,n<episodeNavigation.index()?-1:1));
    }
    private void showEpisodeSeasons(){
        List<Integer> seasons=new ArrayList<>();
        for(java.util.Iterator<String> it=episodeCatalog.keys();it.hasNext();){String key=it.next();try{int n=Integer.parseInt(key);
            org.json.JSONArray a=episodeCatalog.optJSONArray(key);if(n>0&&a!=null&&a.length()>0)seasons.add(n);}catch(NumberFormatException ignored){}}
        java.util.Collections.sort(seasons);if(seasons.isEmpty()){showLoadedEpisodes();return;}
        String[] names=new String[seasons.size()];int selected=0;
        for(int i=0;i<names.length;i++){names[i]="Season "+seasons.get(i);org.json.JSONArray a=episodeCatalog.optJSONArray(""+seasons.get(i));
            for(int j=0;j<a.length();j++){org.json.JSONObject ep=a.optJSONObject(j);if(ep!=null&&episodeId.equals(ep.optString("id")))selected=i;}}
        choose("Select season",names,selected,n->showCatalogSeason(seasons,seasons.get(n)));
    }
    private void showCatalogSeason(List<Integer> seasons,int season){
        List<EpisodeNavigation.Episode> all=new ArrayList<>();List<Integer> targets=new ArrayList<>();List<String> names=new ArrayList<>();int selected=0;
        for(int sn:seasons){org.json.JSONArray a=episodeCatalog.optJSONArray(""+sn);for(int j=0;j<a.length();j++){
            org.json.JSONObject ep=a.optJSONObject(j);if(ep==null||ep.optString("id").isEmpty())continue;
            String id=ep.optString("id"),ext=ep.optString("container_extension","");org.json.JSONObject info=ep.optJSONObject("info");if(ext.isEmpty())ext=info==null?"mp4":info.optString("container_extension","mp4");String label="S"+sn+" · E"+ep.optInt("episode_num",j+1)+"  "+ep.optString("title","");
            if(sn==season){if(id.equals(episodeId))selected=names.size();targets.add(all.size());
                names.add(label+(Api.prefs(this).getBoolean(ViewerOptions.watchedKey("series",contentId,id),false)?" · Watched":""));}
            all.add(new EpisodeNavigation.Episode(id,ext,label));}}
        if(names.isEmpty()){flash("No playable episodes in this season");return;}
        choose("Season "+season,names.toArray(new String[0]),selected,n->{int target=targets.get(n);EpisodeNavigation.Episode ep=all.get(target);
            if(ep.id.equals(episodeId))return;
            int first=Math.max(0,target-MAX_QUEUE),last=Math.min(all.size(),target+MAX_QUEUE+1),count=last-first;
            String[] ids=new String[count],exts=new String[count],labels=new String[count];
            for(int i=0;i<count;i++){EpisodeNavigation.Episode e=all.get(first+i);ids[i]=e.id;exts[i]=e.extension;labels[i]=e.label;}
            EpisodeNavigation fresh=new EpisodeNavigation(ids,exts,labels,target-first,last==all.size());
            switchEpisode(ep,true,1,()->episodeNavigation=fresh);
        });
    }
    private void applySubtitleAppearance(){if(subtitles!=null)subtitles.style(this::applySubtitleAppearance);}
    private void applySubtitleAppearance(androidx.media3.ui.SubtitleView subs){
        float size=ViewerOptions.size(Api.prefs(this).getFloat(ViewerOptions.SIZE,1f));
        // Sized from the whole layer height, so raising the bottom inset above the controls never shrinks the text;
        // the factor keeps the size it had when it was measured inside the normal insets.
        subs.setFractionalTextSize(androidx.media3.ui.SubtitleView.DEFAULT_TEXT_SIZE_FRACTION*size*SubtitlePlacement.TEXT_HEIGHT,true);
        subs.setApplyEmbeddedFontSizes(size==1f);
        int style=Api.prefs(this).getInt(ViewerOptions.STYLE,0);subs.setApplyEmbeddedStyles(style==0);
        if(style==0){subs.setStyle(androidx.media3.ui.CaptionStyleCompat.DEFAULT);return;}
        subs.setStyle(new androidx.media3.ui.CaptionStyleCompat(style==3?0xFFFFFF00:0xFFFFFFFF,style==2?0xCC000000:0x00000000,0x00000000,
            style==2?androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_NONE:androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_OUTLINE,0xFF000000,null));
    }

    /* ---------------- Audio and subtitles ---------------- */

    /**
     * Settings › Preferred audio language, Subtitles and Subtitle language. They only set
     * preferences: a stream without that language plays its default track, and choices made in
     * the player's Audio and Subtitles menus still override them for the current video.
     */
    static void applyPreferences(android.content.Context c,ExoPlayer player){
        android.content.SharedPreferences p=Api.prefs(c);
        TrackSelectionParameters.Builder b=player.getTrackSelectionParameters().buildUpon();
        String audio=p.getString(SettingsPage.AUDIO_LANGUAGE,"");
        b.setPreferredAudioLanguage(audio.isEmpty()?null:audio);
        if(p.getBoolean(SettingsPage.SUBTITLES_ON,false)){
            String text=p.getString(SettingsPage.SUBTITLE_LANGUAGE,"");
            if(text.isEmpty())text=Locale.getDefault().getLanguage();
            b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT,false).setPreferredTextLanguage(text)
                .setSelectUndeterminedTextLanguage(true).setIgnoredTextSelectionFlags(0);
        }else{
            // Off: no subtitles unless the stream marks them forced (for example, foreign-language lines).
            b.setPreferredTextLanguage(null).setSelectUndeterminedTextLanguage(false)
                .setIgnoredTextSelectionFlags(C.SELECTION_FLAG_DEFAULT);
        }
        player.setTrackSelectionParameters(b.build());
    }

    /** The Audio & Subtitles menu: both lists side by side; choosing a row applies it and closes the menu. */
    private void showTracks(){
        if(player==null)return;
        Ui.TrackColumn audio=trackColumn(C.TRACK_TYPE_AUDIO),subtitles=trackColumn(C.TRACK_TYPE_TEXT);
        if(subtitles.names.length==1){
            if(externalLoading)subtitles.footer="Looking for more subtitles\u2026 open this menu again in a moment.";
            else if(externalUnavailable){subtitles.footer="Online subtitles couldn't be loaded. Open this menu again to retry.";loadExternalSubtitles();}
            else subtitles.footer="This video has no subtitles.";
        } else subtitles.footer="Size and style: Options \u203a Subtitle size or Subtitle appearance";
        handler.removeCallbacks(hideControls);
        dialog=Ui.tracksMenu(this,audio,subtitles,false);
        dialog.setOnDismissListener(d->{dialog=null;continueAfterMenu();scheduleHide();});
    }
    private Ui.TrackColumn trackColumn(int type){
        List<Tracks.Group> groups=new ArrayList<>();
        List<Integer> indexes=new ArrayList<>();
        List<String> labels=new ArrayList<>();
        int selected=0;boolean anySelected=false;
        if(type==C.TRACK_TYPE_TEXT){labels.add("Off");groups.add(null);indexes.add(-1);}
        int number=0;
        for(Tracks.Group group:player.getCurrentTracks().getGroups()){
            if(group.getType()!=type)continue;
            for(int i=0;i<group.length;i++){
                number++;
                Format f=group.getTrackFormat(i);
                if(type==C.TRACK_TYPE_TEXT&&f.id!=null&&f.id.startsWith(ExternalSubtitles.ID_PREFIX)){
                    // An attached sidecar the player picked by itself (subtitles on, preferred language): show it as chosen.
                    if(group.isTrackSelected(i)&&selectedExternal==null){String name=f.id.substring(ExternalSubtitles.ID_PREFIX.length());
                        for(ExternalSubtitles.Track t:externalTracks)if(t.name.equals(name))selectedExternal=t;}
                    continue;
                }
                String label=trackLabel(f,type,number);
                if(!group.isTrackSupported(i))label+=" — not supported on this TV";
                else if(group.isTrackSelected(i) && !anySelected){selected=labels.size();anySelected=true;}
                labels.add(label);groups.add(group);indexes.add(i);
            }
        }
        final List<ExternalSubtitles.Track> listedExternal=new ArrayList<>();
        for(int i=0;i<labels.size();i++)listedExternal.add(null);
        if(type==C.TRACK_TYPE_TEXT){
            for(ExternalSubtitles.Track track:externalTracks){
                if(selectedExternal!=null&&selectedExternal.name.equals(track.name)&&!player.getTrackSelectionParameters().disabledTrackTypes.contains(C.TRACK_TYPE_TEXT))selected=labels.size();
                labels.add(track.label());groups.add(null);indexes.add(-2);listedExternal.add(track);
            }
        }
        if(BuildConfig.DEMO)android.util.Log.i("FlixTownQA","tracks type="+type+" count="+labels.size()+" "+labels);
        if(labels.isEmpty()){labels.add("Default");groups.add(null);indexes.add(-3);listedExternal.add(null);}
        // Each row shows the language (large) and plain details (small); the one-line labels stay for logic and QA.
        String[] all=labels.toArray(new String[0]),names=new String[all.length],details=new String[all.length];boolean[] playable=new boolean[all.length];
        for(int i=0;i<all.length;i++){String[] parts=TrackText.trackParts(all[i]);names[i]=parts[0];details[i]=parts[1];playable[i]=!all[i].contains("not supported");}
        if(type==C.TRACK_TYPE_TEXT)details[0]="";
        return new Ui.TrackColumn(type==C.TRACK_TYPE_TEXT?"Subtitles":"Audio",names,details,playable,selected,all,index->{
            if(player==null||indexes.get(index)==-3)return;
            ExternalSubtitles.Track external=listedExternal.get(index);
            if(external!=null){selectExternalSubtitle(external);return;}
            if(type==C.TRACK_TYPE_TEXT){selectExternalPending=false;selectedExternal=null;}
            Tracks.Group group=groups.get(index);
            if(group!=null && !group.isTrackSupported(indexes.get(index))){
                flash("That audio format can't be played on this TV");return;}
            TrackSelectionParameters.Builder builder=player.getTrackSelectionParameters().buildUpon().clearOverridesOfType(type);
            if(group==null){builder.setTrackTypeDisabled(type,true);}
            else {
                builder.setTrackTypeDisabled(type,false);
                builder.addOverride(new TrackSelectionOverride(group.getMediaTrackGroup(),indexes.get(index)));
            }
            if(type==C.TRACK_TYPE_TEXT){
                android.content.SharedPreferences.Editor pref=Api.prefs(this).edit().putBoolean(SettingsPage.SUBTITLES_ON,group!=null);
                if(group!=null){String language=group.getTrackFormat(indexes.get(index)).language;
                    if(language!=null&&!language.isEmpty()&&!"und".equals(language)){pref.putString(SettingsPage.SUBTITLE_LANGUAGE,language);builder.setPreferredTextLanguage(language);}}
                pref.apply();
            }
            player.setTrackSelectionParameters(builder.build());
        });
    }
    /** Shows the current choice next to the Audio and Subtitles buttons. */
    private void updateTrackLabels(){
        if(player==null)return;
        String audio=null,text=null;
        for(Tracks.Group group:player.getCurrentTracks().getGroups())for(int i=0;i<group.length;i++){
            if(!group.isTrackSelected(i))continue;
            Format f=group.getTrackFormat(i);
            if(group.getType()==C.TRACK_TYPE_AUDIO && audio==null)audio=shortLanguage(f);
            if(group.getType()==C.TRACK_TYPE_TEXT && text==null)text=shortLanguage(f);
        }
        audioLabel.setText(audio==null?"Audio":"Audio · "+audio);
        subtitleLabel.setText("Subtitles · "+(text==null?"Off":text));
    }
    /* ---------------- Audio diagnostics ---------------- */

    private void resetAudioDiagnostics(){audioTracks=new ArrayList<>();audioDecoder="";audioOutput="";audioErrors=new ArrayList<>();audioNoticeShown=false;pendingAudioNotice=null;}
    /** Every audio track with its support on this TV, after each track change (selection is Media3's, unchanged). */
    @androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
    private void collectAudio(Tracks tracks){
        List<AudioDiagnostics.Track> list=new ArrayList<>();
        for(Tracks.Group g:tracks.getGroups()){if(g.getType()!=C.TRACK_TYPE_AUDIO)continue;
            for(int i=0;i<g.length;i++){Format f=g.getTrackFormat(i);
                list.add(new AudioDiagnostics.Track(f.sampleMimeType,f.codecs,f.language,f.channelCount==Format.NO_VALUE?0:f.channelCount,
                    f.sampleRate==Format.NO_VALUE?0:f.sampleRate,g.getTrackSupport(i),g.isTrackSelected(i)));}}
        if(list.isEmpty())return;   // between titles
        audioTracks=list;
        if(BuildConfig.DEMO)android.util.Log.i("FlixTownQA","audio "+audioDetail());
        if(audioNoticeShown)return;
        if(AudioDiagnostics.nonePlayable(list)){audioNoticeShown=true;autoReport(PlaybackReport.NO_AUDIO,"");
            audioNotice("No sound: this title's audio ("+AudioDiagnostics.friendly(list.get(0))+(list.size()>1?" and "+(list.size()-1)+" more":"")
                +") can't be played on this TV or its current sound setup.");return;}
        AudioDiagnostics.Track chosen=AudioDiagnostics.selected(list);
        String preferred=Api.prefs(this).getString(SettingsPage.AUDIO_LANGUAGE,"");
        if(chosen==null||preferred.isEmpty()||manualAudioChoice()||sameLanguage(chosen.language,preferred))return;
        // The preferred language exists but this TV can't play it: Media3 picked a playable track instead. Say so once.
        for(AudioDiagnostics.Track t:list)if(!t.playable()&&sameLanguage(t.language,preferred)){audioNoticeShown=true;
            audioNotice(languageName(preferred)+" audio ("+AudioDiagnostics.friendly(t)+") can't be played on this TV; playing "
                +languageName(chosen.language)+" ("+AudioDiagnostics.friendly(chosen)+") instead.");return;}
    }
    private boolean manualAudioChoice(){
        if(player==null)return false;
        for(TrackSelectionOverride o:player.getTrackSelectionParameters().overrides.values())if(o.getType()==C.TRACK_TYPE_AUDIO)return true;
        return false;
    }
    private static boolean sameLanguage(String a,String b){
        if(a==null||b==null||a.isEmpty()||b.isEmpty())return false;
        try{return new Locale(a).getISO3Language().equalsIgnoreCase(new Locale(b).getISO3Language());}
        catch(java.util.MissingResourceException e){return a.equalsIgnoreCase(b);}
    }
    private static String languageName(String code){
        if(code==null||code.isEmpty()||"und".equals(code))return "Unknown-language";
        String n=new Locale(code).getDisplayLanguage(Locale.US);return n.isEmpty()?code:n;
    }
    /** Shown on the controls' status line for a few seconds (or right after the card on screen closes). */
    private void audioNotice(String text){
        if(BuildConfig.DEMO)android.util.Log.i("FlixTownQA","audio_notice "+text);
        if(card.getVisibility()==View.VISIBLE){pendingAudioNotice=text;return;}
        showControls(null);flash(text);handler.removeCallbacks(hideControls);handler.postDelayed(hideControls,8000);
    }
    private String audioDetail(){return AudioDiagnostics.detail(audioTracks,audioDecoder,audioOutput,audioDevice(),audioErrors);}
    /** Decoder, output and audio-error events (Media3 analytics): what actually happened to the sound. */
    @androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
    private void listenToAudio(ExoPlayer p){
        p.addAnalyticsListener(new androidx.media3.exoplayer.analytics.AnalyticsListener(){
            @Override public void onAudioDecoderInitialized(EventTime t,String name,long initializedMs,long durationMs){audioDecoder=name;audioLog();}
            @Override public void onAudioTrackInitialized(EventTime t,androidx.media3.exoplayer.audio.AudioSink.AudioTrackConfig c){
                audioOutput=encodingName(c.encoding)+" "+Integer.bitCount(c.channelConfig)+"ch "+c.sampleRate/1000+"k"
                    +(c.encoding==C.ENCODING_PCM_16BIT||c.encoding==C.ENCODING_PCM_FLOAT||c.encoding==C.ENCODING_PCM_24BIT?" decoded":" passthrough")
                    +(c.tunneling?" tunneled":"")+(c.offload?" offload":"");audioLog();}
            @Override public void onAudioSinkError(EventTime t,Exception e){audioError(AudioDiagnostics.errorName("sink",e));}
            @Override public void onAudioCodecError(EventTime t,Exception e){audioError(AudioDiagnostics.errorName("codec",e));}
            @Override public void onAudioUnderrun(EventTime t,int bufferSize,long bufferSizeMs,long sinceLastFeedMs){audioError("underrun");}
        });
    }
    private void audioError(String name){audioErrors=AudioDiagnostics.keepLast(audioErrors,name,4);audioLog();}
    private void audioLog(){if(BuildConfig.DEMO&&!audioTracks.isEmpty())android.util.Log.i("FlixTownQA","audio "+audioDetail());}
    private static String encodingName(int e){
        switch(e){
            case C.ENCODING_PCM_16BIT:return "pcm16";case C.ENCODING_PCM_24BIT:return "pcm24";case C.ENCODING_PCM_FLOAT:return "pcm-float";
            case C.ENCODING_AC3:return "ac3";case C.ENCODING_E_AC3:return "eac3";case C.ENCODING_E_AC3_JOC:return "eac3-joc";
            case C.ENCODING_AC4:return "ac4";case C.ENCODING_DTS:return "dts";case C.ENCODING_DTS_HD:return "dts-hd";
            case C.ENCODING_DOLBY_TRUEHD:return "truehd";default:return "encoding"+e;
        }
    }
    /** This TV's audio: formats it accepts as passthrough (from the connected TV / receiver), outputs, and decoders for this title. */
    @androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
    private String audioDevice(){
        StringBuilder b=new StringBuilder();
        if(audioDevice==null){
            StringBuilder d=new StringBuilder("pass=");
            try{androidx.media3.exoplayer.audio.AudioCapabilities caps=androidx.media3.exoplayer.audio.AudioCapabilities.getCapabilities(
                    this,androidx.media3.common.AudioAttributes.DEFAULT,null);
                int[] enc={C.ENCODING_AC3,C.ENCODING_E_AC3,C.ENCODING_E_AC3_JOC,C.ENCODING_AC4,C.ENCODING_DTS,C.ENCODING_DTS_HD,C.ENCODING_DOLBY_TRUEHD};
                int n=0;for(int e:enc)if(caps.supportsEncoding(e)){d.append(n++>0?"+":"").append(encodingName(e));}
                if(n==0)d.append("none");d.append(" max").append(caps.getMaxChannelCount()).append("ch");
            }catch(Throwable t){d.append("?");}
            d.append(" out=");
            try{android.media.AudioManager am=(android.media.AudioManager)getSystemService(AUDIO_SERVICE);
                java.util.LinkedHashSet<String> types=new java.util.LinkedHashSet<>();
                for(android.media.AudioDeviceInfo i:am.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS))types.add(outputName(i.getType()));
                d.append(types.isEmpty()?"none":AudioDiagnostics.join("+",types));
            }catch(Throwable t){d.append("?");}
            audioDevice=d.toString();
        }
        b.append(audioDevice);
        java.util.LinkedHashSet<String> mimes=new java.util.LinkedHashSet<>();for(AudioDiagnostics.Track t:audioTracks)if(!t.mime.isEmpty())mimes.add(t.mime);
        for(String m:mimes)b.append(" dec[").append(AudioDiagnostics.codec(m,"")).append("]=").append(decoders(m));
        return b.toString();
    }
    private final java.util.Map<String,String> decoderNames=new java.util.HashMap<>();
    private String decoders(String mime){
        String known=decoderNames.get(mime);if(known!=null)return known;
        List<String> names=new ArrayList<>();
        try{for(android.media.MediaCodecInfo info:new android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).getCodecInfos()){
                if(info.isEncoder())continue;for(String type:info.getSupportedTypes())if(type.equalsIgnoreCase(mime)){names.add(info.getName());break;}}
        }catch(Throwable ignored){}
        String v=names.isEmpty()?"none":AudioDiagnostics.join("+",names);decoderNames.put(mime,v);return v;
    }
    private static String outputName(int type){
        switch(type){
            case android.media.AudioDeviceInfo.TYPE_HDMI:return "hdmi";case android.media.AudioDeviceInfo.TYPE_HDMI_ARC:return "hdmi-arc";
            case 29:return "hdmi-earc";case android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP:return "bluetooth";
            case android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER:return "speaker";case android.media.AudioDeviceInfo.TYPE_USB_DEVICE:return "usb";
            case android.media.AudioDeviceInfo.TYPE_USB_HEADSET:return "usb-headset";case android.media.AudioDeviceInfo.TYPE_LINE_ANALOG:return "analog";
            case android.media.AudioDeviceInfo.TYPE_LINE_DIGITAL:return "spdif";case android.media.AudioDeviceInfo.TYPE_TELEPHONY:return "telephony";
            default:return "type"+type;
        }
    }
    /** Options › Playback info: what this TV does with this title's sound (for support calls and testing). */
    private void showPlaybackInfo(){
        if(player==null||dialog!=null)return;
        StringBuilder m=new StringBuilder("Audio tracks:\n");
        if(audioTracks.isEmpty())m.append("  none found in this stream\n");
        for(AudioDiagnostics.Track t:audioTracks){
            String lang=t.language.isEmpty()||"und".equals(t.language)?"":" · "+languageName(t.language);
            m.append("  • ").append(AudioDiagnostics.friendly(t)).append(lang).append(t.sampleRate>0?" · "+t.sampleRate/1000+" kHz":"")
             .append(t.selected?" · playing":t.playable()?" · available":" · can't be played on this TV").append('\n');}
        m.append("Decoder: ").append(audioDecoder.isEmpty()?"none":audioDecoder).append('\n');
        m.append("Sound output: ").append(audioOutput.isEmpty()?"none":audioOutput).append('\n');
        m.append("This TV: ").append(audioDevice()).append('\n');
        m.append("Audio problems: ").append(audioErrors.isEmpty()?"none":AudioDiagnostics.join(", ",audioErrors)).append('\n');
        Format vf=player.getVideoFormat();m.append("Video: ").append(vf==null?"none":reportFormat(vf));
        handler.removeCallbacks(hideControls);
        Dialog info=Ui.dialog(this,"Playback info",m.toString(),new String[]{"Close"},0,i->{},null);dialog=info;
        info.setOnDismissListener(d->{if(dialog==info)dialog=null;scheduleHide();});
        if(BuildConfig.DEMO)android.util.Log.i("FlixTownQA","playback_info "+m.toString().replace('\n','|'));
    }
    private static String shortLanguage(Format f){
        if(f.language!=null && !f.language.isEmpty() && !"und".equals(f.language)){
            String code=TrackText.languageCode(f.language);return code.isEmpty()?f.language:code;}
        return "On";
    }
    private static String trackLabel(Format f,int type,int number){
        String language=TrackText.languageLabel(f.language);
        // Prefer the language; add the stream's own label only when it says something more (e.g. "Commentary").
        boolean usefulLabel=f.label!=null && !f.label.isEmpty() && !f.label.matches("(?i)(stream|track|audio|sub(title)?s?)[ _-]?\\d*") && !f.label.equalsIgnoreCase(language);
        String name=!language.isEmpty()?(usefulLabel?language+" ("+f.label+")":language):usefulLabel?f.label:(type==C.TRACK_TYPE_TEXT?"Subtitle ":"Track ")+number;
        StringBuilder out=new StringBuilder(name);
        if(type==C.TRACK_TYPE_AUDIO){
            int ch=f.channelCount;
            if(ch==1)out.append(" · Mono");else if(ch==2)out.append(" · Stereo");else if(ch==6)out.append(" · 5.1");else if(ch==8)out.append(" · 7.1");else if(ch>0)out.append(" · ").append(ch).append(" ch");
            String codec=codecName(f.sampleMimeType);if(!codec.isEmpty())out.append(" · ").append(codec);
        }else if(type==C.TRACK_TYPE_TEXT && (f.selectionFlags&C.SELECTION_FLAG_FORCED)!=0)out.append(" (forced)");
        return out.toString();
    }
    private static String codecName(String mime){
        if(mime==null)return "";
        switch(mime){
            case "audio/mp4a-latm":return "AAC";
            case "audio/ac3":return "Dolby Digital";
            case "audio/eac3":case "audio/eac3-joc":return "Dolby Digital Plus";
            case "audio/true-hd":return "Dolby TrueHD";
            case "audio/vnd.dts":case "audio/vnd.dts.hd":return "DTS";
            case "audio/mpeg":return "MP3";
            case "audio/opus":return "Opus";
            default:return "";
        }
    }

    /* ---------------- Progress and next episode ---------------- */

    private final Runnable progress=new Runnable(){@Override public void run(){
        if(player==null)return;
        qaState();observeViewing();updateIntroButton();
        long duration=player.getDuration(),current=player.getCurrentPosition();
        if(player.isPlaying() && current>=15000 && current/5000!=lastSavedAt/5000){saveProgress(current,duration);lastSavedAt=current;}
        if(recoveryAttempts>0 && player.isPlaying() && current-recoveryFrom>=PlaybackRecovery.RECOVERED_AFTER_MS)recoveryAttempts=0;
        if(controlsVisible())updateProgressUi();
        if(duration>0 && duration!=C.TIME_UNSET){
            long left=duration-current;
            if(Api.prefs(PlayerActivity.this).getBoolean("autoplay_next",true) && nextUrl!=null && !nextUrl.isEmpty() && !nextCanceled && left>0){
                if(left<=25000 && !promptShown && !reporting && dialog==null && player.isPlaying() && card.getVisibility()!=View.VISIBLE){promptShown=true;showNext();}
                // The countdown belongs to the Up next card only; any other card (an error) stops it.
                if(cardForNext && card.getVisibility()==View.VISIBLE){
                    long s=Math.max(1,(left+999)/1000);
                    cardMessage.setText("Starts in "+s+(s==1?" second":" seconds")+(nextSubtitle!=null&&!nextSubtitle.isEmpty()?"  ·  "+nextSubtitle:""));
                    cardMessage.setVisibility(View.VISIBLE);}   // the card opens with an empty (hidden) message line
            }
        }
        handler.postDelayed(this,500);
    }};
    /** QA build only: the player's visible state for the emulator test (UI dumps fail while video plays). */
    private String qaLast="";private View audioButton,subsButton;
    private void qaState(){
        if(!BuildConfig.DEMO || player==null)return;
        View f=getCurrentFocus();
        String focus=f==null?"none":f==optionsButton?"options":f==playButton?"play":f==audioButton?"audio":f==subsButton?"subs":f==reportButton?"report":f==previousButton?"previous":f==nextButton?"next":f==progressLine?"progress":"other";
        String s="controls="+controlsVisible()+" pending="+(pendingSeek<0?-1:pendingSeek/1000)+" status=["+(status!=null&&status.getVisibility()==View.VISIBLE?status.getText():"")+"]"
            +" dialog="+(dialog!=null)+" playing="+player.isPlaying()+" reporting="+reporting+" focus="+focus+" elapsed="+player.getCurrentPosition()/1000
            +" speed="+player.getPlaybackParameters().speed+" subtitle_size="+Api.prefs(this).getFloat(ViewerOptions.SIZE,1f)+" subtitle_style="+Api.prefs(this).getInt(ViewerOptions.STYLE,0)
            +" audio=["+(audioLabel==null?"":audioLabel.getText())+"] subs=["+(subtitleLabel==null?"":subtitleLabel.getText())+"]"
            +" controls_fit="+(nextButton==null || nextButton.getRight()<=((View)nextButton.getParent()).getWidth())
            +" episode_controls="+(episodeNavigation!=null)+" episode="+(episodeId==null?"":episodeId)+" previous="+(previousButton!=null&&previousButton.isEnabled())+" next="+(nextButton!=null&&nextButton.isEnabled())
            +" card=["+(card.getVisibility()==View.VISIBLE?cardTitle.getText():"")+"] cardmsg=["+(card.getVisibility()==View.VISIBLE && cardMessage.getVisibility()==View.VISIBLE?cardMessage.getText():"")+"] subtitle="+(subtitle==null?"":subtitle);
        if(!s.equals(qaLast)){qaLast=s;android.util.Log.i("FlixTownQA","player "+s);}
    }
    private void saveProgress(long current,long duration){
        if(!ended && kind!=null && contentId!=null && !contentId.isEmpty()){
            saveViewing(current);
            Catalog.saveProgress(this,kind,contentId,episodeId,episodeExt,nextEpisodeId,nextEpisodeExt,current,duration,endKnown());
            // "S2 · E4  Title" for the Continue Watching card on Home.
            if("series".equals(kind) && subtitle!=null && current>=15000)Api.prefs(this).edit().putString("resume_label_"+kind+":"+contentId,subtitle).apply();
        }
    }
    /** A finished movie leaves Continue Watching; a finished episode queues the next one there. */
    private void finishProgress(){if(kind!=null && contentId!=null && !contentId.isEmpty()){
        Catalog.markFinished(this,kind,contentId,episodeId,episodeExt,nextEpisodeId,nextEpisodeExt,endKnown());
        if("series".equals(kind) && nextSubtitle!=null && !nextSubtitle.isEmpty())Api.prefs(this).edit().putString("resume_label_"+kind+":"+contentId,nextSubtitle).apply();}}
    private void showNext(){
        hideNow();
        // A "Play now" that arrives just after the episode ended (autoplay already moved on) must not skip one more.
        String shownFor=episodeId;
        showCard("Up next","",new String[]{"Play now","Cancel"},0,i->{
            if(!java.util.Objects.equals(shownFor,episodeId))return;
            // Play now on Up next (the closing credits) is the viewer choosing to move on: this episode counts
            // as finished, as it would if the countdown ran out. An error or Back near the end does not.
            if(i==0){ended=true;finishProgress();playNext();}else nextCanceled=true;});
        cardForNext=true;
    }
    private void continueAfterMenu(){
        if(nextAfterMenu&&dialog==null&&player!=null&&!stopping){nextAfterMenu=false;playNext();}
    }
    private void playNext(){
        if(dialog!=null){nextAfterMenu=true;return;}
        if(episodeNavigation!=null){navigateEpisode(1,false);return;}
        if(nextUrl==null || nextUrl.isEmpty() || player==null)return;
        if(card.getVisibility()==View.VISIBLE)hideCard();
        // A seek still waiting to be applied belongs to the episode that just ended, not to the next one.
        clearPendingSeek();
        resetAudioDiagnostics();resetTitleFailures();
        resetRecovery();
        url=nextUrl;nextUrl="";lastPlayerError="";position=0;promptShown=false;ended=false;lastSavedAt=0;resumeAsked=true;
        episodeId=nextEpisodeId;episodeExt=nextEpisodeExt;nextEpisodeId="";nextEpisodeExt="";
        subtitle=nextSubtitle;nextSubtitle="";showSubtitle();
        queueFollowingEpisode();
        if(watchCoverage!=null)watchCoverage.discontinuity();
        player.play();openCurrent(0);
    }
    private void syncEpisodeNeighbors(){
        EpisodeNavigation.Episode next=episodeNavigation.adjacent(1);
        nextEpisodeId=next==null?"":next.id;nextEpisodeExt=next==null?"mp4":next.extension;nextSubtitle=next==null?"":next.label;
        try{nextUrl=next==null?"":Api.stream(this,"series",next.id,next.extension);}catch(Exception ignored){nextUrl="";}
    }
    private void updateEpisodeButtons(){
        if(episodeNavigation==null)return;
        View[] buttons={previousButton,nextButton};int[] directions={-1,1};
        for(int i=0;i<buttons.length;i++)if(buttons[i]!=null){boolean enabled=episodeNavigation.adjacent(directions[i])!=null;
            buttons[i].setEnabled(enabled);buttons[i].setFocusable(enabled);buttons[i].setAlpha(enabled?1f:.35f);}
    }
    /** Manual skips do not mark an unfinished episode complete; autoplay still does so at EOF. */
    private void navigateEpisode(int direction,boolean manual){navigateToEpisode(episodeNavigation==null?-1:episodeNavigation.index()+direction,manual,direction);}
    private void navigateToEpisode(int targetIndex,boolean manual,int direction){
        if(player==null || episodeNavigation==null || reporting || dialog!=null)return;
        if(targetIndex<0||targetIndex>=episodeNavigation.ids().length||targetIndex==episodeNavigation.index())return;
        EpisodeNavigation.Episode target=new EpisodeNavigation.Episode(episodeNavigation.ids()[targetIndex],episodeNavigation.extensions()[targetIndex],episodeNavigation.labels()[targetIndex]);
        switchEpisode(target,manual,direction,()->episodeNavigation.select(targetIndex));
    }
    private void switchEpisode(EpisodeNavigation.Episode target,boolean manual,int direction,Runnable select){
        if(player==null||reporting||dialog!=null)return;
        String targetUrl;try{targetUrl=Api.stream(this,"series",target.id,target.extension);}catch(Exception ignored){flash("Unable to open episode. Please try again.");return;}
        boolean keepPlaying=!manual || player.getPlayWhenReady();
        if(manual && !ended && resumeAsked)saveProgress(player.getCurrentPosition(),player.getDuration());
        if(card.getVisibility()==View.VISIBLE)hideCard();
        clearPendingSeek();
        player.pause();nextAfterMenu=false;select.run();
        url=targetUrl;episodeId=target.id;episodeExt=target.extension;subtitle=target.label;
        resetAudioDiagnostics();resetTitleFailures();
        resetRecovery();
        position=0;lastSavedAt=0;lastPlayerError="";promptShown=false;nextCanceled=false;ended=false;resumeAsked=true;
        syncEpisodeNeighbors();showSubtitle();updateEpisodeButtons();status.setVisibility(View.GONE);
        // Persist the selected episode immediately, even if Back is pressed before the 15-second save threshold.
        Catalog.selectEpisode(this,contentId,episodeId,episodeExt,nextEpisodeId,nextEpisodeExt,subtitle);
        if(watchCoverage!=null)watchCoverage.discontinuity();
        player.setPlayWhenReady(keepPlaying);openCurrent(0);
        if(manual){View focus=direction<0?previousButton:nextButton;showControls(focus!=null&&focus.isEnabled()?focus:playButton);}
    }
    /** After moving on to the next episode: the one after it becomes "next" (Up next card, autoplay, Continue Watching). */
    private void queueFollowingEpisode(){
        if(laterIds==null || laterExts==null || laterIndex>=laterIds.length || laterIndex>=laterExts.length)return;
        String id=laterIds[laterIndex],ext=laterExts[laterIndex]==null||laterExts[laterIndex].isEmpty()?"mp4":laterExts[laterIndex];
        String label=laterLabels!=null && laterIndex<laterLabels.length && laterLabels[laterIndex]!=null?laterLabels[laterIndex]:"";
        laterIndex++;
        if(id==null || id.isEmpty())return;
        try{nextUrl=Api.stream(this,"series",id,ext);}catch(Exception e){nextUrl="";return;}   // signed out meanwhile
        nextEpisodeId=id;nextEpisodeExt=ext;nextSubtitle=label;
    }
    @Override protected void onResume(){super.onResume();AccountSync.player(true);ScreenAwake.on(this);}
    @Override protected void onPause(){ScreenAwake.off(this);super.onPause();}
    @Override protected void onStop(){
        if(reporting)reportRestartReady=reportWasPlaying&&!reportFromError;
        externalGeneration++;if(externalRequest!=null){externalRequest.cancel(true);externalRequest=null;}externalLoading=false;
        stopping=true;if(introRequest!=null){introRequest.cancel(true);introRequest=null;}introGeneration++;introMarker=null;updateIntroButton();reporting=false;episodeLoadGeneration++;loadingEpisodes=false;
        handler.removeCallbacksAndMessages(null);
        if(dialog!=null){dialog.dismiss();dialog=null;}
        if(player!=null){position=player.getCurrentPosition();if(!ended && resumeAsked)saveProgress(position,player.getDuration());
            video.setPlayer(null);player.release();player=null;}
        if(subtitles!=null)subtitles.clear();
        AccountSync.player(false);
        super.onStop();
    }
}
