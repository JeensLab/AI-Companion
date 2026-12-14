package dev.aicompanion.client;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Which of two warnings close together is heard: the one asked for last. Each is numbered when asked; its audio may be synthesized,
 * and its sound start on the client thread, before or after an older one's. An older warning is dropped once a newer one's audio is
 * ready: when its own audio comes, and again right before its sound starts, for two sounds started in one frame play together.
 * Ready, not started: a short «Сзади!» decodes faster than the creeper line asked after it, and would be heard for a frame or two
 * before the creeper warning cut it. So if the newer one's audio then fails to decode, neither is heard; that does not happen to
 * audio the voice service gave whole. No client classes here: the server's GameTest checks it.
 */
public final class CompanionWarningTurns {
    private final AtomicInteger asked = new AtomicInteger(), newestReady = new AtomicInteger();

    /** The number of a warning asked for now. */
    public int ask() { return asked.incrementAndGet(); }

    /** Its audio is synthesized: false when a newer warning's already was. */
    public boolean ready(int turn) { return newestReady.getAndAccumulate(turn, Math::max) <= turn; }

    /** On the client thread, right before its sound starts: false when a newer warning's audio got ready meanwhile. */
    public boolean startsNow(int turn) { return newestReady.get() <= turn; }
}
