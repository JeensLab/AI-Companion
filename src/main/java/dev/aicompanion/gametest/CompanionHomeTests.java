package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionWorkCommands;
import dev.aicompanion.entity.CompanionAutonomy;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionMarkerBoard;
import dev.aicompanion.entity.CompanionMarkers;
import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Oleg goes to what he remembers instead of breeding chests and furnaces, and sets new ones down at home. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionHomeTests {
    private static final int STAND = 8, Z = 64;

    @GameTest(template = "large_search", timeoutTicks = 1600)
    public static void storeWalksToRememberedChestPastSearchRadius(GameTestHelper h) {
        CompanionEntity c = setup(h);
        BlockPos chest = cell(STAND + 40);
        h.setBlock(chest, Blocks.CHEST); c.rememberPlaced(h.absolutePos(chest));
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 12));
        h.assertTrue(CompanionEvents.executeAction(owner(h, c), "store_items", "stone", 1).success(), "Store order not accepted");
        h.succeedWhen(() -> {
            done(h, c);
            h.assertTrue(c.didLastTaskSucceed(), c.getLastTaskResult());
            h.assertTrue(count((Container)h.getBlockEntity(chest), Items.COBBLESTONE) == 12 && blocks(h, Blocks.CHEST) == 1, "Not in the remembered chest: " + c.getLastTaskResult());
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 1600)
    public static void takeWalksToRememberedChest(GameTestHelper h) {
        CompanionEntity c = setup(h);
        BlockPos chest = cell(STAND + 40);
        h.setBlock(chest, Blocks.CHEST); c.rememberPlaced(h.absolutePos(chest));
        ((Container)h.getBlockEntity(chest)).setItem(0, new ItemStack(Items.IRON_INGOT, 5));
        h.assertTrue(CompanionEvents.executeAction(owner(h, c), "take_items", "minecraft:iron_ingot", 5).success(), "Take order not accepted");
        h.succeedWhen(() -> {
            done(h, c);
            h.assertTrue(c.didLastTaskSucceed() && carried(c, Items.IRON_INGOT) == 5, c.getLastTaskResult());
        });
    }

    /** The structure's chunks are held loaded by the test server: the far furnace is out of the search here, not out of the world. */
    @GameTest(template = "large_search", timeoutTicks = 2400)
    public static void smeltWalksToRememberedFurnacePastSearchRadius(GameTestHelper h) {
        CompanionEntity c = setup(h);
        BlockPos furnace = cell(STAND + 56);
        h.setBlock(furnace, Blocks.FURNACE); c.rememberPlaced(h.absolutePos(furnace));
        c.setItem(0, new ItemStack(Items.RAW_IRON, 2)); c.setItem(1, new ItemStack(Items.COAL, 2));
        h.assertTrue(CompanionEvents.executeAction(owner(h, c), "smelt_items", "minecraft:raw_iron", 2).success(), "Smelt order not accepted");
        h.succeedWhen(() -> {
            done(h, c);
            h.assertTrue(c.didLastTaskSucceed() && carried(c, Items.IRON_INGOT) == 2, c.getLastTaskResult());
            h.assertTrue(blocks(h, Blocks.FURNACE) == 1, "A new furnace was set down");
        });
    }

    /** No home in the save at all: only the finished house. The new chest stands inside and the door stays free. */
    @GameTest(template = "large_search", timeoutTicks = 1600)
    public static void oldSaveFinishedHouseGetsTheNewChestInside(GameTestHelper h) {
        CompanionEntity c = setup(h);
        BlockPos base = new BlockPos(STAND + 28, 0, Z - 2);
        house(h, c, base);
        c.setItem(0, new ItemStack(Items.CHEST)); c.setItem(1, new ItemStack(Items.COBBLESTONE, 12));
        h.assertTrue(CompanionEvents.executeAction(owner(h, c), "store_items", "stone", 1).success(), "Store order not accepted");
        h.succeedWhen(() -> {
            done(h, c);
            h.assertTrue(c.didLastTaskSucceed(), c.getLastTaskResult());
            int inside = 0; BlockPos at = null;
            for (BlockPos p : BlockPos.betweenClosed(base.offset(1, 1, 1), base.offset(3, 1, 3))) if (h.getBlockState(p).is(Blocks.CHEST)) { inside++; at = p.immutable(); }
            h.assertTrue(inside == 1 && blocks(h, Blocks.CHEST) == 1, "Chest not inside the house: " + where(h, Blocks.CHEST) + " base " + base + " he at " + h.relativePos(c.blockPosition()) + " " + c.getLastTaskResult());
            h.assertTrue(at.getZ() > base.getZ() + 1, "Chest blocks the door: " + at);
            h.assertTrue(count((Container)h.getBlockEntity(at), Items.COBBLESTONE) == 12, "Stone not stored");
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 20 * 40)
    public static void namedHomeSurvivesDeathAndReachesSummary(GameTestHelper h) {
        CompanionEntity c = setup(h);
        ServerPlayer player = owner(h, c);
        h.assertTrue(CompanionEvents.executeAction(player, "set_home", "", 1).success(), "Home not taken");
        String here = player.blockPosition().toShortString();
        h.assertTrue(c.getPlacesForAi().startsWith("Известные места") && c.getPlacesForAi().contains("дом на " + here), "No home in the summary: " + c.getPlacesForAi());
        c.kill();
        h.succeedWhen(() -> {
            CompanionEntity back = CompanionEvents.getOwnedCompanion(player);
            h.assertTrue(back != null && back.isAlive() && !back.getUUID().equals(c.getUUID()), "He did not come back");
            h.assertTrue(back.getPlacesForAi().contains("дом на " + here), "Forgot home: " + back.getPlacesForAi());
        });
    }

    /** A named home in another dimension is not home here: no walk, the chest stands where he is. */
    @GameTest(template = "large_search", timeoutTicks = 800)
    public static void homeOfAnotherDimensionIsNoHomeHere(GameTestHelper h) {
        CompanionEntity c = setup(h);
        CompoundTag saved = new CompoundTag(); c.addAdditionalSaveData(saved);
        CompoundTag home = new CompoundTag(); home.putString("Dimension", "minecraft:the_nether"); home.putLong("Pos", h.absolutePos(cell(STAND + 40)).asLong());
        saved.put("HomePlace", home); c.readAdditionalSaveData(saved);
        c.setItem(0, new ItemStack(Items.CHEST)); c.setItem(1, new ItemStack(Items.COBBLESTONE, 4));
        h.assertTrue(!c.getPlacesForAi().contains("дом на"), "A home of another dimension shown here: " + c.getPlacesForAi());
        h.assertTrue(CompanionEvents.executeAction(owner(h, c), "store_items", "stone", 1).success(), "Store order not accepted");
        h.succeedWhen(() -> {
            done(h, c);
            h.assertTrue(c.didLastTaskSucceed() && blocks(h, Blocks.CHEST) == 1, c.getLastTaskResult());
            h.assertTrue(c.distanceToSqr(h.absoluteVec(cell(STAND).getCenter())) < 8 * 8, "Walked off for a home that is not here");
        });
    }

    /** The way home is walled off: one chest where he stands, the reason said, and the next order uses that chest. */
    @GameTest(template = "large_search", timeoutTicks = 2400)
    public static void noRouteHomeSaysSoAndPlacesOneChest(GameTestHelper h) {
        CompanionEntity c = setup(h);
        for (int x = STAND - 4; x <= STAND + 4; x++) for (int z = Z - 4; z <= Z + 4; z++) for (int y = 1; y <= 6; y++)
            if (Math.abs(x - STAND) == 4 || Math.abs(z - Z) == 4) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
        BlockPos home = cell(STAND + 50);
        owner(h, c).setPos(h.absoluteVec(home.getCenter()));
        h.assertTrue(CompanionEvents.executeAction(owner(h, c), "set_home", "", 1).success(), "Home not taken");
        owner(h, c).teleportTo(c.getX() + 1, c.getY(), c.getZ());
        c.setItem(0, new ItemStack(Items.CHEST)); c.setItem(1, new ItemStack(Items.COBBLESTONE, 4));
        h.assertTrue(CompanionEvents.executeAction(owner(h, c), "store_items", "stone", 1).success(), "Store order not accepted");
        boolean[] second = {false};
        String[] said = {""};
        h.onEachTick(() -> {
            if (second[0] || c.isWorking() || c.isGatheringTask()) return;
            said[0] = c.getLastTaskResult();
            c.setItem(1, new ItemStack(Items.COBBLESTONE, 5));
            second[0] = CompanionEvents.executeAction(owner(h, c), "store_items", "stone", 1).success();
        });
        h.succeedWhen(() -> {
            h.assertTrue(second[0], "Second store not started");
            done(h, c);
            h.assertTrue(said[0].contains("нет пути"), "The reason was not said: " + said[0]);
            h.assertTrue(blocks(h, Blocks.CHEST) == 1, "A second chest was set down: " + c.getLastTaskResult());
            h.assertTrue(carried(c, Items.COBBLESTONE) == 0, "Second batch not stored: " + c.getLastTaskResult());
        });
    }

    /** The failed walk ends in a dead end with nothing to stand a chest on: he goes back to where he set out and does the order there. */
    @GameTest(template = "large_search", timeoutTicks = 2400)
    public static void noRoomWhereTheWalkFailedGoesBack(GameTestHelper h) {
        CompanionEntity c = setup(h);
        deadEndWithNoRoomForAChest(h);
        BlockPos home = cell(STAND + 50);
        owner(h, c).setPos(h.absoluteVec(home.getCenter()));
        h.assertTrue(CompanionEvents.executeAction(owner(h, c), "set_home", "", 1).success(), "Home not taken");
        owner(h, c).teleportTo(c.getX() + 1, c.getY(), c.getZ());
        c.setItem(0, new ItemStack(Items.CHEST)); c.setItem(1, new ItemStack(Items.COBBLESTONE, 4));
        h.assertTrue(CompanionEvents.executeAction(owner(h, c), "store_items", "stone", 1).success(), "Store order not accepted");
        h.succeedWhen(() -> {
            done(h, c);
            h.assertTrue(c.didLastTaskSucceed() && c.getLastTaskResult().contains("дойти не смог"), c.getLastTaskResult());
            h.assertTrue(blocks(h, Blocks.CHEST) == 1 && carried(c, Items.COBBLESTONE) == 0, "Stone not stored: " + c.getLastTaskResult());
        });
    }

    /** The same dead end after a remembered chest and then home both failed: the two walks do not use up the way back. */
    @GameTest(template = "large_search", timeoutTicks = 3600)
    public static void noRoomAfterTwoFailedWalksStillGoesBack(GameTestHelper h) {
        CompanionEntity c = setup(h);
        deadEndWithNoRoomForAChest(h);
        BlockPos home = cell(STAND + 50), remembered = cell(STAND + 54);
        placedByPlayer(h, c, remembered, Blocks.CHEST);
        owner(h, c).setPos(h.absoluteVec(home.getCenter()));
        h.assertTrue(CompanionEvents.executeAction(owner(h, c), "set_home", "", 1).success(), "Home not taken");
        owner(h, c).teleportTo(c.getX() + 1, c.getY(), c.getZ());
        c.setItem(0, new ItemStack(Items.CHEST)); c.setItem(1, new ItemStack(Items.COBBLESTONE, 4));
        h.assertTrue(CompanionEvents.executeAction(owner(h, c), "store_items", "stone", 1).success(), "Store order not accepted");
        h.succeedWhen(() -> {
            done(h, c);
            h.assertTrue(c.didLastTaskSucceed() && c.getLastTaskResult().contains("дойти не смог"), c.getLastTaskResult());
            h.assertTrue(blocks(h, Blocks.CHEST) == 2 && carried(c, Items.COBBLESTONE) == 0, "Stone not stored: " + c.getLastTaskResult());
        });
    }

    /** A walled-in dead end east of the stand, with no cell to put a chest on. */
    private static void deadEndWithNoRoomForAChest(GameTestHelper h) {
        int east = STAND + 4, end = east + 9;
        for (int x = STAND - 4; x <= STAND + 4; x++) for (int z = Z - 4; z <= Z + 4; z++) for (int y = 1; y <= 6; y++)
            if ((Math.abs(x - STAND) == 4 || Math.abs(z - Z) == 4) && !(x == east && z == Z && y <= 3)) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
        for (int x = east; x <= end; x++) {
            h.setBlock(new BlockPos(x, 1, Z), Blocks.OAK_SLAB);
            for (int y = 1; y <= 4; y++) {
                h.setBlock(new BlockPos(x, y, Z - 1), Blocks.BEDROCK); h.setBlock(new BlockPos(x, y, Z + 1), Blocks.BEDROCK);
                if (x == end) h.setBlock(new BlockPos(x, y, Z), Blocks.BEDROCK);
            }
            h.setBlock(new BlockPos(x, 4, Z), Blocks.BEDROCK);
        }
    }

    /** A chest the player set down himself is where he lives: a new furnace goes there, past the search round Oleg. */
    @GameTest(template = "large_search", timeoutTicks = 1800)
    public static void furnaceGoesWhereThePlayerSetHisChest(GameTestHelper h) {
        CompanionEntity c = setup(h);
        BlockPos chest = cell(STAND + 50);
        h.setBlock(chest, Blocks.CHEST); placedByPlayer(h, c, chest);
        c.setItem(0, new ItemStack(Items.FURNACE)); c.setItem(1, new ItemStack(Items.RAW_IRON, 1)); c.setItem(2, new ItemStack(Items.COAL, 1));
        h.assertTrue(CompanionEvents.executeAction(owner(h, c), "smelt_items", "minecraft:raw_iron", 1).success(), "Smelt order not accepted");
        h.succeedWhen(() -> {
            done(h, c);
            h.assertTrue(c.didLastTaskSucceed(), c.getLastTaskResult());
            h.assertTrue(blocks(h, Blocks.FURNACE) == 1, "No single furnace");
            h.assertTrue(near(h, Blocks.FURNACE, chest, 6), "Furnace not at the player's chest: " + c.getLastTaskResult());
        });
    }

    /** A chest of his in a chunk Oleg has never searched is used without a visit first: it is in the memory of the world. */
    @GameTest(template = "large_search", timeoutTicks = 1600)
    public static void storeGoesToThePlayersOwnChest(GameTestHelper h) {
        CompanionEntity c = setup(h);
        BlockPos chest = cell(STAND + 40);
        h.setBlock(chest, Blocks.CHEST); placedByPlayer(h, c, chest);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 7));
        h.assertTrue(CompanionEvents.executeAction(owner(h, c), "store_items", "stone", 1).success(), "Store order not accepted");
        h.succeedWhen(() -> {
            done(h, c);
            h.assertTrue(c.didLastTaskSucceed() && count((Container)h.getBlockEntity(chest), Items.COBBLESTONE) == 7, c.getLastTaskResult());
        });
    }

    /** The chests outweigh a bigger heap of plain blocks, and the plain heap is a home only once it is a building, never as a soil pillar. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void chestsMakeTheHomeOverPlainBlocks(GameTestHelper h) {
        CompanionEntity c = setup(h);
        c.setNoAi(true);
        for (int y = 1; y <= 45; y++) placedByPlayer(h, c, new BlockPos(100, 1 + y % 3, 100 + y % 2), Blocks.DIRT);
        h.assertTrue(!c.getPlacesForAi().contains("дом на"), "A pile of soil became a home: " + c.getPlacesForAi());
        for (int i = 0; i < 39; i++) placedByPlayer(h, c, new BlockPos(100 + i % 8, 1 + i % 4, 110 + i % 3), Blocks.COBBLESTONE);
        h.assertTrue(!c.getPlacesForAi().contains("дом на"), "Too few blocks for a home: " + c.getPlacesForAi());
        placedByPlayer(h, c, new BlockPos(100, 3, 112), Blocks.COBBLESTONE);
        h.assertTrue(c.getPlacesForAi().contains("здесь строит игрок"), "A building is no home: " + c.getPlacesForAi());
        BlockPos chest = cell(60);
        h.setBlock(chest, Blocks.CHEST); placedByPlayer(h, c, chest);
        BlockPos second = cell(62);
        h.setBlock(second, Blocks.CHEST); placedByPlayer(h, c, second);
        h.assertTrue(c.getPlacesForAi().contains("дом на " + h.absolutePos(chest).toShortString()), "Two chests did not outweigh the heap: " + c.getPlacesForAi());
        h.setBlock(chest, Blocks.AIR); h.setBlock(second, Blocks.AIR);
        h.assertTrue(!c.getPlacesForAi().contains("дом на " + h.absolutePos(chest).toShortString()), "Gone chests still make a home: " + c.getPlacesForAi());
        h.succeed();
    }

    /** Chests left in a mine are a stash, not a home: a sorting room of five is still no home. */
    @GameTest(template = "large_search")
    public static void chestsInAMineAreNoHome(GameTestHelper h) {
        CompanionEntity c = setup(h);
        c.setNoAi(true);
        for (int i = 0; i < 5; i++) {
            BlockPos chest = cell(60 + 2 * i);
            under(h, chest, Blocks.STONE);
            h.setBlock(chest, Blocks.CHEST); placedByPlayer(h, c, chest);
        }
        h.assertTrue(!c.getPlacesForAi().contains("дом на"), "Chests in a mine became a home: " + c.getPlacesForAi());
        h.succeed();
    }

    /** Being no home takes nothing from the chest itself: he still walks to it with the things. */
    @GameTest(template = "large_search", timeoutTicks = 1600)
    public static void storeStillGoesToAChestInAMine(GameTestHelper h) {
        CompanionEntity c = setup(h);
        BlockPos chest = cell(STAND + 40);
        under(h, chest, Blocks.STONE);
        h.setBlock(chest, Blocks.CHEST); placedByPlayer(h, c, chest);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 7));
        h.assertTrue(CompanionEvents.executeAction(owner(h, c), "store_items", "stone", 1).success(), "Store order not accepted");
        h.succeedWhen(() -> {
            done(h, c);
            h.assertTrue(c.didLastTaskSucceed() && count((Container)h.getBlockEntity(chest), Items.COBBLESTONE) == 7, c.getLastTaskResult());
        });
    }

    /** Only ground overhead makes a chest a stash: the player's own roof over it changes nothing. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void chestUnderABuiltRoofIsHome(GameTestHelper h) {
        CompanionEntity c = setup(h);
        c.setNoAi(true);
        BlockPos chest = cell(60);
        under(h, chest, Blocks.OAK_PLANKS);
        h.setBlock(chest, Blocks.CHEST); placedByPlayer(h, c, chest);
        h.assertTrue(c.getPlacesForAi().contains("дом на " + h.absolutePos(chest).toShortString()), "A roof took the home away: " + c.getPlacesForAi());
        h.succeed();
    }

    /** A real base dug into the ground is still a home once it is built up, and home is at its chest. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void builtUpBaseUndergroundIsHome(GameTestHelper h) {
        CompanionEntity c = setup(h);
        c.setNoAi(true);
        BlockPos chest = cell(60);
        under(h, chest, Blocks.STONE);
        h.setBlock(chest, Blocks.CHEST); placedByPlayer(h, c, chest);
        for (int i = 0; i < 31; i++) placedByPlayer(h, c, new BlockPos(62 + i % 8, 1 + i % 4, Z + 2 + i % 3), Blocks.COBBLESTONE);
        h.assertTrue(!c.getPlacesForAi().contains("дом на"), "Too little for a home: " + c.getPlacesForAi());
        placedByPlayer(h, c, new BlockPos(62, 2, Z + 3), Blocks.COBBLESTONE);
        h.assertTrue(c.getPlacesForAi().contains("дом на " + h.absolutePos(chest).toShortString()), "The built-up base is no home: " + c.getPlacesForAi());
        h.succeed();
    }

    /** What the player says outranks what he builds. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void namedHomeOutranksThePlayersBuilding(GameTestHelper h) {
        CompanionEntity c = setup(h);
        c.setNoAi(true);
        BlockPos chest = cell(60);
        h.setBlock(chest, Blocks.CHEST); placedByPlayer(h, c, chest);
        h.assertTrue(CompanionEvents.executeAction(owner(h, c), "set_home", "", 1).success(), "Home not taken");
        h.assertTrue(c.getPlacesForAi().contains("назвал игрок") && !c.getPlacesForAi().contains("здесь строит игрок"), c.getPlacesForAi());
        h.succeed();
    }

    /** Far from a vein the iron chain does not turn back home: the furnace stands by the vein. */
    @GameTest(template = "large_search", timeoutTicks = 2400)
    public static void ironChainStaysAtTheVeinWithFarHome(GameTestHelper h) {
        CompanionEntity c = setup(h);
        BlockPos chest = cell(STAND + 90);
        h.setBlock(chest, Blocks.CHEST); placedByPlayer(h, c, chest);
        c.setItem(0, new ItemStack(Items.FURNACE)); c.setItem(1, new ItemStack(Items.RAW_IRON, 3)); c.setItem(2, new ItemStack(Items.COAL, 3));
        c.setItem(3, new ItemStack(Items.STICK, 2));
        h.setBlock(cell(STAND + 2), Blocks.CRAFTING_TABLE);
        h.assertTrue(CompanionEvents.executeAction(owner(h, c), "craft_item", "minecraft:iron_pickaxe", 1).success(), "Order not accepted");
        h.succeedWhen(() -> {
            done(h, c);
            h.assertTrue(c.didLastTaskSucceed() && c.getMainHandItem().is(Items.IRON_PICKAXE), c.getLastTaskResult());
            h.assertTrue(blocks(h, Blocks.FURNACE) == 1 && near(h, Blocks.FURNACE, cell(STAND), 8), "He left the vein for home: " + where(h, Blocks.FURNACE) + " he at " + h.relativePos(c.blockPosition()) + " " + c.getLastTaskResult());
        });
    }

    /** A deed of his own: a home past the leash stays out of it, and the player's chest there is not his. */
    @GameTest(template = "large_search", timeoutTicks = 200)
    public static void seenHomeChestStaysThePlayers(GameTestHelper h) {
        CompanionEntity c = setup(h);
        BlockPos chest = cell(STAND + 4);
        h.setBlock(chest, Blocks.CHEST); placedByPlayer(h, c, chest);
        h.runAtTickTime(120, () -> {
            h.assertTrue(c.getPlacesForAi().contains("minecraft:chest на " + h.absolutePos(chest).toShortString()), "Home chest not noticed: " + c.getPlacesForAi());
            h.assertTrue(c.getPlacesForAi().contains("(видел)") && !c.getPlacesForAi().contains("(поставил)"), "A seen chest counts as his own: " + c.getPlacesForAi());
            h.succeed();
        });
    }

    /** «Стой» in the middle of the walk ends it: he does not go on to the chest, and the things stay with him. */
    @GameTest(template = "large_search", timeoutTicks = 400)
    public static void stopInTheMiddleOfTheWalkEndsIt(GameTestHelper h) {
        CompanionEntity c = setup(h);
        BlockPos chest = cell(STAND + 60);
        h.setBlock(chest, Blocks.CHEST); c.rememberPlaced(h.absolutePos(chest));
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 6));
        h.assertTrue(CompanionEvents.executeAction(owner(h, c), "store_items", "stone", 1).success(), "Store order not accepted");
        double[] stoppedAt = {0};
        h.runAtTickTime(60, () -> {
            h.assertTrue(c.isWorking(), "Not on the way: " + c.getLastTaskResult());
            h.assertTrue(CompanionEvents.executeAction(owner(h, c), "stop", "", 1).success(), "Stop refused");
            c.setFollowing(false);
            stoppedAt[0] = c.getX();
        });
        h.runAtTickTime(160, () -> {
            done(h, c);
            h.assertTrue(Math.abs(c.getX() - stoppedAt[0]) < 3, "Walked on after the stop: " + (c.getX() - stoppedAt[0]));
            h.assertTrue(carried(c, Items.COBBLESTONE) == 6 && count((Container)h.getBlockEntity(chest), Items.COBBLESTONE) == 0, "Things moved: " + c.getLastTaskResult());
            h.succeed();
        });
    }

    /** The next step of a plan starts from home with the player far off: the block still stands by the player, not by the chest he left. */
    @GameTest(template = "large_search", timeoutTicks = 1600)
    public static void placeBlockForAPlayerFarOffIsWalkedInLegs(GameTestHelper h) {
        CompanionEntity c = setup(h);
        BlockPos away = cell(STAND + 70);
        owner(h, c).setPos(h.absoluteVec(away.getCenter()));
        c.setItem(0, new ItemStack(Items.CHEST));
        h.assertTrue(CompanionEvents.executeAction(owner(h, c), "place_block", "minecraft:chest", 1).success(), "Order not accepted");
        h.succeedWhen(() -> {
            done(h, c);
            h.assertTrue(c.didLastTaskSucceed() && near(h, Blocks.CHEST, away, 5), "Not by the player: " + where(h, Blocks.CHEST) + " " + c.getLastTaskResult());
        });
    }

    /** A deed of his own that needs a new chest sets it down on the leash, however good a home is known farther on. */
    @GameTest(template = "large_search", batch = "home_deed", timeoutTicks = 20 * 60 * 3)
    public static void deedNeverLeavesLeashForHome(GameTestHelper h) {
        CompanionEntity c = setup(h);
        owner(h, c).setPos(h.absoluteVec(cell(STAND + 60).getCenter()));
        h.assertTrue(CompanionEvents.executeAction(owner(h, c), "set_home", "", 1).success(), "Home not taken");
        owner(h, c).teleportTo(c.getX() + 1, c.getY(), c.getZ());
        c.setItem(1, new ItemStack(Items.OAK_LOG, 4));
        Item[] junk = {Items.COBBLESTONE, Items.DIRT, Items.GRAVEL, Items.ANDESITE, Items.DIORITE, Items.GRANITE, Items.FLINT, Items.SAND};
        for (int slot = 2; slot < 27 - CompanionAutonomy.BAG_FREE_SLOTS; slot++) c.setItem(slot, new ItemStack(junk[slot % junk.length], 64));
        var start = c.position();
        double[] farthest = {0};
        h.onEachTick(() -> farthest[0] = Math.max(farthest[0], c.position().distanceTo(start)));
        c.autonomy().setEnabled(true);
        h.succeedWhen(() -> {
            h.assertTrue(blocks(h, Blocks.CHEST) == 1 && near(h, Blocks.CHEST, cell(STAND), CompanionAutonomy.LEASH), "No chest of his on the leash: " + c.getLastTaskResult());
            h.assertTrue(farthest[0] <= CompanionAutonomy.LEASH + 4, "Left the leash: " + farthest[0]);
            c.autonomy().setEnabled(false); c.setFollowing(false);
        });
    }

    @GameTest(template = "large_search")
    public static void homeIsConfirmedOnlyAfterItIsSaved(GameTestHelper h) {
        var reply = CompanionPlanCodec.decode(JsonParser.parseString("""
                {"content":"Запомнил.", "tool_calls":[{"function":{"name":"queue_companion_plan",
                 "arguments":{"steps":[{"action":"set_home"}]}}}]}
                """).getAsJsonObject());
        h.assertTrue(reply.text().isBlank(), "Home confirmed before saving: " + reply.text());
        var c = setup(h);
        var player = owner(h, c);
        var result = CompanionEvents.executeAction(player, reply.actions().getFirst().type(), "", 1);
        h.assertTrue(result.success() && c.getPlacesForAi().contains("дом на " + player.blockPosition().toShortString()), result.message());
        String summary = CompanionDialogue.summarize(reply.actions(), result.message());
        for (boolean local : new boolean[]{false, true})
            h.assertTrue(CompanionDialogue.heard(reply.actions(), summary, local, false).equals("Запомнил: наш дом здесь."), summary);
        String refused = CompanionDialogue.summarize(reply.actions(), "План остановлен: нет компаньона.");
        h.assertTrue(!refused.isBlank() && !refused.contains("Запомнил"), refused);
        h.succeed();
    }

    /** Two calls can name the very same home in one answer. Both use the player's position at request time. */
    @GameTest(template = "empty")
    public static void oneAnswerOnlyNamesTheSameHomeOnce(GameTestHelper h) {
        var reply = CompanionPlanCodec.decode(JsonParser.parseString("""
                {"tool_calls":[{"function":{"name":"queue_companion_plan","arguments":{"steps":[{"action":"set_home"}]}}},
                               {"function":{"name":"queue_companion_plan","arguments":{"steps":[{"action":"set_home"}]}}}]}
                """).getAsJsonObject());
        h.assertTrue(reply.actions().size() == 1 && reply.text().isBlank(), "Two home confirmations in one reply");
        var message = JsonParser.parseString("""
                {"tool_calls":[{"function":{"name":"queue_companion_plan",
                 "arguments":{"steps":[{"action":"set_home"},{"action":"set_home"},{"action":"follow"}]}}}]}
                """).getAsJsonObject();
        var steps = CompanionPlanCodec.decode(message).actions();
        h.assertTrue(steps.size() == 2 && steps.getFirst().type().equals("set_home") && steps.getLast().type().equals("follow"),
                "Lost a different step while merging homes");
        var calls = message.getAsJsonArray("tool_calls");
        var written = calls.get(0).getAsJsonObject().getAsJsonObject("function").getAsJsonObject("arguments").getAsJsonArray("steps");
        written.remove(2);
        while (written.size() < CompanionPlanCodec.MAX_STEPS) written.add(written.get(0));
        calls.add(calls.get(0).deepCopy());
        boolean refused = false;
        try { CompanionPlanCodec.decode(message); }
        catch (IllegalStateException expected) { refused = true; }
        h.assertTrue(refused, "Merging homes bypassed the step limit");
        h.succeed();
    }

    /** The phrases and the codec, with no provider. */
    @GameTest(template = "empty")
    public static void homeIsNamedInWordsAndBadStepsSpoilThePlan(GameTestHelper h) {
        for (String said : java.util.List.of("это наш дом", "Олег, здесь наш дом", "тут будет наш дом", "наш дом здесь", "вот мой дом", "запомни это место как дом"))
            h.assertTrue("companion work set_home 1 resources".equals(CompanionLocalCommands.route(said, "Олег")), "Not understood: " + said);
        for (String said : java.util.List.of("это наш дом?", "это не наш дом", "построй дом", "у нас есть дом"))
            h.assertTrue(CompanionWorkCommands.parse(said, "Олег") == null || !"set_home".equals(CompanionWorkCommands.parse(said, "Олег").type()), "Taken as naming: " + said);
        var plan = CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"set_home\"}]"));
        h.assertTrue(plan.size() == 1 && plan.getFirst().type().equals("set_home"), "Step lost");
        for (String bad : java.util.List.of("[{\"action\":\"set_home\",\"count\":2}]", "[{\"action\":\"set_home\",\"item\":\"minecraft:chest\"}]", "[{\"action\":\"set_home\",\"location\":\"inside_house\"}]")) {
            boolean refused = false;
            try { CompanionPlanCodec.parsePlan(JsonParser.parseString(bad)); } catch (RuntimeException expected) { refused = true; }
            h.assertTrue(refused, "Accepted: " + bad);
        }
        h.succeed();
    }

    /** «Запомни, это наш дом» saved a marker «наш дом», and «иди домой» answered «Я ещё не знаю, где наш дом». The model's step is read the same. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void rememberThisIsOurHomeIsTheWalkHome(GameTestHelper h) {
        CompanionEntity c = setup(h);
        c.setNoAi(true);
        ServerPlayer player = owner(h, c);
        String route = CompanionLocalCommands.route("запомни, это наш дом", "Олег", java.util.List.of(), true);
        var step = CompanionLocalCommands.action(route);
        h.assertTrue(CompanionEvents.executeAction(player, step.type(), step.item(), 1).success(), "Not remembered: " + route);
        h.assertTrue(CompanionEvents.executeAction(player, "remember_place", "наша шахта", 1).success(), "The model's marker was refused");
        var mine = CompanionMarkers.get(h.getLevel().getServer()).matching(c.getOwnerId(), "шахту");
        var walk = CompanionEvents.executeAction(player, "go_to_place", "дом", 1);
        h.assertTrue(walk.success(), route + ", then the walk home: " + walk.message());
        h.assertTrue(mine.size() == 1 && mine.getFirst().name().equals("шахта"), "«Наша шахта» is not «шахта»: " + mine);
        h.succeed();
    }

    /** «Это наш дом» at a new place left the marker «дом» at the old one, and «домой» went there. It comes along, out of the Nether or switched off too. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void namingTheHomeAgainMovesTheMarkerNamedHome(GameTestHelper h) {
        CompanionEntity c = setup(h);
        c.setNoAi(true);
        ServerPlayer player = owner(h, c);
        var store = CompanionMarkers.get(h.getLevel().getServer());
        BlockPos here = player.blockPosition();
        store.add(c.getOwnerId(), "дом друга", h.getLevel().dimension(), h.absolutePos(cell(70)), 1);
        for (var before : java.util.List.of(h.getLevel().dimension(), Level.NETHER)) for (boolean on : new boolean[]{true, false}) {
            store.add(c.getOwnerId(), "дом", before, h.absolutePos(cell(60)), 2);
            c.setMarkersEnabled(on);
            h.assertTrue(CompanionEvents.executeAction(player, "set_home", "", 1).success(), "Home not taken");
            c.setMarkersEnabled(true);
            String now = "marker in " + before.location() + ", markers on: " + on + ": ";
            h.assertTrue(c.getPlacesForAi().contains("дом на " + here.toShortString()), now + c.getPlacesForAi());
            var marked = store.matching(c.getOwnerId(), "дом");
            h.assertTrue(marked.size() == 1 && marked.getFirst().pos().equals(here) && marked.getFirst().dimension().equals(h.getLevel().dimension()), now + marked);
        }
        h.assertTrue(store.matching(c.getOwnerId(), "дом друга").getFirst().pos().equals(h.absolutePos(cell(70))), "The friend's home moved too");
        var walk = CompanionEvents.executeAction(player, "go_to_place", "дом", 1);
        h.assertTrue(walk.success(), "The walk home: " + walk.message());
        h.succeed();
    }

    /** An older build stored «наш дом» whole. The same words at a new place must move that marker: else «иди в наш дом» leads to the old one. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void aMarkerStoredAsOurHomeMovesByTheSameWords(GameTestHelper h) {
        CompanionEntity c = setup(h);
        c.setNoAi(true);
        ServerPlayer player = owner(h, c);
        var store = CompanionMarkers.get(h.getLevel().getServer());
        String[][] table = {{"запомни, это наш дом", "наш дом", "дом", "иди в наш дом"}, {"это наш дом", "наш дом", "дом", "иди в наш дом"},
                {"запомни, это наша шахта", "наша шахта", "шахта", "сходи в нашу шахту"}, {"запомни это место, здесь спавнер", "здесь спавнер", "спавнер", "иди к спавнеру"}};
        for (String[] row : table) {
            for (var before : store.all(c.getOwnerId())) store.remove(c.getOwnerId(), before.id());
            store.add(c.getOwnerId(), row[1], h.getLevel().dimension(), h.absolutePos(cell(60)), 1);
            var step = CompanionLocalCommands.action(CompanionLocalCommands.route(row[0], "Олег", java.util.List.of(row[1]), true));
            h.assertTrue(CompanionEvents.executeAction(player, step.type(), step.item(), 1).success(), "Not remembered: " + row[0]);
            at(h, store, c, row[0], row[2], player.blockPosition());
            String walk = CompanionLocalCommands.route(row[3], "Олег", java.util.List.of(row[2]), true);
            h.assertTrue(("companion place go " + row[2]).equals(walk), "«" + row[3] + "» → " + walk);
        }
        for (var before : store.all(c.getOwnerId())) store.remove(c.getOwnerId(), before.id());
        store.add(c.getOwnerId(), "наша шахта", h.getLevel().dimension(), h.absolutePos(cell(60)), 1);
        player.setXRot(90);
        String aimed = CompanionLocalCommands.route("поставь метку наша шахта по прицелу", "Олег");
        h.assertTrue("companion place point шахта".equals(aimed), "By the crosshair: " + aimed);
        h.assertTrue(CompanionMarkerBoard.addPointed(player, "шахта").place() != null, "Not marked by the crosshair");
        at(h, store, c, aimed, "шахта", player.blockPosition().below());
        h.succeed();
    }

    /** «Дом» and «наш дом» of an older build are two places: the word about one of them never takes the other off the list. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void twoStoredMarkersOfOneNameStayTwo(GameTestHelper h) {
        CompanionEntity c = setup(h);
        c.setNoAi(true);
        ServerPlayer player = owner(h, c);
        var store = CompanionMarkers.get(h.getLevel().getServer());
        BlockPos here = player.blockPosition(), far = h.absolutePos(cell(60)), farther = h.absolutePos(cell(70));
        for (String said : java.util.List.of("запомни, это наш дом", "это наш дом")) {
            store.add(c.getOwnerId(), "дом", h.getLevel().dimension(), far, 1);
            store.add(c.getOwnerId(), "наш дом", h.getLevel().dimension(), farther, 2);
            var step = CompanionLocalCommands.action(CompanionLocalCommands.route(said, "Олег", java.util.List.of("дом", "наш дом"), true));
            h.assertTrue(CompanionEvents.executeAction(player, step.type(), step.item(), 1).success(), "Not remembered: " + said);
            at(h, store, c, said, "дом", here, "наш дом", farther);
        }
        for (var before : store.all(c.getOwnerId())) store.remove(c.getOwnerId(), before.id());
        // Which of two such markers is meant is not known: both stay where they are, and the new place is a third one.
        store.add(c.getOwnerId(), "наша база", h.getLevel().dimension(), far, 1);
        store.add(c.getOwnerId(), "моя база", h.getLevel().dimension(), farther, 2);
        h.assertTrue(CompanionEvents.executeAction(player, "remember_place", "база", 1).success(), "The base was refused");
        at(h, store, c, "запомни, это моя база", "наша база", far, "моя база", farther, "база", here);
        for (var before : store.all(c.getOwnerId())) store.remove(c.getOwnerId(), before.id());
        // The screen shows «наша шахта» in the list: «шахта» typed beside it is another marker.
        store.add(c.getOwnerId(), "наша шахта", h.getLevel().dimension(), far, 1);
        CompanionMarkerBoard.addHere(player, "шахта");
        at(h, store, c, "the screen's «шахта»", "наша шахта", far, "шахта", here);
        h.succeed();
    }

    /** The whole list: each name at its place, and no marker more. */
    private static void at(GameTestHelper h, CompanionMarkers store, CompanionEntity c, String when, Object... namesAndPlaces) {
        var all = store.all(c.getOwnerId());
        boolean right = all.size() * 2 == namesAndPlaces.length;
        for (int i = 0; i < namesAndPlaces.length; i += 2) {
            Object name = namesAndPlaces[i], place = namesAndPlaces[i + 1];
            right &= all.stream().anyMatch(marker -> marker.name().equals(name) && marker.pos().equals(place));
        }
        h.assertTrue(right, "After «" + when + "»: " + all);
    }

    /** With «дом» saved as well, «дом друга» was only ever asked about: he walks to it by its full name. */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void heWalksToTheHomeOfAFriendNotToHisOwn(GameTestHelper h) {
        CompanionEntity c = setup(h);
        ServerPlayer player = owner(h, c);
        var store = CompanionMarkers.get(h.getLevel().getServer());
        BlockPos friends = h.absolutePos(cell(STAND + 12));
        store.add(c.getOwnerId(), "дом", h.getLevel().dimension(), h.absolutePos(cell(60)), 1);
        store.add(c.getOwnerId(), "дом друга", h.getLevel().dimension(), friends, 2);
        var walk = CompanionEvents.executeAction(player, "go_to_place", "дом друга", 1);
        h.assertTrue(walk.success(), "The walk was refused: " + walk.message());
        h.succeedWhen(() -> {
            done(h, c);
            h.assertTrue(c.getLastTaskResult().contains("Пришёл к метке «дом друга»") && c.blockPosition().distSqr(friends) <= 4 * 4,
                    "He is at " + c.blockPosition() + ", the friend's home at " + friends + ": " + c.getLastTaskResult());
        });
    }

    /** «Забудь дом друга и колодец» took «дом» off the list too. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void forgettingTheHomeOfAFriendKeepsHisOwn(GameTestHelper h) {
        CompanionEntity c = setup(h);
        var store = CompanionMarkers.get(h.getLevel().getServer());
        for (String name : java.util.List.of("дом", "дом друга", "колодец")) store.add(c.getOwnerId(), name, h.getLevel().dimension(), c.blockPosition(), 1);
        var forgotten = CompanionMarkerBoard.forgetSpoken(owner(h, c), "дом друга и колодец");
        var left = store.all(c.getOwnerId());
        h.assertTrue(forgotten.count() == 2 && left.size() == 1 && left.getFirst().name().equals("дом"), forgotten.message() + " Left: " + left);
        h.succeed();
    }

    private static void placedByPlayer(GameTestHelper h, CompanionEntity c, BlockPos pos) {
        BlockPos at = h.absolutePos(pos);
        NeoForge.EVENT_BUS.post(new BlockEvent.EntityPlaceEvent(BlockSnapshot.create(h.getLevel().dimension(), h.getLevel(), at), Blocks.BEDROCK.defaultBlockState(), owner(h, c)));
    }
    /** Three blocks of cover over a spot, with room left for a chest lid to open. */
    private static void under(GameTestHelper h, BlockPos pos, Block cover) { for (int y = 2; y <= 4; y++) h.setBlock(pos.above(y), cover); }
    private static void placedByPlayer(GameTestHelper h, CompanionEntity c, BlockPos pos, Block block) { h.setBlock(pos, block); placedByPlayer(h, c, pos); }

    /** The house of a save from before homes: its blocks, and a blueprint with every step placed. */
    static void house(GameTestHelper h, CompanionEntity c, BlockPos base) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            h.setBlock(base.offset(x, 0, z), Blocks.OAK_PLANKS); h.setBlock(base.offset(x, 4, z), Blocks.OAK_SLAB);
            if (x == 0 || x == 4 || z == 0 || z == 4) for (int y = 1; y <= 3; y++) h.setBlock(base.offset(x, y, z), Blocks.OAK_PLANKS);
        }
        var door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH);
        h.setBlock(base.offset(2, 1, 0), door); h.setBlock(base.offset(2, 2, 0), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        h.setBlock(base.offset(2, 0, -1), Blocks.OAK_PLANKS);
        CompoundTag saved = new CompoundTag(); c.addAdditionalSaveData(saved);
        CompoundTag house = new CompoundTag(); house.putLong("Base", h.absolutePos(base).asLong()); house.putString("Wood", "oak");
        house.putString("Dimension", h.getLevel().dimension().location().toString());
        house.put("Placed", new LongArrayTag(new long[]{-1, -1, -1, -1, -1, -1, -1, -1}));
        saved.put("SmallHouse", house); c.readAdditionalSaveData(saved);
    }

    private static BlockPos cell(int x) { return new BlockPos(x, 1, Z); }
    private static boolean near(GameTestHelper h, Block block, BlockPos to, int radius) {
        for (BlockPos pos : BlockPos.betweenClosed(to.offset(-radius, 0, -radius), to.offset(radius, 3, radius))) if (h.getBlockState(pos).is(block)) return true;
        return false;
    }
    private static CompanionEntity setup(GameTestHelper h) {
        for (int x = 0; x < 128; x++) for (int z = Z - 12; z < Z + 12; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), STAND, 1, Z);
        var player = h.makeMockServerPlayerInLevel();
        player.teleportTo(c.getX() + 1, c.getY(), c.getZ());
        c.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        c.setSearchRadius(16);
        return c;
    }
    private static ServerPlayer owner(GameTestHelper h, CompanionEntity c) { return h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId()); }
    private static void done(GameTestHelper h, CompanionEntity c) { h.assertTrue(!c.isGatheringTask() && !c.isWorking(), "Work still active: " + c.getLastTaskResult()); }
    private static int blocks(GameTestHelper h, Block block) {
        int result = 0;
        for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(0, 1, 40), new BlockPos(127, 4, 88))) if (h.getBlockState(pos).is(block)) result++;
        return result;
    }
    private static java.util.List<BlockPos> where(GameTestHelper h, Block block) {
        var found = new java.util.ArrayList<BlockPos>();
        for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(0, 1, 40), new BlockPos(127, 4, 88))) if (h.getBlockState(pos).is(block)) found.add(pos.immutable());
        return found;
    }
    private static int count(Container container, Item item) {
        int result = 0;
        for (int slot = 0; slot < container.getContainerSize(); slot++) if (container.getItem(slot).is(item)) result += container.getItem(slot).getCount();
        return result;
    }
    private static int carried(CompanionEntity c, Item item) {
        int result = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) result += c.getItem(slot).getCount();
        return result;
    }
}
