#!/usr/bin/env python3
"""Installs a separate, locally patched Minecraft version. Standard library only."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import urllib.request

ROOT = Path(__file__).resolve().parent
VERSION = "26.3-bedrock-vfp-movefix8"
META_URL = "https://piston-meta.mojang.com/v1/packages/d435b2abfa93b5c4170d29db9c1b1b07d82d4e51/26.3.json"
META_SHA1 = "d435b2abfa93b5c4170d29db9c1b1b07d82d4e51"
CLIENT_SHA1 = "e877b6a07acd633fb3bb475002175cec036e7b87"


def digest(path, algo="sha256"):
    h = hashlib.new(algo)
    with open(path, "rb") as f:
        for data in iter(lambda: f.read(1024 * 1024), b""): h.update(data)
    return h.hexdigest()


def download(url, path, expected, algo="sha1"):
    with urllib.request.urlopen(url, timeout=120) as src, open(path, "wb") as out:
        shutil.copyfileobj(src, out)
    if digest(path, algo) != expected:
        path.unlink(missing_ok=True)
        raise RuntimeError("Download checksum mismatch: " + path.name)


def install(minecraft_dir, java, original=None):
    prebuilt = ROOT / "prebuilt"
    manifest = json.loads((prebuilt / "manifest.json").read_text(encoding="utf-8"))
    for name, expected in manifest["files"].items():
        if digest(prebuilt / name) != expected: raise RuntimeError("Installation file checksum mismatch: " + name)
    result = subprocess.run([java, "-version"], capture_output=True, text=True)
    if result.returncode: raise RuntimeError("Java is not available: " + java)
    import re
    match = re.search(r'version "(\d+)', result.stderr + result.stdout)
    if not match or int(match.group(1)) < 25: raise RuntimeError("Minecraft 26.3 requires Java 25 or newer. Use --java /path/to/java")
    versions = minecraft_dir.expanduser().resolve() / "versions"
    versions.mkdir(parents=True, exist_ok=True)
    destination = versions / VERSION
    if destination.exists(): raise RuntimeError("Version already exists; choose another game directory or remove that version first: " + str(destination))
    with tempfile.TemporaryDirectory(prefix="bedrock-install-", dir=versions) as temp:
        work = Path(temp)
        metadata = work / "26.3.json"
        download(META_URL, metadata, META_SHA1)
        info = json.loads(metadata.read_text(encoding="utf-8"))
        client = original or versions / "26.3" / "26.3.jar"
        if client.is_file():
            if digest(client, "sha1") != CLIENT_SHA1:
                raise RuntimeError("Existing 26.3 JAR is modified. Supply an original with --client-jar, or use a separate game directory.")
        else:
            client = work / "client.jar"
            print("Downloading official 26.3 client…", flush=True)
            download(info["downloads"]["client"]["url"], client, CLIENT_SHA1)
        output = work / VERSION
        output.mkdir()
        subprocess.run([java, "-jar", str(prebuilt / "patcher.jar"), str(client), str(prebuilt / "payload.zip"), str(output / (VERSION + ".jar"))], check=True)
        # Full version metadata works without inheriting another local installation.
        # No original download URL is attached to the patched JAR.
        info["id"] = VERSION
        info["jar"] = VERSION
        info.pop("downloads", None)
        info["type"] = "release"
        (output / (VERSION + ".json")).write_text(json.dumps(info, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        shutil.copy2(ROOT / "README-zh.md", output / "BEDROCK-README.md")
        output.rename(destination)
    print("Installed: " + str(destination))
    print("Refresh your launcher, select " + VERSION + ", then Multiplayer → ViaFabricPlus")
    return destination


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="Install the embedded Bedrock client as a separate Minecraft 26.3 version")
    parser.add_argument("--minecraft-dir", required=True, type=Path, help="Game directory containing versions/")
    parser.add_argument("--java", default="java", help="Java 25+ executable, not the Java installation directory")
    parser.add_argument("--client-jar", type=Path, help="Optional original official Minecraft 26.3 client JAR")
    args = parser.parse_args()
    try: install(args.minecraft_dir, args.java, args.client_jar)
    except Exception as error:
        parser.exit(1, "Installation failed: " + str(error) + "\n")
