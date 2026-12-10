package embedded.bedrock.runtime.nativeworld;

import java.io.*;
import java.util.*;
import java.util.zip.GZIPInputStream;
import net.raphimc.viabedrock.api.model.BlockState;

/** Pinned Navro 2225 state identities, static shapes and native neighbour predicates.
 * Dynamic formulas adapted from Navro (c) 2026 Nioney1277, MIT: licenses/Navro-MIT.txt.
 */
public final class NativeShapes {
    public static final int WATER=1,LAVA=2,PASS_THROUGH=4,STURDY=8,FENCE=16,PANE=32,STAIRS=64,WALL=128,
            CHORUS=256,CHORUS_FLOWER=512,CONNECTION_EXCEPTION=1024,MAPPED_FENCE=2048,MAPPED_WALL=4096,
            FENCE_GATE=8192,SHULKER=16384,BAMBOO_SAPLING=32768;
    public record Pos(int x,int y,int z) {public int getX(){return x;} public int getY(){return y;} public int getZ(){return z;}}
    public record Properties(int id,int damage,int flags,Direction gateFace,List<Box> wall) {
        public boolean has(int flags){return (this.flags&flags)!=0;}
        public int getId(){return id;} public int getDamage(){return damage;}
    }
    public record NetworkBlockState(BlockState value) {
        public String identifier(){return value.namespacedIdentifier();}
        public boolean is(String name){return identifier().equals(name);}
        public boolean identifierContains(String name){return identifier().contains(name);}
        public boolean hasProperty(String key){return value.properties().containsKey(key);}
        public String stringProperty(String key,String fallback){return value.properties().getOrDefault(key,fallback);}
        public int intProperty(String key,int fallback){try{return Integer.parseInt(stringProperty(key,""));}catch(NumberFormatException e){return fallback;}}
        public boolean booleanProperty(String key,boolean fallback){String v=value.properties().get(key);return v==null?fallback:v.equals("1")||v.equals("true");}
    }
    public record State(NetworkBlockState network,Properties nativeState,int kind,List<Box> boxes) {
        public NetworkBlockState getNetworkState(){return network;} public Properties getBlock(){return nativeState;}
        public boolean isFaceSturdy(Context ignored){return nativeState.has(STURDY);}
    }
    public interface WorldAccess {State getBlockState(int x,int y,int z,int layer);}
    public static final class Context {public final WorldAccess compensatedWorld;public Context(WorldAccess world){compensatedWorld=world;}}
    private static final Map<BlockState,State> STATES=new HashMap<>();
    private static final Map<Integer,List<Box>> DYNAMIC=new HashMap<>();
    static {
        try(var in=new DataInputStream(new GZIPInputStream(Objects.requireNonNull(NativeShapes.class.getResourceAsStream("/embedded/bedrock/shapes-2225.bin.gz"))))) {
            if(in.readInt()!=0x45424332 || in.readInt()!=2225) throw new IOException("Wrong Bedrock collision data");
            int count=in.readInt();
            for(int i=0;i<count;i++) {
                String name=in.readUTF();Map<String,String> props=new HashMap<>();int n=in.readUnsignedShort();
                for(int j=0;j<n;j++) props.put(in.readUTF(),in.readUTF());
                int kind=in.readUnsignedByte();List<Box> boxes=boxes(in);
                int id=in.readInt(),damage=in.readInt(),flags=in.readInt(),face=in.readByte();List<Box> wall=boxes(in);
                String[] parts=name.split(":",2);BlockState state=new BlockState(parts[0],parts[1],props);
                STATES.put(state,new State(new NetworkBlockState(state),new Properties(id,damage,flags,face<0?null:Direction.values()[face],wall),kind,boxes));
            }
            count=in.readInt();for(int i=0;i<count;i++) DYNAMIC.put(in.readInt(),boxes(in));
            if(in.read()!=-1) throw new IOException("Trailing collision data");
        } catch(IOException e){throw new ExceptionInInitializerError(e);}
    }
    private NativeShapes() {}
    private static List<Box> boxes(DataInputStream in)throws IOException {
        int count=in.readUnsignedShort();ArrayList<Box> boxes=new ArrayList<>(count);
        for(int j=0;j<count;j++) boxes.add(new Box(in.readFloat(),in.readFloat(),in.readFloat(),in.readFloat(),in.readFloat(),in.readFloat()));
        return List.copyOf(boxes);
    }
    public static State state(BlockState key){return STATES.get(key);}
    static List<Box> dynamicShape(int type,int state){return DYNAMIC.get(type<<24|state);}
    /** null deliberately requests a Java fallback; it never means air. */
    public static List<Box> collision(WorldAccess world,Pos pos,State state,float[] actor) {
        if(state==null || state.kind==0 || state.network.identifierContains("piston") || state.nativeState.has(SHULKER)) return null;
        if(state.nativeState.has(PASS_THROUGH)) return List.of();
        String name=state.network.identifier();
        if(state.nativeState.has(FENCE|PANE|STAIRS|WALL|CHORUS) || name.endsWith("_fence") || name.endsWith("_wall"))
            return DynamicCollision.getCollisionBox(new Context(world),pos,state);
        if(name.equals("minecraft:bamboo")) return PlantCollision.bamboo(pos,state.network);
        if(name.equals("minecraft:pointed_dripstone")) return PlantCollision.pointedDripstone(pos,state.network);
        return switch(state.kind) {
            case 1 -> state.boxes;
            case 2 -> door(world,pos,state);
            case 3 -> actor[0]>=pos.y+1F-Box.COLLISION_EPSILON && actor[3]==0 ? List.of(new Box(0,.875F,0,1,1,1)):List.of();
            case 4 -> actor[0]<pos.y+1F-Math.ulp(1F) || actor[2]!=0 ? List.of()
                    : actor[1]>2.5F?List.of(new Box(0,0,0,1,.9F,1)):actor[4]!=0?List.of(new Box(0,0,0,1,1,1)):List.of();
            default -> null;
        };
    }
    private static List<Box> door(WorldAccess world,Pos pos,State state) {
        var n=state.network;boolean top=n.booleanProperty("upper_block_bit",false);
        State other=world.getBlockState(pos.x,pos.y+(top?-1:1),pos.z,0);
        boolean paired=other!=null && n.identifier().equals(other.network.identifier());
        var lower=top&&paired?other.network:n;var upper=!top&&paired?other.network:n;
        String cardinal=lower.stringProperty("minecraft:cardinal_direction",lower.stringProperty("cardinal_direction",""));
        int direction=switch(cardinal){case "north"->3;case "east"->0;case "south"->1;case "west"->2;default->(lower.intProperty("direction",0)+1)&3;};
        boolean open=lower.booleanProperty("open_bit",false),right=upper.booleanProperty("door_hinge_bit",false);
        int side=switch(direction){case 2->!open?0:right?3:1;case 3->!open?1:right?0:2;case 0->!open?2:right?1:3;default->!open?3:right?2:0;};
        return List.of(switch(side){case 0->new Box(0,0,0,1,1,.1825F);case 1->new Box(.8175F,0,0,1,1,1);case 2->new Box(0,0,.8175F,1,1,1);default->new Box(0,0,0,.1825F,1,1);});
    }
}
