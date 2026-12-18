package dev.serverdev.antibaritone.detect;

/** Immutable per-evaluation snapshot of the Bukkit player state (main thread only). */
public record PlayerView(
        String name,
        double eyeHeight,
        boolean sneaking,
        boolean sprinting,
        boolean gliding,
        boolean swimming,
        boolean inVehicle,
        boolean dead,
        boolean spectator,
        boolean creative,
        boolean flying,
        boolean haste,
        int pingMillis,
        boolean timingReliable,
        double tps,
        int tick
) {
}