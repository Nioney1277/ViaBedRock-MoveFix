package embedded.bedrock;

import java.io.*;
import java.nio.file.*;
import java.util.Properties;

/** Per-game-directory options shared by the multiplayer controls and local motion. */
public final class ClientSettings {
    private static Path path;
    private static final Properties values = new Properties();
    private static volatile boolean bedrock;
    private static volatile boolean moveFix;
    private ClientSettings() {}

    public static synchronized void load(Path directory) throws IOException {
        Path file = directory.toAbsolutePath().normalize().resolve("bedrock-embedded/client-options.properties");
        if (file.equals(path)) return;
        Properties loaded = new Properties();
        if (Files.isRegularFile(file)) try (InputStream in = Files.newInputStream(file)) { loaded.load(in); }
        values.clear(); values.putAll(loaded);
        bedrock = "bedrock".equals(values.getProperty("connection-protocol", "java"));
        moveFix = Boolean.parseBoolean(values.getProperty("bedrock-movefix", "false"));
        path = file;
    }

    public static boolean bedrock() { return bedrock; }
    public static boolean moveFix() { return moveFix; }
    public static synchronized boolean favorite(boolean bedrockVersion) {
        return Boolean.parseBoolean(values.getProperty(bedrockVersion ? "favorite-bedrock" : "favorite-java", "false"));
    }
    public static synchronized void toggleFavorite(boolean bedrockVersion) throws IOException {
        save(bedrockVersion ? "favorite-bedrock" : "favorite-java", Boolean.toString(!favorite(bedrockVersion)));
    }
    public static synchronized void setBedrock(boolean enabled) throws IOException {
        save("connection-protocol", enabled ? "bedrock" : "java"); bedrock = enabled;
    }
    public static synchronized void setMoveFix(boolean enabled) throws IOException {
        save("bedrock-movefix", Boolean.toString(enabled)); moveFix = enabled;
    }
    private static void save(String key, String value) throws IOException {
        if (path == null) throw new IllegalStateException("Settings not loaded");
        Properties next = new Properties(); next.putAll(values); next.setProperty(key, value);
        Files.createDirectories(path.getParent());
        Path temp = Files.createTempFile(path.getParent(), "client-options-", ".tmp");
        try {
            try (OutputStream out = Files.newOutputStream(temp)) { next.store(out, "Embedded client options"); }
            try { Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
            catch (AtomicMoveNotSupportedException e) { Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(temp); }
        values.clear(); values.putAll(next);
    }
}
