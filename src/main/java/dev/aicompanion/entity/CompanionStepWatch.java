package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/**
 * Whether the step of the way he walks goes through (ticket 81). Pushed off his way (a current, a blow, a slip), he is still counted at the
 * node he passed and walks from where he is straight into the wall beside the next one. A second without coming closer to it: back to the
 * node before, to its middle this time. Not helped: the way is given up and searched again from where he stands. The count is its own: the
 * same way given again (CompanionWork gives it every tick) does not begin it anew, as it does the game's.
 */
final class CompanionStepWatch {
    /** Ticks without coming {@link #PROGRESS} closer: on a step, and on the way back to the node before it. */
    private static final int BACK_AFTER = 20, GIVE_UP_AFTER = 40;
    /** A step that jams again within this many ticks is not walked back from once more. */
    private static final int AGAIN = 200;
    /** The journal gets one event of each kind (back, search) in this many ticks at the most. */
    private static final int REPORTS = 100;
    private static final double PROGRESS = .05, MIDDLE = .2;

    private final Mob mob;
    private long seen, jammedAt, backReportedAt = -REPORTS, searchReportedAt = -REPORTS;
    private int x, y, z, still;
    private double best;
    private Node back;
    private BlockPos jammed;

    CompanionStepWatch(Mob mob) { this.mob = mob; }

    /** He walks back to this node: it counts as reached only in its middle ({@link #reached}), not at its edge as the game has it. */
    boolean holds(Path path) { return back != null && !path.isDone() && path.getNextNode() == back; }

    boolean reached(Path path) {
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
        if (++still < (node == back ? GIVE_UP_AFTER : BACK_AFTER)) return false;
        // Someone stands where he steps: they are waited for or gone round, the way is not at fault.
        if (!mob.level().getEntities(mob, mob.getBoundingBox().expandTowards(new Vec3(dx, 0, dz).normalize().scale(.5)),
                other -> other instanceof LivingEntity && other.isAlive()).isEmpty()) {
            still = 0;
            return false;
        }
        boolean again = jammed != null && now - jammedAt < AGAIN && jammed.equals(node.asBlockPos());
        int index = path.getNextNodeIndex();
        if (node != back && !again) {
            if (index > 0) {
                report(path, "back", now);
                jammed = node.asBlockPos();
                jammedAt = now;
                back = path.getNode(index - 1);
                path.setNextNodeIndex(index - 1);
                return false;
            }
            // No node before the first one: as long as both stages together.
            if (still < BACK_AFTER + GIVE_UP_AFTER) return false;
        }
        report(path, "search", now);
        back = null;
        jammed = null;
        still = 0;
        return true;
    }

    /** After a pause the nearest he was before it is no measure: he may have been moved off and walk back. */
    private void afresh() {
        still = 0;
        best = Double.MAX_VALUE;
    }

    private void report(Path path, String action, long now) {
        boolean search = action.equals("search");
        if (now - (search ? searchReportedAt : backReportedAt) < REPORTS || !(mob instanceof CompanionEntity c)) return;
        if (search) searchReportedAt = now; else backReportedAt = now;
        int next = path.getNextNodeIndex();
        dev.aicompanion.CompanionDiagnostics.event(c.diagnosticTrace(), "step_jammed", "entity", c.getUUID(), "feet", c.position(),
                "from", next > 0 ? path.getNodePos(next - 1) : c.blockPosition(), "to", path.getNodePos(next), "target", path.getTarget(),
                "water", c.isInWater(), "collided", c.horizontalCollision, "action", action);
    }
}
