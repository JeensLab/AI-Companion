package dev.aicompanion;

/** Pure readiness rules of the ambient fishing invitation, free of client-only types. */
public final class CompanionFishingInvite {
    /** The invitation is offered only when the speaker is within this many blocks. */
    public static final int RANGE_BLOCKS = 12;

    private CompanionFishingInvite() { }

    /**
     * All conditions of an invitation besides its timer read and side effects: a spoken line or a busy
     * conversation suppresses it before {@code checked}/{@code offered} can run.
     */
    public static boolean allowed(boolean due, boolean ready, boolean canAskQuestion, boolean busy, boolean speaking,
                                  double distanceSqr, boolean safe, boolean visiblyBusy, boolean gathering, boolean fighting) {
        return due && ready && canAskQuestion && !busy && !speaking && distanceSqr <= RANGE_BLOCKS * RANGE_BLOCKS
                && safe && !visiblyBusy && !gathering && !fighting;
    }
}
