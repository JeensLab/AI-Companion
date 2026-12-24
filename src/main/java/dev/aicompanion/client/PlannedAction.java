package dev.aicompanion.client;

/** A validated, allowlisted action proposed by the model. */
public record PlannedAction(String type, int seconds, int count, String item, String slot, String location, boolean interrupted) {
    /** smelt_items without a number: everything of that raw material carried when the step starts (at most a stack). */
    public static final int ALL_CARRIED = dev.aicompanion.entity.CompanionWork.ALL_CARRIED;
    public PlannedAction(String type, int seconds, int count, String item, String slot, String location) {
        this(type, seconds, count, item, slot, location, false);
    }
    public PlannedAction(String type, int seconds, int count, String item, String slot) {
        this(type, seconds, count, item, slot, "near_player");
    }
    public PlannedAction(String type, int seconds, int count, String item) {
        this(type, seconds, count, item, "auto");
    }
    public PlannedAction(String type, int seconds, int count) {
        this(type, seconds, count, "", "auto");
    }
    /** The root obtain_item put aside by an urgent order: resumed later with the stock and mode it started with. */
    public PlannedAction asInterrupted() { return interrupted ? this : new PlannedAction(type, seconds, count, item, slot, location, true); }
    /** smelt_items of «всё»: the whole stock, a stack a round. Never the model's: the codec refuses a count below 1. */
    public static final int WHOLE_STOCK = dev.aicompanion.entity.CompanionWork.WHOLE_STOCK;
}
