package embedded.bedrock.runtime;

import java.util.*;
import com.viaversion.viaversion.api.minecraft.BlockPosition;
import com.viaversion.viaversion.api.minecraft.ChunkPosition;
import com.viaversion.viaversion.api.minecraft.chunks.PaletteType;
import net.raphimc.viabedrock.protocol.storage.ChunkTracker;
import net.raphimc.viabedrock.protocol.rewriter.BlockStateRewriter;
import embedded.bedrock.runtime.nativeworld.*;
import embedded.bedrock.runtime.nativeworld.NativeShapes.*;

/** Immutable section copies published on the translator thread; never reads its live palettes on the render thread. */
public final class CollisionWorld {
    private record Section(int x,int y,int z) {}
    private static final Map<Section,State[]> SECTIONS=new HashMap<>();
    private static final Map<Integer,State> PALETTE=new HashMap<>();
    private static ChunkTracker tracker;
    private CollisionWorld() {}
    public static synchronized void reset(ChunkTracker owner) {tracker=owner;SECTIONS.clear();PALETTE.clear();}
    public static synchronized void clear() {reset(null);}
    private static State state(int runtimeId) {
        if(PALETTE.containsKey(runtimeId)) return PALETTE.get(runtimeId);
        State state=NativeShapes.state(tracker.user().get(BlockStateRewriter.class).blockState(runtimeId));
        PALETTE.put(runtimeId,state);return state;
    }
    public static synchronized void sent(ChunkTracker owner,int x,int z) {
        if(tracker!=owner) return;
        var chunk=owner.getChunk(x,z);if(chunk==null) return;
        for(int i=0;i<chunk.getSections().length;i++) snapshot(x,(owner.getMinY()>>4)+i,z);
    }
    private static void snapshot(int x,int y,int z) {
        var section=tracker.getChunkSection(x,y,z);Section key=new Section(x,y,z);
        if(section==null || section.hasPendingBlockUpdates()) {SECTIONS.remove(key);return;}
        var palettes=section.palettes(PaletteType.BLOCKS);
        if(palettes.isEmpty() || palettes.get(0).size()==1) {
            SECTIONS.put(key,new State[]{state(palettes.isEmpty()?tracker.bedrockAirId():palettes.get(0).idByIndex(0))});return;
        }
        State[] copy=new State[4096];
        if(palettes.isEmpty()) {Arrays.fill(copy,state(tracker.bedrockAirId()));}
        else for(int bx=0;bx<16;bx++) for(int by=0;by<16;by++) for(int bz=0;bz<16;bz++)
            copy[(by<<8)|(bz<<4)|bx]=state(palettes.get(0).idAt(bx,by,bz));
        SECTIONS.put(key,copy);
    }
    public static synchronized void changed(ChunkTracker owner,BlockPosition pos,int layer) {
        if(tracker!=owner || layer!=0) return;
        var section=owner.getChunkSection(pos);if(section==null || section.hasPendingBlockUpdates()) return;
        Section key=new Section(pos.x()>>4,pos.y()>>4,pos.z()>>4);State[] previous=SECTIONS.get(key);
        if(previous==null) return; // Do not expose a chunk until its Java packet has been sent.
        State[] next;
        if(previous.length==1) {next=new State[4096];Arrays.fill(next,previous[0]);}else next=previous.clone();
        next[((pos.y()&15)<<8)|((pos.z()&15)<<4)|(pos.x()&15)]=state(owner.getBlockState(pos));SECTIONS.put(key,next);
    }
    public static synchronized void unloaded(ChunkTracker owner,ChunkPosition pos) {
        if(tracker==owner) SECTIONS.keySet().removeIf(s->s.x==pos.chunkX() && s.z==pos.chunkZ());
    }
    private static final class Unknown extends RuntimeException {}
    private static State at(int x,int y,int z,int ignored) {
        if(y<tracker.getMinY() || y>=tracker.getMaxY()) return NativeShapes.state(net.raphimc.viabedrock.api.model.BedrockBlockState.AIR);
        State[] section=SECTIONS.get(new Section(x>>4,y>>4,z>>4));
        if(section==null) throw new Unknown();
        return section[section.length==1?0:((y&15)<<8)|((z&15)<<4)|(x&15)];
    }
    /** JDK arrays only: native boxes, Java-fallback cells, special contact descriptors. */
    public static synchronized Object[] query(String dimension,double[] bounds,float[] actor) {
        if(tracker==null || !tracker.getDimension().getKey().equals(dimension) || bounds==null || bounds.length!=6 || actor==null || actor.length!=5) return null;
        for(double v:bounds) if(!Double.isFinite(v) || Math.abs(v)>33_554_432) return null;
        for(float v:actor) if(!Float.isFinite(v)) return null;
        int x0=(int)Math.floor(bounds[0])-1,y0=(int)Math.floor(bounds[1])-1,z0=(int)Math.floor(bounds[2])-1;
        int x1=(int)Math.floor(bounds[3])+1,y1=(int)Math.floor(bounds[4])+1,z1=(int)Math.floor(bounds[5])+1;
        long volume=(long)(x1-x0+1)*(y1-y0+1)*(z1-z0+1);
        if(x1<x0 || y1<y0 || z1<z0 || volume>32768) return null;
        ArrayList<Float> boxes=new ArrayList<>();ArrayList<Integer> fallback=new ArrayList<>(),contacts=new ArrayList<>();
        try {
            Box query=Box.fromNativeBounds(bounds[0],bounds[1],bounds[2],bounds[3],bounds[4],bounds[5]);
            for(int x=x0;x<=x1;x++) for(int y=y0;y<=y1;y++) for(int z=z0;z<=z1;z++) {
                State state=at(x,y,z,0);List<Box> shapes=NativeShapes.collision(CollisionWorld::at,new Pos(x,y,z),state,actor);
                if(shapes==null) {fallback.add(x);fallback.add(y);fallback.add(z);}
                else for(Box shape:shapes) {
                    Box b=shape.offset(x,y,z);if(!b.intersects(query)) continue;
                    boxes.add(b.minX);boxes.add(b.minY);boxes.add(b.minZ);boxes.add(b.maxX);boxes.add(b.maxY);boxes.add(b.maxZ);
                    if(boxes.size()>24576) return null;
                }
                int kind=contact(state);
                if(kind==1) {
                    State below=at(x,y-1,z,0);
                    if(below!=null && !below.network().is("minecraft:air") && !below.network().is("minecraft:water") && !below.network().is("minecraft:flowing_water")) kind=11;
                }
                if(kind==6 || kind==8) {State above=at(x,y+1,z,0);if(above!=null && above.network().is("minecraft:air")) kind++;}
                if(kind!=0) {contacts.add(x);contacts.add(y);contacts.add(z);contacts.add(kind);}
            }
        } catch(Unknown | NullPointerException e) {return null;}
        float[] b=new float[boxes.size()];for(int i=0;i<b.length;i++) b[i]=boxes.get(i);
        return new Object[]{b,ints(fallback),ints(contacts)};
    }
    private static int[] ints(List<Integer> v) {int[] a=new int[v.size()];for(int i=0;i<a.length;i++) a[i]=v.get(i);return a;}
    private static int contact(State s) {
        if(s==null) return 0;
        return switch(s.network().identifier()) {
            case "minecraft:scaffolding"->1;case "minecraft:powder_snow"->2;
            case "minecraft:web","minecraft:cobweb"->3;case "minecraft:sweet_berry_bush"->4;case "minecraft:honey_block"->5;
            case "minecraft:slime","minecraft:slime_block"->12;
            case "minecraft:bubble_column"->s.network().booleanProperty("drag_down",s.network().booleanProperty("drag_down_bit",false))?8:6;
            case "minecraft:ladder","minecraft:vine","minecraft:weeping_vines","minecraft:weeping_vines_plant","minecraft:twisting_vines","minecraft:twisting_vines_plant","minecraft:cave_vines","minecraft:cave_vines_body_with_berries","minecraft:cave_vines_head_with_berries"->10;
            default->0;
        };
    }
}
