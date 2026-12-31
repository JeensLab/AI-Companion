package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionAgenda;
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

    /**
     * In game 30.12: in full diamond, two iron helmets in the bag and no cell for the planks of a bench, the goal stopped. The old armor goes into
     * his chest and the goal goes on; the enchanted boots and the golden helmet stay in the bag, nothing lies on the ground.
     */
    @GameTest(template = "marathon_cave", batch = "diamond_goal_ends", timeoutTicks = 1200)
    public static void theOldArmorOfTheGoalGoesIntoAChest(GameTestHelper h) {
        List<ItemStack> bag = new java.util.ArrayList<>(List.of(CompanionDiamondGoalTests.supplies(32, 4)));
        ItemStack boots = new ItemStack(Items.IRON_BOOTS);
        boots.enchant(h.getLevel().registryAccess().holderOrThrow(net.minecraft.world.item.enchantment.Enchantments.FEATHER_FALLING), 3);
        bag.addAll(List.of(new ItemStack(Items.IRON_HELMET), new ItemStack(Items.IRON_HELMET), new ItemStack(Items.IRON_LEGGINGS), new ItemStack(Items.IRON_LEGGINGS), boots, new ItemStack(Items.GOLDEN_HELMET),
                new ItemStack(Items.OAK_LOG, 8)));
        var rig = CompanionDiamondGoalTests.rig(h, false, bag.toArray(new ItemStack[0]));
        CompanionEntity c = rig.c();
        c.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
        c.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS));
        c.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.DIAMOND_BOOTS));
        for (int slot = bag.size(); slot < c.getContainerSize(); slot++) c.setItem(slot, new ItemStack(Items.FEATHER, 64));
        // One of the two leggings the player had him bring: it stays with him.
        CompoundTag saved = new CompoundTag(), kinds = new CompoundTag();
        c.addAdditionalSaveData(saved);
        kinds.putInt("minecraft:iron_leggings", 1);
        saved.put("OrderedItems", kinds);
        c.readAdditionalSaveData(saved);
        CompanionDiamondGoalTests.start(h, rig, 1);
        h.succeedWhen(() -> {
            int stored = 0, legs = 0;
            for (BlockPos pos : BlockPos.betweenClosed(c.blockPosition().offset(-10, -4, -10), c.blockPosition().offset(10, 4, 10)))
                if (h.getLevel().getBlockEntity(pos) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity chest) {
                    stored += chest.countItem(Items.IRON_HELMET);
                    legs += chest.countItem(Items.IRON_LEGGINGS);
                }
            h.assertTrue(stored == 2 && legs == 1, "In the chest: " + stored + ", " + legs + " | " + c.getStoredItemsSummary() + " | " + CompanionDiamondGoalTests.report(h, rig));
            h.assertTrue(count(c, Items.IRON_BOOTS) == 1 && count(c, Items.GOLDEN_HELMET) == 1 && count(c, Items.IRON_LEGGINGS) == 1 && lying(h, c, Items.IRON_HELMET) == 0, "Not only the old armor went: " + c.getStoredItemsSummary());
            h.assertTrue(CompanionDiamondGoalTests.state(h, rig) == CompanionAgenda.State.ACTIVE, "The goal stopped: " + CompanionDiamondGoalTests.report(h, rig));
        });
    }

    /**
     * In game 30.12: lapis, wool, redstone and a gate held the last cells, and the dragon goal stopped at «некуда класть кремень». What the goal has no
     * use for goes into a chest; its own iron, the potion, the arrows, the bucket, a named thing, the sand the player had him bring and the food stay, and a chest
     * that is not his is left alone.
     */
    @GameTest(template = "marathon_cave", batch = "diamond_goal_ends", timeoutTicks = 1200)
    public static void whatTheGoalHasNoUseForGoesIntoAChest(GameTestHelper h) {
        List<ItemStack> bag = new java.util.ArrayList<>(List.of(CompanionDiamondGoalTests.supplies(32, 4)));
        ItemStack potion = net.minecraft.world.item.alchemy.PotionContents.createItemStack(Items.POTION, net.minecraft.world.item.alchemy.Potions.FIRE_RESISTANCE);
        bag.addAll(List.of(new ItemStack(Items.LAPIS_LAZULI, 34), new ItemStack(Items.BLACK_WOOL), new ItemStack(Items.REDSTONE, 4), new ItemStack(Items.OAK_FENCE_GATE),
                potion, new ItemStack(Items.OAK_LOG, 8), new ItemStack(Items.ARROW, 40), new ItemStack(Items.WATER_BUCKET), new ItemStack(Items.SAND, 32)));
        ItemStack named = new ItemStack(Items.BLUE_WOOL);
        named.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Шарф"));
        bag.add(named);
        var rig = CompanionDiamondGoalTests.rig(h, false, bag.toArray(new ItemStack[0]));
        CompanionEntity c = rig.c();
        CompoundTag saved = new CompoundTag(), kinds = new CompoundTag();
        c.addAdditionalSaveData(saved);
        kinds.putInt("minecraft:sand", 32);
        saved.put("OrderedItems", kinds);
        c.readAdditionalSaveData(saved);
        BlockPos foreign = c.blockPosition().offset(2, 0, 0);
        h.getLevel().setBlockAndUpdate(foreign, Blocks.CHEST.defaultBlockState());
        ((net.minecraft.world.level.block.entity.ChestBlockEntity) h.getLevel().getBlockEntity(foreign)).setItem(0, new ItemStack(Items.DIAMOND_SWORD));
        for (int slot = bag.size(); slot < c.getContainerSize(); slot++) c.setItem(slot, new ItemStack(Items.BREAD, 64));
        CompanionDiamondGoalTests.start(h, rig, 1);
        h.succeedWhen(() -> {
            int stored = 0;
            for (BlockPos pos : BlockPos.betweenClosed(foreign.offset(-10, -4, -10), foreign.offset(10, 4, 10)))
                if (h.getLevel().getBlockEntity(pos) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity chest)
                    stored += chest.countItem(Items.LAPIS_LAZULI) + chest.countItem(Items.BLACK_WOOL) + chest.countItem(Items.REDSTONE) + chest.countItem(Items.OAK_FENCE_GATE);
            h.assertTrue(stored == 40, "In the chest: " + stored + " | " + c.getStoredItemsSummary() + " | " + CompanionDiamondGoalTests.report(h, rig));
            h.assertTrue(count(c, Items.POTION) == 1 && count(c, Items.BREAD) >= 64 && lying(h, c, Items.LAPIS_LAZULI) == 0 && count(c, Items.ARROW) == 40 && count(c, Items.WATER_BUCKET) == 1
                    && count(c, Items.SAND) == 32 && count(c, Items.BLUE_WOOL) == 1, "Not only the surplus went: " + c.getStoredItemsSummary());
            var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity) h.getLevel().getBlockEntity(foreign);
            for (int slot = 1; slot < chest.getContainerSize(); slot++) h.assertTrue(chest.getItem(slot).isEmpty(), "Put into a chest that is not his: " + chest.getItem(slot));
            h.assertTrue(CompanionDiamondGoalTests.state(h, rig) == CompanionAgenda.State.ACTIVE, "The goal stopped: " + CompanionDiamondGoalTests.report(h, rig));
        });
    }

    /** A full bag, the diamond helmet on him: an iron helmet about to break is thrown out for the bench, a sound one is not. */
    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void onlyARuinedIronHelmetIsThrownOut(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
        ItemStack ruined = new ItemStack(Items.IRON_HELMET);
        ruined.setDamageValue(ruined.getMaxDamage() - 5);
        fill(c, new ItemStack(Items.FEATHER, 64), ruined, new ItemStack(Items.IRON_HELMET), new ItemStack(Items.MUTTON, 7),
                new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.COBBLESTONE), new ItemStack(Items.DARK_OAK_LOG, 53), new ItemStack(Items.COAL, 4));
        h.assertTrue(goal(h, c, "smelt_items", "minecraft:mutton", 1).success(), "Roasting not taken: " + c.getLastTaskResult());
        h.succeedWhen(() -> {
            h.assertTrue(count(c, Items.COOKED_MUTTON) == 1, "Not roasted: " + c.getLastTaskResult() + " | " + c.getStoredItemsSummary());
            h.assertTrue(lying(h, c, Items.IRON_HELMET) == 1 && count(c, Items.IRON_HELMET) == 1 && lying(h, c, Items.FEATHER) == 0, "Thrown: " + c.getStoredItemsSummary());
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
        bones.getPersistentData().putBoolean("aicompanion:spared", true);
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
            h.assertTrue(saved.getCompound("OrderedItems").getInt("minecraft:bone") == 2, "Not saved: " + saved.get("OrderedItems"));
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

    /** Game log of 26.12, 11:36: the flint dig found no cell for gravel or flint with a stack of dirt in the bag. */
    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void theFlintDigThrowsOutRubbleInsteadOfStopping(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        // The shovel in the hand from the start: taken from the bag it would leave the cell the flint needs.
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SHOVEL));
        fill(c, new ItemStack(Items.COAL, 64), new ItemStack(Items.DIRT, 51), new ItemStack(Items.COBBLESTONE, 64));
        for (int x = 11; x <= 13; x++) for (int z = 8; z <= 10; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.GRAVEL);
        h.assertTrue(goal(h, c, "gather_loose", "minecraft:flint", 1).success(), "The flint order was not taken: " + c.getLastTaskResult());
        h.succeedWhen(() -> h.assertTrue(lying(h, c, Items.DIRT) == 51 && count(c, Items.GRAVEL) + count(c, Items.FLINT) > 0,
                "Nothing dug: " + c.getLastTaskResult() + " | " + c.getStoredItemsSummary()));
    }

    /** Same log, 11:41: «некуда класть» on a hunt for a drop, the dirt still in the bag. */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void aHuntForADropThrowsOutRubbleForIt(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        fill(c, new ItemStack(Items.COAL, 64), new ItemStack(Items.DIRT, 64), new ItemStack(Items.COBBLESTONE, 64));
        var spider = h.spawn(EntityType.SPIDER, 12, 1, 8);
        spider.setNoAi(true);
        h.assertTrue(order(h, c, "hunt_drop", "minecraft:string", 1).success(), "The hunt was not taken: " + c.getLastTaskResult());
        h.succeedWhen(() -> h.assertTrue(lying(h, c, Items.DIRT) == 64 && spider.getHealth() < spider.getMaxHealth(),
                "Not hunted: " + c.getLastTaskResult() + " | " + c.getStoredItemsSummary()));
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

    /** «Накопай камня» brings cobblestone: that order says nothing about the deepslate he had, and it is still spare afterwards. */
    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void onlyWhatTheOrderBroughtIsKept(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        fill(c, new ItemStack(Items.COAL, 64), new ItemStack(Items.COBBLED_DEEPSLATE, 64), new ItemStack(Items.COBBLED_DEEPSLATE, 64),
                new ItemStack(Items.COBBLESTONE, 1), new ItemStack(Items.OAK_LOG, 4));
        for (int x = 11; x <= 13; x++) h.setBlock(new BlockPos(x, 1, 8), Blocks.STONE);
        h.assertTrue(order(h, c, "gather_stone", "", 3).success(), "The stone order was not taken: " + c.getLastTaskResult());
        boolean[] crafted = {false};
        h.succeedWhen(() -> {
            h.assertTrue(!c.hasActiveWorkOrder() && count(c, Items.COBBLESTONE) >= 4, "No stone: " + c.getLastTaskResult());
            if (!crafted[0]) {
                crafted[0] = true;
                var bench = order(h, c, "craft_item", "minecraft:crafting_table", 1);
                h.assertTrue(bench.success(), "No bench: " + bench.message());
            }
            h.assertTrue(lying(h, c, Items.COBBLED_DEEPSLATE) == 64, "The deepslate was kept: " + c.getStoredItemsSummary());
        });
    }

    /** Dirt taken up on the way of a stone order: that much is owed, not all the dirt he carries. */
    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void dirtPickedUpOnAStoneOrderDoesNotHoldAllTheDirt(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        fill(c, new ItemStack(Items.COAL, 64), new ItemStack(Items.DIRT, 64), new ItemStack(Items.DIRT, 64), new ItemStack(Items.DIRT, 10),
                new ItemStack(Items.COBBLESTONE, 1), new ItemStack(Items.OAK_LOG, 4));
        for (int x = 11; x <= 13; x++) h.setBlock(new BlockPos(x, 1, 8), Blocks.STONE);
        h.assertTrue(order(h, c, "gather_stone", "", 3).success(), "The stone order was not taken: " + c.getLastTaskResult());
        h.getLevel().addFreshEntity(new ItemEntity(h.getLevel(), c.getX(), c.getY() + .2, c.getZ(), new ItemStack(Items.DIRT, 2), 0, 0, 0));
        boolean[] crafted = {false};
        h.succeedWhen(() -> {
            h.assertTrue(!c.hasActiveWorkOrder() && count(c, Items.COBBLESTONE) >= 4 && count(c, Items.DIRT) >= 140, "No stone or dirt: " + c.getLastTaskResult());
            if (!crafted[0]) {
                crafted[0] = true;
                var bench = order(h, c, "craft_item", "minecraft:crafting_table", 1);
                h.assertTrue(bench.success(), "No bench: " + bench.message());
            }
            h.assertTrue(lying(h, c, Items.DIRT) > 0, "All the dirt was kept: " + c.getStoredItemsSummary());
        });
    }

    /** Brought, given away, gathered again: what was given is owed no longer. */
    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void whatWasGivenAwayIsOwedNoLonger(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        fill(c, new ItemStack(Items.COAL, 64), new ItemStack(Items.BONE), new ItemStack(Items.ROTTEN_FLESH), new ItemStack(Items.OAK_LOG, 4));
        var at = h.absolutePos(new BlockPos(11, 1, 8));
        h.getLevel().addFreshEntity(new ItemEntity(h.getLevel(), at.getX() + .5, at.getY() + .2, at.getZ() + .5, new ItemStack(Items.BONE, 2), 0, 0, 0));
        h.runAtTickTime(20, () -> {
            var named = order(h, c, "pick_up", "minecraft:bone", 64);
            h.assertTrue(named.success(), "Not picked up: " + named.message());
        });
        int[] step = {0};
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 20 && !c.hasActiveWorkOrder(), "Busy: " + c.getLastTaskResult());
            if (step[0] == 0) {
                h.assertTrue(count(c, Items.BONE) == 3, "No bones: " + c.getStoredItemsSummary());
                var given = order(h, c, "give_items", "minecraft:bone", 64);
                h.assertTrue(given.success(), "Not given: " + given.message());
                step[0] = 1;
                h.fail("Giving");
            }
            if (step[0] == 1) {
                h.assertTrue(count(c, Items.BONE) == 0, "Still carried: " + c.getStoredItemsSummary());
                step[0] = 2;
                h.fail("Given");
            }
            if (step[0] == 2) {
                // Gathered again, with no order in between; the bag is full as before.
                for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).isEmpty()) c.setItem(slot, new ItemStack(Items.BONE, 2));
                var bench = order(h, c, "craft_item", "minecraft:crafting_table", 1);
                h.assertTrue(bench.success(), "No bench: " + bench.message());
                step[0] = 3;
            }
            h.assertTrue(count(c, Items.BONE) == 0, "The new bones were kept: " + c.getStoredItemsSummary());
        });
    }

    /** «Возьми всё» from an empty chest brings nothing, so nothing is kept for it. */
    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void anEmptyChestKeepsNothing(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        fill(c, new ItemStack(Items.COAL, 64), new ItemStack(Items.ROTTEN_FLESH, 3), new ItemStack(Items.OAK_LOG, 4));
        h.setBlock(new BlockPos(10, 1, 10), Blocks.CHEST);
        var taken = order(h, c, "take_items", "all", 64);
        h.assertTrue(taken.success(), "The order was not taken: " + taken.message());
        boolean[] crafted = {false};
        h.succeedWhen(() -> {
            h.assertTrue(!c.hasActiveWorkOrder(), "Still taking");
            if (!crafted[0]) {
                crafted[0] = true;
                var bench = goal(h, c, "craft_item", "minecraft:crafting_table", 1);
                h.assertTrue(bench.success(), "No bench: " + bench.message());
            }
            h.assertTrue(count(c, Items.ROTTEN_FLESH) == 0, "The flesh was kept: " + c.getStoredItemsSummary());
        });
    }

    /** What the player put in through the window is kept. */
    @GameTest(template = "large_search", timeoutTicks = 200)
    public static void whatThePlayerGaveIsKeptWhileHeHasIt(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        ServerPlayer owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        fill(c, new ItemStack(Items.COAL, 64), ItemStack.EMPTY, new ItemStack(Items.ROTTEN_FLESH), new ItemStack(Items.OAK_LOG, 8));
        c.startOpen(owner);
        c.setItem(0, new ItemStack(Items.BONE, 2));
        c.stopOpen(owner);
        var first = goal(h, c, "craft_item", "minecraft:crafting_table", 1);
        h.assertTrue(first.success() && count(c, Items.BONE) == 2 && count(c, Items.ROTTEN_FLESH) == 0, "The gift went: " + first.message() + " | " + c.getStoredItemsSummary());
        h.succeed();
    }

    /** A kind saved as marked is kept after a load. */
    @GameTest(template = "large_search", timeoutTicks = 200)
    public static void theMarkIsLoaded(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        fill(c, new ItemStack(Items.COAL, 64), new ItemStack(Items.BONE, 2), new ItemStack(Items.ROTTEN_FLESH), new ItemStack(Items.OAK_LOG, 4));
        CompoundTag saved = new CompoundTag();
        c.addAdditionalSaveData(saved);
        CompoundTag kinds = new CompoundTag();
        kinds.putInt("minecraft:bone", 2);
        saved.put("OrderedItems", kinds);
        c.readAdditionalSaveData(saved);
        var bench = goal(h, c, "craft_item", "minecraft:crafting_table", 1);
        h.assertTrue(bench.success() && count(c, Items.BONE) == 2 && count(c, Items.ROTTEN_FLESH) == 0, "The mark was not read: " + bench.message() + " | " + c.getStoredItemsSummary());
        h.succeed();
    }

    /** What the player throws to him is marked as he takes it up. */
    @GameTest(template = "large_search", timeoutTicks = 400)
    public static void whatThePlayerThrowsToHimIsMarked(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        fill(c, new ItemStack(Items.COAL, 64), new ItemStack(Items.BONE));
        var bone = new ItemEntity(h.getLevel(), c.getX(), c.getY() + .2, c.getZ(), new ItemStack(Items.BONE), 0, 0, 0);
        bone.setThrower(h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId()));
        h.getLevel().addFreshEntity(bone);
        h.succeedWhen(() -> {
            CompoundTag saved = new CompoundTag();
            c.addAdditionalSaveData(saved);
            h.assertTrue(count(c, Items.BONE) == 2 && saved.getCompound("OrderedItems").getInt("minecraft:bone") == 1, "Not marked: " + saved.get("OrderedItems"));
        });
    }

    /** No axe and the pickaxe in hand: a cell is freed for it before the logs. */
    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void woodIsCutWithThePickaxeInHandAndNoAxe(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        fill(c, new ItemStack(Items.COAL, 64), new ItemStack(Items.ROTTEN_FLESH), new ItemStack(Items.BONE));
        for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(11, y, 8), Blocks.OAK_LOG);
        h.assertTrue(goal(h, c, "gather_wood", "", 2).success(), "The wood order was not taken");
        h.succeedWhen(() -> h.assertTrue(count(c, Items.OAK_LOG) >= 2, "No logs: " + c.getLastTaskResult() + " | " + c.getStoredItemsSummary()));
    }

    /** The stone for the pickaxe in hand and no cell: one is freed before it is put back. */
    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void materialInHandDoesNotStopTheCraft(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.COBBLESTONE, 10));
        fill(c, new ItemStack(Items.COAL, 64), new ItemStack(Items.ROTTEN_FLESH), new ItemStack(Items.BONE), new ItemStack(Items.STICK, 8), new ItemStack(Items.COBBLESTONE, 64));
        h.setBlock(new BlockPos(9, 1, 10), Blocks.CRAFTING_TABLE);
        for (int x = 11; x <= 13; x++) h.setBlock(new BlockPos(x, 1, 8), Blocks.STONE);
        h.assertTrue(goal(h, c, "gather_stone", "", 2).success(), "The stone order was not taken: " + c.getLastTaskResult());
        h.succeedWhen(() -> h.assertTrue(count(c, Items.STONE_PICKAXE) == 1 && count(c, Items.COBBLESTONE) >= 72, "No pickaxe: " + c.getLastTaskResult() + " | " + c.getStoredItemsSummary()));
    }

    /** Raw chicken has room, pork has none, and only a pig stands here: the bag is named, not the lack of game. */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void gameThatDoesNotFitIsNotGameThatIsNotThere(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        fill(c, new ItemStack(Items.COAL, 64), new ItemStack(Items.CHICKEN));
        var pig = h.spawn(EntityType.PIG, 11, 1, 8);
        pig.setNoAi(true);
        h.assertTrue(order(h, c, "hunt_animals", "food", 1).success(), "The hunt was not taken");
        h.succeedWhen(() -> h.assertTrue(!c.hasActiveWorkOrder() && c.getLastTaskResult().contains("некуда лечь") && pig.getHealth() == pig.getMaxHealth(),
                "The bag was not said: " + c.getLastTaskResult()));
    }

    /** The diamond goal's hunt for food with no room for the pork: the goal stops at once and names the bag. */
    @GameTest(template = "marathon_cave", batch = "diamond_goal_ends", timeoutTicks = 900)
    public static void theGoalSaysTheBagWhenItsHuntHasNoRoom(GameTestHelper h) {
        List<ItemStack> bag = new java.util.ArrayList<>(List.of(CompanionDiamondGoalTests.supplies(32, 4)));
        bag.removeIf(stack -> stack.is(Items.BREAD));
        bag.add(new ItemStack(Items.CHICKEN));
        var rig = CompanionDiamondGoalTests.rig(h, false, bag.toArray(new ItemStack[0]));
        CompanionEntity c = rig.c();
        for (int slot = bag.size(); slot < c.getContainerSize(); slot++) c.setItem(slot, new ItemStack(Items.FEATHER, 64));
        var pig = h.spawn(EntityType.PIG, CompanionDiamondGoalTests.CENTER + 3, CompanionDiamondGoalTests.GROUND + 1, CompanionDiamondGoalTests.CENTER);
        pig.setNoAi(true);
        CompanionDiamondGoalTests.start(h, rig, 1);
        h.succeedWhen(() -> h.assertTrue(CompanionDiamondGoalTests.state(h, rig) == CompanionAgenda.State.BLOCKED
                        && CompanionDiamondGoalTests.goal(h, rig).reason().contains("сумка полна"),
                "The goal does not name the bag | " + CompanionDiamondGoalTests.report(h, rig)));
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
