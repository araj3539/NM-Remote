package local.tv.nmremote;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;
import static java.nio.charset.StandardCharsets.UTF_8;

public class PhoneCheckTest {
    private byte[] config(String target){
        String encoded=Base64.getEncoder().encodeToString(target.getBytes(UTF_8));
        return ("{\"token_hash\":\""+encoded+"\"}").getBytes(UTF_8);
    }
    @Test public void unknownAddressesAreNeverFollowedOrReported(){
        List<String> requests=new ArrayList<>();
        PhoneCheck test=new PhoneCheck((url,h,t,b)->{
            requests.add(url);
            return config("https://net90.cc.invalid/private");
        });
        assertEquals("Different address received",test.check(0));
        assertEquals(List.of(PhoneCheck.CONFIG[0]),requests);
    }
    @Test public void directoryFallbackDoesNotSendCredentials(){
        PhoneCheck test=new PhoneCheck((url,h,t,b)->{
            assertEquals(Collections.singletonMap("Accept","application/json"),h);
            if(url.equals(PhoneCheck.CONFIG[0]))throw new java.net.SocketTimeoutException();
            assertEquals(PhoneCheck.CONFIG[1],url);
            return config(PhoneCheck.HOME);
        });
        assertEquals("net90.cc confirmed",test.check(0));
    }
    @Test public void onlySummariesAreExposed(){
        PhoneCheck test=new PhoneCheck((url,h,t,b)->{
            if(url.equals(PhoneCheck.HOME))
                return "<html><img src='/poster/private'><script>private</script></html>".getBytes(UTF_8);
            assertEquals("all",h.get("Page"));
            assertEquals("nf",h.get("Ott"));
            assertEquals(3,h.size());
            return "{\"post\":[{\"cate\":\"private\",\"ids\":[\"55\"]}]}".getBytes(UTF_8);
        });
        assertEquals("HTTP 200 · HTML · Poster and title markers 1",test.check(1));
        assertEquals("HTTP 200 · JSON · Featured 1 · Rows 1",test.check(2));
        assertEquals("HTTP 404",PhoneCheck.error(new Service.Notice("HTTP 404 private")));
        assertEquals("HTTP 522",PhoneCheck.error(new Service.Unavailable(522)));
        assertEquals("Timed out",PhoneCheck.error(new java.net.SocketTimeoutException("private")));
    }
}
