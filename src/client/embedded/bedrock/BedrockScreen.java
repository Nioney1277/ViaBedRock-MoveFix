package embedded.bedrock;

import java.util.List;
import java.util.Locale;
import embedded.bedrock.ui.base.VFPScreen;
import embedded.bedrock.ui.base.VFPTabbedScreen;
import embedded.bedrock.ui.base.list.VFPListEntry;
import embedded.bedrock.ui.settings.ActionListEntry;
import embedded.bedrock.ui.settings.BooleanListEntry;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** ViaFabricPlus settings lists, bound to the embedded client's motion and account options. */
public final class BedrockScreen extends VFPTabbedScreen<BedrockScreen.Group> {
    enum Group {
        GENERAL("常规"), BEDROCK("基岩版");
        final Component title;
        Group(String title) { this.title = Component.literal(title); }
    }
    private final Runnable continueConnection;
    private final boolean accountTab;
    private Button proceed;

    public BedrockScreen(Screen parent) { this(parent, null, false); }
    public BedrockScreen(Screen parent, Runnable continueConnection) { this(parent, continueConnection, true); }
    public BedrockScreen(Screen parent, Runnable continueConnection, boolean accountTab) {
        super(Component.literal("设置"), true);
        this.prevScreen = parent; this.continueConnection = continueConnection; this.accountTab = accountTab;
    }
    @Override protected void init() {
        try { ClientHooks.loadSettings(); }
        catch (java.io.IOException e) { VFPScreen.showToast(Component.literal("设置读取失败")); }
        super.init();
        if (continueConnection != null) {
            proceed = Button.builder(Component.literal("继续连接"), b -> continueConnection.run()).build();
            addFooter(proceed);
        }
        BedrockAccount.refresh();
    }
    @Override protected List<Group> tabs() { return List.of(Group.values()); }
    @Override protected Component tabTitle(Group tab) { return tab.title; }
    @Override protected Group initialTab() { return accountTab ? Group.BEDROCK : super.initialTab(); }
    @Override protected int entryHeight() { return (font.lineHeight + 2) * 2; }
    @Override protected int rowWidth(int width) { return Math.min(360, width - 20); }
    @Override protected int listBottomMargin() { return continueConnection == null ? 5 : FOOTER_HEIGHT; }
    private VFPListEntry motion() {
        return new BooleanListEntry(Component.literal("BedRock MoveFix"), MoveFixSettings::enabled, () -> {
            try { MoveFixSettings.setEnabled(!MoveFixSettings.enabled()); MoveFixHooks.resetMotion(); }
            catch (java.io.IOException e) { VFPScreen.showToast(Component.literal("MoveFix 设置保存失败")); }
        });
    }
    private VFPListEntry account() {
        return new ActionListEntry(Component.literal("微软 / Xbox 账号"), () -> Component.literal(
                BedrockAccount.busy() ? "正在处理…" : BedrockAccount.signedIn() ? BedrockAccount.name() : "点击登录"),
                () -> BedrockAccount.login(this));
    }
    private VFPListEntry logout() {
        return new ActionListEntry(Component.literal("退出基岩账号"), () -> Component.literal(
                BedrockAccount.busy() ? "正在处理…" : BedrockAccount.signedIn() ? "退出" : "未登录"),
                () -> { if (BedrockAccount.signedIn()) BedrockAccount.logout(); });
    }
    @Override protected List<VFPListEntry> entries(Group tab) {
        return tab == Group.GENERAL ? List.of(motion()) : List.of(account(), logout());
    }
    @Override protected List<VFPListEntry> results(String query) {
        return tabs().stream().flatMap(tab -> entries(tab).stream())
                .filter(entry -> entry.getNarration().getString().toLowerCase(Locale.ROOT).contains(query)).toList();
    }
    @Override public void tick() {
        super.tick();
        if (proceed != null) proceed.active = !BedrockAccount.busy()
                && (!ClientSettings.bedrock() || BedrockAccount.signedIn());
    }
    @Override public void onClose() { ClientHooks.refresh(prevScreen); super.onClose(); }
}
