package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.aicompanion.gametest.CompanionPortalBuildTests.GROUND;
import static dev.aicompanion.gametest.CompanionPortalBuildTests.PORTALS;
import static dev.aicompanion.gametest.CompanionPortalBuildTests.blocks;
import static dev.aicompanion.gametest.CompanionPortalBuildTests.count;
import static dev.aicompanion.gametest.CompanionPortalBuildTests.frameOnTheGrass;
import static dev.aicompanion.gametest.CompanionPortalBuildTests.ground;
import static dev.aicompanion.gametest.CompanionPortalBuildTests.putOut;
import static dev.aicompanion.gametest.CompanionPortalBuildTests.run;
import static dev.aicompanion.gametest.CompanionPortalBuildTests.spawn;

/** A frame of the player's begun or standing, and the order to light it (CompanionPortalBuildTests has no room left). */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPortalBegunTests {
    /** A frame of the player's without its two top blocks, no obsidian in the bag: what stands of it is not mined for the rest. */
    @GameTest(template = "tall_tree", timeoutTicks = 4000, batch = PORTALS + "_begun")
    public static void aFrameBegunIsNotTakenApartForItsOwnObsidian(GameTestHelper h) {
        ground(h);
        frameOnTheGrass(h, 2);
        for (int x = 14; x <= 15; x++) h.setBlock(new BlockPos(x, GROUND + 5, 14), Blocks.AIR);
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.FLINT_AND_STEEL));
        c.setItem(1, new ItemStack(Items.DIAMOND_PICKAXE));
        int stood = blocks(h, Blocks.OBSIDIAN).size();
        var future = run(h, c, "[{\"action\":\"build_portal\",\"item\":\"light\"}]");
        h.onEachTick(() -> h.assertTrue(blocks(h, Blocks.OBSIDIAN).size() >= stood, "Mined out of the frame: " + blocks(h, Blocks.OBSIDIAN).size() + " of " + stood));
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone(), "Running: " + c.getLastTaskResult());
            putOut(h);
        });
    }

    /** «Зажги портал» with the flint and steel to be made, the player strolling off meanwhile: no second frame goes up. */
    @GameTest(template = "tall_tree", timeoutTicks = 4000, batch = PORTALS + "_walked_off")
    public static void toLightItNoSecondFrameIsBuiltAfterTheFlintAndSteelIsMade(GameTestHelper h) {
        ground(h);
        frameOnTheGrass(h, 2);
        h.setBlock(new BlockPos(8, GROUND + 1, 18), Blocks.FURNACE);
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.OBSIDIAN, 10));
        c.setItem(1, new ItemStack(Items.DIRT, 4));
        c.setItem(2, new ItemStack(Items.RAW_IRON));
        c.setItem(4, new ItemStack(Items.COAL));
        c.setItem(3, new ItemStack(Items.FLINT));
        int stood = blocks(h, Blocks.OBSIDIAN).size();
        var future = run(h, c, "[{\"action\":\"build_portal\",\"item\":\"light\"}]");
        // The iron is smelted first, ten seconds: the player is gone long before the flint and steel is made.
        BlockPos off = h.absolutePos(new BlockPos(20, GROUND + 1, 27));
        h.runAfterDelay(40, () -> h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId()).teleportTo(off.getX() + .5, off.getY(), off.getZ() + .5));
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone(), "Running: " + c.getLastTaskResult());
            h.assertTrue(h.getTick() > 40 && count(c, Items.RAW_IRON) == 0, "No iron smelted");
            h.assertTrue(blocks(h, Blocks.OBSIDIAN).size() == stood && count(c, Items.OBSIDIAN) == 10,
                    "A second frame: " + blocks(h, Blocks.OBSIDIAN).size() + " obsidian set, " + count(c, Items.OBSIDIAN) + " carried");
            putOut(h);
        });
    }
}
