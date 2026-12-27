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
    static boolean recommendations;
    static volatile int offeredCode;
    static final java.util.concurrent.atomic.AtomicInteger sessions=new java.util.concurrent.atomic.AtomicInteger();
    static class Fixture extends Service {
        @Override Catalog.Page home(int section)throws Exception{
            if(offline)throw new IOException();
            if(!recommendations)return sample();
            List<Catalog.Row> shelves=new ArrayList<>();
            int id=100;
            for(String name:List.of("New discoveries","Documentaries","Adventures","Dramas")){
                List<Catalog.Item> list=new ArrayList<>();
                for(String title:List.of("Night train","Green coast","Roads","High tide","Half moon","Light years"))
                    list.add(new Catalog.Item(0,""+(id++),title,"","",""));
                Collections.rotate(list,shelves.size());
                shelves.add(new Catalog.Row(name,list));
            }
            return new Catalog.Page(sample().featured(),shelves);
        }
        Catalog.Page sample()throws Exception{
            return Catalog.page(new JSONObject("""
                {"slider":[{"id":"42","title":"The Last Crossing","desc":"A fishing town prepares for the last crossing of the season.","year":"2025","runtime":"1h 42m","hdsd":"HD"},{"id":43,"title":"The Coast","year":"2026"}],
                "post":[{"cate":"Documentaries","ids":[{"id":"42","t":"The Last Crossing"},{"id":"43","t":"The Coast"},{"id":"44","t":"Evening"}]},
                {"cate":"New releases","ids":[{"id":"45","t":"Nightfall"},{"id":"46","t":"The Summit"}]}]}
                """));
        }
        @Override Catalog.Detail details(Catalog.Item item)throws Exception{
            return Catalog.detail(new JSONObject("""
                {"title":"The Last Crossing","season":[{"id":"s1","s":"Season 1"},{"id":"s2","s":"Season 2"}],
                "episodes":[{"id":"a","title":"Homeward"}],"description":"A fishing town prepares for the last crossing of the season."}
                """),item);
        }
        @Override List<Catalog.Item> episodes(Catalog.Item season){
            return List.of(new Catalog.Item(0,"b","Open water","","",""));
        }
        @Override List<Catalog.Item> find(String query,int provider){
            return List.of(new Catalog.Item(Catalog.MOV,"42","The Coast","","",""));
        }
        @Override Catalog.Video video(Catalog.Item item){
            sessions.incrementAndGet();
            return new Catalog.Video(embedded?"https://netmirror.mov/movie/42/?embed=1":
                "https://example.invalid/local.m3u8","","The Last Crossing");
        }
    }
    static volatile boolean embedded;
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
    @After public void stop(){embedded=false;recommendations=false;if(controller!=null)controller.pause().stop().destroy();}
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

    @Test public void embeddedPlaybackIsExplicitAndStaysInsideThisApp()throws Exception{
        embedded=true;
        start(false);
        waitFor("Play").performClick();
        android.content.Intent intent=null;
        for(int n=0;n<100&&intent==null;n++){
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(30));
            intent=Shadows.shadowOf(controller.get()).getNextStartedActivity();
            Thread.sleep(10);
        }
        assertNotNull(intent);
        assertEquals(ProviderActivity.class.getName(),intent.getComponent().getClassName());
        assertEquals("https://netmirror.mov/movie/42/?embed=1",intent.getStringExtra("watch"));
        assertNull(intent.getData());assertNull(intent.getAction());
        assertNull(Shadows.shadowOf(controller.get()).getNextStartedActivity());
        ActivityController<ProviderActivity> provider=Robolectric.buildActivity(ProviderActivity.class,intent).create();
        try{
            assertNotNull(find(provider.get().getWindow().getDecorView(),"Provider player"));
            assertNotNull(find(provider.get().getWindow().getDecorView(),"Go back"));
            assertNull(Shadows.shadowOf(provider.get()).getNextStartedActivity());
        }finally{provider.destroy();}
    }

    @Test public void progressAndFeedbackStayOnDeviceAndCanBeReset()throws Exception{
        android.content.Context ctx=RuntimeEnvironment.getApplication();
        Viewing state=new Viewing(ctx);state.clear();
        Catalog.Item series=new Catalog.Item(1,"s","Coast","https://imgcdn.kim/p/s?private=1","","");
        Catalog.Item episode=new Catalog.Item(1,"e","A storm","","","");
        state.record(episode,series,90000,180000,false,List.of(episode,
            new Catalog.Item(1,"e2","Next","","","")));
        state.feedback(series,true);
        Viewing restored=new Viewing(ctx);
        assertTrue(restored.likes(series));
        assertEquals(90000,restored.resume(episode));
        assertEquals("e2",restored.unfinished().get(0).season().get(1).id());
        assertEquals(0,restored.resume(new Catalog.Item(2,"e","A storm","","","")));
        assertEquals("",restored.unfinished().get(0).parent().art());
        restored.record(episode,series,179000,180000,false);
        assertEquals(0,restored.resume(episode));
        restored.clear();
        assertTrue(new Viewing(ctx).recent.isEmpty());
        assertFalse(new Viewing(ctx).likes(series));
    }

    @Test public void homeResumesSavedEpisodeWithoutStartingASession()throws Exception{
        Viewing state=new Viewing(RuntimeEnvironment.getApplication());
        Catalog.Item item=new Catalog.Item(0,"43","The Coast","","","");
        state.record(item,item,65000,185000,false);
        start(false);
        waitFor("Continue watching");
        waitFor("2 min left");
        capture("resume");
        assertEquals(0,sessions.get());
        waitFor("Resume The Coast, 2 min left").performLongClick();
        android.app.AlertDialog menu=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        menu.getListView().performItemClick(null,1,1);
        waitFor("Documentaries");
        assertNull(find(root,"Continue watching"));
    }

    @Test public void recommendationsCanBeTunedAndReshuffled()throws Exception{
        recommendations=true;
        Viewing state=new Viewing(RuntimeEnvironment.getApplication());
        state.feedback(DiscoveryTest.card(107),true);
        start(false);
        waitFor("Picked for you");
        capture("picks");
        waitFor("Shuffle").performClick();
        waitFor("Picked for you");
        assertEquals(0,sessions.get());
    }

    @Test @androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
    public void transportWorksOnSmallAndWideScreens()throws Exception{
        Catalog.Item item=new Catalog.Item(0,"42","The Last Crossing","","","");
        WatchActivity.next=new Playback(new Catalog.Video("https://example.invalid/local.m3u8","",item.title()),
                item,item,Collections.emptyList(),new Fixture());
        ActivityController<WatchActivity> activity=Robolectric.buildActivity(WatchActivity.class).create();
        Ui ui=new Ui(activity.get());
        PlayerControls overlay=new PlayerControls(activity.get(),ui);
        overlay.setInfo(item.title(),true);
        long[] position={60000};
        androidx.media3.common.Player stub=(androidx.media3.common.Player)java.lang.reflect.Proxy.newProxyInstance(
            getClass().getClassLoader(),new Class[]{androidx.media3.common.Player.class},(obj,method,args)->switch(method.getName()){
                case "getCurrentPosition" -> position[0];
                case "getDuration" -> 120000L;
                case "getBufferedPosition" -> 94000L;
                case "isCurrentMediaItemSeekable" -> true;
                case "isPlaying","getPlayWhenReady" -> false;
                case "getPlaybackState" -> androidx.media3.common.Player.STATE_READY;
                case "getPlaybackParameters" -> androidx.media3.common.PlaybackParameters.DEFAULT;
                case "seekTo" -> {position[0]=(long)args[0]; yield null;}
                default -> throw new AssertionError(method.getName());
            });
        overlay.bind(stub);
        for(int[] dims:new int[][]{{720,360},{320,640}}){
            int w=ui.d(dims[0]),h=ui.d(dims[1]);
            overlay.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));overlay.layout(0,0,w,h);
            assertTrue(find(overlay,"Rotate video").getWidth()>=ui.d(44));
            Bitmap bmp=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
            Canvas c=new Canvas(bmp);
            Bitmap backdrop=BitmapFactory.decodeResource(activity.get().getResources(),R.drawable.dusk);
            c.drawBitmap(backdrop,null,new Rect(0,0,w,h),null);overlay.draw(c);
            File path=new File("build/phone-tests");path.mkdirs();
            try(FileOutputStream out=new FileOutputStream(new File(path,"controls-"+dims[0]+".png"))){
                bmp.compress(Bitmap.CompressFormat.PNG,100,out);
            }
        }
        find(overlay,"Forward 10 seconds").performClick();
        assertEquals(70000,position[0]);
        find(overlay,"Back 10 seconds").performClick();
        assertEquals(60000,position[0]);
        find(overlay,"Lock controls").performClick();
        overlay.performClick();
        assertEquals(View.VISIBLE,find(overlay,"Unlock controls").getVisibility());
        find(overlay,"Unlock controls").performClick();
        overlay.pip(true);assertEquals(View.GONE,overlay.getVisibility());
        overlay.pip(false);assertEquals(View.VISIBLE,overlay.getVisibility());
        ui.close();activity.destroy();
    }
}
