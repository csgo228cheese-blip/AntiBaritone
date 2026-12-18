package dev.serverdev.antibaritone.session;

import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicLongArray;

/**
 * Single-producer / single-consumer ring of rotation samples.
 *
 * <p>The producer is the PacketEvents thread of one player's channel; the consumer is the server
 * main thread. Each slot is published through a sequence array: the producer invalidates the slot,
 * writes the payload, then publishes the sequence with a volatile store. A reader only accepts a slot
 * whose published sequence matches, so a slot being overwritten is skipped instead of read torn.</p>
 */
public final class RotationRing {

    public static final int CAPACITY = 512;
    private static final int MASK = CAPACITY - 1;

    private final float[] yaw = new float[CAPACITY];
    private final float[] pitch = new float[CAPACITY];
    private final long[] nano = new long[CAPACITY];
    private final int[] tick = new int[CAPACITY];
    private final AtomicLongArray published = new AtomicLongArray(CAPACITY);
    private final AtomicLong head = new AtomicLong();

    public long write(float yaw, float pitch, long nano, int tick) {
        long seq = head.getAndIncrement();
        int slot = (int) (seq & MASK);
        published.set(slot, 0L);
        this.yaw[slot] = yaw;
        this.pitch[slot] = pitch;
        this.nano[slot] = nano;
        this.tick[slot] = tick;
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

    public boolean read(long seq, RotationSample out) {
        int slot = (int) (seq & MASK);
        if (published.get(slot) != seq + 1) {
            return false;
        }
        out.set(yaw[slot], pitch[slot], nano[slot], tick[slot], seq);
        return true;
    }

    /** Copies the newest readable sample, or returns false when the ring is empty. */
    public boolean latest(RotationSample out) {
        long seq = head.get() - 1;
        return seq >= 0 && read(seq, out);
    }

    /** Finds the newest sample at or before {@code seq}, skipping unpublished slots. */
    public boolean readLatestAtOrBefore(long seq, RotationSample out) {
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