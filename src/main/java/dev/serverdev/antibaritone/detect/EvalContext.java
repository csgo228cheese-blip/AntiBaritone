package dev.serverdev.antibaritone.detect;

import dev.serverdev.antibaritone.config.AntiBaritoneConfig;
import dev.serverdev.antibaritone.session.PositionRing;
import dev.serverdev.antibaritone.session.PositionSample;
import dev.serverdev.antibaritone.session.RotationRing;
import dev.serverdev.antibaritone.session.RotationSample;
import dev.serverdev.antibaritone.session.Session;

/** Reusable context passed to every detector during one evaluation. Main thread only. */
public final class EvalContext {

    private Session session;
    private PlayerView player;
    private AntiBaritoneConfig config;
    private long nowNano;
    private boolean confined;
    private BlockProbe blocks = BlockProbe.NONE;

    private final RotationSample rotation = new RotationSample();
    private final PositionSample position = new PositionSample();

    public void set(Session session, PlayerView player, AntiBaritoneConfig config, long nowNano) {
        this.session = session;
        this.player = player;
        this.config = config;
        this.nowNano = nowNano;
    }

    public Session session() {
        return session;
    }

    public PlayerView player() {
        return player;
    }

    public AntiBaritoneConfig config() {
        return config;
    }

    /**
     * True when the player is boxed in on two opposite sides (a one-block-wide corridor). Centring on
     * a block column is then forced by collision, so the movement-geometry families cannot tell the
     * player apart from a pathfinder and must not judge.
     */
    public boolean confined() {
        return confined;
    }

    public void setConfined(boolean confined) {
        this.confined = confined;
    }

    /** World probe for collision-forced movement checks; {@link BlockProbe#NONE} when no world is bound. */
    public BlockProbe blocks() {
        return blocks;
    }

    public void setBlocks(BlockProbe blocks) {
        this.blocks = blocks == null ? BlockProbe.NONE : blocks;
    }

    public long nowNano() {
        return nowNano;
    }

    public void strike(String family, double weight, String detail) {
        session.assessment().addStrike(family, weight, nowNano, detail);
    }

    /**
     * Finds the rotation sample closest in time to {@code nano} within {@code radius} sequence numbers.
     *
     * <p>Vanilla sends the movement/rotation packet at the end of the player tick while interactions
     * are sent during the tick, so an action packet can arrive before the rotation that produced it.
     * Looking only backwards would pair an action with the previous tick's look.</p>
     */
    public RotationSample rotationNearest(long seq, long nano, int radius, long maxDistanceNanos) {
        long head = session.rotations().head();
        long bestSeq = -1L;
        long bestDistance = Long.MAX_VALUE;
        for (long candidate = Math.max(0L, seq - radius); candidate <= Math.min(head - 1L, seq + radius); candidate++) {
            if (!session.rotations().read(candidate, rotation)) {
                continue;
            }
            long distance = Math.abs(rotation.nano() - nano);
            if (distance < bestDistance) {
                bestDistance = distance;
                bestSeq = candidate;
            }
        }
        if (bestSeq < 0L || bestDistance > maxDistanceNanos) {
            return null;
        }
        return session.rotations().read(bestSeq, rotation) ? rotation : null;
    }

    /** Reads the newest rotation at or before {@code seq} into the shared sample. */
    public RotationSample rotationAt(long seq) {
        RotationRing ring = session.rotations();
        return ring.readLatestAtOrBefore(seq, rotation) ? rotation : null;
    }

    public RotationSample latestRotation() {
        RotationRing ring = session.rotations();
        return ring.latest(rotation) ? rotation : null;
    }

    public RotationSample rotationBefore(long seq) {
        return rotationAt(seq - 1);
    }

    public PositionSample positionAt(long seq) {
        PositionRing ring = session.positions();
        return ring.readLatestAtOrBefore(seq, position) ? position : null;
    }

    public PositionSample latestPosition() {
        PositionRing ring = session.positions();
        return ring.latest(position) ? position : null;
    }

    public double eyeY() {
        return session.y() + player.eyeHeight();
    }
}