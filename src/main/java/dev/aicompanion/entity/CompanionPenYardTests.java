package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceGateBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Set;

/** Which fenced ground is a pen that stands ready, and for whom. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPenYardTests {
    /** The north-west cell of the ring, eight by six, and its height. */
    private static final int X = 10, Y = 6, Z = 10, WIDE = 8, LONG = 6;
    private static final BlockPos GATE = new BlockPos(X + 3, Y, Z + LONG - 1);

    private CompanionPenYardTests() { }

    @GameTest(template = "tall_tree")
    public static void aFencedYardWithAGateIsAPen(GameTestHelper h) {
        ring(h, Blocks.OAK_FENCE);
        // A step up inside and a trough of water: still the same yard.
        h.setBlock(new BlockPos(X + 2, Y, Z + 2), Blocks.HAY_BLOCK);
        h.setBlock(new BlockPos(X + 5, Y - 1, Z + 2), Blocks.WATER);
        CompanionPenYard yard = find(h, CompanionGame.Kind.COW, Set.of());
        h.assertTrue(yard != null && !yard.his() && yard.gate().equals(h.absolutePos(GATE)) && yard.side() == Direction.SOUTH, "Not found: " + yard);
        h.assertTrue(yard.cells().size() == (WIDE - 2) * (LONG - 2), "Cells: " + yard.cells().size());
        h.assertTrue(find(h, CompanionGame.Kind.COW, Set.of(h.absolutePos(GATE))) == null, "A pen of his own is taken for a stranger's");
        h.succeed();
    }

    /** With a post missing they would walk out of it. With a second gate left open it is a pen by that gate: he shuts the one he goes by. */
    @GameTest(template = "tall_tree")
    public static void aYardWithAGapIsNoPen(GameTestHelper h) {
        ring(h, Blocks.OAK_FENCE);
        BlockPos post = new BlockPos(X, Y, Z + 2);
        h.setBlock(post, Blocks.AIR);
        h.assertTrue(find(h, CompanionGame.Kind.COW, Set.of()) == null, "A ring with a gap");
        h.setBlock(post, Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.FACING, Direction.WEST).setValue(FenceGateBlock.OPEN, true));
        CompanionPenYard open = find(h, CompanionGame.Kind.COW, Set.of());
        h.assertTrue(open != null && open.gate().equals(h.absolutePos(post)), "Not by the gate that stands open: " + open);
        h.succeed();
    }

    /** Four walls of planks with a gate for a door. */
    @GameTest(template = "tall_tree")
    public static void aHouseIsNoPen(GameTestHelper h) {
        ring(h, Blocks.OAK_PLANKS);
        for (int x = 0; x < WIDE; x++) for (int z = 0; z < LONG; z++) if (edge(x, z)) h.setBlock(new BlockPos(X + x, Y + 1, Z + z), Blocks.OAK_PLANKS);
        h.assertTrue(find(h, CompanionGame.Kind.COW, Set.of()) == null, "A house is taken for a pen");
        h.succeed();
    }

    /** With sheep in it, it is for sheep, or for «any animals». */
    @GameTest(template = "tall_tree")
    public static void aPenOfOthersIsLeftToThem(GameTestHelper h) {
        ring(h, Blocks.OAK_FENCE);
        Entity sheep = h.spawnWithNoFreeWill(EntityType.SHEEP, new BlockPos(X + 3, Y, Z + 3));
        h.assertTrue(find(h, CompanionGame.Kind.COW, Set.of()) == null, "Cows into the sheep's pen");
        h.assertTrue(find(h, CompanionGame.Kind.SHEEP, Set.of()) != null && find(h, null, Set.of()) != null, "Not for sheep either");
        sheep.discard();
        h.succeed();
    }

    private static CompanionPenYard find(GameTestHelper h, CompanionGame.Kind kind, Set<BlockPos> his) {
        return CompanionPenYard.find(h.getLevel(), h.absolutePos(new BlockPos(X + 3, Y, Z + 9)), kind, his);
    }

    private static boolean edge(int x, int z) { return x == 0 || z == 0 || x == WIDE - 1 || z == LONG - 1; }

    /** Flat ground with nothing on it, and the ring with its gate in the south side, shut. */
    private static void ring(GameTestHelper h, Block wall) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = Y - 2; y <= Y + 4; y++)
            h.setBlock(new BlockPos(x, y, z), y < Y ? Blocks.DIRT : Blocks.AIR);
        for (int x = 0; x < WIDE; x++) for (int z = 0; z < LONG; z++) if (edge(x, z)) h.setBlock(new BlockPos(X + x, Y, Z + z), wall);
        h.setBlock(GATE, Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.FACING, Direction.SOUTH));
    }
}
