#!/usr/bin/env python3
"""Compare new numerical paths with unmodified methods from the user's local Navro."""
import argparse, os, re, subprocess, tempfile
from pathlib import Path
from compare_navro import method

ROOT=Path(__file__).resolve().parent

def main():
    ap=argparse.ArgumentParser()
    ap.add_argument('--java-home',required=True,type=Path)
    ap.add_argument('--navro-source',required=True,type=Path)
    ap.add_argument('--client-classes',required=True,type=Path)
    ap.add_argument('--work-dir',required=True,type=Path)
    a=ap.parse_args();a.work_dir.mkdir(parents=True,exist_ok=True)
    ref=a.navro_source.resolve()/'src/main/java/ac/navro'
    with tempfile.TemporaryDirectory(prefix='special-oracle-',dir=a.work_dir.resolve()) as temp:
        work=Path(temp);sources=[]
        def put(name,text):
            p=work/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text);sources.append(p)
        for name in ['anticheat/util/math/Vec3.java','anticheat/util/ClientFloatMath.java','anticheat/util/VanillaTrigMath.java','proxy/prediction/physics/GlidingMovement.java','proxy/prediction/vehicle/VehiclePhysics.java']:
            sources.append(ref/name)
        put('org/cloudburstmc/math/vector/Vector3f.java','package org.cloudburstmc.math.vector; public abstract class Vector3f {public abstract float getX();public abstract float getY();public abstract float getZ();public static Vector3f from(float x,float y,float z){throw new AssertionError("Unused interoperability call");}}')
        math=(ref/'anticheat/util/MathUtil.java').read_text()
        methods=[method(math,r'public static Vec3 getRotationVector\([^{}]*\)\s*\{'),method(math,r'public static float wrapDegrees\([^{}]*\)\s*\{')]
        put('ac/navro/anticheat/util/MathUtil.java','package ac.navro.anticheat.util;import ac.navro.anticheat.util.math.Vec3;public final class MathUtil {public static final float DEGREE_TO_RAD=.017453292F;'+''.join(methods)+'}')
        put('ac/navro/proxy/prediction/physics/MovementPhysics.java','package ac.navro.proxy.prediction.physics;import ac.navro.anticheat.util.math.Vec3;public final class MovementPhysics {public static boolean usesLegacyMovement(int p){return false;}public static Vec3 viewVector(int p,float x,float y){throw new AssertionError("Legacy branch");}public static float unwrapRotation(int p,float x,float y){throw new AssertionError("Legacy branch");}public static float tableSin(int p,float x){throw new AssertionError("Legacy branch");}public static float tableCos(int p,float x){throw new AssertionError("Legacy branch");}}')
        sticky=(ref/'proxy/prediction/environment/StickyBlockPhysics.java').read_text()
        put('ac/navro/proxy/prediction/environment/StickyBlockPhysics.java','package ac.navro.proxy.prediction.environment;public final class StickyBlockPhysics {'+method(sticky,r'public static float sqrtf\([^{}]*\)\s*\{')+'}')
        riptide=(ref/'proxy/prediction/physics/RiptidePhysics.java').read_text()
        put('ac/navro/proxy/prediction/physics/RiptidePhysics.java','package ac.navro.proxy.prediction.physics;import ac.navro.anticheat.util.math.Vec3;import ac.navro.anticheat.util.VanillaTrigMath;import ac.navro.proxy.prediction.environment.StickyBlockPhysics;public final class RiptidePhysics {private static final float DEGREES_TO_RADIANS=.017453292F,NORMALIZATION_EPSILON=.0001F;'+method(riptide,r'public static Vec3 impulse\([^{}]*\)\s*\{')+'}')
        fluid=(ref/'proxy/prediction/environment/FluidPrediction.java').read_text()
        methods=[method(fluid,p) for p in [r'public static WaterParameters waterParameters\([^{}]*\)\s*\{',r'public static Vec3 swimControl\(Vec3[^{}]*\)\s*\{',r'public static Vec3 swimmingJump\([^{}]*\)\s*\{',r'public static float lavaClimbVelocity\([^{}]*\)\s*\{']]
        put('ac/navro/proxy/prediction/environment/FluidPrediction.java','package ac.navro.proxy.prediction.environment;import ac.navro.anticheat.util.math.Vec3;public final class FluidPrediction {public record WaterParameters(float strength,float depthRatio,float horizontalDrag){}'+''.join(methods)+'}')
        ground=(ref/'proxy/prediction/physics/GroundAirMovement.java').read_text()
        put('NavroGround.java','import ac.navro.anticheat.util.math.Vec3;public final class NavroGround {'+method(ground,r'public static Vec3 finalizeMovement\([^{}]*boolean hasGravity[^{}]*\)\s*\{')+'}')
        sources.append(ROOT/'tests/reference/NavroSpecialComparison.java')
        classes=work/'classes';classes.mkdir()
        suffix='.exe' if os.name=='nt' else '';jdk=a.java_home.resolve()/'bin';cp=str(a.client_classes.resolve())
        subprocess.run([str(jdk/('javac'+suffix)),'--release','25','-cp',cp,'-d',str(classes)]+list(map(str,sources)),check=True)
        subprocess.run([str(jdk/('java'+suffix)),'-Xverify:all','-cp',str(classes)+os.pathsep+cp,'NavroSpecialComparison'],check=True,timeout=60)

if __name__=='__main__':main()
