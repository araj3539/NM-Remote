package local.tv.nmremote;

import android.annotation.SuppressLint;
import android.app.*;
import android.content.Context;
import android.os.*;
import android.view.*;
import android.webkit.*;
import java.io.*;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import org.json.*;

/** Android's page renderer owns the site session. No cookie export, native JS bridge or request interception. */
final class SiteReader implements Net11.Reader {
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Context context;
    private volatile boolean closed;
    private Job running;
    private WebView savedPage;
    private String savedPath,savedTitle;
    private final Runnable expire=this::discard;
    private String script;
    private AlertDialog verification;

    SiteReader(Context context){this.context=context.getApplicationContext();}

    private void discard(){
        main.removeCallbacks(expire);
        if(savedPage!=null){savedPage.destroy();savedPage=null;}
    }

    @SuppressLint("SetJavaScriptEnabled")
    private WebView create(){
        WebView view=new WebView(context);
        WebSettings settings=view.getSettings();
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setMediaPlaybackRequiresUserGesture(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setDomStorageEnabled(true);
        settings.setJavaScriptEnabled(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(view,false);
        view.setDownloadListener((url,agent,disposition,mime,length)->{});
        return view;
    }

    private static class Restricted extends WebViewClient {
        @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest request){
            return request.isForMainFrame()&&!Net11.sameSite(request.getUrl().toString());
        }
    }

    @Override public synchronized JSONObject read(int section,String title,boolean play)throws Exception{
        if(closed||Thread.currentThread().isInterrupted())throw new InterruptedException();
        if(!title.isEmpty()&&!title.equals(Catalog.id(title)))throw new Service.Notice(Net11.NO_SOURCE);
        if(script==null){
            try(InputStream in=context.getAssets().open("catalogue.js");ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buffer=new byte[4096];
                for(int n;(n=in.read(buffer))!=-1;)out.write(buffer,0,n);
                script=new String(out.toByteArray(),StandardCharsets.UTF_8);
            }
        }
        Job job=new Job(Net11.PATHS[section],title,play);
        main.post(job::start);
        try{return job.result.get(play?16:10,TimeUnit.SECONDS);}
        catch(TimeoutException timeout){throw new SocketTimeoutException();}
        catch(ExecutionException failure){throw new Service.Notice("Couldn’t load the net11.cc catalogue.");}
        finally{job.result.cancel(false);main.post(job::stop);}
    }

    private final class Job extends Restricted {
        final String path,title;
        final boolean play;
        final CompletableFuture<JSONObject> result=new CompletableFuture<>();
        final Runnable poll=this::inspect;
        WebView view;
        boolean reuse;
        String stage="catalogue",name="";
        int attempts;
        Job(String path,String title,boolean play){this.path=path;this.title=title;this.play=play;}
        void start(){
            if(closed||result.isDone()){result.cancel(false);return;}
            running=this;
            try{
                // Keep the same selection even when reloading Home would shuffle it away.
                if(savedPage!=null&&!title.isEmpty()&&path.equals(savedPath)&&
                        (savedTitle.isEmpty()||title.equals(savedTitle))){
                    main.removeCallbacks(expire);
                    view=savedPage;savedPage=null;
                    view.setWebViewClient(this);view.onResume();
                    if(!savedTitle.isEmpty())stage="details";
                    main.post(poll);return;
                }
                discard();
                view=create();view.setWebViewClient(this);
                int w=context.getResources().getDisplayMetrics().widthPixels;
                int h=context.getResources().getDisplayMetrics().heightPixels;
                view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
                view.layout(0,0,w,h);
                view.loadUrl(Net11.SITE+path);
                main.postDelayed(poll,350);
            }catch(RuntimeException e){result.completeExceptionally(e);}
        }
        @Override public boolean onRenderProcessGone(WebView web,RenderProcessGoneDetail detail){
            if(web==savedPage){discard();return true;}
            reuse=false;
            result.completeExceptionally(new IOException());stop();return true;
        }
        void inspect(){
            if(view==null||result.isDone())return;
            if(!Net11.sameSite(view.getUrl())){main.postDelayed(poll,350);return;}
            String call=script+"("+JSONObject.quote(path)+","+JSONObject.quote(title)+","+play+","+JSONObject.quote(stage)+")";
            view.evaluateJavascript(call,raw->{
                if(view==null||result.isDone())return;
                try{
                    if(raw!=null&&!raw.equals("null")&&raw.length()<2097152){
                        JSONObject data=new JSONObject(raw);
                        if(data.has("stage")){
                            stage=data.getString("stage");name=data.optString("title");attempts=0;
                        }else{
                            if(data.has("source")&&!data.has("title"))data.put("title",name);
                            reuse=!play&&(data.has("rows")||data.has("title"));
                            result.complete(data);return;
                        }
                    }
                    if(++attempts>=(stage.equals("playing")?22:16)){result.complete(new JSONObject());return;}
                    main.postDelayed(poll,350);
                }catch(JSONException e){result.completeExceptionally(e);}
            });
        }
        void stop(){
            main.removeCallbacks(poll);
            if(view!=null){
                if(reuse&&!closed&&!result.isCancelled()){
                    discard();view.onPause();savedPage=view;savedPath=path;savedTitle=title;
                    main.postDelayed(expire,90000);
                }else view.destroy();
                view=null;
            }
            if(running==this)running=null;
        }
    }

    // Only displayed after the user chooses Verify. The app never reads the verification form.
    void verify(Activity activity,Runnable refresh){
        if(closed||verification!=null)return;
        discard();
        WebView view=create();
        AlertDialog dialog=new AlertDialog.Builder(activity).setTitle("Verify on net11.cc")
            .setView(view).setNegativeButton("Cancel",null).setPositiveButton("Retry Home",(d,i)->refresh.run()).create();
        verification=dialog;
        dialog.setOnDismissListener(d->{
            verification=null;
            if(view.getParent() instanceof ViewGroup parent)parent.removeView(view);
            view.destroy();
        });
        view.setWebViewClient(new Restricted(){
            @Override public void onPageFinished(WebView web,String url){
                if(verification!=dialog||!Net11.sameSite(url)||!"/home".equals(android.net.Uri.parse(url).getPath()))return;
                web.evaluateJavascript("location.origin==='https://net11.cc' && !!document.querySelector('.lolomoRow .title-card img')",ok->{
                    if(verification==dialog&&dialog.isShowing()&&"true".equals(ok)){dialog.dismiss();refresh.run();}
                });
            }
            @Override public boolean onRenderProcessGone(WebView web,RenderProcessGoneDetail detail){
                dialog.dismiss();return true;
            }
        });
        dialog.show();
        dialog.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT);
        view.loadUrl(Net11.SITE+"/home");
    }

    void close(){
        closed=true;
        discard();
        if(running!=null){running.result.cancel(false);running.stop();}
        if(verification!=null)verification.dismiss();
    }
}
