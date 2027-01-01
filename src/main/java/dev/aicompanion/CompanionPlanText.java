package dev.aicompanion;

/** Values shared by the plan queue and the plan link: the words the player hears and the diagnostic event's name. */
public final class CompanionPlanText {
    /** The report of a plan that was dropped from the client before it reached the server. */
    public static final String CANCELLED = "План отменён игроком.";
    /** The diagnostic event of a plan refused because the same one already waits in the queue. */
    public static final String DUPLICATE_EVENT = "duplicate_plan_rejected";

    private CompanionPlanText() { }
}
