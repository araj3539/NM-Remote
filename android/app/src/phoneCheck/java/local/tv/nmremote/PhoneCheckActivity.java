package local.tv.nmremote;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.widget.*;
import androidx.core.view.WindowCompat;
import java.util.concurrent.*;
import static local.tv.nmremote.Ui.*;

public class PhoneCheckActivity extends Activity {
    private final ExecutorService pool=Executors.newFixedThreadPool(3);
    private final TextView[] result=new TextView[PhoneCheck.LABELS.length];
    private TextView copy,run;
    private int remaining;
    private Ui ui;

    PhoneCheck checks(){return new PhoneCheck(Service::fetch);}

    @Override protected void onCreate(Bundle saved){
        super.onCreate(saved);
        WindowCompat.setDecorFitsSystemWindows(getWindow(),false);
        ui=new Ui(this);
        ScrollView scroll=new ScrollView(this);
        scroll.setBackgroundColor(BG);
        ui.insets(scroll,false);
        LinearLayout page=ui.stack(false);
        ui.pad(page,22,30);
        scroll.addView(page,M,W);
        setContentView(scroll);
        LinearLayout brand=ui.stack(true);
        brand.addView(ui.icon(R.drawable.ic_brand,PINK),ui.d(26),ui.d(26));
        ui.space(brand,10);
        brand.addView(ui.label("NM REMOTE   /   PHONE CHECK",12,PINK,true));
        page.addView(brand,M,W);
        ui.space(page,22);
        page.addView(ui.label("Service check",30,WHITE,true));
        ui.space(page,10);
        page.addView(ui.label("Test NetMirror on this phone using NM Remote’s network code. The checks can take up to 35 seconds.",15,DIM,false));
        ui.space(page,24);
        for(int i=0;i<result.length;i++){
            LinearLayout card=ui.stack(false);
            card.setBackground(ui.round(PLATE,16));
            ui.pad(card,16,14);
            card.addView(ui.label(PhoneCheck.LABELS[i],16,WHITE,true));
            ui.space(card,6);
            result[i]=ui.label("Ready",14,DIM,false);
            card.addView(result[i],M,W);
            page.addView(card,M,W);
            ui.space(page,10);
        }
        ui.space(page,10);
        run=ui.button("Run checks",0,true,this::start);
        page.addView(run,M,W);
        ui.space(page,10);
        copy=ui.button("Copy results",0,false,this::copy);
        copy.setVisibility(android.view.View.GONE);
        page.addView(copy,M,W);
        ui.space(page,18);
        TextView privacy=ui.label("Contacts mobiledetects.com, mobiledetect.app, net90.cc and tv.imgcdn.kim. No login, video requests or automatic report uploads.",13,DIM,false);
        privacy.setGravity(Gravity.CENTER);
        page.addView(privacy,M,W);
    }

    private void start(){
        if(remaining!=0)return;
        remaining=result.length;
        run.setEnabled(false);
        run.setText("Checking…");
        copy.setVisibility(android.view.View.GONE);
        PhoneCheck test=checks();
        for(int i=0;i<result.length;i++){
            int index=i;
            result[i].setText("Waiting for a response…");
            pool.execute(()->{
                long start=SystemClock.elapsedRealtime();
                String summary=test.check(index);
                long elapsed=SystemClock.elapsedRealtime()-start;
                runOnUiThread(()->{
                    if(isFinishing()||isDestroyed())return;
                    result[index].setText(summary+" · "+elapsed+" ms");
                    if(--remaining==0){
                        run.setEnabled(true);
                        run.setText("Run again");
                        copy.setVisibility(android.view.View.VISIBLE);
                    }
                });
            });
        }
    }

    private void copy(){
        StringBuilder summary=new StringBuilder("NM Check "+BuildConfig.VERSION_NAME);
        for(int i=0;i<result.length;i++)
            summary.append('\n').append(PhoneCheck.LABELS[i]).append(" — ").append(result[i].getText());
        getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("NM Check",summary));
        if(android.os.Build.VERSION.SDK_INT<33)Toast.makeText(this,"Results copied",Toast.LENGTH_SHORT).show();
    }

    @Override protected void onDestroy(){pool.shutdownNow();ui.close();super.onDestroy();}
}
