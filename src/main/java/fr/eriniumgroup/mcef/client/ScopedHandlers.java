package fr.eriniumgroup.mcef.client;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Scoped registrations are never dispatched for a different key; global listeners retain legacy behavior. */
final class ScopedHandlers<K,T>{
    interface Lease extends AutoCloseable{void close();}
    private record Entry<T>(T handler){}
    private final CopyOnWriteArrayList<Entry<T>> global=new CopyOnWriteArrayList<>();
    private final ConcurrentHashMap<K,CopyOnWriteArrayList<Entry<T>>> scoped=new ConcurrentHashMap<>();
    void addGlobal(T listener){global.add(new Entry<>(Objects.requireNonNull(listener)));}
    Lease add(K key,T listener){
        Objects.requireNonNull(key);Entry<T> entry=new Entry<>(Objects.requireNonNull(listener));
        scoped.compute(key,(k,list)->{if(list==null)list=new CopyOnWriteArrayList<>();list.add(entry);return list;});
        AtomicBoolean closed=new AtomicBoolean();
        return ()->{if(!closed.compareAndSet(false,true))return;scoped.computeIfPresent(key,(k,list)->{list.removeIf(e->e==entry);return list.isEmpty()?null:list;});};
    }
    List<T> snapshot(K key){
        ArrayList<T> out=new ArrayList<>();var page=key==null?null:scoped.get(key);
        if(page!=null)for(var e:page)out.add(e.handler());
        for(var e:global)out.add(e.handler());
        return List.copyOf(out);
    }
    void clear(K key){if(key!=null)scoped.remove(key);}
}
