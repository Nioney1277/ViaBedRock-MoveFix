import java.util.Random;
import embedded.bedrock.BedrockMotion;
import embedded.bedrock.BedrockMotion.Vector;
import ac.navro.anticheat.util.MathUtil;
import ac.navro.anticheat.util.math.Vec3;
import ac.navro.proxy.prediction.physics.GroundAirPhysics;
import ac.navro.proxy.prediction.physics.SprintJumpPhysics;

/** The oracle is compiled from the pinned Navro source, rather than reimplemented here. */
public final class NavroMotionComparison {
    static void equal(float a, float b) {
        if (Float.floatToIntBits(a) != Float.floatToIntBits(b))
            throw new AssertionError("Float mismatch: " + a + " vs " + b);
    }
    static void equal(Vector a, Vec3 b) { equal(a.x(),b.x); equal(a.y(),b.y); equal(a.z(),b.z); }
    public static void main(String[] args) {
        Random random = new Random(26312660);
        int cases=20000;
        for(int i=0;i<cases;i++) {
            float speed=0.03F+random.nextFloat()*0.5F,friction=random.nextFloat()*1.2F;
            boolean soulSand=random.nextBoolean(),soulSpeed=random.nextBoolean(),sprinting=random.nextBoolean();
            equal(BedrockMotion.groundSpeed(speed,friction,soulSand,soulSpeed),GroundAirPhysics.movementSpeed(speed,friction,soulSand,soulSpeed));
            equal(BedrockMotion.airSpeed(sprinting),GroundAirPhysics.airSpeed(sprinting));
            float yaw=random.nextFloat()*2160F-1080F;
            Vec3 input=new Vec3(random.nextFloat()*2-1,random.nextFloat()*2-1,random.nextFloat()*2-1);
            Vec3 velocity=new Vec3(random.nextFloat()*4-2,random.nextFloat()*4-2,random.nextFloat()*4-2);
            Vector actual=BedrockMotion.accelerate(new Vector(velocity.x,velocity.y,velocity.z),new Vector(input.x,input.y,input.z),speed,yaw);
            Vec3 expected=velocity.add(MathUtil.getInputVector(input,speed,yaw)); equal(actual,expected);
            float gravity=-random.nextFloat()*0.2F;
            equal(BedrockMotion.finishAir(actual,null,gravity,friction),GroundAirPhysics.applyDrag(GroundAirPhysics.applyGravity(expected,gravity),friction));
            float power=0.42F+(i%4)*0.1F;
            expected=new Vec3(velocity.x,Math.max(power,velocity.y),velocity.z);
            if(sprinting) expected=SprintJumpPhysics.apply(expected,yaw);
            equal(BedrockMotion.jump(new Vector(velocity.x,velocity.y,velocity.z),power,sprinting,yaw),expected);
        }
        System.out.println("PASS: " + cases + " seeded motion cases compared bit-for-bit with pinned Navro arithmetic");
    }
}
