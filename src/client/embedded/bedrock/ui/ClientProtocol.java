package embedded.bedrock.ui;

import java.util.Locale;
import embedded.bedrock.ClientSettings;
import net.minecraft.client.resources.model.sprite.SpriteId;
import net.minecraft.resources.Identifier;

/** Versions actually supported by this embedded client. */
public enum ClientProtocol {
    JAVA("Java 26.3", "TCP", false),
    BEDROCK("Bedrock 1.26.60", "NetherNet", true);

    public final String title, transport;
    public final boolean bedrock;
    ClientProtocol(String title, String transport, boolean bedrock) {
        this.title = title; this.transport = transport; this.bedrock = bedrock;
    }
    public SpriteId icon() {
        return new SpriteId(Identifier.withDefaultNamespace("textures/atlas/blocks.png"),
                Identifier.withDefaultNamespace(bedrock ? "block/bedrock" : "block/grass_block_side"));
    }
    public boolean selected() { return ClientSettings.bedrock() == bedrock; }
    public boolean favorite() { return ClientSettings.favorite(bedrock); }
    public boolean matches(String query) {
        return (title + " " + transport + (bedrock ? " 基岩版" : " Java版")).toLowerCase(Locale.ROOT).contains(query);
    }
}
