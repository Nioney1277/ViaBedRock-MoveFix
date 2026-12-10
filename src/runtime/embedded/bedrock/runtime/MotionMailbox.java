package embedded.bedrock.runtime;

import java.util.ArrayDeque;
import java.util.function.LongSupplier;

/** Ordered in-process frames; never substitute a velocity for a different reported position. */
public final class MotionMailbox {
    private record Frame(float[] values, long time) {}
    private final ArrayDeque<Frame> frames = new ArrayDeque<>();
    private final LongSupplier clock;
    private boolean mode;
    private long modeTime;
    private float[] correction;
    private long correctionTime;
    public MotionMailbox() { this(System::nanoTime); }
    public MotionMailbox(LongSupplier clock) { this.clock = clock; }
    public synchronized void publish(float[] frame) {
        if (frame == null || frame.length != 7) throw new IllegalArgumentException("Expected position, velocity, enabled");
        for (float value : frame) if (!Float.isFinite(value)) throw new IllegalArgumentException("Non-finite motion");
        if (frame[6] != 0 && frame[6] != 1) throw new IllegalArgumentException("Invalid enabled flag");
        while (frames.size() >= 128) frames.removeFirst();
        frames.addLast(new Frame(frame.clone(), clock.getAsLong()));
        mode=frame[6]==1;modeTime=clock.getAsLong();
    }
    public synchronized boolean isEmpty() { expire(); return frames.isEmpty(); }
    public synchronized void clear() { frames.clear(); mode=false;correction=null; }
    public synchronized void authoritative(float[] value) {
        if(value==null || value.length!=6) throw new IllegalArgumentException("Expected authoritative position and velocity");
        for(float f:value) if(!Float.isFinite(f)) throw new IllegalArgumentException("Non-finite correction");
        if(!mode || clock.getAsLong()-modeTime>2_000_000_000L) return;
        frames.clear(); correction=value.clone(); correctionTime=clock.getAsLong();
    }
    public synchronized float[] takeCorrection(float x,float y,float z) {
        float[] value=correction; correction=null; frames.clear();
        if(value==null || clock.getAsLong()-correctionTime>2_000_000_000L) return null;
        if(!same(value[0],x)||!same(value[1],y)||!same(value[2],z)) return null;
        return new float[]{value[3],value[4],value[5]};
    }
    private static boolean same(float a,float b) {return Float.isFinite(b)&&Math.abs(a-b)<=Math.max(Math.ulp(a),Math.ulp(b))*2;}
    private void expire() {
        long now = clock.getAsLong();
        while (!frames.isEmpty() && now - frames.peekFirst().time() > 2_000_000_000L) frames.removeFirst();
    }
    public synchronized float[] take(float x, float y, float z) {
        expire();
        Frame match = null;
        for (Frame f : frames) {
            float[] v=f.values();
            if (v[0]==x && v[1]==y && v[2]==z) { match=f; break; }
        }
        if (match == null) return null;
        while (frames.removeFirst() != match) { /* discard older frames skipped by a transition */ }
        float[] v=match.values();
        return v[6] == 1 ? new float[]{v[3],v[4],v[5]} : null;
    }
}
