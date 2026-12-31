package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionParkLink;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** «Отнеси ресурсы домой»: the loot goes into the chests of the home, his own kit stays with him, and he comes back (ticket 62). */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionHaulHomeTests {
    private static final int STAND = 8, HOME = 48, Z = 64;

    @GameTest(template = "empty", timeoutTicks = 10)
    public static void carryHomePhrasesNeedNoModel(GameTestHelper h) {
        for (String said : new String[] {"отнеси ресурсы домой", "отнеси всё домой", "Олег, отнеси добычу домой", "сложи всё дома",
                "разгрузись дома", "отнеси домой всё это, пожалуйста", "унеси лут домой", "сходи домой разгрузись", "отнеси-ка ресурсы домой", "отнеси весь лут домой", "унеси весь хлам домой",
                "отнеси ресурсы домой в сундук", "сложи ресурсы дома в сундук", "отнеси ресурсы домой и возвращайся", "сходи домой и сложи ресурсы", "а теперь отнеси всё домой",
                "Олег, отнеси, пожалуйста, ресурсы домой", "отнеси эти ресурсы домой"})
            plan(h, said, "resources");
        plan(h, "отнеси камень домой", "stone");
        plan(h, "отнеси все бревна домой", "logs");
        plan(h, "отнеси дрова домой", "logs");
        plan(h, "отнеси железо домой", "iron");
        plan(h, "отнеси алмазы домой", "minecraft:diamond");
        for (String said : new String[] {"не неси ресурсы домой", "отнеси ресурсы домой?", "Вася, отнеси всё домой", "отнеси всё домой и ложись спать",
                "отнеси меня домой", "иди домой", "разгрузись", "сложи всё в сундук", "отнеси кирку домой", "отнеси это домой", "положи это дома",
                "отнеси мои вещи домой", "отнеси эти вещи домой", "отнеси всё и возвращайся домой", "разложи вещи по домашним сундукам", "разложи всё по сундукам дома"}) {
            String command = CompanionLocalCommands.route(said, "Олег");
            h.assertTrue(command == null || !command.endsWith(" home"), said + " → " + command);
        }
        for (String name : new String[] {"дом", "старый дом"}) {
            var store = CompanionLocalCommands.actions("companion place carry " + name).getLast();
            h.assertTrue("near_player".equals(store.location()), name + " → " + store);
        }
        h.succeed();
    }

    /** «Отнеси всё в старый дом» is the walk to that marker and the chest there, never a haul to the marker «дом». */
    @GameTest(template = "large_search", timeoutTicks = 2400)
    public static void anotherHouseIsNotTheHome(GameTestHelper h) {
        CompanionEntity c = setup(h);
        Container old = chest(h, STAND + 20, Z + 3), main = chest(h, STAND + 60, Z + 3);
        var markers = dev.aicompanion.entity.CompanionMarkers.get(h.getLevel().getServer());
        markers.add(c.getOwnerId(), "дом", h.getLevel().dimension(), h.absolutePos(cell(STAND + 60, Z)), 1);
        markers.add(c.getOwnerId(), "старый дом", h.getLevel().dimension(), h.absolutePos(cell(STAND + 20, Z)), 2);
        c.setItem(0, new ItemStack(Items.DIAMOND, 5));
        var link = link(h, c);
        var said = link.submit(CompanionLocalCommands.actions("companion place carry старый дом"), "", () -> false);
        h.succeedWhen(() -> {
            h.assertTrue(said.isDone(), "Still on the way: " + c.getLastTaskResult());
            h.assertTrue(count(old, Items.DIAMOND) == 5 && main.isEmpty(), "Old " + count(old, Items.DIAMOND) + ", main " + count(main, Items.DIAMOND) + ": " + said.join());
            link.close();
        });
    }

    /** What the long goal counts stays with him, and he says so; milk and snow buckets stay; a neighbour's chest 12 blocks off is not the home's. */
    @GameTest(template = "large_search", timeoutTicks = 2400)
    public static void theGoalsThingsStayWithHim(GameTestHelper h) {
        CompanionEntity c = setup(h);
        nameHome(h, c, cell(STAND + 6, Z));
        Container own = chest(h, STAND + 9, Z), neighbour = chest(h, STAND + 6, Z - 11);
        neighbour.setItem(0, new ItemStack(Items.FLINT, 1));
        ItemStack[] bag = {new ItemStack(Items.OBSIDIAN, 14), new ItemStack(Items.ENDER_EYE, 12), new ItemStack(Items.WHITE_BED), new ItemStack(Items.BLAZE_ROD, 6),
                new ItemStack(Items.FLINT, 5), new ItemStack(Items.MILK_BUCKET), new ItemStack(Items.POWDER_SNOW_BUCKET), new ItemStack(Items.OAK_SAPLING, 3)};
        for (int slot = 0; slot < bag.length; slot++) c.setItem(slot, bag[slot]);
        var goal = dev.aicompanion.entity.CompanionAgenda.accept(owner(h, c), c, "defeat_ender_dragon", 0);
        h.assertTrue(goal.success(), goal.message());
        order(h, c);
        h.succeedWhen(() -> {
            h.assertTrue(!c.isWorking() && count(own, Items.OAK_SAPLING) == 3, "Not stored: " + c.getLastTaskResult());
            h.assertTrue(carried(c, Items.OBSIDIAN) == 10 && count(own, Items.OBSIDIAN) == 4, "Obsidian: " + c.getStoredItemsSummary());
            for (Item kept : new Item[] {Items.ENDER_EYE, Items.WHITE_BED, Items.BLAZE_ROD, Items.FLINT, Items.MILK_BUCKET, Items.POWDER_SNOW_BUCKET})
                h.assertTrue(carried(c, kept) > 0, "Stored " + kept + ": " + c.getStoredItemsSummary());
            h.assertTrue(c.getLastTaskResult().contains("дома") && c.getLastTaskResult().contains("Нужное для цели"), c.getLastTaskResult());
            h.assertTrue(count(neighbour, Items.FLINT) == 1 && count(neighbour, Items.OAK_SAPLING) == 0, "The neighbour's chest was filled");
        });
    }

    /** What he crafted for the player and has not handed over does not go home. */
    @GameTest(template = "large_search", timeoutTicks = 2400)
    public static void whatWasMadeForThePlayerStays(GameTestHelper h) {
        CompanionEntity c = setup(h);
        nameHome(h, c, cell(STAND + 6, Z));
        Container own = chest(h, STAND + 9, Z);
        c.setItem(0, new ItemStack(Items.COAL, 1));
        c.setItem(1, new ItemStack(Items.STICK, 1));
        c.setItem(2, new ItemStack(Items.TORCH, 20));
        var made = CompanionEvents.executeAction(owner(h, c), "craft_item", "minecraft:torch", 4, PlannedAction.FOR_PLAYER);
        h.assertTrue(made.success(), made.message());
        h.startSequence().thenWaitUntil(() -> h.assertTrue(!c.isWorking() && carried(c, Items.TORCH) == 24, "Not made: " + c.getStoredItemsSummary()))
                .thenExecute(() -> order(h, c))
                .thenWaitUntil(() -> {
                    h.assertTrue(!c.isWorking() && !own.isEmpty(), "Not stored: " + c.getLastTaskResult());
                    h.assertTrue(carried(c, Items.TORCH) == 20 && count(own, Items.TORCH) == 4, "Torches: " + carried(c, Items.TORCH) + " " + c.getLastTaskResult());
                }).thenSucceed();
    }

    /** The way back failed: the report says both that the things are home and why he did not come. */
    @GameTest(template = "empty", timeoutTicks = 10)
    public static void aFailedWayBackStillTellsOfTheStore(GameTestHelper h) {
        String said = dev.aicompanion.client.CompanionDialogue.summarize(actions("отнеси всё домой"), "Сложил 5 предметов дома.\nПлан остановлен: Не могу к тебе пройти.");
        h.assertTrue(said.contains("Сложил 5 предметов дома") && said.contains("Не могу к тебе пройти"), said);
        h.succeed();
    }

    /** A double chest of the home held open by the player: everything gets in, once. */
    @GameTest(template = "large_search", timeoutTicks = 2400)
    public static void aDoubleChestOpenToThePlayerTakesTheLootOnce(GameTestHelper h) {
        CompanionEntity c = setup(h);
        nameHome(h, c, cell(STAND + 6, Z));
        var state = Blocks.CHEST.defaultBlockState().setValue(net.minecraft.world.level.block.ChestBlock.FACING, net.minecraft.core.Direction.NORTH);
        h.setBlock(cell(STAND + 9, Z), state.setValue(net.minecraft.world.level.block.ChestBlock.TYPE, net.minecraft.world.level.block.state.properties.ChestType.LEFT));
        h.setBlock(cell(STAND + 10, Z), state.setValue(net.minecraft.world.level.block.ChestBlock.TYPE, net.minecraft.world.level.block.state.properties.ChestType.RIGHT));
        Container left = (Container) h.getBlockEntity(cell(STAND + 9, Z)), right = (Container) h.getBlockEntity(cell(STAND + 10, Z));
        for (int slot = 0; slot < 27; slot++) left.setItem(slot, new ItemStack(Items.DIRT, 64));
        ServerPlayer player = owner(h, c);
        player.openMenu(h.getBlockState(cell(STAND + 9, Z)).getMenuProvider(h.getLevel(), h.absolutePos(cell(STAND + 9, Z))));
        c.setItem(0, new ItemStack(Items.DIAMOND, 7));
        order(h, c);
        h.succeedWhen(() -> {
            h.assertTrue(!c.isWorking(), "Still busy: " + c.getLastTaskResult());
            h.assertTrue(carried(c, Items.DIAMOND) == 0 && count(left, Items.DIAMOND) + count(right, Items.DIAMOND) == 7,
                    "Diamonds: " + carried(c, Items.DIAMOND) + " carried, " + (count(left, Items.DIAMOND) + count(right, Items.DIAMOND)) + " stored. " + c.getLastTaskResult());
        });
    }

    /** Killed on the way: the loot falls with him, and nothing of it reaches the chest or is there twice. */
    @GameTest(template = "large_search", timeoutTicks = 2400)
    public static void deathOnTheWayLosesAndDoublesNothing(GameTestHelper h) {
        CompanionEntity c = setup(h);
        Container stone = chest(h, HOME - 3, Z);
        nameHome(h, c, cell(HOME, Z));
        c.setItem(0, new ItemStack(Items.DIAMOND, 7));
        order(h, c);
        h.startSequence().thenIdle(30).thenExecute(() -> {
            h.assertTrue(c.isWorking(), "Not on the way: " + c.getLastTaskResult());
            c.hurt(h.getLevel().damageSources().genericKill(), Float.MAX_VALUE);
        }).thenIdle(200).thenExecute(() -> {
            int lying = h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, c.getBoundingBox().inflate(64), drop -> drop.getItem().is(Items.DIAMOND))
                    .stream().mapToInt(drop -> drop.getItem().getCount()).sum();
            var revived = CompanionEvents.getOwnedCompanion(owner(h, c));
            int held = revived == null || revived == c ? 0 : carried(revived, Items.DIAMOND);
            h.assertTrue(lying + held + count(stone, Items.DIAMOND) == 7, "lying " + lying + ", held " + held + ", stored " + count(stone, Items.DIAMOND));
        }).thenSucceed();
    }

    /** The home the player named is in another world: a chest of his here is only a guess at home, and nothing goes there. */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void aChestOfTheirsHereIsNoHomeWhileTheMarkerIsAway(GameTestHelper h) {
        CompanionEntity c = setup(h);
        placedByPlayer(h, owner(h, c), cell(STAND + 4, Z));
        dev.aicompanion.entity.CompanionMarkers.get(h.getLevel().getServer()).add(c.getOwnerId(), "дом", net.minecraft.world.level.Level.NETHER, h.absolutePos(cell(STAND, Z)), 1);
        c.setItem(0, new ItemStack(Items.DIAMOND, 3));
        var result = c.startWork("store_items", "resources", 1, "home");
        h.assertTrue(!result.success() && result.message().contains("в другом измерении"), result.message());
        h.assertTrue(carried(c, Items.DIAMOND) == 3, "The loot moved");
        h.succeed();
    }

    /** Twelve blocks from the home: an unknown chest is left alone and said so, one the player set down is the home's. */
    @GameTest(template = "large_search", timeoutTicks = 2400)
    public static void aChestOfTheirsTwelveBlocksOffIsTheHomes(GameTestHelper h) {
        CompanionEntity c = setup(h);
        nameHome(h, c, cell(STAND + 16, Z));
        Container unknown = chest(h, STAND + 16, Z - 11);
        c.setItem(0, new ItemStack(Items.DIAMOND, 3));
        order(h, c);
        boolean[] set = {false};
        h.onEachTick(() -> {
            if (set[0] || c.isWorking() || c.isGatheringTask()) return;
            h.assertTrue(c.getLastTaskResult().contains("нет нашего сундука") && unknown.isEmpty(), c.getLastTaskResult());
            set[0] = true;
            placedByPlayer(h, owner(h, c), cell(STAND + 28, Z));
            order(h, c);
        });
        h.succeedWhen(() -> h.assertTrue(set[0] && count((Container) h.getBlockEntity(cell(STAND + 28, Z)), Items.DIAMOND) == 3,
                "Not stored: " + c.getLastTaskResult()));
    }

    /** A chest that would only take what the goal holds back is not opened and crossed off: it is still there for the rest. */
    @GameTest(template = "large_search", timeoutTicks = 2400)
    public static void aChestForTheHeldThingsIsNotCrossedOff(GameTestHelper h) {
        CompanionEntity c = setup(h);
        nameHome(h, c, cell(STAND + 8, Z));
        Container obsidian = chest(h, STAND + 4, Z), wood = chest(h, STAND + 12, Z);
        obsidian.setItem(0, new ItemStack(Items.OBSIDIAN, 1));
        for (int slot = 0; slot < wood.getContainerSize() - 1; slot++) wood.setItem(slot, new ItemStack(Items.OAK_LOG, 64));
        c.setItem(0, new ItemStack(Items.OBSIDIAN, 10));
        c.setItem(1, new ItemStack(Items.OAK_LOG, 20));
        c.setItem(2, new ItemStack(Items.OAK_PLANKS, 5));
        var goal = dev.aicompanion.entity.CompanionAgenda.accept(owner(h, c), c, "defeat_ender_dragon", 0);
        h.assertTrue(goal.success(), goal.message());
        order(h, c);
        h.succeedWhen(() -> h.assertTrue(!c.isWorking() && carried(c, Items.OAK_PLANKS) == 0 && count(obsidian, Items.OAK_PLANKS) == 5
                && count(wood, Items.OAK_LOG) == 26 * 64 + 4 && carried(c, Items.OBSIDIAN) == 10, "Not put away: " + c.getStoredItemsSummary() + " / " + c.getLastTaskResult()));
    }

    /** Made for the player, and the order comes after the two minutes that keep it from being used: it stays all the same. */
    @GameTest(template = "large_search", timeoutTicks = 4000)
    public static void whatWasMadeForThePlayerStaysAfterTwoMinutes(GameTestHelper h) {
        CompanionEntity c = setup(h);
        nameHome(h, c, cell(STAND + 6, Z));
        Container own = chest(h, STAND + 9, Z);
        c.setItem(0, new ItemStack(Items.COAL, 1));
        c.setItem(1, new ItemStack(Items.STICK, 1));
        c.setItem(2, new ItemStack(Items.TORCH, 20));
        var made = CompanionEvents.executeAction(owner(h, c), "craft_item", "minecraft:torch", 4, PlannedAction.FOR_PLAYER);
        h.assertTrue(made.success(), made.message());
        h.startSequence().thenWaitUntil(() -> h.assertTrue(!c.isWorking() && carried(c, Items.TORCH) == 24, "Not made: " + c.getStoredItemsSummary()))
                .thenIdle(2500).thenExecute(() -> order(h, c))
                .thenWaitUntil(() -> {
                    h.assertTrue(!c.isWorking() && !own.isEmpty(), "Not stored: " + c.getLastTaskResult());
                    h.assertTrue(carried(c, Items.TORCH) == 20 && count(own, Items.TORCH) == 4, "Torches: " + carried(c, Items.TORCH) + " " + c.getLastTaskResult());
                }).thenSucceed();
    }

    /** The whole order from 40 blocks off: home by groups, the kit and a stock stay, a chest away from home is left alone, and back. */
    @GameTest(template = "large_search", timeoutTicks = 2400)
    public static void lootGoesToTheChestsOfTheHomeAndHeComesBack(GameTestHelper h) {
        CompanionEntity c = setup(h);
        Container logs = chest(h, HOME + 6, Z), stone = chest(h, HOME - 3, Z), foreign = chest(h, STAND + 2, Z + 3);
        logs.setItem(0, new ItemStack(Items.OAK_LOG, 1));
        stone.setItem(0, new ItemStack(Items.COBBLESTONE, 1));
        nameHome(h, c, cell(HOME, Z));
        ItemStack[] bag = {new ItemStack(Items.COBBLESTONE, 40), new ItemStack(Items.OAK_LOG, 20), new ItemStack(Items.TORCH, 20), new ItemStack(Items.ARROW, 10),
                new ItemStack(Items.WATER_BUCKET), new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.STONE_SWORD), new ItemStack(Items.BREAD, 5),
                new ItemStack(Items.IRON_HELMET), new ItemStack(Items.DIAMOND, 3)};
        for (int slot = 0; slot < bag.length; slot++) c.setItem(slot, bag[slot]);
        var link = link(h, c);
        var said = link.submit(actions("отнеси добычу домой"), "", () -> false);
        h.succeedWhen(() -> {
            h.assertTrue(said.isDone(), "Still on the way: " + c.getLastTaskResult() + " at " + h.relativePos(c.blockPosition()));
            h.assertTrue(carried(c, Items.COBBLESTONE) == 32 && carried(c, Items.OAK_LOG) == 16 && carried(c, Items.TORCH) == 16 && carried(c, Items.DIAMOND) == 0,
                    "Stock: " + c.getStoredItemsSummary() + " / " + said.join());
            for (Item kit : new Item[] {Items.ARROW, Items.WATER_BUCKET, Items.IRON_PICKAXE, Items.STONE_SWORD, Items.BREAD, Items.IRON_HELMET})
                h.assertTrue(carried(c, kit) > 0, "Came back without " + kit + ": " + c.getStoredItemsSummary());
            h.assertTrue(count(stone, Items.COBBLESTONE) == 9 && count(logs, Items.OAK_LOG) == 5, "Not by groups: " + said.join());
            h.assertTrue(count(stone, Items.TORCH) + count(logs, Items.TORCH) == 4 && count(stone, Items.DIAMOND) + count(logs, Items.DIAMOND) == 3, "Surplus not home: " + said.join());
            h.assertTrue(foreign.isEmpty(), "A chest away from home was filled");
            h.assertTrue(c.distanceTo(owner(h, c)) < 8, "Did not come back: " + c.distanceTo(owner(h, c)) + " " + said.join());
            link.close();
        });
    }

    /** No chest, a full chest, a home past the walk: each said as it is, and nothing leaves the bag or gets made. */
    @GameTest(template = "large_search", timeoutTicks = 2400)
    public static void carryHomeSaysWhyNotAndKeepsTheLoot(GameTestHelper h) {
        CompanionEntity c = setup(h);
        var markers = dev.aicompanion.entity.CompanionMarkers.get(h.getLevel().getServer());
        var nether = markers.add(c.getOwnerId(), "дом", net.minecraft.world.level.Level.NETHER, h.absolutePos(cell(STAND, Z)), 1).marker();
        String away = c.startWork("store_items", "resources", 1, "home").message();
        h.assertTrue(away.contains("в другом измерении"), "A home in another world: " + away);
        markers.remove(c.getOwnerId(), nether.id());
        nameHome(h, c, cell(STAND + 6, Z));
        c.setItem(0, new ItemStack(Items.DIAMOND, 3));
        c.setItem(1, new ItemStack(Items.OAK_PLANKS, 16));
        String[] why = {"нет нашего сундука", "Сундуки дома забиты", "слишком далеко", "нести нечего"};
        int[] stage = {0};
        order(h, c);
        h.onEachTick(() -> {
            if (stage[0] >= why.length || c.isWorking() || c.isGatheringTask()) return;
            String result = c.getLastTaskResult();
            h.assertTrue(result.contains(why[stage[0]]), "Stage " + stage[0] + ": " + result);
            h.assertTrue(stage[0] == 3 || carried(c, Items.DIAMOND) == 3 && carried(c, Items.OAK_PLANKS) == 16, "The loot moved: " + c.getStoredItemsSummary());
            if (++stage[0] == 1) {
                Container full = chest(h, STAND + 8, Z);
                for (int slot = 0; slot < full.getContainerSize(); slot++) full.setItem(slot, new ItemStack(Items.DIRT, 64));
                order(h, c);
            } else if (stage[0] == 2) {
                nameHome(h, c, cell(STAND + 150, Z));
                order(h, c);
            } else if (stage[0] == 3) {
                nameHome(h, c, cell(STAND + 6, Z));
                c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
                c.setItem(1, ItemStack.EMPTY);
                order(h, c);
            }
        });
        h.succeedWhen(() -> h.assertTrue(stage[0] == why.length, "At stage " + stage[0] + ": " + c.getLastTaskResult()));
    }

    /** A reload on the way there keeps the bag; «стой» then «продолжай» finishes the same order, with nothing lost or doubled. */
    @GameTest(template = "large_search", timeoutTicks = 3000)
    public static void stayContinueAndReloadOnTheWayLoseNothing(GameTestHelper h) {
        CompanionEntity c = setup(h);
        Container stone = chest(h, HOME - 3, Z);
        nameHome(h, c, cell(HOME, Z));
        c.setItem(0, new ItemStack(Items.DIAMOND, 7));
        var link = link(h, c);
        link.submit(actions("отнеси всё домой"), "", () -> false);
        h.startSequence().thenIdle(30).thenExecute(() -> {
            h.assertTrue(c.isWorking(), "Not on the way: " + c.getLastTaskResult());
            CompoundTag saved = new CompoundTag();
            c.addAdditionalSaveData(saved);
            c.readAdditionalSaveData(saved);
            h.assertTrue(carried(c, Items.DIAMOND) == 7 && stone.isEmpty(), "After the reload: " + c.getStoredItemsSummary());
            link.cancelAll(false);
        }).thenIdle(20).thenExecute(() -> link.submit(actions("отнеси всё домой"), "", () -> false)).thenIdle(30).thenExecute(() -> {
            h.assertTrue(c.isWorking(), "Not on the way again: " + c.getLastTaskResult());
            link.markUrgent(false);
            link.cancelAll(false, false, true);
            CompanionEvents.executeAction(owner(h, c), "wait", "", 1);
        }).thenIdle(40).thenExecute(() -> {
            h.assertTrue(!c.isWorking() && carried(c, Items.DIAMOND) == 7 && stone.isEmpty(), "Did not stay: " + c.getStoredItemsSummary());
            link.submit(actions("продолжай"), "", () -> false);
        }).thenWaitUntil(() -> {
            h.assertTrue(count(stone, Items.DIAMOND) == 7 && carried(c, Items.DIAMOND) == 0, "Not finished: " + c.getLastTaskResult());
            h.assertTrue(!c.isWorking() && c.distanceTo(owner(h, c)) < 8, "Did not come back: " + c.distanceTo(owner(h, c)));
        }).thenExecute(link::close).thenSucceed();
    }

    /** «Сложи лишнее» during a long goal: the eyes made for it and the arrows are not spare, the rest is, and he says so (ticket 281). */
    @GameTest(template = "large_search", timeoutTicks = 2400)
    public static void theGoalsThingsAreNotSpare(GameTestHelper h) {
        CompanionEntity c = setup(h);
        Container own = chest(h, STAND + 6, Z);
        eyesAndJunk(c);
        var goal = dev.aicompanion.entity.CompanionAgenda.accept(owner(h, c), c, "defeat_ender_dragon", 0);
        h.assertTrue(goal.success(), goal.message());
        store(h, c, "resources");
        h.succeedWhen(() -> {
            h.assertTrue(!c.isWorking() && count(own, Items.OAK_SAPLING) == 3, "Not stored: " + c.getLastTaskResult());
            h.assertTrue(carried(c, Items.ENDER_EYE) == 12 && carried(c, Items.ARROW) == 10 && carried(c, Items.BUCKET) == 1,
                    "Kept: " + c.getStoredItemsSummary() + " / " + c.getLastTaskResult());
            var asked = List.of(new PlannedAction("store_items", 0, 1, "resources"));
            String said = dev.aicompanion.client.CompanionDialogue.summarize(asked, c.getLastTaskResult());
            h.assertTrue(said.startsWith("Сложил вещи в сундук.") && said.contains("Нужное для цели"), said);
        });
    }

    /** A goal on «стой» holds its things the same; the eyes named, and «всё», go as asked; his own deed does not count them as spare. */
    @GameTest(template = "large_search", timeoutTicks = 2400)
    public static void aPausedGoalHoldsItsThingsUntilTheyAreNamed(GameTestHelper h) {
        CompanionEntity c = setup(h);
        Container own = chest(h, STAND + 6, Z);
        var goal = dev.aicompanion.entity.CompanionAgenda.accept(owner(h, c), c, "defeat_ender_dragon", 0);
        h.assertTrue(goal.success(), goal.message());
        CompanionEvents.executeAction(owner(h, c), "wait", "", 1);
        h.assertTrue(!dev.aicompanion.entity.CompanionAgenda.suppressesDeeds(c), "Not paused");
        c.setItem(0, new ItemStack(Items.ENDER_EYE, 12));
        for (int slot = 1; slot < c.getContainerSize(); slot++) c.setItem(slot, new ItemStack(Items.IRON_PICKAXE));
        h.assertTrue(CompanionEvents.executeAction(owner(h, c), "autonomy", "on", 1).success(), "No deeds of his own");
        String next = c.autonomy().taskPreview();
        h.assertTrue(!next.contains("сложить лишнее"), next);
        CompanionEvents.executeAction(owner(h, c), "autonomy", "off", 1);
        for (int slot = 1; slot < c.getContainerSize(); slot++) c.setItem(slot, ItemStack.EMPTY);
        // What the 96 arrows are made of: 24 of each stay.
        Item[] parts = {Items.FLINT, Items.FEATHER, Items.STICK};
        for (int i = 0; i < parts.length; i++) c.setItem(1 + i, new ItemStack(parts[i], 64));
        store(h, c, "resources");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(!c.isWorking() && c.getLastTaskResult().contains("Нужное для цели"), c.getLastTaskResult()))
                .thenExecute(() -> {
                    h.assertTrue(carried(c, Items.ENDER_EYE) == 12 && count(own, Items.ENDER_EYE) == 0, "Spare: " + c.getStoredItemsSummary());
                    for (Item part : parts) h.assertTrue(carried(c, part) == 24, "Kept " + part + ": " + carried(c, part));
                    store(h, c, "minecraft:ender_eye");
                }).thenWaitUntil(() -> h.assertTrue(!c.isWorking() && count(own, Items.ENDER_EYE) == 12, "Named: " + c.getLastTaskResult()))
                .thenExecute(() -> {
                    c.setItem(0, new ItemStack(Items.ENDER_PEARL, 4));
                    store(h, c, "all");
                }).thenWaitUntil(() -> h.assertTrue(!c.isWorking() && count(own, Items.ENDER_PEARL) == 4, "All: " + c.getLastTaskResult()))
                .thenSucceed();
    }

    /** A goal put aside by «найди алмазы» holds its things too, every eye of them; both goals are named, whatever step comes after the store. */
    @GameTest(template = "large_search", timeoutTicks = 2400)
    public static void aGoalPutAsideHoldsItsThings(GameTestHelper h) {
        CompanionEntity c = setup(h);
        Container own = chest(h, STAND + 6, Z);
        eyesAndJunk(c);
        c.setItem(0, new ItemStack(Items.ENDER_EYE, 15));
        c.setItem(4, new ItemStack(Items.TORCH, 64));
        for (String playbook : new String[] {"defeat_ender_dragon", "find_diamonds"}) {
            var goal = dev.aicompanion.entity.CompanionAgenda.accept(owner(h, c), c, playbook, playbook.equals("find_diamonds") ? 3 : 0);
            h.assertTrue(goal.success(), goal.message());
        }
        store(h, c, "resources");
        h.succeedWhen(() -> {
            String told = c.getLastTaskResult();
            h.assertTrue(!c.isWorking() && count(own, Items.OAK_SAPLING) == 3, "Not stored: " + told);
            h.assertTrue(count(own, Items.ENDER_EYE) == 0 && count(own, Items.ARROW) == 0 && count(own, Items.BUCKET) == 0 && count(own, Items.TORCH) == 32,
                    "Kept: " + c.getStoredItemsSummary() + " / " + told);
            h.assertTrue(told.contains("Нужное для цели «добыча алмазов: 3» и «победа над драконом Края»"), told);
            var asked = List.of(new PlannedAction("store_items", 0, 1, "resources"), new PlannedAction("come", 0, 1, ""));
            String said = dev.aicompanion.client.CompanionDialogue.summarize(asked, "Лишних вещей для сундука сейчас нет. Нужное для цели «победа над драконом Края» оставил себе.\nПришёл к тебе.");
            h.assertTrue(said.startsWith("Лишних вещей") && said.contains("Нужное для цели"), said);
        });
    }

    /** The diamonds' goal keeps the plugs its mine starts with, whatever stone they are; five stacks of arrows are not its things. */
    @GameTest(template = "large_search", timeoutTicks = 2400)
    public static void aMineGoalKeepsItsPlugsAndNoArrows(GameTestHelper h) {
        CompanionEntity c = setup(h);
        Container own = chest(h, STAND + 6, Z);
        c.setItem(0, new ItemStack(Items.COBBLED_DEEPSLATE, 40));
        c.setItem(1, new ItemStack(Items.ARROW, 64));
        var goal = dev.aicompanion.entity.CompanionAgenda.accept(owner(h, c), c, "find_diamonds", 3);
        h.assertTrue(goal.success(), goal.message());
        store(h, c, "resources");
        h.succeedWhen(() -> h.assertTrue(!c.isWorking() && count(own, Items.ARROW) == 64 && count(own, Items.COBBLED_DEEPSLATE) == 24,
                "Kept: " + c.getStoredItemsSummary() + " / " + c.getLastTaskResult()));
    }

    private static void eyesAndJunk(CompanionEntity c) {
        ItemStack[] bag = {new ItemStack(Items.ENDER_EYE, 12), new ItemStack(Items.ARROW, 10), new ItemStack(Items.BUCKET), new ItemStack(Items.OAK_SAPLING, 3)};
        for (int slot = 0; slot < bag.length; slot++) c.setItem(slot, bag[slot]);
    }

    private static void store(GameTestHelper h, CompanionEntity c, String item) {
        var result = CompanionEvents.executeAction(owner(h, c), "store_items", item, 1);
        h.assertTrue(result.success(), result.message());
    }

    private static List<PlannedAction> actions(String said) {
        String command = CompanionLocalCommands.route(said, "Олег");
        if (command == null) throw new net.minecraft.gametest.framework.GameTestAssertException("No local command for «" + said + "»");
        return CompanionLocalCommands.actions(command);
    }

    private static void plan(GameTestHelper h, String said, String item) {
        var plan = actions(said);
        h.assertTrue(plan.size() == 2 && "store_items".equals(plan.get(0).type()) && item.equals(plan.get(0).item())
                && "home".equals(plan.get(0).location()) && "come".equals(plan.get(1).type()), said + " → " + plan);
    }

    private static CompanionParkLink link(GameTestHelper h, CompanionEntity c) {
        var link = new CompanionParkLink();
        link.bind(h.getLevel().getServer(), c.getOwnerId());
        return link;
    }

    private static void order(GameTestHelper h, CompanionEntity c) {
        var step = actions("отнеси всё домой").getFirst();
        CompanionEvents.executeAction(owner(h, c), step.type(), step.item(), step.count(), "auto", "", step.location());
    }

    private static void placedByPlayer(GameTestHelper h, ServerPlayer player, BlockPos cell) {
        h.setBlock(cell, Blocks.CHEST);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent(
                net.neoforged.neoforge.common.util.BlockSnapshot.create(h.getLevel().dimension(), h.getLevel(), h.absolutePos(cell)),
                Blocks.GRASS_BLOCK.defaultBlockState(), player));
    }

    private static void nameHome(GameTestHelper h, CompanionEntity c, BlockPos at) {
        ServerPlayer player = owner(h, c);
        player.setPos(h.absoluteVec(at.getCenter()));
        h.assertTrue(CompanionEvents.executeAction(player, "set_home", "", 1).success(), "Home not taken");
        player.teleportTo(c.getX() + 1, c.getY(), c.getZ());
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
    private static BlockPos cell(int x, int z) { return new BlockPos(x, 1, z); }

    private static Container chest(GameTestHelper h, int x, int z) {
        h.setBlock(cell(x, z), Blocks.CHEST);
        return (Container) h.getBlockEntity(cell(x, z));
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
