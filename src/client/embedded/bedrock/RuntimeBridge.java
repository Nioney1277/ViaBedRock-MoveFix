package embedded.bedrock;

import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.net.URLClassLoader;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.function.BiConsumer;

/** Only JDK types cross the boundary; Minecraft and the translator never share Netty. */
public final class RuntimeBridge {
    private static URLClassLoader loader;
    private static Class<?> runtime;
    private RuntimeBridge() {}

    public static synchronized void initialize(Path gameDirectory) throws Exception {
        if (runtime != null) return;
        Path root = gameDirectory.resolve("bedrock-embedded");
        Files.createDirectories(root);
        byte[] bytes;
        try (InputStream in = RuntimeBridge.class.getResourceAsStream("/bedrock/translator.jar")) {
            if (in == null) throw new IllegalStateException("缺少内置协议转换器，请重新安装此客户端");
            bytes = in.readAllBytes();
        }
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        Path jar = root.resolve("translator-" + hash.substring(0, 16) + ".jar");
        if (!Files.isRegularFile(jar) || !MessageDigest.isEqual(
                MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(jar)),
                MessageDigest.getInstance("SHA-256").digest(bytes))) {
            Path temp = Files.createTempFile(root, "translator-", ".tmp");
            try {
                Files.write(temp, bytes);
                try { Files.move(temp, jar, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
                catch (AtomicMoveNotSupportedException e) { Files.move(temp, jar, StandardCopyOption.REPLACE_EXISTING); }
            } finally { Files.deleteIfExists(temp); }
        }
        URLClassLoader candidate = new URLClassLoader(new java.net.URL[]{jar.toUri().toURL()}, ClassLoader.getPlatformClassLoader());
        Class<?> entry = Class.forName("embedded.bedrock.runtime.RuntimeMain", true, candidate);
        loader = candidate;
        runtime = entry;
        try {
            invoke("initialize", new Class<?>[]{Path.class}, root);
        } catch (Exception e) {
            try { invoke("shutdown", new Class<?>[0]); } catch (Exception ignored) {}
            runtime = null;
            candidate.close();
            loader = null;
            throw e;
        }
        Runtime.getRuntime().addShutdownHook(new Thread(RuntimeBridge::shutdown, "Bedrock shutdown"));
    }

    public static String version() throws Exception { return (String) invoke("version", new Class<?>[0]); }
    public static Object[] status(Endpoint address) throws Exception {
        return (Object[]) invoke("status", new Class<?>[]{String.class, int.class}, address.host(), address.port());
    }
    public static String account() throws Exception { return (String) invoke("account", new Class<?>[0]); }
    public static String login(BiConsumer<String, String> code) throws Exception {
        return (String) invoke("login", new Class<?>[]{BiConsumer.class}, code);
    }
    public static void logout() throws Exception { invoke("logout", new Class<?>[0]); }
    public static int connect(Endpoint address) throws Exception {
        try {
            return (Integer) invoke("connect", new Class<?>[]{String.class, int.class, boolean.class}, address.host(), address.port(), true);
        } catch (Exception e) {
            try { stop(); } catch (Exception ignored) {}
            throw e;
        }
    }
    public static void stop() throws Exception { if (runtime != null) invoke("stop", new Class<?>[0]); }
    public static void stop(int port) throws Exception { if (runtime != null) invoke("stopIfPort", new Class<?>[]{int.class}, port); }
    public static void publishMotion(int port, float[] values) throws Exception {
        if (runtime != null) invoke("publishMotion", new Class<?>[]{int.class, float[].class}, port, values);
    }
    public static float[] takeCorrection(float x,float y,float z) throws Exception {
        return runtime==null?null:(float[])invoke("takeCorrection",new Class<?>[]{float.class,float.class,float.class},x,y,z);
    }
    public static Object[] collisionQuery(int port,String dimension,double[] bounds,float[] actor) throws Exception {
        return runtime==null?null:(Object[])invoke("collisionQuery",new Class<?>[]{int.class,String.class,double[].class,float[].class},port,dimension,bounds,actor);
    }
    public static Object[][] drainSkins(int port) throws Exception {
        return runtime==null?new Object[0][]:(Object[][])invoke("drainSkins",new Class<?>[]{int.class,int.class},port,8);
    }
    public static void shutdown() {
        try { if (runtime != null) invoke("shutdown", new Class<?>[0]); }
        catch (Exception ignored) {}
    }

    private static Object invoke(String name, Class<?>[] types, Object... args) throws Exception {
        Class<?> entry = runtime;
        if (entry == null) throw new IllegalStateException("内置转换器尚未初始化");
        Thread thread = Thread.currentThread();
        ClassLoader previous = thread.getContextClassLoader();
        thread.setContextClassLoader(loader);
        try { return entry.getMethod(name, types).invoke(null, args); }
        catch (InvocationTargetException e) {
            if (e.getCause() instanceof Exception cause) throw cause;
            throw new IllegalStateException("内置转换器错误", e.getCause());
        } finally { thread.setContextClassLoader(previous); }
    }
}
