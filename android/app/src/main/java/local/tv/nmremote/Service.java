package local.tv.nmremote;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;
import static local.tv.nmremote.Catalog.*;

class Service {
    static final String ORIGIN = "https://tv.imgcdn.kim/";
    static final String UA = "NMRemote/1.0 (Android; independent phone client)";
    static class Notice extends IOException {
        Notice(String message) { super(message); }
    }
    static class Unavailable extends Notice {
        Unavailable(int code){super("NetMirror is temporarily unavailable (HTTP "+code+").");}
    }

    static boolean temporary(Exception e){
        return e instanceof Unavailable || e instanceof SocketTimeoutException ||
            e instanceof ConnectException || e instanceof EOFException || e instanceof NoRouteToHostException;
    }

    static String message(Exception e){
        if(e instanceof Notice)return e.getMessage();
        if(e instanceof SocketTimeoutException)return "NetMirror took too long to respond.";
        if(e instanceof UnknownHostException)return "Can’t find the NetMirror server. Check your network or DNS.";
        if(e instanceof javax.net.ssl.SSLException)return "Couldn’t establish a secure connection to NetMirror.";
        if(e instanceof JSONException)return "NetMirror returned an unreadable response.";
        if(e instanceof IllegalArgumentException)return "This title has no compatible video.";
        return "Couldn’t connect to NetMirror. The service may be unavailable.";
    }
    private volatile String playbackToken = "";



    static byte[] fetch(String url, Map<String,String> headers, int timeout, int limit) throws IOException {
        HttpsURLConnection con = (HttpsURLConnection) new URL(url).openConnection();
        try {
            con.setUseCaches(false);
            con.setInstanceFollowRedirects(false);
            con.setConnectTimeout(6000);
            con.setReadTimeout(timeout);
            con.setRequestProperty("User-Agent",UA);
            for (Map.Entry<String,String> h:headers.entrySet()) con.setRequestProperty(h.getKey(),h.getValue());
            int code = con.getResponseCode();
            if ((code==401 || code==403) && headers.containsKey("Usertoken")) throw new SessionExpired();
            if (code>=500 && code<600 && url.startsWith(ORIGIN)) throw new Unavailable(code);
            if (code!=200) throw new Notice("The service returned HTTP "+code+". Try again later.");
            try (InputStream input=con.getInputStream(); ByteArrayOutputStream out=new ByteArrayOutputStream()) {
                byte[] buf = new byte[8192];
                int n;
                while ((n=input.read(buf))!=-1) {
                    if (Thread.currentThread().isInterrupted() || n>limit-out.size()) throw new IOException();
                    out.write(buf,0,n);
                }
                return out.toByteArray();
            }
        } finally { con.disconnect(); }
    }

    JSONObject exchange(String route, Map<String,String> headers) throws Exception {
        byte[] data = fetch(ORIGIN+"newtv/"+route,headers,route.startsWith("search")?5500:10000,2097152);
        return new JSONObject(new String(data,StandardCharsets.UTF_8));
    }

    static Map<String,String> headers() {
        Map<String,String> map=new HashMap<>();
        map.put("Accept","application/json");
        return map;
    }

    private static class SessionExpired extends IOException {}

    // The service publishes catalogue rows even when it asks for a playback session.
    // Never send a code or a session token while browsing.
    JSONObject get(String route,int provider,int page) throws Exception {
        Map<String,String> h=headers();
        h.put("Ott",CODES[provider]);
        if (page>=0) h.put("Page",PAGES[page]);
        JSONObject json=exchange(route,h);
        String status=field(json,"status");
        if ("otp".equals(status)) {
            if (page>=0 && "main.php".equals(route) && json.optJSONArray("post")!=null
                    && json.optJSONArray("post").length()>0) return json;
            throw new Notice("This feature currently requires verification from the service.");
        }
        if (status.isEmpty() || status.equals("ok") ||
                (route.startsWith("search") && (status.equals("y") || status.equals("n")))) return json;
        throw new Notice("This request is unavailable. Please try again later.");
    }

    // Only an explicit Play action creates a session using the repository's shared TV code.
    private synchronized String playbackSession() throws Exception {
        if (!playbackToken.isEmpty()) return playbackToken;
        Map<String,String> h=headers();
        h.put("Otp","111111");
        JSONObject reply=exchange("otp.php",h);
        String key=field(reply,"usertoken");
        if (!"ok".equals(field(reply,"status")) || !key.matches("[ -~]{1,1023}"))
            throw new Notice("The service could not start a playback session. Try again later.");
        playbackToken=key;
        return key;
    }

    List<Integer> providers() throws Exception {
        List<Integer> result=new ArrayList<>(Arrays.asList(0,1,2));
        JSONArray array=get("ott.php",0,-1).optJSONArray("ott");
        for (int i=0;array!=null && i<array.length();i++) {
            String value=field(array.optJSONObject(i),"value");
            for (int p=3;p<CODES.length;p++) if (value.equals(CODES[p]) && !result.contains(p)) result.add(p);
        }
        return result;
    }

    Page home(int section) throws Exception {
        Page page=Catalog.page(get("main.php",0,section));
        if (page.featured().isEmpty()) throw new Notice("The service returned an empty catalogue.");
        return page;
    }

    List<Item> find(String query,int provider) throws Exception {
        String encoded=URLEncoder.encode(query,"UTF-8").replace("+","%20");
        return Catalog.search(get("search.php?s="+encoded,provider,-1),provider);
    }

    Detail details(Item item) throws Exception {
        return Catalog.detail(get("post.php?id="+item.id(),item.provider(),-1),item);
    }

    List<Item> episodes(Item season) throws Exception {
        return items(get("episodes.php?id="+season.id(),season.provider(),-1).opt("episodes"),season.provider(),"");
    }

    Video video(Item item) throws Exception {
        String key=playbackSession();
        Map<String,String> h=headers();
        h.put("Ott",CODES[item.provider()]);
        h.put("Usertoken",key);
        try {
            JSONObject result=exchange("player.php?id="+item.id(),h);
            String status=field(result,"status");
            if ("otp".equals(status)) throw new SessionExpired();
            if (!status.isEmpty() && !"ok".equals(status))
                throw new Notice("This video is unavailable. Please try again later.");
            return Catalog.video(result,item);
        } catch (SessionExpired expired) {
            synchronized(this){ if (key.equals(playbackToken)) playbackToken=""; }
            throw new Notice("The playback session expired. Tap Retry to reconnect.");
        }
    }
}
