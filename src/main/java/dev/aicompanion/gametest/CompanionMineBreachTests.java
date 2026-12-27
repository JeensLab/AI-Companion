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

    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void passesAnOldBreachWithNoBlocks(GameTestHelper h) { deeper(h, false, 0); }

    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void passesAnOldBreachWithThreeZombiesBehind(GameTestHelper h) { deeper(h, true, 3); }

    /** A breach left open (a chicken in it), the stairs dug on past it; the next order must still come down to the foot of those stairs. */
    private static void deeper(GameTestHelper h, boolean blocks, int zombies) {
        mountain(h, false);
        for (BlockPos cell : new BlockPos[]{FIRST, FIRST.west()}) h.setBlock(cell, Blocks.AIR);
        Mob chicken = h.spawn(EntityType.CHICKEN, FIRST);
        chicken.setNoAi(true);
        chicken.setPersistenceRequired();
        CompanionEntity c = rig(h);
        long first = start(h, c, 1);
        long[] second = {0};
        int[] stands = {0, 99};
        BlockPos[] foot = {null};
        h.onEachTick(() -> {
            if (second[0] == 0 && c.isGatheringTask() && rel(h, c.blockPosition()).getY() <= FEET.getY() - 6) c.expireExpeditionStep();
            if (second[0] == 0 && !c.isGatheringTask() && !c.isWorking() && c.workResult(first) != null) {
                h.assertTrue(h.getBlockState(FIRST).isAir(), "SETUP: plugged at once: " + c.workResult(first).message());
                stands[0] = c.mineSite().stands().size();
                foot[0] = c.mineSite().foot();
                chicken.discard();
                for (int slot = 0; !blocks && slot < c.getContainerSize(); slot++) if (CompanionSeal.seals(c.getItem(slot))) c.setItem(slot, ItemStack.EMPTY);
                for (int i = 1; zombies > 0 && i <= 6; i++) for (int y = 0; y < 2; y++) h.setBlock(FIRST.west(i).above(y), Blocks.AIR);
                for (int i = 0; i < zombies; i++) { Mob z = h.spawn(EntityType.ZOMBIE, FIRST.west(4 + i)); z.setNoAi(true); z.setPersistenceRequired(); }
                BlockPos top = h.absolutePos(new BlockPos(CENTER, GROUND + 1, CENTER));
                c.teleportTo(top.getX() + .5, top.getY(), top.getZ() + .5);
                second[0] = start(h, c, 1);
            }
            if (second[0] != 0) stands[1] = Math.min(stands[1], c.mineSite().stands().size());
        });
        h.succeedWhen(() -> {
            h.assertTrue(second[0] != 0, "Still the first order: " + report(c));
            var ended = c.workResult(second[0]);
            if (ended != null && !c.isWorking() || stands[1] < stands[0]) h.fail("Stands " + stands[0] + " -> " + stands[1] + ", y " + rel(h, c.blockPosition()).getY() + ", ended: " + (ended == null ? "no" : ended.message()) + " | " + c.getLastTaskResult());
            h.assertTrue(c.blockPosition().closerThan(foot[0], 1.5), "Not at the foot yet: " + report(c));
        });
    }

    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void leavesThePlayersTorchInTheHole(GameTestHelper h) {
        next(h, () -> h.setBlock(SECOND, Blocks.TORCH), () -> h.assertTrue(h.getBlockState(SECOND).is(Blocks.TORCH), "The player's torch is gone: " + h.getBlockState(SECOND)));
    }

    /** The cave is filled by the player, who has dug a passage of his own to the same step from the other side. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void leavesThePlayersOwnPassageOpen(GameTestHelper h) {
        next(h, () -> {
            h.setBlock(SECOND, Blocks.STONE);
            h.setBlock(SECOND.east(), Blocks.STONE);
            for (int i = 1; i <= 5; i++) { h.setBlock(FEET.west(i), Blocks.AIR); h.setBlock(FEET.west(i).above(), Blocks.AIR); }
        }, () -> h.assertTrue(h.getBlockState(FEET.west()).isAir() && h.getBlockState(FEET.west().above()).isAir(), "The player's passage is plugged: " + h.getBlockState(FEET.west()) + " " + h.getBlockState(FEET.west().above())));
    }

    /** As the scene of the PR: a stop after the first plug, {@code change} by the player, the next way down past the step, {@code check}. */
    private static void next(GameTestHelper h, Runnable change, Runnable check) {
        mountain(h, false);
        for (BlockPos cell : new BlockPos[]{FIRST, FIRST.west(), SECOND, SECOND.east()}) h.setBlock(cell, Blocks.AIR);
        CompanionEntity c = rig(h);
        start(h, c, 1);
        long[] second = {0};
        h.onEachTick(() -> {
            if (second[0] != 0 || !c.isGatheringTask() || h.getBlockState(FIRST).isAir()) return;
            c.stopGatheringForPlayer();
            h.assertTrue(h.getBlockState(SECOND).isAir(), "SETUP: the second cave was plugged before the stop");
            change.run();
            BlockPos top = h.absolutePos(new BlockPos(CENTER, GROUND + 1, CENTER));
            c.teleportTo(top.getX() + .5, top.getY(), top.getZ() + .5);
            second[0] = start(h, c, 1);
        });
        h.succeedWhen(() -> {
            h.assertTrue(second[0] != 0 && (rel(h, c.blockPosition()).getY() <= FEET.getY() - 2 || !c.isWorking()), "Not past yet: " + report(c));
            check.run();
        });
    }

    /** «Стоп» in the middle of the step that opened the cave, both his cells dug: the next order must not fill the cells he has just dug. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void doesNotPlugHisOwnHalfDugStep(GameTestHelper h) {
        mountain(h, false);
        for (BlockPos cell : new BlockPos[]{FIRST, FIRST.west()}) h.setBlock(cell, Blocks.AIR);
        CompanionEntity c = rig(h);
        start(h, c, 1);
        long[] second = {0};
        String[] filled = {""};
        h.onEachTick(() -> {
            if (second[0] == 0 && c.isGatheringTask() && !c.expeditionCavePhase().equals("IDLE") && h.getBlockState(FEET).isAir() && h.getBlockState(FIRST).isAir()) {
                h.assertTrue(!c.mineSite().foot().equals(h.absolutePos(FEET)), "SETUP: the step is in the record already");
                c.stopGatheringForPlayer();
                BlockPos top = h.absolutePos(new BlockPos(CENTER, GROUND + 1, CENTER));
                c.teleportTo(top.getX() + .5, top.getY(), top.getZ() + .5);
                second[0] = start(h, c, 1);
            }
            if (second[0] != 0) for (BlockPos cell : new BlockPos[]{FEET, FEET.above(), FEET.above(2)}) if (h.getBlockState(cell).is(Blocks.COBBLESTONE) && !filled[0].contains(cell.toShortString())) filled[0] += " " + cell.toShortString();
        });
        h.succeedWhen(() -> {
            h.assertTrue(second[0] != 0 && (rel(h, c.blockPosition()).getY() <= FEET.getY() - 2 || !c.isWorking()), "Not past yet: " + report(c));
            if (!filled[0].isEmpty()) h.fail("He plugged the cells of his own step:" + filled[0] + ", now " + rel(h, c.blockPosition()) + " " + c.getLastTaskResult());
        });
    }

    /** A breach he gave up on (a chicken in it), the stairs dug on, then «стоп»: the answer names the open breach. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aLaterStopTellsOfTheBreachGivenUp(GameTestHelper h) {
        mountain(h, false);
        for (BlockPos cell : new BlockPos[]{FIRST, FIRST.west()}) h.setBlock(cell, Blocks.AIR);
        Mob chicken = h.spawn(EntityType.CHICKEN, FIRST);
        chicken.setNoAi(true);
        chicken.setPersistenceRequired();
        CompanionEntity c = rig(h);
        long id = start(h, c, 1);
        String[] said = {null};
        h.succeedWhen(() -> {
            if (said[0] == null) {
                h.assertTrue(rel(h, c.blockPosition()).getY() <= FEET.getY() - 3, "Not past yet: " + report(c));
                h.assertTrue(h.getBlockState(FIRST).isAir(), "SETUP: plugged");
                c.stopGatheringForPlayer();
                said[0] = c.workResult(id).message();
            }
            h.assertTrue(said[0].contains("Пролом"), "The stop says nothing of the open breach: " + said[0]);
        });
    }

    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void theOrderAfterKeepsTheStairsNoBlocks(GameTestHelper h) { third(h, false, 0); }

    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void theOrderAfterKeepsTheStairsZombies(GameTestHelper h) { third(h, true, 3); }

    /** Order 1 leaves the breach and digs on; order 2 passes it (no blocks, or zombies behind it); order 3, all well again, must still have the stairs below. */
    private static void third(GameTestHelper h, boolean blocks, int zombies) {
        mountain(h, false);
        for (BlockPos cell : new BlockPos[]{FIRST, FIRST.west()}) h.setBlock(cell, Blocks.AIR);
        Mob chicken = h.spawn(EntityType.CHICKEN, FIRST);
        chicken.setNoAi(true);
        chicken.setPersistenceRequired();
        CompanionEntity c = rig(h);
        long[] id = {start(h, c, 1)};
        int[] order = {1}, stands = {0};
        String[] bad = {null}, said = {""};
        java.util.List<Mob> foes = new java.util.ArrayList<>();
        Runnable up = () -> {
            BlockPos top = h.absolutePos(new BlockPos(CENTER, GROUND + 1, CENTER));
            c.teleportTo(top.getX() + .5, top.getY(), top.getZ() + .5);
            order[0]++;
            id[0] = start(h, c, 1);
        };
        h.onEachTick(() -> {
            boolean over = !c.isGatheringTask() && !c.isWorking() && c.workResult(id[0]) != null;
            int y = rel(h, c.blockPosition()).getY();
            if (order[0] == 1) {
                if (!over) { if (y <= FEET.getY() - 6) c.expireExpeditionStep(); return; }
                stands[0] = c.mineSite().stands().size();
                chicken.discard();
                for (int slot = 0; !blocks && slot < c.getContainerSize(); slot++) if (CompanionSeal.seals(c.getItem(slot))) c.setItem(slot, ItemStack.EMPTY);
                for (int i = 1; zombies > 0 && i <= 6; i++) for (int k = 0; k < 2; k++) h.setBlock(FIRST.west(i).above(k), Blocks.AIR);
                for (int i = 0; i < zombies; i++) { Mob z = h.spawn(EntityType.ZOMBIE, FIRST.west(4 + i)); z.setNoAi(true); z.setPersistenceRequired(); foes.add(z); }
                up.run();
            } else if (order[0] == 2) {
                if (!over && y > FEET.getY() - 6) return;
                if (!over) c.stopGatheringForPlayer();
                said[0] = c.workResult(id[0]).message();
                foes.forEach(Mob::discard);
                c.setItem(c.getContainerSize() - 1, new ItemStack(Blocks.COBBLESTONE, 64));
                up.run();
            } else if (bad[0] == null && c.mineSite().stands().size() < stands[0]) bad[0] = "Stands " + stands[0] + " -> " + c.mineSite().stands().size() + " in order 3; order 2 said: " + said[0];
        });
        h.succeedWhen(() -> {
            h.assertTrue(bad[0] == null, bad[0]);
            h.assertTrue(order[0] == 3 && rel(h, c.blockPosition()).getY() <= FEET.getY() - 5, "Not down yet, order " + order[0] + ": " + report(c));
        });
    }

    /** The player has dug on through the very hole, a passage of his own to the stairs, clear of the steps still to dig: the hole is his now. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void leavesAPassageDugThroughTheHole(GameTestHelper h) {
        next(h, () -> { for (int i = 1; i <= 4; i++) h.setBlock(SECOND.south(i), Blocks.AIR); },
                () -> h.assertTrue(h.getBlockState(SECOND).isAir(), "The player's passage is plugged: " + h.getBlockState(SECOND)));
    }

    /** Two caves open beside the step when he is stopped: the answer speaks of breaches, not of one. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aStopBesideTwoOpenCavesSpeaksOfBoth(GameTestHelper h) {
        mountain(h, false);
        for (BlockPos cell : new BlockPos[]{FIRST, FIRST.west(), SECOND, SECOND.east()}) h.setBlock(cell, Blocks.AIR);
        CompanionEntity c = rig(h);
        long id = start(h, c, 1);
        h.succeedWhen(() -> {
            h.assertTrue(!c.expeditionCavePhase().equals("IDLE") && h.getBlockState(FEET).isAir() && h.getBlockState(FIRST).isAir(), "Not yet: " + report(c));
            c.stopGatheringForPlayer();
            String said = c.workResult(id).message();
            h.assertTrue(said.contains("Проломы в пещеру остались открытыми."), "Two breaches told as: " + said);
        });
    }
}
