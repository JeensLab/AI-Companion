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
    private static final URI CHAT = URI.create("https://openrouter.ai/api/v1/chat/completions");
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();

    private OpenRouterSttClient() {
    }

    static CompletableFuture<String> transcribe(byte[] audio, String key, String companionName) {
        return HTTP.sendAsync(request(audio, key, companionName), HttpResponse.BodyHandlers.ofString())
                .thenApply(response -> {
                    if (response.statusCode() < 200 || response.statusCode() >= 300) {
                        throw new IllegalStateException("Распознавание через OpenRouter: HTTP " + response.statusCode()
                                + errorMessage(response.body()));
                    }
                    return transcript(response.body());
                });
    }

    static HttpRequest request(byte[] audio, String key, String companionName) {
        return HttpRequest.newBuilder(CHAT)
                .timeout(Duration.ofSeconds(30))
                .header("Authorization", "Bearer " + key)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body(audio, companionName)))
                .build();
    }

    static String body(byte[] audio, String companionName) {
        JsonObject system = new JsonObject();
        system.addProperty("role", "system");
        // The game words: without them «в Незер» came back as «в низине».
        system.addProperty("content", "Дословно запиши русскую речь игрока в Minecraft, обращённую к компаньону по имени "
                + companionName + ". Игровые слова: Незер, Энд, верстак, кирка, кварц, незерак, булыжник, сундук. "
                + "Ответь только услышанным текстом, без кавычек и пояснений. Если речи нет — пустой ответ.");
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
        body.addProperty("model", MODEL);
        body.addProperty("temperature", 0);
        body.addProperty("max_tokens", 300);
        body.add("messages", messages);
        return body.toString();
    }

    static String transcript(String response) {
        var content = JsonParser.parseString(response).getAsJsonObject().getAsJsonArray("choices").get(0)
                .getAsJsonObject().getAsJsonObject("message").get("content");
        return content == null || content.isJsonNull() ? "" : content.getAsString().trim();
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
