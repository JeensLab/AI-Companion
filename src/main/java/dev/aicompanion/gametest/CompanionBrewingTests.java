package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** brew_potions (issue 83). The stand's own brew time is cut short here only, so that a scene takes seconds. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionBrewingTests {
    private static final BlockPos STAND = new BlockPos(19, 1, 16), WATER = new BlockPos(16, 0, 19), CHEST = new BlockPos(14, 1, 14);

    /** His own stand from the bag, the rest from the chest of the home: three healing potions, the stand taken back, a given one heals. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void healingFromOwnStandAndHomeChest(GameTestHelper h) {
        CompanionEntity c = setup(h);
        h.setBlock(WATER, Blocks.WATER);
        h.setBlock(new BlockPos(17, 1, 14), Blocks.CRAFTING_TABLE);
        h.setBlock(CHEST, Blocks.CHEST);
        ChestBlockEntity chest = (ChestBlockEntity) h.getBlockEntity(CHEST);
        ItemStack[] kept = {new ItemStack(Items.NETHER_WART, 2), new ItemStack(Items.MELON_SLICE), new ItemStack(Items.GOLD_NUGGET, 8),
                new ItemStack(Items.GLASS, 3), new ItemStack(Items.BLAZE_ROD)};
        for (int slot = 0; slot < kept.length; slot++) chest.setItem(slot, kept[slot]);
        c.setItem(0, new ItemStack(Items.BREWING_STAND)); c.setItem(1, new ItemStack(Items.IRON_PICKAXE));
        h.assertTrue(CompanionEvents.executeAction(owner(h, c), "set_home", "", 1).success(), "Home not taken");
        order(h, c, "healing", 3);
        boolean[] given = {false};
        h.onEachTick(() -> hurry(h, standBlock(h)));
        h.succeedWhen(() -> {
            done(h, c);
            if (!given[0]) {
                h.assertTrue(c.didLastTaskSucceed() && c.getLastTaskResult().contains("Сварил 3 зелья лечения"), c.getLastTaskResult());
                h.assertTrue(potions(c, Potions.HEALING) == 3, "Potions: " + c.getStoredItemsSummary());
                h.assertTrue(count(c, Items.BREWING_STAND) == 1 && standBlock(h) == null, "Own stand not taken back: " + c.getStoredItemsSummary());
                int warts = count(c, Items.NETHER_WART) + chest.countItem(Items.NETHER_WART);
                h.assertTrue(warts == 1, "Exactly one wart is spent: " + warts);
                h.assertTrue(chest.countItem(Items.MELON_SLICE) == 0 && chest.countItem(Items.BLAZE_ROD) == 0, "Materials not from the chest");
                h.assertTrue(CompanionEvents.executeAction(owner(h, c), "give_items", "potion:healing", 1).success(), "Hand-over refused");
                given[0] = true;
                h.assertTrue(false, "Handing over");
            }
            h.assertTrue(potions(c, Potions.HEALING) == 2, "Not one healing potion given: " + c.getStoredItemsSummary());
        });
    }

    /** No stand anywhere: he crafts his own from the cobblestone and the rod in the bag, brews and takes it back. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void ownStandIsCraftedFromTheBag(GameTestHelper h) {
        CompanionEntity c = supplied(h);
        h.setBlock(STAND, Blocks.AIR);
        h.setBlock(new BlockPos(17, 1, 14), Blocks.CRAFTING_TABLE);
        c.setItem(6, new ItemStack(Items.COBBLESTONE, 3)); c.setItem(7, new ItemStack(Items.BLAZE_ROD));
        c.setItem(8, new ItemStack(Items.IRON_PICKAXE));
        order(h, c, "healing", 3);
        h.onEachTick(() -> hurry(h, standBlock(h)));
        h.succeedWhen(() -> {
            done(h, c);
            h.assertTrue(c.didLastTaskSucceed() && potions(c, Potions.HEALING) == 3, c.getLastTaskResult() + c.getStoredItemsSummary());
            h.assertTrue(count(c, Items.BREWING_STAND) == 1 && standBlock(h) == null, "Own stand not taken back: " + c.getStoredItemsSummary());
            h.assertTrue(count(c, Items.COBBLESTONE) == 0 && count(c, Items.BLAZE_ROD) == 0, "Not made of real materials: " + c.getStoredItemsSummary());
        });
    }

    /** The same from the chest of the home, out of stacks larger than the need: only what the stand and the brew take comes out. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void ownStandIsCraftedFromTheHomeChest(GameTestHelper h) {
        CompanionEntity c = supplied(h);
        h.setBlock(STAND, Blocks.AIR);
        h.setBlock(new BlockPos(17, 1, 14), Blocks.CRAFTING_TABLE);
        h.setBlock(CHEST, Blocks.CHEST);
        ChestBlockEntity chest = (ChestBlockEntity) h.getBlockEntity(CHEST);
        Item[] kept = {Items.COBBLESTONE, Items.BLAZE_ROD, Items.NETHER_WART, Items.GLISTERING_MELON_SLICE, Items.BLAZE_POWDER};
        for (int slot = 0; slot < kept.length; slot++) chest.setItem(slot, new ItemStack(kept[slot], 10));
        for (int slot = 3; slot < 6; slot++) c.setItem(slot, ItemStack.EMPTY);
        c.setItem(3, new ItemStack(Items.IRON_PICKAXE));
        h.assertTrue(CompanionEvents.executeAction(owner(h, c), "set_home", "", 1).success(), "Home not taken");
        order(h, c, "healing", 3);
        h.onEachTick(() -> hurry(h, standBlock(h)));
        h.succeedWhen(() -> {
            done(h, c);
            h.assertTrue(c.didLastTaskSucceed() && potions(c, Potions.HEALING) == 3, c.getLastTaskResult() + c.getStoredItemsSummary());
            h.assertTrue(count(c, Items.BREWING_STAND) == 1 && standBlock(h) == null, "Own stand not taken back: " + c.getStoredItemsSummary());
            h.assertTrue(chest.countItem(Items.COBBLESTONE) == 7 && chest.countItem(Items.BLAZE_ROD) == 9, "Not made of the chest's materials");
        });
    }

    /** The stand the order counted on is gone from the bag and there is nothing to make one of: said, the rest kept. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void aStandGoneFromTheBagIsSaid(GameTestHelper h) {
        CompanionEntity c = supplied(h);
        h.setBlock(STAND, Blocks.AIR);
        c.setItem(6, new ItemStack(Items.BREWING_STAND));
        order(h, c, "healing", 3);
        c.setItem(6, ItemStack.EMPTY);
        h.succeedWhen(() -> {
            done(h, c);
            h.assertTrue(!c.didLastTaskSucceed() && c.getLastTaskResult().contains("Зельеварки у меня нет"), c.getLastTaskResult());
            h.assertTrue(count(c, Items.POTION) == 3 && count(c, Items.NETHER_WART) == 1 && standBlock(h) == null, c.getStoredItemsSummary());
        });
    }

    /** A standing stand is used and left standing; the two other kinds, one after the other. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void fireResistanceThenStrengthInAStandingStand(GameTestHelper h) {
        CompanionEntity c = setup(h);
        h.setBlock(STAND, Blocks.BREWING_STAND);
        ItemStack water = PotionContents.createItemStack(Items.POTION, Potions.WATER);
        for (int slot = 0; slot < 6; slot++) c.setItem(slot, water.copy());
        c.setItem(6, new ItemStack(Items.NETHER_WART, 2)); c.setItem(7, new ItemStack(Items.MAGMA_CREAM));
        // Two: one is the ingredient of strength, one the fuel.
        c.setItem(8, new ItemStack(Items.BLAZE_POWDER, 2));
        order(h, c, "fire_resistance", 3);
        boolean[] second = {false};
        h.onEachTick(() -> hurry(h, standBlock(h)));
        h.succeedWhen(() -> {
            done(h, c);
            if (!second[0]) {
                h.assertTrue(c.didLastTaskSucceed() && potions(c, Potions.FIRE_RESISTANCE) == 3, c.getLastTaskResult() + c.getStoredItemsSummary());
                order(h, c, "strength", 3);
                second[0] = true;
                h.assertTrue(false, "Brewing strength");
            }
            h.assertTrue(c.didLastTaskSucceed() && potions(c, Potions.STRENGTH) == 3, c.getLastTaskResult() + c.getStoredItemsSummary());
            h.assertTrue(standBlock(h) != null && standBlock(h).isEmpty(), "The player's stand is left empty and standing");
        });
    }

    /** Someone's bottles are not used; all that is missing is said at once and nothing is spent. */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void missingIsSaidAndSomeonesBrewIsLeft(GameTestHelper h) {
        CompanionEntity c = setup(h);
        h.setBlock(STAND, Blocks.BREWING_STAND);
        standBlock(h).setItem(1, PotionContents.createItemStack(Items.POTION, Potions.WATER));
        c.setItem(0, new ItemStack(Items.GLASS_BOTTLE, 3));
        var result = CompanionEvents.executeAction(owner(h, c), "brew_potions", "healing", 3);
        for (String word : new String[]{"адский нарост", "сверкающий ломтик арбуза", "огненный порошок", "вода рядом", "стойки рядом нет"})
            h.assertTrue(!result.success() && result.message().toLowerCase().contains(word), "Not said «" + word + "»: " + result.message());
        h.assertTrue(count(c, Items.GLASS_BOTTLE) == 3 && !standBlock(h).getItem(1).isEmpty() && !c.isWorking(), "Something was touched");
        var unknown = CompanionEvents.executeAction(owner(h, c), "brew_potions", "invisibility", 1);
        h.assertTrue(!unknown.success() && unknown.message().contains("лечения, огнестойкости и силы"), unknown.message());
        h.succeed();
    }

    /** «Стоп» in the middle of the first step: his things come out of the stand; «продолжай» brews exactly the three, with the one wart. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void stopTakesHisThingsOutAndGoOnDoesNotDouble(GameTestHelper h) {
        CompanionEntity c = supplied(h);
        order(h, c, "healing", 3);
        boolean[] stopped = {false};
        h.onEachTick(() -> {
            var stand = standBlock(h);
            if (stopped[0]) { hurry(h, stand); return; }
            if (stand.saveWithoutMetadata(h.getLevel().registryAccess()).getShort("BrewTime") == 0) return;
            CompanionEvents.executeAction(owner(h, c), "stop", "", 1);
            stopped[0] = true;
            for (int slot = 0; slot < 4; slot++) h.assertTrue(stand.getItem(slot).isEmpty(), "Left in the stand: " + stand.getItem(slot));
            h.assertTrue(count(c, Items.NETHER_WART) == 1 && count(c, Items.POTION) == 3, "Lost on stop: " + c.getStoredItemsSummary());
            h.runAfterDelay(20, () -> h.assertTrue(CompanionEvents.executeAction(owner(h, c), "goal_resume", "", 1).success(), "Not resumed"));
        });
        h.succeedWhen(() -> {
            h.assertTrue(stopped[0], "Not stopped yet");
            done(h, c);
            h.assertTrue(potions(c, Potions.HEALING) == 3 && count(c, Items.POTION) == 3 && count(c, Items.NETHER_WART) == 0, c.getStoredItemsSummary() + c.getLastTaskResult());
        });
    }

    /** A world saved and loaded in the middle of the brew: he goes on by himself from what stands in the stand. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void reloadInMidBrewGoesOnByItself(GameTestHelper h) {
        CompanionEntity[] c = {supplied(h)};
        order(h, c[0], "healing", 3);
        boolean[] reloaded = {false};
        java.util.List<String> said = new java.util.ArrayList<>();
        h.onEachTick(() -> {
            said.add(c[0].autonomyLine());
            var stand = standBlock(h);
            if (reloaded[0]) { hurry(h, stand); return; }
            if (stand.saveWithoutMetadata(h.getLevel().registryAccess()).getShort("BrewTime") == 0) return;
            CompoundTag saved = c[0].saveWithoutId(new CompoundTag());
            c[0].discard(); c[0] = AICompanionMod.COMPANION.get().create(h.getLevel()); c[0].load(saved);
            h.assertTrue(h.getLevel().addFreshEntity(c[0]), "Not loaded");
            CompanionEvents.getOwnedCompanion(owner(h, c[0]));
            reloaded[0] = true;
            h.assertTrue(!stand.getItem(0).isEmpty(), "A load takes nothing out of the stand");
        });
        h.succeedWhen(() -> {
            h.assertTrue(reloaded[0], "Not reloaded yet");
            done(h, c[0]);
            h.assertTrue(potions(c[0], Potions.HEALING) == 3 && count(c[0], Items.POTION) == 3, c[0].getStoredItemsSummary() + c[0].getLastTaskResult());
            h.assertTrue(standBlock(h).isEmpty(), "Left in the stand");
            h.assertTrue(said.stream().anyMatch(line -> line.contains("Сварил 3 зелья лечения")), "The end is not spoken: " + c[0].autonomyLine());
        });
    }

    /** The stand broken in mid-brew: said, and what fell is picked up. */
    @GameTest(template = "tall_tree", timeoutTicks = 800)
    public static void brokenStandIsSaidAndTheDropsPickedUp(GameTestHelper h) {
        CompanionEntity c = supplied(h);
        order(h, c, "healing", 3);
        long id = c.activeWorkId();
        boolean[] broken = {false};
        h.onEachTick(() -> {
            var stand = standBlock(h);
            if (broken[0] || stand == null || stand.saveWithoutMetadata(h.getLevel().registryAccess()).getShort("BrewTime") == 0) return;
            h.getLevel().destroyBlock(h.absolutePos(STAND), false);
            broken[0] = true;
        });
        h.succeedWhen(() -> {
            h.assertTrue(broken[0], "Not broken yet");
            done(h, c);
            var told = c.workResult(id); // the status line is the pickup's by then
            h.assertTrue(told != null && !told.success() && told.message().contains("сломали"), String.valueOf(told));
            h.assertTrue(count(c, Items.POTION) == 3 && count(c, Items.NETHER_WART) == 1, "Not picked up: " + c.getStoredItemsSummary());
        });
    }

    /** Bottles taken out as a player or a hopper would take them: said, not replaced. */
    @GameTest(template = "tall_tree", timeoutTicks = 800)
    public static void takenBottlesAreSaidNotReplaced(GameTestHelper h) {
        CompanionEntity c = supplied(h);
        order(h, c, "healing", 2);
        boolean[] taken = {false};
        h.onEachTick(() -> {
            var stand = standBlock(h);
            if (taken[0]) { hurry(h, stand); return; }
            if (stand.saveWithoutMetadata(h.getLevel().registryAccess()).getShort("BrewTime") == 0) return;
            stand.setItem(0, ItemStack.EMPTY); stand.setItem(1, ItemStack.EMPTY);
            taken[0] = true;
        });
        h.succeedWhen(() -> {
            h.assertTrue(taken[0], "Nothing taken yet");
            done(h, c);
            h.assertTrue(!c.didLastTaskSucceed() && c.getLastTaskResult().contains("Сварил 0 из 2"), c.getLastTaskResult());
            h.assertTrue(count(c, Items.POTION) == 1 && standBlock(h).isEmpty(), "Refilled or left: " + c.getStoredItemsSummary());
        });
    }

    /** Water swapped for a potion of strength, which no healing brew could have made of it, then «стоп»: it stays the player's. */
    @GameTest(template = "tall_tree", timeoutTicks = 800)
    public static void aSwappedPotionIsNotTakenOnStop(GameTestHelper h) { swappedThenStopped(h, Potions.STRENGTH); }

    /** A ready healing potion before the wart has brewed is not his either. */
    @GameTest(template = "tall_tree", timeoutTicks = 800)
    public static void aReadyPotionTooSoonIsNotTakenOnStop(GameTestHelper h) { swappedThenStopped(h, Potions.HEALING); }

    private static void swappedThenStopped(GameTestHelper h, Holder<Potion> swapped) {
        CompanionEntity c = supplied(h);
        order(h, c, "healing", 3);
        boolean[] done = {false};
        h.onEachTick(() -> {
            var stand = standBlock(h);
            if (done[0] || stand.getItem(0).isEmpty()) return;
            done[0] = true;
            stand.setItem(0, PotionContents.createItemStack(Items.POTION, swapped));
            CompanionEvents.executeAction(owner(h, c), "stop", "", 1);
            h.assertTrue(holds(stand.getItem(0), swapped), "The player's potion is gone: " + stand.getItem(0));
            h.assertTrue(potions(c, swapped) == 0 && potions(c, Potions.WATER) == 2, "His bag: " + c.getStoredItemsSummary());
            h.assertTrue(record(c.saveWithoutId(new CompoundTag())).getInt("Lost") == 1, "The swapped bottle is not written off");
        });
        h.succeedWhen(() -> h.assertTrue(done[0], "No bottle in yet"));
    }

    /** Swapped while the wart brews: the brew goes on with the two left, the player's potion stays and is not counted. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void aSwappedPotionIsLeftAndNotCountedAsMade(GameTestHelper h) {
        CompanionEntity c = supplied(h);
        order(h, c, "healing", 3);
        long id = c.activeWorkId();
        boolean[] swapped = {false};
        h.onEachTick(() -> {
            var stand = standBlock(h);
            if (swapped[0]) { hurry(h, stand); return; }
            if (stand.saveWithoutMetadata(h.getLevel().registryAccess()).getShort("BrewTime") == 0) return;
            stand.setItem(0, PotionContents.createItemStack(Items.POTION, Potions.STRENGTH));
            swapped[0] = true;
        });
        h.succeedWhen(() -> {
            h.assertTrue(swapped[0], "Not swapped yet");
            done(h, c);
            var told = c.workResult(id);
            h.assertTrue(told != null && !told.success() && told.message().contains("Сварил 2 из 3"), String.valueOf(told));
            h.assertTrue(potions(c, Potions.HEALING) == 2 && potions(c, Potions.STRENGTH) == 0, c.getStoredItemsSummary());
            h.assertTrue(holds(standBlock(h).getItem(0), Potions.STRENGTH), "The player's potion is gone: " + standBlock(h).getItem(0));
        });
    }

    /** The player adds a wart to his: the stand has no room for the next ingredient, but the bottles in it are still his and come back. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void anIngredientAddedByThePlayerDoesNotMakeHisBottlesForeign(GameTestHelper h) {
        CompanionEntity c = supplied(h);
        order(h, c, "healing", 3);
        long id = c.activeWorkId();
        boolean[] added = {false};
        h.onEachTick(() -> {
            var stand = standBlock(h);
            // Hurried a while after, so that he has seen the second one lie there.
            if (added[0]) { if (h.getTick() % 40 == 0) hurry(h, stand); return; }
            if (stand.saveWithoutMetadata(h.getLevel().registryAccess()).getShort("BrewTime") == 0) return;
            stand.setItem(3, new ItemStack(Items.NETHER_WART, 2));
            added[0] = true;
        });
        h.succeedWhen(() -> {
            h.assertTrue(added[0], "Not added yet");
            done(h, c);
            h.assertTrue(potions(c, Potions.AWKWARD) == 3, "He left his bottles: " + c.getStoredItemsSummary() + " | " + c.workResult(id));
        });
    }

    /** His wart has just brewed, and before he looks again the player puts another in: the bottles are his still, the new wart is not. */
    @GameTest(template = "tall_tree", timeoutTicks = 800)
    public static void aFreshWartRightAfterTheBrewLeavesHisBottlesHis(GameTestHelper h) { addedAsTheBrewEnds(h, Items.NETHER_WART); }

    /** The same with the next ingredient, which starts the next brew at once. */
    @GameTest(template = "tall_tree", timeoutTicks = 800)
    public static void theNextIngredientRightAfterTheBrewLeavesHisBottlesHis(GameTestHelper h) { addedAsTheBrewEnds(h, Items.GLISTERING_MELON_SLICE); }

    private static void addedAsTheBrewEnds(GameTestHelper h, Item added) {
        CompanionEntity c = supplied(h);
        order(h, c, "healing", 3);
        long[] at = {0};
        boolean[] stopped = {false};
        h.onEachTick(() -> {
            var stand = standBlock(h);
            if (stopped[0] || stand == null) return;
            if (at[0] == 0) {
                hurry(h, stand);
                if (!holds(stand.getItem(0), Potions.AWKWARD)) return;
                h.assertTrue(stand.getItem(3).isEmpty(), "He was there first: " + stand.getItem(3));
                stand.setItem(3, new ItemStack(added));
                at[0] = h.getTick();
            }
            // Longer than between two of his looks.
            if (h.getTick() - at[0] < 10) return;
            stopped[0] = true;
            CompanionEvents.executeAction(owner(h, c), "stop", "", 1);
            h.assertTrue(potions(c, Potions.AWKWARD) == 3, "He left his bottles: " + c.getStoredItemsSummary());
            h.assertTrue(record(c.saveWithoutId(new CompoundTag())).getInt("Lost") == 0, "His own bottles are written off");
            h.assertTrue(stand.getItem(3).is(added), "The player's ingredient is gone: " + stand.getItem(3));
        });
        h.succeedWhen(() -> h.assertTrue(stopped[0], "Nothing brewed yet"));
    }

    /** The one bottle is taken as the brew ends and a fresh wart put in, then «стоп» at once: the wart is the player's. */
    @GameTest(template = "tall_tree", timeoutTicks = 800)
    public static void aWartPutInForATakenBottleStaysOnStop(GameTestHelper h) { bottleTaken(h, true, true); }

    /** The same, and he ends the order himself. */
    @GameTest(template = "tall_tree", timeoutTicks = 800)
    public static void aWartPutInForATakenBottleStaysWhenHeEnds(GameTestHelper h) { bottleTaken(h, true, false); }

    /** The bottle is taken before the wart has brewed: the wart lies there unspent and goes back into his bag. */
    @GameTest(template = "tall_tree", timeoutTicks = 800)
    public static void hisUnspentWartComesBackWithTheBottleTaken(GameTestHelper h) { bottleTaken(h, false, false); }

    private static void bottleTaken(GameTestHelper h, boolean brewed, boolean stop) {
        CompanionEntity c = supplied(h);
        order(h, c, "healing", 1);
        boolean[] taken = {false};
        h.onEachTick(() -> {
            var stand = standBlock(h);
            if (taken[0] || stand == null) return;
            hurry(h, stand);
            // Two ticks before the end is as late as a brew is broken off.
            int time = stand.saveWithoutMetadata(h.getLevel().registryAccess()).getShort("BrewTime");
            if (brewed ? !holds(stand.getItem(0), Potions.AWKWARD) : time == 0 || time > 2) return;
            taken[0] = true;
            stand.setItem(0, ItemStack.EMPTY);
            if (!brewed) return;
            h.assertTrue(stand.getItem(3).isEmpty(), "He was there first: " + stand.getItem(3));
            stand.setItem(3, new ItemStack(Items.NETHER_WART));
            if (stop) CompanionEvents.executeAction(owner(h, c), "stop", "", 1);
        });
        h.succeedWhen(() -> {
            h.assertTrue(taken[0], "No bottle taken yet");
            done(h, c);
            int lying = standBlock(h).getItem(3).getCount();
            h.assertTrue(count(c, Items.NETHER_WART) == (brewed ? 0 : 1) && lying == (brewed ? 1 : 0),
                    "Warts in his bag " + count(c, Items.NETHER_WART) + ", in the stand " + lying);
        });
    }

    /** Switched off, the server refuses the order, said in the chat or planned by the model, and nothing is touched. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void switchedOffTheOrderIsRefused(GameTestHelper h) {
        CompanionEntity c = supplied(h);
        owner(h, c);
        dev.aicompanion.entity.CompanionBrewing.setOn(c, false);
        var said = CompanionLocalCommands.actions(CompanionLocalCommands.route("свари 3 зелья лечения", "Олег"));
        var planned = CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"brew_potions\",\"item\":\"healing\",\"count\":3}]"));
        var port = new CompanionServerPlanPort(h.getLevel().getServer(), c.getOwnerId(), "gametest-brew-off", () -> false);
        var chat = CompanionPlanRunner.run(said, port);
        var model = new java.util.concurrent.atomic.AtomicReference<java.util.concurrent.CompletableFuture<CompanionPlanRunner.Outcome>>();
        h.succeedWhen(() -> {
            h.assertTrue(chat.isDone(), "The chat order is still running");
            if (model.get() == null) model.set(CompanionPlanRunner.run(planned, port));
            h.assertTrue(model.get().isDone(), "The planned order is still running");
            for (var run : java.util.List.of(chat, model.get()))
                h.assertTrue(run.join().failed() && run.join().report().contains("выключена"), run.join().report());
            h.assertTrue(!c.isWorking() && count(c, Items.POTION) == 3 && count(c, Items.NETHER_WART) == 1 && standBlock(h).isEmpty(), "Something was touched");
        });
    }

    /** The fire of the stand counts for the brews still to start, the one under way not among them. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void twoChargesInTheStandAreEnough(GameTestHelper h) { onTheStandsFire(h, "healing", Potions.HEALING, 2, 0); }

    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void threeChargesInTheStandAreEnough(GameTestHelper h) { onTheStandsFire(h, "healing", Potions.HEALING, 3, 0); }

    /** Strength: the one spare powder is its ingredient, the fire is the stand's. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void strengthNeedsOnePowderOnAStandWithFire(GameTestHelper h) { onTheStandsFire(h, "strength", Potions.STRENGTH, 2, 1); }

    private static void onTheStandsFire(GameTestHelper h, String kind, Holder<Potion> potion, int fuel, int powder) {
        CompanionEntity c = supplied(h);
        if (kind.equals("strength")) c.setItem(4, ItemStack.EMPTY);
        c.setItem(5, new ItemStack(Items.BLAZE_POWDER, powder));
        fire(h, standBlock(h), fuel);
        order(h, c, kind, 3);
        h.onEachTick(() -> hurry(h, standBlock(h)));
        h.succeedWhen(() -> {
            done(h, c);
            h.assertTrue(c.didLastTaskSucceed() && potions(c, potion) == 3, c.getLastTaskResult() + c.getStoredItemsSummary());
        });
    }

    /** The water found at the order is gone back to after a chest far from it; a walled one is passed by. */
    @GameTest(template = "empty", timeoutTicks = 1600)
    public static void waterIsGoneBackToAndAWalledOnePassedBy(GameTestHelper h) {
        CompanionEntity c = setup(h);
        c.teleportTo(h.absolutePos(new BlockPos(16, 1, 16)).getX() + .5, c.getY(), c.getZ());
        BlockPos walled = new BlockPos(16, 0, 21), open = new BlockPos(29, 0, 16), far = new BlockPos(2, 1, 16);
        h.setBlock(walled, Blocks.WATER);
        for (BlockPos wall : BlockPos.betweenClosed(walled.offset(-1, 1, -1), walled.offset(1, 3, 1)))
            if (wall.getX() != walled.getX() || wall.getZ() != walled.getZ()) h.setBlock(wall.immutable(), Blocks.BEDROCK);
        h.setBlock(open, Blocks.WATER);
        h.setBlock(STAND, Blocks.BREWING_STAND);
        h.setBlock(far, Blocks.CHEST);
        ((ChestBlockEntity) h.getBlockEntity(far)).setItem(0, new ItemStack(Items.NETHER_WART));
        var player = owner(h, c);
        Vec3 by = Vec3.atBottomCenterOf(h.absolutePos(far.east(2)));
        player.teleportTo(by.x, by.y, by.z);
        h.assertTrue(CompanionEvents.executeAction(player, "set_home", "", 1).success(), "Home not taken");
        player.teleportTo(c.getX() - 3, c.getY(), c.getZ() - 3);
        c.setItem(0, new ItemStack(Items.GLASS_BOTTLE, 3)); c.setItem(1, new ItemStack(Items.GLISTERING_MELON_SLICE));
        c.setItem(2, new ItemStack(Items.BLAZE_POWDER));
        order(h, c, "healing", 3);
        h.onEachTick(() -> hurry(h, standBlock(h)));
        h.succeedWhen(() -> {
            done(h, c);
            h.assertTrue(c.didLastTaskSucceed() && potions(c, Potions.HEALING) == 3, c.getLastTaskResult() + c.getStoredItemsSummary());
        });
    }

    /** His own stand left far behind does not draw the next order to it. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void ownStandLeftFarDoesNotCaptureTheNextOrder(GameTestHelper h) {
        CompanionEntity c = supplied(h);
        BlockPos gone = h.absolutePos(STAND).offset(30000, 0, 0);
        kept(h, c, tag -> { tag.putLong("Stand", gone.asLong()); tag.putBoolean("Own", true); });
        c.setItem(4, new ItemStack(Items.BLAZE_POWDER));
        order(h, c, "strength", 3);
        h.onEachTick(() -> hurry(h, standBlock(h)));
        h.succeedWhen(() -> {
            done(h, c);
            h.assertTrue(potions(c, Potions.STRENGTH) == 3, c.getLastTaskResult() + c.getStoredItemsSummary());
        });
    }

    /** «Продолжай» in another world keeps what is done; bottles left there are said to be there. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void goOnInAnotherWorldDoesNotStartOver(GameTestHelper h) {
        CompanionEntity c = supplied(h);
        kept(h, c, tag -> { tag.putString("Dimension", "minecraft:the_nether"); tag.putInt("Mine", 7); tag.putLong("Stand", 0); });
        var away = CompanionEvents.executeAction(owner(h, c), "goal_resume", "", 1);
        h.assertTrue(!away.success() && away.message().contains("другом мире"), away.message());
        kept(h, c, tag -> { tag.putString("Dimension", "minecraft:the_nether"); tag.putInt("Done", 2); tag.putInt("Mine", 0); });
        h.assertTrue(CompanionEvents.executeAction(owner(h, c), "goal_resume", "", 1).success(), "Not resumed");
        h.onEachTick(() -> hurry(h, standBlock(h)));
        h.succeedWhen(() -> {
            done(h, c);
            h.assertTrue(potions(c, Potions.HEALING) == 1 && c.getLastTaskResult().contains("Сварил 3"), c.getLastTaskResult() + c.getStoredItemsSummary());
        });
    }

    /** «Продолжай» is about what was stopped last; a brew that cannot go on says why once, an old one is dropped. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void goOnTakesTheLastStopped(GameTestHelper h) {
        CompanionEntity c = supplied(h);
        var player = owner(h, c);
        kept(h, c, tag -> tag.putLong("At", h.getLevel().getGameTime() - 20L * 60 * 31));
        var old = CompanionEvents.executeAction(player, "goal_resume", "", 1);
        h.assertTrue(!c.autonomyLine().contains("варить") && record(c.saveWithoutId(new CompoundTag())) == null, "An old brew: " + old.message());
        kept(h, c, tag -> { });
        h.runAfterDelay(5, () -> {
            h.assertTrue(CompanionEvents.executeAction(player, "walk_heading", "north", 8).success(), "No walk");
            CompanionEvents.executeAction(player, "stop", "", 1);
            int serial = c.autonomyLineSerial();
            h.assertTrue(CompanionEvents.executeAction(player, "goal_resume", "", 1).success(), "Walk not resumed");
            h.assertTrue(c.autonomyLineSerial() == serial || !c.autonomyLine().contains("варить"), "The older brew was taken: " + c.autonomyLine());
            CompanionEvents.executeAction(player, "stop", "", 1);
            h.runAfterDelay(5, () -> {
                kept(h, c, tag -> tag.putLong("At", h.getLevel().getGameTime()));
                c.setItem(3, ItemStack.EMPTY);
                var why = CompanionEvents.executeAction(player, "goal_resume", "", 1);
                h.assertTrue(!why.success() && why.message().contains("нужны"), why.message());
                var next = CompanionEvents.executeAction(player, "goal_resume", "", 1);
                h.assertTrue(!next.message().contains("нужны"), "Said again: " + next.message());
                h.succeed();
            });
        });
    }

    /** A stand he cannot reach keeps what is in it: nothing jumps into the bag through a wall. */
    @GameTest(template = "tall_tree", timeoutTicks = 800)
    public static void nothingComesThroughAWall(GameTestHelper h) {
        CompanionEntity c = supplied(h);
        order(h, c, "healing", 3);
        long id = c.activeWorkId();
        boolean[] walled = {false};
        h.onEachTick(() -> {
            if (walled[0] || standBlock(h).saveWithoutMetadata(h.getLevel().registryAccess()).getShort("BrewTime") == 0) return;
            for (BlockPos wall : BlockPos.betweenClosed(STAND.offset(-1, 0, -1), STAND.offset(1, 2, 1)))
                if (!wall.equals(STAND)) h.setBlock(wall.immutable(), Blocks.BEDROCK);
            Vec3 away = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(12, 1, 16)));
            c.teleportTo(away.x, away.y, away.z);
            walled[0] = true;
        });
        h.succeedWhen(() -> {
            h.assertTrue(walled[0], "Not walled yet");
            done(h, c);
            var told = c.workResult(id);
            h.assertTrue(told != null && told.message().contains("остались"), String.valueOf(told));
            h.assertTrue(!standBlock(h).getItem(0).isEmpty() && count(c, Items.POTION) == 0, "Through the wall: " + c.getStoredItemsSummary());
        });
    }

    /** Potions of another kind left in the stand are no bottles of the new order: missing is said at the start, then they come out first. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void oldPotionsInTheStandAreNotCountedForTheNewOrder(GameTestHelper h) {
        CompanionEntity c = supplied(h);
        kept(h, c, tag -> { tag.putLong("Stand", h.absolutePos(STAND).asLong()); tag.putInt("Mine", 7); });
        for (int slot = 0; slot < 3; slot++) standBlock(h).setItem(slot, PotionContents.createItemStack(Items.POTION, Potions.HEALING));
        for (int slot = 0; slot < 3; slot++) c.setItem(slot, ItemStack.EMPTY);
        var refused = CompanionEvents.executeAction(owner(h, c), "brew_potions", "strength", 3);
        h.assertTrue(!refused.success() && refused.message().contains("нужны"), "Accepted with nothing to put in: " + refused.message());
        ItemStack water = PotionContents.createItemStack(Items.POTION, Potions.WATER);
        for (int slot = 0; slot < 3; slot++) c.setItem(slot, water.copy());
        c.setItem(4, new ItemStack(Items.BLAZE_POWDER, 2));
        order(h, c, "strength", 3);
        h.onEachTick(() -> hurry(h, standBlock(h)));
        h.succeedWhen(() -> {
            done(h, c);
            h.assertTrue(potions(c, Potions.STRENGTH) == 3 && potions(c, Potions.HEALING) == 3, c.getLastTaskResult() + c.getStoredItemsSummary());
        });
    }

    /** Another's ingredient put on top before the bottles are in: they stay in the bag. */
    @GameTest(template = "tall_tree", timeoutTicks = 800)
    public static void anothersIngredientKeepsHisBottlesOut(GameTestHelper h) {
        CompanionEntity c = supplied(h);
        order(h, c, "healing", 3);
        long id = c.activeWorkId();
        standBlock(h).setItem(3, new ItemStack(Items.REDSTONE));
        h.succeedWhen(() -> {
            done(h, c);
            var told = c.workResult(id);
            h.assertTrue(told != null && told.message().contains("другое"), String.valueOf(told));
            h.assertTrue(count(c, Items.POTION) == 3 && standBlock(h).getItem(0).isEmpty(), "Bottles went in: " + c.getStoredItemsSummary());
        });
    }

    /** «Продолжай» with something missing names it and keeps the order: once handed over, the next one brews. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void aShortageKeepsTheOrder(GameTestHelper h) {
        CompanionEntity c = supplied(h);
        kept(h, c, tag -> { });
        c.setItem(3, ItemStack.EMPTY);
        var why = CompanionEvents.executeAction(owner(h, c), "goal_resume", "", 1);
        h.assertTrue(!why.success() && why.message().contains("нужны"), why.message());
        c.setItem(3, new ItemStack(Items.NETHER_WART));
        var again = CompanionEvents.executeAction(owner(h, c), "goal_resume", "", 1);
        h.assertTrue(again.success(), "Order forgotten: " + again.message());
        h.onEachTick(() -> hurry(h, standBlock(h)));
        h.succeedWhen(() -> {
            done(h, c);
            h.assertTrue(potions(c, Potions.HEALING) == 3, c.getLastTaskResult() + c.getStoredItemsSummary());
        });
    }

    /** The same phrase again beside a free stand is a new order, whatever was left in one far away. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void aNewPhraseFarFromTheOldStandIsANewOrder(GameTestHelper h) {
        CompanionEntity c = supplied(h);
        BlockPos gone = h.absolutePos(STAND).offset(30000, 0, 0);
        kept(h, c, tag -> { tag.putLong("Stand", gone.asLong()); tag.putInt("Mine", 7); });
        var result = CompanionEvents.executeAction(owner(h, c), "brew_potions", "healing", 3);
        h.assertTrue(result.success() && result.message().contains("остались в стойке"), result.message());
        h.onEachTick(() -> hurry(h, standBlock(h)));
        h.succeedWhen(() -> {
            done(h, c);
            h.assertTrue(potions(c, Potions.HEALING) == 3, c.getLastTaskResult() + c.getStoredItemsSummary());
        });
    }

    /** Water remembered far from where he goes on is looked for anew: the near one is used. */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void farRememberedWaterIsSearchedForAnew(GameTestHelper h) {
        CompanionEntity c = supplied(h);
        for (int slot = 0; slot < 3; slot++) c.setItem(slot, ItemStack.EMPTY);
        c.setItem(0, new ItemStack(Items.GLASS_BOTTLE, 3));
        BlockPos near = new BlockPos(16, 0, 20), far = new BlockPos(31, 0, 31);
        h.setBlock(near, Blocks.WATER);
        h.setBlock(far, Blocks.WATER);
        kept(h, c, tag -> tag.putLong("Water", h.absolutePos(far).asLong()));
        h.assertTrue(CompanionEvents.executeAction(owner(h, c), "goal_resume", "", 1).success(), "Not resumed");
        double[] closest = {Double.MAX_VALUE};
        h.onEachTick(() -> {
            closest[0] = Math.min(closest[0], c.position().distanceTo(Vec3.atCenterOf(h.absolutePos(far))));
            hurry(h, standBlock(h));
        });
        h.succeedWhen(() -> {
            done(h, c);
            h.assertTrue(potions(c, Potions.HEALING) == 3, c.getLastTaskResult() + c.getStoredItemsSummary());
            h.assertTrue(closest[0] > 8, "Went to the far water: " + closest[0]);
        });
    }

    /**
     * «Свари мне 3 зелья силы»: the three brewed are handed over. His own potions stay in the bag, his stronger one of the same effect too,
     * though it lies first: the plain ones he brewed go out before it.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void brewForMeIsHandedOver(GameTestHelper h) {
        CompanionEntity c = setup(h);
        h.setBlock(STAND, Blocks.BREWING_STAND);
        c.setItem(0, PotionContents.createItemStack(Items.POTION, Potions.STRONG_STRENGTH));
        for (int slot = 1; slot < 4; slot++) c.setItem(slot, PotionContents.createItemStack(Items.POTION, Potions.WATER));
        c.setItem(4, new ItemStack(Items.NETHER_WART)); c.setItem(5, new ItemStack(Items.BLAZE_POWDER, 2));
        c.setItem(6, PotionContents.createItemStack(Items.POTION, Potions.HEALING));
        for (String phrase : new String[]{"свари зелья силы", "свари нам 3 зелья силы", "свари себе зелье силы"})
            h.assertTrue(!CompanionLocalCommands.route(phrase, "Олег").endsWith(" give"), phrase);
        String command = CompanionLocalCommands.route("свари мне 3 зелья силы", "Олег");
        h.assertTrue("companion work brew_potions 3 strength give".equals(command), "Route: " + command);
        ServerPlayer player = owner(h, c);
        String trace = "gametest-brew-for-me";
        var run = CompanionPlanRunner.run(CompanionLocalCommands.actions(command),
                new CompanionServerPlanPort(h.getLevel().getServer(), c.getOwnerId(), trace, () -> false));
        h.onEachTick(() -> hurry(h, standBlock(h)));
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone(), "Plan still running: " + c.getLastTaskResult());
            h.assertTrue(given(h, player, Potions.STRENGTH) == 3 && given(h, player, Potions.STRONG_STRENGTH) == 0
                    && given(h, player, Potions.HEALING) == 0, "Handed: " + run.join().report() + c.getStoredItemsSummary());
            h.assertTrue(potions(c, Potions.STRONG_STRENGTH) == 1 && potions(c, Potions.HEALING) == 1 && potions(c, Potions.STRENGTH) == 0,
                    "His own gone: " + c.getStoredItemsSummary());
        });
    }

    /** With a long goal open «продолжай» is the goal's: the full bag asks for the order again, and that order takes the potions out of the stand. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void fullBagBesideAGoalAsksForTheOrderAgain(GameTestHelper h) {
        CompanionEntity c = supplied(h);
        ServerPlayer player = owner(h, c);
        h.assertTrue(CompanionEvents.executeAction(player, "pursue_goal", "gear_up", 1).success(), "No goal");
        order(h, c, "healing", 3);
        long id = c.activeWorkId();
        boolean[] filled = {false}, asked = {false};
        var told = new dev.aicompanion.entity.CompanionActionResult[1];
        h.onEachTick(() -> {
            // As while a request of the player runs: the goal stays open and takes no step of its own.
            CompanionAgenda.lease(h.getLevel().getServer(), c.getOwnerId());
            if (told[0] == null) told[0] = c.workResult(id);
            var stand = standBlock(h);
            hurry(h, stand);
            if (filled[0] || stand.getItem(3).isEmpty()) return;
            filled[0] = true;
            for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).isEmpty()) c.setItem(slot, new ItemStack(Items.DIAMOND_SWORD));
        });
        h.succeedWhen(() -> {
            if (!asked[0]) {
                h.assertTrue(told[0] != null, "Not ended yet");
                String message = told[0].message();
                h.assertTrue(message.contains("Сумка полна") && message.contains("«свари 3 зелья лечения»") && !message.contains("«продолжай»"), message);
                var goOn = CompanionEvents.executeAction(player, "goal_resume", "", 1);
                h.assertTrue(!c.isWorking(), "«Продолжай» reached the brew after all: " + goOn.message());
                for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.DIAMOND_SWORD)) c.setItem(slot, ItemStack.EMPTY);
                String again = CompanionLocalCommands.route("свари 3 зелья лечения", "Олег");
                h.assertTrue("companion work brew_potions 3 healing".equals(again), again);
                order(h, c, "healing", 3);
                asked[0] = true;
                h.assertTrue(false, "Taking the potions out");
            }
            done(h, c);
            h.assertTrue(potions(c, Potions.HEALING) == 3 && standBlock(h).isEmpty(), c.getLastTaskResult() + c.getStoredItemsSummary());
        });
    }

    private static boolean holds(ItemStack stack, Holder<Potion> potion) {
        return stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).is(potion);
    }

    /** The potions of this kind he has tossed to the player: lying as his gift or picked up already. */
    private static int given(GameTestHelper h, ServerPlayer player, Holder<Potion> potion) {
        java.util.List<ItemStack> stacks = new java.util.ArrayList<>();
        for (ItemEntity drop : h.getLevel().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(16),
                drop -> drop.getPersistentData().getBoolean("aicompanion:gift"))) stacks.add(drop.getItem());
        stacks.addAll(player.getInventory().items);
        int count = 0;
        for (ItemStack stack : stacks)
            if (stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).is(potion)) count += stack.getCount();
        return count;
    }

    /** A brew ordered and stopped at once, its saved record then changed as the scene needs. */
    private static void kept(GameTestHelper h, CompanionEntity c, java.util.function.Consumer<CompoundTag> change) {
        CompoundTag saved = c.saveWithoutId(new CompoundTag());
        if (record(saved) == null) {
            order(h, c, "healing", 3);
            CompanionEvents.executeAction(owner(h, c), "stop", "", 1);
            saved = c.saveWithoutId(new CompoundTag());
        }
        change.accept(record(saved));
        c.load(saved);
    }

    private static CompoundTag record(CompoundTag tag) {
        if (tag.contains("Brewing")) return tag.getCompound("Brewing");
        for (String key : tag.getAllKeys()) if (tag.get(key) instanceof CompoundTag child && record(child) != null) return record(child);
        return null;
    }

    private static void fire(GameTestHelper h, BrewingStandBlockEntity stand, int fuel) {
        var registries = h.getLevel().registryAccess();
        CompoundTag tag = stand.saveWithoutMetadata(registries);
        tag.putByte("Fuel", (byte) fuel);
        stand.loadWithComponents(tag, registries);
    }

    @GameTest(template = "empty")
    public static void phrasesAndPlanValidation(GameTestHelper h) {
        String[][] phrases = {{"свари зелье лечения", "companion work brew_potions 1 healing"},
                {"Олег, свари три зелья огнестойкости", "companion work brew_potions 3 fire_resistance"},
                {"сделай зелье силы", "companion work brew_potions 1 strength"},
                {"свари зелья силы", "companion work brew_potions 3 strength"},
                {"свари 5 зелий лечения", "companion work brew_potions 5 healing"},
                {"свари зелье невидимости", "companion work brew_potions 1 other"},
                {"дай зелье лечения", "companion work give_items 1 potion:healing"}};
        for (String[] phrase : phrases) {
            String route = CompanionLocalCommands.route(phrase[0], "Олег");
            h.assertTrue(phrase[1].equals(route), phrase[0] + " -> " + route);
        }
        for (String said : new String[]{"не вари зелья", "умеешь варить зелья?", "свари зелье лечения и принеси воды", "сваришь зелье, когда вернёмся?"}) {
            String route = CompanionLocalCommands.route(said, "Олег");
            h.assertTrue(route == null || !route.contains("brew"), said + " -> " + route);
        }
        var plan = CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"brew_potions\",\"item\":\"strength\",\"count\":2},{\"action\":\"give_items\",\"item\":\"potion:strength\",\"count\":2}]"));
        h.assertTrue(plan.size() == 2 && plan.getFirst().count() == 2, "Plan lost: " + plan);
        var alias = CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"brew_potions\",\"item\":\"potion:healing\",\"count\":1}]"));
        h.assertTrue(CompanionEvents.executeAction(player(h), "brew_potions", alias.getFirst().item(), 1).message().contains("нужны"), "Alias: " + alias);
        for (String bad : new String[]{"[{\"action\":\"brew_potions\",\"item\":\"\"}]", "[{\"action\":\"brew_potions\",\"item\":\"healing\",\"count\":65}]",
                "[{\"action\":\"brew_potions\",\"item\":\"a b\"}]"}) {
            boolean rejected = false;
            try { CompanionPlanCodec.parsePlan(JsonParser.parseString(bad)); } catch (IllegalStateException expected) { rejected = true; }
            h.assertTrue(rejected, "Accepted: " + bad);
        }
        h.succeed();
    }

    /** A standing stand, water bottles, one wart, melon and powder in the bag. */
    /**
     * What he brewed for the player he does not drink by himself (issue 312), a reload between too; a potion of his own above that he does.
     * On a word he drinks a brewed one and says so; handed over, they stop counting.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2000)
    public static void hisBrewForThePlayerIsNotDrunkByHimself(GameTestHelper h) {
        CompanionEntity[] c = {supplied(h)};
        order(h, c[0], "healing", 3);
        var zombie = new net.minecraft.world.entity.monster.Zombie[1];
        java.util.concurrent.CompletableFuture<?>[] plan = new java.util.concurrent.CompletableFuture<?>[1];
        int[] stage = {0};
        long[] since = {0};
        h.onEachTick(() -> {
            hurry(h, standBlock(h));
            CompanionEntity him = c[0];
            boolean waited = h.getTick() - since[0] >= 80;
            if (stage[0] == 1 || stage[0] == 2 || stage[0] == 5) { him.setHealth(6); zombie[0].setHealth(20); zombie[0].setTarget(him); }
            int held = potions(him, Potions.HEALING), before = stage[0];
            if (stage[0] == 0 && !him.isWorking() && !him.isGatheringTask() && held == 3) {
                CompoundTag saved = him.saveWithoutId(new CompoundTag());
                him.discard(); c[0] = him = AICompanionMod.COMPANION.get().create(h.getLevel()); him.load(saved);
                h.assertTrue(h.getLevel().addFreshEntity(him), "Not loaded");
                CompanionEvents.getOwnedCompanion(owner(h, him));
                zombie[0] = foe(h, him);
                stage[0] = 1;
            } else if (stage[0] == 1 && waited) {
                h.assertTrue(held == 3, "He drank the player's potion: " + held + " left");
                give(him, PotionContents.createItemStack(Items.POTION, Potions.HEALING));
                stage[0] = 2;
            } else if (stage[0] == 2 && waited) {
                h.assertTrue(held == 3, "Of four, one of them his own, left: " + held);
                zombie[0].discard();
                him.setHealth(6);
                plan[0] = CompanionPlanRunner.run(CompanionLocalCommands.actions("companion drink potion:healing"),
                        new CompanionServerPlanPort(h.getLevel().getServer(), him.getOwnerId(), "gametest-drink-brewed", () -> false));
                stage[0] = 3;
            } else if (stage[0] == 3 && plan[0].isDone()) {
                String said = ((dev.aicompanion.client.CompanionPlanRunner.Outcome) plan[0].join()).report();
                h.assertTrue(held == 2 && said.contains("из сваренных для тебя, осталось 2"), held + " left, said: " + said);
                h.assertTrue(CompanionEvents.executeAction(owner(h, him), "give_items", "potion:healing", 2).success(), "Hand-over refused");
                stage[0] = 4;
            } else if (stage[0] == 4 && !him.isWorking() && !him.isGatheringTask() && held == 0) {
                give(him, PotionContents.createItemStack(Items.POTION, Potions.HEALING));
                zombie[0] = foe(h, him);
                stage[0] = 5;
            } else if (stage[0] == 5 && held == 0) {
                h.succeed();
            }
            if (stage[0] != before) since[0] = h.getTick();
            h.assertTrue(stage[0] != 5 || h.getTick() - since[0] < 120, "His own potion after the hand-over is not drunk");
        });
    }

    /** A zombie two blocks from him that stands where it is, out of the noon sun. */
    private static net.minecraft.world.entity.monster.Zombie foe(GameTestHelper h, CompanionEntity c) {
        var zombie = net.minecraft.world.entity.EntityType.ZOMBIE.create(h.getLevel());
        zombie.moveTo(c.getX() - 2, c.getY(), c.getZ(), 0, 0);
        zombie.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE, -1));
        zombie.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).setBaseValue(0);
        h.getLevel().addFreshEntity(zombie);
        return zombie;
    }

    private static void give(CompanionEntity c, ItemStack stack) {
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).isEmpty()) { c.setItem(slot, stack); return; }
    }

    private static CompanionEntity supplied(GameTestHelper h) {
        CompanionEntity c = setup(h);
        h.setBlock(STAND, Blocks.BREWING_STAND);
        ItemStack water = PotionContents.createItemStack(Items.POTION, Potions.WATER);
        for (int slot = 0; slot < 3; slot++) c.setItem(slot, water.copy());
        c.setItem(3, new ItemStack(Items.NETHER_WART)); c.setItem(4, new ItemStack(Items.GLISTERING_MELON_SLICE));
        c.setItem(5, new ItemStack(Items.BLAZE_POWDER));
        return c;
    }

    private static CompanionEntity setup(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var player = h.makeMockServerPlayerInLevel();
        player.teleportTo(companion.getX() - 3, companion.getY(), companion.getZ() - 3);
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        companion.setSearchRadius(16);
        return companion;
    }

    private static ServerPlayer player(GameTestHelper h) { return owner(h, setup(h)); }

    private static void order(GameTestHelper h, CompanionEntity c, String potion, int count) {
        var result = CompanionEvents.executeAction(owner(h, c), "brew_potions", potion, count);
        h.assertTrue(result.success(), "Brew order not accepted: " + result.message());
    }

    private static ServerPlayer owner(GameTestHelper h, CompanionEntity c) {
        return h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
    }

    /** The stand of the scene, wherever he set it down near the start. */
    private static BrewingStandBlockEntity standBlock(GameTestHelper h) {
        for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(8, 1, 8), new BlockPos(24, 2, 24)))
            if (h.getBlockState(pos).is(Blocks.BREWING_STAND)) return (BrewingStandBlockEntity) h.getBlockEntity(pos);
        return null;
    }

    private static void hurry(GameTestHelper h, BrewingStandBlockEntity stand) {
        if (stand == null) return;
        var registries = h.getLevel().registryAccess();
        CompoundTag tag = stand.saveWithoutMetadata(registries);
        if (tag.getShort("BrewTime") <= 20) return;
        tag.putShort("BrewTime", (short) 20);
        stand.loadWithComponents(tag, registries);
    }

    private static void done(GameTestHelper h, CompanionEntity c) {
        h.assertTrue(!c.isGatheringTask() && !c.isWorking(), "Work still active: " + c.getLastTaskResult());
    }

    private static int potions(CompanionEntity c, Holder<Potion> potion) {
        int count = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++)
            if (c.getItem(slot).getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).is(potion)) count++;
        return count;
    }

    private static int count(CompanionEntity c, Item item) {
        int count = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) count += c.getItem(slot).getCount();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND})
            if (c.getItemBySlot(slot).is(item)) count += c.getItemBySlot(slot).getCount();
        return count;
    }
}
