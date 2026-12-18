package dev.serverdev.antibaritone.detect.family;

import dev.serverdev.antibaritone.detect.EvalContext;
import dev.serverdev.antibaritone.detect.Fixture;
import dev.serverdev.antibaritone.math.Angles;
import dev.serverdev.antibaritone.session.ActionKind;
import dev.serverdev.antibaritone.session.Session;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BlockAimFamilyTest {

    private static final double EYE_X = 0.5;
    private static final double FEET_Y = -60.0;
    private static final double EYE_Z = 0.5;
    private static final double EYE_HEIGHT = 1.62;

    @Test
    void firesAfterFourDistinctBlocksAimedAtTheirCentres() {
        BlockAimFamily family = new BlockAimFamily();
        Session session = Fixture.session(family);
        EvalContext context = Fixture.context(session, Fixture.BASE_NANO);

        int[][] blocks = {{2, -60, 2}, {2, -60, 3}, {3, -60, 2}, {2, -60, 1}};
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        for (int[] block : blocks) {
            aimAndDig(session, block[0], block[1], block[2], true, nano, tick);
            family.evaluate(context);
            nano += 200_000_000L;
            tick += 4;
            context = Fixture.context(session, nano);
        }

        assertEquals(1, session.assessment().strikeCount());
        assertEquals(1.5, session.assessment().score(), 1e-9);
    }

    @Test
    void doesNotFireWhenAimingAtTheVisibleFaceCentre() {
        BlockAimFamily family = new BlockAimFamily();
        Session session = Fixture.session(family);
        EvalContext context = Fixture.context(session, Fixture.BASE_NANO);

        int[][] blocks = {{2, -60, 2}, {2, -60, 3}, {3, -60, 2}, {2, -60, 1}};
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        for (int[] block : blocks) {
            // Centre of the block face that looks towards the player.
            double targetX = block[0] + 0.5;
            double targetY = block[1] + 0.5;
            double targetZ = block[2];
            double horizontal = Angles.horizontalDistance(EYE_X, EYE_Z, targetX, targetZ);
            double yaw = Fixture.yawTo(EYE_X, EYE_Z, targetX, targetZ);
            double pitch = Fixture.pitchTo(FEET_Y + EYE_HEIGHT, targetY, horizontal);
            aimAndDigExact(session, block[0], block[1], block[2], yaw, pitch, nano, tick);
            family.evaluate(context);
            nano += 200_000_000L;
            tick += 4;
            context = Fixture.context(session, nano);
        }

        assertEquals(0, session.assessment().strikeCount());
    }

    @Test
    void doesNotFireWithOnlyThreeDistinctBlocks() {
        BlockAimFamily family = new BlockAimFamily();
        Session session = Fixture.session(family);
        EvalContext context = Fixture.context(session, Fixture.BASE_NANO);

        int[][] blocks = {{2, -60, 2}, {2, -60, 3}, {3, -60, 2}};
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        for (int[] block : blocks) {
            aimAndDig(session, block[0], block[1], block[2], true, nano, tick);
            family.evaluate(context);
            nano += 200_000_000L;
            tick += 4;
            context = Fixture.context(session, nano);
        }

        assertEquals(0, session.assessment().strikeCount());
    }

    private static void aimAndDig(Session session, int x, int y, int z, boolean snap, long nano, int tick) {
        double targetX = x + 0.5;
        double targetY = y + 0.5;
        double targetZ = z + 0.5;
        double horizontal = Angles.horizontalDistance(EYE_X, EYE_Z, targetX, targetZ);
        double yaw = Fixture.yawTo(EYE_X, EYE_Z, targetX, targetZ);
        double pitch = Fixture.pitchTo(FEET_Y + EYE_HEIGHT, targetY, horizontal);
        if (snap) {
            session.onRotation((float) (yaw + 6.0), (float) (pitch + 3.0), nano, tick);
        } else {
            session.onRotation((float) yaw, (float) pitch, nano, tick);
        }
        aimAndDigExact(session, x, y, z, yaw, pitch, nano + 1_000_000L, tick + 1);
    }

    private static void aimAndDigExact(Session session, int x, int y, int z, double yaw, double pitch,
                                       long nano, int tick) {
        session.onRotation((float) yaw, (float) pitch, nano, tick);
        session.onPosition(EYE_X, FEET_Y, EYE_Z, nano, tick, true);
        session.onAction(ActionKind.DIG_START, x, y, z, 0, 0.0F, 0.0F, 0.0F, nano, tick);
    }
}