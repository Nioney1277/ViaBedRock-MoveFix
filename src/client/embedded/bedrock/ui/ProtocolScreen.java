/*
 * Adapted from ViaFabricPlus ViaFabricPlusScreen and AbstractProtocolSelectionScreen.
 * Copyright (C) 2021-2026 Florian Reuth, RK_01/RaphiMC and the original authors.
 * Copyright (C) 2023-2026 ViaVersion and contributors. GPL-3.0-or-later.
 * Local adaptation: bind the original tabbed/searchable selection to the two supported protocols.
 */
package embedded.bedrock.ui;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import embedded.bedrock.BedrockScreen;
import embedded.bedrock.ClientHooks;
import embedded.bedrock.ClientSettings;
import embedded.bedrock.ui.base.VFPScreen;
import embedded.bedrock.ui.base.VFPTabbedScreen;
import embedded.bedrock.ui.base.list.VFPListEntry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class ProtocolScreen extends VFPTabbedScreen<ProtocolScreen.Group> {
    enum Group {
        FAVORITES("收藏"), JAVA("Java"), BEDROCK("基岩版");
        final Component title;
        Group(String title) { this.title = Component.literal(title); }
    }
    public ProtocolScreen(Screen parent) { super(Component.literal("协议版本"), true); this.prevScreen = parent; }
    @Override protected void init() {
        super.init();
        addFooter(Button.builder(Component.literal("服务器列表"), b -> onClose()).build(),
                Button.builder(Component.literal("设置"), b -> new BedrockScreen(this).open(this)).build(),
                Button.builder(Component.literal("基岩账号"), b -> new BedrockScreen(this, null, true).open(this)).build());
    }
    @Override protected List<Group> tabs() { return List.of(Group.values()); }
    @Override protected Component tabTitle(Group tab) { return tab.title; }
    @Override protected int entryHeight() { return 32; }
    @Override protected int rowWidth(int width) { return Math.min(260, width - 20); }
    @Override protected List<VFPListEntry> entries(Group tab) {
        return Arrays.stream(ClientProtocol.values()).filter(protocol ->
                tab == Group.FAVORITES ? protocol.favorite() : protocol.bedrock == (tab == Group.BEDROCK))
                .<VFPListEntry>map(protocol -> new ProtocolSlot(protocol, this)).toList();
    }
    @Override protected List<VFPListEntry> results(String query) {
        return Arrays.stream(ClientProtocol.values()).filter(protocol -> protocol.matches(query))
                .<VFPListEntry>map(protocol -> new ProtocolSlot(protocol, this)).toList();
    }
    @Override protected Group initialTab() { return ClientSettings.bedrock() ? Group.BEDROCK : Group.JAVA; }
    boolean selectable() { return Minecraft.getInstance().getConnection() == null; }
    void select(ClientProtocol protocol) {
        if (!selectable()) return;
        try { ClientSettings.setBedrock(protocol.bedrock); ClientHooks.refresh(prevScreen); }
        catch (IOException e) { VFPScreen.showToast(Component.literal("协议设置保存失败")); }
    }
    void toggleFavorite(ClientProtocol protocol) {
        try { ClientSettings.toggleFavorite(protocol.bedrock); refreshTab(Group.FAVORITES); }
        catch (IOException e) { VFPScreen.showToast(Component.literal("收藏保存失败")); }
    }
    @Override public void onClose() { ClientHooks.refresh(prevScreen); super.onClose(); }
}
