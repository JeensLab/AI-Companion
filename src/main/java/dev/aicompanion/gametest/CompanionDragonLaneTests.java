package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What the blade's way to the sitting dragon must not walk him into: the lane before its head, its breath, its wings. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDragonLaneTests {
    private CompanionDragonLaneTests() { }

    @AfterBatch(batch = "lane_under_wings") public static void afterUnderWings(ServerLevel level) { CompanionDragonBladeTests.clean(level); }
    @AfterBatch(batch = "lane_step") public static void afterStep(ServerLevel level) { CompanionDragonBladeTests.clean(level); }
    @AfterBatch(batch = "lane_slope") public static void afterSlope(ServerLevel level) { CompanionDragonBladeTests.clean(level); }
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
        h.runAtTickTime(95, () -> {
            h.assertTrue(c.position().subtract(start).horizontalDistance() > 2, "He stood where he began: " + c.position().subtract(seat));
            h.succeed();
        });
    }

    /**
     * Live, 02.01: below the portal on the slope he stood under a cloud lying higher up, clear of it, and every jump up the step on his way
     * lifted him into it: the breath's reflex caught him at the top and let him go as he landed, the whole sitting.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "lane_slope")
    public static void belowTheBreathOnTheSlopeHeDoesNotJumpUpIntoIt(GameTestHelper h) {
        CompanionDragonBladeTests.arena(h);
        CompanionEntity c = CompanionDragonBladeTests.oleg(h, true);
        EnderDragon dragon = CompanionDragonBladeTests.sitting(h);
        dragon.moveTo(dragon.getX(), dragon.getY(), dragon.getZ(), 90, 0);
        int portal = CompanionDragonBladeTests.PORTAL, floor = CompanionDragonBladeTests.FLOOR;
        // The ground climbs three blocks to the portal, a block at a time.
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) {
            double away = Math.hypot(x - portal, z - portal);
            int high = away < 4.5 ? 0 : away < 10 ? 3 : away < 11 ? 2 : away < 12.5 ? 1 : 0;
            for (int y = 0; y < high; y++) h.setBlock(new BlockPos(x, floor + y, z), Blocks.END_STONE);
        }
        Vec3 start = h.absoluteVec(new Vec3(portal + 13.5 - 2, floor, portal + .5 - 8));
        c.moveTo(start.x, start.y, start.z);
        // On the second step, two over the ground he starts on: his head is under it there.
        Vec3 at = h.absoluteVec(new Vec3(portal + .5 + 8.5, floor + 2, portal + .5 - 6));
        AreaEffectCloud cloud = new AreaEffectCloud(h.getLevel(), at.x, at.y, at.z);
        cloud.setParticle(ParticleTypes.DRAGON_BREATH);
        cloud.setRadius(3);
        cloud.setDuration(600);
        h.getLevel().addFreshEntity(cloud);
        double from = Math.hypot(c.getX() - dragon.getX(), c.getZ() - dragon.getZ());
        double[] nearest = {from};
        h.onEachTick(() -> {
            nearest[0] = Math.min(nearest[0], Math.hypot(c.getX() - dragon.getX(), c.getZ() - dragon.getZ()));
            // As the breath's reflex has it: at the height of his feet, within two of its edge.
            if (Math.hypot(c.getX() - at.x, c.getZ() - at.z) <= 5 && c.getY() < at.y + 1 && at.y < c.getY() + 2)
                h.fail("In the breath's margin at tick " + h.getTick() + ": " + c.position().subtract(at) + " from the cloud");
        });
        h.runAtTickTime(95, () -> {
            h.assertTrue(nearest[0] < from - 1, "He came no nearer than " + nearest[0] + " of " + from);
            h.succeed();
        });
    }

    /**
     * Live, 02.01: from the ground a block under the ground by the portal the wings did not reach him, and the straight way was taken for
     * clear. Higher up on it they passed just over him, and each jump lifted him into them: the reflex walked him out, and he went in again.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "lane_under_wings")
    public static void fromUnderTheWingsHeDoesNotStepUpIntoThem(GameTestHelper h) {
        CompanionDragonBladeTests.arena(h);
        CompanionEntity c = CompanionDragonBladeTests.oleg(h, true);
        EnderDragon dragon = CompanionDragonBladeTests.sitting(h);
        // As high over the ground as in the live End: on the ground by the portal the wings pass just over him.
        dragon.moveTo(dragon.getX(), dragon.getY() + 1, dragon.getZ(), 90, 0);
        int portal = CompanionDragonBladeTests.PORTAL, floor = CompanionDragonBladeTests.FLOOR;
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) {
            double away = Math.hypot(x - portal, z - portal);
            if (away >= 4.5 && away < 13) h.setBlock(new BlockPos(x, floor, z), Blocks.END_STONE);
        }
        Vec3 start = h.absoluteVec(new Vec3(portal + .5 - 17.8, floor, portal + .5 - 8));
        c.moveTo(start.x, start.y, start.z);
        double[] nearest = {Double.MAX_VALUE};
        h.onEachTick(() -> {
            nearest[0] = Math.min(nearest[0], Math.hypot(c.getX() - dragon.getX(), c.getZ() - dragon.getZ()));
            if (c.goalSelector.getAvailableGoals().stream().anyMatch(g -> g.isRunning() && g.getGoal().getClass().getSimpleName().equals("DragonBreathGoal")))
                h.fail("Walked back out at tick " + h.getTick() + " from " + c.position().subtract(dragon.position()));
        });
        h.runAtTickTime(95, () -> {
            h.assertTrue(nearest[0] < 12, "He came no nearer than " + nearest[0]);
            h.succeed();
        });
    }

    /**
     * A step on his way with the breath two and a half blocks aside of it: his ways pass there, so the jump up it is not kept farther off than
     * they are.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "lane_step")
    public static void aStepByTheBreathHeStillJumps(GameTestHelper h) {
        CompanionDragonBladeTests.arena(h);
        CompanionEntity c = CompanionDragonBladeTests.oleg(h, true);
        EnderDragon dragon = CompanionDragonBladeTests.sitting(h);
        dragon.moveTo(dragon.getX(), dragon.getY() + 1, dragon.getZ(), 270, 0);
        int portal = CompanionDragonBladeTests.PORTAL, floor = CompanionDragonBladeTests.FLOOR;
        // A block higher from twelve and a half blocks short of the portal's middle on, its head that way: the step is farther out than any stand.
        for (int x = portal - 12; x < 32; x++) for (int z = 0; z < 32; z++)
            if (Math.hypot(x - portal, z - portal) >= 4.5) h.setBlock(new BlockPos(x, floor, z), Blocks.END_STONE);
        Vec3 start = h.absoluteVec(new Vec3(portal + .5 - 17, floor, portal + .5 - 3));
        // Facing his way from the start: he comes to the step at the same place every run.
        c.moveTo(start.x, start.y, start.z, -90, 0);
        c.setYBodyRot(-90);
        c.setYHeadRot(-90);
        // Five and a half from where he comes to the step, aside of his way: two and a half from its edge.
        Vec3 at = h.absoluteVec(new Vec3(portal + .5 - 12.8, floor + 1, portal + .5 + 2.6));
        AreaEffectCloud cloud = new AreaEffectCloud(h.getLevel(), at.x, at.y, at.z);
        cloud.setParticle(ParticleTypes.DRAGON_BREATH);
        cloud.setRadius(3);
        cloud.setDuration(600);
        h.getLevel().addFreshEntity(cloud);
        h.runAtTickTime(95, () -> {
            h.assertTrue(dragon.getHealth() < dragon.getMaxHealth(), "No blow in the sitting; he is " + c.position().subtract(dragon.position()));
            h.succeed();
        });
    }
}
