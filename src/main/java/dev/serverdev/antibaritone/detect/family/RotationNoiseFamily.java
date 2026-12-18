package dev.serverdev.antibaritone.detect.family;

import dev.serverdev.antibaritone.config.AntiBaritoneConfig;
import dev.serverdev.antibaritone.detect.EvalContext;
import dev.serverdev.antibaritone.detect.Family;
import dev.serverdev.antibaritone.session.PositionSample;
import dev.serverdev.antibaritone.session.RotationSample;

/**
 * Detects per-tick aim noise with the statistical shape of Baritone's humanisation.
 *
 * <p>Baritone draws an independent {@code randomLooking}/{@code randomLooking113} offset every tick, so
 * the yaw deltas become differences of independent uniform variables: large amplitude and a clearly
 * negative lag-1 autocorrelation. A human mouse path is smooth (positive autocorrelation) even when the
 * hand trembles. The family only samples while the player is actually moving, so a standing player
 * playing with the camera is never judged. Turning the noise up to defeat the aim families makes this
 * signal stronger, not weaker.</p>
 */
public final class RotationNoiseFamily implements Family {

    public static final String ID = "rotation-noise";

    private final RotationSample rotation = new RotationSample();
    private final PositionSample currentPosition = new PositionSample();
    private final PositionSample previousPosition = new PositionSample();

    private long lastRotationSeq = -1L;
    private float previousYaw;
    private int previousTick;
    private boolean hasPrevious;

    private double[] deltas = new double[0];
    private int capacity;
    private int cursor;
    private int count;
    private double sum;
    private double sumSquares;
    private double sumCross;
    private double previousDelta;
    private boolean hasPreviousDelta;

    private long nextEligibleNano;
    private long evaluated;
    private long fired;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean enabled(AntiBaritoneConfig config) {
        return config.families().rotationNoise().enabled();
    }

    @Override
    public double weight(AntiBaritoneConfig config) {
        return config.families().rotationNoise().weight();
    }

    @Override
    public void evaluate(EvalContext ctx) {
        AntiBaritoneConfig.RotationNoise cfg = ctx.config().families().rotationNoise();
        if (!cfg.enabled() || !ctx.player().timingReliable()) {
            return;
        }
        ensureCapacity(Math.max(16, cfg.minSamples()));
        if (!hasMovedRecently(ctx)) {
            clearWindow();
            lastRotationSeq = ctx.session().rotations().head();
            hasPrevious = false;
            return;
        }
        long head = ctx.session().rotations().head();
        if (lastRotationSeq < 0L) {
            lastRotationSeq = Math.max(0L, head - 64L);
        }
        long oldest = ctx.session().rotations().oldestReadable();
        if (lastRotationSeq < oldest) {
            lastRotationSeq = oldest;
            hasPrevious = false;
        }
        for (long seq = lastRotationSeq; seq < head; seq++) {
            if (!ctx.session().rotations().read(seq, rotation)) {
                continue;
            }
            if (hasPrevious && rotation.tick() - previousTick <= 2) {
                double delta = ((rotation.yaw() - previousYaw + 540.0) % 360.0) - 180.0;
                evaluated++;
                add(delta, ctx, cfg);
            }
            previousYaw = rotation.yaw();
            previousTick = rotation.tick();
            hasPrevious = true;
        }
        lastRotationSeq = head;
    }

    private void add(double delta, EvalContext ctx, AntiBaritoneConfig.RotationNoise cfg) {
        if (count == capacity) {
            removeOldest();
        }
        deltas[cursor] = delta;
        sum += delta;
        sumSquares += delta * delta;
        if (hasPreviousDelta) {
            sumCross += previousDelta * delta;
        }
        previousDelta = delta;
        hasPreviousDelta = true;
        cursor = (cursor + 1) % capacity;
        count++;

        if (count < capacity || ctx.nowNano() < nextEligibleNano) {
            return;
        }
        double mean = sum / count;
        double variance = (sumSquares - count * mean * mean) / (count - 1);
        if (variance <= 0.01) {
            clearWindow();
            return;
        }
        double covariance = (sumCross - (count - 1) * mean * mean) / (count - 1);
        double lag1 = covariance / variance;
        double standardDeviation = Math.sqrt(variance);
        if (standardDeviation >= cfg.minSdDeg() && lag1 <= cfg.maxLag1Autocorrelation()) {
            fired++;
            ctx.strike(ID, cfg.weight(), String.format(java.util.Locale.ROOT,
                    "white-noise aim: %.1f deg/tick, lag-1 %.2f", standardDeviation, lag1));
            clearWindow();
            nextEligibleNano = ctx.nowNano() + cfg.cooldownMillis() * 1_000_000L;
        }
    }

    private void removeOldest() {
        int slot = cursor;
        double old = deltas[slot];
        sum -= old;
        sumSquares -= old * old;
        // The cross term that involved the oldest sample can no longer be identified exactly;
        // it is the oldest pair, so subtract the pair (oldest, next) when the window is full.
        int next = (slot + 1) % capacity;
        sumCross -= old * deltas[next];
        deltas[slot] = 0.0;
        count--;
        if (count == 0) {
            hasPreviousDelta = false;
        }
    }

    private boolean hasMovedRecently(EvalContext ctx) {
        long head = ctx.session().positions().head();
        if (head < 2) {
            return false;
        }
        long newestNano = 0L;
        for (long seq = head - 1; seq >= Math.max(0L, head - 10L); seq--) {
            if (!ctx.session().positions().read(seq, currentPosition)) {
                continue;
            }
            if (newestNano == 0L) {
                newestNano = currentPosition.nano();
            }
            for (long older = seq - 1; older >= Math.max(0L, seq - 6L); older--) {
                if (!ctx.session().positions().read(older, previousPosition)) {
                    continue;
                }
                double dx = currentPosition.x() - previousPosition.x();
                double dz = currentPosition.z() - previousPosition.z();
                if (Math.hypot(dx, dz) > 0.03) {
                    return true;
                }
                break;
            }
        }
        return false;
    }

    private void ensureCapacity(int wanted) {
        if (wanted == capacity) {
            return;
        }
        capacity = wanted;
        deltas = new double[capacity];
        clearWindow();
    }

    private void clearWindow() {
        java.util.Arrays.fill(deltas, 0.0);
        cursor = 0;
        count = 0;
        sum = 0.0;
        sumSquares = 0.0;
        sumCross = 0.0;
        hasPreviousDelta = false;
    }

    @Override
    public Family newInstance() {
        return new RotationNoiseFamily();
    }

    @Override
    public void reset() {
        lastRotationSeq = -1L;
        hasPrevious = false;
        clearWindow();
        nextEligibleNano = 0L;
        evaluated = 0L;
        fired = 0L;
    }

    @Override
    public String stats() {
        return "evaluated=" + evaluated + " fired=" + fired + " window=" + count + "/" + capacity;
    }
}