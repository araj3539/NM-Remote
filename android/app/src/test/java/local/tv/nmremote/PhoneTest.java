package local.tv.nmremote;

import android.graphics.*;
import android.view.*;
import android.widget.*;
import android.os.Looper;
import java.io.*;
import java.util.*;
import java.time.Duration;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w390dp-h844dp-port-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PhoneTest {
    static volatile boolean offline;
    static volatile int offeredCode;
    static final java.util.concurrent.atomic.AtomicInteger sessions=new java.util.concurrent.atomic.AtomicInteger();
    static class Fixture extends Service {
        @Override JSONObject exchange(String r,Map<String,String> headers)throws Exception{
            if (r.equals("otp.php")){
                sessions.incrementAndGet();
                return new JSONObject().put("status","ok").put("usertoken","test");
            }
            if (offline) throw new IOException();
            if(r.equals("main.php"))return new JSONObject("""
                {"status":"otp","slider":[{"id":"42","title":"The Last Crossing","desc":"A fishing town prepares for the last crossing of the season.","year":"2025","runtime":"1h 42m","hdsd":"HD"},{"id":43,"title":"The Coast","year":"2026"}],
                "post":[{"cate":"Documentaries","ids":[{"id":"42","t":"The Last Crossing"},{"id":"43","t":"The Coast"},{"id":"44","t":"Evening"}]},
                {"cate":"New releases","ids":[{"id":"45","t":"Nightfall"},{"id":"46","t":"The Summit"}]}]}
                """);
            if(r.startsWith("post.php"))return new JSONObject("""
                {"status":"ok","title":"The Last Crossing","season":[{"id":"s1","s":"Season 1"},{"id":"s2","s":"Season 2"}],
                "episodes":[{"id":"a","title":"Homeward"}],"description":"A fishing town prepares for the last crossing of the season."}
                """);
            if(r.startsWith("episodes.php"))return new JSONObject("""
                {"status":"ok","episodes":[{"id":"b","title":"Open water"}]}
                """);
            if(r.startsWith("search.php"))return new JSONObject("""
                {"status":"y","searchResult":[{"id":42,"t":"The Coast"}]}
                """);
            if(r.equals("player.php?id=42"))return new JSONObject("""
                {"status":"ok","video_link":"https://example.invalid/local.m3u8","title":"The Last Crossing"}
                """);
            return new JSONObject("{}");
        }
    }
    public static class Phone extends MainActivity {
        @Override Service anonymous(){return new Fixture();}
        @Override UpdateFeed updateFeed(){
            return new UpdateFeed(){
                @Override String read() throws IOException {
                    if(offline)throw new IOException();
                    return UpdateFeedTest.manifest(offeredCode);
                }
            };
        }
    }
    ActivityController<Phone> controller;
    View root;
    private void start(boolean disconnected){
        offline=disconnected;
        offeredCode=BuildConfig.VERSION_CODE+1;
        sessions.set(0);
        controller=Robolectric.buildActivity(Phone.class).setup();
        root=controller.get().getWindow().getDecorView();
    }
    @After public void stop(){if(controller!=null)controller.pause().stop().destroy();}
    private View find(View v,String value){
        if(v instanceof TextView t && value.contentEquals(t.getText()))return v;
        if(v.getContentDescription()!=null&&value.contentEquals(v.getContentDescription()))return v;
        if(v instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++){
            View result=find(group.getChildAt(i),value);if(result!=null)return result;
        }
        return null;
    }
    private View waitFor(String text)throws Exception{
        for(int i=0;i<100;i++){
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(65));
            View v=find(root,text);
            if(v!=null)return v;
            Thread.sleep(10);
        }
        throw new AssertionError("Missing view "+text);
    }
    private void capture(String name)throws Exception{
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200));
        Bitmap b=Bitmap.createBitmap(root.getWidth(),root.getHeight(),Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(b));
        File dir=new File("build/phone-tests");dir.mkdirs();
        try(FileOutputStream out=new FileOutputStream(new File(dir,name+".png"))){
            b.compress(Bitmap.CompressFormat.PNG,100,out);
        }
    }

    @Test public void updateOfferDoesNotBlockHomeOrDownloadByItself()throws Exception{
        start(false);
        waitFor("Documentaries");
        for(int i=0;i<100 && find(root,"Update").getVisibility()!=View.VISIBLE;i++){
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(25));
            Thread.sleep(10);
        }
        View badge=find(root,"Update");
        assertEquals(View.VISIBLE,badge.getVisibility());
        badge.performClick();
        android.app.AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        assertEquals("Download",dialog.getButton(-1).getText().toString());
        dialog.getButton(-2).performClick();
        waitFor("Documentaries");
        assertNull(Shadows.shadowOf(controller.get()).getNextStartedActivity());
    }

    @Test public void manualUpdateCheckShowsInstalledVersion()throws Exception{
        start(false);
        waitFor("Documentaries");
        for(int n=0;n<100 && find(root,"Update").getVisibility()!=View.VISIBLE;n++){
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(25));
            Thread.sleep(10);
        }
        offeredCode=BuildConfig.VERSION_CODE;
        waitFor("Options").performClick();
        android.app.AlertDialog menu=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        assertEquals("Check for updates",menu.getListView().getAdapter().getItem(1).toString());
        menu.getListView().performItemClick(null,1,1);
        for(int n=0;n<100 && find(root,"Update").getVisibility()==View.VISIBLE;n++){
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(25));
            Thread.sleep(10);
        }
        assertEquals(View.GONE,find(root,"Update").getVisibility());
        android.app.AlertDialog result=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(find(result.getWindow().getDecorView(),"You’re up to date"));
    }

    @Test @Config(sdk=35) public void mismatchedOrMissingPackageIsRejected()throws Exception{
        android.content.pm.PackageInfo installed=controllerPackage();
        UpdateFeed.Release release=UpdateFeed.parse(UpdateFeedTest.manifest(BuildConfig.VERSION_CODE+1));
        assertThrows(IOException.class,()->AppUpdates.verifyIdentity(installed,null,release));
        android.content.pm.PackageInfo candidate=controllerPackage();
        candidate.versionName=release.version();
        candidate.setLongVersionCode(release.code());
        candidate.packageName="other.app";
        assertThrows(IOException.class,()->AppUpdates.verifyIdentity(installed,candidate,release));
        candidate.packageName=installed.packageName;
        assertThrows(IOException.class,()->AppUpdates.verifyIdentity(installed,candidate,release));
    }

    private android.content.pm.PackageInfo controllerPackage(){
        android.content.pm.PackageInfo info=new android.content.pm.PackageInfo();
        info.packageName=BuildConfig.APPLICATION_ID;
        info.setLongVersionCode(BuildConfig.VERSION_CODE);
        return info;
    }

    @Test public void browseDetailsSeasonsAndSearch()throws Exception{
        start(false);
        waitFor("Documentaries");
        capture("home");
        waitFor("Next feature").performClick();
        waitFor("2 / 2");
        waitFor("Details").performClick();
        waitFor("1   Homeward");
        waitFor("Season 2").performClick();
        waitFor("1   Open water");
        capture("details");
        waitFor("Go back").performClick();
        waitFor("Browse Search").performClick();
        EditText query=(EditText)waitFor("");
        query.setText("The Coast");
        waitFor("3 results");
        waitFor("Prime Video").performClick();
        waitFor("1 result");
        assertEquals("The Coast",query.getText().toString());
        capture("search");
    }

    @Test public void homeOpensDuringOutageAndRetriesInPlace()throws Exception{
        start(true);
        assertNotNull(find(root,"Browse Home"));
        waitFor("Try again");
        assertNull(find(root,"Sign in to NM Remote"));
        assertEquals(0,sessions.get());
        offline=false;
        waitFor("Try again").performClick();
        waitFor("Documentaries");
        assertEquals(0,sessions.get());
    }

    @Test public void browsingNeverStartsPlaybackSession()throws Exception{
        start(false);
        assertNotNull(find(root,"Browse Home"));
        waitFor("Documentaries");
        waitFor("Browse Movies").performClick();
        waitFor("Documentaries");
        waitFor("Browse Series").performClick();
        waitFor("Documentaries");
        waitFor("Browse Home").performClick();
        waitFor("Documentaries");
        assertEquals(0,sessions.get());
    }

    @Test @androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
    public void openPlayerWithoutPuttingUrlsInIntent()throws Exception{
        start(false);
        waitFor("Play").performClick();
        for(int n=0;n<100&&WatchActivity.next==null;n++){
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20));
            Thread.sleep(10);
        }
        assertNotNull(WatchActivity.next);
        assertEquals(1,sessions.get());
        android.content.Intent intent=Shadows.shadowOf(controller.get()).getNextStartedActivity();
        assertEquals(WatchActivity.class.getName(),intent.getComponent().getClassName());
        assertNull(intent.getData());
        assertNull(intent.getExtras());
        // Inflate the player without starting its network or decoder.
        ActivityController<WatchActivity> player=Robolectric.buildActivity(WatchActivity.class,intent).create();
        View decor=player.get().getWindow().getDecorView();
        assertNotNull(find(decor,"Playback settings"));
        assertNotNull(find(decor,"Rotate video"));
        assertNotNull(find(decor,"The Last Crossing"));
        assertNull(WatchActivity.next);
        player.destroy();
    }
}
