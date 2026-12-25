package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The first day of a player with him: wounded with no food, the first night in a small house, ore only the player sees. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionFirstDayTests {
    private static final BlockPos DOOR = new BlockPos(14, 6, 16);

    /** After the fight he says once that he is wounded and has nothing to eat: not in the first ten seconds, and not again a while later. */
    @GameTest(template = "tall_tree", timeoutTicks = 700)
    public static void woundedWithNoFoodHeAsksForItOnce(GameTestHelper h) {
        CompanionEntity companion = yard(h);
        companion.setLifestyle(false, true);
        int[] said = {0, companion.autonomyLineSerial()};
        long[] at = {0};
        h.onEachTick(() -> {
            if (companion.autonomyLineSerial() == said[1]) return;
            said[1] = companion.autonomyLineSerial();
            if (!aboutFood(companion)) return;
            if (said[0]++ == 0) at[0] = h.getTick();
        });
        h.runAfterDelay(10, () -> companion.hurt(companion.damageSources().generic(), 12));
        h.runAfterDelay(600, () -> {
            h.assertTrue(companion.isAlive() && companion.getHealth() == 8, "The wound is not the one of the scene: " + companion.getHealth());
            h.assertTrue(said[0] == 1, "He spoke of food " + said[0] + " times");
            h.assertTrue(at[0] > 200, "He spoke of food in the fight, at " + at[0]);
            h.succeed();
        });
    }

    /** With bread in the bag he eats and asks for nothing. */
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void woundedWithBreadHeEatsAndAsksForNothing(GameTestHelper h) {
        CompanionEntity companion = yard(h);
        companion.setLifestyle(false, true);
        companion.setItem(0, new ItemStack(Items.BREAD, 4));
        h.onEachTick(() -> h.assertFalse(aboutFood(companion), "He asked for food with bread in the bag: " + companion.autonomyLine()));
        h.runAfterDelay(10, () -> companion.hurt(companion.damageSources().generic(), 12));
        h.runAfterDelay(400, () -> {
            h.assertTrue(companion.getHealth() > 8, "He did not eat: " + companion.getHealth());
            h.succeed();
        });
    }

    private static boolean aboutFood(CompanionEntity companion) {
        String line = companion.autonomyLine();
        return line.contains("есть нечего") || line.contains("еды у меня нет") || line.contains("поесть");
    }

    /** A stone yard with a brick house of five by five at its side, the player in the yard beside him. */
    private static CompanionEntity yard(GameTestHelper h) {
        CompanionSingleRouteTests.box(h, 4, 5, 8, 24, 5, 24, Blocks.STONE);
        CompanionSingleRouteTests.box(h, 4, 6, 8, 24, 10, 24, Blocks.AIR);
        CompanionSingleRouteTests.box(h, 14, 6, 14, 18, 7, 18, Blocks.BRICKS);
        CompanionSingleRouteTests.box(h, 15, 6, 15, 17, 7, 17, Blocks.AIR);
        CompanionSingleRouteTests.box(h, 14, 8, 14, 18, 8, 18, Blocks.GLASS);
        var door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST);
        h.setBlock(DOOR, door);
        h.setBlock(DOOR.above(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        CompanionEntity companion = CompanionSingleRouteTests.spawn(h, 11, 6, 16);
        h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId()).setInvulnerable(true);
        companion.setLifestyle(false, false);
        return companion;
    }
}
