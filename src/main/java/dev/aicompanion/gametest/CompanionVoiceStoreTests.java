package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionShoutAudio;
import dev.aicompanion.client.CompanionVoiceStore;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/** Ticket 392: a ready line of a paid voice is paid once and kept on disk. A temp folder and a fake synthesizer, no provider. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionVoiceStoreTests {
    private static final long AGE = 1000;

    private static final ExecutorService WRITER = Executors.newSingleThreadExecutor();

    private static CompanionVoiceStore store(Path folder, LongSupplier clock, long maxBytes, long maxAge) {
        return new CompanionVoiceStore(folder, clock, maxBytes, maxAge, WRITER);
    }

    /** The line, once its write is over too. */
    private static byte[] ask(CompanionVoiceStore store, String key, Supplier<CompletableFuture<byte[]>> voice) {
        byte[] wav = store.get(key, voice).join();
        flush();
        return wav;
    }

    private static void flush() {
        try { WRITER.submit(() -> { }).get(); } catch (InterruptedException | ExecutionException error) { throw new IllegalStateException(error); }
    }

    /** A synthesizer that counts its orders. */
    private static final class Voice implements Supplier<CompletableFuture<byte[]>> {
        final AtomicInteger orders = new AtomicInteger();
        final byte[] wav = wav(7);
        @Override public CompletableFuture<byte[]> get() { orders.incrementAndGet(); return CompletableFuture.completedFuture(wav); }
    }

    @GameTest(template = "empty")
    public static void aLineIsPaidOnceAndAgainForAnotherVoiceOrAfterItsTime(GameTestHelper h) {
        var folder = folder();
        var clock = new long[] { 10_000 };
        var voice = new Voice();
        var store = store(folder, () -> clock[0], 1 << 20, AGE);
        ask(store, "INWORLD|Anna|Крипер!", voice);
        ask(store, "INWORLD|Anna|Крипер!", voice);
        var restarted = store(folder, () -> clock[0], 1 << 20, AGE);
        h.assertTrue(Arrays.equals(ask(restarted, "INWORLD|Anna|Крипер!", voice), voice.wav) && voice.orders.get() == 1,
                "Paid " + voice.orders.get() + " times for one line");
        ask(restarted, "INWORLD|Boris|Крипер!", voice);
        ask(restarted, "ELEVENLABS|Anna|Крипер!", voice);
        ask(restarted, "INWORLD|Anna|Крипер!", voice);
        h.assertTrue(voice.orders.get() == 3, "Another voice or engine, then the old one: " + voice.orders.get() + " orders");
        clock[0] += AGE;
        ask(restarted, "INWORLD|Anna|Крипер!", voice);
        ask(restarted, "INWORLD|Anna|Крипер!", voice);
        h.assertTrue(voice.orders.get() == 4, "An old line is made anew, once: " + voice.orders.get());
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aFullFolderLosesWhatWasUsedLongestAgo(GameTestHelper h) {
        var folder = folder();
        var clock = new long[] { 10_000 };
        var voice = new Voice();
        // Room for two entries, not three.
        var store = store(folder, () -> clock[0], 2 * (voice.wav.length + 16) + 1, 1_000_000);
        for (String key : new String[] { "a", "b", "a", "c" }) { clock[0] += 5000; ask(store, key, voice); }
        h.assertTrue(voice.orders.get() == 3, "Orders before the check: " + voice.orders.get());
        h.assertTrue(exists(folder, "a") && exists(folder, "c") && !exists(folder, "b"), "Not the oldest used was deleted");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aBrokenFileADeadDiskAndAFailedVoiceNeverSilenceHim(GameTestHelper h) {
        var folder = folder();
        var voice = new Voice();
        var store = store(folder, () -> 10_000, 1 << 20, AGE);
        ask(store, "a", voice);
        Path file = folder.resolve(CompanionVoiceStore.name("a"));
        for (byte[] broken : new byte[][] { new byte[0], new byte[] { 1, 2, 3 }, Arrays.copyOf(bytes(file), 60) }) {
            try { Files.write(file, broken); } catch (IOException error) { throw new UncheckedIOException(error); }
            h.assertTrue(Arrays.equals(ask(store, "a", voice), voice.wav), "A broken file was played");
        }
        ask(store, "a", voice);
        h.assertTrue(voice.orders.get() == 4, "Replaced once for each breakage: " + voice.orders.get());
        // The folder is a file: nothing is kept, and he still speaks.
        var dead = store(file, () -> 10_000, 1 << 20, AGE);
        ask(dead, "b", voice);
        h.assertTrue(Arrays.equals(ask(dead, "b", voice), voice.wav) && voice.orders.get() == 6, "A dead disk: " + voice.orders.get());
        var failed = store.get("c", () -> CompletableFuture.failedFuture(new IllegalStateException("quota")));
        h.assertTrue(failed.handle((wav, error) -> error != null && error.getCause() instanceof IllegalStateException).join(),
                "A failure did not come through as itself");
        h.assertTrue(!exists(folder, "c"), "A failure was kept");
        ask(store, "c", voice);
        h.assertTrue(voice.orders.get() == 7 && exists(folder, "c"), "Not asked again after a failure");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void twoAsksAtOnceAreOneOrderAndOnlyReadyWordsAreKept(GameTestHelper h) {
        var store = store(folder(), () -> 10_000, 1 << 20, AGE);
        var orders = new AtomicInteger();
        var synthesis = new CompletableFuture<byte[]>();
        Supplier<CompletableFuture<byte[]>> slow = () -> { orders.incrementAndGet(); return synthesis; };
        var first = store.get("a", slow);
        var second = store.get("a", slow);
        synthesis.complete(wav(1));
        first.join();
        second.join();
        flush();
        h.assertTrue(orders.get() == 1, "One line ordered " + orders.get() + " times at once");
        h.assertTrue(CompanionVoiceStore.keeps("instant", "Крипер, отходи!") && CompanionVoiceStore.keeps("warning", "Крипер!"),
                "A ready line is not kept");
        for (String source : new String[] { "model", "engine_summary", "autonomous", "topic", "local_memory", "local_identity",
                "clarification", "campfire_song", "joke", "", null })
            h.assertTrue(!CompanionVoiceStore.keeps(source, "Ладно."), "Kept the words of " + source);
        h.assertTrue(!CompanionVoiceStore.keeps("autonomy", "Иду к метке «Дом Пети».") && !CompanionVoiceStore.keeps("autonomy", "Накопал 12 угля.")
                && !CompanionVoiceStore.keeps("instant", "а".repeat(241)), "Kept a name, a count or a speech");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aHangingWriteDelaysNoLineAndACutOneIsNotKept(GameTestHelper h) {
        var folder = folder();
        var voice = new Voice();
        var held = new ConcurrentLinkedQueue<Runnable>();
        var store = new CompanionVoiceStore(folder, () -> 10_000, 1 << 20, AGE, held::add);
        var first = store.get("a", voice);
        h.assertTrue(Arrays.equals(within(first), voice.wav), "The line waited for the disk");
        h.assertTrue(Arrays.equals(within(store.get("a", voice)), voice.wav) && voice.orders.get() == 1, "Ordered anew while being written");
        h.assertTrue(held.size() == 1 && !exists(folder, "a"), "Nothing left to write");
        held.poll().run();
        h.assertTrue(exists(folder, "a"), "Not written");
        ask(store(folder, () -> 10_000, 1 << 20, AGE), "cut", () -> CompletableFuture.completedFuture(Arrays.copyOf(voice.wav, voice.wav.length - 40)));
        h.assertTrue(!exists(folder, "cut"), "A cut line was kept");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theTrimTouchesOnlyTheStoresOwnFiles(GameTestHelper h) {
        var folder = folder();
        var voice = new Voice();
        // Room for one entry.
        var store = store(folder, () -> 10_000_000, voice.wav.length + 17, AGE);
        Path music = folder.resolve("keep.voice"), notes = folder.resolve("notes.tmp"), left = folder.resolve("voice123.tmp");
        for (Path file : new Path[] { music, notes, left }) {
            try {
                Files.write(file, new byte[5000]);
                Files.setLastModifiedTime(file, FileTime.fromMillis(1));
            } catch (IOException error) { throw new UncheckedIOException(error); }
        }
        ask(store, "a", voice);
        h.assertTrue(Files.exists(music) && Files.exists(notes), "A foreign file was deleted");
        h.assertTrue(exists(folder, "a"), "Foreign files were counted");
        h.assertTrue(!Files.exists(left), "A temporary file of a killed game stayed");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aThrowingVoiceFailsBothAskersAndAnOldOrderIsNotJoinedByAWarning(GameTestHelper h) {
        var clock = new long[] { 10_000 };
        var store = store(folder(), () -> clock[0], 1 << 20, AGE);
        var thrown = store.get("a", () -> { throw new IllegalStateException("no"); });
        h.assertTrue(failed(thrown), "A synthesizer that throws");
        var synthesis = new CompletableFuture<byte[]>();
        var orders = new AtomicInteger();
        Supplier<CompletableFuture<byte[]>> slow = () -> { orders.incrementAndGet(); return synthesis; };
        var first = store.get("b", slow);
        var second = store.get("b", slow);
        synthesis.completeExceptionally(new IllegalStateException("quota"));
        h.assertTrue(failed(first) && failed(second) && orders.get() <= 1, "Two askers of a failed order: " + orders.get());
        var voice = new Voice();
        h.assertTrue(Arrays.equals(within(store.get("b", voice)), voice.wav), "Not asked again after a failure");
        var stalled = new CompletableFuture<byte[]>();
        store.get("c", () -> stalled, 3000);
        clock[0] += 2999;
        h.assertTrue(!store.get("c", voice, 3000).isDone(), "A fresh order was not joined");
        clock[0]++;
        h.assertTrue(Arrays.equals(within(store.get("c", voice, 3000)), voice.wav), "A warning joined a stalled order");
        var warnings = new CompanionShoutAudio(() -> clock[0]);
        warnings.get("d", () -> stalled, 3000);
        clock[0] += 3000;
        h.assertTrue(warnings.get("d", voice, 3000).isDone(), "The memory held a warning to a stalled order");
        h.succeed();
    }

    private static byte[] within(CompletableFuture<byte[]> line) {
        try { return line.get(5, TimeUnit.SECONDS); }
        catch (InterruptedException | ExecutionException | TimeoutException error) { return null; }
    }

    private static boolean failed(CompletableFuture<byte[]> line) {
        try { return line.handle((wav, error) -> error != null).get(5, TimeUnit.SECONDS); }
        catch (InterruptedException | ExecutionException | TimeoutException error) { return false; }
    }

    private static boolean exists(Path folder, String key) { return Files.isRegularFile(folder.resolve(CompanionVoiceStore.name(key))); }

    private static byte[] bytes(Path file) {
        try { return Files.readAllBytes(file); } catch (IOException error) { throw new UncheckedIOException(error); }
    }

    private static Path folder() {
        try { return Files.createTempDirectory("voice-store"); } catch (IOException error) { throw new UncheckedIOException(error); }
    }

    private static byte[] wav(int sample) {
        var pcm = new byte[200];
        Arrays.fill(pcm, (byte) sample);
        var format = new AudioFormat(24_000, 16, 1, true, false);
        try (var input = new AudioInputStream(new ByteArrayInputStream(pcm), format, pcm.length / 2); var out = new ByteArrayOutputStream()) {
            AudioSystem.write(input, AudioFileFormat.Type.WAVE, out);
            return out.toByteArray();
        } catch (IOException error) { throw new UncheckedIOException(error); }
    }
}
