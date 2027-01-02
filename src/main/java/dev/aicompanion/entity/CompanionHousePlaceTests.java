package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionPlanScheduler;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionBuildPlacement.Site;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

/** What a house is made of and where it stands: the choice of its wood, the search for its place, the plots of several buildings and what the player put on them (tickets 228 and 191). */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionHousePlaceTests {
    /** A flat arena of red sand (no building is made of it) over bedrock: he is in the middle with a shovel and a pickaxe, the player five blocks from him. */
    private static CompanionEntity arena(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) {
            h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK); h.setBlock(new BlockPos(x, 1, z), Blocks.RED_SAND);
            for (int y = 2; y < 14; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        }
        return companion(h, new BlockPos(16, 2, 16), new BlockPos(11, 2, 11), 16);
    }
    private static CompanionEntity companion(GameTestHelper h, BlockPos at, BlockPos playerAt, int radius) {
        CompanionEntity oleg = h.spawn(AICompanionMod.COMPANION.get(), at);
        oleg.setItem(oleg.getContainerSize() - 1, new ItemStack(Items.IRON_SHOVEL)); oleg.setItem(oleg.getContainerSize() - 2, new ItemStack(Items.IRON_PICKAXE));
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(playerAt);
        player.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        oleg.setOwnerId(player.getUUID()); player.getPersistentData().putUUID("aicompanion:canonical_companion", oleg.getUUID());
        CompanionEvents.getOwnedCompanion(player); oleg.setSearchRadius(radius);
        return oleg;
    }

    // ---- the wood

    private static final String LOG_HOUSE = "бревенчатый дом";

    private static void tree(GameTestHelper h, int x, int z, String wood, int logs) {
        Block log = BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(wood + "_log")), leaves = BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(wood + "_leaves"));
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int y = 1 + logs; y <= 2 + logs; y++)
            h.setBlock(new BlockPos(x + dx, y, z + dz), leaves.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true));
        for (int y = 2; y < 2 + logs; y++) h.setBlock(new BlockPos(x, y, z), log);
    }
    /** Eighteen spruces of four logs: more than the house takes. */
    private static void spruces(GameTestHelper h) {
        for (int x = 2; x < 32; x += 5) for (int z : new int[]{2, 25, 30}) tree(h, x, z, "spruce", 4);
    }
    /** What stands in place of the oak of the log house with these things in his bag; "oak" when it stays. */
    private static String woodWith(GameTestHelper h, CompanionEntity oleg, List<ItemStack> bag) { return woodWith(h, oleg, bag, LOG_HOUSE, "oak"); }
    private static String woodWith(GameTestHelper h, CompanionEntity oleg, List<ItemStack> bag, String house, String wanted) {
        for (int slot = 0; slot < oleg.getContainerSize() - 2; slot++) oleg.setItem(slot, slot < bag.size() ? bag.get(slot).copy() : ItemStack.EMPTY);
        var materials = new CompanionHouseMaterials(oleg);
        materials.chooseWoods(h.getLevel(), CompanionTemplates.load(h.getLevel(), CompanionVillageBuildings.find(house), Rotation.NONE).cells());
        return materials.save().contains(wanted) ? materials.save().getString(wanted) : wanted;
    }

    /**
     * An oak house among spruces: a sapling, three planks or one small oak do not decide its wood. The parts of the whole house do, a stack of them
     * in his hand too, and so do a few planks where nothing better is to be had.
     */
    @GameTest(template = "tall_tree")
    public static void aLeftoverDoesNotDecideTheWoodOfTheHouse(GameTestHelper h) {
        CompanionEntity oleg = arena(h);
        List<ItemStack> planks = List.of(new ItemStack(Items.OAK_PLANKS, 3));
        h.assertTrue(woodWith(h, oleg, planks).equals("oak"), "No tree anywhere: the oak in his bag is still the most there is");
        spruces(h);
        List<ItemStack> parts = new ArrayList<>();
        for (var cell : CompanionTemplates.load(h.getLevel(), CompanionVillageBuildings.find(LOG_HOUSE), Rotation.NONE).cells()) {
            Item item = cell.state().getBlock().asItem();
            if (!BuiltInRegistries.ITEM.getKey(item).getPath().contains("oak_")) continue;
            ItemStack held = parts.stream().filter(stack -> stack.is(item) && stack.getCount() < stack.getMaxStackSize()).findFirst().orElse(null);
            if (held == null) parts.add(new ItemStack(item)); else held.grow(1);
        }
        h.assertTrue(woodWith(h, oleg, parts).equals("oak"), "The parts of the whole house are in his bag, and he takes another wood: " + parts);
        ItemStack most = parts.stream().max(java.util.Comparator.comparingInt(ItemStack::getCount)).orElseThrow();
        parts.remove(most);
        oleg.setItemSlot(EquipmentSlot.MAINHAND, most);
        h.assertTrue(woodWith(h, oleg, parts).equals("oak"), "A stack of the parts is in his hand, and he takes another wood: " + most);
        oleg.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        h.assertTrue(woodWith(h, oleg, List.of(new ItemStack(Items.OAK_SAPLING))).equals("spruce"), "An oak sapling decided the wood of the house");
        h.assertTrue(woodWith(h, oleg, planks).equals("spruce"), "Three oak planks decided the wood of the house");
        // Things of oak the house does not take are no logs, stairs and planks of it, and planks are no logs.
        for (Item spare : List.of(Items.OAK_DOOR, Items.OAK_STAIRS, Items.OAK_FENCE, Items.OAK_PLANKS)) {
            List<ItemStack> bag = new ArrayList<>();
            for (int i = 0; i < 4; i++) bag.add(new ItemStack(spare, spare.getDefaultMaxStackSize()));
            h.assertTrue(woodWith(h, oleg, bag).equals("spruce"), "Four stacks of " + spare + " decided the wood of a house that takes logs");
        }
        tree(h, 24, 14, "oak", 5);
        h.assertTrue(woodWith(h, oleg, List.of()).equals("spruce"), "One small oak decided the wood of the house");
        h.succeed();
    }

    /** The starter home is of oak but for its one spruce door, and a door takes six planks: with fewer left in his bag he makes it of the oak that grows here. */
    @GameTest(template = "tall_tree")
    public static void aLeftoverTooSmallForADoorDoesNotKeepItsWood(GameTestHelper h) {
        CompanionEntity oleg = arena(h);
        for (int x = 2; x < 32; x += 5) for (int z : new int[]{2, 25, 30}) tree(h, x, z, "oak", 4);
        for (int count : new int[]{0, 1, 5, 6}) h.assertTrue(woodWith(h, oleg, List.of(new ItemStack(Items.SPRUCE_PLANKS, count)), "стартовый дом", "spruce").equals(count < 6 ? "oak" : "spruce"),
                count + " spruce planks in the bag: the door is of the wrong wood");
        h.assertTrue(woodWith(h, oleg, List.of(new ItemStack(Items.SPRUCE_LOG)), "стартовый дом", "spruce").equals("oak"), "One spruce log is no door");
        h.assertTrue(woodWith(h, oleg, List.of(new ItemStack(Items.SPRUCE_DOOR)), "стартовый дом", "spruce").equals("spruce"), "He has the very door and makes another");
        h.succeed();
    }

    /** The same ordered: with three oak planks in the bag he goes for the spruces round him instead of ending the order for want of oak. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void withThreeOakPlanksInTheBagHeCutsTheSprucesForTheHouse(GameTestHelper h) { cutsTheSpruces(h, new ItemStack(Items.OAK_PLANKS, 3)); }

    /** The same with a stack of oak doors: the house takes one of them, and the rest is no wood for it (review of #521). */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void withAStackOfOakDoorsInTheBagHeCutsTheSprucesForTheHouse(GameTestHelper h) { cutsTheSpruces(h, new ItemStack(Items.OAK_DOOR, 64)); }

    private static void cutsTheSpruces(GameTestHelper h, ItemStack leftover) {
        CompanionEntity oleg = arena(h);
        spruces(h);
        oleg.setItem(0, leftover); oleg.setItem(1, new ItemStack(Items.IRON_AXE));
        h.assertTrue(oleg.startWork("build_house", LOG_HOUSE, 1).success(), "Order rejected");
        h.succeedWhen(() -> h.assertTrue(oleg.work.items.countCarried(Items.SPRUCE_LOG) > 0, "No spruce cut: " + oleg.getLastTaskResult()));
    }

    // ---- the search for a place

    private static final int MIDDLE = 64;
    /**
     * A plain with a terrace two blocks high on it, flat and with no way up, from {@code from} to {@code to} along x (a row of three cells to the
     * east of him stays open): the first places the plain house is tried at lie up there. With the search radius of the game the plain is more than
     * one search goes through, so what one found says nothing of the next place.
     */
    private static CompanionEntity terrace(GameTestHelper h, int from, int to, int halfWidth) {
        for (int x = 0; x < 128; x++) for (int z = 0; z < 128; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        for (int x = from; x <= to; x++) for (int z = MIDDLE - halfWidth; z <= MIDDLE + halfWidth; z++) for (int y = 1; y <= 2; y++)
            if (x < MIDDLE - 1 || Math.abs(z - MIDDLE) > 1) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
        return companion(h, new BlockPos(MIDDLE, 1, MIDDLE), new BlockPos(MIDDLE + 2, 1, MIDDLE), 64);
    }
    private static void orderPlainHouse(GameTestHelper h, CompanionEntity oleg) { h.assertTrue(oleg.startWork("build_house", "", 1).success(), "House work rejected"); }
    private static void onThePlain(GameTestHelper h, CompanionEntity oleg) {
        BlockPos base = oleg.work.house.base;
        h.assertTrue(base != null, "No place for the house yet: " + oleg.getLastTaskResult());
        h.assertTrue(h.relativePos(base).getY() == 1, "The house is to stand on the terrace: " + h.relativePos(base));
    }

    /** The way to one place takes several ticks to search: till it is known no other is looked at (each is a scan of three hundred cells and a search begun). */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 400)
    public static void whileTheWayToOnePlaceIsSearchedNoOtherIsLookedAt(GameTestHelper h) {
        CompanionEntity oleg = terrace(h, MIDDLE - 20, MIDDLE - 3, 20);
        int[] seen = {oleg.work.route.busyAnswers(), 0};
        h.onEachTick(() -> {
            int now = oleg.work.route.busyAnswers();
            seen[1] = Math.max(seen[1], now - seen[0]); seen[0] = now;
        });
        orderPlainHouse(h, oleg);
        h.succeedWhen(() -> {
            onThePlain(h, oleg);
            h.assertTrue(seen[1] > 0, "The premise: no search took longer than its tick");
            h.assertTrue(seen[1] == 1, "Places he asked the way to in one tick with a search still running: " + seen[1]);
        });
    }

    /** Thirty flat places with no way to them come first, each a whole search: the answers are not forgotten before the last of them is known, and he gets to the plain beyond. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 600)
    public static void placesWithNoWayToThemAreNotTriedOverAndOver(GameTestHelper h) {
        CompanionEntity oleg = terrace(h, MIDDLE - 24, MIDDLE + 4, 24);
        orderPlainHouse(h, oleg);
        h.succeedWhen(() -> onThePlain(h, oleg));
    }

    // ---- the plain house ordered once more

    /** The plain house as it is once he has finished it: its blocks (where the world is loaded) and his record of it. Returns its entrance. */
    private static BlockPos finishedPlainHouse(GameTestHelper h, CompanionEntity oleg, BlockPos base) {
        var house = oleg.work.house;
        house.base = base; house.steps = CompanionPlankHouse.blueprint(base, "oak"); house.placed.set(0, house.steps.size());
        if (h.getLevel().hasChunkAt(base)) for (var step : house.steps) {
            h.getLevel().setBlock(step.pos(), step.state(), 3);
            if (step.second() != null) h.getLevel().setBlock(step.second(), step.secondState(), 3);
        }
        return base.offset(2, 1, 0);
    }
    private static long blocks(GameTestHelper h) {
        return BlockPos.betweenClosedStream(new BlockPos(0, 2, 0), new BlockPos(31, 13, 31)).filter(pos -> !h.getBlockState(pos).isAir()).count();
    }

    /** Ordered again far from the house that stands, glass of the player's in its wall: a refusal that names its place and other houses, heard as it is, and the plan ends there. So it is when the house is not loaded. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void aSecondPlainHouseIsRefusedWithThePlaceOfTheFirst(GameTestHelper h) {
        CompanionEntity oleg = arena(h);
        BlockPos base = h.absolutePos(new BlockPos(3, 2, 3)), entrance = finishedPlainHouse(h, oleg, base), away = h.absolutePos(new BlockPos(26, 2, 26));
        oleg.teleportTo(away.getX() + .5, away.getY(), away.getZ() + .5);
        oleg.getOwnerPlayer().teleportTo(away.getX() - 1.5, away.getY(), away.getZ() + .5);
        oleg.setItem(0, new ItemStack(Items.OAK_LOG, 32));
        h.getLevel().setBlockAndUpdate(base.offset(0, 1, 2), Blocks.GLASS.defaultBlockState());
        long before = blocks(h);
        var plan = List.of(new PlannedAction("build_house", 0, 1), new PlannedAction("wait", 1, 1));
        var run = new AtomicReference<CompletableFuture<CompanionPlanRunner.Outcome>>();
        h.runAfterDelay(5, () -> run.set(CompanionPlanRunner.run(plan, new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), oleg.getOwnerId(), "second-house", () -> false))));
        h.succeedWhen(() -> {
            h.assertTrue(run.get() != null && run.get().isDone(), "Not answered yet: " + oleg.getLastTaskResult());
            var outcome = run.get().join();
            String heard = CompanionDialogue.summarize(plan, outcome.report());
            h.assertTrue(heard.startsWith("Простой дом 5×5 у нас уже стоит") && heard.contains(entrance.toShortString()) && heard.endsWith("стартовый дом, еловый дом на двоих, дом-мастерская."), "Heard: " + heard);
            h.assertTrue(!outcome.completed() && outcome.skipped().equals(plan.subList(1, 2)), "The refusal passed for a house built: " + outcome);
            h.assertTrue(oleg.work.items.countCarried(Items.OAK_LOG) == 32 && blocks(h) == before, "Wood spent or blocks set down");
            h.assertTrue(base.equals(oleg.work.house.base) && !oleg.work.house.blocksLeft(), "The first house is forgotten");
            BlockPos unloaded = finishedPlainHouse(h, oleg, base.east(1_000_000));
            var told = oleg.startWork("build_house", "", 1);
            h.assertTrue(!told.success() && told.message().contains(unloaded.toShortString()), "The house that is not loaded: " + told.message());
        });
    }

    /** Two blocks of a wall are gone, a stone of the player's in place of one: he puts the other back, leaves the stone alone and tells of a repair. A hole the player mended himself is no stone of his. */
    @GameTest(template = "tall_tree", timeoutTicks = 800)
    public static void aDamagedPlainHouseIsRepairedAndToldSo(GameTestHelper h) {
        CompanionEntity oleg = arena(h);
        var level = h.getLevel();
        BlockPos base = h.absolutePos(new BlockPos(20, 2, 14)), gone = base.offset(0, 1, 2), taken = base.offset(0, 1, 3);
        finishedPlainHouse(h, oleg, base);
        level.removeBlock(gone, false); level.setBlockAndUpdate(taken, Blocks.COBBLESTONE.defaultBlockState());
        oleg.setItem(0, new ItemStack(Items.OAK_PLANKS, 2));
        orderPlainHouse(h, oleg);
        boolean[] mended = {false};
        h.succeedWhen(() -> {
            String told = oleg.getLastTaskResult();
            h.assertTrue(!oleg.isWorking(), "Still at work: " + told);
            h.assertTrue(level.getBlockState(gone).is(Blocks.OAK_PLANKS) && level.getBlockState(taken).is(Blocks.COBBLESTONE), "Not put back, or the stone taken: " + told);
            h.assertTrue(oleg.didLastTaskSucceed() && oleg.work.items.countCarried(Items.OAK_PLANKS) == 1, "Planks from nowhere or no success: " + told);
            if (mended[0]) return;
            String heard = CompanionDialogue.summarize(List.of(new PlannedAction("build_house", 0, 1)), told);
            h.assertTrue(told.startsWith("Починил дом 5×5") && heard.equals("Починил дом 5×5: чего не хватало, вернул на место."), "Told: " + told + " Heard: " + heard);
            // A hole he knew of, mended by the player with the same block: taken for built, not for another's.
            mended[0] = true; oleg.work.house.placed.clear(0);
            orderPlainHouse(h, oleg);
            h.fail("Ordered again");
        });
    }

    // ---- several buildings

    /** The plot of a building set down with the ghost is taken, though nothing stands on it yet: the plain house goes elsewhere. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void thePlainHouseKeepsOffThePlotOfAPlannedBuilding(GameTestHelper h) {
        CompanionEntity oleg = arena(h);
        Site[] planned = {null};
        h.runAfterDelay(5, () -> {
            BlockPos free = oleg.work.house.site.find(h.getLevel(), 5, 5, 6);
            h.assertTrue(free != null, "The premise: no place for the plain house");
            // The floor of a building of the catalogue is sunk into the ground.
            planned[0] = new Site("компактный дом", free.below(), 0);
            oleg.work.buildPlans.confirm(planned[0]);
            h.assertTrue(oleg.startWork("build_house", "", 1).success(), "House work rejected");
        });
        h.succeedWhen(() -> {
            BlockPos base = oleg.work.house.base;
            h.assertTrue(base != null, "No place for the house yet: " + oleg.getLastTaskResult());
            h.assertTrue(!planned[0].intersects(base.offset(-1, -1, -1), 7, 7, 7), "The house is to stand on the plot of the planned building: " + base + " and " + planned[0]);
        });
    }

    /** Two buildings set down with the ghost and both left unfinished: «дострой» with the name of the one before finds it, and so does a bare «дострой» once the other is no more. */
    @GameTest(template = "tall_tree")
    public static void resumeFindsTheBuildingLeftAtAnotherPlace(GameTestHelper h) {
        CompanionEntity oleg = arena(h);
        Site first = new Site("деревенский дом", h.absolutePos(new BlockPos(3, 1, 21)), 0), second = new Site("компактный дом", h.absolutePos(new BlockPos(22, 1, 4)), 0);
        for (Site site : List.of(first, second)) {
            oleg.work.buildPlans.confirm(site);
            var started = oleg.startWork("build_house", site.item(), 1);
            h.assertTrue(started.success() && site.equals(oleg.work.templateHouse.siteId()), "The order at the set place was not begun: " + started.message());
            oleg.stopGathering();
        }
        var named = oleg.startWork("build_house", "resume " + first.name(), 1);
        h.assertTrue(named.success() && first.equals(oleg.work.templateHouse.siteId()) && named.message().contains("Продолжаю «" + first.name() + "»"), "«Дострой " + first.name() + "»: " + named.message());
        oleg.stopGathering();
        h.assertTrue(oleg.startWork("build_house", second.item(), 1).success(), "The second place was not gone on with");
        oleg.stopGathering();
        h.assertTrue(CompanionBuildPlans.remove(oleg.getOwnerPlayer() instanceof ServerPlayer player ? player : null, second), "The second plan was not cancelled");
        var other = oleg.startWork("build_house", "resume кузница", 1);
        h.assertTrue(!other.success() && other.message().contains("Нечего достраивать") && other.message().contains("Недостроено: «" + first.name() + "»"), "What is left unfinished is not named: " + other.message());
        var bare = oleg.startWork("build_house", "resume", 1);
        h.assertTrue(bare.success() && first.equals(oleg.work.templateHouse.siteId()), "«Дострой»: " + bare.message());
        oleg.stopGathering();
        h.succeed();
    }

    /**
     * An unfinished house the player has begun to live in: the andesite he set inside, the flower in a planter there and the ones by the wall, under
     * the eaves and a step further, stand after «Продолжить»; a stone nobody set there is cleared away as before.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void whatThePlayerSetInsideTheUnfinishedHouseIsNotDugOut(GameTestHelper h) {
        CompanionEntity oleg = arena(h);
        var level = h.getLevel();
        Site site = new Site("деревенский дом", h.absolutePos(new BlockPos(20, 1, 20)), 0);
        var read = CompanionTemplates.load(level, CompanionVillageBuildings.find(site.name()), Rotation.NONE);
        Set<BlockPos> own = new HashSet<>();
        for (var cell : read.cells()) {
            own.add(cell.rel());
            BlockPos second = new CompanionHouse.Step(cell.rel(), cell.state(), cell.stage()).second();
            if (second != null) own.add(second);
        }
        List<BlockPos> inside = new ArrayList<>();
        for (int x = 1; x < read.sizeX() - 1; x++) for (int z = 1; z < read.sizeZ() - 1; z++) if (!own.contains(new BlockPos(x, 1, z))) inside.add(site.corner().offset(x, 1, z));
        BlockPos his = inside.getFirst(), nobodys = inside.getLast(), planter = inside.get(2);
        h.assertTrue(inside.size() > 3, "The premise: a room of more than three free cells");
        // The walls of the template stand a cell inside its box: the first one is right by the wall and inside the box, the second outside it.
        List<BlockPos> flowers = List.of(site.corner().offset(6, 1, 3), site.corner().offset(-1, 1, 3), planter.above());
        for (BlockPos flower : flowers) h.assertTrue(!own.contains(flower.subtract(site.corner())), "The premise: the building goes where the flower is: " + flower);
        h.assertTrue(own.contains(new BlockPos(5, 1, 3)), "The premise: the wall is not beside the flower");
        oleg.work.buildPlans.confirm(site);
        h.assertTrue(oleg.startWork("build_house", site.item(), 1).success(), "Order rejected");
        // He may set a block of his own (a step, a table) on the cell he has cleared, so it counts once it was free.
        boolean[] resumed = {false}, freed = {false};
        h.onEachTick(() -> {
            if (resumed[0] && level.getBlockState(nobodys).isAir()) freed[0] = true;
            var house = oleg.work.templateHouse;
            if (resumed[0] || !house.cleared) return;
            // The lot is cleared: he is stopped, the floor and the lowest wall stand, and the player moves in.
            resumed[0] = true;
            oleg.stopGathering();
            for (var step : house.steps) if (step.pos().getY() <= site.corner().getY() + 1 && step.second() == null) level.setBlock(step.pos(), step.state(), 2);
            level.setBlock(his, Blocks.ANDESITE.defaultBlockState(), 3); level.setBlock(nobodys, Blocks.ANDESITE.defaultBlockState(), 3);
            for (BlockPos flower : flowers) { level.setBlock(flower.below(), Blocks.DIRT.defaultBlockState(), 3); level.setBlock(flower, Blocks.DANDELION.defaultBlockState(), 3); }
            for (BlockPos set : List.of(his, planter)) CompanionPlayerBuilds.get(level.getServer()).record(oleg.getOwnerId(), level, set, level.getBlockState(set));
            h.assertTrue(oleg.startWork("build_house", site.item(), 1).success(), "Not gone on with");
        });
        h.succeedWhen(() -> {
            h.assertTrue(resumed[0] && !oleg.isWorking(), "Not stopped and ended yet: " + oleg.getLastTaskResult());
            h.assertTrue(freed[0], "The premise: the stone nobody set was not cleared: " + oleg.getLastTaskResult());
            h.assertTrue(level.getBlockState(his).is(Blocks.ANDESITE), "The stone the player set inside his house was dug out");
            List<BlockPos> dug = flowers.stream().filter(flower -> !level.getBlockState(flower).is(Blocks.DANDELION)).map(flower -> flower.subtract(site.corner())).toList();
            h.assertTrue(dug.isEmpty(), "Flowers the player planted were dug out, by the corner of the house: " + dug);
        });
    }
}
