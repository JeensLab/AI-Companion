package dev.aicompanion.client;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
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
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * The paid voice of his ready lines, kept on disk, so each is paid once per engine, voice and text, a restart of the game included.
 * All disk work is off the caller's thread, and a disk that fails only means a plain synthesis. No Minecraft classes here: a
 * GameTest checks it.
 */
public final class CompanionVoiceStore {
    public static final long MAX_BYTES = 64L * 1024 * 1024, MAX_AGE_MS = 30L * 24 * 60 * 60 * 1000;
    private static final int MAGIC = 0x41494356, HEADER = 16, LONGEST = 240;
    /** The sources whose words are the mod's own. Never one that a model writes, or mixes with such. */
    private static final Set<String> READY = Set.of("instant", "warning", "shout", "filler", "joke", "autonomy", "pet_reply",
            "local_acknowledgement", "fight_hush", "activity_offer", "activity_declined", "fishing_declined", "guitar_mood_help",
            "decline_death_guide");

    private final Path folder;
    private final LongSupplier clock;
    private final long maxBytes, maxAge;
    private final Map<String, CompletableFuture<byte[]>> asked = new HashMap<>();

    public CompanionVoiceStore(Path folder, LongSupplier millis, long maxBytes, long maxAge) {
        this.folder = folder; this.clock = millis; this.maxBytes = maxBytes; this.maxAge = maxAge;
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
     * at once, it is one order. A failed synthesis fails the future and keeps nothing.
     */
    public synchronized CompletableFuture<byte[]> get(String key, Supplier<CompletableFuture<byte[]>> synthesize) {
        var running = asked.get(key);
        if (running != null) return running;
        var result = new CompletableFuture<byte[]>();
        asked.put(key, result);
        Path file = folder.resolve(name(key));
        CompletableFuture.supplyAsync(() -> read(file))
                .thenCompose(kept -> kept != null ? CompletableFuture.completedFuture(kept)
                        : synthesize.get().thenApplyAsync(wav -> { write(file, wav); return wav; }))
                .whenComplete((wav, error) -> {
                    synchronized (this) { asked.remove(key, result); }
                    if (error != null) result.completeExceptionally(error);
                    else result.complete(wav);
                });
        return result;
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

    private synchronized void write(Path file, byte[] wav) {
        Path temporary = null;
        try {
            VoicePcm.decode(wav);
            if (wav.length + HEADER > maxBytes) return;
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

    /** Deletes what was used longest ago till the folder is within its size; a temporary file left by a killed game goes too. */
    private void trim() throws IOException {
        List<Entry> entries = new ArrayList<>();
        long total = 0;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder, "*.{voice,tmp}")) {
            for (Path file : files) {
                if (file.toString().endsWith(".tmp")) { Files.deleteIfExists(file); continue; }
                var entry = new Entry(file, Files.size(file), Files.getLastModifiedTime(file).toMillis());
                entries.add(entry);
                total += entry.size();
            }
        }
        entries.sort(Comparator.comparingLong(Entry::used));
        for (Entry entry : entries) {
            if (total <= maxBytes) return;
            Files.deleteIfExists(entry.file());
            total -= entry.size();
        }
    }
}
