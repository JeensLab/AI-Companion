package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/**
 * Ticket 188: which cells of the walls go for plugs when the bag has none and the rock is full of holes. He stands shut in stone at (9,3,9) with a
 * stone pickaxe and the stock is ticked as the expedition ticks it, until it gives the tick back. The whole way, with a cave and its plug, is in
 * CompanionMineK15Tests.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionExpeditionStockTests {
    private static final int TIMEOUT = 1200, SETTLE = 20, X = 9, Y = 3, Z = 9;

    private CompanionExpeditionStockTests() { }

    /** A pocket behind either wall. With a block in the bag they stay as before; the same stand is looked at again once the plugs have taken that block. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void cutsBesidePocketsOnlyOnceTheBagIsEmpty(GameTestHelper h) {
        CompanionEntity c = shut(h);
        air(h, X - 2, Y, Z);
        air(h, X + 2, Y, Z);
        c.setItem(1, new ItemStack(Items.COBBLESTONE));
        CompanionExpeditionStock stock = stock(c);
        boolean[] emptied = {false};
        h.onEachTick(() -> {
            if (h.getTick() < SETTLE || stock.tick(h.getLevel(), h.absolutePos(new BlockPos(X, Y, Z)), north(h), List.of())) return;
            if (!emptied[0]) {
                stays(h, X - 1, Y, Z, "a wall with a pocket behind it, with a block still in the bag");
                stays(h, X + 1, Y, Z, "a wall with a pocket behind it, with a block still in the bag");
                c.setItem(1, ItemStack.EMPTY);
                emptied[0] = true;
                return;
            }
            h.assertTrue(CompanionSeal.available(c) >= 4, "Of two walls with one-block pockets behind them he got " + CompanionSeal.available(c) + " blocks");
            h.succeed();
        });
    }

    /**
     * The step north is half dug and a cave lies along its east side. The cell between that cave and the stand goes: the plug of the step shuts its hole too.
     * The one over it stays, or the hole would let a grown mob in. The west wall has the far end of the cave behind it, touching no air of his: it stays shut.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void opensToACaveOnlyWhereHisOwnAirTouchesIt(GameTestHelper h) {
        CompanionEntity c = shut(h);
        List<BlockPos> advance = List.of(new BlockPos(X, Y, Z - 1), new BlockPos(X, Y - 1, Z - 1), new BlockPos(X, Y + 1, Z - 1));
        air(h, X, Y, Z - 1);
        air(h, X, Y + 1, Z - 1);
        for (int x = X + 1; x <= X + 3; x++) for (int z = Z - 3; z <= Z - 1; z++) for (int y = Y; y <= Y + 1; y++) air(h, x, y, z);
        for (int x = X - 2; x <= X; x++) air(h, x, Y, Z - 2);
        air(h, X - 2, Y, Z - 1);
        air(h, X - 2, Y, Z);
        CompanionExpeditionStock stock = stock(c);
        until(h, () -> stock.tick(h.getLevel(), h.absolutePos(new BlockPos(X, Y, Z)), north(h), advance.stream().map(h::absolutePos).toList()), () -> {
            h.assertTrue(h.getBlockState(new BlockPos(X + 1, Y, Z)).isAir() && CompanionSeal.available(c) >= 1, "No stone got from the corner of a cave his step has opened");
            stays(h, X + 1, Y + 1, Z, "the cell over the hole, a door two blocks high into the cave");
            stays(h, X - 1, Y, Z, "the wall before an end of the cave that touches no air of his");
        });
    }

    /** North a wall with water behind it, west one with a pocket that water lies beside, east one with a cave shut off from him, south one with old stairs of his shut off by a plug. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void leavesTheWallsThatHoldBackLiquidsACaveAndHisOldStairs(GameTestHelper h) {
        CompanionEntity c = shut(h);
        CompanionMineSite site = c.mineSite();
        site.start(h.absolutePos(new BlockPos(X, Y, Z)), north(h));
        set(h, X, Y, Z - 2, Blocks.WATER);
        air(h, X - 2, Y, Z);
        // Waterlogged: a source here would run into the pocket before he looks, and the wall would be one with water behind it.
        h.setBlock(new BlockPos(X - 3, Y, Z), Blocks.COPPER_GRATE.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true));
        for (int z = Z - 1; z <= Z + 1; z++) air(h, X + 2, Y, z);
        for (int z = Z + 2; z <= Z + 3; z++) {
            air(h, X, Y, z);
            site.ownAir(h.absolutePos(new BlockPos(X, Y, z)));
        }
        around(h, c, () -> {
            stays(h, X, Y, Z - 1, "a wall with water behind it");
            stays(h, X - 1, Y, Z, "a wall with a pocket behind it that water lies beside");
            stays(h, X + 1, Y, Z, "a wall with a cave behind it that was shut off from him");
            stays(h, X, Y, Z + 1, "a wall with old stairs of his behind it that were shut off from him");
        });
    }

    /** A pocket behind each wall. West is the floor of a stair of his, east his own plug, north stone a player set, south a cell beside a player's planks. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void leavesHisFloorHisPlugAndWhatAPlayerBuilt(GameTestHelper h) {
        CompanionEntity c = shut(h);
        CompanionMineSite site = c.mineSite();
        for (Direction d : Direction.Plane.HORIZONTAL) air(h, X + 2 * d.getStepX(), Y, Z + 2 * d.getStepZ());
        for (int y = Y + 1; y <= Y + 3; y++) air(h, X - 1, y, Z);
        site.start(h.absolutePos(new BlockPos(X - 1, Y + 1, Z)), north(h));
        set(h, X + 1, Y, Z, Blocks.COBBLESTONE);
        site.sealed(h.absolutePos(new BlockPos(X + 1, Y, Z)));
        UUID player = UUID.randomUUID();
        BlockPos theirs = h.absolutePos(new BlockPos(X, Y, Z - 1));
        CompanionPlayerBuilds builds = CompanionPlayerBuilds.get(h.getLevel().getServer());
        builds.record(player, h.getLevel(), theirs, Blocks.STONE.defaultBlockState());
        set(h, X + 1, Y, Z + 1, Blocks.OAK_PLANKS);
        around(h, c, () -> {
            builds.forgetSupport(player, h.getLevel(), theirs);
            stays(h, X - 1, Y, Z, "the floor of his stair");
            h.assertTrue(h.getBlockState(new BlockPos(X + 1, Y, Z)).is(Blocks.COBBLESTONE), "He took his own plug out");
            stays(h, X, Y, Z - 1, "a stone a player set");
            stays(h, X, Y, Z + 1, "a wall beside a player's planks");
        });
    }

    /** All four walls; the head cells over the ones he must leave are whole rock, so a stock that got nothing never looked. */
    private static void around(GameTestHelper h, CompanionEntity c, Runnable check) {
        CompanionExpeditionStock stock = stock(c);
        until(h, () -> stock.tickAround(h.getLevel(), h.absolutePos(new BlockPos(X, Y, Z))), () -> {
            check.run();
            h.assertTrue(CompanionSeal.available(c) >= 1, "SETUP: he took none of the whole cells either, the test proves nothing");
        });
    }

    private static void until(GameTestHelper h, BooleanSupplier working, Runnable check) {
        h.onEachTick(() -> {
            if (h.getTick() < SETTLE || working.getAsBoolean()) return;
            check.run();
            h.succeed();
        });
    }

    private static CompanionExpeditionStock stock(CompanionEntity c) { return new CompanionExpeditionStock(c.work, new CompanionExpeditionDig(c.work)); }

    private static void stays(GameTestHelper h, int x, int y, int z, String what) { h.assertTrue(h.getBlockState(new BlockPos(x, y, z)).is(Blocks.STONE), "He cut " + what); }

    /** Whole stone but for the column he stands in. */
    private static CompanionEntity shut(GameTestHelper h) {
        for (int x = 2; x <= 16; x++) for (int z = 2; z <= 16; z++) for (int y = 0; y <= 9; y++) set(h, x, y, z, y == 0 ? Blocks.BEDROCK : Blocks.STONE);
        for (int y = Y; y <= Y + 2; y++) air(h, X, y, Z);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), X, Y, Z);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        return c;
    }

    private static void air(GameTestHelper h, int x, int y, int z) { set(h, x, y, z, Blocks.AIR); }

    private static void set(GameTestHelper h, int x, int y, int z, Block block) { h.getLevel().setBlock(h.absolutePos(new BlockPos(x, y, z)), block.defaultBlockState(), 2 | 16); }

    /** North of the arena as it stands: a rotated arena turns it. */
    private static Direction north(GameTestHelper h) {
        BlockPos d = h.absolutePos(new BlockPos(0, 0, -1)).subtract(h.absolutePos(BlockPos.ZERO));
        return Direction.getNearest(d.getX(), 0, d.getZ());
    }
}
