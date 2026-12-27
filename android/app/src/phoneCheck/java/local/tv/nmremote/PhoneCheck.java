package local.tv.nmremote;

import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.Base64;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.net.ssl.SSLException;
import org.json.JSONObject;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Native compatibility checks. Never execute returned pages, follow redirects or persist responses. */
final class PhoneCheck {
    static final String HOME="https://net90.cc/mobile/home?app=1";
    static final String[] CONFIG={"https://mobiledetects.com/check.php","https://mobiledetect.app/check.php"};
    static final String[] LABELS={"Phone configuration","Mobile Home","NM Remote catalogue"};
    private static final Pattern HTTP=Pattern.compile("HTTP ([1-5][0-9]{2})");
    private static final Pattern CARDS=Pattern.compile("(?i)(?:/poster/|data-post-id=|data-movie-id=)");

    interface Transport {
        byte[] get(String url,Map<String,String> headers,int timeout,int limit)throws Exception;
    }
    private final Transport client;
    PhoneCheck(Transport client){this.client=client;}

    String check(int index){
        try {
            if(index==0)return configuration();
            if(index==1)return describe(client.get(HOME,Service.headers(),10000,2097152));
            Map<String,String> headers=Service.headers();
            headers.put("Ott",Catalog.CODES[0]);
            headers.put("Page",Catalog.PAGES[0]);
            // Allow a gateway response past the app's usual ten-second read timeout.
            return describe(client.get(Service.ORIGIN+"newtv/main.php",headers,26000,2097152));
        }catch(Exception e){return error(e);}
    }

    private String configuration()throws Exception{
        for(int i=0;i<CONFIG.length;i++){
            try{
                String json=new String(client.get(CONFIG[i],Service.headers(),6000,16384),UTF_8);
                String encoded=new JSONObject(json).getString("token_hash");
                String url=new String(Base64.getDecoder().decode(encoded),UTF_8);
                // A new address must be reviewed before the app contacts it.
                return HOME.equals(url)?"net90.cc confirmed":"Different address received";
            }catch(Exception e){if(i==CONFIG.length-1)throw e;}
        }
        return "No configuration";
    }

    static String describe(byte[] data)throws Exception{
        String body=new String(data,UTF_8).trim();
        if(body.startsWith("{")){
            JSONObject json=new JSONObject(body);
            Catalog.Page page=Catalog.page(json);
            return "HTTP 200 · JSON · Featured "+page.featured().size()+" · Rows "+page.shelves().size();
        }
        if(body.startsWith("<")){
            Matcher matcher=CARDS.matcher(body);
            int markers=0;
            while(matcher.find())markers++;
            return "HTTP 200 · HTML · Poster and title markers "+markers;
        }
        return "HTTP 200 · Unrecognized format";
    }

    static String error(Exception e){
        if(e instanceof Service.Notice){
            Matcher code=HTTP.matcher(String.valueOf(e.getMessage()));
            if(code.find())return "HTTP "+code.group(1);
        }
        if(e instanceof SocketTimeoutException)return "Timed out";
        if(e instanceof UnknownHostException)return "DNS lookup failed";
        if(e instanceof SSLException)return "Secure connection failed";
        if(e instanceof java.io.IOException)return "Connection interrupted";
        return "Unexpected response";
    }
}
