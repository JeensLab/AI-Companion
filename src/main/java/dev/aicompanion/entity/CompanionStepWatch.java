package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/**
 * Whether the step of the way he walks goes through (ticket 81). Pushed off his way (a current, a blow, a slip), he is still counted at the
 * node he passed and walks from where he is straight into the wall beside the next one. A second without coming closer to it: the way is
 * given up and searched again from where he stands, and on the new way he comes to the cell that jammed him through the middle of the one before. The count is its own: the same way given again (CompanionWork gives it every tick)
 * does not begin it anew, as it does the game's.
 */
final class CompanionStepWatch {
    /**
     * Ticks without coming {@link #PROGRESS} closer before the way is given up. Given up again soon after, it is waited for twice as
     * long each time, to {@link #LONGEST}: a jam no search helps with costs six searches a minute at the most.
     */
    private static final int WAIT = 20, LONGEST = 200;
    /** This many ticks after the last search given up, the next one waits {@link #WAIT} again. */
    private static final int FORGOTTEN = 600;
    private static final double PROGRESS = .05, MIDDLE = .2;

    private final Mob mob;
    private long seen, searchedAt = -FORGOTTEN;
    private int x, y, z, still, wait = WAIT;
    private double best;
    private BlockPos jammed;

    CompanionStepWatch(Mob mob) { this.mob = mob; }

    /**
     * On the way into the cell that jammed him, the node before it counts only from its middle: at its edge, as the game has it, he walked
     * from there into the same wall again (the door beside a current). Nothing is walked back to. For a while after that search only, and never in a fight.
     */
    boolean holds(Path path) {
        if (jammed == null || seen - searchedAt >= FORGOTTEN || mob.getTarget() != null || path == null || path.isDone() || path.getNextNodeIndex() + 1 >= path.getNodeCount()) return false;
        Node after = path.getNode(path.getNextNodeIndex() + 1);
        return after.x == jammed.getX() && after.y == jammed.getY() && after.z == jammed.getZ();
    }

    boolean centred(Path path) {
        Node node = path.getNextNode();
        return Math.abs(mob.getX() - node.x - .5) <= MIDDLE && Math.abs(mob.getZ() - node.z - .5) <= MIDDLE && Math.abs(mob.getY() - node.y) < 1;
    }

    /** One tick of a walk the game's path following has the lead of; true: the way does not go through, it is to be searched anew. */
    boolean tick(Path path, double speed, long now) {
        // Ticks he dug, laid a bridge or stood at an iron door did not come here: the count begins anew after them.
        if (now - seen > 1) afresh();
        seen = now;
        if (path == null || path.isDone() || speed <= 0 || mob.isPassenger() || mob.getTarget() != null || mob.isUsingItem()) {
            afresh();
            return false;
        }
        // In the air a tick is not counted and nothing is forgotten: one jumping at what stops him is jammed all the same.
        if (!(mob.onGround() || mob.isInWater() || mob.isInLava() || mob.onClimbable())) return false;
        Node node = path.getNextNode();
        double dx = node.x + .5 - mob.getX(), dy = node.y - mob.getY(), dz = node.z + .5 - mob.getZ();
        double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (node.x != x || node.y != y || node.z != z) {
            x = node.x; y = node.y; z = node.z;
            best = distance;
            still = 0;
            return false;
        }
        if (distance < best - PROGRESS) { best = distance; still = 0; return false; }
        if (now - searchedAt >= FORGOTTEN) wait = WAIT;
        if (++still < wait) return false;
        still = 0;
        // Someone stands where he steps: they are waited for or gone round, the way is not at fault. Not who rides on him or stands behind.
        if (!mob.level().getEntities(mob, mob.getBoundingBox().move(new Vec3(dx, 0, dz).normalize().scale(.5)),
                other -> other instanceof LivingEntity && other.isAlive() && other.getVehicle() != mob).isEmpty()) return false;
        searchedAt = now;
        jammed = node.asBlockPos();
        report(path);
        wait = Math.min(wait * 2, LONGEST);
        return true;
    }

    /** After a pause the nearest he was before it is no measure: he may have been moved off and walk back. */
    private void afresh() {
        still = 0;
        best = Double.MAX_VALUE;
    }

    private void report(Path path) {
        if (!(mob instanceof CompanionEntity c)) return;
        int next = path.getNextNodeIndex();
        dev.aicompanion.CompanionDiagnostics.event(c.diagnosticTrace(), "step_jammed", "entity", c.getUUID(), "feet", c.position(),
                "from", next > 0 ? path.getNodePos(next - 1) : c.blockPosition(), "to", path.getNodePos(next), "target", path.getTarget(),
                "water", c.isInWater(), "collided", c.horizontalCollision, "waited", wait);
    }
}
