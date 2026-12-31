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

/** «Веди к порталу» on the real ground of game 31.12 (the Nether, x -30..16, y 33..82, z -28..24, cut out of the save, a bedrock shell round it): the portal is at -13 75 1. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPortalTerrainTests {
    private static final BlockPos CORNER = new BlockPos(-30, 32, -28), PORTAL = at(-13, 75, 1);

    private static BlockPos at(int x, int y, int z) { return new BlockPos(x, y, z).subtract(CORNER); }

    /** Where he gave up in the game: thirty-five blocks below it. */
    @GameTest(template = "portal_nether", skyAccess = true, timeoutTicks = 7000, batch = "portal_ground_a")
    public static void underThePortal(GameTestHelper h) { led(h, at(-10, 40, -1), false); }

    @GameTest(template = "portal_nether", skyAccess = true, timeoutTicks = 7000, batch = "portal_ground_b")
    public static void fromTheSouth(GameTestHelper h) { led(h, at(-15, 39, 17), false); }

    @GameTest(template = "portal_nether", skyAccess = true, timeoutTicks = 7000, batch = "portal_ground_c")
    public static void underThePortalWithThePlayerOnHim(GameTestHelper h) { led(h, at(-10, 40, -1), true); }

    /** Where he went to and fro for a minute, up and down by parts of a way. */
    @GameTest(template = "portal_nether", skyAccess = true, timeoutTicks = 7000, batch = "portal_ground_d")
    public static void fromTheEast(GameTestHelper h) { led(h, at(3, 58, 14), false); }

    /** Where the steps cut straight on had brought him. */
    @GameTest(template = "portal_nether", skyAccess = true, timeoutTicks = 7000, batch = "portal_ground_f")
    public static void fromTheNorth(GameTestHelper h) { led(h, at(-15, 58, -21), false); }

    @GameTest(template = "portal_nether", skyAccess = true, timeoutTicks = 7000, batch = "portal_ground_g")
    public static void fromTheWest(GameTestHelper h) { led(h, at(-26, 61, 9), false); }

    @GameTest(template = "portal_nether", skyAccess = true, timeoutTicks = 7000, batch = "portal_ground_h")
    public static void fromTheHollow(GameTestHelper h) { led(h, at(3, 61, 2), false); }

    /** A thing of his own harvest lies down there: he does not go back for it from half the way up. */
    @GameTest(template = "portal_nether", skyAccess = true, timeoutTicks = 7000, batch = "portal_ground_e")
    public static void withADropLeftBelow(GameTestHelper h) {
        led(h, at(-10, 40, -1), false);
        var c = h.getLevel().getEntitiesOfClass(CompanionEntity.class, new net.minecraft.world.phys.AABB(h.absolutePos(at(-10, 40, -1))).inflate(4)).getFirst();
        boolean[] left = {false};
        h.onEachTick(() -> {
            if (left[0] || !c.recovery.active() || c.getY() < h.absolutePos(at(0, 50, 0)).getY()) return;
            left[0] = true;
            c.dropHarvest(h.absolutePos(at(-10, 42, -3)), java.util.List.of(new ItemStack(Items.NETHERRACK)));
        });
    }

    /** A stair one cell wide wound round a tower to the portal: walked to its end, though the search gives the way in parts (review, 31.12). */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 4000, batch = "portal_stair_a")
    public static void upALongStairOnFoot(GameTestHelper h) { stair(h, 24); }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 4000, batch = "portal_stair_b")
    public static void upALongerStairOnFoot(GameTestHelper h) { stair(h, 32); }

    private static void stair(GameTestHelper h, int up) {
        final int l = 64;
        for (int x = 30; x < 98; x++) for (int z = 30; z < 98; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.BEDROCK);
        for (int x = 54; x <= 66; x++) for (int z = l - 6; z <= l + 6; z++) for (int y = 2; y <= 1 + up; y++) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
        int x = 53, z = l - 7, dx = 1, dz = 0, y = 1;
        for (int i = 0; i < 400 && y < 1 + up; i++) {
            if (i % 4 == 0) y++;
            h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
            int nx = x + dx, nz = z + dz;
            if (nx > 67 || nx < 53 || nz > l + 7 || nz < l - 7) { int turn = dx; dx = -dz; dz = turn; nx = x + dx; nz = z + dz; }
            x = nx; z = nz;
        }
        for (int k = 53; k <= 67; k++) for (int m = l - 7; m <= l + 7; m++)
            if ((k == x || m == z) && Math.abs(k - x) + Math.abs(m - z) <= 2) h.setBlock(new BlockPos(k, 1 + up, m), Blocks.BEDROCK);
        BlockPos portal = new BlockPos(60, 2 + up, l);
        for (int w = -1; w <= 2; w++) for (int v = -1; v <= 3; v++) if (w == -1 || w == 2 || v == -1 || v == 3) h.setBlock(portal.offset(0, v, w), Blocks.OBSIDIAN);
        for (int w = 0; w <= 1; w++) for (int v = 0; v <= 2; v++) h.getLevel().setBlock(h.absolutePos(portal.offset(0, v, w)),
                Blocks.NETHER_PORTAL.defaultBlockState().setValue(NetherPortalBlock.AXIS, Direction.Axis.Z), 18);
        CompanionEntity c = withPlayer(h, new BlockPos(44, 2, l), new BlockPos(43, 2, l));
        c.setSearchRadius(60);
        c.rememberObserved(h.absolutePos(portal));
        var player = owner(h, c);
        player.setInvulnerable(true);
        long[] id = {0};
        h.runAfterDelay(20, () -> { CompanionEvents.executeAction(player, "walk_heading", "portal", 0); id[0] = c.activeWorkId(); });
        h.onEachTick(() -> player.teleportTo(c.getX() - 3, c.getY(), c.getZ()));
        h.succeedWhen(() -> {
            h.assertTrue(id[0] != 0, "Not ordered yet");
            CompanionActionResult result = finished(h, c, id[0]);
            h.assertTrue(result.success(), result.message() + " at " + h.relativePos(c.blockPosition()).toShortString());
        });
    }

    /** {@code on}: once eight blocks off, the player is put right into his cell, as the follower of the game's check did, and is off it five seconds later. */
    private static void led(GameTestHelper h, BlockPos from, boolean on) {
        CompanionEntity c = withPlayer(h, from, from.offset(1, 0, 0));
        c.setSearchRadius(60);
        // A template sets its blocks one by one, and a portal goes out before its frame is whole.
        for (int x = 0; x <= 1; x++) for (int y = 0; y <= 2; y++) h.getLevel().setBlock(h.absolutePos(PORTAL.offset(x, y, 0)),
                Blocks.NETHER_PORTAL.defaultBlockState().setValue(NetherPortalBlock.AXIS, Direction.Axis.X), 18);
        c.rememberObserved(h.absolutePos(PORTAL));
        c.storeInCompanionInventory(new ItemStack(Items.DIAMOND_PICKAXE));
        for (int i = 0; i < 3; i++) c.storeInCompanionInventory(new ItemStack(Items.NETHERRACK, 64));
        c.storeInCompanionInventory(new ItemStack(Items.COOKED_CHICKEN, 16));
        var player = owner(h, c);
        player.setInvulnerable(true);
        long[] id = {0}, in = {0};
        h.runAfterDelay(20, () -> {
            var accepted = CompanionEvents.executeAction(player, "walk_heading", "portal", 0);
            h.assertTrue(accepted.success(), accepted.message());
            id[0] = c.activeWorkId();
        });
        h.onEachTick(() -> {
            if (!on) player.teleportTo(c.getX() - 3, c.getY(), c.getZ());
            else if (player.distanceTo(c) > 8) { player.teleportTo(c.getX(), c.getY(), c.getZ()); in[0] = h.getTick(); }
            else if (in[0] > 0 && h.getTick() - in[0] == 100) player.teleportTo(c.getX() + 2, c.getY() - 3, c.getZ());
        });
        h.succeedWhen(() -> {
            h.assertTrue(id[0] != 0, "Not ordered yet");
            h.assertTrue(c.isAlive(), "He died or went through");
            CompanionActionResult result = finished(h, c, id[0]);
            h.assertTrue(result.success() && result.message().equals(CompanionPortalBuild.LED), result.message());
            h.assertTrue(Math.abs(c.getY() - h.absolutePos(PORTAL).getY()) <= 2, "Not at its height: " + h.relativePos(c.blockPosition()).offset(CORNER).toShortString());
        });
    }
}
