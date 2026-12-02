package dev.aicompanion.entity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** A planned water path, either to a landing or in successive sections. */
interface CompanionWaterRoute {
    void search(ServerLevel level);
    boolean exhausted();
    List<Vec3> path();
    Vec3 landing();
    Vec3 direction();

    default CompanionWaterRoute afterCorrection(Vec3 start, Vec3 course) { return null; }
    default Vec3 bankDirection() { return direction(); }
    default boolean continuous() { return false; }
    default void nextSection() { }
}
