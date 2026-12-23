package dev.serverdev.antibaritone.config;

import java.util.List;
import java.util.Map;

/**
 * Immutable, validated configuration. Values are read once per reload and published atomically;
 * detectors never touch Bukkit's ConfigurationSection at runtime.
 */
public record AntiBaritoneConfig(
        int configVersion,
        boolean enabled,
        Evaluation evaluation,
        Families families,
        Scoring scoring,
        Alerts alerts,
        Integrations integrations,
        Map<String, Boolean> worlds,
        Debug debug
) {
    public boolean worldEnabled(String worldName) {
        return worlds.getOrDefault(worldName.toLowerCase(java.util.Locale.ROOT), true);
    }

    public record Evaluation(
            int intervalTicks,
            int budgetMillis,
            double minTps,
            int maxPingMillis,
            long warmupMillis,
            List<String> skipGameModes,
            boolean skipVehicles,
            boolean skipGliding,
            boolean skipSwimming,
            boolean skipDead,
            boolean ignoreBedrock,
            boolean ignoreCreativeFlight
    ) {
    }

    public record Families(
            BlockAim blockAim,
            PlacementAim placementAim,
            TraversePitch traversePitch,
            PitchLock pitchLock,
            PitchLeveling pitchLeveling,
            HeadingGrid headingGrid,
            RotationNoise rotationNoise,
            PathAim pathAim
    ) {
    }

    public record BlockAim(
            boolean enabled,
            double weight,
            double yawToleranceDeg,
            double pitchToleranceDeg,
            double stepFactor,
            double minDistance,
            double maxDistance,
            long windowMillis,
            int requiredTargets,
            int maxTargets,
            double minPrecisionRatio,
            boolean requireSnap,
            double snapPreviousErrorDeg
    ) {
    }

    public record PlacementAim(
            boolean enabled,
            double weight,
            double cursorTolerance,
            double yawToleranceDeg,
            double pitchToleranceDeg,
            double stepFactor,
            long windowMillis,
            int requiredTargets,
            int maxTargets
    ) {
    }

    public record TraversePitch(
            boolean enabled,
            double weight,
            double targetPitchDeg,
            double pitchToleranceDeg,
            double minYawMovementDeg,
            int minSamples,
            double maxPitchSpreadDeg,
            long windowMillis,
            int requiredTargets,
            int maxTargets,
            long cooldownMillis
    ) {
    }

    public record PitchLock(
            boolean enabled,
            double weight,
            int minSamples,
            double maxPitchSpreadDeg,
            double minYawMovementDeg,
            int minYawReversals,
            double centreYawToleranceDeg,
            double centrePitchToleranceDeg,
            double pitchMatchDeg,
            long windowMillis,
            int requiredTargets,
            int requiredTraverseTargets,
            double traversePitchDeg,
            double traversePitchToleranceDeg,
            long cooldownMillis
    ) {
    }

    public record PitchLeveling(
            boolean enabled,
            double weight,
            int minConsecutiveTicks,
            double bandMin,
            double bandMax,
            double toleranceDeg,
            long cooldownMillis
    ) {
    }


    public record RotationNoise(
            boolean enabled,
            double weight,
            int minSamples,
            double minSdDeg,
            double maxLag1Autocorrelation,
            long cooldownMillis
    ) {
    }

    public record HeadingGrid(
            boolean enabled,
            double weight,
            int minTicks,
            double minRatio,
            double headingToleranceDeg,
            double minHeadingDeltaSdDeg,
            double maxHeadingAccelLag1,
            int minHeadingReversals,
            double minMovingDistance,
            int maxSpanTicks,
            long cooldownMillis
    ) {
    }

    public record PathAim(
            boolean enabled,
            double weight,
            int minTicks,
            double minMovingDistance,
            double maxCenterDistance,
            double maxLookDistance,
            int minTargets,
            double minRatio,
            double minHeadingDeltaSdDeg,
            double maxHeadingAccelLag1,
            int minHeadingReversals,
            int maxSpanTicks,
            long cooldownMillis
    ) {
    }

    public record Scoring(
            double alertThreshold,
            int minFamilies,
            List<String> highConfidenceFamilies,
            List<String> supportingFamilies,
            long windowSeconds,
            double decayPerSecond,
            long alertCooldownSeconds,
            boolean punishEnabled,
            double punishThreshold,
            String punishCommand
    ) {
    }

    public record Alerts(
            boolean enabled,
            String permission,
            boolean console
    ) {
    }

    public record Integrations(
            Grim grim
    ) {
    }

    public record Grim(
            boolean enabled,
            boolean suppressNativeAlerts
    ) {
    }

    public record Debug(
            boolean recordOnJoin,
            int maxRecordSeconds
    ) {
    }

    public static AntiBaritoneConfig defaults() {
        return new AntiBaritoneConfig(
                5,
                true,
                new Evaluation(2, 2, 18.0, 250, 2000L,
                        List.of("CREATIVE", "SPECTATOR"), true, true, true, true, true, false),
                new Families(
                        new BlockAim(true, 1.5, 1.35, 0.20, 1.0, 1.0, 5.5, 60_000L, 4, 48, 0.25, true, 2.0),
                        new PlacementAim(true, 1.5, 0.06, 1.35, 0.20, 1.0, 60_000L, 4, 48),
                        new TraversePitch(true, 1.5, 26.0, 0.75, 2.5, 5, 0.30, 60_000L, 1, 24, 10_000L),
                        new PitchLock(true, 1.5, 5, 0.10, 2.5, 1, 1.5, 0.5, 0.05, 60_000L, 2, 3, 26.0, 0.75, 10_000L),
                        new PitchLeveling(true, 0.5, 8, -20.0, 10.0, 0.35, 15_000L),
                        new HeadingGrid(true, 1.0, 60, 0.72, 0.6, 0.25, -0.20, 5, 8.0, 120, 15_000L),
                        new RotationNoise(true, 1.0, 100, 0.35, -0.20, 15_000L),
                        new PathAim(true, 1.5, 60, 8.0, 0.12, 6.0, 10, 0.90, 0.25, -0.20, 5, 120, 15_000L)
                ),
                new Scoring(1.75, 2,
                        List.of("block-aim", "placement-aim", "traverse-pitch", "pitch-lock", "path-aim"),
                        List.of("pitch-leveling"),
                        90L, 0.002, 120L, false, 12.0, "kick %player% [AntiBaritone] Automation detected"),
                new Alerts(true, "antibaritone.alerts", true),
                new Integrations(new Grim(true, false)),
                Map.of(),
                new Debug(false, 600)
        );
    }
}