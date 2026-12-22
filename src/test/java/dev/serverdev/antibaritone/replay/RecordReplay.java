package dev.serverdev.antibaritone.replay;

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
import dev.serverdev.antibaritone.session.ActionKind;
import dev.serverdev.antibaritone.session.Session;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Replays a JSONL capture through the detectors without a server. Used to calibrate thresholds against
 * real traffic and to keep captured Baritone/legitimate sessions as regression fixtures.
 *
 * <p>Lines are grouped by tick and the detectors run once per tick group, exactly like the live engine
 * (which evaluates after the whole tick's packets were read). This matters for actions: the rotation
 * that produced a dig or a place is usually sent later in the same tick.</p>
 *
 * <pre>java -cp target/classes;target/test-classes dev.serverdev.antibaritone.replay.RecordReplay file.jsonl</pre>
 */
public final class RecordReplay {

    private static final Pattern TYPE = Pattern.compile("\"t\":\"(\\w+)\"");
    private static final Pattern KIND = Pattern.compile("\"kind\":\"(\\w+)\"");
    private static final String NUMBER_TEMPLATE = "\"%s\":(-?[0-9.Ee+-]+)";
    private static final String BOOLEAN_TEMPLATE = "\"%s\":(true|false)";

    private RecordReplay() {
    }

    public static void main(String[] args) throws IOException {
        if (args.length == 0) {
            System.out.println("usage: RecordReplay <file.jsonl>");
            return;
        }
        Result result = replay(Path.of(args[0]), AntiBaritoneConfig.defaults());
        System.out.printf(Locale.ROOT, "file=%s samples=%d strikes=%d score=%.2f alertsEligible=%s%n",
                args[0], result.samples, result.strikes.size(), result.score, result.alertEligible);
        for (Strike strike : result.strikes) {
            System.out.printf(Locale.ROOT, "  tick=%d %s %.2f %s%n",
                    strike.tick, strike.family, strike.weight, strike.detail);
        }
        System.out.println("families=" + result.families);
    }

    public static Result replay(Path file, AntiBaritoneConfig config) throws IOException {
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        List<Family> families = List.of(new BlockAimFamily(), new PlacementAimFamily(),
                new TraversePitchFamily(), new PitchLockFamily(), new PitchLevelingFamily(),
                new HeadingGridFamily(), new RotationNoiseFamily(), new PathAimFamily());
        Session session = new Session(UUID.nameUUIDFromBytes(file.toString().getBytes(StandardCharsets.UTF_8)),
                "Replay", new Assessment(), new ArrayList<>(families));
        session.markJoined(0L);
        Result result = new Result();
        Set<String> seenStrikes = new HashSet<>();
        EvalContext context = new EvalContext();

        int pendingTick = -1;
        long pendingNano = 0L;
        int lastEvaluatedTick = -1000;
        int lagTick = -1;
        long lagNano = 0L;
        for (String line : lines) {
            if (line == null || line.isBlank()) {
                continue;
            }
            Matcher typeMatcher = TYPE.matcher(line);
            if (!typeMatcher.find()) {
                continue;
            }
            String type = typeMatcher.group(1);
            if (type.equals("meta")) {
                continue;
            }
            long nano = number(line, "n", 0L);
            int tick = (int) number(line, "tick", 0L);
            if (pendingTick >= 0 && tick != pendingTick) {
                // Keep one finished tick group of look-ahead: mineflayer (and occasionally a vanilla
                // client) sends the rotation that produced an interaction in the following tick.
                if (lagTick >= 0 && lagTick - lastEvaluatedTick >= config.evaluation().intervalTicks()) {
                    evaluate(session, context, config, result, seenStrikes, lagTick, lagNano);
                    lastEvaluatedTick = lagTick;
                }
                lagTick = pendingTick;
                lagNano = pendingNano;
                pendingNano = 0L;
            }
            if (tick != pendingTick) {
                pendingTick = tick;
            }
            pendingNano = Math.max(pendingNano, nano);
            applyLine(session, type, line, nano, tick);
            result.samples++;
        }
        if (lagTick >= 0 && lagTick - lastEvaluatedTick >= config.evaluation().intervalTicks()) {
            evaluate(session, context, config, result, seenStrikes, lagTick, lagNano);
            lastEvaluatedTick = lagTick;
        }
        if (pendingTick >= 0 && pendingTick - lastEvaluatedTick >= config.evaluation().intervalTicks()) {
            evaluate(session, context, config, result, seenStrikes, pendingTick, pendingNano);
        }

        result.score = session.assessment().score();
        for (Family family : session.families()) {
            result.families.add(family.id() + "[" + family.stats() + "]");
        }
        long now = session.rotations().head() == 0 ? 0L : pendingNano;
        long window = config.scoring().windowSeconds() * 1_000_000_000L;
        int distinct = session.assessment().pruneAndCountFamilies(now, window,
                config.scoring().supportingFamilies());
        boolean high = config.scoring().highConfidenceFamilies().stream()
                .anyMatch(family -> session.assessment().hasFamilySince(family, now, window));
        result.alertEligible = result.alertEligible || (result.score >= config.scoring().alertThreshold()
                && distinct >= config.scoring().minFamilies() && high);
        return result;
    }

    private static void applyLine(Session session, String type, String line, long nano, int tick) {
        switch (type) {
            case "rot" -> session.onRotation((float) number(line, "yaw", 0.0),
                    (float) number(line, "pitch", 0.0), nano, tick);
            case "pos" -> session.onPosition(number(line, "x", 0.0), number(line, "y", 0.0),
                    number(line, "z", 0.0), nano, tick, bool(line, "ground", true));
            case "act" -> {
                Matcher kindMatcher = KIND.matcher(line);
                if (!kindMatcher.find()) {
                    return;
                }
                ActionKind kind;
                try {
                    kind = ActionKind.valueOf(kindMatcher.group(1));
                } catch (IllegalArgumentException ignored) {
                    return;
                }
                session.setSprinting(bool(line, "sprint", false));
                session.setSneaking(bool(line, "sneak", false));
                session.onAction(kind, (int) number(line, "x", 0), (int) number(line, "y", 0),
                        (int) number(line, "z", 0), (int) number(line, "face", -1),
                        (float) number(line, "cx", 0), (float) number(line, "cy", 0),
                        (float) number(line, "cz", 0), nano, tick);
            }
            case "place" -> {
                session.addPlacement(new dev.serverdev.antibaritone.session.PlacementRecord(
                        (int) number(line, "ax", 0), (int) number(line, "ay", 0), (int) number(line, "az", 0),
                        (int) number(line, "px", 0), (int) number(line, "py", 0), (int) number(line, "pz", 0),
                        (float) number(line, "cx", 0), (float) number(line, "cy", 0), (float) number(line, "cz", 0),
                        line.contains("\"cx\""),
                        session.rotations().head() - 1L, session.positions().head() - 1L,
                        nano, tick, false));
                session.notePlaceAction(tick);
            }
            default -> {
            }
        }
    }

    private static void evaluate(Session session, EvalContext context, AntiBaritoneConfig config,
                                 Result result, Set<String> seenStrikes, int tick, long nano) {
        PlayerView view = new PlayerView("Replay", 1.62, false, false, false, false, false,
                false, false, false, false, false, 5, true, 20.0, tick);
        context.set(session, view, config, nano);
        session.feedSensitivity();
        for (Family family : session.families()) {
            family.evaluate(context);
        }
        session.assessment().decay(nano, config.scoring().decayPerSecond());
        for (Assessment.Strike strike : session.assessment().strikes()) {
            String key = strike.nano() + "|" + strike.family() + "|" + strike.detail();
            if (seenStrikes.add(key)) {
                result.strikes.add(new Strike(tick, strike.family(), strike.weight(), strike.detail()));
            }
        }
        // Mirror the live engine: an alert is possible at this exact evaluation, and it resets the
        // cooldown and halves the score.
        var decision = dev.serverdev.antibaritone.eval.AlertPolicy.evaluate(config, session.assessment(), nano);
        if (decision.alert()) {
            result.alertEligible = true;
            session.assessment().markAlert(nano);
        }
    }

    private static long number(String line, String key, long fallback) {
        Matcher matcher = Pattern.compile(NUMBER_TEMPLATE.formatted(Pattern.quote(key))).matcher(line);
        return matcher.find() ? (long) Double.parseDouble(matcher.group(1)) : fallback;
    }

    private static double number(String line, String key, double fallback) {
        Matcher matcher = Pattern.compile(NUMBER_TEMPLATE.formatted(Pattern.quote(key))).matcher(line);
        return matcher.find() ? Double.parseDouble(matcher.group(1)) : fallback;
    }

    private static boolean bool(String line, String key, boolean fallback) {
        Matcher matcher = Pattern.compile(BOOLEAN_TEMPLATE.formatted(Pattern.quote(key))).matcher(line);
        return matcher.find() ? Boolean.parseBoolean(matcher.group(1)) : fallback;
    }

    public record Strike(int tick, String family, double weight, String detail) {
    }

    public static final class Result {
        public int samples;
        public double score;
        public boolean alertEligible;
        public final List<Strike> strikes = new ArrayList<>();
        public final List<String> families = new ArrayList<>();
    }
}