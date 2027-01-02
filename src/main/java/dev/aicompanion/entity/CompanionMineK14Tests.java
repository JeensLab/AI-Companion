package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.gametest.CompanionFixtureCleanup;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The deaths and the dead ends of the mine run K14: a way out of a fuse that ends beside lava
 * and the plug that hides under another one; and, from later runs, the stairs up out of a lake and the wear kept for a pit
 * under his old stairs. The tests live beside the package-private classes they call.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMineK14Tests {
    private static final int SIZE = 48, CENTER = 24, GROUND = 21, TIMEOUT = 1500, WAIT_TICKS = 1000;
    private static final float HURT = 7;
    private static final String NO_FOOD = "нет еды, а без сытости рана сама не заживает";

    private CompanionMineK14Tests() { }

    /**
     * A corridor with a nook to the north whose deep cells have a closed lava source in the stone at the foot of each wall: out of the creeper's
     * sight and far from it, they are the best end of the way, and the one that is not beside lava is the shallow one.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = 100)
    public static void fuseEscapeNeverEndsAtTheEdgeOfLava(GameTestHelper h) {
        for (int x = 0; x <= 20; x++) for (int z = 0; z <= 14; z++) for (int y = 0; y <= 12; y++) {
            h.setBlock(new BlockPos(x, y, z), y == 0 ? Blocks.BEDROCK : y <= 8 ? Blocks.STONE : Blocks.AIR);
        }
        for (int x = 8; x <= 16; x++) carve(h, x, 10);
        for (int z = 4; z <= 9; z++) carve(h, 8, z);
        for (int z = 3; z <= 7; z++) {
            h.setBlock(new BlockPos(7, 2, z), Blocks.LAVA);
            h.setBlock(new BlockPos(9, 2, z), Blocks.LAVA);
        }
        h.setBlock(new BlockPos(8, 2, 3), Blocks.LAVA);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 10, 3, 10);
        Creeper creeper = h.spawn(EntityType.CREEPER, 13, 3, 10);
        creeper.setNoAi(true);

        CompanionFuseEscape escape = new CompanionFuseEscape(c);
        int length = escape.plan(h.getLevel(), List.of(creeper), creeper, List.of());
        BlockPos goal = escape.goal();
        h.assertTrue(goal != null && !lavaBeside(h.getLevel(), goal),
                "The way out of the fuse ends at " + rel(h, goal) + ", beside lava (length " + length + ")");
        h.succeed();
    }

    /** At the foot of his stairs with a corridor beside a pit, he flees up his stairs, not down into the pit. */
    @GameTest(template = "marathon_cave", timeoutTicks = 100)
    public static void fuseEscapeDoesNotDropOffHisWayDeeper(GameTestHelper h) { notDeeper(h, 10.5); }

    /**
     * The same, on the very edge of the pit, his centre over it: the footing of his own cell is the floor of the pit, which is no floor of
     * his (review of the rule: the floor looked for under his centre was three blocks down, and the pit was no deeper than that).
     */
    @GameTest(template = "marathon_cave", timeoutTicks = 100)
    public static void fuseEscapeDoesNotDropOffHisWayFromTheEdge(GameTestHelper h) { notDeeper(h, 8.8); }

    /** From the same edge with the creeper on his stairs and no corridor to run along: the pit under him is the farthest cell from it, and still no way of his. */
    @GameTest(template = "marathon_cave", timeoutTicks = 100)
    public static void fuseEscapeDoesNotStepStraightDownOffHisWay(GameTestHelper h) {
        BlockPos goal = pitGoal(h, 8.8, new BlockPos(9, 5, 8), 9);
        h.assertTrue(goal == null || goal.getY() >= h.absolutePos(new BlockPos(10, 3, 10)).getY(), "The way out of the fuse ends at " + rel(h, goal) + ", below his feet off his stairs");
        h.succeed();
    }

    /** On the edge of the open top of his own stairs, his middle over it: they are his way, and he drops into them. */
    @GameTest(template = "marathon_cave", timeoutTicks = 100)
    public static void fuseEscapeStepsStraightDownIntoHisOwnStairs(GameTestHelper h) {
        rock(h, 10);
        List<BlockPos> way = new java.util.ArrayList<>();
        for (int k = 0; k <= 8; k++) {
            for (int y = 11 - k; y <= 13 - k; y++) h.setBlock(new BlockPos(10, y, 13 - k), Blocks.AIR);
            way.add(h.absolutePos(new BlockPos(10, 11 - k, 13 - k)));
        }
        BlockPos goal = wayFrom(h, new net.minecraft.world.phys.Vec3(10.15, 11, 10.5), new BlockPos(12, 11, 11), way);
        h.assertTrue(goal != null && way.contains(goal) && goal.getY() < h.absolutePos(new BlockPos(10, 11, 10)).getY(), "The way out of the fuse ends at " + rel(h, goal) + ", not in his stairs");
        h.succeed();
    }

    /** On a floor of half blocks over a room there is no hole under him: the room below is no way out. */
    @GameTest(template = "marathon_cave", timeoutTicks = 100)
    public static void fuseEscapeDoesNotGoThroughAFloorOfSlabs(GameTestHelper h) {
        rock(h, 1);
        for (int x = 2; x <= 18; x++) for (int z = 8; z <= 12; z++) h.setBlock(new BlockPos(x, 4, z), Blocks.STONE_SLAB);
        BlockPos goal = wayFrom(h, new net.minecraft.world.phys.Vec3(10.5, 4.5, 10.5), new BlockPos(13, 5, 10), List.of());
        h.assertTrue(goal == null || goal.getY() >= h.absolutePos(new BlockPos(10, 4, 10)).getY(), "The way out of the fuse ends at " + rel(h, goal) + ", under the floor he stands on");
        h.succeed();
    }

    /** On the last ledge of a spit with a pit past it, he does not step down onto that ledge. */
    @GameTest(template = "marathon_cave", timeoutTicks = 100)
    public static void fuseEscapeDoesNotStepDownOnToALedgeOverAPit(GameTestHelper h) {
        rock(h, 10);
        for (int x = 0; x <= 20; x++) for (int z = 0; z <= 14; z++) for (int y = 1; y <= 10; y++) if (z != 7 || x > 9 || x == 9 && y > 9) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        BlockPos goal = wayFrom(h, new net.minecraft.world.phys.Vec3(9.15, 11, 7.5), new BlockPos(6, 11, 7), List.of());
        h.assertTrue(goal == null || goal.getY() >= h.absolutePos(new BlockPos(9, 11, 7)).getY(), "The way out of the fuse ends at " + rel(h, goal) + ", on the last ledge over the pit");
        h.succeed();
    }

    /** Stone up to this height on a floor of bedrock, air over it. */
    private static void rock(GameTestHelper h, int top) {
        for (int x = 0; x <= 20; x++) for (int z = 0; z <= 14; z++) for (int y = 0; y <= 14; y++) {
            h.setBlock(new BlockPos(x, y, z), y == 0 ? Blocks.BEDROCK : y <= top ? Blocks.STONE : Blocks.AIR);
        }
    }

    /** Where the way out of a creeper's fuse ends for one who stands here; null when there is none. */
    private static BlockPos wayFrom(GameTestHelper h, net.minecraft.world.phys.Vec3 at, BlockPos creeperAt, List<BlockPos> way) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), at);
        // Standing, as he is by the time a fuse is lit (a body just spawned has not yet touched the ground).
        c.setOnGround(true);
        Creeper creeper = h.spawn(EntityType.CREEPER, creeperAt);
        creeper.setNoAi(true);
        CompanionFuseEscape escape = new CompanionFuseEscape(c);
        escape.plan(h.getLevel(), List.of(creeper), creeper, way);
        return escape.goal();
    }

    private static void notDeeper(GameTestHelper h, double at) {
        BlockPos goal = pitGoal(h, at, new BlockPos(13, 3, 10), 16);
        h.assertTrue(goal != null && goal.getY() >= h.absolutePos(new BlockPos(10, 3, 10)).getY(), "The way out of the fuse ends at " + rel(h, goal) + ", below his feet off his stairs");
        h.succeed();
    }

    /** The foot of his stairs, a corridor east from it as far as this, a pit west of it: where his way out of the creeper's fuse ends. */
    private static BlockPos pitGoal(GameTestHelper h, double at, BlockPos creeperAt, int corridor) {
        for (int x = 0; x <= 20; x++) for (int z = 0; z <= 14; z++) for (int y = 0; y <= 12; y++) {
            h.setBlock(new BlockPos(x, y, z), y == 0 ? Blocks.BEDROCK : y <= 10 ? Blocks.STONE : Blocks.AIR);
        }
        for (int x = 9; x <= corridor; x++) carve(h, x, 10);
        for (int x = 3; x <= 8; x++) for (int z = 8; z <= 12; z++) for (int y = 1; y <= 5; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        List<BlockPos> way = new java.util.ArrayList<>();
        for (int k = 4; k >= 1; k--) {
            for (int y = 3 + k; y <= 5 + k; y++) h.setBlock(new BlockPos(9, y, 10 - k), Blocks.AIR);
            way.add(h.absolutePos(new BlockPos(9, 3 + k, 10 - k)));
        }
        way.add(h.absolutePos(new BlockPos(9, 3, 10)));
        return wayFrom(h, new net.minecraft.world.phys.Vec3(at, 3, 10.5), creeperAt, way);
    }

    /** On a step down between an upper and a lower plug, the upper one in sight is the one taken out first. */
    @GameTest(template = "marathon_cave", timeoutTicks = 100)
    public static void thePlugOfTheHeadLevelComesOutFirstOnAStepDown(GameTestHelper h) {
        for (int x = 0; x <= 12; x++) for (int z = 0; z <= 12; z++) for (int y = 0; y <= 8; y++) {
            h.setBlock(new BlockPos(x, y, z), y == 0 ? Blocks.BEDROCK : y <= 2 ? Blocks.STONE : Blocks.AIR);
        }
        BlockPos stand = h.absolutePos(new BlockPos(5, 3, 5)), lower = h.absolutePos(new BlockPos(6, 2, 5)), upper = h.absolutePos(new BlockPos(6, 4, 5));
        h.setBlock(new BlockPos(6, 2, 5), Blocks.STONE_SLAB);
        h.setBlock(new BlockPos(6, 4, 5), Blocks.COBBLESTONE);
        CompanionMineSite mine = new CompanionMineSite();
        mine.start(stand, Direction.NORTH);
        mine.sealed(lower);
        mine.sealed(upper);

        var way = CompanionExpeditionPlugs.way(h.getLevel(), mine, stand, lower);
        h.assertTrue(way != null && way.walk().equals(List.of(stand)), "No walk of the stand alone to the step: " + way);
        h.assertTrue(upper.equals(way.cell()), "The plug to take out is " + rel(h, way == null ? null : way.cell()) + ", not the upper one at " + rel(h, upper));
        h.succeed();
    }

    /**
     * Run descent of seed 7 (16.11): with the diamond, the stairs up out of a lake at the bottom of a pit were planned while he bobbed a hair
     * under the top of the water; the cell under it was taken for his stand, every side of it was water, and the climb said «путь наверх
     * закрыт» until a higher bob. A pool three deep, its top three blocks under the turf: from the same bob the first step is under way.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = 100)
    public static void theStairsUpOutOfAPoolStartAtTheTopOfTheWater(GameTestHelper h) {
        mountain(h);
        for (int x = CENTER - 2; x <= CENTER + 2; x++) for (int z = CENTER - 2; z <= CENTER + 2; z++) for (int y = GROUND - 4; y <= GROUND; y++) {
            h.setBlock(new BlockPos(x, y, z), y <= GROUND - 2 ? Blocks.WATER : Blocks.AIR);
        }
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), CENTER, GROUND + 1, CENTER);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 32));
        BlockPos top = h.absolutePos(new BlockPos(CENTER, GROUND - 2, CENTER));
        c.moveTo(top.getX() + .5, top.getY() - .05, top.getZ() + .5);
        var stairs = new CompanionExpeditionStairsUp(c.work, new CompanionExpeditionDig(c.work), false, null);
        stairs.begin(h.absolutePos(new BlockPos(CENTER, GROUND + 1, CENTER + 10)));
        var result = stairs.tick(h.getLevel());
        h.assertTrue(result == CompanionExpeditionStairsUp.Result.WORKING, "The stairs up out of the pool: " + result + " «" + stairs.why() + "»");
        h.succeed();
    }

    /**
     * Runs s421c and rm421md of seed 7, mobs (ticket 182): over a pit, held by the last 0.0197 of a block, less than the check of a footing allows
     * for. No push was let through, to the ledge that held him either, and the mine gave up there. He walks onto it; over the pit he is not pushed.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = 200)
    public static void heStepsOntoTheLedgeThatHoldsHimByASliver(GameTestHelper h) {
        for (int x = 18; x <= 30; x++) for (int z = 16; z <= 30; z++) for (int y = 0; y <= 8; y++) {
            h.setBlock(new BlockPos(x, y, z), y == 0 ? Blocks.BEDROCK : y <= 4 && z >= CENTER ? Blocks.STONE : Blocks.AIR);
        }
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), CENTER, 5, CENTER);
        c.setFollowing(false);
        BlockPos ledge = h.absolutePos(new BlockPos(CENTER, 5, CENTER));
        var dig = new CompanionExpeditionDig(c.work);
        c.teleportTo(ledge.getX() + .5, ledge.getY(), ledge.getZ() - .2803);
        h.onEachTick(() -> {
            if (!c.onGround()) return;
            h.assertTrue(c.getY() == ledge.getY(), "He fell off the ledge: " + c.position());
            if (!c.blockPosition().equals(ledge)) h.assertTrue(CompanionExpeditionLedge.aim(c, ledge.north(3)) == null, "Pushed out over the pit from " + c.position());
            if (dig.walkTo(ledge)) h.succeed();
        });
    }

    /**
     * Run retreat of seed 7 (series d, 21.11): a mine started again in a pit four blocks under the foot of his old stairs kept the wear of a staircase up to
     * the surface, a hundred blocks. The way out of it is a short staircase up to that foot: four steps up toward it, its wear the reserve. Old stairs far off,
     * or lower than the pit (the staircase only climbs), leave the staircase to the surface. Twelve stands down from forty: the foot at 28. A tunnel off the
     * foot is the first of the old way kept by the restart, from its end twenty blocks off: the foot is still the cell cut up to. A pit started again under
     * the stairs of a pit has the gap of the first pit past the foot it is near: that gap is crossed as before, so the reserve is the staircase to the surface.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = 100)
    public static void aPitJustUnderHisOldStairsKeepsTheWearOfAShortStaircaseUpToThem(GameTestHelper h) {
        BlockPos origin = h.absolutePos(new BlockPos(CENTER, 40, CENTER));
        java.util.function.UnaryOperator<BlockPos> under = foot -> foot.below(4).north(4);
        int near = pitWear(oldStairs(origin, 0), under), far = pitWear(oldStairs(origin, 0), foot -> foot.below(4).north(25));
        int higher = pitWear(oldStairs(origin, 0), foot -> foot.above(4).north(4)), tunnel = pitWear(oldStairs(origin, 20), under);
        CompanionMineSite pits = oldStairs(origin, 0);
        pits.restart(under.apply(pits.foot()), Direction.NORTH);
        pits.buried(true);
        descend(pits, pits.entrance(), 8);
        int nested = pitWear(pits, under);
        h.assertTrue(near == 3 * 4, "The wear kept for a pit four under the foot of his old stairs and four across: " + near + ", not four steps up (12)");
        h.assertTrue(far == 3 * (40 - 24), "The wear kept for a pit far from his old stairs: " + far + ", not the staircase to the surface (48)");
        h.assertTrue(higher == 3 * (40 - 32), "The wear kept for a pit over the foot of his old stairs: " + higher + ", not the staircase to the surface (24)");
        h.assertTrue(tunnel == 3 * 4, "The wear kept for a pit under the foot of old stairs with a tunnel off it: " + tunnel + ", not four steps up to the foot (12)");
        h.assertTrue(nested == 3 * (40 - 12), "The wear kept for a pit under the stairs of another pit: " + nested + ", not the staircase to the surface (84)");
        h.succeed();
    }

    /** A mine of twelve stands down north from {@code origin}, and a tunnel of {@code tunnel} cells west off its foot. */
    private static CompanionMineSite oldStairs(BlockPos origin, int tunnel) {
        CompanionMineSite mine = new CompanionMineSite();
        mine.start(origin, Direction.NORTH);
        descend(mine, origin, 12);
        if (tunnel == 0) return mine;
        mine.openTunnel(Direction.WEST);
        for (int k = 0; k < tunnel; k++) mine.extendTunnel();
        return mine;
    }

    private static void descend(CompanionMineSite mine, BlockPos from, int steps) {
        List<BlockPos> stands = CompanionShaftPlan.stands(from, Direction.NORTH, steps);
        for (BlockPos stand : stands.subList(1, stands.size())) mine.reached(stand);
    }

    /** The wear kept for the way out of the mine started again at {@code pit} of its foot. */
    private static int pitWear(CompanionMineSite mine, java.util.function.UnaryOperator<BlockPos> pit) {
        mine.restart(pit.apply(mine.foot()), Direction.NORTH);
        mine.buried(true);
        return CompanionExpeditionClimb.cutWear(mine);
    }

    private static String rel(GameTestHelper h, BlockPos world) { return world == null ? "none" : h.relativePos(world).toShortString(); }

    private static void carve(GameTestHelper h, int x, int z) {
        for (int y = 3; y <= 5; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
    }

    /** Lava in the cube of a cell and its neighbours, as a body that stands there is burnt by it the moment the lava moves or he slips. */
    private static boolean lavaBeside(ServerLevel level, BlockPos cell) {
        for (BlockPos near : BlockPos.betweenClosed(cell.offset(-1, -1, -1), cell.offset(1, 1, 1))) {
            if (level.getFluidState(near).is(net.minecraft.tags.FluidTags.LAVA)) return true;
        }
        return false;
    }

    /** Bedrock floor and walls, stone, dirt, grass: a mountain with no ore. */
    /**
     * The full run of 30.12: the stairs that end at the end of a tunnel turn off to the side from it. A tunnel is two high, a landing three: the third cell
     * of the landing shows him its lower face alone, and he stood four times two seconds at every bend of his tunnels and turned off at none.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = 400)
    public static void theStairsTurnOffFromATunnelTwoHigh(GameTestHelper h) {
        mountain(h);
        for (int x = CENTER - 4; x <= CENTER; x++) for (int y = 6; y <= 7; y++) h.setBlock(new BlockPos(x, y, CENTER), Blocks.AIR);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), CENTER, 6, CENTER);
        c.setItem(0, new ItemStack(Items.STONE_PICKAXE));
        c.setItem(1, new ItemStack(Items.STONE_PICKAXE));
        c.setItem(2, new ItemStack(Items.COBBLESTONE, 32));
        BlockPos stand = h.absolutePos(new BlockPos(CENTER, 6, CENTER));
        var turn = CompanionExpeditionStep.landing(c.work, new CompanionExpeditionDig(c.work), stand, Direction.EAST);
        boolean[] done = {false};
        h.onEachTick(() -> {
            if (done[0]) return;
            var ticked = turn.tick(h.getLevel());
            h.assertTrue(ticked == CompanionExpeditionStep.Result.WORKING || ticked == CompanionExpeditionStep.Result.DONE, "The turn off the tunnel: " + ticked + " «" + turn.why + "»");
            done[0] = ticked == CompanionExpeditionStep.Result.DONE;
        });
        h.succeedWhen(() -> h.assertTrue(done[0], "He has not turned off the tunnel yet, he is at " + h.relativePos(c.blockPosition())));
    }

    /**
     * Run 0101b: the stairs to the surface came out beside the first step of his old ones, and the last level step laid its floor into that step. No walk
     * breaks his own block, so he was shut in under it. With another side open the old step stays free.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = 400)
    public static void theStairsUpLeaveTheFirstStepOfHisOldStairsFree(GameTestHelper h) { besideOldStairs(h, false); }

    /** With every other side shut the climb still ends at the entrance: the floor goes into the old step. */
    @GameTest(template = "marathon_cave", timeoutTicks = 400)
    public static void theStairsUpCrossHisOldStairsWhenNoOtherSideIsLeft(GameTestHelper h) { besideOldStairs(h, true); }

    private static void besideOldStairs(GameTestHelper h, boolean shut) {
        mountain(h);
        BlockPos entrance = new BlockPos(CENTER, GROUND + 1, CENTER), first = entrance.south().below(), start = entrance.south().east();
        for (int k = 0; k < 4; k++) for (int y = 0; y <= 2; y++) h.setBlock(first.south(k).below(k).above(y), Blocks.AIR);
        if (shut) for (Direction side : List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH)) for (int y = 0; y <= 1; y++) {
            h.setBlock(start.relative(side).above(y), Blocks.BEDROCK);
        }
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), start);
        c.setItem(0, new ItemStack(Items.STONE_PICKAXE));
        c.setItem(1, new ItemStack(Items.COBBLESTONE, 32));
        c.work.mine.start(h.absolutePos(entrance), Direction.SOUTH);
        for (int k = 0; k < 4; k++) c.work.mine.reached(h.absolutePos(first.south(k).below(k)));
        var stairs = new CompanionExpeditionStairsUp(c.work, new CompanionExpeditionDig(c.work), false, null);
        stairs.begin(h.absolutePos(entrance));
        boolean[] up = {false};
        h.onEachTick(() -> {
            if (up[0]) return;
            var ticked = stairs.tick(h.getLevel());
            h.assertTrue(ticked == CompanionExpeditionStairsUp.Result.WORKING || ticked == CompanionExpeditionStairsUp.Result.ARRIVED, "The stairs up: " + ticked + " «" + stairs.why() + "»");
            up[0] = ticked == CompanionExpeditionStairsUp.Result.ARRIVED;
        });
        h.succeedWhen(() -> {
            h.assertTrue(up[0], "He has not come to the entrance yet, he is at " + h.relativePos(c.blockPosition()));
            if (shut) h.assertBlockPresent(Blocks.COBBLESTONE, first);
            else h.assertBlockPresent(Blocks.AIR, first);
        });
    }

    private static void mountain(GameTestHelper h) {
        for (int x = 0; x < SIZE; x++) for (int z = 0; z < SIZE; z++) for (int y = 0; y <= GROUND; y++) {
            boolean edge = x == 0 || z == 0 || x == SIZE - 1 || z == SIZE - 1;
            Block block = y == 0 || edge ? Blocks.BEDROCK : y < GROUND - 2 ? Blocks.STONE : y < GROUND ? Blocks.DIRT : Blocks.GRASS_BLOCK;
            h.setBlock(new BlockPos(x, y, z), block);
        }
    }

    @AfterBatch(batch = "k14_agenda") public static void afterAgenda(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    /** Hurt, with nothing to eat: the goal waits for food and tries again instead of spending the stops of the mine on the retreats it ends in. */
    @GameTest(template = "marathon_cave", batch = "k14_agenda", timeoutTicks = TIMEOUT)
    public static void aHurtGoalWithNoFoodWaitsInsteadOfBurningItsStops(GameTestHelper h) {
        mountain(h);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), CENTER, GROUND + 1, CENTER);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        ItemStack[] bag = {new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.STONE_SWORD), new ItemStack(Items.TORCH, 16), new ItemStack(Items.COBBLESTONE, 32)};
        for (int slot = 0; slot < bag.length; slot++) c.setItem(slot, bag[slot]);
        ServerPlayer player = survivalPlayer(h);
        player.teleportTo(c.getX() - 3, c.getY(), c.getZ() - 3);
        c.setOwnerId(player.getUUID()); c.setSearchRadius(16); c.setLifestyle(false, false);
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        c.setDiamondMine(true);
        c.setHealth(HURT);
        c.satiety = 0;
        var accepted = CompanionEvents.executeAction(player, "pursue_goal", "find_diamonds", 1);
        h.assertTrue(accepted.status() == CompanionActionResult.Status.ACCEPTED, "Goal not accepted: " + accepted.message());

        h.onEachTick(() -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), player.getUUID());
            h.assertTrue(goal != null && goal.state() != CompanionAgenda.State.BLOCKED,
                    "The goal stopped at tick " + h.getTick() + ": " + (goal == null ? null : goal.state() + " '" + goal.reason() + "'") + " | hp " + c.getHealth());
            if (h.getTick() < WAIT_TICKS) return;
            h.assertTrue(goal.reason().contains(NO_FOOD), "No wait for food by tick " + h.getTick() + ": " + goal.state() + " '" + goal.reason() + "' | " + c.getLastTaskResult());
            h.succeed();
        });
    }

    private static ServerPlayer survivalPlayer(GameTestHelper h) {
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(new com.mojang.authlib.GameProfile(UUID.randomUUID(), "test-mock-player"), false);
        var p = new ServerPlayer(h.getLevel().getServer(), h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        h.getLevel().getServer().getPlayerList().placeNewPlayer(connection, p, cookie);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        p.setInvulnerable(true);
        return p;
    }
}
