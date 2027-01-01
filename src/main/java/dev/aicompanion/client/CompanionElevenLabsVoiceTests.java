package dev.aicompanion.client;

import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import dev.aicompanion.AICompanionMod;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.config.ConfigTracker;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

import java.io.ByteArrayOutputStream;
import java.net.http.HttpRequest;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Flow;

/** Tests the ElevenLabs payloads and audio conversion without contacting either provider. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionElevenLabsVoiceTests {
    @GameTest(template = "empty")
    public static void elevenLabsTranscribesRussianPcm(GameTestHelper h) {
        var request = ElevenLabsVoiceClient.transcriptionRequest(new byte[]{'A', 'B', 'C'}, "test-key");
        h.assertTrue(request.uri().toString().equals("https://api.elevenlabs.io/v1/speech-to-text"),
                "Unexpected transcription endpoint");
        h.assertTrue(request.headers().firstValue("xi-api-key").orElseThrow().equals("test-key"),
                "ElevenLabs key header is missing");
        String contentType = request.headers().firstValue("Content-Type").orElseThrow();
        h.assertTrue(contentType.startsWith("multipart/form-data; boundary="), "No multipart boundary");
        String boundary = contentType.substring(contentType.indexOf('=') + 1);
        String upload = body(request);
        h.assertTrue(upload.contains("name=\"model_id\"\r\n\r\nscribe_v3\r\n")
                        && upload.contains("name=\"language_code\"\r\n\r\nrus\r\n")
                        && upload.contains("name=\"file_format\"\r\n\r\npcm_s16le_16\r\n")
                        && upload.endsWith("\r\n\r\nAB\r\n--" + boundary + "--\r\n"),
                "Multipart fields or PCM framing changed");
        h.assertTrue(upload.contains("name=\"tag_audio_events\"\r\n\r\nfalse\r\n"),
                "A cough comes back as «(кашель)» and goes to the model as the player's words");
        h.assertTrue(ElevenLabsVoiceClient.transcript("{\"text\":\"  Добудь 5 брёвен  \"}").equals("Добудь 5 брёвен"),
                "Transcript was not returned to the dialogue as text");
        // A malformed header value keeps this client-path check offline even if the duration guard regresses.
        var shortRecording = CompanionSpeech.transcribe(new byte[3199], SpeechListener.ELEVENLABS, "\ninvalid");
        var error = shortRecording.handle((text, failure) -> failure).join();
        h.assertTrue(error != null && error.getMessage().contains("Запись слишком короткая"),
                "A recording under the ElevenLabs minimum reached credential validation");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void elevenLabsVoiceUsesSelectedIdAndPositionalAudioFormat(GameTestHelper h) throws Exception {
        h.assertTrue(SpeechEngine.choose(SpeechProvider.ELEVENLABS, "test-key", true, true, false) == SpeechEngine.ELEVENLABS,
                "The selected cloud voice was replaced by a local voice or Inworld");
        h.assertTrue(SpeechEngine.choose(SpeechProvider.ELEVENLABS, "", true, true, false) == SpeechEngine.WINDOWS,
                "An empty key disabled the local Windows voice");
        var request = ElevenLabsVoiceClient.synthesisRequest("Привет, я Олег!", "test-key", "voice123");
        h.assertTrue(request.uri().toString().equals("https://api.elevenlabs.io/v1/text-to-speech/voice123?output_format=pcm_24000"),
                "Voice ID or output format is missing");
        var json = JsonParser.parseString(body(request)).getAsJsonObject();
        h.assertTrue(json.get("language_code").getAsString().equals("ru")
                        && json.get("text").getAsString().equals("Привет, я Олег!"),
                "Russian speech request was not encoded correctly");
        byte[] samples = {1, -2, 3, -4};
        var sound = VoicePcm.decode(ElevenLabsVoiceClient.voiceWav(samples));
        h.assertTrue(sound.format().getSampleRate() == 24_000 && sound.format().getChannels() == 1
                        && sound.format().getSampleSizeInBits() == 16 && Arrays.equals(sound.bytes(), samples),
                "Minecraft's WAV decoder lost the PCM format or samples");
        h.succeed();
    }

    /** Without it he answered in text and stayed mute, and only the journal knew why. */
    @GameTest(template = "empty")
    public static void aSilentCloudVoiceSaysWhyOnceForTheSameSettings(GameTestHelper h) {
        var hint = new CloudVoiceHint();
        var noId = ElevenLabsVoiceClient.DEFAULT.synthesize("Привет", "test-key", "", "").handle((wav, failure) -> failure).join();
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
            refused(h, "Inworld", () -> InworldTtsClient.DEFAULT.synthesize("Привет", key, "", "test"));
            refused(h, "ElevenLabs", () -> CompanionSpeech.transcribe(audio, SpeechListener.ELEVENLABS, key));
            refused(h, "ElevenLabs", () -> ElevenLabsVoiceClient.DEFAULT.synthesize("Привет", key, "voice123", "test"));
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
        var stub = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        stub.createContext("/", exchange -> {
            sent.add(String.valueOf(exchange.getRequestHeaders().getFirst("Authorization")));
            byte[] reply = "{\"choices\":[{\"message\":{\"content\":\"ok\"}}]}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, reply.length);
            exchange.getResponseBody().write(reply);
            exchange.close();
        });
        stub.start();
        try {
            var own = java.net.URI.create("http://127.0.0.1:" + stub.getAddress().getPort() + "/v1/chat/completions");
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

    /** NeoForge's config loader writes the value it could not read into latest.log: a key typed into the settings file without quotes. */
    @GameTest(template = "empty")
    public static void aKeyWithoutQuotesInTheSettingsFileStaysOutOfTheLog(GameTestHelper h) throws Exception {
        var lines = new java.util.concurrent.ConcurrentLinkedQueue<String>();
        var log = ((LoggerContext) LogManager.getContext(LogUtils.class.getClassLoader(), false)).getRootLogger();
        var ear = new AbstractAppender("aicompanion-key-test", null, null, true, Property.EMPTY_ARRAY) {
            @Override public void append(LogEvent event) { lines.add(event.getMessage().getFormattedMessage() + " " + event.getThrown()); }
        };
        ear.start();
        log.addAppender(ear);
        try {
            // No quotes, only the first one, and a word the loader takes for «true».
            for (String typed : new String[]{"sk-or-v1-secret", "'sk-or-v1-secret", "token-secret"}) {
                Path folder = Files.createTempDirectory("aicompanion-settings-");
                folder.toFile().deleteOnExit();
                var loader = new ConfigTracker();
                // The whole path as the name: the folder of the game, where a real key may lie, is not touched.
                var settings = settings(loader, folder, folder.resolve("aicompanion-client.toml").toString(), typed);
                settings(loader, folder, "another-client.toml", "another-value");
                loader.loadConfigs(ModConfig.Type.CLIENT, folder);
                String restored = settings.get();
                loader.unloadConfigs(ModConfig.Type.CLIENT);
                try (var files = Files.list(folder)) { files.forEach(file -> file.toFile().deleteOnExit()); }
                String leak = lines.stream().filter(line -> line.contains("secret")).findFirst().orElse("");
                h.assertTrue(leak.isEmpty(), "The key is in the log: " + leak);
                h.assertTrue(lines.stream().anyMatch(line -> line.contains("aicompanion-client.toml could not be read")), "The log does not say that the settings were lost");
                h.assertTrue(lines.stream().anyMatch(line -> line.contains("another-client.toml") && line.contains("another-value")), "The line about the settings of another mod is gone");
                h.assertTrue(restored.isEmpty() && Files.readString(folder.resolve("aicompanion-client-1.toml.bak")).contains(typed), "The loader's own work was changed");
                lines.clear();
            }
        } finally { log.removeAppender(ear); }
        h.succeed();
    }

    /** The loader deletes the unreadable file. When it cannot, its own exception carries the value into the crash report and onto the error screen. */
    @GameTest(template = "empty")
    public static void aSettingsFileThatCannotBeReplacedKeepsTheKeyOutOfTheCrash(GameTestHelper h) throws Exception {
        for (boolean held : new boolean[]{false, true}) {
            Path folder = Files.createTempDirectory("aicompanion-settings-"), file = folder.resolve("aicompanion-client.toml");
            var loader = new ConfigTracker();
            // The whole path as the name: the folder of the game, where a real key may lie, is not touched.
            var settings = settings(loader, folder, file.toString(), "sk-or-v1-secret");
            // Read-only, as after «my settings keep being reset»; then open in a program that lets nobody delete it (Windows), in a closed folder (Linux).
            if (!held) file.toFile().setReadOnly();
            // Five former backups, read-only as the files they were copied from: the loader cannot drop the oldest and then copies nothing.
            for (int i = 1; !held && i <= 5; i++) {
                Path former = folder.resolve("aicompanion-client-" + i + ".toml.bak");
                Files.writeString(former, "former");
                former.toFile().setReadOnly();
            }
            try (var program = held ? new java.io.RandomAccessFile(file.toFile(), "r") : null) {
                if (held) folder.toFile().setWritable(false);
                var crash = new java.io.StringWriter();
                try {
                    loader.loadConfigs(ModConfig.Type.CLIENT, folder);
                    h.assertTrue(settings.get().isEmpty(), "The settings were not reset");
                } catch (RuntimeException failed) { failed.printStackTrace(new java.io.PrintWriter(crash)); }
                h.assertFalse(crash.toString().contains("secret"), "The key is in the crash report: " + crash.toString().lines().filter(line -> line.contains("secret")).findFirst().orElse(""));
                h.assertTrue(held || crash.toString().isEmpty(), "A read-only file stops the game: " + crash);
                h.assertTrue(crash.toString().isEmpty() || crash.toString().contains("aicompanion-client.toml"), "The crash does not name the file: " + crash);
                h.assertTrue(held || Files.readString(folder.resolve("aicompanion-client-1.toml.bak")).contains("sk-or-v1-secret"), "The settings were reset with no copy of them");
            } finally {
                folder.toFile().setWritable(true);
                forget(loader, folder);
            }
        }
        h.succeed();
    }

    /** A backup the loader cannot move along stops all its copying, and it deletes the file after that. */
    @GameTest(template = "empty")
    public static void aHeldBackupDoesNotCostTheSettings(GameTestHelper h) throws Exception {
        Path folder = Files.createTempDirectory("aicompanion-settings-"), former = folder.resolve("aicompanion-client-2.toml.bak");
        var loader = new ConfigTracker();
        settings(loader, folder, folder.resolve("aicompanion-client.toml").toString(), "sk-or-v1-secret");
        Files.writeString(former, "former");
        try (var program = new java.io.RandomAccessFile(former.toFile(), "r")) {
            String crash = load(loader, folder);
            h.assertTrue(kept(folder), "The settings are gone: " + crash);
            h.assertFalse(crash.contains("secret"), "The key is in the crash report");
        } finally { forget(loader, folder); }
        h.succeed();
    }

    /** The check moves each file aside and back. What a former check left under that name may be the only copy of the settings. */
    @GameTest(template = "empty")
    public static void aCopyLeftByAFormerCheckIsNotWrittenOver(GameTestHelper h) throws Exception {
        Path folder = Files.createTempDirectory("aicompanion-settings-");
        var loader = new ConfigTracker();
        settings(loader, folder, folder.resolve("aicompanion-client.toml").toString(), "sk-or-v1-secret");
        byte[] typed = Files.readAllBytes(folder.resolve("aicompanion-client.toml"));
        Files.writeString(folder.resolve("aicompanion-client-1.toml.bak"), "former backup");
        String[] left = {"aicompanion-client.toml.tmp", "aicompanion-client.toml-2.tmp", "aicompanion-client-1.toml.bak.tmp"};
        for (String name : left) Files.writeString(folder.resolve(name), "copy in " + name);
        try {
            String crash = load(loader, folder);
            h.assertTrue(crash.isEmpty(), "The game stopped: " + crash);
            for (String name : left) {
                h.assertTrue(Files.exists(folder.resolve(name)) && Files.readString(folder.resolve(name)).equals("copy in " + name), "The former copy is lost: " + name);
            }
            h.assertTrue(java.util.Arrays.equals(typed, Files.readAllBytes(folder.resolve("aicompanion-client-1.toml.bak"))), "The settings are not in the backup as they were");
            h.assertTrue(Files.readString(folder.resolve("aicompanion-client-2.toml.bak")).equals("former backup"), "The former backup is lost");
            try (var files = Files.list(folder)) {
                h.assertTrue(files.filter(file -> file.toString().endsWith(".tmp")).count() == left.length, "The check left a file of its own");
            }
        } finally { forget(loader, folder); }
        h.succeed();
    }

    /** A program that opens the file in the middle of the check, as an antivirus may: the settings stay where the loader and the player look. */
    @GameTest(template = "empty")
    public static void aFileGrabbedInTheMiddleOfTheCheckKeepsTheSettings(GameTestHelper h) throws Exception {
        // A race, hence the tries: the program wins most of them on Windows and none on Linux, where an open file does not stop a rename.
        for (int attempt = 0; attempt < 50; attempt++) {
            Path folder = Files.createTempDirectory("aicompanion-settings-"), aside = folder.resolve("aicompanion-client.toml.tmp");
            var loader = new ConfigTracker();
            settings(loader, folder, folder.resolve("aicompanion-client.toml").toString(), "sk-or-v1-secret");
            var done = new java.util.concurrent.atomic.AtomicBoolean();
            var program = new Thread(() -> {
                while (!done.get()) try (var open = new java.io.RandomAccessFile(aside.toFile(), "r")) {
                    while (!done.get()) Thread.onSpinWait();
                } catch (java.io.IOException notThereYet) { }
            });
            program.start();
            try {
                String crash = load(loader, folder);
                h.assertTrue(kept(folder), "The settings are gone at try " + attempt + ": " + crash);
                h.assertFalse(crash.contains("secret"), "The key is in the crash report");
            } finally {
                done.set(true);
                program.join();
                forget(loader, folder);
            }
        }
        h.succeed();
    }

    /** Settings taken from «defaultconfigs» and written by another build: NeoForge wrote all of them into the log, then each corrected entry. */
    @GameTest(template = "empty")
    public static void settingsFromTheDefaultFolderAreNotWrittenIntoTheLog(GameTestHelper h) throws Exception {
        var lines = new java.util.concurrent.ConcurrentLinkedQueue<String>();
        var log = ((LoggerContext) LogManager.getContext(net.neoforged.neoforge.common.ModConfigSpec.class.getClassLoader(), false)).getRootLogger();
        var ear = new AbstractAppender("aicompanion-default-test", null, null, true, Property.EMPTY_ARRAY) {
            @Override public void append(LogEvent event) { lines.add(event.getMessage().getFormattedMessage()); }
        };
        ear.start();
        log.addAppender(ear);
        String name = "test-aicompanion-client.toml", another = "test-another-client.toml";
        Path folder = Files.createTempDirectory("aicompanion-settings-");
        Path shared = net.neoforged.fml.loading.FMLPaths.GAMEDIR.get().resolve(net.neoforged.fml.loading.FMLConfig.defaultConfigPath());
        Path defaults = shared.resolve(name), others = shared.resolve(another);
        var loader = new ConfigTracker();
        try {
            var settings = settings(loader, folder, name, "''");
            settings(loader, folder, another, "''");
            Files.delete(folder.resolve(name));
            Files.delete(folder.resolve(another));
            Files.createDirectories(shared);
            // A name in another case is an entry of its own to the loader: it is removed, with its value in the line about it.
            Files.writeString(defaults, "apiKey = 'sk-or-v1-secret'\napikey = 'sk-or-v1-secret'\nfromAnotherBuild = true\n");
            Files.writeString(others, "apiKey = 'another-value'\nunknownThere = 'another-entry'\n");
            loader.loadConfigs(ModConfig.Type.CLIENT, folder);
            h.assertTrue(settings.get().equals("sk-or-v1-secret"), "The default settings were not taken");
            String leak = lines.stream().filter(line -> line.contains("secret")).findFirst().orElse("");
            h.assertTrue(leak.isEmpty(), "The key is in the log: " + leak);
            h.assertTrue(lines.stream().anyMatch(line -> line.contains(another) && line.contains("another-value")), "The line about the settings of another mod is gone");
            h.assertTrue(lines.stream().anyMatch(line -> line.contains("unknownThere") && line.contains("another-entry")), "The line about an entry of another mod is gone");
        } finally {
            log.removeAppender(ear);
            Files.deleteIfExists(defaults);
            Files.deleteIfExists(others);
            forget(loader, folder);
        }
        h.succeed();
    }

    private static net.neoforged.neoforge.common.ModConfigSpec.ConfigValue<String> settings(ConfigTracker loader, Path folder, String name, String typed) throws Exception {
        Files.writeString(folder.resolve(name), "apiKey" + " = " + typed + "\n");
        var spec = new net.neoforged.neoforge.common.ModConfigSpec.Builder();
        var value = spec.define("apiKey", "");
        loader.registerConfig(ModConfig.Type.CLIENT, spec.build(), net.neoforged.fml.ModList.get().getModContainerById(AICompanionMod.MOD_ID).orElseThrow(), name);
        return value;
    }

    /** The stack trace of what stopped the loader, or nothing. */
    private static String load(ConfigTracker loader, Path folder) {
        var crash = new java.io.StringWriter();
        try { loader.loadConfigs(ModConfig.Type.CLIENT, folder); }
        catch (RuntimeException stopped) { stopped.printStackTrace(new java.io.PrintWriter(crash)); }
        return crash.toString();
    }

    /** The key is still in the settings file or in the latest backup. */
    private static boolean kept(Path folder) throws java.io.IOException {
        for (String name : new String[]{"aicompanion-client.toml", "aicompanion-client-1.toml.bak"}) {
            Path file = folder.resolve(name);
            if (Files.exists(file) && Files.readString(file).contains("sk-or-v1-secret")) return true;
        }
        return false;
    }

    private static void forget(ConfigTracker loader, Path folder) throws java.io.IOException {
        loader.unloadConfigs(ModConfig.Type.CLIENT);
        try (var files = Files.list(folder)) { files.forEach(left -> { left.toFile().setWritable(true); left.toFile().delete(); }); }
        folder.toFile().delete();
    }

    private static String error(String words) {
        var message = new com.google.gson.JsonObject();
        message.addProperty("message", words);
        var body = new com.google.gson.JsonObject();
        body.add("error", message);
        return body.toString();
    }

    /** What the player reads when his own server gives this answer. */
    private static String told(int status, String body, String key) throws Exception { return told(status, body, key, ""); }

    private static String told(int status, String body, String key, String query) throws Exception {
        var stub = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        stub.createContext("/", exchange -> {
            byte[] reply = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, reply.length);
            exchange.getResponseBody().write(reply);
            exchange.close();
        });
        stub.start();
        try {
            var own = java.net.URI.create("http://127.0.0.1:" + stub.getAddress().getPort() + "/v1/chat/completions" + query);
            return OpenRouterClient.post(own, new com.google.gson.JsonObject(), false, "test", false, key).orTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
                    .handle((answer, failure) -> failure == null ? "" : (failure.getCause() == null ? failure : failure.getCause()).getMessage()).join();
        } finally { stub.stop(0); }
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

    private static String body(HttpRequest request) {
        var result = new CompletableFuture<String>();
        var bytes = new ByteArrayOutputStream();
        request.bodyPublisher().orElseThrow().subscribe(new Flow.Subscriber<ByteBuffer>() {
            public void onSubscribe(Flow.Subscription subscription) { subscription.request(Long.MAX_VALUE); }
            public void onNext(ByteBuffer buffer) {
                byte[] chunk = new byte[buffer.remaining()];
                buffer.get(chunk);
                bytes.writeBytes(chunk);
            }
            public void onError(Throwable error) { result.completeExceptionally(error); }
            public void onComplete() { result.complete(bytes.toString(StandardCharsets.UTF_8)); }
        });
        return result.orTimeout(2, java.util.concurrent.TimeUnit.SECONDS).join();
    }
}
