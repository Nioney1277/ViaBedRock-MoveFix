package embedded.bedrock.tools;

import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.jar.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

public final class PatchClient {
    private static final String EXPECTED = "e877b6a07acd633fb3bb475002175cec036e7b87";
    public static void main(String[] args) throws Exception {
        if (args.length != 3) throw new IllegalArgumentException("Usage: patcher.jar original.jar payload.zip output.jar");
        Path input = Path.of(args[0]), payload = Path.of(args[1]), output = Path.of(args[2]);
        if (input.toAbsolutePath().normalize().equals(output.toAbsolutePath().normalize()))
            throw new IllegalArgumentException("Output must differ from original");
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(Files.readAllBytes(input)));
        if (!EXPECTED.equals(hash)) throw new IllegalArgumentException("Expected unmodified official 26.3 client, SHA-1 " + EXPECTED + "; got " + hash);
        Path temp = Files.createTempFile(output.toAbsolutePath().getParent(), "bedrock-client-", ".tmp");
        Set<String> patched = new HashSet<>();
        try (var original = new JarFile(input.toFile()); var additions = new JarFile(payload.toFile());
             var out = new JarOutputStream(Files.newOutputStream(temp))) {
            Set<String> names = new HashSet<>();
            for (JarEntry e : Collections.list(original.entries())) {
                String n = e.getName();
                if (e.isDirectory()) { out.putNextEntry(new JarEntry(n)); out.closeEntry(); names.add(n); continue; }
                if (n.matches("META-INF/[^/]+\\.(SF|RSA|DSA)") || n.equals("META-INF/INDEX.LIST")) continue;
                byte[] data = original.getInputStream(e).readAllBytes();
                if (n.equals("net/minecraft/client/gui/screens/multiplayer/JoinMultiplayerScreen.class")) {
                    data = patch(data); patched.add("multiplayer");
                }
                if (n.equals("net/minecraft/world/entity/LivingEntity.class")) { data = patchPhysics(data); patched.add("physics"); }
                if (n.equals("net/minecraft/client/player/LocalPlayer.class")) { data = patchInput(data); patched.add("input"); }
                if (n.equals("net/minecraft/client/gui/screens/ConnectScreen.class")) { data = patchConnect(data); patched.add("connect"); }
                if (n.equals("net/minecraft/client/Minecraft.class")) { data = patchSkinTick(patchDisconnect(data)); patched.add("disconnect"); }
                if (n.equals("net/minecraft/world/entity/Entity.class")) { data = patchCollision(data); patched.add("collision"); }
                if (n.equals("net/minecraft/world/level/block/SlimeBlock.class")) { data = patchBlockEffect(data,false); patched.add("slime"); }
                if (n.equals("net/minecraft/world/level/block/HoneyBlock.class")) { data = patchBlockEffect(data,true); patched.add("honey"); }
                if (n.equals("net/minecraft/client/multiplayer/ClientPacketListener.class")) { data = patchCorrection(data); patched.add("correction"); }
                if (n.equals("net/minecraft/client/multiplayer/ServerStatusPinger.class")) { data = patchStatusPinger(data); patched.add("server-pings"); }
                if (n.equals("net/minecraft/world/entity/player/Player.class")) { data=patchPlayer(data); patched.add("player-travel"); }
                if (n.equals("net/minecraft/world/entity/projectile/FireworkRocketEntity.class")) { data=patchFirework(data); patched.add("firework"); }
                if (n.equals("net/minecraft/world/item/TridentItem.class")) { data=patchTrident(data); patched.add("riptide"); }
                if (n.equals("net/minecraft/world/entity/vehicle/boat/AbstractBoat.class")) { data=patchBoat(data); patched.add("boat"); }
                if (n.equals("net/minecraft/world/entity/animal/equine/AbstractHorse.class")) { data=patchHorse(data); patched.add("horse"); }
                if (n.equals("net/minecraft/client/multiplayer/PlayerInfo.class")) { data=patchSkin(data,true); patched.add("player-info-skin"); }
                if (n.equals("net/minecraft/client/player/AbstractClientPlayer.class")) { data=patchSkin(data,false); patched.add("player-entity-skin"); }
                if (n.equals("META-INF/MANIFEST.MF")) data = "Manifest-Version: 1.0\r\n\r\n".getBytes(java.nio.charset.StandardCharsets.UTF_8);
                out.putNextEntry(new JarEntry(n)); out.write(data); out.closeEntry(); names.add(n);
            }
            for (JarEntry e : Collections.list(additions.entries())) {
                if (e.isDirectory()) continue;
                if (!names.add(e.getName())) throw new IllegalStateException("Duplicate payload entry: " + e.getName());
                out.putNextEntry(new JarEntry(e.getName())); additions.getInputStream(e).transferTo(out); out.closeEntry();
            }
        } catch (Exception e) { Files.deleteIfExists(temp); throw e; }
        if (patched.size() != 17) { Files.deleteIfExists(temp); throw new IllegalStateException("Missing client hook targets: " + patched); }
        Files.move(temp, output, StandardCopyOption.REPLACE_EXISTING);
        System.out.println("Patched 26.3 client: " + output);
    }

    private static byte[] patch(byte[] bytes) {
        ClassNode c = new ClassNode(); new ClassReader(bytes).accept(c, 0);
        int count = 0;
        for (MethodNode method : c.methods) {
            if (!method.name.equals("init") || !method.desc.equals("()V")) continue;
            for (AbstractInsnNode i : method.instructions.toArray()) if (i.getOpcode() == Opcodes.RETURN) {
                InsnList code = new InsnList();
                for (String hook : new String[]{"button"}) {
                    code.add(new VarInsnNode(Opcodes.ALOAD, 0));
                    code.add(new VarInsnNode(Opcodes.ALOAD, 0));
                    code.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "embedded/bedrock/ClientHooks", hook,
                        "(Lnet/minecraft/client/gui/screens/Screen;)Lnet/minecraft/client/gui/components/Button;", false));
                    code.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, c.name, "addRenderableWidget",
                        "(Lnet/minecraft/client/gui/components/events/GuiEventListener;)Lnet/minecraft/client/gui/components/events/GuiEventListener;", false));
                    code.add(new InsnNode(Opcodes.POP));
                }
                method.instructions.insertBefore(i, code); count++;
            }
        }
        if (count != 1) throw new IllegalStateException("Unexpected 26.3 multiplayer init structure: " + count);
        // Existing control flow and frames are retained; the inserted sequence leaves the stack unchanged.
        ClassWriter out = new ClassWriter(ClassWriter.COMPUTE_MAXS); c.accept(out); return out.toByteArray();
    }

    private static final String HOOKS = "embedded/bedrock/MoveFixHooks";
    private static final String ENTITY = "net/minecraft/world/entity/LivingEntity";
    private static final String VEC = "net/minecraft/world/phys/Vec3";
    private static ClassNode read(byte[] bytes) { ClassNode c = new ClassNode(); new ClassReader(bytes).accept(c, 0); return c; }
    private static byte[] write(ClassNode c) { ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS); c.accept(w); return w.toByteArray(); }

    private static void booleanGuard(MethodNode method, String name, boolean input) {
        InsnList code = new InsnList(); LabelNode vanilla = new LabelNode();
        code.add(new VarInsnNode(Opcodes.ALOAD, 0));
        if (input) code.add(new VarInsnNode(Opcodes.ALOAD, 1));
        code.add(new MethodInsnNode(Opcodes.INVOKESTATIC, HOOKS, name, "(L" + ENTITY + ";" + (input ? "L" + VEC + ";" : "") + ")Z", false));
        code.add(new JumpInsnNode(Opcodes.IFEQ, vanilla)); code.add(new InsnNode(Opcodes.RETURN));
        code.add(vanilla); code.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
        method.instructions.insert(code);
    }
    private static byte[] patchPhysics(byte[] bytes) {
        ClassNode c = read(bytes); int travel = 0, jump = 0, clean = 0, delay = 0, liquid=0;
        for (MethodNode m : c.methods) {
            if (m.name.equals("travel") && m.desc.equals("(L" + VEC + ";)V")) { booleanGuard(m, "travel", true); travel++; }
            if (m.name.equals("jumpFromGround") && m.desc.equals("()V")) { booleanGuard(m, "jump", false); jump++; }
            if (m.name.equals("jumpInLiquid")) { booleanGuard(m,"liquidJump",false); liquid++; }
            if (m.name.equals("aiStep") && m.desc.equals("()V")) {
                for (AbstractInsnNode n : m.instructions.toArray()) {
                    if (n instanceof MethodInsnNode call && call.name.equals("setDeltaMovement") && call.desc.equals("(DDD)V")) {
                        m.instructions.set(call, new MethodInsnNode(Opcodes.INVOKESTATIC, HOOKS, "cleanVelocity", "(L" + ENTITY + ";DDD)V", false)); clean++;
                    }
                    if (n instanceof FieldInsnNode field && field.getOpcode() == Opcodes.PUTFIELD && field.name.equals("noJumpDelay")) {
                        InsnList code = new InsnList(); code.add(new VarInsnNode(Opcodes.ALOAD, 0));
                        code.add(new MethodInsnNode(Opcodes.INVOKESTATIC, HOOKS, "jumpDelay", "(IL" + ENTITY + ";)I", false));
                        m.instructions.insertBefore(n, code); delay++;
                    }
                }
            }
        }
        if (travel != 1 || jump != 1 || clean != 1 || delay < 1 || liquid != 1) throw new IllegalStateException("Unexpected physics hook counts: " + travel + "," + jump + "," + clean + "," + delay);
        return write(c);
    }
    private static byte[] patchInput(byte[] bytes) {
        ClassNode c = read(bytes); int count = 0, position = 0;
        String vec2 = "net/minecraft/world/phys/Vec2";
        for (MethodNode m : c.methods) if (m.name.equals("modifyInput") && m.desc.equals("(L" + vec2 + ";)L" + vec2 + ";")) {
            InsnList code = new InsnList(); LabelNode vanilla = new LabelNode();
            code.add(new VarInsnNode(Opcodes.ALOAD, 0)); code.add(new VarInsnNode(Opcodes.ALOAD, 1));
            code.add(new MethodInsnNode(Opcodes.INVOKESTATIC, HOOKS, "input", "(Lnet/minecraft/client/player/LocalPlayer;L" + vec2 + ";)L" + vec2 + ";", false));
            code.add(new InsnNode(Opcodes.DUP)); code.add(new JumpInsnNode(Opcodes.IFNULL, vanilla));
            code.add(new InsnNode(Opcodes.ARETURN)); code.add(vanilla);
            code.add(new FrameNode(Opcodes.F_SAME1, 0, null, 1, new Object[]{vec2})); code.add(new InsnNode(Opcodes.POP));
            m.instructions.insert(code); count++;
        }
        for (MethodNode m : c.methods) if (m.name.equals("sendPosition") && m.desc.equals("()V")) {
            InsnList code=new InsnList();
            code.add(new VarInsnNode(Opcodes.ALOAD,0));
            code.add(new VarInsnNode(Opcodes.ALOAD,0));
            code.add(new FieldInsnNode(Opcodes.GETFIELD,c.name,"positionReminder","I"));
            code.add(new VarInsnNode(Opcodes.ALOAD,0));
            code.add(new MethodInsnNode(Opcodes.INVOKESTATIC,HOOKS,"positionReminder","(ILnet/minecraft/client/player/LocalPlayer;)I",false));
            code.add(new FieldInsnNode(Opcodes.PUTFIELD,c.name,"positionReminder","I"));
            m.instructions.insert(code); position++;
        }
        if (count != 1 || position != 1) throw new IllegalStateException("Input/position hook missing");
        return write(c);
    }
    private static byte[] patchConnect(byte[] bytes) {
        ClassNode c = read(bytes); int count = 0, route = 0;
        String signature = "(Lnet/minecraft/client/gui/screens/Screen;Lnet/minecraft/client/Minecraft;Lnet/minecraft/client/multiplayer/resolver/ServerAddress;Lnet/minecraft/client/multiplayer/ServerData;ZLnet/minecraft/client/multiplayer/TransferState;)";
        for (MethodNode m : c.methods) if (m.name.equals("startConnecting") && m.desc.equals(signature + "V")) {
            InsnList code = new InsnList(); LabelNode vanilla = new LabelNode();
            for (int i = 0; i < 6; i++) code.add(new VarInsnNode(i == 4 ? Opcodes.ILOAD : Opcodes.ALOAD, i));
            code.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "embedded/bedrock/ClientConnections", "route", signature + "Z", false));
            code.add(new JumpInsnNode(Opcodes.IFEQ, vanilla)); code.add(new InsnNode(Opcodes.RETURN));
            code.add(vanilla); code.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
            m.instructions.insert(code); route++;
        }
        for (MethodNode m : c.methods) if (m.name.equals("connect") && m.desc.startsWith("(Lnet/minecraft/client/Minecraft;Lnet/minecraft/client/multiplayer/resolver/ServerAddress;")) {
            InsnList code = new InsnList(); code.add(new VarInsnNode(Opcodes.ALOAD, 2));
            code.add(new MethodInsnNode(Opcodes.INVOKESTATIC, HOOKS, "connecting", "(Lnet/minecraft/client/multiplayer/resolver/ServerAddress;)V", false));
            m.instructions.insert(code); count++;
        }
        if (count != 1 || route != 1) throw new IllegalStateException("Connection routing hook missing");
        return write(c);
    }
    private static byte[] patchStatusPinger(byte[] bytes) {
        ClassNode c = read(bytes); int ping = 0, clear = 0;
        for (MethodNode m : c.methods) {
            if (m.name.equals("pingServer") && m.desc.equals("(Lnet/minecraft/client/multiplayer/ServerData;Ljava/lang/Runnable;Ljava/lang/Runnable;Lnet/minecraft/server/network/EventLoopGroupHolder;)V")) {
                InsnList code = new InsnList(); LabelNode vanilla = new LabelNode();
                code.add(new VarInsnNode(Opcodes.ALOAD, 1)); code.add(new VarInsnNode(Opcodes.ALOAD, 2)); code.add(new VarInsnNode(Opcodes.ALOAD, 3));
                code.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "embedded/bedrock/ServerPings", "ping", "(Lnet/minecraft/client/multiplayer/ServerData;Ljava/lang/Runnable;Ljava/lang/Runnable;)Z", false));
                code.add(new JumpInsnNode(Opcodes.IFEQ, vanilla)); code.add(new InsnNode(Opcodes.RETURN));
                code.add(vanilla); code.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
                m.instructions.insert(code); ping++;
            }
            if (m.name.equals("removeAll") && m.desc.equals("()V")) {
                m.instructions.insert(new MethodInsnNode(Opcodes.INVOKESTATIC, "embedded/bedrock/ServerPings", "invalidate", "()V", false)); clear++;
            }
        }
        if (ping != 1 || clear != 1) throw new IllegalStateException("Server status hooks missing");
        return write(c);
    }
    private static final String SKINS="embedded/bedrock/skin/BedrockSkins";
    private static byte[] patchSkinTick(byte[] bytes) {
        ClassNode c=read(bytes);int count=0;
        for(MethodNode m:c.methods) if(m.name.equals("tick")&&m.desc.equals("()V")) {
            m.instructions.insert(new MethodInsnNode(Opcodes.INVOKESTATIC,SKINS,"tick","()V",false));count++;
        }
        if(count!=1) throw new IllegalStateException("Client skin tick hook missing");
        return write(c);
    }
    private static byte[] patchSkin(byte[] bytes,boolean info) {
        ClassNode c=read(bytes);int count=0;
        String skin="net/minecraft/world/entity/player/PlayerSkin";
        for(MethodNode m:c.methods) if(m.name.equals("getSkin")&&m.desc.equals("()L"+skin+";")) {
            InsnList code=new InsnList();LabelNode vanilla=new LabelNode();
            code.add(new VarInsnNode(Opcodes.ALOAD,0));
            if(info) {
                code.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL,c.name,"getProfile","()Lcom/mojang/authlib/GameProfile;",false));
                code.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL,"com/mojang/authlib/GameProfile","id","()Ljava/util/UUID;",false));
            } else code.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL,c.name,"getUUID","()Ljava/util/UUID;",false));
            code.add(new MethodInsnNode(Opcodes.INVOKESTATIC,SKINS,"skin","(Ljava/util/UUID;)L"+skin+";",false));
            code.add(new InsnNode(Opcodes.DUP));code.add(new JumpInsnNode(Opcodes.IFNULL,vanilla));code.add(new InsnNode(Opcodes.ARETURN));
            code.add(vanilla);code.add(new FrameNode(Opcodes.F_SAME1,0,null,1,new Object[]{skin}));code.add(new InsnNode(Opcodes.POP));
            m.instructions.insert(code);count++;
        }
        if(count!=1) throw new IllegalStateException("Player skin hook missing: "+c.name);
        return write(c);
    }
    private static byte[] patchDisconnect(byte[] bytes) {
        ClassNode c = read(bytes); int count = 0;
        for (MethodNode m : c.methods) if (m.name.equals("disconnect") || m.name.equals("close")) {
            m.instructions.insert(new MethodInsnNode(Opcodes.INVOKESTATIC, HOOKS, "disconnected", "()V", false)); count++;
        }
        if (count != 3) throw new IllegalStateException("Unexpected disconnect hook count: " + count);
        return write(c);
    }
    private static final String COLLISION="embedded/bedrock/CollisionHooks";
    private static byte[] patchCollision(byte[] bytes) {
        ClassNode c=read(bytes); int collide=0,restitution=0,equality=0,stuck=0,bubbles=0,clearStuck=0,speedFactor=0,entityPush=0;
        for(MethodNode m:c.methods) {
            if(m.name.equals("push") && m.desc.equals("(Lnet/minecraft/world/entity/Entity;)V")) {
                for(AbstractInsnNode n:m.instructions.toArray()) if(n instanceof MethodInsnNode call
                        && call.getOpcode()==Opcodes.INVOKEVIRTUAL && call.name.equals("push") && call.desc.equals("(DDD)V")) {
                    m.instructions.set(n,new MethodInsnNode(Opcodes.INVOKESTATIC,"embedded/bedrock/EntityPushHooks","push",
                            "(Lnet/minecraft/world/entity/Entity;DDD)V",false));entityPush++;
                }
            }
            if(m.name.equals("move") && m.desc.equals("(Lnet/minecraft/world/entity/MoverType;L"+VEC+";)V")) {
                InsnList code=new InsnList();code.add(new VarInsnNode(Opcodes.ALOAD,0));code.add(new VarInsnNode(Opcodes.ALOAD,0));
                code.add(new FieldInsnNode(Opcodes.GETFIELD,c.name,"stuckSpeedMultiplier","L"+VEC+";"));code.add(new VarInsnNode(Opcodes.ALOAD,0));
                code.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"embedded/bedrock/BlockMotion","vanillaStuck","(L"+VEC+";Lnet/minecraft/world/entity/Entity;)L"+VEC+";",false));
                code.add(new FieldInsnNode(Opcodes.PUTFIELD,c.name,"stuckSpeedMultiplier","L"+VEC+";"));m.instructions.insert(code);clearStuck++;
                for(AbstractInsnNode n:m.instructions.toArray()) if(n instanceof MethodInsnNode call && call.owner.equals("net/minecraft/util/Mth") && call.name.equals("equal") && call.desc.equals("(DD)Z")) {
                    m.instructions.insertBefore(n,new VarInsnNode(Opcodes.ALOAD,0));
                    m.instructions.set(n,new MethodInsnNode(Opcodes.INVOKESTATIC,COLLISION,"equal","(DDLnet/minecraft/world/entity/Entity;)Z",false));equality++;
                }
                for(AbstractInsnNode n:m.instructions.toArray()) if(n instanceof MethodInsnNode call && call.name.equals("getBlockSpeedFactor") && call.desc.equals("()F")) {
                    InsnList hook=new InsnList();hook.add(new VarInsnNode(Opcodes.ALOAD,0));
                    hook.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"embedded/bedrock/BlockMotion","vanillaSpeedFactor","(FLnet/minecraft/world/entity/Entity;)F",false));
                    m.instructions.insert(n,hook);speedFactor++;
                }
            }
            if(m.name.equals("makeStuckInBlock") && m.desc.equals("(Lnet/minecraft/world/level/block/state/BlockState;L"+VEC+";)V")) {
                InsnList code=new InsnList();LabelNode vanilla=new LabelNode();code.add(new VarInsnNode(Opcodes.ALOAD,0));
                code.add(new VarInsnNode(Opcodes.ALOAD,1));code.add(new VarInsnNode(Opcodes.ALOAD,2));
                code.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"embedded/bedrock/BlockMotion","stuck","(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/level/block/state/BlockState;L"+VEC+";)Z",false));
                code.add(new JumpInsnNode(Opcodes.IFEQ,vanilla));code.add(new InsnNode(Opcodes.RETURN));code.add(vanilla);code.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));m.instructions.insert(code);stuck++;
            }
            if(m.name.equals("onInsideBubbleColumn") && m.desc.equals("(Z)V") || m.name.equals("onAboveBubbleColumn") && m.desc.equals("(ZLnet/minecraft/core/BlockPos;)V")) {
                InsnList code=new InsnList();LabelNode vanilla=new LabelNode();code.add(new VarInsnNode(Opcodes.ALOAD,0));
                code.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"embedded/bedrock/BlockMotion","motionFrame","(Lnet/minecraft/world/entity/Entity;)Z",false));
                code.add(new JumpInsnNode(Opcodes.IFEQ,vanilla));code.add(new InsnNode(Opcodes.RETURN));code.add(vanilla);code.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));m.instructions.insert(code);bubbles++;
            }
            if(m.name.equals("collide") && m.desc.equals("(L"+VEC+";)L"+VEC+";")) {
                InsnList code=new InsnList();LabelNode vanilla=new LabelNode();
                code.add(new VarInsnNode(Opcodes.ALOAD,0));code.add(new VarInsnNode(Opcodes.ALOAD,1));
                code.add(new MethodInsnNode(Opcodes.INVOKESTATIC,COLLISION,"collide","(Lnet/minecraft/world/entity/Entity;L"+VEC+";)L"+VEC+";",false));
                code.add(new InsnNode(Opcodes.DUP));code.add(new JumpInsnNode(Opcodes.IFNULL,vanilla));code.add(new InsnNode(Opcodes.ARETURN));
                code.add(vanilla);code.add(new FrameNode(Opcodes.F_SAME1,0,null,1,new Object[]{VEC}));code.add(new InsnNode(Opcodes.POP));
                m.instructions.insert(code);collide++;
            }
            if(m.name.equals("restituteMovementAfterCollisions") && m.desc.equals("(Lnet/minecraft/world/level/block/state/BlockState;ZZL"+VEC+";)V")) {
                InsnList code=new InsnList();LabelNode vanilla=new LabelNode();
                code.add(new VarInsnNode(Opcodes.ALOAD,0));code.add(new VarInsnNode(Opcodes.ALOAD,1));
                code.add(new VarInsnNode(Opcodes.ILOAD,2));code.add(new VarInsnNode(Opcodes.ILOAD,3));code.add(new VarInsnNode(Opcodes.ALOAD,4));
                code.add(new MethodInsnNode(Opcodes.INVOKESTATIC,COLLISION,"restitute","(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/level/block/state/BlockState;ZZL"+VEC+";)Z",false));
                code.add(new JumpInsnNode(Opcodes.IFEQ,vanilla));code.add(new InsnNode(Opcodes.RETURN));code.add(vanilla);
                code.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));m.instructions.insert(code);restitution++;
            }
        }
        if(collide!=1 || restitution!=1 || equality!=2 || clearStuck!=1 || stuck!=1 || bubbles!=2 || speedFactor!=1 || entityPush!=2) throw new IllegalStateException("Collision/block-motion hook missing: "+collide+","+restitution+","+equality+","+clearStuck+","+stuck+","+bubbles+","+speedFactor+","+entityPush);
        return write(c);
    }
    private static byte[] patchBlockEffect(byte[] bytes,boolean honey) {
        ClassNode c=read(bytes);int count=0;
        for(MethodNode m:c.methods) if(m.name.equals(honey?"entityInside":"stepOn") && m.desc.contains("Lnet/minecraft/world/entity/Entity;")) {
            InsnList code=new InsnList();LabelNode vanilla=new LabelNode();code.add(new VarInsnNode(Opcodes.ALOAD,4));
            if(honey) code.add(new VarInsnNode(Opcodes.ALOAD,3));
            code.add(new MethodInsnNode(Opcodes.INVOKESTATIC,COLLISION,honey?"honeyInside":"slimeStep",
                    honey?"(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/core/BlockPos;)Z":"(Lnet/minecraft/world/entity/Entity;)Z",false));
            code.add(new JumpInsnNode(Opcodes.IFEQ,vanilla));code.add(new InsnNode(Opcodes.RETURN));code.add(vanilla);
            code.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));m.instructions.insert(code);count++;
        }
        if(count!=1) throw new IllegalStateException("Block effect hook missing: "+c.name);
        return write(c);
    }
    private static byte[] patchCorrection(byte[] bytes) {
        ClassNode c=read(bytes);int count=0;
        for(MethodNode m:c.methods) if(m.name.equals("handleMovePlayer") && m.desc.equals("(Lnet/minecraft/network/protocol/game/ClientboundPlayerPositionPacket;)V")) {
            for(AbstractInsnNode n:m.instructions.toArray()) if(n.getOpcode()==Opcodes.RETURN) {
                m.instructions.insertBefore(n,new MethodInsnNode(Opcodes.INVOKESTATIC,HOOKS,"corrected","()V",false));count++;
            }
        }
        if(count!=1) throw new IllegalStateException("Authoritative correction hook missing");
        return write(c);
    }
    private static byte[] patchPlayer(byte[] bytes) {
        ClassNode c=read(bytes); int count=0,edge=0;
        for(MethodNode m:c.methods) {
            if(m.name.equals("travel")&&m.desc.equals("(L"+VEC+";)V")) {booleanGuard(m,"travel",true);count++;}
            if(m.name.equals("maybeBackOffFromEdge")&&m.desc.equals("(L"+VEC+";Lnet/minecraft/world/entity/MoverType;)L"+VEC+";")) {
                InsnList code=new InsnList();LabelNode vanilla=new LabelNode();
                code.add(new VarInsnNode(Opcodes.ALOAD,0));code.add(new VarInsnNode(Opcodes.ALOAD,1));code.add(new VarInsnNode(Opcodes.ALOAD,2));
                code.add(new MethodInsnNode(Opcodes.INVOKESTATIC,COLLISION,"backOffFromEdge","(L"+c.name+";L"+VEC+";Lnet/minecraft/world/entity/MoverType;)L"+VEC+";",false));
                code.add(new InsnNode(Opcodes.DUP));code.add(new JumpInsnNode(Opcodes.IFNULL,vanilla));code.add(new InsnNode(Opcodes.ARETURN));
                code.add(vanilla);code.add(new FrameNode(Opcodes.F_SAME1,0,null,1,new Object[]{VEC}));code.add(new InsnNode(Opcodes.POP));
                m.instructions.insert(code);edge++;
            }
        }
        if(count!=1 || edge!=1) throw new IllegalStateException("Player travel/edge hook missing: "+count+","+edge);
        return write(c);
    }
    private static byte[] patchFirework(byte[] bytes) {
        ClassNode c=read(bytes);int count=0;
        for(MethodNode m:c.methods) if(m.name.equals("tick")) for(AbstractInsnNode n:m.instructions.toArray())
            if(n instanceof MethodInsnNode call && call.owner.equals(ENTITY)&&call.name.equals("setDeltaMovement")&&call.desc.equals("(L"+VEC+";)V")) {
                m.instructions.set(n,new MethodInsnNode(Opcodes.INVOKESTATIC,HOOKS,"firework","(L"+ENTITY+";L"+VEC+";)V",false));count++;
            }
        if(count!=1) throw new IllegalStateException("Firework hook missing: "+count);
        return write(c);
    }
    private static byte[] patchTrident(byte[] bytes) {
        ClassNode c=read(bytes);int impulse=0,lift=0;
        String player="net/minecraft/world/entity/player/Player";
        for(MethodNode m:c.methods) if(m.name.equals("releaseUsing")) for(AbstractInsnNode n:m.instructions.toArray()) {
            if(n instanceof MethodInsnNode call && call.owner.equals(player)&&call.name.equals("push")&&call.desc.equals("(DDD)V")) {
                m.instructions.insertBefore(n,new VarInsnNode(Opcodes.ALOAD,1));
                m.instructions.set(n,new MethodInsnNode(Opcodes.INVOKESTATIC,HOOKS,"riptide","(L"+player+";DDDLnet/minecraft/world/item/ItemStack;)V",false));impulse++;
            }
            if(n instanceof MethodInsnNode call && call.owner.equals(player)&&call.name.equals("move")) {
                m.instructions.set(n,new MethodInsnNode(Opcodes.INVOKESTATIC,HOOKS,"riptideLift","(L"+player+";Lnet/minecraft/world/entity/MoverType;L"+VEC+";)V",false));lift++;
            }
        }
        if(impulse!=1||lift!=1) throw new IllegalStateException("Riptide hooks missing");
        return write(c);
    }
    private static final String VEHICLES="embedded/bedrock/VehicleHooks";
    private static byte[] patchBoat(byte[] bytes) {
        ClassNode c=read(bytes);int floating=0,control=0,moving=0,bubbles=0;
        for(MethodNode m:c.methods) {
            if(m.name.equals("floatBoat")&&m.desc.equals("()V")) {
                InsnList code=new InsnList();LabelNode vanilla=new LabelNode();
                code.add(new VarInsnNode(Opcodes.ALOAD,0));
                for(String field:new String[]{"inputLeft","inputRight","inputUp","inputDown"}) {
                    code.add(new VarInsnNode(Opcodes.ALOAD,0));code.add(new FieldInsnNode(Opcodes.GETFIELD,c.name,field,"Z"));
                }
                code.add(new MethodInsnNode(Opcodes.INVOKESTATIC,VEHICLES,"boatFloat","(L"+c.name+";ZZZZ)Z",false));
                code.add(new JumpInsnNode(Opcodes.IFEQ,vanilla));
                code.add(new VarInsnNode(Opcodes.ALOAD,0));code.add(new VarInsnNode(Opcodes.ALOAD,0));
                code.add(new MethodInsnNode(Opcodes.INVOKESTATIC,VEHICLES,"boatAngular","(L"+c.name+";)F",false));
                code.add(new FieldInsnNode(Opcodes.PUTFIELD,c.name,"deltaRotation","F"));
                code.add(new InsnNode(Opcodes.RETURN));code.add(vanilla);code.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));m.instructions.insert(code);floating++;
            }
            if((m.name.equals("controlBoat")||m.name.equals("tickBubbleColumn"))&&m.desc.equals("()V")) {
                InsnList code=new InsnList();LabelNode vanilla=new LabelNode();code.add(new VarInsnNode(Opcodes.ALOAD,0));
                code.add(new MethodInsnNode(Opcodes.INVOKESTATIC,VEHICLES,"boatControlled","(L"+c.name+";)Z",false));
                code.add(new JumpInsnNode(Opcodes.IFEQ,vanilla));code.add(new InsnNode(Opcodes.RETURN));code.add(vanilla);code.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));m.instructions.insert(code);
                if(m.name.equals("controlBoat"))control++;else bubbles++;
            }
            if(m.name.equals("tick")) for(AbstractInsnNode n:m.instructions.toArray()) if(n instanceof MethodInsnNode call&&call.name.equals("move")&&call.desc.equals("(Lnet/minecraft/world/entity/MoverType;L"+VEC+";)V")) {
                m.instructions.set(n,new MethodInsnNode(Opcodes.INVOKESTATIC,VEHICLES,"boatMove","(L"+c.name+";Lnet/minecraft/world/entity/MoverType;L"+VEC+";)V",false));moving++;
            }
        }
        if(floating!=1||control!=1||moving!=1||bubbles!=1) throw new IllegalStateException("Boat hooks missing");
        return write(c);
    }
    private static byte[] patchHorse(byte[] bytes) {
        ClassNode c=read(bytes);int rotation=0,jump=0,scale=0;
        for(MethodNode m:c.methods) {
            if(m.name.equals("getRiddenRotation")) for(AbstractInsnNode n:m.instructions.toArray()) if(n.getOpcode()==Opcodes.ARETURN) {
                InsnList code=new InsnList();code.add(new VarInsnNode(Opcodes.ALOAD,0));code.add(new VarInsnNode(Opcodes.ALOAD,1));
                code.add(new MethodInsnNode(Opcodes.INVOKESTATIC,VEHICLES,"horseRotation","(Lnet/minecraft/world/phys/Vec2;L"+c.name+";L"+ENTITY+";)Lnet/minecraft/world/phys/Vec2;",false));m.instructions.insertBefore(n,code);rotation++;
            }
            if(m.name.equals("executeRidersJump")) {
                InsnList code=new InsnList();LabelNode vanilla=new LabelNode();code.add(new VarInsnNode(Opcodes.ALOAD,0));code.add(new VarInsnNode(Opcodes.FLOAD,1));code.add(new VarInsnNode(Opcodes.ALOAD,2));
                code.add(new MethodInsnNode(Opcodes.INVOKESTATIC,VEHICLES,"horseJump","(L"+c.name+";FL"+VEC+";)Z",false));code.add(new JumpInsnNode(Opcodes.IFEQ,vanilla));code.add(new InsnNode(Opcodes.RETURN));code.add(vanilla);code.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));m.instructions.insert(code);jump++;
            }
            if(m.name.equals("onPlayerJump")) for(AbstractInsnNode n:m.instructions.toArray()) if(n instanceof MethodInsnNode call&&call.name.equals("getPlayerJumpPendingScale")) {
                InsnList code=new InsnList();code.add(new VarInsnNode(Opcodes.ALOAD,0));code.add(new VarInsnNode(Opcodes.ILOAD,1));code.add(new MethodInsnNode(Opcodes.INVOKESTATIC,VEHICLES,"horseJumpScale","(FL"+c.name+";I)F",false));m.instructions.insert(n,code);scale++;
            }
        }
        if(rotation!=1||jump!=1||scale!=1) throw new IllegalStateException("Horse hooks missing: "+rotation+","+jump+","+scale);
        return write(c);
    }

}
