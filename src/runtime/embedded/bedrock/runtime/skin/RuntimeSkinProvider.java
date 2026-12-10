package embedded.bedrock.runtime.skin;

import java.util.UUID;
import com.viaversion.viaversion.api.connection.UserConnection;
import net.raphimc.viabedrock.protocol.model.SkinData;
import net.raphimc.viabedrock.protocol.provider.SkinProvider;
import net.raphimc.viaproxy.proxy.session.ProxyConnection;

/** Uses ViaBedrock's decoded player-list and player-skin packets, without utility-plugin payloads. */
public final class RuntimeSkinProvider extends SkinProvider {
    private final SkinMailbox mailbox;
    public RuntimeSkinProvider(SkinMailbox mailbox) {this.mailbox=mailbox;}
    @Override public void setSkin(UserConnection user,UUID player,SkinData skin) {
        // ViaBedrock runs on the backend channel; the accepted session is its Java frontend.
        ProxyConnection connection=ProxyConnection.fromUserConnection(user);
        if(connection==null) return;
        Object channel=connection.getC2P();
        if(!mailbox.accepts(channel)) return;
        mailbox.put(channel,player,SkinImages.snapshot(player,skin));
    }
}
