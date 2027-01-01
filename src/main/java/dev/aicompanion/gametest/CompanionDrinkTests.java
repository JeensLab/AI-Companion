package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionPlanScheduler;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.OpenRouterClient;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** He drinks the potions he has (issue 312): by himself when badly hurt in a fight or burning, and on a word. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDrinkTests {
    /** Six of twenty and a zombie by him: the potion takes its time, heals, leaves the bottle; the splash bottle is not touched. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void badlyHurtInAFightHeDrinksAndKeepsTheBottle(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItem(0, potion(Items.SPLASH_POTION, Potions.STRONG_HEALING));
        c.setItem(1, potion(Items.POTION, Potions.HEALING));
        c.setHealth(6);
        Zombie zombie = h.spawn(EntityType.ZOMBIE, 11, 1, 8);
        zombie.setNoAi(true);
        c.setTarget(zombie);
        long[] began = {-1};
        h.onEachTick(() -> {
            if (began[0] < 0 && c.isVisiblyBusy() && c.getHealth() == 6) began[0] = h.getTick();
        });
        h.succeedWhen(() -> {
            h.assertTrue(count(c, Items.GLASS_BOTTLE) == 1, "No bottle left yet");
            h.assertTrue(h.getTick() - began[0] >= 31, "Drunk in " + (h.getTick() - began[0]) + " ticks");
            h.assertTrue(c.getHealth() == 10, "Instant health I gives four: " + c.getHealth());
            h.assertTrue(count(c, Items.POTION) == 0 && count(c, Items.SPLASH_POTION) == 1, "The wrong bottle was drunk");
        });
    }

    /** Hurt with no foe about, or whole beside one, he keeps it. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void withNoFightOrNoWoundThePotionStays(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItem(0, potion(Items.POTION, Potions.HEALING));
        c.setHealth(6);
        h.runAfterDelay(40, () -> {
            h.assertTrue(count(c, Items.POTION) == 1 && c.getHealth() == 6, "Drunk with nobody about");
            c.setHealth(c.getMaxHealth());
            Zombie zombie = h.spawn(EntityType.ZOMBIE, 11, 1, 8);
            zombie.setNoAi(true);
            c.setTarget(zombie);
        });
        h.runAfterDelay(100, () -> {
            h.assertTrue(count(c, Items.POTION) == 1, "Drunk at full health");
            h.succeed();
        });
    }

    /** On fire on dry ground he drinks fire resistance. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void onFireWithNoWaterHeDrinksFireResistance(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItem(0, potion(Items.POTION, Potions.FIRE_RESISTANCE));
        c.setRemainingFireTicks(200);
        h.succeedWhen(() -> h.assertTrue(c.hasEffect(MobEffects.FIRE_RESISTANCE) && count(c, Items.GLASS_BOTTLE) == 1, "Not drunk"));
    }

    /** With water a step away the bottle stays. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void onFireBesideWaterHeKeepsTheBottle(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        h.setBlock(new BlockPos(9, 0, 8), Blocks.WATER);
        c.setItem(0, potion(Items.POTION, Potions.FIRE_RESISTANCE));
        c.setRemainingFireTicks(200);
        h.runAfterDelay(50, () -> {
            h.assertTrue(count(c, Items.POTION) == 1, "Drunk beside water");
            h.succeed();
        });
    }

    /** The order: «стоп» in the middle leaves the potion; said again it is drunk and answered with facts; while it acts it is not drunk twice. */
    @GameTest(template = "empty", timeoutTicks = 300, batch = "drink_order")
    public static void theOrderDrinksAndStopKeepsThePotion(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        var player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        c.setItem(0, potion(Items.POTION, Potions.STRENGTH));
        c.setItem(1, potion(Items.POTION, Potions.STRENGTH));
        h.assertTrue(CompanionEvents.executeAction(player, "drink_potion", "potion:strength", 1).success(), "Not accepted");
        h.runAfterDelay(10, () -> h.assertTrue(CompanionEvents.executeAction(player, "stop", "", 1).success(), "No stop"));
        h.runAfterDelay(60, () -> {
            h.assertTrue(count(c, Items.POTION) == 2 && !c.hasEffect(MobEffects.DAMAGE_BOOST), "«стоп» did not keep the potion: " + count(c, Items.POTION));
            var plan = CompanionPlanRunner.run(CompanionLocalCommands.actions(CompanionLocalCommands.route("Олег, выпей зелье силы", "Олег")),
                    new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), c.getOwnerId(), "gametest-drink", () -> false));
            h.succeedWhen(() -> {
                h.assertTrue(plan.isDone(), "The plan is still running");
                h.assertTrue(plan.join().report().startsWith("Выпил зелье силы"), "The answer: " + plan.join().report());
                h.assertTrue(c.hasEffect(MobEffects.DAMAGE_BOOST) && count(c, Items.POTION) == 1, "Not drunk");
                h.assertTrue(CompanionEvents.executeAction(player, "drink_potion", "potion:strength", 1).message().contains("ещё действует") && count(c, Items.POTION) == 1,
                        "Drunk twice");
            });
        });
    }

    /** A drink asked for while he eats is not lost silently. */
    @GameTest(template = "empty", timeoutTicks = 300, batch = "drink_after_meal")
    public static void aSecondSideOrderIsToldToWait(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.BREAD, 2));
        c.setItem(1, potion(Items.POTION, Potions.STRENGTH));
        c.setHealth(17);
        var link = CompanionMultitaskSupport.link(h, c);
        var meal = link.submit(CompanionLocalCommands.actions("companion eat"), "meal", () -> false);
        var drink = link.submit(CompanionLocalCommands.actions("companion drink potion:strength"), "drink", () -> false);
        h.assertTrue(drink.isDone() && "Сначала доем.".equals(drink.join()), "The second order: " + (drink.isDone() ? drink.join() : "waits"));
        h.succeedWhen(() -> {
            h.assertTrue(meal.isDone(), "The meal is not over");
            link.close();
        });
    }

    /** Only the bare order is local; a negation, a question and another potion are not; the step names a kind he knows. */
    @GameTest(template = "empty")
    public static void onlyTheBarePhraseIsAnOrder(GameTestHelper h) {
        h.assertTrue("companion drink potion:healing".equals(CompanionLocalCommands.route("Выпей зелье лечения!", "Олег")), "No order");
        h.assertTrue("companion drink potion:fire_resistance".equals(CompanionLocalCommands.route("Олег, выпей зелье огнестойкости", "Олег")), "No order");
        h.assertTrue(!OpenRouterClient.requiresAction("выпей зелье невидимости") && !OpenRouterClient.requiresAction("выпей зелье"), "Forced to a plan for what he does not drink");
        for (String said : List.of("не пей зелье лечения", "выпей зелье невидимости", "ты выпил зелье силы?", "выпей зелье силы и иди домой"))
            h.assertTrue(!String.valueOf(CompanionLocalCommands.route(said, "Олег")).startsWith("companion drink"), "Local: " + said);
        h.assertTrue(OpenRouterClient.requiresAction("выпей зелье силы и иди домой") && !OpenRouterClient.requiresAction("не пей зелье силы"), "The plan is forced wrongly");
        h.assertTrue(CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"drink_potion\",\"item\":\"potion:healing\"}]")).size() == 1, "Refused");
        for (String bad : List.of("[{\"action\":\"drink_potion\"}]", "[{\"action\":\"drink_potion\",\"item\":\"potion:invisibility\"}]")) {
            boolean refused = false;
            try { CompanionPlanCodec.parsePlan(JsonParser.parseString(bad)); } catch (IllegalStateException no) { refused = true; }
            h.assertTrue(refused, "Taken: " + bad);
        }
        h.succeed();
    }

    private static ItemStack potion(Item item, Holder<Potion> potion) { return PotionContents.createItemStack(item, potion); }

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
