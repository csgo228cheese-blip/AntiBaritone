package dev.serverdev.antibaritone.math;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SensitivityEstimatorTest {

    @Test
    void returnsFallbackUntilEnoughSamples() {
        SensitivityEstimator estimator = new SensitivityEstimator();
        for (int i = 0; i < 10; i++) {
            estimator.sample(0.15);
        }
        assertEquals(0.15, estimator.step(0.15), 1e-9);
        assertEquals(10, estimator.samples());
    }

    @Test
    void estimatesStepFromMultiples() {
        SensitivityEstimator estimator = new SensitivityEstimator();
        double step = 0.6144;
        int[] pixels = {1, 2, 3, 5, 8, 13, 21, 34};
        for (int round = 0; round < 20; round++) {
            for (int p : pixels) {
                estimator.sample(p * step);
            }
        }
        double estimated = estimator.step(0.15);
        assertEquals(step, estimated, 0.001);
    }

    @Test
    void ignoresZeroAndHugeJumps() {
        SensitivityEstimator estimator = new SensitivityEstimator();
        for (int i = 0; i < 100; i++) {
            estimator.sample(0.0);
            estimator.sample(120.0);
            estimator.sample(Double.NaN);
        }
        assertEquals(0, estimator.samples());
        assertEquals(0.15, estimator.step(0.15), 1e-9);
    }

    @Test
    void clampedToSaneRange() {
        SensitivityEstimator estimator = new SensitivityEstimator();
        for (int i = 0; i < 100; i++) {
            estimator.sample(0.001);
        }
        double step = estimator.step(0.15);
        assertTrue(step >= 0.0005 && step <= 1.5);
    }
}