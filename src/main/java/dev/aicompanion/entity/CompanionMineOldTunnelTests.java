package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The way up from a tunnel of his that is not the last one of the record: the retreat, the restart from there, the creeper wall. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMineOldTunnelTests {
    private static final int WIDTH = 36, DEPTH = 12, HEIGHT = 14, FOOT = 14, FOOTY = 6, STEPS = 4, EARLIER = 14, LONG = 12, MOVED = 10;
    private static final int NEW_STAIRS = 4, HAZARD_FROM = 5, HAZARD_TO = 6, PIT_DEPTH = 4, PATIENCE = 600, HE_AT = 8;
    private static final float HURT = 6;

    private enum Hazard { NONE, LAVA_IN_TUNNEL, LAVA_IN_FLOOR, PIT }

    private CompanionMineOldTunnelTests() { }

    /** Walking back from the earlier tunnel to begin the next one: the next is already in the record, with nothing dug yet. */
    @GameTest(template = "marathon_cave", timeoutTicks = 900)
    public static void retreatsOutOfAnEarlierTunnel(GameTestHelper h) {
        CompanionMineSite mine = new CompanionMineSite();
        BlockPos foot = stairs(h, mine);
        tunnel(h, mine, foot, Direction.EAST, EARLIER);
        mine.openTunnel(Direction.WEST);
        retreatsTo(h, mine, foot.east(EARLIER), mine.entrance());
    }

    /** The base of the tunnels moved on along the long one: the other one stays behind, off the stand that was the foot. */
    @GameTest(template = "marathon_cave", timeoutTicks = 900)
    public static void retreatsOutOfATunnelLeftAtTheOldBase(GameTestHelper h) {
        CompanionMineSite mine = new CompanionMineSite();
        BlockPos foot = stairs(h, mine);
        tunnel(h, mine, foot, Direction.EAST, EARLIER);
        tunnel(h, mine, foot, Direction.WEST, LONG);
        h.assertTrue(mine.rebase(MOVED, Direction.WEST), "The base did not move");
        retreatsTo(h, mine, foot.east(EARLIER), mine.entrance());
    }

    /** A tunnel left at the old base is still his: no cave there, he is known to be in it, and a restart from it keeps the whole way up. */
    @GameTest(template = "marathon_cave", timeoutTicks = 100)
    public static void aTunnelLeftAtTheOldBaseIsStillHisOwn(GameTestHelper h) {
        CompanionMineSite mine = new CompanionMineSite();
        BlockPos foot = stairs(h, mine);
        BlockPos surface = mine.entrance(), end = foot.east(EARLIER);
        tunnel(h, mine, foot, Direction.EAST, EARLIER);
        tunnel(h, mine, foot, Direction.WEST, LONG);
        h.assertTrue(mine.rebase(MOVED, Direction.WEST), "The base did not move");
        List<BlockPos> air = new ArrayList<>();
        for (int k = 0; k < EARLIER; k++) air.addAll(CompanionShaftPlan.tunnelCells(foot.east(k), Direction.EAST));
        h.assertTrue(CompanionMineSite.mineCells(mine).containsAll(air), "The left tunnel reads as a cave");
        h.assertTrue(mine.inTunnel(end) && mine.nearTunnel(end, 1), "The left tunnel is not known as a tunnel");

        List<BlockPos> route = new ArrayList<>(List.of(surface));
        route.addAll(mine.stands());
        int index = CompanionExpeditionRecord.atTunnel(mine, h.getLevel(), end, route);
        h.assertTrue(index == 0 && route.get(0).equals(end) && route.get(EARLIER).equals(foot) && route.get(route.size() - 1).equals(mine.foot()),
                "No way on from the left tunnel: index " + index + ", route " + route);

        mine.restart(end, Direction.EAST, false);
        h.assertTrue(mine.dug().containsAll(air), "After a restart the left tunnel reads as a cave");
        List<BlockPos> up = mine.above();
        h.assertTrue(up.size() == EARLIER + STEPS + 1 && up.get(0).equals(end) && up.get(EARLIER).equals(foot) && up.get(up.size() - 1).equals(surface),
                "The way up is not whole: " + up);
        h.succeed();
    }

    /**
     * The next diamond order given at the end of the tunnel left behind: he walks back along it to its base and on to the new foot, on the level.
     * The end lies near the entrance, so a tunnel not known as his own sends him to the top of the stairs and down again.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = 900)
    public static void aNewOrderWalksBackThroughTheLeftTunnel(GameTestHelper h) {
        CompanionMineSite mine = new CompanionMineSite();
        BlockPos foot = stairs(h, mine);
        tunnel(h, mine, foot, Direction.EAST, EARLIER);
        tunnel(h, mine, foot, Direction.WEST, LONG);
        h.assertTrue(mine.rebase(MOVED, Direction.WEST), "The base did not move");
        BlockPos base = mine.foot();
        CompanionEntity c = put(h, mine, foot.east(EARLIER));
        c.setItem(1, new ItemStack(Items.STONE_PICKAXE));
        c.setItem(2, new ItemStack(Items.IRON_PICKAXE));
        c.setItem(3, new ItemStack(Items.TORCH, 32));
        c.setItem(4, new ItemStack(Items.BREAD, 8));
        // An order needs his player in the world, or the work stops at once.
        var player = h.makeMockServerPlayerInLevel();
        player.teleportTo(mine.entrance().getX() + .5, mine.entrance().getY(), mine.entrance().getZ() + .5);
        c.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        int rock = rock(h);
        boolean[] begun = {false};
        Set<BlockPos> passed = new HashSet<>();
        h.onEachTick(() -> {
            if (!begun[0]) {
                if (!c.onGround()) return;
                h.assertTrue(c.startWork("dig_for_diamonds", "", 1).success(), "Diamond mine not accepted: " + c.getLastTaskResult());
                begun[0] = true;
            }
            BlockPos at = c.blockPosition();
            passed.add(at);
            h.assertTrue(!c.onGround() || at.getY() <= foot.getY(), "Climbed the stairs instead of the tunnel, at " + at.subtract(foot).toShortString() + " from the old foot");
            if (!at.equals(base)) return;
            for (int k = 0; k < EARLIER; k++) h.assertTrue(passed.contains(foot.east(k)) || passed.contains(foot.east(k).south()), "Did not walk the tunnel's cell " + k);
            h.assertTrue(rock(h) == rock, "Rock cut on the way: " + (rock - rock(h)));
            h.succeed();
        });
    }

    /** Gravel in the lane he walks back by: the retreat cannot take it out, so he rests where he is and does not push at it half way. */
    @GameTest(template = "marathon_cave", timeoutTicks = 900)
    public static void gravelInTheEarlierTunnelKeepsHimWhereHeIs(GameTestHelper h) {
        CompanionMineSite mine = new CompanionMineSite();
        BlockPos foot = stairs(h, mine);
        tunnel(h, mine, foot, Direction.EAST, EARLIER);
        mine.openTunnel(Direction.WEST);
        for (int up = 0; up < 2; up++) h.getLevel().setBlock(foot.east(HAZARD_TO).above(up), Blocks.GRAVEL.defaultBlockState(), 2 | 16);
        retreatsTo(h, mine, foot.east(EARLIER), foot.east(EARLIER));
    }

    @GameTest(template = "marathon_cave", timeoutTicks = 900)
    public static void restartedInAnEarlierTunnelHeRetreatsToTheSurface(GameTestHelper h) { restarted(h, Hazard.NONE, false); }

    @GameTest(template = "marathon_cave", timeoutTicks = 900)
    public static void restartedBeyondLavaInTheTunnelHeShelters(GameTestHelper h) { restarted(h, Hazard.LAVA_IN_TUNNEL, false); }

    @GameTest(template = "marathon_cave", timeoutTicks = 900)
    public static void restartedBeyondLavaInTheFloorHeShelters(GameTestHelper h) { restarted(h, Hazard.LAVA_IN_FLOOR, false); }

    @GameTest(template = "marathon_cave", timeoutTicks = 900)
    public static void restartedBeyondAPitHeShelters(GameTestHelper h) { restarted(h, Hazard.PIT, false); }

    /** The same from the last tunnel of the record. */
    @GameTest(template = "marathon_cave", timeoutTicks = 900)
    public static void restartedBeyondLavaInTheLastTunnelHeShelters(GameTestHelper h) { restarted(h, Hazard.LAVA_IN_FLOOR, true); }

    /** A creeper in an earlier tunnel, towards the stairs or deeper: both lanes are shut at head height, three cells off. */
    @GameTest(template = "marathon_cave", timeoutTicks = 200)
    public static void theCreeperWallShutsBothLanesOfAnEarlierTunnel(GameTestHelper h) {
        CompanionMineSite mine = new CompanionMineSite();
        BlockPos foot = stairs(h, mine);
        tunnel(h, mine, foot, Direction.EAST, EARLIER);
        mine.openTunnel(Direction.WEST);
        CompanionEntity c = put(h, mine, foot.east(HE_AT));
        var creeper = h.spawn(EntityType.CREEPER, FOOT + 1, FOOTY, 2 + STEPS);
        creeper.setNoAi(true);
        h.onEachTick(() -> {
            if (!c.onGround()) return;
            CompanionCreeperWall wall = new CompanionCreeperWall(c);
            for (int[] side : new int[][] {{1, HE_AT - 3}, {EARLIER, HE_AT + 3}}) {
                creeper.teleportTo(foot.getX() + side[0] + .5, foot.getY(), foot.getZ() + .5);
                List<BlockPos> way = CompanionMineWay.up(c.work.mine, h.getLevel(), c.blockPosition());
                List<BlockPos> cells = wall.shutCells(way, wall.at(h.getLevel(), way), creeper);
                BlockPos head = foot.east(side[1]).above();
                h.assertTrue(Set.copyOf(cells).equals(Set.of(head, head.south())),
                        "Creeper at " + side[0] + ": the wall is " + cells.stream().map(cell -> cell.subtract(foot).toShortString()).toList());
            }
            h.succeed();
        });
    }

    /** Solid rock with a staircase down to the south; returns its foot. The record holds the stands from the entrance to the foot. */
    private static BlockPos stairs(GameTestHelper h, CompanionMineSite mine) {
        for (int x = 0; x < WIDTH; x++) for (int z = 0; z < DEPTH; z++) for (int y = 0; y < HEIGHT; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        for (int step = 0; step <= STEPS; step++) for (int up = 0; up < 3; up++) h.setBlock(new BlockPos(FOOT, FOOTY + STEPS - step + up, 2 + step), Blocks.AIR);
        mine.start(h.absolutePos(new BlockPos(FOOT, FOOTY + STEPS, 2)), Direction.SOUTH);
        for (int step = 1; step <= STEPS; step++) mine.reached(h.absolutePos(new BlockPos(FOOT, FOOTY + STEPS - step, 2 + step)));
        return mine.foot();
    }

    /** Two lanes, as he digs them. */
    private static void tunnel(GameTestHelper h, CompanionMineSite mine, BlockPos foot, Direction direction, int length) {
        mine.openTunnel(direction);
        for (int k = 1; k <= length; k++) {
            for (BlockPos cell : CompanionShaftPlan.tunnelCells(foot.relative(direction, k - 1), direction)) h.getLevel().setBlock(cell, Blocks.AIR.defaultBlockState(), 2 | 16);
            mine.extendTunnel();
        }
    }

    /** A companion at {@code here} with the record the scene built. */
    private static CompanionEntity put(GameTestHelper h, CompanionMineSite mine, BlockPos here) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), FOOT, FOOTY, 2 + STEPS);
        c.setFollowing(false);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 8));
        var tag = new net.minecraft.nbt.CompoundTag();
        mine.save(tag);
        c.work.mine.load(tag);
        c.teleportTo(here.getX() + .5, here.getY(), here.getZ() + .5);
        return c;
    }

    private static void retreatsTo(GameTestHelper h, CompanionMineSite mine, BlockPos here, BlockPos goal) {
        CompanionEntity c = put(h, mine, here);
        boolean[] begun = {false};
        h.onEachTick(() -> {
            if (!begun[0]) {
                if (!c.onGround()) return;
                c.work.expedition.retreat().begin("проверка", false);
                begun[0] = true;
            }
            c.work.expedition.retreat().tick(h.getLevel());
            if (c.work.expedition.retreat().leaving()) return;
            h.assertTrue(c.blockPosition().distSqr(goal) <= 2, "Stopped at " + c.blockPosition() + ", expected " + goal + ": " + c.work.expedition.retreat().text());
            h.succeed();
        });
    }

    /** Started again twice with no stand dug between, a broken cell in the old stairs: the way to the surface stays in the record as it was. */
    @GameTest(template = "marathon_cave", timeoutTicks = 100)
    public static void restartedTwiceHeKeepsTheOldStairs(GameTestHelper h) {
        CompanionMineSite mine = new CompanionMineSite();
        BlockPos foot = stairs(h, mine);
        h.getLevel().setBlock(foot.north(2).above(2), Blocks.GRAVEL.defaultBlockState(), 2 | 16);
        mine.restart(foot, Direction.EAST, false);
        mine.buried(true);
        List<BlockPos> before = List.copyOf(mine.above());
        mine.restart(foot, Direction.WEST, false);
        h.assertTrue(before.size() == STEPS + 1 && mine.above().equals(before), "The way above was " + before.size() + " cells, now " + mine.above().size());
        h.succeed();
    }

    /** Gravel in the tunnel when the mine is started again: the climb still goes by it, takes the gravel out and cuts no rock. */
    @GameTest(template = "marathon_cave", timeoutTicks = 900)
    public static void afterARestartTheClimbTakesTheGravelOutOfTheTunnel(GameTestHelper h) {
        CompanionMineSite mine = new CompanionMineSite();
        BlockPos foot = stairs(h, mine);
        BlockPos surface = mine.entrance(), end = foot.east(EARLIER);
        tunnel(h, mine, foot, Direction.EAST, EARLIER);
        mine.openTunnel(Direction.WEST);
        BlockPos gravel = foot.east(HAZARD_TO);
        for (int lane = 0; lane < 2; lane++) for (int up = 0; up < 2; up++) h.getLevel().setBlock(gravel.south(lane).above(up), Blocks.GRAVEL.defaultBlockState(), 2 | 16);
        CompanionEntity c = startedAgain(h, mine, end);
        c.setItem(1, new ItemStack(Items.IRON_PICKAXE));
        c.setItem(2, new ItemStack(Items.IRON_SHOVEL));
        CompanionExpeditionDig dig = c.work.expedition.dig();
        CompanionExpeditionClimb climb = new CompanionExpeditionClimb(c.work, dig, new CompanionExpeditionSupply(c.work, dig));
        int rock = rock(h);
        boolean[] begun = {false};
        h.onEachTick(() -> {
            if (!begun[0]) {
                if (!c.onGround()) return;
                climb.begin("проверка", c.blockPosition());
                h.assertTrue(CompanionMineWay.toSurface(c.work.mine, h.getLevel(), c.blockPosition()).contains(gravel), "The climb's way does not go by the tunnel");
                begun[0] = true;
            }
            if (climb.walking() && climb.tick() != CompanionExpeditionClimb.Result.DONE) return;
            h.assertTrue(c.blockPosition().distSqr(surface) <= 2 && CompanionShaftPlan.open(h.getLevel(), gravel) && rock(h) == rock,
                    "At " + c.blockPosition().subtract(foot).toShortString() + " from the old foot, gravel " + h.getLevel().getBlockState(gravel) + ", rock cut " + (rock - rock(h)));
            h.succeed();
        });
    }

    /** A hole in the tunnel's floor when the mine is started again, filled since: the retreat goes by the tunnel to the surface. */
    @GameTest(template = "marathon_cave", timeoutTicks = 900)
    public static void aTunnelMendedAfterTheRestartIsWalkedAgain(GameTestHelper h) {
        CompanionMineSite mine = new CompanionMineSite();
        BlockPos foot = stairs(h, mine);
        BlockPos surface = mine.entrance(), end = foot.east(EARLIER), hole = foot.east(HAZARD_TO).below();
        tunnel(h, mine, foot, Direction.EAST, EARLIER);
        mine.openTunnel(Direction.WEST);
        h.getLevel().setBlock(hole, Blocks.AIR.defaultBlockState(), 2 | 16);
        CompanionEntity c = startedAgain(h, mine, end);
        h.getLevel().setBlock(hole, Blocks.STONE.defaultBlockState(), 2 | 16);
        c.setHealth(HURT);
        boolean[] begun = {false};
        h.onEachTick(() -> {
            if (!begun[0]) {
                if (!c.onGround()) return;
                c.work.expedition.retreat().begin("проверка", false);
                begun[0] = true;
            }
            c.work.expedition.retreat().tick(h.getLevel());
            if (c.work.expedition.retreat().leaving()) return;
            h.assertTrue(c.blockPosition().distSqr(surface) <= 2, "Stopped at " + c.blockPosition().subtract(foot).toShortString() + ": " + c.work.expedition.retreat().text());
            h.succeed();
        });
    }

    private static int rock(GameTestHelper h) {
        int rock = 0;
        for (int x = 0; x < WIDTH; x++) for (int z = 0; z < DEPTH; z++) for (int y = 0; y < HEIGHT; y++) if (h.getBlockState(new BlockPos(x, y, z)).is(Blocks.STONE)) rock++;
        return rock;
    }

    /** The mine started again at {@code end}, new stairs dug east from there, and him on the second of them. */
    private static CompanionEntity startedAgain(GameTestHelper h, CompanionMineSite mine, BlockPos end) {
        mine.restart(end, Direction.EAST, false);
        mine.buried(true);
        for (int step = 1; step <= NEW_STAIRS; step++) {
            BlockPos stand = end.east(step).below(step);
            for (int up = 0; up < 3; up++) h.getLevel().setBlock(stand.above(up), Blocks.AIR.defaultBlockState(), 2 | 16);
            mine.reached(stand);
        }
        return put(h, mine, end.east(2).below(2));
    }

    /** He began the mine again at the end of the tunnel (two cells of it may be shut since) and is wounded on the new stairs. */
    private static void restarted(GameTestHelper h, Hazard hazard, boolean last) {
        CompanionMineSite mine = new CompanionMineSite();
        BlockPos foot = stairs(h, mine);
        BlockPos surface = mine.entrance();
        tunnel(h, mine, foot, Direction.EAST, EARLIER);
        if (!last) mine.openTunnel(Direction.WEST);
        BlockPos end = foot.east(EARLIER);
        if (hazard != Hazard.NONE) for (int k = HAZARD_FROM; k <= HAZARD_TO; k++) for (int lane = 0; lane < 2; lane++) {
            BlockPos cell = foot.east(k).south(lane);
            if (hazard == Hazard.LAVA_IN_TUNNEL) h.getLevel().setBlock(cell, Blocks.LAVA.defaultBlockState(), 3);
            else if (hazard == Hazard.LAVA_IN_FLOOR) h.getLevel().setBlock(cell.below(), Blocks.LAVA.defaultBlockState(), 2 | 16);
            else for (int down = 1; down <= PIT_DEPTH; down++) h.getLevel().setBlock(cell.below(down), Blocks.AIR.defaultBlockState(), 2 | 16);
        }
        CompanionEntity c = startedAgain(h, mine, end);
        c.setHealth(HURT);
        boolean[] begun = {false}, burnt = {false};
        int[] ticks = {0};
        h.onEachTick(() -> {
            if (!begun[0]) {
                if (!c.onGround()) return;
                c.work.expedition.retreat().begin("проверка", false);
                begun[0] = true;
            }
            c.work.expedition.retreat().tick(h.getLevel());
            burnt[0] |= c.isInLava();
            if (c.isAlive() && c.work.expedition.retreat().leaving() && ++ticks[0] < PATIENCE) return;
            String text = hazard + " last=" + last + " alive=" + c.isAlive() + " burnt=" + burnt[0] + " at " + c.blockPosition().subtract(foot).toShortString()
                    + " from the old foot: " + c.work.expedition.retreat().text();
            h.assertTrue(c.isAlive() && !burnt[0], text);
            if (hazard == Hazard.NONE) h.assertTrue(c.blockPosition().distSqr(surface) <= 2, text);
            else h.assertTrue(c.blockPosition().getX() > end.getX() && text.contains(CompanionExpeditionRetreat.SHELTERED), text);
            h.succeed();
        });
    }
}
