package embedded.bedrock;

import embedded.bedrock.BedrockMotion.Vector;

/** Modern gliding primitives from local Navro 88715c7 (MIT). */
public final class GlidingMotion {
    private static final float PI = (float) Math.PI, LOOK_LENGTH_SCALE = 0.4F, LIFT_FACTOR = 0.75F;
    private static final float FALL_CONVERSION = -0.1F, DIVE_CONVERSION = 0.04F, DIVE_VERTICAL_FACTOR = 3.2F;
    private static final float STEERING_FACTOR = 0.1F, BOOST_TARGET_SPEED = 1.5F, BOOST_BLEND = 0.5F;
    private static final float BOOST_FORWARD = 0.1F, HORIZONTAL_DRAG = 0.99F, VERTICAL_DRAG = 0.98F;
    private GlidingMotion() {}

    public static Vector travel(Vector movement, float previousPitch, float pitch, float previousYaw,
                              float yaw, float gravity, int glideBoostTicks) {
        float unwrappedPitch = unwrap(previousPitch, pitch), unwrappedYaw = unwrap(previousYaw, yaw);
        float pitchRadians = unwrappedPitch * 0.017453292F;
        float negativePitchRadians = unwrappedPitch * -0.017453292F;
        float shiftedYawRadians = unwrappedYaw * -0.017453292F - PI;
        float negativePitchCos = -BedrockMotion.cos(negativePitchRadians);
        Vector look = new Vector(negativePitchCos * BedrockMotion.sin(shiftedYawRadians),
                BedrockMotion.sin(negativePitchRadians), negativePitchCos * BedrockMotion.cos(shiftedYawRadians));
        float x=movement.x(), y=movement.y(), z=movement.z();
        float horizontalLook = (float)Math.sqrt(look.x()*look.x() + look.z()*look.z());
        float horizontalSpeed = (float)Math.sqrt(x*x + z*z);
        float lookLength = (float)Math.sqrt(look.x()*look.x() + look.y()*look.y() + look.z()*look.z());
        float pitchCos = BedrockMotion.cos(pitchRadians);
        float liftShape = pitchCos*pitchCos*Math.min(1.0F, lookLength/LOOK_LENGTH_SCALE);
        y += gravity * (LIFT_FACTOR*liftShape - 1.0F);
        if (y < 0 && horizontalLook > 0) {
            float converted=y*FALL_CONVERSION*liftShape;
            x += look.x()*converted/horizontalLook; y += converted; z += look.z()*converted/horizontalLook;
        }
        if (pitchRadians < 0 && horizontalLook > 0) {
            float converted=horizontalSpeed * -BedrockMotion.sin(pitchRadians) * DIVE_CONVERSION;
            x -= look.x()*converted/horizontalLook; y += converted*DIVE_VERTICAL_FACTOR; z -= look.z()*converted/horizontalLook;
        }
        if (horizontalLook > 0) {
            x += (look.x()/horizontalLook*horizontalSpeed - x)*STEERING_FACTOR;
            z += (look.z()/horizontalLook*horizontalSpeed - z)*STEERING_FACTOR;
        }
        if (glideBoostTicks > 0) {
            x += (look.x()*BOOST_TARGET_SPEED-x)*BOOST_BLEND + look.x()*BOOST_FORWARD;
            y += (look.y()*BOOST_TARGET_SPEED-y)*BOOST_BLEND + look.y()*BOOST_FORWARD;
            z += (look.z()*BOOST_TARGET_SPEED-z)*BOOST_BLEND + look.z()*BOOST_FORWARD;
        }
        return new Vector(x*HORIZONTAL_DRAG, y*VERTICAL_DRAG, z*HORIZONTAL_DRAG);
    }






    public static Vector look(float pitch, float yaw) {
        float negativePitch=-pitch*0.017453292F, shiftedYaw=-yaw*0.017453292F-3.1415927F;
        float horizontal=-BedrockMotion.cos(negativePitch);
        return new Vector(BedrockMotion.sin(shiftedYaw)*horizontal, BedrockMotion.sin(negativePitch), BedrockMotion.cos(shiftedYaw)*horizontal);
    }
    public static Vector firework(Vector v,float previousPitch,float pitch,float previousYaw,float yaw) {
        Vector look=look(unwrap(previousPitch,pitch),unwrap(previousYaw,yaw));
        return new Vector(v.x()+((look.x()*1.5F-v.x())*.5F+look.x()*.1F),
                v.y()+((look.y()*1.5F-v.y())*.5F+look.y()*.1F),
                v.z()+((look.z()*1.5F-v.z())*.5F+look.z()*.1F));
    }
    public static float unwrap(float previous, float current) {
        float remainder=(current-previous+180.0F)%360.0F;
        if (remainder < 0) remainder += 360.0F;
        return previous + remainder - 180.0F;
    }
}
