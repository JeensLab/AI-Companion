package dev.aicompanion.entity;

import dev.aicompanion.CompanionFailures;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.Set;

/**
 * The player in another dimension than his (ticket 191e: orders outlive the player's portal). What needs nobody near him still runs:
 * the digging, the crafting and smelting, the words that stop him. Anything else is refused and says where the trouble is.
 */
public final class CompanionAway {
    static final String ELSEWHERE = "Я сейчас в другом измерении";
    /** Work done with his own hands: it needs his world to go on ticking with no player in it. */
    private static final Set<String> WORK = Set.of("gather_wood", "gather_dirt", "gather_loose", "gather_stone", "gather_block", "mine_ore",
            "dig_for_diamonds", "craft_item", "smelt_items", "collect_smelt", "goal_resume", "pick_up");
    /** Words and looks into the bag: answered even where nothing ticks. A named place is the player's own spot, he needs nobody there. */
    private static final Set<String> WORDS = Set.of("verify_item", "stop", "wait", "goal_status", "goal_cancel", "goal_defer",
            "set_home", "remember_place");

    private CompanionAway() { }

    /** Whether the order is taken from him while the player is in another dimension than he is. */
    public static boolean runsAlone(String action) { return WORDS.contains(action) || WORK.contains(action); }

    /** What the answer depends on: whether he is in another dimension, there on the errand, and held there by chunk loading. */
    public record Reach(boolean apart, boolean errand, boolean held) {
        public static final Reach NEAR = new Reach(false, false, false);
    }

    /** Server thread; a few lookups, cheap enough for every tick. A companion who is nowhere counts as near: the server says why. */
    public static Reach reach(ServerPlayer player) {
        var data = player.getPersistentData();
        if (!data.hasUUID("aicompanion:canonical_companion")) return Reach.NEAR;
        var id = data.getUUID("aicompanion:canonical_companion");
        for (var level : player.server.getAllLevels())
            if (level.getEntity(id) instanceof CompanionEntity c)
                return level == player.level() ? Reach.NEAR : new Reach(true, c.errand.away(), CompanionErrand.holdsChunks(c, level));
        return Reach.NEAR;
    }

    /**
     * The refusal he will give for this order, or null when he takes it. Asked before the order drops anything he is busy with, and by
     * the server again when the order reaches him.
     */
    public static String refusalFor(Reach reach, String action) {
        if (!reach.apart()) return null;
        // On the errand in the Nether «стой» and «стоп» reach him; any other order waits until he is home.
        if (reach.errand()) return action.equals("stop") || action.equals("wait") ? null : CompanionErrand.ORDER_AWAY;
        if (WORDS.contains(action) || WORK.contains(action) && reach.held()) return null;
        if (WORK.contains(action)) return ELSEWHERE + ", а «Работа вдали от игрока» выключена: там без тебя ничего не сделаю. Позови через /companion summon.";
        boolean called = action.equals("come") || action.equals("follow") || action.equals("enter_room");
        return ELSEWHERE + (called ? " и сам к тебе не приду." : ": без тебя этого не сделаю.") + " Скажи «тп ко мне» или позови через /companion summon.";
    }

    /** The answer to an order he cannot take where the player is not, or null when it goes on. */
    static CompanionActionResult refusal(CompanionEntity c, ServerPlayer player, String action, String trace) {
        if (c != null && c.level() == player.level()) return null;
        if (c != null && c.errand.away()) {
            // The plan's own steps of the errand reach him there; any other order is answered by the errand.
            return c.errand.runs(action) ? null : c.errand.orderAway(action);
        }
        String why = c == null ? CompanionMemorial.get(player.getServer()).whyAway(player, CompanionFailures.COMPANION_NOT_LOADED)
                : refusalFor(new Reach(true, false, c.level() instanceof ServerLevel level && CompanionErrand.holdsChunks(c, level)), action);
        if (why == null) return null;
        dev.aicompanion.CompanionDiagnostics.event(trace, "server_rejected", "reason", c == null ? "companion_unloaded" : "other_dimension");
        return CompanionActionResult.failed(why);
    }

    /** No player of his in the world at all: a player in another dimension is still his player. */
    static boolean ownerGone(CompanionEntity c) { return online(c) == null; }

    /** His player is online, in another dimension than he is. */
    static boolean playerElsewhere(CompanionEntity c) {
        ServerPlayer owner = online(c);
        return owner != null && owner.level() != c.level();
    }

    /** Farther from the player than he may fall behind on a walk he is led on: down in the mine, across the field. */
    public static boolean apart(ServerPlayer player) {
        CompanionEntity c = CompanionEvents.getOwnedCompanion(player);
        return c != null && c.level() == player.level() && c.distanceTo(player) > CompanionCourse.LAG;
    }

    private static ServerPlayer online(CompanionEntity c) {
        var server = c.level().getServer();
        return server == null || c.getOwnerId() == null ? null : server.getPlayerList().getPlayer(c.getOwnerId());
    }
}
