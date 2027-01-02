package dev.aicompanion.client;

/**
 * The eye picture and the heading a boat order was given with, as they were at the moment of asking. They travel beside
 * the validated step instead of replacing its fields after CompanionPlanCodec checked it: a slot of CompanionOrderSight
 * and a ride:sight course are not the model's to write.
 */
record CompanionOrderView(float yaw, String sight) {
    private static final String OWN_LOOK = "auto";
    private static final String PET_LOCATION = "pet_location";
    private static final String ROW_BOAT = "row_boat";
    private static final String RIDE_SIGHT = "ride:sight";

    boolean picture() { return !OWN_LOOK.equals(sight); }

    /** The slot the same order has when the player looked through the companion's eyes. */
    String slot(PlannedAction action) {
        return picture() && !PET_LOCATION.equals(action.type()) ? sight : action.slot();
    }

    /** The item of a boat order by sight, carrying the heading of the player's look. */
    String item(PlannedAction action) {
        return !picture() && ROW_BOAT.equals(action.type()) && RIDE_SIGHT.equals(action.item())
                ? action.item() + ":" + yaw : action.item();
    }

    /** The step with the view fields the old rewrite put into the plan after its check; used only by the local fallback. */
    PlannedAction apply(PlannedAction action) {
        String slot = slot(action), item = item(action);
        if (slot.equals(action.slot()) && item.equals(action.item())) return action;
        return new PlannedAction(action.type(), action.seconds(), action.count(), item, slot, action.location());
    }
}
