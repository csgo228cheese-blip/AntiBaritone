package dev.serverdev.antibaritone.detect;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TargetWindowTest {

    private static final long SECOND = 1_000_000_000L;

    @Test
    void countsDistinctTargetsAndExpiresThem() {
        TargetWindow window = new TargetWindow(8);
        assertEquals(1, window.add("a", 0L, 5 * SECOND));
        assertEquals(1, window.add("a", SECOND, 5 * SECOND));
        assertEquals(2, window.add("b", SECOND, 5 * SECOND));
        assertEquals(2, window.size(4 * SECOND, 5 * SECOND));
        assertTrue(window.contains("a"));
        assertEquals(0, window.size(7 * SECOND, 5 * SECOND));
        assertFalse(window.contains("a"));
        assertFalse(window.contains("c"));
    }

    @Test
    void evictsOldestBeyondCapacity() {
        TargetWindow window = new TargetWindow(2);
        window.add("a", 0L, 100 * SECOND);
        window.add("b", 0L, 100 * SECOND);
        window.add("c", 0L, 100 * SECOND);
        assertEquals(2, window.size(0L, 100 * SECOND));
        assertFalse(window.contains("a"));
        assertTrue(window.contains("b"));
        assertTrue(window.contains("c"));
    }
}