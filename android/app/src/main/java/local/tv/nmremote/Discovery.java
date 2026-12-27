package local.tv.nmremote;

import java.util.*;
import static local.tv.nmremote.Catalog.*;
import static local.tv.nmremote.Viewing.*;

/** Rank catalogue rows by overlap with likes and recent viewing, then mix across rows. */
final class Discovery {
    record Home(List<Item> featured,List<Row> rows,Row continuing,Row suggestions) {}
    private record Group(Row row,int affinity,int order) {}

    static Home arrange(Page source, List<Mark> history, Set<String> likes, Set<String> hidden,
                        List<Mark> unfinished,long seed) {
        Map<String,Integer> interest=new HashMap<>();
        Map<String,Item> cards=new HashMap<>();
        Set<String> watched=new HashSet<>(),used=new HashSet<>(hidden);
        int rank=0;
        for(Mark mark:history){
            String k=key(mark.parent());
            watched.add(k);
            interest.putIfAbsent(k,Math.max(1,6-rank++/3));
        }
        for(String k:likes)interest.put(k,10);
        for(String k:hidden)interest.put(k,-8);
        List<Group> groups=new ArrayList<>();
        Random random=new Random(seed);
        for(Row row:source.shelves()){
            if(row.items().isEmpty())continue;
            int affinity=0;
            for(Item item:row.items()){
                String k=key(item);
                cards.putIfAbsent(k,item);
                affinity+=interest.getOrDefault(k,0);
            }
            groups.add(new Group(row,affinity,random.nextInt()));
        }
        List<Row> rows=new ArrayList<>();
        List<Item> resumes=new ArrayList<>();
        for(Mark m:unfinished){
            Item media=m.media(),parent=m.parent(),original=cards.get(key(parent));
            if(!used.add(key(parent)))continue;
            String name=media.title().isEmpty()?parent.title():media.title();
            String art=original==null?parent.art():original.art();
            resumes.add(new Item(media.provider(),media.id(),name,art,"",""));
        }
        Row continuing=new Row("Continue watching",resumes);
        if(!resumes.isEmpty())rows.add(continuing);
        List<Item> featured=new ArrayList<>();
        for(Item item:source.featured()){
            if(!watched.contains(key(item))&&used.add(key(item)))featured.add(item);
        }
        if(featured.isEmpty()){
            for(Row row:source.shelves()){
                for(Item item:row.items())if(!watched.contains(key(item))&&used.add(key(item))){
                    featured.add(item);break;
                }
                if(featured.size()==3)break;
            }
        }

        List<Group> ranked=new ArrayList<>(groups);
        ranked.sort(Comparator.comparingInt(Group::affinity).reversed().thenComparingInt(Group::order));
        List<Item> picks=new ArrayList<>();
        boolean personal=false;
        // Preserve category navigation in small catalogues, and cap the influence of a single row.
        int limit=Math.min(12,cards.size()/3);
        if(limit>=3){
            for(int round=0;round<3 && picks.size()<limit;round++){
                for(Group group:ranked){
                    List<Item> list=group.row().items();
                    int start=Math.floorMod((int)seed+round*7,list.size());
                    for(int n=0;n<list.size();n++){
                        Item item=list.get((start+n)%list.size());
                        String k=key(item);
                        if(watched.contains(k)||likes.contains(k)||!used.add(k))continue;
                        picks.add(new Item(item.provider(),item.id(),item.title(),item.art(),group.row().title(),item.summary()));
                        personal|=group.affinity()>0;
                        break;
                    }
                    if(picks.size()==limit)break;
                }
            }
        }
        Row suggestions=new Row(personal?"Picked for you":"Discover today",picks);
        if(!picks.isEmpty())rows.add(suggestions);
        // Stable sort preserves the service's order for ties, including its ranked charts.
        groups.sort(Comparator.comparingInt(Group::affinity).reversed());
        for(Group g:groups){
            List<Item> unique=new ArrayList<>();
            for(Item item:g.row().items()){
                if(used.add(key(item)))unique.add(item);
            }
            if(!unique.isEmpty())rows.add(new Row(g.row().title(),unique));
        }
        return new Home(featured,rows,continuing,suggestions);
    }
}
