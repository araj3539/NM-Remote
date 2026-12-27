package local.tv.nmremote;

import java.io.*;
import java.nio.file.Files;
import java.util.List;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;
import static local.tv.nmremote.Catalog.*;

public class CatalogueCacheTest {
    @Rule public TemporaryFolder folder=new TemporaryFolder();

    @Test public void cacheSeparatesPagesAndDropsSignedArt()throws Exception{
        CatalogueCache cache=new CatalogueCache(folder.getRoot());
        Item a=new Item(0,"42","One","https://imgcdn.kim/p/42","HD","Rain");
        Item b=new Item(0,"45","Two","https://imgcdn.kim/p/45?token=private","","");
        cache.save(0,new Page(List.of(a),List.of(new Row("New",List.of(a,b)))));
        assertNull(cache.read(1));
        Page saved=cache.read(0);
        assertEquals(a,saved.featured().get(0));
        assertEquals("New",saved.shelves().get(0).title());
        assertEquals("",saved.shelves().get(0).items().get(1).art());
        File file=folder.getRoot().listFiles()[0];
        assertFalse(new String(Files.readAllBytes(file.toPath()),java.nio.charset.StandardCharsets.UTF_8).contains("private"));
        assertTrue(file.setLastModified(System.currentTimeMillis()-8L*86400000));
        assertNull(cache.read(0));
    }

    @Test public void damagedCacheDoesNotBlockLiveData()throws Exception{
        CatalogueCache cache=new CatalogueCache(folder.getRoot());
        Page page=new Page(List.of(DiscoveryTest.card(42)),List.of());
        cache.save(2,page);
        Files.write(folder.getRoot().listFiles()[0].toPath(),new byte[]{1,2});
        assertNull(cache.read(2));
        cache.save(2,page);
        assertEquals(page,cache.read(2));
    }

    @Test public void errorsShowNoRequestData(){
        Service.Unavailable error=new Service.Unavailable(522);
        assertTrue(Service.temporary(error));
        assertTrue(Service.message(error).contains("522"));
        assertFalse(Service.temporary(new Service.Notice("verification")));
        assertFalse(Service.message(new java.net.SocketTimeoutException("secret")).contains("secret"));
    }
}
