package dev.serverdev.antibaritone.text;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.Map;

/** MiniMessage messages loaded from {@code messages.yml}. Missing keys fall back to the bundled file. */
public final class Messages {

    private final JavaPlugin plugin;
    private final MiniMessage miniMessage = MiniMessage.miniMessage();
    private YamlConfiguration configuration;
    private YamlConfiguration defaults;

    public Messages(JavaPlugin plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        File file = new File(plugin.getDataFolder(), "messages.yml");
        if (!file.exists()) {
            plugin.saveResource("messages.yml", false);
        }
        configuration = YamlConfiguration.loadConfiguration(file);
        try (var stream = plugin.getResource("messages.yml")) {
            if (stream != null) {
                defaults = YamlConfiguration.loadConfiguration(new java.io.InputStreamReader(stream,
                        java.nio.charset.StandardCharsets.UTF_8));
            }
        } catch (java.io.IOException e) {
            defaults = null;
        }
    }

    public String raw(String key) {
        String value = configuration.getString(key);
        if (value == null && defaults != null) {
            value = defaults.getString(key);
        }
        return value == null ? "<red>Missing message: " + key : value;
    }

    public Component get(String key) {
        return render(raw(key), Map.of());
    }

    public Component get(String key, Map<String, String> placeholders) {
        return render(raw(key), placeholders);
    }

    private Component render(String template, Map<String, String> placeholders) {
        String text = template;
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            text = text.replace(entry.getKey(), entry.getValue());
        }
        return miniMessage.deserialize(text);
    }
}