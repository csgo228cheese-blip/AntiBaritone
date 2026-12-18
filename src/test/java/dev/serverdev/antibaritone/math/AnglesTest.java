package dev.serverdev.antibaritone.math;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnglesTest {

    @Test
    void wrapMapsIntoHalfOpenRange() {
        assertEquals(170.0, Angles.wrap(170.0), 1e-9);
        assertEquals(-170.0, Angles.wrap(190.0), 1e-9);
        assertEquals(-180.0, Angles.wrap(180.0), 1e-9);
        assertEquals(0.0, Angles.wrap(360.0), 1e-9);
        assertEquals(-90.0, Angles.wrap(270.0), 1e-9);
    }

    @Test
    void deltaTakesShortestPathAcrossTheSeam() {
        assertEquals(10.0, Angles.delta(175.0, -175.0), 1e-9);
        assertEquals(-10.0, Angles.delta(-175.0, 175.0), 1e-9);
        assertEquals(5.0, Angles.delta(10.0, 15.0), 1e-9);
        assertEquals(180.0, Math.abs(Angles.delta(0.0, 180.0)), 1e-9);
    }

    @Test
    void lookVectorMatchesVanillaAxes() {
        double[] north = Angles.lookVector(0.0, 0.0);
        assertEquals(0.0, north[0], 1e-9);
        assertEquals(0.0, north[1], 1e-9);
        assertEquals(1.0, north[2], 1e-9);

        double[] west = Angles.lookVector(90.0, 0.0);
        assertEquals(-1.0, west[0], 1e-9);
        assertEquals(0.0, west[1], 1e-9);
        assertEquals(0.0, west[2], 1e-9);

        double[] down = Angles.lookVector(0.0, 90.0);
        assertEquals(0.0, down[0], 1e-9);
        assertEquals(-1.0, down[1], 1e-9);
        assertEquals(0.0, down[2], 1e-9);
    }

    @Test
    void yawAndPitchPointAtTheTarget() {
        // Eye above and behind a block: the target is to the north (-Z) and below.
        double eyeX = 0.5;
        double eyeY = 1.62;
        double eyeZ = 0.5;
        double targetX = 0.5;
        double targetY = 0.5;
        double targetZ = 4.5;
        double yaw = Angles.yawTo(eyeX, eyeZ, targetX, targetZ);
        double pitch = Angles.pitchTo(eyeY, targetY, Angles.horizontalDistance(eyeX, eyeZ, targetX, targetZ));
        assertEquals(0.0, yaw, 1e-9);
        assertEquals(Math.toDegrees(Math.atan2(1.12, 4.0)), pitch, 1e-9);
        assertTrue(pitch > 0.0);
    }

    @Test
    void yawWrapsAcrossTheSeamWhenTargetIsBehind() {
        double yaw = Angles.yawTo(0.0, 0.0, 0.0, -1.0);
        assertEquals(180.0, Math.abs(yaw), 1e-9);
    }

    @Test
    void rayPointDistanceMeasuresPerpendicularOffset() {
        // Ray along +Z from the origin; point 0.5 to the side at z = 3.
        double distanceSq = Angles.rayPointDistanceSq(0, 0, 0, 0, 0, 1, 0.5, 0, 3);
        assertEquals(0.25, distanceSq, 1e-9);
        // Point behind the origin falls back to its distance to the origin.
        double behind = Angles.rayPointDistanceSq(0, 0, 0, 0, 0, 1, 0, 0, -2);
        assertEquals(4.0, behind, 1e-9);
    }
}