package dev.aicompanion.entity;

import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.entity.CompanionAgendaData.Goal;
import dev.aicompanion.entity.CompanionMilestones.Kind;
import dev.aicompanion.entity.CompanionMilestones.Milestone;
import net.minecraft.world.item.Items;

import java.util.UUID;

/** The waits of a goal's mine step for food and game, and the iron the ore search could not reach (moved out of {@link CompanionAgenda}). */
final class CompanionAgendaWaits {
    /** A retreat that ends in a rest he cannot take (hurt, nothing to eat) is waited out this many times, a minute each, before it counts as a failure of the mine step. */
    private static final int GAME_WAITS = 4, HUNGRY_WAITS = 6, HUNGRY_WAIT_TICKS = 20 * 60;
    /** What the hunt reports when no game of the kind is in range at all (CompanionHunting.finishHunt). */
    private static final String NO_GAME = "больше не нашёл";

    private CompanionAgendaWaits() { }

    /**
     * The top-up stopped before the mine for lack of food, and the descent is not allowed without it. A hunt that found no game at all
     * changes nothing by waiting: with full health the goal stops at once and asks for food; a hurt one (or a hunt that saw game it could not
     * take) waits a minute and hunts again, a few times, before a failure counts. Game in a shut pen is the player's to give, whatever else was
     * seen and however he feels: the goal stops at once and asks for the gate.
     */
    static boolean forGame(CompanionAgendaData data, UUID owner, Goal goal, Milestone milestone, CompanionEntity c, CompanionPlanRunner.Outcome outcome, Throwable error) {
        if (milestone.kind() != Kind.EXPEDITION || error != null || outcome == null || goal.hungryWaits >= GAME_WAITS
                || outcome.skipped().stream().noneMatch(step -> "dig_for_diamonds".equals(step.type())) || !milestone.foodShort(CompanionFacts.of(c))) return false;
        // Under one missing health is no wound: passive healing (CompanionEating) has the same line, missing >= 1.
        boolean hurt = c.getMaxHealth() - c.getHealth() >= 1;
        boolean penned = outcome.report().contains(CompanionGame.PENNED);
        if (penned || outcome.report().contains(NO_GAME) && !hurt) {
            // Diamonds already in the bag (a death on the way up took the bread) are not held back behind the food: they go to the player, and the goal ends
            // with them. Only the diamond goal has them to hand over: in a gear goal they are its own material, and it stops like any other.
            if (goal.playbook().equals("find_diamonds") && CompanionFacts.of(c).carried(Items.DIAMOND) > 0) { goal.handOverShort = true; data.setDirty(); return true; }
            CompanionAgenda.block(data, owner, goal, c, penned ? "нет еды, а животные рядом заперты в загоне. Открой калитку или принеси еды, и я пойду вниз."
                    : "нет еды, а животных поблизости нет. Принеси еды, и я пойду вниз.");
            return true;
        }
        if (goal.hungryWaits++ == 0) c.autonomySay("Еды нет, а без неё вниз не пойду: подожду и поищу еду снова.");
        goal.waitUntil = c.level().getGameTime() + HUNGRY_WAIT_TICKS;
        goal.reason = (hurt ? CompanionExpeditionRetreat.NO_FOOD : "нет еды для спуска") + ": " + CompanionAgenda.reason(outcome.report());
        data.setDirty();
        return true;
    }

    /**
     * A mine step that ended in a rest he could not take (hurt, no food, a stomach too empty to mend) is no failure of the mine: a stop spent on it
     * is gone for a wound that only food heals. The goal waits a minute and tries again, a few times, and says why once.
     */
    static boolean forFood(CompanionAgendaData data, Goal goal, Milestone milestone, CompanionEntity c, CompanionPlanRunner.Outcome outcome, Throwable error) {
        if (milestone.kind() != Kind.EXPEDITION || error != null || outcome == null || goal.hungryWaits >= HUNGRY_WAITS || !outcome.report().contains(CompanionExpeditionRetreat.NO_FOOD)) return false;
        if (goal.hungryWaits++ == 0) c.autonomySay("Еды нет, а рана сама не заживает: подожду и поищу еду снова.");
        goal.waitUntil = c.level().getGameTime() + HUNGRY_WAIT_TICKS;
        goal.reason = CompanionAgenda.reason(outcome.report());
        data.setDirty();
        return true;
    }

    /**
     * The ore search came back empty for iron: none in sight (the refusal of mine_ore for ore he does not see), or seen but not safely reachable from here.
     * Only a goal that has a mine to dig has a way down to look from: without one nothing changes by asking again, and it counts as any failure.
     */
    static boolean ironOutOfReach(String report) {
        return report.contains("«железная руда»") && (report.contains(CompanionOreMining.NOT_SEEN) || report.contains("не нашёл безопасного хода"));
    }

    /**
     * The player had him throw things out (#271): a goal that stood for a full bag goes on once a cell is free; what is added to
     * the answer. After «стой» or «за мной» he only says there is room: the goal waits for «продолжай».
     */
    static String roomFreed(CompanionEntity c, boolean cellFreed) {
        var player = c.getOwnerPlayer();
        if (player == null || !cellFreed) return "";
        Goal goal = CompanionAgendaData.get(player.server).active(player.getUUID());
        if (goal == null || goal.state != CompanionAgenda.State.BLOCKED
                || !goal.reason.matches("(?is).*(?:сумка (?:полна|заполнена)|в сумке нет места).*")) return "";
        if (c.autonomy().held()) return " Место есть, скажи «продолжай».";
        var resumed = CompanionAgenda.resume(player, c);
        return resumed != null && resumed.success() ? " Продолжаю цель." : "";
    }

    /** The goal's own hunt found no cell for what the animals drop: waiting changes nothing, so it is said at once (#270). */
    static boolean forBag(CompanionAgendaData data, UUID owner, Goal goal, CompanionEntity c, Throwable error) {
        if (!c.freeCell.takeHuntShut() || error != null) return false;
        if (CompanionFacts.of(c).carried(Items.DIAMOND) > 0 && goal.playbook().equals("find_diamonds")) { goal.handOverShort = true; data.setDirty(); return true; }
        CompanionAgenda.block(data, owner, goal, c, "сумка полна, добыче с охоты некуда лечь. Освободи ячейку, и я продолжу.");
        return true;
    }
}
