package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionAfterStop;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionParkLink;
import dev.aicompanion.client.CompanionPlanGenerations;
import dev.aicompanion.client.CompanionTaskQueue;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Which messages still at the model are answered after an order that replaced the plans (ticket 191, point 37). */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPlanGenerationsTests {
    @GameTest(template = "empty")
    public static void earlierSpokenOrdersLeaveLaterRecordingsLive(GameTestHelper h) {
        var plans = new CompanionPlanGenerations();
        long follow = plans.beginRecording();
        long stop = plans.beginRecording();
        long stone = plans.beginRecording();
        long asked = plans.sent();
        plans.incrementAndGet(follow);
        h.assertTrue(plans.acceptsRecording(stop) && plans.acceptsRecording(stone), "Follow swallowed a later command");
        h.assertFalse(plans.stands(asked), "The old model answer survived the order");
        plans.incrementAndGet(stop);
        h.assertTrue(plans.acceptsRecording(stone), "Spoken stop swallowed the new stone order");
        h.assertFalse(plans.acceptsRecording(follow), "Follow survived the later stop");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aLaterSpokenStopWinsEvenWhenRecognisedFirst(GameTestHelper h) {
        var plans = new CompanionPlanGenerations();
        long stone = plans.beginRecording();
        long stop = plans.beginRecording();
        long next = plans.beginRecording();
        plans.incrementAndGet(stop);
        h.assertFalse(plans.acceptsRecording(stone), "The earlier recording came back after stop");
        h.assertTrue(plans.acceptsRecording(next), "The later recording was lost");
        plans.incrementAndGet();
        h.assertFalse(plans.acceptsRecording(next), "A typed stop left a recording alive");
        h.assertTrue(plans.acceptsRecording(plans.beginRecording()), "A new recording was lost after a typed stop");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void anEarlierModelAnswerDoesNotCancelSpeech(GameTestHelper h) {
        var plans = new CompanionPlanGenerations();
        long asked = plans.sent();
        long recording = plans.beginRecording();
        plans.byModel(asked, List.of(FOLLOW), reason -> plans.incrementAndGet());
        h.assertTrue(plans.get() > 0 && plans.acceptsRecording(recording), "A model answer swallowed speech");
        h.succeed();
    }

    /**
     * «Подойди и дай мне хлеба», then «потом сделай два сундука» while he thinks: the plan of the first starts with a walk to the player and
     * replaces the plans. The second was promised «сделает следом», so it is done, after two such plans too.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 20)
    public static void theMessageSentAfterTheAnsweredOneStands(GameTestHelper h) {
        CompanionPlanGenerations plans = new CompanionPlanGenerations();
        long sent = plans.sent(); // both messages, and a third
        h.assertTrue(plans.stands(sent), "Nothing happened, yet the first message is dropped");
        var walk = new CompletableFuture<String>();
        plans.byModel(sent, List.of(COME, BREAD), why -> plans.incrementAndGet()); // the plan of the first message: «подойди и дай хлеба»
        plans.taken(walk);
        long first = plans.get();
        h.assertTrue(first != 0, "The plan of the first message did not replace the others");
        h.assertTrue(plans.stands(sent) && plans.dropped(sent, true, "") == null, "The answer to the first message dropped the ones sent after it");
        plans.byModel(sent, List.of(FOLLOW), why -> plans.incrementAndGet()); // the plan of the second: «иди за мной»
        h.assertTrue(plans.get() == first, "The plan of the second message replaced the first one's instead of going behind it");
        plans.byModel(sent, List.of(new PlannedAction("stop", 0, 1)), why -> plans.incrementAndGet()); // the second says «не надо ничего»
        h.assertTrue(plans.get() != first, "A «стоп» of the model's waits for the plan it is to stop");
        h.assertTrue(plans.stands(sent), "The answer to the second message dropped the one sent after it");
        h.succeed();
    }

    /** What the first plan starts with is no matter, only which message was sent first; a message sent after that answer came is a new order, and so is one whose turn has come. */
    @GameTest(template = "tall_tree", timeoutTicks = 20)
    public static void aPlanWithNoPriorityIsNotReplacedByTheNextAnswerEither(GameTestHelper h) {
        CompanionPlanGenerations plans = new CompanionPlanGenerations();
        long sent = plans.sent(); // both messages
        var bread = new CompletableFuture<String>();
        plans.taken(bread); // the plan of the first: «дай хлеба»
        plans.byModel(sent, List.of(HELMET, FOLLOW), why -> plans.incrementAndGet());
        h.assertTrue(plans.get() == 0, "The second answer replaced the plan of the first");
        long later = plans.sent();
        plans.byModel(later, List.of(COME, STICKS), why -> plans.incrementAndGet()); // «иди ко мне», sent while he brings the bread
        h.assertTrue(plans.get() == 1, "An order given after the first plan was taken up waits for it");
        bread.complete("");
        plans.byModel(sent, List.of(COME, STICKS), why -> plans.incrementAndGet());
        h.assertTrue(plans.get() == 2, "With the first plan over, the second is held back for whatever else he does");
        h.succeed();
    }

    /** The player's own order drops what was asked before it, and he reads so about a message he was told is done next. */
    @GameTest(template = "tall_tree", timeoutTicks = 20)
    public static void thePlayersOwnOrderDropsWhatWasAskedBeforeItAndSaysSo(GameTestHelper h) {
        CompanionPlanGenerations plans = new CompanionPlanGenerations();
        long before = plans.sent();
        plans.byModel(before, List.of(COME), why -> plans.incrementAndGet());
        plans.taken(new CompletableFuture<>());
        long after = plans.sent();
        plans.incrementAndGet(); // «стоп»
        h.assertTrue(!plans.stands(before) && !plans.stands(after), "A message sent before «стоп» is still done");
        h.assertTrue(plans.stands(plans.sent()), "A message sent after «стоп» is dropped");
        h.assertTrue(plans.dropped(after, true, "сделай два сундука").contains("«сделай два сундука»"), "The promised message went without a word");
        h.assertTrue(plans.dropped(before, false, "как дела").isEmpty(), "A message that was promised nothing is announced");
        h.succeed();
    }

    /**
     * «Подойди и дай мне хлеба», then «потом надень шлем и иди за мной» while he thinks. The second answer comes a few seconds after the first, on his
     * walk to the player, and its plan starts with an order that replaces the plans too: the bread is given first all the same.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void theSecondAnswersPlanGoesBehindTheFirstOnes(GameTestHelper h) {
        CompanionEntity companion = away(h);
        secondAnswer(h, companion, List.of(HELMET, FOLLOW),
                () -> companion.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET) && companion.isFollowing());
    }

    /** The same with a second plan that starts with the walk to the player and has work of its own: the bread is neither put aside nor cancelled. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void aSecondPlanWithAWalkFirstGoesBehindToo(GameTestHelper h) {
        CompanionEntity companion = away(h);
        secondAnswer(h, companion, List.of(COME, STICKS),
                () -> companion.carriedCount("minecraft:stick") == 4);
    }

    /** «Дай мне хлеба» alone: he walks to the player to give it, and that plan starts with no priority order (review of #508). */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void theFirstPlanNeedsNoWalkInItToGoFirst(GameTestHelper h) {
        CompanionEntity companion = away(h);
        secondAnswer(h, companion, List.of(BREAD), List.of(HELMET, FOLLOW),
                () -> companion.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET) && companion.isFollowing());
    }

    private static final PlannedAction BREAD = new PlannedAction("give_items", 0, 1, "minecraft:bread"), COME = new PlannedAction("come", 0, 1),
            FOLLOW = new PlannedAction("follow", 0, 1), HELMET = new PlannedAction("equip_item", 0, 1, "minecraft:iron_helmet"),
            STICKS = new PlannedAction("craft_item", 0, 4, "minecraft:stick");

    /** «Помоги!», «иди сюда», «подожди», «убей зомби» are heeded at once whoever read them; an order with work in it is not such a call. */
    @GameTest(template = "tall_tree", timeoutTicks = 20)
    public static void aPlainCallDoesNotWaitForThePlanBeforeIt(GameTestHelper h) {
        CompanionPlanGenerations plans = new CompanionPlanGenerations();
        long sent = plans.sent();
        plans.taken(new CompletableFuture<>()); // «построй загон»
        for (String call : List.of("come", "protect", "wait", "hunt_mobs", "enter_room")) {
            String[] why = {""};
            plans.byModel(sent, List.of(new PlannedAction(call, 0, 1)), reason -> why[0] = reason);
            h.assertTrue(why[0].equals(CompanionPlanGenerations.URGENT_CALL), "«" + call + "» waits for the plan before it");
        }
        plans.byModel(sent, List.of(new PlannedAction("equip_item", 0, 1, "minecraft:iron_sword"), new PlannedAction("hunt_mobs", 0, 1), FOLLOW), reason -> plans.incrementAndGet());
        h.assertTrue(plans.get() == 1, "«Возьми меч и убей зомби» waits");
        for (var work : List.of(List.of(COME, STICKS), List.of(FOLLOW), List.of(HELMET), List.of(new PlannedAction("protect", 0, 1), BREAD)))
            plans.byModel(sent, work, reason -> h.fail(work + " did not go behind the plan before it"));
        h.succeed();
    }

    /**
     * «Дай мне хлеба», then «иди сюда» while he thinks: he comes at once, and the bread, a plan of one step, waits for «продолжай» instead of being
     * lost (review of 24.12).
     */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void aCallPutsThePlanBeforeItAside(GameTestHelper h) {
        callOverTheFirstPlan(h, List.of(BREAD), COME, "дать");
    }

    /** The same with a plan of two steps and «помоги!». */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void aCallForHelpPutsALongerPlanAside(GameTestHelper h) {
        callOverTheFirstPlan(h, List.of(COME, BREAD), new PlannedAction("protect", 0, 1), "дать");
    }

    /** «Убей зомби» is work that begins on the server: it does not cancel what was put aside for it. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void aFightLeavesWhatWasPutAsideForIt(GameTestHelper h) {
        callOverTheFirstPlan(h, List.of(BREAD), new PlannedAction("hunt_mobs", 0, 1), "дать");
    }

    private static void callOverTheFirstPlan(GameTestHelper h, List<PlannedAction> first, PlannedAction call, String named) {
        CompanionEntity companion = away(h);
        CompanionParkLink link = new CompanionParkLink();
        link.bind(h.getLevel().getServer(), companion.getOwnerId());
        CompanionPlanGenerations plans = new CompanionPlanGenerations();
        List<String> lines = CompanionStopResumeTests.spoken(h, companion);
        long sent = plans.sent(); // both messages
        var bread = answered(link, plans, sent, first);
        long[] at = {-1, -1};
        List<CompletableFuture<String>> second = new java.util.ArrayList<>();
        h.succeedWhen(() -> {
            long now = h.getTick();
            if (at[0] < 0) {
                h.assertTrue(companion.isWorking() && now >= 20, "Not on his way yet");
                h.assertTrue(!bread.isDone(), "The call came too late for the scene");
                second.add(answered(link, plans, sent, List.of(call)));
                at[0] = now;
            }
            if (at[1] < 0) {
                h.assertTrue(now - at[0] >= 60 && second.getFirst().isDone(), "The call is not answered yet: " + lines);
                h.assertTrue(companion.carriedCount("minecraft:bread") == 1, "The bread was given before the call was heeded");
                h.assertTrue(lines.stream().anyMatch(line -> line.startsWith("Отложил: ") && line.contains(named)), "What was put aside is not told: " + lines);
                h.assertTrue(lines.stream().noneMatch(line -> line.contains("отменяю")), "The call cancelled what was put aside for it: " + lines);
                link.submit(List.of(new PlannedAction("goal_resume", 0, 1)), "gametest-call-go-on", () -> false);
                at[1] = now;
            }
            h.assertTrue(companion.carriedCount("minecraft:bread") == 0, "«Продолжай» did not bring the bread: " + companion.getLastTaskResult() + " " + lines);
            link.close();
        });
    }

    /** «Построй загон» put aside with a dig, then an order with work: he names all he drops in the one line that is over his head. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void anOrderNamesAllItDropsInOneLine(GameTestHelper h) {
        CompanionEntity companion = away(h);
        companion.setItem(11, new ItemStack(Items.STONE_PICKAXE));
        for (int z = 6; z < 14; z++) h.setBlock(new BlockPos(9, 1, z), Blocks.STONE);
        CompanionParkLink link = new CompanionParkLink();
        link.bind(h.getLevel().getServer(), companion.getOwnerId());
        List<String> lines = CompanionStopResumeTests.spoken(h, companion);
        link.submit(List.of(new PlannedAction("gather_stone", 0, 6)), "gametest-drops", () -> false);
        link.submit(List.of(new PlannedAction("build_pen", 0, 1)), "gametest-drops", () -> false);
        link.submit(List.of(new PlannedAction("set_home", 0, 1)), "gametest-drops", () -> false);
        long[] at = {-1, -1};
        h.succeedWhen(() -> {
            if (at[0] < 0) {
                h.assertTrue(companion.carriedCount("minecraft:cobblestone") >= 1, "Not digging yet: " + companion.getLastTaskResult());
                link.markUrgent();
                link.cancelAll(false, false, true);
                link.submit(List.of(new PlannedAction("wait", 1, 1)), "gametest-drops-wait", () -> false);
                at[0] = h.getTick();
            }
            if (at[1] < 0) {
                h.assertTrue(h.getTick() - at[0] >= 60, "Standing after «стой»");
                String told = lines.stream().filter(line -> line.startsWith("Отложил: ")).findFirst().orElse("");
                h.assertTrue(told.contains("загон") && !told.contains("дом"), "«Тут наш дом» waits for «продолжай», or the pen does not: " + lines);
                link.submit(List.of(STICKS), "gametest-drops-order", () -> false);
                at[1] = h.getTick();
            }
            var dropped = lines.stream().filter(line -> line.contains("отменяю")).toList();
            h.assertTrue(dropped.size() == 1 && dropped.getFirst().contains("загон") && dropped.getFirst().contains("кам"), "Not all that is dropped is named: " + lines);
            link.close();
        });
    }

    /**
     * «Стоп. А теперь надень шлем» at the stone, with a long goal behind it. The order replaces the plans, so said at once it would drop the stop with them
     * and the goal would come back by itself: it goes on when the stop is carried out. The dig is over, the goal is held, the helmet is on.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void theOrderAfterAStopGoesOnWhenHeHasStopped(GameTestHelper h) { orderAfterAHalt(h, "Олег, стоп. А теперь надень шлем", "stop"); }

    /** The same after a «стой»: he stands first, then the helmet, and the dig put aside for the word does not come back by itself. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void theOrderAfterAStayGoesOnWhenHeStands(GameTestHelper h) { orderAfterAHalt(h, "Олег, стой. А теперь надень шлем", "wait"); }

    private static void orderAfterAHalt(GameTestHelper h, String phrase, String halt) {
        CompanionEntity companion = away(h);
        var server = h.getLevel().getServer();
        companion.setItem(11, new ItemStack(Items.STONE_PICKAXE));
        for (int z = 6; z < 14; z++) h.setBlock(new BlockPos(9, 1, z), Blocks.STONE);
        h.assertTrue(CompanionEvents.executeAction(server.getPlayerList().getPlayer(companion.getOwnerId()), "pursue_goal", "gear_up", 1).success(), "No long goal");
        CompanionParkLink link = new CompanionParkLink();
        link.bind(server, companion.getOwnerId());
        CompanionPlanGenerations plans = new CompanionPlanGenerations();
        var dig = link.submit(List.of(new PlannedAction("gather_stone", 0, 6)), "gametest-after-stop", () -> plans.get() != 0);
        long[] stopped = {-1, -1};
        boolean[] told = {false};
        h.succeedWhen(() -> {
            if (!told[0]) {
                h.assertTrue(companion.carriedCount("minecraft:cobblestone") >= 1, "Not digging yet: " + companion.getLastTaskResult());
                var said = CompanionAfterStop.split(phrase, "Олег");
                h.assertTrue(said != null, "The order after the stop is not heard");
                told[0] = true;
                ordered(link, plans, said.stop());
                link.stopped().whenComplete((report, error) -> { stopped[0] = h.getTick(); stopped[1] = stones(h); ordered(link, plans, said.order()); });
            }
            h.assertTrue(link.tasks().stream().anyMatch(task -> task.steps().getFirst().type().equals("equip_item") && task.status() == CompanionTaskQueue.Status.COMPLETED)
                    && companion.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET), "The helmet is not on: " + link.tasks());
            h.assertTrue(link.tasks().stream().anyMatch(task -> task.steps().getFirst().type().equals(halt) && task.status() == CompanionTaskQueue.Status.COMPLETED), "The stop was dropped for the order after it: " + link.tasks());
            h.assertTrue(CompanionAgenda.goal(server, companion.getOwnerId()).state() == CompanionAgenda.State.HELD, "The goal comes back by itself after a halt: " + CompanionAgenda.goal(server, companion.getOwnerId()).state());
            h.assertTrue(h.getTick() - stopped[0] >= 40, "Whether he digs on");
            h.assertTrue(dig.isDone() && stones(h) == stopped[1] && stopped[1] >= 3, "He digs on after the stop: " + stopped[1] + " stones, then " + stones(h));
            link.close();
        });
    }

    private static int stones(GameTestHelper h) {
        int left = 0;
        for (int z = 6; z < 14; z++) if (h.getBlockState(new BlockPos(9, 1, z)).is(Blocks.STONE)) left++;
        return left;
    }

    /** A direct order as the chat takes it: one that replaces the plans drops them first (CompanionChatScreen, CompanionActionExecutor). */
    private static void ordered(CompanionParkLink link, CompanionPlanGenerations plans, String phrase) {
        String command = CompanionLocalCommands.route(phrase, "Олег");
        List<PlannedAction> plan = CompanionLocalCommands.actions(command);
        boolean urgent = CompanionLocalCommands.URGENT_ORDER.equals(CompanionLocalCommands.cancelReason(phrase, command));
        if (CompanionLocalCommands.cancelsPlans(command)) link.interrupt(plan, () -> { if (urgent) link.markUrgent(); plans.incrementAndGet(); link.cancelAll(false, false, urgent); });
        long generation = plans.get();
        link.submit(plan, "gametest-after-stop", () -> generation != plans.get());
    }

    private static void secondAnswer(GameTestHelper h, CompanionEntity companion, List<PlannedAction> second, BooleanSupplier secondDone) {
        secondAnswer(h, companion, List.of(new PlannedAction("come", 0, 1), BREAD), second, secondDone);
    }

    private static void secondAnswer(GameTestHelper h, CompanionEntity companion, List<PlannedAction> first, List<PlannedAction> second, BooleanSupplier secondDone) {
        var player = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        CompanionParkLink link = new CompanionParkLink();
        link.bind(h.getLevel().getServer(), companion.getOwnerId());
        CompanionPlanGenerations plans = new CompanionPlanGenerations();
        List<String> lines = CompanionStopResumeTests.spoken(h, companion);
        long sent = plans.sent(); // both messages
        var bread = answered(link, plans, sent, first);
        boolean[] answered = {false}, early = {false};
        h.onEachTick(() -> early[0] |= secondDone.getAsBoolean() && companion.carriedCount("minecraft:bread") > 0);
        h.succeedWhen(() -> {
            boolean given = !h.getLevel().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(4), item -> item.getItem().is(Items.BREAD)).isEmpty()
                    || player.getInventory().countItem(Items.BREAD) == 1;
            if (!answered[0]) {
                h.assertTrue(companion.isWorking() && h.getTick() >= 20, "Not on his way yet");
                h.assertTrue(!bread.isDone() && companion.carriedCount("minecraft:bread") == 1, "The second answer came too late for the scene");
                answered[0] = true;
                answered(link, plans, sent, second);
            }
            h.assertTrue(bread.isDone() && given, "The bread was not given: " + bread.getNow("still at it") + " " + lines);
            h.assertTrue(secondDone.getAsBoolean(), "The second request was not done: " + companion.getLastTaskResult() + " " + lines);
            h.assertTrue(!early[0], "The second request was done before the first");
            h.assertTrue(lines.stream().noneMatch(line -> line.startsWith("Отлож")), "The first request was put aside: " + lines);
            link.close();
        });
    }

    /** The model's answer as the game takes it: a plan that starts with a priority order replaces the others first (CompanionChatScreen, CompanionActionExecutor). */
    private static CompletableFuture<String> answered(CompanionParkLink link, CompanionPlanGenerations plans, long sent, List<PlannedAction> plan) {
        if (CompanionLocalCommands.priorityOrder(plan)) link.interrupt(plan, () -> plans.byModel(sent, plan, reason -> {
            boolean call = reason.equals(CompanionPlanGenerations.URGENT_CALL), urgent = call || reason.equals(CompanionLocalCommands.URGENT_ORDER);
            if (urgent) link.markUrgent(call);
            plans.incrementAndGet();
            link.cancelAll(false, false, urgent);
        }));
        long generation = plans.get();
        var report = link.submit(plan, "gametest-second-answer", () -> generation != plans.get());
        plans.taken(report);
        return report;
    }

    /** He stands a walk of a few seconds off the player, with a loaf, a helmet and two planks. */
    private static CompanionEntity away(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 6, 1, 6);
        var player = h.makeMockServerPlayerInLevel();
        player.teleportTo(companion.getX() + 18, companion.getY(), companion.getZ() + 18);
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        companion.setItem(8, new ItemStack(Items.BREAD));
        companion.setItem(9, new ItemStack(Items.IRON_HELMET));
        companion.setItem(10, new ItemStack(Items.OAK_PLANKS, 2));
        return companion;
    }
}
