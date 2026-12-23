package dev.serverdev.antibaritone.replay;

import dev.serverdev.antibaritone.config.AntiBaritoneConfig;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression guard built from real packet captures:
 *
 * <ul>
 *   <li>{@code real-baritone-goto.jsonl} — Meteor Client + baritone-meteor 1.21.11, {@code #goto 100 -60 100}
 *       for 75 s (about 440 blocks walked), captured on Paper 1.21.11;</li>
 *   <li>{@code real-vanilla-walk.jsonl} — the same client with Baritone stopped: ordinary walking, mouse
 *       look, mining with the crosshair on the face and placing against faces for 60 s.</li>
 * </ul>
 */
class RealTrafficReplayTest {

    private static final AntiBaritoneConfig CONFIG = AntiBaritoneConfig.defaults();

    @Test
    void realBaritoneGotoIsDetected() throws IOException {
        RecordReplay.Result result = replay("real-baritone-goto.jsonl");
        assertTrue(result.score >= CONFIG.scoring().alertThreshold(),
                "score " + result.score + " should reach the alert threshold");
        assertTrue(result.alertEligible, "real Baritone goto must be alert-eligible");
        assertTrue(result.strikes.size() >= 6, "expected repeated movement strikes, got " + result.strikes);
        assertTrue(result.strikes.stream().anyMatch(strike -> strike.family().equals("path-aim")),
                "path-aim must fire on real Baritone pathing");
        assertTrue(result.strikes.stream().anyMatch(strike -> strike.family().equals("heading-grid")),
                "heading-grid must fire on real Baritone pathing");
    }

    @Test
    void realVanillaSessionProducesNoEvidence() throws IOException {
        RecordReplay.Result result = replay("real-vanilla-walk.jsonl");
        assertEquals(0, result.strikes.size(), "vanilla traffic must not produce strikes: " + result.strikes);
        assertEquals(0.0, result.score, 1e-9);
        assertFalse(result.alertEligible);
    }

    @Test
    void realBaritoneWithFreeLookDisabledStillAlerts() throws IOException {
        RecordReplay.Result result = replay("real-baritone-freelook-off.jsonl");
        assertTrue(result.alertEligible, "freeLook=false must not hide the movement evidence");
        assertTrue(result.strikes.stream().anyMatch(strike -> strike.family().equals("path-aim")));
    }

    @Test
    void realBaritoneWithAntiCheatCompatibilityDisabledStillAlerts() throws IOException {
        RecordReplay.Result result = replay("real-baritone-anticheat-off.jsonl");
        assertTrue(result.alertEligible, "antiCheatCompatibility=false must not hide the movement evidence");
        assertTrue(result.strikes.stream().anyMatch(strike -> strike.family().equals("path-aim")));
    }

    @Test
    void realBaritoneWithHighJitterAlertsThroughTheNoiseFamily() throws IOException {
        RecordReplay.Result result = replay("real-baritone-jitter-high.jsonl");
        assertTrue(result.alertEligible, "raising randomLooking must not hide the automation");
        assertTrue(result.strikes.stream().anyMatch(strike -> strike.family().equals("rotation-noise")),
                "randomLooking113 white noise must be detected: " + result.strikes);
    }

    @Test
    void realBaritoneStraightLineWithAllJitterDisabledIsNotFlagged() throws IOException {
        // randomLooking=0/randomLooking113=0 removes both the camera jitter and the velocity
        // heading micro-jitter. On a straight flat line the capture is then geometrically
        // identical to a human sprinting along a block-centre bridge centreline, which is exactly
        // the false positive that must not be reported. The fixture documents this tradeoff.
        RecordReplay.Result result = replay("real-baritone-jitter-zero.jsonl");
        assertFalse(result.alertEligible);
        assertEquals(0, result.strikes.size(), "a jitter-free straight line must not strike: " + result.strikes);
    }

    @Test
    void realBaritoneSingleTreeChoppingAlertsThroughMiningFamilies() throws IOException {
        RecordReplay.Result result = replay("real-baritone-tree.jsonl");
        assertTrue(result.alertEligible, "chopping one tree must be alert-eligible: " + result.strikes);
        assertTrue(result.strikes.stream().anyMatch(strike -> strike.family().equals("traverse-pitch")),
                "the 26-degree traverse column must fire: " + result.strikes);
        assertTrue(result.strikes.stream().anyMatch(strike -> strike.family().equals("pitch-lock")),
                "the locked off-centre pitch must fire: " + result.strikes);
    }

    @Test
    void syntheticMixedSessionCoversMiningAndTraverse() throws IOException {
        RecordReplay.Result result = replay("synthetic-baritone-mixed.jsonl");
        assertTrue(result.strikes.stream().anyMatch(strike -> strike.family().equals("block-aim")),
                "block-aim must fire on four centre-aimed digs");
        assertTrue(result.strikes.stream().anyMatch(strike -> strike.family().equals("traverse-pitch")),
                "traverse-pitch must fire on three 26-degree columns");
        assertTrue(result.alertEligible);
    }

    private static RecordReplay.Result replay(String resource) throws IOException {
        String name = "/records/" + resource;
        try (InputStream in = RealTrafficReplayTest.class.getResourceAsStream(name)) {
            if (in == null) {
                throw new IllegalStateException("Missing test resource " + name);
            }
            Path temp = Files.createTempFile("antibaritone-replay-", ".jsonl");
            try {
                Files.copy(in, temp, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                return RecordReplay.replay(temp, CONFIG);
            } finally {
                Files.deleteIfExists(temp);
            }
        }
    }
}