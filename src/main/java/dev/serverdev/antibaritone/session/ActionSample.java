package dev.serverdev.antibaritone.session;

/** Mutable view over one action ring slot. */
public final class ActionSample {

    private ActionKind kind;
    private int x;
    private int y;
    private int z;
    private int face;
    private float cursorX;
    private float cursorY;
    private float cursorZ;
    private long nano;
    private int tick;
    private long rotationSeq;
    private long positionSeq;
    private boolean sprinting;
    private boolean sneaking;
    private boolean onGround;
    private long seq;

    @SuppressWarnings("checkstyle:ParameterNumber")
    void set(ActionKind kind, int x, int y, int z, int face,
             float cursorX, float cursorY, float cursorZ, long nano, int tick,
             long rotationSeq, long positionSeq, boolean sprinting, boolean sneaking,
             boolean onGround, long seq) {
        this.kind = kind;
        this.x = x;
        this.y = y;
        this.z = z;
        this.face = face;
        this.cursorX = cursorX;
        this.cursorY = cursorY;
        this.cursorZ = cursorZ;
        this.nano = nano;
        this.tick = tick;
        this.rotationSeq = rotationSeq;
        this.positionSeq = positionSeq;
        this.sprinting = sprinting;
        this.sneaking = sneaking;
        this.onGround = onGround;
        this.seq = seq;
    }

    public ActionKind kind() {
        return kind;
    }

    public int x() {
        return x;
    }

    public int y() {
        return y;
    }

    public int z() {
        return z;
    }

    /** PacketEvents {@code BlockFace} id, or -1 when unknown. */
    public int face() {
        return face;
    }

    public float cursorX() {
        return cursorX;
    }

    public float cursorY() {
        return cursorY;
    }

    public float cursorZ() {
        return cursorZ;
    }

    public long nano() {
        return nano;
    }

    public int tick() {
        return tick;
    }

    public long rotationSeq() {
        return rotationSeq;
    }

    public long positionSeq() {
        return positionSeq;
    }

    public boolean sprinting() {
        return sprinting;
    }

    public boolean sneaking() {
        return sneaking;
    }

    public boolean onGround() {
        return onGround;
    }

    public long seq() {
        return seq;
    }

    public String blockKey() {
        return x + ":" + y + ":" + z;
    }
}