package local.tv.nmremote;

import android.app.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import androidx.core.view.*;
import androidx.media3.common.*;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.*;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.*;
import java.util.*;
import static local.tv.nmremote.Ui.*;

@UnstableApi
public final class WatchActivity extends Activity {
    // Transfer playback data in memory. Neither the intent nor saved state contains a stream URL.
    static Catalog.Video next;
    private Catalog.Video video;
    private PlayerView view;
    private ExoPlayer player;
    private Ui u;
    private long position;
    private boolean playing=true;
    private TrackSelectionParameters tracks;
    private AlertDialog error;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        video=next;next=null;
        if(video==null){finish();return;}
        u=new Ui(this);
        WindowCompat.setDecorFitsSystemWindows(getWindow(),false);
        FrameLayout frame=new FrameLayout(this);
        frame.setBackgroundColor(0xff000000);
        setContentView(frame);
        view=new PlayerView(this);
        view.setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING);
        view.setShowSubtitleButton(true);
        view.setControllerShowTimeoutMs(3300);
        frame.addView(view,M,M);
        u.insets(view,true);
        LinearLayout bar=u.stack(true);bar.setBackgroundColor(0x99000000);
        bar.addView(u.control(R.drawable.ic_back,"Exit player",this::finish),u.d(48),u.d(48));
        TextView title=u.label(video.name().isEmpty()?"Now playing":video.name(),15,WHITE,true);
        title.setMaxLines(1);u.flex(bar,title);
        bar.addView(u.control(R.drawable.ic_tune,"Playback settings",this::settings),u.d(48),u.d(48));
        bar.addView(u.control(R.drawable.ic_rotate,"Rotate video",()->{
            boolean landscape=getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE;
            setRequestedOrientation(landscape?ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT:ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        }),u.d(48),u.d(48));
        FrameLayout top=new FrameLayout(this);u.insets(top,true);
        top.addView(bar,M,W);
        u.layer(frame,top,M,W,Gravity.TOP);
        view.setControllerVisibilityListener((PlayerView.ControllerVisibilityListener)top::setVisibility);
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if(focused&&view!=null){
            WindowInsetsControllerCompat ctrl=WindowCompat.getInsetsController(getWindow(),view);
            ctrl.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            ctrl.hide(WindowInsetsCompat.Type.systemBars());
        }
    }

    @Override protected void onStart(){
        super.onStart();
        if(video==null)return;
        DefaultHttpDataSource.Factory http=new DefaultHttpDataSource.Factory()
            .setUserAgent(Service.UA).setAllowCrossProtocolRedirects(false);
        if(!video.referrer().isEmpty())
            http.setDefaultRequestProperties(Collections.singletonMap("Referer",video.referrer()));
        player=new ExoPlayer.Builder(this)
            .setMediaSourceFactory(new DefaultMediaSourceFactory(http))
            .setSeekBackIncrementMs(10000).setSeekForwardIncrementMs(10000).build();
        player.setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),true);
        player.setHandleAudioBecomingNoisy(true);
        if(tracks!=null)player.setTrackSelectionParameters(tracks);
        player.addListener(new Player.Listener(){
            @Override public void onIsPlayingChanged(boolean active){view.setKeepScreenOn(active);}
            @Override public void onPlayerError(PlaybackException e){
                if(isFinishing()||player==null||error!=null)return;
                error=new AlertDialog.Builder(WatchActivity.this).setTitle("Can’t play this video")
                    .setMessage("The stream may have expired or the format may be unsupported.")
                    .setPositiveButton("Retry",(dialog,i)->{if(player!=null){player.prepare();player.play();}})
                    .setNegativeButton("Back",(dialog,i)->finish()).setOnCancelListener(dialog->finish()).create();
                error.setOnDismissListener(d->error=null);error.show();
            }
        });
        view.setPlayer(player);
        MediaItem.Builder item=new MediaItem.Builder().setUri(video.url());
        String path=java.net.URI.create(video.url()).getPath().toLowerCase(Locale.ROOT);
        if(!path.endsWith(".mp4")&&!path.endsWith(".webm"))item.setMimeType(MimeTypes.APPLICATION_M3U8);
        player.setMediaItem(item.build(),position);
        player.setPlayWhenReady(playing);
        player.prepare();
    }

    private void settings(){
        if(player==null)return;
        new AlertDialog.Builder(this).setTitle("Playback settings")
            .setItems(new String[]{"Quality","Audio","Subtitles","Subtitle size"},(dialog,i)->{
                if(i==3) {
                    new AlertDialog.Builder(this).setTitle("Subtitle size")
                        .setItems(new String[]{"Small","Medium","Large"},(d,n)->{
                            SubtitleView subtitles=view.getSubtitleView();
                            if(subtitles!=null){
                                subtitles.setApplyEmbeddedFontSizes(false);
                                subtitles.setFractionalTextSize(new float[]{.038f,.053f,.072f}[n]);
                            }
                        }).show();
                } else choose(new int[]{C.TRACK_TYPE_VIDEO,C.TRACK_TYPE_AUDIO,C.TRACK_TYPE_TEXT}[i]);
            }).show();
    }

    private void choose(int type) {
        if(player==null)return;
        List<String> names=new ArrayList<>();
        List<TrackSelectionOverride> options=new ArrayList<>();
        names.add(type==C.TRACK_TYPE_TEXT?"Off":"Automatic");
        options.add(null);
        DefaultTrackNameProvider labels=new DefaultTrackNameProvider(getResources());
        for(Tracks.Group g:player.getCurrentTracks().getGroups()){
            if(g.getType()!=type)continue;
            for(int n=0;n<g.length;n++){
                if(!g.isTrackSupported(n))continue;
                Format format=g.getTrackFormat(n);
                String name=labels.getTrackName(format);
                if(type==C.TRACK_TYPE_VIDEO && format.height>0)name=format.height+"p";
                if(names.contains(name))name+=" ("+options.size()+")";
                names.add(name);
                options.add(new TrackSelectionOverride(g.getMediaTrackGroup(),n));
            }
        }
        if(names.size()==1){Toast.makeText(this,"No compatible tracks available",Toast.LENGTH_SHORT).show();return;}
        new AlertDialog.Builder(this).setTitle(type==C.TRACK_TYPE_VIDEO?"Quality":type==C.TRACK_TYPE_AUDIO?"Audio":"Subtitles")
            .setItems(names.toArray(new String[0]),(dialog,index)->{
                if(player==null)return;
                TrackSelectionParameters.Builder b=player.getTrackSelectionParameters().buildUpon()
                    .clearOverridesOfType(type).setTrackTypeDisabled(type,index==0&&type==C.TRACK_TYPE_TEXT);
                if(index>0)b.setOverrideForType(options.get(index));
                player.setTrackSelectionParameters(b.build());
            }).show();
    }

    @Override protected void onStop(){
        if(error!=null)error.dismiss();
        if(player!=null){
            position=player.getCurrentPosition();playing=player.getPlayWhenReady();
            tracks=player.getTrackSelectionParameters();
            view.setPlayer(null);player.release();player=null;
        }
        super.onStop();
    }
    @Override protected void onDestroy(){if(u!=null)u.close();super.onDestroy();}
}
