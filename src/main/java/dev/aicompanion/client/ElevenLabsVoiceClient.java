package dev.aicompanion.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import dev.aicompanion.CompanionDiagnostics;

import javax.sound.sampled.AudioFormat;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** ElevenLabs REST adapter for captured PCM and Russian companion replies. */
final class ElevenLabsVoiceClient implements VoiceTranscriber, VoiceSynthesizer {
    private static final String API = "https://api.elevenlabs.io/v1/";
    private static final AudioFormat VOICE_FORMAT = new AudioFormat(24_000, 16, 1, true, false);
    static final ElevenLabsVoiceClient DEFAULT = new ElevenLabsVoiceClient(
            HttpTransport.of(HttpJson.client()), API);

    private static final String MODEL = "eleven_flash_v2_5", LANGUAGE = "ru", OUTPUT = "pcm_24000";

    private final HttpTransport transport;
    private final String api;

    ElevenLabsVoiceClient(HttpTransport transport, String api) {
        this.transport = transport;
        this.api = api.endsWith("/") ? api : api + "/";
    }

    /** All that changes the sound of a line besides its text: the key of the kept audio. */
    static String sound(String voiceId) {
        return voiceId + "|" + MODEL + "|" + LANGUAGE + "|" + OUTPUT;
    }

    @Override
    public CompletableFuture<String> transcribe(byte[] audio, String key) {
        if (!ProviderKey.valid(key)) return CompletableFuture.failedFuture(ProviderKey.refused("ElevenLabs"));
        return transport.sendAsync(buildTranscriptionRequest(audio, key), HttpResponse.BodyHandlers.ofString()).thenApply(response -> {
            requireSuccess(response, "распознавание речи");
            return transcript(response.body());
        });
    }

    static HttpRequest transcriptionRequest(byte[] audio, String key) {
        return DEFAULT.buildTranscriptionRequest(audio, key);
    }

    HttpRequest buildTranscriptionRequest(byte[] audio, String key) {
        String boundary = UUID.randomUUID().toString();
        String headers = field(boundary, "model_id", "scribe_v3")
                + field(boundary, "language_code", "rus")
                + field(boundary, "numbers_format", "digits")
                + field(boundary, "file_format", "pcm_s16le_16")
                + field(boundary, "timestamps_granularity", "none")
                // On by default: a cough comes back as a tag like «(кашель)» and goes to the model as the player's words.
                + field(boundary, "tag_audio_events", "false")
                + "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"file\"; filename=\"recording.pcm\"\r\n"
                + "Content-Type: application/octet-stream\r\n\r\n";
        int frameSize = MicrophoneRecorder.FORMAT.getFrameSize();
        return request("speech-to-text", key)
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(BodyPublishers.concat(BodyPublishers.ofString(headers),
                        BodyPublishers.ofByteArray(audio, 0, audio.length - audio.length % frameSize),
                        BodyPublishers.ofString("\r\n--" + boundary + "--\r\n")))
                .build();
    }

    @Override
    public CompletableFuture<byte[]> synthesize(String text, String key, String voiceId, String trace) {
        if (!ProviderKey.valid(key)) return CompletableFuture.failedFuture(ProviderKey.refused("ElevenLabs"));
        if (!voiceId.matches("[A-Za-z0-9_-]+")) {
            return CompletableFuture.failedFuture(new IllegalStateException("Укажи ID голоса ElevenLabs в настройках мода."));
        }
        return transport.sendAsync(buildSynthesisRequest(text, key, voiceId), HttpResponse.BodyHandlers.ofByteArray()).thenApply(response -> {
            CompanionDiagnostics.event(trace, "http_result", "service", "elevenlabs_tts", "status", response.statusCode());
            CloudVoiceHint.requireVoice("ElevenLabs", response.statusCode());
            return voiceWav(response.body());
        });
    }

    static HttpRequest synthesisRequest(String text, String key, String voiceId) {
        return DEFAULT.buildSynthesisRequest(text, key, voiceId);
    }

    HttpRequest buildSynthesisRequest(String text, String key, String voiceId) {
        JsonObject body = new JsonObject();
        body.addProperty("text", text);
        body.addProperty("model_id", MODEL);
        body.addProperty("language_code", LANGUAGE);
        return request("text-to-speech/" + voiceId + "?output_format=" + OUTPUT, key)
                .header("Content-Type", HttpJson.CONTENT_TYPE)
                .POST(BodyPublishers.ofString(body.toString()))
                .build();
    }

    static String transcript(String json) {
        try {
            var root = JsonParser.parseString(json);
            if (root.isJsonObject()) {
                var text = root.getAsJsonObject().get("text");
                if (text != null && text.isJsonPrimitive() && text.getAsJsonPrimitive().isString()) {
                    return text.getAsString().trim();
                }
            }
        } catch (JsonParseException ignored) {
            // Report the response shape without logging the response body.
        }
        throw new IllegalStateException("ElevenLabs вернул некорректный результат распознавания.");
    }

    static byte[] voiceWav(byte[] audio) {
        if (audio.length == 0 || audio.length % VOICE_FORMAT.getFrameSize() != 0) {
            throw new IllegalStateException("ElevenLabs вернул некорректное аудио.");
        }
        return VoicePcm.wrapAsWav(audio, VOICE_FORMAT);
    }

    private HttpRequest.Builder request(String path, String key) {
        return HttpRequest.newBuilder(URI.create(api + path))
                .timeout(Duration.ofSeconds(60))
                .header("xi-api-key", key);
    }

    private static String field(String boundary, String name, String value) {
        return "--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n" + value + "\r\n";
    }

    private static void requireSuccess(HttpResponse<?> response, String operation) {
        int status = response.statusCode();
        if (status < 200 || status >= 300) {
            throw new IllegalStateException("ElevenLabs, " + operation + " (HTTP " + status + ").");
        }
    }
}
