package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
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

    /** The bag of the game log of 26.12: the diamond pickaxe has no cell for its bench, one stack of rubble goes. */
    @GameTest(template = "large_search", timeoutTicks = 400)
    public static void aFullBagOfJunkStillMakesTheDiamondPickaxe(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        junkBag(c, new ItemStack(Items.DIAMOND, 3), new ItemStack(Items.STICK, 4), new ItemStack(Items.OAK_PLANKS, 8));
        var result = order(h, c, "craft_item", "minecraft:diamond_pickaxe", 1);
        h.assertTrue(result.success(), "The pickaxe was refused: " + result.message());
        h.runAtTickTime(200, () -> {
            h.assertTrue(count(c, Items.DIAMOND_PICKAXE) == 1, "No diamond pickaxe: " + c.getStoredItemsSummary());
            h.assertTrue(count(c, Items.DIRT) == 0 && lying(h, c, Items.DIRT) == 17, "The dirt was not left on the ground: " + c.getStoredItemsSummary());
            h.assertTrue(count(c, Items.STONE_PICKAXE) == 6 && count(c, Items.ROTTEN_FLESH) == 7 && count(c, Items.BONE) == 3
                    && count(c, Items.WOODEN_AXE) == 1 && count(c, Items.RAW_IRON) == 2, "More than one cell was taken: " + c.getStoredItemsSummary());
            h.succeed();
        });
    }

    /** Ore, ingots, food, seals, what is named or enchanted, a tool with no better one: nothing goes, the refusal is the old one. */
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
                new ItemStack(Items.ENDER_PEARL, 2), new ItemStack(Items.BLAZE_ROD, 2), new ItemStack(Items.OBSIDIAN, 4)};
        for (int slot = 0; slot < c.getContainerSize(); slot++)
            c.setItem(slot, slot < kept.length ? kept[slot] : new ItemStack(Items.STONE_PICKAXE));
        // Six of the pickaxes are the mine's stock: no more than that in the bag.
        for (int slot = kept.length + 6; slot < c.getContainerSize(); slot++) c.setItem(slot, new ItemStack(Items.COAL, 64));
        var result = order(h, c, "craft_item", "minecraft:diamond_pickaxe", 1);
        h.assertTrue(!result.success() && result.message().contains("свободная ячейка"), "Not the old refusal: " + result.message());
        h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class, around(c)).isEmpty(), "Something was thrown out: " + c.getStoredItemsSummary());
        h.succeed();
    }

    /** The meat of the hunt goes into a freed cell and is roasted; what was thrown out stays on the ground. */
    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void aHuntWithAFullBagBringsTheMeatAndRoastsIt(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        junkBag(c, new ItemStack(Items.COAL, 8), new ItemStack(Items.STICK, 4), new ItemStack(Items.OAK_PLANKS, 8));
        h.setBlock(new BlockPos(10, 1, 10), Blocks.FURNACE);
        var chicken = h.spawn(EntityType.CHICKEN, 12, 1, 8);
        chicken.setNoAi(true);
        h.assertTrue(order(h, c, "hunt_animals", "chicken", 1).success(), "The hunt was not taken");
        boolean[] roasting = {false};
        h.succeedWhen(() -> {
            if (!roasting[0]) {
                h.assertTrue(!c.hasActiveWorkOrder() && count(c, Items.CHICKEN) >= 1, "No raw chicken in the bag: " + c.getLastTaskResult());
                h.assertTrue(order(h, c, "smelt_items", "minecraft:chicken", 1).success(), "The roasting was not taken");
                roasting[0] = true;
            }
            h.assertTrue(count(c, Items.COOKED_CHICKEN) >= 1, "Not roasted: " + c.getLastTaskResult());
            h.assertTrue(count(c, Items.DIRT) == 0 && lying(h, c, Items.DIRT) == 17, "The dirt was not left on the ground: " + c.getStoredItemsSummary());
        });
    }

    /** Nothing to throw out: the animal is not struck, and he says the bag is why. */
    @GameTest(template = "large_search", timeoutTicks = 300)
    public static void aBagWithNoRoomForMeatLeavesTheAnimalAlone(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        for (int slot = 0; slot < c.getContainerSize(); slot++) c.setItem(slot, new ItemStack(Items.COAL, 64));
        var chicken = h.spawn(EntityType.CHICKEN, 12, 1, 8);
        chicken.setNoAi(true);
        h.assertTrue(order(h, c, "hunt_animals", "chicken", 1).success(), "The hunt was not taken");
        h.runAtTickTime(150, () -> {
            h.assertTrue(chicken.isAlive() && chicken.getHealth() == chicken.getMaxHealth(), "He struck it with no room for the meat");
            h.assertTrue(!c.hasActiveWorkOrder() && c.getLastTaskResult().contains("мясу некуда"), "The bag was not said: " + c.getLastTaskResult());
            h.succeed();
        });
    }

    /** The stone for pickaxes: a cell is freed before the block is broken, and the thrown stack is not taken back. */
    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void stoneIsDugWithAFullBag(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        junkBag(c);
        for (int x = 11; x <= 13; x++) h.setBlock(new BlockPos(x, 1, 8), Blocks.STONE);
        h.assertTrue(order(h, c, "gather_stone", "", 3).success(), "The stone order was not taken");
        h.succeedWhen(() -> {
            h.assertTrue(!c.hasActiveWorkOrder() && count(c, Items.COBBLESTONE) >= 3, "No stone: " + c.getLastTaskResult() + " | " + c.getStoredItemsSummary());
            h.assertTrue(count(c, Items.DIRT) == 0 && lying(h, c, Items.DIRT) == 17, "The dirt was not left on the ground: " + c.getStoredItemsSummary());
        });
    }

    /** The logs of a goal the same way. */
    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void woodIsCutWithAFullBag(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
        junkBag(c);
        for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(12, y, 8), Blocks.OAK_LOG);
        h.assertTrue(order(h, c, "gather_wood", "", 2).success(), "The wood order was not taken");
        h.succeedWhen(() -> h.assertTrue(count(c, Items.OAK_LOG) >= 2, "No logs: " + c.getLastTaskResult() + " | " + c.getStoredItemsSummary()));
    }

    /** All 27 cells: the junk of the game log, {@code extra}, and cobbled deepslate for the rest (the mine's seals). */
    private static void junkBag(CompanionEntity c, ItemStack... extra) {
        ItemStack[] log = {new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.STONE_PICKAXE),
                new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.STONE_PICKAXE),
                new ItemStack(Items.WOODEN_AXE), new ItemStack(Items.WOODEN_PICKAXE), new ItemStack(Items.WOODEN_SHOVEL),
                new ItemStack(Items.STONE_AXE), new ItemStack(Items.STONE_SHOVEL), new ItemStack(Items.DIRT, 17),
                new ItemStack(Items.FEATHER, 4), new ItemStack(Items.GUNPOWDER, 2), new ItemStack(Items.BONE, 3), new ItemStack(Items.STRING, 2),
                new ItemStack(Items.ARMADILLO_SCUTE), new ItemStack(Items.WHITE_WOOL), new ItemStack(Items.ROTTEN_FLESH, 7), new ItemStack(Items.RAW_IRON, 2)};
        int slot = 0;
        for (ItemStack stack : extra) c.setItem(slot++, stack);
        for (ItemStack stack : log) c.setItem(slot++, stack);
        while (slot < c.getContainerSize()) c.setItem(slot++, new ItemStack(Items.COBBLED_DEEPSLATE, 64));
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
