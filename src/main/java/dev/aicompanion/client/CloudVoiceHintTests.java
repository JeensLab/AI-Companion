package dev.aicompanion.client;

import dev.aicompanion.AICompanionMod;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CloudVoiceHintTests {
    /** Without it he answered in text and stayed mute, and only the journal knew why. */
    @GameTest(template = "empty")
    public static void aSilentCloudVoiceSaysWhyOnceForTheSameSettings(GameTestHelper h) {
        var hint = new CloudVoiceHint();
        var noId = ElevenLabsVoiceClient.synthesize("Привет", "test-key", "", "").handle((wav, failure) -> failure).join();
        String first = hint.take(noId, "a");
        h.assertTrue(first != null && first.startsWith("Олег молчит") && first.contains("Укажи ID голоса ElevenLabs"), "An empty voice ID: " + first);
        h.assertTrue(hint.take(noId, "a") == null, "The same reason was said again");
        h.assertTrue(hint.take(noId, "b") != null, "The settings were changed and it still fails: nothing was said");
        h.assertTrue(hint.take(new java.util.concurrent.CompletionException(new java.net.http.HttpTimeoutException("request timed out")), "a") != null,
                "A service that does not answer was passed over in silence");
        try {
            CloudVoiceHint.requireVoice("Inworld", 401);
            h.fail("A refused synthesis passed for a voice");
        } catch (IllegalStateException refused) {
            String told = hint.take(refused, "a");
            h.assertTrue(told != null && told.contains("Inworld") && told.contains("HTTP 401") && told.contains("ключ") && told.contains("остаток"),
                    "A rejected key or an empty account: " + told);
        }
        for (Throwable quiet : new Throwable[]{null, new java.util.concurrent.CancellationException("stopped"), new NullPointerException("audioContent")}) {
            h.assertTrue(hint.take(quiet, "a") == null, "Not a reason for the player: " + quiet);
        }
        h.succeed();
    }
}
