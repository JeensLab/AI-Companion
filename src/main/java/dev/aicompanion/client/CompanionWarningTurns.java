package dev.aicompanion.client;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Which of two warnings close together is heard: the one asked for last. Each is numbered when asked; its audio may be synthesized and
 * decoded, and its sound start on the client thread, before or after an older one's. An older warning is dropped once a newer one's
 * audio is ready: when its own audio is decoded, and again right before its sound starts, for two sounds started in one frame play
 * together. Ready, not started: a short «Сзади!» decodes faster than the creeper line asked after it, and would be heard for a frame or
 * two before the creeper warning cut it. Ready means decoded: a newer warning whose audio does not decode leaves the older one to be
 * heard (#417). An ordinary reply never starts on top of a sounding warning: it waits for its end. No client classes here: the server's
 * GameTest checks it.
 */
public final class CompanionWarningTurns {
    private final AtomicInteger asked = new AtomicInteger(), newestReady = new AtomicInteger();
    /** Done when the warning that started last has ended: a newer warning cuts the older one, so no other can be sounding. */
    private CompletableFuture<Void> sounding = CompletableFuture.completedFuture(null);

    /** A word on a blast comes the way a warning does, at once, but warns of nothing: it is not worth cutting what he is saying. */
    public static boolean yields(String line, boolean speaking) {
        return speaking && dev.aicompanion.entity.CompanionInstantLines.Event.BLAST.lines().contains(line);
    }

    /** The number of a warning asked for now. */
    public int ask() { return asked.incrementAndGet(); }

    /**
     * Its audio is synthesized: decodes it, off the client thread. Null when a newer warning's audio was ready first; audio that does
     * not decode throws, and the warning does not count as ready.
     */
    public VoicePcm.Pcm ready(int turn, byte[] wav) throws Exception {
        VoicePcm.Pcm pcm = VoicePcm.decode(wav);
        return newestReady.getAndAccumulate(turn, Math::max) <= turn ? pcm : null;
    }

    /** On the client thread, right before its sound starts: false when a newer warning's audio got ready meanwhile. */
    public boolean startsNow(int turn) { return newestReady.get() <= turn; }

    /** A warning's sound starts now and ends with {@code done}. Client thread. */
    public void sounds(CompletableFuture<Void> done) { sounding = done; }

    /**
     * An ordinary reply is about to start, on the client thread: true while a warning sounds, and {@code again} is queued through
     * {@code later} once it has ended. Queued, never run at once: a warning cut by a newer one ends before the newer one sounds.
     */
    public boolean holds(Executor later, Runnable again) {
        if (sounding.isDone()) return false;
        sounding.whenComplete((ignored, error) -> later.execute(again));
        return true;
    }
}
