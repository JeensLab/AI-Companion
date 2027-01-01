package dev.aicompanion.client.settings;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
import net.minecraft.util.GsonHelper;
import net.neoforged.neoforge.client.settings.KeyModifier;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.ModConfigSpec.ConfigValue;

import java.io.IOException;
import java.io.StringReader;
import java.lang.reflect.Type;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** Portable settings codec: reads and writes values through injected config and endpoint dependencies. */
final class SettingsCodec {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String FORMAT = "oleg-settings-v1";
    private static final int MAX_BYTES = 1024 * 1024;
    /** Path words of known API routes: a token looks different from these and must not be sent in an export. */
    private static final Set<String> ROUTE_WORDS = Set.of("api", "openai", "chat", "completions", "responses", "models",
            "embeddings", "deployments", "azure", "beta", "compatible-mode", "openai-compatible", "inference");

    /** One readable and writable setting; the production adapter wraps a {@link ConfigValue}. */
    interface Setting<T> {
        T current();
        T defaultValue();
        boolean accepts(T value);
        void set(T value);
    }

    /** A flat set of settings, their API-key rule and the two connection settings used by the address checks. */
    interface ConfigSource {
        Map<String, Setting<?>> values();
        boolean isApiKey(String name);
        String serverField();
        Setting<String> serverAddress();
        Setting<String> apiKey();
    }

    /** Turns the configured address into the endpoint the client talks to, and names that endpoint for the player. */
    interface EndpointResolver {
        URI endpoint(String address);
        String service(URI endpoint);
    }

    /** Whether an address may be written into a portable settings file. */
    @FunctionalInterface
    interface EndpointValidator {
        boolean portable(URI endpoint);

        EndpointValidator PORTABLE = SettingsCodec::portableEndpoint;
    }

    private SettingsCodec() {}

    static <T> Setting<T> setting(ConfigValue<T> value) {
        return new Setting<>() {
            @Override public T current() { return value.get(); }
            @Override public T defaultValue() { return value.getDefault(); }
            @Override public boolean accepts(T candidate) { return value.getSpec().test(candidate); }
            @Override public void set(T next) { value.set(next); }
        };
    }

    static ConfigSource source(Map<String, Setting<?>> values, Set<String> apiKeys, String serverField,
                               Setting<String> serverAddress, Setting<String> apiKey) {
        Map<String, Setting<?>> ordered = Collections.unmodifiableMap(new LinkedHashMap<>(values));
        Set<String> keys = Set.copyOf(apiKeys);
        return new ConfigSource() {
            @Override public Map<String, Setting<?>> values() { return ordered; }
            @Override public boolean isApiKey(String name) { return keys.contains(name); }
            @Override public String serverField() { return serverField; }
            @Override public Setting<String> serverAddress() { return serverAddress; }
            @Override public Setting<String> apiKey() { return apiKey; }
        };
    }

    static ConfigSource source(ModConfigSpec spec, Predicate<ConfigValue<?>> isApiKey,
                               ConfigValue<String> serverAddress, ConfigValue<String> apiKey) {
        Map<String, Setting<?>> values = new LinkedHashMap<>();
        var apiKeys = new java.util.HashSet<String>();
        spec.getValues().valueMap().forEach((name, entry) -> {
            if (entry instanceof ConfigValue<?> value) {
                values.put(name, setting(value));
                if (isApiKey.test(value)) apiKeys.add(name);
            }
        });
        return source(values, apiKeys, serverAddress.getPath().getFirst(), setting(serverAddress), setting(apiKey));
    }

    static JsonObject snapshot(Options options, ConfigSource source, EndpointResolver resolver, EndpointValidator validator) {
        return snapshot(options.keyMappings, source, resolver, validator);
    }

    static JsonObject snapshot(KeyMapping[] keyMappings, ConfigSource source, EndpointResolver resolver, EndpointValidator validator) {
        JsonObject root = new JsonObject(), settings = new JsonObject(), keys = new JsonObject();
        root.addProperty("format", FORMAT);
        source.values().forEach((name, value) -> {
            if (name.equals(source.serverField())) {
                String address = source.serverAddress().current();
                if (portableAddress(address, resolver, validator)) settings.add(name, JSON.toJsonTree(address));
            } else if (!source.isApiKey(name)) {
                settings.add(name, JSON.toJsonTree(value.current()));
            }
        });
        for (KeyMapping key : keyMappings) {
            if (key.getCategory().equals("key.categories.aicompanion")) {
                String modifier = key.getKeyModifier() == KeyModifier.NONE ? "" : ":" + key.getKeyModifier().name();
                keys.addProperty(key.getName(), key.saveString() + modifier);
            }
        }
        root.add("settings", settings);
        root.add("keys", keys);
        return root;
    }

    private static boolean portableAddress(String address, EndpointResolver resolver, EndpointValidator validator) {
        try {
            return validator.portable(resolver.endpoint(address));
        } catch (IllegalStateException | IllegalArgumentException invalid) {
            return false;
        }
    }

    /**
     * An exported address must not carry a secret: userinfo, a query, a fragment or a token-like path segment.
     * Known API route words stay private only as words, not as values to hide.
     */
    static boolean portableEndpoint(URI uri) {
        return uri.getRawUserInfo() == null && uri.getRawQuery() == null && uri.getRawFragment() == null
                && !tokenLikePath(uri.getRawPath());
    }

    private static boolean tokenLikePath(String rawPath) {
        if (rawPath == null || rawPath.isEmpty()) return false;
        for (String raw : rawPath.split("/")) {
            if (raw.isEmpty()) continue;
            String segment = decode(raw);
            if (segment.isEmpty()) continue;
            String lower = segment.toLowerCase(Locale.ROOT);
            if (ROUTE_WORDS.contains(lower) || lower.matches("v\\d+(?:beta|alpha)?\\d*")) continue;
            if (!segment.equals(lower)) return true;
            if (lower.matches(".*(?:token|secret|password|passwd|apikey|api-key|bearer|auth).*")) return true;
            if (segment.contains("-") || segment.contains("_")) return true;
            if (segment.matches("\\d{4,}")) return true;
            if (segment.length() >= 16) return true;
            long digits = segment.chars().filter(Character::isDigit).count();
            long letters = segment.chars().filter(Character::isLetter).count();
            if (segment.length() >= 8 && digits >= 2 && letters >= 2) return true;
        }
        return false;
    }

    private static String decode(String value) {
        try {
            return URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException notEncoded) {
            return value;
        }
    }

    static void write(Path path, JsonObject snapshot) throws IOException {
        byte[] bytes = JSON.toJson(snapshot).getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_BYTES) throw new IOException("Settings file too large");
        Path temp = Files.createTempFile(path.toAbsolutePath().getParent(), ".oleg-", ".tmp");
        try {
            Files.write(temp, bytes);
            try {
                Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    static JsonObject read(Path path) throws IOException {
        try (var stream = Files.newInputStream(path)) {
            byte[] bytes = stream.readNBytes(MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES) throw new IOException("Settings file too large");
            try (var reader = new JsonReader(new StringReader(new String(bytes, StandardCharsets.UTF_8)))) {
                try {
                    JsonObject root = JSON.getAdapter(JsonObject.class).read(reader);
                    if (root == null || reader.peek() != JsonToken.END_DOCUMENT) throw new IOException("Invalid settings file");
                    return root;
                } catch (IOException | RuntimeException invalid) {
                    throw new IOException("Invalid settings file", invalid);
                }
            }
        }
    }

    record Change(Runnable apply, Runnable undo) {}

    record Import(List<Change> changes, String newServer) {
        void apply(Runnable persist) {
            try {
                changes.forEach(change -> change.apply.run());
                persist.run();
            } catch (RuntimeException failed) {
                changes.reversed().forEach(change -> change.undo.run());
                persist.run();
                throw failed;
            }
        }
    }

    static Import prepare(JsonObject root, Options options, ConfigSource source, EndpointResolver resolver, EndpointValidator validator) {
        return prepare(root, options.keyMappings, source, resolver, validator);
    }

    static Import prepare(JsonObject root, KeyMapping[] keyMappings, ConfigSource source,
                          EndpointResolver resolver, EndpointValidator validator) {
        if (!FORMAT.equals(GsonHelper.getAsString(root, "format"))) throw new IllegalArgumentException("Unknown settings format");
        var settings = GsonHelper.getAsJsonObject(root, "settings");
        var keys = GsonHelper.getAsJsonObject(root, "keys");
        var changes = new ArrayList<Change>();
        source.values().forEach((name, setting) -> {
            if (!source.isApiKey(name) && settings.has(name)) changes.add(settingChange(setting, settings.get(name)));
        });
        for (KeyMapping key : keyMappings) {
            if (key.getCategory().equals("key.categories.aicompanion") && keys.has(key.getName()))
                changes.add(keyChange(key, keys.get(key.getName())));
        }
        if (changes.isEmpty()) throw new IllegalArgumentException("No companion settings");
        String newServer = null;
        String serverField = source.serverField();
        if (settings.has(serverField)) {
            String address = settings.get(serverField).getAsString();
            if (!portableAddress(address, resolver, validator)) throw new IllegalArgumentException("Invalid server address");
            if (!source.apiKey().current().isBlank() && !source.serverAddress().current().equals(address)) {
                newServer = resolver.service(resolver.endpoint(address));
            }
        }
        return new Import(List.copyOf(changes), newServer);
    }

    private static <T> Change settingChange(Setting<T> setting, JsonElement element) {
        JsonPrimitive p = element.getAsJsonPrimitive();
        T sample = setting.defaultValue();
        boolean matches = switch (sample) {
            case Boolean ignored -> p.isBoolean();
            case Integer ignored -> p.isNumber() && exactInt(p);
            case String ignored -> p.isString();
            case Enum<?> ignored -> p.isString();
            default -> false;
        };
        if (!matches) throw new IllegalArgumentException("Wrong setting type");
        T next = JSON.fromJson(p, (Type) sample.getClass());
        if (next == null || !setting.accepts(next)) throw new IllegalArgumentException("Invalid setting");
        T previous = setting.current();
        return new Change(() -> setting.set(next), () -> setting.set(previous));
    }

    private static boolean exactInt(JsonPrimitive value) {
        try {
            return value.getAsBigDecimal().intValueExact() == value.getAsInt();
        } catch (ArithmeticException notInt) {
            return false;
        }
    }

    private static Change keyChange(KeyMapping key, JsonElement element) {
        if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) throw new IllegalArgumentException("Invalid binding");
        String[] parts = element.getAsString().split(":", -1);
        if (parts.length > 2) throw new IllegalArgumentException("Invalid binding");
        InputConstants.Key code;
        try {
            code = InputConstants.getKey(parts[0]);
        } catch (RuntimeException invalid) {
            throw new IllegalArgumentException("Invalid key");
        }
        if (!code.getName().equals(parts[0])) throw new IllegalArgumentException("Invalid key");
        KeyModifier modifier = parts.length == 1 ? KeyModifier.NONE : KeyModifier.valueOf(parts[1]);
        var previous = key.getKey();
        var oldModifier = key.getKeyModifier();
        return new Change(() -> key.setKeyModifierAndCode(modifier, code), () -> key.setKeyModifierAndCode(oldModifier, previous));
    }
}
