package dev.aicompanion.entity;

/**
 * Where an action dispatch comes from: the player's own order, a step of a long goal or a deed of his own autonomy.
 * The flags may combine when a dispatch nests, as the player's order and a goal step did before.
 */
record CompanionDispatch(boolean autonomous, boolean goal) {
    static final CompanionDispatch PLAYER_ORDER = new CompanionDispatch(false, false);
    private static final ThreadLocal<CompanionDispatch> CURRENT = ThreadLocal.withInitial(() -> PLAYER_ORDER);

    /** The player's order: neither a deed of his own nor a step of a goal. */
    boolean playerOrder() { return !autonomous && !goal; }

    /** The same dispatch as a step of a long goal. */
    CompanionDispatch goalStep() { return new CompanionDispatch(autonomous, true); }

    /** The same dispatch as a deed of his own autonomy. */
    CompanionDispatch autonomousDeed() { return new CompanionDispatch(true, goal); }

    /** The dispatch running on this server thread, for the parts that ask from deeper calls. */
    static CompanionDispatch current() { return CURRENT.get(); }

    static void enter(CompanionDispatch dispatch) { CURRENT.set(dispatch); }
}
