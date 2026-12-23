package dev.serverdev.antibaritone.detect.family;

import dev.serverdev.antibaritone.detect.Fixture;
import dev.serverdev.antibaritone.session.Session;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PathAimFamilyTest {

    /** Small deterministic Baritone-style steering wobble (degrees, sums to zero). */
    private static final double[] JITTER = {0.35, -0.30, -0.20, 0.25, -0.35, 0.30, 0.20, -0.25};

    @Test
    void firesOnJitteredWalkThroughBlockCentres() {
        PathAimFamily family = new PathAimFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        double[] pos = {0.5, 0.5};
        session.onPosition(pos[0], -60.0, pos[1], nano, tick++, true);
        family.evaluate(Fixture.context(session, nano));
        nano += 50_000_000L;
        for (int i = 0; i < 60; i++) {
            step(session, family, pos, 0.0, i, nano, tick);
            nano += 50_000_000L;
            tick++;
        }
        assertEquals(1, session.assessment().strikeCount(),
                "a jittered path through block centres is Baritone pathfinding");
    }

    @Test
    void firesOnADiagonalThenStraightThenVerticalPathThroughBlockCentres() {
        PathAimFamily family = new PathAimFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        double[] pos = {0.5, 0.5};
        session.onPosition(pos[0], -60.0, pos[1], nano, tick++, true);
        family.evaluate(Fixture.context(session, nano));
        nano += 50_000_000L;
        int seq = 0;
        // Diagonal 20 steps of 0.15 per axis lands exactly on a block-centre column (3.5, 3.5).
        for (int i = 0; i < 20; i++) {
            step(session, family, pos, -45.0, seq++, nano, tick++, 0.15 * Math.sqrt(2.0));
            nano += 50_000_000L;
        }
        for (int i = 0; i < 20; i++) {
            step(session, family, pos, -90.0, seq++, nano, tick++, 0.2);
            nano += 50_000_000L;
        }
        for (int i = 0; i < 20; i++) {
            step(session, family, pos, 180.0, seq++, nano, tick++, 0.2);
            nano += 50_000_000L;
        }
        assertEquals(1, session.assessment().strikeCount());
    }

    @Test
    void ignoresStraightWalkingAlongAColumn() {
        PathAimFamily family = new PathAimFamily();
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
    void ignoresBridgeWalkAlongBlockCentresWithHeadingQuiverAcrossTheOldBinBoundary() {
        PathAimFamily family = new PathAimFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        double[] pos = {0.5, 0.5};
        session.onPosition(pos[0], -60.0, pos[1], nano, tick++, true);
        family.evaluate(Fixture.context(session, nano));
        nano += 50_000_000L;
        for (int i = 0; i < 80; i++) {
            // +Z with a +-0.05 degree mouse quiver: 100% centre hits and both sides of the old
            // 45-degree bin boundary at 0 degrees, exactly what used to flag bridge walkers.
            double heading = Math.toRadians(i % 2 == 0 ? 0.05 : -0.05);
            pos[0] += -Math.sin(heading) * 0.2;
            pos[1] += Math.cos(heading) * 0.2;
            session.onPosition(pos[0], -60.0, pos[1], nano, tick++, true);
            family.evaluate(Fixture.context(session, nano));
            nano += 50_000_000L;
        }
        assertEquals(0, session.assessment().strikeCount(),
                "straight human bridge walking has no steering micro-jitter");
    }

    @Test
    void ignoresWalkingOffCentre() {
        PathAimFamily family = new PathAimFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        for (int i = 1; i <= 80; i++) {
            session.onPosition(0.5 + 0.17, -60.0, 0.5 + i * 0.2, nano, tick++, true);
            family.evaluate(Fixture.context(session, nano));
            nano += 50_000_000L;
        }
        assertEquals(0, session.assessment().strikeCount());
    }

    @Test
    void ignoresStraightHumanWalkThatBarelyPassedTheOldThreshold() {
        PathAimFamily family = new PathAimFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        double x = 99.80945915501542;
        double z = 81.68494481600477;
        double firstHeading = 133.89577377994334;
        double secondHeading = 136.5;
        session.onPosition(x, -60.0, z, nano, tick++, true);
        family.evaluate(Fixture.context(session, nano));
        nano += 50_000_000L;
        // Straight walking with a 2.6 degree course correction: 53/60 hits (88%), 7 distinct
        // centres. A human walk must not strike.
        for (int i = 0; i < 60; i++) {
            double heading = i < 30 ? firstHeading : secondHeading;
            double radians = Math.toRadians(heading);
            x += -Math.sin(radians) * 0.2158;
            z += Math.cos(radians) * 0.2158;
            session.onPosition(x, -60.0, z, nano, tick++, true);
            family.evaluate(Fixture.context(session, nano));
            nano += 50_000_000L;
        }
        assertEquals(0, session.assessment().strikeCount(),
                "ordinary straight walking with 53/60 hits and 7 centres must not strike");
    }

    @Test
    void ignoresIntermittentWalkingAcrossLongPauses() {
        PathAimFamily family = new PathAimFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        double x = 0.5;
        double z = 0.5;
        session.onPosition(x, -60.0, z, nano, tick++, true);
        family.evaluate(Fixture.context(session, nano, tick));
        nano += 50_000_000L;
        int[][] bursts = {{20, 1}, {10, -1}, {20, 1}, {10, -1}, {20, 1}, {10, -1}};
        for (int[] burst : bursts) {
            for (int i = 0; i < burst[0]; i++) {
                z += 0.2 * burst[1];
                session.onPosition(x, -60.0, z, nano, tick++, true);
                family.evaluate(Fixture.context(session, nano, tick));
                nano += 50_000_000L;
            }
            tick += 20;
            nano += 1_000_000_000L;
        }
        assertEquals(0, session.assessment().strikeCount(),
                "a moving window stretched over long pauses is not continuous pathfinding");
    }

    @Test
    void ignoresMovementRightAfterAnOrdinaryBlockPlacement() {
        PathAimFamily family = new PathAimFamily();
        Session session = Fixture.session(family);
        runFiringPath(session, family, Fixture.BASE_NANO, false);
        assertEquals(0, session.assessment().strikeCount(),
                "ordinary block placement must pause movement evidence");
    }

    @Test
    void keepsMovementEvidenceAfterACanonicalBaritonePlacement() {
        PathAimFamily family = new PathAimFamily();
        Session session = Fixture.session(family);
        runFiringPath(session, family, Fixture.BASE_NANO, true);
        assertEquals(1, session.assessment().strikeCount(),
                "a canonical placement-aim placement is Baritone's builder and must not suppress");
    }

    @Test
    void ignoresOscillatingWalkOverFewCentres() {
        PathAimFamily family = new PathAimFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        double x = 0.5;
        double z = 0.5;
        session.onPosition(x, -60.0, z, nano, tick++, true);
        family.evaluate(Fixture.context(session, nano));
        nano += 50_000_000L;
        for (int step = 0; step < 60; step++) {
            z += ((step / 10) % 2 == 0) ? 0.2 : -0.2;
            session.onPosition(x, -60.0, z, nano, tick++, true);
            family.evaluate(Fixture.context(session, nano));
            nano += 50_000_000L;
        }
        assertEquals(0, session.assessment().strikeCount(),
                "fewer than 10 distinct centres in the window must not reach min-targets");
    }

    private static void runFiringPath(Session session, PathAimFamily family, long nano,
                                      boolean canonicalPlacement) {
        int tick = 1;
        double[] pos = {0.5, 0.5};
        session.onPosition(pos[0], -60.0, pos[1], nano, tick++, true);
        family.evaluate(Fixture.context(session, nano, tick));
        nano += 50_000_000L;
        for (int i = 0; i < 60; i++) {
            if (i == 59) {
                session.notePlaceAction(tick);
                if (canonicalPlacement) {
                    session.notePrecisePlacement(tick);
                }
            }
            step(session, family, pos, 0.0, i, nano, tick);
            nano += 50_000_000L;
            tick++;
        }
    }

    private static void step(Session session, PathAimFamily family, double[] pos, double baseHeadingDeg,
                             int seq, long nano, int tick) {
        step(session, family, pos, baseHeadingDeg, seq, nano, tick, 0.2);
    }

    private static void step(Session session, PathAimFamily family, double[] pos, double baseHeadingDeg,
                             int seq, long nano, int tick, double length) {
        double heading = Math.toRadians(baseHeadingDeg + JITTER[seq % JITTER.length]);
        pos[0] += -Math.sin(heading) * length;
        pos[1] += Math.cos(heading) * length;
        session.onPosition(pos[0], -60.0, pos[1], nano, tick, true);
        family.evaluate(Fixture.context(session, nano, tick));
    }
}
