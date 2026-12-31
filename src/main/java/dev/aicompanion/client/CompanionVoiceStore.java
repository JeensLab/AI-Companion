package dev.aicompanion.client;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * The paid voice of his ready lines, kept on disk, so each is paid once per engine, voice and text, a restart of the game included.
 * All disk work is off the caller's thread, and a disk that fails only means a plain synthesis. No Minecraft classes here: a
 * GameTest checks it.
 */
public final class CompanionVoiceStore {
    public static final long MAX_BYTES = 64L * 1024 * 1024, MAX_AGE_MS = 30L * 24 * 60 * 60 * 1000;
    private static final int MAGIC = 0x41494356, HEADER = 16, LONGEST = 240;
    /** A disk that has not answered in this long is not waited for: the line is synthesized. */
    private static final long READ_LIMIT_MS = 1000, OLD_TEMPORARY_MS = 300_000;
    private static final Pattern ENTRY = Pattern.compile("[0-9a-f]{64}\\.voice"), TEMPORARY = Pattern.compile("voice-?\\d+\\.tmp");
    private static final Executor READS = Executors.newCachedThreadPool(task -> daemon(task, "aicompanion-voice-read"));
    /** One thread: writes and trims never overlap, and a disk that hangs holds only this one. */
    private static final Executor WRITES = Executors.newSingleThreadExecutor(task -> daemon(task, "aicompanion-voice-write"));
    /**
     * The sources whose words are the mod's own. Never one that a model writes, or mixes with such. Jokes are not here: the whole bank
     * would fill the folder and push the short lines out.
     */
    private static final Set<String> READY = Set.of("instant", "warning", "shout", "filler", "autonomy", "pet_reply",
            "local_acknowledgement", "fight_hush", "activity_offer", "activity_declined", "fishing_declined", "guitar_mood_help",
            "decline_death_guide");

    private final Path folder;
    private final LongSupplier clock;
    private final long maxBytes, maxAge;
    private final Executor writer;
    /** The orders not over yet, a write included. Its monitor guards only this map and is never held over the disk. */
    private final Map<String, Order> asked = new HashMap<>();

    private record Order(CompletableFuture<byte[]> audio, long since) { }
    private record Made(byte[] wav, boolean fresh) { }

    public CompanionVoiceStore(Path folder, LongSupplier millis, long maxBytes, long maxAge) {
        this(folder, millis, maxBytes, maxAge, WRITES);
    }

    /** {@code writer} runs the writes, one at a time. */
    public CompanionVoiceStore(Path folder, LongSupplier millis, long maxBytes, long maxAge, Executor writer) {
        this.folder = folder; this.clock = millis; this.maxBytes = maxBytes; this.maxAge = maxAge; this.writer = writer;
    }

    private static Thread daemon(Runnable task, String name) {
        var thread = new Thread(task, name);
        thread.setDaemon(true);
        return thread;
    }

    /**
     * Whether a line is worth keeping. Digits are counts and coordinates, «» quotes a name (a marker the player named, a renamed
     * item): such a line is hardly ever said twice. ponytail: the source list is the guard against model text; a name without «»
     * in a server line would be kept, the cure is to quote it there.
     */
    public static boolean keeps(String source, String text) {
        return source != null && READY.contains(source) && text.length() <= LONGEST && text.indexOf('«') < 0
                && text.chars().noneMatch(Character::isDigit);
    }

    /**
     * The audio kept under {@code key} (all that changes the sound, and never the API key), else synthesized and kept. Asked twice
     * at once, it is one order. A failed synthesis fails the future and keeps nothing. Never waits for the disk: the line is
     * delivered as soon as it is made, and written after.
     */
    public CompletableFuture<byte[]> get(String key, Supplier<CompletableFuture<byte[]>> synthesize) {
        return get(key, synthesize, Long.MAX_VALUE);
    }

    /** {@code joinMs}: an order still unanswered after this long is not joined, the line is asked anew (a warning cannot wait). */
    public CompletableFuture<byte[]> get(String key, Supplier<CompletableFuture<byte[]>> synthesize, long joinMs) {
        var result = new CompletableFuture<byte[]>();
        var order = new Order(result, clock.getAsLong());
        synchronized (asked) {
            var running = asked.get(key);
            if (running != null && (running.audio().isDone() || order.since() - running.since() < joinMs)) return running.audio();
            asked.put(key, order);
        }
        CompletableFuture.supplyAsync(() -> read(folder.resolve(name(key))), READS)
                .completeOnTimeout(null, READ_LIMIT_MS, TimeUnit.MILLISECONDS)
                .thenComposeAsync(kept -> kept != null ? CompletableFuture.completedFuture(new Made(kept, false))
                        : synthesize.get().thenApply(wav -> new Made(wav, true)), READS)
                .whenComplete((made, error) -> {
                    if (error == null && made.fresh()) writer.execute(() -> {
                        try { write(folder.resolve(name(key)), made.wav()); }
                        finally { over(key, order); }
                    });
                    else over(key, order);
                    if (error != null) result.completeExceptionally(error);
                    else result.complete(made.wav());
                });
        return result;
    }

    private void over(String key, Order order) {
        synchronized (asked) { asked.remove(key, order); }
    }

    public static String name(String key) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8))) + ".voice";
        } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }

    /** Null when there is nothing fit to play: no file, a broken one, one that is too old, a disk that fails. */
    private byte[] read(Path file) {
        try {
            long size = Files.size(file);
            if (size > maxBytes) return null;
            var input = new DataInputStream(new ByteArrayInputStream(Files.readAllBytes(file)));
            if (input.readInt() != MAGIC) return null;
            long made = input.readLong();
            int length = input.readInt();
            if (length != size - HEADER || clock.getAsLong() - made >= maxAge) return null;
            byte[] wav = input.readNBytes(length);
            VoicePcm.decode(wav);
            // Used now: the last to be deleted when the folder is full.
            try { Files.setLastModifiedTime(file, FileTime.fromMillis(clock.getAsLong())); }
            catch (IOException ignored) { }
            return wav;
        } catch (Exception unfit) {
            return null;
        }
    }

    /** Whether all the audio its WAV header promises is there: a cut one decodes too, and would be heard cut for a month. */
    private static boolean whole(byte[] wav) {
        var bytes = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);
        if (wav.length < 12 || bytes.getInt(0) != 0x46464952 || bytes.getInt(8) != 0x45564157) return false;
        for (long at = 12; at + 8 <= wav.length; ) {
            long size = Integer.toUnsignedLong(bytes.getInt((int) at + 4));
            // A streamed WAV may leave its size unknown (all ones): nothing to compare with.
            if (bytes.getInt((int) at) == 0x61746164) return size == 0xFFFFFFFFL || size <= wav.length - at - 8;
            at += 8 + size + (size & 1);
        }
        return false;
    }

    private void write(Path file, byte[] wav) {
        Path temporary = null;
        try {
            VoicePcm.decode(wav);
            if (!whole(wav) || wav.length + HEADER > maxBytes) return;
            Files.createDirectories(folder);
            temporary = Files.createTempFile(folder, "voice", ".tmp");
            try (var output = new DataOutputStream(Files.newOutputStream(temporary))) {
                output.writeInt(MAGIC);
                output.writeLong(clock.getAsLong());
                output.writeInt(wav.length);
                output.write(wav);
            }
            Files.setLastModifiedTime(temporary, FileTime.fromMillis(clock.getAsLong()));
            try { Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException plain) { Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING); }
            trim();
        } catch (Exception notKept) {
            // The line is heard anyway; it is paid again next time.
        } finally {
            if (temporary != null) try { Files.deleteIfExists(temporary); } catch (IOException ignored) { }
        }
    }

    private record Entry(Path file, long size, long used) { }

    /**
     * Deletes what was used longest ago till the folder is within its size, and a temporary file left by a killed game. Only the
     * store's own files are counted or touched.
     */
    private void trim() throws IOException {
        List<Entry> entries = new ArrayList<>();
        long total = 0;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder)) {
            for (Path file : files) {
                String name = file.getFileName().toString();
                try {
                    if (TEMPORARY.matcher(name).matches()) {
                        if (clock.getAsLong() - Files.getLastModifiedTime(file).toMillis() > OLD_TEMPORARY_MS) Files.delete(file);
                    } else if (ENTRY.matcher(name).matches()) {
                        var entry = new Entry(file, Files.size(file), Files.getLastModifiedTime(file).toMillis());
                        entries.add(entry);
                        total += entry.size();
                    }
                } catch (IOException skipped) {
                    // One file that cannot be read or deleted does not end the trim.
                }
            }
        }
        entries.sort(Comparator.comparingLong(Entry::used));
        for (Entry entry : entries) {
            if (total <= maxBytes) return;
            try {
                Files.deleteIfExists(entry.file());
                total -= entry.size();
            } catch (IOException held) {
                // The next oldest goes instead.
            }
        }
    }
}
