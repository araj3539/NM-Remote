package local.tv.nmremote;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.json.*;
import static local.tv.nmremote.Catalog.*;

/** One public catalogue snapshot per section. Never store raw responses or session data. */
final class CatalogueCache {
    private static final long MAX_AGE=7L*24*60*60*1000;
    private static final int LIMIT=2*1024*1024;
    private final File directory;
    CatalogueCache(File directory){this.directory=directory;}

    private File file(int section){return new File(directory,"catalogue-v1-"+PAGES[section]+".json");}

    private static String artwork(String url,String key){
        return url.contains("?") || !url.startsWith("https://imgcdn.kim/") ? "" : image(url,key);
    }

    private static JSONArray cards(List<Item> list){
        JSONArray out=new JSONArray();
        for(Item item:list){
            out.put(new JSONArray().put(item.id()).put(item.title()).put(artwork(item.art(),item.id()))
                .put(item.meta()).put(item.summary()));
        }
        return out;
    }

    private static List<Item> readCards(JSONArray data,int limit)throws JSONException{
        List<Item> list=new ArrayList<>();
        for(int i=0;i<Math.min(data.length(),limit);i++){
            JSONArray card=data.getJSONArray(i);
            String key=id(card.getString(0));
            if(!key.isEmpty())list.add(new Item(0,key,card.getString(1),artwork(card.getString(2),key),
                card.getString(3),card.getString(4)));
        }
        return list;
    }

    Page read(int section){
        File path=file(section);
        try {
            long age=System.currentTimeMillis()-path.lastModified();
            if(age<0 || age>MAX_AGE || path.length()==0 || path.length()>LIMIT)return null;
            JSONArray data=new JSONArray(new String(Files.readAllBytes(path.toPath()),StandardCharsets.UTF_8));
            List<Item> features=readCards(data.getJSONArray(0),12);
            List<Row> rows=new ArrayList<>();
            for(int i=1;i<Math.min(data.length(),65);i++){
                JSONArray row=data.getJSONArray(i);
                List<Item> items=readCards(row.getJSONArray(1),80);
                if(!items.isEmpty())rows.add(new Row(row.getString(0),items));
            }
            return features.isEmpty()?null:new Page(features,rows);
        }catch(IOException|JSONException|RuntimeException ignored){return null;}
    }

    void save(int section,Page page){
        if(page.featured().isEmpty())return;
        File temp=null;
        try {
            JSONArray data=new JSONArray().put(cards(page.featured()));
            for(Row row:page.shelves())data.put(new JSONArray().put(row.title()).put(cards(row.items())));
            byte[] bytes=data.toString().getBytes(StandardCharsets.UTF_8);
            if(bytes.length>LIMIT)return;
            temp=File.createTempFile("catalogue-",".tmp",directory);
            Files.write(temp.toPath(),bytes);
            Files.move(temp.toPath(),file(section).toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }catch(IOException|RuntimeException ignored){
            // A full or unavailable cache must not turn a successful fetch into an outage.
        }finally{if(temp!=null)temp.delete();}
    }
}
