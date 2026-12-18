package dev.serverdev.antibaritone.record;

import dev.serverdev.antibaritone.session.ActionKind;
import dev.serverdev.antibaritone.session.PlacementRecord;
import dev.serverdev.antibaritone.session.Session;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Optional JSONL packet capture for calibration and regression replay.
 *
 * <p>Packet threads only format a line and offer it to a bounded queue; all file I/O happens on one
 * daemon writer thread. When the queue is full lines are dropped and counted, so an enabled capture
 * can never slow down or block gameplay traffic.</p>
 */
public final class Recorder {

    private static final int QUEUE_CAPACITY = 65_536;
    private static final long FLUSH_INTERVAL_NANOS = 500_000_000L;

    private sealed interface Event permits Event.Open, Event.Line, Event.Close {
        record Open(UUID uuid, Path file, long deadlineMillis) implements Event {
        }

        record Line(UUID uuid, String line) implements Event {
        }

        record Close(UUID uuid) implements Event {
        }
    }

    public record Handle(String fileName, long startedMillis, long deadlineMillis) {
    }

    private final Path directory;
    private final BlockingQueue<Event> queue = new LinkedBlockingQueue<>(QUEUE_CAPACITY);
    private final ConcurrentHashMap<UUID, Handle> handles = new ConcurrentHashMap<>();
    private final AtomicLong dropped = new AtomicLong();
    private final AtomicLong written = new AtomicLong();
    private final Thread writer;
    private volatile boolean running = true;
    private volatile int activeCount;

    public Recorder(Path directory) {
        this.directory = directory;
        this.writer = new Thread(this::writeLoop, "AntiBaritone-Recorder");
        this.writer.setDaemon(true);
    }

    public void start() {
        try {
            Files.createDirectories(directory);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot create record directory " + directory, e);
        }
        writer.start();
    }

    public void shutdown() {
        running = false;
        queue.offer(new Event.Close(null));
        try {
            writer.join(2000L);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    public boolean isRecording(UUID uuid) {
        return activeCount > 0 && handles.containsKey(uuid);
    }

    public Handle startRecording(Session session, int seconds, long nowMillis) {
        Handle existing = handles.get(session.uuid());
        if (existing != null) {
            stopRecording(session.uuid());
        }
        String fileName = sanitize(session.name()) + "-" + nowMillis + ".jsonl";
        Path file = directory.resolve(fileName);
        long deadline = nowMillis + seconds * 1000L;
        Handle handle = new Handle(fileName, nowMillis, deadline);
        handles.put(session.uuid(), handle);
        activeCount = handles.size();
        queue.offer(new Event.Open(session.uuid(), file, deadline));
        queue.offer(new Event.Line(session.uuid(),
                "{\"t\":\"meta\",\"name\":\"" + escape(session.name()) + "\",\"uuid\":\"" + session.uuid()
                        + "\",\"start\":" + nowMillis + "}"));
        return handle;
    }

    public Handle stopRecording(UUID uuid) {
        Handle removed = handles.remove(uuid);
        activeCount = handles.size();
        if (removed != null) {
            queue.offer(new Event.Close(uuid));
        }
        return removed;
    }

    public Map<UUID, Handle> active() {
        return new HashMap<>(handles);
    }

    public long dropped() {
        return dropped.get();
    }

    public long written() {
        return written.get();
    }

    // ---- packet-thread entry points ------------------------------------------------------

    public void rotation(Session session, float yaw, float pitch, long nano, int tick) {
        if (!isRecording(session.uuid())) {
            return;
        }
        StringBuilder sb = new StringBuilder(96);
        sb.append("{\"t\":\"rot\",\"n\":").append(nano)
                .append(",\"tick\":").append(tick)
                .append(",\"yaw\":").append(yaw)
                .append(",\"pitch\":").append(pitch)
                .append('}');
        offer(session.uuid(), sb.toString());
    }

    public void position(Session session, double x, double y, double z, long nano, int tick, boolean onGround) {
        if (!isRecording(session.uuid())) {
            return;
        }
        StringBuilder sb = new StringBuilder(128);
        sb.append("{\"t\":\"pos\",\"n\":").append(nano)
                .append(",\"tick\":").append(tick)
                .append(",\"x\":").append(x)
                .append(",\"y\":").append(y)
                .append(",\"z\":").append(z)
                .append(",\"ground\":").append(onGround)
                .append('}');
        offer(session.uuid(), sb.toString());
    }

    public void action(Session session, ActionKind kind, int x, int y, int z, int face,
                       float cursorX, float cursorY, float cursorZ, long nano, int tick,
                       boolean sprinting, boolean sneaking) {
        if (!isRecording(session.uuid())) {
            return;
        }
        StringBuilder sb = new StringBuilder(160);
        sb.append("{\"t\":\"act\",\"n\":").append(nano)
                .append(",\"tick\":").append(tick)
                .append(",\"kind\":\"").append(kind.name()).append('"')
                .append(",\"x\":").append(x)
                .append(",\"y\":").append(y)
                .append(",\"z\":").append(z)
                .append(",\"face\":").append(face)
                .append(",\"cx\":").append(cursorX)
                .append(",\"cy\":").append(cursorY)
                .append(",\"cz\":").append(cursorZ)
                .append(",\"sprint\":").append(sprinting)
                .append(",\"sneak\":").append(sneaking)
                .append('}');
        offer(session.uuid(), sb.toString());
    }

    public void input(Session session, int flags, long nano, int tick) {
        if (!isRecording(session.uuid())) {
            return;
        }
        StringBuilder sb = new StringBuilder(96);
        sb.append("{\"t\":\"in\",\"n\":").append(nano)
                .append(",\"tick\":").append(tick)
                .append(",\"flags\":").append(flags)
                .append(",\"keys\":\"").append(dev.serverdev.antibaritone.session.InputFlags.describe(flags))
                .append("\"}");
        offer(session.uuid(), sb.toString());
    }

    public void placement(Session session, PlacementRecord record) {
        if (!isRecording(session.uuid())) {
            return;
        }
        StringBuilder sb = new StringBuilder(160);
        sb.append("{\"t\":\"place\",\"n\":").append(record.nano())
                .append(",\"tick\":").append(record.tick())
                .append(",\"ax\":").append(record.againstX())
                .append(",\"ay\":").append(record.againstY())
                .append(",\"az\":").append(record.againstZ())
                .append(",\"px\":").append(record.placedX())
                .append(",\"py\":").append(record.placedY())
                .append(",\"pz\":").append(record.placedZ())
                .append(",\"cx\":").append(record.cursorX())
                .append(",\"cy\":").append(record.cursorY())
                .append(",\"cz\":").append(record.cursorZ())
                .append('}');
        offer(session.uuid(), sb.toString());
    }

    private void offer(UUID uuid, String line) {
        if (!queue.offer(new Event.Line(uuid, line))) {
            dropped.incrementAndGet();
        }
    }

    // ---- writer thread -------------------------------------------------------------------

    private void writeLoop() {
        Map<UUID, WriterState> open = new HashMap<>();
        long lastFlush = System.nanoTime();
        try {
            while (running) {
                Event event = queue.poll(200L, TimeUnit.MILLISECONDS);
                if (event != null) {
                    apply(open, event);
                }
                long now = System.nanoTime();
                if (now - lastFlush >= FLUSH_INTERVAL_NANOS) {
                    lastFlush = now;
                    flushAll(open);
                    closeExpired(open, System.currentTimeMillis());
                }
            }
            Event event;
            while ((event = queue.poll()) != null) {
                apply(open, event);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            for (WriterState state : open.values()) {
                close(state);
            }
            open.clear();
        }
    }

    private void apply(Map<UUID, WriterState> open, Event event) {
        if (event instanceof Event.Open openEvent) {
            closeAndRemove(open, openEvent.uuid());
            try {
                BufferedWriter writer = Files.newBufferedWriter(openEvent.file(), StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
                open.put(openEvent.uuid(), new WriterState(openEvent.file(), writer, openEvent.deadlineMillis()));
            } catch (IOException e) {
                System.err.println("[AntiBaritone] Cannot open record file " + openEvent.file() + ": " + e.getMessage());
            }
        } else if (event instanceof Event.Line lineEvent) {
            WriterState state = open.get(lineEvent.uuid());
            if (state == null) {
                return;
            }
            try {
                state.writer.write(lineEvent.line());
                state.writer.newLine();
                state.dirty = true;
                written.incrementAndGet();
            } catch (IOException e) {
                System.err.println("[AntiBaritone] Record write failed: " + e.getMessage());
                closeAndRemove(open, lineEvent.uuid());
            }
        } else if (event instanceof Event.Close closeEvent) {
            if (closeEvent.uuid() == null) {
                return;
            }
            closeAndRemove(open, closeEvent.uuid());
        }
    }

    private static void closeAndRemove(Map<UUID, WriterState> open, UUID uuid) {
        WriterState state = open.remove(uuid);
        if (state != null) {
            close(state);
        }
    }

    private static void close(WriterState state) {
        try {
            state.writer.flush();
            state.writer.close();
        } catch (IOException ignored) {
            // The capture is diagnostic only; a failed close has no gameplay effect.
        }
    }

    private static void flushAll(Map<UUID, WriterState> open) {
        for (WriterState state : open.values()) {
            if (state.dirty) {
                try {
                    state.writer.flush();
                    state.dirty = false;
                } catch (IOException ignored) {
                    // Flushed again on the next pass or on close.
                }
            }
        }
    }

    private static void closeExpired(Map<UUID, WriterState> open, long nowMillis) {
        open.entrySet().removeIf(entry -> {
            if (nowMillis > entry.getValue().deadlineMillis) {
                close(entry.getValue());
                return true;
            }
            return false;
        });
    }

    private static String sanitize(String name) {
        StringBuilder sb = new StringBuilder(name.length());
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (Character.isLetterOrDigit(c) || c == '_' || c == '-' || c == '.') {
                sb.append(c);
            }
        }
        return sb.length() == 0 ? "player" : sb.toString();
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static final class WriterState {
        final Path file;
        final BufferedWriter writer;
        final long deadlineMillis;
        boolean dirty;

        WriterState(Path file, BufferedWriter writer, long deadlineMillis) {
            this.file = file;
            this.writer = writer;
            this.deadlineMillis = deadlineMillis;
        }
    }
}