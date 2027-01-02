package dev.aicompanion.client;

/**
 * Push-to-talk hush state: while the player's microphone is held the companion falls silent and ready sounds are
 * dropped instead of starting. Kept free of the client so a GameTest can check both branches without a world.
 */
final class CompanionVoiceHush {
    private boolean hushed;

    /** True while the companion is hushed. */
    boolean hushed() { return hushed; }

    /**
     * Changes the hush state; turning it on cuts what he is saying now, once per change. Returns true when the
     * state changed.
     */
    boolean set(boolean on, Runnable cut) {
        if (hushed == on) return false;
        hushed = on;
        if (on) cut.run();
        return true;
    }

    /** A ready sound is dropped rather than started while the player holds the microphone. */
    boolean skipsPlayback() { return hushed; }
}
