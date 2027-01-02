package dev.aicompanion.entity;

import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionAgendaData.Goal;
import dev.aicompanion.entity.CompanionMilestones.Kind;
import dev.aicompanion.entity.CompanionMilestones.Milestone;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** The waits of a goal's mine step for food and game, of any step for daylight to look for wood in, and the iron the ore search could not reach (moved out of {@link CompanionAgenda}). */
final class CompanionAgendaWaits {
    /** A retreat that ends in a rest he cannot take (hurt, nothing to eat) is waited out this many times, a minute each, before it counts as a failure of the mine step. */
    private static final int GAME_WAITS = 4, HUNGRY_WAITS = 6;
    static final int HUNGRY_WAIT_TICKS = 20 * 60;
    /** What the hunt reports when no game of the kind is in range at all (CompanionHunting.finishHunt). */
    private static final String NO_GAME = "больше не нашёл";
    /** The counter that keeps the most portions of ready food seen at a short hunt, as its failure number. */
    private static final String FOOD_SEEN = "food:short";
    /** Ways up for food in one hungry spell: the first, and one more if the hunt itself led him under the ground again. */
    private static final int FOOD_CLIMBS = 2;
    private static final String UP_FOR_FOOD = "Еды мало, а под землёй её не найти: поднимаюсь наверх поохотиться.";
    private static final String CLIMB_FAILED = "Подняться не вышло: ";

    private CompanionAgendaWaits() { }

    private static final int DAYLIGHT_WAIT_TICKS = 20 * 60;
    private static final String NIGHT = " рядом нет, а ночью далеко не пойду: подожду утра.", STORM = " рядом нет, а в грозу далеко не пойду: пережду.";

    /** What the gravel search calls itself ({@link CompanionGathering}). */
    private static final String GRAVEL = "Гравия";

    /** The wait for the morning for gravel: the step, what the bag held of its makings, whether gravel was by him. Not saved: a reload tries once. */
    record Dusk(String step, List<Integer> bag, boolean near) { }

    /**
     * Still that wait: at night, with nothing new in the bag and no gravel come up by him, the step is not run again (ticket 451: every minute
     * till day). Looked at once a minute, when the wait runs out.
     */
    static boolean stillDusk(CompanionAgendaData data, Goal goal, CompanionEntity c, Milestone pick, CompanionFacts facts) {
        Dusk dusk = goal.dusk;
        if (dusk == null) return false;
        goal.dusk = null;
        if (!c.level().isNight() || !goal.reason.startsWith(GRAVEL) || !pick.key().equals(dusk.step) || !dusk.bag.equals(bag(goal, pick, facts))) return false;
        boolean near = CompanionDigGoal.anyNear(c, CompanionGround.GRAVEL);
        if (near && !dusk.near) return false;
        goal.dusk = new Dusk(dusk.step, dusk.bag, near);
        goal.waitUntil = c.level().getGameTime() + DAYLIGHT_WAIT_TICKS;
        data.setDirty();
        return true;
    }

    /** «Продолжай» ends that wait. */
    static void askAgain(Goal goal) {
        if (goal.dusk != null) goal.waitUntil = 0;
        goal.dusk = null;
    }

    private static List<Integer> bag(Goal goal, Milestone milestone, CompanionFacts facts) {
        List<Integer> bag = new ArrayList<>(milestone.progress(facts, goal.fallback, goal.book().milestones()));
        bag.add(facts.carried(Items.GRAVEL));
        bag.add(facts.carried(Items.FLINT));
        return bag;
    }

    /**
     * A step found no tree and the night (or a thunderstorm) kept him from looking farther: a step that moved nothing on is asked again in a
     * minute, and by day he goes. No failure is counted. So with gravel, water and lava, once nothing else is left to do meanwhile.
     */
    static boolean forDaylight(CompanionAgendaData data, Goal goal, Milestone milestone, CompanionEntity c, List<Integer> before, Throwable error) {
        String what = error != null || !c.level().isNight() ? null : CompanionFarRange.heldByNight(c);
        if (what == null) return false;
        CompanionFacts facts = CompanionFacts.of(c);
        // With a bow in the bag, the arrows gone for once more do not hold the road till morning.
        if (milestone.kind() == Kind.BOW && goal.reached.contains(CompanionAgendaTogether.BOW_AGAIN) && facts.carried(Items.BOW) > 0) return false;
        var all = goal.book().milestones();
        if (before == null || milestone.satisfied(facts, goal.fallback, all) || !milestone.progress(facts, goal.fallback, all).equals(before)) return false;
        if (!what.equals(CompanionFarRange.WOOD) && !CompanionAgendaDetour.alone(goal, milestone, facts)) return false;
        String wait = what + (c.level().isThundering() ? STORM : NIGHT);
        if (!wait.equals(goal.reason)) c.autonomySay(wait);
        goal.reason = wait;
        goal.waitUntil = c.level().getGameTime() + DAYLIGHT_WAIT_TICKS;
        if (what.equals(GRAVEL)) goal.dusk = new Dusk(milestone.key(), bag(goal, milestone, facts), CompanionDigGoal.anyNear(c, CompanionGround.GRAVEL));
        data.setDirty();
        return true;
    }

    /** The words that ask the player for food: as many portions as the stage still lacks. */
    static String bringFood(Milestone stage, CompanionFacts facts) {
        int count = Math.max(1, CompanionMilestones.portionsShort(stage, facts)), last = count % 10, tens = count % 100;
        String word = last == 1 && tens != 11 ? "порцию" : last >= 2 && last <= 4 && (tens < 12 || tens > 14) ? "порции" : "порций";
        return " Принеси хотя бы " + count + " " + word + ": хлеб или жареное мясо.";
    }

    /**
     * The next step hunts, and he is under the ground, where the hunt sees no animal of the surface: up first, and the hunt from there. In his own
     * mine with an unhurt body he digs on hungry, as before. Hurt, he first lets the stomach heal what it still can. True when there is no step to
     * take now: he heals, or the ways up are spent and the goal has stopped.
     */
    static boolean hungryBelow(CompanionAgendaData data, UUID owner, Goal goal, CompanionEntity c, Milestone pick, CompanionFacts facts) {
        if (!facts.belowMine() || CompanionMilestones.portionsShort(null, facts) <= 0) goal.foodClimb = false;
        if (goal.ascendForWood) return false;
        if (!facts.belowMine()) {
            if (!pick.foodShort(facts)) goal.foodClimbs = 0;
            return false;
        }
        boolean hunts = goal.foodClimb || pick.kind() == Kind.FOOD
                || pick.foodShort(facts) && (goal.descendForOre || CompanionAgendaMine.form(goal, c, pick, facts).kind() == Kind.EXPEDITION);
        if (!hunts) return false;
        if (c.getHealth() <= CompanionCaveSense.HEALTH_WARY && c.satiety > 0) return true;
        if (goal.foodClimbs < FOOD_CLIMBS) { climbForFood(data, goal, c); return false; }
        if (!handsOverShort(data, goal, c)) CompanionAgenda.block(data, owner, goal, c, "еды мало, а я снова под землёй, хотя уже поднимался за ней." + bringFood(pick, facts));
        return true;
    }

    private static void climbForFood(CompanionAgendaData data, Goal goal, CompanionEntity c) {
        goal.ascendForWood = goal.foodClimb = true;
        // Said once: a way up cut short by a fight begins again with the same reason standing.
        if (!UP_FOR_FOOD.equals(goal.reason)) c.autonomySay(UP_FOR_FOOD);
        goal.reason = UP_FOR_FOOD;
        data.setDirty();
    }

    /** The way up is over: one for food is counted; one that did not end on the surface stops the goal, for food with only what the climb says of itself. */
    static void climbed(CompanionAgendaData data, UUID owner, Goal goal, CompanionEntity c, CompanionPlanRunner.Outcome outcome, Throwable error) {
        if (error == null && !CompanionFacts.of(c).belowMine()) {
            // The next way up, if there is one, is said anew.
            if (goal.foodClimb) { goal.foodClimbs++; goal.reason = ""; }
            return;
        }
        String why = error != null ? CompanionAgenda.MECHANICS_FAILURE : CompanionAgenda.reason(ofTheClimb(outcome.report()));
        if (goal.foodClimb) {
            if (handsOverShort(data, goal, c)) return;
            int at = why.indexOf(CLIMB_FAILED);
            why = "еды мало, а наверх на охоту не выбраться: " + (at < 0 ? why : why.substring(at + CLIMB_FAILED.length())) + bringFood(CompanionAgenda.next(goal, CompanionFacts.of(c)), CompanionFacts.of(c));
        } else {
            why = "не выбраться наверх: " + why;
            // A way up for the bow gone for once more, or for arrows only: they wait and the goal goes on.
            Milestone next = CompanionAgenda.next(goal, CompanionFacts.of(c));
            if (next != null && CompanionAgendaTogether.arrowsWait(goal, next, c, why)) return;
        }
        CompanionAgenda.block(data, owner, goal, c, why);
    }

    /** The climb's report opens with the mine's count of diamonds, which nobody asked of a way up: what says why it failed is kept. */
    private static String ofTheClimb(String report) {
        int at = report.indexOf(CLIMB_FAILED);
        return at < 0 ? report : report.substring(at + CLIMB_FAILED.length());
    }

    /** The meal for the trip is in his furnace (a fight or a long batch ended the step): it is waited for, not hunted again. */
    static boolean mealCooking(CompanionEntity c, Milestone dig, CompanionFacts facts) {
        return dig.foodShort(facts) && c.level() instanceof ServerLevel level && c.batches().cookingOutputs(level).stream().anyMatch(output -> dig.dependsOn(output, facts, false));
    }

    /** In a cave with no mine of his yet there is no way up to take, and the hunt sees no animal from it. */
    static boolean shutFromGame(CompanionEntity c) {
        return !c.mineSite().exists() && !CompanionExpeditionRecord.underSky(c.level(), c.blockPosition().above());
    }

    /** The hunt and the cooking before the rest of a trip's kit: its torches would take the coal the meat is cooked on. */
    static List<PlannedAction> foodFirst(List<PlannedAction> plan) {
        return plan.stream().sorted(java.util.Comparator.comparing(step -> !"hunt_animals".equals(step.type()) && !"smelt_items".equals(step.type()))).toList();
    }

    /** The mine without the rest of its kit, but never without food (runs 8f6339b1 and h2c: down for iron with an empty bag, hurt there with nothing to mend). */
    static List<PlannedAction> asIs(CompanionEntity c, Milestone pick, CompanionFacts facts, List<PlannedAction> plan) {
        if (!pick.foodShort(facts) || shutFromGame(c)) return List.of(plan.getLast());
        return plan.stream().filter(step -> step == plan.getLast() || "hunt_animals".equals(step.type()) || "smelt_items".equals(step.type())).toList();
    }

    /**
     * Diamonds already in the bag (a death on the way up took the bread) are not held back behind the food: they go to the player, and the goal ends
     * with them. Only the diamond goal has them to hand over: in a gear goal they are its own material, and it stops like any other.
     */
    private static boolean handsOverShort(CompanionAgendaData data, Goal goal, CompanionEntity c) {
        if (!goal.playbook().equals("find_diamonds") || CompanionFacts.of(c).carried(Items.DIAMOND) == 0) return false;
        goal.handOverShort = true;
        data.setDirty();
        return true;
    }

    /** A plan that hunts or cooks for the dig: a wounded man eats the meat raw on the way, so the dig of that plan waits for the food it was for. */
    static CompanionServerPlanPort holdDig(CompanionServerPlanPort port, Milestone mine, List<PlannedAction> plan) {
        if (mine != null && mine.kind() == Kind.EXPEDITION && plan.stream().anyMatch(step -> "hunt_animals".equals(step.type())
                || "smelt_items".equals(step.type()) && CompanionGame.ANY_MEAT.equals(step.item())))
            port.holdDigUntil(fed -> !mine.foodShort(CompanionFacts.of(fed)));
        return port;
    }

    /**
     * The top-up stopped before the mine for lack of food, and the descent is not allowed without it. A hunt that found no game at all
     * changes nothing by waiting: with full health the goal stops at once and asks for food; a hurt one (or a hunt that saw game it could not
     * take) waits a minute and hunts again, a few times, before a failure counts. Game in a shut pen is the player's to give, whatever else was
     * seen and however he feels: the goal stops at once and asks for the gate.
     */
    static boolean forGame(CompanionAgendaData data, UUID owner, Goal goal, Milestone milestone, CompanionEntity c, CompanionPlanRunner.Outcome outcome, Throwable error) {
        CompanionFacts facts = CompanionFacts.of(c);
        // Fed, or down in the mine: the hungry spell is over, the next one counts its food anew.
        if (milestone.kind() == Kind.EXPEDITION && !milestone.foodShort(facts)) goal.counters.remove(FOOD_SEEN);
        if (!digNotMade(milestone, outcome, error)) return false;
        if (!milestone.foodShort(facts)) return digRefused(outcome);
        // The food of a trip for iron is what the goal comes back to, not the search for iron that sent him.
        goal.descendForOre = true;
        // The hunt led him under the ground: it says nothing of the animals above, and the next look takes him up (hungryBelow).
        if (facts.belowMine()) return true;
        // More ready food than at any short hunt of this spell is progress: the waits and the failures count anew; «продолжай» zeroes the mark.
        // ponytail: whole portions, so the mark fits the saved failure number (0..3); it is not loaded back, a reload gives one more fresh count.
        int[] seen = goal.counter(FOOD_SEEN);
        int portions = facts.foodPoints() / 5;
        if (portions > seen[1]) {
            seen[1] = portions;
            goal.hungryWaits = goal.counter(milestone.key())[1] = 0;
        }
        if (goal.hungryWaits >= GAME_WAITS) return false;
        // Under one missing health is no wound: passive healing (CompanionEating) has the same line, missing >= 1.
        boolean hurt = c.getMaxHealth() - c.getHealth() >= 1;
        boolean penned = outcome.report().contains(CompanionGame.PENNED);
        if (penned || outcome.report().contains(NO_GAME) && !hurt) {
            if (handsOverShort(data, goal, c)) return true;
            String why = penned ? "еды мало, а животные рядом заперты в загоне. Открой калитку, и я пойду вниз. Можно и так:" + bringFood(milestone, CompanionFacts.of(c))
                    : "еды мало, а животных поблизости нет." + bringFood(milestone, CompanionFacts.of(c)) + " Тогда пойду вниз.";
            // What does not wait for the mine is done meanwhile.
            if (!CompanionAgendaDetour.setAside(goal, c, milestone, why)) CompanionAgenda.block(data, owner, goal, c, why);
            return true;
        }
        if (goal.hungryWaits++ == 0) c.autonomySay("Еды мало, а без запаса вниз не пойду: подожду и поищу еду снова.");
        goal.waitUntil = c.level().getGameTime() + HUNGRY_WAIT_TICKS;
        goal.reason = (hurt ? CompanionExpeditionRetreat.NO_FOOD : "мало еды для спуска") + ": " + CompanionAgenda.reason(outcome.report());
        data.setDirty();
        return true;
    }

    /** The dig of the plan was refused for the food ({@link #holdDig}): no trip into the mine was made. */
    static boolean digRefused(CompanionPlanRunner.Outcome outcome) {
        return outcome != null && outcome.report().contains(CompanionServerPlanPort.SHORT_FOR_DIG);
    }

    /** A mine step that did not get to its dig: refused, or skipped after a step that stopped the plan. */
    private static boolean digNotMade(Milestone milestone, CompanionPlanRunner.Outcome outcome, Throwable error) {
        return milestone.kind() == Kind.EXPEDITION && error == null && outcome != null
                && (digRefused(outcome) || outcome.skipped().stream().anyMatch(step -> "dig_for_diamonds".equals(step.type())));
    }

    /** What a goal that stops short of its dig for good adds to the reason: the food it still lacks. */
    static String askFood(Milestone milestone, CompanionEntity c, CompanionPlanRunner.Outcome outcome, Throwable error) {
        CompanionFacts facts = CompanionFacts.of(c);
        return digNotMade(milestone, outcome, error) && milestone.foodShort(facts) ? bringFood(milestone, facts) : "";
    }

    /**
     * A mine step that ended in a rest he could not take (hurt, no food, a stomach too empty to mend) is no failure of the mine: a stop spent on it
     * is gone for a wound that only food heals. Under the ground there is no food to wait for: he goes up to hunt, unless he has shut himself in from
     * the mobs. Elsewhere the goal waits a minute and tries again, a few times, and says why once.
     */
    static boolean forFood(CompanionAgendaData data, Goal goal, Milestone milestone, CompanionEntity c, CompanionPlanRunner.Outcome outcome, Throwable error) {
        if (milestone.kind() != Kind.EXPEDITION || error != null || outcome == null || !outcome.report().contains(CompanionExpeditionRetreat.NO_FOOD)) return false;
        goal.descendForOre = true;
        if (goal.foodClimbs < FOOD_CLIMBS && CompanionFacts.of(c).belowMine() && !outcome.report().contains(CompanionExpeditionRetreat.SHELTERED)) {
            climbForFood(data, goal, c);
            return true;
        }
        if (goal.hungryWaits >= HUNGRY_WAITS) return false;
        if (goal.hungryWaits++ == 0) c.autonomySay("Еды нет, а рана сама не заживает: подожду и поищу еду снова.");
        goal.waitUntil = c.level().getGameTime() + HUNGRY_WAIT_TICKS;
        goal.reason = CompanionAgenda.reason(outcome.report());
        data.setDirty();
        return true;
    }

    /**
     * The ore search came back empty for iron: none in sight (the refusal of mine_ore for ore he does not see), or seen but not to be taken from here
     * (no safe way, over lava, by a fall or a spring he cannot plug). A full bag or no pickaxe is not this.
     * Only a goal that has a mine to dig has a way down to look from: without one nothing changes by asking again, and it counts as any failure.
     */
    static boolean ironOutOfReach(String report) {
        return report.contains("«железная руда»") && (report.contains(CompanionOreMining.NOT_SEEN) || report.contains(CompanionOreMining.NO_MORE) || report.contains("не нашёл безопасного хода"));
    }

    static boolean fullBag(String reason) { return reason.matches("(?isu).*(?:сумка (?:полна|заполнена|забита)|в сумке нет места).*"); }

    /**
     * The player had him throw things out (#271): a goal that stood for a full bag goes on once a cell is free; what is added to
     * the answer. After «стой» or «за мной» he only says there is room: the goal waits for «продолжай».
     */
    static String roomFreed(CompanionEntity c, boolean cellFreed) {
        var player = c.getOwnerPlayer();
        if (player == null || !cellFreed) return "";
        Goal goal = CompanionAgendaData.get(player.server).active(player.getUUID());
        if (goal == null || goal.state != CompanionAgenda.State.BLOCKED
                || !fullBag(goal.reason)) return "";
        if (c.autonomy().held()) return " Место есть, скажи «продолжай».";
        var resumed = CompanionAgenda.resume(player, c);
        return resumed != null && resumed.success() ? " Продолжаю цель." : "";
    }

    /** The goal's own hunt found no cell for what the animals drop: waiting changes nothing, so it is said at once (#270). */
    static boolean forBag(CompanionAgendaData data, UUID owner, Goal goal, Milestone milestone, CompanionEntity c, Throwable error) {
        if (!c.freeCell.takeHuntShut() || error != null) return false;
        if (CompanionFacts.of(c).carried(Items.DIAMOND) > 0 && goal.playbook().equals("find_diamonds")) { goal.handOverShort = true; data.setDirty(); return true; }
        String why = "сумка полна, добыче с охоты некуда лечь.";
        if (CompanionAgendaTogether.arrowsWait(goal, milestone, c, why)) data.setDirty();
        else CompanionAgenda.block(data, owner, goal, c, why + " Освободи ячейку, и я продолжу.");
        return true;
    }
}
