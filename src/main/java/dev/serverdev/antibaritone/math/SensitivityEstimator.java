package dev.serverdev.antibaritone.math;

import java.util.Arrays;

/**
 * Estimates the angular size of one mouse pixel ("sensitivity step") from observed rotation deltas.
 *
 * <p>Both the vanilla client and Baritone's mouse emulation quantise every look change to
 * {@code delta * (sensitivity * 0.6 + 0.2)^3 * 8 * 0.15} degrees, so a player's per-tick rotation
 * deltas are integer multiples of that step. The smallest recurring positive delta is a good estimate.
 * A detector that compares an aim against a canonical point must use a tolerance derived from this step:
 * the residual of a quantised aim is at most half a step.</p>
 *
 * <p>This class is not thread-safe; it is owned by one session and only touched on the main thread.</p>
 */
public final class SensitivityEstimator {

    private static final int CAPACITY = 256;
    private static final double MIN_STEP = 0.0005;
    private static final double MAX_STEP = 1.5;

    private final double[] smallest = new double[8];
    private int filled;
    private long samples;

    public SensitivityEstimator() {
        Arrays.fill(smallest, Double.MAX_VALUE);
    }

    /** Records one absolute rotation delta in degrees. Zero and suspiciously tiny deltas are ignored. */
    public void sample(double absDelta) {
        if (!(absDelta > MIN_STEP) || absDelta > 45.0 || Double.isNaN(absDelta)) {
            return;
        }
        samples++;
        // Keep the eight smallest deltas seen; the median of them approximates one pixel step
        // without being thrown off by the occasional half-step float residue.
        for (int i = 0; i < smallest.length; i++) {
            if (absDelta < smallest[i]) {
                System.arraycopy(smallest, i, smallest, i + 1, smallest.length - i - 1);
                smallest[i] = absDelta;
                break;
            }
        }
        if (filled < smallest.length) {
            filled++;
        }
    }

    public long samples() {
        return samples;
    }

    /**
     * Estimated sensitivity step in degrees, or {@code fallback} while there is not enough data.
     * The result is clamped to a sane range and rounded up slightly to avoid underestimating
     * half-step residuals.
     */
    public double step(double fallback) {
        if (samples < 40 || filled == 0) {
            return fallback;
        }
        double[] copy = Arrays.copyOf(smallest, filled);
        Arrays.sort(copy);
        double median = copy[copy.length / 2];
        return Angles.clamp(median, MIN_STEP, MAX_STEP);
    }

    public void reset() {
        Arrays.fill(smallest, Double.MAX_VALUE);
        filled = 0;
        samples = 0;
    }
}