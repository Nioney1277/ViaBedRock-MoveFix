package embedded.bedrock.skin;

import java.util.UUID;

/** Validates the JDK-only payload before any native allocation. */
public record SkinUpdate(UUID player,int width,int height,int[] body,int capeWidth,int capeHeight,int[] cape,boolean slim) {
    public boolean removal() {return body.length==0;}
    public static SkinUpdate decode(Object[] data) {
        if(data==null||data.length==0||!(data[0] instanceof UUID player)) return null;
        if(data.length==1) return new SkinUpdate(player,0,0,new int[0],0,0,new int[0],false);
        if(data.length!=8||!(data[1] instanceof Integer width)||!(data[2] instanceof Integer height)
                ||!(data[3] instanceof int[] body)||!(data[4] instanceof Integer capeWidth)
                ||!(data[5] instanceof Integer capeHeight)||!(data[6] instanceof int[] cape)||!(data[7] instanceof Boolean slim)) return null;
        if(!size(width)||height.intValue()!=width.intValue()||body.length!=width*height) return null;
        if(cape.length==0 ? capeWidth!=0||capeHeight!=0 : !size(capeWidth)||capeHeight*2!=capeWidth||cape.length!=capeWidth*capeHeight) return null;
        return new SkinUpdate(player,width,height,body,capeWidth,capeHeight,cape,slim);
    }
    private static boolean size(int value) {return value>=64&&value<=512&&(value&(value-1))==0;}
}
