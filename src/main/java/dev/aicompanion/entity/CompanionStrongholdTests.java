package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * Past the last eye of «веди к крепости» (CompanionStronghold): stairs down to the End's stronghold and the walk to the portal's room. The
 * world of a GameTest has no stronghold: the scene is a hill of stone with rooms of stone brick in it, put in as the game's map tells them.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionStrongholdTests {
    /** The hill: from X0 to X1 along x, Z0 to Z1 along z, its top at TOP; the floor of the rooms at FLOOR. */
    private static final int X0 = 6, X1 = 66, Z0 = 44, Z1 = 84, TOP = 30, FLOOR = 6, LINE = 64;

    /** The eye has gone into the ground: he cuts stairs down to the hall under it, unhurt, and leads on to the portal's room. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 6000)
    public static void fromTheLastEyeHeDigsDownAndLeadsToThePortal(GameTestHelper h) {
        CompanionEntity c = hill(h);
        c.setItem(0, new ItemStack(Items.ENDER_EYE));
        c.setItem(1, new ItemStack(Items.STONE_PICKAXE));
        c.setItem(2, new ItemStack(Items.STONE_PICKAXE));
        c.work.course.under.place = h.absolutePos(new BlockPos(24, 0, LINE));
        c.work.course.under.arena = rooms(h);
        long id = lead(h, c, "stronghold");
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, c, id);
            h.assertTrue(result.success() && result.message().contains("комната портала"), result.message() + " at " + at(h, c));
            h.assertTrue(at(h, c).getX() >= 48 && at(h, c).getY() == FLOOR + 1, "Not in the portal's room: " + at(h, c).toShortString());
            h.assertTrue(c.getHealth() == c.getMaxHealth(), "Hurt on the way: " + c.getHealth());
            h.assertTrue(!c.work.mine.exists(), "The record of his diamond mine was written over");
        });
    }

    /** Two rooms of stone brick, a hall between them: {x from, x to}. The second is the portal's. */
    private static List<CompanionStronghold.Room> rooms(GameTestHelper h) {
        return List.of(room(h, 18, 30, false), room(h, 31, 45, false), room(h, 46, 60, true));
    }

    private static CompanionStronghold.Room room(GameTestHelper h, int x0, int x1, boolean portal) {
        for (int x = x0; x <= x1; x++) for (int z = LINE - 4; z <= LINE + 4; z++) for (int y = FLOOR; y <= FLOOR + 5; y++) {
            boolean wall = x == x0 || x == x1 || z == LINE - 4 || z == LINE + 4 || y == FLOOR || y == FLOOR + 5, door = z == LINE && y > FLOOR && y <= FLOOR + 3;
            boolean end = door && (x == x0 && x0 != 18 || x == x1 && x1 != 60);
            h.setBlock(new BlockPos(x, y, z), wall && !end ? Blocks.STONE_BRICKS : Blocks.AIR);
        }
        return new CompanionStronghold.Room(BoundingBox.fromCorners(h.absolutePos(new BlockPos(x0, FLOOR, LINE - 4)), h.absolutePos(new BlockPos(x1, FLOOR + 5, LINE + 4))), false, portal);
    }

    /** The hill over bedrock; he stands on it over the first room, the player behind him. */
    private static CompanionEntity hill(GameTestHelper h) {
        for (int x = X0; x <= X1; x++) for (int z = Z0; z <= Z1; z++) for (int y = 0; y <= TOP; y++)
            h.getLevel().setBlock(h.absolutePos(new BlockPos(x, y, z)), (y == 0 ? Blocks.BEDROCK : Blocks.STONE).defaultBlockState(), Block.UPDATE_CLIENTS);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 24, TOP + 1, LINE);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(21, TOP + 1, LINE));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setSearchRadius(60);
        return companion;
    }

    private static BlockPos at(GameTestHelper h, CompanionEntity c) { return c.blockPosition().subtract(h.absolutePos(BlockPos.ZERO)); }

    private static ServerPlayer owner(GameTestHelper h, CompanionEntity c) { return h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId()); }

    /** The order, with the player by him all the way. */
    private static long lead(GameTestHelper h, CompanionEntity c, String item) {
        ServerPlayer player = owner(h, c);
        var accepted = CompanionEvents.executeAction(player, "walk_heading", item, 0);
        h.assertTrue(accepted.success(), "Not accepted: " + accepted.message());
        h.onEachTick(() -> player.teleportTo(c.getX(), c.getY(), c.getZ()));
        return c.activeWorkId();
    }

    private static CompanionActionResult finished(GameTestHelper h, CompanionEntity c, long id) {
        CompanionActionResult result = c.workResult(id);
        h.assertTrue(result != null && !c.isWorking(), "Still at it: " + c.getLastTaskResult() + " at " + at(h, c).toShortString());
        return result;
    }
}
