#!/usr/bin/env python3
"""Validate the installer, patched classes and an embedded connection without an account."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import zipfile

ROOT = Path(__file__).resolve().parent


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--java-home", required=True, type=Path)
    parser.add_argument("--minecraft-cache", required=True, type=Path)
    parser.add_argument("--work-dir", type=Path, default=ROOT / ".tests")
    args = parser.parse_args()
    work = args.work_dir.resolve(); work.mkdir(parents=True, exist_ok=True)
    cache = args.minecraft_cache.resolve()
    suffix = ".exe" if os.name == "nt" else ""
    java = str(args.java_home.resolve() / "bin" / ("java" + suffix))
    javac = str(args.java_home.resolve() / "bin" / ("javac" + suffix))
    from install import install, VERSION, digest
    original = cache / "client-26.3.jar"
    before = digest(original, "sha1")
    with tempfile.TemporaryDirectory(prefix="integration-", dir=work) as directory:
        run = Path(directory)
        installed = install(run / "game", java, original)
        assert digest(original, "sha1") == before
        metadata = json.loads((installed / (VERSION + ".json")).read_text(encoding="utf-8"))
        assert metadata["id"] == VERSION and metadata["javaVersion"]["majorVersion"] == 25
        assert "downloads" not in metadata
        client = installed / (VERSION + ".jar")
        with zipfile.ZipFile(client) as patched, zipfile.ZipFile(original) as vanilla:
            entry = "net/minecraft/client/gui/screens/multiplayer/JoinMultiplayerScreen.class"
            assert patched.read(entry) != vanilla.read(entry)
            assert patched.read("net/minecraft/client/Minecraft.class") != vanilla.read("net/minecraft/client/Minecraft.class")
            assert patched.read("net/minecraft/client/main/Main.class") == vanilla.read("net/minecraft/client/main/Main.class")
            for target in ["net/minecraft/world/entity/LivingEntity.class", "net/minecraft/client/player/LocalPlayer.class", "net/minecraft/client/gui/screens/ConnectScreen.class", "net/minecraft/world/entity/Entity.class", "net/minecraft/world/level/block/SlimeBlock.class", "net/minecraft/world/level/block/HoneyBlock.class", "net/minecraft/client/multiplayer/ClientPacketListener.class", "net/minecraft/client/multiplayer/ServerStatusPinger.class"]:
                assert patched.read(target) != vanilla.read(target)
            assert "bedrock/translator.jar" in patched.namelist()
            assert patched.testzip() is None
        try: install(run / "game", java, original)
        except RuntimeError as error: assert "already exists" in str(error)
        else: raise AssertionError("Installer overwrote an existing version")
        invalid = run / "invalid.jar"; invalid.write_bytes(b"not an official client")
        rejected = subprocess.run([java, "-jar", str(ROOT / "prebuilt/patcher.jar"), str(invalid), str(ROOT / "prebuilt/payload.zip"), str(run / "bad-output.jar")], capture_output=True)
        assert rejected.returncode != 0 and not (run / "bad-output.jar").exists()
        print("PASS: installer, payload integrity, original preservation, overwrite protection, version rejection", flush=True)
        libraries = [str(p) for p in (cache / "libraries").rglob("*.jar") if "natives-" not in p.name]
        classes = run / "test-classes"; classes.mkdir()
        cp = os.pathsep.join([str(client)] + libraries)
        subprocess.run([javac, "--release", "25", "-cp", cp, "-d", str(classes)] + [str(p) for p in (ROOT / "tests").glob("*.java") if p.name != "BedrockSkinTest.java"], check=True)
        native_temp = run / "native-temp"; native_temp.mkdir()
        cmd = [java, "-Xverify:all", "-Djava.awt.headless=true", "-Djava.io.tmpdir=" + str(native_temp), "-cp", os.pathsep.join([str(classes), cp])]
        subprocess.run(cmd + ["ProtocolIconTest"], check=True, timeout=60)
        subprocess.run(cmd + ["EndpointTest"], check=True, timeout=30)
        subprocess.run(cmd + ["MoveFixTest"], check=True, timeout=30)
        subprocess.run(cmd + ["CollisionTest"], check=True, timeout=30)
        translator = run / "translator.jar"
        with zipfile.ZipFile(client) as jar:
            translator.write_bytes(jar.read("bedrock/translator.jar"))
        skin_cp = os.pathsep.join([str(translator), str(client)])
        subprocess.run([javac, "--release", "25", "-cp", skin_cp, "-d", str(classes), str(ROOT / "tests/BedrockSkinTest.java")], check=True)
        subprocess.run([java, "-Xverify:all", "-Djava.awt.headless=true", "-cp", os.pathsep.join([str(classes), skin_cp]), "BedrockSkinTest"], check=True, timeout=60)
        subprocess.run(cmd + ["RuntimeSmokeTest", str(run / "runtime-game")], check=True, timeout=120)
    print("All available automated checks passed. Real Xbox sign-in, rendered UI and joining a live world remain manual checks.")


if __name__ == "__main__": main()
