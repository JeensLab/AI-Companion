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
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/**
 * Three places where the pickup stood or walked to and fro for nothing (ticket 315, from the mine series' journals): a drop three below the
 * end of the stairs whose only way goes up first, a current that held him half a block short of a drop, and a drop in water with no way to it,
 * stood by for nine seconds again after every four blocks.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionLootLoopTests {
    private static ItemEntity cobble(GameTestHelper h, double x, double y, double z) {
        Vec3 at = h.absoluteVec(new Vec3(x, y, z));
        ItemEntity item = new ItemEntity(h.getLevel(), at.x, at.y, at.z, new ItemStack(Items.COBBLESTONE), 0, 0, 0);
        h.getLevel().addFreshEntity(item);
        return item;
    }

    /** The mine's mountain with the stairs dug six steps north of the entrance; he stands at its top, the face is (24, 16, 18). */
    private static CompanionEntity stairs(GameTestHelper h) {
        CompanionMineArena.mountain(h);
        CompanionEntity c = CompanionMineArena.rig(h);
        var entrance = new BlockPos(CompanionMineArena.CENTER, CompanionMineArena.GROUND + 1, CompanionMineArena.CENTER);
        for (int k = 0; k <= 6; k++) open(h, entrance.getX(), entrance.getY() - k, entrance.getZ() - k);
        var site = c.mineSite();
        site.start(h.absolutePos(entrance), net.minecraft.core.Direction.NORTH);
        for (int k = 1; k <= 6; k++) site.reached(h.absolutePos(entrance.offset(0, -k, -k)));
        return c;
    }

    private static void open(GameTestHelper h, int x, int y, int z) {
        for (int dy = 0; dy < 3; dy++) h.setBlock(new BlockPos(x, y + dy, z), Blocks.AIR);
    }

    private static int feet(GameTestHelper h, CompanionEntity c) { return h.relativePos(c.blockPosition()).getY(); }

    /** The drop lies down a side passage that starts two steps above the face: going for it begins with a climb that puts it out of the mine's reach. */
    @GameTest(template = "marathon_cave", timeoutTicks = 1500)
    public static void aDropThreeBelowReachedOnlyByGoingUpDoesNotStopTheStairs(GameTestHelper h) {
        CompanionEntity c = stairs(h);
        open(h, 25, 18, 20);
        for (int x = 26; x <= 31; x++) open(h, x, 43 - x, 20);
        c.claimDrops(List.of(cobble(h, 31.5, 12, 20.5)));
        CompanionMineArena.start(h, c, 1);
        long[] at15 = {-1};
        int[] last = {0, 0};
        h.onEachTick(() -> {
            int y = feet(h, c);
            if (y == 15 && at15[0] < 0) at15[0] = h.getTick();
            if (last[0] == 15 && y == 16) last[1]++;
            if (y == 15 || y == 16) last[0] = y;
            h.assertTrue(!c.getLastTaskResult().contains("Потерял"), "He lost his stairs at tick " + h.getTick() + " after " + last[1] + " climbs back");
            if (at15[0] < 0 || h.getTick() < at15[0] + 200) return;
            h.assertTrue(y <= 14, "200 ticks after the first step down he is at y " + y + " after " + last[1] + " climbs back: " + c.getLastTaskResult());
            h.succeed();
        });
    }

    /** The same depth with the way going only down is still taken. */
    @GameTest(template = "marathon_cave", timeoutTicks = 800)
    public static void aDropThreeBelowWithAWayDownIsStillTaken(GameTestHelper h) {
        CompanionEntity c = stairs(h);
        for (int x = 25; x <= 27; x++) open(h, x, 40 - x, 18);
        CompanionSingleRouteTests.box(h, 24, 19, 24, 24, 19, 24, Blocks.AIR);
        c.teleportTo(h.absoluteVec(new Vec3(24.5, 16, 18.5)).x, h.absoluteVec(new Vec3(24.5, 16, 18.5)).y, h.absoluteVec(new Vec3(24.5, 16, 18.5)).z);
        ItemEntity item = cobble(h, 27.5, 13, 18.5);
        c.claimDrops(List.of(item));
        CompanionMineArena.start(h, c, 1);
        h.succeedWhen(() -> h.assertTrue(item.isRemoved(), "Not taken, he is at " + h.relativePos(c.blockPosition()).toShortString()));
    }

    private static void slab(GameTestHelper h) {
        CompanionSingleRouteTests.box(h, 0, 0, 0, 23, 12, 23, Blocks.AIR);
        CompanionSingleRouteTests.box(h, 0, 0, 0, 23, 4, 23, Blocks.STONE);
    }

    /** A channel one wide with water running to the far end, and a drop in a pocket in its wall just upstream of the border of a cell. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void aCurrentDoesNotHoldHimHalfABlockShortOfADrop(GameTestHelper h) {
        CompanionSingleRouteTests.box(h, 0, 0, 0, 12, 8, 14, Blocks.AIR);
        CompanionSingleRouteTests.box(h, 3, 1, 1, 7, 4, 11, Blocks.STONE);
        CompanionSingleRouteTests.box(h, 5, 2, 2, 5, 4, 10, Blocks.AIR);
        h.setBlock(new BlockPos(4, 3, 3), Blocks.AIR);
        h.setBlock(new BlockPos(5, 2, 2), Blocks.WATER);
        CompanionEntity c = CompanionSingleRouteTests.spawn(h, 5, 2, 8);
        ItemEntity[] item = {null};
        h.runAtTickTime(60, () -> {
            Vec3 at = h.absoluteVec(new Vec3(5.5, 2, 6.2));
            c.teleportTo(at.x, at.y, at.z);
            item[0] = cobble(h, 4.5, 3, 3.2);
            c.claimDrops(List.of(item[0]));
        });
        h.runAtTickTime(220, () -> {
            h.assertTrue(item[0].isRemoved(), "Held short of the drop at " + h.relativeVec(c.position()));
            h.succeed();
        });
    }

    private static boolean waited(CompanionEntity c) {
        try {
            Object loot = CompanionSingleRouteTests.field(c, "loot");
            var pending = loot.getClass().getDeclaredMethod("hasPending"); pending.setAccessible(true);
            return (boolean) pending.invoke(loot);
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    /** A drop in a shut pocket of water: the ticks the work waits for it, then the ticks again six blocks on. */
    private static void shutWater(GameTestHelper h, boolean belonging, int firstMin, int firstMax, int secondMin, int secondMax) {
        slab(h);
        h.setBlock(new BlockPos(4, 2, 6), Blocks.WATER);
        h.setBlock(new BlockPos(4, 3, 6), Blocks.AIR);
        CompanionEntity c = CompanionSingleRouteTests.spawn(h, 8, 5, 6);
        int[] ticks = {0, 0};
        h.runAtTickTime(10, () -> {
            ItemEntity item = cobble(h, 4.5, 2.2, 6.5);
            if (belonging) item.getPersistentData().putUUID("aicompanion:belongings", UUID.randomUUID());
            c.claimDrops(List.of(item));
        });
        h.onEachTick(() -> { if (h.getTick() > 10 && waited(c)) ticks[h.getTick() <= 210 ? 0 : 1]++; });
        h.runAtTickTime(210, () -> {
            Vec3 at = h.absoluteVec(new Vec3(14.5, 5, 6.5));
            c.teleportTo(at.x, at.y, at.z);
        });
        h.runAtTickTime(410, () -> {
            h.assertTrue(ticks[0] >= firstMin && ticks[0] <= firstMax && ticks[1] >= secondMin && ticks[1] <= secondMax,
                    "Waited " + ticks[0] + " then " + ticks[1] + " ticks");
            h.succeed();
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void aDropInShutWaterStopsHimOnceAndShortly(GameTestHelper h) { shutWater(h, false, 40, 150, 0, 10); }

    /** What he lost at death is waited for as long as before. */
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void aBelongingInShutWaterIsWaitedForAsBefore(GameTestHelper h) { shutWater(h, true, 120, 200, 120, 200); }

    /** A drop sunk to the bottom of a pond four deep comes up and is taken. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void aDropRisingFromTheBottomOfAPondIsStillTaken(GameTestHelper h) {
        slab(h);
        CompanionSingleRouteTests.box(h, 10, 1, 16, 12, 4, 18, Blocks.WATER);
        CompanionEntity c = CompanionSingleRouteTests.spawn(h, 8, 5, 17);
        ItemEntity[] item = {null};
        h.runAtTickTime(10, () -> {
            item[0] = cobble(h, 11.5, 1.1, 17.5);
            c.claimDrops(List.of(item[0]));
        });
        h.runAtTickTime(20, () -> h.succeedWhen(() -> h.assertTrue(item[0].isRemoved(),
                "Not taken: drop " + h.relativeVec(item[0].position()) + ", he " + h.relativeVec(c.position()))));
    }

    /**
     * A block broken over deep water: its drop starts as a harvest's does, sinks far and comes up again. He is on the bank and waits for it
     * the whole way, as he did before drops in water got their one wait.
     */
    private static void harvestIntoPond(GameTestHelper h, int depth, int over) {
        CompanionSingleRouteTests.box(h, 0, 0, 0, 30, 12, 30, Blocks.STONE);
        CompanionSingleRouteTests.box(h, 0, 13, 0, 30, 20, 30, Blocks.AIR);
        CompanionSingleRouteTests.box(h, 12, 13 - depth, 12, 16, 12, 16, Blocks.WATER);
        CompanionEntity c = CompanionSingleRouteTests.spawn(h, 9, 13, 14);
        ItemEntity[] item = {null};
        h.runAtTickTime(10, () -> {
            item[0] = cobble(h, 14.5, 13.35 + over, 14.5);
            item[0].setDeltaMovement(0, .12, 0);
            item[0].setPickUpDelay(10);
            c.claimDrops(List.of(item[0]));
        });
        h.onEachTick(() -> {
            if (item[0] == null) return;
            if (item[0].isRemoved()) h.succeed();
            else h.assertTrue(waited(c), "Stopped waiting at tick " + h.getTick() + ", the drop at " + h.relativeVec(item[0].position()));
        });
    }

    @GameTest(template = "marathon_cave", timeoutTicks = 700)
    public static void aHarvestSunkEightDeepIsWaitedForUntilItIsTaken(GameTestHelper h) { harvestIntoPond(h, 8, 3); }

    /** Deep enough that it is still sinking when a try of standing by it would have run out. */
    @GameTest(template = "marathon_cave", timeoutTicks = 700)
    public static void aHarvestSunkTenDeepIsWaitedForUntilItIsTaken(GameTestHelper h) { harvestIntoPond(h, 10, 0); }
}
