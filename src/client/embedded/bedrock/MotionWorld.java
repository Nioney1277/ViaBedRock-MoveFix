package embedded.bedrock;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;

/** Selects the world data belonging to the active connection, independently of the menu selection. */
public final class MotionWorld {
    public record Sample(float[] boxes, int[] fallback, int[] contacts) {}
    private MotionWorld() {}
    public static Sample sample(Entity player, AABB bounds) {
        return MoveFixSettings.bedrockSession() ? NativeWorld.sample(player, bounds) : JavaWorld.sample(player, bounds);
    }
}
