package embedded.bedrock;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;

public final class ClientHooks {
    private ClientHooks() {}
    public static void loadSettings() throws java.io.IOException {
        MoveFixSettings.load(Minecraft.getInstance().gameDirectory.toPath());
    }
    public static Button button(Screen parent) {
        try { loadSettings(); } catch (java.io.IOException e) { throw new IllegalStateException("无法读取连接设置", e); }
        return Button.builder(Component.literal("ViaFabricPlus"), b ->
                new embedded.bedrock.ui.ProtocolScreen(parent).open(parent))
                .bounds(parent.width - 106, 6, 100, 20)
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(protocolLabel())).build();
    }
    public static Component protocolLabel() {
        return Component.literal(ClientSettings.bedrock() ? "协议：基岩版" : "协议：Java");
    }
    public static void refresh(Screen screen) {
        if (!(screen instanceof JoinMultiplayerScreen list)) return;
        list.getPinger().removeAll();
        for (int i = 0; i < list.getServers().size(); i++) {
            ServerData data = list.getServers().get(i);
            data.setState(ServerData.State.INITIAL); data.ping = -1;
            data.status = Component.empty(); data.motd = Component.empty();
            data.playerList = java.util.List.of(); data.players = null;
        }
        for (var child : screen.children()) if (child instanceof Button button
                && button.getMessage().getString().startsWith("协议：")) button.setMessage(protocolLabel());
    }
}
