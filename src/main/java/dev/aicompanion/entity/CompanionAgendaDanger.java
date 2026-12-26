package dev.aicompanion.entity;

import dev.aicompanion.entity.CompanionAgenda.State;
import dev.aicompanion.CompanionDiagnostics;
import dev.aicompanion.entity.CompanionAgendaData.Goal;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.monster.Enemy;

import java.util.UUID;

/**
 * The danger that pauses a long goal, and the stop of one that did not pass within the minute. That stop alone ends by itself, once
 * things have been quiet for {@link CompanionAgenda#SAFE_TICKS} (ticket 279); every other stop, and any «стой» of the player, waits for him.
 */
final class CompanionAgendaDanger {
    /** After a spoken stop the next ones, and their ends, are silent this long: a foe that comes and goes must not fill the chat. */
    private static final int QUIET_TICKS = 20 * 60 * 10;
    private static final String WHY = "опасность не отступает больше минуты, нужна твоя помощь.";

    private CompanionAgendaDanger() { }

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

    static void stop(CompanionAgendaData data, UUID owner, Goal goal, CompanionEntity c) {
        long now = c.level().getGameTime();
        // Hurt with nothing to eat this stop waits for «продолжай», so it is said whatever was said before.
        goal.dangerSilent = now < goal.dangerQuietUntil && (c.getHealth() > 6 || CompanionEating.hasFood(c));
        if (goal.dangerSilent) {
            goal.state = State.BLOCKED; goal.reason = WHY;
            CompanionDiagnostics.event(c.diagnosticTrace(), "goal_blocked", "goal", goal.playbook, "reason", WHY, "silent", true);
        } else {
            CompanionAgenda.block(data, owner, goal, c, WHY);
            goal.dangerQuietUntil = now + QUIET_TICKS;
        }
        goal.dangerStop = true; goal.safeTicks = 0;
        data.setDirty();
    }

    /** Every second of a goal stopped by danger. Hurt with nothing to eat is no calm: he stays until there is food or «продолжай». */
    static void watch(MinecraftServer server, CompanionAgendaData data, UUID owner, Goal goal, ServerPlayer player, CompanionEntity c) {
        if (!player.isAlive() || c.getHealth() <= 6 || sign(c, player) != null) { goal.safeTicks = 0; return; }
        goal.safeTicks += 20;
        // A request of the player or his pickaxe order goes first; the goal comes back after it.
        if (goal.safeTicks < CompanionAgenda.SAFE_TICKS || CompanionAgenda.leased(server, owner) || c.goals().outstanding()) return;
        goal.state = State.ACTIVE; goal.reason = ""; goal.pausedTicks = 0; goal.dangerStop = false;
        data.setDirty();
        if (!goal.dangerSilent) c.autonomySay("Опасность прошла, продолжаю.");
        CompanionDiagnostics.event(c.diagnosticTrace(), "goal_danger_over", "goal", goal.playbook);
    }

    /** «Стой», «за мной» and the like after a danger stop: from now on it waits for «продолжай». */
    static void held(CompanionAgendaData data, Goal goal) {
        if (goal == null || !goal.dangerStop) return;
        goal.dangerStop = false;
        data.setDirty();
    }
}
