package dev.serverdev.antibaritone.integration;

import dev.serverdev.antibaritone.eval.AlertPolicy;
import dev.serverdev.antibaritone.eval.Assessment;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GrimIntegrationTest {

    @Test
    void registersASingleAggregateCheck() {
        assertEquals("antibaritone", GrimCheck.INSTANCE.id());
        assertEquals("AntiBaritone", GrimCheck.INSTANCE.name());
        assertEquals("AntiBaritone", GrimCheck.INSTANCE.configName());
        assertTrue(GrimCheck.INSTANCE.id().matches("[a-z0-9_.-]+"));
        assertTrue(GrimCheck.INSTANCE.description().length() <= 256);
    }

    @Test
    void verboseNamesEveryContributingFamilyAndFitsTheApiLimit() {
        Assessment.Strike block = new Assessment.Strike("block-aim", 1.5, 1L, "4 precise mining targets");
        Assessment.Strike path = new Assessment.Strike("path-aim", 1.5, 2L,
                "95% of 60 moving ticks aimed at 17 block centres");
        AlertPolicy.Decision decision = new AlertPolicy.Decision(true, path.detail(), 3, 4.5, List.of(block, path));

        String verbose = GrimIntegration.verbose(decision);

        assertEquals("block-aim: 4 precise mining targets; path-aim: 95% of 60 moving ticks aimed at 17 block "
                + "centres [score 4.5, 3 families]", verbose);
    }

    @Test
    void verboseTruncatesLongDetailWithoutLosingTheSuffix() {
        Assessment.Strike strike = new Assessment.Strike("block-aim", 1.5, 1L, "x".repeat(600));
        AlertPolicy.Decision decision = new AlertPolicy.Decision(true, strike.detail(), 2, 3.0, List.of(strike));

        String verbose = GrimIntegration.verbose(decision);

        assertEquals(GrimBridge.MAX_VERBOSE, verbose.length());
        assertTrue(verbose.endsWith(" [score 3.0, 2 families]"));
    }
}