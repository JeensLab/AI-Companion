package dev.aicompanion.client.settings;

import com.google.gson.JsonObject;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.client.OpenRouterClient;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;

/** Portable client preferences. Credentials and world data belong to the local installation. */
final class CompanionSettingsFile {
    private static final SettingsCodec.EndpointResolver ENDPOINTS = new SettingsCodec.EndpointResolver() {
        @Override public URI endpoint(String address) { return OpenRouterClient.endpoint(address); }
        @Override public String service(URI endpoint) { return OpenRouterClient.service(endpoint); }
    };

    private CompanionSettingsFile() {}

    private static SettingsCodec.ConfigSource source() {
        return SettingsCodec.source(OpenRouterConfig.SPEC, CompanionSettingsCatalog::isApiKey,
                OpenRouterConfig.API_URL, OpenRouterConfig.API_KEY);
    }

    static JsonObject snapshot(Options options) {
        return SettingsCodec.snapshot(options, source(), ENDPOINTS, SettingsCodec.EndpointValidator.PORTABLE);
    }

    static void write(Path path, JsonObject snapshot) throws IOException {
        SettingsCodec.write(path, snapshot);
    }

    static JsonObject read(Path path) throws IOException {
        return SettingsCodec.read(path);
    }

    static SettingsCodec.Import prepare(JsonObject root, Options options) {
        return SettingsCodec.prepare(root, options, source(), ENDPOINTS, SettingsCodec.EndpointValidator.PORTABLE);
    }

    static void persist(Options options) {
        OpenRouterConfig.SPEC.save();
        KeyMapping.resetMapping();
        options.save();
    }
}
