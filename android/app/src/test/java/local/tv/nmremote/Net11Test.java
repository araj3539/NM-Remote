package local.tv.nmremote;

import java.net.SocketTimeoutException;
import java.util.*;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;
import static local.tv.nmremote.Catalog.*;

public class Net11Test {
    static final String POSTER="https://imgcdn.kim/poster/341/42.jpg";
    static final String VIDEO="https://net11.cc/sample/clip.m3u8";
    static JSONObject rows()throws Exception{
        return new JSONObject("""
            {"rows":[{"name":"Documentaries","cards":[
                {"id":"42","title":"Mountain","art":"https://imgcdn.kim/poster/341/42.jpg"},
                {"id":"42","art":"https://imgcdn.kim/poster/341/42.jpg"},
                {"id":"43","art":"https://imgcdn.kim/poster/341/99.jpg"},
                {"id":"44","art":"https://bad.invalid/poster/341/44.jpg"}]}]}
            """);
    }
    static Service offline(){
        return new Service(){
            @Override JSONObject exchange(String route,Map<String,String> headers)throws Exception{
                throw new SocketTimeoutException();
            }
        };
    }

    @Test public void siteCatalogueDetailsAndPlayShareTheSameTitle()throws Exception{
        List<String> calls=new ArrayList<>();
        Net11 api=new Net11((section,key,play)->{
            calls.add(section+"-"+key+"-"+play);
            if(key.isEmpty())return rows();
            JSONObject info=new JSONObject().put("title","Mountain").put("id",key);
            return play?info.put("source",VIDEO):info.put("description","A sunrise");
        },offline());
        Page page=api.home(1);
        assertEquals(1,page.shelves().get(0).items().size());
        Item title=page.featured().get(0);
        assertEquals(POSTER,title.art());
        assertEquals("A sunrise",api.details(title).item().summary());
        assertEquals(List.of("1--false","1-42-false"),calls);
        assertEquals(VIDEO,api.video(title).url());
        assertEquals("1-42-true",calls.get(2));
        assertEquals(1,api.find("mount",0).size());
    }
    @Test public void verificationOnlyNeededWhenBothSourcesFail()throws Exception{
        Net11.Reader verify=(section,id,play)->new JSONObject().put("verify",true);
        Net11 api=new Net11(verify,offline());
        assertEquals(Net11.VERIFY,assertThrows(Service.Notice.class,()->api.home(0)).getMessage());
        assertTrue(api.requiresVerification());
        Page available=new Page(List.of(DiscoveryTest.card(42)),List.of());
        Net11 other=new Net11(verify,new Service(){
            @Override Page home(int section){return available;}
        });
        assertEquals(available,other.home(0));
    }
    @Test public void rejectsCrossOriginNavigationAndNonPortableMedia()throws Exception{
        assertTrue(Net11.sameSite("https://net11.cc/home"));
        for(String address:List.of("https://net11.cc.other.org","https://net11.cc@evil.invalid/",
                "http://net11.cc/home","https://net11.cc:8000/","javascript:void(0)"))
            assertFalse(Net11.sameSite(address));
        Item title=DiscoveryTest.card(42);
        JSONObject data=new JSONObject().put("id","42");
        for(String url:List.of("https://net11.cc/home","blob:https://net11.cc/local",
                "https://net11.cc@bad.invalid/a.m3u8","http://imgcdn.kim/c.mp4",
                "https://net11.cc.bad.invalid/file.m3u8","file:///data/video.mp4")){
            data.put("source",url);
            assertThrows(Service.Notice.class,()->Net11.direct(data,title));
        }
        String clip="https://imgcdn.kim/v/sample.mp4?test=1";
        data.put("source",clip);
        assertEquals(clip,Net11.direct(data,title).url());
        data.put("id","43");
        assertThrows(Service.Notice.class,()->Net11.direct(data,title));
    }
    @Test public void noCompatibleSourceProducesANativeError(){
        Net11 api=new Net11((section,id,play)->new JSONObject().put("unavailable",true),offline());
        assertEquals(Net11.NO_SOURCE,assertThrows(Service.Notice.class,()->api.video(DiscoveryTest.card(42))).getMessage());
    }
    @Test public void cancellationDoesNotStartAnotherSession(){
        Net11 api=new Net11((section,id,play)->{throw new InterruptedException();},new Service(){
            @Override Video video(Item title){throw new AssertionError("Cancelled");}
        });
        assertThrows(InterruptedException.class,()->api.video(DiscoveryTest.card(42)));
    }
}
