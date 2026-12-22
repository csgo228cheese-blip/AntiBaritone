package dev.serverdev.antibaritone.detect.family;

import dev.serverdev.antibaritone.config.AntiBaritoneConfig;
import dev.serverdev.antibaritone.detect.EvalContext;
import dev.serverdev.antibaritone.detect.Family;
import dev.serverdev.antibaritone.session.PositionSample;
import dev.serverdev.antibaritone.session.Session;

import java.util.HashMap;
import java.util.Map;

/**
 * Detects walking whose velocity vector is aimed at block centres while turning.
 *
 * <p>Baritone's path executor recomputes the heading to the centre of the next path node every tick,
 * and its movement input is chosen relative to that heading, so the resulting velocity passes through
 * {@code (x + 0.5, z + 0.5)} of the destination block on every moving tick. A human holding a key
 * keeps a constant camera heading: the velocity line only passes through block centres if the camera
 * happens to be aligned, and it does not re-aim at a new centre after a turn. To avoid flagging
 * ordinary tunnel walking, a window is only accepted when the heading actually spans several
 * 45-degree bins.</p>
 */
public final class PathAimFamily implements Family {

    public static final String ID = "path-aim";

    private static final double MIN_STEP_DISTANCE = 0.02;

    private final PositionSample current = new PositionSample();

    private long lastPositionSeq = -1L;
    private boolean hasPrevious;
    private double previousX;
    private double previousZ;
    private int previousTick;

    private boolean[] hits = new boolean[0];
    private double[] distances = new double[0];
    private int[] bins = new int[0];
    private int[] ticks = new int[0];
    private String[] targets = new String[0];
    private final Map<String, Integer> targetCounts = new HashMap<>();
    private int capacity;
    private int cursor;
    private int count;
    private double distanceSum;
    private int hitCount;

    private long evaluated;
    private long fired;
    private long nextEligibleNano;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean enabled(AntiBaritoneConfig config) {
        return config.families().pathAim().enabled();
    }

    @Override
    public double weight(AntiBaritoneConfig config) {
        return config.families().pathAim().weight();
    }

    @Override
    public void evaluate(EvalContext ctx) {
        AntiBaritoneConfig.PathAim cfg = ctx.config().families().pathAim();
        if (!cfg.enabled()) {
            return;
        }
        if (ctx.confined()) {
            clearWindow();
            lastPositionSeq = ctx.session().positions().head();
            hasPrevious = false;
            return;
        }
        if (ctx.session().placementSuppressesMovement(ctx.player().tick())) {
            clearWindow();
            lastPositionSeq = ctx.session().positions().head();
            hasPrevious = false;
            return;
        }
        ensureCapacity(Math.max(16, cfg.minTicks()));
        Session session = ctx.session();
        long head = session.positions().head();
        if (lastPositionSeq < 0L) {
            lastPositionSeq = Math.max(0L, head - 64L);
        }
        long oldest = session.positions().oldestReadable();
        if (lastPositionSeq < oldest) {
            lastPositionSeq = oldest;
            hasPrevious = false;
        }
        for (long seq = lastPositionSeq; seq < head; seq++) {
            if (!session.positions().read(seq, current)) {
                continue;
            }
            if (hasPrevious && current.tick() - previousTick <= 2) {
                inspect(ctx, cfg, session);
            }
            previousX = current.x();
            previousZ = current.z();
            previousTick = current.tick();
            hasPrevious = true;
        }
        lastPositionSeq = head;
    }

    private void inspect(EvalContext ctx, AntiBaritoneConfig.PathAim cfg, Session session) {
        double dx = current.x() - previousX;
        double dz = current.z() - previousZ;
        double distance = Math.hypot(dx, dz);
        if (distance < MIN_STEP_DISTANCE) {
            return;
        }
        evaluated++;
        double heading = Math.toDegrees(Math.atan2(-dx, dz));
        String target = findTarget(current.x(), current.z(), heading, cfg);
        int bin = (int) Math.floor(((heading + 180.0) % 360.0) / 45.0);
        bin = Math.max(0, Math.min(7, bin));

        if (count == capacity) {
            removeOldest();
        }
        hits[cursor] = target != null;
        distances[cursor] = distance;
        bins[cursor] = bin;
        ticks[cursor] = current.tick();
        targets[cursor] = target;
        if (target != null) {
            hitCount++;
            targetCounts.merge(target, 1, Integer::sum);
        }
        distanceSum += distance;
        cursor = (cursor + 1) % capacity;
        count++;

        if (count == capacity && current.tick() - ticks[cursor] > cfg.maxSpanTicks()) {
            clearWindow();
            return;
        }
        if (count == capacity && ctx.nowNano() >= nextEligibleNano) {
            double ratio = hitCount / (double) capacity;
            int distinct = targetCounts.size();
            int usedBins = countUsedBins();
            if (ratio >= cfg.minRatio() && distinct >= cfg.minTargets()
                    && distanceSum >= cfg.minMovingDistance() && usedBins >= cfg.minHeadingBins()) {
                fired++;
                ctx.strike(ID, cfg.weight(), String.format(java.util.Locale.ROOT,
                        "%.0f%% of %d moving ticks aimed at %d block centres",
                        ratio * 100.0, capacity, distinct));
                clearWindow();
                nextEligibleNano = ctx.nowNano() + cfg.cooldownMillis() * 1_000_000L;
            }
        }
    }

    private void removeOldest() {
        int oldestSlot = cursor;
        if (hits[oldestSlot]) {
            hitCount--;
        }
        String oldestTarget = targets[oldestSlot];
        if (oldestTarget != null) {
            Integer remaining = targetCounts.get(oldestTarget);
            if (remaining == null || remaining <= 1) {
                targetCounts.remove(oldestTarget);
            } else {
                targetCounts.put(oldestTarget, remaining - 1);
            }
        }
        distanceSum -= distances[oldestSlot];
        hits[oldestSlot] = false;
        distances[oldestSlot] = 0.0;
        bins[oldestSlot] = 0;
        targets[oldestSlot] = null;
        count--;
    }

    private int countUsedBins() {
        boolean[] used = new boolean[8];
        int usedCount = 0;
        for (int i = 0; i < count; i++) {
            int slot = (cursor - 1 - i + capacity) % capacity;
            int bin = bins[slot];
            if (bin >= 0 && bin < 8 && !used[bin]) {
                used[bin] = true;
                usedCount++;
            }
        }
        return usedCount;
    }

    private String findTarget(double x, double z, double headingDeg, AntiBaritoneConfig.PathAim cfg) {
        double rad = Math.toRadians(headingDeg);
        double dirX = -Math.sin(rad);
        double dirZ = Math.cos(rad);
        int baseX = (int) Math.floor(x);
        int baseZ = (int) Math.floor(z);
        double maxDistance = cfg.maxLookDistance();
        String best = null;
        double bestPerpendicular = Double.MAX_VALUE;
        for (int bx = baseX - 2; bx <= baseX + 2; bx++) {
            for (int bz = baseZ - 2; bz <= baseZ + 2; bz++) {
                double cx = bx + 0.5;
                double cz = bz + 0.5;
                double vx = cx - x;
                double vz = cz - z;
                double along = vx * dirX + vz * dirZ;
                if (along < 0.05 || along > maxDistance) {
                    continue;
                }
                double perpendicular = Math.abs(vx * dirZ - vz * dirX);
                if (perpendicular <= cfg.maxCenterDistance() && perpendicular < bestPerpendicular) {
                    bestPerpendicular = perpendicular;
                    best = bx + ":" + bz;
                }
            }
        }
        return best;
    }

    private void ensureCapacity(int wanted) {
        if (wanted == capacity) {
            return;
        }
        capacity = wanted;
        hits = new boolean[capacity];
        distances = new double[capacity];
        bins = new int[capacity];
        ticks = new int[capacity];
        targets = new String[capacity];
        targetCounts.clear();
        cursor = 0;
        count = 0;
        distanceSum = 0.0;
        hitCount = 0;
    }

    private void clearWindow() {
        java.util.Arrays.fill(hits, false);
        java.util.Arrays.fill(distances, 0.0);
        java.util.Arrays.fill(bins, 0);
        java.util.Arrays.fill(ticks, 0);
        java.util.Arrays.fill(targets, null);
        targetCounts.clear();
        cursor = 0;
        count = 0;
        distanceSum = 0.0;
        hitCount = 0;
    }

    @Override
    public Family newInstance() {
        return new PathAimFamily();
    }

@Override
    public void reset() {
        lastPositionSeq = -1L;
        hasPrevious = false;
        clearWindow();
        evaluated = 0L;
        fired = 0L;
        nextEligibleNano = 0L;
    }

    @Override
    public String stats() {
        return "evaluated=" + evaluated + " fired=" + fired + " window=" + count + "/" + capacity;
    }
}