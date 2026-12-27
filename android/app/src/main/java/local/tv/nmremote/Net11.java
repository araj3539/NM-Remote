package local.tv.nmremote;

import java.net.URI;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.json.*;
import static local.tv.nmremote.Catalog.*;

/** Map the rendered site's public catalogue and direct media to the phone's native models. */
final class Net11 extends Service {
    static final String SITE="https://net11.cc";
    static final String[] PATHS={"/home","/movies","/series"};
    static final String VERIFY="NetMirror requires verification on this phone.";
    static final String NO_SOURCE="NetMirror didn’t provide a compatible direct video for this title.";
    interface Reader {
        JSONObject read(int section,String title,boolean play)throws Exception;
    }
    private final Reader reader;
    private final Service tv;
    private final Map<String,Integer> sections=new ConcurrentHashMap<>();
    private final Map<String,Item> titles=new ConcurrentHashMap<>();
    private volatile boolean verification;
    private volatile long retryTvAt;

    Net11(Reader reader,Service tv){this.reader=reader;this.tv=tv;}
    boolean requiresVerification(){return verification;}

    static boolean sameSite(String url){
        if(!secure(url))return false;
        URI u=URI.create(url);
        return "net11.cc".equalsIgnoreCase(u.getHost())&&u.getPort()==-1;
    }
    static Video direct(JSONObject data,Item item)throws Notice{
        String url=field(data,"source");
        if(!secure(url)||!item.id().equals(field(data,"id")))throw new Notice(NO_SOURCE);
        URI u=URI.create(url);
        String host=u.getHost().toLowerCase(Locale.ROOT);
        if(u.getPort()!=-1||!(sameSite(url)||host.endsWith(".net11.cc")||host.equals("imgcdn.kim")||
            host.endsWith(".imgcdn.kim"))||!u.getPath().toLowerCase(Locale.ROOT).matches(".*[.](m3u8|mp4|webm)"))
            throw new Notice(NO_SOURCE);
        String name=field(data,"title");
        return new Video(url,SITE+"/",name.isEmpty()?item.title():name);
    }

    private JSONObject request(int section,String id,boolean play)throws Exception{
        JSONObject result=reader.read(section,id,play);
        if(result.optBoolean("verify")){
            verification=true;
            throw new Notice(VERIFY);
        }
        if(result.has("rows")||result.has("id"))verification=false;
        return result;
    }

    private void remember(Item item,int section){
        sections.put(item.id(),section);
        if(!item.title().isEmpty())titles.put(item.id(),item);
    }
    private Page catalogue(JSONObject json,int section)throws Exception{
        JSONArray rows=json.optJSONArray("rows");
        List<Row> shelves=new ArrayList<>();
        List<Item> features=new ArrayList<>();
        for(int i=0;rows!=null && i<Math.min(64,rows.length());i++){
            JSONObject row=rows.getJSONObject(i);
            JSONArray cards=row.getJSONArray("cards");
            List<Item> items=new ArrayList<>();
            Set<String> seen=new HashSet<>();
            for(int j=0;j<Math.min(80,cards.length());j++){
                JSONObject obj=cards.getJSONObject(j);
                String key=id(obj);
                String art=image(field(obj,"art"),key);
                if(key.isEmpty()||!art.matches("https://imgcdn[.]kim/poster/[a-zA-Z0-9_-]+/"+key+"[.](jpg|webp|png)")||!seen.add(key))continue;
                Item card=info(obj,0,key,art);
                items.add(card);remember(card,section);
            }
            if(items.isEmpty())continue;
            shelves.add(new Row(field(row,"name"),items));
            if(features.size()<5)features.add(items.get(0));
        }
        if(features.isEmpty())throw new Notice("No catalogue rows were available from net11.cc.");
        return new Page(features,shelves);
    }

    @Override Page home(int section)throws Exception{
        try{return catalogue(request(section,"",false),section);}
        catch(InterruptedException cancelled){throw cancelled;}
        catch(Exception siteFailure){
            if(System.currentTimeMillis()>=retryTvAt){
                try{return tv.home(section);}
                catch(InterruptedException cancelled){throw cancelled;}
                catch(Exception unavailable){
                    if(temporary(unavailable))retryTvAt=System.currentTimeMillis()+30000;
                }
            }
            throw siteFailure;
        }
    }

    @Override Detail details(Item item)throws Exception{
        if(item.provider()!=0)return tv.details(item);
        try{
            int section=sections.getOrDefault(item.id(),0);
            JSONObject data=request(section,item.id(),false);
            if(item.id().equals(field(data,"id"))&&!field(data,"title").isEmpty()){
                Item detail=info(data,0,item.id(),item.art());
                remember(detail,section);
                if(!data.optBoolean("series"))return new Detail(detail,Collections.emptyList(),0,Collections.emptyList());
            }
        }catch(InterruptedException cancelled){throw cancelled;}
        catch(Exception ignored){ /* The TV service can also resolve cached titles. */ }
        try{return tv.details(item);}
        catch(java.io.IOException unavailable){
            if(verification)throw new Notice(VERIFY);
            throw unavailable;
        }
    }

    @Override Video video(Item item)throws Exception{
        if(item.provider()!=0)return tv.video(item);
        try{
            JSONObject data=request(sections.getOrDefault(item.id(),0),item.id(),true);
            return direct(data,item);
        }catch(InterruptedException cancelled){throw cancelled;}
        catch(Exception unsupported){
            try{return tv.video(item);}
            catch(InterruptedException cancelled){throw cancelled;}
            catch(Exception unavailable){
                if(verification)throw new Notice(VERIFY);
                if(unsupported instanceof Notice notice)throw notice;
                throw unavailable;
            }
        }
    }

    @Override List<Integer> providers()throws Exception{return tv.providers();}
    @Override List<Item> episodes(Item item)throws Exception{return tv.episodes(item);}
    @Override List<Item> find(String query,int provider)throws Exception{
        if(provider!=0)return tv.find(query,provider);
        Map<String,Item> result=new LinkedHashMap<>();
        for(Item item:titles.values())if(item.title().toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT)))
            result.put(item.id(),item);
        try{for(Item item:tv.find(query,provider))result.put(item.id(),item);}
        catch(java.io.IOException unavailable){if(result.isEmpty())throw unavailable;}
        return new ArrayList<>(result.values());
    }
}
