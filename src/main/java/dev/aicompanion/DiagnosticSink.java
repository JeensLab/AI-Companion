package dev.aicompanion;

/** Destination of the local observable events: the file journal in the game or an in-memory collector in tests. */
public interface DiagnosticSink {
    /** Applies the diagnostics switch and registers current secret values for masking. */
    void configure(boolean active, String... secrets);

    boolean enabled();

    String newTrace();

    void event(String trace, String event, Object... fields);

    /** The same event, also written as a readable line with the event name and its masked text. */
    void say(String trace, String event, String text, Object... fields);

    void failure(String trace, String stage, Throwable error);

    /** Waits until the rows already accepted have been written. */
    void flush();
}
