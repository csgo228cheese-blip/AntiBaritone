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
}