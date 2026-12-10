package embedded.bedrock;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import embedded.bedrock.collision.Box;
import embedded.bedrock.collision.CollisionResolver;
import embedded.bedrock.collision.CollisionQuery;
import embedded.bedrock.collision.SneakEdgePhysics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.CollisionContext;

public final class CollisionHooks {
    private static Entity moving;
    private static boolean solved;
    private static SpecialMotion.GravityCorrection gravity;
    private static LocalPlayer honeyPlayer;
    private static int honeyTick;
    private static final Set<Long> honeyBlocks=new HashSet<>();
    private CollisionHooks() {}
    public static void begin(Entity p) {moving=p;gravity=null;solved=false;}
    public static void end() {moving=null;solved=false;}
    public static void clear() {moving=null;gravity=null;solved=false;honeyPlayer=null;honeyBlocks.clear();}
    public static boolean equal(double a,double b,Entity entity) {
        return entity==moving && solved ? (float)a==(float)b : net.minecraft.util.Mth.equal(a,b);
    }
    public static float gravity(float ordinary) {
        float result=SpecialMotion.gravity(gravity,ordinary);gravity=null;return result;
    }
    private static Box box(AABB b) {return Box.fromNativeBounds(b.minX,b.minY,b.minZ,b.maxX,b.maxY,b.maxZ);}
    private static AABB bounds(Box b) {return new AABB(b.minX,b.minY,b.minZ,b.maxX,b.maxY,b.maxZ);}
    private static boolean finite(Box b) {return Float.isFinite(b.minX+b.minY+b.minZ+b.maxX+b.maxY+b.maxZ);}
    public static Boolean isFree(Entity entity,Vec3 delta) {
        Box target=box(entity.getBoundingBox()).offset(delta.x,delta.y,delta.z);
        if(!target.isValid() || !finite(target)) return null;
        var shapes=collect(entity,bounds(target));
        if(shapes==null) return null;
        for(Box shape:shapes) if(shape.intersects(target)) return false;
        return !entity.level().containsAnyLiquid(bounds(target));
    }
    public static Vec3 backOffFromEdge(Player player,Vec3 delta,MoverType type) {
        if(player!=moving || !(player instanceof LocalPlayer p) || !MoveFixHooks.supported(p)) return null;
        if(type!=MoverType.SELF && type!=MoverType.PLAYER) return null;
        if(!Double.isFinite(delta.x+delta.y+delta.z) || delta.lengthSqr()>64*64) return null;
        var submitted=CollisionQuery.clamp(new embedded.bedrock.collision.Vec3(delta.x,delta.y,delta.z));
        if(!p.onGround() || !p.input.keyPresses.shift())
            return new Vec3(submitted.x,submitted.y,submitted.z);
        Box actor=box(p.getBoundingBox());
        if(!actor.isValid()) return null;
        float step=StepHeight.resolve(MoveFixSettings.bedrockSession(),p.maxUpStep());
        var shapes=collect(p,bounds(CollisionQuery.buildCollisionQuery(actor,submitted,step)));
        if(shapes==null) return null;
        var result=SneakEdgePhysics.resolve(actor,shapes,submitted,step);
        Vec3 velocity=p.getDeltaMovement();
        p.setDeltaMovement(result.clearX()?0:velocity.x,velocity.y,result.clearZ()?0:velocity.z);
        return new Vec3(result.movement().x,result.movement().y,result.movement().z);
    }
    public static Vec3 collide(Entity entity,Vec3 delta) {
        if(entity!=moving || moving==null || !MoveFixHooks.motionEntity(moving)) return null;
        Entity p=moving;
        Box actor=box(p.getBoundingBox());
        if(!actor.isValid() || !Double.isFinite(delta.x+delta.y+delta.z) || delta.lengthSqr()>64*64) return null;
        float step=VehicleHooks.active(p) ? VehicleHooks.stepHeight(p) : StepHeight.resolve(MoveFixSettings.bedrockSession(),p.maxUpStep());
        var submitted=CollisionQuery.clamp(new embedded.bedrock.collision.Vec3(delta.x,delta.y,delta.z));
        AABB query=bounds(CollisionQuery.buildCollisionQuery(actor,submitted,step));
        var shapes=collect(p,query);
        if(shapes==null) return null;
        var result=CollisionResolver.resolve(submitted,actor,shapes,step,p.onGround(),VehicleHooks.active(p)?new embedded.bedrock.collision.Vec3(.1F,.1F,.1F):embedded.bedrock.collision.Vec3.ZERO);
        solved=true;
        return new Vec3(result.movement.x,result.movement.y,result.movement.z);
    }
    private static ArrayList<Box> collect(Entity p,AABB query) {
        ArrayList<Box> shapes=new ArrayList<>();
        MotionWorld.Sample sample=MotionWorld.sample(p,query);
        if(sample==null) return null;
        float[] nativeBoxes=sample.boxes();
        for(int i=0;i<nativeBoxes.length;i+=6) {
            Box converted=new Box(nativeBoxes[i],nativeBoxes[i+1],nativeBoxes[i+2],nativeBoxes[i+3],nativeBoxes[i+4],nativeBoxes[i+5]);
            if(!finite(converted)) return null;if(converted.isValid()) shapes.add(converted);
        }
        int[] fallback=sample.fallback();
        for(int i=0;i<fallback.length;i+=3) {
            BlockPos pos=new BlockPos(fallback[i],fallback[i+1],fallback[i+2]);
            for(AABB b:p.level().getBlockState(pos).getCollisionShape(p.level(),pos,CollisionContext.of(p)).toAabbs()) {
                AABB world=b.move(pos);if(!world.intersects(query)) continue;
                Box converted=box(world);if(!finite(converted)) return null;if(converted.isValid()) shapes.add(converted);
                if(shapes.size()>4096) return null;
            }
        }
        for(VoxelShape shape:p.level().getEntityCollisions(p,query)) for(AABB b:shape.toAabbs()) {
            Box converted=box(b);if(!finite(converted)) return null;if(converted.isValid()) shapes.add(converted);
        }
        var border=p.level().getWorldBorder();
        if(border!=null && border.isInsideCloseToBorder(p,query)) for(AABB b:border.getCollisionShape().toAabbs()) {
            Box converted=box(b);if(!finite(converted)) return null;if(converted.isValid()) shapes.add(converted);
        }
        if(shapes.size()>4096) return null;
        return shapes;
    }
    public static boolean restitute(Entity entity,BlockState state,boolean x,boolean z,Vec3 resolved) {
        if(entity!=moving || moving==null || !solved || !MoveFixHooks.motionEntity(moving)) return false;
        Vec3 v=entity.getDeltaMovement();
        float bounce=entity instanceof net.minecraft.world.entity.vehicle.boat.AbstractBoat?0:state.is(Blocks.SLIME_BLOCK)?1:state.getBlock() instanceof BedBlock?0.75F:0;
        var result=SpecialMotion.restitute(new BedrockMotion.Vector((float)v.x,(float)v.y,(float)v.z),(float)v.y,(float)resolved.y,
                x,entity.verticalCollision,z,entity.isShiftKeyDown(),bounce);
        var out=result.velocity(); entity.setDeltaMovement(out.x(),out.y(),out.z());gravity=result.correction();
        return true;
    }
    public static boolean slimeStep(Entity entity) {
        if(BlockMotion.motionFrame(entity)) return true;
        if(!(entity instanceof LocalPlayer p) || !MoveFixHooks.supported(p)) return false;
        Vec3 v=p.getDeltaMovement();
        var out=SpecialMotion.standOnSlime(new BedrockMotion.Vector((float)v.x,(float)v.y,(float)v.z),p.isShiftKeyDown());
        p.setDeltaMovement(out.x(),out.y(),out.z()); return true;
    }
    public static boolean honeyInside(Entity entity,BlockPos pos) {
        if(BlockMotion.motionFrame(entity)) return true;
        if(!(entity instanceof LocalPlayer p) || !MoveFixHooks.supported(p)) return false;
        if(honeyPlayer!=p || honeyTick!=p.tickCount) {honeyPlayer=p;honeyTick=p.tickCount;honeyBlocks.clear();}
        if(!honeyBlocks.add(pos.asLong())) return true;
        Vec3 v=p.getDeltaMovement();
        var out=SpecialMotion.honey(new BedrockMotion.Vector((float)v.x,(float)v.y,(float)v.z));
        if(SpecialMotion.honeySliding(out,(float)p.getX(),(float)p.getY(),(float)p.getZ(),p.getBbWidth(),pos.getX(),pos.getY(),pos.getZ())) p.resetFallDistance();
        p.setDeltaMovement(out.x(),out.y(),out.z()); return true;
    }
}
