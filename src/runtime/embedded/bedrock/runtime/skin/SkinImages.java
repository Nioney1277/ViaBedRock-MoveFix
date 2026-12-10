package embedded.bedrock.runtime.skin;

import java.awt.image.BufferedImage;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import com.viaversion.viaversion.libs.gson.JsonParser;
import net.raphimc.viabedrock.protocol.model.SkinData;

/** Converts ordinary Bedrock skin atlases into bounded, loader-neutral ARGB snapshots. */
public final class SkinImages {
    private static final Set<String> HUMANOIDS=Set.of("geometry.humanoid", "geometry.humanoid.custom",
            "geometry.humanoid.customslim", "geometry.humanoid.slim");
    public record Pixels(int width,int height,int[] argb) {}
    private SkinImages() {}

    public static Object[] snapshot(UUID player,SkinData skin) {
        if(skin==null || skin.persona()) return new Object[]{player};
        String geometry="";
        String patch=skin.skinResourcePatch();
        if(patch!=null&&!patch.isBlank()) {
            if(patch.length()>8192) return new Object[]{player};
            try {geometry=JsonParser.parseString(patch).getAsJsonObject().getAsJsonObject("geometry")
                    .get("default").getAsString().toLowerCase(Locale.ROOT);}
            catch(RuntimeException invalid) {return new Object[]{player};}
            if(!HUMANOIDS.contains(geometry)) return new Object[]{player};
        }
        Pixels body=body(skin.skinData());
        if(body==null) return new Object[]{player};
        Pixels cape=cape(skin.capeData());
        boolean slim="slim".equalsIgnoreCase(skin.armSize()) || geometry.endsWith("slim");
        if(skin.skinData().getHeight()*2==skin.skinData().getWidth()) slim=false;
        return new Object[]{player,body.width(),body.height(),body.argb(),
                cape==null?0:cape.width(),cape==null?0:cape.height(),cape==null?new int[0]:cape.argb(),slim};
    }

    public static Pixels body(BufferedImage image) {
        if(image==null) return null;
        int width=image.getWidth(),height=image.getHeight();
        if(width<64 || width>512 || (width&(width-1))!=0 || height!=width&&height*2!=width) return null;
        int[] pixels=new int[width*width];
        image.getRGB(0,0,width,height,pixels,0,width);
        if(height==width) return new Pixels(width,width,pixels);
        int scale=width/64;
        // Old 64x32 layout has only right limbs. Build the mirrored left limbs at the same resolution.
        int[][] faces={{4,16,16,32,4,4},{8,16,16,32,4,4},{0,20,24,32,4,12},
                {4,20,16,32,4,12},{8,20,8,32,4,12},{12,20,16,32,4,12},
                {44,16,-8,32,4,4},{48,16,-8,32,4,4},{40,20,0,32,4,12},
                {44,20,-8,32,4,12},{48,20,-16,32,4,12},{52,20,-8,32,4,12}};
        for(int[] face:faces) {
            int x=face[0]*scale,y=face[1]*scale,w=face[4]*scale,h=face[5]*scale;
            int dx=(face[0]+face[2])*scale,dy=(face[1]+face[3])*scale;
            for(int row=0;row<h;row++)for(int col=0;col<w;col++)
                pixels[(dy+row)*width+dx+w-1-col]=pixels[(y+row)*width+x+col];
        }
        boolean opaqueHat=true;
        for(int y=0;y<32*scale&&opaqueHat;y++)for(int x=32*scale;x<width;x++)
            if((pixels[y*width+x]>>>24)<128) {opaqueHat=false;break;}
        if(opaqueHat)for(int y=0;y<16*scale;y++)for(int x=32*scale;x<width;x++)pixels[y*width+x]&=0xFFFFFF;
        return new Pixels(width,width,pixels);
    }

    public static Pixels cape(BufferedImage image) {
        if(image==null) return null;
        int width=image.getWidth(),height=image.getHeight();
        if(width==22&&height==17) {
            int[] data=new int[64*32];image.getRGB(0,0,width,height,data,0,64);
            return new Pixels(64,32,data);
        }
        if(width<64||width>512||(width&(width-1))!=0||height*2!=width) return null;
        return new Pixels(width,height,image.getRGB(0,0,width,height,null,0,width));
    }
}
