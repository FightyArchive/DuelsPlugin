package de.fightyfinn.duels;

import java.util.*;
import java.util.function.BiPredicate;

final class SoloQueue {
    private final Map<UUID,Long> waiting=new LinkedHashMap<>();
    boolean join(UUID id,long now){return waiting.putIfAbsent(id,now)==null;}
    boolean leave(UUID id){return waiting.remove(id)!=null;}
    boolean contains(UUID id){return waiting.containsKey(id);}
    int size(){return waiting.size();}
    List<UUID> snapshot(){return List.copyOf(waiting.keySet());}
    long seconds(UUID id,long now){return Math.max(0,now-waiting.getOrDefault(id,now))/1000;}
    List<UUID> pair(BiPredicate<UUID,UUID> compatible){
        var ids=snapshot();
        for(int i=0;i<ids.size();i++)
            for(int j=i+1;j<ids.size();j++)
                if(compatible.test(ids.get(i),ids.get(j)))return List.of(ids.get(i),ids.get(j));
        return List.of();
    }
}