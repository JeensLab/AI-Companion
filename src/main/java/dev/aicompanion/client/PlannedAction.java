package dev.aicompanion.client;

/** A validated, allowlisted action proposed by the model. */
public record PlannedAction(String type, int seconds, int count, String item, String slot, String location) {
    /** smelt_items without a number: everything of that raw material carried when the step starts (at most a stack). */
    public static final int ALL_CARRIED = dev.aicompanion.entity.CompanionWork.ALL_CARRIED;
    /** give_items after a craft with no number said: what the craft added to the bag, put as a number by CompanionPlanRunner. Local orders only: CompanionPlanCodec takes no count below zero. */
    public static final int JUST_MADE = -1;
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
