package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.AABB;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Where a wounded man in a mine begun again in a cave may shut himself in: the stand of his new stairs under a plug in the step over it, the niche below
 * the plug closed on every side by rock, with no mob in it. Only a young mine qualifies (a short staircase, no tunnels, he near its top): deeper in the mine
 * the niche is no niche, the tunnels run on, and what is in them is shut in with him. No hold qualifies: the retreat is the plain one
 * ({@link CompanionExpeditionRetreat}). Stateless: the memory of a look is the caller's.
 */
final class CompanionExpeditionShelter {
    /** The deepest route index (the entrance is 0) he stands at or holds, the most stands the mine has, and how near the route he must be (squared). */
    static final int DEEPEST = 6;
    /** How often, in ticks, a retreat or a fight looks again at whether the shelter holds. */
    static final int LOOK = 10;
    private static final int MAX_STANDS = 16, FROM_STEP = 3;
    private static final double NEAR_SQR = 25;

    private final CompanionWork w;

    CompanionExpeditionShelter(CompanionWork w) { this.w = w; }

    /** The entrance, then the stands down. */
    List<BlockPos> route() {
        if (!w.mine.exists()) return List.of();
        List<BlockPos> route = new ArrayList<>(w.mine.stands().size() + 1);
        route.add(w.mine.entrance());
        route.addAll(w.mine.stands());
        return route;
    }

    /**
     * The index in the route of the stand he shuts himself in at, from {@code at} (where he is on it), or -1 when it is no plan: not a mine begun again with a gap
     * in the way to the surface ({@link CompanionMineWay#out} stops at the entrance, in the cave), a long mine or one with tunnels, him far from the route
     * or burning, no block to plug with (a plug of his own stands there already is one), or no stand that is shut in rock on every side and clear of mobs.
     * The third stair is the first tried (the first lies in the cave's own floor), then the ones below it.
     */
    int hold(List<BlockPos> route, int at) {
        CompanionMineSite mine = w.mine;
        CompanionEntity owner = w.owner;
        int last = Math.min(route.size() - 1, DEEPEST);
        if (at < 0 || at > last || !mine.buried() || mine.stands().size() > MAX_STANDS || !mine.tunnels().isEmpty() || owner.isOnFire() || owner.isInLava()
                || route.get(at).distSqr(owner.blockPosition()) > NEAR_SQR || !(owner.level() instanceof ServerLevel level)
                || CompanionMineWay.out(mine, level, CompanionMineSite.wayUp(mine)).size() != CompanionMineSite.wayUp(mine).size()) return -1;
        boolean block = CompanionSeal.available(owner) > 0;
        for (int hold = Math.max(Math.max(at, 2), Math.min(last, FROM_STEP)); hold <= last; hold++) {
            BlockPos plug = route.get(hold - 1).above();
            // With no block in the bag the plug of his own must stand in its cell still, not be recorded over air.
            if (!stairway(route, hold) || !block && !(mine.temporary().contains(plug) && level.getBlockState(plug).isCollisionShapeFullBlock(level, plug))) continue;
            List<BlockPos> niche = niche(level, route, hold);
            if (niche != null && !foeIn(level, route, at, hold, niche)) return hold;
        }
        return -1;
    }

    /** The hold is still sound from where he is: shut in rock still, and no mob in the niche, in the plug's cell or on the stairs down to them. */
    boolean holds(List<BlockPos> route, int hold) {
        if (!(w.owner.level() instanceof ServerLevel level)) return false;
        List<BlockPos> niche = niche(level, route, hold);
        return niche != null && !foeIn(level, route, CompanionExpeditionRetreat.closest(route, w.owner.blockPosition()), hold, niche);
    }

    /** One block's step down from the stand before to the hold's step and from it to the stand he holds, each one cell on the level and one down: the plug over the step shuts the way, not a gap beside it. */
    private static boolean stairway(List<BlockPos> route, int hold) {
        for (int i = hold - 1; i <= hold; i++) if (route.get(i - 1).getY() != route.get(i).getY() + 1 || route.get(i - 1).distManhattan(route.get(i)) != 2) return false;
        return true;
    }

    /**
     * The cells he would be shut in with: those open ones reached from the stand he holds without passing the plug (the head cell of the step before it), or null
     * when any of them opens, to a side, up or down, on a cell that is not his own stair (a cave, a gap, a pocket, water) or on a chunk not loaded.
     */
    private List<BlockPos> niche(ServerLevel level, List<BlockPos> route, int hold) {
        BlockPos plug = route.get(hold - 1).above();
        Set<BlockPos> own = new HashSet<>();
        own.add(route.get(hold - 1));
        for (int i = hold; i < route.size(); i++) own.addAll(CompanionShaftPlan.column(route.get(i)));
        List<BlockPos> reached = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        seen.add(route.get(hold));
        queue.add(route.get(hold));
        while (!queue.isEmpty()) {
            BlockPos at = queue.poll();
            reached.add(at);
            for (Direction side : Direction.values()) {
                BlockPos next = at.relative(side);
                if (next.equals(plug) || seen.contains(next)) continue;
                if (!level.hasChunkAt(next)) return null;
                if (level.getBlockState(next).isCollisionShapeFullBlock(level, next)) continue;
                if (!own.contains(next)) return null;
                seen.add(next);
                queue.add(next);
            }
        }
        return reached;
    }

    /** A hostile mob (a slime too) in the niche, in the plug's cell, or on the stairs between him (at {@code from}) and the hold. */
    private boolean foeIn(ServerLevel level, List<BlockPos> route, int from, int hold, List<BlockPos> niche) {
        List<BlockPos> cells = new ArrayList<>(niche);
        cells.add(route.get(hold - 1).above());
        for (int i = Math.max(from, -1) + 1; i < hold; i++) cells.addAll(CompanionShaftPlan.column(route.get(i)));
        AABB box = null;
        for (BlockPos cell : cells) box = box == null ? new AABB(cell) : box.minmax(new AABB(cell));
        for (Mob mob : level.getEntitiesOfClass(Mob.class, box.inflate(1), foe -> foe instanceof Enemy && foe.isAlive() && !foe.isNoAi())) {
            for (BlockPos cell : cells) if (mob.getBoundingBox().intersects(new AABB(cell))) return true;
        }
        return false;
    }
}
