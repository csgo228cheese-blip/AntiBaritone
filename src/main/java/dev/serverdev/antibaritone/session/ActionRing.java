package dev.serverdev.antibaritone.session;

import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicLongArray;

/**
 * Single-producer / single-consumer ring of action samples (digging, placing).
 *
 * <p>An action stores the sequence numbers of the newest rotation and position samples at capture
 * time, so a detector can reconstruct exactly which look and where the player had when the action
 * was sent, even when the packet order inside one tick is unusual.</p>
 */
public final class ActionRing {

    public static final int CAPACITY = 128;
    private static final int MASK = CAPACITY - 1;

    private final byte[] kind = new byte[CAPACITY];
    private final int[] x = new int[CAPACITY];
    private final int[] y = new int[CAPACITY];
    private final int[] z = new int[CAPACITY];
    private final byte[] face = new byte[CAPACITY];
    private final float[] cursorX = new float[CAPACITY];
    private final float[] cursorY = new float[CAPACITY];
    private final float[] cursorZ = new float[CAPACITY];
    private final long[] nano = new long[CAPACITY];
    private final int[] tick = new int[CAPACITY];
    private final long[] rotationSeq = new long[CAPACITY];
    private final long[] positionSeq = new long[CAPACITY];
    private final boolean[] sprinting = new boolean[CAPACITY];
    private final boolean[] sneaking = new boolean[CAPACITY];
    private final boolean[] onGround = new boolean[CAPACITY];
    private final AtomicLongArray published = new AtomicLongArray(CAPACITY);
    private final AtomicLong head = new AtomicLong();

    @SuppressWarnings("checkstyle:ParameterNumber")
    public long write(ActionKind actionKind, int blockX, int blockY, int blockZ, int blockFace,
                      float cursorX, float cursorY, float cursorZ,
                      long nano, int tick, long rotationSeq, long positionSeq,
                      boolean sprinting, boolean sneaking, boolean onGround) {
        long seq = head.getAndIncrement();
        int slot = (int) (seq & MASK);
        published.set(slot, 0L);
        this.kind[slot] = (byte) actionKind.ordinal();
        this.x[slot] = blockX;
        this.y[slot] = blockY;
        this.z[slot] = blockZ;
        this.face[slot] = (byte) blockFace;
        this.cursorX[slot] = cursorX;
        this.cursorY[slot] = cursorY;
        this.cursorZ[slot] = cursorZ;
        this.nano[slot] = nano;
        this.tick[slot] = tick;
        this.rotationSeq[slot] = rotationSeq;
        this.positionSeq[slot] = positionSeq;
        this.sprinting[slot] = sprinting;
        this.sneaking[slot] = sneaking;
        this.onGround[slot] = onGround;
        published.set(slot, seq + 1);
        return seq;
    }

    public long head() {
        return head.get();
    }

    public long oldestReadable() {
        long headNow = head.get();
        return Math.max(0L, headNow - CAPACITY);
    }

    public boolean read(long seq, ActionSample out) {
        int slot = (int) (seq & MASK);
        if (published.get(slot) != seq + 1) {
            return false;
        }
        out.set(ActionKind.values()[kind[slot]], x[slot], y[slot], z[slot], face[slot],
                cursorX[slot], cursorY[slot], cursorZ[slot], nano[slot], tick[slot],
                rotationSeq[slot], positionSeq[slot], sprinting[slot], sneaking[slot],
                onGround[slot], seq);
        return true;
    }

    /** Reads the newest action of {@code kind} at or after {@code minSeq}. */ 
    public boolean latestOfKind(ActionKind kind, long minSeq, ActionSample out) {
        long from = head.get() - 1;
        long oldest = Math.max(oldestReadable(), minSeq);
        for (long seq = from; seq >= oldest; seq--) {
            if (read(seq, out) && out.kind() == kind) {
                return true;
            }
        }
        return false;
    }

    public boolean latest(ActionSample out) {
        long seq = head.get() - 1;
        return seq >= 0 && read(seq, out);
    }

    public void clear() {
        head.set(0L);
        for (int i = 0; i < CAPACITY; i++) {
            published.set(i, 0L);
        }
    }
}