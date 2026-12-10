import embedded.bedrock.runtime.skin.*;
import embedded.bedrock.skin.SkinUpdate;
import com.viaversion.viaversion.api.connection.UserConnection;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.buffer.Unpooled;
import java.awt.image.BufferedImage;
import java.util.*;
import net.raphimc.viabedrock.protocol.model.SkinData;
import net.raphimc.viabedrock.protocol.types.BedrockTypes;

/** Focused headless checks of actual Bedrock wire data, pixel conversion and session ownership. */
public final class BedrockSkinTest {
    static void check(boolean ok,String why) {if(!ok)throw new AssertionError(why);}
    static SkinData skin(BufferedImage body,BufferedImage cape,String arm,String geometry,boolean persona) {
        return new SkinData("test","{\"geometry\":{\"default\":\""+geometry+"\"}}",body,List.of(),cape,
                "","","",false,persona,false,false,"cape","test",arm,"#0",List.of(),List.of(),false);
    }
    static BufferedImage image(int width,int height) {
        var image=new BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<height;y++)for(int x=0;x<width;x++)image.setRGB(x,y,0xA5120000|y<<8|x);
        return image;
    }
    public static void main(String[] args) throws Exception {
        UUID player=UUID.randomUUID();
        for(int width:new int[]{64,128,256,512}) {
            var body=image(width,width);var cape=image(width,width/2);
            SkinData skin=skin(body,cape,"slim","geometry.humanoid.customSlim",false);
            var wire=Unpooled.buffer();
            try {
                writeServerSkin(wire,skin);
                SkinData decoded=BedrockTypes.SKIN.read(wire);
                check(wire.readableBytes()==0,"Wire not fully consumed");
                SkinUpdate update=SkinUpdate.decode(SkinImages.snapshot(player,decoded));
                check(update!=null&&update.slim()&&update.width()==width,"HD/slim decode failed: "+width+", update="+update+", patch="+decoded.skinResourcePatch()+", persona="+decoded.persona()+", arm="+decoded.armSize()+", body="+decoded.skinData());
                check(Arrays.equals(update.body(),body.getRGB(0,0,width,width,null,0,width)),"Body ARGB changed");
                check(Arrays.equals(update.cape(),cape.getRGB(0,0,width,width/2,null,0,width)),"Cape ARGB changed");
            } finally {wire.release();}
        }
        var body=image(64,64);var smallCape=image(22,17);
        var normal=SkinUpdate.decode(SkinImages.snapshot(player,skin(body,smallCape,"wide","geometry.humanoid.custom",false)));
        check(normal!=null&&!normal.slim()&&normal.capeWidth()==64&&normal.capeHeight()==32,"Classic cape padding failed");
        check(normal.cape()[16*64+21]==smallCape.getRGB(21,16)&&normal.cape()[17*64]==0,"Cape padding damaged pixels");
        check(SkinUpdate.decode(SkinImages.snapshot(player,skin(body,null,"wide","geometry.humanoid",false))).cape().length==0,"Missing cape retained");
        for(String geometry:new String[]{"geometry.dragon","bad"})
            check(SkinImages.snapshot(player,skin(body,null,"wide",geometry,false)).length==1,"Custom geometry accepted");
        check(SkinImages.snapshot(player,skin(body,null,"wide","geometry.humanoid",true)).length==1,"Persona accepted");
        check(SkinImages.body(image(65,64))==null&&SkinImages.body(image(64,48))==null,"Invalid size accepted");
        check(SkinImages.cape(image(32,32))==null,"Invalid cape accepted");
        for(int scale:new int[]{1,2}) {
            var legacy=image(64*scale,32*scale);var converted=SkinImages.body(legacy);
            check(converted.height()==64*scale,"Legacy not expanded");
            // Check every pixel of the left leg front and left arm front, mirrored from right limbs.
            for(int y=0;y<12*scale;y++)for(int x=0;x<4*scale;x++) {
                check(converted.argb()[(52*scale+y)*64*scale+20*scale+x]==legacy.getRGB(8*scale-1-x,20*scale+y),"Left leg UV mismatch");
                check(converted.argb()[(52*scale+y)*64*scale+36*scale+x]==legacy.getRGB(48*scale-1-x,20*scale+y),"Left arm UV mismatch");
            }
            check(converted.argb()[40*scale*64*scale]==0,"Legacy second layer not clear");
            check(!SkinUpdate.decode(SkinImages.snapshot(player,skin(legacy,null,"slim","geometry.humanoid",false))).slim(),"Legacy slim invalid");
        }
        check(SkinUpdate.decode(new Object[]{player,64,64,new int[1],0,0,new int[0],false})==null,"Invalid pixel count accepted");
        check(SkinUpdate.decode(new Object[]{player,1024,1024,new int[0],0,0,new int[0],false})==null,"Oversized payload accepted");
        check(SkinUpdate.decode(new Object[]{player}).removal(),"Removal lost");
        mailbox(player);
        System.out.println("PASS: Bedrock server skin decoding, ARGB/HD/arms/capes, legacy UVs, fallback, payload bounds and session mailbox");
    }
    // Protocol 2225 server skin layout; upstream SKIN.write uses the older outbound layout.
    static void writeServerSkin(io.netty.buffer.ByteBuf out,SkinData skin) {
        BedrockTypes.STRING.write(out,skin.skinId());BedrockTypes.STRING.write(out,skin.skinResourcePatch());
        BedrockTypes.IMAGE.write(out,skin.skinData());BedrockTypes.UNSIGNED_VAR_INT.write(out,0);
        BedrockTypes.IMAGE.write(out,skin.capeData());
        for(String text:new String[]{skin.geometryData(),skin.geometryDataEngineVersion(),skin.animationData(),skin.capeId(),skin.fullSkinId()})
            BedrockTypes.STRING.write(out,text);
        out.writeByte(net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.persona_ArmSize_Type.Slim.getValue());
        out.writeIntLE(0xFF102030);BedrockTypes.UNSIGNED_VAR_INT.write(out,0);BedrockTypes.UNSIGNED_VAR_INT.write(out,0);
        out.writeBoolean(skin.premium()).writeBoolean(skin.persona()).writeBoolean(skin.capeOnClassic())
                .writeBoolean(skin.primaryUser()).writeBoolean(skin.overridingPlayerAppearance());
        BedrockTypes.STRING.write(out,"false");BedrockTypes.STRING.write(out,"");
    }
    static void mailbox(UUID player) {
        SkinMailbox mailbox=new SkinMailbox();
        Object owner=new Object(),stale=new Object();mailbox.bind(12345,owner);
        Object[] first=SkinImages.snapshot(player,skin(image(64,64),image(64,32),"wide","geometry.humanoid",false));
        mailbox.put(stale,player,first);check(mailbox.drain(12345,8).length==0,"Foreign channel accepted");
        mailbox.put(owner,player,first);mailbox.put(owner,player,new Object[]{player});
        check(mailbox.drain(12346,8).length==0,"Wrong port drained data");
        var updates=mailbox.drain(12345,8);check(updates.length==1&&updates[0].length==1,"Latest update not coalesced");
        for(int i=0;i<300;i++) {var uuid=new UUID(0,i);mailbox.put(owner,uuid,new Object[]{uuid});}
        int total=0;while((updates=mailbox.drain(12345,999)).length>0) {check(updates.length<=16,"Unbounded batch");total+=updates.length;}
        check(total==256,"Player bound failed");
        var large=SkinImages.snapshot(player,skin(image(512,512),image(512,256),"wide","geometry.humanoid",false));
        for(int i=0;i<50;i++) {var uuid=new UUID(1,i);var payload=large.clone();payload[0]=uuid;mailbox.put(owner,uuid,payload);}
        total=0;while((updates=mailbox.drain(12345,16)).length>0)total+=updates.length;
        check(total==21,"Pixel memory bound failed");
        mailbox.put(owner,player,first);mailbox.bind(12346,stale);check(mailbox.drain(12346,8).length==0,"Old session retained");
        mailbox.put(owner,player,first);check(mailbox.drain(12346,8).length==0,"Old channel accepted after switch");
        mailbox.clear();check(!mailbox.accepts(stale),"Clear retained owner");
        var channel=new EmbeddedChannel();var frontend=new EmbeddedChannel();
        try {
            mailbox.bind(12345,frontend);
            channel.attr(net.raphimc.viaproxy.proxy.session.ProxyConnection.PROXY_CONNECTION_ATTRIBUTE_KEY)
                    .set(new net.raphimc.viaproxy.proxy.session.ProxyConnection(null,frontend));
            var provider=new RuntimeSkinProvider(mailbox);
            var user=(UserConnection)java.lang.reflect.Proxy.newProxyInstance(UserConnection.class.getClassLoader(),
                    new Class<?>[]{UserConnection.class},(proxy,method,args)-> {
                        if(method.getName().equals("getChannel")) return channel;
                        throw new AssertionError("Unexpected provider dependency: "+method);
                    });
            provider.setSkin(user,player,skin(image(64,64),image(64,32),"slim","geometry.humanoid",false));
            check(SkinUpdate.decode(mailbox.drain(12345,8)[0]).slim(),"Provider did not publish");
            provider.setSkin(user,player,skin(image(64,64),null,"wide","geometry.humanoid",false));
            check(SkinUpdate.decode(mailbox.drain(12345,8)[0]).cape().length==0,"Provider cape removal failed");
            provider.setSkin(user,player,skin(image(64,64),null,"wide","geometry.dragon",false));
            check(mailbox.drain(12345,8)[0].length==1,"Provider fallback failed");
        } finally {channel.finishAndReleaseAll();frontend.finishAndReleaseAll();}
    }
}
