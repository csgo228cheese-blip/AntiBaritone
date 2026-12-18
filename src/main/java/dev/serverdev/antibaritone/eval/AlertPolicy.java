package dev.serverdev.antibaritone.eval;

import dev.serverdev.antibaritone.config.AntiBaritoneConfig;

import java.util.Map;

/**
 * Pure alert gate: decides whether the accumulated evidence of one session is enough to report it.
 * Keeping it free of Bukkit makes the policy directly unit-testable and keeps the engine thin.
 */
public final class AlertPolicy {

    public record Decision(boolean alert, String detail, int families, double score) {
    }

    private AlertPolicy() {
    }

    public static Decision evaluate(AntiBaritoneConfig config, Assessment assessment, long nowNano) {
        long window = config.scoring().windowSeconds() * 1_000_000_000L;
        int families = assessment.pruneAndCountFamilies(nowNano, window);
        double score = assessment.score();
        if (score < config.scoring().alertThreshold() || families < config.scoring().minFamilies()) {
            return new Decision(false, "", families, score);
        }
        Map<String, Assessment.Strike> newest = assessment.newestByFamily(nowNano, window);
        boolean highConfidence = config.scoring().highConfidenceFamilies().stream()
                .anyMatch(newest::containsKey);
        if (!highConfidence) {
            return new Decision(false, "", families, score);
        }
        long cooldown = config.scoring().alertCooldownSeconds() * 1_000_000_000L;
        if (assessment.lastAlertNano() > 0L && nowNano - assessment.lastAlertNano() < cooldown) {
            return new Decision(false, "", families, score);
        }
        Assessment.Strike primary = newest.values().stream()
                .max(java.util.Comparator.comparingDouble(Assessment.Strike::weight))
                .orElse(null);
        String detail = primary == null ? "unknown" : primary.detail();
        return new Decision(true, detail, families, score);
    }
}