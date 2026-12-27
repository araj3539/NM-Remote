package local.tv.nmremote;

import java.util.*;
import static local.tv.nmremote.Catalog.*;

record Playback(Video video,Item media,Item parent,List<Item> season,Service service){
    Item following(){
        for(int i=0;i+1<season.size();i++)
            if(Viewing.key(media).equals(Viewing.key(season.get(i))))return season.get(i+1);
        return null;
    }
    Playback resolve(Item target)throws Exception{
        return new Playback(service.video(target),target,parent,season,service);
    }
    static String time(long millis){
        long s=Math.max(0,millis)/1000;
        return s>=3600?String.format(Locale.ROOT,"%d:%02d:%02d",s/3600,s/60%60,s%60)
            :String.format(Locale.ROOT,"%d:%02d",s/60,s%60);
    }
    static long seek(long position,long by,long duration){
        return Math.max(0,Math.min(position+by,duration>0?duration:Long.MAX_VALUE));
    }
}
