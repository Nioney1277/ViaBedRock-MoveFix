/* Adapted from Navro, Copyright (c) 2026 Nioney1277. MIT: licenses/Navro-MIT.txt. */
package embedded.bedrock.collision;

import embedded.bedrock.collision.Direction;
import embedded.bedrock.collision.Vec3;

final class ClipCollideResult {
    final float overlapDepth;
    final Vec3 movement;
    final Vec3 depenetratedMovement;
    final Direction.Axis axis;

    ClipCollideResult(float overlapDepth, Vec3 movement, Vec3 depenetratedMovement,
                      Direction.Axis axis) {
        this.overlapDepth = overlapDepth;
        this.movement = movement;
        this.depenetratedMovement = depenetratedMovement;
        this.axis = axis;
    }
}
