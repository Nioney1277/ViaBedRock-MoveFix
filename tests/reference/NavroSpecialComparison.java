import java.util.Random;
import embedded.bedrock.*;
import embedded.bedrock.BedrockMotion.Vector;
import ac.navro.anticheat.util.math.Vec3;
import ac.navro.proxy.prediction.physics.GlidingMovement;
import ac.navro.proxy.prediction.physics.RiptidePhysics;
import ac.navro.proxy.prediction.vehicle.VehiclePhysics;
import ac.navro.proxy.prediction.environment.FluidPrediction;

/** Expected values come from the local Navro source, including its own trig table. */
public final class NavroSpecialComparison {
    static void equal(float a,float b) {
        if(Float.floatToIntBits(a)!=Float.floatToIntBits(b)) throw new AssertionError(a+" != "+b);
    }
    static void equal(Vector a,Vec3 b) {equal(a.x(),b.x);equal(a.y(),b.y);equal(a.z(),b.z);}
    static Vector vector(Vec3 v) {return new Vector(v.x,v.y,v.z);}
    public static void main(String[] args) {
        Random random=new Random(887152225L);
        var boat=new VehicleMotion.Boat();var referenceBoat=new VehiclePhysics.Boat();
        for(int i=0;i<2000;i++) {
            Vec3 v=new Vec3(random.nextFloat()*4-2,random.nextFloat()*4-2,random.nextFloat()*4-2);
            float pitch=random.nextFloat()*180-90,yaw=random.nextFloat()*1440-720;
            float pp=pitch+(i%2==0?359:-359),py=yaw+(i%2==0?-361:361);
            float gravity=i%3==0?.01F:.08F;
            equal(GlidingMotion.travel(vector(v),pp,pitch,py,yaw,gravity,i%2),GlidingMovement.travel(v,pp,pitch,py,yaw,gravity,i%2));
            equal(GlidingMotion.firework(vector(v),pp,pitch,py,yaw),GlidingMovement.fireworkBoost(2225,v,pp,pitch,py,yaw));
            equal(RiptideMotion.impulse(vector(v),pitch,yaw,i%3+1,i%2==0,i%3==0,i%4==0),RiptidePhysics.impulse(v,pitch,yaw,i%3+1,i%2==0,i%3==0,i%4==0));
            equal(BedrockMotion.finishAir(vector(v),i%3==0?1:null,-gravity,.6F,i%4!=0,i%5==0,.75F),
                    NavroGround.finalizeMovement(v,i%3==0?1:null,-gravity,.6F,i%4!=0,i%5==0,.75F));
            float target=random.nextFloat()*2-1;
            equal(FluidMotion.swim(vector(v),target,true,i%5==0,i%7==0,i%3==0,i%3!=0,i%2==0),FluidPrediction.swimControl(v,target,true,i%5==0,i%7==0,i%3==0,i%3!=0,i%2==0));
            var swim=FluidMotion.swimmingJump(vector(v),i%2==0,i%3==0,i%4==0,.1F*(i%12));
            var expected=FluidPrediction.swimmingJump(v,i%2==0,i%3==0,i%4==0,.1F*(i%12));
            if(swim==null) {if(expected!=null)throw new AssertionError("Swimming jump branch");} else equal(swim,expected);
            float multiplier=i%2==0?1:2.5F,speed=random.nextFloat();
            var water=FluidMotion.water(i%5,i%2==0,speed,.02F,multiplier,i%3==0,.8F);
            var waterRef=FluidPrediction.waterParameters(i%5,i%2==0,speed,.02F,multiplier,i%3==0,.8F);
            equal(water.speed(),waterRef.strength());equal(water.drag(),waterRef.horizontalDrag());
            equal(FluidMotion.lavaClimb(v.y,true,i%2==0,i%3==0),FluidPrediction.lavaClimbVelocity(v.y,true,i%2==0,i%3==0));
            float side=random.nextFloat()*2-1,forward=random.nextFloat()*2-1;
            float friction=i%3==0?.6F:.9F;
            int submerged=i%50;boat.submergedSteps=submerged;referenceBoat.submergedSteps=submerged;
            equal(boat.accelerate(vector(v),yaw,side,forward,i%2==0,i%4==0,i%3==0,friction,i%7==0),referenceBoat.accelerate(v,yaw,side,forward,i%2==0,i%4==0,i%3==0,friction,i%7==0));
            equal(boat.angularVelocity,referenceBoat.angularVelocity);
            equal(VehicleMotion.boatVertical(v.y,true,i%4!=0,i%3==0,i%2==0,pitch,1),VehiclePhysics.boatVertical(v.y,true,i%4!=0,i%3==0,i%2==0,pitch,1));
            Vec3 input=new Vec3(side,0,forward);
            equal(VehicleMotion.horseInput(vector(input),speed,yaw),VehiclePhysics.horseInput(input,speed,yaw));
            equal(VehicleMotion.horseYaw(yaw,py),VehiclePhysics.horseYaw(yaw,py));
            equal(VehicleMotion.horseJump(vector(v),yaw,speed,i%110,i%2==0,.6F,i%4),VehiclePhysics.horseJump(v,yaw,speed,i%110,i%2==0,.6F,i%4));
        }
        System.out.println("PASS: 2,000 seeded scenarios; gliding, fireworks, riptide, fluids, boat state and horse primitives match local Navro bit for bit");
    }
}
