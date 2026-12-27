package local.tv.nmremote;

import org.junit.Test;
import java.util.*;
import static local.tv.nmremote.Catalog.*;
import static local.tv.nmremote.Viewing.*;
import static org.junit.Assert.*;

public class DiscoveryTest {
    static Item card(int i){return new Item(0,""+i,"Title "+i,"","","");}
    private static Row group(String name,int first){
        List<Item> cards=new ArrayList<>();
        for(int i=first;i<first+12;i++)cards.add(card(i));
        return new Row(name,cards);
    }
    private static Page fixture(){
        return new Page(List.of(card(0),card(2)),List.of(group("Cinema",0),group("Comedy",10),group("Mystery",20)));
    }
    @Test public void preferencesDiversifyAndExcludeWatchedOrHiddenPicks(){
        Mark done=new Mark(card(7),card(7),100000,100000,true);
        Discovery.Home home=Discovery.arrange(fixture(),List.of(done),Set.of(key(card(25))),
            Set.of(key(card(0)),key(card(4))),List.of(),5);
        assertEquals(List.of(card(2)),home.featured());
        assertEquals("Picked for you",home.suggestions().title());
        assertTrue(Integer.parseInt(home.suggestions().items().get(0).id())>=20);
        assertFalse(home.suggestions().items().stream().anyMatch(item->item.id().equals("7")));
        Set<String> all=new HashSet<>();
        all.add(key(card(2)));
        for(Row row:home.rows())for(Item item:row.items()){
            assertTrue("No duplicate "+key(item),all.add(key(item)));
            assertNotEquals("0",item.id());assertNotEquals("4",item.id());
        }
        assertEquals(30,all.size());
    }
    @Test public void repeatableDailyRotationAndDifferentShuffle(){
        Discovery.Home day=Discovery.arrange(fixture(),List.of(),Set.of(),Set.of(),List.of(),7);
        assertEquals("Discover today",day.suggestions().title());
        assertEquals(day,Discovery.arrange(fixture(),List.of(),Set.of(),Set.of(),List.of(),7));
        assertNotEquals(day.suggestions(),Discovery.arrange(fixture(),List.of(),Set.of(),Set.of(),List.of(),8).suggestions());
    }
    @Test public void mostRecentEpisodeRepresentsItsShow(){
        Mark ep=new Mark(card(80),card(1),50000,200000,false);
        Discovery.Home home=Discovery.arrange(fixture(),List.of(ep),Set.of(),Set.of(),List.of(ep),1);
        assertEquals(home.continuing(),home.rows().get(0));
        assertEquals("80",home.continuing().items().get(0).id());
        assertFalse(home.suggestions().items().stream().anyMatch(item->item.id().equals("1")));
        assertEquals(25,ep.percent());
        assertEquals("3 min left",ep.remaining());
    }
    @Test public void emptyShelvesDoNotInterruptRecommendations(){
        Page page=new Page(List.of(),List.of(new Row("Empty",List.of()),group("Mystery",20)));
        Discovery.Home home=Discovery.arrange(page,List.of(),Set.of(),Set.of(),List.of(),2);
        assertEquals(3,home.suggestions().items().size());
        assertTrue(home.rows().stream().noneMatch(row->row.items().isEmpty()));
    }
    @Test public void seekingClampsAndFormatsLongTitles(){
        assertEquals(0,Playback.seek(4000,-10000,80000));
        assertEquals(80000,Playback.seek(75000,10000,80000));
        assertEquals("1:01:01",Playback.time(3661000));
        assertEquals("0:00",Playback.time(-1));
    }
    @Test public void episodeQueueDoesNotSkipOrLoop()throws Exception{
        Service fixture=new Service(){
            @Override Video video(Item item){return new Video("https://example.invalid/"+item.id(),"",item.title());}
        };
        Playback start=new Playback(fixture.video(card(7)),card(7),card(1),List.of(card(7),card(8)),fixture);
        assertEquals(card(8),start.following());
        Playback end=start.resolve(start.following());
        assertEquals(card(1),end.parent());assertNull(end.following());
        assertEquals("https://example.invalid/8",end.video().url());
    }
}
