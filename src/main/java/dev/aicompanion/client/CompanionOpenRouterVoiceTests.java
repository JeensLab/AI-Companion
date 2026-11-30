package dev.aicompanion.client;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Base64;

/** The microphone through the OpenRouter key: who listens, and the request, without contacting any provider. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionOpenRouterVoiceTests {
    @GameTest(template = "empty")
    public static void microphoneWithoutAVoiceKeyListensThroughOpenRouter(GameTestHelper h) {
        h.assertTrue(SpeechListener.choose(SpeechProvider.INWORLD, "", "sk-or-test") == SpeechListener.OPENROUTER,
                "Without a voice key the microphone did not fall back to the OpenRouter key");
        h.assertTrue(SpeechListener.choose(SpeechProvider.INWORLD, "inworld-key", "sk-or-test") == SpeechListener.INWORLD,
                "A configured Inworld key was bypassed for OpenRouter");
        h.assertTrue(SpeechListener.choose(SpeechProvider.ELEVENLABS, "eleven-key", "") == SpeechListener.ELEVENLABS,
                "A configured ElevenLabs key was not used");
        h.assertTrue(SpeechListener.choose(SpeechProvider.ELEVENLABS, " ", " ") == SpeechListener.NONE,
                "With no key at all the microphone still started");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void openRouterTranscribesTheRecordingAsWavWithTheGameWords(GameTestHelper h) {
        var request = OpenRouterSttClient.request(new byte[]{1, 2, 3, 4}, "sk-or-test", "Олег");
        h.assertTrue(request.uri().toString().equals("https://openrouter.ai/api/v1/chat/completions"),
                "Unexpected transcription endpoint");
        h.assertTrue(request.headers().firstValue("Authorization").orElseThrow().equals("Bearer sk-or-test"),
                "OpenRouter key header is missing");
        var json = JsonParser.parseString(OpenRouterSttClient.body(new byte[]{1, 2, 3, 4}, "Олег")).getAsJsonObject();
        h.assertTrue(json.get("model").getAsString().equals(OpenRouterSttClient.MODEL), "The measured model was replaced");
        String prompt = json.getAsJsonArray("messages").get(0).getAsJsonObject().get("content").getAsString();
        h.assertTrue(prompt.contains("Олег") && prompt.contains("Незер"),
                "The companion's name or the game words are missing from the prompt: «Незер» was heard as «низине»");
        var audio = json.getAsJsonArray("messages").get(1).getAsJsonObject().getAsJsonArray("content")
                .get(0).getAsJsonObject().getAsJsonObject("input_audio");
        byte[] wav = Base64.getDecoder().decode(audio.get("data").getAsString());
        h.assertTrue(audio.get("format").getAsString().equals("wav") && new String(wav, 0, 4).equals("RIFF")
                        && wav.length == 44 + 4, "The recording was not sent as one WAV");
        h.assertTrue(OpenRouterSttClient.transcript("{\"choices\":[{\"message\":{\"content\":\"  Олег, иди за мной.\\n\"}}]}")
                .equals("Олег, иди за мной."), "Transcript was not returned to the dialogue as text");
        h.succeed();
    }
}
