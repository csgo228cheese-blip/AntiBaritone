package dev.serverdev.antibaritone.detect.family;

import dev.serverdev.antibaritone.detect.EvalContext;
import dev.serverdev.antibaritone.detect.Fixture;
import dev.serverdev.antibaritone.session.ActionKind;
import dev.serverdev.antibaritone.session.Session;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TraversePitchFamilyTest {

    @Test
    void firesAfterThreeTwoHighColumns() {
        TraversePitchFamily family = new TraversePitchFamily();
        Session session = Fixture.session(family);
        session.setSprinting(true);
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        int[][] columns = {{1, 1}, {0, 1}, {1, 0}};
        for (int[] column : columns) {
            for (int height = 0; height < 2; height++) {
                digColumn(session, column[0], -60 + height, column[1], 26.0, nano, tick);
                family.evaluate(Fixture.context(session, nano));
                nano += 1_000_000_000L;
                tick += 20;
            }
        }
        assertEquals(1, session.assessment().strikeCount());
    }

    @Test
    void ignoresDifferentPitch() {
        TraversePitchFamily family = new TraversePitchFamily();
        Session session = Fixture.session(family);
        session.setSprinting(true);
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        int[][] columns = {{1, 1}, {0, 1}, {1, 0}};
        for (int[] column : columns) {
            for (int height = 0; height < 2; height++) {
                digColumn(session, column[0], -60 + height, column[1], 19.0, nano, tick);
                family.evaluate(Fixture.context(session, nano));
                nano += 1_000_000_000L;
                tick += 20;
            }
        }
        assertEquals(0, session.assessment().strikeCount());
    }

    @Test
    void ignoresWalkingPlayersThatAreNotSprinting() {
        TraversePitchFamily family = new TraversePitchFamily();
        Session session = Fixture.session(family);
        session.setSprinting(false);
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        int[][] columns = {{1, 1}, {0, 1}, {1, 0}};
        for (int[] column : columns) {
            for (int height = 0; height < 2; height++) {
                digColumn(session, column[0], -60 + height, column[1], 26.0, nano, tick);
                family.evaluate(Fixture.context(session, nano));
                nano += 1_000_000_000L;
                tick += 20;
            }
        }
        assertEquals(0, session.assessment().strikeCount());
    }

    private static void digColumn(Session session, int x, int y, int z, double pitch, long nano, int tick) {
        session.onPosition(0.5, -60.0, 0.5, nano, tick, true);
        session.onAction(ActionKind.DIG_START, x, y, z, 1, 0.0F, 0.0F, 0.0F, nano, tick);
        for (int i = 0; i < 10; i++) {
            float samplePitch = (float) (pitch + (i % 2 == 0 ? 0.0 : 0.05));
            float sampleYaw = (float) (30.0 + i * 0.5);
            session.onRotation(sampleYaw, samplePitch, nano + (i + 1) * 50_000_000L, tick + i + 1);
        }
        session.onAction(ActionKind.DIG_FINISH, 0, 0, 0, 1, 0.0F, 0.0F, 0.0F,
                nano + 600_000_000L, tick + 12);
    }
}