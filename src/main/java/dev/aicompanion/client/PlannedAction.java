package dev.aicompanion.client;

/** A validated, allowlisted action proposed by the model. */
public record PlannedAction(String type, int seconds, int count, String item, String slot, String location) {
    /** smelt_items without a number: everything of that raw material carried when the step starts (at most a stack). */
    public static final int ALL_CARRIED = dev.aicompanion.entity.CompanionWork.ALL_CARRIED;
    /**
     * give_items after a craft with no number said: what the craft added to the bag. CompanionPlanRunner counts the bag before the
     * craft and keeps it in the step ({@link #JUST_MADE} - 1 - stock), then puts the growth as the number, never 0 (that is «всё»).
     * Local orders only: CompanionPlanCodec takes no count below zero.
     */
    public static final int JUST_MADE = -1;
    /**
     * The slot of the give_items step of a craft by name («сделай мне меч»), and of its craft as it is dispatched: a thing made for
     * the player is no repeat of «I have just made it» (CompanionEntity.alreadyMade), which is about an order of his own.
     */
    public static final String FOR_PLAYER = "for_player";
    PlannedAction withCount(int count) { return new PlannedAction(type, seconds, count, item, slot, location); }
    public PlannedAction(String type, int seconds, int count, String item, String slot) {
        this(type, seconds, count, item, slot, "near_player");
    }
    public PlannedAction(String type, int seconds, int count, String item) {
        this(type, seconds, count, item, "auto");
    }
    public PlannedAction(String type, int seconds, int count) {
        this(type, seconds, count, "", "auto");
    }
}
