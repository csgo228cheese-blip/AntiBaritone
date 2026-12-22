package dev.serverdev.antibaritone.listener;

import dev.serverdev.antibaritone.AntiBaritonePlugin;
import dev.serverdev.antibaritone.session.ActionKind;
import dev.serverdev.antibaritone.session.ActionSample;
import dev.serverdev.antibaritone.session.PlacementRecord;
import dev.serverdev.antibaritone.session.Session;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityToggleGlideEvent;
import org.bukkit.event.entity.EntityToggleSwimEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.event.player.PlayerToggleSprintEvent;

/** Bukkit-side lifecycle and event bridge. All handlers run on the server main thread. */
public final class PlayerListener implements Listener {

    private static final long PLACEMENT_MATCH_NANOS = 150_000_000L;

    private final AntiBaritonePlugin plugin;
    private final ActionSample actionScratch = new ActionSample();

    public PlayerListener(AntiBaritonePlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        Session session = plugin.createSession(player);
        session.setBedrock(plugin.bedrockDetector().isBedrock(player.getUniqueId()));
        session.markJoined(System.nanoTime());
        plugin.sessions().put(session);
        if (plugin.config().debug().recordOnJoin()) {
            plugin.recorder().startRecording(session, plugin.config().debug().maxRecordSeconds(), System.currentTimeMillis());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        plugin.recorder().stopRecording(event.getPlayer().getUniqueId());
        plugin.sessions().remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onTeleport(PlayerTeleportEvent event) {
        invalidate(event.getPlayer());
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        invalidate(event.getPlayer());
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        invalidate(event.getPlayer());
    }

    private void invalidate(Player player) {
        Session session = plugin.sessions().get(player.getUniqueId());
        if (session != null) {
            session.resetDetectors();
            session.invalidateUntil(System.nanoTime());
        }
    }

    @EventHandler
    public void onToggleSneak(PlayerToggleSneakEvent event) {
        Session session = plugin.sessions().get(event.getPlayer().getUniqueId());
        if (session != null) {
            session.setSneaking(event.isSneaking());
        }
    }

    @EventHandler
    public void onToggleSprint(PlayerToggleSprintEvent event) {
        Session session = plugin.sessions().get(event.getPlayer().getUniqueId());
        if (session != null) {
            session.setSprinting(event.isSprinting());
        }
    }

    @EventHandler
    public void onToggleGlide(EntityToggleGlideEvent event) {
        if (event.getEntity() instanceof Player player) {
            Session session = plugin.sessions().get(player.getUniqueId());
            if (session != null) {
                session.setGliding(event.isGliding());
            }
        }
    }

    @EventHandler
    public void onToggleSwim(EntityToggleSwimEvent event) {
        if (event.getEntity() instanceof Player player) {
            Session session = plugin.sessions().get(player.getUniqueId());
            if (session != null) {
                session.setSwimming(event.isSwimming());
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        Player player = event.getPlayer();
        Session session = plugin.sessions().get(player.getUniqueId());
        if (session == null) {
            return;
        }
        Block against = event.getBlockAgainst();
        Block placed = event.getBlockPlaced();
        long now = System.nanoTime();
        boolean hasCursor = false;
        float cursorX = 0.0F;
        float cursorY = 0.0F;
        float cursorZ = 0.0F;
        if (session.actions().latestOfKind(ActionKind.PLACE, session.actions().head() - 8L, actionScratch)
                && now - actionScratch.nano() <= PLACEMENT_MATCH_NANOS
                && actionScratch.x() == against.getX()
                && actionScratch.y() == against.getY()
                && actionScratch.z() == against.getZ()) {
            hasCursor = true;
            cursorX = actionScratch.cursorX();
            cursorY = actionScratch.cursorY();
            cursorZ = actionScratch.cursorZ();
        }
        PlacementRecord record = new PlacementRecord(
                against.getX(), against.getY(), against.getZ(),
                placed.getX(), placed.getY(), placed.getZ(),
                cursorX, cursorY, cursorZ, hasCursor,
                session.rotations().head() - 1L, session.positions().head() - 1L,
                now, plugin.currentTick(), player.isSneaking());
        session.addPlacement(record);
        session.notePlaceAction(record.tick());
        plugin.recorder().placement(session, record);
    }
}