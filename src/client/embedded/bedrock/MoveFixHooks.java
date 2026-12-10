package embedded.bedrock;

import java.net.InetSocketAddress;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.component.UseEffects;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

/** Adapts Navro-style motion arithmetic to Minecraft's local player and world collision API. */
public final class MoveFixHooks {
    private static LocalPlayer inputPlayer;
    private static int slowTicks;
    private MoveFixHooks() {}

    public static void connecting(ServerAddress target) { MoveFixSettings.connecting(target.getHost(), target.getPort()); }
    public static void resetMotion() { inputPlayer = null; slowTicks = 0; CollisionHooks.clear(); BlockMotion.clear(); VehicleHooks.clear(); GlidingBoost.clear(); }
    public static void disconnected() {
        int port = MoveFixSettings.activePort();
        embedded.bedrock.skin.BedrockSkins.clear();
        MoveFixSettings.disconnected(); resetMotion(); ClientConnections.stopBridge(port);
    }
    public static void corrected() {
        if(!MoveFixSettings.active()) return;
        LocalPlayer p=Minecraft.getInstance().player;
        if(p==null || !active(p)) return;
        resetMotion();
        if (!MoveFixSettings.bedrockSession()) return;
        try {
            float[] velocity=RuntimeBridge.takeCorrection((float)p.getX(),(float)p.getY()+1.62F,(float)p.getZ());
            if(velocity!=null && !p.isPassenger()) p.setDeltaMovement(velocity[0],velocity[1],velocity[2]);
        } catch(Exception ignored) { /* Vanilla still applies the authoritative position packet. */ }
    }

    public static boolean active(LivingEntity entity) {
        if (!(entity instanceof LocalPlayer player) || Minecraft.getInstance().player != player) return false;
        try { ClientHooks.loadSettings(); } catch (java.io.IOException e) { return false; }
        if (!MoveFixSettings.active()) return false;
        if (player.connection == null || !player.connection.getConnection().isConnected()) return false;
        if (!MoveFixSettings.bedrockSession()) return true;
        return player.connection.getConnection().getRemoteAddress() instanceof InetSocketAddress remote
                && remote.getAddress() != null && remote.getAddress().isLoopbackAddress() && remote.getPort() == MoveFixSettings.activePort();
    }
    public static boolean supported(LivingEntity entity) {
        if (!active(entity)) return false;
        LocalPlayer p = (LocalPlayer) entity;
        if (p.isSpectator() || p.isPassenger() || p.isDeadOrDying() || p.noPhysics
                || !p.level().hasChunkAt(p.blockPosition())) return false;
        return true;
    }
    public static boolean motionEntity(Entity entity) {
        return entity instanceof LivingEntity living && supported(living) || VehicleHooks.active(entity);
    }
    /** Null means retain vanilla's entire input implementation, including its square remap. */
    public static Vec2 input(LocalPlayer player, Vec2 raw) {
        if (!supported(player)) return null;
        if (inputPlayer != player) { inputPlayer = player; slowTicks = 0; }
        Vec2 input = raw.scale(0.98F);
        boolean waterTravel=player.isInWater() && player.isAffectedByFluids() && !player.getAbilities().flying;
        if ((player.input.keyPresses.shift() || player.isMovingSlowly() || player.isFallFlying()) && !waterTravel) {
            slowTicks++;
            int swiftSneak=slowTicks>2 ? EnchantmentHelper.getItemEnchantmentLevel(player.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SWIFT_SNEAK),player.getItemBySlot(EquipmentSlot.LEGS)):0;
            float sneak=0.3F;
            if(swiftSneak>0) sneak+=0.15F+0.15F*(swiftSneak-1);
            input = input.scale(Math.clamp(sneak, 0, 1));
        } else { slowTicks = 0; }
        if (player.isUsingItem() && !player.isPassenger())
            input = input.scale(player.getUseItem().getOrDefault(DataComponents.USE_EFFECTS, UseEffects.DEFAULT).speedMultiplier());
        return input;
    }

    /** Replaces only the velocity-cleanup call inside LivingEntity.aiStep. */
    public static void cleanVelocity(LivingEntity entity, double x, double y, double z) {
        if (supported(entity)) {
            BlockMotion.prepareJump((LocalPlayer)entity);
            entity.setDeltaMovement(vector(BedrockMotion.snap(vector(entity.getDeltaMovement()))));
        }
        else entity.setDeltaMovement(x, y, z);
    }
    public static int jumpDelay(int vanilla, LivingEntity entity) { return supported(entity) ? 0 : vanilla; }
    public static int positionReminder(int vanilla, LocalPlayer player) {
        if (!active(player) || !MoveFixSettings.bedrockSession()) return vanilla;
        Vec3 v = player.getDeltaMovement();
        try {
            RuntimeBridge.publishMotion(MoveFixSettings.activePort(),new float[]{
                    (float)player.getX(), (float)player.getY() + 1.62F, (float)player.getZ(),
                    (float)v.x,(float)v.y,(float)v.z,BlockMotion.motionFrame(player)?1:0});
        } catch (Exception ignored) { /* Keep upstream velocity estimation if no frame can be published. */ }
        return 20; // Ensure every simulated frame has an actual position packet before CLIENT_TICK_END.
    }

    public static boolean jump(LivingEntity entity) {
        if (!supported(entity)) return false;
        LocalPlayer p = (LocalPlayer) entity;
        if(p.getAbilities().flying) return true;
        var swim=FluidMotion.swimmingJump(vector(p.getDeltaMovement()),p.isInWater(),p.isSwimming(),p.isEyeInFluid(FluidTags.WATER),p.getSwimAmount(1F));
        if(swim!=null) {p.setDeltaMovement(vector(swim));return true;}
        var context=BlockMotion.prepareJump(p);
        if(context==null) return false;
        if(BlockMotion.ascending(p,context) || context.climb()) {
            p.setDeltaMovement(vector(BlockMotion.blockJump(p,context,vector(p.getDeltaMovement()))));p.needsSync=true;return true;
        }
        if(p.isInWater() || p.isInLava()) {
            p.setDeltaMovement(vector(vector(p.getDeltaMovement()).add(new BedrockMotion.Vector(0,.04F,0))));return true;
        }
        if(!BlockMotion.groundJumpReady(p)) return true;
        float here = p.level().getBlockState(p.blockPosition()).getBlock().getJumpFactor();
        float below = p.level().getBlockState(p.getBlockPosBelowThatAffectsMyMovement()).getBlock().getJumpFactor();
        float factor = here == 1.0F ? below : here;
        float power = (float) p.getAttributeValue(Attributes.JUMP_STRENGTH) * factor + p.getJumpBoostPower();
        p.setDeltaMovement(vector(BedrockMotion.jump(vector(p.getDeltaMovement()), power, p.isSprinting(), p.getYRot())));
        p.needsSync = true;
        return true;
    }

    public static boolean travel(LivingEntity entity, Vec3 input) {
        if(VehicleHooks.horseTravel(entity,input)) return true;
        if (!supported(entity)) return false;
        LocalPlayer p = (LocalPlayer) entity;
        BlockMotion.Context context=BlockMotion.begin(p);
        if(context==null) return false;
        BedrockMotion.Vector velocity = vector(p.getDeltaMovement()), motionInput = vector(input);
        boolean climbing=context.climb();
        boolean flying=p.getAbilities().flying;
        boolean waterTravel=p.isInWater() && p.isAffectedByFluids() && !flying;
        boolean lavaTravel=p.isInLava() && p.isAffectedByFluids() && !flying;
        if(p.isFallFlying() && !flying && !climbing && !waterTravel && !lavaTravel) {
            velocity=GlidingMotion.travel(velocity,p.xRotO,p.getXRot(),p.yRotO,p.getYRot(),
                    velocity.y()<0 && p.hasEffect(MobEffects.SLOW_FALLING)?.01F:(float)p.getGravity(),GlidingBoost.prepare(p));
            move(p,velocity); BlockMotion.finish(p); return true;
        }
        if(p.isInWater()) {
            velocity=FluidMotion.swim(velocity,GlidingMotion.look(p.getXRot(),p.getYRot()).y(),p.isSwimming(),
                    p.input.keyPresses.jump(),flying,p.isEyeInFluid(FluidTags.WATER),!p.isEyeInFluid(FluidTags.WATER),p.input.keyPresses.shift());
        }
        if(!flying && !waterTravel && !lavaTravel) velocity=BlockMotion.blockJump(p,context,velocity);
        if(climbing) {
            p.resetFallDistance();
        }
        float gravity = flying || p.isNoGravity()?0:(float) p.getGravity();
        if (velocity.y() < 0 && p.hasEffect(MobEffects.SLOW_FALLING)) gravity = Math.min(gravity, 0.01F);
        Integer levitation = p.hasEffect(MobEffects.LEVITATION) ? p.getEffect(MobEffects.LEVITATION).getAmplifier() : null;
        float oldY = (float) p.getY();
        if (waterTravel) {
            float depth = (float) p.getAttributeValue(Attributes.WATER_MOVEMENT_EFFICIENCY) * 3;
            BedrockMotion.Water parameters = FluidMotion.water(depth, p.onGround(), p.getSpeed(), .02F, p.hasEffect(MobEffects.DOLPHINS_GRACE)?2.5F:1F, p.isSprinting(), .8F);
            velocity = BedrockMotion.accelerate(velocity, motionInput, parameters.speed(), p.getYRot());
            move(p, velocity);
            velocity = BedrockMotion.finishWater(vector(p.getDeltaMovement()), parameters.drag(), p.isSwimming(), levitation, CollisionHooks.gravity(-gravity / 16.0F));
            p.setDeltaMovement(vector(velocity));
            exitFluid(p, oldY);
        } else if (lavaTravel) {
            velocity = BedrockMotion.accelerate(velocity, motionInput, 0.02F, p.getYRot());
            velocity=new BedrockMotion.Vector(velocity.x(),FluidMotion.lavaClimb(velocity.y(),climbing,p.isShiftKeyDown(),climbing),velocity.z());
            move(p, velocity);
            p.setDeltaMovement(vector(BedrockMotion.finishLava(vector(p.getDeltaMovement()), CollisionHooks.gravity(-gravity / 4.0F))));
            p.resetFallDistance();
            exitFluid(p, oldY);
        } else {
            BlockPos below = BlockPos.containing(p.getX(), p.getBoundingBox().minY - 0.1F, p.getZ());
            BlockState surface = p.level().getBlockState(below);
            float friction = p.onGround() ? (surface.is(Blocks.SLIME_BLOCK)||surface.is(Blocks.HONEY_BLOCK)?0.8F:surface.getBlock().getFriction()) : 1.0F;
            if(p.onGround() && p.getAttributeValue(Attributes.FRICTION_MODIFIER)!=1.0)
                friction=BedrockMotion.modifiedFriction(friction,(float)p.getAttributeValue(Attributes.FRICTION_MODIFIER));
            boolean soulSpeed = surface.is(Blocks.SOUL_SAND) && EnchantmentHelper.getEnchantmentLevel(
                    p.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SOUL_SPEED), p) > 0;
            float speed = p.onGround() ? BedrockMotion.groundSpeed(p.getSpeed(), friction, surface.is(Blocks.SOUL_SAND), soulSpeed)
                    : flying ? p.getAbilities().getFlyingSpeed()*(p.isSprinting()?2F:1F) : BedrockMotion.airSpeed(p.isSprinting());
            velocity = BedrockMotion.accelerate(velocity, motionInput, speed, p.getYRot());
            if(!flying) velocity = SpecialMotion.climb(velocity,climbing||context.powder(),p.isShiftKeyDown(),climbing);
            float flyingY=velocity.y();
            move(p, velocity);
            velocity=BedrockMotion.finishAir(vector(p.getDeltaMovement()),levitation,CollisionHooks.gravity(-gravity),friction,!p.isNoGravity()&&!flying,context.overDescendable()&&p.isShiftKeyDown(),1F,(float)p.getAttributeValue(Attributes.AIR_DRAG_MODIFIER),p.shouldDiscardFriction());
            if(flying) {velocity=new BedrockMotion.Vector(velocity.x(),flyingY*.6F,velocity.z());p.resetFallDistance();}
            p.setDeltaMovement(vector(SpecialMotion.autoClimb(velocity,climbing&&!flying,p.horizontalCollision)));
        }
        BlockMotion.finish(p);
        return true;
    }
    /** Called instead of vanilla's liquid impulse, once per jump attempt. */
    public static boolean liquidJump(LivingEntity entity) {
        return jump(entity);
    }
    public static void firework(LivingEntity entity,Vec3 vanilla) {
        if(supported(entity) && GlidingBoost.alreadyApplied(entity)) return;
        entity.setDeltaMovement(supported(entity)?vector(GlidingMotion.firework(vector(entity.getDeltaMovement()),
                entity.xRotO,entity.getXRot(),entity.yRotO,entity.getYRot())):vanilla);
    }
    public static void riptide(Player p,double x,double y,double z,ItemStack item) {
        if(!supported(p)) {p.push(x,y,z);return;}
        int level=EnchantmentHelper.getItemEnchantmentLevel(p.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.RIPTIDE),item);
        if(level<=0) {p.push(x,y,z);return;}
        p.setDeltaMovement(vector(RiptideMotion.impulse(vector(p.getDeltaMovement()),p.getXRot(),p.getYRot(),level,p.onGround(),p.isInWater(),p.isEyeInFluid(FluidTags.WATER))));
    }
    public static void riptideLift(Player p,MoverType type,Vec3 lift) {
        // Navro's modern impulse already applies the grounded adjustment; no Java position lift.
        if(!supported(p)) p.move(type,lift);
    }
    private static void exitFluid(LocalPlayer player, float oldY) {
        Vec3 v = player.getDeltaMovement();
        if (!player.horizontalCollision) return;
        double y=v.y + 0.6F - player.getY() + oldY;
        Boolean free=CollisionHooks.isFree(player,new Vec3(v.x,y,v.z));
        if (free!=null?free:player.isFree(v.x,y,v.z)) player.setDeltaMovement(v.x, 0.3F, v.z);
    }
    private static void move(LocalPlayer p, BedrockMotion.Vector v) {
        p.setDeltaMovement(vector(v));
        BedrockMotion.Vector requested=BlockMotion.slowed(p,v);
        CollisionHooks.begin(p);
        try { p.move(MoverType.SELF, vector(requested)); }
        finally { CollisionHooks.end(); }
    }
    private static BedrockMotion.Vector vector(Vec3 v) { return new BedrockMotion.Vector((float)v.x, (float)v.y, (float)v.z); }
    private static Vec3 vector(BedrockMotion.Vector v) { return new Vec3(v.x(), v.y(), v.z()); }
}
