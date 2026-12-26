package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;

/**
 * The walk over a bridge he lays on his way (CompanionMoves.lay), one for each navigation, as a player does it: down on the edge of what
 * already holds him, crouching, he looks under the edge, lays one block from his bag before him, steps onto it and lays the next. Each is a real
 * block of his, with the swing and the sound (CompanionLava.lay), and stays there. Held at the edge while he crouches, whatever is under it
 * (CompanionLava.heldAtEdge).
 */
final class CompanionBridge {
    /** The speed modifier of a crouched step: a mob's pace goes by its square, and a player crouching walks at three tenths of his pace. */
    private static final double CROUCHED = .55;
    /** From the centre of the last cell that holds him: where he lays the next block from, and where he walks to till then. */
    private static final double LAYS_AT = .4, EDGE = .62, LOW_EDGE = .1;
    /** Something alive stands where the block goes (a strider in the lava): it is waited out this long. */
    private static final int WAIT = 100;

    private boolean crouches;
    private int waited;

    boolean crouches() { return crouches; }

    /** Called by the navigation each tick; true when the tick was his (the path is not followed this tick). */
    boolean tick(CompanionNavigation nav, CompanionEntity c, ServerLevel level, Path path) {
        int at = path == null || path.isDone() ? 0 : path.getNextNodeIndex();
        if (at == 0 || !(path.getNode(at) instanceof CompanionNodeEvaluator.Laid next)) { rise(c); return false; }
        if (!crouches) { crouches = true; waited = 0; }
        if (c.getPose() == Pose.STANDING) c.setPose(Pose.CROUCHING);
        var from = path.getNode(at - 1);
        // A way searched anew while he hung over the end of his bridge starts in the air beside its last block: that block first.
        boolean hangs = c.onGround() && missing(level, from.asBlockPos().below());
        BlockPos cell = (hangs ? from : next).asBlockPos().below();
        if (!missing(level, cell)) { waited = 0; return false; }
        int dx = next.x - from.x, dz = next.z - from.z;
        double x = c.getX() - from.x - .5, z = c.getZ() - from.z - .5, along = x * dx + z * dz, aside = Math.abs(x * dz + z * dx);
        // A fight since the way was searched, or fewer blocks in his bag than there are cells ahead (given to the player): not one laid, and no
        // step over the edge; the way is searched again. So is one he is not by any more.
        if (c.getTarget() != null || CompanionLava.plugsCarried(c) < ahead(level, path, at) || Math.abs(along) > 1.6 || aside > 1.6 || waited > WAIT) return stop(nav, c);
        c.getLookControl().setLookAt(cell.getX() + .5, cell.getY() + .5, cell.getZ() + .5, 30, 40);
        // On soul sand or a slab his feet are under the lava's surface beside: he keeps his body off the lava's cell and lays from there.
        boolean low = c.getY() < cell.getY() + .99;
        double edge = low ? LOW_EDGE : EDGE;
        c.getMoveControl().setWantedPosition(from.x + .5 + dx * edge, c.getY(), from.z + .5 + dz * edge, CROUCHED);
        waited++;
        if (!hangs && (along < (low ? 0 : LAYS_AT) || aside > (low ? .18 : .35) || !c.onGround())) return true;
        if (!level.getEntitiesOfClass(LivingEntity.class, new AABB(cell), LivingEntity::isAlive).isEmpty()) return true;
        return !nav.layOwn(cell, () -> CompanionLava.lay(c, level, cell)) && stop(nav, c);
    }

    /**
     * His legs stopped on the bridge: the step he was steering to is forgotten too. It lies over what is not laid yet, and a place he steers to
     * himself is one no edge holds him from (CompanionLava.steersOver).
     */
    void halt(Mob mob) {
        if (crouches) mob.getMoveControl().setWantedPosition(mob.getX(), mob.getY(), mob.getZ(), CROUCHED);
    }

    /** Off the bridge slowly too: no faster than he lays it. */
    void slow(Mob mob) {
        var move = mob.getMoveControl();
        if (move.hasWanted()) move.setWantedPosition(move.getWantedX(), move.getWantedY(), move.getWantedZ(), CROUCHED);
    }

    /** No floor yet: lava, or air over a drop. */
    static boolean missing(ServerLevel level, BlockPos cell) { return level.getBlockState(cell).getCollisionShape(level, cell).isEmpty(); }

    /** The blocks the bridge he is at still takes to its end, from this cell of the way on. */
    private static int ahead(ServerLevel level, Path path, int at) {
        int count = 0;
        for (int i = at; i < path.getNodeCount() && path.getNode(i) instanceof CompanionNodeEvaluator.Laid; i++) if (missing(level, path.getNode(i).asBlockPos().below())) count++;
        return count;
    }

    private boolean stop(CompanionNavigation nav, CompanionEntity c) { nav.stop(); rise(c); return true; }

    private void rise(CompanionEntity c) {
        if (!crouches) return;
        halt(c);
        crouches = false;
        if (c.getPose() == Pose.CROUCHING) c.setPose(Pose.STANDING);
    }
}
