package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionConversation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.structures.BuriedTreasurePieces;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A building he first sees: one ready word for its kind, only for blocks of it that he sees. The scenes are real structure starts put
 * into the chunks of the test, one piece to a cell, inside a stone yard so the copies of a test beside it are not in sight.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionBuildingSightTests {
    private CompanionBuildingSightTests() { }

    private record Rig(CompanionEntity companion, ServerPlayer player) { }

    @GameTest(template = "tall_tree", batch = "building_once", timeoutTicks = 200)
    public static void aVillageHeSeesGetsOneWordAndNeverASecond(GameTestHelper h) {
        var c = rig(h).companion();
        var village = build(h, BuiltinStructures.VILLAGE_PLAINS, Blocks.OAK_PLANKS, wall(24));
        look(h, c);
        h.runAfterDelay(5, () -> {
            String said = c.socialObservation();
            h.assertTrue(c.socialSequence() == 1 && CompanionConversation.isLine(said) && !CompanionConversation.isUrgent(said)
                    && said.contains("деревн"), "No ready word for the village he sees: " + said);
            // Saved, loaded and looked again, with another village of the game beside the first: nothing more about villages.
            var other = build(h, BuiltinStructures.VILLAGE_DESERT, Blocks.OAK_PLANKS, wall(8));
            look(h, c);
            h.runAfterDelay(5, () -> {
                h.assertTrue(c.socialSequence() == 1, "A second word on a village: " + c.socialObservation());
                // He still looks: another kind gets its own word.
                var mine = build(h, BuiltinStructures.MINESHAFT, Blocks.OAK_FENCE, column(22));
                look(h, c);
                h.runAfterDelay(5, () -> {
                    h.assertTrue(c.socialSequence() == 2 && c.socialObservation().contains("шахт"), "No word for the mineshaft: " + c.socialObservation());
                    finish(h, village, other, mine);
                });
            });
        });
    }

    @GameTest(template = "tall_tree", batch = "building_wall", timeoutTicks = 200)
    public static void noWordForAHouseBehindAWall(GameTestHelper h) {
        var c = rig(h).companion();
        var village = build(h, BuiltinStructures.VILLAGE_PLAINS, Blocks.OAK_PLANKS, wall(24));
        for (int x = 4; x < 29; x++) for (int y = 1; y <= 10; y++) h.setBlock(new BlockPos(x, y, 21), Blocks.STONE);
        look(h, c);
        h.runAfterDelay(5, () -> {
            h.assertTrue(c.socialSequence() == 0, "A word for a village behind a wall: " + c.socialObservation());
            for (int x = 4; x < 29; x++) for (int y = 1; y <= 10; y++) h.setBlock(new BlockPos(x, y, 21), Blocks.AIR);
            look(h, c);
            h.runAfterDelay(5, () -> {
                h.assertTrue(c.socialSequence() == 1 && c.socialObservation().contains("деревн"), "The wall gone, no word: " + c.socialObservation());
                finish(h, village);
            });
        });
    }

    /** Grass, earth, stone, a tree and sandstone inside the box of a piece are the ground of the world, not the building. */
    @GameTest(template = "tall_tree", batch = "building_ground", timeoutTicks = 200)
    public static void noWordForTheGroundInsideTheBoxOfABuilding(GameTestHelper h) {
        var c = rig(h).companion();
        var ground = new Block[]{Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.STONE, Blocks.OAK_LOG, Blocks.SANDSTONE, Blocks.SNOW_BLOCK, Blocks.OAK_LEAVES};
        var cells = wall(24);
        var temple = build(h, BuiltinStructures.DESERT_PYRAMID, Blocks.STONE, cells);
        for (int i = 0; i < cells.size(); i++) h.setBlock(cells.get(i), ground[i % ground.length]);
        look(h, c);
        h.runAfterDelay(5, () -> {
            h.assertTrue(c.socialSequence() == 0, "A word for the ground alone: " + c.socialObservation());
            for (var cell : cells) h.setBlock(cell, Blocks.CUT_SANDSTONE);
            look(h, c);
            h.runAfterDelay(5, () -> {
                h.assertTrue(c.socialSequence() == 1 && c.socialObservation().contains("пустын"), "No word for the temple: " + c.socialObservation());
                finish(h, temple);
            });
        });
    }

    /** Snow blocks are what an igloo is built of. */
    @GameTest(template = "tall_tree", batch = "building_igloo", timeoutTicks = 100)
    public static void anIglooOfSnowIsSeen(GameTestHelper h) {
        var c = rig(h).companion();
        var igloo = build(h, BuiltinStructures.IGLOO, Blocks.SNOW_BLOCK, wall(24));
        look(h, c);
        h.runAfterDelay(5, () -> {
            h.assertTrue(c.socialSequence() == 1 && c.socialObservation().contains("иглу"), "No word for the igloo: " + c.socialObservation());
            finish(h, igloo);
        });
    }

    /** The chunk says a structure starts far away, in a chunk not loaded: it is left as it is, and the village in sight is still named. */
    @GameTest(template = "tall_tree", batch = "building_unloaded", timeoutTicks = 100)
    public static void aStartInAChunkNotLoadedIsNotAskedFor(GameTestHelper h) {
        var c = rig(h).companion();
        var level = h.getLevel();
        var village = build(h, BuiltinStructures.VILLAGE_PLAINS, Blocks.OAK_PLANKS, wall(24));
        var mineshaft = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.MINESHAFT);
        ChunkPos here = c.chunkPosition(), far = new ChunkPos(here.x + 300, here.z + 300);
        level.getChunk(here.x, here.z).addReferenceForStructure(mineshaft, far.toLong());
        h.assertTrue(level.getChunkSource().getChunkNow(far.x, far.z) == null, "The far chunk is loaded before the look");
        look(h, c);
        h.runAfterDelay(5, () -> {
            h.assertTrue(level.getChunkSource().getChunkNow(far.x, far.z) == null, "The look loaded the chunk of a far start");
            h.assertTrue(c.socialSequence() == 1 && c.socialObservation().contains("деревн"), "The look did not happen: " + c.socialObservation());
            level.getChunk(here.x, here.z).getReferencesForStructure(mineshaft).remove(far.toLong());
            finish(h, village);
        });
    }

    /** Talking on his own off, and the owner out of earshot: the kind is not spent, he says it later. */
    @GameTest(template = "tall_tree", batch = "building_quiet", timeoutTicks = 200)
    public static void aBuildingSeenWhileHeMayNotSpeakIsNotSpent(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion(); var p = rig.player();
        var village = build(h, BuiltinStructures.VILLAGE_PLAINS, Blocks.OAK_PLANKS, wall(24));
        c.setLifestyle(false, false);
        look(h, c);
        h.runAfterDelay(5, () -> {
            h.assertTrue(c.socialSequence() == 0, "A word with talking off: " + c.socialObservation());
            c.setLifestyle(false, true);
            p.teleportTo(c.getX() + 150, c.getY(), c.getZ());
            look(h, c);
            h.runAfterDelay(5, () -> {
                h.assertTrue(c.socialSequence() == 0, "A word with nobody to hear: " + c.socialObservation());
                p.teleportTo(c.getX() - 3, c.getY(), c.getZ() - 3);
                look(h, c);
                h.runAfterDelay(5, () -> {
                    h.assertTrue(c.socialSequence() == 1 && c.socialObservation().contains("деревн"), "The village was spent unsaid: " + c.socialObservation());
                    finish(h, village);
                });
            });
        });
    }

    @GameTest(template = "tall_tree", batch = "building_fight", timeoutTicks = 200)
    public static void inAFightTheWordWaits(GameTestHelper h) {
        var c = rig(h).companion();
        var village = build(h, BuiltinStructures.VILLAGE_PLAINS, Blocks.OAK_PLANKS, wall(24));
        CompanionInstantLines.setFoeCalls(c, false, 60);
        var zombie = h.spawn(EntityType.ZOMBIE, 16, 1, 16);
        zombie.setNoAi(true);
        zombie.setInvulnerable(true);
        zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        zombie.moveTo(c.getX() + 5, c.getY(), c.getZ());
        h.runAfterDelay(25, () -> {
            look(h, c);
            h.runAfterDelay(5, () -> {
                h.assertTrue(!c.socialObservation().contains("деревн"), "A word on the village with a monster at hand: " + c.socialObservation());
                zombie.discard();
                h.runAfterDelay(25, () -> {
                    look(h, c);
                    h.runAfterDelay(5, () -> {
                        h.assertTrue(c.socialObservation().contains("деревн"), "No word after the fight: " + c.socialObservation());
                        finish(h, village);
                    });
                });
            });
        });
    }

    /** With the pause over and company talk due as well, the building in sight is what he speaks of. */
    @GameTest(template = "tall_tree", batch = "building_first", timeoutTicks = 100)
    public static void aBuildingInSightGoesAheadOfIdleTalk(GameTestHelper h) {
        var c = rig(h).companion();
        var village = build(h, BuiltinStructures.VILLAGE_PLAINS, Blocks.OAK_PLANKS, wall(24));
        look(h, c);
        c.tickCount = 1438;
        h.runAfterDelay(5, () -> {
            h.assertTrue(c.socialSequence() == 1 && c.socialObservation().contains("деревн"), "Not the village first: " + c.socialObservation());
            finish(h, village);
        });
    }

    @GameTest(template = "tall_tree", batch = "building_death", timeoutTicks = 200)
    public static void whatHeHasSeenGoesThroughADeath(GameTestHelper h) {
        var rig = rig(h); var dead = rig.companion(); var p = rig.player();
        var village = build(h, BuiltinStructures.VILLAGE_PLAINS, Blocks.OAK_PLANKS, wall(24));
        look(h, dead);
        h.runAfterDelay(5, () -> {
            h.assertTrue(dead.socialSequence() == 1, "No word before the death: " + dead.socialSequence());
            dead.die(h.getLevel().damageSources().generic());
            CompoundTag memory = CompanionMemorial.get(h.getLevel().getServer()).returned(p.getUUID());
            dead.discard();
            var back = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
            back.setOwnerId(p.getUUID());
            back.inheritMemory(memory);
            back.setFollowing(false); back.setLifestyle(false, true);
            look(h, back);
            h.runAfterDelay(5, () -> {
                h.assertTrue(back.socialSequence() == 0, "The new body names the village again: " + back.socialObservation());
                var mine = build(h, BuiltinStructures.MINESHAFT, Blocks.OAK_FENCE, column(22));
                look(h, back);
                h.runAfterDelay(5, () -> {
                    h.assertTrue(back.socialSequence() == 1 && back.socialObservation().contains("шахт"), "The new body does not look: " + back.socialObservation());
                    finish(h, village, mine);
                });
            });
        });
    }

    /** Every structure of the game is either one kind with its word or left unnamed; villages and the like by their tags. */
    @GameTest(template = "empty")
    public static void theKindOfEachStructureOfTheGame(GameTestHelper h) {
        Map<String, String> expected = new HashMap<>();
        for (var name : List.of("village_plains", "village_desert", "village_savanna", "village_snowy", "village_taiga")) expected.put(name, "VILLAGE");
        for (var name : List.of("ruined_portal", "ruined_portal_desert", "ruined_portal_jungle", "ruined_portal_swamp", "ruined_portal_mountain",
                "ruined_portal_ocean", "ruined_portal_nether")) expected.put(name, "RUINED_PORTAL");
        for (var name : List.of("shipwreck", "shipwreck_beached")) expected.put(name, "SHIPWRECK");
        for (var name : List.of("mineshaft", "mineshaft_mesa")) expected.put(name, "MINESHAFT");
        expected.put("pillager_outpost", "OUTPOST");
        expected.put("desert_pyramid", "DESERT_PYRAMID");
        expected.put("jungle_pyramid", "JUNGLE_PYRAMID");
        expected.put("swamp_hut", "SWAMP_HUT");
        expected.put("igloo", "IGLOO");
        expected.put("monument", "MONUMENT");
        expected.put("mansion", "MANSION");
        expected.put("ancient_city", "ANCIENT_CITY");
        expected.put("trial_chambers", "TRIAL_CHAMBERS");
        expected.put("stronghold", "STRONGHOLD");
        expected.put("fortress", "FORTRESS");
        expected.put("bastion_remnant", "BASTION");
        expected.put("end_city", "END_CITY");
        var registry = h.getLevel().registryAccess().registryOrThrow(Registries.STRUCTURE);
        Map<String, String> actual = new HashMap<>();
        for (var entry : registry.entrySet()) {
            if (!entry.getKey().location().getNamespace().equals("minecraft")) continue;
            var kind = CompanionBuildingSight.kindOf(registry.wrapAsHolder(entry.getValue()));
            if (kind != null) actual.put(entry.getKey().location().getPath(), kind.name());
        }
        h.assertTrue(actual.equals(expected), "Kinds of structures: " + actual);
        h.succeed();
    }

    /** Seven blocks wide and three high across the yard, at the given z. */
    private static List<BlockPos> wall(int z) {
        var cells = new ArrayList<BlockPos>();
        for (int x = 13; x <= 19; x++) for (int y = 1; y <= 3; y++) cells.add(new BlockPos(x, y, z));
        return cells;
    }

    private static List<BlockPos> column(int x) {
        return List.of(new BlockPos(x, 1, 16), new BlockPos(x, 2, 16), new BlockPos(x, 3, 16));
    }

    private record Built(Structure structure, ChunkPos start, List<BlockPos> cells) { }

    /** A real start of the structure in the chunks of the test, a piece and the block to each cell (the cells are of the test). */
    private static Built build(GameTestHelper h, ResourceKey<Structure> key, Block block, List<BlockPos> cells) {
        var level = h.getLevel();
        var structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getOrThrow(key);
        var pieces = new ArrayList<StructurePiece>();
        var start = level.getChunkAt(h.absolutePos(cells.getFirst()));
        var placed = new ArrayList<BlockPos>();
        for (var cell : cells) {
            h.setBlock(cell, block);
            BlockPos at = h.absolutePos(cell);
            placed.add(at);
            pieces.add(new BuriedTreasurePieces.BuriedTreasurePiece(at));
            level.getChunkAt(at).addReferenceForStructure(structure, start.getPos().toLong());
        }
        start.setStartForStructure(structure, new StructureStart(structure, start.getPos(), 0, new PiecesContainer(pieces)));
        return new Built(structure, start.getPos(), placed);
    }

    /** The structures are taken out of the chunks again: the world of the tests goes on to other tests. */
    private static void finish(GameTestHelper h, Built... built) {
        var level = h.getLevel();
        for (var one : built) {
            for (var at : one.cells()) level.getChunkAt(at).getReferencesForStructure(one.structure()).remove(one.start().toLong());
            var chunk = level.getChunk(one.start().x, one.start().z);
            var starts = new HashMap<>(chunk.getAllStarts());
            starts.remove(one.structure());
            chunk.setAllStarts(starts);
        }
        h.succeed();
    }

    /** The pause between remarks is over (as after a load of a save with it run out), and the next social tick is a few ticks off. */
    private static void look(GameTestHelper h, CompanionEntity c) {
        var saved = new CompoundTag();
        c.addAdditionalSaveData(saved);
        var cadence = new CompoundTag();
        cadence.putLong("Next", h.getLevel().getGameTime());
        saved.put("SocialCadence", cadence);
        c.readAdditionalSaveData(saved);
        c.tickCount = 438;
    }

    /** Oleg in the middle of a stone yard, talking on his own, the player three blocks off within earshot. */
    private static Rig rig(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        for (int i = 3; i <= 29; i++) for (int y = 1; y <= 12; y++) {
            h.setBlock(new BlockPos(i, y, 3), Blocks.STONE);
            h.setBlock(new BlockPos(i, y, 29), Blocks.STONE);
            h.setBlock(new BlockPos(3, y, i), Blocks.STONE);
            h.setBlock(new BlockPos(29, y, i), Blocks.STONE);
        }
        var c = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var p = h.makeMockServerPlayerInLevel();
        p.teleportTo(c.getX() - 3, c.getY(), c.getZ() - 3);
        c.setOwnerId(p.getUUID());
        p.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(p);
        c.setFollowing(false); c.setLifestyle(false, true); c.tickCount = 300;
        return new Rig(c, p);
    }
}
