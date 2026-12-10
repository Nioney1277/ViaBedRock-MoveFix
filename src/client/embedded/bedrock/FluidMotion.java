package embedded.bedrock;

import embedded.bedrock.BedrockMotion.Vector;

/** Modern FluidPrediction primitives from local Navro 88715c7 (MIT). */
public final class FluidMotion {
    private FluidMotion() {}
    public static Vector swim(Vector v,float targetY,boolean swimming,boolean jumping,
                              boolean flying,boolean breathingLiquid,boolean breathingAir,boolean down) {
        if(!swimming || jumping) return v;
        if(targetY>0 && !breathingLiquid && (!flying || breathingAir && !down)) return new Vector(v.x(),0,v.z());
        float response=flying?1.3F:targetY<-.2F?.085F:.06F;
        return new Vector(v.x(),v.y()+(targetY-v.y())*response,v.z());
    }
    public static Vector swimmingJump(Vector v,boolean water,boolean swimming,boolean headInWater,float amount) {
        if(!(swimming&&!headInWater) && !(amount>0&&amount<1)) return null;
        return water?new Vector(v.x(),0,v.z()):v;
    }
    public static BedrockMotion.Water water(float depth,boolean ground,float speed,float underwater,
                                            float multiplier,boolean sprint,float waterDrag) {
        float ratio=Math.min(Math.max(0,depth),3)/3F;
        float strength;
        if(multiplier>1) strength=underwater*multiplier*(.7F+.3F*ratio);
        else { if(!ground) ratio*=.5F; strength=underwater+(speed-underwater)*ratio; }
        float base=sprint?.9F:Float.isFinite(waterDrag)?waterDrag:.8F;
        float drag=multiplier>1?base:base+(.54600006F-base)*ratio;
        return new BedrockMotion.Water(strength,drag);
    }
    public static float lavaClimb(float y,boolean climb,boolean sneak,boolean halt) {
        if(!climb) return y;
        y=Math.max(y,-.2F);
        return y<0&&sneak&&halt?0:y;
    }
}
