package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * «Забери еду из сундука, пожарь и дай мне» (issue 258): the model sees where the chests stand, not what lies in them, so «еда» is a
 * category of its own, not an id it has to guess («Забрал 0 из 8» beside a chest of raw pork).
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionChestFoodTests {
    private static final BlockPos NEAR = new BlockPos(12, 1, 12);

    /** Without a number «еда» is all the food there is: one porkchop is no answer to «забери еду». */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void takeCookAndGiveFoodIsAPlanTheCodecLetsThrough(GameTestHelper h) {
        var steps = CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"take_items\",\"item\":\"food\"},"
                + "{\"action\":\"smelt_items\",\"item\":\"minecraft:meat\"},{\"action\":\"give_items\",\"item\":\"food\"}]"));
        h.assertTrue(steps.size() == 3 && steps.get(0).equals(new PlannedAction("take_items", 0, 64, "food", "auto", "near_player"))
                && "food".equals(steps.get(2).item()) && steps.get(2).count() == 64, "Decoded as " + steps);
        // As a live model wrote it on main: «minecraft:food», count 1.
        var guessed = CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"take_items\",\"item\":\"minecraft:food\",\"count\":1}]"));
        h.assertTrue("food".equals(guessed.get(0).item()), "minecraft:food decoded as " + guessed);
        h.succeed();
    }

    /** Safe food only, and done beside this chest: a home 15 blocks off is no reason to walk away for more. */
    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "chest_food_take")
    public static void foodFromTheChestIsWhateverFoodLiesThereAndNothingElse(GameTestHelper h) {
        net.minecraft.server.level.ServerPlayer[] owner = new net.minecraft.server.level.ServerPlayer[1];
        CompanionEntity c = setup(h, owner);
        var player = owner[0];
        var stand = player.position();
        BlockPos home = h.absolutePos(new BlockPos(1, 1, 1));
        player.teleportTo(home.getX() + .5, home.getY(), home.getZ() + .5);
        h.assertTrue(CompanionEvents.executeAction(player, "set_home", "", 1).success(), "Home not taken");
        player.teleportTo(stand.x, stand.y, stand.z);
        h.setBlock(NEAR, Blocks.CHEST);
        Container chest = (Container) h.getBlockEntity(NEAR);
        chest.setItem(0, new ItemStack(Items.COBBLESTONE, 40));
        chest.setItem(4, new ItemStack(Items.PORKCHOP, 5));
        chest.setItem(9, new ItemStack(Items.BREAD, 2));
        chest.setItem(12, new ItemStack(Items.IRON_PICKAXE));
        chest.setItem(15, new ItemStack(Items.ROTTEN_FLESH, 3));
        chest.setItem(16, new ItemStack(Items.SPIDER_EYE, 2));
        h.assertTrue(c.startWork("take_items", "food", 64, "near_player").success(), "Take order not accepted: " + c.getLastTaskResult());
        h.succeedWhen(() -> {
            h.assertTrue(!c.isGatheringTask(), "still working");
            h.assertTrue(c.didLastTaskSucceed(), c.getLastTaskResult());
            h.assertTrue(count(c, Items.PORKCHOP) == 5 && count(c, Items.BREAD) == 2, "The food was not taken: " + c.getLastTaskResult());
            h.assertTrue(count(chest, Items.COBBLESTONE) == 40 && count(chest, Items.IRON_PICKAXE) == 1, "Something else than food was taken");
            h.assertTrue(count(chest, Items.ROTTEN_FLESH) == 3 && count(chest, Items.SPIDER_EYE) == 2, "Harmful food was taken");
            h.assertTrue(c.distanceToSqr(h.absolutePos(NEAR).getCenter()) < 5 * 5, "He walked off from the chest: " + c.getLastTaskResult());
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "chest_food_give")
    public static void givingFoodThrowsTheFoodAndKeepsTheRest(GameTestHelper h) {
        net.minecraft.server.level.ServerPlayer[] owner = new net.minecraft.server.level.ServerPlayer[1];
        CompanionEntity c = setup(h, owner);
        c.setItem(0, new ItemStack(Items.COOKED_PORKCHOP, 5));
        c.setItem(1, new ItemStack(Items.COBBLESTONE, 10));
        c.setItem(2, new ItemStack(Items.BREAD, 2));
        c.setItem(3, new ItemStack(Items.ROTTEN_FLESH, 3));
        h.assertTrue(c.startWork("give_items", "food", 64).success(), "Hand-over not accepted: " + c.getLastTaskResult());
        h.succeedWhen(() -> {
            h.assertTrue(!c.isGatheringTask(), "still working");
            h.assertTrue(c.didLastTaskSucceed(), c.getLastTaskResult());
            h.assertTrue(count(c, Items.COOKED_PORKCHOP) + count(c, Items.BREAD) == 0 && count(c, Items.COBBLESTONE) == 10
                    && count(c, Items.ROTTEN_FLESH) == 3, "Wrong things left the bag: " + c.getLastTaskResult());
            var player = owner[0];
            int thrown = h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(player.blockPosition()).inflate(6)).stream()
                    .filter(e -> e.getItem().is(Items.COOKED_PORKCHOP)).mapToInt(e -> e.getItem().getCount()).sum();
            h.assertTrue(thrown + count(player.getInventory(), Items.COOKED_PORKCHOP) == 5, "The pork did not reach the player");
        });
    }

    private static CompanionEntity setup(GameTestHelper helper) { return setup(helper, new net.minecraft.server.level.ServerPlayer[1]); }

    private static CompanionEntity setup(GameTestHelper helper, net.minecraft.server.level.ServerPlayer[] owner) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) helper.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity companion = helper.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var player = helper.makeMockServerPlayerInLevel();
        owner[0] = player;
        player.teleportTo(companion.getX() - 5, companion.getY(), companion.getZ() - 5);
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        return companion;
    }

    private static int count(Container bag, Item item) {
        int count = 0;
        for (int slot = 0; slot < bag.getContainerSize(); slot++) if (bag.getItem(slot).is(item)) count += bag.getItem(slot).getCount();
        return count;
    }
}
