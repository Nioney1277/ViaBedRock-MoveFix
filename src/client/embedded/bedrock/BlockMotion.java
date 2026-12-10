package embedded.bedrock;

import embedded.bedrock.BedrockMotion.Vector;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Modern block motion adapted from Navro ClimbableBlockPhysics, ScaffoldingCollision,
 * NavroBlockState and BlockEffects. Copyright (c) 2026 Nioney1277; MIT: licenses/Navro-MIT.txt.
 */
public final class BlockMotion {
    public record Context(boolean scaffold,boolean powder,boolean climb,boolean overDescendable) {}
    private static Entity owner;
    private static int tick=-1;
    private static Vector stuck=new Vector(0,0,0);
    private static boolean motionFrame;
    private static String dimension;
    private static LocalPlayer jumpingPlayer;
    private static String jumpDimension;
    private static int jumpTick=-1,climbJumpDelay;
    private static Context jumpContext;
    private BlockMotion() {}
    public static void clear() {owner=null;tick=-1;stuck=new Vector(0,0,0);motionFrame=false;dimension=null;jumpingPlayer=null;jumpDimension=null;jumpTick=-1;climbJumpDelay=0;jumpContext=null;}
    public static boolean motionFrame(Entity p) {return p==owner && p.tickCount==tick && motionFrame && MoveFixHooks.motionEntity(owner);}
    public static Context begin(Entity p) {
        String world=p.level().dimension().identifier().toString();
        if(owner!=p || !world.equals(dimension)) {stuck=new Vector(0,0,0);owner=p;dimension=world;}
        tick=p.tickCount;motionFrame=false;
        if(p instanceof LocalPlayer local) {
            Context context=prepareJump(local);
            if(context==null) {stuck=new Vector(0,0,0);return null;}
            motionFrame=true;return context;
        }
        MotionWorld.Sample sample=MotionWorld.sample(p,p.getBoundingBox().inflate(0,1,0));
        if(sample==null) {stuck=new Vector(0,0,0);return null;}
        motionFrame=true;return context(p,sample.contacts());
    }
    public static Context context(Entity p,int[] cells) {
        boolean scaffold=false,powder=false,climb=false,over=false;AABB b=p.getBoundingBox();int feet=(int)Math.floor(b.minY),below=(int)Math.floor(b.minY-1F);
        for(int i=0;i<cells.length;i+=4) {
            int x=cells[i],y=cells[i+1],z=cells[i+2],kind=cells[i+3];
            if(x>Math.floor(b.maxX) || x<Math.floor(b.minX) || z>Math.floor(b.maxZ) || z<Math.floor(b.minZ)) continue;
            if(y==feet) {scaffold|=kind==1||kind==11;powder|=kind==2&&NativeWorld.boots(p);}
            if(y==below) over|=kind==11 || kind==2&&NativeWorld.boots(p);
            if(y==feet && x==(int)Math.floor(p.getX()) && z==(int)Math.floor(p.getZ())) climb|=kind==10;
        }
        return new Context(scaffold,powder,climb,over);
    }
    /** Sample once before jumping; an accepted scaffold ascent delays later ground jumps. */
    public static Context prepareJump(LocalPlayer p) {
        String world=p.level().dimension().identifier().toString();
        if(jumpingPlayer!=p || !world.equals(jumpDimension)) {
            jumpingPlayer=p;jumpDimension=world;jumpTick=-1;climbJumpDelay=0;
        }
        if(jumpTick==p.tickCount) return jumpContext;
        jumpTick=p.tickCount;
        if(climbJumpDelay>0) climbJumpDelay--;
        MotionWorld.Sample sample=MotionWorld.sample(p,p.getBoundingBox().inflate(0,1,0));
        jumpContext=sample==null?null:context(p,sample.contacts());
        if(jumpContext!=null && ascending(p,jumpContext)) climbJumpDelay=10;
        return jumpContext;
    }
    public static boolean groundJumpReady(LocalPlayer p) {prepareJump(p);return climbJumpDelay==0;}
    public static boolean ascending(LocalPlayer p,Context c) {
        return p.input.keyPresses.jump() && !p.getAbilities().flying
                && !(c.overDescendable && p.input.keyPresses.shift()) && (c.scaffold||c.powder);
    }
    public static Vector blockJump(LocalPlayer p,Context c,Vector v) {
        if(c.overDescendable && p.input.keyPresses.shift()) v=new Vector(v.x(),-.15F,v.z());
        if(p.input.keyPresses.jump()) {
            if(ascending(p,c)) return new Vector(v.x(),.15F,v.z());
            if(c.climb) return new Vector(v.x(),.2F,v.z());
        }
        return v;
    }
    public static Vector slowed(Entity p,Vector requested) {
        if(!motionFrame(p) || stuck.x()*stuck.x()+stuck.y()*stuck.y()+stuck.z()*stuck.z()<=1e-7F) return requested;
        Vector output=requested.multiply(stuck.x(),stuck.y(),stuck.z());stuck=new Vector(0,0,0);
        p.setDeltaMovement(Vec3.ZERO);return output;
    }
    /** Suppress Java's pending multiplier; native arithmetic already consumed its own copy. */
    public static Vec3 vanillaStuck(Vec3 original,Entity entity) {return motionFrame(entity)?Vec3.ZERO:original;}
    public static float vanillaSpeedFactor(float original,Entity entity) {return motionFrame(entity)?1F:original;}
    public static boolean stuck(Entity entity,BlockState state,Vec3 ignored) {
        return motionFrame(entity) && (state.is(Blocks.COBWEB)||state.is(Blocks.SWEET_BERRY_BUSH)||state.is(Blocks.POWDER_SNOW));
    }
    public static void finish(Entity p) {
        if(!motionFrame(p)) return;
        MotionWorld.Sample sample=MotionWorld.sample(p,p.getBoundingBox());
        if(sample==null) {stuck=new Vector(0,0,0);return;}
        int[] cells=sample.contacts();AABB b=p.getBoundingBox();Vec3 delta=p.getDeltaMovement();Vector v=new Vector((float)delta.x,(float)delta.y,(float)delta.z);
        // Stepped-on sticky blocks precede entity-inside effects in Navro.
        int sx=(int)Math.floor(p.getX()),sy=(int)Math.floor(b.minY-.2F),sz=(int)Math.floor(p.getZ());
        for(int i=0;i<cells.length;i+=4) if(!(p instanceof net.minecraft.world.entity.vehicle.boat.AbstractBoat) && p.onGround() && cells[i]==sx && cells[i+1]==sy && cells[i+2]==sz && (cells[i+3]==5||cells[i+3]==12)) {
            v=SpecialMotion.standOnSlime(v,p.isShiftKeyDown());break;
        }
        for(int i=0;i<cells.length;i+=4) {
            int x=cells[i],y=cells[i+1],z=cells[i+2],kind=cells[i+3];
            if(!inside(b,x,y,z,.001)) continue;
            Vector multiplier=null;
            if(kind==3) multiplier=p instanceof net.minecraft.world.entity.LivingEntity living && living.hasEffect(MobEffects.WEAVING)?new Vector(.5F,.25F,.5F):new Vector(.25F,.05F,.25F);
            if(kind==4) multiplier=new Vector(.8F,.75F,.8F);
            if(kind==2 && !(x>=b.minX && x<b.maxX && y>=b.minY+.001F && y<b.maxY+.001F && z>=b.minZ && z<b.maxZ)
                    && (float)p.getY()<y+1-1e-5F) multiplier=new Vector(.9F,1.5F,.9F);
            if(multiplier!=null) {
                boolean any=Math.abs(stuck.x())>=1e-7 || Math.abs(stuck.y())>=1e-7 || Math.abs(stuck.z())>=1e-7;
                stuck=any?new Vector(Math.min(stuck.x(),multiplier.x()),Math.min(stuck.y(),multiplier.y()),Math.min(stuck.z(),multiplier.z())):multiplier;
            }
        }
        for(int i=0;i<cells.length;i+=4) if(cells[i+3]>=6 && cells[i+3]<=9 && inside(b,cells[i],cells[i+1],cells[i+2],0)) {
            boolean down=cells[i+3]>=8,above=(cells[i+3]&1)!=0;
            float y=down?Math.max(above?-.9F:-.3F,v.y()-.03F):Math.min(above?1.8F:.7F,v.y()+(above?.1F:.06F));
            if(p instanceof net.minecraft.world.entity.vehicle.boat.AbstractBoat) y=VehicleMotion.bubbleColumnY(v.y(),down);
            v=new Vector(v.x(),y,v.z());
        }
        for(int i=0;i<cells.length;i+=4) if(cells[i+3]==5 && inside(b,cells[i],cells[i+1],cells[i+2],0)) {
            v=SpecialMotion.honey(v);
            if(SpecialMotion.honeySliding(v,(float)p.getX(),(float)p.getY(),(float)p.getZ(),p.getBbWidth(),cells[i],cells[i+1],cells[i+2])) p.resetFallDistance();
        }
        p.setDeltaMovement(v.x(),v.y(),v.z());
    }
    private static boolean inside(AABB b,int x,int y,int z,double inset) {
        return x>=Math.floor(b.minX+inset) && x<=Math.floor(Math.nextDown(b.maxX-inset))
                && y>=Math.floor(b.minY+inset) && y<=Math.floor(Math.nextDown(b.maxY-inset))
                && z>=Math.floor(b.minZ+inset) && z<=Math.floor(Math.nextDown(b.maxZ-inset));
    }
}
