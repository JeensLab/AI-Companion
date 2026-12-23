package dev.aicompanion.entity;

import net.minecraft.server.level.ServerPlayer;

import java.util.Set;

/**
 * The player in another dimension than his (ticket 191e: orders outlive the player's portal). What needs nobody near him still runs:
 * the digging, the crafting and smelting, the words that stop him. Anything else is refused and says where the trouble is.
 */
final class CompanionAway {
    static final String ELSEWHERE = "Я сейчас в другом измерении";
    private static final Set<String> ALONE = Set.of("gather_wood", "gather_dirt", "gather_loose", "gather_stone", "gather_block", "mine_ore",
            "dig_for_diamonds", "craft_item", "smelt_items", "collect_smelt", "verify_item",
            "stop", "wait", "goal_status", "goal_cancel", "goal_defer", "goal_resume");

    private CompanionAway() { }

    /** The answer to an order he cannot take where the player is not, or null when it goes on. */
    static CompanionActionResult refusal(CompanionEntity c, ServerPlayer player, String action, String trace) {
        if (c != null && c.level() == player.level()) return null;
        if (c != null) {
            // On the errand in the Nether the plan's own steps reach him there; any other order is answered by the errand.
            if (c.errand.away()) return c.errand.runs(action) ? null : c.errand.orderAway(action);
            if (ALONE.contains(action)) return null;
        }
        dev.aicompanion.CompanionDiagnostics.event(trace, "server_rejected", "reason", c == null ? "companion_unloaded" : "other_dimension");
        if (c == null) return CompanionActionResult.failed("Компаньон не загружен рядом с тобой.");
        boolean called = action.equals("come") || action.equals("follow") || action.equals("enter_room");
        return CompanionActionResult.failed(ELSEWHERE + (called ? " и сам к тебе не приду." : ": без тебя этого не сделаю.")
                + " Позови через /companion summon.");
    }

    /** No player of his in the world at all: a player in another dimension is still his player. */
    static boolean ownerGone(CompanionEntity c) { return online(c) == null; }

    /** His player is online, in another dimension than he is. */
    static boolean playerElsewhere(CompanionEntity c) {
        ServerPlayer owner = online(c);
        return owner != null && owner.level() != c.level();
    }

    private static ServerPlayer online(CompanionEntity c) {
        var server = c.level().getServer();
        return server == null || c.getOwnerId() == null ? null : server.getPlayerList().getPlayer(c.getOwnerId());
    }
}
