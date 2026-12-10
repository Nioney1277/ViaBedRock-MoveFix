package embedded.bedrock;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;

/** Filters only the velocity impulse produced by Java's entity crowding calculation. */
public final class EntityPushHooks {
    private EntityPushHooks() {}

    public static void push(Entity target, double x, double y, double z) {
        if (target instanceof LocalPlayer player && MoveFixHooks.active(player)) return;
        target.push(x, y, z);
    }
}
