package dev.serverdev.antibaritone.detect.family;

import dev.serverdev.antibaritone.detect.BlockProbe;
import dev.serverdev.antibaritone.detect.Fixture;
import dev.serverdev.antibaritone.session.Session;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HeadingGridFamilyTest {

    @Test
    void firesOnEightConnectedPathHeadings() {
        HeadingGridFamily family = new HeadingGridFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        double x = 0.5;
        double z = 0.5;
        // 21 steps of 0.2 blocks along a diagonal, then +X, then -Z: three 45-degree bins.
        for (int i = 0; i < 21; i++) {
            x += 0.2;
            z += 0.2;
            session.onPosition(x, -60.0, z, nano, tick++, true);
            family.evaluate(Fixture.context(session, nano));
            nano += 50_000_000L;
        }
        for (int i = 0; i < 21; i++) {
            x += 0.2;
            session.onPosition(x, -60.0, z, nano, tick++, true);
            family.evaluate(Fixture.context(session, nano));
            nano += 50_000_000L;
        }
        for (int i = 0; i < 21; i++) {
            z -= 0.2;
            session.onPosition(x, -60.0, z, nano, tick++, true);
            family.evaluate(Fixture.context(session, nano));
            nano += 50_000_000L;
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
        double x = 0.5;
        double z = 0.5;
        for (int i = 0; i < 120; i++) {
            x += (i % 2 == 0) ? 0.2 : 0.0;
            z += (i % 2 == 0) ? 0.0 : 0.2;
            session.onPosition(x, -60.0, z, nano, tick++, true);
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
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        runFiringPath(session, family, nano, tick, false);
        assertEquals(0, session.assessment().strikeCount(),
                "ordinary block placement must pause movement evidence");
    }

    @Test
    void keepsGridMovementEvidenceAfterACanonicalBaritonePlacement() {
        HeadingGridFamily family = new HeadingGridFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        runFiringPath(session, family, nano, tick, true);
        assertEquals(1, session.assessment().strikeCount(),
                "a canonical placement-aim placement is Baritone's builder and must not suppress");
    }

    private static void runFiringPath(Session session, HeadingGridFamily family, long nano, int tick,
                                      boolean canonicalPlacement) {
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
                if (canonicalPlacement) {
                    session.notePrecisePlacement(tick);
                }
            }
            session.onPosition(x, -60.0, z, nano, tick++, true);
            family.evaluate(Fixture.context(session, nano, tick));
            nano += 50_000_000L;
        }
    }

    @Test
    void ignoresGridAlignedMovementPinnedAgainstAWall() {
        HeadingGridFamily family = new HeadingGridFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        double x = 0.5;
        double z = 10.3;
        // Wall block at z = 9 occupies [9, 10]; the player box at z = 10.3 touches its face.
        BlockProbe wall = (bx, by, bz) -> bz == 9;
        session.onPosition(x, -60.0, z, nano, tick++, true);
        var start = Fixture.context(session, nano);
        start.setBlocks(wall);
        family.evaluate(start);
        nano += 50_000_000L;
        // Sliding back and forth along the wall: exact cardinal headings, two bins, 12 blocks.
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
    void firesOnTheSameGridAlignedMovementInOpenSpace() {
        HeadingGridFamily family = new HeadingGridFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        double x = 0.5;
        double z = 10.3;
        session.onPosition(x, -60.0, z, nano, tick++, true);
        family.evaluate(Fixture.context(session, nano));
        nano += 50_000_000L;
        for (int step = 0; step < 60; step++) {
            x += step < 30 ? 0.2 : -0.2;
            session.onPosition(x, -60.0, z, nano, tick++, true);
            family.evaluate(Fixture.context(session, nano));
            nano += 50_000_000L;
        }
        assertEquals(1, session.assessment().strikeCount(),
                "the wall guard must be what suppresses the wall-slide case");
    }
}