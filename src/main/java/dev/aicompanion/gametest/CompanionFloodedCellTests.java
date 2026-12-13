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
