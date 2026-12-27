package local.tv.nmremote;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.widget.ProgressBar;
import androidx.core.content.FileProvider;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import static local.tv.nmremote.UpdateFeed.Release;

/** A separate worker keeps updates independent of catalogue navigation and sign-in. */
final class AppUpdates {
    static final long DAY=TimeUnit.DAYS.toMillis(1);
    private final Activity activity;
    private final UpdateFeed feed;
    private final Consumer<Boolean> badge;
    private final SharedPreferences prefs;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final File directory;
    private Release latest;
    private AlertDialog dialog;
    private boolean checking,interactive,requestingPermission,closed;
    private long lastAttempt;
    private int job;
    private File ready;

    AppUpdates(Activity activity,UpdateFeed feed,Consumer<Boolean> badge){
        this.activity=activity;
        this.feed=feed;
        this.badge=badge;
        prefs=activity.getSharedPreferences("android_updates",Context.MODE_PRIVATE);
        directory=new File(activity.getCacheDir(),"updates");
        try{latest=UpdateFeed.parse(prefs.getString("release",""));}
        catch(Exception ignored){prefs.edit().clear().apply();}
        worker.execute(()->{
            File[] old=directory.listFiles();
            if(old!=null)for(File file:old)
                if(file.lastModified()<System.currentTimeMillis()-DAY)file.delete();
        });
    }

    boolean available(){return latest!=null && latest.newerThan(BuildConfig.VERSION_CODE);}

    void resume(){
        if(requestingPermission){
            requestingPermission=false;
            if(activity.getPackageManager().canRequestPackageInstalls())install();
            else message("Update paused","Android didn’t grant permission. Tap Update when you’re ready to try again.");
            return;
        }
        long now=System.currentTimeMillis();
        long age=now-prefs.getLong("checked",0);
        if((age>=DAY || age<0) && (lastAttempt==0 || now-lastAttempt>=TimeUnit.MINUTES.toMillis(15)))
            check(false);
    }

    private boolean active(){return !closed && !activity.isFinishing() && !activity.isDestroyed();}

    void check(boolean manual){
        if(manual){
            interactive=true;
            show(new AlertDialog.Builder(activity).setTitle("Checking for updates…")
                .setMessage("Installed version "+BuildConfig.VERSION_NAME)
                .setNegativeButton("Close",(d,i)->interactive=false)
                .setOnCancelListener(d->interactive=false));
        }
        if(checking)return;
        checking=true;
        lastAttempt=System.currentTimeMillis();
        worker.execute(()->{
            try {
                String raw=feed.read();
                Release result=UpdateFeed.parse(raw);
                ui.post(()->{
                    if(!active())return;
                    if(!result.equals(latest))ready=null;
                    latest=result;
                    prefs.edit().putString("release",raw).putLong("checked",System.currentTimeMillis()).apply();
                    badge.accept(available());
                    finishCheck(true);
                });
            }catch(Exception e){ui.post(()->{if(active())finishCheck(false);});}
        });
    }

    private void finishCheck(boolean success){
        checking=false;
        if(!interactive)return;
        interactive=false;
        if(!success)show(new AlertDialog.Builder(activity).setTitle("Couldn’t check for updates")
            .setMessage("Check your connection to GitHub and try again.")
            .setNegativeButton("Close",null).setPositiveButton("Retry",(d,i)->check(true)));
        else if(available())offer();
        else message("You’re up to date","NM Remote "+BuildConfig.VERSION_NAME+" is installed.");
    }

    private void show(AlertDialog.Builder builder){
        if(!active())return;
        if(dialog!=null)dialog.dismiss();
        dialog=builder.show();
    }

    private void message(String title,String body){
        show(new AlertDialog.Builder(activity).setTitle(title).setMessage(body).setPositiveButton("OK",null));
    }

    void offer(){
        if(!available())return;
        if(ready!=null && ready.isFile()){confirmInstall();return;}
        Release release=latest;
        String size=String.format(Locale.getDefault(),"%.1f MB",release.bytes()/1000000.0);
        String body="Version "+BuildConfig.VERSION_NAME+" → "+release.version()+"   ·   "+size;
        if(!release.notes().isEmpty())body+="\n\n"+release.notes();
        show(new AlertDialog.Builder(activity).setTitle("Update NM Remote")
            .setMessage(body+"\n\nDownload from GitHub? Android will ask before installing.")
            .setNegativeButton("Later",null)
            .setPositiveButton("Download",(d,i)->download(release)));
    }

    private void download(Release release){
        if(!release.equals(latest) || !available()){check(true);return;}
        int current=++job;
        ProgressBar bar=new ProgressBar(activity,null,android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        int margin=Math.round(24*activity.getResources().getDisplayMetrics().density);
        bar.setPadding(margin,margin,margin,margin);
        Future<?> task=worker.submit(()->{
            File apk=null;
            try {
                if(!directory.isDirectory() && !directory.mkdirs())throw new IOException();
                apk=File.createTempFile("nm-", ".apk",directory);
                feed.download(release,apk,percent->ui.post(()->{
                    if(active()&&current==job)bar.setProgress(percent);
                }));
                verifyArchive(activity,apk,release);
                File verified=apk;
                ui.post(()->{
                    if(!active() || current!=job || !release.equals(latest)){
                        verified.delete();
                        if(active()&&current==job)check(true);
                        return;
                    }
                    ready=verified;
                    confirmInstall();
                });
            }catch(Exception e){
                if(apk!=null)apk.delete();
                ui.post(()->{
                    if(!active()||current!=job)return;
                    show(new AlertDialog.Builder(activity).setTitle("Update unavailable")
                        .setMessage("Couldn’t download or verify the APK. Your installed version is unchanged.")
                        .setNegativeButton("Close",null).setPositiveButton("Retry",(d,i)->check(true)));
                });
            }
        });
        Runnable cancel=()->{job++;task.cancel(true);};
        show(new AlertDialog.Builder(activity).setTitle("Downloading "+release.version()).setView(bar)
            .setNegativeButton("Cancel",(d,i)->cancel.run()).setOnCancelListener(d->cancel.run()));
    }

    @SuppressWarnings("deprecation")
    private static Signature[] signatures(PackageInfo info){
        if(Build.VERSION.SDK_INT>=28)
            return info.signingInfo==null?null:info.signingInfo.getApkContentsSigners();
        return info.signatures;
    }

    @SuppressWarnings("deprecation")
    static void verifyArchive(Context context,File apk,Release release)throws Exception{
        PackageManager pm=context.getPackageManager();
        int flags=Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;
        PackageInfo installed=pm.getPackageInfo(context.getPackageName(),flags);
        PackageInfo incoming=pm.getPackageArchiveInfo(apk.getAbsolutePath(),flags);
        verifyIdentity(installed,incoming,release);
    }

    @SuppressWarnings("deprecation")
    static void verifyIdentity(PackageInfo installed,PackageInfo incoming,Release release)throws IOException{
        if(incoming==null || !installed.packageName.equals(incoming.packageName)
                || !release.version().equals(incoming.versionName))throw new IOException();
        long oldCode=Build.VERSION.SDK_INT>=28?installed.getLongVersionCode():installed.versionCode;
        long newCode=Build.VERSION.SDK_INT>=28?incoming.getLongVersionCode():incoming.versionCode;
        Signature[] trusted=signatures(installed);
        if(newCode!=release.code() || newCode<=oldCode || trusted==null || trusted.length==0
                || !Arrays.equals(trusted,signatures(incoming)))throw new IOException();
    }

    private void confirmInstall(){
        show(new AlertDialog.Builder(activity).setTitle("Update verified")
            .setMessage("Install NM Remote "+latest.version()+"? If prompted, allow NM Remote to install apps from this source.")
            .setNegativeButton("Later",null).setPositiveButton("Install",(d,i)->install()));
    }

    private void install(){
        if(ready==null || !ready.isFile()){ready=null;offer();return;}
        try {
            if(!activity.getPackageManager().canRequestPackageInstalls()){
                requestingPermission=true;
                activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:"+activity.getPackageName())));
                return;
            }
            Uri uri=FileProvider.getUriForFile(activity,activity.getPackageName()+".updates",ready);
            Intent installer=new Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri,"application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(installer);
        }catch(RuntimeException e){
            requestingPermission=false;
            message("Couldn’t start installation","Check the app installation settings on this phone and try again.");
        }
    }

    void close(){
        closed=true;job++;
        if(dialog!=null)dialog.dismiss();
        worker.shutdownNow();
        ui.removeCallbacksAndMessages(null);
    }
}
