package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionDragonArrows;
import dev.aicompanion.entity.CompanionEndCrystals;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Issue 388: a crystal no arrow of his is for is broken by a blow from two under it, the pillar between him and the blast. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionCrystalBlowTests {
    private static final int GROUND = 0, TOP = 14, X = 16, Z = 24, BLOCKS = 40;

    private CompanionCrystalBlowTests() { }

    /** One dragon and one crystal at a time, as in CompanionEndCrystalTests. */
    private static void clean(ServerLevel level) {
        CompanionFixtureCleanup.afterAtomicTests(level);
        for (EnderDragon dragon : level.getDragons()) dragon.discard();
        java.util.List<EndCrystal> crystals = new java.util.ArrayList<>();
        for (var entity : level.getAllEntities()) if (entity instanceof EndCrystal crystal) crystals.add(crystal);
        crystals.forEach(EndCrystal::discard);
    }
    @AfterBatch(batch = "blow_bare") public static void afterBare(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blow_wide") public static void afterWide(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blow_too_wide") public static void afterTooWide(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blow_few") public static void afterFew(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blow_stop") public static void afterStop(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blow_bow") public static void afterBow(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "blow_penned") public static void afterPenned(ServerLevel level) { clean(level); }

    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "blow_bare")
    public static void withNoBowHeBreaksItFromUnderAndLives(GameTestHelper h) { broken(h, 2, fighter(h, BLOCKS, false), tower(h, 2)); }

    /** The widest pillar a blow gets past: only its corner cell is out of the pillar and within reach. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "blow_wide")
    public static void atAWidePillarHeTakesTheCorner(GameTestHelper h) { broken(h, 4, fighter(h, BLOCKS, false), tower(h, 4)); }

    @GameTest(template = "tall_tree", timeoutTicks = 400, batch = "blow_too_wide")
    public static void atAPillarTooWideItStaysThePlayers(GameTestHelper h) {
        EndCrystal crystal = tower(h, 5);
        CompanionEntity c = fighter(h, BLOCKS, false);
        h.runAtTickTime(300, () -> h.succeedIf(() -> h.assertTrue(crystal.isAlive() && count(c, Items.COBBLESTONE) == BLOCKS
                && CompanionEndCrystals.said(c).contains("Нечем сбивать кристаллы: нужны лук и стрелы."), "Said " + CompanionEndCrystals.said(c))));
    }

    @GameTest(template = "tall_tree", timeoutTicks = 400, batch = "blow_few")
    public static void withTooFewBlocksHeDoesNotStart(GameTestHelper h) {
        EndCrystal crystal = tower(h, 2);
        CompanionEntity c = fighter(h, 5, false);
        double floor = c.getY();
        h.runAtTickTime(300, () -> h.succeedIf(() -> {
            h.assertTrue(crystal.isAlive() && count(c, Items.COBBLESTONE) == 5 && c.getY() < floor + .5, "Started: " + CompanionEndCrystals.state(c));
            h.assertTrue(CompanionEndCrystals.said(c).stream().anyMatch(line -> line.matches("А дашь блоки на столб: \\d+ — разобью вплотную\\.")),
                    "Said " + CompanionEndCrystals.said(c));
        }));
    }

    @GameTest(template = "tall_tree", timeoutTicks = 1600, batch = "blow_stop")
    public static void toldToStopOnTheWayUpHeComesDown(GameTestHelper h) {
        EndCrystal crystal = tower(h, 2);
        CompanionEntity c = fighter(h, BLOCKS, false);
        double floor = c.getY();
        int[] stopped = {0};
        h.onEachTick(() -> {
            if (stopped[0] > 0 || c.getY() < floor + 5) return;
            stopped[0] = c.tickCount;
            CompanionEvents.executeAction((net.minecraft.server.level.ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId()), "stop", "", 1);
        });
        h.succeedWhen(() -> {
            h.assertTrue(stopped[0] > 0, "He never climbed; " + CompanionEndCrystals.state(c));
            h.assertTrue(c.tickCount > stopped[0] + 100 && c.onGround() && c.getY() < floor + .5 && count(c, Items.COBBLESTONE) == BLOCKS,
                    "Still up, or the column left: " + c.getY() + ", " + count(c, Items.COBBLESTONE));
            h.assertTrue(crystal.isAlive() && c.getHealth() == c.getMaxHealth(), "The crystal is gone, or he fell: " + c.getHealth());
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "blow_bow")
    public static void withABowHeShootsAndDoesNotClimb(GameTestHelper h) {
        EndCrystal crystal = tower(h, 2);
        CompanionEntity c = fighter(h, BLOCKS, true);
        double floor = c.getY();
        double[] highest = {floor};
        h.onEachTick(() -> highest[0] = Math.max(highest[0], c.getY()));
        h.succeedWhen(() -> h.assertTrue(crystal.isRemoved() && highest[0] < floor + 2 && count(c, Items.COBBLESTONE) == BLOCKS,
                "Not shot, or he climbed " + (highest[0] - floor) + ": " + CompanionEndCrystals.state(c) + CompanionEndCrystals.said(c)));
    }

    /** Armed, but walled in under the pillar: every stand out of the blast is past the wall, so it is the blow. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "blow_penned")
    public static void withNoStandOutOfTheBlastHeBreaksItByHand(GameTestHelper h) {
        EndCrystal crystal = tower(h, 2);
        for (int k = -5; k <= 5; k++) for (int l = -5; l <= 5; l++)
            if (Math.abs(k) == 5 || Math.abs(l) == 5) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(X + k, GROUND + y, Z + l), Blocks.OBSIDIAN);
        CompanionEntity c = fighter(h, BLOCKS, true);
        Vec3 in = h.absoluteVec(new Vec3(X + .5, GROUND + 1, Z - 3.5));
        c.teleportTo(in.x, in.y, in.z);
        broken(h, 2, c, crystal);
    }

    /** Broken from two under it, with nearly all his health, and the column's blocks back in the bag. */
    private static void broken(GameTestHelper h, int radius, CompanionEntity c, EndCrystal crystal) {
        double floor = c.getY(), feet = crystal.getY() - 2;
        double[] last = {floor, c.getHealth()}, struck = {Double.NaN, Double.NaN};
        h.onEachTick(() -> {
            if (crystal.isAlive()) { last[0] = c.getY(); last[1] = c.getHealth(); return; }
            if (Double.isNaN(struck[0])) {
                struck[0] = last[0];
                struck[1] = last[1] - c.getHealth();
                System.out.println("CRYSTAL_BLOW radius=" + radius + " feetUnder=" + (crystal.getY() - last[0]) + " damage=" + struck[1]);
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(crystal.isRemoved(), "The crystal stands; " + CompanionEndCrystals.state(c) + "; said " + CompanionEndCrystals.said(c));
            h.assertTrue(Math.abs(struck[0] - feet) < .1 && struck[1] <= 1 && c.isAlive(), "Struck from " + (crystal.getY() - struck[0]) + " under, took " + struck[1]);
            h.assertTrue(c.onGround() && c.getY() < floor + .5 && count(c, Items.COBBLESTONE) >= BLOCKS - 1,
                    "Still up, or the column left: " + (c.getY() - floor) + ", " + count(c, Items.COBBLESTONE));
        });
    }

    /** A pillar as the game makes them (SpikeFeature), the crystal on its bedrock, and a dragon with no mind high overhead. */
    private static EndCrystal tower(GameTestHelper h, int radius) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y < 48; y++) h.setBlock(new BlockPos(x, y, z), y <= GROUND ? Blocks.BEDROCK : Blocks.AIR);
        for (int k = -radius; k <= radius; k++) for (int l = -radius; l <= radius; l++)
            if (k * k + l * l <= radius * radius + 1) for (int y = GROUND + 1; y <= TOP; y++) h.setBlock(new BlockPos(X + k, y, Z + l), Blocks.OBSIDIAN);
        h.setBlock(new BlockPos(X, TOP + 1, Z), Blocks.BEDROCK);
        Vec3 at = h.absoluteVec(new Vec3(X + .5, TOP + 2, Z + .5)), over = h.absoluteVec(new Vec3(16.5, GROUND + 44, 16.5));
        EndCrystal crystal = new EndCrystal(h.getLevel(), at.x, at.y, at.z);
        h.getLevel().addFreshEntity(crystal);
        EnderDragon dragon = EntityType.ENDER_DRAGON.create(h.getLevel());
        dragon.setNoAi(true);
        dragon.moveTo(over.x, over.y, over.z, 0, 0);
        h.getLevel().addFreshEntity(dragon);
        return crystal;
    }

    private static CompanionEntity fighter(GameTestHelper h, int blocks, boolean bow) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), X, GROUND + 1, 8);
        var owner = h.makeMockServerPlayerInLevel();
        Vec3 beside = h.absoluteVec(new Vec3(X - 2.5, GROUND + 1, 7.5));
        owner.teleportTo(beside.x, beside.y, beside.z);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, blocks));
        c.setItem(1, new ItemStack(Items.IRON_SWORD));
        c.setItem(2, new ItemStack(Items.IRON_PICKAXE));
        if (bow) {
            c.setItem(3, new ItemStack(Items.BOW));
            c.setItem(4, new ItemStack(Items.ARROW, 16));
        }
        CompanionDragonArrows.setOn(c, false);
        return c;
    }

    private static int count(CompanionEntity c, Item item) {
        int count = c.getMainHandItem().is(item) ? c.getMainHandItem().getCount() : 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) count += c.getItem(slot).getCount();
        return count;
    }
}
