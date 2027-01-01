package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionDiagnostics;
import dev.aicompanion.DiagnosticSink;
import dev.aicompanion.FileDiagnosticSink;
import dev.aicompanion.MemoryDiagnosticSink;
import dev.aicompanion.SecretRedactor;
import dev.aicompanion.entity.CompanionMemory;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

/** The diagnostics journal masks credentials in rows, fields, failures and the game log, and stays silent when off. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDiagnosticsTests {
    private static final String EXACT_SECRET = "exact-secret-7890";
    private static final String PASSWORD_SECRET = "hunter2-secret";
    private static final String TOKEN_SECRET = "abc123secret456";
    private static final String GITHUB_SECRET = "ghp_1234567890abcdefghij";
    private static final String GOOGLE_SECRET = "AIzaSyD-1234567890abcdef";
    private static final String OPENAI_SECRET = "sk-proj-1234567890abcdefghij";
    private static final String URL_SECRET = "url_secret_123456";
    private static final String OPENROUTER_UPPER = "SK-OR-V1-OPENROUTERUPPER";
    private static final String OPENROUTER_MIXED = "Sk-or-v1-OpenRouterMixed";
    private static final String OPENROUTER_ESCAPED = "JSON error body\\nsk-or-v1-openrouter-escaped";
    private static final String OPENROUTER_ENCODED = "Bearer%20sk-or-v1-openrouter-encoded";
    private static final String OPENROUTER_PREFIXED = "my_sk-or-v1-openrouter-prefixed";
    private static final String OPENROUTER_GLUED = "xsk-or-v1-openrouter-glued";
    private static final String OPENROUTER_SHORT = "sk-or-v1-a";
    private static final String BEARER_SECRET = "bearerToken123456";
    private static final String ENTITY_ID = "53767c0f-5e96-43b8-84dd-f8d9daf2f039";
    private static final String MODEL_NAME = "deepseek/deepseek-v4-flash";
    private static final String STATE_SNAPSHOT = "woodBreaking=target=null,dirtBreaking=target=null";
    private static final String POSITION = "x=0.1234567890123456, y=64.0, z=-3.5";
    private static final String ERROR_TOKENS = "You requested up to 4096 tokens, but can only afford 1200.";
    private static final String ERROR_KEY = "Укажи API-ключ OpenRouter в настройках мода…";
    private static final String BEARER_COLON = "Bearer abcdefgh12:tail567890";

    @GameTest(template = "empty")
    public static void journalMasksCredentialsAndKeepsDiagnosticShape(GameTestHelper h) throws Exception {
        Path directory = Files.createTempDirectory("aicompanion-diagnostics-");
        try {
            FileDiagnosticSink sink = new FileDiagnosticSink(directory, Runnable::run, Clock.systemUTC());
            sink.configure(true, EXACT_SECRET);
            sink.event("trace-1", "leak_probe",
                    "password", "Пароль: " + PASSWORD_SECRET,
                    "token", "token=" + TOKEN_SECRET,
                    "github", GITHUB_SECRET,
                    "google", GOOGLE_SECRET,
                    "openai", OPENAI_SECRET,
                    "openRouterUpper", OPENROUTER_UPPER,
                    "openRouterMixed", OPENROUTER_MIXED,
                    "openRouterEscaped", OPENROUTER_ESCAPED,
                    "openRouterEncoded", OPENROUTER_ENCODED,
                    "openRouterPrefixed", OPENROUTER_PREFIXED,
                    "openRouterGlued", OPENROUTER_GLUED,
                    "openRouterShort", OPENROUTER_SHORT,
                    "url", "https://example.test/v1?api_key=" + URL_SECRET + "&x=1",
                    "exact", EXACT_SECRET,
                    "bearer", "Bearer " + BEARER_SECRET,
                    "bearerColon", BEARER_COLON,
                    "entity", ENTITY_ID,
                    "model", MODEL_NAME,
                    "state", STATE_SNAPSHOT,
                    "position", POSITION,
                    "failureType", "HttpConnectTimeoutException",
                    "concurrentType", "java.util.ConcurrentModificationException",
                    "frames", List.of("dev.aicompanion.entity.CompanionExpeditionSupply"),
                    "errorTokens", ERROR_TOKENS,
                    "errorKey", ERROR_KEY,
                    "stand", "x=12, y=64, z=-3");
            sink.flush();
            String journal = Files.readString(directory.resolve("companion-latest.jsonl"));
            for (String secret : List.of(EXACT_SECRET, PASSWORD_SECRET, TOKEN_SECRET, GITHUB_SECRET,
                    GOOGLE_SECRET, OPENAI_SECRET, URL_SECRET, BEARER_SECRET)) {
                h.assertTrue(!journal.contains(secret), "Secret leaked into the journal: " + secret);
            }
            h.assertTrue(journal.contains("[скрыто]") || journal.contains(SecretRedactor.REDACTED), "No mask in the journal: " + journal);
            String leakRow = Files.readAllLines(directory.resolve("companion-latest.jsonl")).stream()
                    .filter(line -> line.contains("\"event\":\"leak_probe\"")).findFirst().orElse("");
            h.assertTrue(!leakRow.isEmpty(), "The leak probe row is missing: " + journal);
            var parsed = JsonParser.parseString(leakRow).getAsJsonObject();
            h.assertTrue(parsed.get("stand").getAsString().equals("x=12, y=64, z=-3"),
                    "Diagnostic coordinates were masked: " + parsed.get("stand"));
            h.assertTrue(parsed.get("entity").getAsString().equals(ENTITY_ID), "Entity id was masked: " + parsed.get("entity"));
            h.assertTrue(parsed.get("model").getAsString().equals(MODEL_NAME), "Model name was masked: " + parsed.get("model"));
            h.assertTrue(parsed.get("state").getAsString().equals(STATE_SNAPSHOT), "State snapshot was masked: " + parsed.get("state"));
            h.assertTrue(parsed.get("position").getAsString().equals(POSITION), "Position was masked: " + parsed.get("position"));
            h.assertTrue(parsed.get("failureType").getAsString().equals("HttpConnectTimeoutException"),
                    "Failure class name was masked: " + parsed.get("failureType"));
            h.assertTrue(parsed.get("concurrentType").getAsString().equals("java.util.ConcurrentModificationException"),
                    "Exception class name was masked: " + parsed.get("concurrentType"));
            h.assertTrue(parsed.get("frames").toString().contains("CompanionExpeditionSupply"),
                    "Frame class name was masked: " + parsed.get("frames"));
            h.assertTrue(parsed.get("errorTokens").getAsString().equals(ERROR_TOKENS),
                    "Error text after the word tokens was changed: " + parsed.get("errorTokens"));
            h.assertTrue(parsed.get("errorKey").getAsString().equals(ERROR_KEY),
                    "Error text after API-ключ was changed: " + parsed.get("errorKey"));
            h.assertTrue(parsed.get("bearerColon").getAsString().equals("Bearer [REDACTED]"),
                    "Bearer token with a colon was only partly masked: " + parsed.get("bearerColon"));
            h.assertTrue(parsed.get("openRouterUpper").getAsString().equals(CompanionMemory.MASK),
                    "Uppercase OpenRouter key was not masked: " + parsed.get("openRouterUpper"));
            h.assertTrue(parsed.get("openRouterMixed").getAsString().equals(CompanionMemory.MASK),
                    "Mixed-case OpenRouter key was not masked: " + parsed.get("openRouterMixed"));
            h.assertTrue(parsed.get("openRouterEscaped").getAsString().equals("JSON error body\\n" + CompanionMemory.MASK),
                    "OpenRouter key after a literal \\n was not masked: " + parsed.get("openRouterEscaped"));
            h.assertTrue(parsed.get("openRouterEncoded").getAsString().equals("Bearer%20" + CompanionMemory.MASK),
                    "URL-encoded OpenRouter key was not masked: " + parsed.get("openRouterEncoded"));
            h.assertTrue(parsed.get("openRouterPrefixed").getAsString().equals("my_" + CompanionMemory.MASK),
                    "Prefixed OpenRouter key was not masked: " + parsed.get("openRouterPrefixed"));
            h.assertTrue(parsed.get("openRouterGlued").getAsString().equals("x" + CompanionMemory.MASK),
                    "Glued OpenRouter key was not masked: " + parsed.get("openRouterGlued"));
            h.assertTrue(parsed.get("openRouterShort").getAsString().equals(CompanionMemory.MASK),
                    "Truncated OpenRouter key was not masked: " + parsed.get("openRouterShort"));
            h.assertTrue(!journal.contains("tail567890"), "Bearer token tail leaked into the journal");
            h.assertTrue(parsed.get("scope") == null, "The leak probe took the startup row");
            for (String line : Files.readAllLines(directory.resolve("companion-latest.jsonl"))) {
                JsonParser.parseString(line).getAsJsonObject();
            }
            sink.failure("trace-1", "probe", new IllegalStateException("Пароль: " + PASSWORD_SECRET));
            sink.flush();
            String failed = Files.readString(directory.resolve("companion-latest.jsonl"));
            h.assertTrue(!failed.contains(PASSWORD_SECRET), "Secret leaked through failure(): " + failed);
            h.assertTrue(failed.contains("\"event\":\"error\""), "Failure was not recorded: " + failed);
            sink.event("trace-1", "after_secret", "value", EXACT_SECRET);
            sink.flush();
            h.assertTrue(!Files.readString(directory.resolve("companion-latest.jsonl")).contains(EXACT_SECRET),
                    "Registered secret leaked into a later row");
            h.succeed();
        } finally {
            delete(directory);
        }
    }

    @GameTest(template = "empty", batch = "diagnostics_game_log")
    public static void sayMasksSecretInTheGameLogAndJournal(GameTestHelper h) throws Exception {
        CapturedLog captured = captureLog("aicompanion-diagnostics-test");
        var lines = captured.lines();
        Path directory = Files.createTempDirectory("aicompanion-diagnostics-");
        try {
            FileDiagnosticSink sink = new FileDiagnosticSink(directory, Runnable::run, Clock.systemUTC());
            sink.configure(true);
            sink.say("trace-1", "say_probe", "Пароль: " + PASSWORD_SECRET);
            sink.flush();
            String journal = Files.readString(directory.resolve("companion-latest.jsonl"));
            h.assertTrue(!journal.contains(PASSWORD_SECRET), "Secret leaked into the journal: " + journal);
            h.assertTrue(lines.stream().anyMatch(line -> line.contains("say_probe")), "say() did not reach the game log: " + lines);
            h.assertTrue(lines.stream().noneMatch(line -> line.contains(PASSWORD_SECRET)), "Secret leaked into the game log: " + lines);
            h.assertTrue(lines.stream().anyMatch(line -> line.contains("[скрыто]")), "The game log was not masked: " + lines);
            h.succeed();
        } finally {
            captured.close();
            delete(directory);
        }
    }

    @GameTest(template = "empty", batch = "diagnostics_disabled")
    public static void disabledDiagnosticsWritesAndLogsNothing(GameTestHelper h) throws Exception {
        CapturedLog captured = captureLog("aicompanion-diagnostics-off-test");
        var lines = captured.lines();
        Path directory = Files.createTempDirectory("aicompanion-diagnostics-");
        try {
            FileDiagnosticSink sink = new FileDiagnosticSink(directory, Runnable::run, Clock.systemUTC());
            sink.configure(false);
            sink.event("trace-1", "off_event");
            sink.say("trace-1", "off_say", "Пароль: " + PASSWORD_SECRET);
            sink.failure("trace-1", "off_failure", new IllegalStateException(PASSWORD_SECRET));
            sink.flush();
            h.assertTrue(!Files.exists(directory.resolve("companion-latest.jsonl")), "Disabled diagnostics wrote a file");
            h.assertTrue(lines.stream().noneMatch(line -> line.contains("off_say") || line.contains(PASSWORD_SECRET)),
                    "Disabled diagnostics reached the game log: " + lines);
            h.succeed();
        } finally {
            captured.close();
            delete(directory);
        }
    }

    @GameTest(template = "empty", batch = "diagnostics_facade")
    public static void facadeUsesInstalledSinkAndMasksItsFields(GameTestHelper h) throws Exception {
        MemoryDiagnosticSink memory = new MemoryDiagnosticSink();
        DiagnosticSink previous = CompanionDiagnostics.install(memory);
        try {
            CompanionDiagnostics.configure(true, EXACT_SECRET);
            CompanionDiagnostics.event("trace-1", "facade_probe", "text", "Пароль: " + PASSWORD_SECRET, "exact", EXACT_SECRET);
            List<String> rows = memory.lines();
            h.assertTrue(rows.stream().anyMatch(row -> row.contains("\"event\":\"facade_probe\"")), "The facade did not reach the installed sink: " + rows);
            h.assertTrue(memory.lines().stream().noneMatch(row -> row.contains(PASSWORD_SECRET) || row.contains(EXACT_SECRET)),
                    "The installed sink received a secret: " + rows);
            h.succeed();
        } finally {
            CompanionDiagnostics.install(previous);
        }
    }

    private record CapturedLog(ConcurrentLinkedQueue<String> lines, Runnable detach) {
        void close() { detach.run(); }
    }

    /** Captures the root logger for one test and detaches the appender when the test is done. */
    private static CapturedLog captureLog(String appenderName) {
        var lines = new ConcurrentLinkedQueue<String>();
        var log = ((LoggerContext) LogManager.getContext(LogUtils.class.getClassLoader(), false)).getRootLogger();
        var ear = new AbstractAppender(appenderName, null, null, true, Property.EMPTY_ARRAY) {
            @Override public void append(LogEvent event) { lines.add(event.getMessage().getFormattedMessage()); }
        };
        ear.start();
        log.addAppender(ear);
        return new CapturedLog(lines, () -> log.removeAppender(ear));
    }

    private static void delete(Path directory) {
        try (var walk = Files.walk(directory)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try { Files.deleteIfExists(path); } catch (IOException ignored) { }
            });
        } catch (IOException ignored) { }
    }
}
