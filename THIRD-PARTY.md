# Source and licenses

Original contributions by Nioney1277 are available under the MIT license in `LICENSE`. This grant does not relicense third-party code.

The adapted ViaFabricPlus UI (`src/client/embedded/bedrock/ui/` and the login-flow adaptation in `BedrockAccount.java`) retains GPL-3.0-or-later and its original copyright notices. The embedded ViaProxy/ViaBedrock runtime and its modifications retain the upstream license requirements. The integrated distribution must comply with these GPL terms; it is not an MIT-only distribution. GPL text is included in `licenses/Project-GPL-3.0.txt` and `licenses/ViaFabricPlus-GPL-3.0.txt`.

Adapted Navro portions retain their MIT notice and license as specified below.
Minecraft remains governed by its own terms and is obtained separately by the installer.

## Fixed upstream build

- Project: ViaVersion/ViaProxy, https://github.com/ViaVersion/ViaProxy
- Version: 3.5.0-SNAPSHOT, Jenkins build 2063
- Source revision: `1d3040a` (the full revision can be resolved through the repository)
- Source tree: https://github.com/ViaVersion/ViaProxy/tree/1d3040a
- Source JAR: https://build.lenni0451.net/job/ViaProxy/2063/artifact/build/libs/ViaProxy-3.5.0-SNAPSHOT-sources.jar
- Binary: https://build.lenni0451.net/job/ViaProxy/2063/artifact/build/libs/ViaProxy-3.5.0-SNAPSHOT.jar
- SHA-256: `c57cf566f5036b446971f6ed5852449d74cd26618193abd0c5bf6962871db945`
- License: GPL-3.0-or-later

This artifact includes ViaBedrock (https://github.com/ViaVersionAddons/ViaBedrock), ViaVersion, ViaBackwards, MinecraftAuth, NetMinecraft, MCPing, ClassTransform, Netty, libdatachannel-java and their dependencies. Upstream build files identify the exact dependency coordinates and repositories. Upstream license resources are retained inside the embedded translator JAR, including LICENSE_ViaProxy, LICENSE_ViaBedrock and the bundled dependency notices.

## Local modifications to upstream

`src/tools/embedded/bedrock/tools/PrepareRuntime.java` applies the compatibility transformations supplied by the pinned upstream itself at build time, including the subsequently registered anonymous helper transformations. It preserves resource directories and replaces the translator's Log4j configuration with a console-only configuration. It also includes the new RuntimeMain classes.

`src/runtime/` supplies initialization for an embedded host, device-code authentication and the single-client loopback lifecycle. It does not invoke the standalone ViaProxy main method, install its console hooks, attach an agent, start a separate process or run its external GUI.

`src/tools/embedded/bedrock/tools/PatchClient.java` inserts a button at the end of Minecraft 26.3's multiplayer screen initialization, and packages the new client classes plus the embedded translator in a copy of the official game JAR. The full added source and rebuilding scripts are included.

The MoveFix build also inserts guarded hooks in LivingEntity travel, jumping and velocity cleanup, LocalPlayer input processing, ConnectScreen connection selection, and Minecraft disconnect/close. The vanilla method bodies remain available as the disabled or unsupported-state path.

Revision 2 adds guarded Entity collision, collision flag comparison and restitution hooks, SlimeBlock/HoneyBlock effects, and a ClientPacketListener callback after applying authoritative player position packets. Revision 3 replaces ordinary block inputs with the pinned native shape table and neighbour rules; dynamic pistons, animated shulker boxes and unknown custom blocks retain per-cell Java shape fallback.

LocalPlayer position reporting publishes bounded in-process motion frames when MoveFix is selected. PrepareRuntime also inserts one MotionWire call at the `PLAYER_AUTH_INPUT` velocity write in the pinned ViaBedrock `ClientPlayerPackets` handler. Matching frames supply the actual post-simulation velocity; empty, expired, mismatched or unsupported frames preserve the upstream estimate. The patch fails the build if the expected handler layout is absent.

Revision 2 also preserves the server correction velocity read by that upstream handler, but publishes it only on the validated player-correction branch before writing the Java position packet. The local callback consumes a recent, matching correction and discards old outgoing frames. This does not implement tick-history rollback and replay.

## Navro movement reference

- Project: https://github.com/Nioney1277/Navro
- Exact revision: `a1cd1cd955cbb8ae236198ac4a174c9404282dab`
- License: MIT, Copyright (c) 2026 Nioney1277; included in `licenses/Navro-MIT.txt`.
- `ClientFloatMath.java` is adapted from Navro's numerical helper with its package changed.
- `BedrockMotion.java` adapts modern ground/air acceleration, input rotation, sprint-jump trigonometry and basic fluid finalization from Navro's prediction physics.
- `MoveFixHooks.java` supplies an independent adapter to the Java 26.3 local player; it does not embed Navro's anticheat proxy, checks, punishments or complete collision/prediction engine.
- `collision/` adapts Navro's Vec3, Box, Direction, ClipCollideResult and SweptMovement numerical code; Cloudburst-specific Vec3 interchange methods are omitted. CollisionResolver adapts the modern sequential auto-step method.
- `SpecialMotion.java` adapts modern climb clamping, slime/honey behavior, restitution thresholds and bounce gravity compensation from Navro's environment helpers.

For the independent numerical comparison, check out that revision and run:

```sh
git clone https://github.com/Nioney1277/Navro.git
git -C Navro checkout a1cd1cd955cbb8ae236198ac4a174c9404282dab
python compare_navro.py --java-home "/path/to/jdk25" --navro-source "/path/to/Navro" --client-classes "/path/to/build/client"
```

The comparison compiles original Navro numerical helpers as the oracle. To avoid pulling the proxy/world graph into pure numerical tests, it also extracts the original modern step and special-motion method bodies unchanged into small test classes. Type-only fixtures satisfy unused Cloudburst interoperability signatures and unused imports; Vector3i supplies only integer coordinate storage/accessors. The fixtures do not implement motion/collision algorithms. Movement integration and BE world collision fidelity require separate tests.

To obtain the upstream source tree and its build configuration:

```sh
git clone https://github.com/ViaVersion/ViaProxy.git
git -C ViaProxy checkout 1d3040a
```

The names ViaVersion, ViaBedrock, ViaProxy, Minecraft and Microsoft identify their respective projects and owners. This experimental integration is independent of those projects.

## Native block data and block motion (revision 3)

`prepare_shapes.py` converts four files from the exact Navro revision above: `palette/runtime_block_states_2225.dat`, `geyser-collisions.bin`, `bedrock-collisions-2225.bin.gz`, and `fluid-blocks-2225.bin.gz`. Input SHA-256 values are enforced in that script. The generated table keeps state names/properties instead of assuming that server runtime IDs equal Navro IDs. NativeShapes matches ViaBedrock's decoded palette for sequential and hashed server IDs.

`nativeworld/DynamicCollision.java` and `PlantCollision.java` adapt Navro's neighbour and positional shape algorithms. The runtime Box/Vec3/Direction helpers are namespace copies of the numerical types already credited above. Dynamic piston branches are intentionally excluded and request per-cell Java fallback. `BlockMotion.java` adapts modern scaffold, powder snow, web, berry, bubble and sticky effects from Navro's environment helpers and NavroBlockState.

The source table `geyser-collisions.bin` is attributed by Navro to GeyserMC. Its MIT notice is included in `licenses/Geyser-MIT.txt`. Navro's MIT notice remains in `licenses/Navro-MIT.txt`. Tables are reference implementation data, not a promise of complete native engine behaviour.

## ViaFabricPlus interface port (revision 5)

- ViaFabricPlus source: https://github.com/ViaVersion/ViaFabricPlus/tree/5880ff386a83a075c6d4eacc6fe469daef686ba6
- ViaFabricPlus Bedrock source: https://github.com/florianreuth/viafabricplus-bedrock/tree/34251db3aa05eb106982dfa6a4b39dfb61bac6c1
- License: GPL-3.0-or-later; original author notices remain in the adapted files. License text: `licenses/ViaFabricPlus-GPL-3.0.txt`.
- The screen base, tab bar, searchable tab lists and list entry renderer were ported into `embedded.bedrock.ui.base` from ViaFabricPlus. Packages and nullability annotations were adapted; vanilla 26.3 tab dimensions replace the Fabric access-widened constants.
- ProtocolScreen / ProtocolSlot adapt ViaFabricPlus's protocol selection and favorite controls. They display only this client's supported Java 26.3 and Bedrock 1.26.60 protocols; the port does not add the rest of ViaFabricPlus's translation or server-browser features.
- BooleanListEntry retains the upstream settings renderer with the value source rebound to ClientSettings. ActionListEntry and the browser/confirmation login flow adapt ViaFabricPlus Bedrock's account UI; authentication stays in the embedded runtime.
- StepHeight selects Navro Collider's ordinary-player `0.5625F` value for a validated Bedrock session. Java sessions retain their Java max-step attribute. Revision 6 adds separately adapted boat and horse movement paths.
- This is an adapted interface in an independent integration, not an official ViaFabricPlus distribution.


## Local Navro special motion reference (revision 6)

- Local reference: `Navro-publish-work-20261205b`, revision `88715c790f234dc981b0bd37250806e0f404bf80`.
- GlidingMotion, RiptideMotion, FluidMotion and VehicleMotion adapt the modern GlidingMovement, RiptidePhysics, FluidPrediction and VehiclePhysics numerical paths. Copyright (c) 2026 Nioney1277, MIT (`licenses/Navro-MIT.txt`).
- MoveFixHooks, GlidingBoost and VehicleHooks bind these primitives to local Java player, rocket, boat and horse state. They do not embed the proxy, anticheat or native entity metadata state machine.
- `compare_special.py` compiles original local Navro numerical methods as an independent oracle. Unused legacy/interoperability branches have type fixtures; tested arithmetic comes from the original files.

```sh
python compare_special.py --java-home /path/to/jdk25 --navro-source /path/to/Navro-publish-work-20261205b --client-classes /path/to/build/client --work-dir /path/to/checks
```


## Local entity crowding filter (revision 7)

`EntityPushHooks` is a local adapter. PatchClient redirects only the two velocity calls inside `Entity.push(Entity)`; the primitive `push(double,double,double)` method and attack/explosion/server-velocity paths are unchanged. The local player's active MoveFix setting controls the filter in either protocol mode.
