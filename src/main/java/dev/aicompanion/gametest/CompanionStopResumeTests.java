package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionParkLink;
import dev.aicompanion.client.CompanionPlanRequirements;
import dev.aicompanion.client.CompanionReply;
import dev.aicompanion.client.CompanionTaskQueue;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionFurnaceBatches;
import dev.aicompanion.entity.CompanionGoals;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import static dev.aicompanion.gametest.CompanionMultitaskSupport.*;

import java.util.List;

/** «Стой» in the middle of a smelt, then «продолжай» or «забери своё железо»: he goes back for what he left in the furnace (play of 30.11). */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionStopResumeTests {
    /** «Продолжай» after «стой» sends him for the smelt still cooking; he waits it out at the furnace and tells what he took. */
    @GameTest(template = "tall_tree", batch = "stop_resume", timeoutTicks = 3600)
    public static void resumeAfterStayCollectsTheSmelt(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        BlockPos furnace = new BlockPos(19, 1, 16); h.setBlock(furnace, Blocks.FURNACE);
        companion.setItem(0, new ItemStack(Items.BEEF, 4)); companion.setItem(1, new ItemStack(Items.COAL, 2));
        CompanionParkLink link = link(h, companion);
        link.submit(List.of(new PlannedAction("smelt_items", 0, 4, "minecraft:beef")), "gametest-stop-resume", () -> false);
        int[] stage = {0};
        h.succeedWhen(() -> {
            if (stage[0] == 0) {
                h.assertTrue(status(link, "smelt_items") == CompanionTaskQueue.Status.WAITING, "Not parked yet: " + companion.getLastTaskResult());
                link.cancelAll(false);
                h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "wait", "", 1).success(), "«Стой» was refused");
                var batch = batchState(companion);
                h.assertTrue(batch != null && batch.orphan() && batch.status() == CompanionFurnaceBatches.Status.WAITING, "Not an orphan still cooking: " + batch);
                var resumed = CompanionEvents.executeAction(owner(h, companion), "goal_resume", "", 1);
                h.assertTrue(resumed.status() == dev.aicompanion.entity.CompanionActionResult.Status.ACCEPTED, "«Продолжай» did not send him: " + resumed.message());
                stage[0] = 1;
            }
            h.assertTrue(count(companion, Items.COOKED_BEEF) == 4 && container(h, furnace).isEmpty() && companion.batches().summaries().isEmpty(),
                    "Not collected: " + companion.getStoredItemsSummary() + " " + companion.getLastTaskResult());
            h.assertTrue(companion.autonomyLine().contains("забрал 4"), "He did not tell the end: " + companion.autonomy().said());
            link.close();
        });
    }

    /**
     * «Забери своё …» through the queue while the orphan still cooks: he stands by it and takes it, it is not parked again as a smelt he just
     * loaded (review); another product named finds nothing.
     */
    // Its own batch: link() closes the queue of any other test that runs beside it.
    @GameTest(template = "tall_tree", batch = "stop_resume_collect", timeoutTicks = 3600)
    public static void collectOrderStandsByCookingOrphan(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        BlockPos furnace = new BlockPos(19, 1, 16); h.setBlock(furnace, Blocks.FURNACE);
        companion.setItem(0, new ItemStack(Items.BEEF, 4)); companion.setItem(1, new ItemStack(Items.COAL, 2));
        CompanionParkLink link = link(h, companion);
        link.submit(List.of(new PlannedAction("smelt_items", 0, 4, "minecraft:beef")), "gametest-stop-collect", () -> false);
        java.util.concurrent.CompletableFuture<?>[] order = {null};
        h.succeedWhen(() -> {
            if (order[0] == null) {
                h.assertTrue(status(link, "smelt_items") == CompanionTaskQueue.Status.WAITING, "Not parked yet: " + companion.getLastTaskResult());
                link.cancelAll(false);
                h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "wait", "", 1).success(), "«Стой» was refused");
                var other = CompanionEvents.executeAction(owner(h, companion), "collect_smelt", "minecraft:iron_ingot", 1);
                h.assertTrue(!other.success(), "He went for iron that is not there: " + other.message());
                order[0] = link.submit(List.of(new PlannedAction("collect_smelt", 0, 1, "minecraft:cooked_beef")), "gametest-stop-collect-order", () -> false);
            }
            h.assertTrue(companion.batches().summaries().stream().noneMatch(b -> !b.orphan()), "Parked again as the order's: " + companion.batches().summaries());
            h.assertTrue(count(companion, Items.COOKED_BEEF) == 4 && container(h, furnace).isEmpty() && companion.batches().summaries().isEmpty() && order[0].isDone(),
                    "Not collected: " + companion.getStoredItemsSummary() + " " + companion.getLastTaskResult());
            h.assertTrue(!String.valueOf(companion.getLastTaskResult()).contains("Заложил"), "Told a smelt he did not load: " + companion.getLastTaskResult());
            link.close();
        });
    }

    private static final int STONE_WANTED = 6, STONE_EXTRA = 4;

    /**
     * «Стой» in the dig of a plan «stone, then slabs»: the rest of the plan is put aside. «За мной» only follows, nothing is dug; «продолжай»
     * digs what was left and makes the slabs: the vein loses exactly the stone asked for (play of 30.11).
     */
    @GameTest(template = "tall_tree", batch = "stop_resume_plan", timeoutTicks = 3600)
    public static void stayMidPlanThenResumeFinishesThePlanOnce(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        for (int z = 16; z < 16 + STONE_WANTED + STONE_EXTRA; z++) h.setBlock(new BlockPos(20, 1, z), Blocks.STONE);
        BlockPos bench = new BlockPos(14, 1, 16); h.setBlock(bench, Blocks.CRAFTING_TABLE); companion.rememberPlaced(h.absolutePos(bench));
        CompanionParkLink link = new CompanionParkLink();
        link.bind(h.getLevel().getServer(), companion.getOwnerId());
        link.submit(List.of(new PlannedAction("gather_stone", 0, STONE_WANTED), new PlannedAction("craft_item", 0, 6, "minecraft:cobblestone_slab")),
                "gametest-stop-plan", () -> false);
        long[] at = {-1, -1, -1};
        int[] vein = {-1};
        h.succeedWhen(() -> {
            long now = h.getTick();
            if (at[0] < 0) {
                h.assertTrue(count(companion, Items.COBBLESTONE) >= 2, "Not digging yet: " + companion.getLastTaskResult());
                link.cancelAll(false, false, true);
                link.submit(List.of(new PlannedAction("wait", 1, 1)), "gametest-stop-plan-stay", () -> false);
                at[0] = now;
            }
            if (at[1] < 0) {
                h.assertTrue(now - at[0] >= 60, "Standing after «стой»");
                link.submit(List.of(new PlannedAction("follow", 0, 1)), "gametest-stop-plan-follow", () -> false);
                vein[0] = stoneLeft(h);
                at[1] = now;
            }
            if (at[2] < 0) {
                h.assertTrue(stoneLeft(h) == vein[0] && count(companion, Items.COBBLESTONE_SLAB) == 0,
                        "«За мной» went on with the plan: vein " + vein[0] + " -> " + stoneLeft(h) + " " + companion.getLastTaskResult());
                h.assertTrue(now - at[1] >= 100, "Following after «за мной»");
                link.submit(List.of(new PlannedAction("goal_resume", 0, 1)), "gametest-stop-plan-resume", () -> false);
                at[2] = now;
            }
            h.assertTrue(count(companion, Items.COBBLESTONE_SLAB) == 6, "Slabs not made: " + companion.getStoredItemsSummary() + " " + companion.getLastTaskResult());
            h.assertTrue(stoneLeft(h) == STONE_EXTRA && count(companion, Items.COBBLESTONE) == STONE_WANTED - 3,
                    "Not dug once: vein " + stoneLeft(h) + ", bag " + companion.getStoredItemsSummary());
            link.close();
        });
    }

    /**
     * «Стой» while the smelt of a plan «steaks, then stone» cooks: «продолжай» takes the steaks out of the furnace, smelts nothing again and digs
     * the stone.
     */
    @GameTest(template = "tall_tree", batch = "stop_resume_smelt", timeoutTicks = 3600)
    public static void stayWhileThePlansSmeltCooksThenResumeCollectsIt(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        companion.setItem(0, new ItemStack(Items.BEEF, 4)); companion.setItem(1, new ItemStack(Items.COAL, 2));
        BlockPos furnace = new BlockPos(19, 1, 13); h.setBlock(furnace, Blocks.FURNACE);
        for (int z = 16; z < 16 + STONE_WANTED + STONE_EXTRA; z++) h.setBlock(new BlockPos(20, 1, z), Blocks.STONE);
        CompanionParkLink link = new CompanionParkLink();
        link.bind(h.getLevel().getServer(), companion.getOwnerId());
        link.submit(List.of(new PlannedAction("smelt_items", 0, 4, "minecraft:beef"), new PlannedAction("gather_stone", 0, 2)), "gametest-stop-smelt", () -> false);
        long[] at = {-1, -1};
        h.succeedWhen(() -> {
            long now = h.getTick();
            if (at[0] < 0) {
                h.assertTrue(batchState(companion) != null && count(companion, Items.BEEF) == 0, "Not loaded yet: " + companion.getLastTaskResult());
                link.cancelAll(false, false, true);
                link.submit(List.of(new PlannedAction("wait", 1, 1)), "gametest-stop-smelt-stay", () -> false);
                at[0] = now;
            }
            if (at[1] < 0) {
                h.assertTrue(now - at[0] >= 60, "Standing after «стой»");
                link.submit(List.of(new PlannedAction("goal_resume", 0, 1)), "gametest-stop-smelt-resume", () -> false);
                at[1] = now;
            }
            h.assertTrue(count(companion, Items.COOKED_BEEF) == 4 && container(h, furnace).isEmpty() && companion.batches().summaries().isEmpty(),
                    "Steaks not collected: " + companion.getStoredItemsSummary() + " " + companion.getLastTaskResult());
            h.assertTrue(STONE_WANTED + STONE_EXTRA - stoneLeft(h) == 2, "Stone not dug as asked: " + stoneLeft(h) + " left, " + companion.getLastTaskResult());
            h.assertTrue(!String.valueOf(companion.getLastTaskResult()).contains("Не выполнено"), "The rest failed: " + companion.getLastTaskResult());
            link.close();
        });
    }

    /**
     * «Стой» while the plan waits at its furnace for the steaks the next step needs (the task parked, not running): the rest is put aside all
     * the same, and «продолжай» collects the steaks and goes on (review).
     */
    @GameTest(template = "tall_tree", batch = "stop_resume_waiting", timeoutTicks = 3600)
    public static void stayWhileThePlanWaitsAtItsFurnaceKeepsTheRest(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItem(0, new ItemStack(Items.BEEF, 4)); companion.setItem(1, new ItemStack(Items.COAL, 2));
        BlockPos furnace = new BlockPos(19, 1, 13); h.setBlock(furnace, Blocks.FURNACE);
        CompanionParkLink link = new CompanionParkLink();
        link.bind(h.getLevel().getServer(), companion.getOwnerId());
        link.submit(List.of(new PlannedAction("smelt_items", 0, 4, "minecraft:beef"), new PlannedAction("verify_item", 0, 4, "minecraft:cooked_beef")),
                "gametest-stop-waiting", () -> false);
        List<String> lines = spoken(h, companion);
        long[] at = {-1, -1};
        h.succeedWhen(() -> {
            long now = h.getTick();
            if (at[0] < 0) {
                h.assertTrue(status(link, "smelt_items") == CompanionTaskQueue.Status.WAITING, "Not waiting at the furnace yet: " + companion.getLastTaskResult());
                link.cancelAll(false, false, true);
                link.submit(List.of(new PlannedAction("wait", 1, 1)), "gametest-stop-waiting-stay", () -> false);
                at[0] = now;
            }
            if (at[1] < 0) {
                h.assertTrue(now - at[0] >= 60, "Standing after «стой»");
                h.assertTrue(String.valueOf(lines).contains("Отложил:"), "Nothing put aside: " + lines);
                link.submit(List.of(new PlannedAction("goal_resume", 0, 1)), "gametest-stop-waiting-resume", () -> false);
                at[1] = now;
            }
            h.assertTrue(String.valueOf(lines).contains("Продолжаю:"), "The rest did not go on: " + lines);
            h.assertTrue(count(companion, Items.COOKED_BEEF) == 4 && container(h, furnace).isEmpty(), "Steaks not collected: " + companion.getStoredItemsSummary());
            link.close();
        });
    }

    /**
     * «Стой» in a dig that went on while the plan's smelt cooks: «продолжай» collects the smelt and digs only what was left, not the whole
     * count again (review).
     */
    @GameTest(template = "tall_tree", batch = "stop_resume_ahead", timeoutTicks = 3600)
    public static void stayInADigAheadOfTheSmeltDigsOnlyTheRest(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        companion.setItem(0, new ItemStack(Items.BEEF, 4)); companion.setItem(1, new ItemStack(Items.COAL, 2));
        BlockPos furnace = new BlockPos(19, 1, 13); h.setBlock(furnace, Blocks.FURNACE);
        for (int z = 16; z < 16 + STONE_WANTED + STONE_EXTRA; z++) h.setBlock(new BlockPos(20, 1, z), Blocks.STONE);
        CompanionParkLink link = new CompanionParkLink();
        link.bind(h.getLevel().getServer(), companion.getOwnerId());
        link.submit(List.of(new PlannedAction("smelt_items", 0, 4, "minecraft:beef"), new PlannedAction("gather_stone", 0, STONE_WANTED)), "gametest-stop-ahead", () -> false);
        List<String> lines = spoken(h, companion);
        java.util.concurrent.CompletableFuture<?>[] resumed = {null};
        long[] at = {-1, -1};
        h.succeedWhen(() -> {
            long now = h.getTick();
            if (at[0] < 0) {
                h.assertTrue(count(companion, Items.COBBLESTONE) >= 2 && batchState(companion) != null, "Not digging ahead yet: " + companion.getLastTaskResult());
                link.cancelAll(false, false, true);
                link.submit(List.of(new PlannedAction("wait", 1, 1)), "gametest-stop-ahead-stay", () -> false);
                at[0] = now;
            }
            if (at[1] < 0) {
                h.assertTrue(now - at[0] >= 60, "Standing after «стой»");
                resumed[0] = link.submit(List.of(new PlannedAction("goal_resume", 0, 1)), "gametest-stop-ahead-resume", () -> false);
                at[1] = now;
            }
            h.assertTrue(resumed[0].isDone(), "The rest still runs: " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.COOKED_BEEF) == 4 && container(h, furnace).isEmpty(), "Steaks not collected: " + companion.getStoredItemsSummary());
            h.assertTrue(stoneLeft(h) == STONE_EXTRA, "Not dug once: " + stoneLeft(h) + " left, " + companion.getLastTaskResult());
            h.assertTrue(String.valueOf(lines).contains("Продолжаю:"), "The rest did not go on: " + lines);
            link.close();
        });
    }

    /** «Стой», then another work order: the plan put aside is gone, «продолжай» makes no slabs and digs nothing more. */
    @GameTest(template = "tall_tree", batch = "stop_resume_drop_work", timeoutTicks = 2400)
    public static void anotherWorkOrderDropsThePlanPutAside(GameTestHelper h) {
        dropThenResume(h, new PlannedAction("gather_stone", 0, 1));
    }

    /** «Стой», then «стоп»: the plan put aside is gone as the dig would be. */
    @GameTest(template = "tall_tree", batch = "stop_resume_drop_stop", timeoutTicks = 2400)
    public static void stopDropsThePlanPutAside(GameTestHelper h) {
        dropThenResume(h, new PlannedAction("stop", 0, 1));
    }

    private static void dropThenResume(GameTestHelper h, PlannedAction order) {
        CompanionEntity companion = setup(h);
        companion.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        for (int z = 16; z < 16 + STONE_WANTED + STONE_EXTRA; z++) h.setBlock(new BlockPos(20, 1, z), Blocks.STONE);
        BlockPos bench = new BlockPos(14, 1, 16); h.setBlock(bench, Blocks.CRAFTING_TABLE); companion.rememberPlaced(h.absolutePos(bench));
        CompanionParkLink link = new CompanionParkLink();
        link.bind(h.getLevel().getServer(), companion.getOwnerId());
        link.submit(List.of(new PlannedAction("gather_stone", 0, STONE_WANTED), new PlannedAction("craft_item", 0, 6, "minecraft:cobblestone_slab")),
                "gametest-stop-drop", () -> false);
        long[] at = {-1, -1, -1};
        int[] vein = {-1};
        h.succeedWhen(() -> {
            long now = h.getTick();
            if (at[0] < 0) {
                h.assertTrue(count(companion, Items.COBBLESTONE) >= 2, "Not digging yet: " + companion.getLastTaskResult());
                link.cancelAll(false, false, true);
                link.submit(List.of(new PlannedAction("wait", 1, 1)), "gametest-stop-drop-stay", () -> false);
                at[0] = now;
            }
            if (at[1] < 0) {
                h.assertTrue(now - at[0] >= 60, "Standing after «стой»");
                link.submit(List.of(order), "gametest-stop-drop-order", () -> false);
                at[1] = now;
            }
            if (at[2] < 0) {
                h.assertTrue(now - at[1] >= 200 && !companion.isWorking(), "The order still runs: " + companion.getLastTaskResult());
                vein[0] = stoneLeft(h);
                link.submit(List.of(new PlannedAction("goal_resume", 0, 1)), "gametest-stop-drop-resume", () -> false);
                at[2] = now;
            }
            h.assertTrue(now - at[2] >= 200, "Watching after «продолжай»");
            h.assertTrue(count(companion, Items.COBBLESTONE_SLAB) == 0 && stoneLeft(h) == vein[0],
                    "The plan put aside came back: vein " + vein[0] + " -> " + stoneLeft(h) + " " + companion.getLastTaskResult());
            link.close();
        });
    }

    /** Every line he says over his head from now on. */
    static List<String> spoken(GameTestHelper h, CompanionEntity companion) {
        List<String> lines = new java.util.ArrayList<>();
        int[] serial = {companion.autonomyLineSerial()};
        h.onEachTick(() -> {
            if (companion.autonomyLineSerial() == serial[0]) return;
            serial[0] = companion.autonomyLineSerial();
            lines.add(companion.autonomyLine());
        });
        return lines;
    }

    private static int stoneLeft(GameTestHelper h) {
        int left = 0;
        for (int z = 16; z < 16 + STONE_WANTED + STONE_EXTRA; z++) if (h.getBlockState(new BlockPos(20, 1, z)).is(Blocks.STONE)) left++;
        return left;
    }

    /** The words: his «продолжай, что ты там делал» is the resume, «забери своё железо» his smelt, a bare «забери из печи» stays the take from a furnace. */
    @GameTest(template = "tall_tree", batch = "stop_resume", timeoutTicks = 200)
    public static void resumeAndCollectWords(GameTestHelper h) {
        String resume = "companion goal resume", collect = "companion collect";
        String[][] routes = {{"Всё, продолжай, что ты там делал?", resume}, {"продолжай то, что начал", resume}, {"Олег, продолжи что делал", resume},
                {"забери своё железо", collect + " minecraft:iron_ingot"}, {"Олег, забери свои слитки", collect}, {"забери плавку", collect}, {"забери свое из печи", collect},
                {"забери свою плавку, пожалуйста", collect}, {"забери своё золото из печки", collect + " minecraft:gold_ingot"}};
        for (String[] route : routes) {
            String routed = CompanionLocalCommands.route(route[0], "Олег");
            h.assertTrue(route[1].equals(routed), "«" + route[0] + "» went to " + routed + ", not " + route[1]);
        }
        for (String other : new String[] {"забери из печи", "не продолжай, что ты делал", "не продолжай работу", "забери железо из сундука", "забери своё железо из сундука",
                "забери свои слитки с земли", "забери своё"})
            h.assertTrue(!String.valueOf(CompanionLocalCommands.route(other, "Олег")).startsWith(collect) && !resume.equals(CompanionLocalCommands.route(other, "Олег")),
                    "«" + other + "» went to " + CompanionLocalCommands.route(other, "Олег"));
        var step = CompanionLocalCommands.action(collect + " minecraft:iron_ingot");
        h.assertTrue(step.type().equals("collect_smelt") && step.item().equals("minecraft:iron_ingot"), "Collect is not the smelt collection: " + step);
        CompanionEntity companion = setup(h);
        var none = CompanionEvents.executeAction(owner(h, companion), "collect_smelt", "", 1);
        h.assertTrue(!none.success() && none.message().contains("нет моей плавки"), "No smelt, yet: " + none.message());
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void resumingWorkPreservesASecondOrder(GameTestHelper h) {
        for (String[] pair : List.of(
                new String[]{"Олег, продолжай работу и добудь угля", "goal_resume", "mine_ore"},
                new String[]{"Сначала принеси камень, потом продолжи заказ", "gather_stone", "give_items", "goal_resume"},
                new String[]{"Возобнови цель и построй дом", "goal_resume", "build_house"},
                new String[]{"Сруби дерево и продолжай то, что ты делал", "gather_wood", "goal_resume"},
                new String[]{"Дай мне хлеба и продолжай работу", "give_items", "goal_resume"},
                new String[]{"Продолжай работу и подбери алмазы", "goal_resume", "pick_up"},
                new String[]{"Продолжай работу и иди домой", "goal_resume", "go_to_place"})) {
            String route = CompanionLocalCommands.route(pair[0], "Олег", item -> item == Items.BREAD ? "Хлеб" : item == Items.DIAMOND ? "Алмаз" : "?");
            h.assertTrue(route != null, "Left the resume to the model: " + pair[0]);
            var steps = CompanionLocalCommands.actions(route);
            h.assertTrue(steps.stream().map(PlannedAction::type).toList().equals(List.of(pair).subList(1, pair.length)), pair[0] + " -> " + steps);
            h.assertTrue(steps.stream().anyMatch(step -> "goal_resume".equals(step.type()) && step.item().equals(pair[0].contains("цель") ? "long" : "")),
                    "Wrong work to resume: " + steps);
        }
        for (String phrase : List.of("Продолжай работу", "Не копай больше, продолжай дело", "Возобнови заказ, а цель потом",
                "Продолжай работу, копай дальше", "Олег, продолжай работу, руби дальше", "Продолжай заказ, сделай уже эти кирки"))
            h.assertTrue("companion goal resume".equals(CompanionLocalCommands.route(phrase, "Олег")), "Lost the resume: " + phrase);
        for (String phrase : List.of("Продолжай работу и подбери 0 камня", "Подбери ноль камня и продолжай работу")) {
            String route = CompanionLocalCommands.route(phrase, "Олег", item -> item == Items.STONE ? "Камень" : "?");
            h.assertTrue("companion goal resume".equals(route), phrase + " -> " + route);
        }
        h.assertTrue("companion goal resume long".equals(CompanionLocalCommands.route("Продолжай цель", "Олег")), "Lost the long goal");
        h.assertTrue(CompanionLocalCommands.route("Если стемнеет, продолжай работу и добудь угля", "Олег") == null, "Ignored a condition");
        h.assertTrue("companion stop".equals(CompanionLocalCommands.route("Продолжай работу и добудь угля. Стоп!", "Олег")), "Ignored a stop");
        h.succeed();
    }

    @GameTest(template = "tall_tree", batch = "resume_then_coal", timeoutTicks = 2400)
    public static void aStoppedDigFinishesBeforeTheNewOrder(GameTestHelper h) { resumeWithCoal(h, false); }

    @GameTest(template = "tall_tree", batch = "coal_then_resume", timeoutTicks = 2400)
    public static void aNewOrderBeforeResumeKeepsTheStoppedPlan(GameTestHelper h) { resumeWithCoal(h, true); }

    /** No «стой» before it: the dig he is at goes on, the new order waits its turn (review of #668). */
    @GameTest(template = "tall_tree", batch = "pair_while_digging", timeoutTicks = 2400)
    public static void aPairSaidWhileHeDigsWaitsItsTurn(GameTestHelper h) {
        CompanionEntity companion = coalScene(h);
        CompanionParkLink link = dig(h, companion);
        java.util.concurrent.CompletableFuture<?>[] pair = {null};
        boolean[] early = {false};
        h.succeedWhen(() -> {
            if (pair[0] == null) {
                h.assertTrue(count(companion, Items.COBBLESTONE) >= 2, "Not digging yet");
                pair[0] = say(link, "Олег, продолжай работу и добудь угля");
            }
            early[0] |= count(companion, Items.COAL) > 0 && stoneLeft(h) != STONE_EXTRA;
            h.assertTrue(pair[0].isDone() && !early[0], "Still working, or coal before the stone: " + companion.getLastTaskResult());
            assertBothDone(h, companion);
            link.close();
        });
    }

    /** «Стой», then a pair whose first order cannot be done: the dig put aside is still saved, and «продолжай» takes it up once. */
    @GameTest(template = "tall_tree", batch = "pair_first_fails", timeoutTicks = 2400)
    public static void aFailedFirstOrderKeepsTheStoppedDig(GameTestHelper h) {
        CompanionEntity companion = coalScene(h);
        CompanionParkLink link = dig(h, companion);
        long[] stopped = {-1};
        java.util.concurrent.CompletableFuture<?>[] pair = {null, null};
        h.succeedWhen(() -> {
            stopThen(h, companion, link, stopped);
            if (pair[0] == null) pair[0] = say(link, "Дай мне хлеба и продолжай работу");
            h.assertTrue(pair[0].isDone(), "Still giving");
            if (pair[1] == null) {
                h.assertTrue(saved(companion).contains("ParkedAction"), "The stopped dig is not in the save: " + pair[0].join());
                pair[1] = say(link, "Продолжай работу");
            }
            h.assertTrue(count(companion, Items.COBBLESTONE) == STONE_WANTED && stoneLeft(h) == STONE_EXTRA,
                    "The rest was lost: " + companion.getStoredItemsSummary() + " " + companion.getLastTaskResult());
            link.close();
        });
    }

    /** While the first order runs the stopped dig stays in the save; a second «стой» in it loses neither, and neither is dug twice. */
    @GameTest(template = "tall_tree", batch = "pair_second_stop", timeoutTicks = 3600)
    public static void aSecondStopKeepsBothOrders(GameTestHelper h) {
        CompanionEntity companion = coalScene(h);
        for (int z = 20; z < 24; z++) h.setBlock(new BlockPos(15, 1, z), Blocks.COAL_ORE);
        CompanionParkLink link = dig(h, companion);
        long[] stopped = {-1}, again = {-1};
        boolean[] said = {false, false};
        h.succeedWhen(() -> {
            stopThen(h, companion, link, stopped);
            if (!said[0]) { say(link, "Добудь угля, потом продолжай работу"); said[0] = true; }
            if (again[0] < 0) {
                h.assertTrue(count(companion, Items.COAL) >= 1, "No coal yet: " + companion.getLastTaskResult());
                h.assertTrue(saved(companion).contains("ParkedAction"), "The stopped dig left the save while the coal was dug");
            }
            stopThen(h, companion, link, again);
            if (!said[1]) { say(link, "Продолжай работу"); said[1] = true; }
            assertBothDone(h, companion);
            link.close();
        });
    }

    /** The second order is the model's («20 угля» is over the local limit): the dig put aside goes on beside its plan. */
    @GameTest(template = "tall_tree", batch = "pair_by_model", timeoutTicks = 2400)
    public static void anOrderTheRouterCannotReadKeepsTheStoppedDig(GameTestHelper h) {
        CompanionEntity companion = coalScene(h);
        CompanionParkLink link = dig(h, companion);
        String phrase = "Продолжай работу и добудь 20 угля";
        for (String unread : List.of(phrase, "Продолжай работу, добудь угля и построй дом"))
            h.assertTrue(CompanionLocalCommands.route(unread, "Олег") == null, "Parsed locally: " + unread);
        long[] stopped = {-1};
        boolean[] said = {false};
        h.succeedWhen(() -> {
            stopThen(h, companion, link, stopped);
            if (!said[0]) {
                var plan = CompanionPlanRequirements.apply(phrase, new CompanionReply("", List.of(new PlannedAction("mine_ore", 0, 4, "minecraft:coal_ore")), 1));
                link.submit(plan.actions(), "gametest-pair-model", () -> false);
                said[0] = true;
            }
            assertBothDone(h, companion);
            link.close();
        });
    }

    /** The pickaxe order resumed beside a new order must not be left paused by that order. */
    @GameTest(template = "tall_tree", batch = "pair_pickaxes", timeoutTicks = 2400)
    public static void aPickaxeOrderStaysActiveAfterTheSecondOrder(GameTestHelper h) {
        pickaxesBesideCoal(h, "Возобнови заказ и добудь угля");
    }

    /** A condition or a full plan must not cost the stopped dig, and the model's plan keeps the order of the words. */
    @GameTest(template = "tall_tree", batch = "pair_model_condition", timeoutTicks = 2400)
    public static void aConditionOrAFullPlanKeepsTheStoppedDig(GameTestHelper h) {
        var coal = new PlannedAction("mine_ore", 0, 4, "minecraft:coal_ore");
        var full = CompanionPlanRequirements.apply("Продолжай работу и добудь 200 угля",
                new CompanionReply("", java.util.Collections.nCopies(12, coal), 1)).actions();
        h.assertTrue(full.isEmpty(), "A full plan must not exceed the step limit or start without the resume: " + full);
        for (String question : List.of("Когда рассветёт, продолжай работу и добудь угля",
                "Что значит «продолжай работу»? Добудь угля", "Продолжай работу, если стемнеет, а пока добудь угля")) {
            var steps = CompanionPlanRequirements.apply(question, new CompanionReply("", List.of(coal))).actions();
            h.assertTrue(steps.stream().noneMatch(step -> "goal_resume".equals(step.type())), "Unrequested resume: " + question);
        }
        var after = CompanionPlanRequirements.apply("Добудь 20 угля, потом продолжай работу", new CompanionReply("", List.of(coal), 1)).actions();
        h.assertTrue("goal_resume".equals(after.getLast().type()), "Order of the words lost: " + after);
        CompanionEntity companion = coalScene(h);
        CompanionParkLink link = dig(h, companion);
        String phrase = "Продолжай работу, а когда закончишь, добудь угля";
        h.assertTrue(CompanionLocalCommands.route(phrase, "Олег") == null, "Parsed locally: " + phrase);
        long[] stopped = {-1};
        boolean[] said = {false};
        h.succeedWhen(() -> {
            stopThen(h, companion, link, stopped);
            if (!said[0]) {
                link.submit(CompanionPlanRequirements.apply(phrase, new CompanionReply("", List.of(coal), 1)).actions(), "gametest-pair-when", () -> false);
                said[0] = true;
            }
            assertBothDone(h, companion);
            link.close();
        });
    }

    /** «Цель» said of the pickaxe order: taken up first, the order beside it would pause it again. */
    @GameTest(template = "tall_tree", batch = "pair_named_pickaxes", timeoutTicks = 2400)
    public static void aNamedResumeLeavesThePickaxeOrderActive(GameTestHelper h) {
        pickaxesBesideCoal(h, "Возобнови цель и добудь угля");
    }

    /** A long goal on hold is resumed first, so a new order that fails does not leave it on hold; a cut pair keeps the word for it. */
    @GameTest(template = "tall_tree", batch = "pair_long_goal", timeoutTicks = 1200)
    public static void aFailedNewOrderStillResumesTheHeldGoal(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        CompanionParkLink link = link(h, companion);
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "pursue_goal", "gear_up", 1).success(), "No long goal");
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "wait", "", 1).success(), "«Стой» was refused");
        h.assertTrue(goalState(h, companion) == CompanionAgenda.State.HELD, "Not held: " + goalState(h, companion));
        companion.deferPlan(List.of(new PlannedAction("mine_ore", 0, 4, "minecraft:coal_ore"),
                new PlannedAction("goal_resume", 0, 1, "", PlannedAction.BESIDE)), companion.planDeferToken());
        var rest = companion.takeDeferredPlan();
        h.assertTrue(rest.stream().anyMatch(step -> "goal_resume".equals(step.type())), "The cut pair lost the word for the goal: " + rest);
        var pair = say(link, "Продолжай работу и добудь угля"); // there is no coal here
        h.succeedWhen(() -> {
            h.assertTrue(pair.isDone(), "Still working: " + companion.getLastTaskResult());
            h.assertTrue(goalState(h, companion) != CompanionAgenda.State.HELD, "The goal stayed held: " + pair.join());
            CompanionEvents.executeAction(owner(h, companion), "goal_cancel", "", 1);
            link.close();
        });
    }

    /** A throw-out is done beside whatever runs; a resume in front of it would make it wait for the dig. */
    @GameTest(template = "empty")
    public static void aThrowOutBesideTheResumeStaysASideAct(GameTestHelper h) {
        var drop = List.of(new PlannedAction("drop_items", 0, 1, "minecraft:dirt"));
        var steps = CompanionPlanRequirements.apply("Продолжай работу и выбрось землю", new CompanionReply("", drop, 1)).actions();
        h.assertTrue(steps.equals(drop), "Put behind the queue: " + steps);
        h.succeed();
    }

    /** The dig a single «продолжай» took up runs outside the queue: a pair said meanwhile still waits for it. */
    @GameTest(template = "tall_tree", batch = "pair_after_resume", timeoutTicks = 3600)
    public static void aPairAfterASingleResumeWaitsForTheDig(GameTestHelper h) {
        CompanionEntity companion = coalScene(h);
        for (int z = 4; z < 28; z++) for (int x = 20; x < 23; x++) h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        CompanionParkLink link = link(h, companion);
        link.submit(List.of(new PlannedAction("gather_stone", 0, 64)), "gametest-pair-long-dig", () -> false);
        long[] stopped = {-1};
        boolean[] outOfOrder = {false};
        java.util.concurrent.CompletableFuture<?>[] said = {null, null};
        h.succeedWhen(() -> {
            stopThen(h, companion, link, stopped);
            if (said[0] == null) said[0] = say(link, "Продолжай работу");
            h.assertTrue(said[0].isDone(), "Not resumed yet");
            if (said[1] == null) said[1] = say(link, "Продолжай работу и добудь угля");
            outOfOrder[0] |= count(companion, Items.COAL) > 0 && count(companion, Items.COBBLESTONE) != 64;
            h.assertTrue(said[1].isDone(), "Waiting for paired order: " + companion.getStoredItemsSummary() + " " + companion.getLastTaskResult());
            h.assertTrue(!outOfOrder[0], "Coal arrived before the resumed stone order finished");
            h.assertTrue(count(companion, Items.COBBLESTONE) == 64, "Stone count " + count(companion, Items.COBBLESTONE) + " after " + said[1].join());
            h.assertTrue(count(companion, Items.COAL) == 4, "The new order was lost: " + said[1].join());
            link.close();
        });
    }

    /** The count left of a cut coal dig goes to the coal step, not to an iron one put aside before it. */
    @GameTest(template = "tall_tree", batch = "pair_two_ores", timeoutTicks = 2400)
    public static void aCutDigKeepsAnotherOresCount(GameTestHelper h) {
        CompanionEntity companion = coalScene(h);
        CompanionParkLink link = link(h, companion);
        companion.deferPlan(List.of(new PlannedAction("mine_ore", 0, 8, "minecraft:iron_ore")), companion.planDeferToken());
        say(link, "Добудь угля, потом продолжай работу");
        long[] stopped = {-1};
        java.util.List<java.util.List<PlannedAction>> taken = new java.util.ArrayList<>();
        h.succeedWhen(() -> {
            if (stopped[0] < 0) {
                h.assertTrue(count(companion, Items.COAL) >= 1, "No coal yet: " + companion.getLastTaskResult());
                link.cancelAll(false, false, true);
                link.submit(List.of(new PlannedAction("wait", 1, 1)), "gametest-two-ores-stay", () -> false);
                stopped[0] = h.getTick();
            }
            h.assertTrue(h.getTick() - stopped[0] >= 60, "Standing after «стой»");
            if (taken.isEmpty()) taken.add(companion.takeDeferredPlan()); // it is taken once
            var rest = taken.getFirst();
            h.assertTrue(rest.stream().anyMatch(step -> "minecraft:iron_ore".equals(step.item()) && step.count() == 8), "Iron count changed: " + rest);
            link.close();
        });
    }

    /** A smelt cut by «стой» is collected after the new order: taken up first it runs outside the plan and the order is turned away. */
    @GameTest(template = "tall_tree", batch = "pair_cut_smelt", timeoutTicks = 3600)
    public static void aPairAfterACutSmeltDigsFirstThenCollects(GameTestHelper h) {
        CompanionEntity companion = coalScene(h);
        BlockPos furnace = new BlockPos(19, 1, 16); h.setBlock(furnace, Blocks.FURNACE);
        companion.setItem(0, new ItemStack(Items.BEEF, 8)); companion.setItem(1, new ItemStack(Items.COAL, 1));
        CompanionParkLink link = link(h, companion);
        link.submit(List.of(new PlannedAction("smelt_items", 0, 8, "minecraft:beef")), "gametest-pair-smelt", () -> false);
        boolean[] said = {false};
        h.succeedWhen(() -> {
            if (!said[0]) {
                h.assertTrue(status(link, "smelt_items") == CompanionTaskQueue.Status.WAITING, "Not parked yet: " + companion.getLastTaskResult());
                link.cancelAll(false);
                h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "wait", "", 1).success(), "«Стой» was refused");
                say(link, "Продолжай работу и добудь угля");
                said[0] = true;
            }
            for (int z = 16; z < 20; z++) h.assertTrue(!h.getBlockState(new BlockPos(15, 1, z)).is(Blocks.COAL_ORE), "The coal was not dug: " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.COOKED_BEEF) == 8, "Not collected: " + companion.getStoredItemsSummary() + " " + companion.getLastTaskResult());
            link.close();
        });
    }

    private static CompanionAgenda.State goalState(GameTestHelper h, CompanionEntity companion) {
        return CompanionAgenda.goal(h.getLevel().getServer(), companion.getOwnerId()).state();
    }

    private static void pickaxesBesideCoal(GameTestHelper h, String phrase) {
        CompanionEntity companion = coalScene(h);
        CompanionParkLink link = link(h, companion);
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "goal_pickaxes", "", 1).success(), "No pickaxe order");
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "wait", "", 1).success(), "«Стой» was refused");
        h.assertTrue(companion.goals().state() == CompanionGoals.State.PAUSED_PLAYER, "Not paused: " + companion.goals().status());
        var pair = say(link, phrase);
        h.succeedWhen(() -> {
            h.assertTrue(pair.isDone() && count(companion, Items.COAL) == 4, "Still working: " + companion.getLastTaskResult());
            h.assertTrue(companion.goals().state() == CompanionGoals.State.ACTIVE, "The order is left at " + companion.goals().status() + " " + pair.join());
            link.close();
        });
    }

    private static CompanionEntity coalScene(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        for (int z = 16; z < 16 + STONE_WANTED + STONE_EXTRA; z++) h.setBlock(new BlockPos(20, 1, z), Blocks.STONE);
        for (int z = 16; z < 20; z++) h.setBlock(new BlockPos(15, 1, z), Blocks.COAL_ORE);
        return companion;
    }

    private static CompanionParkLink dig(GameTestHelper h, CompanionEntity companion) {
        CompanionParkLink link = link(h, companion);
        link.submit(List.of(new PlannedAction("gather_stone", 0, STONE_WANTED)), "gametest-pair-dig", () -> false);
        return link;
    }

    /** «Стой» once two of the current dig are in the bag, then the pause in which he stands; {@code at} keeps its tick. */
    private static void stopThen(GameTestHelper h, CompanionEntity companion, CompanionParkLink link, long[] at) {
        if (at[0] < 0) {
            h.assertTrue(count(companion, Items.COBBLESTONE) >= 2, "Not digging yet: " + companion.getLastTaskResult());
            link.cancelAll(false, false, true);
            link.submit(List.of(new PlannedAction("wait", 1, 1)), "gametest-pair-stay", () -> false);
            at[0] = h.getTick();
        }
        h.assertTrue(h.getTick() - at[0] >= 60, "Standing after «стой»");
    }

    /** As the chat does a local line: the plans are dropped only by a command that replaces them. */
    private static java.util.concurrent.CompletableFuture<String> say(CompanionParkLink link, String phrase) {
        String route = CompanionLocalCommands.route(phrase, "Олег", item -> item == Items.BREAD ? "Хлеб" : "?");
        var actions = CompanionLocalCommands.actions(route);
        if (CompanionLocalCommands.cancelsPlans(route)) link.interrupt(actions, () -> link.cancelAll(false));
        return link.submit(actions, "gametest-pair-said", () -> false);
    }

    private static net.minecraft.nbt.CompoundTag saved(CompanionEntity companion) {
        var tag = new net.minecraft.nbt.CompoundTag();
        companion.saveWithoutId(tag);
        return tag;
    }

    private static void assertBothDone(GameTestHelper h, CompanionEntity companion) {
        h.assertTrue(count(companion, Items.COAL) == 4 && count(companion, Items.COBBLESTONE) == STONE_WANTED && stoneLeft(h) == STONE_EXTRA,
                "Not both done once: " + companion.getStoredItemsSummary() + " " + companion.getLastTaskResult());
    }

    /** The chat's real queue, a «стой» in the dig, then both orders in one line. Each deposit is mined exactly once. */
    private static void resumeWithCoal(GameTestHelper h, boolean coalFirst) {
        CompanionEntity companion = setup(h);
        companion.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        for (int z = 16; z < 16 + STONE_WANTED + STONE_EXTRA; z++) h.setBlock(new BlockPos(20, 1, z), Blocks.STONE);
        for (int z = 16; z < 20; z++) h.setBlock(new BlockPos(15, 1, z), Blocks.COAL_ORE);
        var link = new CompanionParkLink();
        link.bind(h.getLevel().getServer(), companion.getOwnerId());
        var stone = new PlannedAction("gather_stone", 0, STONE_WANTED);
        link.submit(coalFirst ? List.of(stone, new PlannedAction("verify_item", 0, STONE_WANTED, "minecraft:cobblestone")) : List.of(stone),
                "gametest-resume-dig", () -> false);
        long[] stopped = {-1};
        int[] stoneAtStop = {-1};
        boolean[] outOfOrder = {false};
        java.util.concurrent.CompletableFuture<?>[] both = {null};
        h.succeedWhen(() -> {
            if (stopped[0] < 0) {
                h.assertTrue(count(companion, Items.COBBLESTONE) >= 2, "Not digging yet");
                link.cancelAll(false, false, true);
                link.submit(List.of(new PlannedAction("wait", 1, 1)), "gametest-resume-wait", () -> false);
                stopped[0] = h.getTick();
            }
            if (both[0] == null) {
                h.assertTrue(h.getTick() - stopped[0] >= 60, "Not stopped yet");
                String phrase = coalFirst ? "Добудь угля, потом продолжай работу" : "Олег, продолжай работу и добудь угля";
                String route = CompanionLocalCommands.route(phrase, "Олег");
                h.assertTrue(route != null, "No local plan for " + phrase);
                stoneAtStop[0] = stoneLeft(h);
                List<PlannedAction> actions = CompanionLocalCommands.actions(route);
                String refused = link.interrupt(actions, () -> link.cancelAll(false));
                h.assertTrue(refused == null, "Combined order refused: " + refused);
                both[0] = link.submit(actions, "gametest-resume-both", () -> false);
            }
            outOfOrder[0] |= coalFirst ? count(companion, Items.COAL) < 4 && stoneLeft(h) != stoneAtStop[0]
                    : count(companion, Items.COAL) > 0 && stoneLeft(h) != STONE_EXTRA;
            h.assertTrue(both[0].isDone(), "Still working: " + companion.getLastTaskResult());
            h.assertTrue(!outOfOrder[0], "The orders ran in the wrong order: " + both[0].join());
            h.assertTrue(count(companion, Items.COAL) == 4 && count(companion, Items.COBBLESTONE) == STONE_WANTED && stoneLeft(h) == STONE_EXTRA,
                    companion.getStoredItemsSummary() + " " + both[0].join());
            link.close();
        });
    }
}
