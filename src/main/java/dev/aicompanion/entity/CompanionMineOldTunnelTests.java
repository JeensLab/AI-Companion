package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** A retreat from a tunnel of his that is not the last one of the record goes up his stairs, as from the last one. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMineOldTunnelTests {
    private static final int WIDTH = 32, DEPTH = 12, HEIGHT = 12, FOOT = 14, STEPS = 6, EARLIER = 14, LONG = 12, MOVED = 10;

    private CompanionMineOldTunnelTests() { }

    /** Walking back from the earlier tunnel to begin the next one: the next is already in the record, with nothing dug yet. */
    @GameTest(template = "marathon_cave", timeoutTicks = 600)
    public static void retreatsOutOfAnEarlierTunnel(GameTestHelper h) {
        CompanionMineSite mine = new CompanionMineSite();
        BlockPos foot = stairs(h, mine);
        tunnel(h, mine, foot, Direction.EAST, EARLIER);
        mine.openTunnel(Direction.WEST);
        retreat(h, mine, foot.east(EARLIER));
    }

    /** The base of the tunnels moved on along the long one: the other one stays behind, off the stand that was the foot. */
    @GameTest(template = "marathon_cave", timeoutTicks = 600)
    public static void retreatsOutOfATunnelLeftAtTheOldBase(GameTestHelper h) {
        CompanionMineSite mine = new CompanionMineSite();
        BlockPos foot = stairs(h, mine);
        tunnel(h, mine, foot, Direction.EAST, EARLIER);
        tunnel(h, mine, foot, Direction.WEST, LONG);
        h.assertTrue(mine.rebase(MOVED, Direction.WEST), "The base did not move");
        retreat(h, mine, foot.east(EARLIER));
    }

    /** Solid rock with a staircase down to the south; returns its foot. The record holds the stands from the entrance to the foot. */
    private static BlockPos stairs(GameTestHelper h, CompanionMineSite mine) {
        for (int x = 0; x < WIDTH; x++) for (int z = 0; z < DEPTH; z++) for (int y = 0; y < HEIGHT; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        for (int step = 0; step <= STEPS; step++) for (int up = 0; up < 3; up++) h.setBlock(new BlockPos(FOOT, 1 + STEPS - step + up, 2 + step), Blocks.AIR);
        mine.start(h.absolutePos(new BlockPos(FOOT, 1 + STEPS, 2)), Direction.SOUTH);
        for (int step = 1; step <= STEPS; step++) mine.reached(h.absolutePos(new BlockPos(FOOT, 1 + STEPS - step, 2 + step)));
        return mine.foot();
    }

    private static void tunnel(GameTestHelper h, CompanionMineSite mine, BlockPos foot, Direction direction, int length) {
        mine.openTunnel(direction);
        for (int k = 1; k <= length; k++) {
            BlockPos cell = foot.relative(direction, k);
            h.getLevel().setBlock(cell, Blocks.AIR.defaultBlockState(), 2 | 16);
            h.getLevel().setBlock(cell.above(), Blocks.AIR.defaultBlockState(), 2 | 16);
            mine.extendTunnel();
        }
    }

    private static void retreat(GameTestHelper h, CompanionMineSite mine, BlockPos here) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), FOOT, 1, 2 + STEPS);
        c.setFollowing(false);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 8));
        // His record is the one the scene built.
        var tag = new net.minecraft.nbt.CompoundTag();
        mine.save(tag);
        c.work.mine.load(tag);
        c.teleportTo(here.getX() + .5, here.getY(), here.getZ() + .5);
        boolean[] begun = {false};
        h.onEachTick(() -> {
            if (!begun[0]) {
                if (!c.onGround()) return;
                c.work.expedition.retreat.begin("проверка", false);
                begun[0] = true;
            }
            c.work.expedition.retreat.tick(h.getLevel());
            if (c.work.expedition.retreat.leaving()) return;
            h.assertTrue(c.blockPosition().distSqr(c.work.mine.entrance()) <= 2,
                    "Stopped at " + c.blockPosition() + ", the entrance is " + c.work.mine.entrance() + ": " + c.work.expedition.retreat.text());
            h.succeed();
        });
    }
}
