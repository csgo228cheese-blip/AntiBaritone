package dev.serverdev.antibaritone.session;

/** Mutable view over one rotation ring slot. Reused by readers to avoid allocating per sample. */
public final class RotationSample {

    private float yaw;
    private float pitch;
    private long nano;
    private int tick;
    private long seq;

    void set(float yaw, float pitch, long nano, int tick, long seq) {
        this.yaw = yaw;
        this.pitch = pitch;
        this.nano = nano;
        this.tick = tick;
        this.seq = seq;
    }

    public float yaw() {
        return yaw;
    }

    public float pitch() {
        return pitch;
    }

    public long nano() {
        return nano;
    }

    public int tick() {
        return tick;
    }

    public long seq() {
        return seq;
    }
}