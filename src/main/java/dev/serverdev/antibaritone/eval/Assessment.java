package dev.serverdev.antibaritone.eval;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Evidence accumulated for one player.
 *
 * <p>Every detector contributes weighted strikes. Scoring is deliberately conservative: a strike is
 * only produced when a detector's own complete condition is met (never per packet), the score decays
 * linearly, strikes outside the scoring window stop counting, and the engine additionally requires a
 * minimum number of independent detector families before it reports anything.</p>
 */
public final class Assessment {

    public record Strike(String family, double weight, long nano, String detail) {
    }

    private final ArrayDeque<Strike> strikes = new ArrayDeque<>();
    private double score;
    private double peakScore;
    private long lastDecayNano;
    private long lastAlertNano;
    private int alerts;

    public void addStrike(String family, double weight, long nano, String detail) {
        strikes.addLast(new Strike(family, weight, nano, detail));
        score = Math.min(1000.0, score + weight);
        peakScore = Math.max(peakScore, score);
        if (lastDecayNano == 0L) {
            lastDecayNano = nano;
        }
    }

    public void decay(long nowNano, double perSecond) {
        if (lastDecayNano == 0L) {
            lastDecayNano = nowNano;
            return;
        }
        long elapsed = nowNano - lastDecayNano;
        if (elapsed <= 0L) {
            return;
        }
        lastDecayNano = nowNano;
        if (perSecond > 0.0) {
            score = Math.max(0.0, score - perSecond * (elapsed / 1_000_000_000.0));
        }
    }

    public double score() {
        return score;
    }

    public double peakScore() {
        return peakScore;
    }

    public int alerts() {
        return alerts;
    }

    public long lastAlertNano() {
        return lastAlertNano;
    }

    public void markAlert(long nowNano) {
        alerts++;
        lastAlertNano = nowNano;
        score = Math.max(0.0, score * 0.5);
    }

    /** Removes strikes older than {@code windowNanos} and counts the distinct families left. */
    public int pruneAndCountFamilies(long nowNano, long windowNanos) {
        return pruneAndCountFamilies(nowNano, windowNanos, java.util.List.of());
    }

    /**
     * Removes strikes older than {@code windowNanos} and counts the distinct families left, ignoring
     * the listed supporting-only families.
     */
    public int pruneAndCountFamilies(long nowNano, long windowNanos, java.util.Collection<String> excluded) {
        Map<String, Strike> newest = new HashMap<>();
        Iterator<Strike> iterator = strikes.iterator();
        while (iterator.hasNext()) {
            Strike strike = iterator.next();
            if (nowNano - strike.nano() > windowNanos) {
                iterator.remove();
                continue;
            }
            if (excluded != null && excluded.contains(strike.family())) {
                continue;
            }
            Strike previous = newest.get(strike.family());
            if (previous == null || previous.nano() < strike.nano()) {
                newest.put(strike.family(), strike);
            }
        }
        return newest.size();
    }

    public Map<String, Strike> newestByFamily(long nowNano, long windowNanos) {
        Map<String, Strike> newest = new HashMap<>();
        for (Strike strike : strikes) {
            if (nowNano - strike.nano() > windowNanos) {
                continue;
            }
            Strike previous = newest.get(strike.family());
            if (previous == null || previous.nano() < strike.nano()) {
                newest.put(strike.family(), strike);
            }
        }
        return newest;
    }

    public boolean hasFamilySince(String family, long nowNano, long windowNanos) {
        for (Strike strike : strikes) {
            if (strike.family().equals(family) && nowNano - strike.nano() <= windowNanos) {
                return true;
            }
        }
        return false;
    }

    public int strikeCount() {
        return strikes.size();
    }

    public Strike lastStrike() {
        return strikes.peekLast();
    }

    /** Immutable snapshot in insertion order (oldest first). */
    public java.util.List<Strike> strikes() {
        return java.util.List.copyOf(strikes);
    }

    public void reset() {
        strikes.clear();
        score = 0.0;
        peakScore = 0.0;
        lastDecayNano = 0L;
        lastAlertNano = 0L;
        alerts = 0;
    }
}