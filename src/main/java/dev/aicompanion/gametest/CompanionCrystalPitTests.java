package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEndCrystals;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.aicompanion.gametest.CompanionCrystalBlowTests.count;
import static dev.aicompanion.gametest.CompanionCrystalBlowTests.fighter;

/** Issue 473 (the live End, 02.01): digging the End's stone for his column he dug himself a pit and stood in it for seven minutes. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionCrystalPitTests {
    private static final int X = 16, Z = 24;

    private CompanionCrystalPitTests() { }

    @AfterBatch(batch = "crystal_pit_thick") public static void afterThick(ServerLevel level) { CompanionCrystalBlowTests.clean(level); }
    @AfterBatch(batch = "crystal_pit_hole") public static void afterHole(ServerLevel level) { CompanionCrystalBlowTests.clean(level); }
    @AfterBatch(batch = "crystal_pit_slope") public static void afterSlope(ServerLevel level) { CompanionCrystalBlowTests.clean(level); }
    @AfterBatch(batch = "crystal_pit_deep") public static void afterDeep(ServerLevel level) { CompanionCrystalBlowTests.clean(level); }
    @AfterBatch(batch = "crystal_pit_shut") public static void afterShut(ServerLevel level) { CompanionCrystalBlowTests.clean(level); }

    /** The End's stone up to {@code ground} round a tower of {@code top}; he and the player stand on it. */
    private static CompanionEntity onThickStone(GameTestHelper h, int ground, int blocks) {
        for (int x = 1; x <= 30; x++) for (int z = 1; z <= 30; z++) for (int y = 1; y <= ground; y++) {
            BlockPos at = new BlockPos(x, y, z);
            if (h.getBlockState(at).isAir()) h.setBlock(at, Blocks.END_STONE);
        }
        CompanionEntity c = fighter(h, blocks, false);
        stand(h, c, new Vec3(X + .5, ground + 1, 8.5));
        stand(h, owner(h, c), new Vec3(X - 2.5, ground + 1, 7.5));
        return c;
    }

    private static ServerPlayer owner(GameTestHelper h, CompanionEntity c) { return (ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId()); }

    private static void stand(GameTestHelper h, net.minecraft.world.entity.Entity who, Vec3 at) {
        Vec3 there = h.absoluteVec(at);
        who.teleportTo(there.x, there.y, there.z);
    }

    /**
     * Twenty blocks short of his column, on uneven ground of the End's stone five deep: he digs the top of it only, wide, and walks
     * off to the player after the crystal with no block dug or laid on the way.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 4000, batch = "crystal_pit_thick")
    public static void shortOfTwentyBlocksHeDigsWideAndWalksAway(GameTestHelper h) {
        int ground = 5;
        EndCrystal crystal = CompanionCrystalBlowTests.tower(h, 2, ground + 22);
        CompanionEntity c = onThickStone(h, ground, 2);
        // Bumps of one and two over it.
        for (int x = 3; x <= 29; x += 4) for (int z = 3; z <= 17; z += 3) for (int y = 1; y <= 1 + (x + z) % 2; y++) h.setBlock(new BlockPos(x, ground + y, z), Blocks.END_STONE);
        c.setItem(5, new ItemStack(Items.WATER_BUCKET));
        double floor = c.getY();
        int[] walked = {0, 0, 0};
        h.onEachTick(() -> {
            for (int x = 1; x <= 30; x++) for (int z = 1; z <= 30; z++)
                h.assertTrue(!h.getBlockState(new BlockPos(x, ground - 1, z)).isAir(), "Dug a second layer at " + x + " " + z + ", feet " + (c.getY() - floor));
            if (crystal.isAlive() || !c.onGround() || c.getY() > floor + 2.5 || walked[0] != 0) return;
            walked[0] = 1;
            walked[1] = count(c, Items.COBBLESTONE) + count(c, Items.END_STONE);
            stand(h, owner(h, c), new Vec3(28.5, ground + 1, 3.5));
        });
        h.succeedWhen(() -> {
            h.assertTrue(crystal.isRemoved() && walked[0] == 1, "No climb: " + CompanionEndCrystals.state(c) + "; said " + CompanionEndCrystals.said(c));
            h.assertTrue(c.distanceTo(owner(h, c)) < 5, "Not with the player: " + h.relativePos(c.blockPosition()));
            h.assertTrue(count(c, Items.COBBLESTONE) + count(c, Items.END_STONE) >= walked[1], "Built his way there");
        });
    }

    /** In a hole four deep with blocks in his bag, the player down there too (as in the game): he gets out as a player does and breaks it. */
    @GameTest(template = "tall_tree", timeoutTicks = 4000, batch = "crystal_pit_hole")
    public static void fromAHoleHeClimbsOutAndBreaksIt(GameTestHelper h) {
        int ground = 5;
        EndCrystal crystal = CompanionCrystalBlowTests.tower(h, 2, ground + 12);
        CompanionEntity c = onThickStone(h, ground, 40);
        for (int x = X - 2; x <= X + 2; x++) for (int z = 6; z <= 10; z++) for (int y = ground - 3; y <= ground; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        stand(h, c, new Vec3(X + .5, ground - 3, 8.5));
        stand(h, owner(h, c), new Vec3(X - 1.5, ground - 3, 7.5));
        h.succeedWhen(() -> h.assertTrue(crystal.isRemoved() && c.isAlive(), "Still down: " + h.relativePos(c.blockPosition()) + " " + CompanionEndCrystals.state(c) + "; said " + CompanionEndCrystals.said(c)));
    }

    /** The height of the slope's top block at {@code z}: low where he stands, nine higher under the tower. */
    private static int slope(int z) { return Math.clamp(z - 7, 2, 11); }

    /**
     * Nine under the foot of his column, on a slope of the End's stone, and short of blocks (the live End, 02.01: he asked for five
     * more with the ground full of it): he digs the top of the ground, walks up and breaks the crystal.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 4000, batch = "crystal_pit_slope")
    public static void farUnderTheColumnHeDigsTheTopAndClimbs(GameTestHelper h) {
        EndCrystal crystal = CompanionCrystalBlowTests.tower(h, 2, 22);
        for (int x = 1; x <= 30; x++) for (int z = 1; z <= 30; z++) for (int y = 1; y <= slope(z); y++) {
            BlockPos at = new BlockPos(x, y, z);
            if (h.getBlockState(at).isAir()) h.setBlock(at, Blocks.END_STONE);
        }
        CompanionEntity c = fighter(h, 4, false);
        c.setItem(5, new ItemStack(Items.WATER_BUCKET));
        stand(h, c, new Vec3(X + .5, slope(3) + 1, 3.5));
        stand(h, owner(h, c), new Vec3(X - 2.5, slope(3) + 1, 3.5));
        h.onEachTick(() -> {
            for (int x = 1; x <= 30; x++) for (int z = 1; z <= 30; z++)
                h.assertTrue(!h.getBlockState(new BlockPos(x, slope(z) - 1, z)).isAir(), "Dug a second layer at " + x + " " + z);
        });
        h.succeedWhen(() -> h.assertTrue(crystal.isRemoved() && c.isAlive(), "No climb: " + h.relativePos(c.blockPosition()) + " " + CompanionEndCrystals.state(c) + "; said " + CompanionEndCrystals.said(c)));
    }

    /**
     * Ten deep with nothing but the End's stone and a pickaxe in his bag (the live End, 02.01: 66 of it, and not one block to climb
     * out on): he gets out on it, breaks the crystal, and takes his column's back with the pickaxe.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 5000, batch = "crystal_pit_deep")
    public static void withOnlyTheEndsStoneHeClimbsOutOfTenDeep(GameTestHelper h) {
        int ground = 11;
        EndCrystal crystal = CompanionCrystalBlowTests.tower(h, 2, ground + 12);
        CompanionEntity c = onThickStone(h, ground, 0);
        c.setItem(0, new ItemStack(Items.END_STONE, 64));
        for (int x = X - 2; x <= X + 2; x++) for (int z = 6; z <= 10; z++) for (int y = ground - 9; y <= ground; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        stand(h, c, new Vec3(X + .5, ground - 9, 8.5));
        stand(h, owner(h, c), new Vec3(X - 1.5, ground - 9, 7.5));
        h.succeedWhen(() -> {
            h.assertTrue(crystal.isRemoved() && c.isAlive(), "Still down: " + h.relativePos(c.blockPosition()) + " " + CompanionEndCrystals.state(c) + "; said " + CompanionEndCrystals.said(c));
            // Some ten stay in the pit as the way out; the column's twelve come back.
            h.assertTrue(c.onGround() && c.getY() < h.absoluteVec(new Vec3(0, ground + 2, 0)).y && count(c, Items.END_STONE) >= 50, "The column left: " + count(c, Items.END_STONE));
        });
    }

    /** No way to the column, and no hole to get out of: told once after a minute, not at every try, and again to «продолжай». */
    @GameTest(template = "tall_tree", timeoutTicks = 2600, batch = "crystal_pit_shut")
    public static void withNoWayToTheColumnHeSaysSoOnce(GameTestHelper h) {
        EndCrystal crystal = CompanionCrystalBlowTests.tower(h, 2, 12);
        CompanionEntity c = fighter(h, 40, false);
        for (int k = -5; k <= 5; k++) for (int l = -5; l <= 5; l++)
            if (Math.abs(k) == 5 || Math.abs(l) == 5) for (int y = 1; y <= 4; y++) h.setBlock(new BlockPos(X + k, y, 8 + l), Blocks.BEDROCK);
        java.util.function.LongSupplier told = () -> CompanionEndCrystals.said(c).stream().filter(line -> line.startsWith("Не могу пройти к столбу")).count();
        h.runAtTickTime(2000, () -> {
            h.assertTrue(told.getAsLong() == 1, "Not told once: " + CompanionEndCrystals.said(c));
            CompanionEvents.executeAction(owner(h, c), "goal_resume", "", 1);
        });
        h.runAtTickTime(2400, () -> h.succeedIf(() -> h.assertTrue(crystal.isAlive() && told.getAsLong() == 2, "To «продолжай»: " + CompanionEndCrystals.said(c))));
    }
}
