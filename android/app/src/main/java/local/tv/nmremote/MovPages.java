package local.tv.nmremote;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.os.*;
import android.view.*;
import android.webkit.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import org.json.*;

/** Render the public catalogue only. Native views sit above this temporary view. */
final class MovPages implements Service.Reader {
    private final Activity host;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private String script;
    private volatile boolean closed;
    private PageJob current;
    MovPages(Activity host){this.host=host;}

    @SuppressLint("SetJavaScriptEnabled")
    static WebView create(Activity activity){
        WebView view=new WebView(activity);
        WebSettings s=view.getSettings();
        s.setAllowContentAccess(false);
        s.setAllowFileAccess(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setSupportMultipleWindows(true); // No onCreateWindow handler. Popups are rejected.
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setJavaScriptEnabled(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(view,false);
        view.setDownloadListener((url,ua,disposition,type,size)->{});
        return view;
    }

    static class LocalNavigation extends WebViewClient {
        @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest request){
            String url=request.getUrl().toString();
            if(request.isForMainFrame())return !Service.sameSite(url);
            return !"https".equals(request.getUrl().getScheme())&&!"about:blank".equals(url);
        }
    }

    static String readScript(Activity owner)throws IOException{
        try(InputStream in=owner.getAssets().open("mov.js");ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buffer=new byte[4096];
            for(int n;(n=in.read(buffer))!=-1;)out.write(buffer,0,n);
            return new String(out.toByteArray(),StandardCharsets.UTF_8);
        }
    }

    static void evaluate(WebView view,String script,JSONObject request,int tick,ValueCallback<String> callback){
        String payload=request.toString().replace("\u2028","\\u2028").replace("\u2029","\\u2029");
        view.evaluateJavascript(script+"("+payload+","+tick+")",callback);
    }

    @Override public synchronized JSONObject load(String path,JSONObject action)throws Exception{
        if(closed||Thread.currentThread().isInterrupted())throw new InterruptedException();
        if(!path.startsWith("/")||!Service.sameSite(Service.ORIGIN+path))throw new Service.Notice("Invalid catalogue address.");
        if(script==null)script=readScript(host);
        PageJob job=new PageJob(path,action.put("path",path));
        handler.post(job::start);
        try{return job.result.get(16,TimeUnit.SECONDS);}
        catch(TimeoutException timeout){throw new Service.Notice("NetMirror took too long to respond. Try again.");}
        catch(ExecutionException e){
            if(e.getCause() instanceof Service.Notice notice)throw notice;
            throw new Service.Notice("The catalogue could not load. Check Android System WebView and try again.");
        }finally{job.result.cancel(false);handler.post(job::stop);}
    }

    private final class PageJob extends LocalNavigation {
        final CompletableFuture<JSONObject> result=new CompletableFuture<>();
        final String path;
        final JSONObject request;
        final Runnable poll=this::inspect;
        WebView view;
        int tick,retries;
        PageJob(String path,JSONObject request){this.path=path;this.request=request;}
        void start(){
            if(closed||host.isDestroyed()||result.isDone()){result.cancel(false);return;}
            current=this;
            try{
                view=create(host);
                view.setWebViewClient(this);
                view.setFocusable(false);
                view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
                view.setAlpha(0);
                ViewGroup window=host.findViewById(android.R.id.content);
                window.addView(view,0,new ViewGroup.LayoutParams(-1,-1));
                view.loadUrl(Service.ORIGIN+path);
                handler.postDelayed(poll,300);
            }catch(RuntimeException e){result.completeExceptionally(e);}
        }
        @Override public void onReceivedError(WebView web,WebResourceRequest req,WebResourceError error){
            if(!req.isForMainFrame()||result.isDone())return;
            if(retries++==0 && (error.getErrorCode()==ERROR_CONNECT || error.getErrorCode()==ERROR_TIMEOUT ||
                error.getErrorCode()==ERROR_IO)){
                handler.postDelayed(()->{if(view!=null&&!result.isDone())view.loadUrl(Service.ORIGIN+path);},600);
                return;
            }
            result.completeExceptionally(new Service.Notice("NetMirror could not load this page. Please try again."));
        }
        @Override public void onReceivedHttpError(WebView web,WebResourceRequest req,WebResourceResponse response){
            if(req.isForMainFrame())result.completeExceptionally(new Service.Notice("NetMirror returned HTTP "+response.getStatusCode()+"."));
        }
        @Override public boolean onRenderProcessGone(WebView web,RenderProcessGoneDetail detail){
            result.completeExceptionally(new IOException());stop();return true;
        }
        void inspect(){
            if(view==null||result.isDone())return;
            if(!Service.sameSite(view.getUrl())){handler.postDelayed(poll,250);return;}
            evaluate(view,script,request,tick,raw->{
                if(view==null||result.isDone())return;
                try{
                    if(raw!=null&&!raw.equals("null")&&raw.length()<2097152){
                        JSONObject out=new JSONObject(raw);
                        if(out.has("error"))throw new JSONException("Unsupported page");
                        boolean again=false;
                        if(out.has("scroll")){
                            request.put("scroll",out.getInt("scroll"));again=true;
                        }
                        for(String flag:new String[]{"clicked","pickedSeason","pickedEpisode"}){
                            if(out.optBoolean(flag)){request.put(flag,true);again=true;tick=0;}
                        }
                        if(!again){result.complete(out);return;}
                    }else if(view.getProgress()>=80)tick++;
                    handler.postDelayed(poll,205);
                }catch(JSONException e){result.completeExceptionally(e);}
            });
        }
        void stop(){
            handler.removeCallbacks(poll);
            if(view!=null){
                if(view.getParent() instanceof ViewGroup parent)parent.removeView(view);
                view.destroy();view=null;
            }
            if(current==this)current=null;
        }
    }

    void close(){
        closed=true;
        if(current!=null){current.result.cancel(false);current.stop();}
    }
}
