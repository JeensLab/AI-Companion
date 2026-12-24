package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionParkLink;
import dev.aicompanion.client.CompanionPlanGenerations;
import dev.aicompanion.client.PlannedAction;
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
    /**
     * «Подойди и дай мне хлеба», then «потом сделай два сундука» while he thinks: the plan of the first starts with a walk to the player and
     * replaces the plans. The second was promised «сделает следом», so it is done, after two such plans too.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 20)
    public static void theMessageSentAfterTheAnsweredOneStands(GameTestHelper h) {
        CompanionPlanGenerations plans = new CompanionPlanGenerations();
        long asked = plans.get(); // both messages, and a third
        h.assertTrue(plans.stands(asked), "Nothing happened, yet the first message is dropped");
        plans.byModel(asked, "come", plans::incrementAndGet); // the plan of the first message: «подойди»
        h.assertTrue(plans.get() != asked, "The plan of the first message did not replace the others");
        h.assertTrue(plans.stands(asked) && plans.dropped(asked, true, "") == null, "The answer to the first message dropped the ones sent after it");
        long first = plans.get();
        plans.byModel(asked, "follow", plans::incrementAndGet); // the plan of the second: «иди за мной»
        h.assertTrue(plans.get() == first, "The plan of the second message replaced the first one's instead of going behind it");
        plans.byModel(asked, "stop", plans::incrementAndGet); // the second says «не надо ничего»
        h.assertTrue(plans.get() != first, "A «стоп» of the model's waits for the plan it is to stop");
        h.assertTrue(plans.stands(asked), "The answer to the second message dropped the one sent after it");
        h.succeed();
    }

    /** The player's own order drops what was asked before it, and he reads so about a message he was told is done next. */
    @GameTest(template = "tall_tree", timeoutTicks = 20)
    public static void thePlayersOwnOrderDropsWhatWasAskedBeforeItAndSaysSo(GameTestHelper h) {
        CompanionPlanGenerations plans = new CompanionPlanGenerations();
        long before = plans.get();
        plans.byModel(before, "come", plans::incrementAndGet);
        long after = plans.get();
        plans.incrementAndGet(); // «стоп»
        h.assertTrue(!plans.stands(before) && !plans.stands(after), "A message sent before «стоп» is still done");
        h.assertTrue(plans.stands(plans.get()), "A message sent after «стоп» is dropped");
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
        secondAnswer(h, companion, List.of(new PlannedAction("equip_item", 0, 1, "minecraft:iron_helmet"), new PlannedAction("follow", 0, 1)),
                () -> companion.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET) && companion.isFollowing());
    }

    /** The same with a second plan that starts with the walk to the player and has work of its own: the bread is neither put aside nor cancelled. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void aSecondPlanWithAWalkFirstGoesBehindToo(GameTestHelper h) {
        CompanionEntity companion = away(h);
        secondAnswer(h, companion, List.of(new PlannedAction("come", 0, 1), new PlannedAction("craft_item", 0, 4, "minecraft:stick")),
                () -> companion.carriedCount("minecraft:stick") == 4);
    }

    private static void secondAnswer(GameTestHelper h, CompanionEntity companion, List<PlannedAction> second, BooleanSupplier secondDone) {
        var player = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        CompanionParkLink link = new CompanionParkLink();
        link.bind(h.getLevel().getServer(), companion.getOwnerId());
        CompanionPlanGenerations plans = new CompanionPlanGenerations();
        List<String> lines = CompanionStopResumeTests.spoken(h, companion);
        long asked = plans.get(); // both messages
        var bread = answered(link, plans, asked, List.of(new PlannedAction("come", 0, 1), new PlannedAction("give_items", 0, 1, "minecraft:bread")));
        boolean[] answered = {false}, early = {false};
        h.onEachTick(() -> early[0] |= secondDone.getAsBoolean() && companion.carriedCount("minecraft:bread") > 0);
        h.succeedWhen(() -> {
            boolean given = !h.getLevel().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(4), item -> item.getItem().is(Items.BREAD)).isEmpty()
                    || player.getInventory().countItem(Items.BREAD) == 1;
            if (!answered[0]) {
                h.assertTrue(companion.isWorking() && h.getTick() >= 20, "Not on his way yet");
                h.assertTrue(!bread.isDone() && companion.carriedCount("minecraft:bread") == 1, "The second answer came too late for the scene");
                answered[0] = true;
                answered(link, plans, asked, second);
            }
            h.assertTrue(bread.isDone() && given, "The bread was not given: " + bread.getNow("still at it") + " " + lines);
            h.assertTrue(secondDone.getAsBoolean(), "The second request was not done: " + companion.getLastTaskResult() + " " + lines);
            h.assertTrue(!early[0], "The second request was done before the first");
            h.assertTrue(lines.stream().noneMatch(line -> line.startsWith("Отлож")), "The first request was put aside: " + lines);
            link.close();
        });
    }

    /** The model's answer as the game takes it: a plan that starts with a priority order replaces the others first (CompanionChatScreen, CompanionActionExecutor). */
    private static CompletableFuture<String> answered(CompanionParkLink link, CompanionPlanGenerations plans, long asked, List<PlannedAction> plan) {
        boolean urgent = CompanionLocalCommands.priorityReason(plan).equals(CompanionLocalCommands.URGENT_ORDER);
        if (CompanionLocalCommands.priorityOrder(plan)) link.interrupt(plan, () -> plans.byModel(asked, plan.getFirst().type(), () -> {
            if (urgent) link.markUrgent();
            plans.incrementAndGet();
            link.cancelAll(false, false, urgent);
        }));
        long generation = plans.get();
        return link.submit(plan, "gametest-second-answer", () -> generation != plans.get());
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
