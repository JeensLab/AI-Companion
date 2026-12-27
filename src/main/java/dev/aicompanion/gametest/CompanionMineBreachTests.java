package dev.aicompanion.gametest;

import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionSeal;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.aicompanion.gametest.CompanionMineArena.CENTER;
import static dev.aicompanion.gametest.CompanionMineArena.GROUND;
import static dev.aicompanion.gametest.CompanionMineArena.TIMEOUT;
import static dev.aicompanion.gametest.CompanionMineArena.mountain;
import static dev.aicompanion.gametest.CompanionMineArena.rel;
import static dev.aicompanion.gametest.CompanionMineArena.report;
import static dev.aicompanion.gametest.CompanionMineArena.rig;
import static dev.aicompanion.gametest.CompanionMineArena.start;

/**
 * A breach the order ends on stays open: the report says so, and the next way down his stairs plugs it (ticket 289). The two caves of
 * {@link CompanionMineTwoCavesTests}: step 8 of the stairs opens one on each side.
 */
@GameTestHolder(dev.aicompanion.AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMineBreachTests {
    private static final int STEP = 8;
    private static final BlockPos FEET = new BlockPos(CENTER, GROUND + 1 - STEP, CENTER - STEP);
    private static final BlockPos FIRST = FEET.above().west(), SECOND = FEET.east();
    private static final String LEFT = "остался открытым";

    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aStopAfterTheFirstPlugTellsOfTheSecondCaveAndTheNextWayDownPlugsIt(GameTestHelper h) {
        mountain(h, false);
        for (BlockPos cell : new BlockPos[]{FIRST, FIRST.west(), SECOND, SECOND.east()}) h.setBlock(cell, Blocks.AIR);
        CompanionEntity c = rig(h);
        long first = start(h, c, 1);
        long[] second = {0};
        h.onEachTick(() -> {
            if (second[0] == 0 && c.isGatheringTask() && !h.getBlockState(FIRST).isAir()) {
                c.stopGatheringForPlayer();
                h.assertTrue(h.getBlockState(SECOND).isAir(), "SETUP: the second cave was plugged before the stop");
                String said = c.workResult(first).message();
                h.assertTrue(said.contains(LEFT), "The stop says nothing of the open breach: " + said);
                BlockPos top = h.absolutePos(new BlockPos(CENTER, GROUND + 1, CENTER));
                c.teleportTo(top.getX() + .5, top.getY(), top.getZ() + .5);
                second[0] = start(h, c, 1);
            }
            if (second[0] != 0 && !h.getBlockState(SECOND).isAir() && c.isGatheringTask() && rel(h, c.blockPosition()).getY() <= FEET.getY() - 2) c.expireExpeditionStep();
        });
        h.succeedWhen(() -> {
            h.assertTrue(second[0] != 0 && !c.isGatheringTask() && !c.isWorking() && c.workResult(second[0]) != null, "Still at work: " + report(c));
            String said = c.workResult(second[0]).message();
            h.assertTrue(!h.getBlockState(SECOND).isAir(), "The second cave is still open: " + said);
            h.assertTrue(said.contains("Пролом заделал.") && !said.contains(LEFT), "The plug is not told: " + said);
        });
    }

    /** The way back from the look over a cave is shut: the order ends there, and says the breach is open. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aLostWayBackFromACaveTellsOfTheOpenBreach(GameTestHelper h) {
        mountain(h, false);
        for (int i = 0; i <= 9; i++) for (int y = 0; y < 2; y++) h.setBlock(FIRST.west(i).above(y), Blocks.AIR);
        CompanionEntity c = rig(h);
        long id = start(h, c, 1);
        h.onEachTick(() -> {
            if (c.expeditionCavePhase().equals("EXPLORE") && rel(h, c.blockPosition()).getX() <= FIRST.getX() - 4) {
                for (int y = 0; y < 2; y++) h.setBlock(FIRST.west(2).above(y), Blocks.BEDROCK);
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(!c.isGatheringTask() && !c.isWorking() && c.workResult(id) != null, "Still at work: " + report(c));
            String said = c.workResult(id).message();
            h.assertTrue(said.contains("Не смог вернуться из пещеры"), "SETUP: " + said);
            h.assertTrue(said.contains(LEFT), "Nothing of the open breach: " + said);
        });
    }

    /**
     * A chicken keeps the upper cell of the breach from being plugged, and the lower one opens again and again, so the cave holds him
     * until the reserve for it is out: the order ends by time and says the breach is open.
     */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void theTimeReserveOfACaveRunningOutTellsOfTheOpenBreach(GameTestHelper h) {
        mountain(h, false);
        for (BlockPos cell : new BlockPos[]{FIRST, FIRST.below(), FIRST.west()}) h.setBlock(cell, Blocks.AIR);
        Mob chicken = h.spawn(EntityType.CHICKEN, FIRST);
        chicken.setNoAi(true);
        chicken.setPersistenceRequired();
        CompanionEntity c = rig(h);
        long id = start(h, c, 1);
        int[] since = {-1};
        h.onEachTick(() -> {
            if (!c.isGatheringTask()) return;
            if (since[0] < 0) {
                if (!c.expeditionCavePhase().equals("SEAL")) return;
                c.expireExpeditionStep();
            }
            for (int slot = 0; CompanionSeal.available(c) < 8 && slot < c.getContainerSize(); slot++) {
                if (c.getItem(slot).isEmpty()) c.setItem(slot, new ItemStack(Blocks.COBBLESTONE, 64));
            }
            if (++since[0] % 100 == 0) h.setBlock(FIRST.below(), Blocks.AIR);
        });
        h.succeedWhen(() -> {
            h.assertTrue(since[0] >= 0 && !c.isGatheringTask() && !c.isWorking() && c.workResult(id) != null, "Still at work: " + report(c));
            String said = c.workResult(id).message();
            h.assertTrue(said.contains("Время вылазки вышло") && since[0] >= 1100 && h.getBlockState(FIRST).isAir(), "SETUP, ticks " + since[0] + ": " + said);
            h.assertTrue(said.contains(LEFT), "Nothing of the open breach: " + said);
        });
    }
}
