package dev.serverdev.antibaritone.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.StringReader;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigLoaderTest {

    @Test
    void emptyConfigYieldsDefaults() {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(new StringReader(""));
        AntiBaritoneConfig config = ConfigLoader.load(yaml);
        AntiBaritoneConfig defaults = AntiBaritoneConfig.defaults();
        assertEquals(defaults.scoring().alertThreshold(), config.scoring().alertThreshold(), 1e-9);
        assertEquals(defaults.families().blockAim().requiredTargets(), config.families().blockAim().requiredTargets());
        assertEquals(defaults.evaluation().intervalTicks(), config.evaluation().intervalTicks());
        assertEquals(5, config.configVersion());
        assertEquals(10, config.families().pathAim().minTargets());
        assertEquals(0.90, config.families().pathAim().minRatio(), 1e-9);
        assertEquals(120, config.families().pathAim().maxSpanTicks());
        assertEquals(120, config.families().headingGrid().maxSpanTicks());
        assertEquals(0.25, config.families().blockAim().minPrecisionRatio(), 1e-9);
        assertEquals(1, config.families().traversePitch().requiredTargets());
        assertEquals(0.25, config.families().pathAim().minHeadingDeltaSdDeg(), 1e-9);
        assertEquals(-0.20, config.families().pathAim().maxHeadingAccelLag1(), 1e-9);
        assertEquals(5, config.families().pathAim().minHeadingReversals());
        assertEquals(0.25, config.families().headingGrid().minHeadingDeltaSdDeg(), 1e-9);
        assertEquals(-0.20, config.families().headingGrid().maxHeadingAccelLag1(), 1e-9);
        assertEquals(5, config.families().headingGrid().minHeadingReversals());
        assertEquals(0.35, config.families().rotationNoise().minSdDeg(), 1e-9);
        assertEquals(-0.20, config.families().rotationNoise().maxLag1Autocorrelation(), 1e-9);
        assertTrue(config.families().pitchLock().enabled());
        assertEquals(2, config.families().pitchLock().requiredTargets());
        assertEquals(3, config.families().pitchLock().requiredTraverseTargets());
        assertEquals(List.of("pitch-leveling"), config.scoring().supportingFamilies());
        assertTrue(config.scoring().highConfidenceFamilies().contains("pitch-lock"));
        assertTrue(config.enabled());
    }

    @Test
    void overridesAreApplied() {
        String yamlText = """
                config-version: 1
                enabled: false
                evaluation:
                  interval-ticks: 5
                  min-tps: 19.5
                  skip-gamemodes: [SPECTATOR]
                families:
                  block-aim:
                    enabled: false
                    required-targets: 7
                    yaw-tolerance-deg: 2.5
                  path-aim:
                    min-ticks: 120
                scoring:
                  alert-threshold: 9.5
                  min-families: 3
                  high-confidence-families: [BLOCK-AIM]
                  supporting-families: [ROTATION-NOISE]
                  punish:
                    enabled: true
                    threshold: 30
                """;
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(new StringReader(yamlText));
        AntiBaritoneConfig config = ConfigLoader.load(yaml);
        assertFalse(config.enabled());
        assertEquals(5, config.evaluation().intervalTicks());
        assertEquals(19.5, config.evaluation().minTps(), 1e-9);
        assertEquals(1, config.evaluation().skipGameModes().size());
        assertFalse(config.families().blockAim().enabled());
        assertEquals(7, config.families().blockAim().requiredTargets());
        assertEquals(2.5, config.families().blockAim().yawToleranceDeg(), 1e-9);
        assertEquals(120, config.families().pathAim().minTicks());
        assertEquals(9.5, config.scoring().alertThreshold(), 1e-9);
        assertEquals(3, config.scoring().minFamilies());
        assertEquals("block-aim", config.scoring().highConfidenceFamilies().get(0));
        assertEquals("rotation-noise", config.scoring().supportingFamilies().get(0));
        assertTrue(config.scoring().punishEnabled());
        assertEquals(30.0, config.scoring().punishThreshold(), 1e-9);
    }

    @Test
    void integrationDefaultsAndOverrides() {
        AntiBaritoneConfig defaults = AntiBaritoneConfig.defaults();
        assertTrue(defaults.integrations().grim().enabled());
        assertFalse(defaults.integrations().grim().suppressNativeAlerts());

        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(new StringReader("""
                integrations:
                  grim:
                    enabled: false
                    suppress-native-alerts: false
                """));
        AntiBaritoneConfig config = ConfigLoader.load(yaml);
        assertFalse(config.integrations().grim().enabled());
        assertFalse(config.integrations().grim().suppressNativeAlerts());
    }

    @Test
    void bundledConfigParsesAndMatchesTheDefaults() {
        try (var stream = getClass().getResourceAsStream("/config.yml")) {
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(
                    new java.io.InputStreamReader(stream, java.nio.charset.StandardCharsets.UTF_8));
            AntiBaritoneConfig config = ConfigLoader.load(yaml);
            AntiBaritoneConfig defaults = AntiBaritoneConfig.defaults();
            assertEquals(defaults.scoring().alertThreshold(), config.scoring().alertThreshold(), 1e-9);
            assertEquals(defaults.scoring().decayPerSecond(), config.scoring().decayPerSecond(), 1e-9);
            assertTrue(config.families().headingGrid().enabled());
            assertEquals(defaults.families().pathAim().minRatio(), config.families().pathAim().minRatio(), 1e-9);
            assertEquals(defaults.families().pathAim().minTargets(), config.families().pathAim().minTargets());
            assertEquals(defaults.scoring().supportingFamilies(), config.scoring().supportingFamilies());
            assertEquals(defaults.families().pitchLeveling().cooldownMillis(),
                    config.families().pitchLeveling().cooldownMillis());
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void migratesVersionOneConfigAndPreservesCustomValues() {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(new StringReader("""
                config-version: 1
                families:
                  path-aim:
                    min-ratio: 0.85
                    min-targets: 3
                    window-millis: 60000
                scoring:
                  high-confidence-families: [block-aim]
                """));
        assertTrue(ConfigMigrations.migrate(yaml));
        assertEquals(5, yaml.getInt("config-version"));
        assertEquals(0.90, yaml.getDouble("families.path-aim.min-ratio"), 1e-9);
        assertEquals(10, yaml.getInt("families.path-aim.min-targets"));
        assertEquals(120, yaml.getInt("families.path-aim.max-span-ticks"));
        assertEquals(120, yaml.getInt("families.heading-grid.max-span-ticks"));
        assertEquals(0.25, yaml.getDouble("families.block-aim.min-precision-ratio"), 1e-9);
        assertFalse(yaml.contains("families.path-aim.window-millis"));
        assertEquals(List.of("pitch-leveling"), yaml.getStringList("scoring.supporting-families"));
        assertEquals(10000L, yaml.getLong("families.traverse-pitch.cooldown-millis"));
        assertTrue(yaml.getBoolean("families.pitch-lock.enabled"));
        assertEquals(2, yaml.getInt("families.pitch-lock.required-targets"));
        assertEquals(3, yaml.getInt("families.pitch-lock.required-traverse-targets"));
        assertFalse(ConfigMigrations.migrate(yaml), "a migrated config must not be rewritten again");
    }

    @Test
    void migrationWritesNewKeysEvenWhenBundledDefaultsContainThem() throws java.io.IOException {
        YamlConfiguration bundled = YamlConfiguration.loadConfiguration(new java.io.InputStreamReader(
                getClass().getResourceAsStream("/config.yml"), java.nio.charset.StandardCharsets.UTF_8));
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(new StringReader("""
                config-version: 1
                families:
                  path-aim:
                    min-ratio: 0.85
                    min-targets: 3
                """));
        yaml.setDefaults(bundled);
        assertTrue(ConfigMigrations.migrate(yaml));
        java.nio.file.Path temp = java.nio.file.Files.createTempFile("antibaritone-migration-", ".yml");
        try {
            yaml.save(temp.toFile());
            YamlConfiguration reread = YamlConfiguration.loadConfiguration(temp.toFile());
            assertEquals(List.of("pitch-leveling"), reread.getStringList("scoring.supporting-families"));
            assertEquals(0.90, reread.getDouble("families.path-aim.min-ratio"), 1e-9);
            assertEquals(10, reread.getInt("families.path-aim.min-targets"));
            assertEquals(120, reread.getInt("families.path-aim.max-span-ticks"));
            assertEquals(120, reread.getInt("families.heading-grid.max-span-ticks"));
            assertEquals(0.25, reread.getDouble("families.block-aim.min-precision-ratio"), 1e-9);
            assertEquals(5, reread.getInt("config-version"));
            assertTrue(reread.getBoolean("families.pitch-lock.enabled"));
            assertEquals(2, reread.getInt("families.pitch-lock.required-targets"));
        } finally {
            java.nio.file.Files.deleteIfExists(temp);
        }
    }

    @Test
    void migrationKeepsAdministratorOverrides() {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(new StringReader("""
                config-version: 1
                families:
                  path-aim:
                    min-ratio: 0.88
                    min-targets: 5
                scoring:
                  supporting-families: [rotation-noise]
                """));
        assertTrue(ConfigMigrations.migrate(yaml));
        assertEquals(0.88, yaml.getDouble("families.path-aim.min-ratio"), 1e-9);
        assertEquals(5, yaml.getInt("families.path-aim.min-targets"));
        assertEquals(List.of("rotation-noise"), yaml.getStringList("scoring.supporting-families"));
        assertEquals(5, yaml.getInt("config-version"));
    }

    @Test
    void migratesVersionTwoConfigAddingGuardsAndKeepingOverrides() {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(new StringReader("""
                config-version: 2
                families:
                  block-aim:
                    min-precision-ratio: 0.4
                  path-aim:
                    max-span-ticks: 90
                """));
        assertTrue(ConfigMigrations.migrate(yaml));
        assertEquals(5, yaml.getInt("config-version"));
        assertEquals(0.4, yaml.getDouble("families.block-aim.min-precision-ratio"), 1e-9);
        assertEquals(90, yaml.getInt("families.path-aim.max-span-ticks"));
        assertEquals(120, yaml.getInt("families.heading-grid.max-span-ticks"));
        assertEquals(2, yaml.getInt("families.pitch-lock.required-targets"));
        assertFalse(ConfigMigrations.migrate(yaml));
    }

    @Test
    void migratesVersionThreeConfigAddingPitchLockAndLoweringTraverseTargets() {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(new StringReader("""
                config-version: 3
                families:
                  traverse-pitch:
                    required-targets: 3
                scoring:
                  high-confidence-families: [block-aim, placement-aim, traverse-pitch, path-aim]
                """));
        assertTrue(ConfigMigrations.migrate(yaml));
        assertEquals(5, yaml.getInt("config-version"));
        assertEquals(1, yaml.getInt("families.traverse-pitch.required-targets"));
        assertEquals(10000L, yaml.getLong("families.traverse-pitch.cooldown-millis"));
        assertTrue(yaml.getBoolean("families.pitch-lock.enabled"));
        assertEquals(2, yaml.getInt("families.pitch-lock.required-targets"));
        assertEquals(3, yaml.getInt("families.pitch-lock.required-traverse-targets"));
        assertEquals(List.of("block-aim", "placement-aim", "traverse-pitch", "pitch-lock", "path-aim"),
                yaml.getStringList("scoring.high-confidence-families"));
    }

    @Test
    void versionThreeMigrationKeepsAdministratorTraverseAndConfidenceOverrides() {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(new StringReader("""
                config-version: 3
                families:
                  traverse-pitch:
                    required-targets: 4
                scoring:
                  high-confidence-families: [block-aim]
                """));
        assertTrue(ConfigMigrations.migrate(yaml));
        assertEquals(5, yaml.getInt("config-version"));
        assertEquals(4, yaml.getInt("families.traverse-pitch.required-targets"));
        assertEquals(List.of("block-aim"), yaml.getStringList("scoring.high-confidence-families"));
    }

    @Test
    void migratesVersionFourConfigFromBinCountersToSteeringJitter() {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(new StringReader("""
                config-version: 4
                families:
                  path-aim:
                    min-heading-bins: 2
                    min-ratio: 0.95
                  heading-grid:
                    min-heading-bins: 2
                  rotation-noise:
                    min-sd-deg: 3.0
                    max-lag1-autocorrelation: -0.25
                """));
        assertTrue(ConfigMigrations.migrate(yaml));
        assertEquals(5, yaml.getInt("config-version"));
        assertFalse(yaml.contains("families.path-aim.min-heading-bins"));
        assertFalse(yaml.contains("families.heading-grid.min-heading-bins"));
        assertEquals(0.95, yaml.getDouble("families.path-aim.min-ratio"), 1e-9);
        assertEquals(0.25, yaml.getDouble("families.path-aim.min-heading-delta-sd-deg"), 1e-9);
        assertEquals(-0.20, yaml.getDouble("families.path-aim.max-heading-accel-lag1"), 1e-9);
        assertEquals(5, yaml.getInt("families.path-aim.min-heading-reversals"));
        assertEquals(0.25, yaml.getDouble("families.heading-grid.min-heading-delta-sd-deg"), 1e-9);
        assertEquals(-0.20, yaml.getDouble("families.heading-grid.max-heading-accel-lag1"), 1e-9);
        assertEquals(5, yaml.getInt("families.heading-grid.min-heading-reversals"));
        assertEquals(0.35, yaml.getDouble("families.rotation-noise.min-sd-deg"), 1e-9);
        assertEquals(-0.20, yaml.getDouble("families.rotation-noise.max-lag1-autocorrelation"), 1e-9);
        assertFalse(ConfigMigrations.migrate(yaml));
    }

    @Test
    void versionFourMigrationKeepsAdministratorJitterOverrides() {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(new StringReader("""
                config-version: 4
                families:
                  path-aim:
                    min-heading-delta-sd-deg: 0.40
                  rotation-noise:
                    min-sd-deg: 2.5
                    max-lag1-autocorrelation: -0.40
                """));
        assertTrue(ConfigMigrations.migrate(yaml));
        assertEquals(0.40, yaml.getDouble("families.path-aim.min-heading-delta-sd-deg"), 1e-9);
        assertEquals(2.5, yaml.getDouble("families.rotation-noise.min-sd-deg"), 1e-9);
        assertEquals(-0.40, yaml.getDouble("families.rotation-noise.max-lag1-autocorrelation"), 1e-9);
    }

    @Test
    void outOfRangeValuesAreClamped() {
        String yamlText = """
                evaluation:
                  interval-ticks: 0
                  budget-millis: 1000
                families:
                  block-aim:
                    yaw-tolerance-deg: -5
                    required-targets: 0
                scoring:
                  window-seconds: 1
                """;
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(new StringReader(yamlText));
        AntiBaritoneConfig config = ConfigLoader.load(yaml);
        assertEquals(1, config.evaluation().intervalTicks());
        assertEquals(50, config.evaluation().budgetMillis());
        assertEquals(0.05, config.families().blockAim().yawToleranceDeg(), 1e-9);
        assertEquals(1, config.families().blockAim().requiredTargets());
        assertEquals(5, config.scoring().windowSeconds());
    }
}