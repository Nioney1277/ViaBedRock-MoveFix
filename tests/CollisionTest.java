import embedded.bedrock.collision.*;
import embedded.bedrock.SpecialMotion;
import embedded.bedrock.BedrockMotion.Vector;
import java.util.List;

public final class CollisionTest {
    static void near(float actual,float expected) {if(Math.abs(actual-expected)>2e-6F) throw new AssertionError(actual+" != "+expected);}
    public static void main(String[] args) {
        Box actor=new Box(-.3F,0,-.3F,.3F,1.8F,.3F),floor=new Box(-10,-1,-10,10,0,10);
        var result=CollisionResolver.resolve(new Vec3(1,-.0784F,0),actor,List.of(floor),.6F,true);
        near(result.movement.x,1);near(result.movement.y,0);
        Box wall=new Box(1,0,-10,2,3,10);
        result=CollisionResolver.resolve(new Vec3(1,-.0784F,1),actor,List.of(floor,wall),.6F,true);
        near(result.movement.x,.7F);near(result.movement.z,1);
        Box step=new Box(1,0,-10,2,.5F,10);
        result=CollisionResolver.resolve(new Vec3(1,-.0784F,0),actor,List.of(floor,step),.6F,true);
        near(result.movement.x,1);near(result.movement.y,.5F);
        float bedrockStep=embedded.bedrock.StepHeight.resolve(true,.6F);
        near(bedrockStep,.5625F);
        near(embedded.bedrock.StepHeight.resolve(true,1.25F),.5625F);
        near(embedded.bedrock.StepHeight.resolve(false,1.25F),1.25F);
        result=CollisionResolver.resolve(new Vec3(1,-.0784F,0),actor,List.of(floor,step),bedrockStep,true);
        near(result.movement.x,1);near(result.movement.y,.5F);
        Box limitStep=new Box(1,0,-10,2,.5625F,10);
        result=CollisionResolver.resolve(new Vec3(1,-.0784F,0),actor,List.of(floor,limitStep),bedrockStep,true);
        near(result.movement.x,1);near(result.movement.y,.5625F);
        Box tooHigh=new Box(1,0,-10,2,.58F,10);
        result=CollisionResolver.resolve(new Vec3(1,-.0784F,0),actor,List.of(floor,tooHigh),bedrockStep,true);
        near(result.movement.x,.7F);near(result.movement.y,0);
        result=CollisionResolver.resolve(new Vec3(1,-.0784F,0),actor,List.of(floor,tooHigh),embedded.bedrock.StepHeight.resolve(false,.6F),true);
        near(result.movement.x,1);near(result.movement.y,.58F);
        result=CollisionResolver.resolve(new Vec3(1,-.0784F,0),actor,List.of(floor,step,new Box(-10,2,-10,10,3,10)),.6F,true);
        near(result.movement.x,.7F);near(result.movement.y,0);
        result=CollisionResolver.resolve(new Vec3(30,0,0),actor,List.of(),0,false);near(result.movement.x,16);
        Vector climb=SpecialMotion.climb(new Vector(.5F,-1,.4F),true,false,true);near(climb.x(),.5F);near(climb.y(),-.2F);
        near(SpecialMotion.climb(climb,true,true,true).y(),0);
        near(SpecialMotion.climb(climb,true,true,false).y(),-.2F);
        near(SpecialMotion.autoClimb(climb,true,true).y(),.2F);
        var bounce=SpecialMotion.restitute(new Vector(.1F,-1,.2F),-1,-.25F,false,true,false,false,1);
        near(bounce.velocity().y(),1);
        if(bounce.correction()==null) throw new AssertionError("Missing bounce gravity correction");
        near(SpecialMotion.restitute(new Vector(0,-1,0),-1,-.25F,false,true,false,false,.75F).velocity().y(),.75F);
        near(SpecialMotion.restitute(new Vector(0,-1,0),-1,-.25F,false,true,false,true,1).velocity().y(),0);
        near(SpecialMotion.restitute(new Vector(0,-.08F,0),-.08F,0,false,true,false,false,1).velocity().y(),0);
        near(SpecialMotion.standOnSlime(new Vector(1,-.0784F,1),false).x(),.4F+.0784F*.2F);
        near(SpecialMotion.standOnSlime(new Vector(1,-.0784F,1),true).x(),1);
        Vector honey=SpecialMotion.honey(new Vector(1,-1,-2));near(honey.x(),.4F);near(honey.y(),-.12F);near(honey.z(),-.8F);
        if(!SpecialMotion.honeySliding(honey,1.3F,.2F,.5F,.6F,0,0,0)) throw new AssertionError("Honey edge slide");
        if(SpecialMotion.honeySliding(honey,.5F,.2F,.5F,.6F,0,0,0)) throw new AssertionError("Honey interior marked as edge");
        System.out.println("PASS: collision floor/wall/step/ceiling, climb, bounce, slime and honey scenarios");
    }
}
