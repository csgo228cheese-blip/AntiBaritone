package dev.serverdev.antibaritone.detect.family;

import dev.serverdev.antibaritone.detect.BlockProbe;
import dev.serverdev.antibaritone.detect.Fixture;
import dev.serverdev.antibaritone.session.Session;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HeadingGridFamilyTest {

    /** Small deterministic Baritone-style steering wobble (degrees, sums to zero). */
    private static final double[] JITTER = {0.35, -0.30, -0.20, 0.25, -0.35, 0.30, 0.20, -0.25};

    @Test
    void firesOnEightConnectedPathHeadingsWithSteeringJitter() {
        HeadingGridFamily family = new HeadingGridFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        double[] pos = {0.5, 0.5};
        session.onPosition(pos[0], -60.0, pos[1], nano, tick++, true);
        family.evaluate(Fixture.context(session, nano));
        nano += 50_000_000L;
        double[] bases = {0.0, 90.0, 180.0};
        int seq = 0;
        for (double base : bases) {
            for (int i = 0; i < 20; i++) {
                step(session, family, pos, base, seq++, nano, tick, null);
                nano += 50_000_000L;
                tick++;
            }
        }
        assertEquals(1, session.assessment().strikeCount());
    }

    @Test
    void ignoresArbitraryHumanHeadings() {
        HeadingGridFamily family = new HeadingGridFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        double x = 0.5;
        double z = 0.5;
        double[] headings = {10.0, 20.0, 35.0, 12.0, 27.0};
        for (int segment = 0; segment < headings.length; segment++) {
            double radians = Math.toRadians(headings[segment]);
            for (int i = 0; i < 14; i++) {
                x += 0.2 * Math.sin(radians);
                z += 0.2 * Math.cos(radians);
                session.onPosition(x, -60.0, z, nano, tick++, true);
                family.evaluate(Fixture.context(session, nano));
                nano += 50_000_000L;
            }
        }
        assertEquals(0, session.assessment().strikeCount());
    }

    @Test
    void ignoresGridAlignedMovementInsideAOneBlockCorridor() {
        HeadingGridFamily family = new HeadingGridFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        double[] pos = {0.5, 0.5};
        session.onPosition(pos[0], -60.0, pos[1], nano, tick++, true);
        var start = Fixture.context(session, nano);
        start.setConfined(true);
        family.evaluate(start);
        nano += 50_000_000L;
        int seq = 0;
        for (int i = 0; i < 60; i++) {
            double base = i % 2 == 0 ? -90.0 : 0.0;
            double heading = Math.toRadians(base + JITTER[seq++ % JITTER.length]);
            pos[0] += -Math.sin(heading) * 0.2;
            pos[1] += Math.cos(heading) * 0.2;
            session.onPosition(pos[0], -60.0, pos[1], nano, tick++, true);
            var context = Fixture.context(session, nano);
            context.setConfined(true);
            family.evaluate(context);
            nano += 50_000_000L;
        }
        assertEquals(0, session.assessment().strikeCount());
    }

    @Test
    void ignoresStraightWalkingAlongOneAxis() {
        HeadingGridFamily family = new HeadingGridFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        for (int i = 1; i <= 80; i++) {
            session.onPosition(0.5, -60.0, 0.5 + i * 0.2, nano, tick++, true);
            family.evaluate(Fixture.context(session, nano));
            nano += 50_000_000L;
        }
        assertEquals(0, session.assessment().strikeCount());
    }

    @Test
    void ignoresStraightBridgeWalkWithHeadingQuiverAcrossTheOldBinBoundary() {
        HeadingGridFamily family = new HeadingGridFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        double[] pos = {0.5, 0.5};
        session.onPosition(pos[0], -60.0, pos[1], nano, tick++, true);
        family.evaluate(Fixture.context(session, nano));
        nano += 50_000_000L;
        for (int i = 0; i < 80; i++) {
            // 100% grid-aligned walking with a +-0.05 degree mouse quiver: the old 45-degree
            // bin counter reported two headings and flagged players on bridges/roads.
            double heading = Math.toRadians(i % 2 == 0 ? 0.05 : -0.05);
            pos[0] += -Math.sin(heading) * 0.2;
            pos[1] += Math.cos(heading) * 0.2;
            session.onPosition(pos[0], -60.0, pos[1], nano, tick++, true);
            family.evaluate(Fixture.context(session, nano));
            nano += 50_000_000L;
        }
        assertEquals(0, session.assessment().strikeCount(),
                "grid alignment alone is not pathfinding; the steering jitter is missing");
    }

    @Test
    void ignoresIntermittentGridAlignedWalkingAcrossLongPauses() {
        HeadingGridFamily family = new HeadingGridFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        double x = 0.5;
        double z = 0.5;
        session.onPosition(x, -60.0, z, nano, tick++, true);
        family.evaluate(Fixture.context(session, nano, tick));
        nano += 50_000_000L;
        for (int burst = 0; burst < 6; burst++) {
            double dx = (burst % 2 == 0) ? 0.2 : -0.2;
            for (int i = 0; i < 12; i++) {
                x += dx;
                session.onPosition(x, -60.0, z, nano, tick++, true);
                family.evaluate(Fixture.context(session, nano, tick));
                nano += 50_000_000L;
            }
            tick += 20;
            nano += 1_000_000_000L;
        }
        assertEquals(0, session.assessment().strikeCount(),
                "building pauses stretch 60 moving samples beyond the allowed span");
    }

    @Test
    void ignoresGridMovementRightAfterAnOrdinaryBlockPlacement() {
        HeadingGridFamily family = new HeadingGridFamily();
        Session session = Fixture.session(family);
        runFiringPath(session, family, Fixture.BASE_NANO, false);
        assertEquals(0, session.assessment().strikeCount(),
                "ordinary block placement must pause movement evidence");
    }

    @Test
    void keepsGridMovementEvidenceAfterACanonicalBaritonePlacement() {
        HeadingGridFamily family = new HeadingGridFamily();
        Session session = Fixture.session(family);
        runFiringPath(session, family, Fixture.BASE_NANO, true);
        assertEquals(1, session.assessment().strikeCount(),
                "a canonical placement-aim placement is Baritone's builder and must not suppress");
    }

    @Test
    void ignoresGridAlignedMovementPinnedAgainstAWall() {
        HeadingGridFamily family = new HeadingGridFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        double x = 0.5;
        double z = 10.3;
        BlockProbe wall = (bx, by, bz) -> bz == 9;
        session.onPosition(x, -60.0, z, nano, tick++, true);
        var start = Fixture.context(session, nano);
        start.setBlocks(wall);
        family.evaluate(start);
        nano += 50_000_000L;
        for (int step = 0; step < 60; step++) {
            x += step < 30 ? 0.2 : -0.2;
            session.onPosition(x, -60.0, z, nano, tick++, true);
            var context = Fixture.context(session, nano);
            context.setBlocks(wall);
            family.evaluate(context);
            nano += 50_000_000L;
        }
        assertEquals(0, session.assessment().strikeCount(),
                "collision with a wall forces grid-aligned movement in normal play");
    }

    @Test
    void firesOnJitteredGridMovementInOpenSpace() {
        HeadingGridFamily family = new HeadingGridFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        double[] pos = {0.5, 10.3};
        session.onPosition(pos[0], -60.0, pos[1], nano, tick++, true);
        family.evaluate(Fixture.context(session, nano));
        nano += 50_000_000L;
        int seq = 0;
        for (int step = 0; step < 60; step++) {
            double base = step < 30 ? -90.0 : 90.0;
            step(session, family, pos, base, seq++, nano, tick, null);
            nano += 50_000_000L;
            tick++;
        }
        assertEquals(1, session.assessment().strikeCount(),
                "the jittered grid-aligned walk in open space is Baritone pathfinding");
    }

    private static void runFiringPath(Session session, HeadingGridFamily family, long nano,
                                      boolean canonicalPlacement) {
        int tick = 1;
        double[] pos = {0.5, 0.5};
        session.onPosition(pos[0], -60.0, pos[1], nano, tick++, true);
        family.evaluate(Fixture.context(session, nano, tick));
        nano += 50_000_000L;
        double[] bases = {0.0, 90.0, 180.0};
        int seq = 0;
        int sample = 0;
        for (double base : bases) {
            for (int i = 0; i < 20; i++) {
                if (sample == 59) {
                    session.notePlaceAction(tick);
                    if (canonicalPlacement) {
                        session.notePrecisePlacement(tick);
                    }
                }
                step(session, family, pos, base, seq++, nano, tick++, null);
                nano += 50_000_000L;
                sample++;
            }
        }
    }

    private static void step(Session session, HeadingGridFamily family, double[] pos, double baseHeadingDeg,
                             int seq, long nano, int tick, BlockProbe probe) {
        double heading = Math.toRadians(baseHeadingDeg + JITTER[seq % JITTER.length]);
        pos[0] += -Math.sin(heading) * 0.2;
        pos[1] += Math.cos(heading) * 0.2;
        session.onPosition(pos[0], -60.0, pos[1], nano, tick, true);
        var context = Fixture.context(session, nano, tick);
        if (probe != null) {
            context.setBlocks(probe);
        }
        family.evaluate(context);
    }
}
