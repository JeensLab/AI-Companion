package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionObtain;
import dev.aicompanion.entity.CompanionObtain.Step;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

import static dev.aicompanion.gametest.CompanionChoreTestSupport.GROUND;
import static dev.aicompanion.gametest.CompanionChoreTestSupport.count;
import static dev.aicompanion.gametest.CompanionChoreTestSupport.damage;
import static dev.aicompanion.gametest.CompanionChoreTestSupport.ground;
import static dev.aicompanion.gametest.CompanionChoreTestSupport.run;
import static dev.aicompanion.gametest.CompanionChoreTestSupport.spawn;

/** strip_log: a log of his set down, stripped with his axe, broken and picked up; nothing stands in the world. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionStripChoreTests {
    /** Plan only: an axe and logs make the step; wood is crafted first, an axe made when he has none, a log is never stripped in the world. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void strippingIsPlanned(GameTestHelper h) {
        var level = h.getLevel();
        // A stripped log: the logs he lacks chopped by name, then stripped; the wood block made first; an axe made when he has none.
        var log = CompanionObtain.plan(level, List.of(new ItemStack(Items.STONE_AXE), new ItemStack(Items.OAK_LOG)), false, "minecraft:stripped_oak_log", 3);
        h.assertTrue(log.steps().equals(List.of(new Step("gather_wood", "minecraft:oak_log", 2), new Step("strip_log", "minecraft:stripped_oak_log", 3))), "Stripped log: " + log);
        var wood = CompanionObtain.plan(level, List.of(new ItemStack(Items.STONE_AXE)), false, "minecraft:stripped_birch_wood", 3);
        h.assertTrue(wood.steps().equals(List.of(new Step("gather_wood", "minecraft:birch_log", 4), new Step("craft_item", "minecraft:birch_wood", 3),
                new Step("strip_log", "minecraft:stripped_birch_wood", 3))), "Stripped wood: " + wood);
        var noAxe = CompanionObtain.plan(level, List.of(), false, "minecraft:stripped_oak_log", 1);
        int axe = noAxe.steps().indexOf(new Step("craft_item", "minecraft:wooden_axe", 1));
        h.assertTrue(!noAxe.refused() && axe >= 0 && noAxe.steps().indexOf(new Step("gather_wood", "minecraft:oak_log", 1)) > axe
                && noAxe.steps().getLast().equals(new Step("strip_log", "minecraft:stripped_oak_log", 1)), "Stripped log with no axe: " + noAxe);
        // Inside a chain too: a hanging sign takes six stripped logs of its species, not any six logs.
        var sign = CompanionObtain.plan(level, List.of(new ItemStack(Items.STONE_AXE), new ItemStack(Items.CHAIN, 2)), true, "minecraft:birch_hanging_sign", 6);
        h.assertTrue(sign.steps().equals(List.of(new Step("gather_wood", "minecraft:birch_log", 6), new Step("strip_log", "minecraft:stripped_birch_log", 6),
                new Step("craft_item", "minecraft:birch_hanging_sign", 6))), "Hanging sign: " + sign);
        // Stripped logs he carries are logs still: planks are made of them, no tree is cut.
        var planks = CompanionObtain.plan(level, List.of(new ItemStack(Items.STRIPPED_OAK_LOG, 4)), false, "minecraft:oak_planks", 16);
        h.assertTrue(planks.steps().equals(List.of(new Step("craft_item", "minecraft:oak_planks", 16))), "Planks of stripped logs: " + planks);
        h.succeed();
    }

    /** «Добудь 2 обтёсанных дубовых бревна» with two logs and an axe: each is set down, stripped, broken and picked up; nothing is left standing. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void hisLogsAreStrippedWithTheAxe(GameTestHelper h) {
        ground(h);
        CompanionEntity c = spawn(h, 12, 16);
        c.setItem(0, new ItemStack(Items.STONE_AXE));
        c.setItem(1, new ItemStack(Items.OAK_LOG, 2));
        var future = run(h, c, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:stripped_oak_log\",\"count\":2}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + c.getLastTaskResult());
            h.assertTrue(count(c, Items.STRIPPED_OAK_LOG) == 2 && count(c, Items.OAK_LOG) == 0, "Not two stripped logs: " + future.join().report());
            for (int x = 8; x <= 16; x++) for (int z = 12; z <= 20; z++) for (int y = GROUND + 1; y <= GROUND + 3; y++)
                h.assertTrue(h.getBlockState(new BlockPos(x, y, z)).isAir(), "A log is left standing at " + x + " " + y + " " + z);
        });
    }

    /** The axe breaks at the first log: the log is taken back by hand, nothing of his is left standing, both logs are in his bag. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void aLogIsNotLeftStandingWhenTheAxeBreaks(GameTestHelper h) {
        ground(h);
        CompanionEntity c = spawn(h, 12, 16);
        ItemStack axe = new ItemStack(Items.STONE_AXE);
        axe.setDamageValue(axe.getMaxDamage() - 1);
        c.setItem(0, axe);
        c.setItem(1, new ItemStack(Items.OAK_LOG, 2));
        var future = run(h, c, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:stripped_oak_log\",\"count\":2}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + c.getLastTaskResult());
            for (int x = 8; x <= 16; x++) for (int z = 12; z <= 20; z++) for (int y = GROUND + 1; y <= GROUND + 3; y++)
                h.assertTrue(h.getBlockState(new BlockPos(x, y, z)).isAir(), "A log is left standing at " + x + " " + y + " " + z);
            h.assertTrue(count(c, Items.STRIPPED_OAK_LOG) + count(c, Items.OAK_LOG) == 2, "A log of his is lost: " + future.join().report());
        });
    }

    /** The log left standing by a called-off order is taken back with the axe he has, not by hand: the axe wears on it. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void theLogLeftByACancelledStripIsTakenBackWithTheAxe(GameTestHelper h) {
        ground(h);
        CompanionEntity c = spawn(h, 12, 16);
        c.setItem(0, new ItemStack(Items.STONE_AXE));
        c.setItem(1, new ItemStack(Items.OAK_LOG, 2));
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        boolean[] stopped = {false};
        h.onEachTick(() -> {
            if (stopped[0]) return;
            for (int x = 8; x <= 16; x++) for (int z = 12; z <= 20; z++) for (int y = GROUND + 1; y <= GROUND + 3; y++)
                if (h.getBlockState(new BlockPos(x, y, z)).is(Blocks.OAK_LOG)) {
                    stopped[0] = CompanionEvents.executeAction(owner, "stop", "", 1).success();
                    return;
                }
        });
        run(h, c, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:stripped_oak_log\",\"count\":2}]");
        h.succeedWhen(() -> {
            h.assertTrue(stopped[0], "No log was ever left standing to be called off");
            h.assertTrue(!c.isWorking(), "Still working: " + c.getLastTaskResult());
            for (int x = 8; x <= 16; x++) for (int z = 12; z <= 20; z++) for (int y = GROUND + 1; y <= GROUND + 3; y++)
                h.assertTrue(h.getBlockState(new BlockPos(x, y, z)).isAir(), "A log is left standing at " + x + " " + y + " " + z);
            h.assertTrue(count(c, Items.STRIPPED_OAK_LOG) == 0 && count(c, Items.OAK_LOG) == 2, "A log of his is lost: " + c.getStoredItemsSummary());
            h.assertTrue(damage(c, Items.STONE_AXE) >= 1, "The log was taken back by hand: " + c.getStoredItemsSummary());
        });
    }
}
