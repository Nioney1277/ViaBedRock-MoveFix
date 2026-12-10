package embedded.bedrock;

import java.util.concurrent.*;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.TransferState;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;

/** Routes ordinary server-list connections without changing their stored address. */
public final class ClientConnections {
    static final Logger LOGGER = LogUtils.getLogger();
    static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "Embedded Bedrock connection"); thread.setDaemon(true); return thread;
    });
    private static final ThreadLocal<Boolean> BRIDGE = ThreadLocal.withInitial(() -> false);
    private ClientConnections() {}

    public static boolean route(Screen parent, Minecraft minecraft, ServerAddress address,
                                ServerData server, boolean quickPlay, TransferState transfer) {
        if (BRIDGE.get()) return false;
        try { ClientHooks.loadSettings(); }
        catch (java.io.IOException e) { fail(parent, minecraft, e); return true; }
        if (!ClientSettings.bedrock()) return false;
        if (transfer != null) {
            fail(parent, minecraft, new IllegalStateException("基岩模式暂不支持服务器转移")); return true;
        }
        if (minecraft.gui.screen() instanceof BedrockConnectScreen || minecraft.gui.screen() instanceof ConnectScreen) return true;
        try {
            Endpoint target = Endpoint.parse(server.ip);
            minecraft.gui.setScreen(new BedrockConnectScreen(parent, server, target, quickPlay));
        } catch (IllegalArgumentException e) { fail(parent, minecraft, e); }
        return true;
    }

    static void connectBridge(Screen parent, Minecraft minecraft, ServerData server, boolean quickPlay, int port) {
        MoveFixSettings.prepare(port);
        BRIDGE.set(true);
        try { ConnectScreen.startConnecting(parent, minecraft, new ServerAddress("127.0.0.1", port), server, quickPlay, null); }
        finally { BRIDGE.remove(); }
    }
    static void retry(Screen parent, Minecraft minecraft, ServerData server, boolean quickPlay) {
        ConnectScreen.startConnecting(parent, minecraft, ServerAddress.parseString(server.ip), server, quickPlay, null);
    }
    static void fail(Screen parent, Minecraft minecraft, Exception error) {
        LOGGER.warn("Server connection failed", error);
        String message = error.getMessage();
        minecraft.gui.setScreen(new DisconnectedScreen(parent, Component.literal("连接失败"),
                Component.literal(message == null ? error.getClass().getSimpleName() : message)));
    }
    static void stopBridge(int port) {
        if (port > 0) WORKER.submit(() -> {
            try { RuntimeBridge.stop(port); } catch (Exception e) { LOGGER.debug("Bridge cleanup failed", e); }
        });
    }
}
