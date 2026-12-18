package dev.serverdev.antibaritone.session;

import java.util.Collection;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Live sessions by player UUID. Written on the main thread, read from packet threads. */
public final class SessionRegistry {

    private final ConcurrentHashMap<UUID, Session> sessions = new ConcurrentHashMap<>();

    public Session get(UUID uuid) {
        return uuid == null ? null : sessions.get(uuid);
    }

    public Session put(Session session) {
        return sessions.put(session.uuid(), session);
    }

    public Session remove(UUID uuid) {
        return sessions.remove(uuid);
    }

    public Collection<Session> all() {
        return sessions.values();
    }

    public int size() {
        return sessions.size();
    }

    public void clear() {
        sessions.clear();
    }
}