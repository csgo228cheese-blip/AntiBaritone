package dev.serverdev.antibaritone.session;

/** Bit layout of the client input state carried by {@code ServerboundPlayerInputPacket}. */
public final class InputFlags {

    public static final int FORWARD = 1;
    public static final int BACKWARD = 1 << 1;
    public static final int LEFT = 1 << 2;
    public static final int RIGHT = 1 << 3;
    public static final int JUMP = 1 << 4;
    public static final int SHIFT = 1 << 5;
    public static final int SPRINT = 1 << 6;

    private InputFlags() {
    }

    public static int of(boolean forward, boolean backward, boolean left, boolean right,
                         boolean jump, boolean shift, boolean sprint) {
        int flags = 0;
        if (forward) {
            flags |= FORWARD;
        }
        if (backward) {
            flags |= BACKWARD;
        }
        if (left) {
            flags |= LEFT;
        }
        if (right) {
            flags |= RIGHT;
        }
        if (jump) {
            flags |= JUMP;
        }
        if (shift) {
            flags |= SHIFT;
        }
        if (sprint) {
            flags |= SPRINT;
        }
        return flags;
    }

    public static boolean has(int flags, int mask) {
        return (flags & mask) == mask;
    }

    public static String describe(int flags) {
        StringBuilder sb = new StringBuilder(7);
        sb.append(has(flags, FORWARD) ? 'W' : '-');
        sb.append(has(flags, BACKWARD) ? 'S' : '-');
        sb.append(has(flags, LEFT) ? 'A' : '-');
        sb.append(has(flags, RIGHT) ? 'D' : '-');
        sb.append(has(flags, JUMP) ? 'J' : '-');
        sb.append(has(flags, SHIFT) ? 'N' : '-');
        sb.append(has(flags, SPRINT) ? 'R' : '-');
        return sb.toString();
    }
}