package embedded.bedrock;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerStatusPinger;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.status.ServerStatus;

/** Runs on vanilla's server-status worker; late replies cannot overwrite a newer protocol selection. */
public final class ServerPings {
    private static final AtomicLong GENERATION = new AtomicLong();
    private ServerPings() {}
    public static void invalidate() { GENERATION.incrementAndGet(); }
    public static boolean ping(ServerData server, Runnable iconChanged, Runnable completed) {
        if (!ClientSettings.bedrock()) return false;
        long generation = GENERATION.get();
        Minecraft minecraft = Minecraft.getInstance();
        try {
            Endpoint target = Endpoint.parse(server.ip);
            RuntimeBridge.initialize(minecraft.gameDirectory.toPath());
            Object[] status = RuntimeBridge.status(target);
            minecraft.execute(() -> {
                if (!current(generation)) return;
                int protocol = (Integer)status[2], online = (Integer)status[3], max = (Integer)status[4];
                boolean compatible = protocol == 2225;
                server.motd = Component.literal((String)status[0]);
                server.version = Component.literal("Bedrock " + status[1]);
                server.protocol = compatible ? 777 : -1;
                server.players = new ServerStatus.Players(max, online, List.of());
                server.status = ServerStatusPinger.formatPlayerCount(online, max);
                server.playerList = List.of(); server.ping = Math.max(0, (Long)status[5]);
                server.setState(compatible ? ServerData.State.SUCCESSFUL : ServerData.State.INCOMPATIBLE);
                completed.run();
            });
        } catch (Exception e) {
            ClientConnections.LOGGER.debug("NetherNet status request failed for {}", server.ip, e);
            minecraft.execute(() -> {
                if (!current(generation)) return;
                server.motd = Component.literal("无法连接基岩服务器").withStyle(ChatFormatting.RED);
                server.status = Component.empty(); server.ping = -1;
                server.setState(ServerData.State.UNREACHABLE);
            });
        }
        return true;
    }
    private static boolean current(long generation) {
        return GENERATION.get() == generation && ClientSettings.bedrock();
    }
}
