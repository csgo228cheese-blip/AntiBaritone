package dev.serverdev.antibaritone;

import com.github.retrooper.packetevents.PacketEvents;
import dev.serverdev.antibaritone.command.AntiBaritoneCommand;
import dev.serverdev.antibaritone.config.AntiBaritoneConfig;
import dev.serverdev.antibaritone.config.ConfigLoader;
import dev.serverdev.antibaritone.config.ConfigMigrations;
import dev.serverdev.antibaritone.detect.Family;
import dev.serverdev.antibaritone.detect.family.BlockAimFamily;
import dev.serverdev.antibaritone.detect.family.HeadingGridFamily;
import dev.serverdev.antibaritone.detect.family.PathAimFamily;
import dev.serverdev.antibaritone.detect.family.PitchLockFamily;
import dev.serverdev.antibaritone.detect.family.RotationNoiseFamily;
import dev.serverdev.antibaritone.detect.family.PitchLevelingFamily;
import dev.serverdev.antibaritone.detect.family.PlacementAimFamily;
import dev.serverdev.antibaritone.detect.family.TraversePitchFamily;
import dev.serverdev.antibaritone.eval.Assessment;
import dev.serverdev.antibaritone.eval.EvaluationEngine;
import dev.serverdev.antibaritone.integration.BedrockDetector;
import dev.serverdev.antibaritone.integration.GrimIntegration;
import dev.serverdev.antibaritone.listener.PlayerListener;
import dev.serverdev.antibaritone.packet.CaptureListener;
import dev.serverdev.antibaritone.record.Recorder;
import dev.serverdev.antibaritone.session.Session;
import dev.serverdev.antibaritone.session.SessionRegistry;
import dev.serverdev.antibaritone.text.Messages;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

public final class AntiBaritonePlugin extends JavaPlugin {

    private final AtomicReference<AntiBaritoneConfig> config = new AtomicReference<>();
    private final SessionRegistry sessions = new SessionRegistry();
    private final List<Family> families = List.of(
            new BlockAimFamily(),
            new PlacementAimFamily(),
            new TraversePitchFamily(),
            new PitchLockFamily(),
            new PitchLevelingFamily(),
            new HeadingGridFamily(),
            new RotationNoiseFamily(),
            new PathAimFamily());

    private Messages messages;
    private Recorder recorder;
    private EvaluationEngine engine;
    private BedrockDetector bedrockDetector;
    private GrimIntegration grim;
    private CaptureListener captureListener;
    private volatile int tick;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        migrateConfig();
        config.set(ConfigLoader.load(getConfig()));
        messages = new Messages(this);
        recorder = new Recorder(getDataFolder().toPath().resolve("records"));
        recorder.start();
        bedrockDetector = new BedrockDetector();
        grim = new GrimIntegration(this);
        getServer().getPluginManager().registerEvents(grim, this);
        engine = new EvaluationEngine(this);

        try {
            PacketEvents.getAPI();
        } catch (Throwable error) {
            getLogger().severe("PacketEvents is required but not initialised: " + error.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        captureListener = new CaptureListener(sessions, recorder, this::currentTick);
        PacketEvents.getAPI().getEventManager().registerListener(captureListener);
        getServer().getPluginManager().registerEvents(new PlayerListener(this), this);

        AntiBaritoneCommand command = new AntiBaritoneCommand(this);
        if (getCommand("antibaritone") != null) {
            getCommand("antibaritone").setExecutor(command);
            getCommand("antibaritone").setTabCompleter(command);
        }
        getServer().getScheduler().runTaskTimer(this, this::onServerTick, 1L, 1L);
        grim.reload(config.get());
        getLogger().info("AntiBaritone " + getPluginMeta().getVersion() + " enabled: " + families.size()
                + " detection families, alert threshold " + config.get().scoring().alertThreshold()
                + ", AntiCheat " + grim.status(config.get()));
        dev.serverdev.antibaritone.text.UpdateChecker.check(this, "csgo228cheese-blip/AntiBaritone");
    }

    @Override
    public void onDisable() {
        getServer().getScheduler().cancelTasks(this);
        if (captureListener != null) {
            try {
                PacketEvents.getAPI().getEventManager().unregisterListener(captureListener);
            } catch (Throwable ignored) {
                // PacketEvents may already be shutting down.
            }
        }
        if (grim != null) {
            grim.shutdown();
        }
        if (recorder != null) {
            recorder.shutdown();
        }
        sessions.clear();
    }

    private void onServerTick() {
        int current = ++tick;
        engine.step(current);
    }

    public Session createSession(Player player) {
        List<Family> sessionFamilies = new ArrayList<>(families.size());
        for (Family family : families) {
            sessionFamilies.add(family.newInstance());
        }
        return new Session(player.getUniqueId(), player.getName(), new Assessment(), sessionFamilies);
    }

    public void reloadPlugin() {
        reloadConfig();
        migrateConfig();
        config.set(ConfigLoader.load(getConfig()));
        messages.reload();
        grim.reload(config.get());
        long now = System.nanoTime();
        for (Session session : sessions.all()) {
            session.resetDetectors();
            session.invalidateUntil(now);
        }
    }

    public AntiBaritoneConfig config() {
        return config.get();
    }

    private void migrateConfig() {
        if (ConfigMigrations.migrate(getConfig())) {
            saveConfig();
            getLogger().info("Migrated config.yml to version " + ConfigMigrations.CURRENT_VERSION);
        }
    }

    public SessionRegistry sessions() {
        return sessions;
    }

    public Messages messages() {
        return messages;
    }

    public Recorder recorder() {
        return recorder;
    }

    public EvaluationEngine engine() {
        return engine;
    }

    public BedrockDetector bedrockDetector() {
        return bedrockDetector;
    }

    public GrimIntegration grim() {
        return grim;
    }

    public List<Family> families() {
        return families;
    }

    public int currentTick() {
        return tick;
    }
}