package dev.serverdev.antibaritone.eval;

import dev.serverdev.antibaritone.AntiBaritonePlugin;
import dev.serverdev.antibaritone.config.AntiBaritoneConfig;
import dev.serverdev.antibaritone.integration.GrimIntegration;
import dev.serverdev.antibaritone.detect.BlockProbe;
import dev.serverdev.antibaritone.detect.EvalContext;
import dev.serverdev.antibaritone.detect.PlayerView;
import dev.serverdev.antibaritone.session.Session;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffectType;

import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;


/** Runs detectors on the main thread, applies the scoring policy and emits alerts. */
public final class EvaluationEngine {

    public record Stats(long evaluations, long alerts, long punishes, long averageMicros, int sessions) {
    }

    private final AntiBaritonePlugin plugin;
    private final EvalContext context = new EvalContext();
    private final WorldBlockProbe blockProbe = new WorldBlockProbe();
    private final AtomicLong evaluations = new AtomicLong();
    private final AtomicLong alerts = new AtomicLong();
    private final AtomicLong punishes = new AtomicLong();
    private final AtomicLong totalNanos = new AtomicLong();

    public EvaluationEngine(AntiBaritonePlugin plugin) {
        this.plugin = plugin;
    }

    public void step(int tick) {
        AntiBaritoneConfig config = plugin.config();
        if (!config.enabled()) {
            return;
        }
        if (tick % config.evaluation().intervalTicks() != 0) {
            return;
        }
        double tps = currentTps();
        if (tps < config.evaluation().minTps()) {
            return;
        }
        long now = System.nanoTime();
        long start = now;
        long budget = config.evaluation().budgetMillis() * 1_000_000L;
        java.util.List<Session> snapshot = new java.util.ArrayList<>(plugin.sessions().all());
        int size = snapshot.size();
        int processed = 0;
        for (int i = 0; i < size; i++) {
            if (budget > 0L && System.nanoTime() - start > budget) {
                break;
            }
            Session session = snapshot.get((roundRobin + i) % size);
            processed++;
            Player player = Bukkit.getPlayer(session.uuid());
            if (player == null || !player.isOnline()) {
                continue;
            }
            PlayerView view = view(session, player, config, tps);
            if (view == null) {
                continue;
            }
            evaluations.incrementAndGet();
            context.set(session, view, config, now);
            context.setConfined(isConfined(player));
            blockProbe.bind(player.getWorld());
            context.setBlocks(blockProbe);
            session.feedSensitivity();
            for (dev.serverdev.antibaritone.detect.Family family : session.families()) {
                family.evaluate(context);
            }
            session.assessment().decay(now, config.scoring().decayPerSecond());
            check(session, view, config, now);
        }
        if (size > 0) {
            roundRobin = (roundRobin + Math.max(1, processed)) % size;
        }
        totalNanos.addAndGet(System.nanoTime() - start);
    }

    private int roundRobin;

    public double currentTps() {
        double[] tps = Bukkit.getServer().getTPS();
        return tps.length == 0 ? 20.0 : Math.min(20.0, tps[0]);
    }

    /** A player boxed in on both sides of one axis is walking a one-block corridor. */
    private static boolean isConfined(Player player) {
        org.bukkit.Location location = player.getLocation();
        org.bukkit.World world = location.getWorld();
        int x = location.getBlockX();
        int y = location.getBlockY();
        int z = location.getBlockZ();
        boolean alongX = solid(world, x + 1, y, z) && solid(world, x - 1, y, z);
        boolean alongZ = solid(world, x, y, z + 1) && solid(world, x, y, z - 1);
        return alongX || alongZ;
    }

    private static boolean solid(org.bukkit.World world, int x, int y, int z) {
        return world.getBlockAt(x, y, z).getType().isSolid();
    }

    /** Main-thread block probe rebound to the evaluated player's world. */
    private static final class WorldBlockProbe implements BlockProbe {
        private org.bukkit.World world;

        void bind(org.bukkit.World world) {
            this.world = world;
        }

        @Override
        public boolean solid(int x, int y, int z) {
            return world != null && world.getBlockAt(x, y, z).getType().isSolid();
        }
    }

    private PlayerView view(Session session, Player player, AntiBaritoneConfig config, double tps) {
        if (!config.worldEnabled(player.getWorld().getName())) {
            return null;
        }
        AntiBaritoneConfig.Evaluation evaluation = config.evaluation();
        if (evaluation.skipDead() && player.isDead()) {
            return null;
        }
        GameMode gameMode = player.getGameMode();
        for (String skipped : evaluation.skipGameModes()) {
            if (skipped.equalsIgnoreCase(gameMode.name())) {
                return null;
            }
        }
        if (evaluation.skipVehicles() && player.getVehicle() != null) {
            return null;
        }
        if (evaluation.skipGliding() && player.isGliding()) {
            return null;
        }
        if (evaluation.skipSwimming() && player.isSwimming()) {
            return null;
        }
        if (player.hasPermission("antibaritone.bypass")) {
            return null;
        }
        if (evaluation.ignoreBedrock() && session.bedrock()) {
            return null;
        }
        if (evaluation.ignoreCreativeFlight() && gameMode == GameMode.CREATIVE && player.isFlying()) {
            return null;
        }
        int ping = ping(player);
        boolean timingReliable = evaluation.maxPingMillis() <= 0 || ping <= evaluation.maxPingMillis();
        return new PlayerView(player.getName(), player.getEyeHeight(), player.isSneaking(),
                player.isSprinting(), player.isGliding(), player.isSwimming(), player.getVehicle() != null,
                player.isDead(), gameMode == GameMode.SPECTATOR, gameMode == GameMode.CREATIVE,
                player.isFlying(), player.hasPotionEffect(PotionEffectType.HASTE), ping, timingReliable,
                tps, plugin.currentTick());
    }

    private static int ping(Player player) {
        try {
            return player.getPing();
        } catch (RuntimeException e) {
            return 0;
        }
    }

    private void check(Session session, PlayerView view, AntiBaritoneConfig config, long now) {
        Assessment assessment = session.assessment();
        AlertPolicy.Decision decision = AlertPolicy.evaluate(config, assessment, now);
        if (!decision.alert()) {
            return;
        }
        assessment.markAlert(now);
        String score = String.format(java.util.Locale.ROOT, "%.1f", decision.score());
        GrimIntegration grim = plugin.grim();
        int forwarded = grim == null ? 0 : grim.forward(session, decision);
        boolean grimHandled = forwarded > 0 && config.integrations().grim().suppressNativeAlerts();

        if (config.alerts().enabled() && !grimHandled) {
            Component message = plugin.messages().get("alert", Map.of(
                    "%player%", session.name(),
                    "%detail%", decision.detail(),
                    "%score%", score,
                    "%families%", Integer.toString(decision.families())));
            if (config.alerts().console()) {
                Bukkit.getConsoleSender().sendMessage(message);
            }
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (online.hasPermission(config.alerts().permission())) {
                    online.sendMessage(message);
                }
            }
        }
        alerts.incrementAndGet();

        if (!grimHandled && config.scoring().punishEnabled()
                && assessment.score() >= config.scoring().punishThreshold()) {
            String command = config.scoring().punishCommand().replace("%player%", session.name());
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command);
            punishes.incrementAndGet();
        }
    }

    public Stats stats() {
        long count = evaluations.get();
        long averageMicros = count == 0 ? 0 : totalNanos.get() / count / 1000L;
        return new Stats(count, alerts.get(), punishes.get(), averageMicros, plugin.sessions().size());
    }

    public void resetCounters() {
        evaluations.set(0);
        alerts.set(0);
        punishes.set(0);
        totalNanos.set(0);
    }
}