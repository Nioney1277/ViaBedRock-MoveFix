package embedded.bedrock;

import java.io.IOException;
import java.nio.file.Path;

/** Motion is optional in either protocol; bridge identity only gates translator-specific data. */
public final class MoveFixSettings {
    private static volatile int activePort = -1;
    private static int pendingPort = -1;
    private static Path directory;
    private MoveFixSettings() {}

    public static synchronized void load(Path gameDirectory) throws IOException {
        Path selected = gameDirectory.toAbsolutePath().normalize();
        ClientSettings.load(selected);
        if (!selected.equals(directory)) {
            directory = selected; pendingPort = activePort = -1;
        }
    }
    public static boolean enabled() { return ClientSettings.moveFix(); }
    public static boolean active() { return enabled(); }
    public static boolean bedrockSession() { return activePort > 0; }
    public static int activePort() { return activePort; }
    public static void setEnabled(boolean value) throws IOException { ClientSettings.setMoveFix(value); }
    public static synchronized void prepare(int port) {
        if (port < 1 || port > 65535) throw new IllegalArgumentException("Invalid bridge port");
        pendingPort = port;
    }
    public static synchronized void connecting(String host, int port) {
        boolean local = "127.0.0.1".equals(host) || "::1".equals(host);
        activePort = local && pendingPort == port ? port : -1;
        pendingPort = -1;
    }
    public static void disconnected() { activePort = -1; }
}
