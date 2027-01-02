package dev.aicompanion.client.settings;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.mojang.blaze3d.platform.InputConstants;
import dev.aicompanion.client.AICompanionClient;
import dev.aicompanion.client.OpenRouterClient;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
import net.minecraft.util.GsonHelper;
import net.neoforged.neoforge.client.settings.KeyModifier;
import net.neoforged.neoforge.common.ModConfigSpec.ConfigValue;

import java.io.IOException;
import java.io.StringReader;
import java.lang.reflect.Type;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

import static dev.aicompanion.OpenRouterConfig.*;

/** Portable client preferences. Credentials and world data belong to the local installation. */
public final class CompanionSettingsFile {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String FORMAT = "oleg-settings-v1";
    private static final int MAX_BYTES = 1024 * 1024;

    private CompanionSettingsFile() {}

    static JsonObject snapshot(Options options) {
        JsonObject root = new JsonObject(), settings = new JsonObject(), keys = new JsonObject();
        root.addProperty("format", FORMAT);
        SPEC.getValues().valueMap().forEach((name, entry) -> {
            if (entry instanceof ConfigValue<?> value && !CompanionSettingsCatalog.isApiKey(value)
                    && (value != API_URL || portableAddress(API_URL.get()))) {
                settings.add(name, JSON.toJsonTree(value.get()));
            }
        });
        for (KeyMapping key : options.keyMappings) {
            if (key.getCategory().equals(AICompanionClient.KEY_CATEGORY)) {
                String modifier = key.getKeyModifier() == KeyModifier.NONE ? "" : ":" + key.getKeyModifier().name();
                keys.addProperty(key.getName(), key.saveString() + modifier);
            }
        }
        root.add("settings", settings);
        root.add("keys", keys);
        return root;
    }

    private static boolean portableAddress(String address) {
        try {
            URI uri = OpenRouterClient.endpoint(address);
            return uri.getRawUserInfo() == null && uri.getRawQuery() == null && uri.getRawFragment() == null;
        } catch (IllegalStateException invalid) {
            return false;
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
                JsonObject root = JSON.getAdapter(JsonObject.class).read(reader);
                if (root == null || reader.peek() != JsonToken.END_DOCUMENT) throw new IOException("Invalid settings file");
                return root;
            }
        }
    }

    public record Change(Runnable apply, Runnable undo) {}

    public record Import(List<Change> changes, String newServer) {
        void apply(Options options) {
            try {
                changes.forEach(change -> change.apply.run());
                persist(options);
            } catch (RuntimeException failed) {
                changes.reversed().forEach(change -> change.undo.run());
                persist(options);
                throw failed;
            }
        }

        private static void persist(Options options) {
            SPEC.save();
            KeyMapping.resetMapping();
            options.save();
        }
    }

    static Import prepare(JsonObject root, Options options) {
        if (!FORMAT.equals(GsonHelper.getAsString(root, "format"))) throw new IllegalArgumentException("Unknown settings format");
        var settings = GsonHelper.getAsJsonObject(root, "settings");
        var keys = GsonHelper.getAsJsonObject(root, "keys");
        var changes = new ArrayList<Change>();
        SPEC.getValues().valueMap().forEach((name, entry) -> {
            if (entry instanceof ConfigValue<?> value && !CompanionSettingsCatalog.isApiKey(value) && settings.has(name)) {
                changes.add(settingChange(value, settings.get(name)));
            }
        });
        for (KeyMapping key : options.keyMappings) {
            if (key.getCategory().equals(AICompanionClient.KEY_CATEGORY) && keys.has(key.getName()))
                changes.add(keyChange(key, keys.get(key.getName())));
        }
        if (changes.isEmpty()) throw new IllegalArgumentException("No companion settings");
        String newServer = null;
        String serverField = API_URL.getPath().getFirst();
        if (settings.has(serverField)) {
            String address = settings.get(serverField).getAsString();
            if (!portableAddress(address)) throw new IllegalArgumentException("Invalid server address");
            if (!API_KEY.get().isBlank() && !API_URL.get().equals(address)) {
                newServer = OpenRouterClient.service(OpenRouterClient.endpoint(address));
            }
        }
        return new Import(List.copyOf(changes), newServer);
    }

    private static <T> Change settingChange(ConfigValue<T> setting, JsonElement element) {
        JsonPrimitive p = element.getAsJsonPrimitive();
        T sample = setting.getDefault();
        boolean matches = switch (sample) {
            case Boolean ignored -> p.isBoolean();
            case Integer ignored -> p.isNumber() && p.getAsBigDecimal().intValueExact() == p.getAsInt();
            case String ignored -> p.isString();
            case Enum<?> ignored -> p.isString();
            default -> false;
        };
        if (!matches) throw new IllegalArgumentException("Wrong setting type");
        T next = JSON.fromJson(p, (Type) sample.getClass());
        if (next == null || !setting.getSpec().test(next)) throw new IllegalArgumentException("Invalid setting");
        T previous = setting.get();
        return new Change(() -> setting.set(next), () -> setting.set(previous));
    }

    private static Change keyChange(KeyMapping key, JsonElement element) {
        if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) throw new IllegalArgumentException("Invalid binding");
        String[] parts = element.getAsString().split(":", -1);
        if (parts.length > 2) throw new IllegalArgumentException("Invalid binding");
        var code = InputConstants.getKey(parts[0]);
        if (!code.getName().equals(parts[0])) throw new IllegalArgumentException("Invalid key");
        var modifier = parts.length == 1 ? KeyModifier.NONE : KeyModifier.valueOf(parts[1]);
        var previous = key.getKey();
        var oldModifier = key.getKeyModifier();
        return new Change(() -> key.setKeyModifierAndCode(modifier, code), () -> key.setKeyModifierAndCode(oldModifier, previous));
    }
}
