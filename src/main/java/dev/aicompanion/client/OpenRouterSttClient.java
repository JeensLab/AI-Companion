package dev.aicompanion.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Base64;
import java.util.concurrent.CompletableFuture;

/** Sends the captured microphone audio to an audio-capable OpenRouter model and returns what was said. */
final class OpenRouterSttClient {
    /**
     * Measured 30.11.2026 on 20 Russian game commands: 19/20 word for word, median 1.6 s, ~$0.00003 a phrase
     * (gemini-3.1-flash-lite 18/20 at twice the price, voxtral-small 16/20 and invented replies to two recordings).
     * ponytail: fixed, not a setting; when Google retires it, swap the id for the next Flash-Lite and re-run the 20 phrases.
     */
    static final String MODEL = "google/gemini-2.5-flash-lite";
    /**
     * Asked once when {@link #MODEL} is refused with 400/404, as a retired id is («… is not a valid model ID»; OpenRouter's
     * own {@code models} fallback does not cover that). 19/20, «-» to silence 3/3, median 1.2 s (30.11).
     */
    static final String FALLBACK = "google/gemini-3.1-flash-lite";
    private static final URI CHAT = URI.create("https://openrouter.ai/api/v1/chat/completions");
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();

    private OpenRouterSttClient() {
    }

    static CompletableFuture<String> transcribe(byte[] audio, String key) {
        return HTTP.sendAsync(request(audio, key, MODEL), HttpResponse.BodyHandlers.ofString())
                .thenCompose(response -> retired(response.statusCode())
                        ? HTTP.sendAsync(request(audio, key, FALLBACK), HttpResponse.BodyHandlers.ofString())
                        : CompletableFuture.completedFuture(response))
                .thenApply(response -> {
                    if (response.statusCode() < 200 || response.statusCode() >= 300) {
                        throw new IllegalStateException("Распознавание через OpenRouter: HTTP " + response.statusCode()
                                + errorMessage(response.body()));
                    }
                    return transcript(response.body());
                });
    }

    static boolean retired(int status) { return status == 400 || status == 404; }

    static HttpRequest request(byte[] audio, String key, String model) {
        return HttpRequest.newBuilder(CHAT)
                .timeout(Duration.ofSeconds(60))
                .header("Authorization", "Bearer " + key)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body(audio, model)))
                .build();
    }

    static String body(byte[] audio, String model) {
        JsonObject system = new JsonObject();
        system.addProperty("role", "system");
        // Measured 30.11: naming the companion made the model invent «Олег, ты не видел мой верстак?» for a silent
        // recording; this wording answers «-» to silence and keeps the game words that turned «в низине» into «в Незер».
        system.addProperty("content", "Транскрибируй аудио дословно, язык русский. Ничего не придумывай и не дополняй: "
                + "если в аудио нет разборчивой речи, ответь ровно символом -. "
                + "Возможные игровые слова: Незер, Энд, верстак, кирка, кварц, незерак, булыжник.");
        JsonObject input = new JsonObject();
        input.addProperty("data", Base64.getEncoder().encodeToString(VoicePcm.wrapAsWav(audio, MicrophoneRecorder.FORMAT)));
        input.addProperty("format", "wav");
        JsonObject part = new JsonObject();
        part.addProperty("type", "input_audio");
        part.add("input_audio", input);
        JsonArray content = new JsonArray();
        content.add(part);
        JsonObject user = new JsonObject();
        user.addProperty("role", "user");
        user.add("content", content);
        JsonArray messages = new JsonArray();
        messages.add(system);
        messages.add(user);
        JsonObject body = new JsonObject();
        body.addProperty("model", model);
        body.addProperty("temperature", 0);
        body.addProperty("max_tokens", 300);
        body.add("messages", messages);
        return body.toString();
    }

    static String transcript(String response) {
        String text;
        try {
            var content = JsonParser.parseString(response).getAsJsonObject().getAsJsonArray("choices").get(0)
                    .getAsJsonObject().getAsJsonObject("message").get("content");
            text = content == null || content.isJsonNull() ? "" : content.getAsJsonPrimitive().getAsString().trim();
        } catch (RuntimeException broken) {
            // OpenRouter reports a failed provider inside a 200 reply too: the player gets one line, not a parser message.
            throw new IllegalStateException("OpenRouter не вернул текст распознавания" + errorMessage(response) + ".");
        }
        return silence(text) ? "" : text;
    }

    /**
     * A chat model, unlike a transcriber, may describe a silent recording instead of returning nothing; that description
     * must not reach the companion as the player's words. A blank result is reported as «не удалось распознать».
     * ponytail: a spoken question answered instead of written down is not caught; seen 0 times in 40 measured phrases.
     */
    private static boolean silence(String text) {
        String bare = text.replaceAll("[\\p{P}\\s]", "").toLowerCase(java.util.Locale.ROOT);
        if (bare.isEmpty() || bare.equals("пустойответ") || bare.equals("тишина") || bare.equals("речинет")
                || bare.equals("нетречи")) return true;
        // The whole reply inside brackets or quotes is a remark about the audio, never a command.
        return text.matches("(?s)^[\\[(«\"*].*[\\])»\"*]$") && !text.substring(1, text.length() - 1).matches("(?s).*[\\[(«\"*\\])»].*");
    }

    private static String errorMessage(String body) {
        try {
            var error = JsonParser.parseString(body).getAsJsonObject().getAsJsonObject("error");
            if (error != null && error.has("message")) return ": " + error.get("message").getAsString();
        } catch (RuntimeException ignored) {
            // A plain-text error carries nothing more useful than the status.
        }
        return "";
    }
}
