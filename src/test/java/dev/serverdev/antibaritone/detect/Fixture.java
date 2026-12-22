package dev.serverdev.antibaritone.detect;

import dev.serverdev.antibaritone.config.AntiBaritoneConfig;
import dev.serverdev.antibaritone.eval.Assessment;
import dev.serverdev.antibaritone.session.Session;

import java.util.List;
import java.util.UUID;

/** Shared synthetic session helpers for detector tests. No Bukkit server is involved. */
public final class Fixture {

    public static final long BASE_NANO = 1_000_000_000L;

    private Fixture() {
    }

    public static Session session(Family... families) {
        Session session = new Session(UUID.randomUUID(), "TestPlayer", new Assessment(), List.of(families));
        session.markJoined(0L);
        return session;
    }

    public static PlayerView view() {
        return new PlayerView("TestPlayer", 1.62, false, false, false, false, false,
                false, false, false, false, false, 10, true, 20.0, 1);
    }

    public static EvalContext context(Session session, long nowNano) {
        return context(session, view(), AntiBaritoneConfig.defaults(), nowNano);
    }

    public static EvalContext context(Session session, long nowNano, int tick) {
        PlayerView view = new PlayerView("TestPlayer", 1.62, false, false, false, false, false,
                false, false, false, false, false, 10, true, 20.0, tick);
        return context(session, view, AntiBaritoneConfig.defaults(), nowNano);
    }

    public static EvalContext context(Session session, PlayerView view, AntiBaritoneConfig config, long nowNano) {
        EvalContext context = new EvalContext();
        context.set(session, view, config, nowNano);
        return context;
    }

    public static double yawTo(double eyeX, double eyeZ, double targetX, double targetZ) {
        return Math.toDegrees(Math.atan2(-(targetX - eyeX), targetZ - eyeZ));
    }

    public static double pitchTo(double eyeY, double targetY, double horizontalDistance) {
        return Math.toDegrees(Math.atan2(-(targetY - eyeY), horizontalDistance));
    }
}