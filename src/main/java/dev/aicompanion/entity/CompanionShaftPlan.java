package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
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
 * and 2x2 tunnels at diamond depth. The cell methods are pure; the entrance chooser and the hazard classifier read the world.
 * Cells are named by the stand they are dug from: a stand is the feet cell, a column is feet, feet+1, feet+2.
 */
public final class CompanionShaftPlan {
    public static final int FEET_ABOVE_BOTTOM = 6, DEEPEST_FEET_Y = -58;
    public static final int MAX_TUNNEL_CELLS = 64;
    /** Eye height of a standing companion above his feet cell's floor, for judging reach from a stand he is not on yet. */
    private static final double EYE = 1.62;
    private static final int WATER_AROUND = 6, SURFACE_SCAN_UP = 8, SURFACE_SCAN_DOWN = 24;
    private static final int GROUND_DEPTH = 6;

    private CompanionShaftPlan() { }

    public enum Kind { OK, SEAL, FLOOR, BLOCKED }

    /**
     * What stands before opening a cell: nothing, a liquid cell to seal first, a floor cell to lay, or no way through. {@code cell} is null unless SEAL or FLOOR,
     * {@code rule} is null unless BLOCKED: the rule that shut the way, for the diagnostics.
     */
    public record Hazard(Kind kind, BlockPos cell, String rule) {
        public static final Hazard OK = new Hazard(Kind.OK, null, null);
        public static Hazard blocked(String rule) { return new Hazard(Kind.BLOCKED, null, rule); }
        public static Hazard seal(BlockPos cell) { return new Hazard(Kind.SEAL, cell, null); }
        public static Hazard floor(BlockPos cell) { return new Hazard(Kind.FLOOR, cell, null); }
    }

    /**
     * Cells the mine must not open again, moves (a stand and a direction) that already failed, and water cells he wades in (his own stand,
     * which no block can seal while he is in it); consulted only by the overloads that take it.
     */
    public record Avoid(Set<BlockPos> forbidden, BiPredicate<BlockPos, Direction> refused, Predicate<BlockPos> shunned, Set<BlockPos> waded, Set<BlockPos> benches) {
        public static final Avoid NONE = new Avoid(Set.of(), (stand, d) -> false);

        public Avoid(Set<BlockPos> forbidden, BiPredicate<BlockPos, Direction> refused) { this(forbidden, refused, cell -> false); }

        public Avoid(Set<BlockPos> forbidden, BiPredicate<BlockPos, Direction> refused, Predicate<BlockPos> shunned) { this(forbidden, refused, shunned, Set.of()); }

        public Avoid(Set<BlockPos> forbidden, BiPredicate<BlockPos, Direction> refused, Predicate<BlockPos> shunned, Set<BlockPos> waded) { this(forbidden, refused, shunned, waded, Set.of()); }

        /** With his own benches left standing on the way: gone round, never dug, and no player's building beside a step. */
        public Avoid beside(Set<BlockPos> his) { return new Avoid(forbidden, refused, shunned, waded, his); }
    }

    /** Cost added to a turn whose first step along is blocked: the landing is reachable, but it only moves the dead end aside. */
    static final int FALLBACK_TURN = 100;
    static final String NO_DEPTH = "Мир плоский, глубины для шахты здесь нет.";
    public static final int NO_TURN = Integer.MAX_VALUE;

    /** Feet height of the tunnel floor: six above the world bottom, never deeper than the diamond layer at -58. */
    public static int targetFeetY(int minBuildHeight) { return Math.max(minBuildHeight + FEET_ABOVE_BOTTOM, DEEPEST_FEET_Y); }

    /** A flat world whose own ground ends at the tunnel's depth or below it (the default one: feet at -60, the tunnel at -58), entered from that ground: there is nothing to dig down into. */
    static boolean noDepth(ServerLevel level, BlockPos entrance) {
        int target = targetFeetY(level.getMinBuildHeight());
        return entrance.getY() <= target && level.getChunkSource().getGenerator() instanceof FlatLevelSource flat
                && level.getMinBuildHeight() + flat.settings().getLayers().size() <= target;
    }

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

    /** The four cells opened per advance of a 2x2 tunnel: lane 0 on the stand line, lane 1 on its right; feet then head, lane 0 first. */
    public static List<BlockPos> tunnelCells(BlockPos stand, Direction t) {
        BlockPos lane0 = stand.relative(t), lane1 = lane0.relative(right(t));
        return List.of(lane0, lane0.above(), lane1, lane1.above());
    }

    /** The floor cells under the two lanes of a tunnel advance. */
    public static List<BlockPos> tunnelFloor(BlockPos stand, Direction t) {
        BlockPos lane0 = stand.relative(t);
        return List.of(lane0.below(), lane0.relative(right(t)).below());
    }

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
    public static Entrance chooseEntrance(ServerLevel level, BlockPos from, int radius) {
        for (int r = 0; r <= radius; r += 2) {
            for (int dx = -r; dx <= r; dx += 2) for (int dz = -r; dz <= r; dz += 2) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                BlockPos column = from.offset(dx, 0, dz);
                if (!level.hasChunkAt(column)) continue;
                BlockPos feet = topOpenCell(level, column);
                Entrance entrance = feet == null ? null : entranceAt(level, feet);
                if (entrance != null) return entrance;
            }
        }
        return null;
    }

    /**
     * The same on the one ring {@code r} blocks off, every {@code step} blocks along it, each column from its own surface: that far off, the
     * height he stands at is the inside of a hill or a cave under it. The one nearest his own height, and none farther than {@link #SURFACE_SCAN_DOWN}
     * from it: up a cliff or down one there is seldom a way.
     */
    static Entrance entranceOnRing(ServerLevel level, BlockPos from, int r, int step) {
        Entrance best = null;
        int off = SURFACE_SCAN_DOWN + 1;
        for (int dx = -r; dx <= r; dx += step) for (int dz = -r; dz <= r; dz += step) {
            if (Math.max(Math.abs(dx), Math.abs(dz)) != r || !level.hasChunkAt(from.offset(dx, 0, dz))) continue;
            BlockPos feet = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, from.offset(dx, 0, dz));
            int height = Math.abs(feet.getY() - from.getY());
            Entrance entrance = height >= off || !deepGround(level, feet) ? null : entranceAt(level, feet);
            if (entrance != null) { best = entrance; off = height; }
        }
        return best;
    }

    public record Entrance(BlockPos feet, Direction direction) { }

    /**
     * Nothing but air and what he digs this deep under the spot. Far off only such ground is worth the walk: the coat of grass of a wooded
     * badlands lies on terracotta, and the stairs ended at their second step.
     */
    private static boolean deepGround(ServerLevel level, BlockPos feet) {
        for (int down = 1; down <= GROUND_DEPTH; down++) {
            BlockState state = level.getBlockState(feet.below(down));
            if (!state.isAir() && !CompanionOre.tunnelable(state)) return false;
        }
        return true;
    }

    /** The first open cell with something under it, looking down from a few blocks above the column's given height. */
    private static BlockPos topOpenCell(ServerLevel level, BlockPos column) {
        for (int y = column.getY() + SURFACE_SCAN_UP; y > column.getY() - SURFACE_SCAN_DOWN; y--) {
            BlockPos feet = new BlockPos(column.getX(), y, column.getZ());
            if (level.isOutsideBuildHeight(feet.below()) || !level.hasChunkAt(feet)) return null;
            if (!open(level, feet.below())) return open(level, feet) ? feet : null;
        }
        return null;
    }

    private static Entrance entranceAt(ServerLevel level, BlockPos feet) {
        if (!groundSolid(level, feet) || !columnOpen(level, feet) || !stepOut(level, feet) || nearBuilding(level, feet) || waterNear(level, feet)) return null;
        for (Direction d : Direction.Plane.HORIZONTAL) if (directionFree(level, feet, d)) return new Entrance(feet, d);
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
    static boolean builtAround(ServerLevel level, BlockPos feet, Set<BlockPos> his) {
        for (BlockPos cell : List.of(feet, feet.above())) {
            if (!his.contains(cell) && built(level, cell)) return true;
            for (Direction side : Direction.values()) if (!his.contains(cell.relative(side)) && built(level, cell.relative(side))) return true;
        }
        return false;
    }

    /**
     * Tells of a cell whether a block of a player's making (see {@link #built}) lies within {@code reach} blocks of it (a box, the diagonals too). The blocks
     * are looked for once, round the cells from {@code min} to {@code max}, and the test is then a look through the few found (none in open nature).
     * The timber of a mineshaft inside a piece of one is nobody's (ticket 186: it shut every staircase up beside an abandoned mine), unless it is
     * {@code ownWork} of the companion, or the mod knows a player set it there or has a home there; it is still not cut, nor a cell right against it
     * ({@link #classify}). Where timber is let be, the cells a player filled himself (a plug of dirt or stone) are told as his too: nothing else shields them.
     */
    static Predicate<BlockPos> nearBuilt(ServerLevel level, BlockPos min, BlockPos max, int reach, Predicate<BlockPos> ownWork) { return nearBuilt(level, min, max, reach, ownWork, Set.of()); }

    /** The same with {@code his} benches left out: they are nobody's building. */
    static Predicate<BlockPos> nearBuilt(ServerLevel level, BlockPos min, BlockPos max, int reach, Predicate<BlockPos> ownWork, Set<BlockPos> his) {
        List<BlockPos> found = new ArrayList<>(), timber = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(min.offset(-reach, -reach, -reach), max.offset(reach, reach, reach))) {
            if (level.hasChunkAt(pos) && built(level, pos) && !his.contains(pos)) (mineshaftMade(level.getBlockState(pos)) ? timber : found).add(pos.immutable());
        }
        Predicate<BlockPos> filled = cell -> false;
        if (!timber.isEmpty()) {
            List<BoundingBox> pieces = mineshaftPieces(level, timber);
            CompanionPlayerBuilds builds = CompanionPlayerBuilds.get(level.getServer());
            Predicate<BlockPos> placed = builds.anyonesPlaced(level), theirs = ownWork.or(placed).or(builds.anyonesSites(level));
            for (BlockPos block : timber) {
                if (theirs.test(block) || pieces.stream().noneMatch(piece -> piece.isInside(block))) found.add(block);
                else filled = cell -> placed.test(cell) && !level.getBlockState(cell).isAir();
            }
        }
        return filled.or(cell -> found.stream().anyMatch(block -> Math.abs(block.getX() - cell.getX()) <= reach && Math.abs(block.getY() - cell.getY()) <= reach && Math.abs(block.getZ() - cell.getZ()) <= reach));
    }

    /** What {@link #built} counts that the game itself puts into a mineshaft: its planks and fences (the badlands' are dark oak) and the cave spiders' spawner. */
    static boolean mineshaftMade(BlockState state) {
        return state.is(Blocks.OAK_PLANKS) || state.is(Blocks.OAK_FENCE) || state.is(Blocks.DARK_OAK_PLANKS) || state.is(Blocks.DARK_OAK_FENCE) || state.is(Blocks.SPAWNER);
    }

    /** Whether a mineshaft reaches the chunk of this cell: known from the chunk itself, whether or not the chunk that keeps its pieces is loaded. */
    static boolean mineshaftReaches(ServerLevel level, BlockPos pos) {
        var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        return chunk != null && chunk.getAllReferences().entrySet().stream()
                .anyMatch(refs -> !refs.getValue().isEmpty() && registry.wrapAsHolder(refs.getKey()).is(StructureTags.MINESHAFT));
    }

    /**
     * The boxes of the pieces of every mineshaft that reaches the chunks of these blocks, asked once a chunk, each one block deeper than the piece: the game
     * lays the floor planks of a corridor or a crossing under its box. Nothing is loaded for it.
     */
    private static List<BoundingBox> mineshaftPieces(ServerLevel level, List<BlockPos> blocks) {
        var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        List<BoundingBox> pieces = new ArrayList<>();
        for (ChunkPos at : blocks.stream().map(ChunkPos::new).distinct().toList()) {
            var chunk = level.getChunkSource().getChunkNow(at.x, at.z);
            if (chunk == null) continue;
            chunk.getAllReferences().forEach((structure, starts) -> {
                if (!registry.wrapAsHolder(structure).is(StructureTags.MINESHAFT)) return;
                for (long ref : starts) {
                    // ponytail: the pieces are kept in the start's chunk (up to 5 chunks off); while it is not loaded the timber stays a house, as before the fix.
                    var home = level.getChunkSource().getChunkNow(ChunkPos.getX(ref), ChunkPos.getZ(ref));
                    var start = home == null ? null : home.getStartForStructure(structure);
                    if (start == null || !start.isValid()) continue;
                    for (var piece : start.getPieces()) {
                        BoundingBox box = piece.getBoundingBox();
                        pieces.add(new BoundingBox(box.minX(), box.minY() - 1, box.minZ(), box.maxX(), box.maxY(), box.maxZ()));
                    }
                }
            });
        }
        return pieces;
    }

    private static boolean builtBeside(ServerLevel level, BlockPos cell, Set<BlockPos> his) {
        for (Direction side : Direction.values()) if (!his.contains(cell.relative(side)) && built(level, cell.relative(side))) return true;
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
        if (avoid.forbidden().contains(cell)) return Hazard.blocked("forbidden");
        if (avoid.shunned().test(cell)) return Hazard.blocked("shunned");
        if (avoid.benches().contains(cell)) return Hazard.blocked("his_bench");
        if (!level.hasChunkAt(cell) || !level.getWorldBorder().isWithinBounds(cell) || level.isOutsideBuildHeight(cell)) return Hazard.blocked("outside");
        BlockPos liquid = null;
        for (BlockPos pos : around(cell)) {
            if (!level.hasChunkAt(pos)) return Hazard.blocked("outside");
            if (level.getFluidState(pos).isEmpty() || avoid.waded().contains(pos)) continue;
            if (!sealable(level, stand, pos)) {
                if (pos.equals(laid)) continue;
                return Hazard.blocked("liquid");
            }
            if (liquid == null) liquid = pos;
        }
        BlockState state = level.getBlockState(cell);
        // Leaves a player set (persistent ones) are his building, not a tree's: never cut.
        if (state.is(BlockTags.LEAVES) && state.hasProperty(net.minecraft.world.level.block.LeavesBlock.PERSISTENT) && state.getValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT)) return Hazard.blocked("placed_leaves");
        boolean mine = own.contains(cell);
        if (!open(level, cell) && !mine && !CompanionOre.tunnelable(state) && !state.is(BlockTags.LEAVES)) return Hazard.blocked("not_rock");
        if (level.getBlockEntity(cell) != null) return Hazard.blocked("block_entity");
        if (!mine && builtBeside(level, cell, avoid.benches())) return Hazard.blocked("built_beside");
        BlockPos above = cell.above();
        if (level.hasChunkAt(above) && level.getBlockState(above).getBlock() instanceof FallingBlock) return Hazard.blocked("falling_above");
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
            if (!level.hasChunkAt(under)) return Hazard.blocked("outside");
            BlockState state = level.getBlockState(under);
            if (state.isFaceSturdy(level, under, Direction.UP)) continue;
            return under.equals(laid) && (state.isAir() || state.canBeReplaced() || !state.getFluidState().isEmpty()) && !overChasm(level, under) ? Hazard.floor(under) : Hazard.blocked("floor");
        }
        return Hazard.OK;
    }

    /**
     * Open cells under a floor to lay beyond which it is a bridge over a chasm: a fall from the step past them takes three quarters of his
     * health, and sixteen cells is that depth.
     */
    static final int CHASM = 16;

    /**
     * A floor to lay over a chasm is no step: one block wide, a slip off it is that fall. A hollow a fall into which he lives through is
     * still crossed.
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
