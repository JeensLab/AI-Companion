package dev.aicompanion.entity;

import dev.aicompanion.entity.CompanionAgendaData.Goal;
import dev.aicompanion.entity.CompanionMilestones.Milestone;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.UUID;

/** What a long goal remembers of its own steps, so that it neither goes back to one nor speaks of it for nothing. */
final class CompanionAgendaSaid {
    /** The key in {@link Goal#reached}: the cobblestone was stocked in full and not much of it is spent. */
    static final String STOCKED = "stocked:cobblestone";
    /** Of the 64 asked for: a step on the stairs, a pillar or a pickaxe made is no reason to go and dig nine stones (game 31.12). */
    private static final int STOCK_FULL = 64, STOCK_LEFT = 48;

    private CompanionAgendaSaid() { }

    /**
     * A line that announces a step, said once for the goal: a step taken up again after another one (food, a stow, a trip for lava, the step
     * once more) is no news to the player (game 31.12: «Дальше: …» five and seven times). The written status still names the step.
     */
    static void once(Goal goal, CompanionEntity c, String line) {
        if (goal.heard.add(line)) c.autonomySay(line);
    }

    /**
     * A trip for diamonds that dug and brought none: told with the count, which only a trip with diamonds changes, so never twice the same and
     * at most once in two trips.
     */
    static void emptyTrip(Goal goal, CompanionEntity c, Milestone trip, List<Integer> before, CompanionFacts facts) {
        int have = facts.carried(Items.DIAMOND);
        // The second and third numbers of a mine step's progress: the diamonds and the opened cells it began with (Milestone.progress).
        if (CompanionAgendaMine.ironTrip(trip) || !c.diamondMine() || before == null || have > before.get(1) || facts.mineOpened() <= before.get(2)) return;
        once(goal, c, "Пусто. Алмазов " + have + ", нужно " + trip.count() + ", копаю дальше.");
    }

    /**
     * What he is at now: the step under way, which is not always the first unmet one of the list (a batch fetched from a furnace, a stow, a way
     * up, a step taken past one that waits for a furnace; game 31.12: «Сейчас: огниво» over a walk to the furnace). Between two steps — the next.
     */
    static String current(UUID owner, Goal goal, CompanionFacts facts) {
        var step = CompanionAgenda.stepUnderWay(owner, goal);
        if (step != null) {
            if (step.mined() != null) return step.mined().label(goal.fallback);
            Milestone at = goal.book().milestone(step.key());
            if (at != null) return at.label(goal.fallback);
            String doing = switch (step.key()) {
                case CompanionAgenda.COLLECT -> "забираю готовое из печи";
                case CompanionAgendaStow.STOW -> "складываю лишнее в сундук";
                case CompanionAgenda.ASCEND -> "поднимаюсь на поверхность";
                case CompanionAgenda.SHIELD -> "делаю щит";
                case CompanionAgenda.HAND_OVER -> "несу тебе алмазы";
                case CompanionAgenda.STORE_HOME -> "несу алмазы в сундук дома";
                case CompanionLavaTrip.STEP -> "ищу лаву под землёй";
                default -> null;
            };
            if (doing != null) return doing;
        }
        Milestone next = CompanionAgenda.next(goal, facts);
        return next == null ? "проверяю" : next.label(goal.fallback);
    }

    /** The milestone of the list that {@link #current} speaks of; null when what he is at is none of them. */
    static String currentKey(UUID owner, Goal goal, CompanionFacts facts) {
        var step = CompanionAgenda.stepUnderWay(owner, goal);
        if (step != null) return step.mined() != null ? step.mined().key() : step.key();
        Milestone next = CompanionAgenda.next(goal, facts);
        return next == null ? null : next.key();
    }

    /** «Продолжай» to one already at work: the goal and the step he is at, not the whole list (that is «что делаешь»). */
    static String brief(UUID owner, Goal goal, CompanionFacts facts) {
        String title = "Цель «" + goal.title() + "»";
        return goal.state == CompanionAgenda.State.PAUSED_DANGER ? title + ": сначала разберусь с опасностью."
                : title + ". Сейчас: " + current(owner, goal, facts) + ".";
    }

    static void keepStock(CompanionAgendaData data, Goal goal, CompanionFacts facts) {
        int have = facts.carried(Items.COBBLESTONE);
        if (have >= STOCK_FULL ? goal.reached.add(STOCKED) : have < STOCK_LEFT && goal.reached.remove(STOCKED)) data.setDirty();
    }
}
