import embedded.bedrock.ui.ClientProtocol;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Protocol icons must work in the menu before item components are bound to a world. */
public final class ProtocolIconTest {
    public static void main(String[] args) throws Exception {
        Class.forName("embedded.bedrock.ui.ProtocolSlot", false, ProtocolIconTest.class.getClassLoader()).getDeclaredMethods();
        checkIcons();
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        try {
            new ItemStack(Items.GRASS_BLOCK);
            throw new AssertionError("Expected the menu's unbound item component state");
        } catch (NullPointerException expected) {
            if (!"Components not bound yet".equals(expected.getMessage())) throw expected;
        }
        checkIcons();
        System.out.println("PASS: protocol icons resolve before bootstrap and with unbound menu item components");
    }
    private static void checkIcons() {
        for (ClientProtocol protocol : ClientProtocol.values()) {
            var sprite = protocol.icon();
            if (!sprite.atlasLocation().toString().equals("minecraft:textures/atlas/blocks.png"))
                throw new AssertionError("Incorrect icon atlas");
            String path = "/assets/" + sprite.texture().getNamespace() + "/textures/" + sprite.texture().getPath() + ".png";
            if (ProtocolIconTest.class.getResource(path) == null) throw new AssertionError("Missing icon " + path);
        }
    }
}
