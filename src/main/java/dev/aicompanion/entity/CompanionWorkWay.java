package dev.aicompanion.entity;

import static dev.aicompanion.entity.CompanionWork.*;

import dev.aicompanion.terrain.LandmarkMemory;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Movement rules and the outcome of an order that has stopped making progress. */
final class CompanionWorkWay {
    private CompanionWorkWay() { }

    /** Busy with a block, or on a scaffold column (climbing, standing, coming down): the pickup of drops from the ground does not start then (CompanionLoot.canChase). */
    static boolean swinging(CompanionWork w) { return w.breaking.swinging() || w.foundation.onScaffold() || w.job == Job.HOUSE && w.templateJob && w.templateHouse.scaffolding(); }

    static boolean allowsRouteRecovery(CompanionWork w) {
        // Inside our own stair descent, walls around and the next cell above are the plan, not a trap. The generic
        // escape used to fill those stairs with soil and break their steps. It acts only once the walk back is confirmed gone.
        if (w.survey != null || w.guide != null || w.caveExit != null || w.rowing != null || w.roomEntry != null) return false;
        if (w.isActive() && w.phase == Phase.MINE && !w.quarrySupports.isEmpty() && !w.returnRouteBlocked) return false;
        // The own ore tunnel is the same: its walls are not a trap, and the way back is the tunnel itself.
        if (w.isActive() && w.phase == Phase.ORE && w.oreExit != null) return false;
        // The mine expedition walks and digs its own cells: its walls are the plan, not a trap, unless rock shuts the climb.
        if (w.isActive() && w.job == Job.EXPEDITION) return w.expedition.cuttingOut();
        // The stairs cut up to a player who stands higher are the plan too, and those down to the stronghold.
        if (w.isActive() && (w.handOver.climb.running() || w.job == Job.COURSE && w.course.under.active())) return false;
        // Roofs and crowns are interaction targets, not movement destinations.
        return !w.isActive() || w.job != Job.HOUSE && w.job != Job.PEN && w.phase != Phase.WOOD
                || w.workOrigin != null && w.owner.getY() < w.workOrigin.getY() - 1.25;
    }

    /** Packing a field bench can time out after the order itself has already succeeded. */
    static boolean stalled(CompanionWork w) {
        if (!w.progress.timedOut()) return false;
        String doing = w.owner.getLastTaskResult().strip();
        if (doing.endsWith(".")) doing = doing.substring(0, doing.length() - 1);
        dev.aicompanion.CompanionDiagnostics.event(w.owner.diagnosticTrace(), "work_stalled", "entity", w.owner.getUUID(), "w.job", w.job, "w.phase", w.phase,
                "status", doing, "seconds", STALL_TICKS / 20, "position", w.owner.blockPosition(), "state", w.diagnosticState());
        if (w.phase == Phase.PACK && w.packResult != null) {
            String left = w.packTarget == null ? "" : " Походный верстак оставил на " + w.packTarget.toShortString() + ".";
            w.packTarget = null;
            w.finish(new CompanionActionResult(w.packResult.success(), w.packResult.message() + left, w.packResult.status(), w.packResult.evidence())); return true;
        }
        w.finish(CompanionActionResult.blocked("Полторы минуты стоял без продвижения" + (doing.isEmpty() ? "" : ": «" + doing + "»")
                + ". Остановился, вещи у меня." + w.expedition.leftOpen()));
        return true;
    }
}
