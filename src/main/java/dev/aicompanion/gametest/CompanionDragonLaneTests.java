package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The lane before the sitting dragon's head, with the blade's stand on the far side of it. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDragonLaneTests {
    private CompanionDragonLaneTests() { }

    @AfterBatch(batch = "lane_far") public static void afterFar(ServerLevel level) { CompanionDragonBladeTests.clean(level); }

    /** As theStandAcrossTheLaneHeDoesNotGoStraightToIt, from seven blocks off the lane: the way is chosen there, and the lane met later. */
    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "lane_far")
    public static void fromFarOffHeDoesNotWalkIntoTheLaneEither(GameTestHelper h) {
        CompanionDragonBladeTests.arena(h);
        CompanionEntity c = CompanionDragonBladeTests.oleg(h, true);
        CompanionDragonBladeTests.owner(h, c, 22);
        EnderDragon dragon = CompanionDragonBladeTests.sitting(h);
        Vec3 seat = dragon.position(), start = seat.add(9.5, -4, 7.5);
        c.moveTo(start.x, start.y, start.z);
        dragon.yRotA = -25;
        h.onEachTick(() -> {
            Vec3 at = c.position().subtract(seat);
            if (at.z > 0 && Math.abs(at.x) < 2.4) h.fail("Before its head at tick " + h.getTick() + ": " + at);
        });
        h.runAtTickTime(95, h::succeed);
    }
}
