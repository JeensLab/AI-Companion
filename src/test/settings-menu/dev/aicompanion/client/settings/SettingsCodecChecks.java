package dev.aicompanion.client.settings;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import dev.aicompanion.client.OpenRouterClient;
import net.minecraft.client.KeyMapping;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** Export/import codec: what may leave the computer, what is rejected and how an import rolls back. */
public final class SettingsCodecChecks {
    private static final int MAX_BYTES = 1024 * 1024;

    private SettingsCodecChecks() { }

    public static void run() throws IOException {
        var fixture = new Fixture();
        var source = fixture.source();
        var resolver = new Resolver();
        var validator = SettingsCodec.EndpointValidator.PORTABLE;
        snapshotAndRoundTrip(fixture, source, resolver, validator);
        snapshotOmitsSecrets(fixture, source, resolver, validator);
        fileLimitsAndGarbage();
        prepareRejectsBadInput(fixture, source, resolver, validator);
        prepareSolvesServerAndBindings(fixture, source, resolver, validator);
        importRollsBack();
    }

    private static void snapshotAndRoundTrip(Fixture fixture, SettingsCodec.ConfigSource source,
                                             SettingsCodec.EndpointResolver resolver, SettingsCodec.EndpointValidator validator) throws IOException {
        fixture.toggle.set(false);
        fixture.count.set(7);
        fixture.text.set("value");
        fixture.mode.set(Mode.TWO);
        fixture.apiKey.set("local-secret");
        fixture.apiUrl.set("https://example.test/v1");
        KeyMapping key = key("test.key", GLFW.GLFW_KEY_B);
        key.setKeyModifierAndCode(KeyModifier.CONTROL, key.getKey());
        JsonObject snapshot = SettingsCodec.snapshot(new KeyMapping[]{key}, source, resolver, validator);
        JsonObject settings = snapshot.getAsJsonObject("settings");
        check(settings.has("testToggle") && !settings.get("testToggle").getAsBoolean(), "Toggle was not exported");
        check(settings.has("testCount") && settings.get("testCount").getAsInt() == 7, "Number was not exported");
        check(settings.has("testText") && settings.get("testText").getAsString().equals("value"), "Text was not exported");
        check(settings.has("testMode") && settings.get("testMode").getAsString().equals("TWO"), "Enum was not exported");
        check(settings.has("testApiUrl") && settings.get("testApiUrl").getAsString().equals("https://example.test/v1"), "Portable address was not exported");
        check(!settings.has("testApiKey"), "The API key was exported");
        JsonObject keys = snapshot.getAsJsonObject("keys");
        check(keys.has("test.key") && keys.get("test.key").getAsString().endsWith(":CONTROL"), "The key binding was not exported: " + keys);
        Path folder = Files.createTempDirectory("aicompanion-codec-");
        Path file = folder.resolve("settings.json");
        SettingsCodec.write(file, snapshot);
        JsonObject read = SettingsCodec.read(file);
        check(read.equals(snapshot), "The exported file did not read back as written");
        try (var files = Files.list(folder)) {
            check(files.count() == 1, "A temporary file was left behind");
        }
        fixture.toggle.set(true);
        fixture.count.set(5);
        fixture.text.set("hello");
        fixture.mode.set(Mode.ONE);
        KeyMapping restored = key("test.key", GLFW.GLFW_KEY_B);
        SettingsCodec.Import prepared = SettingsCodec.prepare(snapshot, new KeyMapping[]{restored}, source, resolver, validator);
        check(prepared.newServer() == null, "An unchanged server was offered as a new one");
        prepared.apply(() -> { });
        check(!fixture.toggle.current() && fixture.count.current() == 7 && fixture.text.current().equals("value") && fixture.mode.current() == Mode.TWO,
                "Import did not apply the settings");
        check(restored.getKeyModifier() == KeyModifier.CONTROL, "Import did not apply the key modifier");
    }

    private static void snapshotOmitsSecrets(Fixture fixture, SettingsCodec.ConfigSource source,
                                             SettingsCodec.EndpointResolver resolver, SettingsCodec.EndpointValidator validator) {
        String field = fixture.serverField;
        for (String secret : new String[]{"https://host/v1/TOKEN", "https://user:pass@host/v1", "https://host/v1?token=abc123",
                "https://host/v1#fragment", "https://host/v1/sk-or-secret-1234567890"}) {
            fixture.apiUrl.set(secret);
            JsonObject snapshot = SettingsCodec.snapshot(new KeyMapping[0], source, resolver, validator);
            check(!snapshot.getAsJsonObject("settings").has(field), "A secret-bearing address was exported: " + secret);
        }
        for (String safe : new String[]{"https://api.openai.com/v1", "http://localhost:11434/v1", "https://proxy.example/v1/chat/completions"}) {
            fixture.apiUrl.set(safe);
            JsonObject snapshot = SettingsCodec.snapshot(new KeyMapping[0], source, resolver, validator);
            check(snapshot.getAsJsonObject("settings").has(field), "A portable address was left out: " + safe);
        }
        fixture.apiKey.set("abc123");
        fixture.toggle.set(false);
        fixture.count.set(7);
        fixture.text.set("value");
        fixture.mode.set(Mode.TWO);
        for (String secret : new String[]{"https://proxy.example/key/abc123/v1", "https://proxy.example/key/abc%31%32%33/v1"}) {
            fixture.apiUrl.set(secret);
            JsonObject snapshot = SettingsCodec.snapshot(new KeyMapping[0], source, resolver, validator);
            JsonObject settings = snapshot.getAsJsonObject("settings");
            check(!settings.has(field), "An address with the configured key in its path was exported: " + secret);
            check(settings.has("testToggle") && !settings.get("testToggle").getAsBoolean()
                    && settings.has("testCount") && settings.get("testCount").getAsInt() == 7
                    && settings.has("testText") && settings.get("testText").getAsString().equals("value")
                    && settings.has("testMode") && settings.get("testMode").getAsString().equals("TWO"),
                    "Other settings were lost when the key-bearing address was omitted: " + secret);
            check(!settings.has("testApiKey"), "The API key was exported: " + secret);
        }
        fixture.apiUrl.set("https://proxy.example/v1/chat/completions");
        JsonObject control = SettingsCodec.snapshot(new KeyMapping[0], source, resolver, validator);
        JsonObject controlSettings = control.getAsJsonObject("settings");
        check(controlSettings.has(field), "A portable address was left out with a short configured key");
        check(controlSettings.has("testToggle") && controlSettings.has("testCount") && controlSettings.has("testText") && controlSettings.has("testMode"),
                "Other settings were lost with the control address");
        check(!controlSettings.has("testApiKey"), "The API key was exported in the control");
        fixture.apiKey.set("");
        fixture.apiUrl.set("");
        JsonObject blank = SettingsCodec.snapshot(new KeyMapping[0], source, resolver, validator);
        check(blank.getAsJsonObject("settings").has(field), "An empty address (OpenRouter) was left out");
    }

    private static void fileLimitsAndGarbage() throws IOException {
        Path folder = Files.createTempDirectory("aicompanion-codec-");
        Path file = folder.resolve("settings.json");
        JsonObject huge = new JsonObject();
        huge.addProperty("format", "x");
        huge.addProperty("value", "a".repeat(MAX_BYTES + 100));
        expectThrows(IOException.class, "Settings file too large", () -> SettingsCodec.write(file, huge));
        Files.writeString(file, "{\"format\":\"x\"} trailing", StandardCharsets.UTF_8);
        expectThrows(IOException.class, "Invalid settings file", () -> SettingsCodec.read(file));
        Files.write(file, new byte[MAX_BYTES + 1]);
        expectThrows(IOException.class, "Settings file too large", () -> SettingsCodec.read(file));
        JsonObject small = new JsonObject();
        small.addProperty("format", "x");
        SettingsCodec.write(file, small);
        check(SettingsCodec.read(file).equals(small), "A rewritten file did not replace the previous one");
        try (var files = Files.list(folder)) {
            check(files.count() == 1, "A temporary file was left behind after replacing");
        }
    }

    private static void prepareRejectsBadInput(Fixture fixture, SettingsCodec.ConfigSource source,
                                               SettingsCodec.EndpointResolver resolver, SettingsCodec.EndpointValidator validator) {
        expectThrows(IllegalArgumentException.class, "Unknown settings format",
                () -> SettingsCodec.prepare(json("{\"format\":\"old\",\"settings\":{},\"keys\":{}}"), new KeyMapping[0], source, resolver, validator));
        expectThrows(IllegalArgumentException.class, "No companion settings",
                () -> SettingsCodec.prepare(json("{\"format\":\"oleg-settings-v1\",\"settings\":{},\"keys\":{}}"), new KeyMapping[0], source, resolver, validator));
        expectThrows(IllegalArgumentException.class, "Wrong setting type",
                () -> SettingsCodec.prepare(json("{\"format\":\"oleg-settings-v1\",\"settings\":{\"testToggle\":\"yes\"},\"keys\":{}}"), new KeyMapping[0], source, resolver, validator));
        expectThrows(IllegalArgumentException.class, "Invalid setting",
                () -> SettingsCodec.prepare(json("{\"format\":\"oleg-settings-v1\",\"settings\":{\"testCount\":99},\"keys\":{}}"), new KeyMapping[0], source, resolver, validator));
        expectThrows(IllegalArgumentException.class, "Wrong setting type",
                () -> SettingsCodec.prepare(json("{\"format\":\"oleg-settings-v1\",\"settings\":{\"testCount\":1.5},\"keys\":{}}"), new KeyMapping[0], source, resolver, validator));
        String field = fixture.serverField;
        fixture.apiKey.set("");
        for (String secret : new String[]{"https://host/v1/TOKEN", "https://user:pass@host/v1", "https://host/v1?token=abc123",
                "https://proxy.example/openai/deployments/gpt-4o"}) {
            fixture.apiUrl.set("https://keep.test/v1");
            fixture.toggle.set(true);
            String text = "{\"format\":\"oleg-settings-v1\",\"settings\":{\"testToggle\":false,\"" + field + "\":\""
                    + secret.replace("\"", "\\\"") + "\"},\"keys\":{}}";
            SettingsCodec.Import prepared = SettingsCodec.prepare(json(text), new KeyMapping[0], source, resolver, validator);
            prepared.apply(() -> {});
            check(!fixture.toggle.current(), "Other settings were rejected with an invalid address: " + secret);
            check(fixture.apiUrl.current().equals("https://keep.test/v1"), "An invalid address replaced the current one: " + secret);
            check(prepared.newServer() == null, "An invalid address was offered as a new server: " + secret);
        }
    }

    private static void prepareSolvesServerAndBindings(Fixture fixture, SettingsCodec.ConfigSource source,
                                                       SettingsCodec.EndpointResolver resolver, SettingsCodec.EndpointValidator validator) {
        fixture.apiKey.set("secret");
        fixture.apiUrl.set("https://old.test/v1");
        String field = fixture.serverField;
        KeyMapping key = key("bind.key", GLFW.GLFW_KEY_C);
        JsonObject root = json("{\"format\":\"oleg-settings-v1\",\"settings\":{\"testToggle\":false,\"" + field
                + "\":\"https://new.test/v1\"},\"keys\":{\"bind.key\":\"" + key.saveString() + ":CONTROL\"}}");
        SettingsCodec.Import prepared = SettingsCodec.prepare(root, new KeyMapping[]{key}, source, resolver, validator);
        check("new.test".equals(prepared.newServer()), "The new server was not resolved: " + prepared.newServer());
        prepared.apply(() -> { });
        check(!fixture.toggle.current() && fixture.apiUrl.current().equals("https://new.test/v1"), "Settings were not applied");
        check(key.getKeyModifier() == KeyModifier.CONTROL && key.getKey().getName().equals(InputConstants.getKey(key.saveString()).getName()),
                "The key binding was not applied");

        JsonObject again = json("{\"format\":\"oleg-settings-v1\",\"settings\":{\"testToggle\":true,\"" + field + "\":\"https://new.test/v1\"},\"keys\":{}}");
        check(SettingsCodec.prepare(again, new KeyMapping[0], source, resolver, validator).newServer() == null,
                "The same server was offered again");

        expectThrows(IllegalArgumentException.class, "Invalid binding",
                () -> SettingsCodec.prepare(json("{\"format\":\"oleg-settings-v1\",\"settings\":{},\"keys\":{\"bind.key\":\""
                        + key.saveString() + ":CONTROL:SHIFT\"}}"), new KeyMapping[]{key}, source, resolver, validator));
        expectThrows(IllegalArgumentException.class, "No enum constant",
                () -> SettingsCodec.prepare(json("{\"format\":\"oleg-settings-v1\",\"settings\":{},\"keys\":{\"bind.key\":\""
                        + key.saveString() + ":NOPE\"}}"), new KeyMapping[]{key}, source, resolver, validator));
        expectThrows(IllegalArgumentException.class, "Invalid key",
                () -> SettingsCodec.prepare(json("{\"format\":\"oleg-settings-v1\",\"settings\":{},\"keys\":{\"bind.key\":\"not.a.key\"}}"),
                        new KeyMapping[]{key}, source, resolver, validator));
        KeyMapping undoKey = key("bind.key", GLFW.GLFW_KEY_C);
        SettingsCodec.Import binding = SettingsCodec.prepare(json("{\"format\":\"oleg-settings-v1\",\"settings\":{},\"keys\":{\"bind.key\":\""
                + undoKey.saveString() + ":CONTROL\"}}"), new KeyMapping[]{undoKey}, source, resolver, validator);
        binding.apply(() -> { });
        check(undoKey.getKeyModifier() == KeyModifier.CONTROL, "Binding was not applied for the rollback check");
        binding.changes().forEach(change -> change.undo().run());
        check(undoKey.getKeyModifier() == KeyModifier.NONE, "Undo did not restore the binding");
    }

    private static void importRollsBack() {
        List<String> events = new ArrayList<>();
        int[] persists = {0};
        SettingsCodec.Change first = new SettingsCodec.Change(() -> events.add("apply-1"), () -> events.add("undo-1"));
        SettingsCodec.Change second = new SettingsCodec.Change(() -> events.add("apply-2"), () -> events.add("undo-2"));
        SettingsCodec.Change broken = new SettingsCodec.Change(() -> {
            events.add("apply-broken");
            throw new IllegalStateException("boom");
        }, () -> events.add("undo-broken"));
        SettingsCodec.Import failed = new SettingsCodec.Import(List.of(first, second, broken), null);
        boolean threw = false;
        try {
            failed.apply(() -> persists[0]++);
        } catch (IllegalStateException expected) {
            threw = expected.getMessage().equals("boom");
        }
        check(threw, "The failure of a change was swallowed");
        check(events.equals(List.of("apply-1", "apply-2", "apply-broken", "undo-broken", "undo-2", "undo-1")),
                "Changes were not undone in reverse order: " + events);
        check(persists[0] == 1, "The rolled back import did not persist once after undoing: " + persists[0]);

        events.clear();
        persists[0] = 0;
        new SettingsCodec.Import(List.of(first, second), null).apply(() -> persists[0]++);
        check(events.equals(List.of("apply-1", "apply-2")) && persists[0] == 1, "A successful import did not persist once");
    }

    private static KeyMapping key(String name, int code) {
        return new KeyMapping(name, KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, code, "key.categories.aicompanion");
    }

    private static JsonObject json(String text) { return JsonParser.parseString(text).getAsJsonObject(); }

    private static void expectThrows(Class<? extends Throwable> type, String part, CheckedRunnable action) {
        try {
            action.run();
            throw new AssertionError("Expected " + type.getSimpleName() + ": " + part);
        } catch (Throwable thrown) {
            if (!type.isInstance(thrown)) throw new AssertionError("Expected " + type.getSimpleName() + " (" + part + "), got " + thrown, thrown);
            String message = String.valueOf(thrown.getMessage());
            if (!message.contains(part)) throw new AssertionError("Expected message containing «" + part + "», got: " + message);
        }
    }

    private interface CheckedRunnable {
        void run() throws Exception;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private enum Mode { ONE, TWO }

    private static final class Fixture {
        final String serverField = "testApiUrl";
        final FakeSetting<Boolean> toggle = new FakeSetting<>(true, true, value -> true);
        final FakeSetting<Integer> count = new FakeSetting<>(5, 5, value -> value >= 1 && value <= 10);
        final FakeSetting<String> text = new FakeSetting<>("hello", "hello", value -> true);
        final FakeSetting<Mode> mode = new FakeSetting<>(Mode.ONE, Mode.ONE, value -> true);
        final FakeSetting<String> apiKey = new FakeSetting<>("", "", value -> true);
        final FakeSetting<String> apiUrl = new FakeSetting<>("", "", value -> true);

        SettingsCodec.ConfigSource source() {
            Map<String, SettingsCodec.Setting<?>> values = new LinkedHashMap<>();
            values.put("testToggle", toggle);
            values.put("testCount", count);
            values.put("testText", text);
            values.put("testMode", mode);
            values.put("testApiKey", apiKey);
            values.put(serverField, apiUrl);
            return SettingsCodec.source(values, Set.of("testApiKey"), serverField, apiUrl, apiKey);
        }
    }

    private static final class FakeSetting<T> implements SettingsCodec.Setting<T> {
        private T value;
        private final T fallback;
        private final Predicate<T> accepts;

        FakeSetting(T value, T fallback, Predicate<T> accepts) {
            this.value = value;
            this.fallback = fallback;
            this.accepts = accepts;
        }

        @Override public T current() { return value; }
        @Override public T defaultValue() { return fallback; }
        @Override public boolean accepts(T candidate) { return accepts.test(candidate); }
        @Override public void set(T next) { value = next; }
    }

    private static final class Resolver implements SettingsCodec.EndpointResolver {
        @Override public URI endpoint(String address) {
            try {
                return OpenRouterClient.endpoint(address);
            } catch (IllegalStateException | IllegalArgumentException invalid) {
                throw new IllegalStateException("Invalid server address");
            }
        }

        @Override public String service(URI endpoint) { return endpoint.getHost(); }
    }
}
