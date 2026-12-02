package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.OpenRouterClient;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.concurrent.CompletableFuture;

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
        // The order cannot wait for a long dig: it is urgent like «иди сюда».
        List<PlannedAction> step = CompanionLocalCommands.actions(ORDER);
        h.assertTrue(step.size() == 1 && "eat_food".equals(step.getFirst().type()), "The step of the command: " + step);
        h.assertTrue(CompanionLocalCommands.priorityOrder(step) && CompanionLocalCommands.URGENT_ORDER.equals(CompanionLocalCommands.priorityReason(step))
                && CompanionLocalCommands.URGENT_ORDER.equals(CompanionLocalCommands.cancelReason("поешь", ORDER)), "Not an urgent order");
        h.succeed();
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

    private static boolean rejected(String json) {
        try { CompanionPlanCodec.parsePlan(JsonParser.parseString(json)); return false; }
        catch (IllegalStateException refused) { return true; }
    }

    /** The player's phrase through the router and the runner: a local order, no model. */
    private static CompletableFuture<CompanionPlanRunner.Outcome> say(GameTestHelper h, CompanionEntity c, String phrase, String trace) {
        String command = CompanionLocalCommands.route(phrase, "Олег");
        h.assertTrue(command != null, "«" + phrase + "» is left to the model");
        return CompanionPlanRunner.run(CompanionLocalCommands.actions(command),
                new CompanionServerPlanPort(h.getLevel().getServer(), c.getOwnerId(), "gametest-" + trace, () -> false));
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
