package dev.serverdev.antibaritone.detect.family;

import dev.serverdev.antibaritone.detect.Fixture;
import dev.serverdev.antibaritone.session.Session;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PathAimFamilyTest {

    @Test
    void firesOnADiagonalThenStraightThenVerticalPathThroughBlockCentres() {
        PathAimFamily family = new PathAimFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        // Segment 1: diagonal from (0.5, 0.5) to (4.5, 4.5), 20 steps of 0.2.
        for (int i = 1; i <= 21; i++) {
            session.onPosition(0.5 + i * 0.2, -60.0, 0.5 + i * 0.2, nano, tick++, true);
            family.evaluate(Fixture.context(session, nano));
            nano += 50_000_000L;
        }
        // Segment 2: straight along +X from (4.5, 4.5) to (8.5, 4.5).
        for (int i = 1; i <= 21; i++) {
            session.onPosition(4.5 + i * 0.2, -60.0, 4.5, nano, tick++, true);
            family.evaluate(Fixture.context(session, nano));
            nano += 50_000_000L;
        }
        // Segment 3: straight along -Z from (8.5, 4.5) to (8.5, 0.5).
        for (int i = 1; i <= 21; i++) {
            session.onPosition(8.5, -60.0, 4.5 - i * 0.2, nano, tick++, true);
            family.evaluate(Fixture.context(session, nano));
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
        // Straight walking with a 2.6 degree course correction that crosses a 45 degree heading
        // boundary: 53/60 hits (88%), 7 distinct centres, 2 bins. The old 85%/3-target thresholds
        // accepted this as path-aim; a human walk must not.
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
        // Building-style movement: short straight bursts separated by idle pauses. The 60 moving
        // samples then span far more than max-span-ticks (120), unlike continuous pathfinding.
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
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        double x = 0.5;
        double z = 0.5;
        session.onPosition(x, -60.0, z, nano, tick++, true);
        family.evaluate(Fixture.context(session, nano, tick));
        nano += 50_000_000L;
        for (int i = 0; i < 60; i++) {
            if (i < 30) {
                x += 0.2;
                z += 0.2;
            } else if (i < 50) {
                x += 0.2;
            } else {
                z -= 0.2;
            }
            if (i == 59) {
                session.notePlaceAction(tick);
            }
            session.onPosition(x, -60.0, z, nano, tick++, true);
            family.evaluate(Fixture.context(session, nano, tick));
            nano += 50_000_000L;
        }
        assertEquals(0, session.assessment().strikeCount(),
                "ordinary block placement must pause movement evidence");
    }

    @Test
    void keepsMovementEvidenceAfterACanonicalBaritonePlacement() {
        PathAimFamily family = new PathAimFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        double x = 0.5;
        double z = 0.5;
        session.onPosition(x, -60.0, z, nano, tick++, true);
        family.evaluate(Fixture.context(session, nano, tick));
        nano += 50_000_000L;
        for (int i = 0; i < 60; i++) {
            if (i < 30) {
                x += 0.2;
                z += 0.2;
            } else if (i < 50) {
                x += 0.2;
            } else {
                z -= 0.2;
            }
            if (i == 59) {
                session.notePlaceAction(tick);
                session.notePrecisePlacement(tick);
            }
            session.onPosition(x, -60.0, z, nano, tick++, true);
            family.evaluate(Fixture.context(session, nano, tick));
            nano += 50_000_000L;
        }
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
        // 60 moving ticks (12 blocks) that keep passing through the same handful of centres.
        for (int step = 0; step < 60; step++) {
            z += ((step / 10) % 2 == 0) ? 0.2 : -0.2;
            session.onPosition(x, -60.0, z, nano, tick++, true);
            family.evaluate(Fixture.context(session, nano));
            nano += 50_000_000L;
        }
        assertEquals(0, session.assessment().strikeCount(),
                "fewer than 10 distinct centres in the window must not reach min-targets");
    }
}