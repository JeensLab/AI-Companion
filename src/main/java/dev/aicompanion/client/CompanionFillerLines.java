package dev.aicompanion.client;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.IntPredicate;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;

/**
 * Ticket 40 (MYQLX): the short lines he fills a slow answer of the model with, never the one last heard again; their audio, made ahead
 * once per voice, one line at a time, and not made again after a failure till the settings change; and the right to start one only
 * while its request is still waited for. No Minecraft classes here: the server's GameTest checks it.
 */
public final class CompanionFillerLines {
    public static final List<String> LINES = List.of("Хм.", "Так…", "Щас…", "Ага…");
    /** How long after a failure the lines are tried again though nothing in the settings changed (a voice installed meanwhile). */
    public static final long RETRY_MS = 600_000;
    private int last = -1;
    private final Map<String, CompletableFuture<byte[]>> audio = new HashMap<>();
    private final LongSupplier clock;
    private final BiConsumer<String, String> report;
    private String settings, failedSettings;
    private long failedAt;

    public CompanionFillerLines() { this(System::currentTimeMillis, (reason, error) -> { }); }

    /** {@code report} gets the reason and the class name of an error of a line, for the journal. */
    public CompanionFillerLines(LongSupplier millis, BiConsumer<String, String> report) { this.clock = millis; this.report = report; }

    /** The index in {@link #LINES} of a ready line other than the last one said, at random; -1 when there is none. */
    public int next(RandomGenerator random, IntPredicate ready) {
        int count = 0;
        for (int i = 0; i < LINES.size(); i++) if (i != last && ready.test(i)) count++;
        if (count == 0) return -1;
        int pick = random.nextInt(count);
        for (int i = 0; i < LINES.size(); i++) if (i != last && ready.test(i) && pick-- == 0) return last = i;
        throw new IllegalStateException("Unreachable");
    }

    /**
     * Orders the synthesis of the lines of {@code voice} that have none yet, one at a time: the next only after the previous one is
     * ready, so a system voice with one thread is never queued behind four lines at once, and a failure stops the rest. After a
     * failure (a wrong key, a quota, no network, no voice installed) nothing is ordered again until {@code settings} changed (a voice,
     * a provider, a key: a hash of them, never the text) or {@link #RETRY_MS} passed, so a message of the player costs at most one
     * request that is known to fail, not four. A synthesis that fails to even start, as a key Inworld cannot put in a header does, is
     * a failure like any other and never reaches the player's message. Only the class names of errors are reported, never their text,
     * which may hold the key. A line still being made when the settings change is kept if it comes, but it neither goes on with the
     * lines of the former settings nor touches the pause of the new ones. {@code settingsNow} is asked before each further line: null
     * (the filler or the voice is off) or other settings order nothing, even when the player wrote nothing since he changed them.
     */
    public synchronized void prepare(String voice, String settings, Supplier<String> settingsNow, Function<String, CompletableFuture<byte[]>> synthesize) {
        this.settings = settings;
        if (failedSettings != null) {
            if (failedSettings.equals(settings) && clock.getAsLong() - failedAt < RETRY_MS) return;
            failedSettings = null;
        }
        order(voice, settings, settingsNow, synthesize);
    }

    /** The next line of {@code voice} that has no audio, unless one of them is being made. */
    private void order(String voice, String settings, Supplier<String> settingsNow, Function<String, CompletableFuture<byte[]>> synthesize) {
        for (String line : LINES) if (audio.containsKey(voice + line) && !audio.get(voice + line).isDone()) return;
        for (String line : LINES) {
            if (audio.containsKey(voice + line)) continue;
            CompletableFuture<byte[]> made;
            try { made = synthesize.apply(line); }
            catch (RuntimeException error) { failed(settings, "synthesis_not_started", error); return; }
            audio.put(voice + line, made);
            made.whenComplete((wav, error) -> {
                synchronized (this) {
                    if (error != null) { if (audio.remove(voice + line, made)) failed(settings, "synthesis_failed", error); }
                    else if (settings.equals(this.settings) && failedSettings == null && settings.equals(settingsNow.get())) order(voice, settings, settingsNow, synthesize);
                }
            });
            return;
        }
    }

    /** A line that made trouble: it is not ready, nothing is ordered anew before the settings change or the pause passes. */
    private void failed(String forSettings, String reason, Throwable error) {
        if (forSettings.equals(settings)) {
            failedSettings = forSettings;
            failedAt = clock.getAsLong();
        }
        Throwable cause = error instanceof java.util.concurrent.CompletionException && error.getCause() != null ? error.getCause() : error;
        report.accept(reason, cause.getClass().getSimpleName());
    }

    /** Where the sound of a line goes; {@code mayStart} is asked right before it starts, false drops it. */
    public interface Player { CompletableFuture<Void> play(String line, byte[] wav, BooleanSupplier mayStart); }

    /**
     * What decides, now and again right before the sound starts, whether this filler is still wanted: its request is still waited for
     * and the switch is on; the voice chosen now; he is speaking (a warning that started meanwhile included).
     */
    public record Wanted(BooleanSupplier request, Supplier<String> voiceNow, BooleanSupplier speaking) { }

    /**
     * Starts a ready line of {@code voice}, which was the voice when the request was asked. Null when nothing starts: the filler is not
     * wanted, the voice changed or was turned off meanwhile, or no line is ready. The same is asked again where the sound starts, for
     * decoding takes a moment in which the player may say «стоп», turn the switch or the voice off, or a warning may start.
     */
    public synchronized CompletableFuture<Void> say(String voice, Wanted wanted, RandomGenerator random, Player player) {
        BooleanSupplier mayStart = () -> wanted.request().getAsBoolean() && voice.equals(wanted.voiceNow().get()) && !wanted.speaking().getAsBoolean();
        if (!mayStart.getAsBoolean()) return null;
        int index = next(random, i -> {
            var made = audio.get(voice + LINES.get(i));
            return made != null && made.isDone() && !made.isCompletedExceptionally();
        });
        if (index < 0) return null;
        String key = voice + LINES.get(index), asked = settings;
        var made = audio.get(key);
        // A sound that was made but cannot be decoded or played is not ready for ever: it goes, and it is no reason to order at once.
        return player.play(LINES.get(index), made.join(), mayStart).whenComplete((done, error) -> {
            if (error != null) synchronized (this) { if (audio.remove(key, made)) failed(asked, "playback_failed", error); }
        });
    }
}
