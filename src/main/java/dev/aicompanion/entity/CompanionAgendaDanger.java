package dev.aicompanion.entity;

import dev.aicompanion.entity.CompanionAgenda.State;
import dev.aicompanion.CompanionDiagnostics;
import dev.aicompanion.entity.CompanionAgendaData.Goal;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.Items;

import java.util.UUID;

/**
 * The danger that pauses a long goal, and the stop of one that did not pass within the minute. That stop alone ends by itself, once
 * things have been quiet for {@link #SAFE_TICKS} (ticket 279); every other stop, and any «стой» of the player, waits for him.
 */
final class CompanionAgendaDanger {
    private static final int SAFE_TICKS = 100;
    private static final int PAUSE_LIMIT_TICKS = 20 * 60;
    /** After a spoken stop the next ones, and their ends, are silent this long: a foe that comes and goes must not fill the chat. */
    private static final int QUIET_TICKS = 20 * 60 * 10;
    /** He goes on by himself, so he asks for nothing; hurt with nothing to eat he does ask. */
    private static final String WAITS = "опасность не отступает, пережидаю — отступит, продолжу сам.";
    private static final String HELP = "опасность не отступает больше минуты, нужна твоя помощь.";
    private static final String STARVES = "я ранен, а есть нечего, нужна твоя помощь.";
    /** Danger stops in a row with no milestone met that still end by themselves: a foe he sees and cannot reach must not turn him round for ever. */
    private static final int MAX_STOPS = 5;

    /** Kept with the goal: he has said once that the rods are enough and it is time to leave the blazes. */
    static final String RODS_SAID = "rods_said";

    private CompanionAgendaDanger() { }

    /**
     * Fighting blazes with the rods for the eyes in the two bags already: a spawner makes them without end, and in the fight the goal never comes to
     * its next step (game 30.12: thirteen rods of eight, wave after wave till the arrows were gone). He says it once; true when he has.
     */
    static boolean enoughRods(Goal goal, CompanionEntity c, CompanionFacts facts) {
        // A dead blaze is still his target for a while, and no danger: the goal would go on in the same second and talk over the word.
        if (!(c.getTarget() instanceof Blaze blaze && blaze.isAlive()) || goal.reached.contains(RODS_SAID)) return false;
        var all = goal.book().milestones();
        if (all.stream().noneMatch(step -> step.kind() == CompanionMilestones.Kind.PREY && step.item() == Items.BLAZE_ROD && step.satisfied(facts, goal.fallback, all))) return false;
        goal.reached.add(RODS_SAID);
        c.autonomySay("Стержней хватит, а ифриты тут не кончатся. Уходим, я за тобой!");
        return true;
    }

    /** What is dangerous now, for the journal; null for nothing. */
    static String sign(CompanionEntity c, ServerPlayer player) {
        if (c.getTarget() instanceof Enemy && c.getTarget().isAlive()) return "target " + c.getTarget().getType().toShortString();
        if (c.isOnFire()) return "fire";
        if (c.isInLava()) return "lava";
        if (c.getHealth() <= 6 && CompanionEating.hasFood(c)) return "low health";
        if (!CompanionGoals.playerHurtNear(c, player)) return null;
        // The journal of ticket 279 could not tell what had hurt the player for a whole minute.
        return "player hurt" + (player.getLastDamageSource() == null ? "" : " " + player.getLastDamageSource().getMsgId());
    }

    static void beginPause(CompanionAgendaData data, UUID owner, Goal goal, ServerPlayer player, CompanionEntity c) {
        var enemy = c.getTarget();
        CompanionDiagnostics.event(c.diagnosticTrace(), "goal_danger_pause", "goal", goal.playbook, "sign", sign(c, player));
        CompanionAgenda.cancelRun(owner, c);
        // Fighting beside the player is part of the journey, however long it takes.
        goal.state = CompanionAgendaTogether.onTheRoad(goal, c) ? State.TOGETHER : State.PAUSED_DANGER;
        c.setTarget(enemy);
        goal.pausedTicks = 0;
        goal.safeTicks = 0;
        data.setDirty();
    }

    static void continuePause(CompanionAgendaData data, UUID owner, Goal goal, CompanionEntity c) {
        goal.safeTicks = 0;
        // Only running from a crowd, the minute goes five times slower.
        goal.pausedTicks += c.combat.danger.holdsOff() ? 4 : 20;
        if (goal.pausedTicks >= PAUSE_LIMIT_TICKS) stop(data, owner, goal, c);
    }

    static boolean resumeAfterDanger(CompanionAgendaData data, UUID owner, Goal goal, CompanionEntity c) {
        goal.safeTicks += 20;
        goal.pausedTicks += 20;
        if (goal.pausedTicks >= PAUSE_LIMIT_TICKS) {
            stop(data, owner, goal, c);
            return false;
        }
        if (goal.safeTicks < SAFE_TICKS) return false;
        goal.state = State.ACTIVE;
        goal.pausedTicks = 0;
        data.setDirty();
        return true;
    }

    private static void stop(CompanionAgendaData data, UUID owner, Goal goal, CompanionEntity c) {
        long now = c.level().getGameTime();
        goal.dangerStops = goal.done == goal.dangerStopsDone ? goal.dangerStops + 1 : 1;
        goal.dangerStopsDone = goal.done;
        boolean last = goal.dangerStops > MAX_STOPS;
        // Hurt with nothing to eat, or one time too many, the stop waits for the player, so he is asked whatever was said before.
        boolean asks = last || starving(c);
        goal.dangerAsked = asks;
        goal.dangerSilent = !asks && now < goal.dangerQuietUntil;
        if (asks) CompanionAgenda.block(data, owner, goal, c, HELP);
        else {
            goal.state = State.BLOCKED; goal.reason = WAITS;
            if (!goal.dangerSilent) waits(goal, c);
            CompanionDiagnostics.event(c.diagnosticTrace(), "goal_blocked", "goal", goal.playbook, "reason", WAITS, "silent", goal.dangerSilent);
        }
        if (!goal.dangerSilent) goal.dangerQuietUntil = now + QUIET_TICKS;
        goal.dangerStop = !last; goal.safeTicks = 0;
        data.setDirty();
    }

    /** Every second of a goal stopped by danger. Hurt with nothing to eat is no calm: he stays until there is food or «продолжай». */
    static void watch(MinecraftServer server, CompanionAgendaData data, UUID owner, Goal goal, ServerPlayer player, CompanionEntity c) {
        long now = c.level().getGameTime();
        if (!player.isAlive()) { goal.safeTicks = 0; return; }
        if (starving(c)) {
            goal.safeTicks = 0;
            // He said he would go on by himself and now he will not: that is taken back aloud.
            if (goal.dangerAsked) return;
            CompanionAgenda.block(data, owner, goal, c, STARVES);
            goal.dangerStop = goal.dangerAsked = true; goal.dangerSilent = false;
            return;
        }
        if (c.getHealth() <= 6 || sign(c, player) != null) {
            goal.safeTicks = 0;
            if (goal.dangerSilent && now >= goal.dangerQuietUntil) {
                waits(goal, c);
                goal.dangerSilent = false; goal.dangerQuietUntil = now + QUIET_TICKS;
            }
            return;
        }
        if (c.deathTrip.active()) {
            // On his way to the things he dropped: the goal waits, and its own try for the same place would only say they are gone.
            if (goal.deathPlace != null && goal.deathPlace.closerThan(c.deathTrip.place(), 8)) {
                goal.deathPlace = null; goal.deathDimension = null;
                data.setDirty();
            }
            goal.safeTicks = 0;
            return;
        }
        goal.safeTicks += 20;
        // A request of the player or his pickaxe order goes first; the goal comes back after it.
        if (goal.safeTicks < SAFE_TICKS || CompanionAgenda.leased(server, owner) || c.goals().outstanding()) return;
        goal.state = State.ACTIVE; goal.reason = ""; goal.pausedTicks = 0; goal.dangerStop = false;
        data.setDirty();
        if (!goal.dangerSilent && c.level() == player.level()) c.autonomySay("Опасность прошла, продолжаю.");
        CompanionDiagnostics.event(c.diagnosticTrace(), "goal_danger_over", "goal", goal.playbook);
    }

    /** «Стой», «за мной» and the like after a danger stop: from now on it waits for «продолжай». */
    static void held(CompanionAgendaData data, Goal goal) {
        if (goal == null || !goal.stoppedByDanger()) return;
        goal.dangerStop = false; goal.reason = HELP;
        data.setDirty();
    }

    private static boolean starving(CompanionEntity c) { return c.getHealth() <= 6 && !CompanionEating.hasFood(c); }

    private static void waits(Goal goal, CompanionEntity c) {
        String title = "«" + goal.book().title() + "»";
        c.noteDeed("Долгая цель " + title + " стоит: " + WAITS, false);
        c.autonomySay("С целью " + title + ": " + WAITS);
    }
}
