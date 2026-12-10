import embedded.bedrock.BedrockMotion;
import embedded.bedrock.BedrockMotion.Vector;
import embedded.bedrock.MoveFixSettings;
import java.nio.file.*;

public final class MoveFixTest {
    static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
    static void near(float value, double expected, double tolerance) {
        check(Math.abs(value - expected) <= tolerance, value + " != " + expected);
    }
    public static void main(String[] args) throws Exception {
        near(BedrockMotion.groundSpeed(0.1F, 0.6F, false, false), 0.1, 1e-7);
        near(BedrockMotion.airSpeed(false), 0.02, 1e-8);
        near(BedrockMotion.airSpeed(true), 0.026, 1e-8);
        check(BedrockMotion.groundSpeed(0.1F,0.6F,true,false) < 0.1F,"Soul sand slowdown missing");
        near(BedrockMotion.groundSpeed(0.1F,0.6F,true,true),0.1,1e-7);
        Vector tiny = BedrockMotion.snap(new Vector(0.00002F,8e-9F,-0.00002F));
        check(tiny.x()!=0 && tiny.y()==0 && tiny.z()!=0,"Bedrock small-velocity threshold");
        Vector diagonal = BedrockMotion.inputVector(new Vector(0.70710677F*0.98F,0,0.70710677F*0.98F),0.1F,0);
        near((float)Math.hypot(diagonal.x(),diagonal.z()),0.098,1e-7);
        Vector sprintJump = BedrockMotion.jump(new Vector(0,0,0),0.42F,true,0);
        near(sprintJump.y(),0.42,1e-7); near(sprintJump.z(),0.2,1e-7);
        float y=0, maximum=0; Vector v=BedrockMotion.jump(new Vector(0,0,0),0.42F,false,0);
        for(int tick=0;tick<20;tick++) { y+=v.y(); maximum=Math.max(maximum,y); v=BedrockMotion.finishAir(v,null,-0.08F,1); }
        near(maximum,1.252203,3e-6);
        v=new Vector(0,0,0);
        for(int tick=0;tick<100;tick++) {
            v=BedrockMotion.accelerate(v,new Vector(0,0,0.98F),0.1F,0);
            v=BedrockMotion.finishAir(v,null,-0.08F,0.6F);
        }
        double damping=(double)(0.6F*0.91F),accel=(double)(0.98F*0.1F);
        near(v.z(),accel*damping/(1-damping),2e-7);
        Vector levitation=BedrockMotion.finishAir(new Vector(0,0,0),1,-0.08F,1);
        near(levitation.y(),0.0196,1e-7);
        var water=BedrockMotion.water(0,false,0.1F,false);
        near(water.speed(),0.02,1e-8); near(water.drag(),0.8,1e-7);
        near(BedrockMotion.finishWater(new Vector(0,0,0),water.drag(),false,null,-0.005F).y(),-0.005,1e-8);
        near(BedrockMotion.finishWater(new Vector(0,1,0),water.drag(),true,null,-0.005F).y(),0.8,1e-7);
        near(BedrockMotion.finishLava(new Vector(1,2,3),-0.02F).y(),0.98,1e-7);
        Vector noDrag=BedrockMotion.finishAir(new Vector(1,1,1),null,-.08F,1F,true,false,1F,0F,false);
        near(noDrag.x(),1,1e-7); near(noDrag.y(),.92F,1e-7);
        Vector discard=BedrockMotion.finishAir(new Vector(1,1,1),null,-.08F,.6F,true,false,1F,1F,true);
        near(discard.x(),1,1e-7); near(discard.y(),.92F,1e-7);
        near(BedrockMotion.modifiedFriction(.6F,0),1,1e-7);
        near(BedrockMotion.modifiedFriction(.6F,2),.2F,1e-7);
        Path game=Files.createTempDirectory("movefix-settings-");
        MoveFixSettings.load(game); check(!MoveFixSettings.enabled(),"Must default to disabled");
        check(!embedded.bedrock.ClientSettings.bedrock(),"Default protocol must be Java");
        MoveFixSettings.setEnabled(true); check(MoveFixSettings.active(),"Java mode enables MoveFix independently");
        check(!MoveFixSettings.bedrockSession(),"Java mode has no translator session");
        embedded.bedrock.ClientSettings.setBedrock(true);
        check(MoveFixSettings.active(),"Changing protocol preserves MoveFix");
        MoveFixSettings.prepare(32451); MoveFixSettings.disconnected(); MoveFixSettings.connecting("127.0.0.1",32451);
        check(MoveFixSettings.bedrockSession(),"Bridge selection survives pre-connect disconnect");
        MoveFixSettings.disconnected(); check(!MoveFixSettings.bedrockSession(),"Disconnect clears bridge identity");
        check(MoveFixSettings.active(),"Disconnect does not disable persistent MoveFix");
        MoveFixSettings.connecting("127.0.0.1",32451); check(!MoveFixSettings.bedrockSession(),"Selection must be single-use");
        MoveFixSettings.prepare(32451); MoveFixSettings.connecting("example.org",32451);
        check(!MoveFixSettings.bedrockSession() && MoveFixSettings.active(),"Remote Java uses MoveFix without translator data");
        MoveFixSettings.prepare(32451); MoveFixSettings.connecting("127.0.0.1",32452);
        check(!MoveFixSettings.bedrockSession(),"Wrong local port must not claim translator data");
        embedded.bedrock.ClientSettings.setBedrock(false);
        check(MoveFixSettings.active(),"Returning to Java preserves MoveFix");
        embedded.bedrock.ClientSettings.toggleFavorite(true);
        check(embedded.bedrock.ClientSettings.favorite(true),"Bedrock favorite");
        check(embedded.bedrock.ui.ClientProtocol.BEDROCK.matches("nethernet"),"Protocol search by transport");
        check(embedded.bedrock.ui.ClientProtocol.JAVA.matches("26.3"),"Protocol search by version");
        check(!embedded.bedrock.ui.ClientProtocol.JAVA.matches("基岩"),"Protocol search separates versions");
        check(Files.readString(game.resolve("bedrock-embedded/client-options.properties")).contains("bedrock-movefix=true"),"Persistence");
        MoveFixSettings.load(game.resolve("second-game")); check(!MoveFixSettings.enabled(),"Per-directory default");
        MoveFixSettings.load(game); check(MoveFixSettings.enabled(),"Restore persisted setting");
        check(!embedded.bedrock.ClientSettings.bedrock(),"Restore persisted Java protocol");
        check(embedded.bedrock.ClientSettings.favorite(true),"Restore favorite across game directory switch");
        MoveFixSettings.prepare(32451); MoveFixSettings.connecting("127.0.0.1",32451); MoveFixSettings.setEnabled(false);
        check(!MoveFixSettings.active() && MoveFixSettings.bedrockSession(),"Disabling motion does not change the connection");
        System.out.println("PASS: MoveFix motion scenarios, settings persistence, connection selection and cleanup");
    }
}
