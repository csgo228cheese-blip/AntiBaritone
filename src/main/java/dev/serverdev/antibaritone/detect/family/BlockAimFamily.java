package dev.serverdev.antibaritone.detect.family;

import dev.serverdev.antibaritone.config.AntiBaritoneConfig;
import dev.serverdev.antibaritone.detect.EvalContext;
import dev.serverdev.antibaritone.detect.Family;
import dev.serverdev.antibaritone.detect.TargetWindow;
import dev.serverdev.antibaritone.math.Angles;
import dev.serverdev.antibaritone.session.ActionKind;
import dev.serverdev.antibaritone.session.ActionSample;
import dev.serverdev.antibaritone.session.RotationSample;
import dev.serverdev.antibaritone.session.Session;

/**
 * Detects mining that is aimed at the exact 3D centre of the dug block.
 *
 * <p>Baritone removes a block by aiming its crosshair at the block's collision-shape centre
 * ({@code RotationUtils.reachableCenter}). The client quantises that aim to whole mouse pixels, so the
 * angular error left over is at most half a sensitivity step plus Baritone's {@code randomLooking}
 * jitter. A player aiming at the visible face of a block instead lands on a different point: the face
 * centre is 0.5 blocks away from the centre, which is several degrees at mining distance. Requiring
 * several distinct blocks, an aim that was either held or snapped onto the centre, and a tight
 * sensitivity-scaled tolerance makes this a high-confidence signal.</p>
 */
public final class BlockAimFamily implements Family {

    public static final String ID = "block-aim";

    private static final long MAX_ACTION_DELAY_NANOS = 150_000_000L;
    private static final int PRECISION_CAPACITY = 2048;

    private TargetWindow targets = new TargetWindow(128);
    private final long[] digTimes = new long[PRECISION_CAPACITY];
    private final boolean[] digPrecise = new boolean[PRECISION_CAPACITY];
    private int digCursor;
    private int digCount;
    private final ActionSample action = new ActionSample();

    private long lastActionSeq = -1L;
    private long evaluated;
    private long precise;
    private long fired;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean enabled(AntiBaritoneConfig config) {
        return config.families().blockAim().enabled();
    }

    @Override
    public double weight(AntiBaritoneConfig config) {
        return config.families().blockAim().weight();
    }

    @Override
    public void evaluate(EvalContext ctx) {
        AntiBaritoneConfig.BlockAim cfg = ctx.config().families().blockAim();
        if (!cfg.enabled()) {
            return;
        }
        ensureTargetCapacity(cfg.maxTargets());
        Session session = ctx.session();
        long head = session.actions().head();
        if (lastActionSeq < 0L) {
            lastActionSeq = Math.max(0L, head - 8L);
        }
        if (lastActionSeq >= head) {
            return;
        }
        for (long seq = lastActionSeq; seq < head; seq++) {
            if (!session.actions().read(seq, action)) {
                continue;
            }
            if (action.kind() != ActionKind.DIG_START) {
                continue;
            }
            evaluated++;
            inspect(ctx, cfg, session);
        }
        lastActionSeq = head;
    }

    private void inspect(EvalContext ctx, AntiBaritoneConfig.BlockAim cfg, Session session) {
        long actionNano = action.nano();
        RotationSample current = ctx.rotationNearest(action.rotationSeq(), actionNano, 3, MAX_ACTION_DELAY_NANOS);
        if (current == null) {
            return;
        }
        double yaw = current.yaw();
        double pitch = current.pitch();
        long rotationSeq = current.seq();

        double eyeX = session.x();
        double eyeY = session.y() + (action.sneaking() ? 1.27 : 1.62);
        double eyeZ = session.z();
        double centerX = action.x() + 0.5;
        double centerY = action.y() + 0.5;
        double centerZ = action.z() + 0.5;

        double distance = Angles.distance(eyeX, eyeY, eyeZ, centerX, centerY, centerZ);
        if (distance < cfg.minDistance() || distance > cfg.maxDistance()) {
            return;
        }
        double horizontal = Angles.horizontalDistance(eyeX, eyeZ, centerX, centerZ);
        if (horizontal < 1.0E-4) {
            return;
        }
        int digSlot = recordDig(ctx.nowNano());
        double expectedYaw = Angles.yawTo(eyeX, eyeZ, centerX, centerZ);
        double expectedPitch = Angles.pitchTo(eyeY, centerY, horizontal);
        double yawError = Angles.absDelta(expectedYaw, yaw);
        double pitchError = Math.abs(pitch - expectedPitch);

        double step = session.sensitivity().step(0.15);
        double quantisation = cfg.stepFactor() * step * 0.5;
        double yawTolerance = cfg.yawToleranceDeg() + quantisation;
        double pitchTolerance = cfg.pitchToleranceDeg() + quantisation;
        if (yawError > yawTolerance || pitchError > pitchTolerance) {
            return;
        }
        if (aimsAtFaceCentre(action.face(), eyeX, eyeY, eyeZ, centerX, centerY, centerZ, yaw, pitch, step)) {
            return;
        }

        if (cfg.requireSnap()) {
            RotationSample previous = ctx.rotationAt(rotationSeq - 1);
            if (previous == null || previous.seq() >= rotationSeq) {
                return;
            }
            double prevHorizontal = Angles.horizontalDistance(eyeX, eyeZ, centerX, centerZ);
            double prevExpectedYaw = Angles.yawTo(eyeX, eyeZ, centerX, centerZ);
            double prevExpectedPitch = Angles.pitchTo(eyeY, centerY, prevHorizontal);
            double prevYawError = Angles.absDelta(prevExpectedYaw, previous.yaw());
            double prevPitchError = Math.abs(previous.pitch() - prevExpectedPitch);
            boolean held = prevYawError <= yawTolerance && prevPitchError <= pitchTolerance;
            boolean snapped = Math.max(prevYawError, prevPitchError) >= cfg.snapPreviousErrorDeg();
            if (!held && !snapped) {
                return;
            }
        }

        precise++;
        digPrecise[digSlot] = true;
        String key = action.blockKey();
        if (targets.contains(key)) {
            return;
        }
        int distinct = targets.add(key, ctx.nowNano(), cfg.windowMillis() * 1_000_000L);
        if (distinct >= cfg.requiredTargets()
                && precisionRatio(ctx.nowNano(), cfg.windowMillis() * 1_000_000L) >= cfg.minPrecisionRatio()) {
            fired++;
            ctx.strike(ID, cfg.weight(), distinct + " precise mining targets");
            targets.clear();
        }
    }

    private int recordDig(long nano) {
        int slot = digCursor;
        digTimes[slot] = nano;
        digPrecise[slot] = false;
        digCursor = (digCursor + 1) % PRECISION_CAPACITY;
        if (digCount < PRECISION_CAPACITY) {
            digCount++;
        }
        return slot;
    }

    private double precisionRatio(long nowNano, long windowNanos) {
        int total = 0;
        int preciseInWindow = 0;
        for (int i = 0; i < digCount; i++) {
            int slot = (digCursor - 1 - i + PRECISION_CAPACITY) % PRECISION_CAPACITY;
            if (nowNano - digTimes[slot] > windowNanos) {
                break;
            }
            total++;
            if (digPrecise[slot]) {
                preciseInWindow++;
            }
        }
        return total == 0 ? 0.0 : preciseInWindow / (double) total;
    }

    /**
     * True when the look is better explained by aiming at the centre of the clicked block face than
     * at the block centre. A human mining a head-height block from several blocks away aims at the
     * face centre, which differs from the block-centre ray by only a fraction of a degree; when that
     * difference exceeds the mouse resolution, the two hypotheses are distinguishable.
     */
    private static boolean aimsAtFaceCentre(int face, double eyeX, double eyeY, double eyeZ,
                                            double centreX, double centreY, double centreZ,
                                            double yaw, double pitch, double step) {
        double faceX = centreX;
        double faceY = centreY;
        double faceZ = centreZ;
        switch (face) {
            case 0 -> faceY -= 0.5;
            case 1 -> faceY += 0.5;
            case 2 -> faceZ -= 0.5;
            case 3 -> faceZ += 0.5;
            case 4 -> faceX -= 0.5;
            case 5 -> faceX += 0.5;
            default -> {
                return false;
            }
        }
        double faceHorizontal = Angles.horizontalDistance(eyeX, eyeZ, faceX, faceZ);
        if (faceHorizontal < 1.0E-4) {
            return false;
        }
        double centreHorizontal = Angles.horizontalDistance(eyeX, eyeZ, centreX, centreZ);
        double centreYaw = Angles.yawTo(eyeX, eyeZ, centreX, centreZ);
        double centrePitch = Angles.pitchTo(eyeY, centreY, centreHorizontal);
        double faceYaw = Angles.yawTo(eyeX, eyeZ, faceX, faceZ);
        double facePitch = Angles.pitchTo(eyeY, faceY, faceHorizontal);
        double separation = Math.hypot(Angles.absDelta(centreYaw, faceYaw),
                Math.abs(centrePitch - facePitch));
        if (separation <= step * 0.5) {
            return false;
        }
        double centreError = Math.hypot(Angles.absDelta(centreYaw, yaw), Math.abs(centrePitch - pitch));
        double faceError = Math.hypot(Angles.absDelta(faceYaw, yaw), Math.abs(facePitch - pitch));
        return faceError < centreError;
    }

    @Override
    public Family newInstance() {
        return new BlockAimFamily();
    }

private void ensureTargetCapacity(int capacity) {
        if (targets.capacity() != capacity) {
            targets = new TargetWindow(capacity);
        }
    }

    @Override
    public void reset() {
        lastActionSeq = -1L;
        targets.clear();
        digCursor = 0;
        digCount = 0;
        java.util.Arrays.fill(digTimes, 0L);
        java.util.Arrays.fill(digPrecise, false);
        evaluated = 0L;
        precise = 0L;
        fired = 0L;
    }

    @Override
    public String stats() {
        return "evaluated=" + evaluated + " precise=" + precise + " fired=" + fired
                + " targets=" + targets.size(0L, Long.MAX_VALUE / 4);
    }
}