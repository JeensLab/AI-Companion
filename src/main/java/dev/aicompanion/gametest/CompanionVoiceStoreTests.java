package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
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
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/** Ticket 392: a ready line of a paid voice is paid once and kept on disk. A temp folder and a fake synthesizer, no provider. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionVoiceStoreTests {
    private static final long AGE = 1000;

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
        var store = new CompanionVoiceStore(folder, () -> clock[0], 1 << 20, AGE);
        store.get("INWORLD|Anna|Крипер!", voice).join();
        store.get("INWORLD|Anna|Крипер!", voice).join();
        var restarted = new CompanionVoiceStore(folder, () -> clock[0], 1 << 20, AGE);
        h.assertTrue(Arrays.equals(restarted.get("INWORLD|Anna|Крипер!", voice).join(), voice.wav) && voice.orders.get() == 1,
                "Paid " + voice.orders.get() + " times for one line");
        restarted.get("INWORLD|Boris|Крипер!", voice).join();
        restarted.get("ELEVENLABS|Anna|Крипер!", voice).join();
        restarted.get("INWORLD|Anna|Крипер!", voice).join();
        h.assertTrue(voice.orders.get() == 3, "Another voice or engine, then the old one: " + voice.orders.get() + " orders");
        clock[0] += AGE;
        restarted.get("INWORLD|Anna|Крипер!", voice).join();
        restarted.get("INWORLD|Anna|Крипер!", voice).join();
        h.assertTrue(voice.orders.get() == 4, "An old line is made anew, once: " + voice.orders.get());
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aFullFolderLosesWhatWasUsedLongestAgo(GameTestHelper h) {
        var folder = folder();
        var clock = new long[] { 10_000 };
        var voice = new Voice();
        // Room for two entries, not three.
        var store = new CompanionVoiceStore(folder, () -> clock[0], 2 * (voice.wav.length + 16) + 1, 1_000_000);
        for (String key : new String[] { "a", "b", "a", "c" }) { clock[0] += 5000; store.get(key, voice).join(); }
        h.assertTrue(voice.orders.get() == 3, "Orders before the check: " + voice.orders.get());
        h.assertTrue(exists(folder, "a") && exists(folder, "c") && !exists(folder, "b"), "Not the oldest used was deleted");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aBrokenFileADeadDiskAndAFailedVoiceNeverSilenceHim(GameTestHelper h) {
        var folder = folder();
        var voice = new Voice();
        var store = new CompanionVoiceStore(folder, () -> 10_000, 1 << 20, AGE);
        store.get("a", voice).join();
        Path file = folder.resolve(CompanionVoiceStore.name("a"));
        for (byte[] broken : new byte[][] { new byte[0], new byte[] { 1, 2, 3 }, Arrays.copyOf(bytes(file), 60) }) {
            try { Files.write(file, broken); } catch (IOException error) { throw new UncheckedIOException(error); }
            h.assertTrue(Arrays.equals(store.get("a", voice).join(), voice.wav), "A broken file was played");
        }
        store.get("a", voice).join();
        h.assertTrue(voice.orders.get() == 4, "Replaced once for each breakage: " + voice.orders.get());
        // The folder is a file: nothing is kept, and he still speaks.
        var dead = new CompanionVoiceStore(file, () -> 10_000, 1 << 20, AGE);
        dead.get("b", voice).join();
        h.assertTrue(Arrays.equals(dead.get("b", voice).join(), voice.wav) && voice.orders.get() == 6, "A dead disk: " + voice.orders.get());
        var failed = store.get("c", () -> CompletableFuture.failedFuture(new IllegalStateException("quota")));
        h.assertTrue(failed.handle((wav, error) -> error != null && error.getCause() instanceof IllegalStateException).join(),
                "A failure did not come through as itself");
        h.assertTrue(!exists(folder, "c"), "A failure was kept");
        store.get("c", voice).join();
        h.assertTrue(voice.orders.get() == 7 && exists(folder, "c"), "Not asked again after a failure");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void twoAsksAtOnceAreOneOrderAndOnlyReadyWordsAreKept(GameTestHelper h) {
        var store = new CompanionVoiceStore(folder(), () -> 10_000, 1 << 20, AGE);
        var orders = new AtomicInteger();
        var synthesis = new CompletableFuture<byte[]>();
        Supplier<CompletableFuture<byte[]>> slow = () -> { orders.incrementAndGet(); return synthesis; };
        var first = store.get("a", slow);
        var second = store.get("a", slow);
        synthesis.complete(wav(1));
        first.join();
        second.join();
        h.assertTrue(orders.get() == 1, "One line ordered " + orders.get() + " times at once");
        h.assertTrue(CompanionVoiceStore.keeps("instant", "Крипер, отходи!") && CompanionVoiceStore.keeps("warning", "Крипер!"),
                "A ready line is not kept");
        for (String source : new String[] { "model", "engine_summary", "autonomous", "topic", "local_memory", "local_identity",
                "clarification", "campfire_song", "", null })
            h.assertTrue(!CompanionVoiceStore.keeps(source, "Ладно."), "Kept the words of " + source);
        h.assertTrue(!CompanionVoiceStore.keeps("autonomy", "Иду к метке «Дом Пети».") && !CompanionVoiceStore.keeps("autonomy", "Накопал 12 угля.")
                && !CompanionVoiceStore.keeps("instant", "а".repeat(241)), "Kept a name, a count or a speech");
        h.succeed();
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
