package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * The one answer to «how does he get to this block and work it», asked by every place that chooses a target. The answer is a
 * way, not a yes: WALK a cell he can stand and work it from, ACROSS a walk farther than his own search (legs, CompanionTravel),
 * UP a column of his own soil with the steps it takes, BRIDGE a floor across a gap with the cells it takes, DOWN the block under
 * his feet (its drop rests in the hole he steps into), or NONE.
 *
 * The answer is geometry only — how far up, how far across, whether a stand cell exists, whether there is a gap — never what the
 * block is: a pumpkin, an obsidian block and a lapis block in the air are the same question, and so is every block of the game
 * (idea PATH7, #105: «для любой цели в мире, а не для отдельных предметов»). The material comes in order: what he carries, then
 * what he can dig about him. A way that cannot be made names its distance, never the first thing that comes to mind.
 */
public final class CompanionReach {
    /** How far from a block a cell he works it from may be: a player's own block reach, one rule for every way and pickup. */
    public static final double WORK_REACH = 4.5D;

    public enum Way { WALK, ACROSS, UP, BRIDGE, DOWN, WAIT, NONE }

    /** The way to the block and what it asks: for UP the least steps of soil, for BRIDGE the cells of floor, else why there is none. */
    public record How(Way way, int steps, int gap, String why) {
        public How(Way way, int steps) { this(way, steps, 0, ""); }
        public boolean yes() { return way != Way.NONE && way != Way.WAIT; }
        /** The search has not finished: the answer is not known yet, and that is no «no way» (the review, 409). */
        public boolean pending() { return way == Way.WAIT; }
        public boolean up() { return way == Way.UP; }
        public boolean bridge() { return way == Way.BRIDGE; }
        /** The shape of the way, as the decision line names it. */
        public String shape() {
            return switch (way) {
                case WALK, ACROSS -> "walk";
                case UP -> "column";
                case BRIDGE -> "bridge";
                case DOWN -> "step down";
                case WAIT -> "searching";
                case NONE -> "none";
            };
        }
    }

    /**
     * What the world about him really gives of an item: how many it yields by these ways, the blocks a way still asks, whether
     * the promise counts on water of his (obsidian cooled from lava or made of his own bucket), and whether the search that gave
     * it is still going on — a count of none while searching is not «there is none» (the review, 409).
     */
    public record Available(int count, int soil, boolean water, boolean pending, boolean more) {
        public Available(int count, int soil) { this(count, soil, false, false, false); }
        public Available(int count, int soil, boolean water) { this(count, soil, water, false, false); }
        public Available(int count, int soil, boolean water, boolean pending) { this(count, soil, water, pending, false); }
        public boolean some() { return count > 0; }
        /** The two answers together: the blocks themselves and the drops of other blocks. */
        public static Available sum(Available a, Available b) {
            if (a == null) return b;
            if (b == null) return a;
            return new Available(a.count() + b.count(), Math.max(a.soil(), b.soil()), a.water() || b.water(), a.pending() || b.pending(), a.more() || b.more());
        }
    }

    /** A floor across a gap: the bank he walks to, the cell he works the block from, and the cells of floor to lay between. */
    public record BridgePlan(BlockPos start, BlockPos end, List<BlockPos> cells) {
        public int length() { return cells.size(); }
    }

    private CompanionReach() { }

    /** The last decision line said for a companion: a way asked again every tick is one decision, not sixty lines. */
    private static final java.util.Map<UUID, String> SAID = java.util.Collections.synchronizedMap(
            new java.util.LinkedHashMap<UUID, String>(64, .75F, true) {
                @Override protected boolean removeEldestEntry(java.util.Map.Entry<UUID, String> eldest) { return size() > 64; }
            });

    /**
     * How he gets to this block and works it. {@code reach}: how close a stand cell must be; {@code forTheDrop}: the drop must
     * rest where he can pick it up from that cell; {@code allowDugSoil}: blocks he can dig about him count for a column or a
     * bridge; {@code maxSteps}: the most steps a column may take (a leaf crown keeps its short one).
     *
     * Every way is a walk: the stand cells, the foot of a column and the bank of a floor are cells he must reach from where he is
     * now. A search that is still running answers «searching», never «no way» (the review, 409).
     */
    public static How how(CompanionEntity c, ServerLevel level, BlockPos block, double reach, boolean forTheDrop, boolean allowDugSoil, int maxSteps) {
        if (!level.hasChunkAt(block) || level.getBlockState(block).isAir()) return new How(Way.NONE, 0, 0, "no block");
        BlockPos feet = c.blockPosition();
        // The block under his feet is worked from where he stands: its drop rests in the hole and he steps down into it.
        if (block.equals(feet.below()) && CompanionMiningNavigation.visible(c, c.getEyePosition(), block)
                && (!forTheDrop || CompanionMiningNavigation.dropCollectable(level, block, feet))) return new How(Way.DOWN, 0);
        // On the bed of the water he works it from the water over it, as the swimmer stands at the surface (CompanionSwimming):
        // the dry stand cells of standCells are no use there, and a block below him is no way up. Every water cell up to the
        // surface is asked, not only the one over the block: he swims down to a plant under two blocks of water from the surface,
        // and the cell over it alone is no way there (the review, 409).
        boolean wet = !level.getFluidState(block).isEmpty() || !level.getFluidState(block.above()).isEmpty();
        Set<BlockPos> stands = new HashSet<>();
        if (wet) {
            for (int dy = 1; dy <= 11; dy++) {
                BlockPos cell = block.above(dy);
                if (!level.getFluidState(cell).is(FluidTags.WATER)) break;
                if (CompanionMiningNavigation.pickupStand(c, cell)) stands.add(cell);
            }
        } else {
            // A block with a body is worked from a cell beside it, not from on top of it; a flower, a cane or a vine has no body
            // for the eye to rest on: it is worked from a cell the ray reaches it from (the picking's own rule, CompanionPicking).
            boolean solid = !level.getBlockState(block).getCollisionShape(level, block).isEmpty();
            if (solid) {
                stands.addAll(CompanionMiningNavigation.standCells(c, block, reach, false, true));
                // A stand cell the drop is taken from: a cell of a stair's own top or a ledge counts the same as the ground (the
                // owner's staircase, 25.11: the block was taken from the step, never built up to beside it).
                // The drop is taken where it lies beside the stand, or walked to where it rests after the block is broken: a
                // player does not refuse a block four blocks away for the drop being a step farther (the owner, 28.11).
                if (forTheDrop) stands.removeIf(stand -> !CompanionMiningNavigation.dropCollectable(level, block, stand)
                        && !CompanionMiningNavigation.dropWalkable(level, block));
            } else {
                for (int dy = -2; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                    BlockPos cell = block.offset(dx, dy, dz);
                    if (!CompanionMiningNavigation.standable(c, cell) || level.getBlockState(cell).is(net.minecraft.world.level.block.Blocks.COBWEB)) continue;
                    Vec3 eye = Vec3.atBottomCenterOf(cell).add(0, c.getEyeHeight(), 0);
                    if (level.clip(new ClipContext(eye, block.getCenter(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, c)).getType()
                            == HitResult.Type.MISS) stands.add(cell);
                }
            }
        }
        if (stands.contains(feet)) {
            // He already stands in a cell that reaches it: no search is needed to know that he is there.
            return new How(block.distSqr(feet) > (double) c.getSearchRadius() * c.getSearchRadius() ? Way.ACROSS : Way.WALK, 0);
        }
        if (!stands.isEmpty() && (!(c.getNavigation() instanceof CompanionNavigation nav) || !nav.canSearch())) {
            // A navigation that cannot search now has not refused the stands: the walk may still be there.
            return new How(block.distSqr(feet) > (double) c.getSearchRadius() * c.getSearchRadius() ? Way.ACROSS : Way.WALK, 0);
        }
        if (wet && !stands.isEmpty()) {
            // On the bed of the water the water cells over it are the way itself: he swims to the surface and dives, so there is
            // no walk search to ask — a plant under the water is no «вижу, но не достать» over the column that is not there.
            return new How(block.distSqr(feet) > (double) c.getSearchRadius() * c.getSearchRadius() ? Way.ACROSS : Way.WALK, 0);
        }
        if (!wet && !stands.isEmpty()) {
            // A cell beside the block is a way only if he can walk to it from where he is now: a camera sealed in bedrock has
            // stands beside the pumpkin outside, but no path to any of them. A search that is still running is not an answer.
            for (int asked = 0; asked < STAND_TRIES && !stands.isEmpty(); asked++) {
                boolean[] searching = {false};
                BlockPos stand = walked(c, stands, searching);
                if (searching[0]) return new How(Way.WAIT, 0, 0, "searching");
                if (stand == null) break;
                // The drop is taken where the walk really comes to, not from a cell beside the block he never reaches: a pumpkin
                // over a shaft of four has stands at its rim and no way to the drop at its bottom (the review, 409). A block in
                // water is no such question: its drop floats up to the swimmer (the drop rules are the dry land's).
                if (forTheDrop && !wet && !CompanionMiningNavigation.dropCollectable(level, block, stand)
                        && !CompanionMiningNavigation.dropWalkable(c, block, stand)) { stands.remove(stand); continue; }
                // A block farther than his own search is a walk in legs, not a lost one (CompanionTravel).
                return new How(block.distSqr(feet) > (double) c.getSearchRadius() * c.getSearchRadius() ? Way.ACROSS : Way.WALK, 0);
            }
        }
        // No stand cell reaches it: a column of his own soil, or a floor laid across the gap between him and it.
        How up = up(c, level, block, forTheDrop, allowDugSoil, maxSteps);
        if (up.pending() || up.yes()) return up;
        How bridge = bridgeHow(c, level, block, reach, forTheDrop, maxSteps, allowDugSoil);
        if (bridge.pending() || bridge.yes()) return bridge;
        // No way: the distance is the honest reason, never the first thing that comes to mind.
        int rise = block.getY() - feet.getY();
        double across = Math.hypot(block.getX() + .5D - c.getX(), block.getZ() + .5D - c.getZ());
        return new How(Way.NONE, 0, 0, "up " + rise + ", across " + Math.round(across * 10) / 10D + (up.why().isEmpty() ? "" : ", " + up.why()));
    }

    /** Stand cells asked after the drop was refused at the one the walk came to: each answer is a whole search. */
    private static final int STAND_TRIES = 3;
    /** Feet of a column asked of the walk in one answer: each answer is a whole search. */
    /** Banks of a floor asked of the walk: a bank no walk reaches is no bank, and the floor is asked again without it. */
    private static final int BANK_TRIES = 3;

    /**
     * The cell he walks to among these, or null. {@code searching[0]} says the answer is not known yet — this tick's cells went
     * elsewhere, the wide search is still going on, or nothing was searched at all — which is no «no way» (the review, 409).
     */
    private static BlockPos walked(CompanionEntity c, Set<BlockPos> cells, boolean[] searching) {
        if (cells.isEmpty()) return null;
        if (cells.contains(c.blockPosition())) return c.blockPosition();
        // The one route's own answer: the short search, then the wide one, which tells «busy» and «not searched» from «no route» —
        // a detour of fifty blocks at a radius of sixteen is the wide one's business, and the picking asks it the same way
        // (the review, 409).
        CompanionRoute.Reach reach = c.work.route.cells(cells, 0);
        if (reach.busy() || CompanionRoute.NOT_SEARCHED.equals(reach.reason())) { searching[0] = true; return null; }
        if (!reach.found() || reach.path() == null || reach.path().getEndNode() == null) return null;
        return reach.path().getEndNode().asBlockPos();
    }

    /**
     * Whether the block's drop rests at or above the foot the column returns to and within one cell of it: he passes that
     * cell on the way down the column (or stands at it on the ground), so a pumpkin high over his own ground is no loss —
     * and a drop below the foot (the bottom of a shaft of four) still is no walk.
     */
    private static boolean dropAtFoot(ServerLevel level, BlockPos block, BlockPos foot) {
        // The drop may fall many blocks over his own ground: dropRest's six-block walk limit is no limit for a column.
        BlockPos cell = block;
        for (int fall = 0; fall < 130; fall++) {
            BlockPos under = cell.below();
            if (!level.hasChunkAt(under) || CompanionLava.at(level, under) || CompanionLava.at(level, cell) && fall > 0) return false;
            if (!level.getBlockState(under).getCollisionShape(level, under).isEmpty())
                return cell.getY() >= foot.getY()
                        && Math.abs(cell.getX() - foot.getX()) <= 1 && Math.abs(cell.getZ() - foot.getZ()) <= 1;
            cell = under;
        }
        return false;
    }

    /**
     * A column of his own soil to a block no stand cell reaches, or why there is none. Geometry is not enough: the foot is a cell
     * he must walk to (a camera sealed in bedrock has ground feet beside the pumpkin outside and no walk to them), the block must
     * be seen from the top of the column (no column reaches through a wall), and the drop of a block over lava falls into it —
     * no column brings it back (the review, 409). The block's distance from where he stands now is no reason to refuse it (a
     * pumpkin eight to the side is reached from the foot under it, as a player builds up; the pillar's own walk budget bounds it).
     */
    private static How up(CompanionEntity c, ServerLevel level, BlockPos block, boolean forTheDrop, boolean allowDugSoil, int maxSteps) {
        // The way up is the player's switch («Строить себе путь»): off, no column is raised.
        if (!c.buildWay()) return new How(Way.NONE, 0, 0, "switch off");
        int rise = block.getY() - c.blockPosition().getY();
        if (rise < 2 || rise > c.temporaryPillar.waySpan()) return new How(Way.NONE, 0, 0, "rise " + rise);
        int limit = Math.clamp(maxSteps, 1, c.temporaryPillar.waySpan());
        int carried = c.temporaryPillar.soilCarried();
        boolean dig = allowDugSoil && soilAbout(c, level);
        // The feet the climb itself would plan from, each with the steps it asks: the answer is no promise the climb cannot keep.
        java.util.Map<BlockPos, Integer> feet = c.temporaryPillar.feetFor(block, limit);
        if (feet.isEmpty()) return new How(Way.NONE, 0, 0, "no column he can walk to");
        int least = feet.values().stream().mapToInt(Integer::intValue).min().orElse(0);
        feet.entrySet().removeIf(foot -> foot.getValue() > carried && !dig);
        if (feet.isEmpty()) return new How(Way.NONE, 0, 0, "short " + (least - carried) + " blocks");
        // One search for every foot with soil enough: the nearest he can walk to wins, and a ledge of short feet with no path
        // no longer hides the ground feet behind it (the review, 409).
        Set<BlockPos> candidates = new HashSet<>(feet.keySet());
        while (!candidates.isEmpty()) {
            boolean[] searching = {false};
            BlockPos foot = walked(c, candidates, searching);
            if (searching[0]) return new How(Way.WAIT, 0, 0, "searching");
            if (foot == null) break;
            int steps = feet.getOrDefault(foot, 0);
            BlockPos top = foot.above(steps);
            // The block is worked from the top of the column and seen from there: a column beside a wall reaches nothing through it.
            // Its drop is taken from the top where it rests near, from the foot he comes back down to, or at a cell on the way
            // down that very column: a pumpkin high over his own ground is no drop into a shaft (the review, 408), and a
            // pumpkin over a shaft of four is still refused.
            boolean footDrop = CompanionMiningNavigation.dropCollectable(level, block, foot)
                    || CompanionMiningNavigation.dropWalkable(c, block, foot) || dropAtFoot(level, block, foot);
            if (steps > 0 && CompanionMiningNavigation.visible(c, Vec3.atBottomCenterOf(top).add(0, c.getEyeHeight(), 0), block)
                    && (!forTheDrop || CompanionMiningNavigation.dropCollectable(level, block, top)
                        || CompanionMiningNavigation.dropWalkable(c, block, top)
                        || footDrop))
                return new How(Way.UP, steps);
            candidates.remove(foot);
        }
        return new How(Way.NONE, 0, 0, "no column he can walk to");
    }

    /**
     * A floor across the gap whose bank he can walk to: the floor is no floor from a bank no walk comes to, and the floor is asked
     * again without it for another cell beside the block or the other side of the gap (the review, 409: a camera sealed in bedrock
     * was promised a bridge to the pumpkin outside).
     */
    private static How bridgeHow(CompanionEntity c, ServerLevel level, BlockPos block, double reach, boolean forTheDrop, int maxSteps, boolean allowDugSoil) {
        Set<BlockPos> refused = new HashSet<>();
        for (int asked = 0; asked < BANK_TRIES; asked++) {
            BridgePlan plan = bridge(c, level, block, reach, forTheDrop, maxSteps, allowDugSoil, bank -> !refused.contains(bank));
            if (plan == null || plan.length() == 0) return new How(Way.NONE, 0, 0, "no floor across");
            boolean[] searching = {false};
            if (walked(c, Set.of(plan.start()), searching) != null) return new How(Way.BRIDGE, 0, plan.length(), "");
            if (searching[0]) return new How(Way.WAIT, 0, 0, "searching");
            refused.add(plan.start());
        }
        return new How(Way.NONE, 0, 0, "no bank he can walk to");
    }

    /**
     * A floor across the gap between a bank he can walk to and a cell he can work this block from: the cells of air under the
     * walking line, and the bank behind them. Geometry only: how far across, whether the cells are free, whether the material
     * is his. Null when no line is there. With a say over which bank is taken: a bank no walk reaches is no bank for the floor
     * (the owner, 2.12: «не дошёл до берега» over a gap of two, its bank on a frame's top edge no walk climbs to), so the caller
     * may ask the floor again without it and take another cell beside the block or the other side of the gap.
     */
    public static BridgePlan bridge(CompanionEntity c, ServerLevel level, BlockPos block, double reach, boolean forTheDrop, int maxGap,
                                    boolean allowDugSoil, java.util.function.Predicate<BlockPos> bankOk) {
        return bridge(c, level, block, reach, end -> {
            if (!airForBody(c, level, end)) return false;
            Vec3 eye = Vec3.atBottomCenterOf(end).add(0, c.getEyeHeight(), 0);
            if (!CompanionMiningNavigation.visible(c, eye, block)) return false;
            return !forTheDrop || CompanionMiningNavigation.dropCollectable(level, block, end);
        }, maxGap, allowDugSoil, bankOk);
    }

    /**
     * A floor across the gap to a cell a drop is taken from (PATH7, #105: the same way, for a drop beyond a gap): the cells
     * whose body touches the drop, the bank he walks to, and the cells of floor to lay between them. Null when no line is there.
     */
    public static BridgePlan bridgeToCell(CompanionEntity c, ServerLevel level, BlockPos cell) {
        return bridgeToCell(c, level, cell, bank -> true);
    }

    /** The same, with a say over which bank is taken: a bank no walk comes to is no bank for a drop's floor either. */
    public static BridgePlan bridgeToCell(CompanionEntity c, ServerLevel level, BlockPos cell, java.util.function.Predicate<BlockPos> bankOk) {
        BridgePlan plan = bridge(c, level, cell, WORK_REACH, end -> airForBody(c, level, end)
                && CompanionMiningNavigation.pickupStand(c, end)
                && CompanionMiningNavigation.touchesCell(c, Vec3.atBottomCenterOf(end), cell), c.temporaryPillar.waySpan(), false, bankOk);
        // A floor with no cell to lay is no floor for a drop: the floor under the walk already stands, so the walk should have
        // come to it — and the walk did not, which is why the drop is being floored to at all. Null, not an empty plan: the
        // pickup must give the drop up at once, never walk at a bank across the gap for a floor it has nothing to lay.
        return plan != null && plan.length() > 0 ? plan : null;
    }

    private static BridgePlan bridge(CompanionEntity c, ServerLevel level, BlockPos block, double reach, java.util.function.Predicate<BlockPos> endOk,
                                     int maxGap, boolean allowDugSoil, java.util.function.Predicate<BlockPos> bankOk) {
        if (!c.buildWay()) return null;
        int limit = Math.clamp(maxGap, 1, c.temporaryPillar.waySpan());
        int material = bridgeBlocks(c);
        boolean dig = allowDugSoil && soilAbout(c, level);
        BlockPos feet = c.blockPosition();
        // The cells he can take it from, nearest him first: air for a body, in reach, and the drop collectable there.
        List<BlockPos> ends = new ArrayList<>();
        for (int dy = -1; dy <= 1; dy++) for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
            if (dx * dx + dz * dz > 9) continue;
            BlockPos end = block.offset(dx, dy, dz);
            if (Vec3.atBottomCenterOf(end).distanceToSqr(block.getCenter()) > reach * reach) continue;
            if (!endOk.test(end)) continue;
            ends.add(end.immutable());
        }
        ends.sort(java.util.Comparator.comparingDouble(end -> end.distSqr(c.blockPosition())));
        // A bank whose floor to the end asks no cell is a bank on the far side of the gap, not on his: the floor already stands
        // under the walk from it, so it is no floor from him. Kept only as the last answer (a walk over a floor already there).
        BridgePlan fallback = null;
        double fallbackWalk = Double.MAX_VALUE;
        for (BlockPos end : ends) {
            BridgePlan best = null;
            double bestWalk = Double.MAX_VALUE;
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                for (int back = 1; back <= limit + 1; back++) {
                    int gap = back - 1;
                    if (gap > limit) break;
                    BlockPos start = end.relative(dir, back);
                    // The bank is on his own side of the far cell: a bank farther from him than the cell he works the block from
                    // lies across the gap, and a floor laid from it would run backwards from the far end (the owner, 2.12: the
                    // cells came down on the far island, as if he built from a distance).
                    if (start.distSqr(feet) >= end.distSqr(feet)) continue;
                    // The bank: the first cell he can stand in on the way from the far cell to him — the edge of the gap on his
                    // side — and one he can walk to (a body fits on a frame's top edge too, and no walk climbs there).
                    if (!CompanionMiningNavigation.standable(c, start) || !bankOk.test(start)) continue;
                    List<BlockPos> cells = new ArrayList<>();
                    boolean free = true;
                    // From the bank to the far cell, in the order a player lays it: the cell of floor in front of him, then the
                    // next, each walked onto before the next is set down. The cell he works the block from stands on a floor of
                    // its own too (a bridge that ends over the gap drops him into it).
                    for (int step = gap; step >= 0; step--) {
                        BlockPos cell = end.relative(dir, step);
                        if (!airForBody(c, level, cell)) { free = false; break; }
                        BlockPos floor = cell.below();
                        BlockState floorState = level.getBlockState(floor);
                        if (!floorState.getCollisionShape(level, floor).isEmpty()) continue;   // a ledge or his own floor: nothing to lay
                        if (!level.getFluidState(floor).isEmpty()) { free = false; break; }
                        cells.add(floor.immutable());
                    }
                    if (!free) continue;
                    if (cells.isEmpty()) {
                        // Nothing to lay between this bank and the far cell: the bank stands on the far side of the gap, so keep
                        // walking back to the edge of the gap on his own side.
                        if (fallback == null || start.distSqr(feet) < fallbackWalk) {
                            fallback = new BridgePlan(start.immutable(), end, List.of());
                            fallbackWalk = start.distSqr(feet);
                        }
                        continue;
                    }
                    // A floor already there (a ledge, his own bridge from before) asks no material: only what he still lacks does.
                    if (cells.size() > material && !dig) continue;
                    if (best == null || start.distSqr(feet) < bestWalk) {
                        best = new BridgePlan(start.immutable(), end, List.copyOf(cells));
                        bestWalk = start.distSqr(feet);
                    }
                    // The first bank on this line that lays a floor is the edge of the gap; every farther one lies behind it, its
                    // own floor solid.
                    break;
                }
            }
            if (best != null) return best;
        }
        return fallback;
    }

    /** How many cells of floor he carries: any full block item in the bag or hands is a cell of a bridge. */
    public static int bridgeBlocks(CompanionEntity c) {
        int count = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) {
            ItemStack stack = c.getItem(slot);
            if (placeable(stack)) count += stack.getCount();
        }
        if (placeable(c.getMainHandItem())) count += c.getMainHandItem().getCount();
        if (placeable(c.getOffhandItem())) count += c.getOffhandItem().getCount();
        return count;
    }

    /**
     * Whether this stack is a block that can be set down as a cell of floor. A cell of floor is a full block: he walks onto it and
     * stands level with the cell above it, and a body on a fence, a gate, a slab or a chest stands part of a block higher — the
     * walk onto the next cell would never read him as standing there (the owner's bag, 3.12: a fence gate among his blocks).
     */
    public static boolean placeable(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof BlockItem item
                && item.getBlock().defaultBlockState().isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
    }

    /** The material for a bridge in his hand: the first full block of the hands or the bag. */
    static ItemStack bridgeMaterial(CompanionEntity c) {
        if (placeable(c.getMainHandItem())) return c.getMainHandItem();
        if (placeable(c.getOffhandItem())) return c.getOffhandItem();
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (placeable(c.getItem(slot))) return c.getItem(slot);
        return ItemStack.EMPTY;
    }

    /** Air for a body at this cell: nothing solid there or over it, no fluid, inside the border and the loaded world. */
    private static boolean airForBody(CompanionEntity c, ServerLevel level, BlockPos cell) {
        return level.hasChunkAt(cell) && level.hasChunkAt(cell.above()) && level.getWorldBorder().isWithinBounds(cell)
                && level.getFluidState(cell).isEmpty() && level.getFluidState(cell.above()).isEmpty()
                && level.getBlockState(cell).getCollisionShape(level, cell).isEmpty()
                && level.getBlockState(cell.above()).getCollisionShape(level, cell.above()).isEmpty()
                && level.noCollision(c, new AABB(cell.getX() + .2, cell.getY(), cell.getZ() + .2,
                        cell.getX() + .8, cell.getY() + c.getBbHeight(), cell.getZ() + .8));
    }

    /** «5 блоков вверх и 3 вбок»: the geometry of a block, as a refusal names it. */
    public static String distance(CompanionEntity c, BlockPos block) {
        BlockPos feet = c.blockPosition();
        int rise = block.getY() - feet.getY();
        double across = Math.hypot(block.getX() + .5D - c.getX(), block.getZ() + .5D - c.getZ());
        String vertical = rise > 0 ? CompanionWorkItems.blocks(rise) + " вверх" : rise < 0 ? CompanionWorkItems.blocks(-rise) + " вниз" : "на моей высоте";
        return vertical + (across < .6D ? "" : " и " + Math.round(across) + " вбок");
    }

    /** One line per decision, in the game log as well as the journal: the block, where it is, how far up and across, the answer, the shape, and why not. */
    public static void decision(CompanionEntity c, BlockPos block, How how) {
        if (!(c.level() instanceof ServerLevel level) || !level.hasChunkAt(block)) return;
        BlockPos feet = c.blockPosition();
        double across = Math.hypot(block.getX() + .5D - c.getX(), block.getZ() + .5D - c.getZ());
        String answer = how.way().name().toLowerCase(Locale.ROOT);
        // A way asked again every tick is one decision, not sixty lines: said again only when it changes.
        String line = block.toShortString() + "|" + answer + "|" + how.steps() + "|" + how.gap() + "|" + how.why();
        if (line.equals(SAID.get(c.getUUID()))) return;
        SAID.put(c.getUUID(), line);
        int rise = block.getY() - feet.getY();
        String id = BuiltInRegistries.BLOCK.getKey(level.getBlockState(block).getBlock()).toString();
        String text = block.toShortString() + " «" + id + "»: " + (rise >= 0 ? "+" + rise : String.valueOf(rise)) + " вверх/"
                + Math.round(across * 10) / 10D + " вбок → " + answer + " (" + how.shape() + ")"
                + (how.steps() > 0 ? ", " + how.steps() + " шагов земли" : how.gap() > 0 ? ", " + how.gap() + " клеток пола" : "")
                + (how.why().isEmpty() ? "" : "; почему: " + how.why());
        dev.aicompanion.CompanionDiagnostics.say(c.diagnosticTrace(), "way_decision", text, "entity", c.getUUID(),
                "block", block.toShortString(), "id", id,
                "rise", rise, "across", Math.round(across * 100) / 100D,
                "answer", answer, "shape", how.shape(),
                "steps", how.steps(), "gap", how.gap(), "why", how.why());
    }

    /**
     * Whether a block of soil stands within the dig's reach, where he may take it: the material for a column or a bridge (the
     * dig's own rule, the site of a building and all, CompanionDigGoal).
     */
    static boolean soilAbout(CompanionEntity c, ServerLevel level) {
        BlockPos origin = c.blockPosition();
        for (BlockPos pos : CompanionLogSearch.find(level, origin, 12, BlockTags.DIRT)) {
            if (!c.leashAllows(pos) || !CompanionGround.SOIL.matches(level.getBlockState(pos))) continue;
            if (pos.getY() < origin.getY() - 1 || pos.getY() > origin.getY() + 5 || pos.distSqr(origin) > 12 * 12) continue;
            if (!CompanionGround.SOIL.safeCell(level, pos, c) || !exposed(level, pos)) continue;
            return true;
        }
        return false;
    }

    /** A face of the block open to the air: the dig takes only a block he can come at from a stand. */
    private static boolean exposed(ServerLevel level, BlockPos pos) {
        for (Direction side : Direction.values()) {
            BlockPos beside = pos.relative(side);
            if (level.hasChunkAt(beside) && level.getBlockState(beside).getCollisionShape(level, beside).isEmpty()) return true;
        }
        return false;
    }
}
