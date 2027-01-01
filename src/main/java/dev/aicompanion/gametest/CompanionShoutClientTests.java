package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionShoutAudio;
import dev.aicompanion.client.CompanionShoutClient;
import dev.aicompanion.client.SpeechEngine;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** The battle shout's gate, voice key and chat -> voice -> bubble order without a client or a provider. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionShoutClientTests {
    @GameTest(template = "empty")
    public static void aShoutNeedsTheWorldEarshotAndBothSwitches(GameTestHelper h) {
        var open = new CompanionShoutAudio.Moment(false, false, true, true, true);
        h.assertTrue(CompanionShoutClient.allowed(open, false), "The shout is refused in an open world");
        h.assertTrue(!CompanionShoutClient.allowed(open, true), "The shout is said over his speech");
        h.assertTrue(!CompanionShoutClient.allowed(new CompanionShoutAudio.Moment(true, false, true, true, true), false), "A screen is open");
        h.assertTrue(!CompanionShoutClient.allowed(new CompanionShoutAudio.Moment(false, true, true, true, true), false), "The game is paused");
        h.assertTrue(!CompanionShoutClient.allowed(new CompanionShoutAudio.Moment(false, false, false, true, true), false), "«Возгласы в бою» is off");
        h.assertTrue(!CompanionShoutClient.allowed(new CompanionShoutAudio.Moment(false, false, true, false, true), false), "«Олег заговаривает сам» is off");
        h.assertTrue(!CompanionShoutClient.allowed(new CompanionShoutAudio.Moment(false, false, true, true, false), false), "He is out of earshot");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theVoiceKeyNamesEngineVoiceAndLine(GameTestHelper h) {
        var eleven = CompanionShoutClient.order(SpeechEngine.ELEVENLABS, " voice-1 ", "Готов!");
        h.assertTrue("ELEVENLABS|voice-1|Готов!".equals(eleven.cacheKey()), "The cache key is " + eleven.cacheKey());
        h.assertTrue("voice-1".equals(eleven.voiceId()) && !eleven.silent(), "The voice id is not trimmed or the engine is silent");
        var otherLine = CompanionShoutClient.order(SpeechEngine.ELEVENLABS, "voice-1", "Лёг!");
        var otherEngine = CompanionShoutClient.order(SpeechEngine.INWORLD, "voice-1", "Готов!");
        var otherVoice = CompanionShoutClient.order(SpeechEngine.ELEVENLABS, "voice-2", "Готов!");
        h.assertTrue(!eleven.cacheKey().equals(otherLine.cacheKey()) && !eleven.cacheKey().equals(otherEngine.cacheKey())
                        && !eleven.cacheKey().equals(otherVoice.cacheKey()),
                "A different line, engine or voice reuses the cached shout");
        h.assertTrue(CompanionShoutClient.order(SpeechEngine.NONE, "voice-1", "Готов!").silent(), "No engine is not silent");
        h.assertTrue(CompanionShoutClient.order(SpeechEngine.ELEVENLABS, null, "Готов!").voiceId().isEmpty(),
                "A missing voice id is not empty");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void chatVoiceAndBubbleGoInThatOrder(GameTestHelper h) {
        List<String> steps = new ArrayList<>();
        var playing = new CompletableFuture<Void>();
        CompanionShoutClient.announce("Готов!", "trace-1", new CompanionShoutClient.ShoutOutput() {
            @Override public void chat(String line, String trace) { steps.add("chat:" + line + ":" + trace); }
            @Override public CompletableFuture<Void> voice(String line, String trace) {
                steps.add("voice:" + line + ":" + trace);
                return playing;
            }
            @Override public void bubble(String line, String trace, CompletableFuture<Void> voice) {
                steps.add("bubble:" + line + ":" + trace + ":" + (voice == playing));
            }
        });
        h.assertTrue(steps.equals(List.of("chat:Готов!:trace-1", "voice:Готов!:trace-1", "bubble:Готов!:trace-1:true")),
                "The shout order changed: " + steps);
        CompanionShoutClient.giveWay();
        h.succeed();
    }
}
