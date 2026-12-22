package dev.serverdev.antibaritone.eval;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AssessmentTest {

    private static final long SECOND = 1_000_000_000L;

    @Test
    void accumulatesAndDecays() {
        Assessment assessment = new Assessment();
        assessment.addStrike("block-aim", 1.5, SECOND, "a");
        assessment.addStrike("path-aim", 0.75, SECOND, "b");
        assertEquals(2.25, assessment.score(), 1e-9);
        assessment.decay(SECOND + 10 * SECOND, 0.02);
        assertEquals(2.05, assessment.score(), 1e-9);
        assessment.decay(SECOND + 1000 * SECOND, 0.02);
        assertEquals(0.0, assessment.score(), 1e-9);
    }

    @Test
    void countsOnlyDistinctFamiliesInsideWindow() {
        Assessment assessment = new Assessment();
        assessment.addStrike("block-aim", 1.5, SECOND, "a");
        assessment.addStrike("block-aim", 1.5, SECOND + SECOND, "b");
        assessment.addStrike("path-aim", 0.75, SECOND, "c");
        assertEquals(2, assessment.pruneAndCountFamilies(SECOND + 2 * SECOND, 5 * SECOND));
        assertEquals(0, assessment.pruneAndCountFamilies(SECOND + 10 * SECOND, 5 * SECOND));
        assertEquals(0, assessment.strikeCount());
    }

    @Test
    void excludedFamiliesDoNotCountAsIndependentEvidence() {
        Assessment assessment = new Assessment();
        assessment.addStrike("block-aim", 1.5, SECOND, "a");
        assessment.addStrike("path-aim", 1.5, SECOND, "b");
        assessment.addStrike("pitch-leveling", 0.5, SECOND, "c");
        assertEquals(3, assessment.pruneAndCountFamilies(SECOND + SECOND, 5 * SECOND));
        assertEquals(2, assessment.pruneAndCountFamilies(SECOND + SECOND, 5 * SECOND,
                java.util.List.of("pitch-leveling")));
    }

    @Test
    void alertHalvesScoreAndIsRemembered() {
        Assessment assessment = new Assessment();
        assessment.addStrike("placement-aim", 4.0, SECOND, "a");
        assessment.markAlert(SECOND);
        assertEquals(2.0, assessment.score(), 1e-9);
        assertEquals(1, assessment.alerts());
        assertEquals(SECOND, assessment.lastAlertNano());
        assertTrue(assessment.hasFamilySince("placement-aim", SECOND, SECOND));
        assertFalse(assessment.hasFamilySince("block-aim", SECOND, SECOND));
    }

    @Test
    void newestByFamilyReturnsLatestStrike() {
        Assessment assessment = new Assessment();
        assessment.addStrike("block-aim", 1.5, SECOND, "old");
        assessment.addStrike("block-aim", 1.5, SECOND + SECOND, "new");
        assertEquals("new", assessment.newestByFamily(SECOND + SECOND, 5 * SECOND).get("block-aim").detail());
    }
}