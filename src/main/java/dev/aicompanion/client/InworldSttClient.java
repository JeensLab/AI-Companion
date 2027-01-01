package dev.aicompanion.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Base64;
import java.util.concurrent.CompletableFuture;

/** Sends captured LINEAR16 audio to Inworld speech-to-text. */
final class InworldSttClient implements VoiceTranscriber {
    private static final URI TRANSCRIBE = URI.create("https://api.inworld.ai/stt/v1/transcribe");
    static final InworldSttClient DEFAULT = new InworldSttClient(HttpTransport.of(HttpJson.client()), TRANSCRIBE);

    private final HttpTransport transport;
    private final URI transcribeUri;

    InworldSttClient(HttpTransport transport, URI transcribeUri) {
        this.transport = transport;
        this.transcribeUri = transcribeUri;
    }

    @Override
    public CompletableFuture<String> transcribe(byte[] audio, String credential) {
        if (!ProviderKey.valid(credential)) return CompletableFuture.failedFuture(ProviderKey.refused("Inworld"));
        JsonObject config = new JsonObject();
        config.addProperty("modelId", "inworld/inworld-stt-1");
        config.addProperty("audioEncoding", "AUTO_DETECT");
        config.addProperty("language", "ru");
        config.addProperty("sampleRateHertz", 16_000);
        config.addProperty("numberOfChannels", 1);

        JsonObject audioData = new JsonObject();
        audioData.addProperty("content", Base64.getEncoder().encodeToString(VoicePcm.wrapAsWav(audio, MicrophoneRecorder.FORMAT)));
        JsonObject body = new JsonObject();
        body.add("transcribeConfig", config);
        body.add("audioData", audioData);

        HttpRequest request = HttpJson.json(HttpRequest.newBuilder(transcribeUri))
                .timeout(Duration.ofSeconds(60))
                .header("Authorization", "Basic " + credential)
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                .build();

        return transport.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .thenApply(response -> {
                    if (response.statusCode() < 200 || response.statusCode() >= 300) {
                        throw new IllegalStateException(readError(response.body(), response.statusCode(), credential));
                    }
                    try {
                        JsonObject root = JsonParser.parseString(response.body()).getAsJsonObject();
                        return root.getAsJsonObject("transcription").get("transcript").getAsString().trim();
                    } catch (RuntimeException broken) {
                        // Gson quotes the whole body in its message, and this one is shown to the player.
                        throw new IllegalStateException("Inworld вернул некорректный результат распознавания.");
                    }
                });
    }

    static String readError(String body, int statusCode, String credential) {
        try {
            JsonObject root = JsonParser.parseString(body).getAsJsonObject();
            if (root.has("error")) {
                var error = root.get("error");
                if (error.isJsonObject() && error.getAsJsonObject().has("message")) {
                    return "Inworld STT (HTTP " + statusCode + "): "
                            + ProviderKey.hidden(error.getAsJsonObject().get("message").getAsString(), credential);
                }
                if (error.isJsonPrimitive()) {
                    return "Inworld STT (HTTP " + statusCode + "): " + ProviderKey.hidden(error.getAsString(), credential);
                }
            }
            if (root.has("message")) {
                return "Inworld STT (HTTP " + statusCode + "): " + ProviderKey.hidden(root.get("message").getAsString(), credential);
            }
        } catch (RuntimeException ignored) {
            // The service can return a plain-text error rather than a JSON object.
        }
        // Before the cut: half a key is not found any more.
        String safeBody = body == null ? "" : ProviderKey.hidden(body, credential).replaceAll("[\\r\\n]+", " ").trim();
        if (safeBody.length() > 240) safeBody = safeBody.substring(0, 240) + "…";
        return safeBody.isEmpty()
                ? "Inworld STT вернул HTTP " + statusCode
                : "Inworld STT (HTTP " + statusCode + "): " + safeBody;
    }
}
