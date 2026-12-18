package dev.serverdev.antibaritone.detect.family;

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
}