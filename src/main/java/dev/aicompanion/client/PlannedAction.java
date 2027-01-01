package dev.aicompanion.client;

/** A validated, allowlisted action proposed by the model. */
public record PlannedAction(String type, int seconds, int count, String item, String slot, String location, boolean interrupted, boolean continuation) {
    /** smelt_items without a number: everything of that raw material carried when the step starts (at most a stack). */
    public static final int ALL_CARRIED = dev.aicompanion.entity.CompanionWork.ALL_CARRIED;
    public PlannedAction(String type, int seconds, int count, String item, String slot, String location) {
        this(type, seconds, count, item, slot, location, false, false);
    }
    public PlannedAction(String type, int seconds, int count, String item, String slot, String location, boolean interrupted) {
        this(type, seconds, count, item, slot, location, interrupted, false);
    }
    /**
     * give_items after a craft with no number said: all the craft made (CompanionForPlayer). For what was not crafted (a smelt, a reload in
     * between) CompanionPlanRunner counts the bag before and keeps it in the step ({@link #JUST_MADE} - 1 - stock): then it is the growth.
     * It becomes the number only at the hand-over, never 0 (that is «всё»). Local orders only: CompanionPlanCodec takes no count below zero.
     */
    public static final int JUST_MADE = -1;
    /**
     * The slot of the give_items step of a craft by name («сделай мне меч»), and of its craft as it is dispatched: for the player only
     * things already made for them and not given yet are a repeat (CompanionForPlayer.owed), never his own.
     */
    public static final String FOR_PLAYER = "for_player";
    /** The slot of the go_to_place of «веди к даче», «проводи домой»: the player walks along and is waited for (CompanionHomeEscort; at a portal CompanionPortalLeg). */
    public static final String LEAD = "lead";
    /**
     * The slot of a goal_resume said beside another order: the pair waits its turn in the queue, what is put aside is kept while the
     * other order runs before it, and with nothing to go on the plan does not stop.
     */
    public static final String BESIDE = "beside";
    /** The same craft as a step of its obtain_item chain: the order is under way, so what the step before made is no repeat. */
    public static final String FOR_PLAYER_MORE = "for_player_more";
    /** The slot of a take_items of an ingot whose metal was said bare («железо»): the raw one may stand in (CompanionRawStandIn). */
    public static final String RAW_TOO = "raw_too";
    public static String noneLeft(String name) { return "«" + name + "»: из того, что я сделал, у меня ничего не осталось, своё не отдаю."; }
    /**
     * The step as a repeat is told: the picture through his eyes (CompanionOrderSight) is a little different each time and makes no other order of the
     * same words, as the player's own look makes none. A course by sight is another one with every look.
     */
    PlannedAction withoutPicture() {
        return !dev.aicompanion.entity.CompanionOrderSight.picture(slot) || "ride:sight".equals(item) ? this
                : new PlannedAction(type, seconds, count, item, "auto", location, interrupted, continuation);
    }
    /** The slot of an obtain_item said with a breaking verb («сломай 5 досок»): the blocks that stand are broken, a build's planks too. */
    public static final String STANDING = "standing";
    /** An order for the blocks that stand, all of the kind or a number of them: no craft ahead of them, and nothing planned again on the way. */
    boolean ofStanding() {
        return "obtain_item".equals(type) && (count == dev.aicompanion.entity.CompanionWork.ALL_VISIBLE || STANDING.equals(slot));
    }
    public PlannedAction withCount(int count) { return new PlannedAction(type, seconds, count, item, slot, location, interrupted, continuation); }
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
    public PlannedAction asInterrupted() { return interrupted ? this : new PlannedAction(type, seconds, count, item, slot, location, true, continuation); }
    /** smelt_items of «всё»: the whole stock, a stack a round. Never the model's: the codec refuses a count below 1. */
    public static final int WHOLE_STOCK = dev.aicompanion.entity.CompanionWork.WHOLE_STOCK;
}
