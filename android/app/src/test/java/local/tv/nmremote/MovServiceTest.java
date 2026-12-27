package local.tv.nmremote;

import java.util.*;
import org.json.*;
import org.junit.Test;
import static local.tv.nmremote.Catalog.*;
import static org.junit.Assert.*;

public class MovServiceTest {
    static final String ART="https://pacdn.aoneroom.com/image/2026/01/14/sample.jpg";
    static final String WATCH="https://netmirror.mov/tv/123/?embed=1";
    static JSONObject card()throws Exception{
        return new JSONObject().put("title","Ocean [Hindi] S1").put("year","2024").put("art",ART);
    }
    static final class Site implements Service.Reader {
        List<String> paths=new ArrayList<>();
        boolean embedded=true,wrongTitle=false;
        @Override public JSONObject load(String path,JSONObject req)throws Exception{
            paths.add(path);
            return switch(req.getString("mode")){
                case "list" -> new JSONObject().put("rows",new JSONArray().put(new JSONObject()
                    .put("name","Trending").put("cards",new JSONArray().put(card()).put(card()))));
                case "search" -> new JSONObject().put("cards",new JSONArray().put(card()));
                case "detail" -> new JSONObject().put("route","/tv/123")
                    .put("title",wrongTitle?"Another film":req.getString("title")).put("summary","Opening scene");
                case "seasons" -> new JSONObject().put("seasons",new JSONArray("[1,2]"))
                    .put("season",req.optInt("season",2)).put("episodes",new JSONArray("[1,2,3]"));
                case "play" -> {
                    assertEquals(1,req.getInt("season"));
                    assertEquals(2,req.getInt("episode"));
                    yield embedded?new JSONObject().put("embedded",true):
                        new JSONObject().put("source","https://netmirror.mov/media/sample.m3u8");
                }
                default -> throw new AssertionError("Unexpected mode");
            };
        }
    }
    @Test public void nativeSectionsAndSearchKeepStableIdentity()throws Exception{
        Site site=new Site();Service api=new Service(site);
        Item title=api.home(0).featured().get(0);
        assertEquals(MOV,title.provider());
        assertEquals(ART,title.art());
        assertEquals(1,api.home(1).shelves().get(0).items().size());
        assertEquals(title,api.home(2).featured().get(0));
        assertEquals(title,api.find("Ocean & sky",MOV).get(0));
        assertEquals(List.of("/","/explore/movie","/explore/tv","/search/Ocean%20%26%20sky"),site.paths);
        assertEquals(List.of(MOV),api.providers());
    }
    @Test public void seasonEpisodeAndStreamTypeArePreserved()throws Exception{
        Site site=new Site();Service api=new Service(site);
        Detail detail=api.details(api.home(0).featured().get(0));
        assertEquals("Opening scene",detail.item().summary());
        assertEquals(1,detail.selected());
        assertEquals("tv_123_2_1",detail.episodes().get(0).id());
        Item media=api.episodes(detail.seasons().get(0)).get(1);
        assertEquals("tv_123_1_2",media.id());
        assertEquals(WATCH,api.video(media).url());
        assertEquals("/tv/123/?embed=1",site.paths.get(site.paths.size()-1));
        site.embedded=false;
        assertEquals("https://netmirror.mov/media/sample.m3u8",api.video(media).url());
    }
    @Test public void unrelatedTitleAndWrongSeasonAreRejected()throws Exception{
        Site site=new Site();site.wrongTitle=true;
        Service api=new Service(site);
        Item title=api.home(0).featured().get(0);
        assertThrows(Service.Notice.class,()->api.details(title));
        Service wrong=new Service((path,req)->new JSONObject().put("season",2).put("episodes",new JSONArray("[1]")));
        assertThrows(Service.Notice.class,()->wrong.episodes(new Item(MOV,"tv_123_1","","","","")));
        assertThrows(Service.Notice.class,()->wrong.video(DiscoveryTest.card(42)));
    }
    @Test public void watchPagesStayOnTheIntendedSite(){
        assertTrue(Service.watchPage(WATCH));
        assertTrue(Service.watchPage("https://netmirror.mov/movie/55/?embed=1"));
        for(String url:List.of("https://netmirror.mov/movie/55","https://netmirror.mov@evil.invalid/tv/123/?embed=1",
                "https://netmirror.mov.evil.invalid/tv/123/?embed=1",WATCH+"&redirect=1","file:///x","http://netmirror.mov/movie/55/?embed=1"))
            assertFalse(Service.watchPage(url));
        assertEquals("",movArt("https://m.media-amazon.com.evil.invalid/p.jpg"));
        assertEquals("",movArt("file:///p.jpg"));
    }
    @Test public void movieUsesOnlyWatchPageForPlayback()throws Exception{
        Service api=new Service((path,req)->{
            if(path.equals("/movie/77/?embed=1"))return new JSONObject().put("embedded",true);
            return new JSONObject().put("route","/movie/77").put("title","Ocean").put("source","https://netmirror.mov/trailer.mp4");
        });
        Item item=new Item(MOV,"demo","Ocean","","2024","");
        Detail detail=api.details(item);
        assertTrue(detail.seasons().isEmpty());
        assertEquals("https://netmirror.mov/movie/77/?embed=1",api.video(detail.item()).url());
    }
}
