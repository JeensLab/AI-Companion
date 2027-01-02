package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;

final class CompanionMiningNavigation {
    private CompanionMiningNavigation() { }

    /** The cell to search to for this goal (see {@link CompanionNavigation#search(BlockPos, int)}), or null if its chunk is not loaded. */
    static Set<BlockPos> goalCells(net.minecraft.world.level.Level level, BlockPos pos) {
        net.minecraft.world.level.chunk.LevelChunk chunk = level.getChunkSource().getChunkNow(net.minecraft.core.SectionPos.blockToSectionCoord(pos.getX()), net.minecraft.core.SectionPos.blockToSectionCoord(pos.getZ()));
        if (chunk == null) return null;
        if (chunk.getBlockState(pos).isAir()) {
            BlockPos below = pos.below();
            while (below.getY() > level.getMinBuildHeight() && chunk.getBlockState(below).isAir()) below = below.below();
            if (below.getY() > level.getMinBuildHeight()) return Set.of(below.above());
            while (below.getY() < level.getMaxBuildHeight() && chunk.getBlockState(below).isAir()) below = below.above();
            pos = below;
        }
        if (!chunk.getBlockState(pos).isSolid()) return Set.of(pos);
        BlockPos above = pos.above();
        while (above.getY() < level.getMaxBuildHeight() && chunk.getBlockState(above).isSolid()) above = above.above();
        return Set.of(above);
    }

    static boolean supportsLivingEntity(CompanionEntity owner, BlockPos pos) {
        return !owner.level().getEntities((net.minecraft.world.entity.Entity)null,
                new AABB(pos.above()).inflate(.05, .1, .05), entity -> entity instanceof net.minecraft.world.entity.LivingEntity && entity.isAlive()).isEmpty();
    }

    static boolean visible(CompanionEntity owner, Vec3 eye, BlockPos block) {
        if (!(owner.level() instanceof ServerLevel level)) return false;
        double x = Math.clamp(eye.x, block.getX() + .01, block.getX() + .99);
        double y = Math.clamp(eye.y, block.getY() + .01, block.getY() + .99);
        double z = Math.clamp(eye.z, block.getZ() + .01, block.getZ() + .99);
        // The middle of the block's own shape: a layer of snow or a carpet is lower than its cell, and the middle of the cell
        // lies over it, so a ray aimed there passes above the block and sees nothing of it.
        var state = level.getBlockState(block);
        var shape = state.getCollisionShape(level, block);
        ClipContext.Block ray = ClipContext.Block.COLLIDER;
        // A sample order's block may be a flower or a torch, no collider at all: it is seen by its outline.
        if (shape.isEmpty() && owner.work.sample != null) {
            shape = state.getShape(level, block);
            ray = ClipContext.Block.OUTLINE;
        }
        Vec3 middle = block.getCenter();
        if (!shape.isEmpty()) {
            var box = shape.bounds();
            middle = new Vec3(block.getX() + (box.minX + box.maxX) / 2, block.getY() + (box.minY + box.maxY) / 2, block.getZ() + (box.minZ + box.maxZ) / 2);
        }
        // The points a player really aims at: the cell's middle, the shape's middle, the point of the cell nearest the eye, and
        // the shape's own corners. A block sitting on a column — the gold ore of a portal's corner on the obsidian under it — has
        // its middle behind that column's edge from below, while its upper corner is in plain sight; aiming only at the middle
        // refused such a block as unseen (the owner's two portals, 30.11).
        var points = new java.util.ArrayList<Vec3>(java.util.List.of(block.getCenter(), middle, new Vec3(x, y, z), new Vec3(x, block.getY() + .5, z)));
        var bounds = shape.isEmpty() ? new net.minecraft.world.phys.AABB(0, 0, 0, 1, 1, 1) : shape.bounds();

        // A block resting on a column — the gold ore of a portal's corner on the obsidian under it — has its middle behind
        // that column's edge from below while the shape's own upper corners are in plain sight: aim there too. Only for such a
        // block, seen from below: a leaf crown is seen through its gaps but swung at from a stand, and aiming at its corners
        // would have him swing from lower and then raise a column for the drop.
        BlockPos under = block.below();
        BlockState below = level.getBlockState(under);
        if (eye.y < block.getY() && !below.isAir() && below.isCollisionShapeFullBlock(level, under)) {
            // The middle of the top face too: that is where a player aims at a block resting on a column, and the ray there
            // passes clear above the column's edge.
            points.add(new Vec3(block.getX() + .5, block.getY() + bounds.maxY - .01, block.getZ() + .5));
            points.add(new Vec3(block.getX() + bounds.minX + .01, block.getY() + bounds.maxY - .01, block.getZ() + bounds.minZ + .01));
            points.add(new Vec3(block.getX() + bounds.maxX - .01, block.getY() + bounds.maxY - .01, block.getZ() + bounds.maxZ - .01));
        }
        for (Vec3 point : points) {
            var hit = level.clip(new ClipContext(eye, point, ray, ClipContext.Fluid.NONE, owner));
            if (hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(block)) return true;
        }
        return false;
    }

    static BlockPos obstructingLeaves(CompanionEntity owner, BlockPos block) {
        var level = owner.level();
        var hit = level.clip(new ClipContext(owner.getEyePosition(), block.getCenter(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
        return hit.getType() == HitResult.Type.BLOCK && level.hasChunkAt(hit.getBlockPos())
                && level.getBlockState(hit.getBlockPos()).is(BlockTags.LEAVES) ? hit.getBlockPos().immutable() : null;
    }

    /**
     * Where the drop of this block comes to rest once it is mined: its own cell if solid ground is under it, else as far as it
     * falls (six blocks at most, through water too: it floats and is swum to). Null when it falls into lava or down a shaft.
     */
    static BlockPos dropRest(net.minecraft.world.level.Level level, BlockPos block) {
        BlockPos cell = block;
        for (int fall = 0; fall < 6; fall++) {
            BlockPos under = cell.below();
            if (!level.hasChunkAt(under) || CompanionLava.at(level, under) || CompanionLava.at(level, cell) && fall > 0) return null;
            if (!level.getBlockState(under).getCollisionShape(level, under).isEmpty()) return cell;
            cell = under;
        }
        return null;
    }

    /**
     * Whether the drop of this block rests where a body can walk to it: on a floor, with room to stand in its cell, no lava
     * or water there. A player takes a block from a stand up to his own reach away and walks to the drop after it; the drop
     * need not lie beside the very stand the block was broken from (the owner, 28.11: gold in a portal's corner, four blocks
     * from the only cell he could stand in, is broken and the drop picked up from the ground).
     *
     * The rest is geometry only: that the walk really comes to it from the stand is {@link #dropWalkable(CompanionEntity, BlockPos, BlockPos)}'s
     * question — a drop at the bottom of a shaft of four has a floor of its own and no step down into it.
     */
    static boolean dropWalkable(net.minecraft.world.level.Level level, BlockPos block) {
        BlockPos rest = dropRest(level, block);
        if (rest == null || CompanionLava.at(level, rest)) return false;
        if (!level.getFluidState(rest).isEmpty() || !level.getFluidState(rest.above()).isEmpty()) return false;
        for (BlockPos cell : new BlockPos[]{rest, rest.above()}) {
            if (cell.equals(block)) continue;
            if (!level.getBlockState(cell).getCollisionShape(level, cell).isEmpty()) return false;
        }
        return holds(level, rest.below());
    }

    /**
     * Whether the drop of this block is taken by walking from this stand to where it rests: the rest is a place of his at all
     * ({@link #dropWalkable(Level, BlockPos)}) and the walk comes to its cell, as if the block were already gone — a pumpkin over
     * a shaft of four drops to a bottom four below his feet, deeper than the drop a walk takes, and that is no walk to it
     * (the review, 409).
     */
    static boolean dropWalkable(CompanionEntity owner, BlockPos block, BlockPos stand) {
        if (!dropWalkable(owner.level(), block)) return false;
        BlockPos rest = dropRest(owner.level(), block);
        return rest != null && canWalkToDrop(owner, stand, Set.of(rest), block);
    }

    /**
     * Whether the drop of this block can be taken after breaking it from this stand: it rests beside or up to a jump over the
     * stand, or the stand walks to a cell where it is. A drop on a portal frame is seen from a cell two blocks off while its
     * pickup is a step to the frame's foot; a drop across a gap is no pickup from the near bank until a floor is laid.
     */
    static boolean dropTaken(CompanionEntity owner, BlockPos block, BlockPos stand) { return dropTaken(owner, block, stand, null); }

    /** The ore route's own jump: a drop up to three above the stand, its column clear, as a player jumps for a portal's top corner. */
    static boolean dropTakenForOre(CompanionEntity owner, BlockPos block, BlockPos stand) { return dropTakenForOre(owner, block, stand, null); }

    /** The same for a group of stands of one ore, with one walk covering a component nobody can get to the drop from. */
    static boolean dropTakenForOre(CompanionEntity owner, BlockPos block, BlockPos stand, Set<BlockPos> dead) {
        return jumpCollectable(owner.level(), block, stand) || dropTaken(owner, block, stand, dead);
    }

    /**
     * The same for one block when its stands are tried together: a stand nobody can walk to the drop from is no answer for the
     * next stand, and the answer of the block and the stand is kept for a moment while a bridge is being laid.
     */
    private static boolean dropTaken(CompanionEntity owner, BlockPos block, BlockPos stand, Set<BlockPos> dead) {
        ServerLevel level = (ServerLevel) owner.level();
        long now = level.getGameTime();
        var work = owner.work;
        long changes = work.route.changes();
        if (work.dropAnswersAt == Long.MIN_VALUE || now - work.dropAnswersAt >= CompanionWork.DROP_ANSWER_TICKS || work.dropAnswersChanges != changes) {
            work.dropAnswers.clear(); work.dropAnswersAt = now; work.dropAnswersChanges = changes;
        }
        dropCalls++;
        var key = new CompanionWork.DropSpot(block.asLong(), stand.asLong());
        Boolean known = work.dropAnswers.get(key);
        if (known != null) return known;
        boolean answer = dead != null && dead.contains(stand) ? false : dropTakenNow(owner, level, block, stand, dead);
        work.dropAnswers.put(key, answer);
        return answer;
    }

    private static boolean dropTakenNow(CompanionEntity owner, ServerLevel level, BlockPos block, BlockPos stand, Set<BlockPos> dead) {
        if (dropCollectable(level, block, stand)) return true;
        if (!dropWalkable(level, block)) return false;
        BlockPos rest = dropRest(level, block);
        if (rest == null) return false;
        Set<BlockPos> spots = new HashSet<>();
        for (int dy = 0; dy <= 3; dy++) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            BlockPos spot = new BlockPos(rest.getX() + dx, rest.getY() - dy, rest.getZ() + dz);
            if ((spot.equals(stand) || spot.equals(block) || standable(owner, spot)) && dropCollectable(level, block, spot)) spots.add(spot);
        }
        return !spots.isEmpty() && canWalkToDrop(owner, stand, spots, block, dead);
    }

    /** A drop up to three over the feet with its column clear from the stand: the ore route's jump, as a player's for a portal corner. */
    private static boolean jumpCollectable(net.minecraft.world.level.Level level, BlockPos block, BlockPos stand) {
        BlockPos rest = dropRest(level, block);
        if (rest == null) return false;
        int dy = rest.getY() - stand.getY();
        if (dy < 0 || dy > 3 || Math.abs(rest.getX() - stand.getX()) > 1 || Math.abs(rest.getZ() - stand.getZ()) > 1) return false;
        for (int up = 1; up <= dy; up++) {
            BlockPos over = stand.above(up);
            if (!level.hasChunkAt(over) || !level.getBlockState(over).getCollisionShape(level, over).isEmpty()) return false;
        }
        return true;
    }

    /**
     * Like a player who mines for the drop (marathon 23.10: at the bottom of the ravine of game log 05cdd3a7 he mined twenty
     * stones from one spot and picked up none — they fell into crevices and shafts). From this stand the drop is touched where
     * it rests (a column aside, from his feet to two blocks over them), or it rests in a free cell beside him, level with his
     * feet or a step down, where he simply steps to take it.
     */
    static boolean dropCollectable(net.minecraft.world.level.Level level, BlockPos block, BlockPos stand) {
        // Ice cut over water: the drop floats up into the hole and is taken from the ice beside it (a frozen pond has nothing else).
        if (level.getBlockState(block).is(BlockTags.ICE) && level.getFluidState(block.below()).is(net.minecraft.tags.FluidTags.WATER))
            return Math.abs(block.getX() - stand.getX()) <= 1 && Math.abs(block.getZ() - stand.getZ()) <= 1 && stand.getY() == block.getY() + 1;
        BlockPos rest = dropRest(level, block);
        if (rest == null) return false;
        int dy = rest.getY() - stand.getY();
        if (Math.abs(rest.getX() - stand.getX()) > 1 || Math.abs(rest.getZ() - stand.getZ()) > 1) return false;
        // A drop up to two over the feet is taken from here; the jump of three is the ore route's own (a portal's top corner on
        // the frame, three above the ground), so a stone block on top of a roof is never chosen for a jump he cannot make.
        if (dy >= 0 && dy <= 2) return true;
        if (dy != -1) return false;
        // A step down into the cell the drop lies in: room for a body there once the block is gone, and for the head on the way
        // in (walking in at his own level and then dropping a block).
        for (BlockPos cell : new BlockPos[]{rest, rest.above(), rest.above(2)})
            if (!cell.equals(block) && !level.getBlockState(cell).getCollisionShape(level, cell).isEmpty()) return false;
        if (CompanionLava.at(level, rest)) return false;
        // Not into a pit under water: his head would be in it, and he stands nowhere with the head under water (game 30.10: an
        // iron in the floor of a pond was broken and its drop left in its hole).
        if (!level.getFluidState(rest.above()).isEmpty()) return false;
        // And out again: a step up to a side cell (not across a corner, the game walks no corner it cannot cut) with room for
        // the body there (marathon 23.10, «долина»: a stone mined across the corner a block below his feet lay in its own hole,
        // whose only side ways out had a block over the head; nobody got it). A stair's top or a slab is a floor to step out
        // onto as the ground is: the old full-face rule sent him up a column beside a staircase he could walk down (25.11).
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos out = rest.relative(side).above();
            if (out.below().equals(block) || !holds(level, out.below())) continue;
            if ((out.equals(block) || level.getBlockState(out).getCollisionShape(level, out).isEmpty())
                    && (out.above().equals(block) || level.getBlockState(out.above()).getCollisionShape(level, out.above()).isEmpty())) return true;
        }
        return false;
    }

    /** Whether this block is a floor a body can step onto: its collision top is its cell's own top or a step of it (a stair, a slab, a path). */
    private static boolean holds(net.minecraft.world.level.Level level, BlockPos pos) {
        var shape = level.getBlockState(pos).getCollisionShape(level, pos);
        return !shape.isEmpty() && shape.max(Direction.Axis.Y) > 0;
    }

    /**
     * Whether the hand swings this block from a body standing here: the swing's own gate, three and eight tenths from the feet
     * or the eye's reach ({@link CompanionReach#WORK_REACH}), as a player swings. The plans' 3.5 stand is no such gate: a gold
     * ore of a portal's corner three above the ground is 3.6 from the feet of the cell that sees it while the hand well reaches
     * it (the owner's two portals, 30.11: the corner was refused as «no stand cell» and swung at with reset every other tick).
     */
    static boolean swingReach(Vec3 eye, Vec3 feet, BlockPos block) {
        return feet.distanceToSqr(block.getCenter()) <= 3.8D * 3.8D
                || eye.distanceToSqr(block.getCenter()) <= CompanionReach.WORK_REACH * CompanionReach.WORK_REACH;
    }

    /**
     * Cells he can stand on and work the block from: within reach, with the block in sight (or behind leaves, if those may go).
     */
    static Set<BlockPos> standCells(CompanionEntity owner, BlockPos block, double reach, boolean chopLogs, boolean avoidStandingOnTarget) {
        ServerLevel level = (ServerLevel)owner.level();
        Set<BlockPos> feet = new HashSet<>();
        int span = Math.max(3, (int) Math.ceil(reach));
        // The sixth log is five cells above the feet but its centre is within four blocks of the eyes: a chop is measured from
        // the eyes, as a player chops, so the cell under it is asked too (TREE5, #384).
        int lowest = chopLogs ? -(span + 1) : -span;
        for (int dy = lowest; dy <= 1; dy++) for (int dx = -span; dx <= span; dx++) for (int dz = -span; dz <= span; dz++) {
            BlockPos pos = block.offset(dx, dy, dz);
            Vec3 foot = Vec3.atBottomCenterOf(pos);
            Vec3 eye = foot.add(0, owner.getEyeHeight(), 0);
            if ((chopLogs ? eye : foot).distanceToSqr(block.getCenter()) > reach * reach || !standable(owner, pos)) continue;
            // The hand's own swing gate: a cell beside the block at the very edge of its reach is no stand if the swing cannot touch it.
            if (!swingReach(eye, foot, block)) continue;
            if (avoidStandingOnTarget && new AABB(pos.getX() + .2, pos.getY(), pos.getZ() + .2,
                    pos.getX() + .8, pos.getY() + owner.getBbHeight(), pos.getZ() + .8).intersects(new AABB(block.above()).inflate(0, .1, 0))) continue;
            if (!visible(owner, eye, block)) {
                var hit = level.clip(new ClipContext(eye, block.getCenter(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
                if (!chopLogs || hit.getType() != HitResult.Type.BLOCK || !level.getBlockState(hit.getBlockPos()).is(BlockTags.LEAVES)) continue;
            }
            feet.add(pos);
        }
        return feet;
    }

    /**
     * A route down into a hole: a drop of two blocks or more on the way (walked down, not walked back up) and the end three or
     * more blocks below the start. A drop into a pit at his own level is no such hole: the way back is round it.
     */
    static boolean oneWay(Path path) {
        return path.getNodeCount() >= 2 && path.getNodePos(0).getY() - path.getEndNode().y >= 3 && drops(path, 0);
    }

    /** A drop of two blocks or more on what is left of the way, or off the edge he stands at to its next cell: walked down, not walked back up. */
    static boolean drops(CompanionEntity owner, Path path) {
        int next = path.getNextNodeIndex();
        return next < path.getNodeCount() && (owner.getBlockY() - path.getNodePos(next).getY() >= 2 || drops(path, next));
    }

    private static boolean drops(Path path, int from) {
        for (int index = from + 1; index < path.getNodeCount(); index++)
            if (path.getNodePos(index - 1).getY() - path.getNodePos(index).getY() >= 2) return true;
        return false;
    }

    /**
     * Whether a player standing at {@code from} walks back up to the height {@code toY} (a step up of one block at a time,
     * drops of up to three, through cells with room for a body), within a few thousand cells round him. The pit of game log
     * b65ec97a: down by a two-block drop, back up the slope on foot; the ravine of 05cdd3a7: down its ledges, no way back.
     */
    static boolean canWalkBackUp(CompanionEntity owner, BlockPos from, int toY) { return canWalkBackUp(owner, from, toY, null); }

    /** The same, as if the block {@code removed} were already mined (null: as the world is). */
    static boolean canWalkBackUp(CompanionEntity owner, BlockPos from, int toY, BlockPos removed) {
        return canWalkBackUp(owner, from, toY, removed, null);
    }

    /** An autonomous change needs a proven exit, including when the bounded search cannot establish the old one. */
    static boolean preservesAutonomousReturn(CompanionEntity owner, BlockPos removed) {
        if (!owner.autonomy().protectsReturn()) return true;
        // Own mining still needs the saved exit. A player's explicit preparation can start below an already inaccessible
        // old camp: preserve the climb that exists now, rather than making the first pickaxe impossible there.
        int surface = owner.autonomy().running() ? owner.autonomy().center().getY() : provenReturnHeight(owner);
        if (owner.getY() < surface - .5 && !canWalkBackUp(owner, owner.blockPosition(), surface, removed)) return false;
        // A plug over an old shaft can be mined safely from the surface, yet its drop makes pickup step into a one-way fall.
        // Check that landing too, before creating the physical item; being above the surface is not permission to open it.
        BlockPos landing = dropRest(owner.level(), removed);
        return landing != null && (landing.getY() >= owner.getBlockY() || canWalkBackUp(owner, landing, surface, removed));
    }

    /** A block he swings at whose going leaves him his way back: from where he stood, in the world as it was. */
    record ReturnKept(BlockPos removed, BlockPos feet, BlockPos center, boolean running, long changes, int exit) { }

    /**
     * {@link #preservesAutonomousReturn} at every tick of the swings at one block: found kept, it holds while he stands where he stood and no
     * block has changed, for a second at most (water flows without a word to the navigation). The blow that breaks the block asks anew.
     */
    static boolean keepsReturnWhileSwinging(CompanionEntity owner, BlockPos removed) { return keepsReturnWhileSwinging(owner, removed, null); }

    /** The same, and while he stands below {@code exit} (the step he went down to an ore from, or null) the climb back to it. */
    static boolean keepsReturnWhileSwinging(CompanionEntity owner, BlockPos removed, BlockPos exit) {
        var autonomy = owner.autonomy();
        int climb = exit != null && owner.getY() < exit.getY() - .5 ? exit.getY() : Integer.MIN_VALUE;
        if (!autonomy.protectsReturn() && climb == Integer.MIN_VALUE) return true;
        var asked = new ReturnKept(removed.immutable(), owner.blockPosition(), autonomy.center(), autonomy.running(), owner.work.route.changes(), climb);
        long now = owner.level().getGameTime();
        if (asked.equals(autonomy.returnKept) && now - autonomy.returnKeptAt < 20) return true;
        if (!preservesAutonomousReturn(owner, removed)
                || climb != Integer.MIN_VALUE && !canWalkBackUp(owner, owner.blockPosition(), climb, removed)) return false;
        autonomy.returnKept = asked; autonomy.returnKeptAt = now;
        return true;
    }

    /** Highest already proven climb, computed once per placement search. No route to an old summit must not ban a bench. */
    static int provenReturnHeight(CompanionEntity owner) {
        int low = owner.getBlockY();
        if (!owner.autonomy().protectsReturn()) return low;
        int high = Math.max(low, owner.autonomy().center().getY());
        while (low < high) {
            int middle = low + (high - low + 1) / 2;
            if (canWalkBackUp(owner, owner.blockPosition(), middle)) low = middle;
            else high = middle - 1;
        }
        return low;
    }

    static boolean preservesReturnOnPlacement(CompanionEntity owner, BlockPos placed, int returnHeight) {
        return owner.getY() >= returnHeight - .5 || canWalkBackUp(owner, owner.blockPosition(), returnHeight, null, placed);
    }

    /**
     * Whether a player standing at {@code from} walks to one of these cells: a step up of one at a time, drops of up to three,
     * through cells with room for a body, within a few thousand cells round him. A stair whose steps are two high is no way
     * up it (the owner, 18.11).
     */
    static boolean canWalkTo(CompanionEntity owner, BlockPos from, Set<BlockPos> cells) { return walksFrom(owner, from, cells::contains, null, null, false); }

    /**
     * Whether he walks from this stand to one of these cells as if the block {@code removed} were already mined: its own cell is a
     * cell he may then stand in, the drop's rest on the floor under it (the room and the floor of that cell are
     * {@link #dropWalkable(Level, BlockPos)}'s question). A drop four below his feet in a shaft of one is still no cell of the
     * walk: the drop of a walk is three blocks at most.
     */
    static boolean canWalkToDrop(CompanionEntity owner, BlockPos from, Set<BlockPos> cells, BlockPos removed) {
        return canWalkToDrop(owner, from, cells, removed, null);
    }

    /** The same with the cells a failed walk has already proven unable to get to the drop: tried no walk again. */
    static boolean canWalkToDrop(CompanionEntity owner, BlockPos from, Set<BlockPos> cells, BlockPos removed, Set<BlockPos> dead) {
        return walksFrom(owner, from, cells::contains, removed, null, true, dead);
    }

    private static boolean canWalkBackUp(CompanionEntity owner, BlockPos from, int toY, BlockPos removed, BlockPos filled) {
        return walksFrom(owner, from, at -> at.getY() >= toY, removed, filled, false);
    }

    /**
     * {@link #canWalkBackUp(CompanionEntity, BlockPos, int)} for many cells of one place: with no way up from this one, every cell the
     * walk came to is added to {@code dead}, having none either. Not when it was a limit of the look that ended the walk.
     */
    static boolean walksBackUp(CompanionEntity owner, BlockPos from, int toY, Set<BlockPos> dead) {
        return walksFrom(owner, from, at -> at.getY() >= toY, null, null, false, dead);
    }

    private static boolean walksFrom(CompanionEntity owner, BlockPos from, java.util.function.Predicate<BlockPos> goal, BlockPos removed, BlockPos filled,
                                     boolean enterRemoved) {
        return walksFrom(owner, from, goal, removed, filled, enterRemoved, null);
    }

    private static boolean walksFrom(CompanionEntity owner, BlockPos from, java.util.function.Predicate<BlockPos> goal, BlockPos removed, BlockPos filled,
                                     boolean enterRemoved, Set<BlockPos> dead) {
        if (goal.test(from)) return true;
        boolean cut = false;
        java.util.ArrayDeque<BlockPos> open = new java.util.ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        open.add(from.immutable()); seen.add(from.immutable());
        while (!open.isEmpty() && seen.size() < 3000) {
            BlockPos at = open.removeFirst();
            walkCells++;
            if (goal.test(at)) return true;
            for (Direction side : Direction.Plane.HORIZONTAL) for (int dy = 1; dy >= -3; dy--) {
                BlockPos next = at.relative(side).above(dy);
                if (Math.abs(next.getX() - from.getX()) > 24 || Math.abs(next.getZ() - from.getZ()) > 24) { cut = true; continue; }
                if (seen.contains(next) || dead != null && dead.contains(next)) continue;
                // Up a step needs the head room over the cell he steps from; down, the cells he passes on the way down.
                if (dy == 1 && (at.above(2).equals(filled) || solid(owner, at.above(2), removed))) continue;
                if (dy < 0) {
                    boolean clear = true;
                    for (int pass = 1; pass >= dy; pass--) if (at.relative(side).above(pass).equals(filled) || solid(owner, at.relative(side).above(pass), removed)) { clear = false; break; }
                    if (!clear) continue;
                }
                // A rejected transition (e.g. a low ceiling over this side) must not blacklist a cell that another side reaches.
                if (!next.below().equals(removed) && !next.equals(filled) && !next.above().equals(filled)
                        && (standable(owner, next) || enterRemoved && next.equals(removed))) { seen.add(next); open.addLast(next); break; }
            }
        }
        // The drop's walk remembers its failed region even at the boundary of 24 blocks; a climb search keeps its old rule.
        if (dead != null && (enterRemoved || !cut && open.isEmpty())) dead.addAll(seen);
        return false;
    }

    private static boolean solid(CompanionEntity owner, BlockPos pos, BlockPos removed) {
        return !pos.equals(removed) && !owner.level().getBlockState(pos).getCollisionShape(owner.level(), pos).isEmpty();
    }

    /** Walking length of a route; every block of climbing counts once more, like the effort of a jump. */
    static double length(CompanionEntity owner, Path path) {
        double length = 0;
        Vec3 at = owner.position();
        for (int index = 0; index < path.getNodeCount(); index++) {
            Vec3 next = Vec3.atBottomCenterOf(path.getNodePos(index));
            length += at.distanceTo(next) + Math.max(0, next.y - Math.floor(at.y));
            at = next;
        }
        return length;
    }

    /** The feet height of no stand at all: nothing holds a body in that cell. */
    private static final double NO_STAND = -Double.MAX_VALUE;

    /**
     * The height his feet stand at in this cell, or {@link #NO_STAND} when no body fits there. The game's own walk stands a body
     * on the collision top of what is under it (WalkNodeEvaluator.getFloorLevel), so a cell is a stand wherever a player walks:
     * on the ground, on a stair's top step, on a bottom slab, on a path or a farm bed, in a ladder's or a vine's own cell, and on
     * the half step a bottom slab, a carpet or a layer of snow makes inside its cell. A partial shape the walk must jump onto — a
     * berry bush's 0.8, an azalea's plate — is no stand: the walk jams there (CompanionPartialBlockTests), and
     * {@link CompanionFootwork#stands} refuses the same cells.
     */
    static double standHeight(CompanionEntity owner, BlockPos pos) {
        return owner != looking ? measureStand(owner, pos) : known.computeIfAbsent(pos.asLong(), cell -> measureStand(owner, pos));
    }

    /** Whose look over many blocks goes on (null: nobody's), and the stand heights it has asked for so far. */
    private static CompanionEntity looking;
    private static it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap known;

    /**
     * Works this out with every cell measured once: ten thousand leaves about him ask after the same cells a hundred times over.
     * On the server's thread, and nothing in it changes a block.
     */
    static <T> T oneLook(CompanionEntity owner, java.util.function.Supplier<T> look) {
        if (looking == owner) return look.get();
        looking = owner;
        known = new it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap();
        try { return look.get(); } finally { looking = null; known = null; }
    }

    /** Cells measured so far: counted for the GameTest of what an order costs, read by nothing else. */
    static int measured;
    /** Cells walked by the reachability walks and calls of dropTaken: counted for the GameTest of what a tick costs. */
    static long walkCells, dropCalls;

    private static double measureStand(CompanionEntity owner, BlockPos pos) {
        measured++;
        var level = owner.level();
        if (!level.hasChunkAt(pos) || !level.hasChunkAt(pos.below())) return NO_STAND;
        BlockState own = level.getBlockState(pos);
        // Air over air, most of the cells asked about under a crown: nothing to stand on, whatever else is true of it.
        if (own.isAir() && level.getBlockState(pos.below()).isAir()) return NO_STAND;
        if (!level.getWorldBorder().isWithinBounds(pos) || CompanionLava.at(level, pos) || !level.getFluidState(pos.above()).isEmpty()) return NO_STAND;
        double feet = NO_STAND;
        double ownTop = own.getCollisionShape(level, pos).max(Direction.Axis.Y);
        if (ownTop > 0 && ownTop < 1) {
            // A step inside the cell: one the body takes without a jump (a bottom slab, a carpet, a layer of snow) or the
            // ground's own surface (a farm bed). A berry bush's 0.8 and an azalea's full plate are no step of the walk — he
            // jams against them or has to jump, as {@link CompanionFootwork#stands} finds too.
            if (ownTop > .6D && !own.is(Blocks.FARMLAND)) return NO_STAND;
            feet = pos.getY() + ownTop;
        } else if (ownTop == 0 && own.is(BlockTags.CLIMBABLE)) {
            // A ladder or a vine: he stands in its own cell, nothing solid in it.
            feet = pos.getY();
        } else {
            // The floor under the cell: a full block, a stair's full-height half, a path, a farm bed — its top is its cell's top.
            BlockState floor = level.getBlockState(pos.below());
            if (floor.isFaceSturdy(level, pos.below(), Direction.UP)) feet = pos.getY();
            else if (!floor.is(BlockTags.LEAVES) && !floor.is(BlockTags.LOGS)) {
                double top = floor.getCollisionShape(level, pos.below()).max(Direction.Axis.Y);
                if (top <= 0) return NO_STAND;
                feet = pos.getY() - 1 + Math.min(top, 1.0);
            } else return NO_STAND;
        }
        // A plate at the edge of an open trapdoor has its top at the cell's floor, but the body never rests on it: the support
        // must lie under the body's own footprint, not merely reach the right height somewhere in the cell.
        BlockPos support = ownTop > 0 && ownTop < 1 ? pos : pos.below();
        boolean climbing = ownTop == 0 && own.is(BlockTags.CLIMBABLE);
        // A face that is sturdy carries the body wherever its shape lies: soul sand, a dirt path and eight snow layers are
        // 2/16 below their cell but are no trapdoor plate at the edge. Only the shapes with no sturdy face need the footprint.
        boolean noSturdyFace = !level.getBlockState(support).isFaceSturdy(level, support, Direction.UP);
        if (!climbing && noSturdyFace) {
            AABB footprint = new AABB(pos.getX() + .2, feet - .02, pos.getZ() + .2, pos.getX() + .8, feet + .02, pos.getZ() + .8);
            if (!feetSupported(level, support, feet, footprint)) return NO_STAND;
        }
        AABB body = new AABB(pos.getX() + .2, feet, pos.getZ() + .2, pos.getX() + .8, feet + owner.getBbHeight(), pos.getZ() + .8);
        return level.noCollision(owner, body) ? feet : NO_STAND;
    }

    /** Whether the block under the body's footprint really carries its feet, not only a shape with the right top somewhere. */
    private static boolean feetSupported(net.minecraft.world.level.Level level, BlockPos pos, double feet, AABB footprint) {
        var shape = level.getBlockState(pos).getCollisionShape(level, pos);
        if (shape.isEmpty()) return false;
        AABB support = shape.bounds().move(pos);
        if (support.maxY < feet - 1e-5D || support.minY > feet + 1e-5D) return false;
        return footprint.intersects(support);
    }

    /** A cell he can stand in and work from: the floor sturdy, room for the body, his head in the air; his feet may be in water, not in lava. */
    static boolean standable(CompanionEntity owner, BlockPos pos) {
        return standHeight(owner, pos) != NO_STAND;
    }

    /** Whether a body stands in this cell with its feet on the cell's own floor (the ground, a stair's top, a path), not on a step above or below it. */
    static boolean standsAtCellBottom(CompanionEntity owner, BlockPos pos) {
        double feet = standHeight(owner, pos);
        return feet != NO_STAND && feet >= pos.getY() - 0.07D && feet <= pos.getY() + 0.07D;
    }

    /**
     * A cell the pickup can take a drop from: standing on the floor, or swimming. A drop floating on a pool deeper than one
     * block has no dry floor under any cell near it — every cell of the pool has water under it — so a stand on the floor
     * alone gave the drop up as out of reach at once, and the pork the player saw in the pond stayed lying (game 08.11:
     * «подбери свинину жареную» — «Рядом ничего не лежит», though it lay five blocks away in the water). A player swims to
     * such a drop and takes it; so does he: feet in water, the head out of it or under it, no lava, and the body fits.
     */
    static boolean pickupStand(CompanionEntity owner, BlockPos pos) {
        if (standable(owner, pos)) return true;
        var level = owner.level();
        if (!level.hasChunkAt(pos) || !level.hasChunkAt(pos.above()) || !level.getWorldBorder().isWithinBounds(pos)
                || CompanionLava.at(level, pos) || CompanionLava.at(level, pos.above())) return false;
        // Feet in water and nothing solid in the way of the body: a swimmer's cell, as the search's water nodes.
        if (level.getFluidState(pos).isEmpty() || !level.getFluidState(pos).is(net.minecraft.tags.FluidTags.WATER)) return false;
        if (!level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) return false;
        if (!level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()) return false;
        return level.noCollision(owner, new AABB(pos.getX() + .2, pos.getY(), pos.getZ() + .2, pos.getX() + .8, pos.getY() + owner.getBbHeight(), pos.getZ() + .8));
    }

    /**
     * The body of a player standing at {@code at}, widened as the game's own pickup is (a block sideways, half a block up and
     * down), against the drop lying in a cell: the drop's own box where it lies, or the box a drop takes on the floor of that
     * cell. Never the whole cell: a drop rests on its floor, a quarter of a block tall, and a body standing a block above it
     * reaches only half a block down — the cell's box would promise a pickup the game does not make (a drop in a sealed pocket,
     * «taken» from the top of its wall: nothing gained). The same box {@code CompanionLoot.touches} uses, so a way that
     * promises a cell promises a pickup.
     */
    static boolean touchesCell(CompanionEntity owner, Vec3 at, BlockPos cell) {
        // Where a drop lying at rest in this cell is: on its floor, an item's own quarter of a block over it.
        if (owner.loot.touches(at, new AABB(cell.getX(), cell.getY(), cell.getZ(),
                cell.getX() + 1, cell.getY() + .25, cell.getZ() + 1))) return true;
        for (net.minecraft.world.entity.item.ItemEntity drop : owner.level().getEntitiesOfClass(
                net.minecraft.world.entity.item.ItemEntity.class, new AABB(cell), item -> item.isAlive() && item.blockPosition().equals(cell)))
            if (owner.loot.touches(at, drop.getBoundingBox())) return true;
        return false;
    }

    static void walk(CompanionEntity owner, Path path) { walk(owner, path, 1D); }

    static void walk(CompanionEntity owner, Path path, double speed) {
        owner.getNavigation().moveTo(path, speed);
        var end = path.getEndNode();
        if (end != null && owner.distanceToSqr(end.x + .5, end.y, end.z + .5) < 1.5) {
            owner.getNavigation().stop();
            // The last steps are slowed to stop on the cell; in water the slow stroke only equals a current (a flooded tunnel's flow held him a block short of the cell).
            owner.getMoveControl().setWantedPosition(end.x + .5, end.y, end.z + .5, owner.isInWater() ? 1D : .7);
        }
    }
}
