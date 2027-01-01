package dev.aicompanion.client;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** The microphone through the OpenRouter key: who listens, and the request, without contacting any provider. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionOpenRouterVoiceTests {
    @GameTest(template = "empty")
    public static void microphoneWithoutAVoiceKeyListensThroughOpenRouter(GameTestHelper h) {
        h.assertTrue(SpeechListener.choose(SpeechProvider.INWORLD, "", "sk-or-test", true) == SpeechListener.OPENROUTER,
                "Without a voice key the microphone did not fall back to the OpenRouter key");
        h.assertTrue(SpeechListener.choose(SpeechProvider.INWORLD, "", "sk-or-test", false) == SpeechListener.NONE,
                "With «Микрофон через OpenRouter» off the recording still went to OpenRouter");
        h.assertTrue(SpeechListener.choose(SpeechProvider.INWORLD, "inworld-key", "sk-or-test", false) == SpeechListener.INWORLD,
                "The switch took the microphone away from a configured Inworld key");
        h.assertTrue(SpeechListener.choose(SpeechProvider.INWORLD, "inworld-key", "sk-or-test", true) == SpeechListener.INWORLD,
                "A configured Inworld key was bypassed for OpenRouter");
        h.assertTrue(SpeechListener.choose(SpeechProvider.ELEVENLABS, "eleven-key", "", true) == SpeechListener.ELEVENLABS,
                "A configured ElevenLabs key was not used");
        h.assertTrue(SpeechListener.choose(SpeechProvider.ELEVENLABS, " ", " ", true) == SpeechListener.NONE,
                "With no key at all the microphone still started");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void openRouterTranscribesTheRecordingAsWavWithTheGameWords(GameTestHelper h) {
        var request = OpenRouterSttClient.request(new byte[]{1, 2, 3, 4}, "sk-or-test", OpenRouterSttClient.MODEL);
        h.assertTrue(request.uri().toString().equals("https://openrouter.ai/api/v1/chat/completions"),
                "Unexpected transcription endpoint");
        h.assertTrue(request.headers().firstValue("Authorization").orElseThrow().equals("Bearer sk-or-test"),
                "OpenRouter key header is missing");
        var json = JsonParser.parseString(OpenRouterSttClient.body(new byte[]{1, 2, 3, 4}, OpenRouterSttClient.MODEL)).getAsJsonObject();
        h.assertTrue(json.get("model").getAsString().equals(OpenRouterSttClient.MODEL), "The measured model was replaced");
        String prompt = json.getAsJsonArray("messages").get(0).getAsJsonObject().get("content").getAsString();
        h.assertTrue(prompt.contains("Незер") && !prompt.contains("Олег"),
                "The game words are missing («Незер» was heard as «низине»), or the name is back (silence became «Олег, …»)");
        var audio = json.getAsJsonArray("messages").get(1).getAsJsonObject().getAsJsonArray("content")
                .get(0).getAsJsonObject().getAsJsonObject("input_audio");
        byte[] wav = Base64.getDecoder().decode(audio.get("data").getAsString());
        h.assertTrue(audio.get("format").getAsString().equals("wav") && new String(wav, 0, 4).equals("RIFF")
                        && wav.length == 44 + 4, "The recording was not sent as one WAV");
        h.assertTrue(OpenRouterSttClient.transcript("{\"choices\":[{\"message\":{\"content\":\"  Олег, иди за мной.\\n\"}}]}", "")
                .equals("Олег, иди за мной."), "Transcript was not returned to the dialogue as text");
        h.succeed();
    }

    /** A chat model, unlike a transcriber, may describe silence; that must not reach the companion as the player's words. */
    @GameTest(template = "empty")
    public static void openRouterSilenceAndBrokenRepliesNeverBecomeThePlayersWords(GameTestHelper h) {
        for (String silence : new String[]{"-", "Пустой ответ.", "(тишина)", "[неразборчиво]", "«Речи нет»", "…", "*тишина*"}) {
            String reply = "{\"choices\":[{\"message\":{\"content\":\"" + silence + "\"}}]}";
            h.assertTrue(OpenRouterSttClient.transcript(reply, "").isEmpty(), "A description of silence was heard as words: " + silence);
        }
        h.assertTrue(OpenRouterSttClient.transcript("{\"choices\":[{\"message\":{\"content\":\"Пошли в шахту (за железом)\"}}]}", "")
                .equals("Пошли в шахту (за железом)"), "A phrase with brackets inside was dropped");
        for (String broken : new String[]{"{\"error\":{\"message\":\"Provider returned error\",\"code\":502}}", "{\"choices\":[]}",
                "{\"choices\":[{\"message\":{\"content\":[{\"type\":\"text\"}]}}]}", "not json"}) {
            try {
                OpenRouterSttClient.transcript(broken, "");
                h.fail("A broken reply was accepted: " + broken);
            } catch (IllegalStateException expected) {
                h.assertTrue(expected.getMessage().startsWith("OpenRouter"), "The player got a raw parser message: " + expected.getMessage());
            }
        }
        var tooShort = CompanionSpeech.transcribe(new byte[1599], SpeechListener.OPENROUTER, "\ninvalid");
        var error = tooShort.handle((text, failure) -> failure).join();
        h.assertTrue(error != null && error.getMessage().contains("Запись слишком короткая"), "A tap reached OpenRouter");
        h.succeed();
    }

    /** A headset switched off with the key held: the read of its line never returns, and his own remarks waited for the phrase for ever. */
    @GameTest(template = "empty")
    public static void aMicrophoneThatDisappearsEndsThePhraseWithWhatItHeard(GameTestHelper h) {
        h.assertTrue(recorded(Integer.MAX_VALUE, false) == 9600, "A working microphone lost the 300 ms after the release");
        h.assertTrue(recorded(4096, false) == 4096, "The sound heard before the microphone disappeared was lost");
        h.assertTrue(recorded(4096, true) == 4096, "Lost with the key still held: the phrase did not end, or its sound was lost");
        h.succeed();
    }

    /** The bytes recorded from a microphone that gives {@code left} bytes and then nothing, like a lost device; -1 when it never ends.
     * The key is up from the start, or {@code held} for 200 ms more. */
    private static int recorded(int left, boolean held) {
        var rest = new java.util.concurrent.atomic.AtomicInteger(left);
        var line = (javax.sound.sampled.TargetDataLine) java.lang.reflect.Proxy.newProxyInstance(CompanionOpenRouterVoiceTests.class.getClassLoader(),
                new Class<?>[]{javax.sound.sampled.TargetDataLine.class}, (proxy, method, arguments) -> switch (method.getName()) {
                    case "available" -> Math.min(rest.get(), 16_000);
                    case "read" -> {
                        int asked = (int) arguments[2];
                        while (rest.get() < asked) Thread.sleep(10);
                        rest.addAndGet(-asked);
                        yield asked;
                    }
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        var audio = new java.io.ByteArrayOutputStream();
        var released = new java.util.concurrent.atomic.AtomicBoolean(!held);
        var recording = new java.util.concurrent.FutureTask<>(() -> { MicrophoneRecorder.record(line, released, audio); return audio.size(); });
        Thread thread = new Thread(recording, "test-microphone");
        thread.setDaemon(true);
        thread.start();
        try {
            if (held) { Thread.sleep(200); released.set(true); }
            return recording.get(5, java.util.concurrent.TimeUnit.SECONDS);
        }
        catch (java.util.concurrent.TimeoutException never) { recording.cancel(true); return -1; }
        catch (Exception broken) { throw new IllegalStateException(broken); }
    }

    /** The microphone borrows the dialogue key only while the dialogue itself goes to OpenRouter. */
    @GameTest(template = "empty")
    public static void theOpenRouterKeyIsLentToTheMicrophoneOnlyForOpenRouter(GameTestHelper h) {
        h.assertTrue(OpenRouterClient.openRouterKey("", " sk-or-test ").equals("sk-or-test"), "The OpenRouter key was not lent");
        h.assertTrue(OpenRouterClient.openRouterKey("https://openrouter.ai/api/v1", "sk-or-test").equals("sk-or-test"),
                "An explicit OpenRouter address was refused");
        for (String other : new String[]{"https://openrouter.ai@evil.example/v1", "https://openrouter.ai.evil.example/v1",
                "http://localhost:11434/v1", "https://api.openai.com/v1", "://broken"}) {
            h.assertTrue(OpenRouterClient.openRouterKey(other, "sk-or-test").isEmpty(),
                    "The key typed for another server was lent to the OpenRouter microphone: " + other);
        }
        h.succeed();
    }

    /** The STT adapter is an instance with an injected transport and base URI, so a test never reaches the network. */
    @GameTest(template = "empty")
    public static void openRouterSttUsesInjectedTransportAndBaseUri(GameTestHelper h) {
        @SuppressWarnings("unchecked")
        java.net.http.HttpResponse<String> ok = (java.net.http.HttpResponse<String>) java.lang.reflect.Proxy.newProxyInstance(
                CompanionOpenRouterVoiceTests.class.getClassLoader(), new Class<?>[]{java.net.http.HttpResponse.class},
                (proxy, method, arguments) -> switch (method.getName()) {
                    case "statusCode" -> 200;
                    case "body" -> "{\"choices\":[{\"message\":{\"content\":\"  пошли в шахту  \"}}]}";
                    default -> null;
                });
        var seen = new java.util.ArrayList<java.net.http.HttpRequest>();
        HttpTransport stub = new HttpTransport() {
            @Override
            public <T> java.util.concurrent.CompletableFuture<java.net.http.HttpResponse<T>> sendAsync(
                    java.net.http.HttpRequest request, java.net.http.HttpResponse.BodyHandler<T> handler) {
                seen.add(request);
                return java.util.concurrent.CompletableFuture.completedFuture(castResponse(ok));
            }
        };
        var client = new OpenRouterSttClient(stub, java.net.URI.create("http://local.test/stt"));
        String text = client.transcribe(new byte[1600], "sk-or-test").join();
        h.assertTrue(text.equals("пошли в шахту"), "The stubbed transcript was changed: " + text);
        h.assertTrue(seen.size() == 1 && seen.getFirst().uri().toString().equals("http://local.test/stt"),
                "The injected base URI or transport was ignored");
        h.assertTrue(seen.getFirst().headers().firstValue("Content-Type").orElse("").equals(HttpJson.CONTENT_TYPE),
                "The shared JSON content type was not used");
        h.succeed();
    }

    /** CompanionSpeech takes its cloud adapters from VoiceClients, so a test can replace the network with a stub. */
    @GameTest(template = "empty")
    public static void speechUsesInjectedVoiceClients(GameTestHelper h) {
        var clients = new VoiceClients(
                (audio, key) -> CompletableFuture.completedFuture("стенограмма"),
                VoiceClients.DEFAULT.elevenLabsStt(), VoiceClients.DEFAULT.openRouterStt(),
                (text, key, voiceId, trace) -> CompletableFuture.completedFuture(new byte[]{1, 2}),
                VoiceClients.DEFAULT.elevenLabsTts());
        CompanionSpeech.useVoiceClients(clients);
        try {
            String text = CompanionSpeech.transcribe(new byte[1600], SpeechListener.INWORLD, "key").join();
            byte[] voice = CompanionSpeech.synthesize(SpeechEngine.INWORLD, "Привет", "key", "", "trace").join();
            h.assertTrue(text.equals("стенограмма"), "The injected transcriber was ignored: " + text);
            h.assertTrue(java.util.Arrays.equals(voice, new byte[]{1, 2}), "The injected voice adapter was ignored: " + voice);
        } finally {
            CompanionSpeech.useVoiceClients(null);
        }
        h.succeed();
    }

    /** ElevenLabs and OpenRouter speech adapters receive only their own listener's microphone and voice calls. */
    @GameTest(template = "empty")
    public static void speechRoutesElevenLabsAndOpenRouterToTheirOwnAdapters(GameTestHelper h) {
        var calls = new java.util.ArrayList<String>();
        var clients = new VoiceClients(
                (audio, key) -> { calls.add("inworld-stt"); return CompletableFuture.completedFuture("inworld"); },
                (audio, key) -> { calls.add("eleven-stt"); return CompletableFuture.completedFuture("eleven"); },
                (audio, key) -> { calls.add("openrouter-stt"); return CompletableFuture.completedFuture("openrouter"); },
                (text, key, voiceId, trace) -> { calls.add("inworld-tts"); return CompletableFuture.completedFuture(new byte[]{1}); },
                (text, key, voiceId, trace) -> { calls.add("eleven-tts"); return CompletableFuture.completedFuture(new byte[]{2}); });
        CompanionSpeech.useVoiceClients(clients);
        try {
            byte[] audio = new byte[3200];
            h.assertTrue(CompanionSpeech.transcribe(audio, SpeechListener.ELEVENLABS, "key").join().equals("eleven"),
                    "The ElevenLabs microphone went to another adapter");
            h.assertTrue(CompanionSpeech.transcribe(audio, SpeechListener.OPENROUTER, "key").join().equals("openrouter"),
                    "The OpenRouter microphone went to another adapter");
            h.assertTrue(CompanionSpeech.transcribe(audio, SpeechListener.INWORLD, "key").join().equals("inworld"),
                    "The Inworld microphone went to another adapter");
            h.assertTrue(Arrays.equals(CompanionSpeech.synthesize(SpeechEngine.ELEVENLABS, "Привет", "key", "voice", "trace").join(),
                    new byte[]{2}), "The ElevenLabs voice went to another adapter");
            h.assertTrue(Arrays.equals(CompanionSpeech.synthesize(SpeechEngine.INWORLD, "Привет", "key", "", "trace").join(),
                    new byte[]{1}), "The Inworld voice went to another adapter");
            h.assertTrue(calls.equals(List.of("eleven-stt", "openrouter-stt", "inworld-stt", "eleven-tts", "inworld-tts")),
                    "Speech adapters were called in an unexpected order: " + calls);
        } finally {
            CompanionSpeech.useVoiceClients(null);
        }
        h.succeed();
    }

    @SuppressWarnings("unchecked")
    private static <T> java.net.http.HttpResponse<T> castResponse(java.net.http.HttpResponse<?> response) {
        return (java.net.http.HttpResponse<T>) response;
    }
}
