package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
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
    private static String woodWith(GameTestHelper h, CompanionEntity oleg, List<ItemStack> bag) {
        for (int slot = 0; slot < oleg.getContainerSize() - 2; slot++) oleg.setItem(slot, slot < bag.size() ? bag.get(slot).copy() : ItemStack.EMPTY);
        var materials = new CompanionHouseMaterials(oleg);
        materials.chooseWoods(h.getLevel(), CompanionTemplates.load(h.getLevel(), CompanionVillageBuildings.find(LOG_HOUSE), Rotation.NONE).cells());
        return materials.save().contains("oak") ? materials.save().getString("oak") : "oak";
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
        tree(h, 24, 14, "oak", 5);
        h.assertTrue(woodWith(h, oleg, List.of()).equals("spruce"), "One small oak decided the wood of the house");
        h.succeed();
    }

    /** The same ordered: with three oak planks in the bag he goes for the spruces round him instead of ending the order for want of oak. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void withThreeOakPlanksInTheBagHeCutsTheSprucesForTheHouse(GameTestHelper h) {
        CompanionEntity oleg = arena(h);
        spruces(h);
        oleg.setItem(0, new ItemStack(Items.OAK_PLANKS, 3)); oleg.setItem(1, new ItemStack(Items.IRON_AXE));
        h.assertTrue(oleg.startWork("build_house", LOG_HOUSE, 1).success(), "Order rejected");
        h.succeedWhen(() -> h.assertTrue(oleg.work.items.countCarried(Items.SPRUCE_LOG) > 0, "No spruce cut: " + oleg.getLastTaskResult()));
    }
}
