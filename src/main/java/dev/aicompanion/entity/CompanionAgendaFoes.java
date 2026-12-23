package dev.aicompanion.entity;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;

/** Danger-minute: the foes he has fought of late and when the fight counts as progress. */
final class CompanionAgendaFoes {
    private static final int FOE_MEMORY_TICKS = 20 * 15;

    private CompanionAgendaFoes() {}

    /** A foe that falls by his hand is progress in the fight, the one he was on or not (his sweep, one between two looks). */
    static void fell(LivingEntity victim, Entity killer) {
        if (!(victim instanceof Enemy) || !(killer instanceof CompanionEntity c) || c.getOwnerId() == null) return;
        CompanionAgendaData.Goal goal = CompanionAgendaData.get(c.getServer()).active(c.getOwnerId());
        if (goal != null) goal.pausedTicks = 0;
    }

    /**
     * A crowd cut down one by one is not a danger that never passes: with a foe he fought of late gone the minute starts over,
     * whether he has turned to the next one or not. Turning between living ones starts nothing over.
     */
    static void sweep(CompanionEntity c, CompanionAgendaData.Goal goal) {
        long now = c.level().getGameTime();
        if (goal.foes.keySet().removeIf(id -> !(c.level().getEntity(id) instanceof LivingEntity foe && foe.isAlive()))) goal.pausedTicks = 0;
        goal.foes.values().removeIf(seen -> now - seen > FOE_MEMORY_TICKS);
    }

    static void watch(CompanionEntity c, CompanionAgendaData.Goal goal) {
        if (c.getTarget() instanceof Enemy && c.getTarget().isAlive()) goal.foes.put(c.getTarget().getId(), c.level().getGameTime());
    }
}
