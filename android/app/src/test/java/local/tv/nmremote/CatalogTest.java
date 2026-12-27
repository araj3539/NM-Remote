package local.tv.nmremote;

import org.json.JSONObject;
import org.junit.Test;
import java.util.*;
import static local.tv.nmremote.Catalog.*;
import static org.junit.Assert.*;

public class CatalogTest {
    @Test public void rowsSupportIdsAndObjects() throws Exception {
        Page p=page(new JSONObject("""
            {"imgcdn_h":"https://imgcdn.kim/p/------------------.jpg",
             "post":[{"cate":"Film","ids":"42, 43,../bad,44"},
                     {"ids":[{"id":55,"name":"Night"},null,{"id":"a_b","t":"Day"}]}]}
            """));
        assertEquals(2,p.shelves().size());
        assertEquals(3,p.shelves().get(0).items().size());
        assertEquals("https://imgcdn.kim/p/42.jpg",p.featured().get(0).art());
        assertEquals("Day",p.shelves().get(1).items().get(1).title());
    }

    @Test public void mixedSearchPrioritizesExactMatches() throws Exception {
        List<Item> nf=search(new JSONObject("""
            {"ott":"nf","searchResult":[{"id":"a","t":"Another day"},{"id":"b","t":"Day"}]}
            """),0);
        List<Item> pv=search(new JSONObject("""
            {"ott":"pv","results":[{"id":"a","t":"A day"},{"id":"c","t":"Night"}]}
            """),1);
        List<List<Item>> feeds=Arrays.asList(nf,pv);
        List<Item> result=merge(feeds,-1,"day");
        assertEquals("b",result.get(0).id());
        assertEquals(0,result.get(1).provider());
        assertEquals(1,result.get(2).provider());
        assertEquals(pv,merge(feeds,1,"day"));
        assertThrows(IllegalArgumentException.class,()->search(new JSONObject("{\"ott\":\"hs\"}"),0));
    }

    @Test public void preservesProviderAndSeason() throws Exception {
        Item card=info(null,2,"t","");
        Detail d=detail(new JSONObject("""
            {"season":[{"id":"s1","s":"First"},{"id":"s2","s":"Second","selected":true}],
             "episodes":[{"id":"e","ep":"Crossing"}],"title":"  The Coast","year":2025}
            """),card);
        assertEquals(1,d.selected());
        assertEquals("Second",d.seasons().get(1).title());
        assertEquals("Crossing",d.episodes().get(0).title());
        assertEquals(2,d.episodes().get(0).provider());
        assertEquals("2025",d.item().meta());
    }

    @Test public void rejectsUnsafeAddresses() throws Exception {
        assertFalse(secure("https://host@other.example/test"));
        assertFalse(secure("https://host/a\r\nX: header"));
        assertFalse(secure("http://host/a"));
        assertTrue(image("https://imgcdn.kim.other.example/test","12").isEmpty());
        assertTrue(image("https://imgcdn.kim/p/------------------","../a").isEmpty());
        assertTrue(secure("https://example.invalid/v.m3u8?a=1&b=2"));
        assertThrows(IllegalArgumentException.class,()->video(new JSONObject("{\"video_link\":\"file:///test\"}"),null));
    }
}
