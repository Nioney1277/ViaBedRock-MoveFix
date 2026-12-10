package embedded.bedrock;

import java.lang.reflect.Field;
import java.util.OptionalInt;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;

/** Applies an attached rocket within the glide step, before drag, once per player tick. */
public final class GlidingBoost {
    private static final class Target {static final EntityDataAccessor<OptionalInt> ACCESSOR=targetAccessor();}
    private static LocalPlayer owner;
    private static int appliedTick=-1;
    private GlidingBoost() {}
    @SuppressWarnings("unchecked")
    private static EntityDataAccessor<OptionalInt> targetAccessor() {
        try {
            Field field=FireworkRocketEntity.class.getDeclaredField("DATA_ATTACHED_TO_TARGET");
            field.setAccessible(true);
            return (EntityDataAccessor<OptionalInt>)field.get(null);
        } catch(ReflectiveOperationException | RuntimeException e) {return null;}
    }
    public static void clear() {owner=null;appliedTick=-1;}
    public static int prepare(LocalPlayer p) {
        EntityDataAccessor<OptionalInt> targetAccessor=Target.ACCESSOR;
        if(targetAccessor==null) return 0;
        for(FireworkRocketEntity rocket:p.level().getEntitiesOfClass(FireworkRocketEntity.class,p.getBoundingBox().inflate(4))) {
            OptionalInt target=rocket.getEntityData().get(targetAccessor);
            if(rocket.isAlive() && target.isPresent() && target.getAsInt()==p.getId()) {
                owner=p;appliedTick=p.tickCount;return 1;
            }
        }
        return 0;
    }
    public static boolean alreadyApplied(LivingEntity p) {return owner==p&&appliedTick==p.tickCount;}
}
