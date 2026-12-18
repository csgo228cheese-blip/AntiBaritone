package dev.serverdev.antibaritone.session;

import dev.serverdev.antibaritone.detect.EvalContext;
import dev.serverdev.antibaritone.detect.Fixture;
import dev.serverdev.antibaritone.detect.family.BlockAimFamily;
import dev.serverdev.antibaritone.math.Angles;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SessionResetTest {

    @Test
    void resetClearsRingsAndDoesNotReplayStaleActions() {
        BlockAimFamily family = new BlockAimFamily();
        Session session = Fixture.session(family);
        EvalContext context = Fixture.context(session, Fixture.BASE_NANO);
        int[][] blocks = {{2, -60, 2}, {2, -60, 3}, {3, -60, 2}, {2, -60, 1}};
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        for (int[] block : blocks) {
            double targetX = block[0] + 0.5;
            double targetY = block[1] + 0.5;
            double targetZ = block[2] + 0.5;
            double horizontal = Angles.horizontalDistance(0.5, 0.5, targetX, targetZ);
            float yaw = (float) Fixture.yawTo(0.5, 0.5, targetX, targetZ);
            float pitch = (float) Fixture.pitchTo(-59 + 1.62, targetY, horizontal);
            session.onRotation((float) (yaw + 6.0), (float) (pitch + 3.0), nano, tick);
            session.onRotation(yaw, pitch, nano + 1_000_000L, tick + 1);
            session.onPosition(0.5, -59.0, 0.5, nano + 1_000_000L, tick + 1, true);
            session.onAction(ActionKind.DIG_START, block[0], block[1], block[2], 0,
                    0.0F, 0.0F, 0.0F, nano + 1_000_000L, tick + 1);
            family.evaluate(context);
            nano += 200_000_000L;
            tick += 4;
        }
        assertEquals(1, session.assessment().strikeCount());

        session.resetDetectors();
        assertEquals(0, session.assessment().strikeCount());
        assertEquals(0, session.assessment().score(), 1e-9);
        assertEquals(0, session.rotations().head());
        assertEquals(0, session.positions().head());
        assertEquals(0, session.actions().head());

        // A new evaluation pass must not resurrect the cleared actions.
        family.evaluate(Fixture.context(session, nano));
        assertEquals(0, session.assessment().strikeCount());
        assertTrue(session.assessment().score() == 0.0);
    }
}