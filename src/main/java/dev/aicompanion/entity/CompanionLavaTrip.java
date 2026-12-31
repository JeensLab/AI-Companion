package dev.aicompanion.entity;

import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionAgendaData.Goal;
import dev.aicompanion.entity.CompanionMilestones.Kind;
import dev.aicompanion.entity.CompanionMilestones.Milestone;
import net.minecraft.core.BlockPos;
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
    /** The goal's step and its counter (what the trips have cost; whether one is due), and the item of its dig step. */
    static final String STEP = "expedition:lava", ITEM = "lava";
    /** The goal's counter: its portal found no place down in the mine. */
    static final String PORTAL_ABOVE = "portal:above";
    /**
     * Three trips with nothing heard down there, or six that led to a sound or never came to the height: a fight may drive him off on the way. Kept in the save up to {@link CompanionAgenda#MAX_ATTEMPTS}.
     */
    static final int LIMIT = CompanionAgenda.MAX_ATTEMPTS, SILENT = LIMIT / 3, HEARD = LIMIT / 6;
    /** Hunts for the trip's food that came to nothing, a minute apart, before he asks for it. */
    private static final int HUNTS = 4;
    /** One is due; due without the whole kit; none is left and he has been sent up from down there. */
    private static final int DUE = 1, AS_IS = 2, UP = 3;
    private static final int TORCHES = 8, SEALS = 16;
    /** The obsidian work ends with this when the way to lava is down. */
    static final String BELOW = "Лавы рядом нет — поищу её под землёй, по звуку.";

    private CompanionLavaTrip() { }

    static boolean trip(CompanionWork w) { return ITEM.equals(w.requestedItem); }

    /** A goal's step is under way that may go down for lava. */
    static boolean possible(CompanionEntity c) {
        if (c.getServer() == null || c.getOwnerId() == null || !CompanionAgenda.running(c.getOwnerId())) return false;
        Goal goal = CompanionAgenda.goal(c.getServer(), c.getOwnerId());
        return goal != null && left(goal, c);
    }

    /** Trips are left and allowed, and he is above the lava's height or has a mine from there (begun again deeper, it is the first entrance that counts). */
    private static boolean left(Goal goal, CompanionEntity c) {
        CompanionLavaByEar ear = CompanionLavaByEar.of(c);
        CompanionMineSite mine = c.mineSite();
        int top = !mine.exists() ? c.blockPosition().getY() : mine.origin() != null ? mine.origin().getY() : mine.entrance().getY();
        return ear.on() && c.diamondMine() && c.level().dimension() == Level.OVERWORLD && goal.counter(STEP)[0] < LIMIT && top > ear.feet + CompanionMineSite.UNDERGROUND_DEPTH;
    }

    private static boolean wants(Milestone stage) { return stage.kind() == Kind.PORTAL || stage.kind() == Kind.STOCK && stage.item() == Items.OBSIDIAN; }

    private static Milestone mine() { return new Milestone(STEP, Kind.EXPEDITION, null, null, Items.OBSIDIAN, 1, "лава под землёй", true); }

    /** The step of the goal that goes down, when one is due. */
    static boolean begin(MinecraftServer server, UUID owner, Goal goal, CompanionEntity c, Milestone pick, CompanionFacts facts) {
        int[] trips = goal.counter(STEP);
        if (trips[1] != DUE && trips[1] != AS_IS) return false;
        if (!wants(pick) || !left(goal, c)) { trips[1] = 0; return false; }
        Milestone mine = mine();
        boolean fed = !mine.foodShort(facts);
        boolean kit = facts.carried(Items.TORCH) + 4 * facts.carried(Items.COAL) >= TORCHES && CompanionSeal.available(c) >= SEALS;
        List<CompanionMilestones.Step> steps = fed && (trips[1] == AS_IS || kit) ? mine.nightSteps(facts) : mine.method(facts, goal.fallback, goal.book().milestones());
        List<PlannedAction> plan = new ArrayList<>(steps.subList(0, steps.size() - 1).stream().map(step -> new PlannedAction(step.type(), 0, step.count(), step.item(), step.slot())).toList());
        plan.add(new PlannedAction("dig_for_diamonds", 0, 1, ITEM));
        if (!STEP.equals(goal.announced)) CompanionAgendaSaid.once(goal, c, "Поищу лаву под землёй, по звуку.");
        goal.announced = STEP;
        CompanionLavaByEar.of(c).tripBegins();
        CompanionAgenda.start(server, owner, goal, c, STEP, null, plan, mine);
        return true;
    }

    /** A goal's portal is due and he stands apart from the player: with no place by the player he may build it where he is himself. */
    static boolean apart(CompanionEntity c, BlockPos player) { return c.getOwnerId() != null && CompanionAgenda.running(c.getOwnerId()) && !player.closerThan(c.blockPosition(), 2); }

    /** The build found no place for the portal down there: from now on it is a thing of the surface, whether or not the player is below. */
    static boolean noPortalBelow(Goal goal, Milestone stage, String report) {
        if (stage.kind() != Kind.PORTAL || !report.contains(CompanionPortalBuild.NO_PLACE) && !report.contains(CompanionPortalBuild.NO_WAY) && !report.contains(CompanionPortalBuild.NO_PROP)) return false;
        goal.counter(PORTAL_ABOVE)[0] = 1;
        return true;
    }

    /** Refused below once, and the obsidian for it is with him or in the frame begun: up first. */
    static boolean portalAbove(Goal goal, Milestone stage, CompanionFacts facts) {
        return stage.kind() == Kind.PORTAL && goal.counter(PORTAL_ABOVE)[0] > 0 && facts.carried(Items.OBSIDIAN) + facts.inFrame() >= CompanionPortalBuild.OBSIDIAN;
    }

    /** A step is over that was the trip, or an obsidian one that found no lava: true when nothing of it counts against the goal's stage. */
    static boolean ended(CompanionAgendaData data, UUID owner, Goal goal, CompanionEntity c, String step, CompanionPlanRunner.Outcome outcome, Throwable error) {
        int[] trips = goal.counter(STEP);
        CompanionFacts facts = CompanionFacts.of(c);
        if (!STEP.equals(step)) {
            Milestone stage = goal.book().milestone(step);
            if (outcome == null || stage == null || !wants(stage)) return false;
            if (outcome.report().contains(BELOW)) trips[1] = DUE;
            // Down there with no trip left: nothing is looked for from the bottom of a mine, so up first, once.
            else if (outcome.failed() && trips[0] > 0 && trips[1] != UP && facts.belowMine() && !left(goal, c)) { trips[1] = UP; goal.ascendForWood = true; }
            else return false;
            data.setDirty();
            return true;
        }
        data.setDirty();
        if (error == null && outcome != null) {
            Milestone mine = mine();
            if (CompanionAgendaWaits.forBag(data, owner, goal, mine, c, null)) return true;
            if (outcome.report().contains(CompanionExpeditionDig.BAG_FULL)) {
                CompanionAgenda.block(data, owner, goal, c, mine.label() + ": " + CompanionAgenda.reason(outcome.report()) + " Забери у меня лишнее или скажи сложить вещи в сундук.");
                return true;
            }
            // Its waits are the diamond mine's; the way down after them is this trip's own.
            boolean descends = goal.descendForOre, waits = CompanionAgendaWaits.forFood(data, goal, mine, c, outcome, null);
            goal.descendForOre = descends;
            if (waits) return true;
            boolean refused = CompanionAgendaWaits.digRefused(outcome) || outcome.skipped().stream().anyMatch(skipped -> "dig_for_diamonds".equals(skipped.type()));
            // Not down hungry: the hunt is tried again in a while, and then it is food he asks for, not lava.
            if (refused && mine.foodShort(facts)) {
                if (goal.hungryWaits++ < HUNTS) { goal.waitUntil = c.level().getGameTime() + CompanionAgendaWaits.HUNGRY_WAIT_TICKS; return true; }
                goal.hungryWaits = 0; trips[1] = 0;
                String why = "еды мало, а животных поблизости нет." + CompanionAgendaWaits.bringFood(mine, facts) + " Тогда пойду вниз за лавой.";
                Milestone stage = goal.book().milestones().stream().filter(CompanionLavaTrip::wants).filter(each -> !each.satisfied(facts, goal.fallback, goal.book().milestones())).findFirst().orElse(null);
                if (stage == null || !CompanionAgendaDetour.setAside(goal, c, stage, why)) CompanionAgenda.block(data, owner, goal, c, why);
                return true;
            }
            // The kit did not come together: down with what he has, once.
            if (refused && trips[1] != AS_IS) { trips[1] = AS_IS; return true; }
        }
        goal.hungryWaits = 0;
        CompanionLavaByEar ear = CompanionLavaByEar.of(c);
        boolean heard = ear.ready();
        trips[0] = Math.min(LIMIT, trips[0] + (heard || !ear.reached() ? HEARD : SILENT));
        goal.workTicks = 0;
        if (!heard && left(goal, c)) return true;
        trips[1] = 0;
        // Nothing heard on any of them: the surface is next, up his own stairs.
        if (!heard && facts.belowMine()) goal.ascendForWood = true;
        return true;
    }
}
