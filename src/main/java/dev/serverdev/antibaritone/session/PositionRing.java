package dev.serverdev.antibaritone.session;

import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicLongArray;

/** Single-producer / single-consumer ring of position samples. See {@link RotationRing}. */
public final class PositionRing {

    public static final int CAPACITY = 512;
    private static final int MASK = CAPACITY - 1;

    private final double[] x = new double[CAPACITY];
    private final double[] y = new double[CAPACITY];
    private final double[] z = new double[CAPACITY];
    private final long[] nano = new long[CAPACITY];
    private final int[] tick = new int[CAPACITY];
    private final boolean[] onGround = new boolean[CAPACITY];
    private final AtomicLongArray published = new AtomicLongArray(CAPACITY);
    private final AtomicLong head = new AtomicLong();

    public long write(double x, double y, double z, long nano, int tick, boolean onGround) {
        long seq = head.getAndIncrement();
        int slot = (int) (seq & MASK);
        published.set(slot, 0L);
        this.x[slot] = x;
        this.y[slot] = y;
        this.z[slot] = z;
        this.nano[slot] = nano;
        this.tick[slot] = tick;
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

    public boolean read(long seq, PositionSample out) {
        int slot = (int) (seq & MASK);
        if (published.get(slot) != seq + 1) {
            return false;
        }
        out.set(x[slot], y[slot], z[slot], nano[slot], tick[slot], onGround[slot], seq);
        return true;
    }

    public boolean latest(PositionSample out) {
        long seq = head.get() - 1;
        return seq >= 0 && read(seq, out);
    }

    public boolean readLatestAtOrBefore(long seq, PositionSample out) {
        long from = Math.min(seq, head.get() - 1);
        long oldest = oldestReadable();
        for (long s = from; s >= oldest; s--) {
            if (read(s, out)) {
                return true;
            }
        }
        return false;
    }

    public void clear() {
        head.set(0L);
        for (int i = 0; i < CAPACITY; i++) {
            published.set(i, 0L);
        }
    }
}