package dev.aicompanion.entity;

import dev.aicompanion.entity.CompanionExpeditionStairsUp.Result;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.FallingBlockEntity;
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
 * Stairs down to a place under the ground (the End's stronghold), dug by the steps of the diamond
 * mine ({@link CompanionExpeditionStep}: hazards looked at first, liquid sealed, a floor laid over a hole, three cells high, so the player walks
 * after him and back up). Straight on while the place can still be come back to, then back beside the first flight; round what is in the way,
 * level where no stair is fit, a step back out of a dead end. The way has a record of its own: the mine's is not touched.
 */
final class CompanionStairsDown {
    private record Move(BlockPos stand, Direction to, boolean down) { }

    private static final int MAX_STEPS = 256, MAX_BACK = 24, MAX_LOST = 8;
    /** What the walls of a stronghold are made of: he goes in through them, as a player does. */
    private static final Set<Block> MASONRY = Set.of(Blocks.STONE_BRICKS, Blocks.MOSSY_STONE_BRICKS, Blocks.CRACKED_STONE_BRICKS, Blocks.INFESTED_STONE_BRICKS,
            Blocks.INFESTED_MOSSY_STONE_BRICKS, Blocks.INFESTED_CRACKED_STONE_BRICKS, Blocks.STONE_BRICK_STAIRS, Blocks.STONE_BRICK_SLAB, Blocks.SMOOTH_STONE_SLAB, Blocks.COBBLESTONE);

    private final CompanionWork w;
    private final CompanionExpeditionDig dig;
    private final CompanionSpotPickaxe pickaxe;
    private final List<BoundingBox> rooms, ends;
    private final Predicate<BlockPos> theirs;
    private final CompanionMineSite site = new CompanionMineSite();
    private final List<BlockPos> stands = new ArrayList<>();
    private final Set<Move> refused = new HashSet<>();
    private final BlockPos goal;
    private Set<BlockPos> kept = Set.of();
    private Direction way;
    private CompanionExpeditionStep step;
    /** Sand over the next step, broken first, and the move it is over. */
    private BlockPos clearing;
    private Move cleared;
    /** Till when the next move waits for what was over the last one to come down. */
    private long settle;
    private int steps, back, lost;
    /** Why it stopped, short, for the player. */
    String why = "";

    /** {@code rooms}: the building he goes into, whose walls may be cut; {@code ends}: its rooms where the stairs may end. */
    CompanionStairsDown(CompanionWork w, ServerLevel level, BlockPos from, Direction way, BlockPos goal, List<BoundingBox> rooms, List<BoundingBox> ends) {
        this.w = w; this.goal = goal.immutable(); this.way = way; this.rooms = rooms; this.ends = ends;
        dig = new CompanionExpeditionDig(w);
        dig.ironForRock(CompanionExpeditionDig.SPARE_DURABILITY);
        pickaxe = new CompanionSpotPickaxe(w, dig);
        var builds = CompanionPlayerBuilds.get(level.getServer());
        theirs = builds.anyonesPlaced(level).or(builds.anyonesSites(level));
        site.start(from, way);
        stands.add(from.immutable());
    }

    /** He has something to dig rock with (a stone, diamond or netherite pickaxe, or an iron one with wear to spare), or a stone one to be made of what he carries. */
    static boolean canDig(CompanionWork w) {
        var hands = new CompanionExpeditionDig(w);
        hands.ironForRock(CompanionExpeditionDig.SPARE_DURABILITY);
        return hands.hasTool(Blocks.STONE.defaultBlockState()) || CompanionExpeditionSupply.craftableAway(w) > 0;
    }

    /** What to tell the player after NO_TOOL; empty when there is only nothing to dig with. */
    String noTool() { return pickaxe.why; }

    BlockPos foot() { return stands.getLast(); }

    /** Air of his own these stairs lay no floor over. */
    void keepOff(Set<BlockPos> air) { kept = air; }

    /** Blocks broken so far, and whether nothing of the step under way is still shut. */
    int broken() { return dig.broken; }

    boolean open(ServerLevel level) { return step == null || step.cells().stream().allMatch(cell -> CompanionShaftPlan.open(level, cell)); }

    /** He is by the last step still, so the stairs can be gone on with after a break. */
    boolean stillBy() { return w.owner.blockPosition().distSqr(foot()) <= CompanionMineSite.NEAR_STAND; }

    /** Stopped for now: the pick is let go, the stairs stay as they are. */
    void pause() { step = null; clearing = null; pickaxe.pause(); dig.flush(); dig.reset(); dig.ironForRock(CompanionExpeditionDig.SPARE_DURABILITY); }

    Result tick(ServerLevel level) {
        if (pickaxe.busy(level)) return Result.WORKING;
        if (!pickaxe.why.isEmpty()) return Result.NO_TOOL;
        if (step == null) {
            if (level.getGameTime() < settle || !level.getEntitiesOfClass(FallingBlockEntity.class, w.owner.getBoundingBox().inflate(4, 8, 4)).isEmpty()) return Result.WORKING;
            BlockPos at = foot();
            if (arrived(level, at)) return Result.ARRIVED;
            if (steps >= MAX_STEPS) { why = "ступеней вышло слишком много"; return Result.STUCK; }
            if (clearing != null) return clear(level);
            step = next(level, at);
            if (step == null && clearing != null) return Result.WORKING;
            if (step == null) {
                if (stands.size() == 1 || ++back > MAX_BACK) { if (why.isEmpty()) why = "со всех сторон вода, лава или чужая постройка"; return Result.STUCK; }
                stands.removeLast();
                refuse(foot(), at);
                return Result.WORKING;
            }
        }
        switch (step.tick(level)) {
            case WORKING -> { }
            case DONE -> { stands.add(step.to); site.reached(step.to); way = step.turn; steps++; settle(level, step.to); step = null; }
            case NO_TOOL -> { step = null; dig.flush(); return lacking(); }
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

    /** The sand over the way comes out first, block by block: opened under, it would fill the step. */
    private Result clear(ServerLevel level) {
        if (CompanionDescentGround.lavaBehind(level, List.of(clearing))) { refused.add(cleared); clearing = null; return Result.WORKING; }
        if (!dig.reach(foot())) {
            if (dig.walkStuck()) { why = "не подойти к ступени"; refused.add(cleared); clearing = null; }
            return Result.WORKING;
        }
        switch (dig.dig(level, clearing)) {
            case WORKING -> { }
            case DONE, FULL -> { settle(level, clearing); clearing = null; }
            case NO_TOOL -> { clearing = null; return lacking(); }
            case NO_HAND, STUCK -> { why = "над ходом песок, а убрать его не вышло"; refused.add(cleared); clearing = null; }
        }
        return Result.WORKING;
    }

    private Result lacking() { return pickaxe.begin() ? Result.WORKING : Result.NO_TOOL; }

    /** A bench of his still standing is taken up before anything else, a wait for the player too. */
    boolean taking(ServerLevel level) { return pickaxe.taking(level); }

    /** Gravel begins to fall two ticks after what held it is gone. */
    private void settle(ServerLevel level, BlockPos about) {
        if (CompanionDescentGround.falling(level, about)) settle = level.getGameTime() + 5;
    }

    private void refuse(BlockPos from, BlockPos to) {
        for (Direction d : Direction.Plane.HORIZONTAL) if (from.relative(d).getX() == to.getX() && from.relative(d).getZ() == to.getZ()) refused.add(new Move(from, d, to.getY() < from.getY()));
    }

    /** On the floor of a room, inside its walls. */
    private boolean arrived(ServerLevel level, BlockPos at) {
        for (BoundingBox box : ends)
            if (at.getX() > box.minX() && at.getX() < box.maxX() && at.getZ() > box.minZ() && at.getZ() < box.maxZ() && at.getY() > box.minY() && at.getY() < box.maxY()
                    && !site.seals().contains(at.below()) && MASONRY.contains(level.getBlockState(at.below()).getBlock())) return true;
        return false;
    }

    /** The next step: down as long as the place is lower, the side it goes to chosen by {@link #cost}; a level one where no stair is fit or he is as low already. */
    private CompanionExpeditionStep next(ServerLevel level, BlockPos at) {
        site.benches = CompanionSpotPickaxe.benches(w);
        var avoid = site.avoid();
        for (boolean down : at.getY() > goal.getY() ? new boolean[]{true, false} : new boolean[]{false}) {
            List<Direction> sides = new ArrayList<>(Direction.Plane.HORIZONTAL.stream().toList());
            sides.sort(Comparator.comparingInt(d -> cost(at, d, down)));
            for (Direction d : sides) {
                BlockPos to = down ? CompanionShaftPlan.nextStand(at, d) : CompanionShaftPlan.landing(at, d);
                if (refused.contains(new Move(at, d, down)) || stands.contains(to) || kept.contains(to.below())) continue;
                List<BlockPos> cells = down ? CompanionShaftPlan.advanceCells(at, d) : CompanionShaftPlan.column(to);
                if (cells.stream().anyMatch(cell -> CompanionDescentGround.wet(level, cell)) || CompanionDescentGround.lavaBehind(level, cells)) continue;
                throughTheWall(level, cells);
                throughTheSand(level, cells);
                BlockPos loose = CompanionDescentGround.loose(w.owner, level, cells);
                if (loose != null && !theirs.test(loose)) { clearing = loose; cleared = new Move(at, d, down); return null; }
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

    /** The cells of a step in the walls of the building he goes to are his to open: the game's own bricks, none a player set there and none beside a player's block or a chest. */
    private void throughTheWall(ServerLevel level, List<BlockPos> cells) {
        for (BlockPos cell : cells) {
            if (rooms.stream().noneMatch(box -> box.inflatedBy(1).isInside(cell)) || !level.hasChunkAt(cell)) continue;
            var state = level.getBlockState(cell);
            if (!wall(level, cell) && (built(level, cell) || !CompanionShaftPlan.open(level, cell) && !CompanionOre.tunnelable(state))) continue;
            boolean apart = true;
            for (Direction side : Direction.values()) {
                BlockPos beside = cell.relative(side);
                apart &= level.hasChunkAt(beside) && (!built(level, beside) || wall(level, beside));
            }
            if (apart) site.sealed(cell);
        }
    }

    /** Sand, sandstone and their like are his to open on this way, but for what a player set and what stands by a building. */
    private void throughTheSand(ServerLevel level, List<BlockPos> cells) {
        for (BlockPos cell : cells) {
            if (!level.hasChunkAt(cell) || !CompanionDescentGround.soft(level.getBlockState(cell)) || theirs.test(cell)) continue;
            boolean apart = true;
            for (Direction side : Direction.values()) apart &= !built(level, cell.relative(side));
            if (apart) site.sealed(cell);
        }
    }

    /** A block of a player's making; a bench of his own is none. */
    private boolean built(ServerLevel level, BlockPos pos) { return CompanionShaftPlan.built(level, pos) && !site.benches.contains(pos); }

    private boolean wall(ServerLevel level, BlockPos pos) {
        return MASONRY.contains(level.getBlockState(pos).getBlock()) && rooms.stream().anyMatch(box -> box.isInside(pos)) && !theirs.test(pos);
    }
}
