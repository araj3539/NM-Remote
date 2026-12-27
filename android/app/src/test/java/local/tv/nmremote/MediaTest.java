package local.tv.nmremote;

import android.net.Uri;
import androidx.media3.common.*;
import androidx.media3.common.util.*;
import androidx.media3.exoplayer.hls.playlist.*;
import androidx.media3.extractor.*;
import androidx.media3.extractor.ts.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
@UnstableApi
public class MediaTest {
    @Test public void signedUrlsAndAdaptiveVariants()throws Exception{
        var video=new Catalog.Video("https://example.invalid/play?id=34","", "Coast");
        var item=WatchActivity.mediaItem(video,video.name());
        assertEquals(MimeTypes.APPLICATION_M3U8,item.localConfiguration.mimeType);
        assertEquals(video.url(),item.localConfiguration.uri.toString());
        String hls="""
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=850000,RESOLUTION=640x360
            low.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2400000,RESOLUTION=1280x720
            high.m3u8
            """;
        HlsMultivariantPlaylist list=(HlsMultivariantPlaylist)new HlsPlaylistParser().parse(
            item.localConfiguration.uri,new ByteArrayInputStream(hls.getBytes(StandardCharsets.UTF_8)));
        assertEquals(2,list.variants.size());
        assertEquals(720,list.variants.get(1).format.height);
        assertEquals(Uri.parse("https://example.invalid/high.m3u8"),list.variants.get(1).url);
        var mp4=new Catalog.Video("https://example.invalid/sample.MP4?x=1","","");
        assertNull(WatchActivity.mediaItem(mp4,"Video").localConfiguration.mimeType);
    }

    @Test public void media3ReadsVideoAndAudioFromRepoFixture()throws Exception{
        try(InputStream clip=getClass().getResourceAsStream("/bars.ts")){
            assertNotNull(clip);
            DefaultExtractorInput input=new DefaultExtractorInput(clip::read,0,C.LENGTH_UNSET);
            TsExtractor ts=new TsExtractor(TsExtractor.MODE_HLS,new TimestampAdjuster(0),new DefaultTsPayloadReaderFactory());
            Set<Integer> types=new HashSet<>();
            ts.init(new ExtractorOutput(){
                public TrackOutput track(int id,int type){types.add(type);return new DiscardingTrackOutput();}
                public void endTracks(){}
                public void seekMap(SeekMap map){}
            });
            assertTrue(ts.sniff(input));input.resetPeekPosition();
            PositionHolder position=new PositionHolder();
            int result=Extractor.RESULT_CONTINUE;
            for(int i=0;i<2000 && result==Extractor.RESULT_CONTINUE;i++)result=ts.read(input,position);
            ts.release();
            assertEquals(Extractor.RESULT_END_OF_INPUT,result);
            assertTrue(types.contains(C.TRACK_TYPE_VIDEO));
            assertTrue(types.contains(C.TRACK_TYPE_AUDIO));
        }
    }
}
