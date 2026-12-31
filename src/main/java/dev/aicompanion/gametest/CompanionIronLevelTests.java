package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

import static dev.aicompanion.gametest.CompanionMineArena.*;

/**
 * A trip after iron alone works at iron's level, not at the diamonds' (ticket 275). The test world lies wholly below iron's real level, so each
 * scene puts that level inside its mountain.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionIronLevelTests {
    private static final int TIMEOUT = 12000, IRON_AT = 12, WANTED = 3;
    private static final String IRON_ONLY = "iron_only:" + WANTED;

    /** Live run 26.12: the mine went down to the diamonds and four trips after iron dug there. Now the step of iron's height is where he tunnels. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aDeepMineIsTunnelledAtIronsLevelForIron(GameTestHelper h) {
        Scene s = deepMine(h);
        iron(h, s.stairs);
        start(h, s.c);
        int low = absolute(h, IRON_AT) - 1;
        h.onEachTick(() -> h.assertTrue(s.c.blockPosition().getY() >= low, "Went on down to " + rel(h, s.c.blockPosition()).toShortString()));
        h.succeedWhen(() -> got(h, s.c));
    }

    /** At the foot of his mine when the trip begins: up his own stairs to iron's level. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void fromTheDiamondsHeGoesUpToIronsLevel(GameTestHelper h) {
        Scene s = deepMine(h);
        iron(h, s.stairs);
        BlockPos foot = s.stairs.get(s.stairs.size() - 1);
        s.c.teleportTo(foot.getX() + .5, foot.getY(), foot.getZ() + .5);
        start(h, s.c);
        h.succeedWhen(() -> got(h, s.c));
    }

    /** In a tunnel left at an older base down there: back along it, then up the stairs. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void fromAnOldTunnelBelowHeGoesUpToIronsLevel(GameTestHelper h) {
        Scene s = deepMine(h);
        iron(h, s.stairs);
        var site = s.c.mineSite();
        BlockPos foot = site.foot();
        for (int k = 1; k <= 6; k++) for (BlockPos cell : new BlockPos[]{foot.east(k), foot.west(k)}) {
            h.getLevel().setBlock(cell, Blocks.AIR.defaultBlockState(), 2 | 16);
            h.getLevel().setBlock(cell.above(), Blocks.AIR.defaultBlockState(), 2 | 16);
        }
        for (var side : new net.minecraft.core.Direction[]{net.minecraft.core.Direction.EAST, net.minecraft.core.Direction.WEST}) {
            site.openTunnel(side);
            for (int k = 0; k < 6; k++) site.extendTunnel();
        }
        h.assertTrue(site.rebase(6, net.minecraft.core.Direction.WEST), "Base not moved");
        BlockPos end = foot.east(6);
        s.c.teleportTo(end.getX() + .5, end.getY(), end.getZ() + .5);
        start(h, s.c);
        h.succeedWhen(() -> got(h, s.c));
    }

    /** One diamond under the foot of his stairs holds him up: it stays (CI, 29.12: dug out, no leg of the way up to iron was found). */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void theDiamondUnderHisStairsStaysOnTheWayToIron(GameTestHelper h) {
        Scene s = deepMine(h, false);
        iron(h, s.stairs);
        BlockPos foot = s.stairs.get(s.stairs.size() - 1), end = foot.west(4);
        var site = s.c.mineSite();
        site.openTunnel(net.minecraft.core.Direction.WEST);
        for (int k = 1; k <= 4; k++) {
            for (BlockPos cell : new BlockPos[]{foot.west(k), foot.west(k).above()}) h.getLevel().setBlock(cell, Blocks.AIR.defaultBlockState(), 2 | 16);
            site.extendTunnel();
        }
        h.getLevel().setBlock(foot.below(), Blocks.DEEPSLATE_DIAMOND_ORE.defaultBlockState(), 2 | 16);
        s.c.teleportTo(end.getX() + .5, end.getY(), end.getZ() + .5);
        start(h, s.c);
        h.onEachTick(() -> h.assertTrue(h.getLevel().getBlockState(foot.below()).is(Blocks.DEEPSLATE_DIAMOND_ORE), "The diamond under his stairs is dug"));
        h.succeedWhen(() -> got(h, s.c));
    }

    /** The stairs below are only put aside: saved with the world, and the next trip after diamonds has them again. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void theNextDiamondTripHasTheDeepStairsAgain(GameTestHelper h) {
        Scene s = deepMine(h);
        iron(h, s.stairs);
        start(h, s.c);
        int deep = s.stairs.size() - 1;
        boolean[] after = {false};
        // Never plugged, so never dug again either: the columns below the cut stay as he first dug them, through both trips.
        List<BlockPos> below = s.stairs.stream().filter(stand -> stand.getY() < absolute(h, IRON_AT))
                .flatMap(stand -> java.util.Arrays.stream(new BlockPos[]{stand, stand.above(), stand.above(2)})).toList();
        h.onEachTick(() -> below.forEach(cell -> h.assertTrue(!h.getLevel().getBlockState(cell).blocksMotion(),
                "His own stairs are plugged at " + rel(h, cell).toShortString())));
        h.succeedWhen(() -> {
            if (!after[0]) {
                got(h, s.c);
                h.assertTrue(!s.c.isWorking() && !s.c.isGatheringTask(), "Still working");
                h.assertTrue(s.c.mineSite().stands().size() < deep, "Nothing put aside: " + s.c.mineSite().stands().size());
                CompoundTag tag = new CompoundTag();
                s.c.mineSite().save(tag);
                s.c.mineSite().load(tag);
                h.assertTrue(s.c.startWork("dig_for_diamonds", "", 1).success(), "Diamond mine not accepted: " + s.c.getLastTaskResult());
                after[0] = true;
            }
            h.assertTrue(s.c.mineSite().stands().size() >= deep, "The deep stairs are lost: " + s.c.mineSite().stands().size() + " of " + deep);
            h.assertTrue(count(s.c, Items.DIAMOND) >= 1, "No diamond yet: " + s.c.getLastTaskResult());
        });
    }

    /** Iron in the floors of the put-aside stairs stays: those stairs are still his, for the trip after iron and for any digging beside them. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void theFloorsOfThePutAsideStairsAreLeft(GameTestHelper h) {
        Scene s = deepMine(h);
        iron(h, s.stairs);
        List<BlockPos> floors = s.stairs.stream().filter(stand -> stand.getY() < absolute(h, IRON_AT) && stand.getY() >= absolute(h, IRON_AT) - 2).map(BlockPos::below).toList();
        h.assertTrue(floors.size() == 2, "No two steps below iron's level: " + floors.size());
        floors.forEach(floor -> h.getLevel().setBlock(floor, Blocks.IRON_ORE.defaultBlockState(), 2 | 16));
        start(h, s.c);
        h.onEachTick(() -> floors.forEach(floor -> h.assertTrue(h.getLevel().getBlockState(floor).is(Blocks.IRON_ORE),
                "The floor of a put-aside step is dug: " + rel(h, floor).toShortString())));
        h.succeedWhen(() -> {
            got(h, s.c);
            h.assertTrue(!s.c.isWorking() && !s.c.isGatheringTask(), "Still working");
            var site = s.c.mineSite();
            h.assertTrue(site.stands().size() < s.stairs.size() - 1, "Nothing put aside: " + site.stands().size());
            for (BlockPos floor : floors) h.assertTrue(site.carriesStand(floor) && site.stairFloors().contains(floor), "Free to dig: " + rel(h, floor).toShortString());
        });
    }

    /** A mine begun for iron stops at its level. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aNewMineForIronStopsAtItsLevel(GameTestHelper h) {
        mountain(h);
        CompanionEntity c = rig(h);
        c.mineSite().deep().ironFeet = absolute(h, GROUND - 6);
        // In every side of the rock at that height: whichever way the entrance turns.
        for (int x = 4; x < SIZE - 4; x += 3) for (int z = 4; z < SIZE - 4; z += 3) h.getLevel().setBlock(h.absolutePos(new BlockPos(x, GROUND - 6, z)), Blocks.IRON_ORE.defaultBlockState(), 2 | 16);
        start(h, c);
        int low = absolute(h, GROUND - 6) - 1;
        h.onEachTick(() -> h.assertTrue(c.blockPosition().getY() >= low, "Went on down to " + rel(h, c.blockPosition()).toShortString()));
        h.succeedWhen(() -> got(h, c));
    }

    /** The plain pickaxe is gone in the middle of a trip after diamonds: the ore in the way of his stairs is still dug with the Silk Touch one. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aDiamondTripCutsItsWayThroughOreWithTheSilkTouchPickaxeLeft(GameTestHelper h) {
        mountain(h);
        CompanionEntity c = rig(h);
        for (int x = 1; x < SIZE - 1; x++) for (int z = 1; z < SIZE - 1; z++)
            h.getLevel().setBlock(h.absolutePos(new BlockPos(x, GROUND - 5, z)), Blocks.DIAMOND_ORE.defaultBlockState(), 2 | 16);
        h.assertTrue(c.startWork("dig_for_diamonds", "", 1).success(), "Diamond mine not accepted: " + c.getLastTaskResult());
        var silk = new net.minecraft.world.item.ItemStack(Items.IRON_PICKAXE);
        silk.enchant(h.getLevel().registryAccess().holderOrThrow(net.minecraft.world.item.enchantment.Enchantments.SILK_TOUCH), 1);
        boolean[] gone = {false};
        h.onEachTick(() -> {
            if (gone[0] || c.blockPosition().getY() >= absolute(h, GROUND)) return;
            for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.IRON_PICKAXE)) { c.setItem(slot, silk); gone[0] = true; }
            if (c.getMainHandItem().is(Items.IRON_PICKAXE)) { c.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, silk); gone[0] = true; }
        });
        h.succeedWhen(() -> h.assertTrue(gone[0] && c.blockPosition().getY() < absolute(h, GROUND - 5), "Not through the ore: " + rel(h, c.blockPosition()).toShortString() + " | " + c.getLastTaskResult()));
    }

    /** A diamond ore in the stairs of an iron trip is dug with the pickaxe there is: the ban on Silk Touch is for trips after diamonds. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void anIronTripCutsThroughADiamondOreWithASilkTouchPickaxe(GameTestHelper h) {
        mountain(h);
        CompanionEntity c = rig(h);
        var silk = new net.minecraft.world.item.ItemStack(Items.IRON_PICKAXE);
        silk.enchant(h.getLevel().registryAccess().holderOrThrow(net.minecraft.world.item.enchantment.Enchantments.SILK_TOUCH), 1);
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.IRON_PICKAXE)) c.setItem(slot, silk);
        c.mineSite().deep().ironFeet = absolute(h, GROUND - 6);
        for (int x = 1; x < SIZE - 1; x++) for (int z = 1; z < SIZE - 1; z++) {
            h.getLevel().setBlock(h.absolutePos(new BlockPos(x, GROUND - 4, z)), Blocks.DIAMOND_ORE.defaultBlockState(), 2 | 16);
            if (x % 3 == 1 && z % 3 == 1) h.getLevel().setBlock(h.absolutePos(new BlockPos(x, GROUND - 6, z)), Blocks.IRON_ORE.defaultBlockState(), 2 | 16);
        }
        start(h, c);
        h.succeedWhen(() -> got(h, c));
    }

    /** The whole mine was begun again far under iron: up, and a mine of iron's own from above. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aMineBegunTooDeepIsLeftForOneUpTop(GameTestHelper h) {
        Scene s = deepMine(h);
        BlockPos foot = s.stairs.get(s.stairs.size() - 1);
        s.c.mineSite().restart(foot, net.minecraft.core.Direction.WEST);
        s.c.mineSite().buried(true);
        s.c.teleportTo(foot.getX() + .5, foot.getY(), foot.getZ() + .5);
        int level = GROUND - 1;
        s.c.mineSite().deep().ironFeet = absolute(h, level);
        start(h, s.c);
        h.succeedWhen(() -> h.assertTrue(s.c.mineSite().entrance().getY() > absolute(h, level) && s.c.mineSite().foot().getY() <= absolute(h, level) && s.c.mineSite().foot().getY() >= absolute(h, level) - 1
                && !s.c.mineSite().tunnels().isEmpty(), "No mine of iron's own yet: entrance " + rel(h, s.c.mineSite().entrance()).toShortString() + " | " + s.c.getLastTaskResult()));
    }

    /** The tunnels' base moved on: flat stands at iron's level are no stairs to cut, the next trip goes on from them, and the deep stairs are kept. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aMovedBaseIsNotCutForTheNextIronTrip(GameTestHelper h) {
        Scene s = deepMine(h);
        iron(h, s.stairs);
        start(h, s.c);
        int[] moved = {0};
        h.succeedWhen(() -> {
            if (moved[0] == 0) {
                got(h, s.c);
                h.assertTrue(!s.c.isWorking() && !s.c.isGatheringTask(), "Still working");
                var site = s.c.mineSite();
                BlockPos foot = site.foot();
                for (int k = 1; k <= 6; k++) for (BlockPos cell : new BlockPos[]{foot.east(k), foot.east(k).above()})
                    h.getLevel().setBlock(cell, Blocks.AIR.defaultBlockState(), 2 | 16);
                h.assertTrue(site.rebase(6, net.minecraft.core.Direction.EAST), "Base not moved");
                moved[0] = site.stands().size();
                for (int slot = 0; slot < s.c.getContainerSize(); slot++) if (s.c.getItem(slot).is(Items.RAW_IRON)) s.c.setItem(slot, net.minecraft.world.item.ItemStack.EMPTY);
                for (int k = 3; k <= 3 + WANTED; k++) for (BlockPos ore : new BlockPos[]{foot.east(6 + k), foot.east(6).north(k), foot.east(6).south(k)})
                    h.getLevel().setBlock(ore, Blocks.IRON_ORE.defaultBlockState(), 2 | 16);
                start(h, s.c);
            }
            h.assertTrue(s.c.mineSite().stands().size() >= moved[0], "The moved base was cut off: " + s.c.mineSite().stands().size() + " of " + moved[0]);
            got(h, s.c);
            h.assertTrue(!s.c.isWorking() && !s.c.isGatheringTask(), "Still working");
            h.assertTrue(s.c.mineSite().deep().putBackFits(s.c.mineSite().stands()), "The deep stairs are forgotten");
        });
    }

    /**
     * Iron in the wall of the tunnel's other lane is taken, as a diamond there is: just as much as the trip is after, so none may be given
     * up for good — the next cell of the wall shows through the hole of the last one before the tunnel has got there.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void ironInTheOtherLanesWallIsTaken(GameTestHelper h) {
        Scene s = deepMine(h);
        BlockPos step = step(h, s.stairs);
        for (int k = 3; k < 3 + WANTED; k++) h.getLevel().setBlock(step.west(k).north(2), Blocks.IRON_ORE.defaultBlockState(), 2 | 16);
        start(h, s.c);
        h.succeedWhen(() -> got(h, s.c));
    }

    /** A bag full of rock kept for plugs, nothing else to throw: one stack goes for the iron the trip is after, as for a diamond. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void roomIsMadeForTheIronOfAnIronTrip(GameTestHelper h) {
        Scene s = deepMine(h);
        BlockPos step = step(h, s.stairs);
        for (int k = 3; k <= 3 + WANTED; k++) h.getLevel().setBlock(step.west(k).north(2), Blocks.IRON_ORE.defaultBlockState(), 2 | 16);
        for (int slot = 0; slot < s.c.getContainerSize(); slot++) if (s.c.getItem(slot).isEmpty()) s.c.setItem(slot, new net.minecraft.world.item.ItemStack(Items.TUFF, 64));
        start(h, s.c);
        h.succeedWhen(() -> got(h, s.c));
    }

    /** Tunnels hang on the foot: stairs going on down leave them, as after an iron trip's tunnels higher up. */
    @GameTest(template = "marathon_cave", timeoutTicks = 100)
    public static void stairsGoingOnDownLeaveTheTunnelsOfAHigherFoot(GameTestHelper h) {
        var site = rig(h).mineSite();
        BlockPos entrance = h.absolutePos(new BlockPos(CENTER, GROUND, CENTER));
        site.start(entrance, net.minecraft.core.Direction.NORTH);
        site.openTunnel(net.minecraft.core.Direction.WEST);
        site.reached(entrance.north().below());
        h.assertTrue(site.tunnels().isEmpty(), "Tunnels of the old foot kept: " + site.tunnels().size());
        h.succeed();
    }

    private static BlockPos step(GameTestHelper h, List<BlockPos> stairs) {
        return stairs.stream().filter(stand -> stand.getY() == absolute(h, IRON_AT)).findFirst().orElseThrow();
    }

    private record Scene(CompanionEntity c, List<BlockPos> stairs) { }

    /** His stairs go all the way down to the diamonds; iron's level is put at {@link #IRON_AT}. */
    private static Scene deepMine(GameTestHelper h) { return deepMine(h, true); }

    private static Scene deepMine(GameTestHelper h, boolean diamonds) {
        mountain(h, diamonds);
        CompanionEntity c = rig(h);
        List<BlockPos> stairs = carveMine(h, c, 0);
        c.mineSite().deep().ironFeet = absolute(h, IRON_AT);
        return new Scene(c, stairs);
    }

    /** Ore beside the way the tunnels of iron's level take: the stairs go north, so west of the step of that height. */
    private static void iron(GameTestHelper h, List<BlockPos> stairs) {
        BlockPos step = step(h, stairs);
        for (int k = 3; k <= 3 + WANTED; k++) h.getLevel().setBlock(step.west(k).north(), Blocks.IRON_ORE.defaultBlockState(), 2 | 16);
    }

    private static void start(GameTestHelper h, CompanionEntity c) {
        h.assertTrue(c.startWork("dig_for_diamonds", IRON_ONLY, 1).success(), "Iron trip not accepted: " + c.getLastTaskResult());
    }

    private static int absolute(GameTestHelper h, int y) { return h.absolutePos(new BlockPos(0, y, 0)).getY(); }

    private static void got(GameTestHelper h, CompanionEntity c) {
        h.assertTrue(count(c, Items.RAW_IRON) >= WANTED, "Raw iron " + count(c, Items.RAW_IRON) + " at " + rel(h, c.blockPosition()).toShortString() + " | " + c.getLastTaskResult());
    }

    private static int count(CompanionEntity c, net.minecraft.world.item.Item item) { return CompanionDiamondGoalTests.count(c, item); }
}
