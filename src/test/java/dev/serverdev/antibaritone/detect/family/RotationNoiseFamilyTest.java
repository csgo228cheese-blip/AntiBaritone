package dev.serverdev.antibaritone.detect.family;

import dev.serverdev.antibaritone.detect.Fixture;
import dev.serverdev.antibaritone.session.Session;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RotationNoiseFamilyTest {

    @Test
    void firesOnIndependentPerTickOffsetsWhileMoving() {
        RotationNoiseFamily family = new RotationNoiseFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        double x = 0.5;
        float yaw = 0.0F;
        for (int i = 0; i < 260; i++) {
            // Alternating ±5 deg: a difference of independent uniform offsets has lag-1 ≈ -1.
            yaw += (i % 2 == 0) ? 5.0F : -5.0F;
            x += 0.2;
            session.onPosition(x, -60.0, 0.5, nano, tick, true);
            session.onRotation(yaw, 10.0F, nano, tick);
            family.evaluate(Fixture.context(session, nano));
            nano += 50_000_000L;
            tick++;
        }
        assertEquals(1, session.assessment().strikeCount());
    }

    @Test
    void ignoresSmoothHumanMouseMovement() {
        RotationNoiseFamily family = new RotationNoiseFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        double x = 0.5;
        float yaw = 0.0F;
        for (int i = 0; i < 260; i++) {
            yaw += 1.0F; // monotonic, positively autocorrelated
            x += 0.2;
            session.onPosition(x, -60.0, 0.5, nano, tick, true);
            session.onRotation(yaw, 10.0F, nano, tick);
            family.evaluate(Fixture.context(session, nano));
            nano += 50_000_000L;
            tick++;
        }
        assertEquals(0, session.assessment().strikeCount());
    }

    @Test
    void ignoresNoiseWhileStandingStill() {
        RotationNoiseFamily family = new RotationNoiseFamily();
        Session session = Fixture.session(family);
        long nano = Fixture.BASE_NANO;
        int tick = 1;
        float yaw = 0.0F;
        for (int i = 0; i < 260; i++) {
            yaw += (i % 2 == 0) ? 5.0F : -5.0F;
            session.onPosition(0.5, -60.0, 0.5, nano, tick, true);
            session.onRotation(yaw, 10.0F, nano, tick);
            family.evaluate(Fixture.context(session, nano));
            nano += 50_000_000L;
            tick++;
        }
        assertEquals(0, session.assessment().strikeCount());
    }
}