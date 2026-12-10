import java.util.*;
import embedded.bedrock.collision.*;
import embedded.bedrock.SpecialMotion;
import embedded.bedrock.BedrockMotion.Vector;
import ac.navro.anticheat.collision.NavroStepOracle;
import ac.navro.anticheat.collision.AutoStepCandidateMath;

public final class NavroCollisionComparison {
    static void same(float a,float b) {if(Float.floatToIntBits(a)!=Float.floatToIntBits(b)) throw new AssertionError(a+" != "+b);}
    static void same(embedded.bedrock.collision.SweptMovement.MoveResult a,ac.navro.anticheat.collision.SweptMovement.MoveResult b) {
        same(a.movement.x,b.movement.x);same(a.movement.y,b.movement.y);same(a.movement.z,b.movement.z);same(a.overlapDepth,b.overlapDepth);
        same(a.aabb.minX,b.aabb.minX);same(a.aabb.minY,b.aabb.minY);same(a.aabb.minZ,b.aabb.minZ);
        same(a.aabb.maxX,b.aabb.maxX);same(a.aabb.maxY,b.aabb.maxY);same(a.aabb.maxZ,b.aabb.maxZ);
    }
    public static void main(String[] args) {
        Random r=new Random(2632225);
        for(int i=0;i<10000;i++) {
            float x=r.nextFloat()*20-10,y=r.nextFloat()*4,z=r.nextFloat()*20-10;
            Box actor=new Box(x-.3F,y,z-.3F,x+.3F,y+1.8F,z+.3F);
            var original=new ac.navro.anticheat.util.math.Box(actor.minX,actor.minY,actor.minZ,actor.maxX,actor.maxY,actor.maxZ);
            List<Box> shapes=new ArrayList<>();List<ac.navro.anticheat.util.math.Box> baseline=new ArrayList<>();
            for(int j=0;j<8;j++) {
                float bx=x+r.nextFloat()*4-2,by=y+r.nextFloat()*4-2,bz=z+r.nextFloat()*4-2;
                Box box=new Box(bx,by,bz,bx+.1F+r.nextFloat(),by+.1F+r.nextFloat(),bz+.1F+r.nextFloat());shapes.add(box);
                baseline.add(new ac.navro.anticheat.util.math.Box(box.minX,box.minY,box.minZ,box.maxX,box.maxY,box.maxZ));
            }
            Vec3 delta=new Vec3(r.nextFloat()*6-3,r.nextFloat()*6-3,r.nextFloat()*6-3);
            var input=new ac.navro.anticheat.util.math.Vec3(delta.x,delta.y,delta.z);
            same(SweptMovement.computeYXZMoveWithDepenetration(delta,actor,shapes,Vec3.ZERO),
                 ac.navro.anticheat.collision.SweptMovement.computeYXZMoveWithDepenetration(input,original,baseline,ac.navro.anticheat.util.math.Vec3.ZERO));
            float step=r.nextBoolean()?.6F:0;boolean grounded=r.nextBoolean();
            var expected=NavroStepOracle.solveResolvedWithInput(NavroStepOracle.clamp(input),original,baseline,ac.navro.anticheat.util.math.Vec3.ZERO,step,grounded,false,AutoStepCandidateMath.Mode.SEQUENTIAL).result();
            same(CollisionResolver.resolve(delta,actor,shapes,step,grounded),expected);
        }
        for(int i=0;i<20000;i++) {
            float x=r.nextFloat()*4-2,y=r.nextFloat()*4-2,z=r.nextFloat()*4-2;
            boolean climb=r.nextBoolean(),sneak=r.nextBoolean(),halt=r.nextBoolean();
            Vector actual=SpecialMotion.climb(new Vector(x,y,z),climb,sneak,halt);
            var expected=NavroSpecialOracle.clampDownwardMovement(new ac.navro.anticheat.util.math.Vec3(x,y,z),climb,false,sneak,halt);
            same(actual.x(),expected.x);same(actual.y(),expected.y);same(actual.z(),expected.z);
            actual=SpecialMotion.standOnSlime(new Vector(x,y,z),sneak);expected=new ac.navro.anticheat.util.math.Vec3(x,y,z);
            NavroSpecialOracle.applyStandOn(expected,sneak);same(actual.x(),expected.x);same(actual.y(),expected.y);same(actual.z(),expected.z);
            float requested=-(r.nextFloat()*3+.01F),resolved=-r.nextFloat(),gravity=-(r.nextFloat()*.1F+.001F);
            same(SpecialMotion.gravity(new SpecialMotion.GravityCorrection(requested,resolved),gravity),
                NavroSpecialOracle.resolveGravityDelta(new NavroSpecialOracle.GravityCorrection(requested,resolved),gravity));
            Vector honey=SpecialMotion.honey(new Vector(x,y,z));expected=new ac.navro.anticheat.util.math.Vec3(x,y,z);
            float px=r.nextFloat()*3-1,py=r.nextFloat()*2,pz=r.nextFloat()*3-1;
            boolean slide=NavroSpecialOracle.insideHoney(expected,new ac.navro.anticheat.util.math.Vec3(px,py,pz),.6F,org.cloudburstmc.math.vector.Vector3i.from(0,0,0));
            same(honey.x(),expected.x);same(honey.y(),expected.y);same(honey.z(),expected.z);
            if(slide!=SpecialMotion.honeySliding(honey,px,py,pz,.6F,0,0,0)) throw new AssertionError("Honey edge flag mismatch");
        }
        System.out.println("PASS: 10000 swept/step collision and 20000 climb/slime/honey/gravity cases match pinned Navro float arithmetic");
    }
}
