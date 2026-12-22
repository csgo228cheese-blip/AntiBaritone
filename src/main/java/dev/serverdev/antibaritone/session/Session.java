package dev.serverdev.antibaritone.session;

import dev.serverdev.antibaritone.config.AntiBaritoneConfig;
import dev.serverdev.antibaritone.detect.Family;
import dev.serverdev.antibaritone.eval.Assessment;
import dev.serverdev.antibaritone.math.SensitivityEstimator;

import java.util.List;
import java.util.UUID;

/**
 * All captured state of one player plus the detectors that judge it.
 *
 * <p>Producers (the PacketEvents thread and Bukkit event handlers) only append to the rings and
 * update a handful of volatile flags. Every analysis runs on the server main thread through
 * {@link #evaluate(long, AntiBaritoneConfig)}.</p>
 */
public final class Session {

    /**
     * Movement families do not judge a player who has just placed a normal (non-canonical) block:
     * building straight lines is geometrically identical to pathfinding, and Baritone's own builder is
     * recognised by {@code placement-aim} (canonical quarter-height placements), which disables this
     * suppression.
     */
    public static final int PLACEMENT_SUPPRESSION_TICKS = 20;

    private final UUID uuid;
    private final String name;
    private final RotationRing rotations = new RotationRing();
    private final PositionRing positions = new PositionRing();
    private final ActionRing actions = new ActionRing();
    private final SensitivityEstimator sensitivity = new SensitivityEstimator();
    private final Assessment assessment;
    private final List<Family> families;

    private volatile float yaw;
    private volatile float pitch;
    private volatile double x;
    private volatile double y;
    private volatile double z;
    private volatile boolean onGround;
    private volatile boolean sprinting;
    private volatile boolean sneaking;
    private volatile boolean gliding;
    private volatile boolean swimming;
    private volatile int tick;
    private volatile long joinNano;
    private volatile long invalidUntilNano;
    private volatile boolean hasRotation;
    private volatile boolean hasPosition;
    private volatile boolean bedrock;
    private volatile int inputFlags;
    private volatile int inputTick;
    private volatile int lastPlaceActionTick = -1;
    private volatile int lastPrecisePlacementTick = -1;

    private final java.util.ArrayDeque<PlacementRecord> placements = new java.util.ArrayDeque<>(16);

    public Session(UUID uuid, String name, Assessment assessment, List<Family> families) {
        this.uuid = uuid;
        this.name = name;
        this.assessment = assessment;
        this.families = families;
    }

    public UUID uuid() {
        return uuid;
    }

    public String name() {
        return name;
    }

    public RotationRing rotations() {
        return rotations;
    }

    public PositionRing positions() {
        return positions;
    }

    public ActionRing actions() {
        return actions;
    }

    public SensitivityEstimator sensitivity() {
        return sensitivity;
    }

    public Assessment assessment() {
        return assessment;
    }

    public List<Family> families() {
        return families;
    }

    public float yaw() {
        return yaw;
    }

    public float pitch() {
        return pitch;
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

    public boolean onGround() {
        return onGround;
    }

    public boolean sprinting() {
        return sprinting;
    }

    public boolean sneaking() {
        return sneaking;
    }

    public boolean gliding() {
        return gliding;
    }

    public boolean swimming() {
        return swimming;
    }

    public int tick() {
        return tick;
    }

    public long joinNano() {
        return joinNano;
    }

    public boolean hasRotation() {
        return hasRotation;
    }

    public boolean hasPosition() {
        return hasPosition;
    }

    public boolean bedrock() {
        return bedrock;
    }

    public void setBedrock(boolean bedrock) {
        this.bedrock = bedrock;
    }

    /** Records a confirmed block placement (main thread). */
    public void notePlaceAction(int tick) {
        if (tick > lastPlaceActionTick) {
            lastPlaceActionTick = tick;
        }
    }

    /** Records a placement that matched Baritone's canonical quarter-height geometry. */
    public void notePrecisePlacement(int tick) {
        if (tick > lastPrecisePlacementTick) {
            lastPrecisePlacementTick = tick;
        }
    }

    /**
     * True while the player is in an ordinary building action: a block was placed recently and the
     * placement was not a canonical Baritone placement. Movement families stay silent during that time.
     */
    public boolean placementSuppressesMovement(int currentTick) {
        int placed = lastPlaceActionTick;
        if (placed < 0) {
            return false;
        }
        int age = currentTick - placed;
        if (age < 0 || age > PLACEMENT_SUPPRESSION_TICKS) {
            return false;
        }
        return lastPrecisePlacementTick < placed;
    }

    /** Bit flags of the last {@code PLAYER_INPUT} packet; see {@link InputFlags}. */
    public int inputFlags() {
        return inputFlags;
    }

    public int inputTick() {
        return inputTick;
    }

    public void onInput(int flags, int tick) {
        this.inputFlags = flags;
        this.inputTick = tick;
    }

    public void markJoined(long nano) {
        this.joinNano = nano;
        this.invalidUntilNano = nano;
    }

    /** Marks a window during which no judgement may be made (join, teleport, respawn, world change). */
    public void invalidateUntil(long nano) {
        this.invalidUntilNano = Math.max(this.invalidUntilNano, nano);
    }

    public boolean isValid(long nowNano, AntiBaritoneConfig config) {
        long warmup = config.evaluation().warmupMillis() * 1_000_000L;
        return nowNano - invalidUntilNano >= warmup;
    }

    // ---- producer side -------------------------------------------------------------------

    public void onRotation(float yaw, float pitch, long nano, int tick) {
        this.yaw = yaw;
        this.pitch = pitch;
        this.tick = tick;
        this.hasRotation = true;
        rotations.write(yaw, pitch, nano, tick);
    }

    public void onPosition(double x, double y, double z, long nano, int tick, boolean onGround) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.onGround = onGround;
        this.tick = tick;
        this.hasPosition = true;
        positions.write(x, y, z, nano, tick, onGround);
    }

    public long onAction(ActionKind kind, int blockX, int blockY, int blockZ, int face,
                         float cursorX, float cursorY, float cursorZ, long nano, int tick) {
        return actions.write(kind, blockX, blockY, blockZ, face, cursorX, cursorY, cursorZ,
                nano, tick, rotations.head() - 1, positions.head() - 1,
                sprinting, sneaking, onGround);
    }

    public void setSprinting(boolean sprinting) {
        this.sprinting = sprinting;
    }

    public void setSneaking(boolean sneaking) {
        this.sneaking = sneaking;
    }

    public void setGliding(boolean gliding) {
        this.gliding = gliding;
    }

    public void setSwimming(boolean swimming) {
        this.swimming = swimming;
    }

    /** Main thread only. */
    public void addPlacement(PlacementRecord record) {
        while (placements.size() >= 32) {
            placements.removeFirst();
        }
        placements.addLast(record);
    }

    /** Main thread only. */
    public PlacementRecord pollPlacement() {
        return placements.pollFirst();
    }

    public void tick(int tick) {
        this.tick = tick;
    }

    // ---- consumer side -------------------------------------------------------------------

    /** Feeds the sensitivity estimator from new samples. Main thread only. */
    public void feedSensitivity() {
        long head = rotations.head();
        if (lastSensitivitySeq < 0L) {
            lastSensitivitySeq = Math.max(0L, head - 64L);
        }
        long oldest = rotations.oldestReadable();
        if (lastSensitivitySeq < oldest) {
            lastSensitivitySeq = oldest;
            sensitivityHasPrev = false;
        }
        for (long seq = lastSensitivitySeq; seq < head; seq++) {
            if (!rotations.read(seq, sensitivityScratch)) {
                continue;
            }
            if (sensitivityHasPrev && sensitivityScratch.tick() - sensitivityPrevTick <= 2) {
                double dYaw = Math.abs(dev.serverdev.antibaritone.math.Angles.delta(
                        sensitivityPrevYaw, sensitivityScratch.yaw()));
                double dPitch = Math.abs(sensitivityScratch.pitch() - sensitivityPrevPitch);
                double delta = dYaw > 0.0005 ? dYaw : dPitch;
                sensitivity.sample(delta);
            }
            sensitivityPrevYaw = sensitivityScratch.yaw();
            sensitivityPrevPitch = sensitivityScratch.pitch();
            sensitivityPrevTick = sensitivityScratch.tick();
            sensitivityHasPrev = true;
        }
        lastSensitivitySeq = head;
    }

    private long lastSensitivitySeq = -1L;
    private final RotationSample sensitivityScratch = new RotationSample();
    private float sensitivityPrevYaw;
    private float sensitivityPrevPitch;
    private int sensitivityPrevTick;
    private boolean sensitivityHasPrev;

    /** Clears every ring, cursor and detector state. Used on teleport, respawn and world change. */
    public void resetDetectors() {
        rotations.clear();
        positions.clear();
        actions.clear();
        placements.clear();
        lastSensitivitySeq = -1L;
        sensitivityHasPrev = false;
        lastPlaceActionTick = -1;
        lastPrecisePlacementTick = -1;
        for (Family family : families) {
            family.reset();
        }
        assessment.reset();
        sensitivity.reset();
    }
}