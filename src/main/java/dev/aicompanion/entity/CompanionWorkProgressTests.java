package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Advance only the work clock so navigation and the server tick cannot move the timeout boundary. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionWorkProgressTests {
    @GameTest(template = "tall_tree")
    public static void inventoryCountersAndTwoBlocksEachRestartTheStallClock(GameTestHelper h) {
        CompanionEntity c = start(h);
        untilLastTick(h, c);
        c.setItem(0, new ItemStack(Items.COBBLESTONE));
        untilLastTick(h, c);
        c.work.gathered++;
        untilLastTick(h, c);
        c.setPos(c.position().add(2, 0, 0));
        untilLastTick(h, c);
        c.setPos(c.position().add(1, 0, 0));
        expectBlocked(h, c);
        h.assertTrue(c.getItem(0).is(Items.COBBLESTONE), "The timeout lost the stone");
        h.succeed();
    }

    @GameTest(template = "tall_tree")
    public static void bothHandsAndTheLastSlotCountAsProgress(GameTestHelper h) {
        CompanionEntity c = start(h);
        untilLastTick(h, c);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        untilLastTick(h, c);
        c.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.TORCH));
        untilLastTick(h, c);
        int last = c.getContainerSize() - 1;
        c.setItem(last, new ItemStack(Items.DIRT));
        untilLastTick(h, c);
        c.getItem(last).grow(1);
        untilLastTick(h, c);
        expectBlocked(h, c);
        h.succeed();
    }

    @GameTest(template = "tall_tree")
    public static void aRepeatedStatusCannotKeepTheSameOrderAlive(GameTestHelper h) {
        CompanionEntity c = start(h);
        c.workStatus("Ищу камень.");
        untilLastTick(h, c);
        c.workStatus("Проверяю подход.");
        untilLastTick(h, c);
        c.workStatus("Ищу камень.");
        expectBlocked(h, c);
        h.succeed();
    }

    @GameTest(template = "tall_tree")
    public static void aNewOrderGetsItsOwnTimeAndStatusHistory(GameTestHelper h) {
        CompanionEntity c = start(h);
        long first = c.activeWorkId();
        c.workStatus("Ищу камень.");
        untilLastTick(h, c);
        c.stopGatheringForPlayer();
        h.assertTrue(c.startWork("gather_stone", "", 1).success() && c.activeWorkId() != first, "No new order");
        c.workStatus("Проверяю подход.");
        untilLastTick(h, c);
        c.workStatus("Ищу камень.");
        untilLastTick(h, c);
        expectBlocked(h, c);
        h.succeed();
    }

    private static CompanionEntity start(GameTestHelper h) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 16, 6, 16);
        c.setNoAi(true);
        c.setOwnerId(h.makeMockServerPlayerInLevel().getUUID());
        h.assertTrue(c.startWork("gather_stone", "", 1).success(), "No stone order");
        return c;
    }

    private static void untilLastTick(GameTestHelper h, CompanionEntity c) {
        // The first observation is progress. The next 1,799 unchanged ticks must not end the order.
        for (int i = 0; i < CompanionWork.STALL_TICKS; i++) {
            if (c.work.stalled()) h.fail("Premature stall on observation " + (i + 1));
        }
    }

    private static void expectBlocked(GameTestHelper h, CompanionEntity c) {
        long id = c.activeWorkId();
        h.assertTrue(c.work.stalled(), "An idle order exceeded the stall limit");
        CompanionActionResult result = c.workResult(id);
        h.assertTrue(result != null && result.status() == CompanionActionResult.Status.BLOCKED, "Wrong result: " + result);
    }
}
