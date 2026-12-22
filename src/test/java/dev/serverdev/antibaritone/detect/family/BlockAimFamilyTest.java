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
            aimAndDig(session, block[0], block[1], block[2], faceToward(block), true, nano, tick);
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
            // Centre of the north face (z = block z), which looks towards the player.
            double targetX = block[0] + 0.5;
            double targetY = block[1] + 0.5;
            double targetZ = block[2];
            double horizontal = Angles.horizontalDistance(EYE_X, EYE_Z, targetX, targetZ);
            double yaw = Fixture.yawTo(EYE_X, EYE_Z, targetX, targetZ);
            double pitch = Fixture.pitchTo(FEET_Y + EYE_HEIGHT, targetY, horizontal);
            aimAndDigAtExact(session, block[0], block[1], block[2], 2, yaw, pitch, nano, tick);
            family.evaluate(context);
            nano += 200_000_000L;
            tick += 4;
            context = Fixture.context(session, nano);
        }

        assertEquals(0, session.assessment().strikeCount());
    }

    @Test
    void doesNotFireWhenAimingAtHeadLevelFaceCentreFromDistance() {
        BlockAimFamily family = new BlockAimFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        // Head-height blocks (centre 0.12 below the eye) at 4-5 blocks: aiming at the face
        // centre is only 0.15-0.25 degrees away from the block-centre ray, inside the old
        // tolerance. The face-centre hypothesis must reject these digs.
        int[][] digs = {
                {4, -59, 0, 4},
                {5, -59, 0, 4},
                {-4, -59, 0, 5},
                {-5, -59, 0, 5}
        };
        for (int[] dig : digs) {
            EvalContext context = Fixture.context(session, nano);
            double faceX = dig[3] == 4 ? dig[0] : dig[0] + 1.0;
            double faceY = dig[1] + 0.5;
            double faceZ = dig[2] + 0.5;
            aimAtPoint(session, dig[0], dig[1], dig[2], dig[3], faceX, faceY, faceZ, nano, tick);
            family.evaluate(context);
            nano += 200_000_000L;
            tick += 4;
        }
        assertEquals(0, session.assessment().strikeCount(),
                "aiming at the centre of a head-level face must not count as block-centre aim");
    }

    @Test
    void doesNotFireWhenPreciseTargetsAreRareAmongManyDigs() {
        BlockAimFamily family = new BlockAimFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        int[][] preciseBlocks = {{2, -60, 2}, {2, -60, 3}, {3, -60, 2}, {2, -60, 1}};
        int[] nextImprecise = {0};
        for (int i = 0; i < 4; i++) {
            for (int j = 0; j < 5; j++) {
                int bx = 3 + (nextImprecise[0] % 3);
                int bz = -1 - (nextImprecise[0] % 3);
                nextImprecise[0]++;
                EvalContext context = Fixture.context(session, nano);
                double targetX = bx + 0.5;
                double targetZ = bz + 0.5;
                double horizontal = Angles.horizontalDistance(EYE_X, EYE_Z, targetX, targetZ);
                double yaw = Fixture.yawTo(EYE_X, EYE_Z, targetX, targetZ) + 8.0;
                double pitch = Fixture.pitchTo(FEET_Y + EYE_HEIGHT, -59.5, horizontal) + 3.0;
                session.onRotation((float) yaw, (float) pitch, nano, tick);
                session.onPosition(EYE_X, FEET_Y, EYE_Z, nano, tick, true);
                session.onAction(ActionKind.DIG_START, bx, -60, bz, faceToward(new int[]{bx, -60, bz}),
                        0.0F, 0.0F, 0.0F, nano, tick);
                family.evaluate(context);
                nano += 200_000_000L;
                tick += 4;
            }
            EvalContext context = Fixture.context(session, nano);
            aimAndDig(session, preciseBlocks[i][0], preciseBlocks[i][1], preciseBlocks[i][2],
                    faceToward(preciseBlocks[i]), true, nano, tick);
            family.evaluate(context);
            nano += 200_000_000L;
            tick += 4;
        }
        assertEquals(0, session.assessment().strikeCount(),
                "4 precise digs among 24 digs must not reach the precision ratio");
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
            aimAndDig(session, block[0], block[1], block[2], faceToward(block), true, nano, tick);
            family.evaluate(context);
            nano += 200_000_000L;
            tick += 4;
            context = Fixture.context(session, nano);
        }

        assertEquals(0, session.assessment().strikeCount());
    }

    private static void aimAndDig(Session session, int x, int y, int z, int face, boolean snap,
                                  long nano, int tick) {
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
        aimAndDigAtExact(session, x, y, z, face, yaw, pitch, nano + 1_000_000L, tick + 1);
    }

    private static void aimAndDigAtExact(Session session, int x, int y, int z, int face,
                                         double yaw, double pitch, long nano, int tick) {
        session.onRotation((float) yaw, (float) pitch, nano, tick);
        session.onPosition(EYE_X, FEET_Y, EYE_Z, nano, tick, true);
        session.onAction(ActionKind.DIG_START, x, y, z, face, 0.0F, 0.0F, 0.0F, nano, tick);
    }

    private static void aimAtPoint(Session session, int x, int y, int z, int face,
                                   double targetX, double targetY, double targetZ, long nano, int tick) {
        double horizontal = Angles.horizontalDistance(EYE_X, EYE_Z, targetX, targetZ);
        double yaw = Fixture.yawTo(EYE_X, EYE_Z, targetX, targetZ);
        double pitch = Fixture.pitchTo(FEET_Y + EYE_HEIGHT, targetY, horizontal);
        session.onRotation((float) (yaw + 6.0), (float) (pitch + 3.0), nano, tick);
        aimAndDigAtExact(session, x, y, z, face, yaw, pitch, nano + 1_000_000L, tick + 1);
    }

    /** Face id of the side of a block that points towards the player at (0.5, 0.5). */
    private static int faceToward(int[] block) {
        double dx = EYE_X - (block[0] + 0.5);
        double dy = FEET_Y + EYE_HEIGHT - (block[1] + 0.5);
        double dz = EYE_Z - (block[2] + 0.5);
        double ax = Math.abs(dx);
        double ay = Math.abs(dy);
        double az = Math.abs(dz);
        if (ax >= ay && ax >= az) {
            return dx < 0 ? 4 : 5; // WEST / EAST
        }
        if (ay >= az) {
            return dy < 0 ? 0 : 1; // DOWN / UP
        }
        return dz < 0 ? 2 : 3; // NORTH / SOUTH
    }
}