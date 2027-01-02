package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Ticket 454 (game 02.01): «веди к крепости» stood in a river under a forty-block wall, every point of the line on top of it,
 * and gave the walk up. The template is that piece of the world as it is (x 600..668, y 52..108, z 496..560; water at the cut
 * faces walled in). No way up on foot within a hundred and fifty blocks: the way is stairs of his own.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionCliffCourseTests {
    /** Beyond the wall: its top is some forty blocks over the water. */
    private static final int TOP = 44, BEYOND = 44;

    /** The way of the game: to the stronghold far south-east. */
    @GameTest(template = "heading_cliff_over_water", skyAccess = true, timeoutTicks = 6000)
    public static void theEyeLeadsUpTheCliffOverTheWater(GameTestHelper h) {
        CompanionEntity c = spawn(h, new BlockPos(25, 11, 17));
        c.work.course.under.place = h.absolutePos(new BlockPos(625, 0, 800));
        c.setItem(2, new ItemStack(Items.ENDER_EYE, 3));
        climbs(h, c, "stronghold", 0);
    }

    /** A neighbouring spot and another heading, by the compass. */
    @GameTest(template = "heading_cliff_over_water", skyAccess = true, timeoutTicks = 6000)
    public static void theCompassLeadsUpTheCliffOverTheWater(GameTestHelper h) {
        climbs(h, spawn(h, new BlockPos(46, 11, 14)), "south", 120);
    }

    /** With no pickaxe the rock is not cut: he says what to do, and the same order again is taken, not refused. */
    @GameTest(template = "heading_cliff_over_water", skyAccess = true, timeoutTicks = 12000)
    public static void withNoPickaxeHeSaysWhatToDo(GameTestHelper h) {
        CompanionEntity c = spawn(h, new BlockPos(46, 11, 14));
        c.setItem(0, ItemStack.EMPTY);
        ServerPlayer player = player(h, c);
        follow(h, c, player);
        h.assertTrue(CompanionEvents.executeAction(player, "walk_heading", "south", 120).success(), "Walk not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            CompanionActionResult result = c.workResult(id);
            h.assertTrue(result != null && !c.isWorking(), "Still walking: " + c.getLastTaskResult());
            h.assertTrue(!result.success() && result.message().contains("ступени наверх не вышли") && result.message().contains("повтори"), result.message());
            var again = CompanionEvents.executeAction(player, "walk_heading", "south", 120);
            h.assertTrue(again.success(), "The same order again refused: " + again.message());
        });
    }

    private static void climbs(GameTestHelper h, CompanionEntity c, String item, int blocks) {
        ServerPlayer player = player(h, c);
        follow(h, c, player);
        h.assertTrue(CompanionEvents.executeAction(player, "walk_heading", item, blocks).success(), "Walk not accepted: " + c.getLastTaskResult());
        h.succeedWhen(() -> {
            BlockPos at = c.blockPosition().subtract(h.absolutePos(BlockPos.ZERO));
            h.assertTrue(c.isWorking(), "Gave up: " + c.getLastTaskResult() + " at " + at.toShortString());
            h.assertTrue(at.getY() >= TOP && at.getZ() >= BEYOND && c.onGround(), "Still below: " + at.toShortString());
        });
    }

    /** The player goes where he went two seconds before: on his stairs behind him, not in the cell he cuts from. */
    private static void follow(GameTestHelper h, CompanionEntity c, ServerPlayer player) {
        var trail = new java.util.ArrayDeque<net.minecraft.world.phys.Vec3>();
        h.onEachTick(() -> {
            if (c.onGround() || c.isInWater()) trail.addLast(c.position());
            if (trail.size() > 40) { var at = trail.removeFirst(); player.teleportTo(at.x, at.y, at.z); }
        });
    }

    private static ServerPlayer player(GameTestHelper h, CompanionEntity c) {
        return h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
    }

    private static CompanionEntity spawn(GameTestHelper h, BlockPos at) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), at.getX(), at.getY(), at.getZ());
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(at);
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setSearchRadius(60);
        c.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
        c.setItem(1, new ItemStack(Items.COBBLESTONE, 64));
        return c;
    }
}
