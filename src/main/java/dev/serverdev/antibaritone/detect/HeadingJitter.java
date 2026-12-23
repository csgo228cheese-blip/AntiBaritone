package dev.serverdev.antibaritone.detect;

import dev.serverdev.antibaritone.math.Angles;

/**
 * Small helper shared by the movement families. It measures the high-frequency steering jitter of
 * the velocity heading: the standard deviation of per-tick heading changes, how often the change
 * reverses sign, and the lag-1 autocorrelation of the acceleration (second difference).
 *
 * <p>Baritone re-aims its movement input every tick from discrete keyboard combinations relative to
 * the current yaw, so the resulting velocity heading wobbles by a few tenths of a degree with a
 * white-noise shape (negative acceleration autocorrelation). A human holding movement keys keeps a
 * constant heading; a human steering the mouse changes the heading smoothly, which gives many more
 * sign reversals only for an actual oscillation and a positive acceleration autocorrelation.</p>
 */
public final class HeadingJitter {

    private static final double DELTA_EPSILON = 0.01;

    private double[] deltas = new double[0];
    private double[] accelerations = new double[0];

    /**
     * Checks the ring of headings for micro-jitter.
     *
     * @param headings   ring buffer of headings in degrees, oldest overwritten first
     * @param capacity   ring capacity (= number of samples in a full window)
     * @param cursor     next write position (the newest sample is at {@code cursor - 1})
     * @param count      number of valid samples in the ring (must equal capacity for a full window)
     * @return {@code true} when the window shows white-noise heading micro-jitter
     */
    public boolean matches(double[] headings, int capacity, int cursor, int count,
                           double minDeltaSdDeg, double maxAccelLag1, int minReversals) {
        if (count < 8 || capacity < 8) {
            return false;
        }
        if (deltas.length < count) {
            deltas = new double[count];
            accelerations = new double[count];
        }
        int start = ((cursor - count) % capacity + capacity) % capacity;
        int deltaCount = count - 1;
        double deltaSum = 0.0;
        for (int i = 0; i < deltaCount; i++) {
            double from = headings[(start + i) % capacity];
            double to = headings[(start + i + 1) % capacity];
            double delta = Angles.delta(from, to);
            deltas[i] = delta;
            deltaSum += delta;
        }
        double deltaMean = deltaSum / deltaCount;
        double deltaVariance = 0.0;
        for (int i = 0; i < deltaCount; i++) {
            double diff = deltas[i] - deltaMean;
            deltaVariance += diff * diff;
        }
        deltaVariance /= deltaCount;
        if (Math.sqrt(deltaVariance) < minDeltaSdDeg) {
            return false;
        }

        int reversals = 0;
        int lastSign = 0;
        for (int i = 0; i < deltaCount; i++) {
            double delta = deltas[i];
            if (Math.abs(delta) <= DELTA_EPSILON) {
                continue;
            }
            int sign = delta > 0.0 ? 1 : -1;
            if (lastSign != 0 && sign != lastSign) {
                reversals++;
            }
            lastSign = sign;
        }
        if (reversals < minReversals) {
            return false;
        }

        int accelCount = deltaCount - 1;
        if (accelCount < 4) {
            return false;
        }
        double accelSum = 0.0;
        for (int i = 0; i < accelCount; i++) {
            double acceleration = deltas[i + 1] - deltas[i];
            accelerations[i] = acceleration;
            accelSum += acceleration;
        }
        double accelMean = accelSum / accelCount;
        double accelVariance = 0.0;
        double covariance = 0.0;
        for (int i = 0; i < accelCount; i++) {
            double diff = accelerations[i] - accelMean;
            accelVariance += diff * diff;
            if (i + 1 < accelCount) {
                covariance += diff * (accelerations[i + 1] - accelMean);
            }
        }
        accelVariance /= accelCount;
        if (accelVariance < 1.0E-9) {
            return false;
        }
        covariance /= (accelCount - 1);
        return covariance / accelVariance <= maxAccelLag1;
    }
}
