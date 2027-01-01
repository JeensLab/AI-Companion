package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionPlanScheduler;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.entity.CompanionBeds;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionObtain;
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

/** «Сделай кровать» of the planks and wool already in the bag (BEDCR, #105): nothing is sought that he carries. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionBedTests {
    private static final int GROUND = 5;

    /** «Сделай кровать» needs no model: one bed of no named colour, got by the chain that starts from the bag. */
    @GameTest(template = "empty")
    public static void aBedOrderNeedsNoModel(GameTestHelper h) {
        for (String phrase : List.of("сделай кровать", "скрафти кровать", "Олег, сделай нам кровать"))
            h.assertTrue(("companion work obtain_item 1 " + CompanionBeds.ANY).equals(CompanionLocalCommands.route(phrase, "Олег")),
                    "«" + phrase + "»: " + CompanionLocalCommands.route(phrase, "Олег"));
        h.succeed();
    }

    /** Red wool and planks in the bag, no bench about: a red bed of them, with a bench of the planks — no sheep, no tree. */
    @GameTest(template = "empty")
    public static void aBedIsMadeOfTheBagsWoolAndPlanks(GameTestHelper h) {
        List<ItemStack> bag = List.of(new ItemStack(Items.BIRCH_PLANKS, 7), new ItemStack(Items.RED_WOOL, 3));
        String bed = CompanionBeds.forBag(bag, CompanionBeds.ANY, 1);
        h.assertTrue("minecraft:red_bed".equals(bed), "Not the bag's colour: " + bed);
        var plan = CompanionObtain.plan(h.getLevel(), bag, false, bed, 1);
        h.assertTrue(!plan.refused() && plan.steps().size() == 1 && plan.steps().getFirst().type().equals("craft_item")
                && plan.steps().getFirst().item().equals("minecraft:red_bed"), "More than the craft: " + plan);
        h.succeed();
    }

    /**
     * The colour the bag does not choose: white wool enough keeps white, wool short of a bed of every colour is white as before, a
     * bed the model named is kept, and a bed of any colour already carried is the one the order asked for.
     */
    @GameTest(template = "empty")
    public static void aBedKeepsItsColourWhenTheBagDoesNotChooseIt(GameTestHelper h) {
        List<ItemStack> both = List.of(new ItemStack(Items.WHITE_WOOL, 3), new ItemStack(Items.RED_WOOL, 5));
        h.assertTrue("minecraft:white_bed".equals(CompanionBeds.forBag(both, CompanionBeds.ANY, 1)), "White wool was passed over");
        List<ItemStack> red = List.of(new ItemStack(Items.RED_WOOL, 3));
        h.assertTrue("minecraft:white_bed".equals(CompanionBeds.forBag(red, "minecraft:white_bed", 1)), "The model's white bed was changed");
        h.assertTrue("minecraft:blue_bed".equals(CompanionBeds.forBag(red, "minecraft:blue_bed", 1)), "The named colour was changed");
        List<ItemStack> short_ = List.of(new ItemStack(Items.RED_WOOL, 2), new ItemStack(Items.BLUE_WOOL, 2));
        h.assertTrue("minecraft:white_bed".equals(CompanionBeds.forBag(short_, CompanionBeds.ANY, 1)), "A colour short of a bed was taken");
        h.assertTrue("minecraft:white_bed".equals(CompanionBeds.forBag(red, CompanionBeds.ANY, 2)), "Wool for one bed was taken for two");
        h.assertTrue("minecraft:red_bed".equals(CompanionBeds.forBag(List.of(new ItemStack(Items.RED_BED)), CompanionBeds.ANY, 1)),
                "The red bed he carries does not answer the order");
        h.succeed();
    }

    /**
     * «Сделай кровать» run to its end with three red wool and seven planks and no tree or sheep about: one red bed, all the wool used,
     * no white bed and no second chain after the craft (review: the chain planned again after the craft asked for a white one).
     */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void theBagsBedIsMadeToTheEndOfTheOrder(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= GROUND + 6; y++) {
            boolean border = x == 0 || x == 31 || z == 0 || z == 31;
            h.setBlock(new BlockPos(x, y, z), y == 0 || border ? Blocks.BEDROCK : y < GROUND ? Blocks.DIRT : y == GROUND ? Blocks.GRASS_BLOCK : Blocks.AIR);
        }
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 10, GROUND + 1, 16);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(8, GROUND + 1, 14));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setSearchRadius(16);
        c.setItem(0, new ItemStack(Items.BIRCH_PLANKS, 7));
        c.setItem(1, new ItemStack(Items.RED_WOOL, 3));
        var plan = CompanionLocalCommands.actions(CompanionLocalCommands.route("Олег, сделай кровать", "Олег"));
        var future = CompanionPlanRunner.run(plan, new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), c.getOwnerId(), "gametest-bed", () -> false));
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + c.getLastTaskResult());
            var outcome = future.join();
            String report = outcome.report();
            h.assertTrue(count(c, Items.RED_BED) == 1 && count(c, Items.RED_WOOL) == 0 && count(c, Items.WHITE_BED) == 0,
                    "Not the one red bed of his wool: " + c.getStoredItemsSummary() + ", " + report);
            h.assertTrue(outcome.skipped().isEmpty() && !outcome.cancelled(), "The order gave up a part: " + outcome);
        });
    }

    private static int count(CompanionEntity c, Item item) {
        int count = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) count += c.getItem(slot).getCount();
        if (c.getMainHandItem().is(item)) count += c.getMainHandItem().getCount();
        return count;
    }
}
