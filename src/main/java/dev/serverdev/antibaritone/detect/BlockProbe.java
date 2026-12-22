package dev.serverdev.antibaritone.detect;

/**
 * Read-only probe of the world around a player, used by movement families to tell collision-forced
 * movement apart from free movement. Implemented by the evaluation engine on the main thread; unit
 * tests supply their own predicate. The default probe reports empty space.
 */
@FunctionalInterface
public interface BlockProbe {

    BlockProbe NONE = (x, y, z) -> false;

    boolean solid(int x, int y, int z);
}
