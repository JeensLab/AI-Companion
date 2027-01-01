package dev.aicompanion.entity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** A planned water path, either to a landing or in successive sections. */
interface CompanionWaterRoute {
    void search(ServerLevel level);
    boolean exhausted();
    List<Vec3> path();

    /** The shore the path lands at, or null when the route only passes water and ends nowhere ashore. */
    @Nullable Vec3 landing();

    Vec3 direction();

    default CompanionWaterRoute afterCorrection(Vec3 start, Vec3 course) { return null; }

    /** The direction of the bank to step out onto, or null when the route's direction gives none. */
    @Nullable default Vec3 bankDirection() { return direction(); }

    default boolean continuous() { return false; }
    default void nextSection() { }
}
