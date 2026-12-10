package embedded.bedrock;

import embedded.bedrock.BedrockMotion.Vector;

/** Modern riptide primitive from local Navro 88715c7 (MIT). */
public final class RiptideMotion {
    private RiptideMotion() {}
    private static float sqrt(float value) {
        if (Float.isNaN(value) || value < 0) return Float.NaN;
        if (value == 0 || value == Float.POSITIVE_INFINITY) return value;
        float candidate = (float) StrictMath.sqrt((double) value);
        final double exactInput = value;
        while (true) {
            final float lower = Math.nextDown(candidate);
            final double lowerMidpoint = ((double) lower + candidate) * 0.5D;
            final boolean odd = (Float.floatToRawIntBits(candidate) & 1) != 0;
            final double lowerBoundary = lowerMidpoint * lowerMidpoint;
            if (exactInput < lowerBoundary || exactInput == lowerBoundary && odd) {
                candidate = lower;
                continue;
            }
            final float upper = Math.nextUp(candidate);
            final double upperMidpoint = ((double) candidate + upper) * 0.5D;
            final double upperBoundary = upperMidpoint * upperMidpoint;
            if (exactInput > upperBoundary || exactInput == upperBoundary && odd) {
                candidate = upper;
                continue;
            }
            return candidate;
        }
    }
    public static Vector impulse(Vector velocity, float pitch, float yaw, int level,
                               boolean onGround, boolean wasInWater, boolean headInWater) {
        final float pitchRadians = pitch * 0.017453292F;
        final float yawRadians = yaw * 0.017453292F;
        final float negativeSinYaw = -BedrockMotion.sin(yawRadians);
        final float cosPitch = BedrockMotion.cos(pitchRadians);
        float x = negativeSinYaw * cosPitch;
        final float sinPitch = BedrockMotion.sin(pitchRadians);
        float z = cosPitch * BedrockMotion.cos(yawRadians);
        final float xSquared = x * x;
        final float ySquared = sinPitch * sinPitch;
        final float xySquared = ySquared + xSquared;
        final float zSquared = z * z;
        final float length = sqrt(zSquared + xySquared);
        float y;
        if (length < 0.0001F) {
            x = y = z = 0.0F;
        } else {
            x = x / length;
            y = -sinPitch;
            y = y / length;
            z = z / length;
        }
        float magnitude = (float) level;
        magnitude = magnitude + 1.0F;
        magnitude = magnitude * 0.25F;
        magnitude = magnitude * 3.0F;
        x = x * magnitude;
        y = y * magnitude;
        z = z * magnitude;
        if (onGround) {
            if (!(wasInWater && !headInWater)) {
                y = y + 0.08F;
            } else {
                y = y / 0.8F;
                y = y * 0.98F;
            }
        }
        return new Vector(x + velocity.x(), y + velocity.y(), z + velocity.z());
    }

}
