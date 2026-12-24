package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionPlanGenerations;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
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
        plans.byModel(plans::incrementAndGet); // the plan of the first message: «подойди»
        h.assertTrue(plans.stands(asked) && plans.dropped(asked, true, "") == null, "The answer to the first message dropped the ones sent after it");
        plans.byModel(plans::incrementAndGet); // the plan of the second: «иди за мной»
        h.assertTrue(plans.stands(asked), "The answer to the second message dropped the one sent after it");
        h.succeed();
    }

    /** The player's own order drops what was asked before it, and he reads so about a message he was told is done next. */
    @GameTest(template = "tall_tree", timeoutTicks = 20)
    public static void thePlayersOwnOrderDropsWhatWasAskedBeforeItAndSaysSo(GameTestHelper h) {
        CompanionPlanGenerations plans = new CompanionPlanGenerations();
        long before = plans.get();
        plans.byModel(plans::incrementAndGet);
        long after = plans.get();
        plans.incrementAndGet(); // «стоп»
        h.assertTrue(!plans.stands(before) && !plans.stands(after), "A message sent before «стоп» is still done");
        h.assertTrue(plans.stands(plans.get()), "A message sent after «стоп» is dropped");
        h.assertTrue(plans.dropped(after, true, "сделай два сундука").contains("«сделай два сундука»"), "The promised message went without a word");
        h.assertTrue(plans.dropped(before, false, "как дела").isEmpty(), "A message that was promised nothing is announced");
        h.succeed();
    }
}
