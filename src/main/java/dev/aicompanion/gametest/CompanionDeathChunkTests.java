package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;


import static dev.aicompanion.gametest.DeathTestKit.place;
import static dev.aicompanion.gametest.DeathTestKit.put;
import static dev.aicompanion.gametest.DeathTestKit.settle;
import static dev.aicompanion.gametest.DeathTestKit.spawn;
import static dev.aicompanion.gametest.DeathTestKit.stack;
import static dev.aicompanion.gametest.DeathTestKit.walk;
import static dev.aicompanion.gametest.DeathTestKit.yard;

/** The look of the world at a stack in a chunk the test itself brought into being. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDeathChunkTests {
    /**
     * A stack put down in a chunk this test itself brought into being is in the world the game hands out, at once. The
     * arena of a fresh run lies on chunks the run promotes itself; a stack in one of them was, until the server's queued
     * chunk work had run, in a section nobody hands out — found by no look, ticked by nothing — so the walk called it
     * gone and never set out.
     */
    @GameTest(template = "empty")
    public static void aStackInAChunkTheTestBroughtIntoBeingIsInTheWorld(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        BlockPos feet = yard(h, c, 4);
        // A chunk the yard does not cover: the test's own edit brings it into being, as a fresh arena's ground does.
        BlockPos fresh = feet.offset(64, 0, 0);
        var groundWas = h.getLevel().getBlockState(fresh.below());
        var airWas = h.getLevel().getBlockState(fresh);
        put(h, fresh.below(), Blocks.STONE);
        put(h, fresh, Blocks.AIR);
        var item = stack(h, fresh, new ItemStack(Items.DIAMOND, 2));
        boolean handedOut = h.getLevel().getEntity(item.getUUID()) == item;
        boolean scanned = h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(fresh).inflate(1)).contains(item);
        // The place is 64 blocks off, in the arena of another test: nothing of this test's stays there.
        item.discard();
        put(h, fresh.below(), groundWas);
        put(h, fresh, airWas);
        h.assertTrue(handedOut,
                "The stack is not in the world the game hands out: it lies in a chunk whose entities nobody has taken yet");
        h.assertTrue(scanned,
                "The scan of the world does not see the stack");
        h.succeed();
    }
}
