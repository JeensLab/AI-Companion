package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Stairs down to a place under the ground (the End's stronghold, the player at the bottom of his own well), dug by the steps of the diamond
 * mine ({@link CompanionExpeditionStep}: hazards looked at first, liquid sealed, a floor laid over a hole, three cells high, so the player walks
 * after him and back up). Straight on while the place can still be come back to, then back beside the first flight; round what is in the way,
 * level where no stair is fit, a step back out of a dead end. The way has a record of its own: the mine's is not touched.
 */
final class CompanionStairsDown {
    enum Result { WORKING, ARRIVED, STUCK, NO_TOOL }

    private record Move(BlockPos stand, Direction to, boolean down) { }

    private static final int MAX_STEPS = 256, MAX_BACK = 24, MAX_LOST = 8;
    /** What the walls of a stronghold are made of: he goes in through them, as a player does. */
    private static final Set<Block> MASONRY = Set.of(Blocks.STONE_BRICKS, Blocks.MOSSY_STONE_BRICKS, Blocks.CRACKED_STONE_BRICKS, Blocks.INFESTED_STONE_BRICKS,
            Blocks.INFESTED_MOSSY_STONE_BRICKS, Blocks.INFESTED_CRACKED_STONE_BRICKS, Blocks.STONE_BRICK_STAIRS, Blocks.STONE_BRICK_SLAB, Blocks.SMOOTH_STONE_SLAB, Blocks.COBBLESTONE);

    private final CompanionWork w;
    private final CompanionExpeditionDig dig;
    private final List<BoundingBox> rooms, ends;
    /** The place is a player: the column over him is his way out, nothing is dug or laid in it. */
    private final boolean toPlayer;
    private final Predicate<BlockPos> theirs;
    private final CompanionMineSite site = new CompanionMineSite();
    private final List<BlockPos> stands = new ArrayList<>();
    private final Set<Move> refused = new HashSet<>();
    private BlockPos goal;
    private Direction way;
    private CompanionExpeditionStep step;
    private int steps, back, lost;
    /** Why it stopped, short, for the player. */
    String why = "";

    /** {@code rooms}: the building he goes into, whose walls may be cut, none for a player; {@code ends}: its rooms where the stairs may end. */
    CompanionStairsDown(CompanionWork w, ServerLevel level, BlockPos from, Direction way, BlockPos goal, List<BoundingBox> rooms, List<BoundingBox> ends) {
        this.w = w; this.goal = goal.immutable(); this.way = way; this.rooms = rooms; this.ends = ends; toPlayer = rooms.isEmpty();
        dig = new CompanionExpeditionDig(w);
        dig.ironForRock(CompanionExpeditionDig.SPARE_DURABILITY);
        var builds = CompanionPlayerBuilds.get(level.getServer());
        theirs = builds.anyonesPlaced(level).or(builds.anyonesSites(level));
        site.start(from, way);
        stands.add(from.immutable());
    }

    /** He has something to dig rock with: a stone, diamond or netherite pickaxe, or an iron one with wear to spare. */
    static boolean canDig(CompanionWork w) {
        var hands = new CompanionExpeditionDig(w);
        hands.ironForRock(CompanionExpeditionDig.SPARE_DURABILITY);
        return hands.hasTool(Blocks.STONE.defaultBlockState());
    }

    /** The place moved (the player digs on). */
    void aim(BlockPos to) { goal = to.immutable(); }

    BlockPos foot() { return stands.getLast(); }

    /** He is by the last step still, so the stairs can be gone on with after a break. */
    boolean stillBy() { return w.owner.blockPosition().distSqr(foot()) <= CompanionMineSite.NEAR_STAND; }

    /** Stopped for now: the pick is let go, the stairs stay as they are. */
    void pause() { step = null; dig.flush(); dig.reset(); dig.ironForRock(CompanionExpeditionDig.SPARE_DURABILITY); }

    Result tick(ServerLevel level) {
        if (step == null) {
            BlockPos at = foot();
            if (arrived(level, at)) return Result.ARRIVED;
            if (steps >= MAX_STEPS) { why = "ступеней вышло слишком много"; return Result.STUCK; }
            step = next(level, at);
            if (step == null) {
                if (stands.size() == 1 || ++back > MAX_BACK) { if (why.isEmpty()) why = "со всех сторон вода, лава или чужая постройка"; return Result.STUCK; }
                stands.removeLast();
                refuse(foot(), at);
                return Result.WORKING;
            }
        }
        switch (step.tick(level)) {
            case WORKING -> { }
            case DONE -> { stands.add(step.to); site.reached(step.to); way = step.turn; steps++; step = null; }
            case NO_TOOL -> { step = null; dig.flush(); return Result.NO_TOOL; }
            case FULL -> { why = "сумка полна"; refuse(step.from, step.to); step = null; }
            case BLOCKED -> {
                why = step.why;
                BlockPos here = step.lost ? CompanionExpeditionRecord.standingCell(level, w.owner) : foot();
                if (step.lost && ++lost > MAX_LOST) return Result.STUCK;
                // Knocked off the stairs (a fight, a slip): on from where he stands.
                if (here.equals(foot())) refuse(step.from, step.to);
                else { stands.add(here); site.reached(here); }
                step = null;
                dig.flush();
                dig.forget();
            }
        }
        return Result.WORKING;
    }

    private void refuse(BlockPos from, BlockPos to) {
        for (Direction d : Direction.Plane.HORIZONTAL) if (from.relative(d).getX() == to.getX() && from.relative(d).getZ() == to.getZ()) refused.add(new Move(from, d, to.getY() < from.getY()));
    }

    /** On the floor of a room, inside its walls; to a player the caller looks for a walk himself and stops the stairs. */
    private boolean arrived(ServerLevel level, BlockPos at) {
        if (toPlayer) return at.distManhattan(goal) <= 1;
        for (BoundingBox box : ends)
            if (at.getX() > box.minX() && at.getX() < box.maxX() && at.getZ() > box.minZ() && at.getZ() < box.maxZ() && at.getY() > box.minY() && at.getY() < box.maxY()
                    && !site.seals().contains(at.below()) && MASONRY.contains(level.getBlockState(at.below()).getBlock())) return true;
        return false;
    }

    /** The next step: down as long as the place is lower, the side it goes to chosen by {@link #cost}; a level one where no stair is fit or he is as low already. */
    private CompanionExpeditionStep next(ServerLevel level, BlockPos at) {
        var avoid = site.avoid();
        for (boolean down : at.getY() > goal.getY() ? new boolean[]{true, false} : new boolean[]{false}) {
            List<Direction> sides = new ArrayList<>(Direction.Plane.HORIZONTAL.stream().toList());
            sides.sort(Comparator.comparingInt(d -> cost(at, d, down)));
            for (Direction d : sides) {
                BlockPos to = down ? CompanionShaftPlan.nextStand(at, d) : CompanionShaftPlan.landing(at, d);
                if (refused.contains(new Move(at, d, down)) || stands.contains(to) || shaft(to)) continue;
                List<BlockPos> cells = down ? CompanionShaftPlan.advanceCells(at, d) : CompanionShaftPlan.column(to);
                throughTheWall(level, cells);
                var hazard = CompanionShaftPlan.assess(level, at, cells, List.of(to.below()), site.seals(), avoid, true);
                if (hazard.kind() == CompanionShaftPlan.Kind.BLOCKED) continue;
                return (down ? CompanionExpeditionStep.stair(w, dig, at, d) : CompanionExpeditionStep.landing(w, dig, at, d)).of(site);
            }
        }
        return null;
    }

    /** Straight on while the way back to the place is no longer than what is left to go down; then to the side that comes nearer, a turn before straight on. */
    private int cost(BlockPos at, Direction d, boolean down) {
        BlockPos to = at.relative(d);
        int left = Math.abs(to.getX() - goal.getX()) + Math.abs(to.getZ() - goal.getZ()), depth = at.getY() - 1 - goal.getY();
        if (down && d == way && left <= depth) return -1;
        return 2 * left + (d == way ? 1 : 0);
    }

    private boolean shaft(BlockPos to) {
        return toPlayer && to.getY() > goal.getY() + 1 && Math.abs(to.getX() - goal.getX()) <= 1 && Math.abs(to.getZ() - goal.getZ()) <= 1;
    }

    /** The cells of a step in the walls of the building he goes to are his to open: the game's own bricks, none a player set there and none beside a player's block or a chest. */
    private void throughTheWall(ServerLevel level, List<BlockPos> cells) {
        for (BlockPos cell : cells) {
            if (rooms.stream().noneMatch(box -> box.inflatedBy(1).isInside(cell)) || !level.hasChunkAt(cell)) continue;
            var state = level.getBlockState(cell);
            if (!wall(level, cell) && (CompanionShaftPlan.built(level, cell) || !CompanionShaftPlan.open(level, cell) && !CompanionOre.tunnelable(state))) continue;
            boolean apart = true;
            for (Direction side : Direction.values()) apart &= !CompanionShaftPlan.built(level, cell.relative(side)) || wall(level, cell.relative(side));
            if (apart) site.sealed(cell);
        }
    }

    private boolean wall(ServerLevel level, BlockPos pos) {
        return MASONRY.contains(level.getBlockState(pos).getBlock()) && rooms.stream().anyMatch(box -> box.isInside(pos)) && !theirs.test(pos);
    }
}
