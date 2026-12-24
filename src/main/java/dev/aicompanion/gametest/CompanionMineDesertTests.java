package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.gametest.CompanionDiamondGoalTests.Rig;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.aicompanion.gametest.CompanionDiamondGoalTests.CENTER;
import static dev.aicompanion.gametest.CompanionDiamondGoalTests.GROUND;

/**
 * The diamond goal in a desert (ticket 191, point 21): his stairs go through soil and stone, not sand, sandstone or terracotta, and with none of
 * it within twelve blocks the goal stopped for good at once, with grass in sight. The kit is complete: no errand takes him off the sand first.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMineDesertTests {
    /** The sand reaches this far from him on every side; past it the grass of the arena. */
    private static final int SAND = 14;
    /** A pad of sand so high over the arenas that no other ground is within the look for an entrance from it. */
    private static final int PAD_Y = 80, PAD = 5;

    /** Sand all round him, grass fifteen blocks off: he walks to the grass and digs his stairs there. */
    @GameTest(template = "marathon_cave", timeoutTicks = 2400)
    public static void walksOffTheSandToDigTheMine(GameTestHelper h) {
        Rig r = CompanionDiamondGoalTests.rig(h, false, CompanionDiamondGoalTests.supplies(32, 4));
        for (int x = CENTER - SAND; x <= CENTER + SAND; x++) for (int z = CENTER - SAND; z <= CENTER + SAND; z++)
            for (int y = GROUND - 3; y <= GROUND; y++) h.setBlock(new BlockPos(x, y, z), y == GROUND ? Blocks.SAND : Blocks.SANDSTONE);
        CompanionDiamondGoalTests.start(h, r, 1);
        CompanionEntity c = r.c();
        h.onEachTick(() -> h.assertTrue(CompanionDiamondGoalTests.state(h, r) != CompanionAgenda.State.BLOCKED, "The goal stopped: " + CompanionDiamondGoalTests.report(h, r)));
        h.succeedWhen(() -> {
            h.assertTrue(c.mineSite().exists(), "No mine begun | " + CompanionDiamondGoalTests.report(h, r));
            BlockPos entrance = CompanionDiamondGoalTests.rel(h, c.mineSite().entrance());
            h.assertTrue(Math.max(Math.abs(entrance.getX() - CENTER), Math.abs(entrance.getZ() - CENTER)) > SAND, "The entrance is on the sand: " + entrance.toShortString());
            h.assertTrue(c.mineSite().stands().size() >= 3, "No stairs dug yet | " + CompanionDiamondGoalTests.report(h, r));
        });
    }

    /** Nothing but sand as far as he looks: the goal stops and says what ground he needs, so the player can lead him to it. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void saysWhatGroundHeNeedsWhereAllIsSand(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        for (int x = CENTER - PAD; x <= CENTER + PAD; x++) for (int z = CENTER - PAD; z <= CENTER + PAD; z++) {
            level.setBlockAndUpdate(h.absolutePos(new BlockPos(x, PAD_Y - 2, z)), Blocks.SANDSTONE.defaultBlockState());
            level.setBlockAndUpdate(h.absolutePos(new BlockPos(x, PAD_Y - 1, z)), Blocks.SAND.defaultBlockState());
        }
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), CENTER, PAD_Y, CENTER);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        ItemStack[] bag = CompanionDiamondGoalTests.supplies(32, 4);
        for (int slot = 0; slot < bag.length; slot++) c.setItem(slot, bag[slot]);
        Rig r = CompanionDiamondGoalTests.bind(h, c, 2);
        CompanionDiamondGoalTests.start(h, r, 1);
        h.succeedWhen(() -> {
            h.assertTrue(CompanionDiamondGoalTests.state(h, r) == CompanionAgenda.State.BLOCKED, "The goal has not stopped | " + CompanionDiamondGoalTests.report(h, r));
            String reason = CompanionDiamondGoalTests.goal(h, r).reason();
            h.assertTrue(reason.contains("не песок") && reason.contains("Отведи меня"), "He does not say what ground he needs: " + reason);
        });
    }
}
