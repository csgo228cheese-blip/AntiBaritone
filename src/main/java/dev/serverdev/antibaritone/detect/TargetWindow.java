package dev.serverdev.antibaritone.detect;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Bounded, time-limited set of distinct targets seen by a family.
 * Keeps insertion order and evicts the oldest entry when the capacity is exceeded.
 */
public final class TargetWindow {

    private final LinkedHashMap<String, Long> times = new LinkedHashMap<>();
    private final int capacity;

    public int capacity() {
        return capacity;
    }

    public TargetWindow(int capacity) {
        this.capacity = Math.max(1, capacity);
    }

    /** Adds a target if absent and returns the number of distinct targets still inside the TTL. */
    public int add(String key, long nowNano, long ttlNanos) {
        prune(nowNano, ttlNanos);
        times.putIfAbsent(key, nowNano);
        while (times.size() > capacity) {
            Iterator<Map.Entry<String, Long>> iterator = times.entrySet().iterator();
            iterator.next();
            iterator.remove();
        }
        return times.size();
    }

    public int size(long nowNano, long ttlNanos) {
        prune(nowNano, ttlNanos);
        return times.size();
    }

    public boolean contains(String key) {
        return times.containsKey(key);
    }

    public void clear() {
        times.clear();
    }

    private void prune(long nowNano, long ttlNanos) {
        Iterator<Map.Entry<String, Long>> iterator = times.entrySet().iterator();
        while (iterator.hasNext()) {
            if (nowNano - iterator.next().getValue() > ttlNanos) {
                iterator.remove();
            }
        }
    }
}