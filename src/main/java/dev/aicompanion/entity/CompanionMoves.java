package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.PointedDripstoneBlock;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.AABB;

/**
 * The moves of the companion's own search and what each costs in ticks: a step to the four sides, a diagonal when both cells
 * beside it can be walked, a climb of one block (two out of the water onto a bank), a drop of as far as he may fall (any
 * depth into water; onto a ladder or vine too: he takes hold), swimming, a jump over a pit of one or two blocks, a climb up and down a ladder or vine, a swim straight up through water to air. What a cell is (walkable, a door, a fence, danger, water) is the game's own judgement of it,
 * the evaluator's; which neighbour a step may come to follows the game's walking search, so the same routes are found.
 * A bridge over lava (blocks from his bag laid into it) and a dig through natural ground (CompanionDigging) change the world;
 * a new such move is one more method called from {@link #expand} that offers its cells with their cost.
 */
final class CompanionMoves {
    /** A cell offered by a move and the ticks it takes to get there. */
    interface Sink { void offer(Node to, float ticks); }

    /** A block on foot takes this long (a player's walk, 0.2158 blocks a tick; a long way is run, faster). */
    static final float TICKS_PER_BLOCK = 1 / .2158F;
    /** Extra for a jump up one block and for each block of a drop. */
    private static final float CLIMB = 6, DROP = 2;
    /** The deepest drop into water that is taken (a fall into water does no harm). */
    private static final int WATER_DROP = 20;
    /** The deepest drop onto land, chasing or not (the game's own allows a mob with a target up to 12 on Normal, 16 on Hard). The walk follows it too: no step is skipped onto a deeper one. */
    static final int LAND_DROP = 3;
    /** A block in a cell no higher than this (a bottom slab, a carpet, a few layers of snow) is stepped onto; a higher one fills the cell. */
    private static final double STEPPED_OVER = .5;

    /** The widest pit he jumps (a player's sprinting jump clears far more; two blocks leave room for a miss of a few tenths). */
    static final int JUMP_WIDTH = 2;
    /** Extra ticks of a jump: the run-up, the take-off and the landing. */
    private static final float JUMP = 8;
    /** Ticks a block of ladder takes: up by the game's climb, 0.2 a tick; down at the 0.15 a tick a climber's fall is held to. */
    private static final float LADDER_UP = 5, LADDER_DOWN = 7;
    /** Blocks of water up to the air that he swims up: as far up as CompanionBreath looks for air (his breath lasts some 16 at the float's pace). */
    private static final int AIR_WITHIN = 10;

    /** Extra ticks of each block laid into lava for a bridge: the walk of some four blocks, so a way round that short is walked, the world left alone. */
    private static final float PLACE = 20;
    /**
     * As many blocks to lay as this: a way over a sea (CompanionCrossing), searched once a leg when there is none on foot. It lays them over a drop
     * too, may end on its own bridge, and digs on from it and stairs down. With fewer (every other way) a bridge is of narrow lava, to the ground on its far side.
     */
    static final int SEA = 256;

    private final CompanionNodeEvaluator eval;
    private final Mob mob;
    /** Blocks he may lay into lava for a bridge (CompanionLava's plugs in his bag); 0: no bridge, the world is left as it is. */
    final int plugs;
    /** What he may dig out of a way (CompanionDigging); null: no digging, the world is left as it is. */
    private final CompanionDigging digging;
    private final Node[] sides = new Node[4];
    /** The diagonal step being weighed is over the corner of a pit (both cells beside it void), not a plain diagonal. */
    private boolean cornerStep;

    CompanionMoves(CompanionNodeEvaluator eval, Mob mob) { this(eval, mob, 0, null); }
    CompanionMoves(CompanionNodeEvaluator eval, Mob mob, int plugs, CompanionDigging digging) { this.eval = eval; this.mob = mob; this.plugs = plugs; this.digging = digging; }

    void expand(Node from, Sink sink) {
        eval.inFlames = from.type == PathType.DAMAGE_FIRE && eval.flame(from.x, from.y, from.z) != null;
        // Inside the rock only the next cell of the tunnel, or out of it; on a bridge its next cell, or off it.
        if (from instanceof CompanionNodeEvaluator.Dug || from instanceof CompanionNodeEvaluator.Laid) { on(from, sink); return; }
        int x = from.x, y = from.y, z = from.z;
        PathType here = eval.typeAt(x, y, z);
        int up = mob.getPathfindingMalus(eval.typeAt(x, y + 1, z)) >= 0 && here != PathType.STICKY_HONEY ? Mth.floor(Math.max(1F, mob.maxUpStep())) : 0;
        // Not on a way over a sea: a vine there ends in the air over it, and called off halfway up (a drop) he slid down it into the lava.
        boolean ladder = !sea() && eval.climbableAt(x, y, z);
        // Holding a vine (nothing under his feet in the game's eyes) he is at the level of its cell, as on a ladder.
        double floor = ladder ? Math.max(eval.floorAt(x, y, z), y) : eval.floorAt(x, y, z);
        boolean floats = eval.typeAt(x, y - 1, z) == PathType.WATER;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            Node to = fall(from, accept(x + d.getStepX(), y, z + d.getStepZ(), up, floor, d, here, floats));
            // Not off a ladder into a fall: his feet are anywhere in its cell, so the drop is more than the node's, and damage.
            if (ladder && to != null && to.y < y) to = null;
            sides[d.get2DDataValue()] = to;
            if (to != null && (to.costMalus >= 0 || from.costMalus < 0)) sink.offer(to, cost(from, to));
        }
        for (Direction d : Direction.Plane.HORIZONTAL) {
            Direction e = d.getClockWise();
            if (!diagonalSides(from, sides[d.get2DDataValue()], sides[e.get2DDataValue()],
                    x + d.getStepX(), z + d.getStepZ(), x + e.getStepX(), z + e.getStepZ())
                    || eval.metPlates() && cornerPlate(x, y, z, d, e)) continue;
            Node to = fall(from, accept(x + d.getStepX() + e.getStepX(), y, z + d.getStepZ() + e.getStepZ(), up, floor, d, here, floats));
            if (to != null && to.type != PathType.WALKABLE_DOOR && to.costMalus >= 0 && (to.y <= y || roomOverDiagonal(from, d, e, to))) {
                // Over the corner of a pit the step is one down, as a player walks off the corner of his floor; a deeper drop is a fall.
                if (cornerStep && to.y < from.y - 2) continue;
                sink.offer(to, cost(from, to));
            }
        }
        if (ladder) {
            ladder(from, y + 1, LADDER_UP, sink);
            ladder(from, y - 1, LADDER_DOWN, sink);
        }
        // Up through the water over him, as a player swims up (recon 04.11, A3: a pond had run down the steps he dug, and the only way
        // on was up its fall into the pond; across the water at his level there was none, «Не могу к тебе пройти»). Only to air he
        // reaches while his breath lasts.
        if (here == PathType.WATER && eval.typeAt(x, y + 1, z) == PathType.WATER && eval.airUp(x, y + 1, z, AIR_WITHIN)) {
            float malus = eval.malusAt(PathType.WATER, x, y + 1, z);
            if (malus >= 0) sink.offer(eval.mark(x, y + 1, z, PathType.WATER, malus), CompanionSwimming.TICKS_UP_A_BLOCK);
        }
        if (here == PathType.WALKABLE && from.costMalus >= 0) for (Direction d : Direction.Plane.HORIZONTAL) jump(from, d, floor, sink);
        // The edge of lava is «fire near» to the game (DANGER_FIRE); by a lava lake that stands its malus is cut (CompanionLava.SETTLED_MALUS).
        boolean ground = here == PathType.WALKABLE || here == PathType.DANGER_FIRE;
        if (from.costMalus < 0 || !ground) return;
        if (plugs > 0 && y - floor <= mob.maxUpStep()) for (Direction d : Direction.Plane.HORIZONTAL) lay(from, d, sink);
        if (digging != null && (here == PathType.WALKABLE || sea())) for (Direction d : Direction.Plane.HORIZONTAL) dig(from, d, sink);
    }

    boolean sea() { return plugs > JUMP_WIDTH; }

    /** From a cell he dug out or laid on the way: out onto open ground (a step up off a bridge too), else the next cell of the tunnel or the bridge. */
    private void on(Node from, Sink sink) {
        boolean laid = from instanceof CompanionNodeEvaluator.Laid;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            int x = from.x + d.getStepX(), z = from.z + d.getStepZ();
            Node out = fall(from, accept(x, from.y, z, laid ? 1 : 0, from.y, d, PathType.WALKABLE, false));
            if (out != null && out.costMalus >= 0) { sink.offer(out, cost(from, out)); continue; }
            if (digging != null && (!laid || sea())) dig(from, d, sink);
            if (laid || sea()) lay(from, d, sink);
        }
    }

    /**
     * Into natural ground at his level (ticket 13): the next cell of a tunnel, its blocks broken as he comes to it (CompanionDigging.Walker),
     * the price the swings with the tool he has and the step. The floor under a dug cell is whole; none is dug at all where the rules say no.
     * Whether a way that digs is taken at all is the navigation's choice against the walk (CompanionNavigation, «обход вдвое»), not a price
     * here. On a way over a sea also a step down inside the rock: stairs off a ledge with nothing but drops round it.
     */
    private void dig(Node from, Direction d, Sink sink) {
        int x = from.x + d.getStepX(), z = from.z + d.getStepZ();
        CompanionDigging.Dig dig = digging.column(x, from.y, z);
        if (dig != null && dig.ticks() > 0) sink.offer(eval.dug(x, from.y, z, dig.hard()), TICKS_PER_BLOCK + dig.ticks());
        CompanionDigging.Dig stair = sea() ? digging.stair(x, from.y - 1, z) : null;
        if (stair != null && stair.ticks() > 0) sink.offer(eval.dug(x, from.y - 1, z, stair.hard()), TICKS_PER_BLOCK + DROP + stair.ticks());
    }

    /**
     * The next cell of a bridge: over lava that lies a block under his feet (a lake, a stream across the way; stream 29.11, #263: «Не могу
     * пройти к тебе» across lava two wide) a block from his bag laid into it from the cell before, as a player lays them (CompanionBridge
     * does, when he comes to it). No more of them in a row than he may lay: one or two on every way, on a way over a sea as many as it takes.
     */
    private void lay(Node from, Direction d, Sink sink) {
        int run = from instanceof CompanionNodeEvaluator.Laid before ? before.run : 0;
        int x = from.x + d.getStepX(), y = from.y, z = from.z + d.getStepZ();
        if (run >= plugs || !open(x, y, z) || !open(x, y + 1, z)) return;
        boolean lava = eval.level().getBlockState(new BlockPos(x, y - 1, z)).is(net.minecraft.world.level.block.Blocks.LAVA);
        if (!lava && !(sea() && open(x, y - 1, z))) return;
        // By lava that comes down beside it there is no bridge: it burns whoever walks past.
        if (sea()) for (Direction side : Direction.Plane.HORIZONTAL) for (int up = 0; up <= 1; up++)
            if (eval.level().getFluidState(new BlockPos(x + side.getStepX(), y + up, z + side.getStepZ())).is(net.minecraft.tags.FluidTags.LAVA)) return;
        Node to = eval.laid(x, y, z);
        // A step by the lava, dear as the edge and the landing are (their «fire near» malus, as cost() has it): else a new bridge was
        // cheaper than the walk over the one just laid beside it (soul sand GameTest).
        to.costMalus = lava ? eval.malusAt(PathType.DANGER_FIRE, x, y, z) : CompanionLava.SETTLED_MALUS;
        if (to.costMalus >= 0) sink.offer(to, TICKS_PER_BLOCK * (1 + to.costMalus / 2) + PLACE);
    }

    private boolean open(int x, int y, int z) { return eval.level().getBlockState(new BlockPos(x, y, z)).isAir(); }

    /** Along the climbable column to the cell at {@code y} if it is climbable too (a vine or ladder needs no wall by it), with room for his head going up. */
    private void ladder(Node from, int y, float ticks, Sink sink) {
        if (!eval.climbableAt(from.x, y, from.z) || (y > from.y && eval.typeAt(from.x, y + 1, from.z) == PathType.BLOCKED)) return;
        PathType type = eval.typeAt(from.x, y, from.z);
        float malus = mob.getPathfindingMalus(type);
        if (malus >= 0) sink.offer(eval.mark(from.x, y, from.z, type, malus), ticks);
    }

    /**
     * Over a pit of one or two blocks to ground at the same level on its far side (CompanionJumps walks it: the route's two nodes
     * more than a block apart are a jump). Only where a miss is safe: the pit's floor within the fall he may take and nothing in it
     * that hurts, and head room over it, the edge cell and the landing for the whole arc.
     */
    private void jump(Node from, Direction d, double floor, Sink sink) {
        // He takes off from the edge cell: his head reaches 2.2 above its floor as he rises.
        if (eval.typeAt(from.x, from.y + 2, from.z) != PathType.OPEN) return;
        for (int gap = 1; gap <= JUMP_WIDTH; gap++) {
            int x = from.x + d.getStepX() * gap, z = from.z + d.getStepZ() * gap;
            if (!safePit(x, from.y, z) || plateAcross(x, from.y, z, d)) return;
            int lx = x + d.getStepX(), lz = z + d.getStepZ();
            if (eval.typeAt(lx, from.y, lz) != PathType.WALKABLE || eval.floorAt(lx, from.y, lz) != floor || plateAcross(lx, from.y, lz, d)) continue;
            // He comes down on the landing cell with his head still high in the arc: a block there cuts the jump short, into the pit.
            if (eval.typeAt(lx, from.y + 2, lz) != PathType.OPEN || eval.typeAt(lx, from.y + 3, lz) != PathType.OPEN) continue;
            Node to = cell(lx, from.y, lz, 0, floor, d);
            if (to != null && to.type == PathType.WALKABLE && to.costMalus >= 0) sink.offer(to, (gap + 1) * TICKS_PER_BLOCK + JUMP);
        }
    }

    /** Air over a floor no deeper than he may fall onto (land that does no harm, or water), with head room above for a jump. */
    private boolean safePit(int x, int y, int z) {
        // At the top of the jump his head is over three blocks up: a ceiling lower than four cuts the jump short over the pit.
        for (int up = 0; up <= 3; up++) if (eval.typeAt(x, y + up, z) != PathType.OPEN) return false;
        for (int i = y - 1; y - i <= LAND_DROP; i--) {
            PathType type = eval.typeAt(x, i, z);
            if (type == PathType.OPEN) continue;
            return type == PathType.WALKABLE || type == PathType.WATER;
        }
        return false;
    }

    /**
     * No corner cut through a wall: both cells beside the diagonal are walkable (or lower), and none is a door. Both cells beside
     * it air over the void is no wall but the corner of a pit: the step is taken over it, down one cell at most — a player walks off
     * the corner of his own floor to a drop (the owner, 3.12), and never falls off a vine's edge three blocks down (its fall hurts).
     */
    private boolean diagonalSides(Node from, Node a, Node b, int ax, int az, int bx, int bz) {
        cornerStep = false;
        if (a == null || b == null) {
            if (a != null || b != null) return false;
            if (eval.typeAt(ax, from.y, az) != PathType.OPEN || eval.typeAt(bx, from.y, bz) != PathType.OPEN) return false;
            cornerStep = true;
            return true;
        }
        if (a.y > from.y || b.y > from.y) return false;
        if (a.type == PathType.WALKABLE_DOOR || b.type == PathType.WALKABLE_DOOR) return false;
        return (a.y < from.y || a.costMalus >= 0) && (b.y < from.y || b.costMalus >= 0);
    }

    private static float cost(Node from, Node to) {
        float dx = to.x - from.x, dz = to.z - from.z, dy = to.y - from.y;
        // The malus of a cell (water: 2) makes walking in it dearer: twice as slow in water.
        float ticks = (float)Math.sqrt(dx * dx + dz * dz) * TICKS_PER_BLOCK * (1 + to.costMalus / 2);
        return ticks + (dy > 0 ? CLIMB * dy : -DROP * dy);
    }

    /**
     * The cell a step to (x, y, z) leads to, or null: that cell if it can be stood or swum in, the cell above if it is a wall
     * he can climb ({@code up} blocks), the first floor below if it is air. From the surface of the water a jump reaches half
     * a block higher and a bank a block over the water is climbed (marathon 23.10, «берег»): only by one who floats, not by one
     * wading along the bottom.
     */
    private Node accept(int x, int y, int z, int up, double floor, Direction d, PathType from, boolean floats) {
        Node node = cell(x, y, z, up, floor, d);
        if (node != null || from != PathType.WATER || !floats || up < 1) return node;
        Node out = cell(x, y, z, up + 1, floor + .5, d);
        return out != null && out.y > y ? out : null;
    }

    private Node cell(int x, int y, int z, int up, double floor, Direction d) {
        if (eval.floorAt(x, y, z) - floor > Math.max(1.125, mob.maxUpStep())) return null;
        PathType type = eval.typeAt(x, y, z);
        if (eval.metPlates()) {
            if (plateBetween(x, y + 1, z, d)) return null;
            // One at his feet he gets over only out of a cell with an open trapdoor of its own: the move control jumps where a block in his cell reaches above his feet.
            if (plateBetween(x, y, z, d)) return up > 0 && eval.openHatch(x - d.getStepX(), y, z - d.getStepZ()) ? climb(x, y, z, up, floor, d) : null;
        }
        float malus = eval.malusAt(type, x, y, z);
        // The game calls a cell with a block of partial shape open (an azalea's leaves are a plate over a stem); a cell his body does not fit in is a wall.
        boolean filled = malus >= 0 && filled(type, x, y, z);
        Node node = malus >= 0 && !filled ? eval.mark(x, y, z, type, malus) : null;
        if (type == PathType.WALKABLE && !filled) return node;
        if (node == null) {
            boolean wall = type != PathType.FENCE && type != PathType.TRAPDOOR && type != PathType.POWDER_SNOW;
            return up > 0 && wall ? climb(x, y, z, up, floor, d) : null;
        }
        // The companion floats: water is swum in at the level it is met; air is fallen through.
        return type == PathType.OPEN ? drop(x, y, z) : node;
    }

    /**
     * The plate of an open trapdoor at this height on the edge between the cell and the one he comes from this way, in either of the two: a
     * block high, it stops his body though neither cell is filled (ticket 226: he pushed against it in silence).
     */
    private boolean plateBetween(int x, int y, int z, Direction d) { return eval.plate(x, y, z, d) || eval.plate(x - d.getStepX(), y, z - d.getStepZ(), d.getOpposite()); }

    /** One across his body. */
    private boolean plateAcross(int x, int y, int z, Direction d) { return eval.metPlates() && (plateBetween(x, y, z, d) || plateBetween(x, y + 1, z, d)); }

    /** One on any of the four edges that meet at the corner he passes in a diagonal step, as high as his head in one up. */
    private boolean cornerPlate(int x, int y, int z, Direction d, Direction e) {
        int ax = x + d.getStepX(), az = z + d.getStepZ(), bx = x + e.getStepX(), bz = z + e.getStepZ(), tx = ax + e.getStepX(), tz = az + e.getStepZ();
        for (int h = y; h <= y + 2; h++) if (plateBetween(ax, h, az, d) || plateBetween(bx, h, bz, e) || plateBetween(tx, h, tz, d) || plateBetween(tx, h, tz, e)) return true;
        return false;
    }

    /**
     * Whether a block in the cell stops his body standing on its floor: something in the cell or the one over it that reaches above a
     * step and is neither stairs nor a ladder, which he walks up. The way on is then over it (a step up), if it is no higher than that.
     * Whatever the game calls the cell: a shore, a stalagmite's, a trapdoor's (ticket 226), but not one he falls through, swims in or opens.
     */
    private boolean filled(PathType type, int x, int y, int z) {
        if (type == PathType.OPEN || type == PathType.WATER || type == PathType.WALKABLE_DOOR || type == PathType.DOOR_OPEN) return false;
        var level = eval.level();
        BlockPos pos = new BlockPos(x, y, z);
        if (level.getBlockState(pos).getCollisionShape(level, pos).isEmpty() && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()) return false;
        if (eval.climbableAt(x, y, z) || level.getBlockState(pos).is(net.minecraft.tags.BlockTags.STAIRS)) return false;
        // A shut gate he opens (one he may not is a fence to the search already): its cell is a door's by type only with nothing wet, hot or prickly beside.
        if (level.getBlockState(pos).getBlock() instanceof FenceGateBlock || level.getBlockState(pos.above()).getBlock() instanceof FenceGateBlock) return false;
        // With nothing solid under it what lies in the cell is his floor (a lily pad, a shut trapdoor over a hole), not a block at his waist.
        boolean hole = level.getBlockState(pos.below()).getCollisionShape(level, pos.below()).isEmpty();
        double half = mob.getBbWidth() / 2, floor = hole ? y : eval.floorAt(x, y, z);
        return eval.collides(new AABB(x + .5 - half, floor + STEPPED_OVER, z + .5 - half, x + .5 + half, floor + mob.getBbHeight() - .002, z + .5 + half));
    }

    /** Onto the cell above a wall; the cell he jumps from needs head room for it. */
    private Node climb(int x, int y, int z, int up, double floor, Direction d) {
        Node node = cell(x, y + 1, z, up - 1, floor, d);
        if (node == null) return null;
        if (mob.getBbWidth() >= 1 || (node.type != PathType.OPEN && node.type != PathType.WALKABLE && node.type != PathType.DAMAGE_CAUTIOUS)) return node;
        double fx = x - d.getStepX() + .5, fz = z - d.getStepZ() + .5, half = mob.getBbWidth() / 2;
        AABB box = new AABB(fx - half, eval.floorAt(BlockPos.containing(fx, y + 1, fz)) + .001, fz - half, fx + half,
                mob.getBbHeight() + eval.floorAt(node.x, node.y, node.z) - .002, fz + half);
        return eval.collides(box) ? null : node;
    }

    /**
     * A diagonal jump onto a step passes over three columns, not one: the head must clear them all (forest endurance run: past a niche with a
     * low ceiling the jump ended in the niche, his head under the ceiling, again and again until the watchdog).
     */
    private boolean roomOverDiagonal(Node from, Direction d, Direction e, Node to) {
        if (mob.getBbWidth() >= 1) return true;
        double half = mob.getBbWidth() / 2, top = mob.getBbHeight() + eval.floorAt(to.x, to.y, to.z) - .002;
        for (Direction side : new Direction[]{null, d, e}) {
            int x = from.x + (side == null ? 0 : side.getStepX()), z = from.z + (side == null ? 0 : side.getStepZ());
            double fx = x + .5, fz = z + .5;
            if (eval.collides(new AABB(fx - half, eval.floorAt(new BlockPos(x, to.y, z)) + .001, fz - half, fx + half, top, fz + half))) return false;
        }
        return true;
    }

    /**
     * A drop straight after a drop is no new fall: he is still in the air over the first landing when he turns to the second (a drop of
     * three takes nine ticks, the next column four and a half), so the falls add up (marathon m15: down a slope of ledges three blocks
     * each, 6 and 26 blocks in one fall). The falls of two blocks or more are over what he may fall together, so a cell landed on by one is
     * a node of its own, a landing (CompanionNodeEvaluator.landing), and no second such drop leaves it; a way that comes to the same cell
     * by a step has the plain node and may drop. A drop of one block lands within the time he takes for a column (4 ticks in the air
     * against 4.6), so a stair is walked step by step and breaks the chain, before and after it. Into water and onto a ladder or vine
     * nothing is added: they are no landing.
     */
    private Node fall(Node from, Node to) {
        if (to == null || from.y - to.y < 2 || to.type == PathType.WATER || to.type == PathType.OPEN) return to;
        return from instanceof CompanionNodeEvaluator.Landing ? null : eval.landing(to);
    }

    /** Down through air to the first cell with a floor: no deeper than he may fall, unless it is water. */
    private Node drop(int x, int y, int z) {
        if (eval.climbableAt(x, y, z)) return eval.mark(x, y, z, PathType.OPEN, 0);
        for (int i = y - 1; i >= mob.level().getMinBuildHeight() && y - i <= WATER_DROP; i--) {
            PathType type = eval.typeAt(x, i, z);
            // A fall onto a ladder or vine is held there: he takes hold, and a climber's fall distance is reset.
            if (type == PathType.OPEN && eval.climbableAt(x, i, z) && y - i <= LAND_DROP) return eval.mark(x, i, z, PathType.OPEN, 0);
            if (type == PathType.OPEN) continue;
            float malus = eval.malusAt(type, x, i, z);
            return malus < 0 || (y - i > LAND_DROP && !(type == PathType.WATER && catches(x, i, z))) || filled(type, x, i, z) || type == PathType.DAMAGE_CAUTIOUS && overTip(x, i, z)
                    ? null : eval.mark(x, i, z, type, malus);
        }
        return null;
    }

    /** The floor of the cell is a stalagmite's tip: a fall onto it counts two blocks more and hurts twice, so the lowest drop does (PointedDripstoneBlock.fallOn). */
    private boolean overTip(int x, int y, int z) {
        var under = eval.level().getBlockState(new BlockPos(x, y - 1, z));
        return under.getBlock() instanceof PointedDripstoneBlock && under.getValue(PointedDripstoneBlock.TIP_DIRECTION) == Direction.UP;
    }

    /**
     * Water to fall into from higher than a safe fall: on each side of it water, or a wall that goes on above the water. He drifts on
     * the way down, and a cell of water beside a dry floor is missed onto the stone (mine world void-5 of seed 20261031, ticket 129:
     * twelve blocks for the film on the floor of a pit, landed a third of a block off it). A rim level with the water (a hole in stone,
     * a bank, a top slab) is the same miss: he lands on its top, above the water, and the game sees no water under him.
     */
    private boolean catches(int x, int y, int z) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            int sx = x + d.getStepX(), sz = z + d.getStepZ();
            PathType side = eval.typeAt(sx, y, sz);
            if (side == PathType.WATER) continue;
            if (side != PathType.BLOCKED) return false;
            // ponytail: only the rim at the water's level; a ledge higher up the side is not looked for, and a bottom slab (its top under the
            // surface, a safe landing) is refused with the rest. Upgrade: the side's collision height, and walk the side up to a safe fall under the top.
            PathType above = eval.typeAt(sx, y + 1, sz);
            if (above != PathType.BLOCKED && above != PathType.WATER) return false;
        }
        return true;
    }
}
