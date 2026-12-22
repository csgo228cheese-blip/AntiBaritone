package dev.serverdev.antibaritone.detect.family;

import dev.serverdev.antibaritone.detect.EvalContext;
import dev.serverdev.antibaritone.detect.Fixture;
import dev.serverdev.antibaritone.session.ActionKind;
import dev.serverdev.antibaritone.session.Session;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PitchLockFamilyTest {

    private static final double[] BARITONE_YAW = {0.0, 0.6, 0.1, -0.5, 0.0, 0.5, -0.3, 0.2};

    @Test
    void firesOnTwoBlocksAtDifferentHeightsWithTheSameLockedPitch() {
        PitchLockFamily family = new PitchLockFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        dig(session, family, 2, -60, 0, 25.95, BARITONE_YAW, nano, 1);
        nano += 1_000_000_000L;
        dig(session, family, 2, -59, 0, 25.95, BARITONE_YAW, nano, 21);
        assertTrue(session.assessment().strikeCount() >= 1, "vertical pitch lock must strike");
        assertTrue(session.assessment().lastStrike().detail().contains("pitch"));
    }

    @Test
    void firesOnThreeFlatBlocksAtTheTraversePitch() {
        PitchLockFamily family = new PitchLockFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        for (int i = 0; i < 3; i++) {
            dig(session, family, 2 + i, -60, 0, 25.95, BARITONE_YAW, nano, 1 + i * 20);
            nano += 1_000_000_000L;
        }
        assertEquals(1, session.assessment().strikeCount(), "three 26-degree blocks must strike");
    }

    @Test
    void ignoresSmoothHorizontalMouseSweep() {
        PitchLockFamily family = new PitchLockFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        double[] sweep = {0.0, 0.5, 1.0, 1.5, 2.0, 2.5, 3.0, 3.5};
        dig(session, family, 2, -60, 0, 25.95, sweep, nano, 1);
        nano += 1_000_000_000L;
        dig(session, family, 2, -59, 0, 25.95, sweep, nano, 21);
        assertEquals(0, session.assessment().strikeCount(),
                "a monotonic sweep towards the target is normal mouse movement");
    }

    @Test
    void ignoresCentreAimedDigs() {
        PitchLockFamily family = new PitchLockFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        // yaw/pitch that point exactly at the centre of each block from eye (0.5, -58.38, 0.5)
        double centreYaw = -90.0;
        for (int i = 0; i < 3; i++) {
            double centrePitch = Fixture.pitchTo(-58.38, -60 - i + 0.5, 2.0);
            double[] offsets = {0.0, 0.3, -0.3, 0.2, -0.2, 0.1, -0.1, 0.0};
            digAt(session, family, 2, -60 - i, 0, centrePitch, centreYaw, offsets, nano, 1 + i * 20);
            nano += 1_000_000_000L;
        }
        assertEquals(0, session.assessment().strikeCount(),
                "centre-aimed digs belong to block-aim, not pitch-lock");
    }

    @Test
    void ignoresPitchDrift() {
        PitchLockFamily family = new PitchLockFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        double[] drift = {25.9, 26.0, 26.1, 26.2, 26.1, 26.0, 25.9, 26.0};
        digWithPitches(session, family, 2, -60, 0, drift, BARITONE_YAW, nano, 1);
        nano += 1_000_000_000L;
        digWithPitches(session, family, 2, -59, 0, drift, BARITONE_YAW, nano, 21);
        assertEquals(0, session.assessment().strikeCount(), "moving pitch is not a lock");
    }

    @Test
    void ignoresSingleQualifyingDig() {
        PitchLockFamily family = new PitchLockFamily();
        Session session = Fixture.session(family);
        dig(session, family, 2, -60, 0, 25.95, BARITONE_YAW, Fixture.BASE_NANO, 1);
        assertEquals(0, session.assessment().strikeCount());
    }

    @Test
    void horizontalRowAtAnotherPitchDoesNotFire() {
        PitchLockFamily family = new PitchLockFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        for (int i = 0; i < 4; i++) {
            dig(session, family, 2 + i, -60, 0, 40.0, BARITONE_YAW, nano, 1 + i * 20);
            nano += 1_000_000_000L;
        }
        assertEquals(0, session.assessment().strikeCount(),
                "a horizontal row at an arbitrary pitch is not a vertical lock or the 26-degree pattern");
    }

    private static void dig(Session session, PitchLockFamily family, int x, int y, int z,
                            double pitch, double[] yawOffsets, long nano, int tick) {
        double[] pitches = new double[yawOffsets.length];
        java.util.Arrays.fill(pitches, pitch);
        digWithPitches(session, family, x, y, z, pitches, yawOffsets, nano, tick);
    }

    private static void digWithPitches(Session session, PitchLockFamily family, int x, int y, int z,
                                       double[] pitches, double[] yawOffsets, long nano, int tick) {
        digAt(session, family, x, y, z, pitches, -90.0, yawOffsets, nano, tick);
    }

    private static void digAt(Session session, PitchLockFamily family, int x, int y, int z,
                              double pitch, double yaw, double[] yawOffsets, long nano, int tick) {
        double[] pitches = new double[yawOffsets.length];
        java.util.Arrays.fill(pitches, pitch);
        digAt(session, family, x, y, z, pitches, yaw, yawOffsets, nano, tick);
    }

    private static void digAt(Session session, PitchLockFamily family, int x, int y, int z,
                              double[] pitches, double yaw, double[] yawOffsets, long nano, int tick) {
        session.onPosition(0.5, -60.0, 0.5, nano, tick, true);
        session.onAction(ActionKind.DIG_START, x, y, z, 1, 0.0F, 0.0F, 0.0F, nano, tick);
        for (int i = 0; i < yawOffsets.length; i++) {
            session.onRotation((float) (yaw + yawOffsets[i]), (float) pitches[i],
                    nano + (i + 1) * 50_000_000L, tick + i + 1);
        }
        long finishNano = nano + 600_000_000L;
        session.onAction(ActionKind.DIG_FINISH, x, y, z, 1, 0.0F, 0.0F, 0.0F, finishNano, tick + 12);
        EvalContext context = Fixture.context(session, finishNano + 1_000_000L, tick + 13);
        family.evaluate(context);
    }
}
