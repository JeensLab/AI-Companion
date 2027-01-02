package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionFacts;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.structures.BuriedTreasurePieces;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * Ticket 457: brought to the portal room under the ground, out of arrows and food, he does not climb out for them on his own. The scene
 * is the live one: down below his mine's entrance, set out, eyes for every frame, a full bag, and a stronghold come to while he waits.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionStrongholdStayTests {
    private static final String BATCH = "stronghold_stay";
    private static final List<LevelChunk> STRONGHOLDS = new ArrayList<>();

    @AfterBatch(batch = BATCH) public static void after(ServerLevel level) {
        Structure structure = structure(level);
        STRONGHOLDS.forEach(chunk -> chunk.setStartForStructure(structure, StructureStart.INVALID_START));
        STRONGHOLDS.clear();
        CompanionFixtureCleanup.afterAtomicTests(level);
    }

    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 600)
    public static void atThePortalRoomWithNoArrowsNorFoodHeStaysAndSaysSo(GameTestHelper h) {
        var s = deep(h);
        arrive(h, s, () -> { }, () -> {
            String said = s.c().autonomyLine();
            h.assertTrue(said.contains("стрел нет") && said.contains("Еды мало") && said.contains("вставь очи"), "Said: " + said);
        });
    }

    /** A try for the bow begun on the way there is over once they are there. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 600)
    public static void aTryForArrowsBegunOnTheWayEndsAtTheStronghold(GameTestHelper h) {
        var s = deep(h);
        arrive(h, s, () -> s.restore("bow_again"), () -> { });
    }

    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 600)
    public static void shortOfFoodOnlyHeStaysAndAsksForIt(GameTestHelper h) {
        var s = deep(h);
        s.c().setItem(8, new ItemStack(Items.ARROW, 64)); s.c().setItem(20, new ItemStack(Items.ARROW, 32));
        arrive(h, s, () -> { }, () -> {
            String said = s.c().autonomyLine();
            h.assertTrue(said.contains("Еды мало") && !said.contains("стрел"), "Said: " + said);
        });
    }

    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 600)
    public static void shortOfEyesHeStaysToo(GameTestHelper h) {
        var s = deep(h, "set_out", "trip:nether", "trip:fortress");
        s.c().setItem(12, new ItemStack(Items.ENDER_EYE, 10));
        arrive(h, s, () -> { }, () -> { });
    }

    /** The player goes up the stairs by himself: he follows, with no errand of his own on the way. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 1200)
    public static void thePlayerGoneUpIsFollowed(GameTestHelper h) {
        var s = deep(h);
        for (int x = 17; x <= 27; x++) for (int z = 5; z <= 11; z++) for (int y = 1; y <= Math.min(x - 16, 4); y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        int[] at = {-1};
        h.onEachTick(() -> {
            if (at[0] < 0 && s.state().equals("TOGETHER")) {
                stronghold(h, s);
                at[0] = (int) h.getTick();
            } else if (at[0] >= 0 && h.getTick() == at[0] + 60) {
                BlockPos top = h.absolutePos(new BlockPos(24, 5, 8));
                s.p().teleportTo(top.getX() + .5, top.getY(), top.getZ() + .5);
            } else if (at[0] >= 0) h.assertTrue(s.state().equals("TOGETHER"), "Off on his own: " + s.told());
        });
        h.succeedWhen(() -> h.assertTrue(at[0] >= 0 && h.getTick() > at[0] + 100 && s.c().getY() >= s.p().getY() - .5 && s.c().distanceTo(s.p()) < 8,
                "He is at " + h.relativePos(s.c().blockPosition()) + ": " + s.told()));
    }

    /** Waits for the goal to stand at «найти крепость», brings them to the stronghold and sees that he stays for ten seconds. */
    private static void arrive(GameTestHelper h, CompanionDragonGoalTests.Scene s, Runnable before, Runnable then) {
        long[] at = {-1};
        BlockPos[] stood = {null};
        h.onEachTick(() -> {
            if (at[0] < 0) {
                if (!s.state().equals("TOGETHER")) return;
                before.run();
                stronghold(h, s);
                at[0] = h.getTick(); stood[0] = s.c().blockPosition();
                return;
            }
            h.assertTrue(s.state().equals("TOGETHER") && s.c().blockPosition().getY() == stood[0].getY(),
                    "Off on his own from " + h.relativePos(stood[0]) + " to " + h.relativePos(s.c().blockPosition()) + ": " + s.told());
            if (h.getTick() < at[0] + 200) return;
            h.assertTrue(s.mark("открыть портал и войти в Край").equals("CURRENT") || s.count(Items.ENDER_EYE) < 12, "Not at the portal: " + s.told());
            then.run();
            h.succeed();
        });
    }

    private static CompanionDragonGoalTests.Scene deep(GameTestHelper h) { return deep(h, "set_out", "trip:nether", "trip:fortress", "twelve", "eyes"); }

    /** Under a stone roof, below the entrance of his own mine, with the bag of the live run: no arrow, no cooked food, no free cell. */
    private static CompanionDragonGoalTests.Scene deep(GameTestHelper h, String... reached) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        var s = CompanionDragonGoalTests.in(h, h.getLevel(), h.absolutePos(BlockPos.ZERO));
        for (int x = 0; x <= 16; x++) for (int z = 2; z <= 14; z++) h.setBlock(new BlockPos(x, 4, z), Blocks.STONE);
        s.c().mineSite().start(s.c().blockPosition().above(8), Direction.EAST);
        s.kit(); s.c().setItem(2, new ItemStack(Items.COBBLESTONE, 55)); s.c().setItem(3, new ItemStack(Items.PORKCHOP, 7));
        s.c().setItem(8, ItemStack.EMPTY); s.c().setItem(20, ItemStack.EMPTY); s.c().setItem(12, new ItemStack(Items.ENDER_EYE, 12));
        h.assertTrue(CompanionFacts.of(s.c()).belowMine(), "The scene is not down in a mine");
        s.start();
        for (String key : reached) s.restore(key);
        for (int slot = 0; slot < s.c().getContainerSize(); slot++)
            if (slot != 8 && slot != 20 && s.c().getItem(slot).isEmpty()) s.c().setItem(slot, new ItemStack(Items.COAL, 64));
        return s;
    }

    private static void stronghold(GameTestHelper h, CompanionDragonGoalTests.Scene s) {
        Structure structure = structure(h.getLevel());
        BlockPos at = s.c().blockPosition();
        LevelChunk chunk = h.getLevel().getChunkAt(at);
        chunk.setStartForStructure(structure, new StructureStart(structure, chunk.getPos(), 0, new PiecesContainer(List.of(new BuriedTreasurePieces.BuriedTreasurePiece(at)))));
        chunk.addReferenceForStructure(structure, chunk.getPos().toLong());
        STRONGHOLDS.add(chunk);
    }

    private static Structure structure(ServerLevel level) {
        return level.registryAccess().registryOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.STRONGHOLD);
    }
}
