package dev.aicompanion.client;

import dev.aicompanion.AICompanionMod;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.concurrent.CompletableFuture;

import static dev.aicompanion.client.VoiceTestsHttp.error;

/** No key reaches the chat, the journal or a crash report, whichever voice provider refused it. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class VoiceKeyHygieneTests {
    /** The JDK puts a refused header value into its exception, so a key with one stray character reached the chat and latest.log. */
    @GameTest(template = "empty")
    public static void aKeyWithAStrayCharacterIsRefusedWithoutNamingIt(GameTestHelper h) {
        byte[] audio = new byte[3200];
        // The space last: the JDK lets it through, so a broken check would reach the network only after the others have failed.
        for (String stray : new String[]{"\u200B", "с", "…", "\n", " "}) {
            String key = "sk-or-secret" + stray + "tail";
            refused(h, "OpenRouter", () -> OpenRouterClient.post(java.net.URI.create("https://openrouter.ai/api/v1/chat/completions"),
                    new com.google.gson.JsonObject(), false, "test", false, key));
            refused(h, "OpenRouter", () -> CompanionSpeech.transcribe(audio, SpeechListener.OPENROUTER, key));
            refused(h, "Inworld", () -> CompanionSpeech.transcribe(audio, SpeechListener.INWORLD, key));
            refused(h, "Inworld", () -> InworldTtsClient.synthesize("Привет", key, "", "test"));
            refused(h, "ElevenLabs", () -> CompanionSpeech.transcribe(audio, SpeechListener.ELEVENLABS, key));
            refused(h, "ElevenLabs", () -> ElevenLabsVoiceClient.synthesize("Привет", key, "voice123", "test"));
        }
        h.succeed();
    }

    /** The check lets every real key through: a base64 key of Inworld, a key with a space of an own server. */
    @GameTest(template = "empty")
    public static void aGoodKeyIsSentAsItIs(GameTestHelper h) throws Exception {
        for (String good : new String[]{"sk-or-v1-0a9f", "sk_0a9f", "QWJj+/9kZWY6eHl6=="}) {
            h.assertTrue(ProviderKey.valid(good), "A good key is refused: " + good);
        }
        for (String bad : new String[]{"", "key\u00A0", "ключ", "k\u200Bey", "key\t", "test part"}) {
            h.assertFalse(ProviderKey.valid(bad), "A bad key passes: " + bad);
        }
        h.assertTrue(ProviderKey.validForOwnServer("not needed") && !ProviderKey.validForOwnServer("k\u200Bey"), "The rule of an own server");
        var sent = new java.util.concurrent.ConcurrentLinkedQueue<String>();
        var stub = VoiceTestsHttp.serve(200, "{\"choices\":[{\"message\":{\"content\":\"ok\"}}]}", sent::add);
        try {
            var own = java.net.URI.create(VoiceTestsHttp.address(stub) + "/v1/chat/completions");
            // The last one is an OpenRouter key: an own server never gets it, so its stray character must not stop the request.
            for (String key : new String[]{"my own key", "sk-or-secret\u200B"}) {
                OpenRouterClient.post(own, new com.google.gson.JsonObject(), false, "test", false, key)
                        .orTimeout(10, java.util.concurrent.TimeUnit.SECONDS).join();
            }
        } finally { stub.stop(0); }
        h.assertTrue(java.util.List.copyOf(sent).equals(java.util.List.of("Bearer my own key", "null")), "Sent to the own server: " + sent);
        h.succeed();
    }

    /** A server or a proxy that repeats the request in its error showed the key in the chat, and the chat is written into latest.log. */
    @GameTest(template = "empty")
    public static void aServerThatRepeatsTheRequestDoesNotShowTheKey(GameTestHelper h) throws Exception {
        String key = "lan-secret+/0a9f";
        for (String[] echo : new String[][]{
                {"401", error("Bad header Authorization: Bearer " + key)},
                {"400", error("Bad request {\"authorization\":\"" + key + "\"}")},
                // The key of the proxy itself, and one the server has cut.
                {"401", error("Incorrect API key provided: sk-secret-secret-secret")},
                {"401", error("Unknown token: Bearer " + "secretsecretsecret...")},
                // Not an error by its status: Gson quoted such a body whole.
                {"200", "\"POST /v1/chat/completions Authorization: Bearer " + key + "\""}}) {
            String told = told(Integer.parseInt(echo[0]), echo[1], key);
            h.assertFalse(told.contains("secret"), "The key is in the message: " + told);
            h.assertTrue(told.startsWith("127.0.0.1:") && (echo[0].equals("200") || told.contains("(" + echo[0] + ")") && told.contains("[скрыто]")),
                    "The message does not say what the server answered: " + told);
        }
        String plain = "Missing bearer or basic authentication in header";
        h.assertTrue(told(401, error(plain), key).contains(plain), "Words without a key were changed");
        String pasted = told(401, error("Invalid token: lan-secret"), "Bearer lan-secret");
        h.assertTrue(pasted.contains("Invalid token: [скрыто]"), "A key pasted with «Bearer» is in the message: " + pasted);
        String dummy = told(400, error("maximum context exceeded for key x"), "x");
        h.assertTrue(dummy.contains("maximum context exceeded for key [скрыто]"), "A dummy key ate the letters of the message: " + dummy);
        // The key of a proxy written into the address.
        String address = told(404, error("Invalid URL (POST /v1/chat/completions?v=1&token=lan-secret-word)"), "", "?v=1&token=lan-secret-word");
        h.assertTrue(address.contains("Invalid URL (POST /v1/chat/completions?v=1&token=[скрыто])"), "The key of the address is in the message: " + address);
        // A value of the address that is the beginning of the key, or of a longer value: the tail stayed.
        String begins = told(401, error("Unknown key lanuser0-secret"), "lanuser0-secret", "?user=lanuser0");
        String decoded = told(401, error("Unknown token lan+secret/word"), "", "?token=lan+secret%2Fword");
        h.assertFalse(decoded.contains("secret"), "The decoded key of the address is in the message: " + decoded);
        String longer = told(401, error("Unknown token lan-secret-word"), "", "?a=lan-secret&token=lan-secret-word");
        String around = told(401, error("Unknown token lan-secret-word"), "lan-secret", "?token=lan-secret-word");
        h.assertTrue(begins.endsWith("Unknown key [скрыто]") && longer.endsWith("Unknown token [скрыто]") && around.endsWith("Unknown token [скрыто]"),
                "A tail of the key is in the message: " + begins + " | " + longer + " | " + around);
        h.succeed();
    }

    /** The same for the microphone, whose services have a fixed address: their clients are asked without the network. */
    @GameTest(template = "empty")
    public static void theMicrophoneDoesNotShowTheKeyOfARepeatedRequest(GameTestHelper h) {
        String key = "secret+/secret==", echo = "Bad header Authorization: Basic " + key;
        for (String body : new String[]{error(echo), "{\"error\":\"" + echo + "\"}", "{\"message\":\"" + echo + "\"}", "<html>" + echo + "</html>",
                // Cut in the middle of the key.
                "-".repeat(230) + key}) {
            String told = InworldSttClient.readError(body, 401, key);
            h.assertTrue(told.startsWith("Inworld STT (HTTP 401): ") && !told.contains("secret"), "Inworld: the key is in the message: " + told);
        }
        try {
            OpenRouterSttClient.transcript(error("Bad header Authorization: Bearer sk-or-v1-secret"), "sk-or-v1-secret");
            h.fail("An error passed for a transcript");
        } catch (IllegalStateException refused) {
            h.assertTrue(refused.getMessage().contains("Bad header") && !refused.getMessage().contains("secret"), "OpenRouter: the key is in the message: " + refused.getMessage());
        }
        h.succeed();
    }

    /** What the player reads when his own server gives this answer. */
    private static String told(int status, String body, String key) throws Exception { return told(status, body, key, ""); }

    private static String told(int status, String body, String key, String query) throws Exception {
        return VoiceTestsHttp.told(status, body, key, query);
    }

    private static void refused(GameTestHelper h, String service, java.util.function.Supplier<CompletableFuture<?>> call) {
        Throwable error;
        try {
            var answer = call.get();
            // Refused before sending: a request on its way would still be open here.
            h.assertTrue(answer.isCompletedExceptionally(), service + ": the bad key was sent");
            error = answer.handle((value, failure) -> failure).join();
        } catch (IllegalArgumentException thrown) {
            throw new net.minecraft.gametest.framework.GameTestAssertException(service + ": thrown at the caller: " + thrown.getMessage());
        }
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            h.assertFalse(String.valueOf(cause.getMessage()).contains("secret"), service + ": the key is in the message");
        }
        h.assertTrue(error.getMessage().contains("Проверь ключ " + service), service + ": the message does not say which key to check: " + error);
    }
}
