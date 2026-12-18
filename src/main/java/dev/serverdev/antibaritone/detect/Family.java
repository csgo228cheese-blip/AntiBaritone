package dev.serverdev.antibaritone.detect;

import dev.serverdev.antibaritone.config.AntiBaritoneConfig;

/** One independent detection family. Implementations keep per-session state and are main-thread only. */
public interface Family {

    String id();

    boolean enabled(AntiBaritoneConfig config);

    double weight(AntiBaritoneConfig config);

    void evaluate(EvalContext ctx);

    /** Creates a fresh stateful instance for one player session. */ 
    Family newInstance();

    default void reset() {
    }

    default String stats() {
        return "-";
    }
}