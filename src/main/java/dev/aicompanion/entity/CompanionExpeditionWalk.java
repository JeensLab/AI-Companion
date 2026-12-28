package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * A list of his own cells walked one by one on the move control: a tunnel or a staircase he dug is a corridor with a known
 * floor, not terrain for a path search (a search stops within two blocks of its goal, which left him short of a cell three
 * blocks down his own tunnel).
 */
final class CompanionExpeditionWalk {
    enum Result { WORKING, DONE, STUCK, NO_BLOCK }

    /** How far (squared) from the cell he is to reach he counts as led off the walk. */
    private static final double LOST = 16;
    /** How much nearer the cell after the one ahead he stands than that one lies from it, when a blow has thrown him past the cell ahead. */
    private static final double PAST = .5;
    /** The distance between the boxes of his body along the way to the next cell, and how far they are drawn in so that a floor or a wall he stands against is not a block in the way. */
    private static final double OPEN_STRIDE = .25, SETTLED = .001;
    /** The highest cell above his feet that a jump of his reaches, as in {@code CompanionMoves}. */
    private static final double JUMP = 1.125;

    private final CompanionExpeditionDig dig;
    private List<BlockPos> cells = List.of();
    private int index;
    /** Cells with no floor are not skipped but given one, from the cell before. */
    private boolean bridging;
    private CompanionExpeditionFloor laying;

    /** Water or lava beside the cells is sealed while walking, as before a swing; at most this many blocks per walk. */
    private static final int MAX_SEALS = 12;

    private CompanionWork sealing;
    private int sealed;

    CompanionExpeditionWalk(CompanionExpeditionDig dig) { this.dig = dig; }

    /** The walk seals liquid that has flowed into his own tunnel, from the bag, before it goes on. */
    CompanionExpeditionWalk sealingLiquid(CompanionWork w) {
        sealing = w;
        return this;
    }

    /** Blocks set against liquid so far: a counter the stall watchdog sees move. */
    int sealed() { return sealed; }

    void set(List<BlockPos> path, int start) {
        cells = path;
        index = start;
    }

    /** The cells of a tunnel off the stairs' foot, from the foot out to its end or from its end back to the foot; the walk starts at the cell nearest to {@code here}. */
    void inTunnel(BlockPos foot, CompanionMineSite.Tunnel tunnel, boolean outward, BlockPos here) {
        List<BlockPos> path = new ArrayList<>(tunnel.length() + 1);
        for (int k = 0; k <= tunnel.length(); k++) path.add(foot.relative(tunnel.direction(), outward ? k : tunnel.length() - k));
        int start = CompanionExpeditionRecord.nearest(path, here, Double.POSITIVE_INFINITY);
        set(path, outward ? Math.max(1, start) : start);
    }

    boolean done() { return index >= cells.size(); }

    /**
     * A blow has thrown him past the cell ahead, toward the one after it: the walk goes on from that one, not back to the cell ahead, when he can walk on from where he stands
     * to it, with room for his body and ground under him all the way (over a hole the guard of {@link CompanionExpeditionLedge} would hold him at the edge). Task 155: the zombies at the entrance of a mine begun again in a cave threw him off it toward the old stairs, and he stepped back to it under their blows until he died.
     */
    void past(CompanionEntity owner) {
        // Thrown up by the blow he is above a wall one block high: whether the way is open is seen from the floor he lands on.
        if (index + 1 >= cells.size() || !owner.onGround() && !owner.isInWater()) return;
        BlockPos ahead = cells.get(index), next = cells.get(index + 1);
        Vec3 foot = Vec3.atBottomCenterOf(next);
        if (owner.position().distanceTo(foot) < Math.sqrt(ahead.distSqr(next)) - PAST && open(owner, foot) && CompanionExpeditionLedge.held(owner, foot)) index++;
    }

    /**
     * His body, not his eyes, goes from where he stands to {@code foot} without touching a block: a wall between him and the next cell leaves the cell ahead the way on.
     * It goes the way his move control takes him over one step: for a cell above him up first (a jump) and then across at that height, for a cell below him across at
     * his height and then down; a rise he cannot jump is no way. Neither is a wall on the level: the push does not jump for a cell at his height, and the way over it
     * ({@link CompanionExpeditionApproach}) is looked for only after a second of pushing, under the blows. Boxes of his body along each leg.
     */
    private static boolean open(CompanionEntity owner, Vec3 foot) {
        Vec3 from = owner.position();
        if (foot.y - from.y > JUMP) return false;
        double level = Math.max(from.y, foot.y);
        Vec3 lifted = new Vec3(from.x, level, from.z), across = new Vec3(foot.x, level, foot.z);
        return free(owner, from, lifted) && free(owner, lifted, across) && free(owner, across, foot);
    }

    /** His body moved from {@code a} to {@code b} in a straight line touches no block higher than he steps over (a carpet, a slab), boxes a quarter block apart (his body is .6 wide). */
    private static boolean free(CompanionEntity owner, Vec3 a, Vec3 b) {
        Vec3 way = b.subtract(a);
        int boxes = (int) Math.ceil(way.length() / OPEN_STRIDE);
        AABB body = owner.getBoundingBox(), start = body.setMinY(body.minY + owner.maxUpStep()).move(a.subtract(owner.position()));
        for (int k = 1; k <= boxes; k++) {
            if (owner.level().getBlockCollisions(owner, start.move(way.scale((double) k / boxes)).deflate(SETTLED)).iterator().hasNext()) return false;
        }
        return true;
    }

    int index() { return index; }

    /** Which cell he is walking to, for the journal. */
    String heading() { return done() ? "end" : index + "/" + cells.size() + " " + cells.get(index).toShortString(); }

    void bridging(boolean on) {
        bridging = on;
        laying = null;
    }

    Result tick() {
        if (done()) return Result.DONE;
        ledBack();
        if (sealLiquid()) return Result.WORKING;
        // A cell with nothing firm under it cannot be entered, and his record can hold one whose floor is gone: the walk goes on past it, never leaving out the last.
        if (bridging) {
            Result floor = lay(cells.get(index));
            if (floor != null) return floor;
        } else while (index < cells.size() - 1 && !dig.floored(cells.get(index))) index++;
        if (dig.takingUpOnHisWay(cells.get(index))) return Result.WORKING;
        if (dig.reach(cells.get(index))) index++;
        else if (dig.walkStuck()) {
            dig.diagnoseStuck(cells.get(index), index, cells.size());
            return Result.STUCK;
        }
        return done() ? Result.DONE : Result.WORKING;
    }

    /** A creeper or a fight may have led him off the cells: the walk goes on from the one nearest to him, not from the one it left, which can be a long push away. */
    private void ledBack() {
        // A target past cells with no floor lies further than LOST while he still stands by the cells before it, back to the last one with a floor: that
        // is the gap to bridge, not a push off the walk. Run t7-d3/come (24.11): a creeper took the floor of four steps, the walk set the fifth as its
        // target and was led back to his own cell the tick after, for 6000 ticks.
        for (int i = index; i >= 0; i--) {
            if (dig.distSqr(cells.get(i)) <= LOST) return;
            if (i < index && dig.floored(cells.get(i))) break;
        }
        for (int i = 0; i < cells.size(); i++) if (dig.distSqr(cells.get(i)) < dig.distSqr(cells.get(index))) index = i;
    }

    /** True for the tick a block is set against liquid beside the next cell or where he stands; a liquid he cannot reach or seal is left to the walk and the stall watchdog. */
    private boolean sealLiquid() {
        if (sealing == null || sealed >= MAX_SEALS || !(sealing.owner.level() instanceof ServerLevel level)) return false;
        BlockPos liquid = liquidBeside(level, sealing.owner.blockPosition(), cells.get(index));
        if (liquid == null || !CompanionSeal.plug(sealing.owner, liquid).placed()) return false;
        sealing.mine.sealed(liquid);
        sealed++;
        return true;
    }

    /**
     * A source first, else flowing liquid, around the feet or the head of the cell ahead or of where he stands, outside the path itself (a block there would
     * shut it) and in reach: a spring in the wall is seen by its open face, as its centre lies behind the rock beside his head or feet.
     */
    private BlockPos liquidBeside(ServerLevel level, BlockPos here, BlockPos ahead) {
        BlockPos flowing = null;
        for (BlockPos base : new BlockPos[] {ahead, ahead.above(), here, here.above()}) {
            for (Direction side : Direction.values()) {
                BlockPos pos = base.relative(side);
                if (!level.hasChunkAt(pos) || level.getFluidState(pos).isEmpty() || onPath(pos) || pos.equals(here) || pos.equals(here.above())) continue;
                if (!CompanionSeal.inReach(sealing.owner, pos)) continue;
                if (level.getFluidState(pos).isSource()) return pos;
                if (flowing == null) flowing = pos;
            }
        }
        return flowing;
    }

    /** The foot or the head of a cell of the walk or of any tunnel he dug: a block set there would shut a way he walks next (the walk from the foot to a new tunnel passes the mouths of the old ones). */
    private boolean onPath(BlockPos pos) { return cells.contains(pos) || cells.contains(pos.below()) || sealing.mine.inTunnel(pos); }

    /** Null once the cell has a floor; the floor goes down a block at a time. */
    private Result lay(BlockPos cell) {
        if (dig.floored(cell)) { laying = null; return null; }
        if (laying == null) laying = new CompanionExpeditionFloor(cell.below());
        return switch (dig.lay(laying)) {
            case LAID -> { laying = null; yield null; }
            case NO_BLOCK -> Result.NO_BLOCK;
            case FAILED -> Result.STUCK;
            case WORKING, PLACED -> Result.WORKING;
        };
    }

    void clear() {
        set(List.of(), 0);
        sealed = 0;
        bridging(false);
    }
}
