package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.NetherPortalBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.aicompanion.entity.CompanionFortressTests.finished;
import static dev.aicompanion.entity.CompanionFortressTests.owner;
import static dev.aicompanion.entity.CompanionFortressTests.withPlayer;

/**
 * «Веди к порталу» from a plateau eight blocks over the portal, whose only way down begins farther off than the last steps are counted from
 * (CompanionSites.LAST_STEPS): in game 1.01 he went to and fro over the portal for four minutes, turned back each time he set out for the way down.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionAbovePortalTests {
    private static final int LINE = 64, FLOOR = 9;

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 1800, batch = "above_portal_a")
    public static void fromThePlateauOverItHeGoesRoundAndDown(GameTestHelper h) { down(h, false, false); }

    /** As in the game: his bridge over lava on the plateau was the way he was on when he came near the portal. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 2400, batch = "above_portal_b")
    public static void afterABridgeOnThePlateauToo(GameTestHelper h) { down(h, true, false); }

    /** The player stays behind as he sets out for the way down: he goes down with them only. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 2400, batch = "above_portal_c")
    public static void onTheWayDownHeWaitsForThePlayer(GameTestHelper h) { down(h, false, true); }

    private static void down(GameTestHelper h, boolean lava, boolean behind) {
        for (int x = 20; x <= 112; x++) for (int z = LINE - 12; z <= LINE + 24; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.BEDROCK);
        for (int x = 28; x <= 112; x++) for (int z = LINE - 10; z <= LINE + 11; z++) h.setBlock(new BlockPos(x, FLOOR, z), Blocks.BEDROCK);
        // The way down: steps off the side of the plateau, thirty blocks from the portal.
        for (int step = 1; step < FLOOR - 1; step++) for (int x = 69; x <= 71; x++) h.setBlock(new BlockPos(x, FLOOR - step, LINE + 11 + step), Blocks.BEDROCK);
        if (lava) for (int x = 84; x <= 89; x++) for (int z = LINE - 10; z <= LINE + 11; z++) {
            h.setBlock(new BlockPos(x, FLOOR - 1, z), Blocks.BEDROCK);
            boolean bank = z == LINE - 10 || z == LINE + 11;
            h.setBlock(new BlockPos(x, FLOOR, z), bank ? Blocks.BEDROCK : Blocks.LAVA);
            if (bank) for (int y = 1; y <= 4; y++) h.setBlock(new BlockPos(x, FLOOR + y, z), Blocks.BEDROCK);
        }
        BlockPos portal = new BlockPos(40, 2, LINE);
        for (int w = -1; w <= 2; w++) for (int v = -1; v <= 3; v++) if (w == -1 || w == 2 || v == -1 || v == 3) h.setBlock(portal.offset(0, v, w), Blocks.OBSIDIAN);
        for (int w = 0; w <= 1; w++) for (int v = 0; v <= 2; v++) h.getLevel().setBlock(h.absolutePos(portal.offset(0, v, w)),
                Blocks.NETHER_PORTAL.defaultBlockState().setValue(NetherPortalBlock.AXIS, Direction.Axis.Z), 18);
        CompanionEntity c = withPlayer(h, new BlockPos(100, FLOOR + 1, LINE), new BlockPos(103, FLOOR + 1, LINE));
        c.setSearchRadius(60);
        c.rememberObserved(h.absolutePos(portal));
        c.storeInCompanionInventory(new ItemStack(Items.DIAMOND_PICKAXE));
        c.storeInCompanionInventory(new ItemStack(Items.NETHERRACK, 64));
        var player = owner(h, c);
        player.setInvulnerable(true);
        long[] id = {0}, left = {0};
        h.runAfterDelay(20, () -> { CompanionEvents.executeAction(player, "walk_heading", "portal", 0); id[0] = c.activeWorkId(); });
        h.onEachTick(() -> {
            // Left behind for fifteen seconds once he is near the portal.
            if (behind && left[0] == 0 && id[0] != 0 && c.work.course.sites.far(c.getX(), c.getZ()) < 23.9) left[0] = h.getTick();
            if (left[0] == 0 || h.getTick() - left[0] > 300) { player.teleportTo(c.getX() + 3, c.getY(), c.getZ()); return; }
            BlockPos start = h.absolutePos(new BlockPos(100, FLOOR + 1, LINE));
            player.teleportTo(start.getX() + .5, start.getY(), start.getZ() + .5);
            h.assertTrue(h.relativePos(c.blockPosition()).getY() > FLOOR - 2, "Down without the player at tick " + h.getTick());
        });
        h.succeedWhen(() -> {
            h.assertTrue(id[0] != 0, "Not ordered yet");
            CompanionActionResult result = finished(h, c, id[0]);
            h.assertTrue(!behind || left[0] != 0, "The player was never left behind");
            h.assertTrue(result.success() && result.message().equals(CompanionPortalBuild.LED), result.message());
            h.assertTrue(h.relativePos(c.blockPosition()).getY() <= 4, "Still over it: " + h.relativePos(c.blockPosition()).toShortString());
        });
    }
}
