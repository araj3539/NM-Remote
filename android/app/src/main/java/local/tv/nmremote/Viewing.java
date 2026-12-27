package local.tv.nmremote;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.*;
import java.util.*;
import static local.tv.nmremote.Catalog.*;

/** Bounded on-device history. Never persist video URLs, referrers, credentials or search strings. */
final class Viewing {
    record Mark(Item media,Item parent,long position,long duration,boolean finished,List<Item> season) {
        Mark(Item media,Item parent,long position,long duration,boolean finished){
            this(media,parent,position,duration,finished,Collections.emptyList());
        }
        int percent(){return duration<=0?0:(int)Math.min(100,position*100/duration);}
        String remaining(){return duration<=0?"Resume":Math.max(1,(duration-position+59999)/60000)+" min left";}
    }
    private final SharedPreferences store;
    final List<Mark> recent=new ArrayList<>();
    final Set<String> liked=new LinkedHashSet<>(),hidden=new LinkedHashSet<>();

    Viewing(Context context){
        store=context.getSharedPreferences("on_device_viewing",Context.MODE_PRIVATE);
        try {
            JSONArray records=new JSONArray(store.getString("progress","[]"));
            for(int n=0;n<records.length() && n<60;n++){
                JSONObject r=records.getJSONObject(n);
                int provider=r.getInt("provider");
                String media=id(r.opt("id")),parent=id(r.opt("parent"));
                if(provider<0||provider>=CODES.length||media.isEmpty()||parent.isEmpty())continue;
                String art=r.optString("art");
                Item root=new Item(provider,parent,r.optString("title"),provider==MOV?movArt(art):image(art,parent),"","");
                Item playable=new Item(provider,media,r.optString("name"),root.art(),"","");
                recent.add(new Mark(playable,root,Math.max(0,r.optLong("ms")),Math.max(0,r.optLong("total")),
                    r.optBoolean("done"),items(r.optJSONArray("season"),provider,"")));
            }
        } catch(JSONException ignored) { /* Corrupt records cannot prevent Home from opening. */ }
        liked.addAll(store.getStringSet("liked",Collections.emptySet()));
        hidden.addAll(store.getStringSet("hidden",Collections.emptySet()));
    }

    static String key(Item item){return CODES[item.provider()]+"/"+item.id();}
    boolean likes(Item item){return liked.contains(key(item));}
    void feedback(Item item,boolean like){
        String k=key(item);
        Set<String> target=like?liked:hidden;
        (like?hidden:liked).remove(k);
        if(!target.remove(k))target.add(k);
        while(target.size()>200)target.remove(target.iterator().next());
        store.edit().putStringSet("liked",new HashSet<>(liked)).putStringSet("hidden",new HashSet<>(hidden)).apply();
    }
    void clear(){recent.clear();liked.clear();hidden.clear();store.edit().clear().apply();}

    Mark progress(Item item){
        for(Mark mark:recent)if(key(mark.media()).equals(key(item))&&!mark.finished())return mark;
        return null;
    }
    long resume(Item media){Mark mark=progress(media);return mark==null?0:mark.position();}
    void forget(Item item){
        recent.removeIf(m->key(m.media()).equals(key(item)));persist();
    }
    void removeSeries(Item parent){
        recent.removeIf(m->key(m.parent()).equals(key(parent)));persist();
    }
    void record(Item media,Item parent,long position,long duration,boolean ended){
        record(media,parent,position,duration,ended,Collections.emptyList());
    }
    void record(Item media,Item parent,long position,long duration,boolean ended,List<Item> season){
        if(position<5000&&!ended)return;
        boolean finished=ended || (duration>0 && duration-position<=Math.min(30000,duration/20));
        recent.removeIf(m->key(m.media()).equals(key(media)));
        recent.add(0,new Mark(media,parent,position,Math.max(0,duration),finished,
            finished?Collections.emptyList():season));
        if(recent.size()>60)recent.remove(recent.size()-1);
        persist();
    }
    private void persist(){
        JSONArray array=new JSONArray();
        for(Mark m:recent){
            Item parent=m.parent(),item=m.media();
            // Only stable, public artwork paths survive. Signed artwork is reloaded from the catalogue.
            String art=parent.art();
            if(art.contains("?") || !(art.startsWith("https://imgcdn.kim/")||!movArt(art).isEmpty()))art="";
            JSONArray ids=new JSONArray();
            for(Item episode:m.season())if(ids.length()<80)ids.put(episode.id());
            try{
                array.put(new JSONObject().put("provider",item.provider()).put("id",item.id())
                    .put("season",ids)
                    .put("name",item.title()).put("parent",parent.id()).put("title",parent.title())
                    .put("art",art).put("ms",m.position()).put("total",m.duration()).put("done",m.finished()));
            }catch(JSONException ignored){}
        }
        store.edit().putString("progress",array.toString()).apply();
    }

    List<Mark> unfinished(){
        Set<String> seen=new HashSet<>();
        List<Mark> items=new ArrayList<>();
        for(Mark mark:recent){
            if(seen.add(key(mark.parent())) && !mark.finished())items.add(mark);
            if(items.size()==12)break;
        }
        return items;
    }
}
