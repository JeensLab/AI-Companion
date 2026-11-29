package dev.aicompanion.entity;

import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionAgendaData.Goal;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** The last step of the diamond goal: the diamonds go to the player and the confirmed throw ends it (moved out of {@link CompanionAgenda}). */
final class CompanionAgendaDiamonds {
    private CompanionAgendaDiamonds() { }

    /** A step of the diamond goal is running for the player right now: what it crafts and sets down in it is the goal's own. */
    static boolean goalRuns(MinecraftServer server, UUID owner) {
        Goal goal = CompanionAgenda.goal(server, owner);
        return goal != null && goal.playbook().equals("find_diamonds") && CompanionAgenda.running(owner);
    }

    /**
     * The mined diamonds go to the player by the ordinary give_items (a real drop at his feet); his tools stay in the bag. A player who is away
     * (offline, in another dimension) is waited for like any wait of the goal, and counts as no failure.
     */
    static void handOver(MinecraftServer server, CompanionAgendaData data, UUID owner, Goal goal, CompanionEntity c, int diamonds) {
        int[] counter = goal.counter(CompanionAgenda.HAND_OVER);
        if (counter[1] >= CompanionAgenda.MAX_FAILURES) { CompanionAgenda.block(data, owner, goal, c, "не получилось отдать алмазы: " + goal.reason); return; }
        ServerPlayer player = server.getPlayerList().getPlayer(owner);
        if (player == null || player.level() != c.level()) { CompanionAgenda.waiting(data, owner, goal, c, "жду, пока ты будешь рядом, чтобы отдать алмазы"); return; }
        if (!CompanionAgenda.HAND_OVER.equals(goal.announced)) { c.autonomySay("Алмазы добыты, несу их тебе."); goal.announced = CompanionAgenda.HAND_OVER; }
        // Attempts are saved with the goal: a reload after the throw finds out from them that a hand-over was under way.
        counter[0]++;
        data.setDirty();
        List<PlannedAction> plan = new ArrayList<>();
        // From the pit the way to the player is his own stairs, not a dig toward him: the give starts on the surface. After a try that failed the
        // next goes by the give's own way to him, and so on in turn (run s7-n1/void-2: under a ledge by a lake, «путь наверх закрыт» three
        // times over, and the give that might have walked there was never tried).
        if (CompanionFacts.of(c).belowMine() && counter[1] % 2 == 0) plan.add(new PlannedAction("dig_for_diamonds", 0, 1, CompanionExpedition.SURFACE));
        plan.add(new PlannedAction("give_items", 0, diamonds, "minecraft:diamond", "auto"));
        CompanionAgenda.start(server, owner, goal, c, CompanionAgenda.HAND_OVER, null, plan);
    }

    /** A give_items of diamonds to the owner that the server confirmed: the drop was thrown. */
    static boolean thrown(CompanionActionResult result, UUID owner) {
        var facts = result == null || !result.success() ? null : result.evidence();
        return facts != null && "give_items".equals(facts.action()) && "minecraft:diamond".equals(facts.item()) && facts.count() > 0 && owner.equals(facts.recipient());
    }

    /**
     * The hand-over step is over. What was thrown is gone from the bag whatever else happened (a cancel, a fight, a reload), so the confirmed
     * throw is recorded even from a neutral finish; with diamonds picked up since, the next second hands those over too. Without a throw
     * only a refusal of the mechanics counts.
     */
    static void handedOver(CompanionAgendaData data, UUID owner, Goal goal, CompanionEntity c, long workId, boolean neutral, CompanionPlanRunner.Outcome outcome, Throwable error) {
        int[] counter = goal.counter(CompanionAgenda.HAND_OVER);
        var result = c.workResult(workId);
        if (thrown(result, owner)) {
            counter[1] = 0; goal.reason = "";
            goal.thrown(result);
            if (CompanionFacts.of(c).carried(Items.DIAMOND) == 0) goal.record(CompanionAgenda.HAND_OVER, result.evidence().workId(), c.level().getGameTime(), c.getUUID());
        } else if (!neutral) {
            counter[1]++;
            goal.reason = error != null ? "сбой механики, подробности в журнале диагностики." : CompanionAgenda.reason(outcome == null ? "" : outcome.report());
        }
        data.setDirty();
    }

    /**
     * The hand-over of a top-up that found no food or game gave the player fewer diamonds than the goal asked for: that is no done goal. It
     * stops and says how many of how many; the throw is forgotten, so «продолжай» (with food in the bag) mines on instead of finding the goal handed over.
     */
    static boolean endedShort(CompanionAgendaData data, UUID owner, Goal goal, CompanionEntity c) {
        int asked = goal.book().tier(), given = goal.handed;
        if (!goal.handOverShort || given >= asked) return false;
        goal.results.removeIf(result -> CompanionAgenda.HAND_OVER.equals(result.getString("Milestone")));
        goal.counters.remove(CompanionAgenda.HAND_OVER);
        goal.handOverShort = false; goal.handed = 0; goal.announced = "";
        CompanionAgenda.block(data, owner, goal, c, "отдал " + given + " из " + asked + " алмазов: еды нет, животных поблизости тоже, а без еды вниз не пойду. Принеси еды.");
        return true;
    }
}
