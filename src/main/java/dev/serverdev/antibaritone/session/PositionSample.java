package dev.serverdev.antibaritone.session;

/** Mutable view over one position ring slot. */
public final class PositionSample {

    private double x;
    private double y;
    private double z;
    private long nano;
    private int tick;
    private boolean onGround;
    private long seq;

    void set(double x, double y, double z, long nano, int tick, boolean onGround, long seq) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.nano = nano;
        this.tick = tick;
        this.onGround = onGround;
        this.seq = seq;
    }

    public double x() {
        return x;
    }

    public double y() {
        return y;
    }

    public double z() {
        return z;
    }

    public long nano() {
        return nano;
    }

    public int tick() {
        return tick;
    }

    public boolean onGround() {
        return onGround;
    }

    public long seq() {
        return seq;
    }
}