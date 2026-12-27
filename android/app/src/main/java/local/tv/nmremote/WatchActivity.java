package local.tv.nmremote;

import android.app.*;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.*;
import android.provider.Settings;
import android.util.Rational;
import android.view.*;
import android.widget.*;
import androidx.core.view.*;
import androidx.media3.common.*;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.*;
import androidx.media3.exoplayer.*;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.*;
import java.util.*;
import java.util.concurrent.*;
import static local.tv.nmremote.Ui.*;
import static local.tv.nmremote.Catalog.*;

@UnstableApi
public final class WatchActivity extends Activity {
    // Signed stream URLs and service sessions never enter intents or saved state.
    static Playback next;
    private Playback current;
    private PlayerView view;
    private PlayerControls controls;
    private ExoPlayer player;
    private Ui u;
    private Viewing viewing;
    private SharedPreferences prefs;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ExecutorService network=Executors.newSingleThreadExecutor();
    private long position;
    private int generation,retries,ticks;
    private boolean playing=true,started,resolving,hasPlayed;
    private float volume=1f;
    private AlertDialog dialog;
    private TrackSelectionParameters tracks;
    private final Runnable stable=()->retries=0;
    private final Runnable tick=new Runnable(){
        @Override public void run(){
            if(!started)return;
            if(player!=null){
                controls.render();
                if(++ticks%30==0 && player.isPlaying())save();
            }
            handler.postDelayed(this,500);
        }
    };

    @Override protected void onCreate(Bundle saved){
        super.onCreate(saved);
        current=next;next=null;
        if(current==null){finish();return;}
        u=new Ui(this);
        viewing=new Viewing(this);
        prefs=getSharedPreferences("player_choices",MODE_PRIVATE);
        position=viewing.resume(current.media());
        WindowCompat.setDecorFitsSystemWindows(getWindow(),false);
        FrameLayout frame=new FrameLayout(this);frame.setBackgroundColor(Color.BLACK);
        setContentView(frame);
        view=new PlayerView(this);
        view.setUseController(false);
        view.setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER);
        frame.addView(view,M,M);
        controls=new PlayerControls(this,u);
        frame.addView(controls,M,M);u.insets(controls,true);
        setInfo();captionStyle();
        if(position>0)controls.notice("Resuming at "+Playback.time(position));
    }

    private String title(){
        if(!current.video().name().isEmpty())return current.video().name();
        if(!current.media().title().isEmpty())return current.media().title();
        return "Now playing";
    }
    private void setInfo(){controls.setInfo(title(),current.following()!=null);}

    @Override public void onWindowFocusChanged(boolean focused){
        super.onWindowFocusChanged(focused);
        if(focused&&view!=null&&!isInPictureInPictureMode()){
            WindowInsetsControllerCompat controller=WindowCompat.getInsetsController(getWindow(),view);
            controller.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            controller.hide(WindowInsetsCompat.Type.systemBars());
        }
    }

    @Override protected void onStart(){
        super.onStart();
        if(current==null)return;
        started=true;
        prepare();
        handler.post(tick);
    }

    private void prepare(){
        if(!started)return;
        Video video=current.video();
        DefaultHttpDataSource.Factory http=new DefaultHttpDataSource.Factory()
            .setUserAgent(Service.UA).setAllowCrossProtocolRedirects(false)
            .setConnectTimeoutMs(9000).setReadTimeoutMs(15000);
        if(!video.referrer().isEmpty())
            http.setDefaultRequestProperties(Collections.singletonMap("Referer",video.referrer()));
        player=new ExoPlayer.Builder(this,new DefaultRenderersFactory(this).setEnableDecoderFallback(true))
            .setMediaSourceFactory(new DefaultMediaSourceFactory(http))
            .setSeekBackIncrementMs(10000).setSeekForwardIncrementMs(10000).build();
        player.setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),true);
        player.setHandleAudioBecomingNoisy(true);
        player.setVolume(volume);
        player.setPlaybackSpeed(prefs.getFloat("speed",1f));
        if(tracks!=null)player.setTrackSelectionParameters(tracks);
        else {
            TrackSelectionParameters.Builder b=player.getTrackSelectionParameters().buildUpon();
            if(prefs.contains("audio"))b.setPreferredAudioLanguage(prefs.getString("audio",null));
            if(prefs.contains("text"))b.setPreferredTextLanguage(prefs.getString("text",null));
            b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT,prefs.getBoolean("cc_off",false));
            player.setTrackSelectionParameters(b.build());
        }
        player.addListener(new Player.Listener(){
            @Override public void onIsPlayingChanged(boolean active){
                handler.removeCallbacks(stable);
                if(active){
                    hasPlayed=true;handler.postDelayed(stable,20000);
                }
                controls.scheduleHide();
            }
            @Override public void onPlayWhenReadyChanged(boolean play,int reason){
                playing=play;
                if(!play){save();controls.setShown(true);}
                controls.render();
            }
            @Override public void onPlaybackStateChanged(int state){
                if(player==null)return;
                controls.buffering(state==Player.STATE_BUFFERING);
                if(state==Player.STATE_ENDED){
                    save();controls.setShown(true);
                    if(current.following()!=null)controls.notice("Next episode available");
                }
            }
            @Override public void onEvents(Player source,Player.Events events){
                view.setKeepScreenOn(source.getPlayWhenReady() &&
                    (source.getPlaybackState()==Player.STATE_READY||source.getPlaybackState()==Player.STATE_BUFFERING));
                controls.render();
            }
            @Override public void onPlayerError(PlaybackException error){
                if(!started||player==null||isFinishing())return;
                handleError(error);
            }
        });
        view.setPlayer(player);
        controls.bind(player);
        player.setMediaItem(mediaItem(video,title()),position);
        player.setPlayWhenReady(playing);
        player.prepare();
    }

    static MediaItem mediaItem(Video video,String title){
        MediaItem.Builder item=new MediaItem.Builder().setUri(video.url())
            .setMediaMetadata(new MediaMetadata.Builder().setTitle(title).build());
        String path=java.net.URI.create(video.url()).getPath().toLowerCase(Locale.ROOT);
        if(!path.endsWith(".mp4")&&!path.endsWith(".webm"))item.setMimeType(MimeTypes.APPLICATION_M3U8);
        return item.build();
    }

    private void save(){
        if(player==null||!hasPlayed)return;
        long duration=player.getDuration();
        long ms=player.getCurrentPosition();
        if(duration<=0 || player.isCurrentMediaItemLive())return;
        Item target=current.media();
        Item media=new Item(target.provider(),target.id(),title(),current.parent().art(),"","");
        viewing.record(media,current.parent(),ms,duration,player.getPlaybackState()==Player.STATE_ENDED,current.season());
    }

    private void release(){
        handler.removeCallbacks(stable);
        if(player==null)return;
        save();
        if(player.getPlaybackState()!=Player.STATE_IDLE||player.getCurrentPosition()>0)
            position=player.getCurrentPosition();
        playing=player.getPlayWhenReady();
        tracks=player.getTrackSelectionParameters();
        volume=player.getVolume();
        controls.bind(null);
        view.setPlayer(null);view.setKeepScreenOn(false);
        player.release();player=null;
        hasPlayed=false;
    }

    private void handleError(PlaybackException failure){
        int code=failure.errorCode;
        boolean http=code==PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS;
        boolean transientError=http||code==PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
            ||code==PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED||code==PlaybackException.ERROR_CODE_IO_UNSPECIFIED;
        if(transientError && retries<2){
            int wait=++retries*1400;
            int request=++generation;
            controls.notice("Reconnecting  ·  "+retries+" / 2");
            handler.postDelayed(()->{
                if(request!=generation||!started||player==null||player.getPlayerError()==null)return;
                if(http || retries==2)resolve(current.media(),false);
                else player.prepare();
            },wait);
            return;
        }
        String text=transientError?"Check your connection. Retry will request a fresh link and keep your place.":
            "This format may be unsupported. Retry to load the video again with automatic track selection.";
        failure("Playback interrupted",text,()->{retries=0;resolve(current.media(),false);});
    }

    private void failure(String heading,String message,Runnable retry){
        controls.buffering(false);controls.setShown(true);
        show(new AlertDialog.Builder(this).setTitle(heading).setMessage(message)
            .setPositiveButton("Retry",(d,i)->retry.run())
            .setNegativeButton("Back",(d,i)->{if(player==null||player.getPlayerError()!=null)finish();})
            .setOnCancelListener(d->{if(player==null||player.getPlayerError()!=null)finish();}));
    }

    void nextEpisode(){
        Item following=current.following();
        if(following!=null&&!resolving&&player!=null)resolve(following,true);
    }

    private void resolve(Item target,boolean advance){
        if(resolving||!started)return;
        resolving=true;
        int request=++generation;
        Playback before=current;
        if(advance && player!=null)player.pause();
        controls.buffering(true);
        controls.notice(advance?"Opening next episode…":"Refreshing video…");
        network.execute(()->{
            try {
                Playback result=before.resolve(target);
                handler.post(()->{
                    if(request!=generation||!started)return;
                    resolving=false;
                    release();
                    if(Service.watchPage(result.video().url())){
                        startActivity(ProviderActivity.intent(WatchActivity.this,result));finish();return;
                    }
                    tracks=null;
                    current=result;
                    if(advance){
                        retries=0;position=viewing.resume(target);playing=true;
                    }
                    setInfo();prepare();
                });
            }catch(Exception ex){
                handler.post(()->{
                    if(request!=generation||!started)return;
                    resolving=false;
                    failure(advance?"Couldn’t open next episode":"Can’t reconnect",
                        ex instanceof Service.Notice?ex.getMessage():"Check your connection and try again.",
                        ()->resolve(target,advance));
                });
            }
        });
    }

    private void show(AlertDialog.Builder builder){
        if(!started||isFinishing())return;
        if(dialog!=null)dialog.dismiss();
        dialog=builder.show();
    }
    void speeds(){
        float[] rates={.5f,.75f,1f,1.25f,1.5f,1.75f,2f};
        String[] names={"0.5×","0.75×","Normal · 1×","1.25×","1.5×","1.75×","2×"};
        int selected=Arrays.binarySearch(rates,prefs.getFloat("speed",1f));
        show(new AlertDialog.Builder(this).setTitle("Playback speed").setSingleChoiceItems(names,selected,(d,n)->{
            if(player!=null)player.setPlaybackSpeed(rates[n]);
            prefs.edit().putFloat("speed",rates[n]).apply();d.dismiss();
        }));
    }
    void settings(){
        if(player==null)return;
        Format f=player.getVideoFormat();
        String quality=f!=null&&f.height>0?"Quality  ·  "+f.height+"p":"Quality";
        show(new AlertDialog.Builder(this).setTitle("Playback settings")
            .setItems(new String[]{quality,"Audio","Subtitles","Subtitle size","Playback speed","Start over","Gesture guide"},(d,i)->{
                switch(i){
                    case 0 -> choose(C.TRACK_TYPE_VIDEO);
                    case 1 -> audio();
                    case 2 -> captions();
                    case 3 -> show(new AlertDialog.Builder(this).setTitle("Subtitle size")
                        .setSingleChoiceItems(new String[]{"Small","Medium","Large"},prefs.getInt("size",1),(dlg,n)->{
                            prefs.edit().putInt("size",n).apply();captionStyle();dlg.dismiss();
                        }));
                    case 4 -> speeds();
                    case 5 -> {
                        if(player!=null){viewing.forget(current.media());player.seekTo(0);player.play();}
                    }
                    case 6 -> show(new AlertDialog.Builder(this).setTitle("Gesture guide")
                        .setMessage("Double-tap left or right to skip 10 seconds. Double-tap the center to play or pause.\n\nSwipe vertically on the left for brightness or on the right for player volume. Use the lock to prevent accidental touches.")
                        .setPositiveButton("OK",null));
                }
            }));
    }
    void audio(){choose(C.TRACK_TYPE_AUDIO);}
    void captions(){choose(C.TRACK_TYPE_TEXT);}
    private void captionStyle(){
        SubtitleView captions=view.getSubtitleView();
        if(captions==null)return;
        captions.setApplyEmbeddedFontSizes(false);
        captions.setFractionalTextSize(new float[]{.038f,.053f,.072f}[prefs.getInt("size",1)]);
        captions.setStyle(new CaptionStyleCompat(Color.WHITE,0x87000000,Color.TRANSPARENT,
            CaptionStyleCompat.EDGE_TYPE_OUTLINE,Color.BLACK,u.body));
    }
    private void choose(int type){
        if(player==null)return;
        boolean subtitles=type==C.TRACK_TYPE_TEXT;
        List<String> names=new ArrayList<>();
        List<TrackSelectionOverride> options=new ArrayList<>();
        List<String> languages=new ArrayList<>();
        names.add(subtitles?"Off":"Automatic");options.add(null);languages.add(null);
        DefaultTrackNameProvider labels=new DefaultTrackNameProvider(getResources());
        int selected=0;
        for(Tracks.Group group:player.getCurrentTracks().getGroups()){
            if(group.getType()!=type)continue;
            for(int i=0;i<group.length;i++){
                if(!group.isTrackSupported(i))continue;
                Format f=group.getTrackFormat(i);
                String name=type==C.TRACK_TYPE_VIDEO&&f.height>0?f.height+"p":labels.getTrackName(f);
                if(names.contains(name))name+=" ("+options.size()+")";
                if(group.isTrackSelected(i) && (subtitles ||
                        player.getTrackSelectionParameters().overrides.containsKey(group.getMediaTrackGroup())))
                    selected=names.size();
                names.add(name);languages.add(f.language);
                options.add(new TrackSelectionOverride(group.getMediaTrackGroup(),i));
            }
        }
        if(names.size()==1){controls.notice("No compatible tracks available");return;}
        String heading=type==C.TRACK_TYPE_VIDEO?"Quality":subtitles?"Subtitles":"Audio";
        show(new AlertDialog.Builder(this).setTitle(heading)
            .setSingleChoiceItems(names.toArray(new String[0]),selected,(d,index)->{
                d.dismiss();if(player==null)return;
                TrackSelectionParameters.Builder b=player.getTrackSelectionParameters().buildUpon()
                    .clearOverridesOfType(type).setTrackTypeDisabled(type,index==0&&subtitles);
                if(index>0)b.setOverrideForType(options.get(index));
                String lang=languages.get(index);
                if(subtitles){
                    prefs.edit().putBoolean("cc_off",index==0).putString("text",lang).apply();
                    b.setPreferredTextLanguage(lang);
                }else if(type==C.TRACK_TYPE_AUDIO){
                    prefs.edit().putString("audio",lang).apply();b.setPreferredAudioLanguage(lang);
                }
                player.setTrackSelectionParameters(b.build());
                controls.notice(heading+"  ·  "+names.get(index));
            }));
    }

    float brightness(){
        return Settings.System.getInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS,128)/255f;
    }
    void rotate(){
        boolean landscape=getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE;
        setRequestedOrientation(landscape?ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT:ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
    }
    void scale(){
        boolean fit=view.getResizeMode()!=AspectRatioFrameLayout.RESIZE_MODE_FIT;
        view.setResizeMode(fit?AspectRatioFrameLayout.RESIZE_MODE_FIT:AspectRatioFrameLayout.RESIZE_MODE_ZOOM);
        controls.notice(fit?"Fit to screen":"Fill screen");
    }
    void pictureInPicture(){
        if(player==null)return;
        VideoSize size=player.getVideoSize();
        float ratio=size.height==0?16f/9:size.width*size.pixelWidthHeightRatio/size.height;
        int width=Math.round(1000*Math.max(.43f,Math.min(2.35f,ratio)));
        try {
            android.graphics.Rect bounds=new android.graphics.Rect();
            PictureInPictureParams.Builder params=new PictureInPictureParams.Builder().setAspectRatio(new Rational(width,1000));
            if(view.getGlobalVisibleRect(bounds))params.setSourceRectHint(bounds);
            if(enterPictureInPictureMode(params.build()))return;
        }catch(IllegalArgumentException|IllegalStateException|SecurityException ignored){}
        controls.notice("Picture in picture unavailable");
    }
    @Override public void onPictureInPictureModeChanged(boolean active,Configuration config){
        super.onPictureInPictureModeChanged(active,config);
        if(controls!=null)controls.pip(active);
    }
    @Override public boolean dispatchKeyEvent(KeyEvent event){
        if(player!=null&&event.getAction()==KeyEvent.ACTION_DOWN){
            switch(event.getKeyCode()){
                case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,KeyEvent.KEYCODE_SPACE -> {controls.toggle();return true;}
                case KeyEvent.KEYCODE_MEDIA_PLAY -> {player.play();return true;}
                case KeyEvent.KEYCODE_MEDIA_PAUSE -> {player.pause();return true;}
                case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {controls.jump(10000);return true;}
                case KeyEvent.KEYCODE_MEDIA_REWIND -> {controls.jump(-10000);return true;}
            }
        }
        return super.dispatchKeyEvent(event);
    }

    @Override protected void onPause(){
        // Home can resume before this activity stops.
        save();
        super.onPause();
    }
    @Override protected void onStop(){
        started=false;generation++;resolving=false;
        handler.removeCallbacksAndMessages(null);
        if(dialog!=null)dialog.dismiss();
        release();
        super.onStop();
    }
    @Override protected void onDestroy(){
        network.shutdownNow();if(u!=null)u.close();super.onDestroy();
    }
}
