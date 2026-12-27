package local.tv.nmremote;

import android.app.*;
import android.content.Intent;
import android.graphics.Color;
import android.os.*;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import androidx.core.view.WindowCompat;
import java.util.*;
import org.json.*;
import static local.tv.nmremote.Ui.*;

/** Only for the site's watch pages that present a provider iframe instead of a direct stream. */
public final class ProviderActivity extends Activity {
    static Intent intent(Activity host,Playback p){
        String path=p.video().url();
        if(!Service.watchPage(path))throw new IllegalArgumentException();
        return new Intent(host,ProviderActivity.class).putExtra("watch",path)
            .putExtra("selection",p.media().id()).putExtra("label",p.media().title());
    }
    private Ui u;
    private WebView web;
    private FrameLayout root,body;
    private TextView title;
    private View fullscreen;
    private WebChromeClient.CustomViewCallback exit;
    private String url,script;
    private JSONObject request;
    private final Handler main=new Handler(Looper.getMainLooper());
    private int generation;
    private boolean ready;

    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        url=getIntent().getStringExtra("watch");
        if(!Service.watchPage(url)){finish();return;}
        WindowCompat.setDecorFitsSystemWindows(getWindow(),false);
        u=new Ui(this);
        root=new FrameLayout(this);root.setBackgroundColor(BG);setContentView(root);
        LinearLayout frame=u.stack(false);root.addView(frame,M,M);u.insets(frame,false);
        LinearLayout bar=u.stack(true);
        bar.addView(u.control(R.drawable.ic_back,"Go back",this::back),u.d(48),u.d(48));
        title=u.label(getIntent().getStringExtra("label"),16,WHITE,true);title.setMaxLines(1);u.flex(bar,title);
        TextView badge=u.label("Provider player",12,PINK,true);u.pad(badge,12,0);bar.addView(badge);
        frame.addView(bar,M,u.d(54));
        body=new FrameLayout(this);u.flex(frame,body);
        if(Build.VERSION.SDK_INT>=33)getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0,this::back);
        load();
    }

    private void load(){
        dispose();
        int key=generation;
        ready=false;
        body.removeAllViews();
        try{
            String id=Catalog.id(getIntent().getStringExtra("selection"));
            request=Service.selection(new Catalog.Item(Catalog.MOV,id,"","","",""))
                .put("mode","select").put("path",url.substring(Service.ORIGIN.length()));
            script=MovPages.readScript(this);
            web=MovPages.create(this);
            web.setBackgroundColor(Color.BLACK);
            web.setWebViewClient(new MovPages.LocalNavigation(){
                @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){
                    if(r.isForMainFrame())return !url.equals(r.getUrl().toString());
                    return super.shouldOverrideUrlLoading(v,r);
                }
                @Override public void onReceivedError(WebView v,WebResourceRequest req,WebResourceError error){
                    if(req.isForMainFrame()&&generation==key)failed();
                }
                @Override public boolean onRenderProcessGone(WebView v,RenderProcessGoneDetail detail){
                    if(generation==key)failed();
                    return true;
                }
            });
            web.setWebChromeClient(new WebChromeClient(){
                @Override public void onShowCustomView(View view,CustomViewCallback callback){
                    if(fullscreen!=null||!ready){callback.onCustomViewHidden();return;}
                    fullscreen=view;exit=callback;root.addView(view,M,M);
                    WindowCompat.getInsetsController(getWindow(),root).hide(androidx.core.view.WindowInsetsCompat.Type.systemBars());
                }
                @Override public void onHideCustomView(){leaveFullscreen();}
                @Override public void onPermissionRequest(PermissionRequest req){req.deny();}
            });
            body.addView(web,M,M);
            FrameLayout loading=new FrameLayout(this);loading.setBackgroundColor(BG);loading.setClickable(true);
            u.layer(loading,new ProgressBar(this),u.d(40),u.d(40),Gravity.CENTER);body.addView(loading,M,M);
            web.loadUrl(url);
            main.postDelayed(()->inspect(key,loading),300);
            main.postDelayed(()->{if(key==generation&&!ready)failed();},18000);
        }catch(Exception e){failed();}
    }
    private void inspect(int key,View loading){
        if(generation!=key||web==null||ready)return;
        if(!url.equals(web.getUrl())){main.postDelayed(()->inspect(key,loading),300);return;}
        MovPages.evaluate(web,script,request,0,raw->{
            if(generation!=key||web==null||ready)return;
            try{
                if(raw!=null&&!raw.equals("null")){
                    JSONObject data=new JSONObject(raw);
                    if(data.optBoolean("ready")){
                        body.removeView(loading);ready=true;return;
                    }
                    if(data.optBoolean("pickedSeason"))request.put("pickedSeason",true);
                    if(data.optBoolean("pickedEpisode"))request.put("pickedEpisode",true);
                }
                main.postDelayed(()->inspect(key,loading),300);
            }catch(JSONException e){failed();}
        });
    }
    private void failed(){
        dispose();body.removeAllViews();
        LinearLayout box=u.stack(false);u.pad(box,22,12);
        box.addView(u.label("The provider couldn’t open this video.",16,WHITE,true));
        u.space(box,14);box.addView(u.button("Retry",0,true,this::load));
        u.layer(body,box,M,W,Gravity.CENTER);
    }
    private void leaveFullscreen(){
        if(fullscreen==null)return;
        root.removeView(fullscreen);fullscreen=null;
        WindowCompat.getInsetsController(getWindow(),root).show(androidx.core.view.WindowInsetsCompat.Type.systemBars());
        WebChromeClient.CustomViewCallback callback=exit;exit=null;callback.onCustomViewHidden();
    }
    private void dispose(){
        generation++;main.removeCallbacksAndMessages(null);leaveFullscreen();
        if(web!=null){body.removeView(web);web.destroy();web=null;}
    }
    private void back(){if(fullscreen!=null)leaveFullscreen();else finish();}
    @Override public void onBackPressed(){back();}
    @Override protected void onPause(){if(web!=null)web.onPause();super.onPause();}
    @Override protected void onResume(){super.onResume();if(web!=null)web.onResume();}
    @Override protected void onDestroy(){dispose();if(u!=null)u.close();super.onDestroy();}
}
