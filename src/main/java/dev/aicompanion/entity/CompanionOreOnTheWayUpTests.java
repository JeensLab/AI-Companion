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

/**
 * An ore in the way of the stairs up and no cell for it (game 31.12, y -1: «Подняться не вышло: сумка полна, камень класть некуда»): a full bag
 * ends no climb. A pocket in rock, six under the turf.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionOreOnTheWayUpTests {
    private static final int GROUND = 12, FEET = GROUND - 6, AT = 16;

    /** Ore on every side and overhead: he cuts through it and leaves what it drops. */
    @GameTest(template = "tall_tree", batch = "ore_on_the_way_up", timeoutTicks = 2400)
    public static void shutInByOreWithAFullBagHeCutsThrough(GameTestHelper h) {
        CompanionEntity c = pocket(h, true);
        climb(h, c, () -> h.assertTrue(count(c, Items.IRON_INGOT) == 64 * (c.getContainerSize() - 1), "Something of use was let go of: " + c.getStoredItemsSummary()));
    }

    /** Ore only on the side of his goal: he goes round and the ore stays for another day. */
    @GameTest(template = "tall_tree", batch = "ore_on_the_way_up", timeoutTicks = 2400)
    public static void anOreOnOneSideIsGoneRound(GameTestHelper h) {
        CompanionEntity c = pocket(h, false);
        BlockPos ore = new BlockPos(AT + 1, FEET + 1, AT);
        h.setBlock(ore, Blocks.COAL_ORE);
        climb(h, c, () -> h.assertBlockPresent(Blocks.COAL_ORE, ore));
    }

    /** Clay from a lake bed is of no use to him: it goes, and the ore is taken along. */
    @GameTest(template = "tall_tree", batch = "ore_on_the_way_up", timeoutTicks = 2400)
    public static void clayMakesRoomForTheOre(GameTestHelper h) {
        CompanionEntity c = pocket(h, true);
        c.setItem(3, new ItemStack(Items.CLAY_BALL, 32));
        climb(h, c, () -> h.assertTrue(count(c, Items.CLAY_BALL) == 0 && count(c, Items.COAL) > 0, "Clay kept or no coal: " + c.getStoredItemsSummary()));
    }

    private static CompanionEntity pocket(GameTestHelper h, boolean ore) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= GROUND + 6; y++)
            h.setBlock(new BlockPos(x, y, z), y == 0 || x == 0 || z == 0 || x == 31 || z == 31 ? Blocks.BEDROCK : y <= GROUND ? Blocks.STONE : Blocks.AIR);
        if (ore) for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(AT - 1, FEET, AT - 1), new BlockPos(AT + 1, FEET + 2, AT + 1))) h.setBlock(pos, Blocks.COAL_ORE);
        h.setBlock(new BlockPos(AT, FEET, AT), Blocks.AIR);
        h.setBlock(new BlockPos(AT, FEET + 1, AT), Blocks.AIR);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), AT, FEET, AT);
        c.setFollowing(false);
        for (int slot = 0; slot < c.getContainerSize(); slot++) c.setItem(slot, new ItemStack(Items.IRON_INGOT, 64));
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_PICKAXE));
        return c;
    }

    private static void climb(GameTestHelper h, CompanionEntity c, Runnable check) {
        var stairs = new CompanionExpeditionStairsUp(c.work, new CompanionExpeditionDig(c.work), false, null);
        stairs.begin(h.absolutePos(new BlockPos(AT + 10, GROUND + 1, AT)));
        boolean[] up = {false};
        h.onEachTick(() -> {
            if (up[0]) return;
            var result = stairs.tick(h.getLevel());
            h.assertTrue(result == CompanionExpeditionStairsUp.Result.WORKING || result == CompanionExpeditionStairsUp.Result.ARRIVED, "The climb ended: " + result + " «" + stairs.why() + "»");
            up[0] = result == CompanionExpeditionStairsUp.Result.ARRIVED;
        });
        h.succeedWhen(() -> {
            h.assertTrue(up[0], "Not up yet, at " + c.blockPosition().subtract(h.absolutePos(BlockPos.ZERO)).toShortString() + ", steps " + stairs.steps());
            check.run();
        });
    }

    private static int count(CompanionEntity c, Item item) {
        int count = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) count += c.getItem(slot).getCount();
        return count;
    }
}
