package dev.aicompanion.gametest;

import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionMineSite;
import dev.aicompanion.entity.CompanionShaftPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import static dev.aicompanion.gametest.CompanionMineArena.CENTER;
import static dev.aicompanion.gametest.CompanionMineArena.GROUND;
import static dev.aicompanion.gametest.CompanionMineArena.TIMEOUT;
import static dev.aicompanion.gametest.CompanionMineArena.count;
import static dev.aicompanion.gametest.CompanionMineArena.ended;
import static dev.aicompanion.gametest.CompanionMineArena.mountain;
import static dev.aicompanion.gametest.CompanionMineArena.report;
import static dev.aicompanion.gametest.CompanionMineArena.rig;
import static dev.aicompanion.gametest.CompanionMineArena.start;

/**
 * Where the staircase meets a hollow, a liquid pocket or gravel, it goes on instead of refusing: the floor is laid under the next
 * step, another turn is taken, and a relaunch after a refusal does not repeat the move that failed. Arena as in the other mine tests:
 * origin at Y -60, Oleg picks NORTH at (24,22,24), stand k is (24,22-k,24-k), diamond ore under the tunnel floor far from the middle.
 */
@GameTestHolder(dev.aicompanion.AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionShaftDetourTests {
    private static final int UNKILLABLE = 1024, FLOOD_LIMIT = 400, FLOOD_STEP = 6;
    private static final String FLOOR_REFUSAL = "неустойчив";

    private CompanionShaftDetourTests() { }

    /** A cave 29 wide and ten high: the way down is nothing but air under every step for nine steps, and no turn offers any ground. */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void crossesAWideCaveLayingTheFloorUnderEachStep(GameTestHelper h) {
        mountain(h);
        carve(h, 10, 38, 4, 13, 4, 22);
        CompanionEntity c = rig(h);
        long id = start(h, c, 1);
        h.succeedWhen(() -> {
            CompanionActionResult result = ended(h, c, id);
            h.assertTrue(count(c, Items.DIAMOND) >= 1, "No diamond after the cave: " + report(c));
            h.assertTrue(!result.message().contains(FLOOR_REFUSAL), "Refused for the floor: " + report(c));
            h.assertTrue(!h.getBlockState(under(15)).isAir(), "No floor under stand 15 | " + report(c));
        });
    }

    /** Lava sits where the next step's floor and both turns' floors would be, hidden in the rock: he opens the step, lays a block over the lava and walks on without burning. */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void laysABlockOverLavaUnderTheStairInsteadOfRefusing(GameTestHelper h) {
        mountain(h);
        BlockPos straight = under(12), west = new BlockPos(22, 9, 13), east = new BlockPos(26, 9, 13);
        for (BlockPos lava : new BlockPos[]{straight, west, east}) h.setBlock(lava, Blocks.LAVA);
        CompanionEntity c = rig(h);
        long id = start(h, c, 1);
        h.onEachTick(() -> h.assertTrue(!c.isOnFire() && c.getRemainingFireTicks() <= 0 && !c.isInLava(), "Burning at " + c.blockPosition().toShortString() + " | " + report(c)));
        h.succeedWhen(() -> {
            CompanionActionResult result = ended(h, c, id);
            h.assertTrue(count(c, Items.DIAMOND) >= 1, "No diamond past the lava: " + report(c));
            var state = h.getBlockState(straight);
            h.assertTrue(!state.isAir() && state.getFluidState().isEmpty(), "Lava under the stair not covered: " + state + " | " + report(c));
            h.assertTrue(result.success(), "Ended without success: " + report(c));
        });
    }

    /** Gravel over the head cell of the next step and over the first step along either turn: the turn is taken anyway and the next one after it. */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void goesAroundGravelOverTheNextCell(GameTestHelper h) {
        mountain(h);
        for (BlockPos gravel : new BlockPos[]{new BlockPos(24, 13, 12), new BlockPos(22, 13, 13), new BlockPos(26, 13, 13)}) h.setBlock(gravel, Blocks.GRAVEL);
        CompanionEntity c = rig(h);
        long id = start(h, c, 1);
        h.succeedWhen(() -> {
            CompanionActionResult result = ended(h, c, id);
            h.assertTrue(count(c, Items.DIAMOND) >= 1, "No diamond past the gravel: " + report(c));
            h.assertTrue(result.success(), "Ended without success: " + report(c));
        });
    }

    /**
     * Straight on is closed by gravel, the first turn (west, the left on a tie) leads into a pocket with two zombies and is plugged, so the
     * first launch ends. The relaunch must not take west again: east is free.
     */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = 2 * TIMEOUT)
    public static void takesAnotherMoveWhenRelaunchedAfterARefusal(GameTestHelper h) {
        mountain(h);
        h.setBlock(new BlockPos(24, 13, 12), Blocks.GRAVEL);
        carve(h, 20, 22, 10, 12, 12, 14);
        for (int x : new int[]{21, 22}) {
            Zombie zombie = h.spawn(EntityType.ZOMBIE, new BlockPos(x, 10, 13));
            zombie.setNoAi(true);
            zombie.getAttribute(Attributes.MAX_HEALTH).setBaseValue(UNKILLABLE);
            zombie.setHealth(UNKILLABLE);
            zombie.setPersistenceRequired();
        }
        CompanionEntity c = rig(h);
        long first = start(h, c, 1);
        boolean[] relaunched = {false};
        long[] second = {0};
        h.succeedWhen(() -> {
            if (!relaunched[0]) {
                // The launch itself now backs up and turns elsewhere on its own, so the relaunch is staged by stopping it at the refusal.
                h.assertTrue(c.mineSite().refused(h.absolutePos(new BlockPos(24, 11, 13)), Direction.NORTH), "SETUP: the first launch should refuse the step under the gravel | " + report(c));
                c.setFollowing(true);
                h.assertTrue(!c.isWorking(), "SETUP: the first launch is still working | " + report(c));
                relaunched[0] = true;
                second[0] = start(h, c, 1);
                h.fail("Relaunched, waiting for the second end");
            }
            CompanionActionResult result = ended(h, c, second[0]);
            h.assertTrue(count(c, Items.DIAMOND) >= 1 && result.success(), "The relaunch repeated the move that failed: " + report(c));
        });
    }

    /** The refused moves and forbidden cells survive a save, an old save without them loads as before, the oldest are dropped past the cap, and clear forgets them. */
    @GameTest(batch = "mine_climb", template = "marathon_cave")
    public static void mineSiteKeepsRefusedMovesAndForbiddenCellsOverASave(GameTestHelper h) {
        BlockPos entrance = h.absolutePos(new BlockPos(CENTER, GROUND + 1, CENTER)), stand = entrance.below(3), cell = entrance.offset(3, -5, 2);
        CompanionMineSite site = new CompanionMineSite();
        site.start(entrance, Direction.NORTH);
        site.refuse(stand, Direction.NORTH);
        site.forbid(cell);
        CompoundTag tag = new CompoundTag();
        site.save(tag);
        CompanionMineSite loaded = loadedFrom(tag);
        h.assertTrue(loaded.refused(stand, Direction.NORTH) && loaded.forbidden(cell), "A refusal or a forbidden cell was lost over the save");
        h.assertTrue(!loaded.refused(stand, Direction.EAST) && !loaded.refused(stand.below(), Direction.NORTH) && !loaded.forbidden(cell.above()), "Another move counts as refused");
        h.assertTrue(loaded.avoid().forbidden().contains(cell) && loaded.avoid().refused().test(stand, Direction.NORTH), "avoid() does not show the memory");
        for (int i = 0; i < 200; i++) loaded.refuse(entrance.offset(i, 0, 0), Direction.WEST);
        h.assertTrue(!loaded.refused(stand, Direction.NORTH) && loaded.refused(entrance.offset(199, 0, 0), Direction.WEST), "The oldest refusal is not the one dropped past the cap");
        CompanionMineSite plain = new CompanionMineSite();
        plain.start(entrance, Direction.NORTH);
        CompoundTag old = new CompoundTag();
        plain.save(old);
        h.assertTrue(!old.getCompound(CompanionMineSite.KEY).contains("Refused") && !old.getCompound(CompanionMineSite.KEY).contains("Forbidden"), "An empty memory is saved");
        CompanionMineSite fromOld = loadedFrom(old);
        h.assertTrue(fromOld.exists() && !fromOld.refused(stand, Direction.NORTH) && !fromOld.forbidden(cell), "A save without the keys loads wrong");
        site.clear();
        h.assertTrue(!site.refused(stand, Direction.NORTH) && !site.forbidden(cell), "clear() keeps the memory");
        h.succeed();
    }

    /** A stand whose floor is gone is where the recorded staircase ends, as one whose column is closed. */
    @GameTest(batch = "mine_climb", template = "marathon_cave")
    public static void mineSiteIsCutBackAtAStandWithoutAFloor(GameTestHelper h) {
        mountain(h);
        var level = h.getLevel();
        BlockPos entrance = h.absolutePos(new BlockPos(CENTER, GROUND + 1, CENTER));
        List<BlockPos> stands = CompanionShaftPlan.stands(entrance, Direction.NORTH, 10);
        for (BlockPos stand : stands) for (BlockPos cell : CompanionShaftPlan.column(stand)) level.setBlock(cell, Blocks.AIR.defaultBlockState(), 2 | 16);
        CompanionMineSite site = new CompanionMineSite();
        site.start(entrance, Direction.NORTH);
        for (BlockPos stand : stands.subList(1, stands.size())) site.reached(stand);
        h.assertTrue(site.verify(level) == 10, "A staircase with floors was cut to " + site.stands().size());
        level.setBlock(stands.get(6).below(), Blocks.AIR.defaultBlockState(), 2 | 16);
        int kept = site.verify(level);
        h.assertTrue(kept == 5 && site.foot().equals(stands.get(5)), "Cut at the missing floor of stand 6 left " + kept);
        h.succeed();
    }

    /** A turn that needs nothing placed beats one that needs a floor, which beats one whose next step is blocked; a refused or forbidden side is out. */
    @GameTest(batch = "mine_climb", template = "marathon_cave")
    public static void turnsAreWeighedByWhatTheyNeedPlaced(GameTestHelper h) {
        mountain(h);
        var level = h.getLevel();
        BlockPos stand = h.absolutePos(new BlockPos(CENTER, 12, CENTER)), westLanding = stand.west(), eastLanding = stand.east();
        Set<BlockPos> own = Set.of();
        CompanionShaftPlan.Avoid none = CompanionShaftPlan.Avoid.NONE;
        h.assertTrue(CompanionShaftPlan.chooseTurn(level, stand, Direction.NORTH, own, none) == Direction.WEST, "Two free sides: the left on a tie");
        level.setBlock(westLanding.below(), Blocks.AIR.defaultBlockState(), 2 | 16);
        h.assertTrue(CompanionShaftPlan.turnCost(level, stand, Direction.WEST, own, none) == 1 && CompanionShaftPlan.turnCost(level, stand, Direction.EAST, own, none) == 0, "Costs of a floor to lay and a free side");
        h.assertTrue(CompanionShaftPlan.chooseTurn(level, stand, Direction.NORTH, own, none) == Direction.EAST, "A free side did not beat a side that needs a floor");
        level.setBlock(eastLanding.east().above(2), Blocks.GRAVEL.defaultBlockState(), 2 | 16);
        h.assertTrue(CompanionShaftPlan.turnCost(level, stand, Direction.EAST, own, none) >= 100, "A side with a blocked next step is not a last resort");
        h.assertTrue(CompanionShaftPlan.chooseTurn(level, stand, Direction.NORTH, own, none) == Direction.WEST, "A side that needs a floor did not beat a blocked next step");
        var refusesWest = new CompanionShaftPlan.Avoid(Set.of(), (at, d) -> d == Direction.WEST);
        h.assertTrue(CompanionShaftPlan.chooseTurn(level, stand, Direction.NORTH, own, refusesWest) == Direction.EAST, "The last resort was not taken when the other side is refused");
        var noWay = new CompanionShaftPlan.Avoid(Set.of(eastLanding), (at, d) -> d == Direction.WEST);
        h.assertTrue(CompanionShaftPlan.chooseTurn(level, stand, Direction.NORTH, own, noWay) == null, "A refused side and a forbidden landing still gave a turn");
        h.succeed();
    }

    /**
     * Two walls close the entrance cell at the feet's height and he stands on the diagonal beyond them: the move control cannot squeeze
     * between the two corners, the way round them is a few cells of path. The first step must not end the goal as a stuck walk.
     */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void reachesTheEntranceCellRoundACornerThePushCannotPass(GameTestHelper h) {
        mountain(h);
        BlockPos feet = new BlockPos(CENTER, GROUND + 1, CENTER);
        for (int y = feet.getY(); y <= feet.getY() + 1; y++) {
            h.setBlock(new BlockPos(CENTER + 1, y, CENTER), Blocks.STONE);
            h.setBlock(new BlockPos(CENTER, y, CENTER - 1), Blocks.STONE);
        }
        CompanionEntity c = rig(h);
        c.mineSite().start(h.absolutePos(feet), Direction.SOUTH);
        BlockPos diagonal = h.absolutePos(new BlockPos(CENTER + 1, GROUND + 1, CENTER - 1));
        c.teleportTo(diagonal.getX() + 0.3, diagonal.getY(), diagonal.getZ() + 0.7);
        long id = start(h, c, 1);
        h.onEachTick(() -> {
            CompanionActionResult result = c.workResult(id);
            h.assertTrue(result == null || !result.message().contains("застрял"), "Goal ended on a stuck walk: " + report(c));
        });
        h.succeedWhen(() -> h.assertTrue(c.mineSite().stands().size() >= 2, "No stairs dug yet: " + report(c)));
    }

    /** The entrance end of a deep staircase lies in chunks that are not loaded: the record is not judged there, and a stand that is loaded and shut is still cut. */
    @GameTest(batch = "mine_climb", template = "marathon_cave")
    public static void keepsStairsInUnloadedChunksWhenTheRecordIsChecked(GameTestHelper h) {
        mountain(h);
        var level = h.getLevel();
        BlockPos far = new BlockPos(1_000_000, 70, 1_000_000);
        h.assertTrue(!level.hasChunkAt(far), "The far cell is loaded");
        CompanionMineSite site = new CompanionMineSite();
        site.start(far, Direction.NORTH);
        site.reached(far.below().north());
        site.reached(far.below(2).north(2));
        h.assertTrue(site.verify(level) == 2 && site.stands().size() == 2, "Stands in unloaded chunks were cut: " + site.stands().size());
        site.reached(h.absolutePos(new BlockPos(CENTER, 10, CENTER)));
        h.assertTrue(site.verify(level) == 2, "A shut stand in a loaded chunk was kept: " + site.stands().size());
        h.succeed();
    }

    private static CompanionMineSite loadedFrom(CompoundTag tag) {
        CompanionMineSite site = new CompanionMineSite();
        site.load(tag);
        return site;
    }

    /** Water appears in the cell he is about to dig after the step was checked: a block of his seals it and the mine goes on to the diamond. */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void sealsWaterThatFlowedIntoAStepAfterItWasChecked(GameTestHelper h) {
        mountain(h);
        BlockPos stand3 = new BlockPos(CENTER, GROUND + 1 - FLOOD_STEP, CENTER - FLOOD_STEP), ahead = stand3.north(), flood = ahead.above();
        AtomicBoolean flowed = new AtomicBoolean(), sealed = new AtomicBoolean();
        CompanionEntity c = rig(h);
        long id = start(h, c, 1);
        int standY = h.absolutePos(stand3).getY();
        h.onEachTick(() -> {
            // A dry mountain holds no seals but this one; it is a cell of his own way, dug out again later, so it is caught when it is placed (the water runs into his own cells too).
            if (flowed.get() && !c.mineSite().seals().isEmpty()) sealed.set(true);
            // Swinging at the first cell of step 6 means the check is behind him and the cell is still rock: the source "opens" now, in plain sight.
            if (flowed.get() || c.getBlockY() != standY || h.getBlockState(ahead).isAir() || !c.swinging) return;
            h.setBlock(flood, Blocks.WATER);
            flowed.set(true);
        });
        h.succeedWhen(() -> {
            h.assertTrue(flowed.get(), "The water was never let in: " + report(c));
            h.assertTrue(sealed.get(), "The flooded cell was not sealed: " + report(c));
            ended(h, c, id);
            h.assertTrue(count(c, Items.DIAMOND) >= 1, "No diamond after the water came in: " + report(c));
        });
    }

    /** Eyes under still water on his own stairs, no blocks to seal with and no way to move: the mine restarts after the underwater count, not after the nine minutes of the step. */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = 3000)
    public static void restartsTheMineWhenStuckInWaterOnHisOwnStairs(GameTestHelper h) {
        mountain(h);
        CompanionEntity c = rig(h);
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.COBBLESTONE)) c.setItem(slot, ItemStack.EMPTY);
        start(h, c, 1);
        int stuckY = h.absolutePos(new BlockPos(0, GROUND + 1 - 3, 0)).getY();
        AtomicLong floodedAt = new AtomicLong(-1);
        java.util.concurrent.atomic.AtomicReference<net.minecraft.world.phys.Vec3> pinned = new java.util.concurrent.atomic.AtomicReference<>();
        h.onEachTick(() -> {
            if (floodedAt.get() < 0 && c.getBlockY() <= stuckY) {
                for (int y = GROUND + 1 - 3; y <= GROUND + 1; y++) for (int z = CENTER - 3; z <= CENTER; z++) h.setBlock(new BlockPos(CENTER, y, z), Blocks.WATER);
                pinned.set(c.position());
                floodedAt.set(h.getTick());
            }
            if (pinned.get() != null) { c.setPos(pinned.get()); c.setDeltaMovement(0, 0, 0); }
            h.assertTrue(floodedAt.get() < 0 || h.getTick() - floodedAt.get() < FLOOD_LIMIT || c.mineSite().underwaterStalls() > 0, "Still stuck in the water: " + report(c));
        });
        h.succeedWhen(() -> {
            h.assertTrue(floodedAt.get() >= 0 && c.mineSite().underwaterStalls() > 0, "The underwater count did not restart the mine: " + report(c));
        });
    }

    /** A two-cell pool he stands in with his eyes under water while he digs on, sealing as needed: that is work, not a stall, and the underwater count never restarts the mine. */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void doesNotRestartWhileDiggingOnWithHisEyesUnderWater(GameTestHelper h) {
        mountain(h);
        BlockPos stand3 = new BlockPos(CENTER, GROUND + 1 - 3, CENTER - 3);
        AtomicBoolean flooded = new AtomicBoolean();
        CompanionEntity c = rig(h);
        long id = start(h, c, 1);
        int stuckY = h.absolutePos(stand3).getY();
        h.onEachTick(() -> {
            if (!flooded.get() && c.getBlockY() <= stuckY) {
                h.setBlock(stand3, Blocks.WATER);
                h.setBlock(stand3.above(), Blocks.WATER);
                flooded.set(true);
            }
            h.assertTrue(c.mineSite().underwaterStalls() == 0, "The underwater count fired while working in water: " + report(c));
        });
        h.succeedWhen(() -> {
            h.assertTrue(flooded.get(), "Never reached the pool: " + report(c));
            ended(h, c, id);
        });
    }

    private static BlockPos under(int step) { return new BlockPos(CENTER, GROUND - step, CENTER - step); }

    private static void carve(GameTestHelper h, int x0, int x1, int y0, int y1, int z0, int z1) {
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
    }
}
