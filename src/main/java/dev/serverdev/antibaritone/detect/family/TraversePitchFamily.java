package dev.serverdev.antibaritone.detect.family;

import dev.serverdev.antibaritone.config.AntiBaritoneConfig;
import dev.serverdev.antibaritone.detect.EvalContext;
import dev.serverdev.antibaritone.detect.Family;
import dev.serverdev.antibaritone.detect.TargetWindow;
import dev.serverdev.antibaritone.math.Angles;
import dev.serverdev.antibaritone.session.ActionKind;
import dev.serverdev.antibaritone.session.ActionSample;
import dev.serverdev.antibaritone.session.PositionSample;
import dev.serverdev.antibaritone.session.RotationSample;
import dev.serverdev.antibaritone.session.Session;

import java.util.HashMap;
import java.util.Map;

/**
 * Detects Baritone's traverse preparation: while walking into an obstruction it breaks the blocks in
 * front, keeps the pitch locked at 26 degrees ({@code MovementTraverse} sets {@code pitchToBreak = 26})
 * and keeps tracking the destination with the yaw. The yaw has to move (Baritone re-aims with
 * mouse-step quantisation plus its look jitter) and the pitch must stay flat.
 *
 * <p>In real tree chopping Baritone breaks the head block first while sprinting, then the feet block
 * after sprinting has already stopped; only one dig of a column therefore starts with sprint=true.
 * A one-block-high obstruction (flat grass/soil layer) has no head block at all: that dig carries the
 * sprint flag itself and the block above it is air. Both shapes complete a column.</p>
 */
public final class TraversePitchFamily implements Family {

    public static final String ID = "traverse-pitch";

    private final ActionSample action = new ActionSample();
    private final RotationSample rotation = new RotationSample();
    private final PositionSample position = new PositionSample();
    private TargetWindow targets = new TargetWindow(64);
    private final Map<String, Column> columns = new HashMap<>();

    private long lastActionSeq = -1L;
    private boolean hasStart;
    private int startX;
    private int startY;
    private int startZ;
    private long startRotationSeq;
    private long startPositionSeq;
    private boolean startSprinting;
    private String startColumn;

    private long nextEligibleNano;
    private long evaluated;
    private long candidates;
    private long fired;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean enabled(AntiBaritoneConfig config) {
        return config.families().traversePitch().enabled();
    }

    @Override
    public double weight(AntiBaritoneConfig config) {
        return config.families().traversePitch().weight();
    }

    @Override
    public void evaluate(EvalContext ctx) {
        AntiBaritoneConfig.TraversePitch cfg = ctx.config().families().traversePitch();
        if (!cfg.enabled()) {
            return;
        }
        ensureTargetCapacity(cfg.maxTargets());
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
                    startSprinting = action.sprinting();
                    startColumn = action.x() + ":" + action.z();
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

    private void inspect(EvalContext ctx, AntiBaritoneConfig.TraversePitch cfg, Session session) {
        if (ctx.nowNano() < nextEligibleNano) {
            return;
        }
        if (!session.positions().readLatestAtOrBefore(startPositionSeq, position)) {
            return;
        }
        int feetY = (int) Math.floor(position.y());
        int heightOffset = startY - feetY;
        if (heightOffset != 0 && heightOffset != 1) {
            return;
        }
        double horizontal = Angles.horizontalDistance(position.x(), position.z(),
                startX + 0.5, startZ + 0.5);
        if (horizontal < 0.8 || horizontal > 4.2) {
            return;
        }

        int samples = 0;
        double pitchSum = 0.0;
        double minPitch = Double.MAX_VALUE;
        double maxPitch = -Double.MAX_VALUE;
        double yawMovement = 0.0;
        float previousYaw = Float.NaN;
        long finishSeq = action.rotationSeq();
        for (long seq = startRotationSeq + 1; seq <= finishSeq; seq++) {
            if (!session.rotations().read(seq, rotation)) {
                continue;
            }
            samples++;
            pitchSum += rotation.pitch();
            minPitch = Math.min(minPitch, rotation.pitch());
            maxPitch = Math.max(maxPitch, rotation.pitch());
            if (!Float.isNaN(previousYaw)) {
                yawMovement += Angles.absDelta(previousYaw, rotation.yaw());
            }
            previousYaw = rotation.yaw();
        }
        if (samples < cfg.minSamples()) {
            return;
        }
        double meanPitch = pitchSum / samples;
        double spread = maxPitch - minPitch;
        if (spread > cfg.maxPitchSpreadDeg() || yawMovement < cfg.minYawMovementDeg()) {
            return;
        }
        if (heightOffset == 0) {
            // The 26-degree override in MovementTraverse applies while the feet block is being broken.
            // The head block above it is broken earlier through the ordinary reachable() aim.
            if (Math.abs(meanPitch - cfg.targetPitchDeg()) > cfg.pitchToleranceDeg()) {
                return;
            }
            candidates++;
        }

        long nowNano = ctx.nowNano();
        long windowNanos = cfg.windowMillis() * 1_000_000L;
        if (columns.size() > 256) {
            columns.clear();
        }
        Column column = columns.computeIfAbsent(startColumn, key -> new Column());
        if (heightOffset == 0) {
            if (column.hasHead() && nowNano - column.headNano > windowNanos) {
                column.headNano = Long.MIN_VALUE;
            }
            column.feetNano = nowNano;
            column.feetSprint = startSprinting;
        } else {
            if (column.hasFeet() && nowNano - column.feetNano > windowNanos) {
                column.feetNano = Long.MIN_VALUE;
            }
            column.headNano = nowNano;
            column.headSprint = startSprinting;
        }

        boolean feetOnly = heightOffset == 0 && startSprinting && !column.hasHead()
                && !ctx.blocks().solid(startX, startY + 1, startZ);
        boolean paired = column.hasFeet() && column.hasHead()
                && nowNano - column.feetNano <= windowNanos
                && nowNano - column.headNano <= windowNanos
                && (column.feetSprint || column.headSprint);
        if (!feetOnly && !paired) {
            return;
        }
        int distinct = targets.add(startColumn, nowNano, windowNanos);
        if (distinct >= cfg.requiredTargets()) {
            fired++;
            ctx.strike(ID, cfg.weight(), distinct + (paired ? " traverse columns" : " traverse breaks")
                    + " (pitch " + String.format(java.util.Locale.ROOT, "%.2f", meanPitch) + ")");
            targets.clear();
            columns.clear();
            nextEligibleNano = nowNano + cfg.cooldownMillis() * 1_000_000L;
        }
    }

    @Override
    public Family newInstance() {
        return new TraversePitchFamily();
    }

    private void ensureTargetCapacity(int capacity) {
        if (targets.capacity() != capacity) {
            targets = new TargetWindow(capacity);
        }
    }

    @Override
    public void reset() {
        lastActionSeq = -1L;
        hasStart = false;
        targets.clear();
        columns.clear();
        nextEligibleNano = 0L;
        evaluated = 0L;
        candidates = 0L;
        fired = 0L;
    }

    @Override
    public String stats() {
        return "evaluated=" + evaluated + " candidates=" + candidates + " fired=" + fired;
    }

    private static final class Column {
        private long feetNano = Long.MIN_VALUE;
        private long headNano = Long.MIN_VALUE;
        private boolean feetSprint;
        private boolean headSprint;

        private boolean hasFeet() {
            return feetNano != Long.MIN_VALUE;
        }

        private boolean hasHead() {
            return headNano != Long.MIN_VALUE;
        }
    }
}
