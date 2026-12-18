package dev.serverdev.antibaritone.detect.family;

import dev.serverdev.antibaritone.detect.Fixture;
import dev.serverdev.antibaritone.session.Session;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PitchLevelingFamilyTest {

    @Test
    void firesOnOneDegreePerTickLevelling() {
        PitchLevelingFamily family = new PitchLevelingFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        for (int i = 0; i < 12; i++) {
            session.onRotation((float) (10.0 + i * 0.5), 30.0F - i, nano + i * 50_000_000L, i + 1);
        }
        family.evaluate(Fixture.context(session, nano + 600_000_000L));
        assertEquals(1, session.assessment().strikeCount());
    }

    @Test
    void ignoresIrregularHumanPitchMovement() {
        PitchLevelingFamily family = new PitchLevelingFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        double[] pitches = {30.0, 29.1, 28.6, 27.4, 26.9, 25.2, 24.8, 23.0, 22.7, 21.5, 20.4, 19.9};
        for (int i = 0; i < pitches.length; i++) {
            session.onRotation((float) (10.0 + i * 0.5), (float) pitches[i], nano + i * 50_000_000L, i + 1);
        }
        family.evaluate(Fixture.context(session, nano + 600_000_000L));
        assertEquals(0, session.assessment().strikeCount());
    }

    @Test
    void ignoresLevellingInsideTheBand() {
        PitchLevelingFamily family = new PitchLevelingFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        for (int i = 0; i < 12; i++) {
            session.onRotation((float) (10.0 + i * 0.5), 8.0F - i, nano + i * 50_000_000L, i + 1);
        }
        family.evaluate(Fixture.context(session, nano + 600_000_000L));
        assertEquals(0, session.assessment().strikeCount());
    }
}