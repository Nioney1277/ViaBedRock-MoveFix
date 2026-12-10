package embedded.bedrock;

import embedded.bedrock.BedrockMotion.Vector;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

/** Local rider adapters for Navro's modern boat and horse simulation. */
public final class VehicleHooks {
    private static AbstractBoat boat;
    private static VehicleMotion.Boat boatMotion=new VehicleMotion.Boat();
    private static int boatFrame=-1;
    private VehicleHooks() {}
    public static void clear() {boat=null;boatMotion=new VehicleMotion.Boat();boatFrame=-1;}
    public static boolean active(Entity e) {
        if(!(e instanceof AbstractBoat || e instanceof AbstractHorse) || e.noPhysics || e.isRemoved()) return false;
        LocalPlayer p=Minecraft.getInstance().player;
        return p!=null && MoveFixHooks.active(p) && e.getControllingPassenger()==p
                && e.isLocalInstanceAuthoritative() && e.level().hasChunkAt(e.blockPosition());
    }
    public static float stepHeight(Entity e) {
        if(e instanceof AbstractBoat) return MoveFixSettings.bedrockSession()?0:e.maxUpStep();
        return MoveFixSettings.bedrockSession()?(surface(e).is(Blocks.HONEY_BLOCK)?.5625F:1.0625F):e.maxUpStep();
    }
    private static net.minecraft.world.level.block.state.BlockState surface(Entity e) {
        return e.level().getBlockState(BlockPos.containing(e.getX(),e.getBoundingBox().minY-.1F,e.getZ()));
    }
    private static Vector vector(Vec3 v) {return new Vector((float)v.x,(float)v.y,(float)v.z);}
    private static Vec3 vector(Vector v) {return new Vec3(v.x(),v.y(),v.z());}
    private record WaterSurface(float friction,boolean airborne,boolean floating,boolean submerged,float originY) {}
    private static WaterSurface waterSurface(AbstractBoat b) {
        float origin=(float)b.getBoundingBox().minY+.375F;
        BlockPos pos=BlockPos.containing(b.getX(),origin,b.getZ());
        var fluid=b.level().getFluidState(pos);
        boolean water=fluid.is(FluidTags.WATER), submerged=water&&b.level().getFluidState(pos.above()).is(FluidTags.WATER);
        boolean floating=water&&!submerged&&origin<pos.getY()+fluid.getHeight(b.level(),pos);
        if(water) return new WaterSurface(.9F,false,floating,submerged,origin);
        if(b.onGround()) return new WaterSurface(surface(b).getBlock().getFriction(),false,false,false,origin);
        if(b.level().getFluidState(pos.below()).is(FluidTags.WATER)) return new WaterSurface(.9F,false,false,false,origin);
        return new WaterSurface(b.isLeashed()?.91F:1F,true,false,false,origin);
    }
    public static boolean boatFloat(AbstractBoat b,boolean left,boolean right,boolean forward,boolean backward) {
        if(!active(b) || BlockMotion.begin(b)==null) return false;
        if(boat!=b || b.tickCount>boatFrame+1) {boat=b;boatMotion=new VehicleMotion.Boat();}
        boatFrame=b.tickCount;
        var s=waterSurface(b);
        if(s.submerged()) boatMotion.submergedSteps++;
        else if(s.floating()) boatMotion.submergedSteps=0;
        LocalPlayer p=Minecraft.getInstance().player;
        Vec2 input=p.input.getMoveVector();
        float side=input.x, ahead=forward?1:input.y;
        float length=Math.max(1,(float)Math.sqrt(side*side+ahead*ahead));
        side/=length; ahead/=length;
        Vector v=boatMotion.accelerate(vector(b.getDeltaMovement()),b.getYRot(),side,ahead,true,
                right||forward,left||forward,s.friction(),s.airborne());
        b.setDeltaMovement(vector(v));
        if(boatMotion.submergedSteps<=24) b.setYRot(b.getYRot()+boatMotion.angularVelocity);
        b.setPaddleState(right||forward,left||forward);
        return true;
    }
    public static float boatAngular(AbstractBoat b) {return b==boat?boatMotion.angularVelocity:0;}
    public static boolean boatControlled(AbstractBoat b) {return active(b)&&boat==b&&boatFrame==b.tickCount&&BlockMotion.motionFrame(b);}
    public static void boatMove(AbstractBoat b,MoverType type,Vec3 movement) {
        if(!boatControlled(b)) {b.move(type,movement);return;}
        CollisionHooks.begin(b);
        try {b.move(type,vector(BlockMotion.slowed(b,vector(movement))));}
        finally {CollisionHooks.end();}
        var s=waterSurface(b);
        var v=vector(b.getDeltaMovement());
        float y=VehicleMotion.boatVertical(v.y(),true,!b.isNoGravity(),s.floating(),s.submerged(),s.originY(),1);
        b.setDeltaMovement(v.x(),y,v.z());
        BlockMotion.finish(b);
    }
    public static Vec2 horseRotation(Vec2 vanilla,AbstractHorse horse,LivingEntity rider) {
        return active(horse)?new Vec2(rider.getXRot()*.5F,VehicleMotion.horseYaw(horse.getYRot(),rider.getYRot())):vanilla;
    }
    public static float horseJumpScale(float vanilla,AbstractHorse horse,int charge) {
        return active(horse)?VehicleMotion.jumpScale(charge):vanilla;
    }
    public static boolean horseJump(AbstractHorse horse,float scale,Vec3 input) {
        if(!active(horse)) return false;
        float factor=surface(horse).getBlock().getJumpFactor();
        int boost=horse.hasEffect(MobEffects.JUMP_BOOST)?horse.getEffect(MobEffects.JUMP_BOOST).getAmplifier()+1:0;
        Vector v=VehicleMotion.horseJumpWithScale(vector(horse.getDeltaMovement()),horse.getYRot(),
                (float)horse.getAttributeValue(Attributes.JUMP_STRENGTH),scale,input.z>0,factor,boost);
        horse.setDeltaMovement(vector(v));horse.needsSync=true;
        return true;
    }
    public static boolean horseTravel(LivingEntity entity,Vec3 input) {
        if(!(entity instanceof AbstractHorse horse) || !active(horse)) return false;
        var context=BlockMotion.begin(horse);
        if(context==null) return false;
        LocalPlayer p=Minecraft.getInstance().player;
        Vec2 controls=p.input.getMoveVector();
        Vector raw=input.lengthSqr()==0?new Vector(0,0,0):new Vector(controls.x,0,controls.y);
        Vector v=vector(horse.getDeltaMovement());
        boolean water=horse.isInWater(),lava=horse.isInLava(),ground=horse.onGround();
        boolean climbing=context.climb();
        float friction=surface(horse).getBlock().getFriction();
        float speed=(float)horse.getAttributeValue(Attributes.MOVEMENT_SPEED);
        float acceleration;
        if(water||lava) acceleration=.02F;
        else if(!ground) acceleration=speed*.1F;
        else {
            float control=(float)(.21600002D/(friction*(double)friction*friction));
            if(context.powder()||climbing) control=(float)(.21600002D/(.6D*.6D*.6D));
            if(surface(horse).is(Blocks.SOUL_SAND)) {float normal=friction*.91F;control*= (float)Math.pow(normal/(normal*1.225F),3);}
            acceleration=speed*control;
        }
        if(p.input.keyPresses.jump()) {
            if(context.scaffold()) v=new Vector(v.x(),.15F,v.z());
            else if(climbing) v=new Vector(v.x(),.2F,v.z());
            else if(water||lava) v=v.add(new Vector(0,.04F,0));
        }
        v=v.add(VehicleMotion.horseInput(raw,acceleration,horse.getYRot()));
        float startY=(float)horse.getY(),startVelocityY=v.y();
        horse.setDeltaMovement(vector(v));
        CollisionHooks.begin(horse);
        try {horse.move(MoverType.SELF,vector(BlockMotion.slowed(horse,v)));}
        finally {CollisionHooks.end();}
        v=vector(horse.getDeltaMovement());
        float y=v.y();
        if(!water&&!lava&&climbing&&horse.horizontalCollision) y=.2F;
        else if(water) y=y*.8F-.02F;
        else if(lava) y=y*.5F-.02F;
        else {
            float gravity=horse.isNoGravity()?0:startVelocityY<0&&horse.hasEffect(MobEffects.SLOW_FALLING)?.01F:.08F;
            if(horse.hasEffect(MobEffects.LEVITATION)) y=startVelocityY+(.05F*(horse.getEffect(MobEffects.LEVITATION).getAmplifier()+1)-startVelocityY)*.2F;
            else y+=CollisionHooks.gravity(-gravity);
            y*=.98F;
        }
        float drag=water?.8F:lava?.5F:(float)((ground?friction:1)*.91D)*(float)horse.getAttributeValue(Attributes.FRICTION_MODIFIER);
        v=new Vector(v.x()*drag,y,v.z()*drag);
        horse.setDeltaMovement(vector(v));
        if((water||lava)&&horse.horizontalCollision&&horse.isFree(v.x(),v.y()+.6F-horse.getY()+startY,v.z())) horse.setDeltaMovement(v.x(),.3F,v.z());
        BlockMotion.finish(horse);
        return true;
    }
}
