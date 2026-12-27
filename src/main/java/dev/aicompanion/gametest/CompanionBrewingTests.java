package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanCodec;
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
        h.onEachTick(() -> {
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
        });
    }

    /** A hopper takes the bottles: said, not replaced. The stand broken: said, and what fell is picked up. */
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
        for (String bad : new String[]{"[{\"action\":\"brew_potions\",\"item\":\"\"}]", "[{\"action\":\"brew_potions\",\"item\":\"healing\",\"count\":65}]",
                "[{\"action\":\"brew_potions\",\"item\":\"a b\"}]"}) {
            boolean rejected = false;
            try { CompanionPlanCodec.parsePlan(JsonParser.parseString(bad)); } catch (IllegalStateException expected) { rejected = true; }
            h.assertTrue(rejected, "Accepted: " + bad);
        }
        h.succeed();
    }

    /** A standing stand, water bottles, one wart, melon and powder in the bag. */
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
