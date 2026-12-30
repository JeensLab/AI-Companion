package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The one step towards the player he holds back (CompanionSpan.shuts): only from the open to under the player's own floor. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionColumnGuardTests {
    private CompanionColumnGuardTests() { }

    /** Short grass is no floor over him: with a dozen blocks, under a cliff ten high, he steps towards its wall as before. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void shortGrassBesideHimIsNoFloorOverHim(GameTestHelper h) {
        for (BlockPos pos : BlockPos.betweenClosed(0, 0, 0, 31, 24, 31)) {
            boolean wall = pos.getX() == 0 || pos.getX() == 31 || pos.getZ() == 0 || pos.getZ() == 31;
            h.setBlock(pos, pos.getY() == 0 || wall && pos.getY() < 4 ? Blocks.BEDROCK : pos.getY() == 1 ? Blocks.GRASS_BLOCK
                    : pos.getX() >= 16 && pos.getY() <= 11 ? Blocks.STONE : Blocks.AIR);
        }
        for (int x = 9; x < 16; x++) for (int z = 12; z <= 18; z++) h.setBlock(new BlockPos(x, 2, z), Blocks.SHORT_GRASS);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 8, 2, 15);
        var owner = h.makeMockServerPlayerInLevel();
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        BlockPos stand = h.absolutePos(new BlockPos(18, 12, 15));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        owner.setOnGround(true);
        c.setItem(0, new ItemStack(Items.DIRT, 12));
        c.setItem(1, new ItemStack(Items.IRON_PICKAXE));
        c.setFollowing(true);
        // The rescue alone, from where he stands: the follow walk would take him to the foot of the cliff first.
        takesTheStep(h, c, () -> { });
    }

    /** A way meant to something that is not the player (a drop, an ore): the step is taken as before, under a floor or not. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void onAWayToAThingTheStepIsTakenAsBefore(GameTestHelper h) {
        for (BlockPos pos : BlockPos.betweenClosed(0, 0, 0, 31, 24, 31)) h.setBlock(pos, pos.getY() <= 1 ? Blocks.BEDROCK : Blocks.AIR);
        for (int x = 9; x <= 12; x++) h.setBlock(new BlockPos(x, 11, 15), Blocks.NETHER_BRICKS);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 8, 2, 15);
        c.setFollowing(false);
        c.gatheringDirt = true;
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        takesTheStep(h, c, () -> c.movementIntent(h.absolutePos(new BlockPos(12, 12, 15))));
    }

    /** The rescue begun where he stands and ticked by the test: its first move is the step towards the goal, not a column here. */
    private static void takesTheStep(GameTestHelper h, CompanionEntity c, Runnable meant) {
        c.goalSelector.removeAllGoals(goal -> true);
        BlockPos start = h.absolutePos(new BlockPos(8, 2, 15));
        boolean[] begun = {false};
        h.onEachTick(() -> {
            if (!c.onGround() && !begun[0]) return;
            meant.run();
            if (!begun[0]) { c.recovery.begin(); begun[0] = true; }
            c.recovery.tick();
        });
        h.succeedWhen(() -> h.assertTrue(c.blockPosition().getX() > start.getX() && c.blockPosition().getY() == start.getY(),
                "At " + h.relativePos(c.blockPosition()).toShortString() + " | " + c.getLastTaskResult()));
    }
}
