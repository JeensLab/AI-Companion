package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionTaskBoard;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import static dev.aicompanion.gametest.CompanionMultitaskSupport.*;

/** «Помогу!»: the player fells a tree, Oleg fells the one beside it and tosses him exactly what he gathered (ticket 49). */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionChopHelpTests {
    /** The player's tree stands nearer to him than the free one: three logs broken, and it is the free one that comes down. */
    private static final BlockPos PLAYERS = new BlockPos(16, 1, 12), FREE = new BlockPos(22, 1, 16);
    private static final String HELP = "Помогу!";

    /** The neighbour tree comes down, the player's one is left; he gets the four oak logs, the birch he had stays, what lay on the ground stays. */
    @GameTest(template = "empty", batch = "chop_help", timeoutTicks = 1600)
    public static void heFellsTheNeighbourTreeAndGivesExactlyWhatHeGathered(GameTestHelper h) {
        CompanionEntity c = trees(h);
        c.setItem(0, new ItemStack(Items.BIRCH_LOG, 5));
        // Logs lying round the free trunk, as the player's own would: not his to pick up while he helps.
        for (Vec3 at : new Vec3[]{new Vec3(21.5, 1, 16.5), new Vec3(22.5, 1, 15.5), new Vec3(22.5, 1, 17.5), new Vec3(23.5, 1, 16.5)})
            h.spawnItem(Items.SPRUCE_LOG, (float) at.x, (float) at.y, (float) at.z);
        // Logs of the very wood he cuts, two blocks off the trunk: within the reach of his recovery of merged drops.
        h.spawnItem(Items.OAK_LOG, 24.5F, 1, 16.5F);
        h.spawnItem(Items.OAK_LOG, 22.5F, 1, 18.5F);
        h.runAtTickTime(5, () -> chop(h, c, PLAYERS, 1, 3));
        // The player puts logs into Oleg's bag while the help runs: they are not what Oleg gathered.
        boolean[] put = {false};
        long[] given = {-1};
        h.onEachTick(() -> {
            if (!put[0] && helps(c) == 1) { put[0] = true; c.setItem(5, new ItemStack(Items.OAK_LOG, 16)); }
            if (given[0] < 0 && gifts(h, Items.OAK_LOG) > 0) given[0] = h.getTick();
        });
        h.succeedWhen(() -> {
            h.assertTrue(gifts(h, Items.OAK_LOG) == 4, "Not the four logs at the player's feet: " + gifts(h, Items.OAK_LOG) + ", " + state(c));
            h.assertTrue(h.getTick() - given[0] >= 100, "Looking whether he goes for the player's logs after the help");
            h.assertTrue(lying(h, Items.OAK_LOG) == 2, "He took the oak logs off the ground: " + lying(h, Items.OAK_LOG));
            h.assertTrue(gifts(h, Items.BIRCH_LOG) == 0 && count(c, Items.BIRCH_LOG) == 5 && count(c, Items.OAK_LOG) == 16, "His own stock was touched: " + c.getStoredItemsSummary());
            h.assertTrue(standing(h, FREE, 1, 4) == 0, "The neighbour tree stands");
            h.assertTrue(standing(h, PLAYERS, 4, 5) == 2, "The player's tree was chopped");
            h.assertTrue(count(c, Items.SPRUCE_LOG) == 0, "He took the logs off the ground: " + c.getStoredItemsSummary());
            h.assertTrue(helps(c) == 1, "Not one «Помогу!»: " + c.autonomy().said());
        });
    }

    /** The player starts on the very tree Oleg took: Oleg leaves it to him and takes another. */
    @GameTest(template = "empty", batch = "chop_help", timeoutTicks = 800)
    public static void heLeavesHisTreeToThePlayerWhoStartsOnIt(GameTestHelper h) {
        CompanionEntity c = trees(h);
        BlockPos other = new BlockPos(22, 1, 22);
        trunk(h, other, 4);
        h.runAtTickTime(5, () -> chop(h, c, PLAYERS, 1, 3));
        boolean[] taken = {false};
        h.onEachTick(() -> {
            if (!taken[0] && helps(c) == 1) { taken[0] = true; chop(h, c, FREE, 4, 4); }
        });
        h.succeedWhen(() -> {
            h.assertTrue(taken[0] && standing(h, other, 1, 4) == 0, "He took no other tree: " + state(c));
            h.assertTrue(standing(h, FREE, 1, 3) == 3, "He went on with the tree the player took");
        });
    }

    /** Logs in a wall of a house are no tree: three of them broken start nothing. */
    @GameTest(template = "empty", batch = "chop_help", timeoutTicks = 300)
    public static void breakingALogWallStartsNoHelp(GameTestHelper h) {
        CompanionEntity c = trees(h);
        for (int y = 1; y <= 3; y++) h.setBlock(PLAYERS.offset(1, y - 1, 0), Blocks.OAK_PLANKS);
        h.runAtTickTime(5, () -> chop(h, c, PLAYERS, 1, 3));
        noHelp(h, c);
    }

    /** «Помогает рубить» switched off: the same three logs, and he stays where he was. */
    @GameTest(template = "empty", batch = "chop_help", timeoutTicks = 300)
    public static void switchedOffHeDoesNotHelp(GameTestHelper h) {
        CompanionEntity c = trees(h);
        c.autonomy().setChopHelp(false);
        h.runAtTickTime(5, () -> chop(h, c, PLAYERS, 1, 3));
        noHelp(h, c);
    }

    /** After «стоп» nothing starts by itself, the help neither, though he may be walking with the player again. */
    @GameTest(template = "empty", batch = "chop_help", timeoutTicks = 300)
    public static void afterStopHeDoesNotHelp(GameTestHelper h) {
        CompanionEntity c = trees(h);
        CompanionEvents.executeAction(owner(h, c), "stop", "", 1);
        c.setFollowing(true);
        h.runAtTickTime(5, () -> chop(h, c, PLAYERS, 1, 3));
        noHelp(h, c);
    }

    /** An order of the player ends the help at once, and three more logs do not start it again so soon. */
    @GameTest(template = "empty", batch = "chop_help", timeoutTicks = 500)
    public static void anOrderEndsTheHelpAtOnce(GameTestHelper h) {
        CompanionEntity c = trees(h);
        trunk(h, PLAYERS, 6);
        h.runAtTickTime(5, () -> chop(h, c, PLAYERS, 1, 3));
        long[] orderedAt = {-1};
        h.onEachTick(() -> {
            if (orderedAt[0] >= 0 || helps(c) != 1) return;
            orderedAt[0] = h.getTick();
            h.assertTrue(CompanionEvents.executeAction(owner(h, c), "follow", "", 1).success(), "The call was refused");
            h.assertTrue(!c.autonomy().running() && !c.isGatheringTask() && c.isFollowing(), "The help went on after the order: " + state(c));
            chop(h, c, PLAYERS, 4, 6);
        });
        h.succeedWhen(() -> {
            h.assertTrue(orderedAt[0] >= 0 && h.getTick() - orderedAt[0] >= 200, "Looking whether he stays: " + state(c));
            h.assertTrue(standing(h, FREE, 1, 4) == 4 && helps(c) == 1 && !c.autonomy().running(), "He took the help up again: " + state(c));
        });
    }

    /** «Прервать дело» on the task screen ends the help only: his own deeds stay switched on. */
    @GameTest(template = "empty", batch = "chop_help", timeoutTicks = 300)
    public static void theStopButtonEndsTheHelpAndKeepsHisDeedsOn(GameTestHelper h) {
        CompanionEntity c = trees(h);
        c.autonomy().setEnabled(true);
        h.runAtTickTime(5, () -> chop(h, c, PLAYERS, 1, 3));
        h.onEachTick(() -> {
            if (helps(c) != 1 || !c.autonomy().running()) return;
            var player = owner(h, c);
            CompanionTaskBoard.control(player, CompanionTaskBoard.read(player), "cancel_work");
            h.assertTrue(c.autonomy().enabled() && !c.autonomy().running() && !c.isGatheringTask(), "The button did the wrong thing: " + state(c));
            h.succeed();
        });
    }

    /** His deeds are on and their workplace is far off: the help works round the player's tree, not round the workplace. */
    @GameTest(template = "empty", batch = "chop_help", timeoutTicks = 800)
    public static void farFromHisWorkplaceHeStillHelps(GameTestHelper h) {
        CompanionEntity c = setup(h);
        BlockPos players = new BlockPos(26, 1, 22), free = new BlockPos(29, 1, 27);
        move(h, c, 2, 2);
        c.autonomy().setEnabled(true);
        move(h, c, 26, 26);
        owner(h, c).teleportTo(c.getX() - 3, c.getY(), c.getZ() - 3);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
        trunk(h, players, 5);
        trunk(h, free, 4);
        h.runAtTickTime(5, () -> chop(h, c, players, 1, 3));
        h.succeedWhen(() -> {
            h.assertTrue(helps(c) == 1 && standing(h, free, 1, 4) == 0, "The neighbour tree stands: " + state(c));
            h.assertTrue(standing(h, players, 4, 5) == 2, "The player's tree was chopped");
        });
    }

    /** A part stack of another wood in a full bag is no room for the neighbour tree: he does not start. */
    @GameTest(template = "empty", batch = "chop_help", timeoutTicks = 300)
    public static void withNoFreeCellHeDoesNotHelp(GameTestHelper h) {
        CompanionEntity c = trees(h);
        for (int slot = 1; slot < c.getContainerSize(); slot++) c.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
        c.setItem(0, new ItemStack(Items.BIRCH_LOG, 5));
        h.runAtTickTime(5, () -> chop(h, c, PLAYERS, 1, 3));
        noHelp(h, c);
    }

    /** «Стой» between his tree and the hand-over, when no deed of his runs: the logs stay with him. */
    @GameTest(template = "empty", batch = "chop_help", timeoutTicks = 1600)
    public static void anOrderBeforeTheHandOverEndsTheHelp(GameTestHelper h) {
        CompanionEntity c = trees(h);
        keepsTheLogs(h, c, () -> h.assertTrue(CompanionEvents.executeAction(owner(h, c), "wait", "", 1).success(), "The order was refused"));
    }

    /** He sits in the player's boat when the time to hand over comes: he does not jump out for it. */
    @GameTest(template = "empty", batch = "chop_help", timeoutTicks = 1600)
    public static void inThePlayersBoatHeDoesNotGetOutToHandOver(GameTestHelper h) {
        CompanionEntity c = trees(h);
        keepsTheLogs(h, c, () -> {
            Boat boat = new Boat(h.getLevel(), c.getX(), c.getY(), c.getZ());
            h.getLevel().addFreshEntity(boat);
            h.assertTrue(owner(h, c).startRiding(boat, true) && c.startRiding(boat), "Nobody got into the boat");
        });
    }

    /** His deeds keep him at his workplace and the player went off: he does not trail after him with the logs. */
    @GameTest(template = "empty", batch = "chop_help", timeoutTicks = 1600)
    public static void thePlayerGoneHeStaysAtHisWorkWithTheLogs(GameTestHelper h) {
        CompanionEntity c = trees(h);
        c.autonomy().setEnabled(true);
        keepsTheLogs(h, c, () -> {
            Vec3 away = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(30, 1, 30)));
            owner(h, c).teleportTo(away.x, away.y, away.z);
        });
    }

    /** {@code then} happens when his tree is down and he waits for the player to be through; past that pause nothing is handed over. */
    private static void keepsTheLogs(GameTestHelper h, CompanionEntity c, Runnable then) {
        h.runAtTickTime(5, () -> chop(h, c, PLAYERS, 1, 3));
        long[] since = {-1};
        int[] idle = {0};
        h.onEachTick(() -> {
            // Between two deeds of the help he is free for a second at most: three in a row are the wait for the player.
            idle[0] = !c.autonomy().running() && count(c, Items.OAK_LOG) == 4 ? idle[0] + 1 : 0;
            if (since[0] < 0 && helps(c) == 1 && idle[0] == 60) { since[0] = h.getTick(); then.run(); }
        });
        h.succeedWhen(() -> {
            h.assertTrue(since[0] >= 0 && h.getTick() - since[0] >= 700, "Looking whether he keeps the logs: " + state(c));
            // With his deeds on he may use the wood himself afterwards.
            h.assertTrue(gifts(h, Items.OAK_LOG) == 0 && (c.autonomy().enabled() || count(c, Items.OAK_LOG) == 4), "He handed the logs over: " + state(c));
        });
    }

    private static CompanionEntity trees(GameTestHelper h) {
        CompanionEntity c = setup(h);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
        trunk(h, PLAYERS, 5);
        trunk(h, FREE, 4);
        return c;
    }

    private static void trunk(GameTestHelper h, BlockPos foot, int height) {
        for (int y = 0; y < height; y++) h.setBlock(foot.above(y), Blocks.OAK_LOG);
    }

    /** The player breaks the logs of the trunk from {@code from} to {@code to} (heights), by the game's own breaking. */
    private static void chop(GameTestHelper h, CompanionEntity c, BlockPos foot, int from, int to) {
        for (int y = from; y <= to; y++)
            h.assertTrue(owner(h, c).gameMode.destroyBlock(h.absolutePos(foot.above(y - 1))), "The player could not break a log at " + y);
    }

    private static int standing(GameTestHelper h, BlockPos foot, int from, int to) {
        int logs = 0;
        for (int y = from; y <= to; y++) if (h.getBlockState(foot.above(y - 1)).is(Blocks.OAK_LOG)) logs++;
        return logs;
    }

    private static void noHelp(GameTestHelper h, CompanionEntity c) {
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() >= 200, "Looking whether he stays");
            h.assertTrue(helps(c) == 0 && !c.autonomy().running() && standing(h, FREE, 1, 4) == 4, "He took up the help: " + state(c));
        });
    }

    private static void move(GameTestHelper h, CompanionEntity c, int x, int z) {
        Vec3 at = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(x, 1, z)));
        c.moveTo(at.x, at.y, at.z);
    }

    private static long helps(CompanionEntity c) { return c.autonomy().said().stream().filter(HELP::equals).count(); }

    /** The logs he tossed to the player, still lying. */
    private static int gifts(GameTestHelper h, Item item) {
        AABB area = new AABB(h.absolutePos(BlockPos.ZERO)).expandTowards(32, 8, 32);
        return h.getLevel().getEntitiesOfClass(ItemEntity.class, area, drop -> drop.getPersistentData().getBoolean("aicompanion:gift") && drop.getItem().is(item))
                .stream().mapToInt(drop -> drop.getItem().getCount()).sum();
    }

    /** Logs on the ground that are no gift of his. */
    private static int lying(GameTestHelper h, Item item) {
        AABB area = new AABB(h.absolutePos(BlockPos.ZERO)).expandTowards(32, 8, 32);
        return h.getLevel().getEntitiesOfClass(ItemEntity.class, area, drop -> !drop.getPersistentData().getBoolean("aicompanion:gift") && drop.getItem().is(item))
                .stream().mapToInt(drop -> drop.getItem().getCount()).sum();
    }

    private static String state(CompanionEntity c) {
        return c.autonomy().deedName() + " | " + c.getLastTaskResult() + " | " + c.getStoredItemsSummary() + " | " + c.autonomy().said();
    }
}
