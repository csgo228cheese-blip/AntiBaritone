package dev.serverdev.antibaritone.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.StringReader;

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
            assertEquals(defaults.families().pitchLeveling().cooldownMillis(),
                    config.families().pitchLeveling().cooldownMillis());
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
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