package dev.serverdev.antibaritone.eval;

import dev.serverdev.antibaritone.config.AntiBaritoneConfig;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AlertPolicyTest {

    private static final long SECOND = 1_000_000_000L;

    @Test
    void singleFamilyNeverAlerts() {
        AntiBaritoneConfig config = AntiBaritoneConfig.defaults();
        Assessment assessment = new Assessment();
        assessment.addStrike("block-aim", 10.0, SECOND, "many targets");
        AlertPolicy.Decision decision = AlertPolicy.evaluate(config, assessment, SECOND + SECOND);
        assertFalse(decision.alert());
        assertEquals(1, decision.families());
    }

    @Test
    void twoFamiliesWithHighConfidenceAlert() {
        AntiBaritoneConfig config = AntiBaritoneConfig.defaults();
        Assessment assessment = new Assessment();
        assessment.addStrike("block-aim", 1.5, SECOND, "4 precise mining targets");
        assessment.addStrike("heading-grid", 1.0, SECOND + SECOND, "90% of 60 moving ticks");
        AlertPolicy.Decision decision = AlertPolicy.evaluate(config, assessment, SECOND + 2 * SECOND);
        assertTrue(decision.alert());
        assertEquals(2, decision.families());
        assertEquals("4 precise mining targets", decision.detail());
        assertEquals(2, decision.strikes().size());
        assertTrue(decision.strikes().stream().anyMatch(strike -> strike.family().equals("block-aim")));
        assertTrue(decision.strikes().stream().anyMatch(strike -> strike.family().equals("heading-grid")));
    }

    @Test
    void pathAimCountsAsHighConfidence() {
        AntiBaritoneConfig config = AntiBaritoneConfig.defaults();
        Assessment assessment = new Assessment();
        assessment.addStrike("path-aim", 1.5, SECOND, "95% of 60 moving ticks");
        assessment.addStrike("rotation-noise", 1.0, SECOND, "white-noise aim");
        assertTrue(AlertPolicy.evaluate(config, assessment, SECOND + SECOND).alert());
    }

    @Test
    void supportingFamilyAloneCannotCompleteAnAlert() {
        AntiBaritoneConfig config = AntiBaritoneConfig.defaults();
        Assessment assessment = new Assessment();
        assessment.addStrike("path-aim", 1.5, SECOND, "85% of 60 moving ticks");
        assessment.addStrike("pitch-leveling", 0.5, SECOND, "8 ticks");
        AlertPolicy.Decision decision = AlertPolicy.evaluate(config, assessment, SECOND + SECOND);
        assertFalse(decision.alert(), "pitch-leveling is supporting evidence and must not satisfy min-families");
    }

    @Test
    void supportingFamilyStillContributesWhenAnIndependentFamilyAgrees() {
        AntiBaritoneConfig config = AntiBaritoneConfig.defaults();
        Assessment assessment = new Assessment();
        assessment.addStrike("path-aim", 1.5, SECOND, "95% of 60 moving ticks");
        assessment.addStrike("pitch-leveling", 0.5, SECOND, "8 ticks");
        assessment.addStrike("heading-grid", 1.0, SECOND, "90% of 60 moving ticks");
        AlertPolicy.Decision decision = AlertPolicy.evaluate(config, assessment, SECOND + SECOND);
        assertTrue(decision.alert());
        assertEquals(3, decision.families());
        assertTrue(decision.strikes().stream().anyMatch(strike -> strike.family().equals("pitch-leveling")));
    }

    @Test
    void lowScoreDoesNotAlert() {
        AntiBaritoneConfig config = AntiBaritoneConfig.defaults();
        Assessment assessment = new Assessment();
        assessment.addStrike("block-aim", 1.0, SECOND, "weak");
        assessment.addStrike("pitch-leveling", 0.5, SECOND, "weak");
        assertFalse(AlertPolicy.evaluate(config, assessment, SECOND + SECOND).alert());
    }

    @Test
    void cooldownSuppressesRepeatedAlerts() {
        AntiBaritoneConfig config = AntiBaritoneConfig.defaults();
        Assessment assessment = new Assessment();
        assessment.addStrike("block-aim", 1.5, SECOND, "a");
        assessment.addStrike("path-aim", 1.5, SECOND, "b");
        assertTrue(AlertPolicy.evaluate(config, assessment, SECOND + SECOND).alert());
        assessment.markAlert(SECOND + 2 * SECOND);
        assessment.addStrike("block-aim", 1.5, SECOND + 3 * SECOND, "a");
        assessment.addStrike("path-aim", 1.5, SECOND + 3 * SECOND, "b");
        assertFalse(AlertPolicy.evaluate(config, assessment, SECOND + 4 * SECOND).alert());
        long later = SECOND + 3 * SECOND + config.scoring().alertCooldownSeconds() * SECOND + SECOND;
        assessment.addStrike("block-aim", 1.5, later - SECOND, "a");
        assessment.addStrike("path-aim", 1.5, later - SECOND, "b");
        assertTrue(AlertPolicy.evaluate(config, assessment, later).alert());
    }

    @Test
    void expiredStrikesStopCounting() {
        AntiBaritoneConfig config = AntiBaritoneConfig.defaults();
        Assessment assessment = new Assessment();
        assessment.addStrike("block-aim", 1.5, SECOND, "a");
        assessment.addStrike("path-aim", 1.5, SECOND + 10 * SECOND, "b");
        long afterWindow = SECOND + 10 * SECOND + config.scoring().windowSeconds() * SECOND + SECOND;
        assertFalse(AlertPolicy.evaluate(config, assessment, afterWindow).alert());
    }
}