package embedded.bedrock.collision;

import java.util.ArrayList;
import java.util.List;

/** Modern sequential auto-step policy adapted from Navro ProtocolCollisionSolver.
 * Copyright (c) 2026 Nioney1277; MIT license: licenses/Navro-MIT.txt.
 */
public final class CollisionResolver {
    private CollisionResolver() {}
    public static SweptMovement.MoveResult resolve(Vec3 requested,Box actor,List<Box> shapes,float step,boolean onGround) {
        return resolve(requested,actor,shapes,step,onGround,Vec3.ZERO);
    }
    public static SweptMovement.MoveResult resolve(Vec3 requested,Box actor,List<Box> shapes,float step,boolean onGround,Vec3 budget) {
        float squared=requested.x*requested.x+requested.y*requested.y+requested.z*requested.z;
        if(squared>256.0F) {float length=(float)Math.sqrt(squared);requested=new Vec3(requested.x/length*16,requested.y/length*16,requested.z/length*16);}
        var ordinary=SweptMovement.computeYXZMoveWithDepenetration(requested,actor,shapes,budget);
        boolean horizontal=requested.x!=ordinary.movement.x || requested.z!=ordinary.movement.z;
        boolean downward=requested.y<0 && requested.y!=ordinary.movement.y;
        if(!(step>0 && horizontal && (onGround || downward))) return ordinary;
        List<Box> stepShapes=new ArrayList<>(shapes.size());
        for(Box shape:shapes) if(shape.minY<actor.maxY) stepShapes.add(shape);
        var up=SweptMovement.computeMoveWithDepenetration(new Vec3[]{new Vec3(0,step,0),new Vec3(requested.x,0,0),new Vec3(0,0,requested.z)},actor,stepShapes,budget);
        var down=SweptMovement.computeMoveWithDepenetration(new Vec3[]{new Vec3(0,-up.movement.y,0)},up.aabb,stepShapes,budget);
        Vec3 candidate=up.movement.add(down.movement);
        float overlap=ordinary.overlapDepth+up.overlapDepth+down.overlapDepth;
        boolean blocked=false; for(Box shape:shapes) if(down.aabb.intersects(shape)) {blocked=true;break;}
        if(blocked || !finite(candidate) || !valid(down.aabb)
                || candidate.z*candidate.z+candidate.x*candidate.x<=ordinary.movement.z*ordinary.movement.z+ordinary.movement.x*ordinary.movement.x)
            return new SweptMovement.MoveResult(ordinary.movement,overlap,ordinary.aabb);
        return new SweptMovement.MoveResult(candidate,overlap,down.aabb);
    }
    private static boolean finite(Vec3 v) {return reasonable(v.x)&&reasonable(v.y)&&reasonable(v.z);}
    private static boolean reasonable(float v) {return Float.isFinite(v)&&Math.abs(v)<=33554432F;}
    private static boolean valid(Box b) {return b.isValid()&&reasonable(b.minX)&&reasonable(b.minY)&&reasonable(b.minZ)&&reasonable(b.maxX)&&reasonable(b.maxY)&&reasonable(b.maxZ);}
}
