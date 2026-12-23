package dev.serverdev.antibaritone.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Reads {@link AntiBaritoneConfig} from a Bukkit configuration, falling back to defaults per key. */
public final class ConfigLoader {

    private ConfigLoader() {
    }

    public static AntiBaritoneConfig load(FileConfiguration file) {
        AntiBaritoneConfig d = AntiBaritoneConfig.defaults();

        AntiBaritoneConfig.Evaluation dEval = d.evaluation();
        ConfigurationSection eval = file.getConfigurationSection("evaluation");
        AntiBaritoneConfig.Evaluation evaluation = new AntiBaritoneConfig.Evaluation(
                Math.max(1, intVal(eval, "interval-ticks", dEval.intervalTicks(), 1, 100)),
                Math.max(0, Math.min(50, intVal(eval, "budget-millis", dEval.budgetMillis(), 0, 50))),
                doubleVal(eval, "min-tps", dEval.minTps(), 0.0, 20.0),
                intVal(eval, "max-ping-millis", dEval.maxPingMillis(), 0, 10_000),
                Math.max(0, longVal(eval, "warmup-millis", dEval.warmupMillis(), 0, 600_000)),
                stringList(eval, "skip-gamemodes", dEval.skipGameModes()),
                boolVal(eval, "skip-vehicles", dEval.skipVehicles()),
                boolVal(eval, "skip-gliding", dEval.skipGliding()),
                boolVal(eval, "skip-swimming", dEval.skipSwimming()),
                boolVal(eval, "skip-dead", dEval.skipDead()),
                boolVal(eval, "ignore-bedrock", dEval.ignoreBedrock()),
                boolVal(eval, "ignore-creative-flight", dEval.ignoreCreativeFlight())
        );

        AntiBaritoneConfig.Families dFam = d.families();
        ConfigurationSection f = file.getConfigurationSection("families");

        ConfigurationSection ba = f == null ? null : f.getConfigurationSection("block-aim");
        AntiBaritoneConfig.BlockAim dBa = dFam.blockAim();
        AntiBaritoneConfig.BlockAim blockAim = new AntiBaritoneConfig.BlockAim(
                boolVal(ba, "enabled", dBa.enabled()),
                doubleVal(ba, "weight", dBa.weight(), 0.0, 100.0),
                doubleVal(ba, "yaw-tolerance-deg", dBa.yawToleranceDeg(), 0.05, 30.0),
                doubleVal(ba, "pitch-tolerance-deg", dBa.pitchToleranceDeg(), 0.02, 20.0),
                doubleVal(ba, "step-factor", dBa.stepFactor(), 0.0, 10.0),
                doubleVal(ba, "min-distance", dBa.minDistance(), 0.5, 10.0),
                doubleVal(ba, "max-distance", dBa.maxDistance(), 0.5, 10.0),
                longVal(ba, "window-millis", dBa.windowMillis(), 1000, 600_000),
                intVal(ba, "required-targets", dBa.requiredTargets(), 1, 100),
                intVal(ba, "max-targets", dBa.maxTargets(), 1, 500),
                doubleVal(ba, "min-precision-ratio", dBa.minPrecisionRatio(), 0.0, 1.0),
                boolVal(ba, "require-snap", dBa.requireSnap()),
                doubleVal(ba, "snap-previous-error-deg", dBa.snapPreviousErrorDeg(), 0.0, 90.0)
        );

        ConfigurationSection pa = f == null ? null : f.getConfigurationSection("placement-aim");
        AntiBaritoneConfig.PlacementAim dPa = dFam.placementAim();
        AntiBaritoneConfig.PlacementAim placementAim = new AntiBaritoneConfig.PlacementAim(
                boolVal(pa, "enabled", dPa.enabled()),
                doubleVal(pa, "weight", dPa.weight(), 0.0, 100.0),
                doubleVal(pa, "cursor-tolerance", dPa.cursorTolerance(), 0.005, 0.5),
                doubleVal(pa, "yaw-tolerance-deg", dPa.yawToleranceDeg(), 0.05, 30.0),
                doubleVal(pa, "pitch-tolerance-deg", dPa.pitchToleranceDeg(), 0.02, 20.0),
                doubleVal(pa, "step-factor", dPa.stepFactor(), 0.0, 10.0),
                longVal(pa, "window-millis", dPa.windowMillis(), 1000, 600_000),
                intVal(pa, "required-targets", dPa.requiredTargets(), 1, 100),
                intVal(pa, "max-targets", dPa.maxTargets(), 1, 500)
        );

        ConfigurationSection tp = f == null ? null : f.getConfigurationSection("traverse-pitch");
        AntiBaritoneConfig.TraversePitch dTp = dFam.traversePitch();
        AntiBaritoneConfig.TraversePitch traversePitch = new AntiBaritoneConfig.TraversePitch(
                boolVal(tp, "enabled", dTp.enabled()),
                doubleVal(tp, "weight", dTp.weight(), 0.0, 100.0),
                doubleVal(tp, "target-pitch-deg", dTp.targetPitchDeg(), 0.0, 90.0),
                doubleVal(tp, "pitch-tolerance-deg", dTp.pitchToleranceDeg(), 0.05, 30.0),
                doubleVal(tp, "min-yaw-movement-deg", dTp.minYawMovementDeg(), 0.1, 90.0),
                intVal(tp, "min-samples", dTp.minSamples(), 2, 1000),
                doubleVal(tp, "max-pitch-spread-deg", dTp.maxPitchSpreadDeg(), 0.01, 30.0),
                longVal(tp, "window-millis", dTp.windowMillis(), 1000, 600_000),
                intVal(tp, "required-targets", dTp.requiredTargets(), 1, 100),
                intVal(tp, "max-targets", dTp.maxTargets(), 1, 500),
                longVal(tp, "cooldown-millis", dTp.cooldownMillis(), 1000, 600_000)
        );

        ConfigurationSection plk = f == null ? null : f.getConfigurationSection("pitch-lock");
        AntiBaritoneConfig.PitchLock dPlk = dFam.pitchLock();
        AntiBaritoneConfig.PitchLock pitchLock = new AntiBaritoneConfig.PitchLock(
                boolVal(plk, "enabled", dPlk.enabled()),
                doubleVal(plk, "weight", dPlk.weight(), 0.0, 100.0),
                intVal(plk, "min-samples", dPlk.minSamples(), 2, 1000),
                doubleVal(plk, "max-pitch-spread-deg", dPlk.maxPitchSpreadDeg(), 0.01, 30.0),
                doubleVal(plk, "min-yaw-movement-deg", dPlk.minYawMovementDeg(), 0.1, 90.0),
                intVal(plk, "min-yaw-reversals", dPlk.minYawReversals(), 0, 100),
                doubleVal(plk, "centre-yaw-tolerance-deg", dPlk.centreYawToleranceDeg(), 0.05, 30.0),
                doubleVal(plk, "centre-pitch-tolerance-deg", dPlk.centrePitchToleranceDeg(), 0.02, 20.0),
                doubleVal(plk, "pitch-match-deg", dPlk.pitchMatchDeg(), 0.005, 5.0),
                longVal(plk, "window-millis", dPlk.windowMillis(), 1000, 600_000),
                intVal(plk, "required-targets", dPlk.requiredTargets(), 1, 100),
                intVal(plk, "required-traverse-targets", dPlk.requiredTraverseTargets(), 1, 100),
                doubleVal(plk, "traverse-pitch-deg", dPlk.traversePitchDeg(), 0.0, 90.0),
                doubleVal(plk, "traverse-pitch-tolerance-deg", dPlk.traversePitchToleranceDeg(), 0.05, 30.0),
                longVal(plk, "cooldown-millis", dPlk.cooldownMillis(), 1000, 600_000)
        );

        ConfigurationSection pl = f == null ? null : f.getConfigurationSection("pitch-leveling");
        AntiBaritoneConfig.PitchLeveling dPl = dFam.pitchLeveling();
        AntiBaritoneConfig.PitchLeveling pitchLeveling = new AntiBaritoneConfig.PitchLeveling(
                boolVal(pl, "enabled", dPl.enabled()),
                doubleVal(pl, "weight", dPl.weight(), 0.0, 100.0),
                intVal(pl, "min-consecutive-ticks", dPl.minConsecutiveTicks(), 3, 1000),
                doubleVal(pl, "band-min", dPl.bandMin(), -90.0, 90.0),
                doubleVal(pl, "band-max", dPl.bandMax(), -90.0, 90.0),
                doubleVal(pl, "tolerance-deg", dPl.toleranceDeg(), 0.02, 10.0),
                longVal(pl, "cooldown-millis", dPl.cooldownMillis(), 1000, 600_000)
        );

        ConfigurationSection hg = f == null ? null : f.getConfigurationSection("heading-grid");
        AntiBaritoneConfig.HeadingGrid dHg = dFam.headingGrid();
        AntiBaritoneConfig.HeadingGrid headingGrid = new AntiBaritoneConfig.HeadingGrid(
                boolVal(hg, "enabled", dHg.enabled()),
                doubleVal(hg, "weight", dHg.weight(), 0.0, 100.0),
                intVal(hg, "min-ticks", dHg.minTicks(), 10, 10_000),
                doubleVal(hg, "min-ratio", dHg.minRatio(), 0.1, 1.0),
                doubleVal(hg, "heading-tolerance-deg", dHg.headingToleranceDeg(), 0.05, 10.0),
                doubleVal(hg, "min-heading-delta-sd-deg", dHg.minHeadingDeltaSdDeg(), 0.01, 30.0),
                doubleVal(hg, "max-heading-accel-lag1", dHg.maxHeadingAccelLag1(), -1.0, 1.0),
                intVal(hg, "min-heading-reversals", dHg.minHeadingReversals(), 0, 1000),
                doubleVal(hg, "min-moving-distance", dHg.minMovingDistance(), 1.0, 200.0),
                intVal(hg, "max-span-ticks", dHg.maxSpanTicks(), 10, 10_000),
                longVal(hg, "cooldown-millis", dHg.cooldownMillis(), 1000, 600_000)
        );

        ConfigurationSection rn = f == null ? null : f.getConfigurationSection("rotation-noise");
        AntiBaritoneConfig.RotationNoise dRn = dFam.rotationNoise();
        AntiBaritoneConfig.RotationNoise rotationNoise = new AntiBaritoneConfig.RotationNoise(
                boolVal(rn, "enabled", dRn.enabled()),
                doubleVal(rn, "weight", dRn.weight(), 0.0, 100.0),
                intVal(rn, "min-samples", dRn.minSamples(), 16, 10_000),
                doubleVal(rn, "min-sd-deg", dRn.minSdDeg(), 0.05, 90.0),
                doubleVal(rn, "max-lag1-autocorrelation", dRn.maxLag1Autocorrelation(), -1.0, 1.0),
                longVal(rn, "cooldown-millis", dRn.cooldownMillis(), 1000, 600_000)
        );

        ConfigurationSection pa2 = f == null ? null : f.getConfigurationSection("path-aim");
        AntiBaritoneConfig.PathAim dPath = dFam.pathAim();
        AntiBaritoneConfig.PathAim pathAim = new AntiBaritoneConfig.PathAim(
                boolVal(pa2, "enabled", dPath.enabled()),
                doubleVal(pa2, "weight", dPath.weight(), 0.0, 100.0),
                intVal(pa2, "min-ticks", dPath.minTicks(), 10, 10_000),
                doubleVal(pa2, "min-moving-distance", dPath.minMovingDistance(), 1.0, 200.0),
                doubleVal(pa2, "max-center-distance", dPath.maxCenterDistance(), 0.02, 0.5),
                doubleVal(pa2, "max-look-distance", dPath.maxLookDistance(), 1.5, 12.0),
                intVal(pa2, "min-targets", dPath.minTargets(), 1, 100),
                doubleVal(pa2, "min-ratio", dPath.minRatio(), 0.1, 1.0),
                doubleVal(pa2, "min-heading-delta-sd-deg", dPath.minHeadingDeltaSdDeg(), 0.01, 30.0),
                doubleVal(pa2, "max-heading-accel-lag1", dPath.maxHeadingAccelLag1(), -1.0, 1.0),
                intVal(pa2, "min-heading-reversals", dPath.minHeadingReversals(), 0, 1000),
                intVal(pa2, "max-span-ticks", dPath.maxSpanTicks(), 10, 10_000),
                longVal(pa2, "cooldown-millis", dPath.cooldownMillis(), 1000, 600_000)
        );

        AntiBaritoneConfig.Families families = new AntiBaritoneConfig.Families(
                blockAim, placementAim, traversePitch, pitchLock, pitchLeveling, headingGrid, rotationNoise, pathAim);

        AntiBaritoneConfig.Scoring dSc = d.scoring();
        ConfigurationSection sc = file.getConfigurationSection("scoring");
        AntiBaritoneConfig.Scoring scoring = new AntiBaritoneConfig.Scoring(
                doubleVal(sc, "alert-threshold", dSc.alertThreshold(), 0.1, 1000.0),
                intVal(sc, "min-families", dSc.minFamilies(), 1, 10),
                lowerList(stringList(sc, "high-confidence-families", dSc.highConfidenceFamilies())),
                lowerList(stringList(sc, "supporting-families", dSc.supportingFamilies())),
                longVal(sc, "window-seconds", dSc.windowSeconds(), 5, 3600),
                doubleVal(sc, "decay-per-second", dSc.decayPerSecond(), 0.0, 100.0),
                longVal(sc, "alert-cooldown-seconds", dSc.alertCooldownSeconds(), 0, 86400),
                boolVal(sc, "punish.enabled", dSc.punishEnabled()),
                doubleVal(sc, "punish.threshold", dSc.punishThreshold(), 0.1, 1000.0),
                strVal(sc, "punish.command", dSc.punishCommand())
        );

        AntiBaritoneConfig.Alerts dAl = d.alerts();
        ConfigurationSection al = file.getConfigurationSection("alerts");
        AntiBaritoneConfig.Alerts alerts = new AntiBaritoneConfig.Alerts(
                boolVal(al, "enabled", dAl.enabled()),
                strVal(al, "permission", dAl.permission()),
                boolVal(al, "console", dAl.console())
        );

        AntiBaritoneConfig.Grim dGrim = d.integrations().grim();
        ConfigurationSection integrations = file.getConfigurationSection("integrations");
        ConfigurationSection grim = integrations == null ? null : integrations.getConfigurationSection("grim");
        AntiBaritoneConfig.Integrations integrationConfig = new AntiBaritoneConfig.Integrations(
                new AntiBaritoneConfig.Grim(
                        boolVal(grim, "enabled", dGrim.enabled()),
                        boolVal(grim, "suppress-native-alerts", dGrim.suppressNativeAlerts())
                )
        );

        AntiBaritoneConfig.Debug dDbg = d.debug();
        ConfigurationSection dbg = file.getConfigurationSection("debug");
        AntiBaritoneConfig.Debug debug = new AntiBaritoneConfig.Debug(
                boolVal(dbg, "record-on-join", dDbg.recordOnJoin()),
                intVal(dbg, "max-record-seconds", dDbg.maxRecordSeconds(), 5, 7200)
        );

        Map<String, Boolean> worlds = new HashMap<>();
        ConfigurationSection worldSection = file.getConfigurationSection("worlds");
        if (worldSection != null) {
            for (String name : worldSection.getKeys(false)) {
                ConfigurationSection section = worldSection.getConfigurationSection(name);
                boolean enabled = section == null
                        ? worldSection.getBoolean(name, true)
                        : section.getBoolean("enabled", true);
                worlds.put(name.toLowerCase(Locale.ROOT), enabled);
            }
        }

        return new AntiBaritoneConfig(
                Math.max(1, file.getInt("config-version", d.configVersion())),
                file.getBoolean("enabled", d.enabled()),
                evaluation, families, scoring, alerts, integrationConfig, Map.copyOf(worlds), debug);
    }

    private static boolean boolVal(ConfigurationSection s, String key, boolean fallback) {
        return s == null ? fallback : s.getBoolean(key, fallback);
    }

    private static String strVal(ConfigurationSection s, String key, String fallback) {
        if (s == null) {
            return fallback;
        }
        String value = s.getString(key);
        return value == null ? fallback : value;
    }

    private static int intVal(ConfigurationSection s, String key, int fallback, int min, int max) {
        if (s == null) {
            return fallback;
        }
        int value = s.getInt(key, fallback);
        return Math.max(min, Math.min(max, value));
    }

    private static long longVal(ConfigurationSection s, String key, long fallback, long min, long max) {
        if (s == null) {
            return fallback;
        }
        long value = s.getLong(key, fallback);
        return Math.max(min, Math.min(max, value));
    }

    private static double doubleVal(ConfigurationSection s, String key, double fallback, double min, double max) {
        if (s == null) {
            return fallback;
        }
        double value = s.getDouble(key, fallback);
        if (Double.isNaN(value)) {
            return fallback;
        }
        return Math.max(min, Math.min(max, value));
    }

    private static List<String> stringList(ConfigurationSection s, String key, List<String> fallback) {
        if (s == null || !s.contains(key)) {
            return fallback;
        }
        List<String> raw = s.getStringList(key);
        List<String> out = new ArrayList<>(raw.size());
        for (String v : raw) {
            if (v != null && !v.isBlank()) {
                out.add(v.trim());
            }
        }
        return out;
    }

    private static List<String> lowerList(List<String> in) {
        List<String> out = new ArrayList<>(in.size());
        for (String s : in) {
            out.add(s.toLowerCase(Locale.ROOT));
        }
        return out;
    }
}