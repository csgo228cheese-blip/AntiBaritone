package dev.serverdev.antibaritone.integration;

import dev.serverdev.antibaritone.AntiBaritonePlugin;
import dev.serverdev.antibaritone.config.AntiBaritoneConfig;
import dev.serverdev.antibaritone.eval.AlertPolicy;
import dev.serverdev.antibaritone.session.Session;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.event.server.PluginEnableEvent;
import org.bukkit.plugin.Plugin;

import java.util.Locale;
import java.util.logging.Level;
import java.util.stream.Collectors;

/**
 * Optional AntiCheat integration.
 *
 * <p>When a patched AntiCheat with the external-check API is installed, every AntiBaritone alert is
 * reported as one violation on the {@code antibaritone} check. AntiCheat then owns the alert format, the
 * violation level and the history, and punishment commands can be configured in {@code punishments.yml}
 * with a group whose {@code checks} contains {@code AntiBaritone}. Without the API the integration stays
 * inactive and AntiBaritone's own alerts are unchanged. A legacy build named {@code GrimAC} is still
 * detected by name.</p>
 */
public final class GrimIntegration implements Listener {

    public static final String PLUGIN_NAME = "AntiCheat";
    public static final String LEGACY_PLUGIN_NAME = "GrimAC";

    private static Plugin resolvePlugin() {
        Plugin anticheat = Bukkit.getPluginManager().getPlugin(PLUGIN_NAME);
        return anticheat != null ? anticheat : Bukkit.getPluginManager().getPlugin(LEGACY_PLUGIN_NAME);
    }

    private static boolean isAnticheatPlugin(String name) {
        return name.equalsIgnoreCase(PLUGIN_NAME) || name.equalsIgnoreCase(LEGACY_PLUGIN_NAME);
    }

    private final AntiBaritonePlugin plugin;
    private volatile GrimBridge bridge;
    private volatile boolean warnedUnsupported;
    /** Name of the resolved plugin (AntiCheat, or the legacy GrimAC build) for user-facing messages. */
    private volatile String target = PLUGIN_NAME;

    public GrimIntegration(AntiBaritonePlugin plugin) {
        this.plugin = plugin;
    }

    /** Reconciles the bridge with the current configuration. Safe to call on every reload. */
    public synchronized void reload(AntiBaritoneConfig config) {
        if (!config.integrations().grim().enabled()) {
            shutdown();
            return;
        }
        if (bridge != null && bridge.isActive()) {
            return;
        }
        activate();
    }

    private synchronized void activate() {
        Plugin anticheat = resolvePlugin();
        if (anticheat == null) {
            return;
        }
        target = anticheat.getName();
        GrimBridge candidate = new GrimBridge(anticheat.getClass().getClassLoader(), plugin.getLogger());
        try {
            if (!candidate.activate(GrimCheck.INSTANCE)) {
                logUnsupportedOnce();
                return;
            }
        } catch (ClassNotFoundException | NoSuchMethodException error) {
            logUnsupportedOnce();
            return;
        } catch (IllegalStateException error) {
            plugin.getLogger().info(target + " API is not initialised yet; the integration will retry on the"
                    + " next reload or " + target + " enable event.");
            return;
        } catch (ReflectiveOperationException error) {
            plugin.getLogger().log(Level.WARNING, target + " integration could not be activated: "
                    + error.getMessage(), error);
            return;
        }

        bridge = candidate;
        warnedUnsupported = false;
        plugin.getLogger().info(target + " integration enabled: check '" + GrimCheck.INSTANCE.id()
                + "' (" + GrimCheck.INSTANCE.name() + "). Add a group with checks: ["
                + GrimCheck.INSTANCE.name() + "] to " + target + "'s punishments.yml to enable punishment commands.");
    }

    private void logUnsupportedOnce() {
        if (warnedUnsupported) {
            return;
        }
        warnedUnsupported = true;
        plugin.getLogger().info(target + " is installed but does not expose the external-check API; "
                + "AntiBaritone keeps using its own alerts. Install the ServerDev AntiCheat build to forward"
                + " detections to " + target + ".");
    }

    /**
     * Reports one violation with the evidence of every contributing family.
     *
     * @return 1 when AntiCheat accepted the flag, 0 when the integration is inactive or the player is offline
     */
    public int forward(Session session, AlertPolicy.Decision decision) {
        GrimBridge active = bridge;
        if (active == null || !active.isActive() || !decision.alert()) {
            return 0;
        }
        return active.flag(session.uuid(), GrimCheck.INSTANCE.id(), verbose(decision)) ? 1 : 0;
    }

    static String verbose(AlertPolicy.Decision decision) {
        String detail = decision.strikes().stream()
                .map(strike -> strike.family() + ": " + strike.detail())
                .collect(Collectors.joining("; "));
        if (detail.isEmpty()) {
            detail = decision.detail();
        }
        String suffix = String.format(Locale.ROOT, " [score %.1f, %d families]",
                decision.score(), decision.families());
        int detailBudget = Math.max(0, GrimBridge.MAX_VERBOSE - suffix.length());
        if (detail.length() > detailBudget) {
            detail = detail.substring(0, detailBudget);
        }
        return detail + suffix;
    }

    public boolean isActive() {
        GrimBridge active = bridge;
        return active != null && active.isActive();
    }

    public boolean suppressesNativeAlerts(AntiBaritoneConfig config) {
        return isActive() && config.integrations().grim().suppressNativeAlerts();
    }

    /** {@code active}, {@code unavailable} or {@code disabled}; used by /antibaritone status. */
    public String status(AntiBaritoneConfig config) {
        if (!config.integrations().grim().enabled()) {
            return "disabled";
        }
        return isActive() ? "active" : "unavailable";
    }

    public synchronized void shutdown() {
        GrimBridge active = bridge;
        bridge = null;
        if (active != null) {
            active.deactivate();
            plugin.getLogger().info(target + " integration disabled: external check unregistered.");
        }
    }

    @EventHandler
    public void onPluginEnable(PluginEnableEvent event) {
        if (isAnticheatPlugin(event.getPlugin().getName())
                && plugin.config().integrations().grim().enabled()) {
            warnedUnsupported = false;
            activate();
        }
    }

    @EventHandler
    public void onPluginDisable(PluginDisableEvent event) {
        if (isAnticheatPlugin(event.getPlugin().getName())) {
            shutdown();
        }
    }
}