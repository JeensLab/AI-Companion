package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * «Куда идёшь?»: the answer built on the server from what he really does now, with no model. The destination is the one he set himself
 * ({@code movementIntent} while he works, the far walk's goal); the distance is what is left from where he stands.
 * What the facts do not name is not named: a walk of unknown destination says what he is doing, without a place or a distance.
 */
public final class CompanionWhereGoing {
    /** The plan-step name of the local command «companion where_going»; the model never asks it. */
    public static final String ACTION = "where_going";
    /** A far walk whose goal is closer than this is no walk: it is only not reset yet. */
    private static final double ARRIVED = 4;

    private CompanionWhereGoing() { }

    static String answer(CompanionEntity c, ServerPlayer player) {
        LivingEntity enemy = c.getTarget();
        boolean fighting = enemy != null && enemy.isAlive();
        BlockPos goal = c.travel().goal();
        var work = c.work;
        boolean working = work.isActive() && work.job != null;
        // Only a goal he set himself: the end of the leg the navigation walks now is not where he is going, a far goal is walked in legs.
        BlockPos intent = c.movementIntent != null && (working || c.gatheringLogs || c.gatheringDirt || c.loot.hasPending()) ? c.movementIntent : null;
        BlockPos dest = fighting ? enemy.blockPosition() : intent != null ? intent : goal;
        boolean walking = !c.getNavigation().isDone() || goal != null && c.distanceToSqr(Vec3.atCenterOf(goal)) > ARRIVED * ARRIVED;
        if (c.isSleeping()) return "Никуда, сплю.";
        if (!walking) return standing(c, fighting ? enemy : null, working);
        if (fighting) return with("За врагом «" + enemy.getName().getString() + "»", c, dest);
        if (working && work.job == CompanionWork.Job.PLACE && work.placeGoal != null)
            return with(work.placeHome ? "Домой" : "К метке «" + work.placeName + "»", c, work.placeGoal);
        if (c.roaming && !working) return "Гуляю, особой цели нет.";
        if (working) {
            // The player is the goal of a walk with a hand-over and of the call; the stage names the rest, the order is the fallback.
            if (work.job == CompanionWork.Job.COME || work.job == CompanionWork.Job.GIVE || work.phase == CompanionWork.Phase.HAND) return "К тебе.";
            if (dest == null) return "Иду выполнять " + CompanionWorkText.jobName(work) + ".";
            if (work.phase == CompanionWork.Phase.WOOD) return with("За деревом", c, dest);
            if (work.phase == CompanionWork.Phase.MINE && work.job == CompanionWork.Job.STONE) return with("За камнем", c, dest);
            if (work.phase == CompanionWork.Phase.ORE && work.job == CompanionWork.Job.ORE) return with("К руде «" + work.ore.oreName + "»", c, dest);
            if (work.phase == CompanionWork.Phase.STORE || work.phase == CompanionWork.Phase.SORT) return with("К сундуку", c, dest);
            return with("Иду выполнять " + CompanionWorkText.jobName(work), c, dest);
        }
        if (c.following && (dest == null || dest.distSqr(player.blockPosition()) <= 36)) return "К тебе.";
        if (c.gatheringLogs) return with("За деревом", c, dest);
        if (c.gatheringDirt) return with("Иду собирать " + c.gathering.ground.accusative(), c, dest);
        if (c.deathTrip.active()) return with("За своими вещами", c, dest);
        if (c.loot.hasPending()) return with("За выпавшими вещами", c, dest);
        return dest == null ? "Иду, но куда именно, не скажу." : with("Иду по делу", c, dest);
    }

    /** Not walking: «Никуда», and the honest reason he is where he is. */
    private static String standing(CompanionEntity c, LivingEntity enemy, boolean working) {
        if (enemy != null) return "Никуда, дерусь с «" + enemy.getName().getString() + "».";
        if (working) return "Никуда, я на месте: выполняю " + CompanionWorkText.jobName(c.work) + ".";
        if (c.gatheringLogs) return "Никуда, я на месте: рублю дерево.";
        if (c.gatheringDirt) return "Никуда, я на месте: собираю " + c.gathering.ground.accusative() + ".";
        if (c.protecting) return "Никуда, охраняю тебя.";
        if (c.roaming) return "Никуда, осматриваюсь.";
        return c.following ? "Никуда, я рядом с тобой." : "Никуда, стою рядом.";
    }

    /** «К сундуку, 40 блоков.»: the blocks left from where he stands, or only the place where the destination is not known. */
    private static String with(String where, CompanionEntity c, BlockPos dest) {
        if (dest == null) return where + ".";
        int blocks = (int) Math.round(Math.sqrt(c.distanceToSqr(Vec3.atCenterOf(dest))));
        return where + ", " + blocks + " " + CompanionCourse.blocksWord(blocks) + ".";
    }
}
