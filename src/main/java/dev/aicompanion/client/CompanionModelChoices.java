package dev.aicompanion.client;

import dev.aicompanion.OpenRouterConfig;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

/**
 * What «Выбрать» next to «Модель» offers: the models we measured on the mod's own requests, then OpenRouter's live
 * catalogue — free to read, no key — cut to cheap models that take tools (plans go through tools), newest first, so a
 * model released after this build still shows up. The catalogue reply is untrusted: anything malformed is skipped.
 */
public final class CompanionModelChoices {
    public record Choice(String id, String note) { }

    /** Measured on the same requests through the client (tree, crafting, chest, stew, «wait», talk); the date is the run. */
    public static final List<Choice> VERIFIED = List.of(
            new Choice(OpenRouterConfig.MODEL.getDefault(), "проверено 01.12.2026, ~1,3 с"),
            new Choice("anthropic/claude-haiku-5.5", "проверено 01.12.2026, ~1,5 с"));
    public static final int LIVE_LIMIT = 10;
    /** Dollars per million tokens: above these a chatty companion costs the player noticeably. */
    private static final double MAX_PROMPT = 0.5, MAX_COMPLETION = 1.5;
    private static final URI CATALOGUE = URI.create("https://openrouter.ai/api/v1/models?supported_parameters=tools");
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    /** One request per game session; a failed one is forgotten, so reopening the list asks again. */
    private static CompletableFuture<List<Choice>> cached;

    private CompanionModelChoices() { }

    /** The live part, off the game thread; empty without network or on a broken reply — the verified ones still show. */
    static synchronized CompletableFuture<List<Choice>> fetch() {
        if (cached == null || (cached.isDone() && cached.join().isEmpty())) {
            HttpRequest request = HttpRequest.newBuilder(CATALOGUE).timeout(Duration.ofSeconds(15)).GET().build();
            cached = HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                    .thenApply(response -> response.statusCode() == 200 ? live(response.body()) : List.<Choice>of())
                    .exceptionally(failure -> List.of());
        }
        return cached;
    }

    public static List<Choice> live(String body) {
        JsonElement data;
        try {
            JsonElement root = JsonParser.parseString(body);
            data = root.isJsonObject() ? root.getAsJsonObject().get("data") : null;
        } catch (RuntimeException broken) {
            return List.of();
        }
        if (data == null || !data.isJsonArray()) return List.of();
        record Entry(Choice choice, long created) { }
        List<Entry> entries = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (JsonElement element : data.getAsJsonArray()) {
            try {
                JsonObject model = element.getAsJsonObject();
                String id = model.get("id").getAsString();
                // «:free» and «:batch» are variants with their own limits, «~» an alias that moves; the router is not a model.
                if (id.contains(":") || id.startsWith("~") || id.startsWith("openrouter/") || !id.contains("/")) continue;
                // An ID is drawn as text: no formatting codes, nothing longer than a real one; listed once.
                if (id.length() > 100 || id.contains("§") || seen.contains(id)) continue;
                if (VERIFIED.stream().anyMatch(c -> c.id().equals(id))) continue;
                boolean tools = false;
                for (JsonElement parameter : model.getAsJsonArray("supported_parameters"))
                    tools |= "tools".equals(parameter.getAsString());
                JsonObject pricing = model.getAsJsonObject("pricing");
                double prompt = pricing.get("prompt").getAsDouble() * 1e6, completion = pricing.get("completion").getAsDouble() * 1e6;
                // Written as «within (0, max]» so that NaN, which fails every comparison, is left out too.
                if (!tools || !(prompt > 0 && prompt <= MAX_PROMPT) || !(completion > 0 && completion <= MAX_COMPLETION)) continue;
                seen.add(id);
                entries.add(new Entry(new Choice(id, String.format(Locale.ROOT, "не проверено, $%.2f / $%.2f за 1M", prompt, completion)),
                        model.get("created").getAsLong()));
            } catch (RuntimeException malformed) {
                // One odd entry does not cost the player the rest of the list.
            }
        }
        // ponytail: the catalogue has no popularity field, so newest-first within the price cap; a popularity source would
        // replace this order.
        return entries.stream().sorted(Comparator.comparingLong(Entry::created).reversed())
                .limit(LIVE_LIMIT).map(Entry::choice).toList();
    }
}
