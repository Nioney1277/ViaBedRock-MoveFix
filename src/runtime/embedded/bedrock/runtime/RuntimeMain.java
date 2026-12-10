package embedded.bedrock.runtime;

import java.lang.reflect.Field;
import embedded.bedrock.runtime.skin.SkinMailbox;
import embedded.bedrock.runtime.skin.RuntimeSkinProvider;
import net.raphimc.viabedrock.protocol.provider.SkinProvider;
import java.net.*;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import com.viaversion.viaversion.api.Via;
import com.viaversion.viaversion.ViaManagerImpl;
import com.viaversion.viaversion.api.protocol.version.ProtocolVersion;
import net.raphimc.minecraftauth.MinecraftAuth;
import net.raphimc.minecraftauth.bedrock.BedrockAuthManager;
import net.raphimc.minecraftauth.msa.service.impl.DeviceCodeMsaAuthService;
import net.raphimc.viabedrock.api.BedrockProtocolVersion;
import net.raphimc.viabedrock.protocol.data.ProtocolConstants;
import net.raphimc.viaproxy.ViaProxy;
import net.raphimc.viaproxy.plugins.PluginManager;
import net.raphimc.viaproxy.plugins.events.*;
import net.raphimc.viaproxy.plugins.events.types.ITyped;
import net.raphimc.viaproxy.protocoltranslator.ProtocolTranslator;
import net.raphimc.viaproxy.protocoltranslator.viaproxy.ViaProxyConfig;
import net.raphimc.viaproxy.saves.SaveManager;
import net.raphimc.viaproxy.saves.impl.accounts.*;

/** Deliberate embedded initialization: no standalone main, console hooks, UI or System.exit. */
public final class RuntimeMain {
    private static Path root;
    private static boolean initialized;
    private static boolean shutDown;
    private static volatile int motionPort = -1;
    private static final MotionMailbox MOTION = new MotionMailbox();
    private static final SkinMailbox SKINS = new SkinMailbox();
    private static final ScheduledExecutorService TIMER = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "Bedrock connection lease"); t.setDaemon(true); return t;
    });
    private RuntimeMain() {}

    public static synchronized void initialize(Path directory) throws Exception {
        if (initialized) return;
        root = directory;
        Files.createDirectories(root);
        restrict(root, true);
        set("CWD", root.toFile());
        var loadNetty = ViaProxy.class.getDeclaredMethod("loadNetty");
        loadNetty.setAccessible(true); loadNetty.invoke(null);
        set("PLUGIN_MANAGER", new PluginManager());
        Path versionConfig = root.resolve("viaversion.yml");
        if (!Files.exists(versionConfig)) Files.writeString(versionConfig, "check-for-updates: false\nsend-player-details: false\n");
        ProtocolTranslator.init();
        var protocols = Via.getManager().getProtocolManager();
        var path = protocols.getProtocolPath(ProtocolVersion.getProtocol(777), BedrockProtocolVersion.BEDROCK_LATEST);
        if (path == null || path.isEmpty()) throw new IllegalStateException("Missing Java 26.3 to Bedrock translation path");
        for (var step : path) protocols.completeMappingDataLoading(step.protocol().getClass());
        set("SAVE_MANAGER", new SaveManager());
        set("CONFIG", ViaProxyConfig.create(root.resolve("viaproxy.yml").toFile()));
        var config = ViaProxy.getConfig();
        config.getFrontend().setBindAddress(new InetSocketAddress("127.0.0.1", 0));
        config.getFrontend().setOnlineMode(false);
        config.getBackend().setVersion(BedrockProtocolVersion.BEDROCK_LATEST);
        config.getBackend().setAuthMethod(ViaProxyConfig.AuthMethod.ACCOUNT);
        config.getFrontend().setWildcardDomainHandling(ViaProxyConfig.WildcardDomainHandling.NONE);
        config.getProxy().setRewriteTransferPackets(false);
        config.getProxy().setFixFabricParticleApi(false);
        config.getProxy().setLogIps(false);
        config.getFrontend().setLogClientStatusRequests(false);
        config.getProxy().setAccount(findAccount());
        ViaProxy.EVENT_MANAGER.call(new ViaProxyLoadedEvent());
        Via.getManager().getProviders().use(SkinProvider.class, new RuntimeSkinProvider(SKINS));
        initialized = true;
        restrict(root.resolve("saves.json"), false);
    }

    public static String version() { return ProtocolConstants.BEDROCK_VERSION_NAME; }
    /** Independent status request: no login, proxy listener or active-session mutation. */
    public static Object[] status(String host, int port) throws Exception {
        var response = net.lenni0451.mcping.MCPing.pingBedrockNethernet()
                .address(host, port).noResolve().timeout(3500, 3500).getSync();
        if (response == null) throw new java.io.IOException("基岩服务器未响应状态查询");
        return new Object[]{response.getMotd(), response.getVersionName(), response.getProtocolId(),
                response.getOnlinePlayers(), response.getMaxPlayers(), response.getPing()};
    }
    public static int translationSteps() {
        return Via.getManager().getProtocolManager().getProtocolPath(
                ProtocolVersion.getProtocol(777), BedrockProtocolVersion.BEDROCK_LATEST).size();
    }
    public static synchronized String account() {
        BedrockAccount account = findAccount();
        return account == null ? "" : account.getName();
    }
    private static BedrockAccount findAccount() {
        return ViaProxy.getSaveManager().accountsSave.getAccounts().stream()
                .filter(a -> a instanceof BedrockAccount).map(a -> (BedrockAccount) a).findFirst().orElse(null);
    }

    public static String login(BiConsumer<String, String> code) throws Exception {
        var manager = BedrockAuthManager.create(MinecraftAuth.createHttpClient(), ProtocolConstants.BEDROCK_VERSION_NAME)
                .login(DeviceCodeMsaAuthService::new,
                        (java.util.function.Consumer<net.raphimc.minecraftauth.msa.model.MsaDeviceCode>)
                                c -> code.accept(c.getDirectVerificationUri(), c.getUserCode()));
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
        synchronized (RuntimeMain.class) {
            BedrockAccount account = new BedrockAccount(manager);
            for (Account old : new ArrayList<>(ViaProxy.getSaveManager().accountsSave.getAccounts()))
                ViaProxy.getSaveManager().accountsSave.removeAccount(old);
            ViaProxy.getSaveManager().accountsSave.addAccount(account);
            ViaProxy.getSaveManager().save();
            ViaProxy.getConfig().getProxy().setAccount(account);
            restrict(root.resolve("saves.json"), false);
            return account.getName();
        }
    }

    public static synchronized void logout() {
        stop();
        ViaProxy.getConfig().getProxy().setAccount(null);
        for (Account a : new ArrayList<>(ViaProxy.getSaveManager().accountsSave.getAccounts()))
            ViaProxy.getSaveManager().accountsSave.removeAccount(a);
        ViaProxy.getSaveManager().save();
    }

    /** The boolean is exposed for the offline integration test; the client always requires an account. */
    public static synchronized int connect(String host, int port, boolean requireAccount) throws Exception {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
        if (host == null || host.isBlank() || port < 1 || port > 65535) throw new IllegalArgumentException("Invalid endpoint");
        BedrockAccount account = findAccount();
        if (requireAccount && account == null) throw new IllegalStateException("请先登录微软 / Xbox 账号");
        stop();
        var config = ViaProxy.getConfig();
        config.getBackend().setVersion(BedrockProtocolVersion.BEDROCK_LATEST);
        config.getBackend().setAddress(new InetSocketAddress(host, port));
        config.getFrontend().setBindAddress(new InetSocketAddress("127.0.0.1", 0));
        config.getProxy().setAccount(account);
        config.getBackend().setAuthMethod(account == null ? ViaProxyConfig.AuthMethod.NONE : ViaProxyConfig.AuthMethod.ACCOUNT);
        ViaProxy.startProxy();
        var owner = ViaProxy.getCurrentProxyServer();
        var channel = owner.getChannelFuture().sync().channel();
        InetSocketAddress local = (InetSocketAddress) channel.localAddress();
        if (!local.getAddress().isLoopbackAddress()) { stop(); throw new IllegalStateException("Non-loopback listener"); }
        motionPort = local.getPort();
        AtomicBoolean accepted = new AtomicBoolean();
        java.util.function.Consumer<Client2ProxyChannelInitializeEvent> listener = event -> {
            if (event.getType() != ITyped.Type.POST) return;
            synchronized (RuntimeMain.class) {
                if (ViaProxy.getCurrentProxyServer() != owner) return;
                if (!accepted.compareAndSet(false, true)) { event.setCancelled(true); event.getChannel().close(); return; }
                SKINS.bind(motionPort, event.getChannel());
                channel.close(); // Single client only; closing an acceptor preserves its established child channel.
                event.getChannel().closeFuture().addListener(f -> {
                    synchronized (RuntimeMain.class) { if (ViaProxy.getCurrentProxyServer() == owner) stop(); }
                });
            }
        };
        ViaProxy.EVENT_MANAGER.registerConsumer(listener, Client2ProxyChannelInitializeEvent.class);
        channel.closeFuture().addListener(f -> {
            if (!accepted.get()) ViaProxy.EVENT_MANAGER.unregisterConsumer(listener);
        });
        TIMER.schedule(() -> {
            ViaProxy.EVENT_MANAGER.unregisterConsumer(listener);
            synchronized (RuntimeMain.class) {
                if (!accepted.get() && ViaProxy.getCurrentProxyServer() == owner) stop();
            }
        }, 30, TimeUnit.SECONDS);
        return local.getPort();
    }

    public static void publishMotion(int port, float[] values) {
        if (port == motionPort && port > 0) MOTION.publish(values);
    }
    public static MotionMailbox motionMailbox() { return MOTION; }
    public static float[] takeCorrection(float x,float y,float z) { return MOTION.takeCorrection(x,y,z); }
    public static Object[] collisionQuery(int port,String dimension,double[] bounds,float[] actor) {
        return port>0 && port==motionPort?CollisionWorld.query(dimension,bounds,actor):null;
    }
    public static Object[][] drainSkins(int port,int limit) { return SKINS.drain(port,limit); }
    public static synchronized void stop() { motionPort = -1; SKINS.clear(); MOTION.clear(); CollisionWorld.clear(); ViaProxy.stopProxy(); }
    public static synchronized void stopIfPort(int port) {
        var server = ViaProxy.getCurrentProxyServer();
        if (server != null && server.getChannel() != null
                && server.getChannel().localAddress() instanceof InetSocketAddress local && local.getPort() == port) stop();
    }
    public static synchronized void shutdown() {
        if (shutDown) return;
        shutDown = true;
        stop(); TIMER.shutdownNow();
        if (Via.getManager() instanceof ViaManagerImpl manager) manager.destroy();
    }
    private static void set(String name, Object value) throws Exception {
        Field f = ViaProxy.class.getDeclaredField(name); f.setAccessible(true); f.set(null, value);
    }
    private static void restrict(Path path, boolean directory) {
        try { Files.setPosixFilePermissions(path, PosixFilePermissions.fromString(directory ? "rwx------" : "rw-------")); }
        catch (UnsupportedOperationException | java.io.IOException ignored) {}
    }
}
