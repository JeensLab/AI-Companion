package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The first day of a player with him: wounded with no food, the first night in a small house, ore only the player sees. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionFirstDayTests {
    private static final String NIGHT = "aicompanion_first_night";
    private static long clock;
    private static final BlockPos DOOR = new BlockPos(14, 6, 16);

    /** After the fight he says once that he is wounded and has nothing to eat: not in the first ten seconds, and not again a while later. */
    @GameTest(template = "tall_tree", timeoutTicks = 700)
    public static void woundedWithNoFoodHeAsksForItOnce(GameTestHelper h) {
        CompanionEntity companion = yard(h);
        companion.setLifestyle(false, true);
        int[] said = {0, companion.autonomyLineSerial()};
        long[] at = {0};
        h.onEachTick(() -> {
            if (companion.autonomyLineSerial() == said[1]) return;
            said[1] = companion.autonomyLineSerial();
            if (!aboutFood(companion)) return;
            if (said[0]++ == 0) at[0] = h.getTick();
        });
        h.runAfterDelay(10, () -> companion.hurt(companion.damageSources().generic(), 12));
        h.runAfterDelay(600, () -> {
            h.assertTrue(companion.isAlive() && companion.getHealth() == 8, "The wound is not the one of the scene: " + companion.getHealth());
            h.assertTrue(said[0] == 1, "He spoke of food " + said[0] + " times");
            h.assertTrue(at[0] > 200, "He spoke of food in the fight, at " + at[0]);
            h.succeed();
        });
    }

    /** With bread in the bag he eats and asks for nothing. */
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void woundedWithBreadHeEatsAndAsksForNothing(GameTestHelper h) {
        CompanionEntity companion = yard(h);
        companion.setLifestyle(false, true);
        companion.setItem(0, new ItemStack(Items.BREAD, 4));
        h.onEachTick(() -> h.assertFalse(aboutFood(companion), "He asked for food with bread in the bag: " + companion.autonomyLine()));
        h.runAfterDelay(10, () -> companion.hurt(companion.damageSources().generic(), 12));
        h.runAfterDelay(400, () -> {
            h.assertTrue(companion.getHealth() > 8, "He did not eat: " + companion.getHealth());
            h.succeed();
        });
    }

    @BeforeBatch(batch = NIGHT)
    public static void nightfall(ServerLevel level) { clock = level.getDayTime(); level.setDayTime(18000); }
    @AfterBatch(batch = NIGHT)
    public static void morning(ServerLevel level) { level.setDayTime(clock); CompanionFixtureCleanup.afterAtomicTests(level); }

    /** The player shuts himself in a small house for the night: he comes in after him unasked, shuts the door and reports nothing; the player goes out and he follows. */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = NIGHT)
    public static void atNightHeComesIntoTheShutHouse(GameTestHelper h) {
        CompanionEntity companion = yard(h);
        String before = companion.getLastTaskResult();
        ServerPlayer player = stand(h, companion, 16, 16);
        companion.setFollowing(true);
        h.startSequence()
                .thenWaitUntil(() -> {
                    h.assertTrue(companion.getX() >= h.absolutePos(DOOR).getX() + 1, "He is still outside at " + companion.position());
                    h.assertTrue(companion.activeWorkId() == 0 && !h.getBlockState(DOOR).getValue(DoorBlock.OPEN), "Not settled inside with the door shut");
                })
                .thenIdle(100)
                .thenExecute(() -> {
                    h.assertTrue(companion.getX() >= h.absolutePos(DOOR).getX() + 1, "He left the house again");
                    h.assertTrue(companion.isFollowing(), "He does not follow any more");
                    h.assertTrue(before.equals(companion.getLastTaskResult()), "He reported an order nobody gave: " + companion.getLastTaskResult());
                    BlockPos outside = h.absolutePos(new BlockPos(5, 6, 16));
                    player.teleportTo(outside.getX() + .5, outside.getY(), outside.getZ() + .5);
                })
                .thenWaitUntil(() -> h.assertTrue(companion.getX() < h.absolutePos(DOOR).getX(), "He did not follow the player out"))
                .thenSucceed();
    }

    /** With «Понимание помещений» off he does not come in by himself. */
    @GameTest(template = "tall_tree", timeoutTicks = 260, batch = NIGHT)
    public static void withTheRoomSwitchOffHeStaysOutAtNight(GameTestHelper h) { staysOut(h, false); }

    /** By day the player in his house is only busy there. */
    @GameTest(template = "tall_tree", timeoutTicks = 260)
    public static void byDayHeDoesNotComeIntoTheHouseUnasked(GameTestHelper h) { staysOut(h, true); }

    private static void staysOut(GameTestHelper h, boolean rooms) {
        CompanionEntity companion = yard(h);
        CompanionEvents.setRoomEntry(companion, rooms);
        stand(h, companion, 16, 16);
        companion.setFollowing(true);
        h.onEachTick(() -> h.assertTrue(companion.activeWorkId() == 0, "He started to come in unasked"));
        h.runAfterDelay(200, h::succeed);
    }

    /** Iron lies before the player and a wall hides it from him: he walks up to the player, sees it and mines it. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void oreOnlyThePlayerSeesIsFoundFromHisPlace(GameTestHelper h) {
        CompanionEntity companion = behindTheWall(h);
        h.setBlock(new BlockPos(16, 6, 10), Blocks.IRON_ORE);
        companion.startWork("mine_ore", "iron", 1);
        h.succeedWhen(() -> h.assertTrue(CompanionSingleRouteTests.count(companion, Items.RAW_IRON) == 1, "No iron: " + companion.getLastTaskResult()));
    }

    /** None by the player either: one walk to him, then the same honest refusal, the ore behind the stone not touched. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void oreNobodySeesIsRefusedAfterOneWalk(GameTestHelper h) {
        CompanionEntity companion = behindTheWall(h);
        h.setBlock(new BlockPos(16, 3, 10), Blocks.IRON_ORE);
        companion.startWork("mine_ore", "iron", 1);
        long order = companion.activeWorkId();
        boolean[] near = {false};
        var player = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        h.onEachTick(() -> near[0] |= companion.distanceToSqr(player) <= 9);
        h.succeedWhen(() -> {
            h.assertTrue(order > 0 && companion.activeWorkId() == 0, "The order goes on: " + companion.getLastTaskResult());
            h.assertTrue(near[0], "He did not look from the player's place");
            h.assertTrue(companion.getLastTaskResult().contains("Добыл 0 из 1"), "Not the refusal: " + companion.getLastTaskResult());
            h.assertTrue(h.getBlockState(new BlockPos(16, 3, 10)).is(Blocks.IRON_ORE), "He dug for ore nobody saw");
        });
    }

    /** He is west of a high wall with one gap at its south end, the player east of it. */
    private static CompanionEntity behindTheWall(GameTestHelper h) {
        CompanionSingleRouteTests.box(h, 4, 1, 8, 24, 5, 24, Blocks.STONE);
        CompanionSingleRouteTests.box(h, 4, 6, 8, 24, 10, 24, Blocks.AIR);
        CompanionSingleRouteTests.box(h, 10, 6, 8, 10, 10, 20, Blocks.BRICKS);
        CompanionEntity companion = CompanionSingleRouteTests.spawn(h, 7, 6, 10);
        companion.setLifestyle(false, false);
        companion.setFollowing(false);
        companion.setItem(0, new ItemStack(Items.STONE_PICKAXE));
        stand(h, companion, 14, 10);
        return companion;
    }

    private static ServerPlayer stand(GameTestHelper h, CompanionEntity companion, int x, int z) {
        ServerPlayer player = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        BlockPos at = h.absolutePos(new BlockPos(x, 6, z));
        player.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        player.setInvulnerable(true);
        return player;
    }

    private static boolean aboutFood(CompanionEntity companion) {
        String line = companion.autonomyLine();
        return line.contains("есть нечего") || line.contains("еды у меня нет") || line.contains("поесть");
    }

    /** A stone yard with a brick house of five by five at its side, the player in the yard beside him. */
    private static CompanionEntity yard(GameTestHelper h) {
        CompanionSingleRouteTests.box(h, 4, 5, 8, 24, 5, 24, Blocks.STONE);
        CompanionSingleRouteTests.box(h, 4, 6, 8, 24, 10, 24, Blocks.AIR);
        CompanionSingleRouteTests.box(h, 14, 6, 14, 18, 7, 18, Blocks.BRICKS);
        CompanionSingleRouteTests.box(h, 15, 6, 15, 17, 7, 17, Blocks.AIR);
        CompanionSingleRouteTests.box(h, 14, 8, 14, 18, 8, 18, Blocks.GLASS);
        var door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST);
        h.setBlock(DOOR, door);
        h.setBlock(DOOR.above(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        CompanionEntity companion = CompanionSingleRouteTests.spawn(h, 11, 6, 16);
        h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId()).setInvulnerable(true);
        companion.setLifestyle(false, false);
        return companion;
    }
}
