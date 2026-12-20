package dev.serverdev.antibaritone.command;

import dev.serverdev.antibaritone.AntiBaritonePlugin;
import dev.serverdev.antibaritone.detect.Family;
import dev.serverdev.antibaritone.eval.Assessment;
import dev.serverdev.antibaritone.eval.EvaluationEngine;
import dev.serverdev.antibaritone.record.Recorder;
import dev.serverdev.antibaritone.session.Session;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Administration command: {@code /antibaritone <status|stats|reload|record|reset|check>}. */
public final class AntiBaritoneCommand implements CommandExecutor, TabCompleter {

    private static final List<String> SUBCOMMANDS = List.of("help", "status", "stats", "reload", "record", "reset", "check");

    private final AntiBaritonePlugin plugin;

    public AntiBaritoneCommand(AntiBaritonePlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label,
                             @NotNull String[] args) {
        if (args.length == 0) {
            if (allowed(sender, "antibaritone.command.help")) {
                help(sender);
            }
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "help" -> {
                if (allowed(sender, "antibaritone.command.help")) help(sender);
            }
            case "status" -> {
                if (allowed(sender, "antibaritone.command.status")) status(sender);
            }
            case "stats" -> {
                if (allowed(sender, "antibaritone.command.stats")) stats(sender, args);
            }
            case "reload" -> {
                if (allowed(sender, "antibaritone.command.reload")) reload(sender);
            }
            case "record" -> {
                if (sender.hasPermission("antibaritone.command.record")
                        || sender.hasPermission("antibaritone.record")
                        || sender.hasPermission("antibaritone.admin")) {
                    record(sender, args);
                } else {
                    sender.sendMessage(plugin.messages().get(sender, "no-permission"));
                }
            }
            case "reset" -> {
                if (allowed(sender, "antibaritone.command.reset")) reset(sender, args);
            }
            case "check" -> {
                if (allowed(sender, "antibaritone.command.check")) check(sender, args);
            }
            default -> sender.sendMessage(plugin.messages().get(sender, "usage"));
        }
        return true;
    }

    private void help(CommandSender sender) {
        for (var line : plugin.messages().getList(sender, "help")) {
            sender.sendMessage(line);
        }
    }

    private boolean allowed(CommandSender sender, String node) {
        if (sender.hasPermission(node) || sender.hasPermission("antibaritone.admin")) {
            return true;
        }
        sender.sendMessage(plugin.messages().get(sender, "no-permission"));
        return false;
    }



    private void status(CommandSender sender) {
        EvaluationEngine.Stats stats = plugin.engine().stats();
        sender.sendMessage(plugin.messages().get(sender, "status", Map.of(
                "%sessions%", Integer.toString(stats.sessions()),
                "%evaluated%", Long.toString(stats.evaluations()),
                "%alerts%", Long.toString(stats.alerts()),
                "%punishes%", Long.toString(stats.punishes()),
                "%micros%", Long.toString(stats.averageMicros()),
                "%tps%", String.format(Locale.ROOT, "%.1f", plugin.engine().currentTps()),
                "%mspt%", String.format(Locale.ROOT, "%.2f", Bukkit.getServer().getAverageTickTime()),
                "%grim%", plugin.grim().status(plugin.config()))));
    }

    private void stats(CommandSender sender, String[] args) {
        if (args.length >= 2) {
            Player player = Bukkit.getPlayerExact(args[1]);
            if (player == null) {
                sender.sendMessage(plugin.messages().get(sender, "unknown-player", Map.of("%player%", args[1])));
                return;
            }
            Session session = plugin.sessions().get(player.getUniqueId());
            if (session == null) {
                sender.sendMessage(plugin.messages().get(sender, "unknown-player", Map.of("%player%", args[1])));
                return;
            }
            sendPlayerLine(sender, session, player);
            return;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            Session session = plugin.sessions().get(player.getUniqueId());
            if (session != null) {
                sendPlayerLine(sender, session, player);
            }
        }
    }

    private void sendPlayerLine(CommandSender sender, Session session, Player player) {
        Assessment assessment = session.assessment();
        int families = assessment.pruneAndCountFamilies(System.nanoTime(),
                plugin.config().scoring().windowSeconds() * 1_000_000_000L);
        sender.sendMessage(plugin.messages().get(sender, "player-status", Map.of(
                "%player%", player.getName(),
                "%score%", String.format(Locale.ROOT, "%.2f", assessment.score()),
                "%strikes%", Integer.toString(assessment.strikeCount()),
                "%families%", Integer.toString(families),
                "%ping%", Integer.toString(player.getPing()),
                "%step%", String.format(Locale.ROOT, "%.4f", session.sensitivity().step(0.15)))));
    }

    private void reload(CommandSender sender) {
        plugin.reloadPlugin();
        long enabled = plugin.families().stream().filter(f -> f.enabled(plugin.config())).count();
        sender.sendMessage(plugin.messages().get(sender, "reloaded", Map.of(
                "%families%", Long.toString(enabled),
                "%threshold%", String.format(Locale.ROOT, "%.2f", plugin.config().scoring().alertThreshold()))));
    }

    private void record(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(plugin.messages().get(sender, "usage"));
            return;
        }
        int seconds = 120;
        if (args.length >= 3) {
            try {
                seconds = Math.max(5, Math.min(7200, Integer.parseInt(args[2])));
            } catch (NumberFormatException ignored) {
                seconds = 120;
            }
        }
        if (args[1].equalsIgnoreCase("all")) {
            for (Player player : Bukkit.getOnlinePlayers()) {
                Session session = plugin.sessions().get(player.getUniqueId());
                if (session != null) {
                    toggleRecord(sender, session, seconds);
                }
            }
            return;
        }
        Player player = Bukkit.getPlayerExact(args[1]);
        Session session = player == null ? null : plugin.sessions().get(player.getUniqueId());
        if (session == null) {
            sender.sendMessage(plugin.messages().get(sender, "unknown-player", Map.of("%player%", args[1])));
            return;
        }
        toggleRecord(sender, session, seconds);
    }

    private void toggleRecord(CommandSender sender, Session session, int seconds) {
        Recorder recorder = plugin.recorder();
        if (recorder.isRecording(session.uuid())) {
            Recorder.Handle handle = recorder.stopRecording(session.uuid());
            sender.sendMessage(plugin.messages().get(sender, "record-stopped", Map.of(
                    "%player%", session.name(),
                    "%file%", handle == null ? "?" : handle.fileName())));
            return;
        }
        Recorder.Handle handle = recorder.startRecording(session, seconds, System.currentTimeMillis());
        sender.sendMessage(plugin.messages().get(sender, "record-started", Map.of(
                "%player%", session.name(),
                "%file%", handle.fileName(),
                "%seconds%", Integer.toString(seconds))));
    }

    private void reset(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(plugin.messages().get(sender, "usage"));
            return;
        }
        if (args[1].equalsIgnoreCase("all")) {
            for (Session session : plugin.sessions().all()) {
                session.resetDetectors();
            }
            sender.sendMessage(plugin.messages().get(sender, "reset-done", Map.of("%player%", "all")));
            return;
        }
        Player player = Bukkit.getPlayerExact(args[1]);
        Session session = player == null ? null : plugin.sessions().get(player.getUniqueId());
        if (session == null) {
            sender.sendMessage(plugin.messages().get(sender, "unknown-player", Map.of("%player%", args[1])));
            return;
        }
        session.resetDetectors();
        sender.sendMessage(plugin.messages().get(sender, "reset-done", Map.of("%player%", player.getName())));
    }

    private void check(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(plugin.messages().get(sender, "usage"));
            return;
        }
        Player player = Bukkit.getPlayerExact(args[1]);
        Session session = player == null ? null : plugin.sessions().get(player.getUniqueId());
        if (session == null) {
            sender.sendMessage(plugin.messages().get(sender, "unknown-player", Map.of("%player%", args[1])));
            return;
        }
        sender.sendMessage(plugin.messages().get(sender, "check-header", Map.of("%player%", player.getName())));
        long now = System.nanoTime();
        long window = plugin.config().scoring().windowSeconds() * 1_000_000_000L;
        Map<String, Assessment.Strike> newest = session.assessment().newestByFamily(now, window);
        for (Family family : session.families()) {
            Assessment.Strike strike = newest.get(family.id());
            sender.sendMessage(plugin.messages().get(sender, "check-line", Map.of(
                    "%family%", family.id(),
                    "%score%", String.format(Locale.ROOT, "%.2f", session.assessment().score()),
                    "%detail%", (strike == null ? "no strike" : strike.detail()) + " | " + family.stats())));
        }
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias,
                                      @NotNull String[] args) {
        if (args.length == 1) {
            List<String> out = new ArrayList<>();
            for (String sub : SUBCOMMANDS) {
                boolean permitted = sub.equals("record")
                        ? sender.hasPermission("antibaritone.command.record")
                                || sender.hasPermission("antibaritone.record")
                                || sender.hasPermission("antibaritone.admin")
                        : sender.hasPermission("antibaritone.command." + sub)
                                || sender.hasPermission("antibaritone.admin");
                if (permitted && sub.startsWith(args[0].toLowerCase(Locale.ROOT))) {
                    out.add(sub);
                }
            }
            return out;
        }
        if (args.length == 2 && (args[0].equalsIgnoreCase("record") || args[0].equalsIgnoreCase("reset")
                || args[0].equalsIgnoreCase("check") || args[0].equalsIgnoreCase("stats"))) {
            List<String> out = new ArrayList<>();
            if (args[0].equalsIgnoreCase("record") || args[0].equalsIgnoreCase("reset")) {
                out.add("all");
            }
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (player.getName().toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))) {
                    out.add(player.getName());
                }
            }
            return out;
        }
        return List.of();
    }
}