package dev.aicompanion;

import net.neoforged.fml.loading.FMLPaths;

import java.time.Clock;
import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Static bootstrap facade of the local diagnostics journal. All mutable state lives in the installed {@link DiagnosticSink};
 * the default file sink writes to {@code logs/aicompanion} and tests can install an in-memory or temporary-directory sink.
 * Local observable events only: never record model reasoning, HTTP bodies or credentials.
 */
public final class CompanionDiagnostics {
    private static final int WRITER_QUEUE = 2048;
    private static volatile DiagnosticSink sink;

    private CompanionDiagnostics() { }

    /** Replaces the journal destination and returns the previous one; flushes the previous sink first. */
    public static DiagnosticSink install(DiagnosticSink replacement) {
        Objects.requireNonNull(replacement, "replacement");
        DiagnosticSink previous = current();
        if (previous != replacement) previous.flush();
        sink = replacement;
        return previous;
    }

    private static DiagnosticSink current() {
        DiagnosticSink active = sink;
        if (active != null) return active;
        synchronized (CompanionDiagnostics.class) {
            if (sink == null) {
                // Resolve the game directory on first write: settings-menu checks create the sink before the loader knows it.
                sink = new FileDiagnosticSink(
                        () -> FMLPaths.GAMEDIR.get().resolve("logs").resolve(AICompanionMod.MOD_ID),
                        newWriter(), Clock.systemUTC());
            }
            return sink;
        }
    }

    private static ThreadPoolExecutor newWriter() {
        return new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(WRITER_QUEUE), runnable -> {
            Thread thread = new Thread(runnable, "AI Companion diagnostics");
            thread.setDaemon(true);
            return thread;
        });
    }

    /** Reads the switch and keys from the current settings; settings screens call it right after a change. */
    public static void configureFromSettings() {
        configure(OpenRouterConfig.DIAGNOSTICS.get(), OpenRouterConfig.API_KEY.get(),
                OpenRouterConfig.INWORLD_API_KEY.get(), OpenRouterConfig.ELEVENLABS_API_KEY.get());
    }

    public static void configure(boolean active, String... secrets) { current().configure(active, secrets); }

    public static String newTrace() { return current().newTrace(); }

    public static boolean enabled() { return current().enabled(); }

    public static void event(String trace, String event, Object... fields) { current().event(trace, event, fields); }

    public static void say(String trace, String event, String text, Object... fields) { current().say(trace, event, text, fields); }

    public static void failure(String trace, String stage, Throwable error) { current().failure(trace, stage, error); }

    public static void flush() { current().flush(); }
}
