package dev.aicompanion.entity;

import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionAgendaData.Goal;
import dev.aicompanion.entity.CompanionMilestones.Kind;
import dev.aicompanion.entity.CompanionMilestones.Milestone;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The way down to where lava is heard ({@link CompanionLavaByEar}), for a goal that wants obsidian and knows of no lava: his mine, as for iron, at the
 * lava's height, over as soon as he hears some. A few trips, then he looks for it on the surface as before.
 */
final class CompanionLavaTrip {
    /** The goal's step and its counter (trips made; whether one is due), and the item of its dig step. */
    static final String STEP = "expedition:lava", ITEM = "lava";
    private static final int TRIPS = 3, DUE = 1, AS_IS = 2;
    private static final int TORCHES = 8, SEALS = 16;
    /** The obsidian work ends with this when the way to lava is down. */
    static final String BELOW = "Лавы рядом нет — поищу её под землёй, по звуку.";

    private CompanionLavaTrip() { }

    static boolean trip(CompanionWork w) { return ITEM.equals(w.requestedItem); }

    /** A goal's step is under way that may go down for lava: trips are left, and he is above its height or has a mine from there. */
    static boolean possible(CompanionEntity c) {
        CompanionLavaByEar ear = CompanionLavaByEar.of(c);
        if (!ear.on() || !c.diamondMine() || c.level().dimension() != Level.OVERWORLD || c.getServer() == null || c.getOwnerId() == null || !CompanionAgenda.running(c.getOwnerId())) return false;
        Goal goal = CompanionAgenda.goal(c.getServer(), c.getOwnerId());
        int top = c.mineSite().exists() ? c.mineSite().entrance().getY() : c.blockPosition().getY();
        return goal != null && goal.counter(STEP)[0] < TRIPS && top > ear.feet + CompanionMineSite.UNDERGROUND_DEPTH;
    }

    private static boolean wants(Milestone stage) { return stage.kind() == Kind.PORTAL || stage.kind() == Kind.STOCK && stage.item() == Items.OBSIDIAN; }

    /** The step of the goal that goes down, when one is due. */
    static boolean begin(MinecraftServer server, UUID owner, Goal goal, CompanionEntity c, Milestone pick, CompanionFacts facts) {
        int[] trips = goal.counter(STEP);
        if (trips[1] == 0) return false;
        if (!wants(pick) || trips[0] >= TRIPS) { trips[1] = 0; return false; }
        Milestone mine = new Milestone(STEP, Kind.EXPEDITION, null, null, Items.OBSIDIAN, 1, "лава под землёй", true);
        boolean kit = facts.carried(Items.TORCH) + 4 * facts.carried(Items.COAL) >= TORCHES && CompanionSeal.available(c) >= SEALS && !mine.foodShort(facts);
        List<CompanionMilestones.Step> steps = trips[1] == AS_IS || kit ? mine.nightSteps(facts) : mine.method(facts, goal.fallback, goal.book().milestones());
        List<PlannedAction> plan = new ArrayList<>(steps.subList(0, steps.size() - 1).stream().map(step -> new PlannedAction(step.type(), 0, step.count(), step.item(), step.slot())).toList());
        plan.add(new PlannedAction("dig_for_diamonds", 0, 1, ITEM));
        if (!STEP.equals(goal.announced)) c.autonomySay("Поищу лаву под землёй, по звуку.");
        goal.announced = STEP;
        CompanionAgenda.start(server, owner, goal, c, STEP, null, plan);
        return true;
    }

    /** A step is over that was the trip, or an obsidian one that ended with {@link #BELOW}: true when nothing of it counts against the goal's stage. */
    static boolean ended(CompanionAgendaData data, Goal goal, CompanionEntity c, String step, CompanionPlanRunner.Outcome outcome, Throwable error) {
        int[] trips = goal.counter(STEP);
        if (!STEP.equals(step)) {
            if (outcome == null || !outcome.report().contains(BELOW) || goal.book().milestone(step) == null || !wants(goal.book().milestone(step))) return false;
            trips[1] = DUE;
            data.setDirty();
            return true;
        }
        data.setDirty();
        // The kit did not come together: down with what he has, once.
        if (error == null && outcome != null && trips[1] != AS_IS && outcome.skipped().stream().anyMatch(skipped -> "dig_for_diamonds".equals(skipped.type()))) { trips[1] = AS_IS; return true; }
        trips[0]++;
        goal.workTicks = 0;
        boolean heard = CompanionLavaByEar.of(c).ready();
        if (!heard && trips[0] < TRIPS) return true;
        trips[1] = 0;
        // Nothing heard on any of them: the surface is next, up his own stairs.
        if (!heard && CompanionFacts.of(c).belowMine()) goal.ascendForWood = true;
        return true;
    }
}
