#!/usr/bin/env python3
"""Rebuild the client payload and installer tool using JDK 25. Standard library only."""
import argparse
import concurrent.futures
import hashlib
import json
import os
from pathlib import Path
import subprocess
import urllib.request
import zipfile

ROOT = Path(__file__).resolve().parent
UPSTREAM_URL = "https://build.lenni0451.net/job/ViaProxy/2063/artifact/build/libs/ViaProxy-3.5.0-SNAPSHOT.jar"
# Filled from the exact downloaded upstream artifact, checked on every build.
UPSTREAM_SHA256 = "c57cf566f5036b446971f6ed5852449d74cd26618193abd0c5bf6962871db945"
META_URL = "https://piston-meta.mojang.com/v1/packages/d435b2abfa93b5c4170d29db9c1b1b07d82d4e51/26.3.json"


def hashfile(path, algorithm="sha256"):
    h = hashlib.new(algorithm)
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""): h.update(chunk)
    return h.hexdigest()


def fetch(url, path, checksum=None, algorithm="sha256"):
    if path.is_file() and (not checksum or hashfile(path, algorithm) == checksum): return path
    path.parent.mkdir(parents=True, exist_ok=True)
    with urllib.request.urlopen(url, timeout=120) as src, path.open("wb") as dst:
        import shutil
        shutil.copyfileobj(src, dst)
    if checksum and hashfile(path, algorithm) != checksum:
        path.unlink(missing_ok=True)
        raise RuntimeError("Checksum mismatch: " + path.name)
    return path


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--java-home", type=Path, required=True, help="JDK 25 installation")
    p.add_argument("--work-dir", type=Path, default=ROOT / ".work")
    p.add_argument("--minecraft-cache", type=Path, help="Optional folder already containing 26.3.json, client-26.3.jar, libraries/")
    args = p.parse_args()
    work = args.work_dir.resolve(); work.mkdir(parents=True, exist_ok=True)
    java_home = args.java_home.resolve(); java = str(java_home / "bin" / ("java.exe" if os.name == "nt" else "java"))
    javac = str(java_home / "bin" / ("javac.exe" if os.name == "nt" else "javac"))
    cache = (args.minecraft_cache or work / "minecraft").resolve(); cache.mkdir(parents=True, exist_ok=True)
    metadata = fetch(META_URL, cache / "26.3.json", "d435b2abfa93b5c4170d29db9c1b1b07d82d4e51", "sha1")
    info = json.loads(metadata.read_text(encoding="utf-8"))
    client_info = info["downloads"]["client"]
    client = fetch(client_info["url"], cache / "client-26.3.jar", client_info["sha1"], "sha1")
    artifacts = [x["downloads"]["artifact"] for x in info["libraries"] if "artifact" in x.get("downloads", {})]
    artifacts = [x for x in artifacts if "natives-" not in x["path"].split("/")[-1]]
    def library(a): return fetch(a["url"], cache / "libraries" / a["path"], a["sha1"], "sha1")
    with concurrent.futures.ThreadPoolExecutor(max_workers=8) as pool: libraries = list(pool.map(library, artifacts))
    upstream = fetch(UPSTREAM_URL, work / "ViaProxy-3.5.0-SNAPSHOT.jar", UPSTREAM_SHA256)
    outputs = {}
    for part in ("runtime", "tools", "client"):
        output = work / "build" / part; output.mkdir(parents=True, exist_ok=True); outputs[part] = output
        cp = [upstream] if part != "client" else [client] + libraries
        cmd = [javac, "-encoding", "UTF-8", "--release", "25" if part == "client" else "17", "-cp", os.pathsep.join(map(str, cp)), "-d", str(output)]
        cmd += [str(f) for f in sorted((ROOT / "src" / part).rglob("*.java"))]
        subprocess.run(cmd, check=True)
    prebuilt = ROOT / "prebuilt"; prebuilt.mkdir(exist_ok=True)
    import shutil
    for resource in (ROOT / "resources/runtime").rglob("*"):
        if resource.is_file():
            destination=outputs["runtime"] / resource.relative_to(ROOT / "resources/runtime")
            destination.parent.mkdir(parents=True,exist_ok=True);shutil.copyfile(resource,destination)
    runtime = work / "translator.jar"
    subprocess.run([java, "-cp", os.pathsep.join(map(str, [outputs["tools"], upstream])), "embedded.bedrock.tools.PrepareRuntime", str(upstream), str(outputs["runtime"]), str(runtime)], check=True)
    with zipfile.ZipFile(prebuilt / "payload.zip", "w", zipfile.ZIP_DEFLATED, compresslevel=6) as z:
        for f in sorted(outputs["client"].rglob("*.class")): z.write(f, f.relative_to(outputs["client"]).as_posix())
        z.write(runtime, "bedrock/translator.jar", compress_type=zipfile.ZIP_STORED)
    with zipfile.ZipFile(prebuilt / "patcher.jar", "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\r\nMain-Class: embedded.bedrock.tools.PatchClient\r\n\r\n")
        f = outputs["tools"] / "embedded/bedrock/tools/PatchClient.class"
        z.write(f, "embedded/bedrock/tools/PatchClient.class")
        with zipfile.ZipFile(upstream) as source:
            for entry in source.infolist():
                if entry.filename.startswith("org/objectweb/asm/") and not entry.is_dir(): z.writestr(entry.filename, source.read(entry))
    manifest = {"minecraft": "26.3", "bedrock": "1.26.60", "features": ["Native sneak-edge support and scaffold jump timing", "Fluid travel priority and bounce gravity", "Menu-safe protocol icons", "Bedrock ordinary skins and capes", "ViaFabricPlus UI port", "Disable Java entity crowding impulses for the local player", "Navro special player and vehicle motion", "Bedrock step height", "Protocol switch", "NetherNet server list", "BedRock MoveFix in Java and Bedrock", "Native block shapes"], "movefix_revision": 10,
                "navro_reference": "a1cd1cd955cbb8ae236198ac4a174c9404282dab",
                "navro_special_reference": "88715c790f234dc981b0bd37250806e0f404bf80",
                "ui_reference": {"ViaFabricPlus": "5880ff386a83a075c6d4eacc6fe469daef686ba6", "ViaFabricPlus-Bedrock": "34251db3aa05eb106982dfa6a4b39dfb61bac6c1"}, "upstream_build": 2063, "upstream_url": UPSTREAM_URL,
                "upstream_sha256": UPSTREAM_SHA256, "files": {n: hashfile(prebuilt / n) for n in ("payload.zip", "patcher.jar")}}
    (prebuilt / "manifest.json").write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")
    print("Build complete:", prebuilt)


if __name__ == "__main__": main()
