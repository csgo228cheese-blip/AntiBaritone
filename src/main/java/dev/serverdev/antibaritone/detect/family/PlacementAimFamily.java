package dev.serverdev.antibaritone.detect.family;

import dev.serverdev.antibaritone.config.AntiBaritoneConfig;
import dev.serverdev.antibaritone.detect.EvalContext;
import dev.serverdev.antibaritone.detect.Family;
import dev.serverdev.antibaritone.detect.TargetWindow;
import dev.serverdev.antibaritone.math.Angles;
import dev.serverdev.antibaritone.session.PlacementRecord;
import dev.serverdev.antibaritone.session.PositionSample;
import dev.serverdev.antibaritone.session.RotationSample;
import dev.serverdev.antibaritone.session.Session;

/**
 * Detects block placement aimed at Baritone's canonical placement point.
 *
 * <p>When placing against a horizontal face Baritone aims at the point
 * {@code (placeAt + against + 1) / 2} on x/z and {@code (placeAt + against + 0.5) / 2} on y, which is
 * exactly local {@code y = 0.25} on a side face. A player placing a block aims at the face centre
 * ({@code y = 0.5}) or at an edge, so the crosshair hit vector in {@code USE_ITEM_ON} is a direct,
 * geometry-free fingerprint. The angular aim check is kept as a second, independent condition, and
 * vertical faces are ignored because both Baritone's builder and ordinary players aim at their centre.</p>
 */
public final class PlacementAimFamily implements Family {

    public static final String ID = "placement-aim";

    private static final long MAX_ACTION_DELAY_NANOS = 150_000_000L;
    private static final double HIGHER_QUARTER = 0.75;

    private TargetWindow targets = new TargetWindow(128);
    private final PositionSample position = new PositionSample();

    private long evaluated;
    private long precise;
    private long fired;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean enabled(AntiBaritoneConfig config) {
        return config.families().placementAim().enabled();
    }

    @Override
    public double weight(AntiBaritoneConfig config) {
        return config.families().placementAim().weight();
    }

    @Override
    public void evaluate(EvalContext ctx) {
        AntiBaritoneConfig.PlacementAim cfg = ctx.config().families().placementAim();
        if (!cfg.enabled()) {
            return;
        }
        ensureTargetCapacity(cfg.maxTargets());
        Session session = ctx.session();
        PlacementRecord record;
        while ((record = session.pollPlacement()) != null) {
            evaluated++;
            inspect(ctx, cfg, session, record);
        }
    }

    private void inspect(EvalContext ctx, AntiBaritoneConfig.PlacementAim cfg, Session session,
                         PlacementRecord record) {
        int dx = record.placedX() - record.againstX();
        int dy = record.placedY() - record.againstY();
        int dz = record.placedZ() - record.againstZ();
        int nonZero = (dx != 0 ? 1 : 0) + (dy != 0 ? 1 : 0) + (dz != 0 ? 1 : 0);
        if (nonZero != 1 || dy != 0) {
            // Vertical placements are ambiguous: Baritone's builder aims at the centre there too.
            return;
        }
        if (!record.hasCursor()) {
            return;
        }
        double cursorAlongY = record.cursorY();
        boolean lowerQuarter = Math.abs(cursorAlongY - 0.25) <= cfg.cursorTolerance();
        boolean upperQuarter = Math.abs(cursorAlongY - HIGHER_QUARTER) <= cfg.cursorTolerance();
        if (!lowerQuarter && !upperQuarter) {
            return;
        }
        double cursorOther = dx != 0 ? record.cursorZ() : record.cursorX();
        if (Math.abs(cursorOther - 0.5) > cfg.cursorTolerance()) {
            return;
        }

        RotationSample nearest = ctx.rotationNearest(record.rotationSeq(), record.nano(), 3, MAX_ACTION_DELAY_NANOS);
        if (nearest == null) {
            return;
        }
        if (!session.positions().readLatestAtOrBefore(record.positionSeq(), position)) {
            return;
        }
        double eyeX = position.x();
        double eyeY = position.y() + (record.sneaking() ? 1.27 : 1.62);
        double eyeZ = position.z();
        double aimX = (record.placedX() + record.againstX() + 1.0) * 0.5;
        double aimY = (record.placedY() + record.againstY() + 0.5) * 0.5;
        double aimZ = (record.placedZ() + record.againstZ() + 1.0) * 0.5;
        double horizontal = Angles.horizontalDistance(eyeX, eyeZ, aimX, aimZ);
        if (horizontal < 1.0E-4) {
            return;
        }
        double expectedYaw = Angles.yawTo(eyeX, eyeZ, aimX, aimZ);
        double expectedPitch = Angles.pitchTo(eyeY, aimY, horizontal);
        double yawError = Angles.absDelta(expectedYaw, nearest.yaw());
        double pitchError = Math.abs(nearest.pitch() - expectedPitch);
        double step = session.sensitivity().step(0.15);
        double quantisation = cfg.stepFactor() * step * 0.5;
        if (yawError > cfg.yawToleranceDeg() + quantisation
                || pitchError > cfg.pitchToleranceDeg() + quantisation) {
            return;
        }

        precise++;
        session.notePrecisePlacement(record.tick());
        String key = record.placedKey();
        if (targets.contains(key)) {
            return;
        }
        int distinct = targets.add(key, ctx.nowNano(), cfg.windowMillis() * 1_000_000L);
        if (distinct >= cfg.requiredTargets()) {
            fired++;
            ctx.strike(ID, cfg.weight(), distinct + " canonical placements");
            targets.clear();
        }
    }

    @Override
    public Family newInstance() {
        return new PlacementAimFamily();
    }

private void ensureTargetCapacity(int capacity) {
        if (targets.capacity() != capacity) {
            targets = new TargetWindow(capacity);
        }
    }

    @Override
    public void reset() {
        targets.clear();
        evaluated = 0L;
        precise = 0L;
        fired = 0L;
    }

    @Override
    public String stats() {
        return "evaluated=" + evaluated + " precise=" + precise + " fired=" + fired;
    }
}