package dev.aicompanion.gametest;

import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionMineSite;
import dev.aicompanion.entity.CompanionPlayerBuilds;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.StructureTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.structures.MineshaftPieces;
import net.minecraft.world.level.levelgen.structure.structures.MineshaftStructure;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static dev.aicompanion.gametest.CompanionMineArena.CENTER;
import static dev.aicompanion.gametest.CompanionMineArena.GROUND;
import static dev.aicompanion.gametest.CompanionMineArena.TIMEOUT;
import static dev.aicompanion.gametest.CompanionMineArena.count;
import static dev.aicompanion.gametest.CompanionMineArena.ended;
import static dev.aicompanion.gametest.CompanionMineArena.mountain;
import static dev.aicompanion.gametest.CompanionMineArena.report;
import static dev.aicompanion.gametest.CompanionMineArena.rig;
import static dev.aicompanion.gametest.CompanionMineArena.start;

/**
 * Ticket 186 (run lava of seed 7, void-2 of seed 7): the planks and fences of an abandoned mineshaft read as the player's building, so every step of a new
 * staircase up within three blocks of them was refused and the diamond goal stopped for good with a working iron pickaxe in the bag. A mine started again
 * in a pit under the ground, its old stairs not on record, a timbered corridor three blocks off on either side of him: every side of the first step is shut.
 */
@GameTestHolder(dev.aicompanion.AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMineShaftHouseTests {
    /** The pit: far enough east of the entrance on the surface that no rescue digs toward it, its feet in the deepslate (or in the stone, for the soil). */
    private static final int PIT_EAST = 16, PIT_FEET = 8, SOIL_PIT_EAST = 18, SOIL_PIT_FEET = 12, SOIL_FROM = 15;
    /** The corridors north and south of the pit: their supports and whatever a player put there stand this far from him. */
    private static final int CORRIDOR = 3;
    private static final int[] SIDES = {-CORRIDOR, CORRIDOR};
    /** The wear left on the iron pickaxe: enough for the height, under what is kept for ore and the staircase out of the pit; and for the rock under the soil only. */
    private static final int IRON_LEFT = 84, IRON_FOR_ROCK = 8, ROCK_CELLS = 6, SURFACE_MARGIN = 2;
    private static final String SHUT = "путь наверх закрыт", NO_STONE = "Каменной кирки у меня нет";

    private CompanionMineShaftHouseTests() { }

    @GameTest(batch = "mine_shaft_house", template = "marathon_cave", timeoutTicks = 2 * TIMEOUT, skyAccess = true)
    public static void climbsOutPastAnAbandonedMineshaft(GameTestHelper h) {
        CompanionEntity c = pit(h, PIT_EAST, PIT_FEET, IRON_LEFT);
        List<BlockPos> timber = corridors(h, c.blockPosition());
        Runnable forget = mineshaft(h, c.blockPosition());
        List<BlockState> built = timber.stream().map(h.getLevel()::getBlockState).toList();
        int surface = c.mineSite().origin().getY() - SURFACE_MARGIN;
        order(h, c, forget, result -> {
            h.assertTrue(!result.message().contains(SHUT) && c.getBlockY() >= surface,
                    "He said «" + result.message() + "» at height " + c.getBlockY() + ", below the surface at " + surface + " | " + report(c));
            for (int i = 0; i < timber.size(); i++) {
                h.assertTrue(h.getLevel().getBlockState(timber.get(i)).getBlock() == built.get(i).getBlock(), "The timber of the mineshaft was cut at " + timber.get(i));
            }
        });
    }

    /** The same planks with no mineshaft about them are somebody's: no staircase comes up by them, and the pickaxe he carries is not said to be missing. */
    @GameTest(batch = "mine_shaft_house", template = "marathon_cave", timeoutTicks = 2 * TIMEOUT, skyAccess = true)
    public static void planksAndFencesUnderTheGroundStayAHouse(GameTestHelper h) {
        CompanionEntity c = pit(h, PIT_EAST, PIT_FEET, IRON_LEFT);
        corridors(h, c.blockPosition());
        staysShut(h, c, () -> { });
    }

    @GameTest(batch = "mine_shaft_house", template = "marathon_cave", timeoutTicks = 2 * TIMEOUT, skyAccess = true)
    public static void aChestInAMineshaftStaysThePlayers(GameTestHelper h) {
        CompanionEntity c = pit(h, PIT_EAST, PIT_FEET, IRON_LEFT);
        corridors(h, c.blockPosition());
        for (int side : SIDES) h.getLevel().setBlock(c.blockPosition().offset(0, 0, side), Blocks.CHEST.defaultBlockState(), 2 | 16);
        staysShut(h, c, mineshaft(h, c.blockPosition()));
    }

    @GameTest(batch = "mine_shaft_house", template = "marathon_cave", timeoutTicks = 2 * TIMEOUT, skyAccess = true)
    public static void aBedInAMineshaftStaysThePlayers(GameTestHelper h) {
        CompanionEntity c = pit(h, PIT_EAST, PIT_FEET, IRON_LEFT);
        corridors(h, c.blockPosition());
        BlockState bed = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.EAST);
        for (int side : SIDES) {
            BlockPos foot = c.blockPosition().offset(0, 0, side);
            h.getLevel().setBlock(foot, bed.setValue(BedBlock.PART, BedPart.FOOT), 2 | 16);
            h.getLevel().setBlock(foot.east(), bed.setValue(BedBlock.PART, BedPart.HEAD), 2 | 16);
        }
        staysShut(h, c, mineshaft(h, c.blockPosition()));
    }

    /** Planks and fences the player set down himself in a mineshaft, too few for a home: known by the record of his hand, block by block. */
    @GameTest(batch = "mine_shaft_house", template = "marathon_cave", timeoutTicks = 2 * TIMEOUT, skyAccess = true)
    public static void planksThePlayerSetInAMineshaftStayHis(GameTestHelper h) {
        CompanionEntity c = pit(h, PIT_EAST, PIT_FEET, IRON_LEFT);
        List<BlockPos> timber = corridors(h, c.blockPosition());
        Runnable forget = mineshaft(h, c.blockPosition());
        CompanionPlayerBuilds builds = CompanionPlayerBuilds.get(h.getLevel().getServer());
        for (BlockPos pos : timber) builds.record(c.getOwnerId(), h.getLevel(), pos, h.getLevel().getBlockState(pos));
        staysShut(h, c, forget);
    }

    /** A block of a player's making with no block entity, of no kind a mineshaft is made of. */
    @GameTest(batch = "mine_shaft_house", template = "marathon_cave", timeoutTicks = 2 * TIMEOUT, skyAccess = true)
    public static void aCraftingTableInAMineshaftStaysThePlayers(GameTestHelper h) {
        CompanionEntity c = pit(h, PIT_EAST, PIT_FEET, IRON_LEFT);
        corridors(h, c.blockPosition());
        for (int side : SIDES) h.getLevel().setBlock(c.blockPosition().offset(0, 0, side), Blocks.CRAFTING_TABLE.defaultBlockState(), 2 | 16);
        staysShut(h, c, mineshaft(h, c.blockPosition()));
    }

    /** The last blocks to the surface are soil, and the iron pickaxe has wear for the rock under them only: the soil goes by hand, as a player digs it. */
    @GameTest(batch = "mine_shaft_house", template = "marathon_cave", timeoutTicks = 2 * TIMEOUT, skyAccess = true)
    public static void digsTheSoilByHandToSpareTheLastOfThePickaxe(GameTestHelper h) {
        CompanionEntity c = pit(h, SOIL_PIT_EAST, SOIL_PIT_FEET, IRON_FOR_ROCK);
        BlockPos stand = c.blockPosition();
        for (int x = 1; x < CompanionMineArena.SIZE - 1; x++) for (int z = 1; z < CompanionMineArena.SIZE - 1; z++) for (int y = SOIL_FROM; y < GROUND; y++) {
            BlockPos cell = new BlockPos(x, y, z);
            if (h.getBlockState(cell).is(Blocks.STONE)) h.getLevel().setBlock(h.absolutePos(cell), Blocks.DIRT.defaultBlockState(), 2 | 16);
        }
        int surface = c.mineSite().origin().getY() - SURFACE_MARGIN;
        CompanionMineClimbOutTests.climb(h, c, stand, result -> {
            h.assertTrue(result.success() && c.getBlockY() >= surface, "He said «" + result.message() + "» at height " + c.getBlockY() + ", below the surface at " + surface + " | " + report(c));
            h.assertTrue(count(c, Items.IRON_PICKAXE) == 1, "The iron pickaxe was worn out on the soil | " + report(c));
            h.assertTrue(left(c) >= IRON_FOR_ROCK - ROCK_CELLS, "The pickaxe was spent on the soil: " + left(c) + " wear left | " + report(c));
        });
    }

    private static int left(CompanionEntity c) {
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.IRON_PICKAXE)) return c.getItem(slot).getMaxDamage() - c.getItem(slot).getDamageValue();
        ItemStack held = c.getMainHandItem();
        return held.is(Items.IRON_PICKAXE) ? held.getMaxDamage() - held.getDamageValue() : 0;
    }

    /** The order ends under the ground with the way up shut, and says nothing of a missing pickaxe while he carries one. */
    private static void staysShut(GameTestHelper h, CompanionEntity c, Runnable forget) {
        int feet = c.blockPosition().getY();
        order(h, c, forget, result -> {
            h.assertTrue(result.message().contains(SHUT) && c.getBlockY() <= feet + 1, "He said «" + result.message() + "» at height " + c.getBlockY() + " | " + report(c));
            h.assertTrue(!result.message().contains(NO_STONE), "A missing stone pickaxe is blamed with an iron one in the bag: " + result.message() + " | " + report(c));
        });
    }

    /** The mine is ordered where he stands, and its first end is looked at once: what the self-rescue does after it is no part of the order. */
    private static void order(GameTestHelper h, CompanionEntity c, Runnable forget, Consumer<CompanionActionResult> check) {
        long id = start(h, c, 1);
        boolean[] seen = {false};
        h.onEachTick(() -> {
            if (seen[0] || c.isWorking() || c.isGatheringTask()) return;
            seen[0] = true;
            forget.run();
            check.accept(ended(h, c, id));
            h.succeed();
        });
    }

    /**
     * A pit under the ground of the mountain, the mine started again in it with the entrance on the surface alone on record; he stands in it with the bag
     * of the run: an iron pickaxe with {@code wear} left, cobbled deepslate, one stick and a crafting table, no wood for a stone pickaxe.
     */
    private static CompanionEntity pit(GameTestHelper h, int east, int feet, int wear) {
        mountain(h, false);
        BlockPos stand = h.absolutePos(new BlockPos(CENTER + east, feet, CENTER));
        for (int y = 0; y <= 2; y++) h.getLevel().setBlock(stand.above(y), Blocks.AIR.defaultBlockState(), 2 | 16);
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        c.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        ItemStack iron = new ItemStack(Items.IRON_PICKAXE);
        iron.setDamageValue(iron.getMaxDamage() - wear);
        c.setItem(0, iron);
        c.setItem(1, ItemStack.EMPTY);
        c.setItem(4, new ItemStack(Items.COBBLED_DEEPSLATE, 32));
        c.setItem(5, new ItemStack(Items.STICK));
        c.setItem(6, new ItemStack(Items.CRAFTING_TABLE));
        CompanionMineSite site = c.mineSite();
        site.start(h.absolutePos(new BlockPos(CENTER, GROUND + 1, CENTER)), Direction.NORTH);
        site.restart(stand, Direction.NORTH);
        site.buried(true);
        h.assertTrue(site.above().size() == 1, "The record of the way up is not the entrance alone: " + site.above().size() + " cells");
        c.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        return c;
    }

    /**
     * Two corridors two wide, {@link #CORRIDOR} blocks north and south of him, each with a mineshaft's support in it (two fences and the plank beam over
     * them) and a plank floor under it. Returns the timber.
     */
    private static List<BlockPos> corridors(GameTestHelper h, BlockPos stand) {
        var level = h.getLevel();
        List<BlockPos> timber = new ArrayList<>();
        for (int side : SIDES) {
            for (int x = -2; x <= 2; x++) for (int y = 0; y <= 2; y++) {
                level.setBlock(stand.offset(x, y, side), Blocks.AIR.defaultBlockState(), 2 | 16);
                level.setBlock(stand.offset(x, y, side + Integer.signum(side)), Blocks.AIR.defaultBlockState(), 2 | 16);
            }
            for (int x : new int[]{-1, 1}) for (int y = 0; y <= 1; y++) {
                BlockPos post = stand.offset(x, y, side);
                level.setBlock(post, Blocks.OAK_FENCE.defaultBlockState(), 2 | 16);
                timber.add(post);
            }
            for (int x = -2; x <= 2; x++) {
                BlockPos floor = stand.offset(x, -1, side);
                level.setBlock(floor, Blocks.OAK_PLANKS.defaultBlockState(), 2 | 16);
                timber.add(floor);
            }
            for (int x = -1; x <= 1; x++) {
                BlockPos beam = stand.offset(x, 2, side);
                level.setBlock(beam, Blocks.OAK_PLANKS.defaultBlockState(), 2 | 16);
                timber.add(beam);
            }
        }
        return timber;
    }

    /** Registers both corridors as pieces of a mineshaft; returns what takes the registration out of the chunks again. */
    private static Runnable mineshaft(GameTestHelper h, BlockPos stand) {
        var level = h.getLevel();
        Structure structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.MINESHAFT);
        List<StructurePiece> pieces = new ArrayList<>();
        for (int side : SIDES) {
            BoundingBox box = BoundingBox.fromCorners(stand.offset(-2, 0, side), stand.offset(2, 2, side + Integer.signum(side)));
            pieces.add(new MineshaftPieces.MineShaftCorridor(0, RandomSource.create(0), box, Direction.EAST, MineshaftStructure.Type.NORMAL));
        }
        LevelChunk home = level.getChunkAt(stand);
        long key = home.getPos().toLong();
        home.setStartForStructure(structure, new StructureStart(structure, home.getPos(), 0, new PiecesContainer(pieces)));
        int reach = CORRIDOR + 2;
        List<ChunkPos> chunks = ChunkPos.rangeClosed(new ChunkPos(stand.offset(-2, 0, -reach)), new ChunkPos(stand.offset(2, 0, reach))).toList();
        for (ChunkPos pos : chunks) level.getChunk(pos.x, pos.z).addReferenceForStructure(structure, key);
        for (int side : SIDES) {
            h.assertTrue(level.structureManager().getStructureWithPieceAt(stand.offset(0, 2, side), StructureTags.MINESHAFT).isValid(), "The corridor is no mineshaft to the game");
        }
        return () -> {
            Map<Structure, StructureStart> starts = new HashMap<>(home.getAllStarts());
            starts.remove(structure);
            home.setAllStarts(starts);
            for (ChunkPos pos : chunks) {
                LevelChunk chunk = level.getChunk(pos.x, pos.z);
                Map<Structure, LongSet> refs = new HashMap<>();
                chunk.getAllReferences().forEach((kind, set) -> refs.put(kind, new LongOpenHashSet(set)));
                LongSet own = refs.get(structure);
                if (own != null) own.remove(key);
                if (own != null && own.isEmpty()) refs.remove(structure);
                chunk.setAllReferences(refs);
            }
        };
    }
}
