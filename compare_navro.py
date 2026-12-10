#!/usr/bin/env python3
"""Compile Navro's actual numerical helpers as an independent comparison oracle."""
import argparse
import os
from pathlib import Path
import subprocess
import tempfile
import re

ROOT=Path(__file__).resolve().parent
REVISION="a1cd1cd955cbb8ae236198ac4a174c9404282dab"

def method(source,pattern):
    match=re.search(pattern,source)
    if match is None:raise RuntimeError("Pinned Navro method not found: "+pattern)
    start=match.start();brace=source.index("{",match.start());depth=1;end=brace+1
    while depth:
        if source[end]=="{":depth+=1
        elif source[end]=="}":depth-=1
        end+=1
    return source[start:end]


def main():
    p=argparse.ArgumentParser()
    p.add_argument("--java-home",required=True,type=Path)
    p.add_argument("--navro-source",required=True,type=Path)
    p.add_argument("--client-classes",required=True,type=Path,help="Client classes folder or the patched Minecraft JAR")
    p.add_argument("--work-dir",type=Path,default=ROOT/".reference-tests")
    a=p.parse_args(); a.work_dir.mkdir(parents=True,exist_ok=True)
    revision=subprocess.check_output(["git","rev-parse","HEAD"],cwd=a.navro_source,text=True).strip()
    if revision!=REVISION: raise RuntimeError("Expected Navro source revision "+REVISION+", got "+revision)
    suffix=".exe" if os.name=="nt" else ""
    java=str(a.java_home.resolve()/"bin"/("java"+suffix)); javac=str(a.java_home.resolve()/"bin"/("javac"+suffix))
    with tempfile.TemporaryDirectory(prefix="navro-oracle-",dir=a.work_dir.resolve()) as tmp:
        work=Path(tmp); classes=work/"classes"; classes.mkdir()
        # These are type-only fixtures for unused interoperability methods/imports.
        # Invoking an interop method fails the test; no numerical implementation is stubbed.
        fixtures={
            "org/cloudburstmc/math/vector/Vector3f.java": "package org.cloudburstmc.math.vector; public abstract class Vector3f {public abstract float getX(); public abstract float getY(); public abstract float getZ(); public static Vector3f from(float x,float y,float z){throw new AssertionError(\"Unused interop called\");}}",
            "org/cloudburstmc/math/vector/Vector2f.java": "package org.cloudburstmc.math.vector; public abstract class Vector2f {public abstract float getX(); public abstract float getY();}",
            "ac/navro/proxy/prediction/collision/CollisionShapeEntry.java": "package ac.navro.proxy.prediction.collision; public final class CollisionShapeEntry {}",
            "ac/navro/proxy/prediction/engine/VelocityType.java": "package ac.navro.proxy.prediction.engine; public final class VelocityType {}",
            "org/cloudburstmc/math/vector/Vector3i.java":"package org.cloudburstmc.math.vector; public record Vector3i(int x,int y,int z) {public int getX(){return x;}public int getY(){return y;}public int getZ(){return z;}public static Vector3i from(int x,int y,int z){return new Vector3i(x,y,z);}}",
        }
        sources=[]
        for name,text in fixtures.items():
            f=work/name; f.parent.mkdir(parents=True,exist_ok=True); f.write_text(text,encoding="utf-8"); sources.append(f)
        original=["anticheat/util/math/Vec3.java","anticheat/util/MathUtil.java","anticheat/util/ClientFloatMath.java",
                  "anticheat/util/VanillaTrigMath.java","proxy/prediction/physics/GroundAirPhysics.java","proxy/prediction/physics/SprintJumpPhysics.java",
                  "anticheat/util/math/Box.java","anticheat/util/math/Direction.java","anticheat/collision/SweptMovement.java",
                  "anticheat/collision/ClipCollideResult.java","anticheat/collision/AutoStepCandidateMath.java"]
        sources += [a.navro_source.resolve()/"src/main/java/ac/navro"/n for n in original]
        sources.append(ROOT/"tests/reference/NavroMotionComparison.java")
        source_root=a.navro_source.resolve()/"src/main/java/ac/navro"
        sticky=(source_root/"proxy/prediction/environment/StickyBlockPhysics.java").read_text()
        climb=(source_root/"proxy/prediction/environment/ClimbableBlockPhysics.java").read_text()
        helpers=[method(sticky,p) for p in [r"public static void applyStandOn\(Vec3 velocity, boolean sneaking\)\s*\{",
                 r"public static float resolveGravityDelta\(GravityCorrection correction, float ordinaryGravityDelta\)\s*\{",
                 r"public static float sqrtf\(float value\)\s*\{",r"public static boolean insideHoney\([^{}]*\)\s*\{"]]
        helpers.append(method(climb,r"static Vec3 clampDownwardMovement\(Vec3 velocity, boolean climbing, boolean powderSnow,[^{}]*\)\s*\{").replace("static Vec3","public static Vec3",1))
        special=work/"NavroSpecialOracle.java"
        special.write_text("import ac.navro.anticheat.util.math.Vec3; public final class NavroSpecialOracle {private static final float EPSILON=1.1920929E-7F; public record GravityCorrection(float requestedY,float resolvedY){}\n"+"\n".join(helpers)+"\n}",encoding="utf-8")
        sources.append(special)
        solver=(source_root/"anticheat/collision/ProtocolCollisionSolver.java").read_text()
        query=(source_root/"anticheat/collision/CollisionQuery.java").read_text()
        step=[method(solver,r"private static ResolvedMove solveResolvedWithInput\([^{}]*AutoStepCandidateMath.Mode arithmetic\)\s*\{").replace("private static","public static",1)]
        step += [method(solver,p) for p in [r"private static boolean hasCollision\(Box box, List<Box> shapes\)\s*\{",r"private static boolean reasonable\(Vec3 value\)\s*\{",r"private static boolean reasonable\(Box value\)\s*\{",r"private static boolean reasonable\(float value\)\s*\{"]]
        step.append(method(query,r"public static Vec3 clamp\(Vec3 movement\)\s*\{"))
        stepfile=work/"ac/navro/anticheat/collision/NavroStepOracle.java";stepfile.parent.mkdir(parents=True,exist_ok=True)
        stepfile.write_text("package ac.navro.anticheat.collision; import ac.navro.anticheat.util.math.*; import java.util.*; public final class NavroStepOracle {private static final float MAX_MOVE_LENGTH_SQUARED=256F,MAX_MOVE_LENGTH=16F;public record ResolvedMove(SweptMovement.MoveResult result,float ordinaryOverlapDepth){}\n"+"\n".join(step)+"\n}",encoding="utf-8")
        sources += [stepfile,ROOT/"tests/reference/NavroCollisionComparison.java"]
        cp=str(a.client_classes.resolve())
        subprocess.run([javac,"--release","25","-encoding","UTF-8","-cp",cp,"-d",str(classes)]+list(map(str,sources)),check=True)
        subprocess.run([java,"-Xverify:all","-cp",os.pathsep.join([str(classes),cp]),"NavroMotionComparison"],check=True,timeout=60)
        subprocess.run([java,"-Xverify:all","-cp",os.pathsep.join([str(classes),cp]),"NavroCollisionComparison"],check=True,timeout=60)


if __name__=="__main__":main()
