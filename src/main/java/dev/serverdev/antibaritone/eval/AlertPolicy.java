package dev.serverdev.antibaritone.eval;

import dev.serverdev.antibaritone.config.AntiBaritoneConfig;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Pure alert gate: decides whether the accumulated evidence of one session is enough to report it.
 * Keeping it free of Bukkit makes the policy directly unit-testable and keeps the engine thin.
 */
public final class AlertPolicy {

    public record Decision(boolean alert, String detail, int families, double score,
                           List<Assessment.Strike> strikes) {
    }

    private AlertPolicy() {
    }

    public static Decision evaluate(AntiBaritoneConfig config, Assessment assessment, long nowNano) {
        long window = config.scoring().windowSeconds() * 1_000_000_000L;
        int families = assessment.pruneAndCountFamilies(nowNano, window);
        double score = assessment.score();
        int independent = assessment.pruneAndCountFamilies(nowNano, window,
                config.scoring().supportingFamilies());
        if (score < config.scoring().alertThreshold() || independent < config.scoring().minFamilies()) {
            return new Decision(false, "", families, score, List.of());
        }
        Map<String, Assessment.Strike> newest = assessment.newestByFamily(nowNano, window);
        boolean highConfidence = config.scoring().highConfidenceFamilies().stream()
                .anyMatch(newest::containsKey);
        if (!highConfidence) {
            return new Decision(false, "", families, score, List.of());
        }
        long cooldown = config.scoring().alertCooldownSeconds() * 1_000_000_000L;
        if (assessment.lastAlertNano() > 0L && nowNano - assessment.lastAlertNano() < cooldown) {
            return new Decision(false, "", families, score, List.of());
        }
        Assessment.Strike primary = newest.values().stream()
                .max(java.util.Comparator.comparingDouble(Assessment.Strike::weight))
                .orElse(null);
        String detail = primary == null ? "unknown" : primary.detail();
        List<Assessment.Strike> contributing = newest.values().stream()
                .sorted(Comparator.comparing(Assessment.Strike::family))
                .toList();
        return new Decision(true, detail, families, score, contributing);
    }
}