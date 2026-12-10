package embedded.bedrock;

/** Modern Bedrock arithmetic adapted from Navro's MIT-licensed prediction physics.
 * Copyright (c) 2026 Nioney1277; see licenses/Navro-MIT.txt.
 * World sampling, collision resolution and native input transport are separate adapters.
 */
public final class BedrockMotion {
    private BedrockMotion() {}
    public record Vector(float x, float y, float z) {
        public Vector add(Vector v) { return new Vector(x + v.x, y + v.y, z + v.z); }
        public Vector multiply(float a, float b, float c) { return new Vector(x * a, y * b, z * c); }
    }
    public record Water(float speed, float drag) {}
    private static final float[] SIN = new float[65536];
    private static final float RAD_TO_INDEX = 10430.3779296875F;
    static { for (int i = 0; i < SIN.length; i++) SIN[i] = ClientFloatMath.sinf((float) i / RAD_TO_INDEX); }

    public static float sin(float radians) { return SIN[(int)(radians * RAD_TO_INDEX) & 65535]; }
    public static float cos(float radians) { return SIN[(int)(radians * RAD_TO_INDEX + 16384F) & 65535]; }

    public static Vector snap(Vector v) {
        return new Vector(snap(v.x), snap(v.y), snap(v.z));
    }
    private static float snap(float v) { return Math.abs(v) < 1.0E-8 ? 0 : v; }

    public static float groundSpeed(float baseSpeed, float slipperiness, boolean soulSand, boolean soulSpeed) {
        float friction = slipperiness;
        if (soulSand && !soulSpeed) friction *= 1.225F;
        float damping = friction * 0.91F;
        if (damping == 0.0F) damping = 0.54600006F;
        float ratio = 0.54600006F / damping;
        float squared = ratio * ratio;
        float cubed = squared * ratio;
        return baseSpeed * cubed;
    }
    public static float airSpeed(boolean sprinting) { return sprinting ? 0.02F * (1.0F + 0.3F) : 0.02F; }

    public static Vector inputVector(Vector input, float speed, float yaw) {
        float squared = input.x * input.x + input.y * input.y + input.z * input.z;
        if (squared < 0.01F * 0.01F) return new Vector(0, 0, 0);
        float length = (float) Math.sqrt(squared);
        float scale = speed / Math.max(length, 1.0F);
        float x = input.x * scale, y = input.y * scale, z = input.z * scale;
        float radians = yaw * 0.017453292F;
        float sin = ClientFloatMath.sinf(radians), cos = ClientFloatMath.cosf(radians);
        return new Vector(x * cos - z * sin, y, z * cos + x * sin);
    }
    public static Vector accelerate(Vector velocity, Vector input, float speed, float yaw) {
        return velocity.add(inputVector(input, speed, yaw));
    }
    public static Vector jump(Vector velocity, float jumpPower, boolean sprinting, float yaw) {
        if (jumpPower <= 1.0E-5F) return velocity;
        Vector result = new Vector(velocity.x, Math.max(jumpPower, velocity.y), velocity.z);
        if (!sprinting) return result;
        float radians = yaw * 0.017453292F;
        float sin = SIN[((int) (radians * RAD_TO_INDEX)) & 65535];
        float cos = SIN[((int) (radians * RAD_TO_INDEX + 16384)) & 65535];
        return result.add(new Vector(-sin * 0.2F, 0, cos * 0.2F));
    }
    public static Vector finishAir(Vector v, Integer levitation, float gravityDelta, float slipperiness) {
        float y = v.y;
        if (levitation != null) {
            float target = 0.05F * (levitation + 1);
            y = y + (target - y) * 0.2F;
        } else { y = y + gravityDelta; }
        y = y * 0.98F;
        float horizontal = slipperiness * 0.91F;
        return new Vector(v.x * horizontal, y, v.z * horizontal);
    }
    public static Vector finishAir(Vector v,Integer levitation,float gravity,float friction,boolean hasGravity,boolean fallThrough,float modifier) {
        return finishAir(v,levitation,gravity,friction,hasGravity,fallThrough,modifier,1F,false);
    }
    /** Java 26.3 custom attributes retain their resistance semantics around Navro's float arithmetic. */
    public static float modifiedFriction(float base,float modifier) {
        return Math.clamp(1F-(1F-base)*modifier,0F,1F);
    }
    public static Vector finishAir(Vector v,Integer levitation,float gravity,float friction,boolean hasGravity,boolean fallThrough,float modifier,float airModifier,boolean discard) {
        float y=v.y();
        if(levitation!=null) {float target=(levitation+1)*.05F;y=(target-y)*.2F+y;}
        else if(hasGravity&&!fallThrough) y+=gravity;
        if(hasGravity&&!discard) y*=airModifier==1F?.98F:modifiedFriction(.98F,airModifier);
        float damping=airModifier==1F?.91F:modifiedFriction(.91F,airModifier);
        float horizontal=discard?1F:modifier*(friction*damping);
        return new Vector(v.x()*horizontal,y,v.z()*horizontal);
    }
    public static Water water(float depthLevel, boolean onGround, float movementSpeed, boolean sprinting) {
        float ratio = Math.min(Math.max(0, depthLevel), 3) / 3.0F;
        if (!onGround) ratio *= 0.5F;
        float strength = 0.02F + (movementSpeed - 0.02F) * ratio;
        float baseDrag = sprinting ? 0.9F : 0.8F;
        float drag = baseDrag + (0.54600006F - baseDrag) * ratio;
        return new Water(strength, drag);
    }
    public static Vector finishWater(Vector v, float drag, boolean swimming, Integer levitation, float gravityDelta) {
        Vector next = v.multiply(drag, 0.8F, drag);
        float y = next.y;
        if (levitation != null) {
            float target = (levitation + 1) * 0.05F;
            y += (target - y) * 0.2F;
        } else if (!swimming && gravityDelta != 0) y += gravityDelta;
        return new Vector(next.x, y, next.z);
    }
    public static Vector finishLava(Vector v, float gravityDelta) {
        Vector next = v.multiply(0.5F, 0.5F, 0.5F);
        return new Vector(next.x, next.y + gravityDelta, next.z);
    }
}
