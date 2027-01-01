package dev.aicompanion.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.aicompanion.CompanionDiagnostics;
import dev.aicompanion.OpenRouterConfig;

import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Base64;
import java.util.concurrent.CompletableFuture;

final class InworldTtsClient implements VoiceSynthesizer {
    private static final URI SYNTHESIZE = URI.create("https://api.inworld.ai/tts/v1/voice");
    static final InworldTtsClient DEFAULT = new InworldTtsClient(HttpTransport.of(HttpJson.client()), SYNTHESIZE);

    private static final String MODEL = "inworld-tts-2", LANGUAGE = "ru-RU", ENCODING = "LINEAR16";

    private final HttpTransport transport;
    private final URI synthesizeUri;

    InworldTtsClient(HttpTransport transport, URI synthesizeUri) {
        this.transport = transport;
        this.synthesizeUri = synthesizeUri;
    }

    /** The configured default voice when the caller leaves the voice empty. */
    private static String voice(String voiceId) {
        return voiceId.isEmpty() ? OpenRouterConfig.INWORLD_VOICE_ID.getDefault() : voiceId;
    }

    /** All that changes the sound of a line besides its text: the key of the kept audio. */
    static String sound(String voiceId) {
        return voice(voiceId) + "|" + MODEL + "|" + LANGUAGE + "|" + ENCODING;
    }

    @Override
    public CompletableFuture<byte[]> synthesize(String line, String credential, String voiceId, String trace) {
        if (!ProviderKey.valid(credential)) return CompletableFuture.failedFuture(ProviderKey.refused("Inworld"));
        JsonObject body = new JsonObject();
        body.addProperty("text", line);
        body.addProperty("voiceId", voice(voiceId));
        body.addProperty("modelId", MODEL);
        body.addProperty("language", LANGUAGE);
        JsonObject audioConfig = new JsonObject();
        audioConfig.addProperty("audioEncoding", ENCODING);
        body.add("audioConfig", audioConfig);

        HttpRequest request = HttpJson.json(HttpRequest.newBuilder(synthesizeUri))
                .timeout(Duration.ofSeconds(60))
                .header("Authorization", "Basic " + credential)
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                .build();

        return transport.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .thenApply(response -> {
                    CompanionDiagnostics.event(trace, "http_result", "service", "inworld_tts", "status", response.statusCode());
                    CloudVoiceHint.requireVoice("Inworld", response.statusCode());
                    try {
                        JsonObject result = JsonParser.parseString(response.body()).getAsJsonObject();
                        return Base64.getDecoder().decode(result.get("audioContent").getAsString());
                    } catch (RuntimeException broken) {
                        // Gson quotes the whole body in its message, and this one is shown to the player.
                        throw new IllegalStateException("Inworld вернул некорректное аудио.");
                    }
                });
    }
}
