package dev.serverdev.antibaritone.detect.family;

import dev.serverdev.antibaritone.detect.EvalContext;
import dev.serverdev.antibaritone.detect.Fixture;
import dev.serverdev.antibaritone.session.PlacementRecord;
import dev.serverdev.antibaritone.session.Session;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PlacementAimReplayGeometryTest {

    @Test
    void rotationArrivingAfterThePlacementStillMatches() {
        PlacementAimFamily family = new PlacementAimFamily();
        Session session = Fixture.session(family);
        long base = Fixture.BASE_NANO;
        int tick = 5000;
        // Position from the captured session: feet at y = -59.
        session.onPosition(3.5, -59.0, 7.5, base, tick, true);
        // Previous look (before the place).
        session.onRotation(-23.4F, 25.95F, base - 317_000_000L, tick - 6);
        // Place at tick+1, rotation for it arrives at tick+2 (mineflayer order).
        session.addPlacement(new PlacementRecord(1, -60, 6, 2, -60, 6,
                1.0F, 0.25F, 0.5F, true,
                session.rotations().head() - 1L, session.positions().head() - 1L,
                base, tick + 1, false));
        session.onRotation(123.75F, 52.8F, base + 33_000_000L, tick + 2);
        EvalContext context = Fixture.context(session, base + 200_000_000L);
        family.evaluate(context);
        assertEquals(1, session.assessment().strikeCount() + countPrecise(family));
    }

    private static int countPrecise(PlacementAimFamily family) {
        String stats = family.stats();
        int index = stats.indexOf("precise=");
        if (index < 0) {
            return 0;
        }
        int end = stats.indexOf(' ', index);
        return Integer.parseInt(stats.substring(index + 8, end < 0 ? stats.length() : end));
    }
}