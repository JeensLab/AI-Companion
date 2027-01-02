package dev.aicompanion.entity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;

/** One kind of tool-in-hand work, chosen by its plan action. */
interface CompanionChore {
    /** Whether the item is the one this chore works for. */
    boolean accepts(Item item);

    /** Resets this chore for a new order. */
    void begin();

    /** One tick of the work; the count and the full bag are checked by CompanionChores. */
    void tick(ServerLevel level);

    /** The work's name in the task list. */
    String jobName();

    /** A suffix on the result line, as the hive's left campfire. */
    default String suffix() { return ""; }

    /** The mob he swims for, or null. */
    default Mob dive() { return null; }

    /** Drops the state of one attempt at a target; the order's own progress stays. */
    default void release() { }

    /** The order was called off or ended: anything left standing in the world is put right. */
    default void cancel() { }
}
