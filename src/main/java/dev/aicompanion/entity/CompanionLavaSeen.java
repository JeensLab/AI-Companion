package dev.aicompanion.entity;

import dev.aicompanion.CompanionDiagnostics;
import dev.aicompanion.terrain.LandmarkMemory;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The obsidian step of a big goal goes by itself to lava he has seen with his own eyes (LandmarkObserver), when none is about him
 * (ticket 277). He walks on foot to where he stood when he saw it; a place with no way to it, or with no lava he can use, is
 * forgotten and the next one taken. A plain order of the player never goes: it names the place and waits for «веди туда».
 */
final class CompanionLavaSeen {
    /**
     * As far as he goes for it, straight from where he stands: half a minute or so each way at a walk, inside the ten chunks the
     * game keeps awake about a player who is near, and well short of a night.
     */
    static final int FAR = 128;
    private final CompanionWork w;
    /** The sighting he walks to or has just walked to; whether the walk is over. */
    private LandmarkMemory.Entry going;
    private boolean there;
    /** The work order he has said he is going for: said once, however many places it takes. */
    private long told;

    CompanionLavaSeen(CompanionWork w) { this.w = w; }

    /** A step of a goal, with a sighting near enough: the plan may count on lava (CompanionBag.obtainPlan). */
    static boolean goes(CompanionEntity c) {
        return c.getOwnerId() != null && CompanionAgenda.running(c.getOwnerId()) && c.level() instanceof ServerLevel level && nearest(c, level) != null;
    }

    /** The nearest sighting of lava here worth the walk, or null. One that shows no lava any more (where it is loaded) is forgotten. */
    private static LandmarkMemory.Entry nearest(CompanionEntity c, ServerLevel level) {
        if (!c.places.landscapeUnderstanding() || level.dimensionType().ultraWarm()) return null;
        LandmarkMemory.Entry best = null;
        for (var seen : c.landmarks().all(level.dimension().location().toString(), "lava")) {
            if (level.hasChunkAt(seen.pos()) && !(level.getBlockState(seen.pos()).is(Blocks.LAVA) && level.getFluidState(seen.pos()).isSource())) {
                c.landmarks().forget(seen);
                continue;
            }
            double far = seen.viewpoint().distSqr(c.blockPosition());
            if (far <= (double) FAR * FAR && (best == null || far < best.viewpoint().distSqr(c.blockPosition()))) best = seen;
        }
        return best;
    }

    /** The lava sources level with this one and joined to it, open to the air: passed over together when there is no way to them. */
    static Set<BlockPos> pond(ServerLevel level, BlockPos lava, int cap) {
        Set<BlockPos> cells = new HashSet<>();
        ArrayDeque<BlockPos> next = new ArrayDeque<>(List.of(lava));
        while (!next.isEmpty() && cells.size() < cap) {
            BlockPos cell = next.poll();
            if (cells.contains(cell) || !level.hasChunkAt(cell) || !level.getFluidState(cell).isSourceOfType(net.minecraft.world.level.material.Fluids.LAVA)) continue;
            cells.add(cell.immutable());
            for (Direction side : Direction.Plane.HORIZONTAL) next.add(cell.relative(side));
        }
        return cells;
    }

    /** One tick of the walk; false once there is nothing left to walk and the lava may be looked for. */
    boolean walking() {
        if (going == null || there) return false;
        CompanionTravel.Step step = w.route.legs(going.viewpoint(), 2);
        if (step == CompanionTravel.Step.WALKING) {
            w.owner.workStatus("Иду к лаве, которую видел.");
            return true;
        }
        // Over either way: a walk that gives up a step short of the place has still brought him to the lava; the search says.
        w.route.legsEnd(step == CompanionTravel.Step.NEAR);
        there = true;
        return false;
    }

    /**
     * No lava about him that he can use: the sighting he has come to is spent, the next is set out for. True while there is one;
     * only in a goal's step, and only with his water in the bag.
     */
    boolean next(ServerLevel level) {
        CompanionEntity c = w.owner;
        if (there) forget();
        if (c.getOwnerId() == null || !CompanionAgenda.running(c.getOwnerId()) || w.items.countCarried(Items.WATER_BUCKET) == 0) return false;
        going = nearest(c, level);
        if (going == null) return false;
        w.resetApproach();
        if (told != c.activeWorkId()) c.autonomySay("Схожу к лаве, которую видел.", false);
        told = c.activeWorkId();
        CompanionDiagnostics.event(c.diagnosticTrace(), "obsidian_lava_seen_trip", "lava", going.pos().toShortString(), "from", c.blockPosition().toShortString());
        return true;
    }

    /** No way to it, or nothing there he can use. */
    private void forget() {
        CompanionDiagnostics.event(w.owner.diagnosticTrace(), "obsidian_lava_forgotten", "lava", going.pos().toShortString(), "at", w.owner.blockPosition().toShortString());
        w.owner.landmarks().forget(going);
        stop();
    }

    /** The order begins or ends, or lava was found: no trip. */
    void stop() {
        if (going != null && !there) w.route.legsEnd(false);
        going = null;
        there = false;
    }
}
