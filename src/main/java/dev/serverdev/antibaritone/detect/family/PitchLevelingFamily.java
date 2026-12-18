package dev.serverdev.antibaritone.detect.family;

import dev.serverdev.antibaritone.config.AntiBaritoneConfig;
import dev.serverdev.antibaritone.detect.EvalContext;
import dev.serverdev.antibaritone.detect.Family;
import dev.serverdev.antibaritone.math.Angles;
import dev.serverdev.antibaritone.session.RotationSample;
import dev.serverdev.antibaritone.session.Session;

/**
 * Detects Baritone's pitch levelling.
 *
 * <p>When a look target does not care about pitch (plain pathing), Baritone's aim processor replaces
 * the requested pitch with the player's current pitch and then adds {@code +1} below -20 degrees or
 * {@code -1} above +10 degrees ({@code nudgeToLevel}). The server therefore sees a monotonic pitch
 * walk of almost exactly one degree per tick, always towards the band, over several ticks. A human
 * aiming with a mouse produces a smooth, accelerating curve instead and stops as soon as the
 * crosshair is where it should be. This family is supporting evidence only.</p>
 */
public final class PitchLevelingFamily implements Family {

    public static final String ID = "pitch-leveling";

    private static final long MAX_SAMPLE_GAP_NANOS = 150_000_000L;

    private final RotationSample rotation = new RotationSample();

    private long lastRotationSeq = -1L;
    private float previousPitch;
    private float previousYaw;
    private long lastNano;
    private boolean hasPrevious;
    private int run;
    private long nextEligibleNano;

    private long evaluated;
    private long fired;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean enabled(AntiBaritoneConfig config) {
        return config.families().pitchLeveling().enabled();
    }

    @Override
    public double weight(AntiBaritoneConfig config) {
        return config.families().pitchLeveling().weight();
    }

    @Override
    public void evaluate(EvalContext ctx) {
        AntiBaritoneConfig.PitchLeveling cfg = ctx.config().families().pitchLeveling();
        if (!cfg.enabled() || !ctx.player().timingReliable()) {
            return;
        }
        Session session = ctx.session();
        long head = session.rotations().head();
        if (lastRotationSeq < 0L) {
            lastRotationSeq = Math.max(0L, head - 32L);
        }
        long oldest = session.rotations().oldestReadable();
        if (lastRotationSeq < oldest) {
            lastRotationSeq = oldest;
            hasPrevious = false;
        }
        for (long seq = lastRotationSeq; seq < head; seq++) {
            if (!session.rotations().read(seq, rotation)) {
                continue;
            }
            evaluated++;
            if (hasPrevious) {
                inspect(ctx, cfg, session);
            }
            previousPitch = rotation.pitch();
            previousYaw = rotation.yaw();
            lastNano = rotation.nano();
            hasPrevious = true;
        }
        lastRotationSeq = head;
    }

    private void inspect(EvalContext ctx, AntiBaritoneConfig.PitchLeveling cfg, Session session) {
        long gap = rotation.nano() - lastNano;
        if (gap <= 0L || gap > MAX_SAMPLE_GAP_NANOS) {
            run = 0;
            return;
        }
        double dPitch = rotation.pitch() - previousPitch;
        double dYaw = Math.abs(Angles.delta(previousYaw, rotation.yaw()));
        double step = session.sensitivity().step(0.15);
        double tolerance = cfg.toleranceDeg() + step * 0.5;
        boolean levellingDown = previousPitch < cfg.bandMin() && dPitch > 0.0
                && Math.abs(dPitch - 1.0) <= tolerance;
        boolean levellingUp = previousPitch > cfg.bandMax() && dPitch < 0.0
                && Math.abs(dPitch + 1.0) <= tolerance;
        if ((levellingDown || levellingUp) && dYaw > 0.0005) {
            run++;
        } else {
            run = 0;
        }
        if (run >= cfg.minConsecutiveTicks() && ctx.nowNano() >= nextEligibleNano) {
            fired++;
            ctx.strike(ID, cfg.weight(), run + " ticks of 1-degree pitch levelling");
            run = 0;
            nextEligibleNano = ctx.nowNano() + cfg.cooldownMillis() * 1_000_000L;
        }
    }

    @Override
    public Family newInstance() {
        return new PitchLevelingFamily();
    }

@Override
    public void reset() {
        lastRotationSeq = -1L;
        hasPrevious = false;
        run = 0;
        nextEligibleNano = 0L;
        evaluated = 0L;
        fired = 0L;
    }

    @Override
    public String stats() {
        return "evaluated=" + evaluated + " fired=" + fired + " run=" + run;
    }
}