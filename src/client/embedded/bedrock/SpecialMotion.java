package embedded.bedrock;

import embedded.bedrock.BedrockMotion.Vector;

/** Navro modern climb and sticky-block arithmetic. Copyright (c) 2026 Nioney1277.
 * Adapted under MIT; see licenses/Navro-MIT.txt.
 */
public final class SpecialMotion {
    private static final float EPSILON=1.1920929E-7F;
    public record GravityCorrection(float requestedY,float resolvedY) {}
    public record Restitution(Vector velocity,GravityCorrection correction) {}
    private SpecialMotion() {}
    public static Vector climb(Vector v,boolean climbing,boolean sneaking,boolean halt) {
        if(!climbing) return v;
        float y=Math.max(v.y(),-0.2F);
        if(y<0 && sneaking && halt) y=0;
        return new Vector(v.x(),y,v.z());
    }
    public static Vector autoClimb(Vector v,boolean climbing,boolean horizontalCollision) {
        return climbing && horizontalCollision ? new Vector(v.x(),0.2F,v.z()) : v;
    }
    public static Vector standOnSlime(Vector v,boolean sneaking) {
        if(sneaking || v.y()>=0.1F) return v;
        float scale=0.4F+Math.abs(v.y())*0.2F;
        return v.multiply(scale,1,scale);
    }
    public static Restitution restitute(Vector v,float requestedY,float resolvedY,boolean cx,boolean cy,boolean cz,boolean sneaking,float bounce) {
        float y=cy?0:v.y(); float reflected=0;
        if(cy && !sneaking && v.y()<0 && Math.abs(v.y())>=0.08000011742115021F
                && Float.isFinite(bounce) && Math.abs(bounce)>EPSILON && bounce!=-1.0F) {
            reflected=Math.max(0,-v.y()*bounce); y+=reflected;
        }
        GravityCorrection correction=Math.abs(reflected)>EPSILON && Math.abs(resolvedY)>EPSILON
                ? new GravityCorrection(requestedY,resolvedY):null;
        return new Restitution(new Vector(cx?0:v.x(),y,cz?0:v.z()),correction);
    }
    public static float gravity(GravityCorrection correction,float ordinary) {
        if(correction==null || Math.abs(correction.resolvedY())<=EPSILON || Math.abs(ordinary)<=EPSILON) return ordinary;
        float magnitude=Math.abs(ordinary);
        float squared=correction.requestedY()*correction.requestedY();
        float impact=sqrtf((magnitude+magnitude)*Math.abs(correction.resolvedY())+squared);
        float fraction=(Math.abs(correction.requestedY())-impact)/ordinary;
        float remaining=1.0F-Math.abs(fraction);
        float sign=correction.requestedY()>0?1:correction.requestedY()<0?-1:0;
        return magnitude*remaining*sign;
    }
    public static Vector honey(Vector v) {return new Vector(v.x()*0.4F,Math.max(-0.12F,v.y()),v.z()*0.4F);}
    public static boolean honeySliding(Vector v,float x,float y,float z,float width,int bx,int by,int bz) {
        if(y>by+0.9375F || v.y()>=0) return false;
        float limit=width*0.5F+0.4312500059604645F;
        return Math.abs(bx+0.5F-x)>limit || Math.abs(bz+0.5F-z)>limit;
    }
    public static float sqrtf(float value) {
        if(Float.isNaN(value)||value<0) return Float.NaN;
        if(value==0||value==Float.POSITIVE_INFINITY) return value;
        float candidate=(float)StrictMath.sqrt((double)value);
        while(true) {
            float lower=Math.nextDown(candidate); double midpoint=((double)lower+candidate)*0.5D;
            boolean odd=(Float.floatToRawIntBits(candidate)&1)!=0;
            double boundary=midpoint*midpoint;
            if(value<boundary || value==boundary&&odd) {candidate=lower;continue;}
            float upper=Math.nextUp(candidate); midpoint=((double)candidate+upper)*0.5D; boundary=midpoint*midpoint;
            if(value>boundary || value==boundary&&odd) {candidate=upper;continue;}
            return candidate;
        }
    }
}
