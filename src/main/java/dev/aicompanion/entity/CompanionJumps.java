package dev.aicompanion.entity;

import net.minecraft.core.Direction;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;

/**
 * Walks the jumps and ladder climbs of the companion's own route (CompanionMoves.jump). A jump is two nodes of the route more than a block apart (no
 * other move leaves a gap), so it needs no mark on the nodes and survives the route being cut or rebuilt. He walks to the edge as
 * the game's path following takes him, then presses the jump control, and the game's physics carries him over, as a player's jump
 * does: nothing is set but the key. A jump that needs the run of a sprint gets it through {@link #sprints()}, which the stroke
 * of CompanionSwimming reads (the one place that sets sprinting).
 */
final class CompanionJumps {
    /** How far past the centre of the last cell he jumps: the edge is at .5, and his feet reach .3 more over it. */
    private static final double EDGE = .4;
    /** A jump of this many blocks and more between two nodes is run up to at a sprint (a walking jump clears a block less). */
    private static final int RUN_FROM = 3;

    /** The speed modifier on and onto a ladder (of the walk, which is .2158 blocks a tick). */
    private static final double SLOW = 1, OFF_WALL = .15;

    private final Mob mob;
    private boolean sprints, slows, climbing;

    CompanionJumps(Mob mob) { this.mob = mob; }

    /** A jump is next on the route (or the one after): run up to it. */
    boolean sprints() { return sprints; }

    /**
     * A jump of one block or a drop of two and more is next (or the one after): not at a run, whatever the length of the way. The
     * sprint's boost carries a jump a cell past a one-block landing, and a run off a ledge a block or two out from its foot.
     */
    boolean slows() { return slows; }

    /** One tick, after the game's path following has aimed him at the next node. */
    void tick(Path path) {
        sprints = false; slows = false;
        if (path == null || path.isDone()) return;
        int next = path.getNextNodeIndex();
        for (int landing = Math.max(1, next); landing <= next + 1 && landing < path.getNodeCount(); landing++) {
            Node from = path.getNode(landing - 1), to = path.getNode(landing);
            int dx = to.x - from.x, dz = to.z - from.z, width = Math.max(Math.abs(dx), Math.abs(dz));
            if (from.y - to.y >= 2) slows = true;
            // A hop over a corner (CompanionMoves.jumpDiagonal): one cell across each axis, both cells beside it air. The game
            // reads it as a plain step and never jumps it — he would walk off the corner into the pit.
            if (width == 1 && dx != 0 && dz != 0 && from.y == to.y && corner(from, dx, dz)) {
                slows = true;
                double along = (mob.getX() - from.x - .5) * Integer.signum(dx) + (mob.getZ() - from.z - .5) * Integer.signum(dz);
                if (landing == next && mob.onGround() && along >= EDGE) mob.getJumpControl().jump();
                return;
            }
            if (width < 2 || from.y != to.y || bridge(from, dx, dz, width)) continue;
            sprints = width >= RUN_FROM;
            slows = !sprints;
            // At the edge cell, heading for the landing: how far over its centre he is, along the jump.
            double along = (mob.getX() - from.x - .5) * Integer.signum(dx) + (mob.getZ() - from.z - .5) * Integer.signum(dz);
            if (landing == next && mob.onGround() && along >= EDGE) mob.getJumpControl().jump();
            return;
        }
    }

    /** The two cells beside a diagonal step have no floor of their own: the step is a hop over the corner of a pit. A block with a
     * shape to stand on (farmland's 15/16 too, which no face of the game's own is «full») or water under the cell is a floor. */
    private boolean corner(Node from, int dx, int dz) {
        for (var pos : new net.minecraft.core.BlockPos[]{
                new net.minecraft.core.BlockPos(from.x + Integer.signum(dx), from.y - 1, from.z),
                new net.minecraft.core.BlockPos(from.x, from.y - 1, from.z + Integer.signum(dz))}) {
            var state = mob.level().getBlockState(pos);
            if (!state.getCollisionShape(mob.level(), pos).isEmpty() || !state.getFluidState().isEmpty()) return false;
        }
        return true;
    }

    /** A bridge, not a pit: lava or a floor under a cell between the two nodes (CompanionMoves.bridge, CompanionNavigation.bridge). */
    private boolean bridge(Node from, int dx, int dz, int width) {
        for (int i = 1; i < width; i++) {
            var under = new net.minecraft.core.BlockPos(from.x + Integer.signum(dx) * i, from.y - 1, from.z + Integer.signum(dz) * i);
            var state = mob.level().getBlockState(under);
            if (state.is(net.minecraft.world.level.block.Blocks.LAVA) || state.isCollisionShapeFullBlock(mob.level(), under)) return true;
        }
        return false;
    }

    /** On a ladder or vine, or the next node is one: not at a sprint (it carried him past the ladder, off it). Read by the stroke. */
    boolean climbs() { return climbing; }

    /**
     * On a ladder or vine with the next node above him: press the jump control. The game climbs a living thing that is jumping (or
     * pressed against a wall) up 0.2 a tick, and a vine has no collision to press against. Going down needs nothing: a climber falls
     * at most 0.15 a tick.
     */
    void climb(Path path) {
        climbing = false;
        if (path == null || path.isDone()) return;
        Node next = path.getNextNode();
        var to = new net.minecraft.core.BlockPos(next.x, next.y, next.z);
        climbing = mob.onClimbable() || mob.level().getBlockState(to).isLadder(mob.level(), to, mob);
        // Off the ground he glides on whatever speed he left it with (a climber's horizontal speed is held to .15, the air takes .91 of it
        // a tick): walked slowly onto a ladder he stays in its cell, run onto it he is a block past.
        var move = mob.getMoveControl();
        double x = move.getWantedX(), z = move.getWantedZ();
        var at = mob.level().getBlockState(mob.blockPosition());
        // On a ladder (or the open hatch over it) in the column of the next node, he holds off its plate (the cell's wall side, a hair from the centre): pressed
        // to it he would climb on his own (a collision with a wall climbs), up the ladder he is meant to go down.
        if (mob.onClimbable() && at.hasProperty(net.minecraft.world.level.block.LadderBlock.FACING) && next.x == mob.getBlockX() && next.z == mob.getBlockZ()) {
            Direction open = at.getValue(net.minecraft.world.level.block.LadderBlock.FACING);
            x = next.x + .5 + open.getStepX() * OFF_WALL; z = next.z + .5 + open.getStepZ() * OFF_WALL;
        }
        if (climbing) move.setWantedPosition(x, move.getWantedY(), z, SLOW);
        if (!mob.onClimbable()) return;
        if (!path.isDone() && path.getNextNode().y > mob.getY()) mob.getJumpControl().jump();
    }
}
