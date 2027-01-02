package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionPlanScheduler;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionObtain;
import dev.aicompanion.entity.CompanionObtain.Step;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** #105 UELYJ «Скрафти XXX в количестве N»: more than a stack is made a stack at a time, from real materials. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionCraftBatchTests {
    private static final int GROUND = 5;

    /**
     * «Скрафти 128 досок» was refused for a count over 64. The plan now carries it as steps of a stack each, the last one the
     * rest, up to 640 (Oleg 02.12, ten stacks); 641, nothing and a split beyond the plan's twelve steps stay refused.
     */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void aCraftOverAStackIsCarriedAsStacks(GameTestHelper h) {
        h.assertTrue(counts(decode(craft(128))).equals(List.of(64, 64)), "128 is not two stacks: " + decode(craft(128)));
        h.assertTrue(counts(decode(craft(100))).equals(List.of(64, 36)), "100 is not a stack and the rest: " + decode(craft(100)));
        h.assertTrue(counts(decode(craft(64))).equals(List.of(64)), "A stack was split: " + decode(craft(64)));
        List<PlannedAction> over = decode(craft(65));
        h.assertTrue(counts(over).equals(List.of(64, 1)) && over.stream().allMatch(step -> step.item().equals("minecraft:oak_planks")), "65 is not a stack and one: " + over);
        // «Скрафти мне 128 досок»: the hand-over of the same count after the craft is no reason to refuse the plan.
        List<PlannedAction> forMe = decode(craft(128) + ",{\"action\":\"give_items\",\"item\":\"minecraft:oak_planks\",\"count\":128}");
        h.assertTrue(forMe.size() == 3 && forMe.get(2).type().equals("give_items") && forMe.get(2).count() == 128, "The craft for me was not taken: " + forMe);
        h.assertTrue(rejected(craft(64) + ",{\"action\":\"give_items\",\"item\":\"minecraft:oak_planks\",\"count\":641}"), "A hand-over of 641 was taken");
        List<PlannedAction> ten = decode(craft(640));
        h.assertTrue(ten.size() == 10 && ten.stream().allMatch(step -> step.type().equals("craft_item") && step.count() == 64
                && step.item().equals("minecraft:oak_planks")), "640 is not ten stacks of planks: " + ten);
        // 0 is «всё» (CompanionWholeStockTests).
        for (int count : new int[] {641, -3}) h.assertTrue(rejected(craft(count)), count + " planks were taken");
        // Ten steps of 640 and two waits fill the plan's twelve; a third wait is a plan too long.
        String wait = ",{\"action\":\"wait\",\"seconds\":2}";
        h.assertTrue(decode(craft(640) + wait + wait).size() == CompanionPlanCodec.MAX_STEPS, "640 and two waits do not fill the plan");
        h.assertTrue(rejected(craft(640) + wait + wait + wait), "A plan of thirteen steps was taken");
        h.succeed();
    }

    /** The plan of 128 planks is made from real logs: two stacks in the bag, 32 logs spent, the three over them kept, no stop. */
    @GameTest(template = "empty", timeoutTicks = 600)
    public static void a128PlankOrderMakesTwoStacksFromRealLogs(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.OAK_LOG, 35));
        var run = CompanionPlanRunner.run(decode(craft(128)),
                new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), companion.getOwnerId(), "gametest-craft-128", () -> false));
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "The plan still runs");
            String report = run.join().report();
            h.assertTrue(!report.contains("План остановлен"), "The plan stopped: " + report);
            h.assertTrue(count(companion, Items.OAK_PLANKS) == 128 && count(companion, Items.OAK_LOG) == 3,
                    "Not 128 planks from 32 logs: " + companion.getStoredItemsSummary());
            h.assertTrue(cells(companion, Items.OAK_PLANKS) == 2, "The planks are not two stacks: " + companion.getStoredItemsSummary());
        });
    }

    /**
     * «Скрафти мне 128 досок»: the hand-over of 128 after the two stacks was refused on the server as more than a stack
     * («За раз можно добыть…») and the planks stayed with him. The run goes through the real runner, craft and give.
     */
    @GameTest(template = "empty", timeoutTicks = 800)
    public static void a128PlankOrderForTheOwnerIsHandedOver(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.OAK_LOG, 32));
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        var run = CompanionPlanRunner.run(decode(craft(128) + ",{\"action\":\"give_items\",\"item\":\"minecraft:oak_planks\",\"count\":128}"),
                new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), companion.getOwnerId(), "gametest-craft-give-128", () -> false));
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "The plan still runs");
            String report = run.join().report();
            h.assertTrue(!report.contains("План остановлен"), "The plan stopped: " + report);
            h.assertTrue(count(companion, Items.OAK_PLANKS) == 0, "Planks left with him: " + companion.getStoredItemsSummary());
            int got = owner.getInventory().countItem(Items.OAK_PLANKS) + h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                    owner.getBoundingBox().inflate(8), e -> e.getItem().is(Items.OAK_PLANKS) && e.getPersistentData().getBoolean("aicompanion:gift")).stream().mapToInt(e -> e.getItem().getCount()).sum();
            h.assertTrue(got == 128, got + " of 128 planks reached the player");
        });
    }

    /**
     * The second stack short of logs is the runner's «get it» for 128 over the 64 made: the chain gathers the logs for the 64
     * missing and crafts those 64. It crafted all 128 — refused as more than a stack, and twice what was missing. Sticks alike.
     */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void getItOverCarriedPlanksCraftsOnlyWhatIsMissing(GameTestHelper h) {
        var planks = CompanionObtain.plan(h.getLevel(), List.of(new ItemStack(Items.OAK_PLANKS, 64), new ItemStack(Items.OAK_LOG, 4)), false, "minecraft:oak_planks", 128);
        h.assertTrue(planks.steps().equals(List.of(new Step("gather_wood", "minecraft:oak_log", 12), new Step("craft_item", "minecraft:oak_planks", 64))), "Planks: " + planks);
        var sticks = CompanionObtain.plan(h.getLevel(), List.of(new ItemStack(Items.STICK, 64), new ItemStack(Items.OAK_PLANKS, 40)), false, "minecraft:stick", 128);
        h.assertTrue(sticks.steps().equals(List.of(new Step("craft_item", "minecraft:stick", 64))), "Sticks: " + sticks);
        // More than a stack missing is a craft a stack a step, as the server takes it.
        var bare = CompanionObtain.plan(h.getLevel(), List.of(), false, "minecraft:oak_planks", 128);
        h.assertTrue(bare.steps().equals(List.of(new Step("gather_wood", "minecraft:oak_log", 32), new Step("craft_item", "minecraft:oak_planks", 64),
                new Step("craft_item", "minecraft:oak_planks", 64))), "From nothing: " + bare);
        h.succeed();
    }

    /**
     * 128 planks from 20 logs: the first stack is made, the second falls short and becomes «get 128» over the 64 made; he cuts the
     * logs for the 64 missing from the trees about him and makes them. At least 128 planks at the end, the plan not stopped.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 4000)
    public static void theSecondStackShortOfLogsIsGotFromTheTrees(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= GROUND + 6; y++) {
            boolean border = x == 0 || x == 31 || z == 0 || z == 31;
            if (y <= GROUND) h.setBlock(new BlockPos(x, y, z), y == 0 || border ? Blocks.BEDROCK : y == GROUND ? Blocks.GRASS_BLOCK : Blocks.DIRT);
            else h.setBlock(new BlockPos(x, y, z), border ? Blocks.BEDROCK : Blocks.AIR);
        }
        for (int y = GROUND + 1; y <= GROUND + 5; y++)
            for (BlockPos column : List.of(new BlockPos(20, y, 12), new BlockPos(20, y, 20), new BlockPos(24, y, 16))) h.setBlock(column, Blocks.OAK_LOG);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 14, GROUND + 1, 16);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(12, GROUND + 1, 14));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setSearchRadius(32);
        companion.setItem(0, new ItemStack(Items.OAK_LOG, 20));
        var run = CompanionPlanRunner.run(decode(craft(128)),
                new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), companion.getOwnerId(), "gametest-craft-short", () -> false));
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "The plan still runs: " + companion.getLastTaskResult());
            String report = run.join().report();
            // 20 logs make 80 planks: 128 and more means the logs were cut. The axe he makes for the trees takes a few planks of
            // the first stack, and the chain makes them again, so it may end a few over 128 (131 in the run of 14.12).
            h.assertTrue(!report.contains("План остановлен") && count(companion, Items.OAK_PLANKS) >= 128,
                    "Not 128 planks: " + companion.getStoredItemsSummary() + " / " + report);
        });
    }

    private static String craft(int count) {
        return "[{\"action\":\"craft_item\",\"item\":\"minecraft:oak_planks\",\"count\":" + count + "}";
    }

    private static List<PlannedAction> decode(String steps) {
        return CompanionPlanCodec.parsePlan(JsonParser.parseString(steps.endsWith("]") ? steps : steps + "]"));
    }

    private static boolean rejected(String steps) {
        try { decode(steps); return false; } catch (RuntimeException expected) { return true; }
    }

    private static List<Integer> counts(List<PlannedAction> plan) { return plan.stream().map(PlannedAction::count).toList(); }

    private static int count(CompanionEntity companion, Item item) {
        int total = 0;
        for (int slot = 0; slot < companion.getContainerSize(); slot++) if (companion.getItem(slot).is(item)) total += companion.getItem(slot).getCount();
        return total;
    }

    private static int cells(CompanionEntity companion, Item item) {
        int cells = 0;
        for (int slot = 0; slot < companion.getContainerSize(); slot++) if (companion.getItem(slot).is(item)) cells++;
        return cells;
    }

    private static CompanionEntity spawn(GameTestHelper h) {
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 8, 1, 8);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(5, 1, 8));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setFollowing(false);
        return companion;
    }
}
