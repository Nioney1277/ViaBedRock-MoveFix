package embedded.bedrock.runtime.skin;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.UUID;

/** Coalesces updates without sharing Netty, AWT or protocol objects with the game class loader. */
public final class SkinMailbox {
    private static final int MAX_PLAYERS=256,MAX_BYTES=32*1024*1024;
    private final LinkedHashMap<UUID,Object[]> pending=new LinkedHashMap<>();
    private Object owner;
    private int port=-1,bytes;
    public synchronized void bind(int port,Object channel) {clear();this.port=port;owner=channel;}
    public synchronized boolean accepts(Object channel) {return owner!=null&&owner==channel;}
    public synchronized void put(Object channel,UUID player,Object[] snapshot) {
        if(!accepts(channel)) return;
        Object[] old=pending.remove(player);
        if(old!=null) bytes-=size(old);
        pending.put(player,snapshot);bytes+=size(snapshot);
        while(pending.size()>MAX_PLAYERS||bytes>MAX_BYTES) {
            var iterator=pending.values().iterator();Object[] value=iterator.next();iterator.remove();bytes-=size(value);
        }
    }
    public synchronized Object[][] drain(int expectedPort,int limit) {
        if(port<=0||port!=expectedPort) return new Object[0][];
        var result=new ArrayList<Object[]>();var iterator=pending.values().iterator();
        while(iterator.hasNext()&&result.size()<Math.min(Math.max(limit,0),16)) {
            Object[] value=iterator.next();iterator.remove();bytes-=size(value);result.add(value);
        }
        return result.toArray(Object[][]::new);
    }
    public synchronized void clear() {pending.clear();bytes=0;owner=null;port=-1;}
    private static int size(Object[] value) {return value.length==1?0:((int[])value[3]).length*4+((int[])value[6]).length*4;}
}
