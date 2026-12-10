package embedded.bedrock.runtime;

import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import net.raphimc.viabedrock.protocol.model.Position3f;
import net.raphimc.viabedrock.protocol.storage.EntityTracker;

public final class MotionWire {
    private static final ThreadLocal<Position3f> CORRECTION_DELTA=new ThreadLocal<>();
    private MotionWire() {}
    public static Position3f velocity(Position3f fallback, PacketWrapper packet) {
        MotionMailbox mailbox = RuntimeMain.motionMailbox();
        if (mailbox.isEmpty()) return fallback;
        Position3f position = packet.user().get(EntityTracker.class).getClientPlayer().position();
        float[] v=mailbox.take(position.x(),position.y(),position.z());
        return v == null ? fallback : new Position3f(v[0],v[1],v[2]);
    }
    public static Object rememberCorrection(Object value) {
        CORRECTION_DELTA.set((Position3f)value);return value;
    }
    public static void captureCorrection(PacketWrapper packet) {
        Position3f delta=CORRECTION_DELTA.get();CORRECTION_DELTA.remove();
        if(delta==null) return;
        Position3f p=packet.user().get(EntityTracker.class).getClientPlayer().position();
        RuntimeMain.motionMailbox().authoritative(new float[]{p.x(),p.y(),p.z(),delta.x(),delta.y(),delta.z()});
    }
}
