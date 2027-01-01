package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionPlanScheduler;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.PlannedAction;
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
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;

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
    public static void nightfall(ServerLevel level) { clock = level.getDayTime(); level.setDayTime(18000); skipNightAt(level, 101); }
    @AfterBatch(batch = NIGHT)
    public static void morning(ServerLevel level) { level.setDayTime(clock); skipNightAt(level, 100); CompanionFixtureCleanup.afterAtomicTests(level); }

    /** Above a hundred percent a player in bed does not turn the night into day under the other scenes. */
    private static void skipNightAt(ServerLevel level, int percent) {
        level.getGameRules().getRule(GameRules.RULE_PLAYERS_SLEEPING_PERCENTAGE).set(percent, level.getServer());
    }

    /** The player shuts himself in a small house for the night: he comes in after him unasked, shuts the door and reports nothing; the player goes out and he follows. */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = NIGHT)
    public static void atNightHeComesIntoTheShutHouse(GameTestHelper h) {
        CompanionEntity companion = yard(h);
        String before = companion.getLastTaskResult(), deeds = companion.getDeedsForAi();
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
                    h.assertTrue(deeds.equals(companion.getDeedsForAi()), "A deed of an order nobody gave: " + companion.getDeedsForAi());
                    BlockPos outside = h.absolutePos(new BlockPos(5, 6, 16));
                    player.teleportTo(outside.getX() + .5, outside.getY(), outside.getZ() + .5);
                })
                .thenWaitUntil(() -> h.assertTrue(companion.getX() < h.absolutePos(DOOR).getX(), "He did not follow the player out"))
                .thenSucceed();
    }

    /** The player lies down while he is still on his way in: he lies down too, as with the room switch off. */
    @GameTest(template = "tall_tree", timeoutTicks = 700, batch = NIGHT)
    public static void thePlayerLiesDownWhileHeComesIn(GameTestHelper h) {
        CompanionEntity companion = yard(h);
        CompanionEvents.setSleep(companion, true, true);
        BlockPos head = bed(h, new BlockPos(17, 6, 16));
        bed(h, new BlockPos(16, 6, 17));
        ServerPlayer player = stand(h, companion, 16, 15);
        companion.setFollowing(true);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(companion.activeWorkId() != 0, "He has not started to come in"))
                .thenExecute(() -> player.startSleeping(head))
                .thenWaitUntil(() -> h.assertTrue(companion.isSleeping(), "He does not sleep beside the player"))
                .thenExecute(player::stopSleeping)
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

    /** «Мне» in an order of wood, stone, ore, a smelt or a bed makes a hand-over of what it brings; «себе», «нам», no word, a «не» or a question do not. */
    @GameTest(template = "empty")
    public static void aThingAskedForMeIsHandedOver(GameTestHelper h) {
        for (var order : Map.of("Олег, наруби мне дров", "logs", "накопай мне камня", "stone", "добудь мне 3 железа", "minecraft:raw_iron", "добудь мне угля", "minecraft:coal",
                "накопай мне песка", "minecraft:sand", "переплавь мне железо", "minecraft:iron_ingot", "сделай мне кровать", "minecraft:bed").entrySet()) {
            var plan = plan(order.getKey());
            h.assertTrue(plan.size() == 2 && "give_items".equals(plan.getLast().type()) && order.getValue().equals(plan.getLast().item()), order.getKey() + ": " + plan);
            var his = plan(order.getKey().replace(" мне", ""));
            h.assertTrue(his.equals(List.of(plan.getFirst())), "Without «мне» not the same one step: " + his);
            h.assertTrue(his.equals(plan(order.getKey().replace("мне", "нам"))), "«Нам» is not his bag: " + order.getKey());
        }
        for (String other : List.of("не руби мне дров", "ты нарубил мне дров?", "не делай мне кровать", "Петя, наруби мне дров")) {
            String command = CompanionLocalCommands.route(other, "Олег", List.of(), true);
            h.assertTrue(command == null || !command.endsWith(" give"), "«" + other + "» became " + command);
        }
        h.assertTrue("дрова".equals(CompanionDialogue.itemName("logs")), "An inner name is shown: " + CompanionDialogue.itemName("logs"));
        h.succeed();
    }

    /** «Накопай мне камня»: the stone he dug lies at the player's feet or is in his bag at the end, and the answer is the hand-over. His own cobblestone stays. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void theStoneDugForThePlayerIsHisAtTheEnd(GameTestHelper h) {
        CompanionEntity companion = yard(h);
        CompanionSingleRouteTests.box(h, 5, 6, 20, 9, 8, 22, Blocks.STONE);
        companion.setItem(0, new ItemStack(Items.STONE_PICKAXE));
        companion.setItem(1, new ItemStack(Items.COBBLESTONE, 5));
        handedOver(h, companion, "накопай мне 3 камня", Items.COBBLESTONE, 3, 5);
    }

    /** Among deepslate the stone he digs is cobbled deepslate: that is the player's too. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void theDeepslateDugForThePlayerIsHisToo(GameTestHelper h) {
        CompanionEntity companion = yard(h);
        CompanionSingleRouteTests.box(h, 4, 5, 8, 24, 5, 24, Blocks.DEEPSLATE);
        CompanionSingleRouteTests.box(h, 5, 6, 20, 9, 8, 22, Blocks.DEEPSLATE);
        companion.setItem(0, new ItemStack(Items.STONE_PICKAXE));
        handedOver(h, companion, "накопай мне 3 камня", Items.COBBLED_DEEPSLATE, 3, 0);
    }

    /** Two ores where the order says four: what came is handed over all the same. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void lessOreThanAskedIsStillHandedOver(GameTestHelper h) {
        CompanionEntity companion = yard(h);
        companion.setItem(0, new ItemStack(Items.STONE_PICKAXE));
        h.setBlock(new BlockPos(8, 6, 13), Blocks.IRON_ORE);
        h.setBlock(new BlockPos(8, 6, 14), Blocks.IRON_ORE);
        handedOver(h, companion, "добудь мне 4 железа", Items.RAW_IRON, 2, 0, "2 из 4");
    }

    /** «Сделай мне кровать»: the bed of his wool's colour is the player's. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void theBedMadeForThePlayerIsHis(GameTestHelper h) {
        CompanionEntity companion = yard(h);
        companion.setItem(0, new ItemStack(Items.BIRCH_PLANKS, 7));
        companion.setItem(1, new ItemStack(Items.RED_WOOL, 3));
        handedOver(h, companion, "сделай мне кровать", Items.RED_BED, 1, 0);
    }

    private static List<PlannedAction> plan(String text) { return CompanionLocalCommands.actions(CompanionLocalCommands.route(text, "Олег", List.of(), true)); }

    private static void handedOver(GameTestHelper h, CompanionEntity companion, String text, Item item, int count, int kept) {
        handedOver(h, companion, text, item, count, kept, "");
    }

    private static void handedOver(GameTestHelper h, CompanionEntity companion, String text, Item item, int count, int kept, String why) {
        companion.setFollowing(false);
        var player = stand(h, companion, 12, 12);
        var plan = plan(text);
        var result = CompanionPlanRunner.run(plan, new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), companion.getOwnerId(), "gametest-first-day", () -> false));
        h.succeedWhen(() -> {
            h.assertTrue(result.isDone(), "Still at it: " + companion.getLastTaskResult());
            int given = player.getInventory().countItem(item) + h.getEntities(EntityType.ITEM).stream()
                    .filter(drop -> drop.getItem().is(item)).mapToInt(drop -> drop.getItem().getCount()).sum();
            h.assertTrue(given == count && CompanionSingleRouteTests.count(companion, item) == kept,
                    "Given " + given + ", kept " + CompanionSingleRouteTests.count(companion, item) + ": " + result.join().report());
            String said = CompanionDialogue.summarize(plan, result.join().report());
            h.assertTrue(said.contains("тебе") && said.contains(why), "The answer does not say it is given, or why short: " + said);
        });
    }

    private static BlockPos bed(GameTestHelper h, BlockPos foot) {
        var state = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH);
        h.setBlock(foot, state.setValue(BedBlock.PART, BedPart.FOOT));
        h.setBlock(foot.north(), state.setValue(BedBlock.PART, BedPart.HEAD));
        return h.absolutePos(foot.north());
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
