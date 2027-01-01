package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

import static dev.aicompanion.gametest.CompanionMineArena.GROUND;
import static dev.aicompanion.gametest.CompanionMineArena.TIMEOUT;
import static dev.aicompanion.gametest.CompanionMineArena.carveMine;
import static dev.aicompanion.gametest.CompanionMineArena.count;
import static dev.aicompanion.gametest.CompanionMineArena.ended;
import static dev.aicompanion.gametest.CompanionMineArena.mountain;
import static dev.aicompanion.gametest.CompanionMineArena.report;
import static dev.aicompanion.gametest.CompanionMineArena.rig;

/** «Иди ко мне» at the bottom of his own mine, off the mine order: what he digs on the walk leaves his stairs whole. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionComeFromMineTests {
    /** The pocket with the drops: this many cells back under the stairs from the step he stands in, and the drops in it. He stands a while before the call. */
    private static final int POCKET = 4, DROPS = 3, SETTLE = 20;
    /** How far round the foot of the stairs the rock is one he does not dig, as the planks and the gravel of the old mineshaft there. */
    private static final int SHELL = 6;
    /** A stone order of a few blocks: the floor of the next step is the nearest one. */
    private static final int STONES = 3;
    /** The stair of the scenes with the player under or behind the stairs, and how far from it he is: more than four cells, or standing still is near enough. */
    private static final int STAIR = 8, AWAY = 4;
    /** Ticks a rescue of a few blocks is done in; with the floor over his head never dug it took six minutes. */
    private static final int SOON = 1000;

    private CompanionComeFromMineTests() { }

    /**
     * Run r155c of seed 7 (15.12): called from the surface out of the step he was digging, he first took up drops of his that lay in a cave
     * beside, and the walk dug to them through the floor of his last stair. The next stair was two blocks up from there, and he never came out:
     * «Не могу к тебе пройти». The drops are his, and so is the player: the way to them goes round the stairs, then he climbs.
     */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void comesUpHisStairsAfterTakingTheDropsLyingUnderThem(GameTestHelper h) { comesUp(h, false); }

    /** The same with stairs he cut up to the surface in a mine begun on the ground: they are in the record as the way above, not as its stands. */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void comesUpTheStairsHeCutToTheSurfaceAfterTakingTheDropsLyingUnderThem(GameTestHelper h) { comesUp(h, true); }

    /** Ticket 167: «накопай камня» at the foot of his stairs. The floor of the next step is one of the nearest stones there, and it stays: it is his way up. */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void stoneOrderedAtTheFootOfHisStairsIsNotTakenFromTheirFloors(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        List<BlockPos> stairs = carveMine(h, c, 0);
        BlockPos foot = stairs.getLast(), nextFloor = foot.relative(Direction.SOUTH);
        // The walls round the foot are no stone for the order: the floor of the next step is the nearest, the walls higher up the stairs are the rest.
        for (BlockPos cell : BlockPos.betweenClosed(foot.offset(-1, -1, -1), foot.offset(1, 3, 1)))
            if (!cell.equals(nextFloor) && !h.getLevel().getBlockState(cell).isAir()) h.getLevel().setBlock(cell, Blocks.POLISHED_ANDESITE.defaultBlockState(), 2 | 16);
        c.teleportTo(foot.getX() + .5, foot.getY(), foot.getZ() + .5);
        long[] order = {0};
        h.runAfterDelay(SETTLE, () -> {
            h.assertTrue(c.startWork("gather_stone", "", STONES).success(), "The stone order is not accepted: " + c.getLastTaskResult());
            order[0] = c.activeWorkId();
        });
        h.onEachTick(() -> {
            for (BlockPos stand : stairs)
                h.assertTrue(!h.getLevel().getBlockState(stand.below()).isAir(), "He dug out the floor of his stair at " + stand.toShortString() + " | " + report(c));
        });
        h.succeedWhen(() -> {
            h.assertTrue(order[0] != 0, "Not ordered yet");
            CompanionActionResult result = ended(h, c, order[0]);
            h.assertTrue(result.success(), "He said «" + result.message() + "» | " + report(c));
        });
    }

    /**
     * Ticket 167: the player is in a cave under the stairs, with no way to him. The self-rescue dug the block under its own feet, the floor of the stair he
     * stood on. He steps aside first and goes down there. Without «Пробивать проход», which would find its own way round the stairs.
     */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void goesDownToThePlayerUnderHisStairsBesideThem(GameTestHelper h) { goesDown(h, true, 3); }

    /** The cave is deeper, with more than one block of rock over it: beside the stair he must stand clear of its edge, or he hangs on it over the hole. */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void goesDownToThePlayerDeepUnderHisStairsBesideThem(GameTestHelper h) { goesDown(h, true, 6); }

    /** The same with nothing to dig on either side of the stair: he still comes, through the floor. */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void goesDownToThePlayerThroughTheStairWithNoSideToTake(GameTestHelper h) { goesDown(h, false, 3); }

    private static void goesDown(GameTestHelper h, boolean sides, int deep) {
        mountain(h, false);
        CompanionEntity c = rig(h);
        List<BlockPos> stairs = carveMine(h, c, 0);
        BlockPos stand = stairs.get(STAIR), cave = stand.below(deep);
        hollow(h, cave.offset(-1, 0, 0), cave.offset(1, 1, AWAY));
        if (!sides) for (BlockPos side : List.of(stand.east(), stand.west())) for (int up = 0; up < 3; up++)
            h.getLevel().setBlock(side.above(up), Blocks.POLISHED_ANDESITE.defaultBlockState(), 2 | 16);
        // One shaft on one side is all he needs: the other wall stays shut.
        if (sides) h.onEachTick(() -> h.assertTrue(!h.getLevel().getBlockState(stand.east()).isAir() || !h.getLevel().getBlockState(stand.west()).isAir(), "He opened both walls of the stair | " + report(c)));
        comesTo(h, c, sides ? stairs : null, stand, cave.south(AWAY), true);
    }

    /** The player in a pocket behind the stairs, level with him: the block between is the floor of the next stair up. He may fail to come, the stairs stay whole. */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void calledFromBehindHisStairsHeLeavesTheirFloorsAlone(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = rig(h);
        List<BlockPos> stairs = carveMine(h, c, 0);
        BlockPos stand = stairs.get(STAIR), pocket = stand.south(AWAY + 1);
        hollow(h, pocket, pocket.above());
        comesTo(h, c, stairs, stand, pocket, false);
    }

    /** Shut in right under his own stairs and called from the surface: the block over his head is their floor, the way up is cut beside or under it. */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void shutInUnderHisStairsHeCutsHisWayUpPastThem(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = rig(h);
        List<BlockPos> stairs = carveMine(h, c, 0);
        BlockPos cell = stairs.get(STAIR).below(3);
        hollow(h, cell, cell.above());
        comesTo(h, c, stairs, cell, stairs.getFirst().south(AWAY), true);
    }

    /** Shut in under his stairs and following the player, who stands on the next one down: no way past them leads nearer, so the floor over his head goes in the end. */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = SOON, skyAccess = true)
    public static void shutInUnderHisStairsBesideThePlayerHeGetsOut(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = rig(h);
        List<BlockPos> stairs = carveMine(h, c, 0);
        BlockPos stand = stairs.get(STAIR), player = stairs.get(STAIR + 1), cell = stand.below(3);
        hollow(h, cell, cell.above());
        c.setDigThrough(false);
        c.teleportTo(cell.getX() + .5, cell.getY(), cell.getZ() + .5);
        h.getLevel().getPlayerByUUID(c.getOwnerId()).teleportTo(player.getX() + .5, player.getY(), player.getZ() + .5);
        c.setFollowing(true);
        h.succeedWhen(() -> h.assertTrue(c.getY() >= stand.getY() - 1, "He stays shut in at " + c.blockPosition().toShortString() + " | " + report(c)));
    }

    private static void hollow(GameTestHelper h, BlockPos from, BlockPos to) {
        for (BlockPos cell : BlockPos.betweenClosed(from, to)) h.getLevel().setBlock(cell, Blocks.AIR.defaultBlockState(), 2 | 16);
    }

    /** «Иди ко мне» from {@code from} to the player at {@code to}; {@code stairs}: the stands whose floors must stay, null if they may go. */
    private static void comesTo(GameTestHelper h, CompanionEntity c, List<BlockPos> stairs, BlockPos from, BlockPos to, boolean arrives) {
        c.setFollowing(false);
        c.setDigThrough(false);
        c.teleportTo(from.getX() + .5, from.getY(), from.getZ() + .5);
        h.getLevel().getPlayerByUUID(c.getOwnerId()).teleportTo(to.getX() + .5, to.getY(), to.getZ() + .5);
        long[] order = {0};
        boolean[] dug = {false};
        h.runAfterDelay(SETTLE, () -> {
            h.assertTrue(c.startWork("come", "", 1).success(), "«Ко мне» not accepted: " + c.getLastTaskResult());
            order[0] = c.activeWorkId();
        });
        h.onEachTick(() -> {
            String status = c.getLastTaskResult();
            dug[0] |= status.startsWith("Выбираюсь") || status.startsWith("Расчищаю") || status.startsWith("Спускаюсь");
            if (stairs == null) return;
            for (BlockPos stand : stairs)
                h.assertTrue(!h.getLevel().getBlockState(stand.below()).isAir(), "He dug out the floor of his stair at " + stand.toShortString() + ", standing at " + c.blockPosition().toShortString() + " | " + report(c));
        });
        h.succeedWhen(() -> {
            h.assertTrue(order[0] != 0, "Not called yet");
            CompanionActionResult result = ended(h, c, order[0]);
            h.assertTrue(dug[0], "The self-rescue never dug, the scene proves nothing | " + report(c));
            h.assertTrue(stairs != null || h.getLevel().getBlockState(from.below()).isAir(), "He came without digging through the stair | " + report(c));
            h.assertTrue(result.success() || !arrives, "He said «" + result.message() + "» at " + c.blockPosition().toShortString() + " | " + report(c));
        });
    }

    private static void comesUp(GameTestHelper h, boolean cutUp) {
        mountain(h, false);
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        // A torch of his set in the tunnel ends it: what holds a torch is not dug.
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.TORCH)) c.setItem(slot, ItemStack.EMPTY);
        List<BlockPos> stairs = carveMine(h, c, 0);
        if (cutUp) {
            c.mineSite().clear();
            c.mineSite().start(stairs.getFirst().relative(Direction.SOUTH, POCKET), Direction.SOUTH);
            for (BlockPos stand : stairs.reversed()) c.mineSite().wayCut(stand);
        }
        BlockPos foot = stairs.getLast(), step = foot.relative(Direction.NORTH).below(), pocket = step.relative(Direction.SOUTH, POCKET);
        // The next step down, dug and not yet in the record.
        for (int up = 0; up < 3; up++) h.getLevel().setBlock(step.above(up), Blocks.AIR.defaultBlockState(), 2 | 16);
        shell(h, step, pocket);
        for (BlockPos cell : List.of(pocket, pocket.above())) h.getLevel().setBlock(cell, Blocks.AIR.defaultBlockState(), 2 | 16);
        ItemEntity drop = new ItemEntity(h.getLevel(), pocket.getX() + .5, pocket.getY(), pocket.getZ() + .5, new ItemStack(Items.DIORITE, DROPS));
        drop.setDeltaMovement(Vec3.ZERO);
        drop.setNoPickUpDelay();
        h.getLevel().addFreshEntity(drop);
        c.teleportTo(step.getX() + .5, step.getY(), step.getZ() + .5);
        long[] order = {0};
        // The mine order does not dig on a walk, so the drops wait for the call.
        h.runAfterDelay(SETTLE, () -> {
            c.claimDrops(List.of(drop));
            h.assertTrue(c.startWork("come", "", 1).success(), "«Ко мне» not accepted: " + c.getLastTaskResult());
            order[0] = c.activeWorkId();
        });
        int surface = h.absolutePos(new BlockPos(0, GROUND, 0)).getY();
        h.succeedWhen(() -> {
            h.assertTrue(order[0] != 0, "Not called yet");
            CompanionActionResult result = ended(h, c, order[0]);
            h.assertTrue(result.success() && c.getBlockY() >= surface, "He said «" + result.message() + "» at " + c.blockPosition().toShortString() + " | " + report(c));
            h.assertTrue(count(c, Items.DIORITE) == DROPS, "The drops were left: " + count(c, Items.DIORITE) + " | " + report(c));
            for (BlockPos stand : stairs)
                h.assertTrue(!h.getLevel().getBlockState(stand.below()).isAir(), "He dug out the floor of his stair at " + stand.toShortString() + " | " + report(c));
        });
    }

    /** Polished stone all round, so that no new steps can be cut; natural rock only straight under the stairs, the short way to the pocket, and in a lane beside it. */
    private static void shell(GameTestHelper h, BlockPos step, BlockPos pocket) {
        for (BlockPos cell : BlockPos.betweenClosed(step.offset(-SHELL, 0, -SHELL), pocket.offset(SHELL, 2 * SHELL, SHELL))) {
            boolean way = cell.getY() <= step.getY() + 1 && cell.getZ() >= step.getZ() && cell.getZ() <= pocket.getZ() && (cell.getX() == step.getX() || cell.getX() == step.getX() + 1);
            if (!way && h.getLevel().getBlockState(cell).is(BlockTags.BASE_STONE_OVERWORLD)) h.getLevel().setBlock(cell, Blocks.POLISHED_ANDESITE.defaultBlockState(), 2 | 16);
        }
    }
}
