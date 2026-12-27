package dev.aicompanion.entity;

import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.entity.CompanionAgendaData.Goal;
import dev.aicompanion.entity.CompanionMilestones.Kind;
import dev.aicompanion.entity.CompanionMilestones.Milestone;
import dev.aicompanion.entity.CompanionMilestones.Tier;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.UUID;

/**
 * Diamonds for the gear of a big goal come out of the mine, as for find_diamonds: ore is rarely in sight from the surface. With the mine off in
 * the settings, or out of the overworld, they are looked for by sight as before. Iron gear replaces diamond only once the mine refuses for good.
 */
final class CompanionAgendaMine {
    private CompanionAgendaMine() { }

    /** Said after «не вижу алмазной руды» of an ordinary search: the words that send him down the mine for them. Empty where he cannot go. */
    static String hint(CompanionEntity c, int wanted) {
        if (!c.diamondMine() || c.level().dimension() != Level.OVERWORLD) return "";
        int count = Math.clamp(wanted, 1, CompanionPlaybooks.DIAMONDS_MAX);
        String word = count % 10 == 1 && count != 11 ? "алмаз" : count % 10 >= 2 && count % 10 <= 4 && (count < 12 || count > 14) ? "алмаза" : "алмазов";
        return " За алмазами схожу в шахту: скажи «добудь " + count + " " + word + "».";
    }

    /** The milestone as the goal works at it now: its diamonds as a mine step, any other as it is. */
    static Milestone form(Goal goal, CompanionEntity c, Milestone milestone, CompanionFacts facts) {
        return milestone.concernsDiamonds(goal.fallback) && c.diamondMine() && c.level().dimension() == Level.OVERWORLD
                ? milestone.mined(facts, goal.fallback, goal.book().milestones()) : milestone;
    }

    /** The mine of this goal that still has diamonds to bring, for the iron that lies down the same stairs; null when it has none. */
    static Milestone trip(Goal goal, CompanionEntity c, CompanionFacts facts) {
        List<Milestone> all = goal.book().milestones();
        for (Milestone milestone : all) {
            Milestone form = form(goal, c, milestone, facts);
            if (form.kind() == Kind.EXPEDITION && form.supported() && !form.satisfied(facts, goal.fallback, all)) return form;
        }
        return null;
    }

    static boolean gear(Milestone milestone) { return milestone.kind() == Kind.EXPEDITION && milestone.tier() == Tier.DIAMOND; }

    /**
     * Counts a mine step that left the milestone unmet; true once there were too many. For gear it is the trips in a row without a diamond that
     * count: its twenty-nine take more steps than one. The diamond goal keeps counting every step, as before.
     */
    static boolean capped(Goal goal, Milestone milestone, List<Integer> before, CompanionFacts facts) {
        int[] steps = goal.counter(CompanionAgenda.MINE_STEPS);
        // The second number of a mine step's progress is the diamonds in the bag as it began (Milestone.progress).
        if (gear(milestone) && before != null && facts.carried(Items.DIAMOND) > before.get(1)) steps[0] = 0;
        else steps[0]++;
        return steps[0] >= CompanionAgenda.MAX_MINE_STEPS;
    }

    /**
     * A mine that will not do: its stop is final, or the trips are used up, and the gear is made of iron from here on. Anything else may pass
     * (no place for an entrance right here, nothing to dig with, a kit that failed before the way down), and the diamond goal has nothing else
     * to make: the goal stops and says why, and «продолжай» tries again.
     */
    static void giveUp(CompanionAgendaData data, UUID owner, Goal goal, CompanionEntity c, Milestone milestone, CompanionPlanRunner.Outcome outcome, String why) {
        boolean spent = c.mineSite().stopFinal() || goal.counter(CompanionAgenda.MINE_STEPS)[0] >= CompanionAgenda.MAX_MINE_STEPS;
        if (!gear(milestone) || !spent || outcome == null || outcome.skipped().stream().anyMatch(step -> "dig_for_diamonds".equals(step.type()))) {
            CompanionAgenda.block(data, owner, goal, c, why);
            return;
        }
        goal.fallback = true;
        goal.counter(milestone.key())[1] = 0;
        // The refusal of this mine is spent on the diamonds: the iron looked for next is not stopped by it.
        c.mineSite().stopForgotten();
        // Iron is looked for by sight, and nothing is in sight from a tunnel: up his own stairs first (nothing to do on the surface).
        goal.ascendForWood = true;
        data.setDirty();
        c.autonomySay("Алмазов добыть не вышло: " + goal.reason + " Сделаю снаряжение из железа.");
    }

    /**
     * The charcoal for the kit's torches still cooks in his own furnace: he waits for it above. The kit planned anew would fell for the same
     * charcoal once more, and stopped the goal at «не нашёл доступного дерева» with the first eight logs cooking beside him. A trip as he is waits for nothing.
     */
    static boolean torchesCooking(Goal goal, CompanionEntity c, Milestone pick, CompanionFacts facts) {
        return !goal.mineAsIs && !facts.belowMine() && c.level() instanceof net.minecraft.server.level.ServerLevel level
                && c.batches().cookingOutputs(level).stream().anyMatch(output -> pick.torchesFrom(output, facts));
    }
}
