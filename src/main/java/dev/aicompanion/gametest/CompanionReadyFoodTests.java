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
        CompanionEntity c = cook(h);
        var cow = h.spawn(EntityType.COW, 24, GROUND + 1, 20);
        var p = owner(h, c);
        boolean[] asked = {false};
        leftover(h, c, p, player -> {
            clear(c);
            h.assertTrue(CompanionEvents.executeAction(player, "pursue_goal", "prepare_nether", 1).success(), "Goal not accepted");
            asked[0] = true;
        });
        h.succeedWhen(() -> {
            h.assertTrue(asked[0], "The smelt did not leave the steaks in the furnace: " + c.getLastTaskResult());
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), p.getUUID());
            h.assertTrue(goal.state() == CompanionAgenda.State.COMPLETED, "Not fed: " + goal.state() + " " + goal.reason() + " | " + c.getLastTaskResult() + " | " + c.getStoredItemsSummary());
            h.assertTrue(cow.isAlive() && oven(h).getItem(2).isEmpty() && count(c, Items.COOKED_BEEF) == 2, "Cow " + cow.isAlive() + ", furnace " + oven(h).getItem(2) + ", " + c.getStoredItemsSummary());
        });
    }

    /** «Забери стейки из печи»: a leftover of his holds nothing back from the player's own order. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void aLeftoverIsTakenFromTheFurnaceOnOrder(GameTestHelper h) {
        CompanionEntity c = cook(h);
        boolean[] asked = {false};
        leftover(h, c, owner(h, c), p -> {
            clear(c);
            var order = c.startWork("take_items", "minecraft:cooked_beef", 2, "minecraft:furnace");
            h.assertTrue(order.success(), "Take order refused: " + order.message());
            asked[0] = true;
        });
        // Judged as the order ends: later he would fetch his own batch by himself.
        h.onEachTick(() -> {
            if (!asked[0] || c.hasActiveWorkOrder()) return;
            System.out.println("R278DBG take " + count(c, Items.COOKED_BEEF) + " | " + c.getLastTaskResult() + " | " + oven(h).getItem(2) + h.getTick());
            h.assertTrue(count(c, Items.COOKED_BEEF) == 2, "Not taken: " + c.getLastTaskResult());
            h.succeed();
        });
    }

    /** The player put five steaks of his own on top of the two left there: the goal takes the two. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void onlyWhatWasLeftIsTakenFromTheFurnace(GameTestHelper h) {
        CompanionEntity c = cook(h);
        boolean[] asked = {false};
        var p = owner(h, c);
        leftover(h, c, p, player -> {
            oven(h).getItem(2).grow(5);
            clear(c);
            h.assertTrue(CompanionEvents.executeAction(player, "pursue_goal", "prepare_nether", 1).success(), "Goal not accepted");
            asked[0] = true;
        });
        h.succeedWhen(() -> {
            h.assertTrue(asked[0], "No leftover yet");
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), p.getUUID());
            h.assertTrue(goal.state() == CompanionAgenda.State.COMPLETED, "Not fed: " + goal.state() + " " + goal.reason() + " | " + c.getLastTaskResult());
            h.assertTrue(count(c, Items.COOKED_BEEF) == 2 && oven(h).getItem(2).getCount() == 5, "In the bag " + count(c, Items.COOKED_BEEF) + ", in the furnace " + oven(h).getItem(2));
        });
    }

    /** «Продолжай» with a full bag does not send him to a leftover he cannot take. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void aFullBagIsNotSentForTheLeftover(GameTestHelper h) {
        CompanionEntity c = cook(h);
        boolean[] asked = {false};
        leftover(h, c, owner(h, c), p -> {
            var answer = CompanionEvents.executeAction(p, "collect_smelt", "", 1);
            h.assertTrue(!answer.success() && !c.hasActiveWorkOrder(), "He set off with a full bag: " + answer.message());
            asked[0] = true;
        });
        h.succeedWhen(() -> h.assertTrue(asked[0], "No leftover yet"));
    }

    private static final BlockPos OVEN = new BlockPos(18, GROUND + 1, 16);

    private static Container oven(GameTestHelper h) { return (Container) h.getBlockEntity(OVEN); }

    private static CompanionEntity cook(GameTestHelper h) {
        ground(h);
        h.setBlock(OVEN, Blocks.FURNACE);
        return h.spawn(AICompanionMod.COMPANION.get(), 14, GROUND + 1, 16);
    }

    private static void clear(CompanionEntity c) {
        for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).is(Items.DIRT)) c.setItem(i, ItemStack.EMPTY);
    }

    /** His smelt of two beef with no room for the steaks: {@code then} runs once, when they lie left in the furnace and the bag is still full. */
    private static void leftover(GameTestHelper h, CompanionEntity c, ServerPlayer p, java.util.function.Consumer<ServerPlayer> then) {
        kit(c, 14);
        // Another meat than the one smelted: the steaks of the furnace must find no stack to join.
        c.setItem(4, new ItemStack(Items.COOKED_PORKCHOP, 14));
        c.setItem(7, new ItemStack(Items.BEEF, 2)); c.setItem(8, new ItemStack(Items.COAL, 1));
        h.assertTrue(CompanionEvents.executeAction(p, "smelt_items", "minecraft:beef", 2).success(), "Smelt not accepted");
        int[] step = {0};
        h.onEachTick(() -> {
            if (step[0] == 0 && !oven(h).getItem(0).isEmpty()) {
                for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).isEmpty()) c.setItem(i, new ItemStack(Items.DIRT, 64));
                step[0] = 1;
            } else if (step[0] == 1 && !c.hasActiveWorkOrder() && oven(h).getItem(2).getCount() == 2) {
                step[0] = 2;
                then.accept(p);
            }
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
