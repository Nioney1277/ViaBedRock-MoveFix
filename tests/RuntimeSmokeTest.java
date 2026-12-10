import embedded.bedrock.RuntimeBridge;
import embedded.bedrock.Endpoint;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.lang.reflect.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;
import com.sun.net.httpserver.HttpServer;

/** Actual Java status request -> embedded converter -> NetherNet HTTP server. No credentials. */
public final class RuntimeSmokeTest {
    static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    static int varint(InputStream in) throws IOException {
        int value = 0;
        for (int shift=0; shift<35; shift+=7) {
            int b = in.read(); if (b < 0) throw new EOFException(); value |= (b & 127) << shift;
            if ((b & 128) == 0) return value;
        }
        throw new IOException("VarInt too long");
    }
    static void varint(OutputStream out, int value) throws IOException {
        do { int b = value & 127; value >>>= 7; out.write(value == 0 ? b : b | 128); } while (value != 0);
    }
    static void string(OutputStream out, String s) throws IOException { byte[] data = s.getBytes(StandardCharsets.UTF_8); varint(out, data.length); out.write(data); }
    static void packet(OutputStream out, byte[] bytes) throws IOException { varint(out, bytes.length); out.write(bytes); out.flush(); }

    public static void main(String[] args) {
        try { if (args.length > 1 && args[1].equals("routing")) { testRouting(Path.of(args[0])); System.out.println("PASS: protocol routing classes and direct NetherNet server-list status"); System.exit(0); } test(Path.of(args[0])); System.out.println("PASS: embedded runtime, class isolation, Java 26.3 status -> Bedrock NetherNet HTTP, and connection cleanup"); System.exit(0); }
        catch (Throwable e) { e.printStackTrace(); System.exit(1); }
    }
    static void testRouting(Path gameDirectory) throws Exception {
        for (String name : new String[]{"net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen",
                "net.minecraft.world.entity.LivingEntity", "net.minecraft.client.player.LocalPlayer",
                "net.minecraft.client.gui.screens.ConnectScreen", "net.minecraft.client.Minecraft",
                "net.minecraft.world.entity.Entity", "net.minecraft.world.level.block.SlimeBlock",
                "net.minecraft.world.level.block.HoneyBlock", "net.minecraft.client.multiplayer.ClientPacketListener",
                "net.minecraft.client.multiplayer.ServerStatusPinger", "embedded.bedrock.ClientConnections",
                "embedded.bedrock.BedrockConnectScreen", "embedded.bedrock.BedrockScreen",
                "embedded.bedrock.ClientHooks", "embedded.bedrock.ServerPings",
                "net.minecraft.world.entity.player.Player", "net.minecraft.world.entity.projectile.FireworkRocketEntity",
                "net.minecraft.world.item.TridentItem", "net.minecraft.world.entity.vehicle.boat.AbstractBoat",
                "net.minecraft.world.entity.animal.equine.AbstractHorse", "embedded.bedrock.VehicleHooks",
                "embedded.bedrock.skin.BedrockSkins", "embedded.bedrock.skin.SkinUpdate",
                "net.minecraft.client.multiplayer.PlayerInfo", "net.minecraft.client.player.AbstractClientPlayer",
                "embedded.bedrock.EntityPushHooks", "embedded.bedrock.GlidingBoost", "embedded.bedrock.GlidingMotion",
                "embedded.bedrock.RiptideMotion", "embedded.bedrock.FluidMotion", "embedded.bedrock.VehicleMotion",
                "embedded.bedrock.MotionWorld", "embedded.bedrock.JavaWorld", "embedded.bedrock.MoveFixHooks",
                "embedded.bedrock.BedrockAccount", "embedded.bedrock.BedrockAccount$LoginPrompt",
                "embedded.bedrock.ui.ProtocolScreen", "embedded.bedrock.ui.ProtocolSlot",
                "embedded.bedrock.ui.base.VFPTabbedScreen", "embedded.bedrock.ui.base.VFPTabbedScreen$ListTab",
                "embedded.bedrock.ui.base.VFPTabbedScreen$TabList", "embedded.bedrock.ui.base.VFPTabBar",
                "embedded.bedrock.ui.settings.BooleanListEntry", "embedded.bedrock.ui.settings.ActionListEntry"})
            Class.forName(name, false, RuntimeSmokeTest.class.getClassLoader()).getDeclaredMethods();
        RuntimeBridge.initialize(gameDirectory);
        check(RuntimeBridge.account().isEmpty(), "Temporary test must not have an account");
        testSkinBridge();
        try { RuntimeBridge.connect(new Endpoint("127.0.0.1",19132)); throw new AssertionError("Login requirement bypassed"); }
        catch (IllegalStateException expected) {}
        AtomicInteger received = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/v1/join", exchange -> {
            received.incrementAndGet();
            byte[] data = "{\"name\":\"Server list via NetherNet\",\"protocol\":2225,\"version\":\"1.26.60\",\"players\":3,\"maxPlayers\":20}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, data.length); exchange.getResponseBody().write(data); exchange.close();
        });
        server.start();
        try {
            Object[] result = RuntimeBridge.status(new Endpoint("127.0.0.1",server.getAddress().getPort()));
            check("Server list via NetherNet".equals(result[0]), "MOTD mismatch");
            check("1.26.60".equals(result[1]) && (Integer)result[2] == 2225, "Version mismatch");
            check((Integer)result[3] == 3 && (Integer)result[4] == 20, "Player count mismatch");
            check(received.get() > 0, "No NetherNet status request");
            Field loader = RuntimeBridge.class.getDeclaredField("loader"); loader.setAccessible(true);
            Class<?> runtime = ((ClassLoader)loader.get(null)).loadClass("embedded.bedrock.runtime.RuntimeMain");
            Field port = runtime.getDeclaredField("motionPort"); port.setAccessible(true);
            check(port.getInt(null) == -1, "Status query opened a gameplay bridge");
        } finally { server.stop(0); RuntimeBridge.shutdown(); }
    }

    static void testSkinBridge() throws Exception {
        Field field=RuntimeBridge.class.getDeclaredField("loader");field.setAccessible(true);
        ClassLoader loader=(ClassLoader)field.get(null);
        Class<?> via=loader.loadClass("com.viaversion.viaversion.api.Via");
        Object manager=via.getMethod("getManager").invoke(null);
        Object providers=loader.loadClass("com.viaversion.viaversion.api.ViaManager").getMethod("getProviders").invoke(manager);
        Class<?> provider=loader.loadClass("net.raphimc.viabedrock.protocol.provider.SkinProvider");
        Object installed=providers.getClass().getMethod("get",Class.class).invoke(providers,provider);
        check(installed.getClass().getName().equals("embedded.bedrock.runtime.skin.RuntimeSkinProvider"),"Skin provider not installed");
        Class<?> runtime=loader.loadClass("embedded.bedrock.runtime.RuntimeMain");
        Field skins=runtime.getDeclaredField("SKINS");skins.setAccessible(true);Object mailbox=skins.get(null);
        Object owner=new Object();java.util.UUID uuid=java.util.UUID.randomUUID();
        mailbox.getClass().getMethod("bind",int.class,Object.class).invoke(mailbox,12345,owner);
        Object[] snapshot={uuid,64,64,new int[4096],0,0,new int[0],Boolean.TRUE};
        mailbox.getClass().getMethod("put",Object.class,java.util.UUID.class,Object[].class).invoke(mailbox,owner,uuid,snapshot);
        check(RuntimeBridge.drainSkins(54321).length==0,"Foreign bridge drained skins");
        Object[][] result=RuntimeBridge.drainSkins(12345);
        check(result.length==1&&result[0][0].equals(uuid)&&result[0][3] instanceof int[],"Skin class loader boundary failed");
        mailbox.getClass().getMethod("clear").invoke(mailbox);
        check(RuntimeBridge.drainSkins(12345).length==0,"Skin mailbox clear failed");
        check(embedded.bedrock.skin.BedrockSkins.skin(uuid)==null,"Java session skin overridden");
        System.out.println("PASS: installed skin provider, isolated skin payload and Java session passthrough");
    }

    static void test(Path gameDirectory) throws Exception {
        Class.forName("net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen", false, RuntimeSmokeTest.class.getClassLoader()).getDeclaredMethods();
        for (String name : new String[]{"net.minecraft.world.entity.LivingEntity", "net.minecraft.client.player.LocalPlayer", "net.minecraft.client.gui.screens.ConnectScreen", "net.minecraft.client.Minecraft", "net.minecraft.world.entity.Entity", "net.minecraft.world.level.block.SlimeBlock", "net.minecraft.world.level.block.HoneyBlock", "net.minecraft.client.multiplayer.ClientPacketListener"})
            Class.forName(name,false,RuntimeSmokeTest.class.getClassLoader()).getDeclaredMethods();
        RuntimeBridge.initialize(gameDirectory);
        check("1.26.60".equals(RuntimeBridge.version()), "Wrong Bedrock protocol");
        check(RuntimeBridge.account().isEmpty(), "Unexpected account");
        try { RuntimeBridge.connect(new Endpoint("127.0.0.1", 19132)); throw new AssertionError("Accepted unauthenticated UI request"); }
        catch (IllegalStateException expected) {}
        Field loaderField = RuntimeBridge.class.getDeclaredField("loader"); loaderField.setAccessible(true);
        ClassLoader isolated = (ClassLoader) loaderField.get(null);
        check(Class.forName("io.netty.channel.Channel", false, isolated) != Class.forName("io.netty.channel.Channel"), "Netty was not isolated");
        Class<?> main = isolated.loadClass("embedded.bedrock.runtime.RuntimeMain");
        testMotionMailbox(isolated);
        check((Integer)main.getMethod("translationSteps").invoke(null) > 0, "Missing protocol translation path");
        ClassLoader previous = Thread.currentThread().getContextClassLoader();
        Thread.currentThread().setContextClassLoader(isolated);
        try {
            isolated.loadClass("tel.schich.libdatachannel.LibDataChannel").getMethod("initialize").invoke(null);
            Class<?> configType = isolated.loadClass("tel.schich.libdatachannel.PeerConnectionConfiguration");
            Class<?> peerType = isolated.loadClass("tel.schich.libdatachannel.PeerConnection");
            Object peer = peerType.getMethod("createPeer", configType).invoke(null, configType.getField("DEFAULT").get(null));
            peerType.getMethod("close").invoke(peer);
            System.out.println("PASS: bundled WebRTC native library and peer creation");
        } finally { Thread.currentThread().setContextClassLoader(previous); }
        int protocol = isolated.loadClass("net.raphimc.viabedrock.protocol.data.ProtocolConstants").getField("BEDROCK_PROTOCOL_VERSION").getInt(null);
        AtomicInteger received = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/v1/join", exchange -> {
            received.incrementAndGet();
            String json = "{\"name\":\"Embedded Bedrock smoke\",\"protocol\":" + protocol
                    + ",\"version\":\"1.26.60\",\"players\":0,\"maxPlayers\":20}";
            byte[] body = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type","application/json");
            exchange.sendResponseHeaders(200,body.length); exchange.getResponseBody().write(body); exchange.close();
        });
        server.start();
        try {
            int targetPort = server.getAddress().getPort();
            int port = (Integer)main.getMethod("connect", String.class, int.class, boolean.class).invoke(null, "127.0.0.1", targetPort, false);
            try (Socket client = new Socket()) {
                client.connect(new InetSocketAddress("127.0.0.1", port), 5000); client.setSoTimeout(20000);
                var handshake = new ByteArrayOutputStream(); varint(handshake,0); varint(handshake,777); string(handshake,"127.0.0.1");
                new DataOutputStream(handshake).writeShort(port); varint(handshake,1);
                packet(client.getOutputStream(),handshake.toByteArray()); packet(client.getOutputStream(),new byte[]{0});
                int size = varint(client.getInputStream()); check(size > 0 && size < 1024*1024,"Invalid status frame");
                byte[] payload = client.getInputStream().readNBytes(size); check(payload.length == size,"Truncated status response");
                var in = new ByteArrayInputStream(payload); check(varint(in)==0,"Wrong status packet ID");
                String status = new String(in.readNBytes(varint(in)),StandardCharsets.UTF_8);
                System.out.println("STATUS: " + status);
                check(status.contains("Embedded Bedrock smoke"),"Bedrock MOTD did not reach Java client");
                check(received.get()>0,"No NetherNet status request reached target");
            }
            RuntimeBridge.stop();
            boolean refused = false;
            try (Socket retry = new Socket()) { retry.connect(new InetSocketAddress("127.0.0.1", port),1000); }
            catch (IOException expected) { refused=true; }
            check(refused,"Listener was not released");
            int newPort = (Integer)main.getMethod("connect",String.class,int.class,boolean.class).invoke(null,"127.0.0.1",targetPort,false);
            check(newPort>0,"Failed to reconnect");
            RuntimeBridge.stop(port); // A stale cancelled screen must not stop a newer connection.
            if (newPort != port) {
                try (Socket fresh = new Socket()) { fresh.connect(new InetSocketAddress("127.0.0.1", newPort),1000); }
            }
            RuntimeBridge.stop();
        } finally { server.stop(0); }
        RuntimeBridge.logout(); RuntimeBridge.shutdown();
    }

    static void testMotionMailbox(ClassLoader isolated) throws Exception {
        Class<?> type=isolated.loadClass("embedded.bedrock.runtime.MotionMailbox");
        AtomicLong clock=new AtomicLong();
        Object mailbox=type.getConstructor(LongSupplier.class).newInstance((LongSupplier)clock::get);
        Method publish=type.getMethod("publish",float[].class),take=type.getMethod("take",float.class,float.class,float.class),empty=type.getMethod("isEmpty");
        float[] frame={1,2,3,0.1F,-0.0784F,0.2F,1};
        publish.invoke(mailbox,(Object)frame); frame[3]=99;
        check(take.invoke(mailbox,9F,9F,9F)==null,"Mismatched position consumed a velocity");
        float[] result=(float[])take.invoke(mailbox,1F,2F,3F);
        check(result[0]==0.1F && result[1]==-0.0784F,"Frame copying or motion values changed");
        check((Boolean)empty.invoke(mailbox),"Frame was not single-use");
        publish.invoke(mailbox,(Object)new float[]{1,2,3,1,2,3,1});
        publish.invoke(mailbox,(Object)new float[]{1,2,3,4,5,6,1});
        check(((float[])take.invoke(mailbox,1F,2F,3F))[0]==1,"Stationary frames out of order");
        check(((float[])take.invoke(mailbox,1F,2F,3F))[0]==4,"Second stationary frame missing");
        publish.invoke(mailbox,(Object)new float[]{1,2,3,1,2,3,0});
        check(take.invoke(mailbox,1F,2F,3F)==null && (Boolean)empty.invoke(mailbox),"Unsupported-state frame did not retain upstream estimation");
        publish.invoke(mailbox,(Object)new float[]{1,2,3,1,2,3,1}); clock.set(3_000_000_000L);
        check((Boolean)empty.invoke(mailbox),"Stale frame was retained");
        for(int i=0;i<130;i++) publish.invoke(mailbox,(Object)new float[]{i,2,3,1,2,3,1});
        check(take.invoke(mailbox,0F,2F,3F)==null,"Unbounded motion history");
        check(take.invoke(mailbox,2F,2F,3F)!=null,"Bounded frame was lost");
        type.getMethod("clear").invoke(mailbox); check((Boolean)empty.invoke(mailbox),"Clear failed");
        Method authoritative=type.getMethod("authoritative",float[].class),correction=type.getMethod("takeCorrection",float.class,float.class,float.class);
        authoritative.invoke(mailbox,(Object)new float[]{1,2,3,4,5,6});
        check(correction.invoke(mailbox,1F,2F,3F)==null,"Correction applied with option disabled");
        publish.invoke(mailbox,(Object)new float[]{1,2,3,.1F,.2F,.3F,1});
        authoritative.invoke(mailbox,(Object)new float[]{4,5,6,.4F,.5F,.6F});
        check((Boolean)empty.invoke(mailbox),"Old motion frames survived correction");
        float[] corrected=(float[])correction.invoke(mailbox,4F,5F,6F);
        check(corrected[0]==.4F&&corrected[1]==.5F&&corrected[2]==.6F,"Authoritative velocity changed");
        check(correction.invoke(mailbox,4F,5F,6F)==null,"Correction consumed twice");
        authoritative.invoke(mailbox,(Object)new float[]{4,5,6,.4F,.5F,.6F});
        check(correction.invoke(mailbox,9F,9F,9F)==null,"Mismatched correction applied");
        authoritative.invoke(mailbox,(Object)new float[]{4,5,6,.4F,.5F,.6F});clock.addAndGet(3_000_000_000L);
        check(correction.invoke(mailbox,4F,5F,6F)==null,"Expired correction applied");
        type.getMethod("clear").invoke(mailbox);
        try { publish.invoke(mailbox,(Object)new float[]{1,2,3,Float.NaN,0,0,1}); throw new AssertionError("Non-finite velocity accepted"); }
        catch(InvocationTargetException expected) { check(expected.getCause() instanceof IllegalArgumentException,"Wrong validation failure"); }
        Class<?> pos=isolated.loadClass("net.raphimc.viabedrock.protocol.model.Position3f");
        Object fallback=pos.getConstructor(float.class,float.class,float.class).newInstance(1F,2F,3F);
        Class<?> wrapper=isolated.loadClass("com.viaversion.viaversion.api.protocol.packet.PacketWrapper");
        Object unchanged=isolated.loadClass("embedded.bedrock.runtime.MotionWire").getMethod("velocity",pos,wrapper).invoke(null,fallback,null);
        check(unchanged==fallback,"Disabled/empty motion path changed upstream velocity");
        testMatchedWire(isolated,pos,wrapper,fallback);
        System.out.println("PASS: motion wire mailbox ordering, position matching, expiry, bounds, invalid data and passthrough");
    }

    static void testMatchedWire(ClassLoader isolated,Class<?> pos,Class<?> wrapper,Object fallback) throws Exception {
        Class<?> userType=isolated.loadClass("com.viaversion.viaversion.api.connection.UserConnection");
        java.util.Map<Class<?>,Object> storage=new java.util.HashMap<>();
        Object user=java.lang.reflect.Proxy.newProxyInstance(isolated,new Class<?>[]{userType},(proxy,method,args)-> {
            if(method.getName().equals("get")) return storage.get(args[0]);
            if(method.getName().equals("toString")) return "MotionWire test user";
            if(method.getName().equals("hashCode")) return System.identityHashCode(proxy);
            if(method.getName().equals("equals")) return proxy==args[0];
            throw new AssertionError("Unexpected mock-user operation: "+method.getName());
        });
        Class<?> trackerType=isolated.loadClass("net.raphimc.viabedrock.protocol.storage.EntityTracker");
        Object tracker=trackerType.getConstructor(userType).newInstance(user); storage.put(trackerType,tracker);
        Class<?> abilitiesType=isolated.loadClass("net.raphimc.viabedrock.protocol.model.PlayerAbilities");
        Object abilities=abilitiesType.getConstructor(long.class,byte.class,byte.class).newInstance(42L,(byte)0,(byte)0);
        Class<?> playerType=isolated.loadClass("net.raphimc.viabedrock.api.model.entity.ClientPlayerEntity");
        Object player=playerType.getConstructor(userType,long.class,java.util.UUID.class,abilitiesType)
                .newInstance(user,1L,java.util.UUID.randomUUID(),abilities);
        playerType.getMethod("setPosition",pos).invoke(player,fallback);
        Class<?> entityType=isolated.loadClass("net.raphimc.viabedrock.api.model.entity.Entity");
        trackerType.getMethod("addEntity",entityType,boolean.class).invoke(tracker,player,false);
        Object packet=java.lang.reflect.Proxy.newProxyInstance(isolated,new Class<?>[]{wrapper},(proxy,method,args)-> {
            if(method.getName().equals("user")) return user;
            throw new AssertionError("Unexpected packet operation: "+method.getName());
        });
        Object mailbox=isolated.loadClass("embedded.bedrock.runtime.RuntimeMain").getMethod("motionMailbox").invoke(null);
        Method publish=mailbox.getClass().getMethod("publish",float[].class);
        Method wire=isolated.loadClass("embedded.bedrock.runtime.MotionWire").getMethod("velocity",pos,wrapper);
        publish.invoke(mailbox,(Object)new float[]{1,2,3,0.125F,-0.0784F,0.25F,1});
        Object velocity=wire.invoke(null,fallback,packet);
        check((Float)pos.getMethod("x").invoke(velocity)==0.125F && (Float)pos.getMethod("y").invoke(velocity)==-0.0784F
                && (Float)pos.getMethod("z").invoke(velocity)==0.25F,"Actual MotionWire did not use matched simulated velocity");
        publish.invoke(mailbox,(Object)new float[]{4,5,6,0.125F,-0.0784F,0.25F,1});
        check(wire.invoke(null,fallback,packet)==fallback,"Actual MotionWire used a mismatched position");
        mailbox.getClass().getMethod("clear").invoke(mailbox);
        publish.invoke(mailbox,(Object)new float[]{1,2,3,0.125F,-0.0784F,0.25F,0});
        check(wire.invoke(null,fallback,packet)==fallback,"Actual MotionWire replaced unsupported-state velocity");
        publish.invoke(mailbox,(Object)new float[]{1,2,3,.1F,.2F,.3F,1});
        Class<?> motion=isolated.loadClass("embedded.bedrock.runtime.MotionWire");
        Object delta=pos.getConstructor(float.class,float.class,float.class).newInstance(.4F,.5F,.6F);
        check(motion.getMethod("rememberCorrection",Object.class).invoke(null,delta)==delta,"Correction capture changed read value");
        motion.getMethod("captureCorrection",wrapper).invoke(null,packet);
        float[] corrected=(float[])mailbox.getClass().getMethod("takeCorrection",float.class,float.class,float.class).invoke(mailbox,1F,2F,3F);
        check(corrected[0]==.4F&&corrected[1]==.5F&&corrected[2]==.6F,"Actual correction wire lost velocity");
        System.out.println("PASS: actual MotionWire matched-position substitution and mismatch/unsupported fallback");
    }
}
