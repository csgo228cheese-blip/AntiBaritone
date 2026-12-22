package dev.serverdev.antibaritone.detect.family;

import dev.serverdev.antibaritone.config.AntiBaritoneConfig;
import dev.serverdev.antibaritone.detect.EvalContext;
import dev.serverdev.antibaritone.detect.Family;
import dev.serverdev.antibaritone.math.Angles;
import dev.serverdev.antibaritone.session.ActionKind;
import dev.serverdev.antibaritone.session.ActionSample;
import dev.serverdev.antibaritone.session.PositionSample;
import dev.serverdev.antibaritone.session.RotationSample;
import dev.serverdev.antibaritone.session.Session;

/**
 * Detects Baritone's locked-pitch mining.
 *
 * <p>Baritone does not aim at the block centre for every break. During a traverse preparation it
 * holds the pitch at 26 degrees ({@code MovementTraverse}), and when a shaft continues upwards it
 * reuses the existing look direction as long as the ray still hits the next block
 * ({@code remainWithExistingLookDirection} / {@code reachable}). The pitch therefore stays bit-identical
 * for the whole break while the yaw jitters every tick from {@code randomLooking113} and the crosshair
 * sits away from the block centre. A human mining a block either stops sending rotation packets
 * (still mouse) or moves both axes smoothly in one direction; it does not hold a flat pitch and
 * oscillate the yaw for several blocks in a row.</p>
 *
 * <p>A strike needs either two distinct blocks at different heights broken with the same locked pitch,
 * or three distinct blocks broken at the locked 26-degree traverse pitch. Both shapes are present in
 * real Baritone tree-chopping captures; smooth mouse sweeps, centre-aimed digs and single blocks are
 * rejected.</p>
 */
public final class PitchLockFamily implements Family {

    public static final String ID = "pitch-lock";

    private static final int CAPACITY = 64;
    private static final double DELTA_EPSILON = 0.01;

    private final ActionSample action = new ActionSample();
    private final PositionSample position = new PositionSample();
    private final RotationSample rotation = new RotationSample();

    private final long[] lockTimes = new long[CAPACITY];
    private final double[] lockPitches = new double[CAPACITY];
    private final int[] lockX = new int[CAPACITY];
    private final int[] lockY = new int[CAPACITY];
    private final int[] lockZ = new int[CAPACITY];
    private final int[] seenYs = new int[CAPACITY];
    private int lockCount;
    private int lockCursor;

    private long lastActionSeq = -1L;
    private boolean hasStart;
    private int startX;
    private int startY;
    private int startZ;
    private long startRotationSeq;
    private long startPositionSeq;
    private boolean startSneaking;

    private long nextEligibleNano;
    private long evaluated;
    private long qualifying;
    private long fired;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean enabled(AntiBaritoneConfig config) {
        return config.families().pitchLock().enabled();
    }

    @Override
    public double weight(AntiBaritoneConfig config) {
        return config.families().pitchLock().weight();
    }

    @Override
    public void evaluate(EvalContext ctx) {
        AntiBaritoneConfig.PitchLock cfg = ctx.config().families().pitchLock();
        if (!cfg.enabled()) {
            return;
        }
        Session session = ctx.session();
        long head = session.actions().head();
        if (lastActionSeq < 0L) {
            lastActionSeq = Math.max(0L, head - 16L);
        }
        if (lastActionSeq >= head) {
            return;
        }
        for (long seq = lastActionSeq; seq < head; seq++) {
            if (!session.actions().read(seq, action)) {
                continue;
            }
            switch (action.kind()) {
                case DIG_START -> {
                    hasStart = true;
                    startX = action.x();
                    startY = action.y();
                    startZ = action.z();
                    startRotationSeq = action.rotationSeq();
                    startPositionSeq = action.positionSeq();
                    startSneaking = action.sneaking();
                }
                case DIG_ABORT -> hasStart = false;
                case DIG_FINISH -> {
                    if (hasStart) {
                        evaluated++;
                        inspect(ctx, cfg, session);
                    }
                    hasStart = false;
                }
                default -> {
                }
            }
        }
        lastActionSeq = head;
    }

    private void inspect(EvalContext ctx, AntiBaritoneConfig.PitchLock cfg, Session session) {
        if (ctx.nowNano() < nextEligibleNano) {
            return;
        }
        if (!session.positions().readLatestAtOrBefore(startPositionSeq, position)) {
            return;
        }
        long finishSeq = action.rotationSeq();
        int samples = 0;
        double pitchSum = 0.0;
        double minPitch = Double.MAX_VALUE;
        double maxPitch = -Double.MAX_VALUE;
        double yawMovement = 0.0;
        int reversals = 0;
        int lastSign = 0;
        float previousYaw = Float.NaN;
        boolean hasFirst = false;
        float firstYaw = 0.0F;
        float firstPitch = 0.0F;
        for (long seq = startRotationSeq + 1; seq <= finishSeq; seq++) {
            if (!session.rotations().read(seq, rotation)) {
                continue;
            }
            if (!hasFirst) {
                firstYaw = rotation.yaw();
                firstPitch = rotation.pitch();
                hasFirst = true;
            }
            samples++;
            pitchSum += rotation.pitch();
            minPitch = Math.min(minPitch, rotation.pitch());
            maxPitch = Math.max(maxPitch, rotation.pitch());
            if (!Float.isNaN(previousYaw)) {
                double delta = Angles.delta(previousYaw, rotation.yaw());
                yawMovement += Math.abs(delta);
                if (Math.abs(delta) > DELTA_EPSILON) {
                    int sign = delta > 0.0 ? 1 : -1;
                    if (lastSign != 0 && sign != lastSign) {
                        reversals++;
                    }
                    lastSign = sign;
                }
            }
            previousYaw = rotation.yaw();
        }
        if (!hasFirst || samples < cfg.minSamples()) {
            return;
        }
        double spread = maxPitch - minPitch;
        if (spread > cfg.maxPitchSpreadDeg() || yawMovement < cfg.minYawMovementDeg()
                || reversals < cfg.minYawReversals()) {
            return;
        }
        double meanPitch = pitchSum / samples;

        double eyeX = position.x();
        double eyeY = position.y() + (startSneaking ? 1.27 : 1.62);
        double eyeZ = position.z();
        double centerX = startX + 0.5;
        double centerY = startY + 0.5;
        double centerZ = startZ + 0.5;
        double horizontal = Angles.horizontalDistance(eyeX, eyeZ, centerX, centerZ);
        if (horizontal < 1.0E-4) {
            return;
        }
        double yawError = Angles.absDelta(Angles.yawTo(eyeX, eyeZ, centerX, centerZ), firstYaw);
        double pitchError = Math.abs(Angles.pitchTo(eyeY, centerY, horizontal) - firstPitch);
        if (yawError <= cfg.centreYawToleranceDeg() && pitchError <= cfg.centrePitchToleranceDeg()) {
            // Centre-aimed digs belong to block-aim; keeping the two families disjoint avoids
            // double-counting one pattern as two independent signals.
            return;
        }

        qualifying++;
        long nowNano = ctx.nowNano();
        long windowNanos = cfg.windowMillis() * 1_000_000L;
        addLock(nowNano, meanPitch, startX, startY, startZ);
        int blocks = distinctBlocksAtPitch(meanPitch, nowNano, windowNanos, cfg.pitchMatchDeg());
        int heights = distinctHeightsAtPitch(meanPitch, nowNano, windowNanos, cfg.pitchMatchDeg());
        boolean vertical = blocks >= cfg.requiredTargets() && heights >= 2;
        boolean traverse = Math.abs(meanPitch - cfg.traversePitchDeg()) <= cfg.traversePitchToleranceDeg()
                && blocks >= cfg.requiredTraverseTargets();
        if (!vertical && !traverse) {
            return;
        }
        fired++;
        String detail = vertical
                ? String.format(java.util.Locale.ROOT, "locked pitch %.2f across %d blocks at %d heights",
                meanPitch, blocks, heights)
                : String.format(java.util.Locale.ROOT, "locked %.2f degree pitch on %d blocks",
                meanPitch, blocks);
        ctx.strike(ID, cfg.weight(), detail);
        clearLocks();
        nextEligibleNano = nowNano + cfg.cooldownMillis() * 1_000_000L;
    }

    private void addLock(long nano, double pitch, int x, int y, int z) {
        int slot = lockCursor;
        lockTimes[slot] = nano;
        lockPitches[slot] = pitch;
        lockX[slot] = x;
        lockY[slot] = y;
        lockZ[slot] = z;
        lockCursor = (lockCursor + 1) % CAPACITY;
        if (lockCount < CAPACITY) {
            lockCount++;
        }
    }

    private int distinctBlocksAtPitch(double pitch, long nowNano, long windowNanos, double tolerance) {
        int blocks = 0;
        for (int i = 0; i < lockCount; i++) {
            int slot = slotFromNewest(i);
            if (nowNano - lockTimes[slot] > windowNanos) {
                continue;
            }
            if (Math.abs(lockPitches[slot] - pitch) > tolerance) {
                continue;
            }
            boolean duplicate = false;
            for (int j = 0; j < i; j++) {
                int newer = slotFromNewest(j);
                if (Math.abs(lockPitches[newer] - pitch) > tolerance) {
                    continue;
                }
                if (lockX[newer] == lockX[slot] && lockY[newer] == lockY[slot] && lockZ[newer] == lockZ[slot]) {
                    duplicate = true;
                    break;
                }
            }
            if (!duplicate) {
                blocks++;
            }
        }
        return blocks;
    }

    private int distinctHeightsAtPitch(double pitch, long nowNano, long windowNanos, double tolerance) {
        int heights = 0;
        for (int i = 0; i < lockCount; i++) {
            int slot = slotFromNewest(i);
            if (nowNano - lockTimes[slot] > windowNanos) {
                continue;
            }
            if (Math.abs(lockPitches[slot] - pitch) > tolerance) {
                continue;
            }
            boolean seen = false;
            for (int j = 0; j < heights; j++) {
                if (seenYs[j] == lockY[slot]) {
                    seen = true;
                    break;
                }
            }
            if (!seen) {
                seenYs[heights++] = lockY[slot];
            }
        }
        return heights;
    }

    private int slotFromNewest(int offset) {
        return (lockCursor - 1 - offset + CAPACITY) % CAPACITY;
    }

    private void clearLocks() {
        lockCount = 0;
        lockCursor = 0;
    }

    @Override
    public Family newInstance() {
        return new PitchLockFamily();
    }

    @Override
    public void reset() {
        lastActionSeq = -1L;
        hasStart = false;
        clearLocks();
        nextEligibleNano = 0L;
        evaluated = 0L;
        qualifying = 0L;
        fired = 0L;
    }

    @Override
    public String stats() {
        return "evaluated=" + evaluated + " qualifying=" + qualifying + " fired=" + fired
                + " locks=" + lockCount;
    }
}
