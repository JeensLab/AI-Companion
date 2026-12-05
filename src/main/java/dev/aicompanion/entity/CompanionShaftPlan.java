package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

/**
 * Geometry of a player's diamond mine: one straight diagonal staircase, a forced 90 degree turn only where the way is blocked,
 * and on the floor of the ore a 2x2 corridor with 1x2 branches. The cell methods are pure; the entrance chooser and the hazard classifier read the world.
 * Cells are named by the stand they are dug from: a stand is the feet cell, a column is feet, feet+1, feet+2.
 */
public final class CompanionShaftPlan {
    public static final int FEET_ABOVE_BOTTOM = 6, DEEPEST_FEET_Y = -58;
    public static final int MAX_TUNNEL_CELLS = 64;
    /**
     * The longest a trip of the mine runs on the server: a game day on the floor from its start (spec p. 9), the creeper guard's time given
     * back, and a last minute for a cave he is in. The client waits for it, and for the retreat after it.
     */
    public static final int FLOOR_TICKS = 24000, GUARD_RESERVE_TICKS = 20 * 120, CAVE_RESERVE_TICKS = 20 * 60,
            TRIP_TICKS = FLOOR_TICKS + GUARD_RESERVE_TICKS + CAVE_RESERVE_TICKS;
    /** Eye height of a standing companion above his feet cell's floor, for judging reach from a stand he is not on yet. */
    private static final double EYE = 1.62;
    private static final int WATER_AROUND = 6, SURFACE_SCAN_UP = 8, SURFACE_SCAN_DOWN = 24;

    private CompanionShaftPlan() { }

    public enum Kind { OK, SEAL, FLOOR, BLOCKED }

    /** What stands before opening a cell: nothing, a liquid cell to seal first, a floor cell to lay, or no way through. {@code cell} is null unless SEAL or FLOOR. */
    public record Hazard(Kind kind, BlockPos cell) {
        public static final Hazard OK = new Hazard(Kind.OK, null), BLOCKED = new Hazard(Kind.BLOCKED, null);
        public static Hazard seal(BlockPos cell) { return new Hazard(Kind.SEAL, cell); }
        public static Hazard floor(BlockPos cell) { return new Hazard(Kind.FLOOR, cell); }
    }

    /**
     * Cells the mine must not open again, moves (a stand and a direction) that already failed, and water cells he wades in (his own stand,
     * which no block can seal while he is in it); consulted only by the overloads that take it.
     */
    public record Avoid(Set<BlockPos> forbidden, BiPredicate<BlockPos, Direction> refused, Predicate<BlockPos> shunned, Set<BlockPos> waded) {
        public static final Avoid NONE = new Avoid(Set.of(), (stand, d) -> false);

        public Avoid(Set<BlockPos> forbidden, BiPredicate<BlockPos, Direction> refused) { this(forbidden, refused, cell -> false); }

        public Avoid(Set<BlockPos> forbidden, BiPredicate<BlockPos, Direction> refused, Predicate<BlockPos> shunned) { this(forbidden, refused, shunned, Set.of()); }
    }

    /** Cost added to a turn whose first step along is blocked: the landing is reachable, but it only moves the dead end aside. */
    static final int FALLBACK_TURN = 100;
    public static final int NO_TURN = Integer.MAX_VALUE;

    /** Feet height of the tunnel floor: six above the world bottom, never deeper than the diamond layer at -58. */
    public static int targetFeetY(int minBuildHeight) { return Math.max(minBuildHeight + FEET_ABOVE_BOTTOM, DEEPEST_FEET_Y); }

    /** The floors of the mine by feet height: iron, copper and coal at 16, gold and lapis at -16, diamonds and redstone (and the rest) at the deepest. */
    public static final int UPPER_FLOOR_Y = 16, MIDDLE_FLOOR_Y = -16;

    /** Feet height of the floor where this ore is looked for, never below {@link #targetFeetY}. */
    public static int floorFeetY(CompanionOre.Kind kind, int minBuildHeight) {
        int deepest = targetFeetY(minBuildHeight);
        return switch (kind) {
            case COAL, IRON, COPPER -> Math.max(UPPER_FLOOR_Y, deepest);
            case GOLD, LAPIS -> Math.max(MIDDLE_FLOOR_Y, deepest);
            case DIAMOND, REDSTONE, EMERALD, QUARTZ -> deepest;
        };
    }

    /** A branch goes off the corridor on both sides at every third corridor cell (two of stone between branches), this many cells long. */
    public static final int BRANCH_EVERY = 3, BRANCH_CELLS = 16;

    /** The corridor cell a branch slot starts at: slots 0 and 1 at the third cell, 2 and 3 at the sixth, and so on. */
    public static int branchAt(int slot) { return BRANCH_EVERY * (slot / 2 + 1); }

    /** The side a branch slot goes to off a corridor: even slots to the left, odd ones to the right. */
    public static Direction branchSide(Direction corridor, int slot) { return slot % 2 == 0 ? left(corridor) : right(corridor); }

    public static Direction left(Direction d) { return d.getCounterClockWise(); }

    public static Direction right(Direction d) { return d.getClockWise(); }

    /** Where tunnels are tried, in order: on along the staircase, to the left, to the right, back. */
    public static List<Direction> tunnelOrder(Direction stair) {
        return List.of(stair, left(stair), right(stair), stair.getOpposite());
    }

    /** The k-th stand of a straight run: one block on and one down per step. */
    public static BlockPos stand(BlockPos origin, Direction d, int k) {
        return origin.relative(d, k).below(k);
    }

    /** The stands of a straight run of the given length, origin first. */
    public static List<BlockPos> stands(BlockPos origin, Direction d, int steps) {
        List<BlockPos> stands = new ArrayList<>(steps + 1);
        for (int k = 0; k <= steps; k++) stands.add(stand(origin, d, k));
        return stands;
    }

    public static int stepsTo(int feetY, int targetFeetY) { return Math.max(0, feetY - targetFeetY); }

    /** The three open cells of a stand: feet, head, above the head. */
    public static List<BlockPos> column(BlockPos stand) {
        return List.of(stand, stand.above(), stand.above(2));
    }

    /**
     * Cells opened to step from a stand onwards and down, in the order they are broken: the one ahead at the feet's height
     * first, the one below it, the one at head height last (it is seen only once the others are open, and breaking it last
     * keeps the walk off the first drop). The block under the stand is never among them.
     */
    public static List<BlockPos> advanceCells(BlockPos stand, Direction d) {
        BlockPos ahead = stand.relative(d);
        return List.of(ahead, ahead.below(), ahead.above());
    }

    public static BlockPos nextStand(BlockPos stand, Direction d) { return stand.relative(d).below(); }

    public static BlockPos landing(BlockPos stand, Direction turn) { return stand.relative(turn); }

    /**
     * The four cells opened per advance of a 2x2 corridor: lane 0 on the stand line, lane 1 on its right; feet then head, lane 0 first.
     * Two wide, not one: the fight, the creeper wall, the retreat and the caves of the mine (#256) are built and tested on this corridor;
     * the branches off it are one wide ({@link #branchCells}).
     */
    public static List<BlockPos> tunnelCells(BlockPos stand, Direction t) {
        BlockPos lane0 = stand.relative(t), lane1 = lane0.relative(right(t));
        return List.of(lane0, lane0.above(), lane1, lane1.above());
    }

    /** The floor cells under the two lanes of a corridor advance. */
    public static List<BlockPos> tunnelFloor(BlockPos stand, Direction t) {
        BlockPos lane0 = stand.relative(t);
        return List.of(lane0.below(), lane0.relative(right(t)).below());
    }

    /** The two cells opened per advance of a 1x2 branch: feet, then head. */
    public static List<BlockPos> branchCells(BlockPos stand, Direction t) {
        BlockPos ahead = stand.relative(t);
        return List.of(ahead, ahead.above());
    }

    /** The floor cell under a branch advance. */
    public static List<BlockPos> branchFloor(BlockPos stand, Direction t) { return List.of(stand.relative(t).below()); }

    /** Nothing to break and nobody to burn: an open cell has no collision shape and no fluid. */
    public static boolean open(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getCollisionShape(level, pos).isEmpty() && state.getFluidState().isEmpty();
    }

    /** All three cells of a stand are open. */
    public static boolean columnOpen(ServerLevel level, BlockPos stand) {
        for (BlockPos cell : column(stand)) if (!level.hasChunkAt(cell) || !open(level, cell)) return false;
        return true;
    }

    /**
     * Where the shaft starts: the nearest surface cell to {@code from} (within {@code radius}) with solid natural ground,
     * no building or chest beside it and no water around; the direction is the first of the four whose first three columns
     * are free of liquid and crafted blocks, so the stair does not start towards a lake or a house. Null when none fits.
     */
    public static Entrance chooseEntrance(ServerLevel level, BlockPos from, int radius) { return chooseEntrance(level, from, 0, radius, Set.of()); }

    /**
     * The ring round the home a mine's entrance is looked for in (spec 12). A new mine keeps out of the coarse columns of an old one ({@link #keepOut}),
     * so its entrance is at least {@link #NEW_MINE_AWAY} blocks off every cell of the old, and its way down, {@link #KEPT_RUN} blocks along its direction,
     * does not cross them either.
     */
    public static final int HOME_NEAR = 8, HOME_FAR = 24, NEW_MINE_AWAY = 8, KEPT_RUN = 128;
    /**
     * The most columns one search looks round for buildings, water and a way down (125 and up to 845 block reads each): all of the search round him
     * (12 blocks every 2: 13 by 13), as in #256, and the ring round the home, of some 600, no dearer than that. The nearest columns are looked at
     * first. ponytail: a home by a lake can find no spot in its ring and the mine begins near him. Upgrade: spread the search over ticks.
     */
    static final int FULL_CHECKS = 13 * 13;

    /** As above, in the ring from {@code near} to {@code radius} blocks off {@code from}, out of the coarse columns {@code keep} (see {@link #keepOut}). */
    public static Entrance chooseEntrance(ServerLevel level, BlockPos from, int near, int radius, Set<Long> keep) {
        int checks = 0;
        for (int r = near; r <= radius; r += 2) {
            for (int dx = -r; dx <= r; dx += 2) for (int dz = -r; dz <= r; dz += 2) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                BlockPos column = from.offset(dx, 0, dz);
                if (keep.contains(coarse(column)) || !level.hasChunkAt(column)) continue;
                BlockPos feet = topOpenCell(level, column);
                if (feet == null || !groundSolid(level, feet) || !columnOpen(level, feet) || !stepOut(level, feet)) continue;
                if (++checks > FULL_CHECKS) return null;
                if (nearBuilding(level, feet) || waterNear(level, feet)) continue;
                for (Direction d : Direction.Plane.HORIZONTAL) if (directionFree(level, feet, d) && runClear(feet, d, keep)) return new Entrance(feet, d);
            }
        }
        return null;
    }

    /** The column of 8 by 8 blocks a cell is in, as one key. */
    static long coarse(BlockPos pos) { return BlockPos.asLong(pos.getX() >> 3, 0, pos.getZ() >> 3); }

    /** The coarse columns of {@code cells} and the eight round each: what a new mine keeps out of, 8 to 16 blocks off the old one's cells. */
    public static Set<Long> keepOut(java.util.Collection<BlockPos> cells) {
        Set<Long> keep = new java.util.HashSet<>();
        for (BlockPos cell : cells) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) keep.add(BlockPos.asLong((cell.getX() >> 3) + dx, 0, (cell.getZ() >> 3) + dz));
        return keep;
    }

    /** The straight way down from {@code feet} along {@code d} stays out of {@code keep} for {@link #KEPT_RUN} blocks (stairs that turn are not foreseen). */
    private static boolean runClear(BlockPos feet, Direction d, Set<Long> keep) {
        if (keep.isEmpty()) return true;
        for (int k = 4; k <= KEPT_RUN; k += 4) if (keep.contains(coarse(feet.relative(d, k)))) return false;
        return true;
    }

    public record Entrance(BlockPos feet, Direction direction) { }

    /** The first open cell with something under it, looking down from a few blocks above the column's given height. */
    private static BlockPos topOpenCell(ServerLevel level, BlockPos column) {
        for (int y = column.getY() + SURFACE_SCAN_UP; y > column.getY() - SURFACE_SCAN_DOWN; y--) {
            BlockPos feet = new BlockPos(column.getX(), y, column.getZ());
            if (level.isOutsideBuildHeight(feet.below()) || !level.hasChunkAt(feet)) return null;
            if (!open(level, feet.below())) return open(level, feet) ? feet : null;
        }
        return null;
    }

    /**
     * A cell he walks or steps out of: a neighbour at his height, one up or one down with a floor and room to stand. The floor of a pit (the
     * shaft he cut down to coal before the mine, run void-5 of seed 7) is under the sky too, and a mine begun there ends with the diamonds in
     * it: the way back to the player has no first step.
     */
    private static boolean stepOut(ServerLevel level, BlockPos feet) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos side = feet.relative(d);
            for (BlockPos cell : List.of(side, side.above(), side.below())) {
                if (level.hasChunkAt(cell) && open(level, cell) && open(level, cell.above()) && !open(level, cell.below())) return true;
            }
        }
        return false;
    }

    private static boolean groundSolid(ServerLevel level, BlockPos feet) {
        BlockPos floor = feet.below();
        return level.hasChunkAt(floor) && level.getFluidState(floor).isEmpty() && level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)
                && CompanionOre.tunnelable(level.getBlockState(floor));
    }

    private static boolean nearBuilding(ServerLevel level, BlockPos feet) {
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-2, -1, -2), feet.offset(2, 3, 2))) {
            if (!level.hasChunkAt(pos)) return true;
            if (built(level, pos)) return true;
        }
        return false;
    }

    /** A crafted block or a chest/furnace; the companion's own torches are not a building. */
    static boolean built(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.is(Blocks.TORCH) || state.is(Blocks.WALL_TORCH)) return false;
        return CompanionBuildings.crafted(state) || level.getBlockEntity(pos) != null;
    }

    /** A block of a player's making in the two cells of a stand or beside them (the floor under, the walls round, the roof over): a house, a yard with a door, a chest. */
    static boolean builtAround(ServerLevel level, BlockPos feet) {
        for (BlockPos cell : List.of(feet, feet.above())) {
            if (built(level, cell)) return true;
            for (Direction side : Direction.values()) if (built(level, cell.relative(side))) return true;
        }
        return false;
    }

    /**
     * Tells of a cell whether a block of a player's making (see {@link #built}) lies within {@code reach} blocks of it (a box, the diagonals too). The blocks
     * are looked for once, round the cells from {@code min} to {@code max}, and the test is then a look through the few found (none in open nature).
     */
    static Predicate<BlockPos> nearBuilt(ServerLevel level, BlockPos min, BlockPos max, int reach) {
        List<BlockPos> found = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(min.offset(-reach, -reach, -reach), max.offset(reach, reach, reach))) {
            if (level.hasChunkAt(pos) && built(level, pos)) found.add(pos.immutable());
        }
        return cell -> found.stream().anyMatch(block -> Math.abs(block.getX() - cell.getX()) <= reach && Math.abs(block.getY() - cell.getY()) <= reach && Math.abs(block.getZ() - cell.getZ()) <= reach);
    }

    private static boolean builtBeside(ServerLevel level, BlockPos cell) {
        for (Direction side : Direction.values()) if (built(level, cell.relative(side))) return true;
        return false;
    }

    private static boolean waterNear(ServerLevel level, BlockPos feet) {
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-WATER_AROUND, -2, -WATER_AROUND), feet.offset(WATER_AROUND, 2, WATER_AROUND))) {
            if (level.hasChunkAt(pos) && !level.getFluidState(pos).isEmpty()) return true;
        }
        return false;
    }

    private static boolean directionFree(ServerLevel level, BlockPos feet, Direction d) {
        for (int k = 1; k <= 3; k++) {
            BlockPos next = stand(feet, d, k);
            for (BlockPos cell : column(next)) {
                if (!level.hasChunkAt(cell) || !level.getFluidState(cell).isEmpty() || built(level, cell)) return false;
            }
        }
        return true;
    }

    /**
     * What must happen before a cell is broken. Liquid in the cell or beside it is sealed first when it can be reached
     * from the stand (in reach, nothing in the way), otherwise the way is blocked. A falling block above, a building,
     * bedrock, a chest or an unloaded chunk block it. Cells already open and cells of the own mine are fine; the leaves of trees are cut like soil.
     */
    public static Hazard classify(ServerLevel level, BlockPos stand, BlockPos cell, Set<BlockPos> own) {
        return classify(level, stand, cell, own, Avoid.NONE, null);
    }

    /** As above; a forbidden cell is blocked, and hidden liquid exactly at {@code laid} (a floor cell to lay) is left to the floor laying. */
    static Hazard classify(ServerLevel level, BlockPos stand, BlockPos cell, Set<BlockPos> own, Avoid avoid, BlockPos laid) {
        if (avoid.forbidden().contains(cell) || avoid.shunned().test(cell)) return Hazard.BLOCKED;
        if (!level.hasChunkAt(cell) || !level.getWorldBorder().isWithinBounds(cell) || level.isOutsideBuildHeight(cell)) return Hazard.BLOCKED;
        BlockPos liquid = null;
        for (BlockPos pos : around(cell)) {
            if (!level.hasChunkAt(pos)) return Hazard.BLOCKED;
            if (level.getFluidState(pos).isEmpty() || avoid.waded().contains(pos)) continue;
            if (!sealable(level, stand, pos)) {
                if (pos.equals(laid)) continue;
                return Hazard.BLOCKED;
            }
            if (liquid == null) liquid = pos;
        }
        BlockState state = level.getBlockState(cell);
        // Leaves a player set (persistent ones) are his building, not a tree's: never cut.
        if (state.is(BlockTags.LEAVES) && state.hasProperty(net.minecraft.world.level.block.LeavesBlock.PERSISTENT) && state.getValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT)) return Hazard.BLOCKED;
        boolean mine = own.contains(cell);
        if (!open(level, cell) && !mine && !CompanionOre.tunnelable(state) && !state.is(BlockTags.LEAVES)) return Hazard.BLOCKED;
        if (level.getBlockEntity(cell) != null || !mine && builtBeside(level, cell)) return Hazard.BLOCKED;
        BlockPos above = cell.above();
        if (level.hasChunkAt(above) && level.getBlockState(above).getBlock() instanceof FallingBlock) return Hazard.BLOCKED;
        return liquid == null ? Hazard.OK : Hazard.seal(liquid);
    }

    /** The worst hazard of the cells of one advance (staircase step or tunnel advance) and of the floor of its new stand. */
    public static Hazard assess(ServerLevel level, BlockPos stand, List<BlockPos> cells, List<BlockPos> floor, Set<BlockPos> own) {
        return assess(level, stand, cells, floor, own, Avoid.NONE, false);
    }

    /** As above; with {@code laysFloor} a single floor cell that is air, replaceable or liquid is a FLOOR hazard, not a block. */
    static Hazard assess(ServerLevel level, BlockPos stand, List<BlockPos> cells, List<BlockPos> floor, Set<BlockPos> own, Avoid avoid, boolean laysFloor) {
        BlockPos laid = laysFloor && floor.size() == 1 ? floor.getFirst() : null;
        Hazard seal = Hazard.OK;
        for (BlockPos cell : cells) {
            Hazard hazard = classify(level, stand, cell, own, avoid, laid);
            if (hazard.kind() == Kind.BLOCKED) return hazard;
            if (hazard.kind() == Kind.SEAL && seal.kind() == Kind.OK) seal = hazard;
        }
        if (seal.kind() == Kind.SEAL) return seal;
        for (BlockPos under : floor) {
            if (!level.hasChunkAt(under)) return Hazard.BLOCKED;
            BlockState state = level.getBlockState(under);
            if (state.isFaceSturdy(level, under, Direction.UP)) continue;
            return under.equals(laid) && (state.isAir() || state.canBeReplaced() || !state.getFluidState().isEmpty()) && !overChasm(level, under) ? Hazard.floor(under) : Hazard.BLOCKED;
        }
        return Hazard.OK;
    }

    /**
     * Open cells under a floor to lay beyond which it is a bridge over a chasm: a fall from the step past them takes three quarters of his
     * health. The hall under the start of 20261031/descent, thirteen deep, is crossed; the ravine of 24 there is not.
     */
    static final int CHASM = 16;

    /**
     * A floor to lay over a chasm is no step: one block wide, a slip off it is the fall (run e54-s20261031/descent: stairs down a ravine
     * open to the sky, a floor laid under each step, a fall of 24 blocks). A hollow a fall into which he lives through is still crossed.
     */
    private static boolean overChasm(ServerLevel level, BlockPos floor) {
        for (int k = 1; k <= CHASM; k++) {
            BlockPos below = floor.below(k);
            if (!level.hasChunkAt(below) || !open(level, below)) return false;
        }
        return true;
    }

    public static Hazard assessStep(ServerLevel level, BlockPos stand, Direction d, Set<BlockPos> own) {
        return assess(level, stand, advanceCells(stand, d), List.of(nextStand(stand, d).below()), own);
    }

    /** A staircase step that may lack its floor: the answer is FLOOR (lay it) instead of BLOCKED. */
    public static Hazard assessStep(ServerLevel level, BlockPos stand, Direction d, Set<BlockPos> own, Avoid avoid) {
        return assess(level, stand, advanceCells(stand, d), List.of(nextStand(stand, d).below()), own, avoid, true);
    }

    /** The side of a forced turn: of the two perpendicular directions the cheaper by {@link #turnCost}, the left on a tie; null when both are out. */
    public static Direction chooseTurn(ServerLevel level, BlockPos stand, Direction d, Set<BlockPos> own) {
        return chooseTurn(level, stand, d, own, Avoid.NONE);
    }

    /** As above, skipping the moves {@code avoid} refuses; a floor still to lay costs like a seal. */
    public static Direction chooseTurn(ServerLevel level, BlockPos stand, Direction d, Set<BlockPos> own, Avoid avoid) {
        Direction best = null;
        int bestCost = NO_TURN;
        for (Direction side : List.of(left(d), right(d))) {
            int cost = turnCost(level, stand, side, own, avoid);
            if (cost < bestCost) { best = side; bestCost = cost; }
        }
        return best;
    }

    /**
     * What a turn to {@code side} needs before the walk goes on: 0 when its landing and first step are free, one per seal or floor
     * to place, plus a large penalty when the step along is blocked. {@link #NO_TURN} when the landing is blocked or the move was refused.
     */
    public static int turnCost(ServerLevel level, BlockPos stand, Direction side, Set<BlockPos> own, Avoid avoid) {
        if (avoid.refused().test(stand, side)) return NO_TURN;
        BlockPos landing = landing(stand, side);
        Hazard onto = assess(level, stand, column(landing), List.of(landing.below()), own, avoid, true);
        if (onto.kind() == Kind.BLOCKED) return NO_TURN;
        Hazard along = assessStep(level, landing, side, own, avoid);
        return (onto.kind() == Kind.OK ? 0 : 1) + (along.kind() == Kind.BLOCKED ? FALLBACK_TURN : along.kind() == Kind.OK ? 0 : 1);
    }

    /** A liquid cell can be sealed from a stand when it is within 4.5 of the eye and nothing but air lies between. */
    static boolean sealable(ServerLevel level, BlockPos stand, BlockPos liquid) {
        Vec3 eye = new Vec3(stand.getX() + .5, stand.getY() + EYE, stand.getZ() + .5);
        return clearTo(level, eye, liquid);
    }

    static boolean clearTo(ServerLevel level, Vec3 eye, BlockPos cell) {
        Vec3 centre = cell.getCenter();
        if (eye.distanceTo(centre) > CompanionSeal.REACH) return false;
        var hit = level.clip(new ClipContext(eye, centre, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
        return hit.getType() == HitResult.Type.MISS || hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(cell);
    }

    private static List<BlockPos> around(BlockPos cell) {
        List<BlockPos> cells = new ArrayList<>(7);
        cells.add(cell);
        for (Direction side : Direction.values()) cells.add(cell.relative(side));
        return cells;
    }
}
