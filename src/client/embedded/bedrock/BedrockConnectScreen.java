package embedded.bedrock;

import java.util.concurrent.Future;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;

/** Cancellable asynchronous setup before handing the local bridge to vanilla's connection screen. */
public final class BedrockConnectScreen extends Screen {
    private final Screen parent;
    private final ServerData server;
    private final Endpoint target;
    private final boolean quickPlay;
    private Future<?> operation;
    private volatile boolean cancelled;
    private boolean handedOff;
    private volatile int bridgePort = -1;

    public BedrockConnectScreen(Screen parent, ServerData server, Endpoint target, boolean quickPlay) {
        super(Component.literal("正在连接基岩版服务器…"));
        this.parent = parent; this.server = server; this.target = target; this.quickPlay = quickPlay;
    }
    @Override protected void init() {
        addRenderableWidget(Button.builder(Component.literal("取消"), b -> onClose())
                .bounds(width / 2 - 100, height / 2 + 40, 200, 20).build());
        if (operation != null) return;
        operation = ClientConnections.WORKER.submit(() -> {
            try {
                RuntimeBridge.initialize(minecraft.gameDirectory.toPath());
                if (cancelled) return;
                if (RuntimeBridge.account().isEmpty()) {
                    minecraft.execute(() -> {
                        if (current()) minecraft.gui.setScreen(new BedrockScreen(parent,
                                () -> ClientConnections.retry(parent, minecraft, server, quickPlay)));
                    });
                    return;
                }
                bridgePort = RuntimeBridge.connect(target);
                if (cancelled) { ClientConnections.stopBridge(bridgePort); return; }
                minecraft.execute(() -> {
                    if (!current()) { ClientConnections.stopBridge(bridgePort); return; }
                    handedOff = true;
                    try { ClientConnections.connectBridge(parent, minecraft, server, quickPlay, bridgePort); }
                    catch (Exception e) {
                        handedOff = false; ClientConnections.stopBridge(bridgePort);
                        ClientConnections.fail(parent, minecraft, e);
                    }
                });
            } catch (Exception e) {
                if (!cancelled) minecraft.execute(() -> {
                    if (current()) ClientConnections.fail(parent, minecraft, e);
                });
            }
        });
    }
    private boolean current() { return !cancelled && minecraft.gui.screen() == this; }
    @Override public void onClose() { cancel(); minecraft.gui.setScreen(parent); }
    @Override public void removed() { if (!handedOff) cancel(); }
    private void cancel() {
        cancelled = true;
        if (operation != null) operation.cancel(true);
        ClientConnections.stopBridge(bridgePort);
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        g.centeredText(font, title, width / 2, height / 2 - 40, -1);
        g.centeredText(font, Component.literal(server.ip), width / 2, height / 2 - 20, -6250336);
    }
}
