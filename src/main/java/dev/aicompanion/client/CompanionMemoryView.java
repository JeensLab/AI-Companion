package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionMemory;
import dev.aicompanion.entity.CompanionMemoryDigest;
import dev.aicompanion.entity.CompanionMemoryDigest.Digest;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/** What the client knows about the player's memory, bond and happenings; refreshed by every sync from the server. */
public final class CompanionMemoryView {
    private static final int RECALL_MEMORIES = 5;
    // Memories end with their own punctuation; joined into sentences with a closing full stop it would double up.
    private static final Pattern ENDING = Pattern.compile("[\\s.!?…;,]+$");

    private static volatile Digest current = Digest.EMPTY;
    private static final AtomicLong forgets = new AtomicLong();
    private static final AtomicLong memoryEpochs = new AtomicLong();
    private static final Object SETTINGS = new Object();
    private static volatile boolean longTermMemory = true;

    private CompanionMemoryView() { }

    public static Digest current() { return current; }

    /** Taken before a digest is pulled; the setting epoch of the same sync travels with the digest. */
    public static long memoryEpoch() { return memoryEpochs.get(); }

    /**
     * The client sync hands the current value of the long-term memory switch here. A change bumps the epoch so a digest
     * pulled before it is dropped; turning memory off also clears the view and the talk restored from memory.
     */
    public static void longTermMemory(boolean enabled) {
        synchronized (SETTINGS) {
            if (longTermMemory == enabled) return;
            longTermMemory = enabled;
            memoryEpochs.incrementAndGet();
            if (!enabled) {
                current = Digest.EMPTY;
                OpenRouterClient.forgetRestoredTalk();
            }
        }
    }

    static void clear() { current = Digest.EMPTY; }

    static void forgetMemory() {
        forgets.incrementAndGet();
        current = current.withoutMemory();
    }

    /** Taken before a digest is pulled; a digest pulled before a later «забудь всё» must not bring the memory back. */
    public static long forgetEpoch() { return forgets.get(); }

    /** Runs on the server thread: reads the digest from the world. */
    public static void pull(ServerPlayer player, boolean longTerm, Consumer<Digest> to) {
        to.accept(CompanionMemoryDigest.of(player.getServer(), player.getUUID(), longTerm, player.level().getGameTime()));
    }

    public static void deliver(long session, Digest digest, boolean enabled) { deliver(session, forgetEpoch(), digest, enabled); }

    /** Runs on the client thread; a digest of an earlier session, or pulled before the last forgetting or memory switch, is dropped. */
    public static void deliver(long session, long pulledAtEpoch, Digest digest, boolean enabled) {
        deliver(session, pulledAtEpoch, memoryEpochs.get(), digest, enabled);
    }

    /**
     * Runs on the client thread; a digest of an earlier session, pulled before the last forgetting, or pulled under an
     * older long-term-memory switch value is dropped. With memory off the view stays empty and the talk restored from
     * memory is removed from the history, so it is never sent again.
     */
    public static void deliver(long session, long pulledAtEpoch, long memoryEpoch, Digest digest, boolean enabled) {
        synchronized (SETTINGS) {
            if (session != OpenRouterClient.generation() || pulledAtEpoch < forgets.get() || memoryEpoch != memoryEpochs.get()) return;
            if (!longTermMemory) {
                current = Digest.EMPTY;
                OpenRouterClient.forgetRestoredTalk();
                return;
            }
            current = digest;
            if (enabled) OpenRouterClient.restoreTalk(session, digest.talk());
        }
    }

    /** The answer to «что ты обо мне помнишь», told from the digest only. */
    public static String recall(Digest digest) {
        List<String> parts = new ArrayList<>();
        if (!digest.callMe().isEmpty()) parts.add("ты просил звать тебя " + digest.callMe());
        for (CompanionMemory.Entry entry : digest.relevant("", RECALL_MEMORIES)) parts.add(entry.text());
        if (!digest.likes().isEmpty()) parts.add("тебе нравится: " + String.join(", ", digest.likes()));
        if (!digest.dislikes().isEmpty()) parts.add("тебе не нравится: " + String.join(", ", digest.dislikes()));
        List<String> lines = parts.stream().map(part -> ENDING.matcher(part).replaceFirst("")).filter(part -> !part.isEmpty()).toList();
        if (lines.isEmpty()) return "Пока ничего особенного не помню. Расскажи что-нибудь о себе.";
        // PR #19 review: memories start with a capital, so «; » read «звать тебя Серый; У игрока есть пёс». One sentence each.
        StringBuilder told = new StringBuilder(lines.get(0));
        for (String line : lines.subList(1, lines.size())) told.append(". ").append(Character.toUpperCase(line.charAt(0))).append(line.substring(1));
        return "Помню вот что: " + told + ".";
    }
}
