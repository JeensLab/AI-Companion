package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The food stage of a big goal takes what already lies ready before it hunts (game 26.12: eight portions in his furnace, and he stood). */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionReadyFoodTests {
    private static final int GROUND = 5;

    /** His bag was full when the meat was done: the steaks stay in the furnace, and the goal takes them from there once there is room. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void steaksLeftInHisFurnaceAreTakenBeforeAHunt(GameTestHelper h) {
        ground(h);
        BlockPos at = new BlockPos(18, GROUND + 1, 16);
        h.setBlock(at, Blocks.FURNACE);
        var cow = h.spawn(EntityType.COW, 24, GROUND + 1, 20);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 14, GROUND + 1, 16);
        ServerPlayer p = owner(h, c);
        kit(c, 14);
        // Another meat than the one smelted: the steaks of the furnace must find no stack to join.
        c.setItem(4, new ItemStack(Items.COOKED_PORKCHOP, 14));
        c.setItem(7, new ItemStack(Items.BEEF, 2)); c.setItem(8, new ItemStack(Items.COAL, 1));
        h.assertTrue(CompanionEvents.executeAction(p, "smelt_items", "minecraft:beef", 2).success(), "Smelt not accepted");
        Container oven = (Container) h.getBlockEntity(at);
        int[] step = {0};
        h.onEachTick(() -> {
            if (step[0] == 0 && !oven.getItem(0).isEmpty()) {
                for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).isEmpty()) c.setItem(i, new ItemStack(Items.DIRT, 64));
                step[0] = 1;
            } else if (step[0] == 1 && !c.hasActiveWorkOrder() && oven.getItem(2).getCount() == 2) {
                for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).is(Items.DIRT)) c.setItem(i, ItemStack.EMPTY);
                h.assertTrue(CompanionEvents.executeAction(p, "pursue_goal", "prepare_nether", 1).success(), "Goal not accepted");
                step[0] = 2;
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(step[0] == 2, "The smelt did not leave the steaks in the furnace: " + step[0] + " " + c.getLastTaskResult());
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), p.getUUID());
            h.assertTrue(goal.state() == CompanionAgenda.State.COMPLETED, "Not fed: " + goal.state() + " " + goal.reason() + " | " + c.getLastTaskResult() + " | " + c.getStoredItemsSummary());
            h.assertTrue(cow.isAlive() && oven.getItem(2).isEmpty() && count(c, Items.COOKED_BEEF) == 2, "Cow " + cow.isAlive() + ", furnace " + oven.getItem(2) + ", " + c.getStoredItemsSummary());
        });
    }

    /** Ready food in the chest of the home goes into the bag before any animal is touched. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void foodInTheChestOfTheHomeIsTakenBeforeAHunt(GameTestHelper h) {
        ground(h);
        BlockPos at = new BlockPos(8, GROUND + 1, 8);
        h.setBlock(at, Blocks.CHEST);
        Container chest = (Container) h.getBlockEntity(at);
        chest.setItem(0, new ItemStack(Items.BREAD, 3)); chest.setItem(1, new ItemStack(Items.COOKED_PORKCHOP, 10));
        var cow = h.spawn(EntityType.COW, 24, GROUND + 1, 20);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 14, GROUND + 1, 16);
        ServerPlayer p = owner(h, c);
        h.assertTrue(CompanionEvents.executeAction(p, "set_home", "", 1).success(), "Home not taken");
        kit(c, 8);
        h.assertTrue(CompanionEvents.executeAction(p, "pursue_goal", "prepare_nether", 1).success(), "Goal not accepted");
        h.succeedWhen(() -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), p.getUUID());
            h.assertTrue(goal.state() == CompanionAgenda.State.COMPLETED, "Not fed: " + goal.state() + " " + goal.reason() + " | " + c.getLastTaskResult() + " | " + c.getStoredItemsSummary());
            h.assertTrue(cow.isAlive() && count(c, Items.BREAD) == 3 && count(c, Items.COOKED_PORKCHOP) == 5 && chest.getItem(1).getCount() == 5,
                    "Cow " + cow.isAlive() + ", chest " + chest.getItem(0) + " " + chest.getItem(1) + ", " + c.getStoredItemsSummary());
        });
    }

    /** Everything of «подготовка к Незеру» but the food: that stage is the only one left. */
    static void kit(CompanionEntity c, int steaks) {
        c.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE)); c.setItem(1, new ItemStack(Items.DIAMOND_SWORD));
        c.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET)); c.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        c.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS)); c.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.DIAMOND_BOOTS));
        c.setItem(2, new ItemStack(Items.COBBLESTONE, 64)); c.setItem(3, new ItemStack(Items.FLINT_AND_STEEL)); c.setItem(4, new ItemStack(Items.COOKED_BEEF, steaks));
    }

    static ServerPlayer owner(GameTestHelper h, CompanionEntity c) {
        var p = h.makeMockServerPlayerInLevel();
        p.teleportTo(c.getX() - 3, c.getY(), c.getZ() - 3);
        c.setOwnerId(p.getUUID());
        p.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(p);
        c.setSearchRadius(16); c.setLifestyle(false, false);
        return p;
    }

    private static void ground(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= GROUND + 6; y++) {
            boolean border = x == 0 || x == 31 || z == 0 || z == 31;
            if (y <= GROUND) h.setBlock(new BlockPos(x, y, z), y == 0 || border ? Blocks.BEDROCK : y == GROUND ? Blocks.GRASS_BLOCK : Blocks.DIRT);
            else if (border) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
        }
    }

    static int count(CompanionEntity c, Item item) {
        int n = 0;
        for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).is(item)) n += c.getItem(i).getCount();
        return n;
    }
}
