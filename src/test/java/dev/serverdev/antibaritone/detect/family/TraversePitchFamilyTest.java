package dev.serverdev.antibaritone.detect.family;

import dev.serverdev.antibaritone.detect.BlockProbe;
import dev.serverdev.antibaritone.detect.EvalContext;
import dev.serverdev.antibaritone.detect.Fixture;
import dev.serverdev.antibaritone.session.ActionKind;
import dev.serverdev.antibaritone.session.Session;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TraversePitchFamilyTest {

    private static final double[] BARITONE_YAW = {0.0, 0.6, 0.1, -0.5, 0.0, 0.5, -0.3, 0.2};

    @Test
    void firesOnOneRealBaritoneColumn() {
        TraversePitchFamily family = new TraversePitchFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        // Real tree order: the head block is broken first while sprinting, the feet block
        // afterwards with sprint already released.
        dig(session, family, 1, -59, 1, 25.95, true, nano, 1, null);
        nano += 1_000_000_000L;
        dig(session, family, 1, -60, 1, 25.95, false, nano, 21, null);
        assertEquals(1, session.assessment().strikeCount());
    }

    @Test
    void firesOnFlatFeetOnlyTraverseBreakWhenBlockAboveIsAir() {
        TraversePitchFamily family = new TraversePitchFamily();
        Session session = Fixture.session(family);
        dig(session, family, 1, -60, 1, 25.95, true, Fixture.BASE_NANO, 1, (x, y, z) -> false);
        assertEquals(1, session.assessment().strikeCount());
    }

    @Test
    void doesNotFireOnFeetOnlyBreakWhenBlockAboveIsSolid() {
        TraversePitchFamily family = new TraversePitchFamily();
        Session session = Fixture.session(family);
        BlockProbe solidAbove = (x, y, z) -> y == -59;
        dig(session, family, 1, -60, 1, 25.95, true, Fixture.BASE_NANO, 1, solidAbove);
        assertEquals(0, session.assessment().strikeCount());
    }

    @Test
    void ignoresDifferentPitch() {
        TraversePitchFamily family = new TraversePitchFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        dig(session, family, 1, -59, 1, 19.0, true, nano, 1, null);
        nano += 1_000_000_000L;
        dig(session, family, 1, -60, 1, 19.0, true, nano, 21, null);
        assertEquals(0, session.assessment().strikeCount());
    }

    @Test
    void ignoresWalkingPlayersThatAreNotSprinting() {
        TraversePitchFamily family = new TraversePitchFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        dig(session, family, 1, -59, 1, 26.0, false, nano, 1, null);
        nano += 1_000_000_000L;
        dig(session, family, 1, -60, 1, 26.0, false, nano, 21, null);
        assertEquals(0, session.assessment().strikeCount());
    }

    @Test
    void doesNotPairHeightsOutsideTheWindow() {
        TraversePitchFamily family = new TraversePitchFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        dig(session, family, 1, -59, 1, 26.0, true, nano, 1, null);
        nano += 61_000_000_000L;
        dig(session, family, 1, -60, 1, 26.0, false, nano, 1221, null);
        assertEquals(0, session.assessment().strikeCount());
    }

    private static void dig(Session session, TraversePitchFamily family, int x, int y, int z,
                            double pitch, boolean sprinting, long nano, int tick, BlockProbe probe) {
        session.setSprinting(sprinting);
        session.onPosition(0.5, -60.0, 0.5, nano, tick, true);
        session.onAction(ActionKind.DIG_START, x, y, z, 1, 0.0F, 0.0F, 0.0F, nano, tick);
        for (int i = 0; i < BARITONE_YAW.length; i++) {
            session.onRotation((float) (-90.0 + BARITONE_YAW[i]), (float) pitch,
                    nano + (i + 1) * 50_000_000L, tick + i + 1);
        }
        long finishNano = nano + 600_000_000L;
        session.onAction(ActionKind.DIG_FINISH, x, y, z, 1, 0.0F, 0.0F, 0.0F, finishNano, tick + 12);
        EvalContext context = Fixture.context(session, finishNano + 1_000_000L, tick + 13);
        if (probe != null) {
            context.setBlocks(probe);
        }
        family.evaluate(context);
    }
}
