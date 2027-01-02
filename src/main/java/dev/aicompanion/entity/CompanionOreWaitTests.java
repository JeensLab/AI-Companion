package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The wait for the last drop is the order's own: the ticks many earlier orders stood waiting never cut the next one's wait. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionOreWaitTests {
    /** What many orders in a row leave in the counter (the wait is bounded by {@link CompanionPickUp#ORDER_TICKS} each). */
    private static final int LEFT_BY_EARLIER_ORDERS = CompanionPickUp.ORDER_TICKS + 17;

    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void everyNewOreOrderStartsItsOwnDropWait(GameTestHelper h) {
        arena(h);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var owner = h.makeMockServerPlayerInLevel();
        owner.teleportTo(companion.getX() - 3, companion.getY(), companion.getZ() - 3);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setSearchRadius(16);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        BlockPos[] ores = {new BlockPos(20, 1, 15), new BlockPos(20, 1, 16), new BlockPos(20, 1, 17)};
        int[] at = {0};
        boolean[] started = {false};
        int[] startWait = {-1};
        long[] id = {0};
        h.onEachTick(() -> {
            if (at[0] >= ores.length || companion.isWorking() || companion.hasPendingLoot()) return;
            if (!started[0]) {
                h.setBlock(ores[at[0]], Blocks.COAL_ORE);
                // The order asks for one new block: the coal of the earlier orders is set aside so each one really digs.
                for (int slot = 0; slot < companion.getContainerSize(); slot++)
                    if (companion.getItem(slot).is(Items.COAL)) companion.setItem(slot, ItemStack.EMPTY);
                // The counter a long session leaves behind: the next order begins with it in the old code.
                companion.work.oreLootWait = LEFT_BY_EARLIER_ORDERS;
                h.assertTrue(companion.startWork("mine_ore", "minecraft:coal_ore", 1).success(), "Ore order not accepted: " + companion.getLastTaskResult());
                startWait[0] = companion.work.oreLootWait;
                id[0] = companion.activeWorkId();
                started[0] = true;
                return;
            }
            h.assertTrue(startWait[0] == 0, "Order " + (at[0] + 1) + " began with the previous orders' wait: " + startWait[0]);
            var result = companion.workResult(id[0]);
            h.assertTrue(result != null && result.success(), "Order " + (at[0] + 1) + " failed: " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.COAL) >= 1, "Order " + (at[0] + 1) + " brought no coal: " + companion.getStoredItemsSummary());
            started[0] = false;
            at[0]++;
        });
        h.succeedWhen(() -> h.assertTrue(at[0] >= ores.length && !companion.hasPendingLoot(), "Only " + at[0] + " of " + ores.length + " orders ran"));
    }

    private static void arena(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        for (int x = 20; x <= 23; x++) for (int z = 10; z <= 22; z++) for (int y = 1; y <= 3; y++)
            h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
    }

    private static int count(CompanionEntity companion, Item item) {
        int count = 0;
        for (int slot = 0; slot < companion.getContainerSize(); slot++) if (companion.getItem(slot).is(item)) count += companion.getItem(slot).getCount();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) if (companion.getItemBySlot(slot).is(item)) count += companion.getItemBySlot(slot).getCount();
        return count;
    }
}
