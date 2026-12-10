/*
 * Adapted from ViaFabricPlus ProtocolSlot.
 * Copyright (C) 2021-2026 Florian Reuth, RK_01/RaphiMC and the original authors.
 * Copyright (C) 2023-2026 ViaVersion and contributors. GPL-3.0-or-later.
 * Local adaptation: use native atlas icons and this client's protocol descriptors.
 */
package embedded.bedrock.ui;

import embedded.bedrock.ui.base.VFPScreen;
import embedded.bedrock.ui.base.list.VFPListEntry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.CommonColors;
import net.minecraft.client.renderer.RenderPipelines;

public final class ProtocolSlot extends VFPListEntry {
    private static final int ICON_SIZE = 16;
    private static final int TEXT_OFFSET = SLOT_MARGIN + ICON_SIZE + SLOT_MARGIN;
    private static final int STAR_AREA = SLOT_MARGIN + ICON_SIZE + SLOT_MARGIN;
    private static final String STAR = "★";
    private final ClientProtocol protocol;
    private final ProtocolScreen screen;
    ProtocolSlot(ClientProtocol protocol, ProtocolScreen screen) { this.protocol = protocol; this.screen = screen; }
    @Override public Component getNarration() { return Component.literal(protocol.title); }
    @Override public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        if (click.x() < getContentRight() - STAR_AREA) return super.mouseClicked(click, doubled);
        screen.toggleFavorite(protocol);
        AbstractWidget.playButtonClickSound(Minecraft.getInstance().getSoundManager());
        return false;
    }
    @Override public void mappedMouseClicked() { screen.select(protocol); }
    @Override public void mappedRender(GuiGraphicsExtractor context, int width, int height) {
        boolean selectable = screen.selectable(), selected = protocol.selected();
        if (selected && selectable) context.fill(0, 0, width, height, 0x4058A6FF);
        context.blitSprite(RenderPipelines.GUI_TEXTURED, context.getSprite(protocol.icon()),
                SLOT_MARGIN, (height - ICON_SIZE) / 2, ICON_SIZE, ICON_SIZE);
        var font = Minecraft.getInstance().font;
        int color = !selectable ? CommonColors.GRAY : selected ? VFPScreen.ACCENT_COLOR : -1;
        int centeredY = height / 2 - font.lineHeight / 2;
        context.text(font, STAR, width - STAR_AREA + (STAR_AREA - font.width(STAR)) / 2, centeredY,
                protocol.favorite() ? 0xFFFFAA00 : 0xFF555555);
        context.enableScissor(TEXT_OFFSET, 0, width - STAR_AREA, height);
        context.text(font, protocol.title, TEXT_OFFSET, height / 2 - font.lineHeight - 1, color);
        context.text(font, protocol.transport, TEXT_OFFSET, height / 2 + 1, CommonColors.GRAY);
        context.disableScissor();
    }
}
