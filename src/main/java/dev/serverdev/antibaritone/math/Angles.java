package dev.serverdev.antibaritone.math;

/**
 * Pure geometry helpers shared by every detector. Angles are in degrees and follow the vanilla
 * convention: yaw 0 looks towards +Z, yaw 90 looks towards -X, positive pitch looks down.
 */
public final class Angles {

    public static final float PITCH_LIMIT = 90.0F;

    private Angles() {
    }

    /** Wraps an angle into [-180, 180). */
    public static double wrap(double angle) {
        double wrapped = angle % 360.0;
        if (wrapped >= 180.0) {
            wrapped -= 360.0;
        } else if (wrapped < -180.0) {
            wrapped += 360.0;
        }
        return wrapped;
    }

    /** Shortest signed difference {@code to - from}, in [-180, 180). */
    public static double delta(double from, double to) {
        return wrap(to - from);
    }

    public static double absDelta(double from, double to) {
        return Math.abs(delta(from, to));
    }

    /** Vanilla look vector for the given yaw/pitch. */
    public static double[] lookVector(double yawDeg, double pitchDeg) {
        double yaw = Math.toRadians(yawDeg);
        double pitch = Math.toRadians(pitchDeg);
        double cosPitch = Math.cos(pitch);
        return new double[]{-Math.sin(yaw) * cosPitch, -Math.sin(pitch), Math.cos(yaw) * cosPitch};
    }

    /** Yaw that points from {@code eye} to {@code target}. */
    public static double yawTo(double eyeX, double eyeZ, double targetX, double targetZ) {
        return Math.toDegrees(Math.atan2(-(targetX - eyeX), targetZ - eyeZ));
    }

    /** Pitch that points from {@code eye} to {@code target}. */
    public static double pitchTo(double eyeY, double targetY, double horizontalDistance) {
        return Math.toDegrees(Math.atan2(-(targetY - eyeY), horizontalDistance));
    }

    public static double horizontalDistance(double x1, double z1, double x2, double z2) {
        double dx = x2 - x1;
        double dz = z2 - z1;
        return Math.sqrt(dx * dx + dz * dz);
    }

    public static double distance(double x1, double y1, double z1, double x2, double y2, double z2) {
        double dx = x2 - x1;
        double dy = y2 - y1;
        double dz = z2 - z1;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** Angular error between the actual rotation and the rotation that points at the target. */
    public static double angularError(double yaw, double pitch, double expectedYaw, double expectedPitch) {
        double dYaw = absDelta(expectedYaw, yaw);
        double dPitch = Math.abs(pitch - expectedPitch);
        return Math.hypot(dYaw, dPitch);
    }

    /** Squared distance from a point to a ray (origin, unit direction). */
    public static double rayPointDistanceSq(double ox, double oy, double oz,
                                            double dx, double dy, double dz,
                                            double px, double py, double pz) {
        double vx = px - ox;
        double vy = py - oy;
        double vz = pz - oz;
        double t = vx * dx + vy * dy + vz * dz;
        if (t < 0.0) {
            return vx * vx + vy * vy + vz * vz;
        }
        double cx = vx - t * dx;
        double cy = vy - t * dy;
        double cz = vz - t * dz;
        return cx * cx + cy * cy + cz * cz;
    }

    public static double clamp(double value, double min, double max) {
        return value < min ? min : Math.min(value, max);
    }
}