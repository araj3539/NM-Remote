package local.tv.nmremote;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;
import static local.tv.nmremote.Catalog.*;

class Service {
    static final String ORIGIN = "https://netmirror.mov";
    static final String UA = "NMRemote/1.0 (Android; independent phone client)";
    static class Notice extends IOException {
        Notice(String message) { super(message); }
    }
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

    interface Reader {
        JSONObject load(String path,JSONObject action)throws Exception;
    }
    private final Reader reader;
    private final Map<String,String> listings=new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<String,String> routes=new java.util.concurrent.ConcurrentHashMap<>();
    Service(Reader reader){this.reader=reader;}
    Service(){this(null);}

    static boolean sameSite(String url){
        if(!secure(url))return false;
        URI uri=URI.create(url);
        return "netmirror.mov".equalsIgnoreCase(uri.getHost())&&uri.getPort()==-1;
    }
    static boolean watchPage(String url){
        return sameSite(url)&&url.matches("https://netmirror[.]mov/(movie|tv)/[0-9]{1,14}/?[?]embed=1");
    }
    static String searchPath(String query)throws Exception{
        String term=query.trim();
        if(term.isEmpty()||term.equals(".")||term.equals(".."))throw new Notice("Enter a title to search.");
        return "/search/"+URLEncoder.encode(term,"UTF-8").replace("+","%20");
    }

    private List<Item> cards(JSONArray array,String path){
        Map<String,Item> unique=new LinkedHashMap<>();
        for(int i=0;array!=null&&i<Math.min(100,array.length());i++){
            JSONObject card=array.optJSONObject(i);
            String title=field(card,"title"),year=field(card,"year");
            if(title.isEmpty()||title.length()>230)continue;
            if(!year.matches("[12][0-9]{3}"))year="";
            // The site only assigns a numeric movie/TV route after selecting a card.
            String key=UUID.nameUUIDFromBytes((title+"\n"+year).getBytes(StandardCharsets.UTF_8)).toString();
            String art=movArt(field(card,"art"));
            Item item=new Item(MOV,key,title,art,year,"");
            listings.put(key,path);
            unique.putIfAbsent(key,item);
        }
        return new ArrayList<>(unique.values());
    }
    Page home(int section)throws Exception{
        String path=new String[]{"/","/explore/movie","/explore/tv"}[section];
        JSONObject data=reader.load(path,new JSONObject().put("mode","list"));
        JSONArray groups=data.optJSONArray("rows");
        List<Row> rows=new ArrayList<>();
        List<Item> featured=new ArrayList<>();
        Set<String> picked=new HashSet<>();
        for(int i=0;groups!=null&&i<Math.min(50,groups.length());i++){
            JSONObject row=groups.getJSONObject(i);
            List<Item> items=cards(row.optJSONArray("cards"),path);
            if(items.isEmpty())continue;
            for(Item item:items){
                if(featured.size()>=6)break;
                if(!item.art().isEmpty()&&picked.add(item.id())){
                    featured.add(item);
                    if(section==0)break;
                }
            }
            rows.add(new Row(field(row,"name"),items));
        }
        if(rows.isEmpty())throw new Notice("NetMirror didn’t return any titles. Try again shortly.");
        if(featured.isEmpty())featured.add(rows.get(0).items().get(0));
        return new Page(featured,rows);
    }
    List<Integer> providers()throws Exception{return Collections.singletonList(MOV);}
    List<Item> find(String query,int provider)throws Exception{
        if(provider!=MOV)return Collections.emptyList();
        String path=searchPath(query);
        return cards(reader.load(path,new JSONObject().put("mode","search")).optJSONArray("cards"),path);
    }

    private JSONObject resolve(Item item)throws Exception{
        if(item.provider()!=MOV)throw new Notice("Find this title in the new catalogue to play it.");
        String path=routes.get(item.id());
        String listing=listings.get(item.id());
        String term=item.title().replaceFirst("\\s*\\[.*$","").replaceFirst("\\s+S\\d+(?:-S?\\d+)?$","").trim();
        if(path==null&&listing==null&&term.isEmpty())throw new Notice("Search for this title again.");
        JSONObject action=new JSONObject().put("mode","detail").put("title",item.title())
            .put("year",item.meta().matches("[12][0-9]{3}")?item.meta():"");
        JSONObject data=reader.load(path!=null?path:listing!=null?listing:searchPath(term),action);
        if(data.optBoolean("missing")&&listing!=null&&!term.isEmpty()&&!listing.equals(searchPath(term)))
            data=reader.load(searchPath(term),action);
        String route=field(data,"route");
        if(!route.matches("/(movie|tv)/[0-9]{1,14}")||!item.title().equalsIgnoreCase(field(data,"title")))
            throw new Notice("This title is no longer listed. Search for it again.");
        routes.put(item.id(),route);
        return data;
    }

    private static int positive(int value)throws Notice{
        if(value<1||value>10000)throw new Notice("Missing season or episode information.");
        return value;
    }
    private static List<Item> episodeItems(JSONObject data,String tv,int season)throws Exception{
        if(data.optInt("season")!=season)throw new Notice("NetMirror returned another season. Retry this season.");
        List<Item> items=new ArrayList<>();
        JSONArray numbers=data.optJSONArray("episodes");
        for(int n=0;numbers!=null&&n<Math.min(500,numbers.length());n++){
            int ep=positive(numbers.getInt(n));
            items.add(new Item(MOV,"tv_"+tv+"_"+season+"_"+ep,"Episode "+ep,"","",""));
        }
        return items;
    }
    Detail details(Item item)throws Exception{
        JSONObject data=resolve(item);
        String route=field(data,"route"),art=movArt(field(data,"art"));
        Item info=new Item(MOV,item.id(),item.title(),art.isEmpty()?item.art():art,
            field(data,"meta").isEmpty()?item.meta():field(data,"meta"),field(data,"summary"));
        if(route.startsWith("/movie/"))return new Detail(info,Collections.emptyList(),0,Collections.emptyList());
        String tv=route.substring(4);
        JSONObject series=reader.load(route+"/?embed=1",new JSONObject().put("mode","seasons"));
        JSONArray list=series.optJSONArray("seasons");
        List<Item> seasons=new ArrayList<>();
        int current=series.optInt("season"),selected=0;
        for(int i=0;list!=null&&i<Math.min(list.length(),100);i++){
            int season=positive(list.getInt(i));
            if(season==current)selected=seasons.size();
            seasons.add(new Item(MOV,"tv_"+tv+"_"+season,"Season "+season,"","",""));
        }
        if(seasons.isEmpty())return new Detail(info,Collections.emptyList(),0,Collections.emptyList());
        int requested=Integer.parseInt(seasons.get(selected).id().split("_")[2]);
        return new Detail(info,seasons,selected,current==requested?episodeItems(series,tv,current):Collections.emptyList());
    }
    List<Item> episodes(Item season)throws Exception{
        if(season.provider()!=MOV||!season.id().matches("tv_[0-9]{1,14}_[0-9]{1,5}"))throw new Notice("Invalid season.");
        String[] parts=season.id().split("_");
        int number=positive(Integer.parseInt(parts[2]));
        JSONObject data=reader.load("/tv/"+parts[1]+"/?embed=1",
            new JSONObject().put("mode","seasons").put("season",number));
        return episodeItems(data,parts[1],number);
    }
    static JSONObject selection(Item item)throws Exception{
        JSONObject action=new JSONObject().put("mode","play");
        if(item.id().matches("tv_[0-9]{1,14}_[0-9]{1,5}_[0-9]{1,5}")){
            String[] parts=item.id().split("_");
            action.put("season",positive(Integer.parseInt(parts[2]))).put("episode",positive(Integer.parseInt(parts[3])));
        }
        return action;
    }
    Video video(Item item)throws Exception{
        if(item.provider()!=MOV)throw new Notice("Find this title in the new catalogue to play it.");
        JSONObject action=selection(item);
        String route;
        if(action.has("episode"))route="/tv/"+item.id().split("_")[1];
        else{
            route=routes.get(item.id());
            if(route==null)route=field(resolve(item),"route");
        }
        String path=route+"/?embed=1";
        JSONObject data=reader.load(path,action);
        String source=field(data,"source");
        if(sameSite(source)&&URI.create(source).getPath().toLowerCase(Locale.ROOT).matches(".*[.](mp4|webm|m3u8)"))
            return new Video(source,ORIGIN+"/",item.title());
        if(data.optBoolean("embedded")&&watchPage(ORIGIN+path))
            return new Video(ORIGIN+path,"",item.title());
        throw new Notice("No compatible video or embedded player was available for this title.");
    }
}
