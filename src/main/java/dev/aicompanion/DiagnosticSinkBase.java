package dev.aicompanion;

import com.google.gson.Gson;
import com.google.gson.JsonObject;

import java.time.Clock;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/** Shared row building, masking and counters of a diagnostic sink; a sink only decides where the finished line goes. */
abstract class DiagnosticSinkBase implements DiagnosticSink {
    static final long MAX_FILE_BYTES = 8L * 1024 * 1024;
    static final int RETAINED_FILES = 4;
    private static final Gson JSON = new Gson();
    private final Clock clock;
    private final String session = UUID.randomUUID().toString();
    private final AtomicLong ids = new AtomicLong();
    private final AtomicLong events = new AtomicLong();
    private final AtomicBoolean announced = new AtomicBoolean();
    protected final SecretRedactor redactor = new SecretRedactor();
    private volatile boolean enabled = true;

    DiagnosticSinkBase(Clock clock) { this.clock = clock; }

    @Override public void configure(boolean active, String... secrets) {
        enabled = active;
        redactor.remember(secrets);
        if (active && announced.compareAndSet(false, true)) event("", "session_started", "schema", 1,
                "scope", "observable_dialogue_actions_and_game_state", "maxFileBytes", MAX_FILE_BYTES, "retainedFiles", RETAINED_FILES);
    }

    @Override public boolean enabled() { return enabled; }

    @Override public String newTrace() { return session.substring(0, 8) + "-" + ids.incrementAndGet(); }

    @Override public void event(String trace, String event, Object... fields) {
        if (!enabled) return;
        try {
            JsonObject row = new JsonObject();
            row.addProperty("time", clock.instant().toString());
            row.addProperty("session", session);
            row.addProperty("sequence", events.incrementAndGet());
            row.addProperty("trace", redactor.mask(trace == null ? "" : trace));
            row.addProperty("event", event);
            row.addProperty("thread", Thread.currentThread().getName());
            for (int i = 0; i + 1 < fields.length; i += 2) {
                Object value = fields[i + 1];
                String key = String.valueOf(fields[i]);
                if (value instanceof Boolean flag) row.addProperty(key, flag);
                else if (value instanceof Number number) row.addProperty(key, number);
                else row.addProperty(key, redactor.mask(String.valueOf(value)));
            }
            append(JSON.toJson(row));
        } catch (RuntimeException ignored) {
            // Diagnostics must never fail a conversation or change game behavior.
        }
    }

    @Override public void say(String trace, String event, String text, Object... fields) {
        if (!enabled) return;
        Object[] all = java.util.Arrays.copyOf(fields, fields.length + 2);
        all[fields.length] = "line";
        all[fields.length + 1] = text;
        event(trace, event, all);
        // INFO, not DEBUG: these are the decisions the player has to read in latest.log, and its file keeps INFO and above.
        AICompanionMod.LOGGER.info("[{}] {}", event, redactor.mask(text));
    }

    @Override public void failure(String trace, String stage, Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null && cause.getCause() != cause) cause = cause.getCause();
        event(trace, "error", "stage", stage, "type", cause.getClass().getSimpleName(), "message", cause.getMessage(),
                "frames", java.util.Arrays.stream(cause.getStackTrace()).filter(frame -> frame.getClassName().startsWith("dev.aicompanion"))
                        .limit(8).toList());
    }

    @Override public void flush() { }

    protected abstract void append(String line);
}
