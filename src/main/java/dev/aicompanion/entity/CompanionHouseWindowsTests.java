package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** Windows of glass made by himself (ticket 71): the plank house is built but for them, and they are what an order still does. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionHouseWindowsTests {
    private static final BlockPos BASE = new BlockPos(14, 2, 14);

    /** Flat dirt, him with his tools, fuel and a furnace in the bag and a bench by him; {@code sand}: a patch of it lies to the north-west. */
    private static CompanionEntity arena(GameTestHelper h, boolean sand) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) {
            h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK); h.setBlock(new BlockPos(x, 1, z), Blocks.DIRT);
            for (int y = 2; y < 14; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        }
        if (sand) for (int x = 7; x < 11; x++) for (int z = 7; z < 11; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.SAND);
        CompanionEntity oleg = h.spawn(AICompanionMod.COMPANION.get(), 12, 2, 12);
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(20, 2, 8));
        player.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        oleg.setOwnerId(player.getUUID()); player.getPersistentData().putUUID("aicompanion:canonical_companion", oleg.getUUID());
        CompanionEvents.getOwnedCompanion(player); oleg.setSearchRadius(12); oleg.setFollowing(false);
        int slot = oleg.getContainerSize();
        for (Item item : List.of(Items.IRON_SHOVEL, Items.IRON_PICKAXE, Items.IRON_AXE, Items.FURNACE, Items.FURNACE)) oleg.setItem(--slot, new ItemStack(item));
        oleg.setItem(--slot, new ItemStack(Items.COAL, 8));
        h.setBlock(new BlockPos(11, 2, 14), Blocks.CRAFTING_TABLE);
        return oleg;
    }

    private static CompoundTag record(GameTestHelper h, long[] placed) {
        CompoundTag data = new CompoundTag();
        data.putLong("Base", h.absolutePos(BASE).asLong());
        data.putString("Wood", "oak");
        data.putString("Dimension", h.getLevel().dimension().location().toString());
        data.putLongArray("Placed", placed);
        CompoundTag tag = new CompoundTag(); tag.put("SmallHouse", data);
        return tag;
    }

    /** All the blocks of the house stand and he knows where it is; an order for it has only the windows left. */
    private static void built(GameTestHelper h, CompanionEntity oleg) {
        var level = h.getLevel();
        for (var step : CompanionPlankHouse.blueprint(h.absolutePos(BASE), "oak")) {
            level.setBlock(step.pos(), step.state(), 2 | 16);
            if (step.second() != null) level.setBlock(step.second(), step.secondState(), 2 | 16);
        }
        oleg.work.house.load(record(h, new long[0]));
    }

    private static List<BlockPos> windows(GameTestHelper h) { return CompanionPlankHouse.windows(h.absolutePos(BASE)); }
    private static int panes(GameTestHelper h) { return (int) windows(h).stream().filter(pos -> h.getLevel().getBlockState(pos).is(Blocks.GLASS_PANE)).count(); }
    private static int sandLeft(GameTestHelper h) {
        int left = 0;
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) if (h.getBlockState(new BlockPos(x, 1, z)).is(Blocks.SAND)) left++;
        return left;
    }
    private static int carried(CompanionEntity oleg, Item item) { return CompanionBuildSummary.carried(oleg, item); }
    private static void order(GameTestHelper h, CompanionEntity oleg, String item) {
        var answer = oleg.startWork("build_house", item, 1);
        h.assertTrue(answer.success(), "Order refused: " + answer.message());
    }
    private static String said(CompanionEntity oleg) { return oleg.getLastTaskResult(); }
    private static void done(GameTestHelper h, CompanionEntity oleg) {
        h.assertTrue(!oleg.hasActiveWorkOrder(), "Still at work: " + said(oleg));
        h.assertTrue(said(oleg).contains("Дом готов"), "The house is not reported done: " + said(oleg));
    }

    @GameTest(template = "tall_tree", timeoutTicks = 3600)
    public static void withSandNearTheHouseGetsItsPanesAfterTheRest(GameTestHelper h) {
        CompanionEntity oleg = arena(h, true);
        built(h, oleg);
        order(h, oleg, "");
        h.succeedWhen(() -> {
            done(h, oleg);
            h.assertTrue(panes(h) == 3, "Panes in " + panes(h) + " windows: " + said(oleg));
            var back = h.getLevel().getBlockState(windows(h).get(0));
            var side = h.getLevel().getBlockState(windows(h).get(1));
            h.assertTrue(back.getValue(IronBarsBlock.EAST) && back.getValue(IronBarsBlock.WEST) && side.getValue(IronBarsBlock.NORTH) && side.getValue(IronBarsBlock.SOUTH),
                    "A pane does not join the wall: " + back + " " + side);
            h.assertTrue(carried(oleg, Items.GLASS_PANE) == 13, "Panes left in the bag: " + carried(oleg, Items.GLASS_PANE));
            h.assertTrue(!said(oleg).contains("пустыми"), "He speaks of empty windows: " + said(oleg));
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void withNoSandTheHouseIsDoneAndOneLineSaysWhy(GameTestHelper h) {
        CompanionEntity oleg = arena(h, false);
        built(h, oleg);
        order(h, oleg, "");
        h.succeedWhen(() -> {
            done(h, oleg);
            h.assertTrue(panes(h) == 0, "Panes from nowhere");
            String text = said(oleg);
            h.assertTrue(text.contains("Окна остались пустыми: 3") && text.contains("не нашёл песка"), "No reason: " + text);
            h.assertTrue(text.indexOf("песк") == text.lastIndexOf("песк"), "Said twice: " + text);
            h.assertTrue(!oleg.work.house.unfinished(), "The house waits for another try");
            h.assertTrue(oleg.startWork("build_house", "resume", 1).message().contains("Нечего достраивать"), "«Дострой» reopens a done house");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 800)
    public static void panesInTheBagAreSetAndNothingIsDug(GameTestHelper h) {
        CompanionEntity oleg = arena(h, true);
        built(h, oleg);
        oleg.setItem(0, new ItemStack(Items.GLASS_PANE, 5));
        order(h, oleg, "");
        h.succeedWhen(() -> {
            done(h, oleg);
            h.assertTrue(panes(h) == 3 && carried(oleg, Items.GLASS_PANE) == 2, "Panes set " + panes(h) + ", left " + carried(oleg, Items.GLASS_PANE));
            h.assertTrue(sandLeft(h) == 16, "Sand dug: " + (16 - sandLeft(h)));
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 800)
    public static void panesAreTakenFromAChestByTheHouse(GameTestHelper h) {
        CompanionEntity oleg = arena(h, true);
        built(h, oleg);
        BlockPos at = new BlockPos(16, 2, 9);
        h.setBlock(at, Blocks.CHEST);
        var chest = (ChestBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(at));
        chest.setItem(0, new ItemStack(Items.GLASS_PANE, 8));
        order(h, oleg, "");
        h.succeedWhen(() -> {
            done(h, oleg);
            h.assertTrue(panes(h) == 3, "Panes in " + panes(h) + " windows: " + said(oleg));
            h.assertTrue(chest.getItem(0).getCount() == 5 && sandLeft(h) == 16, "Chest " + chest.getItem(0) + ", sand " + sandLeft(h));
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 800)
    public static void thePlayersGlassInAWindowStays(GameTestHelper h) {
        CompanionEntity oleg = arena(h, true);
        built(h, oleg);
        h.getLevel().setBlockAndUpdate(windows(h).get(0), Blocks.GLASS.defaultBlockState());
        oleg.setItem(0, new ItemStack(Items.GLASS_PANE, 3));
        order(h, oleg, "");
        h.succeedWhen(() -> {
            done(h, oleg);
            h.assertTrue(h.getLevel().getBlockState(windows(h).get(0)).is(Blocks.GLASS), "The player's glass is gone");
            h.assertTrue(panes(h) == 2 && carried(oleg, Items.GLASS_PANE) == 1, "Panes set " + panes(h) + ", left " + carried(oleg, Items.GLASS_PANE));
        });
    }

    /** «Стоп» after the first pane: «дострой» sets the other two from the bag, and not a pane is lost or made again. */
    @GameTest(template = "tall_tree", timeoutTicks = 3600)
    public static void stoppedBetweenPanesHeGoesOnWithTheRest(GameTestHelper h) {
        CompanionEntity oleg = arena(h, true);
        built(h, oleg);
        order(h, oleg, "");
        boolean[] stopped = {false};
        int[] sand = {0};
        h.onEachTick(() -> {
            if (stopped[0] || panes(h) != 1) return;
            stopped[0] = true; sand[0] = sandLeft(h);
            oleg.stopGathering();
            h.assertTrue(!oleg.hasActiveWorkOrder() && oleg.work.house.unfinished(), "Nothing left to go on with");
            order(h, oleg, "resume");
        });
        h.succeedWhen(() -> {
            h.assertTrue(stopped[0], "Not stopped yet");
            done(h, oleg);
            h.assertTrue(panes(h) == 3 && carried(oleg, Items.GLASS_PANE) == 13, "Panes set " + panes(h) + ", left " + carried(oleg, Items.GLASS_PANE));
            h.assertTrue(sandLeft(h) == sand[0], "He dug again");
        });
    }

    /** «Стоп» while the sand is in the furnace: the order «построй дом» again finishes the windows, and every block of sand is somewhere. */
    @GameTest(template = "tall_tree", timeoutTicks = 4800)
    public static void stoppedWhileTheSandSmeltsNoSandIsLost(GameTestHelper h) {
        CompanionEntity oleg = arena(h, true);
        built(h, oleg);
        order(h, oleg, "");
        boolean[] stopped = {false};
        h.onEachTick(() -> {
            if (stopped[0] || inFurnaces(h, Items.SAND) == 0) return;
            stopped[0] = true;
            oleg.stopGathering();
            order(h, oleg, "");
        });
        h.succeedWhen(() -> {
            h.assertTrue(stopped[0], "Not stopped yet");
            done(h, oleg);
            h.assertTrue(panes(h) == 3, "Panes in " + panes(h) + " windows: " + said(oleg));
            int made = (panes(h) + carried(oleg, Items.GLASS_PANE)) / 16 * 6;
            int sand = carried(oleg, Items.SAND) + inFurnaces(h, Items.SAND) + carried(oleg, Items.GLASS) + inFurnaces(h, Items.GLASS) + made;
            h.assertTrue(sand == 16 - sandLeft(h), "Dug " + (16 - sandLeft(h)) + ", found " + sand);
        });
    }

    private static int inFurnaces(GameTestHelper h, Item item) {
        int count = 0;
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 2; y < 4; y++)
            if (h.getLevel().getBlockEntity(h.absolutePos(new BlockPos(x, y, z))) instanceof AbstractFurnaceBlockEntity furnace)
                for (int slot = 0; slot < 3; slot++) if (furnace.getItem(slot).is(item)) count += furnace.getItem(slot).getCount();
        return count;
    }

    /** A save from before the windows: the finished house is not taken up again for its empty windows. */
    @GameTest(template = "tall_tree")
    public static void aHouseOfAnOldSaveIsNotReopenedForItsWindows(GameTestHelper h) {
        CompanionEntity oleg = arena(h, true);
        built(h, oleg);
        var all = new java.util.BitSet();
        all.set(0, CompanionPlankHouse.blueprint(h.absolutePos(BASE), "oak").size());
        oleg.work.house.load(record(h, all.toLongArray()));
        h.assertTrue(!oleg.work.house.unfinished(), "The old house is unfinished");
        h.assertTrue(oleg.startWork("build_house", "resume", 1).message().contains("Нечего достраивать"), "«Дострой» reopens it");
        h.assertTrue(oleg.startWork("build_house", "", 1).message().contains("уже стоит"), "A second order reopens it");
        h.succeed();
    }

    @GameTest(template = "tall_tree", timeoutTicks = 800)
    public static void withTheSwitchOffTheWindowsStayEmptyAsBefore(GameTestHelper h) {
        CompanionEntity oleg = arena(h, true);
        built(h, oleg);
        oleg.setItem(0, new ItemStack(Items.GLASS_PANE, 3));
        CompanionBuildPlans.makeGlass(oleg, false);
        order(h, oleg, "");
        var lacking = new CompanionHouseMaterials(oleg).next(h.getLevel(), java.util.Map.of(Items.GLASS, 2)).lacking();
        h.assertTrue(lacking.containsKey(Items.GLASS), "Glass is still made with the switch off");
        h.succeedWhen(() -> {
            done(h, oleg);
            h.assertTrue(panes(h) == 0 && carried(oleg, Items.GLASS_PANE) == 3 && sandLeft(h) == 16, "The windows were touched");
            h.assertTrue(!said(oleg).contains("пустыми"), "He speaks of windows: " + said(oleg));
        });
    }

    /**
     * A village building that stands but for the cells of {@code left} items, loaded as the unfinished building. Returns the cells left out.
     */
    private static List<BlockPos> village(GameTestHelper h, CompanionEntity oleg, String name, java.util.function.Predicate<CompanionHouse.Step> left) {
        var level = h.getLevel();
        var building = CompanionVillageBuildings.find(name);
        var read = CompanionTemplates.load(level, building, Rotation.NONE);
        BlockPos corner = h.absolutePos(new BlockPos(14, 1, 14));
        var materials = new CompanionHouseMaterials(oleg);
        List<BlockPos> wanted = new java.util.ArrayList<>();
        for (var cell : read.cells()) {
            var step = new CompanionHouse.Step(corner.offset(cell.rel()), materials.adapt(cell.state()), cell.stage());
            if (left.test(step)) { wanted.add(step.pos()); continue; }
            level.setBlock(step.pos(), step.state(), 2 | 16);
            if (step.second() != null) level.setBlock(step.second(), step.secondState(), 2 | 16);
        }
        h.assertTrue(!wanted.isEmpty(), "Nothing of the building is left to do");
        CompoundTag data = new CompoundTag();
        data.putString("Building", building.name()); data.putLong("Base", corner.asLong()); data.putInt("Total", read.cells().size());
        data.putString("Dimension", level.dimension().location().toString()); data.put("Woods", new CompoundTag());
        CompoundTag tag = new CompoundTag(); tag.put(CompanionHouse.TEMPLATE_KEY, data);
        oleg.work.templateHouse.load(tag);
        return wanted;
    }

    private static void panesOfAVillageHouse(GameTestHelper h, CompanionEntity oleg) {
        List<BlockPos> wanted = village(h, oleg, "компактный дом", step -> step.item() == Items.GLASS_PANE);
        order(h, oleg, "компактный дом");
        h.succeedWhen(() -> {
            h.assertTrue(!oleg.hasActiveWorkOrder() && said(oleg).contains("Построил: "), "Not built yet: " + said(oleg));
            for (BlockPos pos : wanted) h.assertTrue(h.getLevel().getBlockState(pos).is(Blocks.GLASS_PANE), "No pane at " + pos);
        });
    }

    /** The compact house of the village stands but for its panes, and there are none: he makes them of the sand near by. */
    @GameTest(template = "tall_tree", timeoutTicks = 4800)
    public static void aVillageBuildingMakesItsOwnPanes(GameTestHelper h) {
        panesOfAVillageHouse(h, arena(h, true));
    }

    /** An order of the queue lets a long smelt be parked (the port marks its work on every poll): a building stays by its furnace. */
    private static void likeAQueueOrder(GameTestHelper h, CompanionEntity oleg) {
        h.onEachTick(() -> { if (oleg.hasActiveWorkOrder()) oleg.markParkable(oleg.activeWorkId()); });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 3600)
    public static void anOrderOfTheQueueIsNotParkedForTheWindows(GameTestHelper h) {
        CompanionEntity oleg = arena(h, true);
        built(h, oleg);
        likeAQueueOrder(h, oleg);
        order(h, oleg, "");
        h.succeedWhen(() -> {
            done(h, oleg);
            h.assertTrue(panes(h) == 3, "Panes in " + panes(h) + " windows: " + said(oleg));
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 4800)
    public static void aVillageOrderOfTheQueueIsNotParkedForItsPanes(GameTestHelper h) {
        CompanionEntity oleg = arena(h, true);
        likeAQueueOrder(h, oleg);
        panesOfAVillageHouse(h, oleg);
    }

    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void withNoSandNoWoodGoesIntoAShovel(GameTestHelper h) {
        CompanionEntity oleg = arena(h, false);
        built(h, oleg);
        oleg.setItem(oleg.getContainerSize() - 1, ItemStack.EMPTY);
        oleg.setItem(0, new ItemStack(Items.OAK_PLANKS, 16));
        order(h, oleg, "");
        h.succeedWhen(() -> {
            done(h, oleg);
            h.assertTrue(said(oleg).contains("не нашёл песка"), said(oleg));
            h.assertTrue(carried(oleg, Items.OAK_PLANKS) == 16 && carried(oleg, Items.WOODEN_SHOVEL) == 0, "Spent for nothing: " + oleg.getStoredItemsSummary());
        });
    }

    /** Only panes are left and no oak grows here: the bench for them is made of what does. */
    @GameTest(template = "tall_tree", timeoutTicks = 4800)
    public static void theBenchForPanesIsMadeOfTheWoodThatGrowsThere(GameTestHelper h) {
        CompanionEntity oleg = arena(h, true);
        built(h, oleg);
        h.setBlock(new BlockPos(11, 2, 14), Blocks.AIR);
        for (int x = 7; x <= 9; x++) for (int z = 19; z <= 21; z++) for (int y = 5; y <= 6; y++)
            h.setBlock(new BlockPos(x, y, z), Blocks.SPRUCE_LEAVES.defaultBlockState());
        for (int y = 2; y <= 5; y++) h.setBlock(new BlockPos(8, y, 20), Blocks.SPRUCE_LOG);
        order(h, oleg, "");
        h.succeedWhen(() -> {
            done(h, oleg);
            h.assertTrue(panes(h) == 3, "Panes in " + panes(h) + " windows: " + said(oleg));
        });
    }

    /** Sand right round the house (a beach) is left alone: it would be dug from under the walls and the step. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void sandRoundTheHouseIsNotDugForItsWindows(GameTestHelper h) {
        CompanionEntity oleg = arena(h, false);
        for (int x = 12; x <= 20; x++) for (int z = 12; z <= 20; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.SAND);
        built(h, oleg);
        int sand = sandLeft(h);
        order(h, oleg, "");
        h.succeedWhen(() -> {
            done(h, oleg);
            h.assertTrue(sandLeft(h) == sand, "Dug by the house: " + (sand - sandLeft(h)));
            h.assertTrue(said(oleg).contains("не нашёл песка"), said(oleg));
        });
    }

    /** Windows in a chunk that is not loaded are not known to be filled. */
    @GameTest(template = "tall_tree")
    public static void windowsOutOfSightStayToBeDone(GameTestHelper h) {
        CompanionEntity oleg = arena(h, true);
        CompoundTag far = record(h, new long[0]);
        far.getCompound("SmallHouse").putLong("Base", h.absolutePos(BASE).east(1_000_000).asLong());
        oleg.work.house.load(far);
        oleg.work.house.windows.start(new CompanionHouse.Result(CompanionHouse.State.DONE, "Дом готов.", 0));
        h.assertTrue(oleg.work.house.windows.pending, "Unseen windows count as done");
        h.succeed();
    }

    /** The board keeps the last answer of what the player is to bring; the switch changes it. */
    @GameTest(template = "tall_tree")
    public static void theSwitchChangesWhatThePlayerIsToBring(GameTestHelper h) {
        CompanionEntity oleg = arena(h, true);
        var brings = new CompanionBuildBrings();
        var materials = new CompanionHouseMaterials(oleg);
        var needs = java.util.Map.of(Items.GLASS_PANE, 3);
        h.assertTrue(!brings.of(h.getLevel(), oleg, materials, needs, 0).contains(Items.GLASS_PANE), "He is to make them");
        CompanionBuildPlans.makeGlass(oleg, false);
        h.assertTrue(brings.of(h.getLevel(), oleg, materials, needs, 0).contains(Items.GLASS_PANE), "The answer of before the switch");
        h.succeed();
    }

    /**
     * A block he has waits for the cell somebody stands in, and torches he cannot get: the trip for the rest makes the panes,
     * or what he asks for names them.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 4800)
    public static void besideACellSomebodyStandsInThePanesAreNotForgotten(GameTestHelper h) {
        CompanionEntity oleg = arena(h, true);
        BlockPos[] held = {null};
        village(h, oleg, "бревенчатый дом", step -> {
            if (held[0] == null && step.item() == Items.OAK_PLANKS && step.pos().getY() <= h.absolutePos(new BlockPos(0, 2, 0)).getY()) { held[0] = step.pos(); return true; }
            return step.item() == Items.GLASS_PANE || step.item() == Items.TORCH || step.item() == Items.YELLOW_BED;
        });
        oleg.setItem(0, new ItemStack(Items.OAK_PLANKS, 1));
        var stand = new net.minecraft.world.entity.decoration.ArmorStand(h.getLevel(), held[0].getX() + .5, held[0].getY(), held[0].getZ() + .5);
        h.getLevel().addFreshEntity(stand);
        order(h, oleg, "бревенчатый дом");
        String pane = new ItemStack(Items.GLASS_PANE).getHoverName().getString();
        h.succeedWhen(() -> {
            h.assertTrue(!oleg.hasActiveWorkOrder(), "Still at work: " + said(oleg));
            h.assertTrue(carried(oleg, Items.GLASS_PANE) > 0 || said(oleg).contains(pane), "The panes are not spoken of: " + said(oleg));
        });
    }
}
