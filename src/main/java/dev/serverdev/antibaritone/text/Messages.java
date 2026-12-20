package dev.serverdev.antibaritone.text;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** MiniMessage messages with en/ru files and optional per-player locale. */
public final class Messages {
    private final JavaPlugin plugin;
    private final MiniMessage miniMessage = MiniMessage.miniMessage();
    private YamlConfiguration english;
    private YamlConfiguration russian;
    private boolean playerLocale;
    private boolean defaultRussian;

    public Messages(JavaPlugin plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        YamlConfiguration config = YamlConfiguration.loadConfiguration(
                new File(plugin.getDataFolder(), "config.yml"));
        playerLocale = config.getBoolean("player-locale", true);
        defaultRussian = "ru_RU".equalsIgnoreCase(config.getString("language", "en_EN"));
        english = load("messages.yml");
        russian = load("messages_ru_RU.yml");
        russian.setDefaults(english);
    }

    private YamlConfiguration load(String resource) {
        File file = new File(plugin.getDataFolder(), resource);
        if (!file.exists()) {
            plugin.saveResource(resource, false);
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        try (var stream = plugin.getResource(resource)) {
            if (stream != null) {
                yaml.setDefaults(YamlConfiguration.loadConfiguration(
                        new java.io.InputStreamReader(stream, java.nio.charset.StandardCharsets.UTF_8)));
            }
        } catch (java.io.IOException e) {
            plugin.getLogger().warning("Could not load bundled " + resource + " defaults: " + e.getMessage());
        }
        return yaml;
    }

    private YamlConfiguration yamlFor(CommandSender sender) {
        if (playerLocale) {
            if (sender instanceof Player player && "ru".equalsIgnoreCase(player.locale().getLanguage())) {
                return russian;
            }
            return english;
        }
        return defaultRussian ? russian : english;
    }

    public String raw(String key) {
        return raw(defaultRussian ? russian : english, key);
    }

    private String raw(YamlConfiguration yaml, String key) {
        String value = yaml.getString(key);
        return value == null ? "<red>Missing message: " + key : value;
    }

    public Component get(String key) {
        return render(raw(defaultRussian ? russian : english, key), Map.of());
    }

    public Component get(String key, Map<String, String> placeholders) {
        return render(raw(defaultRussian ? russian : english, key), placeholders);
    }

    public Component get(CommandSender sender, String key) {
        return render(raw(yamlFor(sender), key), Map.of());
    }

    public Component get(CommandSender sender, String key, Map<String, String> placeholders) {
        return render(raw(yamlFor(sender), key), placeholders);
    }

    public List<Component> getList(String key) {
        return getList(defaultRussian ? russian : english, key);
    }

    public List<Component> getList(CommandSender sender, String key) {
        return getList(yamlFor(sender), key);
    }

    private List<Component> getList(YamlConfiguration yaml, String key) {
        List<String> lines = yaml.getStringList(key);
        List<Component> out = new ArrayList<>(lines.size());
        for (String line : lines) {
            out.add(render(line, Map.of()));
        }
        return out;
    }

    private Component render(String template, Map<String, String> placeholders) {
        String text = template;
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            text = text.replace(entry.getKey(), entry.getValue());
        }
        return miniMessage.deserialize(text);
    }
}