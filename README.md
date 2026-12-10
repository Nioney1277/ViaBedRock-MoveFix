# ViaBedRock-MoveFix

[![License](https://img.shields.io/github/license/Nioney1277/ViaBedRock-MoveFix?style=flat-square)](LICENSE)

ViaBedRock-MoveFix is a free and open-source experimental Minecraft Java client integration with Bedrock connectivity and movement physics.
It connects Java 26.3 to Bedrock 1.26.60 through an embedded translator and adapts movement calculations from [Navro](https://github.com/Nioney1277/Navro).

## Features

- Java TCP and Bedrock NetherNet protocol selection
- Shared server list and direct connection, including manually entered LAN addresses
- Optional Bedrock movement physics in Java and Bedrock sessions
- Player collision, stepping, fluids, gliding, fireworks, riptide, boats and horses
- Local player entity-push filtering while MoveFix is enabled
- Ordinary Bedrock skins and capes, including slim arms and HD textures
- Launcher-compatible custom versions without Fabric, Forge or a separate proxy process

## Getting started

Install **JDK 25** and **Python 3.10 or later**, then build the source and generate a launcher version:

```sh
git clone https://github.com/Nioney1277/ViaBedRock-MoveFix.git
cd ViaBedRock-MoveFix
python3 build.py --java-home /path/to/jdk-25
python3 install.py --minecraft-dir "$HOME/.minecraft" --java /path/to/jdk-25/bin/java
```

```powershell
# Windows: replace the game and JDK paths with your own.
git clone https://github.com/Nioney1277/ViaBedRock-MoveFix.git
cd ViaBedRock-MoveFix
py build.py --java-home "C:\Java\jdk-25"
py install.py --minecraft-dir "D:\Minecraft\.minecraft" --java "C:\Java\jdk-25\bin\java.exe"
```

The generated version uses the standard `.minecraft/versions/` layout and works with launchers such as PCL2 and HMCL that support custom versions and Java 25. Refresh your launcher and select `26.3-bedrock-vfp-movefix8`.
The build generates the patcher and translator locally. The installer downloads the official client from Mojang when needed and creates a separate version. This repository contains source and required reference data, without client JARs or prebuilt downloads.

Open **Multiplayer → ViaFabricPlus** to choose Java or Bedrock. Both modes use the normal server list and direct connection screen. Sign in through **Bedrock account** before joining a Bedrock server.

Java connections use TCP, with port `25565` by default. Bedrock connections use NetherNet, with port `19132` by default; the target server must support this transport. Older RakNet-only servers and automatic LAN discovery are not supported.

## Configuration

Settings are stored in the active game directory under `bedrock-embedded/`.

| Setting | Location |
| --- | --- |
| Java or Bedrock protocol | Multiplayer → ViaFabricPlus |
| BedRock MoveFix | ViaFabricPlus → Settings → General |
| Microsoft / Xbox account | ViaFabricPlus → Bedrock account |
| Server addresses | Normal multiplayer server list |

MoveFix is disabled by default and can be enabled in either protocol. Bedrock skins and capes are enabled automatically and do not depend on MoveFix.

This is an experimental integration, not a complete reproduction of the native Bedrock engine. Server corrections and some world and entity states still depend on Java and ViaBedrock. Skin support covers server-provided ordinary textures; persona models, custom 3D geometry and Microsoft wardrobe synchronization are not supported.

See [the detailed guide](README-zh.md) and [validation notes](VALIDATION.md) for supported behavior and testing limits. Windows launcher startup, rendered skins and live server gameplay have not been verified on a Windows machine.

## Building

Install **JDK 25** and **Python 3.10 or later**, then run:

```sh
python3 build.py --java-home /path/to/jdk-25
```

The build downloads the pinned translator and Minecraft dependencies, then writes the installer payload to `prebuilt/`. Run `install.py` to generate a launcher version locally.

## Credits

- [Nioney1277](https://github.com/Nioney1277)
- [Navro](https://github.com/Nioney1277/Navro) — movement and collision reference
- [ViaProxy](https://github.com/ViaVersion/ViaProxy) and [ViaBedrock](https://github.com/ViaVersionAddons/ViaBedrock) — embedded protocol translation
- [ViaFabricPlus](https://github.com/ViaVersion/ViaFabricPlus) and [ViaFabricPlus Bedrock](https://github.com/florianreuth/viafabricplus-bedrock) — adapted interface
- [Geyser](https://github.com/GeyserMC/Geyser) — referenced collision data

## License

Original contributions are available under [MIT](LICENSE). Adapted UI code and the embedded translator retain their GPL licenses; the integrated distribution is not MIT-only. See [third-party notices](THIRD-PARTY.md) for the license scope and upstream sources.
