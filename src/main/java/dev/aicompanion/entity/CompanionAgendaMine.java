package dev.aicompanion.entity;

import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionAgendaData.Goal;
import dev.aicompanion.entity.CompanionMilestones.Kind;
import dev.aicompanion.entity.CompanionMilestones.Milestone;
import dev.aicompanion.entity.CompanionMilestones.Tier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Diamonds for the gear of a big goal come out of the mine, as for find_diamonds: ore is rarely in sight from the surface. With the mine off in
 * the settings, or out of the overworld, they are looked for by sight as before. Iron gear replaces diamond only once the mine refuses for good.
 */
final class CompanionAgendaMine {
    /** Trips in a row that brought no iron before the goal asks for it: iron lies everywhere a mine goes, fifty such trips are hours of nothing. */
    private static final int IRON_TRIPS = 5;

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

    /**
     * The mine that brings what this goal lacks under the ground: its diamonds, with the iron that lies down the same stairs; once they are in,
     * a trip for the iron of the stages still ahead. While the diamonds wait for their iron pickaxe, the trip is for its iron alone. Null when
     * neither is wanted or he does not go down.
     */
    static Milestone trip(Goal goal, CompanionEntity c, CompanionFacts facts) {
        List<Milestone> all = goal.book().milestones();
        Set<String> held = CompanionAgendaDetour.held(goal, facts);
        boolean pickaxeFirst = c.diamondMine() && c.level().dimension() == Level.OVERWORLD && pickaxeAwaited(goal, facts) != null;
        for (Milestone milestone : all) {
            if (pickaxeFirst || held.contains(milestone.key())) continue;
            Milestone form = form(goal, c, milestone, facts);
            if (form.kind() == Kind.EXPEDITION && form.supported() && !form.satisfied(facts, goal.fallback, all)) return form;
        }
        int raw = iron(goal, facts) - facts.carried(Items.IRON_INGOT);
        if (!c.diamondMine() || c.level().dimension() != Level.OVERWORLD || raw <= facts.carried(Items.RAW_IRON)) return null;
        return new Milestone("expedition:iron", Kind.EXPEDITION, null, null, Items.RAW_IRON, raw, "добыть железо: " + raw, true);
    }

    /** The iron pickaxe still to be made while diamonds are still to be dug: no pickaxe he has takes them. Null otherwise, and when put aside. */
    private static Milestone pickaxeAwaited(Goal goal, CompanionFacts facts) {
        List<Milestone> all = goal.book().milestones();
        Set<String> held = CompanionAgendaDetour.held(goal, facts);
        if (all.stream().noneMatch(milestone -> (milestone.kind() == Kind.EXPEDITION || milestone.concernsDiamonds(goal.fallback))
                && !milestone.satisfied(facts, goal.fallback, all))) return null;
        return all.stream().filter(milestone -> milestone.key().equals("piece:iron:pickaxe") && !held.contains(milestone.key())
                && !milestone.satisfied(facts, goal.fallback, all)).findFirst().orElse(null);
    }

    /** Iron ingots the unmet milestones of the goal are still to be made of; while the diamonds wait for their pickaxe, the pickaxe's alone. */
    private static int iron(Goal goal, CompanionFacts facts) {
        Milestone pickaxe = pickaxeAwaited(goal, facts);
        if (pickaxe != null) return pickaxe.iron(facts, goal.fallback);
        List<Milestone> all = goal.book().milestones();
        Set<String> held = CompanionAgendaDetour.held(goal, facts);
        int pieces = 0, material = 0, rest = 0;
        for (Milestone milestone : all) {
            if (held.contains(milestone.key()) || milestone.satisfied(facts, goal.fallback, all)) continue;
            // The material counts every piece still to be made of it, the ones put aside too: it is not brought for them twice.
            if (milestone.kind() == Kind.MATERIALS && CompanionMilestones.effective(milestone.tier(), goal.fallback) == Tier.IRON)
                material = milestone.method(facts, goal.fallback, all).getFirst().count();
            else if (milestone.kind() == Kind.PIECE) pieces += milestone.iron(facts, goal.fallback);
            else rest += milestone.iron(facts, goal.fallback);
        }
        return Math.max(pieces, material) + rest;
    }

    static boolean ironTrip(Milestone milestone) { return milestone.kind() == Kind.EXPEDITION && milestone.item() == Items.RAW_IRON; }

    /** A trip the goal's book has no milestone for: the run keeps it, to be judged by it. */
    static boolean own(Milestone milestone) { return gear(milestone) || ironTrip(milestone); }

    static String words(Milestone milestone) { return ironTrip(milestone) ? "За железом схожу в шахту." : "За алмазами схожу в шахту."; }

    /** The dig step of a goal's mine told how much iron to bring up with it ({@link CompanionExpeditionOre#IRON}); a shield wants an ingot too. */
    static List<PlannedAction> withIron(Goal goal, Milestone milestone, CompanionFacts facts, List<PlannedAction> plan) {
        // «Добудь N алмазов» is an order for diamonds: nothing else is taken on the way to them. A trip for their pickaxe's iron is told as any other.
        if (milestone.kind() != Kind.EXPEDITION || goal.playbook().equals("find_diamonds") && !ironTrip(milestone)) return plan;
        boolean shield = facts.carried(Items.SHIELD) == 0 && facts.worn(EquipmentSlot.OFFHAND) != Items.SHIELD;
        int iron = iron(goal, facts) + (shield && !ironTrip(milestone) ? 1 : 0);
        String item = (ironTrip(milestone) ? CompanionExpeditionOre.IRON_ONLY : CompanionExpeditionOre.IRON) + iron;
        return iron == 0 ? plan : plan.stream().map(step -> "dig_for_diamonds".equals(step.type()) ? new PlannedAction(step.type(), 0, step.count(), item, step.slot()) : step).toList();
    }

    static boolean gear(Milestone milestone) { return milestone.kind() == Kind.EXPEDITION && milestone.tier() == Tier.DIAMOND; }

    /** The trip of a gear or of iron came back with some of what it went for. */
    private static boolean gained(Milestone milestone, List<Integer> before, CompanionFacts facts) {
        // The second number of a mine step's progress is what of its item was in the bag as it began (Milestone.progress).
        return own(milestone) && before != null && facts.carried(milestone.item()) > before.get(1);
    }

    /** Such a trip starts the count of the empty ones anew, and iron brought starts the tries of the stages that wait for it anew. */
    static void brought(Goal goal, Milestone milestone, List<Integer> before, CompanionEntity c) {
        CompanionFacts facts = CompanionFacts.of(c);
        // The third number of a mine step's progress is the cells the mine had opened as it began (Milestone.progress).
        if (ironTrip(milestone)) goal.ironDug = before != null && c.mineSite().openedTotal() > before.get(2);
        if (!gained(milestone, before, facts)) return;
        anew(goal);
        if (ironTrip(milestone))
            for (Milestone stage : goal.book().milestones()) if (stage.iron(facts, goal.fallback) > 0) goal.counter(stage.key())[0] = 0;
    }

    /** Both counts of empty mine trips start over. */
    static void anew(Goal goal) {
        goal.counter(CompanionAgenda.MINE_STEPS)[0] = 0;
        goal.counter(CompanionAgenda.MINE_IRON)[0] = 0;
    }

    /**
     * Counts a mine step that left the milestone unmet; true once there were too many. For gear and iron it is the trips in a row that brought
     * none that count: twenty-nine diamonds take more steps than one. The diamond goal keeps counting every step, as before.
     * A trip for iron that ended at the top, short of its kit, is not one: he is not to say that he went down.
     */
    static boolean capped(Goal goal, Milestone milestone, List<Integer> before, CompanionFacts facts, CompanionPlanRunner.Outcome outcome) {
        if (ironTrip(milestone) && stayedUp(outcome)) return false;
        int[] steps = goal.counter(ironTrip(milestone) ? CompanionAgenda.MINE_IRON : CompanionAgenda.MINE_STEPS);
        if (!gained(milestone, before, facts)) steps[0]++;
        return steps[0] >= (ironTrip(milestone) ? IRON_TRIPS : CompanionAgenda.MAX_MINE_STEPS);
    }

    /** The plan stopped before its dig. */
    private static boolean stayedUp(CompanionPlanRunner.Outcome outcome) {
        return outcome != null && outcome.skipped().stream().anyMatch(step -> "dig_for_diamonds".equals(step.type()));
    }

    /** Why the goal stops once {@link #capped}. */
    static String tooMany(Milestone milestone, String why) {
        return ironTrip(milestone) ? "сходил в шахту " + IRON_TRIPS + " раз, а железа не нашёл. Принеси железа или покажи, где руда."
                : "слишком много заходов в шахту без алмазов (" + CompanionAgenda.MAX_MINE_STEPS + "): " + why;
    }

    /**
     * A mine that will not do: its stop is final, or the trips are used up, and the gear is made of iron from here on. Anything else may pass
     * (no place for an entrance right here, nothing to dig with, a kit that failed before the way down), and the diamond goal has nothing else
     * to make: the goal stops and says why, and «продолжай» tries again.
     */
    static void giveUp(CompanionAgendaData data, UUID owner, Goal goal, CompanionEntity c, Milestone milestone, CompanionPlanRunner.Outcome outcome, String why) {
        boolean spent = c.mineSite().stopFinal() || goal.counter(CompanionAgenda.MINE_STEPS)[0] >= CompanionAgenda.MAX_MINE_STEPS;
        if (!gear(milestone) || !spent || outcome == null || stayedUp(outcome)) {
            // The label is said by the detour itself.
            // A mine that gave up for good with him still down there stops the goal: he is stuck, and that is said at once.
            if (milestone.kind() == Kind.EXPEDITION && c.mineSite().stopFinal() && CompanionFacts.of(c).belowMine()
                    || !CompanionAgendaDetour.setAside(goal, c, milestone, why.startsWith(milestone.label(goal.fallback) + ": ") ? why.substring(milestone.label(goal.fallback).length() + 2) : why))
                CompanionAgenda.block(data, owner, goal, c, why);
            return;
        }
        CompanionAgendaDetour.tierChanged(goal);
        goal.fallback = true;
        goal.counter(milestone.key())[1] = 0;
        // The trips spent on diamonds are not counted against the iron.
        anew(goal);
        // The refusal of this mine is spent on the diamonds: the iron looked for next is not stopped by it.
        c.mineSite().stopForgotten();
        // Iron is looked for by sight, and nothing is in sight from a tunnel: up his own stairs first (nothing to do on the surface).
        goal.ascendForWood = true;
        data.setDirty();
        c.autonomySay("Алмазов добыть не вышло: " + goal.reason + " Сделаю снаряжение из железа.");
    }

    /**
     * A cooked batch waits while he is down in his mine and the next step digs on there without it: fetching it is the whole way up and a new way
     * down (ticket 393). Reads only; false leaves the collection where it was, ahead of every other step, the end of the goal included.
     */
    static boolean batchWaits(Goal goal, CompanionEntity c, net.minecraft.server.level.ServerLevel level) {
        CompanionFacts facts = CompanionFacts.of(c).withShieldTrekSpent(goal.shieldTrek);
        if (!facts.belowMine() || goal.ascendForWood || goal.handOverShort) return false;
        Milestone pick = CompanionAgenda.pick(goal, facts, c);
        if (pick == null || pick.doneAbove(facts, goal.fallback)) return false;
        Milestone trip = goal.descendForOre ? trip(goal, c, facts) : null, dig = trip != null ? trip : form(goal, c, pick, facts);
        if (dig.kind() != Kind.EXPEDITION) return false;
        return c.batches().readyOutputs(level).stream().noneMatch(output -> pick.dependsOn(output, facts, goal.fallback)
                || dig.dependsOn(output, facts, goal.fallback) || dig.torchesOut(output, facts) || ironTrip(dig) && output == Items.IRON_INGOT);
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
