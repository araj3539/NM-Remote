package local.tv.nmremote;

import android.app.Activity;
import android.graphics.*;
import android.graphics.drawable.*;
import android.content.res.ColorStateList;
import android.text.TextUtils;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import androidx.core.view.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import android.util.LruCache;
import static android.view.ViewGroup.LayoutParams.*;

final class Ui {
    static final int BG=0xff090c15, PLATE=0xff191e2d, DIM=0xffaeb5c7, WHITE=0xfffafaff,
        HOT=0xffed3154, PINK=0xffff637e, LINE=0xff293044, M=MATCH_PARENT, W=WRAP_CONTENT;
    final Activity ctx;
    final Typeface body, display;
    final float density;
    final int width;
    private final ExecutorService loaders=Executors.newFixedThreadPool(4);
    private final LruCache<String,Bitmap> cache=new LruCache<>(24*1024*1024) {
        protected int sizeOf(String key,Bitmap bmp) { return bmp.getAllocationByteCount(); }
    };
    Ui(Activity ctx) {
        this.ctx=ctx;
        density=ctx.getResources().getDisplayMetrics().density;
        width=ctx.getResources().getConfiguration().screenWidthDp;
        body=Typeface.createFromAsset(ctx.getAssets(),"Body.ttf");
        display=Typeface.createFromAsset(ctx.getAssets(),"Display.ttf");
    }
    int d(float n){return Math.round(n*density);}
    void pad(View v,int x,int y){v.setPadding(d(x),d(y),d(x),d(y));}
    void insets(View v, boolean player) {
        ViewCompat.setOnApplyWindowInsetsListener(v,(view,window)->{
            int types=WindowInsetsCompat.Type.systemBars()|WindowInsetsCompat.Type.displayCutout();
            androidx.core.graphics.Insets i=player ? window.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.displayCutout())
                :window.getInsets(types|WindowInsetsCompat.Type.ime());
            view.setPadding(i.left,i.top,i.right,i.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
    }
    void keyboard(View v,boolean show) {
        InputMethodManager manager=ctx.getSystemService(InputMethodManager.class);
        if(show) { v.requestFocus(); v.post(()->manager.showSoftInput(v,InputMethodManager.SHOW_IMPLICIT)); }
        else manager.hideSoftInputFromWindow(v.getWindowToken(),0);
    }
    LinearLayout stack(boolean horizontal) {
        LinearLayout l=new LinearLayout(ctx);
        l.setOrientation(horizontal?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        if(horizontal) l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }
    void space(LinearLayout l,int size){l.addView(new Space(ctx),d(size),d(size));}
    void flex(LinearLayout parent,View child) {
        boolean h=parent.getOrientation()==LinearLayout.HORIZONTAL;
        parent.addView(child,new LinearLayout.LayoutParams(h?0:M,h?W:0,1));
    }
    void layer(FrameLayout p,View v,int w,int h,int gravity){p.addView(v,new FrameLayout.LayoutParams(w,h,gravity));}
    GradientDrawable round(int color,int radius) {
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(color); bg.setCornerRadius(d(radius)); return bg;
    }
    void click(View v,Runnable action){
        v.setFocusable(true);
        v.setForeground(new RippleDrawable(ColorStateList.valueOf(0x45ffffff),null,round(WHITE,12)));
        v.setOnClickListener(a->action.run());
    }
    TextView label(String s,int size,int color,boolean bold){
        TextView v=new TextView(ctx);
        v.setText(s); v.setTextSize(size); v.setTextColor(color);
        v.setTypeface(bold?display:body);
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setIncludeFontPadding(false);
        return v;
    }
    TextView button(String s,int icon,boolean active,Runnable action){
        TextView v=label(s,15,WHITE,true);
        v.setGravity(Gravity.CENTER);
        v.setBackground(round(active?HOT:PLATE,14));
        v.setMinHeight(d(50)); pad(v,12,10);
        if(icon!=0) {
            Drawable dr=ctx.getDrawable(icon).mutate();
            dr.setBounds(0,0,d(19),d(19));
            v.setCompoundDrawables(dr,null,null,null); v.setCompoundDrawablePadding(d(5));
        }
        click(v,action);
        return v;
    }
    ImageView icon(int res,int color) {
        ImageView image=new ImageView(ctx);
        image.setImageResource(res); image.setColorFilter(color);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        return image;
    }
    ImageView control(int res,String description,Runnable action) {
        ImageView v=icon(res,WHITE); v.setContentDescription(description);
        pad(v,12,12); click(v,action); return v;
    }
    View fade() {
        View view=new View(ctx);
        view.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00090c15,0x34090c15,0xec090c15,BG}));
        return view;
    }
    ImageView cover(int radius) {
        ImageView v=new ImageView(ctx);
        v.setScaleType(ImageView.ScaleType.CENTER_CROP);
        v.setBackground(round(PLATE,radius)); v.setClipToOutline(true);
        v.setImageResource(R.drawable.dusk);
        return v;
    }
    void art(ImageView v,String url,boolean large) {
        v.setTag(url);
        v.setImageResource(R.drawable.dusk);
        if (url.isEmpty()) return;
        String key=(large?"big":"card")+url;
        Bitmap ready=cache.get(key);
        if(ready!=null){v.setImageBitmap(ready);return;}
        if(loaders.isShutdown()) return;
        loaders.execute(()->{
            if(!url.equals(v.getTag())) return;
            try {
                Bitmap result=cache.get(key);
                if(result==null) {
                    byte[] data=Service.fetch(url,Collections.emptyMap(),7500,3*1024*1024);
                    BitmapFactory.Options opt=new BitmapFactory.Options();
                    opt.inJustDecodeBounds=true;
                    BitmapFactory.decodeByteArray(data,0,data.length,opt);
                    if(opt.outWidth<1||opt.outHeight<1||opt.outWidth>4096||opt.outHeight>4096)return;
                    opt.inJustDecodeBounds=false;
                    opt.inSampleSize=1;
                    while(Math.max(opt.outWidth,opt.outHeight)/opt.inSampleSize>(large?1440:640))opt.inSampleSize*=2;
                    result=BitmapFactory.decodeByteArray(data,0,data.length,opt);
                    if(result==null) return;
                    cache.put(key,result);
                }
                Bitmap bmp=result;
                ctx.runOnUiThread(()->{
                    if(!ctx.isDestroyed()&&url.equals(v.getTag())) {
                        v.setImageBitmap(bmp); v.setAlpha(.4f); v.animate().alpha(1f).setDuration(200);
                    }
                });
            } catch(IOException | RuntimeException ignored) { /* Keep the bundled dusk artwork. */ }
        });
    }
    void close(){loaders.shutdownNow();cache.evictAll();}
}
