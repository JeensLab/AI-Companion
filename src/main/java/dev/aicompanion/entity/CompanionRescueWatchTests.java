package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What watching for a blocked route costs: mining stone picks a new solid block every second or two, and no way leads into one. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionRescueWatchTests {
    /** No route search in the first second he stands before a hidden stone; the rescue is still due after three. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void aShortStandBeforeAStoneSearchesNoRouteAndTheRescueIsStillOnTime(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= 5; y++)
            h.setBlock(new BlockPos(x, y, z), y == 0 ? Blocks.BEDROCK : Blocks.STONE);
        // The stone he wants is inside a cube: not in sight, no cell within a block of it.
        for (int x = 18; x <= 20; x++) for (int z = 15; z <= 17; z++) for (int y = 6; y <= 8; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        BlockPos stone = h.absolutePos(new BlockPos(19, 7, 16));
        CompanionEntity oleg = h.spawn(AICompanionMod.COMPANION.get(), 16, 6, 16);
        oleg.setFollowing(false);
        int[] stood = {0};
        long[] before = {0};
        h.onEachTick(() -> {
            if (stood[0] == 0) {
                if (!oleg.onGround()) return;
                // Only the watch runs, asked by the test once a tick: no goal of his searches beside it.
                oleg.setNoAi(true); oleg.gatheringDirt = true; oleg.movementIntent(stone);
                before[0] = CompanionNavigation.meterOf(oleg).nodes();
            }
            oleg.recovery.observe(); stood[0]++;
            long searched = CompanionNavigation.meterOf(oleg).nodes() - before[0];
            if (stood[0] == 15) h.assertTrue(searched == 0, "Searched " + searched + " cells for a way into a stone in his first 15 ticks before it");
            if (stood[0] == 50) h.assertTrue(!oleg.recovery.canStart(), "The rescue is due after 50 ticks already");
            if (stood[0] == 70) {
                h.assertTrue(searched > 0, "The rescue is due with no way ever looked for");
                h.assertTrue(oleg.recovery.canStart(), "Three seconds before a stone with no way to it and no rescue");
                h.succeed();
            }
        });
    }

    /** Drops given up end the rescue that was cutting a way to them, not one that was going elsewhere (issue 194). */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void aGivenUpDropEndsOnlyTheRescueTowardsIt(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 5, z), Blocks.BEDROCK);
        CompanionEntity oleg = h.spawn(AICompanionMod.COMPANION.get(), 16, 6, 16);
        oleg.setFollowing(false);
        oleg.setNoAi(true); oleg.gatheringDirt = true;
        BlockPos at = h.absolutePos(new BlockPos(24, 6, 16));
        var drop = new net.minecraft.world.entity.item.ItemEntity(h.getLevel(), at.getX() + .5, at.getY(), at.getZ() + .5,
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND));
        h.getLevel().addFreshEntity(drop);
        for (BlockPos way : new BlockPos[] {h.absolutePos(new BlockPos(6, 6, 16)), at}) {
            oleg.loot.claim(java.util.List.of(drop));
            oleg.movementIntent(way);
            oleg.recovery.begin();
            oleg.loot.patience.barren = CompanionLootPatience.BARREN_LIMIT - 20;
            oleg.loot.giveUpIfBarren(h.getLevel());
            // Not tried yet (just fallen, say): the wait run out by others does not take it with them.
            h.assertTrue(oleg.isCollectingDrops() && oleg.isSelfRescuing() && way.equals(oleg.movementIntent), "A drop never tried was given up");
            oleg.loot.patience.barren = CompanionLootPatience.BARREN_LIMIT - 20;
            oleg.loot.giveUpIfBarren(h.getLevel());
            h.assertTrue(drop.getPersistentData().getBoolean("aicompanion:given_up") && !oleg.isCollectingDrops(), "The drop was not given up");
            h.assertTrue(way.equals(at) ? oleg.movementIntent == null : way.equals(oleg.movementIntent), "The way meant after giving up: " + oleg.movementIntent);
            h.assertTrue(oleg.isSelfRescuing() == !way.equals(at), way.equals(at) ? "The rescue towards the given up drop goes on" : "A rescue going elsewhere was ended");
            oleg.recovery.cancel();
        }
        h.succeed();
    }

    /** Seconds in which the mod itself forbids the pickup (a creeper by him) are no barren wait. */
    @GameTest(template = "tall_tree", batch = "rescue_watch_forbidden", timeoutTicks = 100)
    public static void noCountWhileThePickupIsForbidden(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 5, z), Blocks.BEDROCK);
        CompanionEntity oleg = h.spawn(AICompanionMod.COMPANION.get(), 16, 6, 16);
        oleg.setNoAi(true); oleg.gatheringDirt = true;
        var drop = lying(h, new BlockPos(24, 6, 16));
        oleg.loot.claim(java.util.List.of(drop));
        var creeper = h.spawn(net.minecraft.world.entity.EntityType.CREEPER, 19, 6, 16);
        oleg.loot.patience.barren = CompanionLootPatience.BARREN_LIMIT - 40;
        oleg.loot.giveUpIfBarren(h.getLevel());
        h.assertTrue(oleg.loot.patience.barren == CompanionLootPatience.BARREN_LIMIT - 40, "Counted with a creeper by him: " + oleg.loot.patience.barren);
        creeper.discard();
        h.succeed();
    }

    /** On a trip his drops behind the standing plug of a retreat are kept for the way down, not given up. */
    @GameTest(template = "tall_tree", batch = "rescue_watch_plug", timeoutTicks = 100)
    public static void aDropBehindThePlugIsNotGivenUpOnATrip(GameTestHelper h) throws ReflectiveOperationException {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 5, z), Blocks.BEDROCK);
        CompanionEntity oleg = h.spawn(AICompanionMod.COMPANION.get(), 16, 6, 16);
        oleg.setNoAi(true); oleg.gatheringDirt = true;
        var drop = lying(h, new BlockPos(24, 1, 16));
        var mine = oleg.mineSite();
        mine.start(h.absolutePos(new BlockPos(24, 6, 12)), net.minecraft.core.Direction.SOUTH);
        for (int k = 1; k <= 4; k++) mine.reached(h.absolutePos(new BlockPos(24, 6 - k, 12 + k)));
        mine.plugged(h.absolutePos(new BlockPos(24, 5, 13)));
        var active = CompanionExpedition.class.getDeclaredField("active");
        active.setAccessible(true);
        active.setBoolean(oleg.work.expedition, true);
        oleg.loot.claim(java.util.List.of(drop));
        h.assertTrue(CompanionExpeditionRetreat.shutOut(oleg, drop.blockPosition()), "The scene: the drop is not behind the plug");
        for (int i = 0; i < 2; i++) {
            oleg.loot.patience.barren = CompanionLootPatience.BARREN_LIMIT - 20;
            oleg.loot.giveUpIfBarren(h.getLevel());
        }
        h.assertTrue(!drop.getPersistentData().getBoolean("aicompanion:given_up"), "Given up what the trip takes up on the way down");
        h.succeed();
    }

    private static net.minecraft.world.entity.item.ItemEntity lying(GameTestHelper h, BlockPos at) {
        BlockPos pos = h.absolutePos(at);
        var drop = new net.minecraft.world.entity.item.ItemEntity(h.getLevel(), pos.getX() + .5, pos.getY(), pos.getZ() + .5,
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND));
        h.getLevel().addFreshEntity(drop);
        return drop;
    }

    /** A goal he can walk to, however long he stands: the count begins anew at every answer, no rescue. */
    @GameTest(template = "tall_tree", timeoutTicks = 260)
    public static void aLongStandWithAWayToTheGoalIsNoTrap(GameTestHelper h) {
        neverDue(h, Integer.MAX_VALUE, tick -> new BlockPos(24, 6, 16));
    }

    /** A goal in the air that shifts every tick (a player flying by) while other searches take the tick's cells: no search of it ends, and no answer is not "no way". */
    @GameTest(template = "tall_tree", timeoutTicks = 260)
    public static void aGoalThatShiftsBeforeAnyAnswerIsNoTrap(GameTestHelper h) {
        neverDue(h, 0, tick -> new BlockPos(tick % 30 + 1, 14 + tick / 30, 24));
    }

    /** "No way" was the answer for a stone he has left: the next goal, never searched to the end, does not inherit it (review of #473). */
    @GameTest(template = "tall_tree", timeoutTicks = 260)
    public static void noWayToOneGoalIsNoAnswerForTheNext(GameTestHelper h) {
        for (int x = 18; x <= 20; x++) for (int z = 15; z <= 17; z++) for (int y = 6; y <= 8; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        neverDue(h, LEFT + 16, tick -> tick < LEFT ? new BlockPos(19, 7, 16) : tick < LEFT + 16 ? new BlockPos(16, 6, 26) : new BlockPos(tick % 30 + 1, 14 + tick / 30, 24));
    }

    /** The tick he steps a block aside, and his stand is counted anew: after the first answer, before the rescue is due. */
    private static final int LEFT = 40;

    /** From tick {@code crowdedFrom} on another search each tick leaves too few of its cells for the watch to finish one. */
    private static void neverDue(GameTestHelper h, int crowdedFrom, java.util.function.IntFunction<BlockPos> goal) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= 5; y++)
            h.setBlock(new BlockPos(x, y, z), y == 0 ? Blocks.BEDROCK : Blocks.STONE);
        CompanionEntity oleg = h.spawn(AICompanionMod.COMPANION.get(), 16, 6, 16);
        oleg.setFollowing(false);
        int[] stood = {0}, busy = {0};
        long[] before = {0};
        h.onEachTick(() -> {
            if (stood[0] == 0) {
                if (!oleg.onGround()) return;
                oleg.setNoAi(true); oleg.gatheringDirt = true;
                before[0] = CompanionNavigation.meterOf(oleg).nodes();
            }
            if (stood[0] == LEFT && crowdedFrom > LEFT) h.assertTrue(CompanionNavigation.meterOf(oleg).nodes() > before[0] && busy[0] == 0, "The first goal has no answer of its own yet");
            if (stood[0] == LEFT) oleg.setPos(oleg.position().add(0, 0, 1));
            oleg.movementIntent(h.absolutePos(goal.apply(stood[0])));
            if (stood[0] >= crowdedFrom) {
                oleg.work.route.toCells(java.util.Set.of(h.absolutePos(new BlockPos(stood[0] % 30 + 1, 22 + stood[0] / 30, 4))), 1);
                // A block changed near him: what that search walked through is no answer for the next one.
                h.setBlock(new BlockPos(12, 6, 12), stood[0] % 2 == 0 ? Blocks.STONE : Blocks.AIR);
            }
            int unanswered = oleg.work.route.busyAnswers();
            oleg.recovery.observe(); stood[0]++;
            if (oleg.work.route.busyAnswers() != unanswered) busy[0]++;
            h.assertTrue(!oleg.recovery.canStart(), "The rescue is due after " + stood[0] + " ticks with no answer that there is no way");
            if (stood[0] == 150) {
                h.assertTrue(CompanionNavigation.meterOf(oleg).nodes() > before[0], "No way was ever looked for");
                h.assertTrue(crowdedFrom < 150 == busy[0] > 50, "Unanswered searches: " + busy[0]);
                h.succeed();
            }
        });
    }
}
