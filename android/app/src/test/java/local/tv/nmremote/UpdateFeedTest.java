package local.tv.nmremote;

import org.junit.Test;
import org.junit.Rule;
import org.junit.rules.TemporaryFolder;
import java.io.*;
import java.net.URL;
import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;

public class UpdateFeedTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();
    private static final String DIGEST="ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
    static String manifest(int code){
        return "{\"versionCode\":"+code+",\"versionName\":\"1.2.3\",\"size\":3,\"sha256\":\""+DIGEST+"\"}";
    }

    @Test public void onlyNewerAndroidBuildsAreOffered()throws Exception{
        UpdateFeed.Release r=UpdateFeed.parse(manifest(12));
        assertFalse(r.newerThan(13));
        assertFalse(r.newerThan(12));
        assertTrue(r.newerThan(11));
        assertEquals("https://github.com/araj3539/NM-Remote/releases/download/android-v1.2.3/NM-Remote-Android-1.2.3.apk",r.url());
    }
    @Test public void rejectsInvalidReleaseData() {
        assertThrows(Exception.class,()->UpdateFeed.parse("{}"));
        assertThrows(Exception.class,()->UpdateFeed.parse(manifest(2).replace("1.2.3","../other")));
        assertThrows(Exception.class,()->UpdateFeed.parse(manifest(2).replace(DIGEST,"bad")));
        assertThrows(Exception.class,()->UpdateFeed.parse(manifest(2).replace(":3,",":999999999,")));
    }
    @Test public void restrictsDownloadDestinations()throws Exception{
        assertTrue(UpdateFeed.allowed(new URL("https://release-assets.githubusercontent.com/download")));
        assertFalse(UpdateFeed.allowed(new URL("http://github.com/foo")));
        assertFalse(UpdateFeed.allowed(new URL("https://github.com.other.test/a")));
        assertFalse(UpdateFeed.allowed(new URL("https://other.test@github.com/a")));
    }
    @Test public void validatesSizeAndHashBeforeOfferingInstall()throws Exception{
        UpdateFeed.Release r=UpdateFeed.parse(manifest(4));
        File file=temp.newFile();
        AtomicInteger progress=new AtomicInteger();
        UpdateFeed.copyVerified(new ByteArrayInputStream("abc".getBytes()),file,r,progress::set);
        assertEquals(100,progress.get());
        assertArrayEquals("abc".getBytes(),Files.readAllBytes(file.toPath()));
        for(String corrupt:new String[]{"ab","abcx","xyz"}){
            assertThrows(IOException.class,()->UpdateFeed.copyVerified(
                new ByteArrayInputStream(corrupt.getBytes()),file,r,n->{}));
            assertFalse(file.exists());
        }
    }
}
