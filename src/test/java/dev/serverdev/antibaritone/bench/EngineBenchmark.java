package dev.serverdev.antibaritone.bench;

import dev.serverdev.antibaritone.config.AntiBaritoneConfig;
import dev.serverdev.antibaritone.detect.EvalContext;
import dev.serverdev.antibaritone.detect.Family;
import dev.serverdev.antibaritone.detect.PlayerView;
import dev.serverdev.antibaritone.detect.family.BlockAimFamily;
import dev.serverdev.antibaritone.detect.family.HeadingGridFamily;
import dev.serverdev.antibaritone.detect.family.PathAimFamily;
import dev.serverdev.antibaritone.detect.family.PitchLockFamily;
import dev.serverdev.antibaritone.detect.family.RotationNoiseFamily;
import dev.serverdev.antibaritone.detect.family.PitchLevelingFamily;
import dev.serverdev.antibaritone.detect.family.PlacementAimFamily;
import dev.serverdev.antibaritone.detect.family.TraversePitchFamily;
import dev.serverdev.antibaritone.eval.Assessment;
import dev.serverdev.antibaritone.session.Session;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Offline benchmark of the detection pass: N sessions, one new rotation + position per tick, all
 * families evaluated every second tick. Mirrors the live engine's work without Bukkit or PacketEvents.
 *
 * <pre>java -cp target/classes;target/test-classes dev.serverdev.antibaritone.bench.EngineBenchmark 100 2000</pre>
 */
public final class EngineBenchmark {

    private EngineBenchmark() {
    }

    public static void main(String[] args) {
        int sessions = args.length > 0 ? Integer.parseInt(args[0]) : 100;
        int ticks = args.length > 1 ? Integer.parseInt(args[1]) : 2000;
        AntiBaritoneConfig config = AntiBaritoneConfig.defaults();
        List<Session> list = new ArrayList<>(sessions);
        for (int i = 0; i < sessions; i++) {
            List<Family> families = List.of(new BlockAimFamily(), new PlacementAimFamily(),
                    new TraversePitchFamily(), new PitchLockFamily(), new PitchLevelingFamily(),
                    new HeadingGridFamily(), new RotationNoiseFamily(), new PathAimFamily());
            Session session = new Session(UUID.randomUUID(), "Bench" + i, new Assessment(), families);
            session.markJoined(0L);
            session.onPosition(0.5, -60.0, 0.5, 1_000_000L, 1, true);
            session.onRotation(45.0F, 10.0F, 1_000_000L, 1);
            list.add(session);
        }
        EvalContext context = new EvalContext();
        PlayerView view = new PlayerView("Bench", 1.62, false, false, false, false, false,
                false, false, false, false, false, 5, true, 20.0, 0);

        // Warm up the JIT with a few passes.
        for (int warmup = 0; warmup < 200; warmup++) {
            pass(list, config, context, view, warmup);
        }
        long start = System.nanoTime();
        int evaluations = 0;
        for (int tick = 0; tick < ticks; tick++) {
            if (tick % config.evaluation().intervalTicks() == 0) {
                evaluations += list.size();
            }
            pass(list, config, context, view, tick);
        }
        long elapsed = System.nanoTime() - start;
        double microsPerEvaluation = elapsed / 1000.0 / Math.max(1, evaluations);
        double microsPerTick = elapsed / 1000.0 / ticks;
        System.out.printf(Locale.ROOT,
                "sessions=%d ticks=%d evaluations=%d elapsed=%.1fms perEvaluation=%.3fus perTick(all players)=%.1fus%n",
                sessions, ticks, evaluations, elapsed / 1_000_000.0, microsPerEvaluation, microsPerTick);
    }

    private static void pass(List<Session> list, AntiBaritoneConfig config, EvalContext context,
                             PlayerView view, int tick) {
        long nano = 1_000_000L + tick * 50_000_000L;
        float yaw = (float) ((tick * 0.7) % 360.0);
        float pitch = (float) (20.0 + Math.sin(tick * 0.05) * 8.0);
        boolean evaluate = tick % config.evaluation().intervalTicks() == 0;
        for (Session session : list) {
            session.onRotation(yaw, pitch, nano, tick);
            session.onPosition(0.5 + tick * 0.2, -60.0, 0.5 + tick * 0.2, nano, tick, true);
            if (!evaluate) {
                continue;
            }
            PlayerView tickView = new PlayerView(view.name(), view.eyeHeight(), view.sneaking(),
                    view.sprinting(), view.gliding(), view.swimming(), view.inVehicle(), view.dead(),
                    view.spectator(), view.creative(), view.flying(), view.haste(), view.pingMillis(),
                    view.timingReliable(), view.tps(), tick);
            context.set(session, tickView, config, nano);
            session.feedSensitivity();
            for (Family family : session.families()) {
                family.evaluate(context);
            }
            session.assessment().decay(nano, config.scoring().decayPerSecond());
        }
    }
}