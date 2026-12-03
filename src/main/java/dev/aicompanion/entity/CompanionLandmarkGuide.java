package dev.aicompanion.entity;

import dev.aicompanion.terrain.LandmarkMemory;
import dev.aicompanion.terrain.LandmarkObserver;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;

import java.util.Set;

/** Lead the owner to a remembered landmark or near the player's saved death position. */
final class CompanionLandmarkGuide {
    private static final int MAX_LEAD = 16, REJOIN = 8, SHOW_DISTANCE = 6;
    private static final int JOIN_DIVE_DISTANCE = 4, SHOW_DIVE_DISTANCE = 3;
    private final CompanionWork work;
    private final LandmarkMemory.Entry landmark;
    private final GlobalPos death;
    private final String dimension;
    private final BlockPos viewpoint;
    private long waitingSince = -1;
    private long finalStepUntil = -1;
    private long divingSince = -1;

    CompanionLandmarkGuide(CompanionWork work, LandmarkMemory.Entry landmark) {
        this.work = work;
        this.landmark = landmark;
        death = null;
        dimension = landmark.dimension();
        viewpoint = landmark.viewpoint();
    }

    CompanionLandmarkGuide(CompanionWork work, GlobalPos death) {
        this.work = work;
        this.death = death;
        landmark = null;
        dimension = death.dimension().location().toString();
        viewpoint = death.pos();
    }

    String label() { return landmark == null ? "место твоей смерти" : landmark.label(); }

    BlockPos diveTarget() { return divingSince < 0 ? null : viewpoint; }

    void tick(ServerLevel level) {
        CompanionEntity c = work.owner;
        var player = c.getOwnerPlayer();
        if (player == null || player.level() != level || !dimension.equals(level.dimension().location().toString())) {
            work.finish(false, "Мы в разных местах. Остановился.");
            return;
        }
        if (death != null && !player.isAlive()) {
            work.finish(CompanionActionResult.cancelled("Остановился по дороге к месту смерти."));
            return;
        }
        if (death != null && !CompanionPlayerDeaths.enabled(player)) {
            work.finish(CompanionActionResult.blocked(CompanionPlayerDeaths.DISABLED));
            return;
        }
        if (c.fighting()) { divingSince = -1; return; }
        boolean underwater = death != null && level.hasChunkAt(viewpoint) && level.getFluidState(viewpoint).is(FluidTags.WATER)
                && level.getFluidState(viewpoint.above()).is(FluidTags.WATER);
        double reach = underwater ? .9 : 1.6;
        boolean near = c.distanceToSqr(viewpoint.getCenter()) <= reach * reach;
        int limit = near && !underwater ? SHOW_DISTANCE : waitingSince >= 0 ? REJOIN : MAX_LEAD;
        if (c.distanceToSqr(player) > limit * limit || !underwater && near && !c.hasLineOfSight(player)) {
            waitForPlayer(level, c, player, "Остановился, жду тебя. Подойди поближе.");
            return;
        }
        if (underwater) {
            approachUnderwater(level, c, player, near);
            return;
        }
        resumeWalking(c);
        divingSince = -1;
        if (!near) {
            if (work.route.legs(viewpoint, reach) == CompanionTravel.Step.FAILED)
                work.finish(false, death == null ? "Помню, где это было, но до места осмотра сейчас не добраться."
                        : "До места смерти сейчас не добраться.");
            return;
        }
        work.route.legsEnd(true);
        if (death != null) {
            showDeathPlace(level, c);
            return;
        }
        c.lookAt(EntityAnchorArgument.Anchor.EYES, landmark.pos().getCenter());
        if (LandmarkObserver.stillVisible(c, landmark.kind(), landmark.pos())) {
            c.swing(InteractionHand.MAIN_HAND);
            work.finish(true, "Вот, посмотри сюда. Вижу " + landmark.label() + ".");
            return;
        }
        // A corner or the lip of a bank can hide the landmark even one block short of the original viewpoint.
        if (!c.blockPosition().equals(landmark.viewpoint()) && takeFinalStep(level)) return;
        if (LandmarkObserver.visiblyGone(c, landmark.kind(), landmark.pos())) {
            c.landmarks().forget(landmark);
            work.finish(false, "Мы у места, где я видел " + landmark.label() + ". Здесь всё изменилось.");
        } else {
            work.finish(false, "Мы у места, где я видел " + landmark.label() + ". Отсюда сейчас не разглядеть.");
        }
    }

    private void waitForPlayer(ServerLevel level, CompanionEntity c, ServerPlayer player, String message) {
        divingSince = -1;
        if (waitingSince < 0) {
            waitingSince = level.getGameTime();
            work.route.stop();
            c.travel().reset();
            finalStepUntil = -1;
            c.workStatus(message);
        }
        c.getLookControl().setLookAt(player, 30, 30);
        if (level.getGameTime() - waitingSince >= 20 * 60)
            work.finish(false, "Ты отстал. Я остановился и пока не показал место.");
    }

    private void resumeWalking(CompanionEntity c) {
        if (waitingSince < 0) return;
        waitingSince = -1;
        c.workStatus("Идём дальше.");
    }

    private void approachUnderwater(ServerLevel level, CompanionEntity c, ServerPlayer player, boolean near) {
        BlockPos surface = diveSurface(level, c);
        if (surface == null) {
            work.finish(false, "До места смерти не добраться безопасно. Над ним нет близкого выхода к воздуху.");
            return;
        }
        var point = viewpoint.getCenter();
        double dx = point.x - c.getX(), dz = point.z - c.getZ();
        boolean swimming = c.isInWater();
        if (dx * dx + dz * dz > 1.5 * 1.5 || !swimming || c.getY() > surface.getY() + 1.5) {
            divingSince = -1;
            resumeWalking(c);
            if (work.route.legs(surface, swimming ? 1.3 : .6) == CompanionTravel.Step.FAILED)
                work.finish(false, "Не могу доплыть до места над точкой смерти.");
            return;
        }
        if (near && player.isEyeInFluid(FluidTags.WATER) && player.distanceToSqr(point) <= SHOW_DIVE_DISTANCE * SHOW_DIVE_DISTANCE
                && c.hasLineOfSight(player)) {
            showDeathPlace(level, c);
            return;
        }
        // Keep the swimmer over the open column while the float goal controls depth.
        c.setDeltaMovement(dx * .12, c.getDeltaMovement().y, dz * .12);
        if (divingSince < 0) {
            if (!player.isInWater() || c.distanceToSqr(player) > JOIN_DIVE_DISTANCE * JOIN_DIVE_DISTANCE) {
                waitForPlayer(level, c, player, "Я над местом смерти. Подплыви ко мне.");
                return;
            }
            waitingSince = -1;
            divingSince = level.getGameTime();
            work.route.stop();
            work.route.legsEnd(true);
            c.workStatus("Ныряй за мной.");
        }
        if (level.getGameTime() - divingSince >= 160 || c.getAirSupply() <= CompanionSwimming.waterOverhead(c) * CompanionSwimming.TICKS_UP_A_BLOCK + 60) {
            work.finish(false, "Выныриваю. Место смерти пока не показал.");
            return;
        }
        c.getLookControl().setLookAt(point.x, point.y, point.z);
    }

    private BlockPos diveSurface(ServerLevel level, CompanionEntity c) {
        int maxDepth = (c.getMaxAirSupply() - 60) / (2 * CompanionSwimming.TICKS_UP_A_BLOCK);
        var cell = viewpoint.mutable();
        for (int depth = 0; depth <= maxDepth && !level.isOutsideBuildHeight(cell); depth++, cell.move(0, 1, 0)) {
            var state = level.getBlockState(cell);
            if (state.isAir()) return cell.below();
            if (!state.getFluidState().is(FluidTags.WATER) || !state.getCollisionShape(level, cell).isEmpty()) break;
        }
        return null;
    }

    private void showDeathPlace(ServerLevel level, CompanionEntity companion) {
        var point = death.pos().getCenter();
        var hit = level.clip(new ClipContext(companion.getEyePosition(), point, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, companion));
        if (hit.getType() != HitResult.Type.MISS && !hit.getBlockPos().equals(death.pos())) {
            work.finish(false, "Место смерти рядом, но отсюда его не видно.");
            return;
        }
        companion.lookAt(EntityAnchorArgument.Anchor.EYES, point);
        companion.swing(InteractionHand.MAIN_HAND);
        work.finish(true, "Вот здесь ты умер.");
    }

    private boolean takeFinalStep(ServerLevel level) {
        CompanionNavigation nav = (CompanionNavigation)work.owner.getNavigation();
        if (finalStepUntil < 0) {
            var path = nav.search(Set.of(landmark.viewpoint()), 0, 6);
            if (path == CompanionNavigation.BUSY) return true;
            if (path == null || !path.canReach() || path.getEndNode() == null ||
                    !path.getEndNode().asBlockPos().equals(landmark.viewpoint()) || !nav.moveTo(path, 1.0)) return false;
            finalStepUntil = level.getGameTime() + 40;
        }
        return !nav.isDone() && level.getGameTime() < finalStepUntil;
    }
}
