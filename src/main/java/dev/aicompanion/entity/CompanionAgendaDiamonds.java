package dev.aicompanion.entity;

import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionAgendaData.Goal;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The last step of the diamond goal and of a trip to the mine ({@link CompanionAgendaTrip}): the diamonds, or every ore of the trip, go to the player
 * and the confirmed delivery ends it (moved out of {@link CompanionAgenda}).
 * Delivery is any of three, in turn: into his hands (the throw at his feet); when that does not come off in time, into a chest of the home;
 * with no home or no room there, kept apart from the bag for the meeting (CompanionPlayersThings). The goal is done with each of them.
 */
final class CompanionAgendaDiamonds {
    /** How the diamonds reached the player, as the goal's record says it. */
    static final String HAND = "hand", CHEST = "chest", MEETING = "meeting";
    /** The most one give or store order takes (CompanionChests.countOk). */
    private static final int PORTION = 64;
    /**
     * The time the hand-over into the hands has, from its first try (9000 ticks, 7.5 minutes). The longest hand-over of the mine-world series on the stack of
     * the fixes (runs r4a, 9 of 10 passed) took 5842 ticks, from a pit to a player 90 blocks off; 5842 x 1.5 = 8763, rounded up. Of the 293 hand-overs of all
     * the stacks the middle took 1917 ticks and the 95th percentile 4140; only stacks with the bugs of the climb took more. Without a limit a give that kept
     * leading him back down the mine ran to the 72000 ticks of the run (r4a8).
     */
    static final long HAND_OVER_TICKS = 9000;
    private static final String HOME_WORD = "дом";

    private CompanionAgendaDiamonds() { }

    /** A step of the diamond goal or a trip is running for the player right now: what it crafts and sets down in it is the goal's own. */
    static boolean goalRuns(MinecraftServer server, UUID owner) {
        Goal goal = CompanionAgenda.goal(server, owner);
        return goal != null && CompanionAgendaTrip.mine(goal.playbook()) && CompanionAgenda.running(owner);
    }

    /** What the goal delivers: the diamonds, or every ore for a trip. */
    private static List<Item> delivered(Goal goal) { return CompanionAgendaTrip.trip(goal.playbook()) ? CompanionAgendaTrip.ores(goal) : List.of(Items.DIAMOND); }

    /** Of what the goal delivers, what the bag holds now, by item, in the order it is handed over. */
    static Map<Item, Integer> due(Goal goal, CompanionEntity c) {
        CompanionFacts facts = CompanionFacts.of(c);
        Map<Item, Integer> due = new LinkedHashMap<>();
        for (Item item : delivered(goal)) if (facts.carried(item) > 0) due.put(item, facts.carried(item));
        return due;
    }

    static int dueCount(Goal goal, CompanionEntity c) { return due(goal, c).values().stream().mapToInt(Integer::intValue).sum(); }

    /** «алмазы» or «добытое», as the hand-over says it. */
    private static String what(Goal goal) { return CompanionAgendaTrip.trip(goal.playbook()) ? "добытое" : "алмазы"; }

    /** The hand-over has begun and used up its time. */
    static boolean late(Goal goal) { return goal.handOverSince >= 0 && goal.handOverSpent >= HAND_OVER_TICKS; }

    /**
     * A second of the active goal with the player in his world: once the hand-over has begun it uses its time, whatever he is busy with (a try, a drop he
     * runs after between tries: run s7/mobs, the time ran out between them and the goal waited on the chase for good).
     */
    static void tickClock(Goal goal) { if (goal.handOverSince >= 0) goal.handOverSpent += 20; }

    /**
     * The time is out while he is busy with something else (a drop he cannot reach, a chase): the diamonds are kept for the meeting at once, a keeping
     * needs no walk. True when it was done.
     */
    static boolean keepWhenLate(CompanionAgendaData data, UUID owner, Goal goal, CompanionEntity c) {
        if (!late(goal) || dueCount(goal, c) == 0 || goal.handedOver()) return false;
        keep(data, owner, goal, c);
        return true;
    }

    /** The run of the hand-over or of the walk home is out of its time: the agenda ends it, and the next second takes the way that is left. */
    static boolean overdue(String milestone, Goal goal, CompanionEntity c) {
        return (CompanionAgenda.HAND_OVER.equals(milestone) || CompanionAgenda.STORE_HOME.equals(milestone)) && late(goal);
    }

    /** What the end of the goal says about where the diamonds are, when they are not in the player's hands. */
    static String where(Goal goal) {
        String way = goal.delivery();
        // A trip's end says what it carried (CompanionAgendaTrip.done); where the part not handed over is, is added.
        if (CompanionAgendaTrip.trip(goal.playbook()))
            return CHEST.equals(way) ? " Что не отдал в руки, положил в сундук дома." : MEETING.equals(way) ? " Что не отдал, держу у себя — отдам, когда будешь рядом." : "";
        return CHEST.equals(way) ? " Алмазы лежат в сундуке дома." : MEETING.equals(way) ? " Алмазы у меня, отдам, когда будешь рядом." : "";
    }

    /**
     * The mined diamonds go to the player by the ordinary give_items (a real drop at his feet); his tools stay in the bag. A player who is away
     * (offline, in another dimension) is waited for like any wait of the goal, and counts as no failure.
     */
    static void handOver(MinecraftServer server, CompanionAgendaData data, UUID owner, Goal goal, CompanionEntity c) {
        int[] counter = goal.counter(CompanionAgenda.HAND_OVER);
        // Out of tries, or the home was already tried: the hands are given up for the chest of the home, and that for the meeting.
        if (counter[1] >= CompanionAgenda.MAX_FAILURES || goal.counter(CompanionAgenda.STORE_HOME)[0] > 0) { fallBack(server, data, owner, goal, c); return; }
        ServerPlayer player = server.getPlayerList().getPlayer(owner);
        // A player who is away is waited for; his absence uses none of the hand-over's time.
        if (player == null || player.level() != c.level()) { CompanionAgenda.waiting(data, owner, goal, c, "жду, пока ты будешь рядом, чтобы отдать " + what(goal)); return; }
        if (late(goal)) { fallBack(server, data, owner, goal, c); return; }
        if (!CompanionAgenda.HAND_OVER.equals(goal.announced)) {
            c.autonomySay(CompanionAgendaTrip.trip(goal.playbook()) ? "Вернулся из шахты, несу добытое тебе." : "Алмазы добыты, несу их тебе.");
            goal.announced = CompanionAgenda.HAND_OVER;
        }
        // Attempts are saved with the goal: a reload after the throw finds out from them that a hand-over was under way.
        counter[0]++;
        // Not saved: a reload gives the hand-over its time again, the diamonds are whole in the bag either way.
        if (goal.handOverSince < 0) goal.handOverSince = c.level().getGameTime();
        data.setDirty();
        List<PlannedAction> plan = new ArrayList<>();
        // From the pit the way to the player is his own stairs, not a dig toward him: the give starts on the surface. After a try that failed the
        // next goes by the give's own way to him, and so on in turn (run s7-n1/void-2: under a ledge by a lake, «путь наверх закрыт» three
        // times over, and the give that might have walked there was never tried).
        if (CompanionFacts.of(c).belowMine() && counter[1] % 2 == 0) plan.add(new PlannedAction("dig_for_diamonds", 0, 1, CompanionExpedition.SURFACE));
        due(goal, c).forEach((item, count) -> portions(plan, "give_items", item, count, "near_player"));
        CompanionAgenda.start(server, owner, goal, c, CompanionAgenda.HAND_OVER, null, plan);
    }

    /**
     * The player cannot be reached in time. With a home the diamonds go into a chest of it, by the ordinary store order restricted to the chests of the home;
     * one try, with its own time. Without one, and after that try, they are kept for the meeting.
     */
    private static void fallBack(MinecraftServer server, CompanionAgendaData data, UUID owner, Goal goal, CompanionEntity c) {
        int[] stored = goal.counter(CompanionAgenda.STORE_HOME);
        if (stored[0] == 0 && c.places.home() != null) {
            stored[0]++;
            goal.handOverSince = c.level().getGameTime(); goal.handOverSpent = 0;
            data.setDirty();
            c.autonomySay("До тебя не добраться, отнесу " + what(goal) + " в сундук дома.");
            List<PlannedAction> plan = new ArrayList<>(List.of(new PlannedAction("go_to_place", 0, 1, HOME_WORD)));
            due(goal, c).forEach((item, count) -> portions(plan, "store_items", item, count, CompanionChests.HOME));
            CompanionAgenda.start(server, owner, goal, c, CompanionAgenda.STORE_HOME, null, plan);
            return;
        }
        keep(data, owner, goal, c);
    }

    /** The diamonds (the trip's ore) go apart from the bag, for the meeting (CompanionPlayersThings); the goal is done with them. */
    private static void keep(CompanionAgendaData data, UUID owner, Goal goal, CompanionEntity c) {
        int kept = 0;
        boolean left = false;
        for (var entry : due(goal, c).entrySet()) {
            ItemStack taken = c.work.items.takeCarried(entry.getKey(), entry.getValue());
            int total = taken.getCount();
            c.playersThings.keep(taken, null);
            kept += total - taken.getCount();
            if (!taken.isEmpty()) { c.storeLoot(taken); left = true; }
        }
        if (kept == 0) { CompanionAgenda.block(data, owner, goal, c, "не получилось отдать " + what(goal) + ": " + goal.reason); return; }
        goal.handed += kept;
        // What did not fit stays in the bag: the next second keeps it too, or stops the goal when nothing more can be kept.
        if (!left) goal.record(CompanionAgenda.HAND_OVER, 0, c.level().getGameTime(), c.getUUID(), MEETING);
        data.setDirty();
    }

    private static String id(Item item) { return BuiltInRegistries.ITEM.getKey(item).toString(); }

    /** A give or store order takes at most a stack ({@link #PORTION}): more of one ore goes in several orders. */
    private static void portions(List<PlannedAction> plan, String action, Item item, int count, String location) {
        for (int left = count; left > 0; left -= PORTION) plan.add(new PlannedAction(action, 0, Math.min(left, PORTION), id(item), "auto", location));
    }

    /**
     * The walk home with the diamonds is over. What the server confirmed went into the chest whatever else happened: the goal counts it, and with the bag
     * empty of diamonds it is done. What did not fit, or no way home, is kept for the meeting at the next second (the home is tried once).
     */
    static void storedAtHome(CompanionAgendaData data, Goal goal, CompanionEntity c, long workId) {
        var result = c.workResult(workId);
        if (deposited(result, goal)) {
            goal.thrown(result);
            if (dueCount(goal, c) == 0) goal.record(CompanionAgenda.HAND_OVER, result.evidence().workId(), c.level().getGameTime(), c.getUUID(), CHEST);
        }
        data.setDirty();
    }

    /** A store_items of what the goal delivers into the home that the server confirmed, wholly or in part (the part is in the evidence). */
    private static boolean deposited(CompanionActionResult result, Goal goal) {
        var facts = result == null ? null : result.evidence();
        return facts != null && "store_items".equals(facts.action()) && delivers(goal, facts.item()) && facts.count() > 0;
    }

    private static boolean delivers(Goal goal, String item) { return delivered(goal).stream().anyMatch(each -> id(each).equals(item)); }

    /**
     * A delivery whose step ended without the goal noting it (a reload, a neutral finish): the throw or the deposit the server confirmed, with the bag empty
     * of diamonds since. The saved result of the last work is the evidence, not the empty bag alone.
     */
    static void recordDelivered(Goal goal, CompanionEntity c, UUID owner, CompanionFacts facts) {
        if (goal.handedOver() || !CompanionAgendaTrip.mine(goal.playbook()) || dueCount(goal, c) > 0) return;
        var result = c.completedWorkResult();
        long now = c.level().getGameTime();
        if (goal.counter(CompanionAgenda.HAND_OVER)[0] > 0 && thrown(result, owner, goal)) {
            goal.thrown(result);
            goal.record(CompanionAgenda.HAND_OVER, result.evidence().workId(), now, c.getUUID());
        } else if (goal.counter(CompanionAgenda.STORE_HOME)[0] > 0 && deposited(result, goal)) {
            goal.thrown(result);
            goal.record(CompanionAgenda.HAND_OVER, result.evidence().workId(), now, c.getUUID(), CHEST);
        }
    }

    /** A give_items of what the goal delivers to the owner that the server confirmed: the drop was thrown. */
    static boolean thrown(CompanionActionResult result, UUID owner, Goal goal) {
        var facts = result == null || !result.success() ? null : result.evidence();
        return facts != null && "give_items".equals(facts.action()) && delivers(goal, facts.item()) && facts.count() > 0 && owner.equals(facts.recipient());
    }

    /**
     * The hand-over step is over. What was thrown is gone from the bag whatever else happened (a cancel, a fight, a reload), so the confirmed
     * throw is recorded even from a neutral finish; with diamonds picked up since, the next second hands those over too. Without a throw
     * only a refusal of the mechanics counts.
     */
    static void handedOver(CompanionAgendaData data, UUID owner, Goal goal, CompanionEntity c, long workId, boolean neutral, CompanionPlanRunner.Outcome outcome, Throwable error) {
        int[] counter = goal.counter(CompanionAgenda.HAND_OVER);
        var result = c.workResult(workId);
        if (thrown(result, owner, goal)) {
            counter[1] = 0; goal.reason = "";
            goal.thrown(result);
            if (dueCount(goal, c) == 0) goal.record(CompanionAgenda.HAND_OVER, result.evidence().workId(), c.level().getGameTime(), c.getUUID());
        } else if (!neutral) {
            counter[1]++;
            goal.reason = error != null ? "сбой механики, подробности в журнале диагностики." : CompanionAgenda.reason(outcome == null ? "" : outcome.report());
        }
        data.setDirty();
    }

    /**
     * The hand-over of a top-up that found no food or game gave the player fewer diamonds than the goal asked for: that is no done goal. It
     * stops and says how many of how many; the delivery is forgotten, so «продолжай» (with food in the bag) mines on instead of finding the goal handed over.
     */
    static boolean endedShort(CompanionAgendaData data, UUID owner, Goal goal, CompanionEntity c) {
        int asked = goal.book().tier(), given = goal.handed;
        if (!goal.handOverShort || given >= asked) return false;
        goal.results.removeIf(result -> CompanionAgenda.HAND_OVER.equals(result.getString("Milestone")));
        goal.counters.remove(CompanionAgenda.HAND_OVER); goal.counters.remove(CompanionAgenda.STORE_HOME);
        goal.handOverShort = false; goal.handed = 0; goal.announced = ""; goal.handOverSince = -1; goal.handOverSpent = 0;
        CompanionAgenda.block(data, owner, goal, c, "отдал " + given + " из " + asked + " алмазов: еды нет, животных поблизости тоже, а без еды вниз не пойду. Принеси еды.");
        return true;
    }
}
