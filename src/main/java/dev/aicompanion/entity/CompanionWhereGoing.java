package dev.aicompanion.entity;

import dev.aicompanion.CompanionFailures;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * «Куда идёшь?»: the answer built on the server from what he really does now, with no model. Whether he walks is the navigation's
 * word (a far walk's goal counts only while its owner is alive: the work, the way back for his things, the follow), a place is named
 * only where the work itself holds it, and a distance only for such a place; what the facts do not name is not named.
 */
public final class CompanionWhereGoing {
    /** The plan-step name of the local command «companion where_going»; the model never asks it. */
    public static final String ACTION = "where_going";
    /** The item of «companion where_going now»: «что ты делаешь?», answered by {@link #now}. */
    public static final String NOW = "now";
    /** The item of «companion where_going here»: «где ты?», answered by CompanionWhereabouts. */
    public static final String HERE = "here";
    /** A far walk whose goal is closer than this is no walk: it is only not reset yet. */
    private static final double ARRIVED = 4;
    /** «companion where_going building <item>»: «где ближайшая деревня?», answered by CompanionSites. */
    public static final String BUILDING = "building ";
    /** Within this many blocks of the player he is «рядом»; farther, the answer says how far. */
    static final double NEAR = 8;
    private static final String NOT_LOADED = CompanionFailures.COMPANION_NOT_LOADED;

    private CompanionWhereGoing() { }

    /** The answer of the server to the question; he is not created or revived for it, and nothing of his work is touched. */
    static CompanionActionResult reply(CompanionEntity c, ServerPlayer player, String item) {
        // Dead and not back yet is not «not loaded»: the server knows he returns.
        if (c == null) {
            var memorial = CompanionMemorial.get(player.getServer());
            return CompanionActionResult.failed(!HERE.equals(item) || !memorial.awaitsReturn(player.getUUID()) ? NOT_LOADED
                    : memorial.awaitsLost(player.getUUID()) ? "Я пропал из мира, скоро вернусь к тебе." : "Я погиб, скоро вернусь к тебе.");
        }
        if (item != null && item.startsWith(BUILDING)) return CompanionSites.ask(c, player, item.substring(BUILDING.length()));
        // Before the check of the world: «где ты?» is exactly the question to answer from another one.
        if (HERE.equals(item)) return CompanionActionResult.ok(CompanionWhereabouts.answer(c, player));
        if (item != null && item.startsWith(CompanionRoad.ASKED)) return CompanionActionResult.ok(CompanionRoad.answer(c, player, item.substring(CompanionRoad.ASKED.length()).strip()));
        if (c.level() != player.level()) return c.errand.away() ? CompanionActionResult.ok("Я в Незере, по твоему поручению.") : CompanionActionResult.failed(CompanionAway.ELSEWHERE + ".");
        return CompanionActionResult.ok(NOW.equals(item) ? now(c, player) : answer(c, player));
    }

    private static String answer(CompanionEntity c, ServerPlayer player) {
        LivingEntity enemy = c.getTarget() != null && c.getTarget().isAlive() ? c.getTarget() : null;
        var work = c.work;
        boolean working = work.isActive() && work.job != null;
        BlockPos goal = c.travel().goal();
        // A far walk's goal is not reset by «стой» or a cancel: it says he walks only while something that walks is alive.
        boolean goalLive = goal != null && (working || c.following || c.deathTrip.active()) && c.distanceToSqr(Vec3.atCenterOf(goal)) > ARRIVED * ARRIVED;
        boolean walking = !c.getNavigation().isDone() || goalLive;
        if (c.isSleeping()) return "Никуда, сплю.";
        String posted = enemy == null && !working ? c.combat.post.doing() : null;
        if (posted != null) return posted;
        if (!walking) return standing(c, player, enemy, working);
        if (enemy != null) return with(working && work.job == CompanionWork.Job.GAME ? "За добычей" : "За врагом", enemy, c, enemy.blockPosition());
        if (working) return working(c, work);
        if (c.roaming) return "Гуляю, особой цели нет.";
        if (c.gatheringLogs) return "За деревом.";
        if (c.gatheringDirt) return "Иду собирать " + c.gathering.ground.accusative() + ".";
        if (c.deathTrip.active()) return "За своими вещами.";
        if (c.loot.hasPending()) return "За выпавшими вещами.";
        // To the player only when he is not near him: a walk that ends within a few blocks of him is some other errand.
        if ((c.following || c.protecting) && c.distanceTo(player) > ARRIVED) return "К тебе.";
        return "Иду, точного места не знаю.";
    }

    /** Walking at a task: the place only where the work holds that very place, the task by its name otherwise. */
    private static String working(CompanionEntity c, CompanionWork work) {
        var job = work.job;
        // The place is in the other dimension: a distance to it from here would mean nothing.
        if (job == CompanionWork.Job.PLACE && c.portals.leg.walking()) return with("К порталу", c, c.portals.leg.gate());
        if (job == CompanionWork.Job.PLACE && work.placeGoal != null) return with(work.placeHome ? "Домой" : "К метке «" + work.placeName + "»", c, work.placeGoal);
        // The player is the goal of a call and of a hand-over.
        if (job == CompanionWork.Job.COME || job == CompanionWork.Job.GIVE || work.phase == CompanionWork.Phase.HAND) return "К тебе.";
        // The walk of a stage names its target only while the movement intent really is the block the work chose (it is left behind
        // by the next stage: climbing out of an ore pit keeps the ore phase, with the exit as the intent).
        BlockPos target = work.target != null && work.target.equals(c.movementIntent) ? work.target : null;
        if (target != null) {
            if (job == CompanionWork.Job.STONE && work.phase == CompanionWork.Phase.MINE) return with("За камнем", c, target);
            if (job == CompanionWork.Job.ORE && work.phase == CompanionWork.Phase.ORE && work.ore != null) return with("К руде «" + work.ore.oreName + "»", c, target);
            if ((job == CompanionWork.Job.STORE || job == CompanionWork.Job.TAKE || job == CompanionWork.Job.SORT)
                    && (work.phase == CompanionWork.Phase.STORE || work.phase == CompanionWork.Phase.SORT)) return "К сундуку, " + blocks(c, target) + ".";
        }
        return "Иду, точного места не знаю: сейчас " + doing(work) + ".";
    }

    /**
     * «Что ты делаешь?»: what he does this moment, by the same facts as the walk's answer; nothing is made up or started. A long
     * goal or the pickaxe order answers only while it really works — a finished, deferred or paused one is no answer to «now»; with nothing else to
     * tell, the long goal that waits for the player's word is named after it.
     */
    static String now(CompanionEntity c, ServerPlayer player) {
        if (c.isSleeping()) return "Сплю.";
        if (CompanionAgenda.working(player)) {
            CompanionActionResult goal = CompanionAgenda.status(player, c);
            if (goal != null) return goal.message();
        }
        if (c.goals().state() == CompanionGoals.State.ACTIVE || c.goals().state() == CompanionGoals.State.PAUSED_COMBAT) return c.goals().status();
        LivingEntity enemy = c.getTarget() != null && c.getTarget().isAlive() ? c.getTarget() : null;
        boolean working = c.work.isActive() && c.work.job != null;
        if (enemy != null) return (working && c.work.job == CompanionWork.Job.GAME ? "Охочусь на «" : "Дерусь с «") + enemy.getName().getString() + "».";
        if (working) return "Сейчас " + doing(c.work) + ".";
        if (c.breathBet().active()) return "Засекаю, сколько ты продержишься под водой.";
        if (c.campfire().active()) return c.campfirePose() == CompanionCampfire.STANDING ? "Иду играть на гитаре." : "Играю на гитаре.";
        if (c.gatheringLogs) return "Рублю дерево.";
        if (c.gatheringDirt) return "Собираю " + c.gathering.ground.accusative() + ".";
        if (c.deathTrip.active()) return "Иду за своими вещами.";
        if (c.loot.hasPending()) return "Собираю выпавшие вещи.";
        if (c.combat.post.doing() != null) return c.combat.post.doing();
        if (c.protecting) return "Охраняю тебя." + CompanionRoad.waiting(c);
        if (c.roaming) return "Гуляю, осматриваюсь.";
        if (c.following) return (c.distanceTo(player) > NEAR ? "Иду к тебе." : "Ничем особенным, держусь рядом с тобой.") + CompanionRoad.waiting(c);
        return "Ничем, стою, жду." + CompanionRoad.waiting(c);
    }

    /** Not walking: «Никуда», and the honest reason he is where he is. */
    private static String standing(CompanionEntity c, ServerPlayer player, LivingEntity enemy, boolean working) {
        if (enemy != null) return "Никуда, дерусь с «" + enemy.getName().getString() + "».";
        if (working) return "Никуда не иду, сейчас " + doing(c.work) + ".";
        if (c.breathBet().active()) return "Никуда, засекаю твоё время под водой.";
        if (c.campfire().active()) return "Никуда, играю на гитаре.";
        if (c.gestures.sits()) return "Никуда, сижу отдыхаю.";
        if (c.gatheringLogs) return "Никуда не иду, рублю дерево.";
        if (c.gatheringDirt) return "Никуда не иду, собираю " + c.gathering.ground.accusative() + ".";
        if (c.distanceTo(player) > NEAR) return "Никуда, стою здесь, " + (int) Math.round(c.distanceTo(player)) + " " + CompanionCourse.blocksWord((int) Math.round(c.distanceTo(player))) + " от тебя.";
        if (c.protecting) return "Никуда, охраняю тебя.";
        if (c.roaming) return "Никуда, осматриваюсь.";
        return c.following ? "Никуда, я рядом с тобой." : "Никуда, стою рядом.";
    }

    /** What he does, after «сейчас»: the task's name is a noun in the accusative, so it follows a verb that takes it. */
    private static String doing(CompanionWork work) {
        String shown = work.guideLabel();
        return shown != null ? "показываю тебе " + shown : "делаю " + CompanionWorkText.jobName(work);
    }

    /** «К сундуку, 40 блоков.» is the part after the comma, from where he stands. */
    private static String blocks(CompanionEntity c, BlockPos dest) {
        int blocks = (int) Math.round(Math.sqrt(c.distanceToSqr(Vec3.atCenterOf(dest))));
        return blocks + " " + CompanionCourse.blocksWord(blocks);
    }

    private static String with(String where, CompanionEntity c, BlockPos dest) { return where + ", " + blocks(c, dest) + "."; }

    private static String with(String where, LivingEntity enemy, CompanionEntity c, BlockPos dest) {
        return with(where + " «" + enemy.getName().getString() + "»", c, dest);
    }
}
