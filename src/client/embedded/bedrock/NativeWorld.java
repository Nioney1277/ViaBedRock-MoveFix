package embedded.bedrock;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;

/** Typed client view of the isolated translator's immutable native world snapshots. */
public final class NativeWorld {
    private NativeWorld() {}
    public static boolean boots(Entity p) {return p instanceof LivingEntity living && living.getItemBySlot(EquipmentSlot.FEET).is(Items.LEATHER_BOOTS);}
    public static MotionWorld.Sample sample(Entity p,AABB query) {
        try {
            Object[] data=RuntimeBridge.collisionQuery(MoveFixSettings.activePort(),p.level().dimension().identifier().toString(),
                    new double[]{query.minX,query.minY,query.minZ,query.maxX,query.maxY,query.maxZ},
                    new float[]{(float)p.getBoundingBox().minY,(float)p.fallDistance,p.isDescending()?1:0,p.isShiftKeyDown()?1:0,boots(p)?1:0});
            return data==null?null:new MotionWorld.Sample((float[])data[0],(int[])data[1],(int[])data[2]);
        } catch(Exception | LinkageError e) {return null;}
    }
}
