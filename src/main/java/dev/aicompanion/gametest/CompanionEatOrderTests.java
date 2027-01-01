package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionPlanScheduler;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.OpenRouterClient;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionGoals;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.aicompanion.gametest.CompanionSingleRouteTests.box;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

/**
 * «Поешь» (issue 05): the order makes him eat from his own bag for real, at once when he is wounded at all; whole, he says so and
 * spends nothing; with no safe food he says that. The food is the one that closes the missing health with the least left over.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionEatOrderTests {
    private static final String ORDER = "companion eat";

    /** Seventeen of twenty with bread in the bag: the loaf is eaten, the answer says what and from which health. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void woundedHeEatsOnTheOrderAndTheAnswerHasFacts(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.BREAD, 3));
        c.setHealth(17);
        var plan = say(h, c, "Олег, поешь", "eat-wounded");
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "The plan is still running");
            String report = plan.join().report();
            h.assertTrue(count(c, Items.BREAD) == 2, "One loaf is to be eaten: " + count(c, Items.BREAD) + " | " + report);
            h.assertTrue(c.getHealth() > 17, "Health did not rise: " + c.getHealth() + " | " + report);
            h.assertTrue(report.contains("Bread") && report.contains("17"), "The answer names no food or health: " + report);
        });
    }

    /** Whole: no food spent, and the reason is said. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void wholeHeSaysSoAndSpendsNothing(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.BREAD, 3));
        c.setHealth(c.getMaxHealth());
        var plan = say(h, c, "поешь", "eat-whole");
        long begun = h.getTick();
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "The plan is still running");
            h.assertTrue(plan.join().report().contains("Я не голоден, целый"), "No reason in the answer: " + plan.join().report());
            h.assertTrue(h.getTick() - begun >= 50, "Too early to tell that nothing is eaten");
            h.assertTrue(count(c, Items.BREAD) == 3, "Bread was spent at full health: " + count(c, Items.BREAD));
        });
    }

    /** Rotten flesh and spider eyes are no food to offer: nothing safe, and he says there is nothing. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void withNoSafeFoodHeSaysThereIsNothing(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.ROTTEN_FLESH, 4));
        c.setItem(1, new ItemStack(Items.SPIDER_EYE, 2));
        c.setHealth(17);
        var plan = say(h, c, "съешь что-нибудь", "eat-nothing");
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "The plan is still running");
            h.assertTrue(plan.join().report().contains("Есть нечего"), "No honest answer: " + plan.join().report());
            h.assertTrue(count(c, Items.ROTTEN_FLESH) == 4 && count(c, Items.SPIDER_EYE) == 2, "Harmful food was eaten");
            h.assertTrue(c.getHealth() == 17, "Health changed: " + c.getHealth());
        });
    }

    /** Half a heart missing: the carrot, not the steak. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void halfAHeartMissingIsACarrotNotASteak(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.COOKED_BEEF, 2));
        c.setItem(1, new ItemStack(Items.CARROT, 2));
        c.setHealth(19);
        var plan = say(h, c, "перекуси", "eat-carrot");
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "The plan is still running");
            h.assertTrue(count(c, Items.CARROT) == 1 && count(c, Items.COOKED_BEEF) == 2,
                    "Carrots " + count(c, Items.CARROT) + ", steaks " + count(c, Items.COOKED_BEEF) + " | " + plan.join().report());
        });
    }

    /** Four missing: the loaf (five, one over) beats the steak (eight, four over), for his own eating at the table as for the order. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void autoEatingTakesTheSameLeastLeftOver(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.COOKED_BEEF, 2));
        c.setItem(1, new ItemStack(Items.BREAD, 2));
        c.setHealth(16);
        h.succeedWhen(() -> {
            h.assertTrue(count(c, Items.BREAD) + count(c, Items.COOKED_BEEF) < 4, "He has not eaten yet");
            h.assertTrue(count(c, Items.COOKED_BEEF) == 2 && count(c, Items.BREAD) == 1,
                    "Steaks " + count(c, Items.COOKED_BEEF) + ", loaves " + count(c, Items.BREAD));
        });
    }

    /** Only the bare request is local; a question, a negation, a mob and a compound are not. */
    @GameTest(template = "empty")
    public static void onlyTheBarePhraseIsALocalOrder(GameTestHelper h) {
        for (String said : List.of("поешь", "Олег, поешь", "Поешь, бро!", "съешь что-нибудь", "Съешь что нибудь, пожалуйста", "перекуси", "похавай", "покушай, пожалуйста"))
            h.assertTrue(ORDER.equals(CompanionLocalCommands.route(said, "Олег")), "«" + said + "» -> " + CompanionLocalCommands.route(said, "Олег"));
        for (String said : List.of("ты поел?", "Олег, ты поешь?", "не ешь", "Не поешь пока", "не кушай это", "съешь его", "съешь зомби", "поешь хлеб", "поешь и иди домой", "поешь потом",
                "сначала поешь, потом копай", "поешь 5 хлебов"))
            h.assertTrue(!ORDER.equals(CompanionLocalCommands.route(said, "Олег")), "«" + said + "» -> " + CompanionLocalCommands.route(said, "Олег"));
        // A compound request is the model's, and the model must be made to answer with a plan, not a promise.
        h.assertTrue(OpenRouterClient.requiresAction("поешь и иди домой") && OpenRouterClient.requiresAction("Олег, съешь что-нибудь и копай землю"), "Compound not forced to a plan");
        h.assertTrue(!OpenRouterClient.requiresAction("ты поел?") && !OpenRouterClient.requiresAction("не ешь") && !OpenRouterClient.requiresAction("съешь его?"), "A question or a negation forced a plan");
        // The fight hush leaves «поешь» alone, as before.
        h.assertTrue(!CompanionLocalCommands.hushed(true, "поешь?") && CompanionLocalCommands.hushed(true, "как дела?"), "The hush changed");
        // A meal is a side act: no urgent order, and no command that replaces the plans in the queue.
        List<PlannedAction> step = CompanionLocalCommands.actions(ORDER);
        h.assertTrue(step.size() == 1 && "eat_food".equals(step.getFirst().type()), "The step of the command: " + step);
        h.assertTrue(!CompanionLocalCommands.priorityOrder(step) && !CompanionLocalCommands.cancelsPlans(ORDER)
                && !CompanionLocalCommands.URGENT_ORDER.equals(CompanionLocalCommands.cancelReason("поешь", ORDER)), "A meal cancels or hurries the plans");
        h.succeed();
    }

    /** «Поешь» in the middle of a long task: the meal is eaten and answered at once, and the task goes on, uncancelled and unparked. */
    @GameTest(template = "tall_tree", timeoutTicks = 400, batch = "eat_order_dig")
    public static void aMealDuringALongTaskCancelsNothing(GameTestHelper h) {
        box(h, 0, 0, 0, 31, 6, 31, Blocks.AIR);
        box(h, 0, 0, 0, 31, 0, 31, Blocks.BEDROCK);
        box(h, 0, 1, 0, 31, 2, 31, Blocks.DIRT);
        CompanionEntity c = CompanionSingleRouteTests.spawn(h, 16, 3, 16);
        c.setItem(0, new ItemStack(Items.BREAD, 3));
        c.setHealth(17);
        var link = CompanionMultitaskSupport.link(h, c);
        var dig = link.submit(List.of(new PlannedAction("gather_dirt", 0, 64)), "eat-long-dig", () -> false);
        String command = CompanionLocalCommands.route("поешь", "Олег");
        h.assertTrue(command != null && !CompanionLocalCommands.cancelsPlans(command), "«поешь» replaces the plans: " + command);
        long[] state = {0, 0};
        AtomicReference<CompletableFuture<String>> meal = new AtomicReference<>();
        h.onEachTick(() -> {
            if (meal.get() == null) {
                if (!c.isGatheringTask()) return;
                state[0] = c.activeWorkId();
                state[1] = h.getTick();
                meal.set(link.submit(CompanionLocalCommands.actions(command), "eat-in-dig", () -> false));
                return;
            }
            h.assertTrue(!dig.isDone() && c.isGatheringTask() && c.activeWorkId() == state[0], "The dig was cancelled or parked");
            if (!meal.get().isDone()) {
                h.assertTrue(h.getTick() - state[1] < 150, "The meal waits behind the dig");
                return;
            }
            h.assertTrue(meal.get().join().contains("Съел"), "The answer: " + meal.get().join());
            h.assertTrue(count(c, Items.BREAD) == 2 && c.getHealth() > 17, "Bread " + count(c, Items.BREAD) + ", health " + c.getHealth());
            link.close();
            h.succeed();
        });
    }

    /** A meal does not pause the pickaxe goal («скажи продолжай работу»), does not park a dig, and keeps a «стой» in force. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void aMealTouchesNoGoalNoDigAndNoStay(GameTestHelper h) {
        box(h, 0, 0, 0, 31, 6, 31, Blocks.AIR);
        box(h, 0, 0, 0, 31, 0, 31, Blocks.BEDROCK);
        box(h, 0, 1, 0, 31, 2, 31, Blocks.DIRT);
        CompanionEntity c = CompanionSingleRouteTests.spawn(h, 16, 3, 16);
        var player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        c.setItem(0, new ItemStack(Items.BREAD, 3));
        c.setHealth(17);
        h.assertTrue(CompanionEvents.executeAction(player, "wait", "", 1).success() && c.autonomy().playerStopped(), "No stay");
        h.assertTrue(c.goals().accept(player).success() && c.goals().state() == CompanionGoals.State.ACTIVE, "No goal");
        h.assertTrue(CompanionEvents.executeAction(player, "eat_food", "", 1).success(), "The meal was not accepted");
        h.assertTrue(c.goals().state() == CompanionGoals.State.ACTIVE, "The goal was paused: " + c.goals().state());
        h.assertTrue(c.autonomy().playerStopped(), "The stay was dropped");
        c.goals().cancel();
        h.assertTrue(c.startWork("gather_dirt", "", 8).success(), "Dig not accepted");
        long work = c.activeWorkId();
        h.assertTrue(CompanionEvents.executeAction(player, "eat_food", "", 1).success(), "The second meal was not accepted");
        h.assertTrue(c.isGatheringTask() && c.activeWorkId() == work, "The dig was parked or stopped by a meal");
        h.succeed();
    }

    /** Golden food is for emergencies: bread for four missing, never the enchanted apple or the golden carrot beside it. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void goldenFoodIsNotAMealForASmallWound(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.BREAD, 2));
        c.setItem(1, new ItemStack(Items.ENCHANTED_GOLDEN_APPLE, 1));
        c.setItem(2, new ItemStack(Items.GOLDEN_CARROT, 1));
        c.setHealth(16);
        h.succeedWhen(() -> {
            h.assertTrue(count(c, Items.BREAD) < 2, "He has not eaten yet");
            h.assertTrue(count(c, Items.BREAD) == 1 && count(c, Items.ENCHANTED_GOLDEN_APPLE) == 1 && count(c, Items.GOLDEN_CARROT) == 1,
                    "Bread " + count(c, Items.BREAD) + ", enchanted apples " + count(c, Items.ENCHANTED_GOLDEN_APPLE) + ", golden carrots " + count(c, Items.GOLDEN_CARROT));
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void theOrderTakesTheAppleBeforeTheGoldenCarrot(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.APPLE, 2));
        c.setItem(1, new ItemStack(Items.GOLDEN_CARROT, 2));
        c.setHealth(17);
        var plan = say(h, c, "поешь", "eat-apple");
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "The plan is still running");
            h.assertTrue(count(c, Items.APPLE) == 1 && count(c, Items.GOLDEN_CARROT) == 2, "Apples " + count(c, Items.APPLE) + ", golden carrots " + count(c, Items.GOLDEN_CARROT));
        });
    }

    /** Nothing else to eat: the golden food is eaten rather than nothing. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void goldenFoodIsEatenWhenThereIsNothingElse(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.GOLDEN_CARROT, 2));
        c.setHealth(14);
        var plan = say(h, c, "поешь", "eat-golden-last");
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "The plan is still running");
            h.assertTrue(count(c, Items.GOLDEN_CARROT) == 1, "Golden carrots " + count(c, Items.GOLDEN_CARROT) + " | " + plan.join().report());
        });
    }

    /** At four health on a long order he chains bites by himself: the answer is still the order's own meal, not the last bite's or a timeout. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void aChainOfBitesStillAnswersTheOrdersMeal(GameTestHelper h) {
        box(h, 0, 0, 0, 31, 6, 31, Blocks.AIR);
        box(h, 0, 0, 0, 31, 0, 31, Blocks.BEDROCK);
        box(h, 0, 1, 0, 31, 2, 31, Blocks.DIRT);
        CompanionEntity c = CompanionSingleRouteTests.spawn(h, 16, 3, 16);
        c.setItem(0, new ItemStack(Items.BREAD, 4));
        c.setItem(1, new ItemStack(Items.CARROT, 3));
        c.setHealth(4);
        h.assertTrue(c.startWork("gather_dirt", "", 64).success(), "Dig not accepted");
        var plan = say(h, c, "поешь", "eat-chain");
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "The plan is still running");
            String report = plan.join().report();
            h.assertTrue(report.startsWith("Съел") && report.contains(" 4 →") && !report.contains("Не успел"), "The answer: " + report);
        });
    }

    /** The model's step is bare: an item, a count or a place on it is no plan. */
    @GameTest(template = "empty")
    public static void theCodecTakesOnlyTheBareStep(GameTestHelper h) {
        var steps = CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"eat_food\"},{\"action\":\"follow\"}]"));
        h.assertTrue(steps.size() == 2 && "eat_food".equals(steps.getFirst().type()) && steps.getFirst().count() == 1, "Decoded as " + steps);
        for (String bad : List.of("[{\"action\":\"eat_food\",\"item\":\"minecraft:bread\"}]", "[{\"action\":\"eat_food\",\"count\":3}]", "[{\"action\":\"eat_food\",\"slot\":\"head\"}]",
                "[{\"action\":\"eat_food\",\"location\":\"home\"}]"))
            h.assertTrue(rejected(bad), "Taken: " + bad);
        h.succeed();
    }

    /** A second «поешь» while the meal of the first is on gets no second answer (each is a voiced line) and no second meal. */
    @GameTest(template = "empty", timeoutTicks = 300, batch = "eat_order_spam")
    public static void aSecondOrderDuringTheMealIsNotAnsweredAgain(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.BREAD, 3));
        c.setHealth(17);
        var link = CompanionMultitaskSupport.link(h, c);
        List<PlannedAction> eat = CompanionLocalCommands.actions(ORDER);
        var first = link.submit(eat, "eat-1", () -> false);
        var second = link.submit(eat, "eat-2", () -> false);
        h.assertTrue(second.isDone() && second.join().isEmpty(), "A second answer is on its way");
        h.succeedWhen(() -> {
            h.assertTrue(first.isDone() && first.join().contains("Съел"), "The first meal is not answered");
            h.assertTrue(count(c, Items.BREAD) == 2, "More than one meal: bread " + count(c, Items.BREAD));
            link.close();
        });
    }

    /** An order that went stale (cancelled meanwhile) does not start eating on the server. */
    @GameTest(template = "empty", timeoutTicks = 300, batch = "eat_order_stale")
    public static void aStaleOrderDoesNotEat(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.BREAD, 3));
        c.setHealth(17);
        var link = CompanionMultitaskSupport.link(h, c);
        var plan = link.submit(CompanionLocalCommands.actions(ORDER), "eat-stale", () -> true);
        long begun = h.getTick();
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && h.getTick() - begun >= 60, "Too early to tell that nothing is eaten");
            h.assertTrue(count(c, Items.BREAD) == 3 && c.getHealth() == 17 && !plan.join().contains("Съел"), "Bread " + count(c, Items.BREAD) + " | " + plan.join());
            link.close();
        });
    }

    /** A meal never takes over the journal trace of the task he is on: its later events stay under that task. */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void aMealKeepsTheTraceOfTheTask(GameTestHelper h) {
        box(h, 0, 0, 0, 31, 6, 31, Blocks.AIR);
        box(h, 0, 0, 0, 31, 0, 31, Blocks.BEDROCK);
        box(h, 0, 1, 0, 31, 2, 31, Blocks.DIRT);
        CompanionEntity c = CompanionSingleRouteTests.spawn(h, 16, 3, 16);
        var player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        c.setItem(0, new ItemStack(Items.BREAD, 3));
        c.setHealth(17);
        h.assertTrue(CompanionEvents.executeAction(player, "gather_dirt", "", 8, "auto", "dig-trace", "near_player").success(), "Dig not accepted");
        String before = c.diagnosticTrace();
        h.assertTrue(CompanionEvents.executeAction(player, "eat_food", "", 1, "auto", "meal-trace", "near_player").success(), "The meal was not accepted");
        h.assertTrue(before != null && before.equals(c.diagnosticTrace()), "The trace of the dig was replaced: " + before + " -> " + c.diagnosticTrace());
        h.succeed();
    }

    private static boolean rejected(String json) {
        try { CompanionPlanCodec.parsePlan(JsonParser.parseString(json)); return false; }
        catch (IllegalStateException refused) { return true; }
    }

    /** The player's phrase through the router and the runner: a local order, no model. */
    private static CompletableFuture<CompanionPlanRunner.Outcome> say(GameTestHelper h, CompanionEntity c, String phrase, String trace) {
        String command = CompanionLocalCommands.route(phrase, "Олег");
        h.assertTrue(command != null, "«" + phrase + "» is left to the model");
        return CompanionPlanRunner.run(CompanionLocalCommands.actions(command),
                new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), c.getOwnerId(), "gametest-" + trace, () -> false));
    }

    private static CompanionEntity spawn(GameTestHelper h) {
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 8, 1, 8);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(5, 1, 8));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setFollowing(false);
        return c;
    }

    private static int count(CompanionEntity c, Item item) {
        int total = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) total += c.getItem(slot).getCount();
        return total;
    }
}
