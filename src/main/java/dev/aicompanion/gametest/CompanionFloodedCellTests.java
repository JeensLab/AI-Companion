package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.LinkedHashSet;
import java.util.Set;

/** Ticket 106: ore in a flooded cell at the foot of his own stairs, seen down a thin slit: he mines it and climbs out. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionFloodedCellTests {
    private static final int SURFACE = 6;

    private CompanionFloodedCellTests() { }

    /**
     * The water-stairs scene from the spawn over the column of the stairs (16,6,16), the ore seen down a thin slit through the dirt (the line
     * from his eyes to the top face of the ore, cells set to air, every other one under the sky lidded): he digs down, mines the ore in the flooded cell, climbs out.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void aSlitOreAtAFloodedCellIsMinedAndHeClimbsOut(GameTestHelper h) {
        scene(h, 16, 16);
    }

    private static void scene(GameTestHelper h, int spawnX, int spawnZ) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y < SURFACE; y++)
            h.setBlock(new BlockPos(x, y, z), y == 0 || x == 0 || x == 31 || z == 0 || z == 31 ? Blocks.BEDROCK
                    : y <= 3 ? Blocks.STONE : y == SURFACE - 1 ? Blocks.GRASS_BLOCK : Blocks.DIRT);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), spawnX, SURFACE, spawnZ);
        bind(h, c, 13, SURFACE, 13);
        BlockPos ore = new BlockPos(16, 3, 23); h.setBlock(ore, Blocks.IRON_ORE);
        h.setBlock(new BlockPos(16, 3, 22), Blocks.WATER);
        h.setBlock(new BlockPos(17, 3, 21), Blocks.WATER);
        h.setBlock(new BlockPos(15, 3, 21), Blocks.WATER);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        slit(h, c, ore);
        h.assertTrue(c.startWork("mine_ore", "minecraft:iron_ore", 1).success(), "Ore order not accepted");
        h.succeedWhen(() -> {
            h.assertTrue(!c.isGatheringTask() && !c.isWorking(), "Work still active: " + c.getLastTaskResult());
            h.assertTrue(c.didLastTaskSucceed() && has(c), c.getLastTaskResult());
            h.assertTrue(c.getY() >= h.absolutePos(new BlockPos(0, SURFACE, 0)).getY() - .01,
                    "Did not climb back out: " + h.relativePos(c.blockPosition()).toShortString() + " " + c.getLastTaskResult());
        });
    }

    /**
     * Review of ticket 106, hand-made: a spring in a one-deep pocket flows into a dead-end cell under a roof; the way out is a ledge a block up
     * beyond the wall of the pocket. He starts already carried past 45° into the dead end (along the wall farther than across it): along the
     * wall first, then up.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void carriedIntoTheDeadEndHeStillClimbsOntoTheLedge(GameTestHelper h) { pocket(h, false); }

    /** The same with the wall facing z (the axes swapped). */
    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void carriedIntoTheDeadEndWithTheWallOnZToo(GameTestHelper h) { pocket(h, true); }

    /** A channel of water along z, the way up is a ledge round the corner at its end: out within 40 ticks, by the route. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void aLedgeRoundTheCornerOfAChannelIsReached(GameTestHelper h) {
        arena(h);
        for (int z = 20; z <= 23; z++) for (int y = 3; y <= 5; y++) cell(h, false, 16, y, z, Blocks.AIR);
        cell(h, false, 16, 3, 23, Blocks.WATER);
        stairsWest(h, false, 20);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 16.5f, 3, 22.5f);
        quiet(h, c);
        long[] since = {-1};
        h.onEachTick(() -> {
            if (h.getTick() >= 30 && since[0] < 0) since[0] = h.getTick();
            if (h.getTick() >= 30 && c.getNavigation().isDone()) go(h, c, false, 15, 6, 17);
        });
        h.succeedWhen(() -> {
            h.assertTrue(since[0] >= 0 && c.getY() >= h.absolutePos(new BlockPos(0, 4, 0)).getY() - .01, "Still in the channel: " + c.position().subtract(h.absoluteVec(Vec3.ZERO)));
            h.assertTrue(h.getTick() - since[0] <= 40, "Out, but after " + (h.getTick() - since[0]) + " ticks");
        });
    }

    private static void pocket(GameTestHelper h, boolean mirror) {
        arena(h);
        // The spring (16,3,22) flows into the hole (16,3,23), under a roof (stone at y5); the ledge (15,4,22) lies beyond the wall of the spring.
        for (int y = 4; y <= 5; y++) for (int z = 21; z <= 22; z++) cell(h, mirror, 16, y, z, Blocks.AIR);
        cell(h, mirror, 16, 3, 22, Blocks.WATER);
        cell(h, mirror, 16, 3, 23, Blocks.AIR); cell(h, mirror, 16, 4, 23, Blocks.AIR);
        stairsWest(h, mirror, 22);
        // Carried into the hole already, past the corner: along the wall 1.3, across it 0.8.
        CompanionEntity c = mirror ? h.spawn(AICompanionMod.COMPANION.get(), 23.3f, 3, 16.3f) : h.spawn(AICompanionMod.COMPANION.get(), 16.3f, 3, 23.3f);
        quiet(h, c);
        h.onEachTick(() -> {
            if (h.getTick() == 30) { Vec3 at = h.absoluteVec(mirror ? new Vec3(23.3, 3, 16.3) : new Vec3(16.3, 3, 23.3)); c.teleportTo(at.x, at.y, at.z); c.setDeltaMovement(Vec3.ZERO); }
            if (h.getTick() >= 31 && c.getNavigation().isDone()) go(h, c, mirror, 15, 6, 19); });
        h.succeedWhen(() -> h.assertTrue(h.getTick() > 31 && c.getY() >= h.absolutePos(new BlockPos(0, 4, 0)).getY() - .01, "Still in the water: " + c.position().subtract(h.absoluteVec(Vec3.ZERO)) + " " + h.getLevel().getFluidState(h.absolutePos(new BlockPos(mirror ? 23 : 16, 3, mirror ? 16 : 23)))));
    }

    /** Solid ground to y5, the sky above, bedrock below. */
    private static void arena(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= 12; y++)
            h.setBlock(new BlockPos(x, y, z), y == 0 ? Blocks.BEDROCK : y <= 5 ? Blocks.STONE : Blocks.AIR);
    }

    /** The ledge (15,4,*) a block over the water at (16,3,*), then steps north (-z) up to the surface: (15,5,z-1), (15,6,z-2). */
    private static void stairsWest(GameTestHelper h, boolean mirror, int z) {
        for (int[] at : new int[][]{{15, 4, 0}, {15, 5, 0}, {15, 5, -1}}) cell(h, mirror, at[0], at[1], z + at[2], Blocks.AIR);
    }

    private static void cell(GameTestHelper h, boolean mirror, int x, int y, int z, net.minecraft.world.level.block.Block block) {
        h.setBlock(mirror ? new BlockPos(z, y, x) : new BlockPos(x, y, z), block);
    }

    private static void go(GameTestHelper h, CompanionEntity c, boolean mirror, int x, int y, int z) {
        BlockPos to = h.absolutePos(mirror ? new BlockPos(z, y, x) : new BlockPos(x, y, z));
        c.getNavigation().moveTo(to.getX() + .5, to.getY(), to.getZ() + .5, 1.0);
    }

    private static void quiet(GameTestHelper h, CompanionEntity c) {
        bind(h, c, 28, SURFACE, 28);
        c.setLifestyle(false, false);
        c.setFollowing(false);
    }

    private static boolean has(CompanionEntity c) {
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.RAW_IRON)) return true;
        return false;
    }

    /** The solid cells on the line from his eyes to the top face of the ore become air: the ore is in sight, and no way to walk. */
    private static void slit(GameTestHelper h, CompanionEntity c, BlockPos ore) {
        Vec3 end = h.absolutePos(ore).getCenter().add(0, .52, 0);
        Set<BlockPos> line = new LinkedHashSet<>();
        BlockGetter.traverseBlocks(c.getEyePosition(), end, line, (cells, cell) -> { cells.add(cell.immutable()); return null; }, cells -> null);
        java.util.Map<BlockPos, net.minecraft.world.level.block.state.BlockState> was = new java.util.LinkedHashMap<>();
        for (BlockPos cell : line) {
            var state = h.getLevel().getBlockState(cell);
            if (cell.equals(h.absolutePos(ore)) || state.getCollisionShape(h.getLevel(), cell).isEmpty()) continue;
            h.getLevel().setBlock(cell, Blocks.AIR.defaultBlockState(), 3);
            was.put(cell, state);
        }
        // Every other cut cell under the open sky gets a lid of what was cut, so that the cut is no trench to walk down.
        boolean lidded = false;
        for (var cut : was.entrySet()) {
            BlockPos above = cut.getKey().above();
            boolean underSky = !line.contains(above) && h.getLevel().getBlockState(above).isAir() && h.getLevel().canSeeSky(above)
                    && !c.getBoundingBox().intersects(new net.minecraft.world.phys.AABB(above));
            boolean lid = underSky && (!lidded || was.containsKey(cut.getKey().below()));
            if (lid) h.getLevel().setBlock(above, cut.getValue(), 3);
            lidded = lid;
        }
    }

    private static void bind(GameTestHelper h, CompanionEntity c, int x, int y, int z) {
        ServerPlayer owner = h.makeMockServerPlayerInLevel();
        BlockPos at = h.absolutePos(new BlockPos(x, y, z));
        owner.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        owner.setInvulnerable(true);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setSearchRadius(16);
    }
}
