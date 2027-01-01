package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionPlanScheduler;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A chest beside the player is come up to on whatever floor it stands (task 06): «забери всё» was «Забрал 0 … нужных вещей нет»
 * when he stood a few blocks off and the cells around it had a carpet in them or a dirt path, leaves or slabs under them.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionChestNearTests {
    private static final BlockPos PLAYER = new BlockPos(10, 1, 10);
    private static final BlockPos CHEST = new BlockPos(12, 1, 10);

    /** A carpet in the cell: he stands on it. */
    @GameTest(template = "empty", timeoutTicks = 300, batch = "chest_near_carpet")
    public static void aChestInACarpetedRoomIsComeUpTo(GameTestHelper h) {
        Container chest = order(h, CHEST, () -> floor(h, Blocks.RED_CARPET, 1));
        h.succeedWhen(() -> taken(h, chest));
    }

    /** Bottom slabs: he stands in the cell above them, half a block down. */
    @GameTest(template = "empty", timeoutTicks = 300, batch = "chest_near_slab")
    public static void aChestAmongBottomSlabsIsComeUpTo(GameTestHelper h) {
        Container chest = order(h, CHEST, () -> floor(h, Blocks.OAK_SLAB, 1));
        h.succeedWhen(() -> taken(h, chest));
    }

    /** A dirt path under the cell: no sturdy face, a floor all the same (so are farmland and leaves). */
    @GameTest(template = "empty", timeoutTicks = 300, batch = "chest_near_path")
    public static void aChestBesideADirtPathIsComeUpTo(GameTestHelper h) {
        Container chest = order(h, CHEST, () -> floor(h, Blocks.DIRT_PATH, 0));
        h.succeedWhen(() -> taken(h, chest));
    }

    @GameTest(template = "empty", timeoutTicks = 300, batch = "chest_take_answer")
    public static void withdrawalIsConfirmedAfterTakingTheItems(GameTestHelper h) {
        takeBreadThroughPlan(h, true);
    }

    @GameTest(template = "empty", timeoutTicks = 300, batch = "chest_take_empty")
    public static void emptyChestIsReportedWithoutPromisingWithdrawal(GameTestHelper h) {
        takeBreadThroughPlan(h, false);
    }

    private static void takeBreadThroughPlan(GameTestHelper h, boolean stocked) {
        floor(h, Blocks.BEDROCK, 0);
        h.setBlock(CHEST, Blocks.CHEST);
        Container chest = (Container) h.getBlockEntity(CHEST);
        if (stocked) chest.setItem(3, new ItemStack(Items.BREAD, 5));
        CompanionEntity c = ownedCompanion(h);
        int breadBefore = c.countItem(Items.BREAD);
        var reply = CompanionPlanCodec.decode(JsonParser.parseString("""
                {"content":"Сейчас заберу.", "tool_calls":[{"function":{"name":"queue_companion_plan","arguments":{
                 "steps":[{"action":"take_items","item":"minecraft:bread","count":5,"location":"near_player"}]}}}]}
                """).getAsJsonObject());
        var plan = reply.actions();
        var result = CompanionPlanRunner.run(plan, new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), c.getOwnerId(), "gametest-take-answer", () -> false));
        h.succeedWhen(() -> {
            h.assertTrue(result.isDone(), "Waiting for the withdrawal");
            String summary = CompanionDialogue.summarize(plan, result.join().report());
            String speech = CompanionDialogue.heard(plan, summary, false, false);
            h.assertTrue(reply.text().isBlank(), "Promised withdrawal before checking the chest: " + reply.text());
            h.assertTrue(chest.getItem(3).isEmpty() && c.didLastTaskSucceed() == stocked, result.join().report());
            h.assertTrue(c.countItem(Items.BREAD) == breadBefore + (stocked ? 5 : 0), "Unexpected amount of bread in the bag");
            h.assertTrue(stocked ? speech.startsWith("Забрал ") : speech.contains("нужных вещей") && !speech.startsWith("Забрал "),
                    "Unexpected spoken result: " + speech);
        });
    }

    /** Walled in, open only from above: no way to it, told as such, not as a chest without the things. */
    @GameTest(template = "empty", timeoutTicks = 300, batch = "chest_near_walled")
    public static void aChestHeCannotComeUpToIsToldAsSuch(GameTestHelper h) {
        CompanionEntity[] c = new CompanionEntity[1];
        Container chest = order(h, CHEST, () -> {
            for (int dx = -1; dx <= 1; dx++) for (int dy = 0; dy <= 2; dy++) for (int dz = -1; dz <= 1; dz++)
                if (dx != 0 || dz != 0) h.setBlock(CHEST.offset(dx, dy, dz), Blocks.STONE);
        }, c);
        h.succeedWhen(() -> {
            h.assertTrue(!c[0].isGatheringTask(), "still working");
            h.assertFalse(c[0].didLastTaskSucceed(), "Done without the bread: " + c[0].getLastTaskResult());
            h.assertTrue(c[0].getLastTaskResult().contains("не получается подойти"), "Not told why: " + c[0].getLastTaskResult());
            h.assertFalse(chest.getItem(3).isEmpty(), "The bread was taken");
        });
    }

    /**
     * Five of the eight loaves in a chest he opens, three in one with a block over its lid (no one opens it): he says he took five
     * of eight and why the rest stayed, naming that chest, not «нужных вещей нет» (task 90).
     */
    @GameTest(template = "empty", timeoutTicks = 300, batch = "chest_near_lid")
    public static void theRestUnderABlockedLidIsToldAsSuch(GameTestHelper h) {
        CompanionEntity c = partly(h, () -> h.setBlock(REST.above(), Blocks.STONE));
        h.succeedWhen(() -> told(h, c, "сверху блок"));
    }

    /** The same with the rest in a chest walled in: the way to it is named as the reason. */
    @GameTest(template = "empty", timeoutTicks = 300, batch = "chest_near_rest_walled")
    public static void theRestInAChestHeCannotComeUpToIsToldAsSuch(GameTestHelper h) {
        CompanionEntity c = partly(h, () -> {
            for (int dx = -1; dx <= 1; dx++) for (int dy = 0; dy <= 2; dy++) for (int dz = -1; dz <= 1; dz++)
                if (dx != 0 || dz != 0) h.setBlock(REST.offset(dx, dy, dz), Blocks.STONE);
        });
        h.succeedWhen(() -> told(h, c, "не получается подойти"));
    }

    private static final BlockPos REST = new BlockPos(12, 1, 15);

    private static CompanionEntity partly(GameTestHelper h, Runnable shut) {
        CompanionEntity[] c = new CompanionEntity[1];
        order(h, CHEST, () -> {
            h.setBlock(REST, Blocks.CHEST);
            ((Container) h.getBlockEntity(REST)).setItem(0, new ItemStack(Items.BREAD, 3));
            shut.run();
        }, c, "minecraft:bread", 8);
        return c[0];
    }

    private static void told(GameTestHelper h, CompanionEntity c, String why) {
        String said = c.getLastTaskResult();
        h.assertTrue(!c.isGatheringTask(), "still working");
        BlockPos rest = h.absolutePos(REST);
        h.assertTrue(said.contains("Забрал 5 из 8") && said.contains(why) && said.contains(rest.getX() + ", " + rest.getY() + ", " + rest.getZ())
                && !said.contains("нужных вещей нет"), "Not told where the rest is and why: " + said);
    }

    private static void taken(GameTestHelper h, Container chest) {
        h.assertTrue(chest.getItem(3).isEmpty(), "Bread left in the chest");
    }

    private static void floor(GameTestHelper h, Block block, int y) {
        for (int x = 4; x < 17; x++) for (int z = 6; z < 17; z++) if (y == 0 || !new BlockPos(x, y, z).equals(CHEST)) h.setBlock(new BlockPos(x, y, z), block);
    }

    private static Container order(GameTestHelper h, BlockPos chestPos, Runnable scene) { return order(h, chestPos, scene, new CompanionEntity[1]); }

    /** Bread in the chest two blocks from the player; he starts four blocks off, so he has to come up to it. */
    private static Container order(GameTestHelper h, BlockPos chestPos, Runnable scene, CompanionEntity[] companion) {
        return order(h, chestPos, scene, companion, "all", 64);
    }

    private static Container order(GameTestHelper h, BlockPos chestPos, Runnable scene, CompanionEntity[] companion, String item, int count) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        scene.run();
        h.setBlock(chestPos, Blocks.CHEST);
        Container chest = (Container) h.getBlockEntity(chestPos);
        chest.setItem(3, new ItemStack(Items.BREAD, 5));
        CompanionEntity c = ownedCompanion(h);
        companion[0] = c;
        h.assertTrue(c.startWork("take_items", item, count, "near_player").success(), "Take order not accepted: " + c.getLastTaskResult());
        return chest;
    }

    private static CompanionEntity ownedCompanion(GameTestHelper h) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), PLAYER.getX() - 4, PLAYER.getY(), PLAYER.getZ() + 4);
        var player = h.makeMockServerPlayerInLevel();
        var p = h.absolutePos(PLAYER);
        player.teleportTo(p.getX() + .5, p.getY(), p.getZ() + .5);
        c.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        return c;
    }
}
