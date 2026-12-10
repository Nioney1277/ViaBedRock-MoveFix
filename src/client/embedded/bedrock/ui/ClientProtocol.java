package embedded.bedrock.ui;

import java.util.Locale;
import embedded.bedrock.ClientSettings;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** Versions actually supported by this embedded client. */
public enum ClientProtocol {
    JAVA("Java 26.3", "TCP", false),
    BEDROCK("Bedrock 1.26.60", "NetherNet", true);

    public final String title, transport;
    public final boolean bedrock;
    ClientProtocol(String title, String transport, boolean bedrock) {
        this.title = title; this.transport = transport; this.bedrock = bedrock;
    }
    public Item icon() { return bedrock ? Items.BEDROCK : Items.GRASS_BLOCK; }
    public boolean selected() { return ClientSettings.bedrock() == bedrock; }
    public boolean favorite() { return ClientSettings.favorite(bedrock); }
    public boolean matches(String query) {
        return (title + " " + transport + (bedrock ? " 基岩版" : " Java版")).toLowerCase(Locale.ROOT).contains(query);
    }
}
