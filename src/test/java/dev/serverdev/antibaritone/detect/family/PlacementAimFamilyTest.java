package dev.serverdev.antibaritone.detect.family;

import dev.serverdev.antibaritone.detect.EvalContext;
import dev.serverdev.antibaritone.detect.Fixture;
import dev.serverdev.antibaritone.math.Angles;
import dev.serverdev.antibaritone.session.PlacementRecord;
import dev.serverdev.antibaritone.session.Session;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PlacementAimFamilyTest {

    private static final double EYE_X = 0.5;
    private static final double FEET_Y = -60.0;
    private static final double EYE_Z = 0.5;

    @Test
    void firesOnBaritoneQuarterHeightPlacements() {
        PlacementAimFamily family = new PlacementAimFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        int[][] targets = {{2, -60, 2}, {2, -60, 3}, {2, -60, 4}, {2, -60, 1}};
        for (int[] target : targets) {
            place(session, target[0], target[1], target[2], 0.25F, nano, tick);
            EvalContext context = Fixture.context(session, nano);
            family.evaluate(context);
            nano += 200_000_000L;
            tick += 4;
        }
        assertEquals(1, session.assessment().strikeCount());
    }

    @Test
    void ignoresFaceCentrePlacements() {
        PlacementAimFamily family = new PlacementAimFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        int[][] targets = {{2, -60, 2}, {2, -60, 3}, {2, -60, 4}, {2, -60, 1}};
        for (int[] target : targets) {
            place(session, target[0], target[1], target[2], 0.5F, nano, tick);
            family.evaluate(Fixture.context(session, nano));
            nano += 200_000_000L;
            tick += 4;
        }
        assertEquals(0, session.assessment().strikeCount());
    }

    @Test
    void ignoresVerticalPlacements() {
        PlacementAimFamily family = new PlacementAimFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        for (int i = 0; i < 5; i++) {
            int againstX = 2;
            int againstY = -60;
            int againstZ = 2 + i;
            int placedX = againstX;
            int placedY = againstY + 1;
            int placedZ = againstZ;
            float yaw = (float) Fixture.yawTo(EYE_X, EYE_Z, againstX + 0.5, againstZ + 0.5);
            float pitch = (float) Fixture.pitchTo(FEET_Y + 1.62, againstY + 1.0,
                    Angles.horizontalDistance(EYE_X, EYE_Z, againstX + 0.5, againstZ + 0.5));
            session.onRotation(yaw, pitch, nano, tick);
            session.onPosition(EYE_X, FEET_Y, EYE_Z, nano, tick, true);
            session.addPlacement(new PlacementRecord(againstX, againstY, againstZ, placedX, placedY, placedZ,
                    0.5F, 1.0F, 0.5F, true,
                    session.rotations().head() - 1L, session.positions().head() - 1L,
                    nano, tick, false));
            family.evaluate(Fixture.context(session, nano));
            nano += 200_000_000L;
            tick += 4;
        }
        assertEquals(0, session.assessment().strikeCount());
    }

    private static void place(Session session, int againstX, int againstY, int againstZ, float cursorY,
                              long nano, int tick) {
        int placedX = againstX + 1;
        int placedY = againstY;
        int placedZ = againstZ;
        double aimX = (placedX + againstX + 1.0) * 0.5;
        double aimY = (placedY + againstY + 0.5) * 0.5;
        double aimZ = (placedZ + againstZ + 1.0) * 0.5;
        double horizontal = Angles.horizontalDistance(EYE_X, EYE_Z, aimX, aimZ);
        float yaw = (float) Fixture.yawTo(EYE_X, EYE_Z, aimX, aimZ);
        float pitch = (float) Fixture.pitchTo(FEET_Y + 1.62, aimY, horizontal);
        session.onRotation(yaw, pitch, nano, tick);
        session.onPosition(EYE_X, FEET_Y, EYE_Z, nano, tick, true);
        session.addPlacement(new PlacementRecord(againstX, againstY, againstZ, placedX, placedY, placedZ,
                1.0F, cursorY, 0.5F, true,
                session.rotations().head() - 1L, session.positions().head() - 1L,
                nano, tick, false));
    }
}