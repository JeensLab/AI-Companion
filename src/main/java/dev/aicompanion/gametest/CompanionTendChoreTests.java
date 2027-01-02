package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.aicompanion.gametest.CompanionChoreTestSupport.GROUND;
import static dev.aicompanion.gametest.CompanionChoreTestSupport.count;
import static dev.aicompanion.gametest.CompanionChoreTestSupport.ground;
import static dev.aicompanion.gametest.CompanionChoreTestSupport.run;
import static dev.aicompanion.gametest.CompanionChoreTestSupport.spawn;

/** Walking up to an animal and working it, shared by shearing and milking. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionTendChoreTests {
    /** An animal no hand can reach is passed over and the next of the kind is worked. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void anUnreachableAnimalIsPassedOverForTheNext(GameTestHelper h) {
        ground(h);
        BlockPos trappedAt = new BlockPos(16, GROUND + 1, 16);
        Sheep trapped = h.spawnWithNoFreeWill(EntityType.SHEEP, 16, GROUND + 1, 16);
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) for (int dy = -1; dy <= 3; dy++) {
            BlockPos cell = trappedAt.offset(dx, dy, dz);
            if (!cell.equals(trappedAt) && !cell.equals(trappedAt.above())) h.setBlock(cell, Blocks.BEDROCK);
        }
        Sheep free = h.spawnWithNoFreeWill(EntityType.SHEEP, 22, GROUND + 1, 16);
        CompanionEntity c = spawn(h, 12, 16);
        c.setItem(0, new ItemStack(Items.SHEARS));
        var future = run(h, c, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:white_wool\",\"count\":1}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + c.getLastTaskResult());
            h.assertTrue(count(c, Items.WHITE_WOOL) >= 1, "No wool from the reachable sheep: " + future.join().report());
            h.assertTrue(free.isSheared() && trapped.isAlive() && !trapped.isSheared(), "Not the reachable sheep that was shorn");
        });
    }
}
