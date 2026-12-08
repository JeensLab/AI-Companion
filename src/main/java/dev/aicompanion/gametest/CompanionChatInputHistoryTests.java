package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionChatInputHistory;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionChatInputHistoryTests {
    @GameTest(template = "empty")
    public static void arrowsRecallSentTextInOrderAndRestoreTheDraft(GameTestHelper h) {
        var history = new CompanionChatInputHistory();
        h.assertTrue("draft".equals(history.navigate("draft", -1, true)), "Empty history replaced the draft");
        history.record("первое", true);
        history.record("второе", true);
        history.record("третье", true);

        h.assertTrue("третье".equals(history.navigate("draft", -1, true)), "Up skipped the newest message");
        h.assertTrue("второе".equals(history.navigate("третье", -1, true)), "Up skipped the middle message");
        h.assertTrue("первое".equals(history.navigate("второе", -1, true)), "Up skipped the oldest message");
        h.assertTrue("первое".equals(history.navigate("первое", -1, true)), "Up wrapped at the oldest message");
        h.assertTrue("второе".equals(history.navigate("первое", 1, true)), "Down skipped the middle message");
        h.assertTrue("третье".equals(history.navigate("второе", 1, true)), "Down skipped the newest message");
        h.assertTrue("draft".equals(history.navigate("третье", 1, true)), "Down did not restore the draft");
        h.assertTrue("draft".equals(history.navigate("draft", 1, true)), "Down changed the restored draft");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void reopeningAndResendingKeepTheHistoryInSubmissionOrder(GameTestHelper h) {
        var history = new CompanionChatInputHistory();
        history.record("повтори", true);
        history.record("другая команда", true);
        history.navigate("", -1, true);
        String recalled = history.navigate("другая команда", -1, true);
        history.record(recalled, true);
        history.resetNavigation();

        h.assertTrue("повтори".equals(history.navigate("", -1, true)), "Resending did not add the newest entry");
        h.assertTrue("другая команда".equals(history.navigate("повтори", -1, true)), "Resending moved the original entry");
        h.assertTrue("повтори".equals(history.navigate("другая команда", -1, true)), "Resending removed the original entry");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theSwitchDisablesBothRecallAndRecording(GameTestHelper h) {
        var history = new CompanionChatInputHistory();
        history.record("включено", true);
        history.record("выключено", false);
        h.assertTrue(history.navigate("draft", -1, false) == null, "Up was intercepted when disabled");
        h.assertTrue(history.navigate("draft", 1, false) == null, "Down was intercepted when disabled");
        h.assertTrue("включено".equals(history.navigate("draft", -1, true)), "Disabled input was recorded or earlier history was lost");
        h.assertTrue("draft".equals(history.navigate("включено", 1, true)), "Earlier history could not be browsed after re-enabling");
        h.succeed();
    }
}
