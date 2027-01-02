package dev.aicompanion.gametest;

import com.google.gson.JsonObject;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.OpenRouterClient;
import dev.aicompanion.entity.CompanionMemory;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletionException;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OpenRouterClientTests {

    /**
     * #264: «пошли на юг?» went to the model; while it answered, «сыграй на гитаре» was taken by a local command. The answer stands
     * after its own question, the local order after it: a later «давай» is read against the guitar, not the walk.
     */
    @GameTest(template="empty")
    public static void aLateReplyStandsAfterItsQuestionNotAfterALocalOrder(GameTestHelper h) throws ReflectiveOperationException {
        OpenRouterClient.resetSession();
        long begun = OpenRouterClient.generation();
        OpenRouterClient.recordPlayerOrder("пошли на юг?");
        var field = OpenRouterClient.class.getDeclaredField("HISTORY"); field.setAccessible(true);
        @SuppressWarnings("unchecked") var history = (java.util.List<com.google.gson.JsonObject>) field.get(null);
        com.google.gson.JsonObject question;
        synchronized (history) { question = history.getLast(); }
        OpenRouterClient.recordPlayerOrder("сыграй на гитаре");
        h.assertTrue(OpenRouterClient.recordReply(begun, question, "Потопали!"), "The reply was refused");
        var said = OpenRouterClient.historySnapshot().stream().filter(m -> !"system".equals(m.get("role").getAsString()))
                .map(m -> m.get("content").getAsString()).toList();
        OpenRouterClient.resetSession();
        h.assertTrue(said.equals(java.util.List.of("пошли на юг?", "Потопали!", "сыграй на гитаре")), "Order of the talk: " + said);
        h.succeed();
    }

    @GameTest(template="empty")
    public static void historyIsClearedOnLogoutAndLateRepliesAreDropped(GameTestHelper h) {
        OpenRouterClient.resetSession();
        long begun = OpenRouterClient.generation();
        h.assertTrue(OpenRouterClient.recordReply(begun, "Первая реплика."), "Reply of the current session was refused");
        h.assertTrue(OpenRouterClient.historySize() == 1, "History did not take the reply: " + OpenRouterClient.historySize());

        OpenRouterClient.resetSession();
        h.assertTrue(OpenRouterClient.historySize() == 0, "History survived the reset: " + OpenRouterClient.historySize());
        h.assertTrue(OpenRouterClient.generation() != begun, "Reset did not start a new generation");

        h.assertTrue(!OpenRouterClient.recordReply(begun, "Поздний ответ."), "Late reply was accepted");
        h.assertTrue(OpenRouterClient.historySize() == 0, "Late reply leaked into the new session: " + OpenRouterClient.historySize());

        h.assertTrue(OpenRouterClient.recordReply(OpenRouterClient.generation(), "Новая реплика."), "New session refused its own reply");
        h.assertTrue(OpenRouterClient.historySize() == 1, "New session history is wrong: " + OpenRouterClient.historySize());
        OpenRouterClient.resetSession();
        h.succeed();
    }

    @GameTest(template="empty", batch="memory_session")
    public static void sessionEndRecognizesLateAndRefusedReplies(GameTestHelper h) {
        try {
            long begun = OpenRouterClient.generation();
            h.assertTrue(!OpenRouterClient.sessionEnded(null, begun), "A reply of the current session was taken for a late one");
            h.assertTrue(!OpenRouterClient.sessionEnded(new RuntimeException("x"), begun), "A failure was taken for the end of the session");
            h.assertTrue(!OpenRouterClient.sessionEnded(new CompletionException(new RuntimeException("x")), begun), "A wrapped failure was taken for the end of the session");
            h.assertTrue(OpenRouterClient.sessionEnded(new CancellationException(), begun), "A refused request was not recognized as the end of the session");
            h.assertTrue(OpenRouterClient.sessionEnded(new CompletionException(new CancellationException()), begun), "A refusal wrapped in a CompletionException was not recognized");

            OpenRouterClient.resetSession();
            h.assertTrue(OpenRouterClient.sessionEnded(null, begun), "A reply accepted just before the end of the session was not recognized as late");
            h.assertTrue(OpenRouterClient.sessionEnded(new RuntimeException("x"), begun), "A failure of the ended session is told in the next one");
            h.succeed();
        } finally {
            CompanionMemoryTestKit.resetFlow();
        }
    }

    @GameTest(template="empty", batch="memory_session")
    public static void restoredRepliesHaveNoDuplicates(GameTestHelper h) {
        List<CompanionMemory.Talk> talk = List.of(new CompanionMemory.Talk(true, "Привет, Олег"), new CompanionMemory.Talk(false, "Привет!"),
                new CompanionMemory.Talk(true, "Пойдём за железом"));
        try {
            OpenRouterClient.resetSession();
            long gen = OpenRouterClient.generation();
            h.assertTrue(!OpenRouterClient.restoreTalk(gen - 1, talk, () -> "system"), "Restore for an old session accepted");
            h.assertTrue(OpenRouterClient.restoreTalk(gen, talk, () -> "system"), "First restore refused");
            h.assertTrue(OpenRouterClient.historySize() == 4, "Restored history is wrong: " + OpenRouterClient.historySize());
            h.assertTrue(!OpenRouterClient.restoreTalk(gen, talk, () -> "system"), "Second restore of one session accepted");
            h.assertTrue(OpenRouterClient.historySize() == 4, "Second restore changed the history: " + OpenRouterClient.historySize());

            OpenRouterClient.resetSession();
            long next = OpenRouterClient.generation();
            OpenRouterClient.recordReply(next, "Привет!");
            h.assertTrue(OpenRouterClient.restoreTalk(next, talk, () -> "system"), "Restore into a session with a reply refused");
            var history = OpenRouterClient.historySnapshot();
            long greetings = history.stream().filter(m -> m.get("content").getAsString().equals("Привет!")).count();
            h.assertTrue(history.size() == 4 && greetings == 1, "Line already said was duplicated: " + history);
            h.succeed();
        } finally {
            OpenRouterClient.resetSession();
        }
    }

    @GameTest(template="empty", batch="memory_session")
    public static void messageBeforeFirstSyncSurvivesRestore(GameTestHelper h) {
        try {
            OpenRouterClient.resetSession();
            long gen = OpenRouterClient.generation();
            h.assertTrue(OpenRouterClient.recordReply(gen, "Первая реплика после входа"), "Reply refused");
            h.assertTrue(OpenRouterClient.restoreTalk(gen, List.of(new CompanionMemory.Talk(true, "Старый вопрос"),
                    new CompanionMemory.Talk(false, "Старый ответ")), () -> "system"), "Restore refused");
            var history = OpenRouterClient.historySnapshot();
            h.assertTrue(history.size() == 4, "History size is wrong: " + history);
            h.assertTrue(CompanionMemoryTestKit.role(history, 0).equals("system") && CompanionMemoryTestKit.text(history, 0).equals("system"), "System prompt is not first: " + history);
            h.assertTrue(CompanionMemoryTestKit.text(history, 1).equals("Старый вопрос") && CompanionMemoryTestKit.text(history, 2).equals("Старый ответ"), "Restored lines are not before the reply: " + history);
            h.assertTrue(CompanionMemoryTestKit.text(history, 3).equals("Первая реплика после входа"), "The early reply was lost or moved: " + history);
            h.succeed();
        } finally {
            OpenRouterClient.resetSession();
        }
    }

    /** The text of a completion: a reply cut off by the token limit is no answer, a finished one keeps its text, a silent one is empty. */
    @GameTest(template="empty")
    public static void aReplyCutOffByTheTokenLimitIsNoAnswer(GameTestHelper h) {
        boolean refused = false;
        try {
            CompanionMemoryTestKit.completionText(CompanionMemoryTestKit.CUT_OFF);
        } catch (IllegalStateException expected) {
            refused = true;
        }
        h.assertTrue(refused, "A reply cut off by the token limit was taken for an answer");
        String finished = CompanionMemoryTestKit.completionText("{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"x\"}}]}");
        h.assertTrue("x".equals(finished), "A finished reply lost its text: " + finished);
        String silent = CompanionMemoryTestKit.completionText("{\"choices\":[{\"finish_reason\":null,\"message\":{\"content\":null}}]}");
        h.assertTrue(silent.isEmpty(), "A reply without text is not empty: " + silent);
        h.succeed();
    }

    @GameTest(template="empty")
    public static void systemPromptNamesCompanionOnce(GameTestHelper h) {
        String persona = OpenRouterClient.buildPersona("Весёлый напарник.", "Гоша", Map.of());
        String prompt = OpenRouterClient.buildSystemPrompt(persona, true, "лучший друг");
        int names = prompt.split("Тебя зовут", -1).length - 1;
        h.assertTrue(names == 1, "«Тебя зовут» appears " + names + " times");
        h.assertTrue(prompt.contains("Тебя зовут Гоша"), "Name missing");
        h.assertTrue(prompt.contains("Тон общения по ступени связи «лучший друг»"), "Tier tone missing");
        h.assertTrue(prompt.contains("приказы игрока ты выполняешь при любой ступени"), "Orders-at-any-tier rule missing");
        String quiet = OpenRouterClient.buildSystemPrompt(persona, false, "лучший друг");
        h.assertTrue(!quiet.contains("Тон общения") && !quiet.contains("память о товарище"), "Memory rules leak while memory is off");
        h.assertTrue(quiet.contains("Разговаривай как приятель за совместной игрой"), "The persona lost its buddy base while memory is off");
        String acquaintance = OpenRouterClient.buildSystemPrompt(persona, true, "знакомый");
        int rule = acquaintance.indexOf("Тон общения");
        h.assertTrue(rule >= 0 && !acquaintance.contains("вежливо") && acquaintance.substring(rule).contains("приятел"),
                "The acquaintance tone is polite or not buddy-like: " + (rule < 0 ? "no tone rule" : acquaintance.substring(rule)));
        h.succeed();
    }

    @GameTest(template="empty")
    public static void systemPromptKeepsWorkProgressOutOfSmallTalk(GameTestHelper h) {
        String prompt = OpenRouterClient.buildSystemPrompt(OpenRouterClient.buildPersona("Весёлый напарник.", "Гоша", Map.of()), true, "лучший друг");
        h.assertTrue(prompt.contains("справка для тебя, а не тема разговора") && prompt.contains("только если товарищ сам спросил"),
                "Nothing stops him reporting his work unasked");
        h.assertTrue(prompt.contains("не говори, что продолжаешь рубить"), "The rule against stale work claims is lost");
        h.succeed();
    }

    /** Issue #70: he called a hoglin peaceful, and hoglins are no monsters in the snapshot of threats. */
    @GameTest(template="empty")
    public static void systemPromptDoesNotCallHoglinsPeaceful(GameTestHelper h) {
        String prompt = OpenRouterClient.buildSystemPrompt(OpenRouterClient.buildPersona("Весёлый напарник.", "Гоша", Map.of()), true, "лучший друг");
        h.assertTrue(prompt.contains("хоглины (кабаны в Незере) нападают сами"), "Nothing tells him hoglins are enemies");
        h.succeed();
    }
}
