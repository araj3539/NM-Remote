package local.tv.nmremote;

import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.ui.*;
import static local.tv.nmremote.Ui.*;

@UnstableApi
final class PlayerControls extends FrameLayout {
    private final WatchActivity host;
    private final Ui u;
    private final FrameLayout chrome;
    private final ImageView toggle,unlock;
    private final TextView title,clock,speed,next,hint;
    private final DefaultTimeBar timeline;
    private final ProgressBar spinner;
    private final GestureDetector detector;
    private final Runnable hide=()->setShown(false);
    private final Runnable hideHint;
    private boolean scrubbing,locked,pip,dragging;
    private float startValue;
    private Player player;

    PlayerControls(WatchActivity host,Ui u){
        super(host);
        this.host=host;this.u=u;
        setClickable(true);
        setContentDescription("Show or hide playback controls");
        chrome=new FrameLayout(host);
        chrome.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{0xbd02040b,0x4002040b,0x2402040b,0x5002040b,0xe802040b}));
        addView(chrome,M,M);
        spinner=new ProgressBar(host);
        u.layer(this,spinner,u.d(42),u.d(42),Gravity.CENTER);
        spinner.setVisibility(GONE);
        LinearLayout bar=u.stack(true);u.pad(bar,6,4);
        action(bar,R.drawable.ic_back,"Exit player",host::finish);
        title=u.label("",16,WHITE,true);title.setMaxLines(1);u.flex(bar,title);
        if(host.getPackageManager().hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE))
            action(bar,R.drawable.ic_pip,"Picture in picture",host::pictureInPicture);
        action(bar,R.drawable.ic_lock,"Lock controls",()->{locked=true;setShown(false);notice("Locked · Tap to unlock");});
        action(bar,R.drawable.ic_tune,"Playback settings",host::settings);
        u.layer(chrome,bar,M,W,Gravity.TOP);

        LinearLayout transport=u.stack(true);
        transport.addView(skip(false),u.d(58),u.d(58));
        u.space(transport,24);
        toggle=u.control(R.drawable.ic_play,"Play",this::toggle);
        toggle.setBackground(u.round(0xf4ffffff,44));
        toggle.setColorFilter(BG);u.pad(toggle,17,17);
        transport.addView(toggle,u.d(68),u.d(68));
        u.space(transport,24);
        transport.addView(skip(true),u.d(58),u.d(58));
        u.layer(chrome,transport,W,W,Gravity.CENTER);

        LinearLayout bottom=u.stack(false);u.pad(bottom,16,5);
        LinearLayout timing=u.stack(true);
        clock=u.label("0:00  /  –:––",13,WHITE,true);
        u.flex(timing,clock);
        next=u.label("Next episode  ›",14,PINK,true);u.pad(next,10,12);
        u.click(next,host::nextEpisode);timing.addView(next,W,W);
        bottom.addView(timing,M,u.d(40));
        timeline=new DefaultTimeBar(host);
        timeline.setPlayedColor(HOT);timeline.setScrubberColor(WHITE);
        timeline.setBufferedColor(0x99ffffff);timeline.setUnplayedColor(0x40ffffff);
        timeline.setKeyTimeIncrement(10000);
        timeline.addListener(new TimeBar.OnScrubListener(){
            @Override public void onScrubStart(TimeBar b,long ms){
                scrubbing=true;removeCallbacks(hide);onScrubMove(b,ms);
            }
            @Override public void onScrubMove(TimeBar b,long ms){
                if(player!=null)clock.setText(Playback.time(ms)+"  /  "+Playback.time(player.getDuration()));
            }
            @Override public void onScrubStop(TimeBar b,long ms,boolean canceled){
                if(player!=null&&!canceled)player.seekTo(ms);
                scrubbing=false;render();scheduleHide();
            }
        });
        bottom.addView(timeline,M,u.d(34));
        LinearLayout row=u.stack(true);
        speed=chip("1×",host::speeds);speed.setContentDescription("Playback speed");row.addView(speed);
        u.space(row,8);
        TextView audio=chip("Audio",host::audio);row.addView(audio);
        row.addView(new Space(host),new LinearLayout.LayoutParams(0,1,1));
        action(row,R.drawable.ic_cc,"Subtitles",host::captions);
        action(row,R.drawable.ic_fit,"Fit or fill screen",host::scale);
        action(row,R.drawable.ic_rotate,"Rotate video",host::rotate);
        bottom.addView(row,M,W);
        u.layer(chrome,bottom,M,W,Gravity.BOTTOM);
        unlock=u.control(R.drawable.ic_unlock,"Unlock controls",()->{locked=false;setShown(true);});
        unlock.setBackground(u.round(0xcc111421,28));
        u.layer(this,unlock,u.d(56),u.d(56),Gravity.CENTER);
        unlock.setVisibility(GONE);
        hint=u.label("",14,WHITE,true);u.pad(hint,14,10);
        hint.setBackground(u.round(0xd2171927,16));hint.setGravity(Gravity.CENTER);
        hint.setVisibility(GONE);hideHint=()->hint.setVisibility(GONE);
        u.layer(this,hint,W,W,Gravity.CENTER_HORIZONTAL|Gravity.TOP);
        ((LayoutParams)hint.getLayoutParams()).topMargin=u.d(64);

        detector=new GestureDetector(host,new GestureDetector.SimpleOnGestureListener(){
            @Override public boolean onDown(MotionEvent e){return true;}
            @Override public boolean onSingleTapConfirmed(MotionEvent e){return performClick();}
            @Override public boolean onDoubleTap(MotionEvent e){
                if(locked)return performClick();
                if(e.getX()<getWidth()*.4f)jump(-10000);
                else if(e.getX()>getWidth()*.6f)jump(10000);
                else toggle();
                return true;
            }
            @Override public boolean onScroll(MotionEvent first,MotionEvent now,float dx,float dy){
                if(locked||player==null||first==null||getHeight()==0)return false;
                float delta=first.getY()-now.getY();
                boolean light=first.getX()<getWidth()/2f;
                WindowManager.LayoutParams window=host.getWindow().getAttributes();
                if(!dragging){
                    if(Math.abs(delta)<u.d(16)||Math.abs(delta)<Math.abs(first.getX()-now.getX()))return false;
                    dragging=true;
                    startValue=light?window.screenBrightness:player.getVolume();
                    if(startValue<0)startValue=host.brightness();
                }
                float value=Math.min(1f,Math.max(light?.03f:0f,startValue+delta*1.4f/getHeight()));
                if(light){window.screenBrightness=value;host.getWindow().setAttributes(window);}
                else player.setVolume(value);
                notice((light?"Brightness  ":"Player volume  ")+Math.round(value*100)+"%");
                return true;
            }
        });
    }

    private TextView chip(String name,Runnable click){
        TextView v=u.label(name,14,WHITE,true);u.pad(v,12,10);v.setGravity(Gravity.CENTER);
        v.setMinHeight(u.d(42));v.setBackground(u.round(0x36ffffff,22));u.click(v,click);return v;
    }
    private void action(LinearLayout row,int icon,String desc,Runnable callback){
        row.addView(u.control(icon,desc,callback),u.d(48),u.d(48));
    }
    private View skip(boolean forward){
        FrameLayout wrap=new FrameLayout(host);
        wrap.setBackground(u.round(0x8c101421,32));
        ImageView ring=u.icon(forward?R.drawable.ic_forward:R.drawable.ic_rewind,WHITE);
        u.layer(wrap,ring,u.d(44),u.d(44),Gravity.CENTER);
        TextView ten=u.label("10",12,WHITE,true);
        ten.setTranslationY(u.d(3));u.layer(wrap,ten,W,W,Gravity.CENTER);
        wrap.setContentDescription(forward?"Forward 10 seconds":"Back 10 seconds");
        u.click(wrap,()->jump(forward?10000:-10000));
        return wrap;
    }
    @Override public boolean onTouchEvent(MotionEvent event){
        if(event.getActionMasked()==MotionEvent.ACTION_DOWN)dragging=false;
        detector.onTouchEvent(event);
        return true;
    }
    @Override public boolean performClick(){
        super.performClick();
        setShown(locked?unlock.getVisibility()!=VISIBLE:chrome.getVisibility()!=VISIBLE);
        return true;
    }
    void setInfo(String name,boolean hasNext){
        title.setText(name);next.setVisibility(hasNext?VISIBLE:GONE);
    }
    void bind(Player value){
        player=value;
        if(value!=null){render();setShown(true);}
        else removeCallbacks(hide);
    }
    void buffering(boolean busy){
        spinner.setVisibility(busy?VISIBLE:GONE);
        toggle.setVisibility(busy?INVISIBLE:VISIBLE);
    }
    void pip(boolean active){
        pip=active;setVisibility(active?GONE:VISIBLE);setShown(!active);
    }
    void notice(String message){
        hint.setText(message);hint.setVisibility(VISIBLE);
        removeCallbacks(hideHint);postDelayed(hideHint,1800);
    }
    void setShown(boolean show){
        chrome.setVisibility(!pip && !locked && show?VISIBLE:GONE);
        unlock.setVisibility(!pip && locked && show?VISIBLE:GONE);
        if(show)render();
        scheduleHide();
    }
    void scheduleHide(){
        removeCallbacks(hide);
        if(!scrubbing && (locked || player!=null&&player.isPlaying()))postDelayed(hide,3300);
    }
    void toggle(){
        if(player==null)return;
        if(player.getPlaybackState()==Player.STATE_ENDED)player.seekTo(0);
        else if(player.getPlayWhenReady()){player.pause();return;}
        player.play();
    }
    void jump(long amount){
        if(player==null||!player.isCurrentMediaItemSeekable())return;
        long pos=Playback.seek(player.getCurrentPosition(),amount,player.getDuration());
        player.seekTo(pos);
        notice((amount<0?"−10 s":"+10 s")+"   ·   "+Playback.time(pos));scheduleHide();
    }
    void render(){
        if(player==null || chrome.getVisibility()!=VISIBLE || pip)return;
        boolean ended=player.getPlaybackState()==Player.STATE_ENDED;
        boolean pause=!ended && player.getPlayWhenReady();
        toggle.setImageResource(ended?R.drawable.ic_replay:pause?R.drawable.ic_pause:R.drawable.ic_play);
        toggle.setContentDescription(ended?"Replay":pause?"Pause":"Play");
        String rate=Float.toString(player.getPlaybackParameters().speed);
        speed.setText((rate.endsWith(".0")?rate.substring(0,rate.length()-2):rate)+"×");
        if(scrubbing)return;
        long ms=player.getCurrentPosition(),duration=player.getDuration();
        timeline.setEnabled(duration>0&&player.isCurrentMediaItemSeekable());
        timeline.setDuration(duration);timeline.setPosition(ms);
        timeline.setBufferedPosition(player.getBufferedPosition());
        clock.setText(Playback.time(ms)+"  /  "+(duration>0?Playback.time(duration):"–:––"));
    }
    @Override protected void onDetachedFromWindow(){
        removeCallbacks(hide);removeCallbacks(hideHint);super.onDetachedFromWindow();
    }
}
