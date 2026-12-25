package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionFreeCell;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** #270: with the bag full to the last cell, an order of his own throws out what he can do without and goes on. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionFullBagGoalTests {

    /** The bag of the game log of 26.12, 21:51:55, and the chain the goal stood on: a bench, meat, stone, a furnace, roasting. */
    @GameTest(template = "large_search", timeoutTicks = 3000)
    public static void theBagOfTheLogGoesThroughBenchHuntStoneAndRoasting(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        logBag(c);
        var chicken = h.spawn(EntityType.CHICKEN, 12, 1, 8);
        chicken.setNoAi(true);
        for (int x = 11; x <= 13; x++) for (int z = 13; z <= 15; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        var bench = goal(h, c, "craft_item", "minecraft:crafting_table", 1);
        h.assertTrue(bench.success(), "No bench: " + bench.message());
        int[] step = {0};
        h.succeedWhen(() -> {
            h.assertTrue(!c.hasActiveWorkOrder(), "Step " + step[0] + " | " + c.getStoredItemsSummary());
            if (step[0] == 0) {
                h.assertTrue(goal(h, c, "hunt_animals", "chicken", 1).success(), "Hunt not taken: " + c.getLastTaskResult());
                step[0] = 1;
                h.fail("Hunting");
            }
            if (step[0] == 1) {
                h.assertTrue(count(c, Items.CHICKEN) >= 1, "No raw chicken: " + c.getLastTaskResult() + " | " + c.getStoredItemsSummary());
                h.assertTrue(goal(h, c, "gather_stone", "", 8).success(), "Stone not taken: " + c.getLastTaskResult());
                step[0] = 2;
                h.fail("Digging");
            }
            if (step[0] == 2) {
                h.assertTrue(count(c, Items.COBBLESTONE) >= 8, "No stone: " + c.getLastTaskResult() + " | " + c.getStoredItemsSummary());
                h.assertTrue(goal(h, c, "smelt_items", "minecraft:chicken", 1).success(), "Roasting not taken: " + c.getLastTaskResult());
                step[0] = 3;
                h.fail("Roasting");
            }
            h.assertTrue(count(c, Items.COOKED_CHICKEN) >= 3, "Not roasted: " + c.getLastTaskResult() + " | " + c.getStoredItemsSummary());
            h.assertTrue(count(c, Items.ROTTEN_FLESH) == 0 && lying(h, c, Items.ROTTEN_FLESH) == 7, "The flesh did not go: " + c.getStoredItemsSummary());
            // The five deepslate may go into the furnace, never onto the ground.
            h.assertTrue(count(c, Items.DIRT) == 17 && lying(h, c, Items.COBBLED_DEEPSLATE) == 0 && count(c, Items.STONE_PICKAXE) == 6,
                    "The seal reserve or the stock was touched: " + c.getStoredItemsSummary());
        });
    }

    /** 22:20: 254 cobbled deepslate, a stone shovel for the dirt has no cell. Deepslate over the reserve goes, the cobblestone stays. */
    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void deepslateOverTheReserveMakesRoomForTheShovel(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        fill(c, new ItemStack(Items.COAL, 64), new ItemStack(Items.COBBLED_DEEPSLATE, 64), new ItemStack(Items.COBBLED_DEEPSLATE, 64),
                new ItemStack(Items.COBBLED_DEEPSLATE, 64), new ItemStack(Items.COBBLED_DEEPSLATE, 62), new ItemStack(Items.COBBLESTONE, 64),
                new ItemStack(Items.COBBLESTONE, 1), new ItemStack(Items.STICK, 8), new ItemStack(Items.OAK_LOG, 4));
        h.setBlock(new BlockPos(9, 1, 10), Blocks.CRAFTING_TABLE);
        for (int x = 11; x <= 13; x++) h.setBlock(new BlockPos(x, 1, 8), Blocks.DIRT);
        h.assertTrue(goal(h, c, "gather_dirt", "", 2).success(), "The dirt order was not taken: " + c.getLastTaskResult());
        h.succeedWhen(() -> {
            h.assertTrue(count(c, Items.STONE_SHOVEL) == 1, "No shovel: " + c.getLastTaskResult() + " | " + c.getStoredItemsSummary());
            int thrown = lying(h, c, Items.COBBLED_DEEPSLATE);
            h.assertTrue(thrown > 0 && thrown <= 64 && count(c, Items.COBBLESTONE) == 65, "Not one stack of deepslate: " + thrown + " | " + c.getStoredItemsSummary());
        });
    }

    /** The smelting's own sand is not thrown out for its furnace. */
    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void theSandToBeSmeltedIsNotThrownOutForTheFurnace(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        fill(c, new ItemStack(Items.FEATHER, 64), new ItemStack(Items.SAND, 8), new ItemStack(Items.ROTTEN_FLESH), new ItemStack(Items.COBBLESTONE, 8),
                new ItemStack(Items.OAK_LOG, 4), new ItemStack(Items.COAL, 4));
        h.assertTrue(goal(h, c, "smelt_items", "minecraft:sand", 1).success(), "Smelting not taken: " + c.getLastTaskResult());
        h.succeedWhen(() -> {
            h.assertTrue(count(c, Items.GLASS) == 1, "No glass: " + c.getLastTaskResult() + " | " + c.getStoredItemsSummary());
            h.assertTrue(count(c, Items.SAND) == 7 && count(c, Items.ROTTEN_FLESH) == 0, "The sand went: " + c.getStoredItemsSummary());
        });
    }

    /** What the player ordered stays: taken up by name even from what he threw out (not by «подбери всё»), and saved. */
    @GameTest(template = "large_search", timeoutTicks = 800)
    public static void whatThePlayerOrderedIsNotThrownOut(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        logBag(c);
        // The bones will land before the rotten flesh: by the order of the cells they would be thrown out first.
        int flesh = -1, bone = -1;
        for (int slot = 0; slot < c.getContainerSize(); slot++) {
            if (c.getItem(slot).is(Items.ROTTEN_FLESH)) flesh = slot;
            if (c.getItem(slot).is(Items.BONE)) bone = slot;
        }
        c.setItem(bone, c.getItem(flesh));
        c.setItem(flesh, ItemStack.EMPTY);
        var at = h.absolutePos(new BlockPos(11, 1, 8));
        var bones = new ItemEntity(h.getLevel(), at.getX() + .5, at.getY() + .2, at.getZ() + .5, new ItemStack(Items.BONE, 2), 0, 0, 0);
        bones.getPersistentData().putBoolean("aicompanion:junk", true);
        h.getLevel().addFreshEntity(bones);
        boolean[] ordered = {false};
        h.runAtTickTime(20, () -> {
            var all = order(h, c, "pick_up", "minecraft:any", 64);
            h.assertTrue(!all.success(), "«Подбери всё» took the junk: " + all.message());
            var named = order(h, c, "pick_up", "minecraft:bone", 64);
            h.assertTrue(named.success(), "Named junk was refused: " + named.message());
            ordered[0] = true;
        });
        boolean[] crafted = {false};
        h.succeedWhen(() -> {
            h.assertTrue(ordered[0] && !c.hasActiveWorkOrder() && count(c, Items.BONE) == 2, "Bones not taken: " + c.getLastTaskResult());
            if (!crafted[0]) {
                crafted[0] = true;
                var bench = goal(h, c, "craft_item", "minecraft:crafting_table", 1);
                h.assertTrue(bench.success(), "No bench: " + bench.message());
            }
            h.assertTrue(count(c, Items.BONE) == 2 && count(c, Items.ROTTEN_FLESH) == 0, "The ordered bones went: " + c.getStoredItemsSummary());
            h.assertTrue(c.autonomyLine().contains("выбросил"), "Nothing said: " + c.autonomyLine());
            CompoundTag saved = new CompoundTag();
            c.addAdditionalSaveData(saved);
            h.assertTrue(saved.getList("OrderedItems", 8).toString().contains("minecraft:bone"), "Not saved: " + saved.get("OrderedItems"));
        });
    }

    /** Ore, ingots, food, the last seals, what is named or enchanted, a tool with no better one: nothing goes, the refusal is the old one. */
    @GameTest(template = "large_search", timeoutTicks = 200)
    public static void nothingHeNeedsIsThrownOutForACraft(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        ItemStack named = new ItemStack(Items.WOODEN_SHOVEL);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Лопата деда"));
        ItemStack enchanted = new ItemStack(Items.WOODEN_PICKAXE);
        enchanted.enchant(h.getLevel().registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                .getOrThrow(net.minecraft.world.item.enchantment.Enchantments.UNBREAKING), 1);
        ItemStack[] kept = {named, enchanted, new ItemStack(Items.IRON_SHOVEL), new ItemStack(Items.WOODEN_HOE), new ItemStack(Items.RAW_COPPER, 5),
                new ItemStack(Items.RAW_IRON, 2), new ItemStack(Items.IRON_INGOT, 4), new ItemStack(Items.DIAMOND, 3), new ItemStack(Items.STICK, 4),
                new ItemStack(Items.OAK_PLANKS, 8), new ItemStack(Items.DIRT, 17), new ItemStack(Items.BREAD, 5), new ItemStack(Items.TORCH, 30),
                new ItemStack(Items.ENDER_PEARL, 2), new ItemStack(Items.BLAZE_ROD, 2), new ItemStack(Items.OBSIDIAN, 4),
                new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.STONE_PICKAXE)};
        fill(c, new ItemStack(Items.COAL, 64), kept);
        var result = order(h, c, "craft_item", "minecraft:diamond_pickaxe", 1);
        h.assertTrue(!result.success() && result.message().contains("свободная ячейка"), "Not the old refusal: " + result.message());
        h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class, around(c)).isEmpty(), "Something was thrown out: " + c.getStoredItemsSummary());
        h.succeed();
    }

    /** The setting off: nothing is thrown out, the bag is full as before. */
    @GameTest(template = "large_search", timeoutTicks = 800)
    public static void switchedOffNothingIsThrownOut(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        CompanionFreeCell.setOn(c, false);
        logBag(c);
        for (int x = 11; x <= 13; x++) h.setBlock(new BlockPos(x, 1, 8), Blocks.STONE);
        h.assertTrue(goal(h, c, "gather_stone", "", 3).success(), "The stone order was not taken");
        h.succeedWhen(() -> {
            h.assertTrue(!c.hasActiveWorkOrder() && c.getLastTaskResult().contains("нет места"), "Not the old refusal: " + c.getLastTaskResult());
            h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class, around(c)).isEmpty(), "Something was thrown out: " + c.getStoredItemsSummary());
        });
    }

    /** A food run with a part stack of raw chicken and no free cell: the chicken is hunted, the pig, whose meat has nowhere to go, is left. */
    @GameTest(template = "large_search", timeoutTicks = 800)
    public static void aFoodRunHuntsTheKindWhoseMeatFits(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        fill(c, new ItemStack(Items.COAL, 64), new ItemStack(Items.CHICKEN));
        var pig = h.spawn(EntityType.PIG, 11, 1, 6);
        pig.setNoAi(true);
        var chicken = h.spawn(EntityType.CHICKEN, 13, 1, 10);
        chicken.setNoAi(true);
        h.assertTrue(order(h, c, "hunt_animals", "food", 1).success(), "The hunt was not taken: " + c.getLastTaskResult());
        h.succeedWhen(() -> {
            h.assertTrue(!c.hasActiveWorkOrder() && count(c, Items.CHICKEN) >= 2, "No meat: " + c.getLastTaskResult());
            h.assertTrue(pig.isAlive() && pig.getHealth() == pig.getMaxHealth(), "The pig was struck with no room for its meat");
        });
    }

    /** Nothing to throw out: the animal is not struck, and he says the bag is why. */
    @GameTest(template = "large_search", timeoutTicks = 300)
    public static void aBagWithNoRoomForMeatLeavesTheAnimalAlone(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        fill(c, new ItemStack(Items.COAL, 64));
        var chicken = h.spawn(EntityType.CHICKEN, 12, 1, 8);
        chicken.setNoAi(true);
        h.assertTrue(order(h, c, "hunt_animals", "chicken", 1).success(), "The hunt was not taken");
        h.runAtTickTime(150, () -> {
            h.assertTrue(chicken.isAlive() && chicken.getHealth() == chicken.getMaxHealth(), "He struck it with no room for the meat");
            h.assertTrue(!c.hasActiveWorkOrder() && c.getLastTaskResult().contains("некуда лечь"), "The bag was not said: " + c.getLastTaskResult());
            h.succeed();
        });
    }

    /** The logs of a goal the same way. */
    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void woodIsCutWithAFullBag(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        logBag(c);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.ACACIA_LOG)) c.setItem(slot, new ItemStack(Items.COAL, 64));
        for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(12, y, 8), Blocks.OAK_LOG);
        h.assertTrue(goal(h, c, "gather_wood", "", 2).success(), "The wood order was not taken");
        h.succeedWhen(() -> h.assertTrue(count(c, Items.OAK_LOG) >= 2 && count(c, Items.ROTTEN_FLESH) == 0, "No logs: " + c.getLastTaskResult() + " | " + c.getStoredItemsSummary()));
    }

    /** The 27 stacks of the game log of 26.12, 21:51:55, the iron pickaxe in hand. */
    private static void logBag(CompanionEntity c) {
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        // The first argument fills what is left: the other five of the six stone pickaxes.
        fill(c, new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.ACACIA_LOG, 4), new ItemStack(Items.STONE_AXE), new ItemStack(Items.WOODEN_PICKAXE),
                new ItemStack(Items.DIRT, 17), new ItemStack(Items.ACACIA_PLANKS, 2), new ItemStack(Items.WOODEN_SHOVEL), new ItemStack(Items.GUNPOWDER, 2),
                new ItemStack(Items.ROTTEN_FLESH, 7), new ItemStack(Items.COOKED_MUTTON), new ItemStack(Items.WOODEN_AXE), new ItemStack(Items.TORCH, 50),
                new ItemStack(Items.COBBLED_DEEPSLATE, 5), new ItemStack(Items.ARMADILLO_SCUTE), new ItemStack(Items.STRING), new ItemStack(Items.STONE_SWORD),
                new ItemStack(Items.FEATHER, 2), new ItemStack(Items.BONE, 2), new ItemStack(Items.DIAMOND_PICKAXE), new ItemStack(Items.COOKED_CHICKEN, 2),
                new ItemStack(Items.STICK, 29), new ItemStack(Items.WHITE_WOOL, 2));
    }

    /** {@code first} from the first cell, {@code rest} in every cell left; all 27 are taken. */
    private static void fill(CompanionEntity c, ItemStack rest, ItemStack... first) {
        for (int slot = 0; slot < c.getContainerSize(); slot++) c.setItem(slot, slot < first.length ? first[slot] : rest.copy());
    }

    /** A step of a long goal: nothing of it counts as ordered by the player. */
    private static dev.aicompanion.entity.CompanionActionResult goal(GameTestHelper h, CompanionEntity c, String action, String item, int count) {
        return CompanionEvents.executeGoal(h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId()), action, item, count, "auto", "gametest-full-bag", "near_player");
    }

    private static dev.aicompanion.entity.CompanionActionResult order(GameTestHelper h, CompanionEntity c, String action, String item, int count) {
        ServerPlayer owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        return CompanionEvents.executeAction(owner, action, item, count);
    }

    private static int count(CompanionEntity c, Item item) {
        int count = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) count += c.getItem(slot).getCount();
        for (EquipmentSlot slot : EquipmentSlot.values()) if (c.getItemBySlot(slot).is(item)) count += c.getItemBySlot(slot).getCount();
        return count;
    }

    private static AABB around(CompanionEntity c) { return new AABB(c.blockPosition()).inflate(12); }

    private static int lying(GameTestHelper h, CompanionEntity c, Item item) {
        return h.getLevel().getEntitiesOfClass(ItemEntity.class, around(c), drop -> drop.getItem().is(item)).stream()
                .mapToInt(drop -> drop.getItem().getCount()).sum();
    }

    private static CompanionEntity spawn(GameTestHelper h) {
        for (int x = 0; x < 24; x++) for (int z = 0; z < 24; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 8, 1, 8);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(5, 1, 8));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setSearchRadius(16);
        companion.setFollowing(false);
        return companion;
    }
}
