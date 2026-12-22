package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionGoOnMark;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionMemoryFlow;
import dev.aicompanion.client.CompanionParkLink;
import dev.aicompanion.client.CompanionTaskQueue;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionGoOn;
import dev.aicompanion.entity.CompanionTaskBoard;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

import static dev.aicompanion.gametest.CompanionMultitaskSupport.*;

/** «Продолжай» to one who is at work (play of 22.12): he dropped the iron he was digging for «У меня нет сохранённой цели». */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionGoOnTests {
    private static final int ORES = 4;

    private static CompanionEntity miner(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        for (int i = 0; i < ORES; i++) h.setBlock(new BlockPos(20, 1, 14 + i), Blocks.COAL_ORE);
        return companion;
    }

    /** At work with nothing put aside he says what he does; the work is the same one and is done to the end. */
    @GameTest(template = "tall_tree", batch = "go_on_work", timeoutTicks = 1200)
    public static void goOnToOneAtWorkLeavesTheWork(GameTestHelper h) {
        CompanionEntity companion = miner(h);
        var player = owner(h, companion);
        h.assertTrue(CompanionGoOn.answer(player, false) == null, "Idle, he said he had not stopped");
        CompanionParkLink link = link(h, companion);
        var report = link.submit(List.of(new PlannedAction("mine_ore", 0, ORES, "coal")), "gametest-go-on", () -> false);
        boolean[] asked = {false};
        h.succeedWhen(() -> {
            if (!asked[0]) {
                h.assertTrue(companion.hasActiveWorkOrder(), "He does not work: " + companion.getLastTaskResult());
                long work = companion.activeWorkId();
                String answer = CompanionGoOn.answer(player, true);
                h.assertTrue(answer != null && answer.startsWith("Я и не бросал. Сейчас"), "Not what he does: " + answer);
                h.assertTrue(companion.activeWorkId() == work && companion.hasActiveWorkOrder(), "The word touched his work");
                asked[0] = true;
            }
            h.assertTrue(report.isDone() && count(companion, Items.COAL) >= ORES, "Not mined: " + companion.getStoredItemsSummary() + " " + companion.getLastTaskResult());
            link.close();
        });
    }

    /** Between two steps of a plan there is no work, yet the plan runs; a long goal that was put aside gets the word instead, work or not. */
    @GameTest(template = "tall_tree", batch = "go_on_goal", timeoutTicks = 200)
    public static void goOnGoesToTheGoalPutAside(GameTestHelper h) {
        CompanionEntity companion = miner(h);
        var player = owner(h, companion);
        h.assertTrue("Я и не бросал.".equals(CompanionGoOn.answer(player, true)), "Between two steps: " + CompanionGoOn.answer(player, true));
        h.assertTrue(CompanionEvents.executeAction(player, "pursue_goal", "gear_up", 1).success(), "No long goal");
        h.assertTrue(CompanionEvents.executeAction(player, "goal_defer", "", 1).success(), "The goal was not put aside");
        var work = CompanionEvents.executeAction(player, "mine_ore", "coal", ORES);
        h.assertTrue(work.success() && companion.hasActiveWorkOrder(), "He does not work: " + work.message());
        String answer = CompanionGoOn.answer(player, true);
        h.assertTrue(answer == null, "The goal put aside was not offered the word: " + answer);
        CompanionEvents.executeAction(player, "goal_cancel", "", 1);
        h.assertTrue(CompanionGoOn.answer(player, true) != null, "Cancelled, the goal still holds the word");
        h.succeed();
    }

    /**
     * The dragon goal with all up to its portal supplied stops at what he cannot do yet. Going on would block it again at once, so the word
     * leaves the order he does now, the goal blocked or put aside. With the portal out the goal has a step to take and gets the word.
     */
    @GameTest(template = "tall_tree", batch = "go_on_stuck", timeoutTicks = 300)
    public static void goOnLeavesTheOrderForAGoalThatCannotGoOn(GameTestHelper h) {
        CompanionEntity companion = miner(h);
        var player = owner(h, companion);
        pursueDragonToThePortal(h, companion);
        String[] why = {null};
        boolean[] done = {false};
        h.onEachTick(() -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), player.getUUID());
            if (done[0] || goal.state() != CompanionAgenda.State.BLOCKED) return;
            // Idle, the word goes its usual way: the goal is taken up, stops again and he says why once more.
            if (why[0] == null) {
                why[0] = goal.reason();
                h.assertTrue(CompanionGoOn.answer(player, false) == null, "Idle, the word was not passed on to the goal");
                h.assertTrue(CompanionAgenda.resume(player, companion).success() && goal.state() == CompanionAgenda.State.ACTIVE, "The goal was not taken up");
                return;
            }
            h.assertTrue(why[0].equals(goal.reason()), "Stopped for another reason: " + goal.reason());
            done[0] = true;
            var order = CompanionEvents.executeAction(player, "mine_ore", "coal", ORES);
            h.assertTrue(order.success() && companion.hasActiveWorkOrder(), "He does not work: " + order.message());
            long work = companion.activeWorkId();
            String answer = CompanionGoOn.answer(player, true);
            h.assertTrue(answer != null && answer.startsWith("Я и не бросал."), "The order is dropped for a goal stopped at «" + goal.reason() + "»: " + answer);
            // A meal eaten and blocks laid on the way: the supplies are short again, but the goal would stop where it stopped.
            companion.setItem(1, new ItemStack(Items.COOKED_BEEF, 15));
            companion.setItem(2, new ItemStack(Items.COBBLESTONE, 60));
            answer = CompanionGoOn.answer(player, true);
            h.assertTrue(answer != null && answer.startsWith("Я и не бросал."), "The order is dropped for one meal eaten: " + answer);
            // «Стой» puts the dig aside: the word takes it up, not the goal that cannot go on.
            CompanionEvents.executeAction(player, "wait", "", 1);
            h.assertTrue(companion.activeWorkId() == 0, "«Стой» left him at work");
            var resumed = CompanionEvents.executeAction(player, "goal_resume", "", 1);
            h.assertTrue(resumed.success() && companion.hasActiveWorkOrder(), "The dig put aside is not taken up: " + resumed.message() + ", goal " + goal.state());
            work = companion.activeWorkId();
            CompanionPortalBuildTests.putOut(h);
            answer = CompanionGoOn.answer(player, true);
            h.assertTrue(answer == null, "A blocked goal with a step to take was not offered the word: " + answer);
            CompanionPortalBuildTests.litPortal(h, 2, 1, 2);
            h.assertTrue(CompanionEvents.executeAction(player, "goal_defer", "", 1).success(), "The goal was not put aside");
            answer = CompanionGoOn.answer(player, true);
            h.assertTrue(answer != null && answer.startsWith("Я и не бросал."), "The order is dropped for a goal put aside that cannot go on: " + answer);
            h.assertTrue(companion.activeWorkId() == work && companion.hasActiveWorkOrder(), "The word touched his work");
            CompanionPortalBuildTests.putOut(h);
            h.succeed();
        });
    }

    /**
     * The dig put aside goes before the stuck goal only for a bare «продолжай», also when the goal was put aside by «отложи цель»; words that
     * name the goal take the goal up. A goal with a step to take is taken up as before.
     */
    @GameTest(template = "tall_tree", batch = "go_on_named", timeoutTicks = 600)
    public static void theDigGoesBeforeAStuckGoalUnlessTheGoalIsNamed(GameTestHelper h) {
        CompanionEntity companion = miner(h);
        var player = owner(h, companion);
        pursueDragonToThePortal(h, companion);
        CompanionParkLink link = link(h, companion);
        List<String> named = new ArrayList<>(List.of("Олег, вернись к цели", "продолжай цель"));
        List<java.util.concurrent.CompletableFuture<?>> said = new ArrayList<>();
        int[] stage = {0};
        h.onEachTick(() -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), player.getUUID());
            if (stage[0] == 0 && goal.state() == CompanionAgenda.State.BLOCKED) {
                digAndStop(h, companion);
                said.add(link.submit(List.of(word(named.remove(0))), "gametest-go-on-named-" + named.size(), () -> false));
                stage[0] = 1;
            } else if (stage[0] == 1 && said.getLast().isDone()) {
                h.assertTrue(goal.state() == CompanionAgenda.State.ACTIVE && !companion.hasActiveWorkOrder(),
                        "The words for the goal took up the dig: goal " + goal.state() + ", " + companion.getLastTaskResult());
                stage[0] = named.isEmpty() ? 2 : 0;
            } else if (stage[0] == 2 && goal.state() == CompanionAgenda.State.BLOCKED) {
                h.assertTrue(CompanionEvents.executeAction(player, "goal_defer", "", 1).success(), "The goal was not put aside");
                digAndStop(h, companion);
                said.add(link.submit(List.of(word("Олег, продолжай")), "gametest-go-on-deferred", () -> false));
                stage[0] = 3;
            } else if (stage[0] == 3 && companion.hasActiveWorkOrder()) {
                CompanionEvents.executeAction(player, "wait", "", 1);
                CompanionPortalBuildTests.putOut(h);
                var resumed = CompanionEvents.executeAction(player, "goal_resume", "", 1);
                var back = CompanionAgenda.goal(h.getLevel().getServer(), player.getUUID());
                h.assertTrue(resumed.success() && !companion.hasActiveWorkOrder() && back != null && back.state() == CompanionAgenda.State.ACTIVE,
                        "A goal with a step to take was not taken up: " + resumed.message());
                link.close();
                stage[0] = 4;
            }
        });
        h.succeedWhen(() -> h.assertTrue(stage[0] == 4, "Stopped at stage " + stage[0] + ": " + companion.getLastTaskResult()));
    }

    private static PlannedAction word(String said) { return CompanionLocalCommands.action(CompanionLocalCommands.route(said, "Олег")); }

    /** A dig of coal, put aside by «стой». */
    private static void digAndStop(GameTestHelper h, CompanionEntity companion) {
        var order = CompanionEvents.executeAction(owner(h, companion), "mine_ore", "coal", ORES);
        h.assertTrue(order.success() && companion.hasActiveWorkOrder(), "He does not work: " + order.message());
        CompanionEvents.executeAction(owner(h, companion), "wait", "", 1);
        h.assertTrue(!companion.hasActiveWorkOrder(), "«Стой» left him at work");
    }

    /** The dragon goal with all supplied and the portal lit: its next step is one he cannot do yet. */
    private static void pursueDragonToThePortal(GameTestHelper h, CompanionEntity companion) {
        Item[] bag = {Items.DIAMOND_SWORD, Items.COOKED_BEEF, Items.COBBLESTONE, Items.FLINT_AND_STEEL, Items.WATER_BUCKET};
        for (int i = 0; i < bag.length; i++) companion.setItem(i, new ItemStack(bag[i], Math.min(64, new ItemStack(bag[i]).getMaxStackSize())));
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_PICKAXE));
        companion.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
        companion.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        companion.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS));
        companion.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.DIAMOND_BOOTS));
        CompanionPortalBuildTests.litPortal(h, 2, 1, 2);
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "pursue_goal", "defeat_ender_dragon", 0).success(), "No dragon goal");
    }

    /**
     * The plan is at its furnace and he stands beside it: the word leaves it there. The same after «стой» and «продолжай»: the rest that starts
     * with taking the smelt out ends the halt, so a second «продолжай» does not drop it.
     */
    @GameTest(template = "tall_tree", batch = "go_on_smelt", timeoutTicks = 400)
    public static void goOnLeavesThePlanAtItsFurnace(GameTestHelper h) {
        Rig rig = smeltRig(h, "gametest-go-on-smelt");
        h.succeedWhen(() -> {
            h.assertTrue(status(rig.link(), "smelt_items") == CompanionTaskQueue.Status.WAITING && !rig.companion().hasActiveWorkOrder(), "Not parked yet: " + rig.companion().getLastTaskResult());
            String answer = CompanionGoOn.answer(owner(h, rig.companion()), rig.link().tasks().stream().anyMatch(CompanionTaskQueue.View::open));
            h.assertTrue("Я и не бросал.".equals(answer), "The plan at the furnace is dropped: " + answer);
            rig.link().close();
        });
    }

    /**
     * The answer to «продолжай» said to an idle one comes late, an order queued meanwhile: the answer leaves it alone, and so it does after
     * a «стой» that queued nothing. With the queue as it was, the word resumes as ever.
     */
    @GameTest(template = "tall_tree", batch = "go_on_late", timeoutTicks = 1200)
    public static void aLateAnswerLeavesTheNewerOrder(GameTestHelper h) {
        CompanionEntity companion = miner(h);
        var player = owner(h, companion);
        CompanionParkLink link = link(h, companion);
        var asked = CompanionGoOnMark.of(0, link.newest());
        String answer = CompanionGoOn.answer(player, false);
        h.assertTrue(answer == null, "Idle, he said he had not stopped");
        var report = link.submit(List.of(new PlannedAction("mine_ore", 0, ORES, "coal")), "gametest-go-on-late", () -> false);
        int[] resumed = {0};
        Runnable resume = () -> { resumed[0]++; link.cancelAll(false); };
        asked.answered(CompanionGoOnMark.of(0, link.newest()), "", answer, said -> { }, resume);
        h.assertTrue(resumed[0] == 0, "The late answer dropped the newer order");
        var now = CompanionGoOnMark.of(0, link.newest());
        now.answered(CompanionGoOnMark.of(1, link.newest()), "", answer, said -> { }, resume);
        now.answered(CompanionGoOnMark.of(1, link.newest()), "", "Я и не бросал.", said -> resumed[0]++, resume);
        h.assertTrue(resumed[0] == 0, "An answer from before «стой» was acted on");
        now.answered(CompanionGoOnMark.of(0, link.newest()), "", answer, said -> { }, () -> resumed[0]++);
        h.assertTrue(resumed[0] == 1, "With the queue unchanged the word did not resume");
        h.succeedWhen(() -> {
            h.assertTrue(report.isDone() && count(companion, Items.COAL) >= ORES, "Not mined: " + companion.getStoredItemsSummary() + " " + companion.getLastTaskResult());
            link.close();
        });
    }

    /**
     * What leaves the queue as it was and is newer all the same: an order still on its way to the model, «/companion stop» and a button of
     * the tasks window, which act on the server alone. A late answer acts on none of them.
     */
    @GameTest(template = "tall_tree", batch = "go_on_newer", timeoutTicks = 100)
    public static void aLateAnswerLeavesANewerWordCommandOrButton(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        var player = owner(h, companion);
        var server = player.getServer();
        List<Runnable> newer = List.of(
                () -> CompanionMemoryFlow.playerSaid("Накопай угля", null),
                () -> server.getCommands().performPrefixedCommand(player.createCommandSourceStack(), "companion stop"),
                () -> CompanionTaskBoard.control(player, null, "resume_goal"));
        List<String> acted = new ArrayList<>();
        for (int i = 0; i < newer.size(); i++) {
            var asked = CompanionGoOnMark.of(0, 0);
            newer.get(i).run();
            String what = List.of("an order to the model", "/companion stop", "a button").get(i);
            asked.answered(CompanionGoOnMark.of(0, 0), "", null, said -> { }, () -> acted.add(what));
        }
        h.assertTrue(acted.isEmpty(), "The late answer resumed over " + acted);
        h.succeed();
    }

    /** «Стой», «продолжай», «продолжай» while the smelt of the plan cooks: the first takes the rest up, the second leaves it alone. */
    @GameTest(template = "tall_tree", batch = "go_on_twice", timeoutTicks = 600)
    public static void aSecondGoOnLeavesThePlanTheFirstTookUp(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        var player = owner(h, companion);
        h.setBlock(new BlockPos(19, 1, 16), Blocks.FURNACE);
        companion.setItem(0, new ItemStack(Items.BEEF, 4)); companion.setItem(1, new ItemStack(Items.COAL, 2));
        CompanionParkLink link = link(h, companion);
        link.submit(List.of(new PlannedAction("smelt_items", 0, 4, "minecraft:beef"), new PlannedAction("mine_ore", 0, ORES, "coal")), "gametest-go-on-twice", () -> false);
        long[] at = {-1, -1};
        h.succeedWhen(() -> {
            long now = h.getTick();
            if (at[0] < 0) {
                h.assertTrue(!companion.batches().summaries().isEmpty() && !companion.hasActiveWorkOrder(), "Nothing cooks yet: " + companion.getLastTaskResult());
                link.cancelAll(false, false, true);
                link.submit(List.of(new PlannedAction("wait", 1, 1)), "gametest-go-on-twice-stay", () -> false);
                at[0] = now;
            }
            if (at[1] < 0) {
                h.assertTrue(now - at[0] >= 40, "Standing after «стой»");
                h.assertTrue(CompanionGoOn.answer(player, false) == null, "After «стой» the word was not for the plan");
                link.submit(List.of(new PlannedAction("goal_resume", 0, 1)), "gametest-go-on-twice-resume", () -> false);
                at[1] = now;
            }
            h.assertTrue(now - at[1] >= 20, "Taking the plan up");
            h.assertTrue(link.tasks().stream().anyMatch(CompanionTaskQueue.View::open), "The plan is over too soon");
            String answer = CompanionGoOn.answer(player, true);
            h.assertTrue(answer != null && answer.startsWith("Я и не бросал."), "The second word drops the plan: " + answer);
            link.close();
        });
    }

    /** «Иди сюда» puts the rest of a plan aside and the walk is work: the word is for the plan, not for the walk. After «стой» it is for him. */
    @GameTest(template = "tall_tree", batch = "go_on_rest", timeoutTicks = 1200)
    public static void goOnGoesToThePlanACallPutAside(GameTestHelper h) {
        CompanionEntity companion = miner(h);
        var player = owner(h, companion);
        CompanionParkLink link = link(h, companion);
        link.submit(List.of(new PlannedAction("mine_ore", 0, ORES, "coal"), new PlannedAction("craft_item", 0, 4, "minecraft:torch")), "gametest-go-on-rest", () -> false);
        long[] called = {-1};
        h.succeedWhen(() -> {
            if (called[0] < 0) {
                h.assertTrue(count(companion, Items.COAL) >= 1, "Not digging yet: " + companion.getLastTaskResult());
                link.cancelAll(false, false, true);
                player.teleportTo(companion.getX() - 14, companion.getY(), companion.getZ());
                link.submit(List.of(new PlannedAction("come", 0, 1)), "gametest-go-on-come", () -> false);
                called[0] = h.getTick();
            }
            h.assertTrue(h.getTick() - called[0] >= 25 && companion.hasActiveWorkOrder(), "He does not walk to the player: " + companion.getLastTaskResult());
            String answer = CompanionGoOn.answer(player, true);
            h.assertTrue(answer == null, "The plan put aside was not offered the word: " + answer);
            link.cancelAll(false);
            CompanionEvents.executeAction(player, "stop", "", 1);
            CompanionEvents.executeAction(player, "wait", "", 1);
            h.assertTrue(CompanionGoOn.answer(player, true) == null, "Told to stand, he said he had not stopped");
            link.close();
        });
    }

    /** A long goal that an order interrupted comes back by itself: the word leaves the order. */
    @GameTest(template = "tall_tree", batch = "go_on_interrupted", timeoutTicks = 200)
    public static void goOnLeavesTheOrderThatInterruptedTheGoal(GameTestHelper h) {
        CompanionEntity companion = miner(h);
        var player = owner(h, companion);
        h.assertTrue(CompanionEvents.executeAction(player, "pursue_goal", "gear_up", 1).success(), "No long goal");
        h.assertTrue(CompanionEvents.executeAction(player, "mine_ore", "coal", ORES).success(), "The order was refused");
        String answer = CompanionGoOn.answer(player, true);
        h.assertTrue("Я и не бросал.".equals(answer), "The order would be dropped for the goal, or the goal is named for it: " + answer);
        for (String goal : List.of("Олег, вернись к цели", "продолжай цель", "Олег, продолжай цель, а не работу")) h.assertTrue(word(goal).item().equals("long"), "Not about the goal: " + goal);
        for (String work : List.of("продолжай", "Продолжай работу", "продолжай работу, а не цель", "Продолжай работу, цель не трогай", "возобнови заказ, а цель потом"))
            h.assertTrue(word(work).type().equals("goal_resume") && word(work).item().isEmpty(), "About the goal: " + work);
        h.succeed();
    }

    /** The words that name the goal take up neither the rest of a plan put aside nor its dig, with a goal or without one; the word for the work does. */
    @GameTest(template = "tall_tree", batch = "go_on_plan", timeoutTicks = 1200)
    public static void theWordsForTheGoalLeaveThePlanPutAside(GameTestHelper h) {
        CompanionEntity companion = miner(h);
        var player = owner(h, companion);
        pursueDragonToThePortal(h, companion);
        companion.setItem(5, new ItemStack(Items.STICK, 4));
        CompanionParkLink link = link(h, companion);
        List<java.util.concurrent.CompletableFuture<?>> said = new ArrayList<>();
        long[] at = {0, 0};
        h.onEachTick(() -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), player.getUUID());
            if (at[0] == 0 && goal.state() == CompanionAgenda.State.BLOCKED) {
                link.submit(List.of(new PlannedAction("mine_ore", 0, ORES, "coal"), new PlannedAction("craft_item", 0, 4, "minecraft:torch")), "gametest-go-on-plan", () -> false);
                at[0] = 1;
            } else if (at[0] == 1 && count(companion, Items.COAL) >= 1) {
                link.cancelAll(false, false, true);
                link.submit(List.of(new PlannedAction("wait", 1, 1)), "gametest-go-on-plan-stay", () -> false);
                at[0] = 2; at[1] = h.getTick();
            } else if (at[0] == 2 && h.getTick() - at[1] >= 40) {
                said.add(link.submit(List.of(word("Олег, вернись к цели")), "gametest-go-on-plan-goal", () -> false));
                at[0] = 3;
            } else if (at[0] == 3 && said.getLast().isDone()) {
                h.assertTrue(goal.state() == CompanionAgenda.State.ACTIVE && !companion.hasActiveWorkOrder(), "The plan was taken up for the goal: goal " + goal.state() + ", " + companion.getLastTaskResult());
                h.assertTrue(CompanionEvents.executeAction(player, "goal_cancel", "", 1).success(), "The goal was not cancelled");
                said.add(link.submit(List.of(word("Олег, вернись к цели")), "gametest-go-on-plan-none", () -> false));
                at[0] = 4;
            } else if (at[0] == 4 && said.getLast().isDone()) {
                h.assertTrue(!companion.hasActiveWorkOrder() && String.valueOf(said.getLast().join()).contains("нет сохранённой цели"), "With no goal the words took up: " + said.getLast().join());
                link.submit(List.of(word("Олег, продолжай работу, а не цель")), "gametest-go-on-plan-work", () -> false);
                at[0] = 5;
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(at[0] == 5 && count(companion, Items.TORCH) >= 4, "The plan is not done: stage " + at[0] + ", " + companion.getLastTaskResult());
            link.close();
        });
    }
}
