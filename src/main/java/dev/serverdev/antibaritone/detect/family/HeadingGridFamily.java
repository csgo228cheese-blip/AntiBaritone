package dev.serverdev.antibaritone.detect.family;

import dev.serverdev.antibaritone.config.AntiBaritoneConfig;
import dev.serverdev.antibaritone.detect.EvalContext;
import dev.serverdev.antibaritone.detect.Family;
import dev.serverdev.antibaritone.session.PositionSample;

/**
 * Detects movement whose world-space heading is quantised to the 45-degree path grid.
 *
 * <p>Baritone's path is eight-connected, so the direction to the next node centre is a multiple of
 * 45 degrees; the movement input is then chosen relative to a yaw that is itself snapped to a 45-degree
 * offset of that direction. The resulting velocity heading is therefore within a fraction of a degree of
 * a 45-degree multiple, while a human camera produces arbitrary headings. Unlike the aim-based families
 * this signal does not depend on {@code randomLooking}, {@code freeLook} or
 * {@code antiCheatCompatibility}: it is measured from positions only. A window must also span several
 * 45-degree bins so ordinary straight walking/tunnel walking does not qualify.</p>
 */
public final class HeadingGridFamily implements Family {

    public static final String ID = "heading-grid";

    private static final double MIN_STEP_DISTANCE = 0.02;
    private static final double MAX_STEP_DISTANCE = 2.0;
    private static final double PLAYER_HALF_WIDTH = 0.3;
    private static final double WALL_CONTACT_EPSILON = 0.02;
    private static final double AXIS_EPSILON = 1.0E-6;

    private final PositionSample current = new PositionSample();

    private long lastPositionSeq = -1L;
    private boolean hasPrevious;
    private double previousX;
    private double previousZ;
    private int previousTick;

    private boolean[] quantised = new boolean[0];
    private int[] bins = new int[0];
    private double[] distances = new double[0];
    private int[] ticks = new int[0];
    private int capacity;
    private int cursor;
    private int count;
    private int quantisedCount;
    private double distanceSum;

    private long nextEligibleNano;
    private long evaluated;
    private long fired;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean enabled(AntiBaritoneConfig config) {
        return config.families().headingGrid().enabled();
    }

    @Override
    public double weight(AntiBaritoneConfig config) {
        return config.families().headingGrid().weight();
    }

    @Override
    public void evaluate(EvalContext ctx) {
        AntiBaritoneConfig.HeadingGrid cfg = ctx.config().families().headingGrid();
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
        long head = ctx.session().positions().head();
        if (lastPositionSeq < 0L) {
            lastPositionSeq = Math.max(0L, head - 64L);
        }
        long oldest = ctx.session().positions().oldestReadable();
        if (lastPositionSeq < oldest) {
            lastPositionSeq = oldest;
            hasPrevious = false;
        }
        for (long seq = lastPositionSeq; seq < head; seq++) {
            if (!ctx.session().positions().read(seq, current)) {
                continue;
            }
            if (hasPrevious && current.tick() - previousTick <= 2) {
                inspect(ctx, cfg);
            }
            previousX = current.x();
            previousZ = current.z();
            previousTick = current.tick();
            hasPrevious = true;
        }
        lastPositionSeq = head;
    }

    private void inspect(EvalContext ctx, AntiBaritoneConfig.HeadingGrid cfg) {
        double dx = current.x() - previousX;
        double dz = current.z() - previousZ;
        double distance = Math.hypot(dx, dz);
        if (distance < MIN_STEP_DISTANCE || distance > MAX_STEP_DISTANCE) {
            return;
        }
        evaluated++;
        double heading = Math.toDegrees(Math.atan2(-dx, dz));
        double deviation = angularDistanceToGrid(heading);
        boolean onGrid = deviation <= cfg.headingToleranceDeg()
                && !isWallSlide(ctx, current.x(), current.y(), current.z(), dx, dz);
        int bin = (int) Math.floor(((heading + 180.0) % 360.0) / 45.0);
        bin = Math.max(0, Math.min(7, bin));

        if (count == capacity) {
            removeOldest();
        }
        quantised[cursor] = onGrid;
        bins[cursor] = bin;
        distances[cursor] = distance;
        ticks[cursor] = current.tick();
        if (onGrid) {
            quantisedCount++;
        }
        distanceSum += distance;
        cursor = (cursor + 1) % capacity;
        count++;

        if (count == capacity && current.tick() - ticks[cursor] > cfg.maxSpanTicks()) {
            clearWindow();
            return;
        }
        if (count == capacity && ctx.nowNano() >= nextEligibleNano) {
            double ratio = quantisedCount / (double) capacity;
            int usedBins = countUsedBins();
            if (ratio >= cfg.minRatio() && usedBins >= cfg.minHeadingBins()
                    && distanceSum >= cfg.minMovingDistance()) {
                fired++;
                ctx.strike(ID, cfg.weight(), String.format(java.util.Locale.ROOT,
                        "%.0f%% of %d moving ticks on the 45-degree path grid across %d headings",
                        ratio * 100.0, capacity, usedBins));
                clearWindow();
                nextEligibleNano = ctx.nowNano() + cfg.cooldownMillis() * 1_000_000L;
            }
        }
    }

    private void removeOldest() {
        if (quantised[cursor]) {
            quantisedCount--;
        }
        distanceSum -= distances[cursor];
        quantised[cursor] = false;
        distances[cursor] = 0.0;
        bins[cursor] = 0;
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

    private static double angularDistanceToGrid(double heading) {
        double wrapped = ((heading % 45.0) + 45.0) % 45.0;
        return Math.min(wrapped, 45.0 - wrapped);
    }

    /**
     * True when axis-aligned movement is forced by contact with a block wall: collision zeroes the
     * velocity component into the wall, so a player brushing along a wall moves exactly along a
     * cardinal direction. Diagonal motion cannot be produced by block collision and is never excluded.
     */
    private static boolean isWallSlide(EvalContext ctx, double x, double y, double z, double dx, double dz) {
        double ax = Math.abs(dx);
        double az = Math.abs(dz);
        if (Math.min(ax, az) > AXIS_EPSILON) {
            return false;
        }
        if (ax >= az) {
            // Moving along X: walls sit on the Z sides of the player box.
            return touchesSideWall(ctx, x, z, y, false);
        }
        // Moving along Z: walls sit on the X sides.
        return touchesSideWall(ctx, z, x, y, true);
    }

    private static boolean touchesSideWall(EvalContext ctx, double along, double perpendicular, double y,
                                           boolean wallOnX) {
        double minEdge = perpendicular - PLAYER_HALF_WIDTH;
        double maxEdge = perpendicular + PLAYER_HALF_WIDTH;
        int negCell = (int) Math.floor(minEdge - WALL_CONTACT_EPSILON);
        double negGap = minEdge - (negCell + 1.0);
        boolean negTouch = negGap >= -1.0E-9 && negGap <= WALL_CONTACT_EPSILON;
        int posCell = (int) Math.floor(maxEdge + WALL_CONTACT_EPSILON);
        double posGap = posCell - maxEdge;
        boolean posTouch = posGap >= -1.0E-9 && posGap <= WALL_CONTACT_EPSILON;
        if (!negTouch && !posTouch) {
            return false;
        }
        int feetY = (int) Math.floor(y);
        int torsoY = feetY + 1;
        int alongMin = (int) Math.floor(along - PLAYER_HALF_WIDTH);
        int alongMax = (int) Math.floor(along + PLAYER_HALF_WIDTH);
        for (int a = alongMin; a <= alongMax; a++) {
            for (int yy = feetY; yy <= torsoY; yy++) {
                if (wallOnX) {
                    if (negTouch && ctx.blocks().solid(negCell, yy, a)) {
                        return true;
                    }
                    if (posTouch && ctx.blocks().solid(posCell, yy, a)) {
                        return true;
                    }
                } else {
                    if (negTouch && ctx.blocks().solid(a, yy, negCell)) {
                        return true;
                    }
                    if (posTouch && ctx.blocks().solid(a, yy, posCell)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private void ensureCapacity(int wanted) {
        if (wanted == capacity) {
            return;
        }
        capacity = wanted;
        quantised = new boolean[capacity];
        bins = new int[capacity];
        distances = new double[capacity];
        ticks = new int[capacity];
        cursor = 0;
        count = 0;
        quantisedCount = 0;
        distanceSum = 0.0;
    }

    private void clearWindow() {
        java.util.Arrays.fill(quantised, false);
        java.util.Arrays.fill(bins, 0);
        java.util.Arrays.fill(distances, 0.0);
        java.util.Arrays.fill(ticks, 0);
        cursor = 0;
        count = 0;
        quantisedCount = 0;
        distanceSum = 0.0;
    }

    @Override
    public Family newInstance() {
        return new HeadingGridFamily();
    }

    @Override
    public void reset() {
        lastPositionSeq = -1L;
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