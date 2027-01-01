package dev.aicompanion.client;

import java.util.function.BooleanSupplier;

/**
 * The lookups about the client's world that work phrases ask about: the dragon's fight and its long goal, a guard by
 * the player, the shield switch, a frame of the End, the Nether, a portal and a spare tool waiting for a decision.
 * One immutable value made by the client at start; tests make their own and hand it to the parser.
 */
public record WorkContext(BooleanSupplier dragonFight, BooleanSupplier dragonGoal, BooleanSupplier guardingNear,
                          BooleanSupplier shieldCoverOn, BooleanSupplier endFrameNear, BooleanSupplier outsideNether,
                          BooleanSupplier portalNear, BooleanSupplier giftOpen) {
    private static final BooleanSupplier NEVER = () -> false;
    private static final BooleanSupplier SHIELD_SWITCH =
            () -> !dev.aicompanion.OpenRouterConfig.SPEC.isLoaded() || dev.aicompanion.OpenRouterConfig.SHIELD_COVER.get();

    /** No fight, no guard, no neighbour; the shield switch reads the client's settings as it did before. */
    public static WorkContext defaults() {
        return new WorkContext(NEVER, NEVER, NEVER, SHIELD_SWITCH, NEVER, NEVER, NEVER, NEVER);
    }

    public WorkContext withDragonFight(BooleanSupplier value) {
        return new WorkContext(value, dragonGoal, guardingNear, shieldCoverOn, endFrameNear, outsideNether, portalNear, giftOpen);
    }

    public WorkContext withDragonGoal(BooleanSupplier value) {
        return new WorkContext(dragonFight, value, guardingNear, shieldCoverOn, endFrameNear, outsideNether, portalNear, giftOpen);
    }

    public WorkContext withGuardingNear(BooleanSupplier value) {
        return new WorkContext(dragonFight, dragonGoal, value, shieldCoverOn, endFrameNear, outsideNether, portalNear, giftOpen);
    }

    public WorkContext withShieldCoverOn(BooleanSupplier value) {
        return new WorkContext(dragonFight, dragonGoal, guardingNear, value, endFrameNear, outsideNether, portalNear, giftOpen);
    }

    public WorkContext withEndFrameNear(BooleanSupplier value) {
        return new WorkContext(dragonFight, dragonGoal, guardingNear, shieldCoverOn, value, outsideNether, portalNear, giftOpen);
    }

    public WorkContext withOutsideNether(BooleanSupplier value) {
        return new WorkContext(dragonFight, dragonGoal, guardingNear, shieldCoverOn, endFrameNear, value, portalNear, giftOpen);
    }

    public WorkContext withPortalNear(BooleanSupplier value) {
        return new WorkContext(dragonFight, dragonGoal, guardingNear, shieldCoverOn, endFrameNear, outsideNether, value, giftOpen);
    }

    public WorkContext withGiftOpen(BooleanSupplier value) {
        return new WorkContext(dragonFight, dragonGoal, guardingNear, shieldCoverOn, endFrameNear, outsideNether, portalNear, value);
    }
}
