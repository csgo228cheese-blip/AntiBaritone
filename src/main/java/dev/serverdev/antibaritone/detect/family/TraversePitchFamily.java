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
 * Detects Baritone's traverse preparation: while sprinting into a two-block-high obstruction it breaks
 * both blocks in front, keeps the pitch locked at 26 degrees ({@code MovementTraverse} sets
 * {@code pitchToBreak = 26}) and keeps tracking the destination with the yaw. The yaw has to move
 * (Baritone re-aims with mouse-step quantisation plus its look jitter), the pitch must stay flat, and
 * several distinct columns must show the pattern.
 */
public final class TraversePitchFamily implements Family {

    public static final String ID = "traverse-pitch";

    private final ActionSample action = new ActionSample();
    private final RotationSample rotation = new RotationSample();
    private final PositionSample position = new PositionSample();
    private TargetWindow targets = new TargetWindow(64);
    private final Map<String, Integer> columnHeights = new HashMap<>();

    private long lastActionSeq = -1L;
    private boolean hasStart;
    private int startX;
    private int startY;
    private int startZ;
    private long startRotationSeq;
    private long startPositionSeq;
    private boolean startSprinting;
    private String startColumn;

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
        if (!startSprinting) {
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
        if (heightOffset == 0) {
            // The 26-degree override in MovementTraverse applies while the feet block is being broken.
            // The head block above it is broken earlier through the ordinary reachable() aim.
            if (Math.abs(meanPitch - cfg.targetPitchDeg()) > cfg.pitchToleranceDeg()) {
                return;
            }
            if (spread > cfg.maxPitchSpreadDeg() || yawMovement < cfg.minYawMovementDeg()) {
                return;
            }
            candidates++;
        } else if (yawMovement < cfg.minYawMovementDeg()) {
            return;
        }

        String column = startColumn;
        if (columnHeights.size() > 256) {
            columnHeights.clear();
        }
        int mask = columnHeights.getOrDefault(column, 0);
        mask |= 1 << heightOffset;
        columnHeights.put(column, mask);
        if (mask != 0b11) {
            return;
        }
        int distinct = targets.add(column, ctx.nowNano(), cfg.windowMillis() * 1_000_000L);
        if (distinct >= cfg.requiredTargets()) {
            fired++;
            ctx.strike(ID, cfg.weight(), distinct + " traverse columns (pitch " + String.format("%.2f", meanPitch) + ")");
            targets.clear();
            columnHeights.clear();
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
        columnHeights.clear();
        evaluated = 0L;
        candidates = 0L;
        fired = 0L;
    }

    @Override
    public String stats() {
        return "evaluated=" + evaluated + " candidates=" + candidates + " fired=" + fired;
    }
}