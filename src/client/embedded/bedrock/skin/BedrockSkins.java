package embedded.bedrock.skin;

import com.mojang.blaze3d.platform.NativeImage;
import embedded.bedrock.MoveFixSettings;
import embedded.bedrock.RuntimeBridge;
import java.net.InetSocketAddress;
import java.util.LinkedHashMap;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

/** Owns server-provided textures on the client thread, independently of movement settings. */
public final class BedrockSkins {
    private static final System.Logger LOGGER=System.getLogger(BedrockSkins.class.getName());
    private static final int MAX_PLAYERS=256,MAX_BYTES=32*1024*1024;
    private static final LinkedHashMap<UUID,Entry> PLAYERS=new LinkedHashMap<>();
    private static int sessionPort=-1,bytes;
    private static long textureId;
    private static boolean warned;
    private record Entry(PlayerSkin skin,Identifier body,Identifier cape,int bytes) {}
    private BedrockSkins() {}

    private static int connectedPort() {
        int port=MoveFixSettings.activePort();
        if(port<=0) return -1;
        var connection=Minecraft.getInstance().getConnection();
        if(connection==null||!connection.getConnection().isConnected()) return -1;
        return connection.getConnection().getRemoteAddress() instanceof InetSocketAddress remote
                && remote.getAddress()!=null && remote.getAddress().isLoopbackAddress() && remote.getPort()==port ? port : -1;
    }
    public static PlayerSkin skin(UUID player) {
        if(sessionPort<=0||sessionPort!=connectedPort()) return null;
        Entry entry=PLAYERS.get(player);
        return entry==null?null:entry.skin();
    }
    public static void tick() {
        int port=connectedPort();
        if(port!=sessionPort) {clear();sessionPort=port;}
        if(port<=0) return;
        try {
            for(Object[] data:RuntimeBridge.drainSkins(port)) {
                SkinUpdate update=SkinUpdate.decode(data);
                if(update!=null) apply(update);
            }
        } catch(Exception failure) {
            if(!warned) {LOGGER.log(System.Logger.Level.WARNING,"Unable to update Bedrock skins",failure);warned=true;}
        }
    }
    private static void apply(SkinUpdate update) {
        Entry old=PLAYERS.remove(update.player());
        if(old!=null) release(old);
        if(update.removal()) return;
        int size=(update.body().length+update.cape().length)*4;
        while(!PLAYERS.isEmpty()&&(PLAYERS.size()>=MAX_PLAYERS||bytes+size>MAX_BYTES)) {
            var iterator=PLAYERS.values().iterator();Entry first=iterator.next();iterator.remove();release(first);
        }
        Identifier body=null,cape=null;
        TextureManager textures=Minecraft.getInstance().getTextureManager();
        try {
            body=upload(update.width(),update.height(),update.body());
            if(update.cape().length>0) cape=upload(update.capeWidth(),update.capeHeight(),update.cape());
            PlayerSkin skin=PlayerSkin.insecure(new ClientAsset.ResourceTexture(body,body),
                    cape==null?null:new ClientAsset.ResourceTexture(cape,cape),null,
                    update.slim()?PlayerModelType.SLIM:PlayerModelType.WIDE);
            PLAYERS.put(update.player(),new Entry(skin,body,cape,size));bytes+=size;
        } catch(RuntimeException failure) {
            if(body!=null) textures.release(body);
            if(cape!=null) textures.release(cape);
            throw failure;
        }
    }
    private static Identifier upload(int width,int height,int[] pixels) {
        Identifier id=Identifier.fromNamespaceAndPath("bedrock_embedded","skin/"+(++textureId));
        NativeImage image=new NativeImage(width,height,false);
        DynamicTexture texture=null;
        try {
            for(int y=0;y<height;y++)for(int x=0;x<width;x++)image.setPixel(x,y,pixels[y*width+x]);
            texture=new DynamicTexture(()->"Bedrock player skin "+id,image);
            Minecraft.getInstance().getTextureManager().register(id,texture);
            return id;
        } catch(RuntimeException failure) {
            if(texture==null) image.close(); else texture.close();
            throw failure;
        }
    }
    private static void release(Entry entry) {
        var textures=Minecraft.getInstance().getTextureManager();
        textures.release(entry.body());
        if(entry.cape()!=null) textures.release(entry.cape());
        bytes-=entry.bytes();
    }
    public static void clear() {
        for(Entry entry:PLAYERS.values()) release(entry);
        PLAYERS.clear();bytes=0;sessionPort=-1;warned=false;
    }
}
