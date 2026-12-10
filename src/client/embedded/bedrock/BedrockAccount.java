/*
 * Login flow adapted from ViaFabricPlus Bedrock's BedrockAccount.
 * Copyright (C) 2021-2026 Florian Reuth, RK_01/RaphiMC and the original authors.
 * Copyright (C) 2023-2026 ViaVersion and contributors. GPL-3.0-or-later.
 * Authentication remains in this client's isolated RuntimeBridge.
 */
package embedded.bedrock;

import java.net.URI;
import java.util.concurrent.Future;
import com.mojang.blaze3d.Blaze3D;
import embedded.bedrock.ui.base.VFPScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class BedrockAccount {
    private static volatile String name = "";
    private static volatile boolean busy;
    private static long generation;
    private static Future<?> operation;
    private static LoginPrompt prompt;
    private BedrockAccount() {}

    public static String name() { return name; }
    public static boolean busy() { return busy; }
    public static boolean signedIn() { return !name.isEmpty(); }
    public static void refresh() {
        if (busy) return;
        busy = true;
        operation = ClientConnections.WORKER.submit(() -> {
            try {
                RuntimeBridge.initialize(Minecraft.getInstance().gameDirectory.toPath());
                name = RuntimeBridge.account();
            } catch (Exception e) { ClientConnections.LOGGER.debug("Cannot read Bedrock account", e); }
            finally { busy = false; }
        });
    }
    public static void login(Screen parent) {
        if (busy) return;
        busy = true;
        long token = ++generation;
        Minecraft client = Minecraft.getInstance();
        replacePrompt(new LoginPrompt(parent, token, "", "正在准备微软登录…"));
        operation = ClientConnections.WORKER.submit(() -> {
            try {
                RuntimeBridge.initialize(client.gameDirectory.toPath());
                String loggedIn = RuntimeBridge.login((uri, code) -> client.execute(() -> {
                    if (generation != token) return;
                    replacePrompt(new LoginPrompt(parent, token, uri, "在浏览器中完成登录。验证码：" + code));
                    try { Blaze3D.openUri(URI.create(uri)); }
                    catch (Exception e) { ClientConnections.LOGGER.debug("Cannot open login browser", e); }
                }));
                client.execute(() -> {
                    if (generation != token) return;
                    name = loggedIn; busy = false; prompt = null;
                    client.gui.setScreen(parent);
                });
            } catch (Exception e) {
                client.execute(() -> {
                    if (generation != token) return;
                    busy = false; prompt = null;
                    ClientConnections.LOGGER.warn("Bedrock login failed", e);
                    client.gui.setScreen(parent);
                    VFPScreen.showToast(Component.literal("微软登录未完成，请重试"));
                });
            }
        });
    }
    public static void logout() {
        if (busy) return;
        busy = true;
        operation = ClientConnections.WORKER.submit(() -> {
            try { RuntimeBridge.logout(); name = ""; }
            catch (Exception e) { VFPScreen.showToast(Component.literal("退出账号失败")); }
            finally { busy = false; }
        });
    }
    private static void replacePrompt(LoginPrompt next) {
        prompt = next; Minecraft.getInstance().gui.setScreen(next);
    }
    private static void cancel(long token, Screen parent) {
        if (generation != token) return;
        ++generation; busy = false; prompt = null;
        if (operation != null) operation.cancel(true);
        Minecraft.getInstance().gui.setScreen(parent);
    }
    private static final class LoginPrompt extends ConfirmScreen {
        private final Screen parent;
        private final long token;
        LoginPrompt(Screen parent, long token, String url, String notice) {
            super(copy -> {
                if (copy) {
                    if (!url.isEmpty()) Minecraft.getInstance().keyboardHandler.setClipboard(url);
                } else cancel(token, parent);
            }, Component.literal("Microsoft Bedrock login"), Component.literal(notice),
                    Component.literal("复制登录链接"), Component.literal("取消"));
            this.parent = parent; this.token = token;
        }
        @Override public boolean shouldCloseOnEsc() { return true; }
        @Override public void onClose() { cancel(token, parent); }
        @Override public void removed() {
            if (prompt == this) {
                // Another screen took over without the login flow handing it off.
                ++generation; busy = false; prompt = null;
                if (operation != null) operation.cancel(true);
            }
        }
    }
}
