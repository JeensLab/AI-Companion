package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** In game 30.12, under a Nether fortress: he came up twenty blocks on a column of his own and stood there, eight blocks of air from the player. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionSpanTests {
    private static final int FLOOR = 20, DEEP = 8;

    private CompanionSpanTests() { }

    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void fromTheTopOfHisColumnHeLaysABridgeToThePlayer(GameTestHelper h) {
        CompanionEntity c = column(h, true);
        h.succeedWhen(() -> {
            h.assertTrue(c.distanceToSqr(owner(h, c)) <= 16 && c.getY() > h.absolutePos(new BlockPos(0, FLOOR - 1, 0)).getY(), "Not with the player: " + at(h, c) + " | " + c.getLastTaskResult());
            h.assertTrue(c.getHealth() == c.getMaxHealth() && count(c) < 64 && count(c) >= 64 - 10, "Hurt, or not a bridge of a few blocks: " + c.getHealth() + ", " + count(c));
        });
    }

    /** From right under the ledge the player stands on: aside, up his own column, then over to him. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void fromTheFloorBelowHeClimbsAndCrosses(GameTestHelper h) {
        CompanionEntity c = column(h, true);
        BlockPos below = h.absolutePos(new BlockPos(18, FLOOR - DEEP, 15));
        c.moveTo(below.getX() + .5, below.getY(), below.getZ() + .5, 0, 0);
        h.succeedWhen(() -> h.assertTrue(c.distanceToSqr(owner(h, c)) <= 16 && c.getY() > h.absolutePos(new BlockPos(0, FLOOR - 1, 0)).getY() && c.getHealth() == c.getMaxHealth(),
                "Not with the player: " + at(h, c) + ", health " + c.getHealth() + " | " + c.getLastTaskResult()));
    }

    /** The switch of the ways he builds is off, or the player hangs in the air: no block of his is laid. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void switchedOffHeLaysNone(GameTestHelper h) {
        CompanionEntity c = column(h, true);
        c.setBuildWay(false);
        stays(h, c);
    }

    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void toAPlayerInTheAirHeLaysNone(GameTestHelper h) { stays(h, column(h, false)); }

    private static void stays(GameTestHelper h, CompanionEntity c) {
        h.runAtTickTime(500, () -> h.succeedIf(() -> h.assertTrue(count(c) == 64 && c.getHealth() == c.getMaxHealth(), "Laid all the same: " + count(c) + " left, at " + at(h, c))));
    }

    /** A column of stone he stands on, eight blocks over the floor, and the player's ledge as high, eight cells away. */
    private static CompanionEntity column(GameTestHelper h, boolean ledge) {
        for (BlockPos pos : BlockPos.betweenClosed(0, 0, 0, 31, FLOOR + 10, 31)) {
            boolean wall = pos.getX() % 31 == 0 || pos.getZ() % 31 == 0;
            h.setBlock(pos, pos.getY() < FLOOR - DEEP + (wall ? 4 : 0) ? Blocks.BEDROCK : Blocks.AIR);
        }
        for (int y = FLOOR - DEEP; y < FLOOR; y++) h.setBlock(new BlockPos(8, y, 15), Blocks.OBSIDIAN);
        if (ledge) for (int x = 17; x <= 20; x++) for (int z = 13; z <= 17; z++) h.setBlock(new BlockPos(x, FLOOR - 1, z), Blocks.NETHER_BRICKS);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 8, FLOOR, 15);
        var owner = h.makeMockServerPlayerInLevel();
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        BlockPos stand = h.absolutePos(new BlockPos(18, FLOOR, 15));
        owner.setNoGravity(!ledge);
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        owner.setOnGround(ledge);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        c.setFollowing(true);
        return c;
    }

    private static ServerPlayer owner(GameTestHelper h, CompanionEntity c) { return (ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId()); }

    private static String at(GameTestHelper h, CompanionEntity c) { return c.blockPosition().subtract(h.absolutePos(BlockPos.ZERO)).toShortString(); }

    private static int count(CompanionEntity c) {
        int count = c.getMainHandItem().is(Items.COBBLESTONE) ? c.getMainHandItem().getCount() : 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.COBBLESTONE)) count += c.getItem(slot).getCount();
        return count;
    }
}
