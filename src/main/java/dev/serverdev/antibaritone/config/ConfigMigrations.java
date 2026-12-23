package dev.serverdev.antibaritone.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.List;

/**
 * In-place upgrades of existing {@code config.yml} files. A migration only rewrites a key when it
 * still holds the old default, so administrator overrides are preserved.
 */
public final class ConfigMigrations {

    public static final int CURRENT_VERSION = 5;

    private static final double OLD_ROTATION_NOISE_MIN_SD = 3.0;
    private static final double NEW_ROTATION_NOISE_MIN_SD = 0.35;
    private static final double OLD_ROTATION_NOISE_MAX_LAG1 = -0.25;
    private static final double NEW_ROTATION_NOISE_MAX_LAG1 = -0.20;

    private static final double OLD_PATH_MIN_RATIO = 0.85;
    private static final double NEW_PATH_MIN_RATIO = 0.90;
    private static final int OLD_PATH_MIN_TARGETS = 3;
    private static final int NEW_PATH_MIN_TARGETS = 10;
    private static final int OLD_TRAVERSE_REQUIRED_TARGETS = 3;
    private static final int NEW_TRAVERSE_REQUIRED_TARGETS = 1;
    private static final List<String> OLD_HIGH_CONFIDENCE =
            List.of("block-aim", "placement-aim", "traverse-pitch", "path-aim");
    private static final List<String> NEW_HIGH_CONFIDENCE =
            List.of("block-aim", "placement-aim", "traverse-pitch", "pitch-lock", "path-aim");

    private ConfigMigrations() {
    }

    /**
     * Migrates the configuration in place to {@link #CURRENT_VERSION}.
     *
     * @return {@code true} when the configuration changed and has to be saved
     */
    public static boolean migrate(FileConfiguration config) {
        int version = config.getInt("config-version", 1);
        if (version >= CURRENT_VERSION) {
            return false;
        }
        if (version < 2) {
            upgradePathAim(config);
            upgradeScoring(config);
            config.set("config-version", 2);
        }
        if (version < 3) {
            upgradeVersion3(config);
            config.set("config-version", 3);
        }
        if (version < 4) {
            upgradeVersion4(config);
            config.set("config-version", 4);
        }
        if (version < 5) {
            upgradeVersion5(config);
            config.set("config-version", 5);
        }
        return true;
    }

    private static void upgradeVersion5(FileConfiguration config) {
        upgradeMovementJitter(config, "families.heading-grid");
        upgradeMovementJitter(config, "families.path-aim");
        String rotationSd = "families.rotation-noise.min-sd-deg";
        if (hasOwnKey(config, rotationSd)
                && Math.abs(config.getDouble(rotationSd) - OLD_ROTATION_NOISE_MIN_SD) < 1.0E-9) {
            config.set(rotationSd, NEW_ROTATION_NOISE_MIN_SD);
        }
        String rotationLag = "families.rotation-noise.max-lag1-autocorrelation";
        if (hasOwnKey(config, rotationLag)
                && Math.abs(config.getDouble(rotationLag) - OLD_ROTATION_NOISE_MAX_LAG1) < 1.0E-9) {
            config.set(rotationLag, NEW_ROTATION_NOISE_MAX_LAG1);
        }
    }

    private static void upgradeMovementJitter(FileConfiguration config, String section) {
        // The 45-degree bin counter was replaced by steering jitter: a straight human walk along a
        // bridge sits on a bin boundary and saltates between two bins without any automation.
        String bins = section + ".min-heading-bins";
        if (hasOwnKey(config, bins)) {
            config.set(bins, null);
        }
        setIfAbsent(config, section + ".min-heading-delta-sd-deg", 0.25);
        setIfAbsent(config, section + ".max-heading-accel-lag1", -0.20);
        setIfAbsent(config, section + ".min-heading-reversals", 5);
    }

    private static void upgradeVersion3(FileConfiguration config) {
        setIfAbsent(config, "families.block-aim.min-precision-ratio", 0.25);
        setIfAbsent(config, "families.heading-grid.max-span-ticks", 120);
        setIfAbsent(config, "families.path-aim.max-span-ticks", 120);
    }

    private static void upgradeVersion4(FileConfiguration config) {
        String targetsPath = "families.traverse-pitch.required-targets";
        if (hasOwnKey(config, targetsPath)
                && config.getInt(targetsPath) == OLD_TRAVERSE_REQUIRED_TARGETS) {
            config.set(targetsPath, NEW_TRAVERSE_REQUIRED_TARGETS);
        }
        setIfAbsent(config, "families.traverse-pitch.cooldown-millis", 10000L);

        setIfAbsent(config, "families.pitch-lock.enabled", true);
        setIfAbsent(config, "families.pitch-lock.weight", 1.5);
        setIfAbsent(config, "families.pitch-lock.min-samples", 5);
        setIfAbsent(config, "families.pitch-lock.max-pitch-spread-deg", 0.10);
        setIfAbsent(config, "families.pitch-lock.min-yaw-movement-deg", 2.5);
        setIfAbsent(config, "families.pitch-lock.min-yaw-reversals", 1);
        setIfAbsent(config, "families.pitch-lock.centre-yaw-tolerance-deg", 1.5);
        setIfAbsent(config, "families.pitch-lock.centre-pitch-tolerance-deg", 0.5);
        setIfAbsent(config, "families.pitch-lock.pitch-match-deg", 0.05);
        setIfAbsent(config, "families.pitch-lock.window-millis", 60000L);
        setIfAbsent(config, "families.pitch-lock.required-targets", 2);
        setIfAbsent(config, "families.pitch-lock.required-traverse-targets", 3);
        setIfAbsent(config, "families.pitch-lock.traverse-pitch-deg", 26.0);
        setIfAbsent(config, "families.pitch-lock.traverse-pitch-tolerance-deg", 0.75);
        setIfAbsent(config, "families.pitch-lock.cooldown-millis", 10000L);

        String highPath = "scoring.high-confidence-families";
        if (hasOwnKey(config, highPath) && OLD_HIGH_CONFIDENCE.equals(config.getStringList(highPath))) {
            config.set(highPath, NEW_HIGH_CONFIDENCE);
        }
    }

    private static void setIfAbsent(FileConfiguration config, String path, Object value) {
        if (!hasOwnKey(config, path)) {
            config.set(path, value);
        }
    }

    private static void upgradePathAim(FileConfiguration config) {
        String ratioPath = "families.path-aim.min-ratio";
        if (hasOwnKey(config, ratioPath)
                && Math.abs(config.getDouble(ratioPath) - OLD_PATH_MIN_RATIO) < 1.0E-9) {
            config.set(ratioPath, NEW_PATH_MIN_RATIO);
        }
        String targetsPath = "families.path-aim.min-targets";
        if (hasOwnKey(config, targetsPath) && config.getInt(targetsPath) == OLD_PATH_MIN_TARGETS) {
            config.set(targetsPath, NEW_PATH_MIN_TARGETS);
        }
        // Distinct targets are now counted inside the rolling min-ticks window; the separate TTL
        // setting no longer exists.
        String windowPath = "families.path-aim.window-millis";
        if (hasOwnKey(config, windowPath)) {
            config.set(windowPath, null);
        }
    }

    private static void upgradeScoring(FileConfiguration config) {
        String supportingPath = "scoring.supporting-families";
        if (!hasOwnKey(config, supportingPath)) {
            config.set(supportingPath, List.of("pitch-leveling"));
        }
    }

    /**
     * Checks whether the key is stored in the file itself. {@link FileConfiguration#contains(String)}
     * also consults the bundled defaults, which would hide keys missing from an old file.
     */
    private static boolean hasOwnKey(FileConfiguration config, String path) {
        int dot = path.lastIndexOf('.');
        String parentPath = dot < 0 ? "" : path.substring(0, dot);
        String key = dot < 0 ? path : path.substring(dot + 1);
        ConfigurationSection section = parentPath.isEmpty() ? config : config.getConfigurationSection(parentPath);
        return section != null && section.getKeys(false).contains(key);
    }
}
