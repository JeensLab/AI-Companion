package dev.aicompanion.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;

/**
 * The wire format chosen once per endpoint: request encoding, response decoding and the refusal rules that
 * format's provider uses. Provider-specific host checks and helpers live here so the model client depends on
 * the format, never the other way round.
 */
interface WireFormat {
    String CHAT_TEMPLATE_FIELD = "chat_template_kwargs";
    String REASONING_FIELD = "reasoning";
    String CHAT_PROTOCOL = "chat_completions";
    String RESPONSES_PROTOCOL = "responses";

    JsonObject encode(JsonObject chat, boolean dropReasoning);

    JsonObject decode(JsonObject parsed, URI endpoint, String rawBody, int statusCode, String key);

    String thinkingField();

    boolean refusesThinking(JsonObject sent, String lower, boolean withTools);

    boolean supportsToolFallback();

    String protocol();

    static boolean isOpenRouter(URI endpoint) { return "openrouter.ai".equalsIgnoreCase(endpoint.getHost()); }

    static boolean isOpenAi(URI endpoint) { return "api.openai.com".equalsIgnoreCase(endpoint.getHost()); }

    static WireFormat of(URI endpoint) {
        if (isOpenAi(endpoint)) return OpenAiResponsesFormat.INSTANCE;
        if (isOpenRouter(endpoint)) return OpenRouterFormat.INSTANCE;
        return ChatCompletionsFormat.INSTANCE;
    }

    /** The provider name shown to the player: host and port, never credentials written into the address. */
    static String service(URI endpoint) {
        return isOpenRouter(endpoint) ? "OpenRouter" : endpoint.getHost() + (endpoint.getPort() < 0 ? "" : ":" + endpoint.getPort());
    }

    /** The player's words for a failed request of this provider, with keys hidden. */
    static String readError(URI endpoint, String body, int statusCode, String key) {
        String service = service(endpoint);
        if (statusCode == 429) return service + " временно ограничил запросы (429). Два автоповтора не помогли. Подожди немного или выбери другую модель в настройках мода.";
        if (statusCode == 402) return "На " + service + " недостаточно средств для запроса. Проверь баланс API.";
        try {
            JsonObject error = JsonParser.parseString(body).getAsJsonObject().getAsJsonObject("error");
            if (error != null && error.has("message")) return service + " (" + statusCode + "): " + ProviderKey.hidden(error.get("message").getAsString(), key, endpoint);
        } catch (RuntimeException ignored) {
            // Fall back to a concise status message if the service returns non-JSON data.
        }
        return service + " вернул ошибку HTTP " + statusCode + (service.equals("OpenRouter")
                ? ". Проверь ключ, модель и баланс." : ". Проверь адрес сервера и модель в настройках.");
    }

    /** The OpenRouter wire body: its own reasoning field replaces the chat template switch. */
    static JsonObject openRouterBody(JsonObject chat, boolean dropReasoning) {
        JsonObject body = chat.deepCopy();
        body.remove(CHAT_TEMPLATE_FIELD);
        // No OpenRouter endpoint lists parallel_tool_calls, so under provider.require_parameters it left none (404, live 30.11).
        body.remove("parallel_tool_calls");
        if (!dropReasoning && !thinking(chat)) {
            JsonObject reasoning = new JsonObject();
            reasoning.addProperty("effort", "none");
            body.add(REASONING_FIELD, reasoning);
        }
        return body;
    }

    static JsonObject openRouterBody(JsonObject chat) { return openRouterBody(chat, false); }

    /** Whether the chat body asked for thinking. Absent means off: that is the chat body's own default and the owner's. */
    static boolean thinking(JsonObject chat) {
        JsonElement kwargs = chat.get(CHAT_TEMPLATE_FIELD);
        return kwargs != null && kwargs.isJsonObject() && kwargs.getAsJsonObject().has("enable_thinking")
                && kwargs.getAsJsonObject().get("enable_thinking").getAsBoolean();
    }

    /** Whether a refusal is about the reasoning switch. */
    static boolean refusedReasoning(String lower, boolean openRouter) {
        return lower.contains(REASONING_FIELD) || openRouter && lower.contains("no endpoints found");
    }

    /** Whether a refusal names the chat template field the server did not know. */
    static boolean refusedUnknownField(String lower, boolean withTools) {
        if (lower.contains("chat_template") || lower.contains("enable_thinking")) return true;
        if (withTools) return false;
        return lower.contains("unknown field") || lower.contains("extra field") || lower.contains("unexpected field")
                || lower.contains("unrecognized field") || lower.contains("additional propert");
    }

    /** Validates a Chat Completions response for a format that carries it as is; the player gets one message. */
    static JsonObject decodeChatCompletions(JsonObject parsed, URI endpoint, String rawBody, int statusCode, String key) {
        if (!parsed.has("choices") || !parsed.get("choices").isJsonArray() || parsed.getAsJsonArray("choices").isEmpty()) {
            throw new IllegalStateException(service(endpoint) + " вернул ответ без сообщения модели. " + readError(endpoint, rawBody, statusCode, key));
        }
        return parsed;
    }

    /** Any other OpenAI-compatible server keeps Chat Completions as it is. */
    final class ChatCompletionsFormat implements WireFormat {
        static final ChatCompletionsFormat INSTANCE = new ChatCompletionsFormat();

        @Override public JsonObject encode(JsonObject chat, boolean dropReasoning) { return chat; }

        @Override public JsonObject decode(JsonObject parsed, URI endpoint, String rawBody, int statusCode, String key) {
            return WireFormat.decodeChatCompletions(parsed, endpoint, rawBody, statusCode, key);
        }

        @Override public String thinkingField() { return CHAT_TEMPLATE_FIELD; }

        @Override public boolean refusesThinking(JsonObject sent, String lower, boolean withTools) {
            return sent.has(CHAT_TEMPLATE_FIELD) && WireFormat.refusedUnknownField(lower, withTools);
        }

        @Override public boolean supportsToolFallback() { return true; }

        @Override public String protocol() { return CHAT_PROTOCOL; }
    }

    /** OpenRouter carries the thinking switch in its own reasoning field. */
    final class OpenRouterFormat implements WireFormat {
        static final OpenRouterFormat INSTANCE = new OpenRouterFormat();

        @Override public JsonObject encode(JsonObject chat, boolean dropReasoning) {
            return WireFormat.openRouterBody(chat, dropReasoning);
        }

        @Override public JsonObject decode(JsonObject parsed, URI endpoint, String rawBody, int statusCode, String key) {
            return WireFormat.decodeChatCompletions(parsed, endpoint, rawBody, statusCode, key);
        }

        @Override public String thinkingField() { return REASONING_FIELD; }

        @Override public boolean refusesThinking(JsonObject sent, String lower, boolean withTools) {
            return sent.has(REASONING_FIELD) && WireFormat.refusedReasoning(lower, true);
        }

        @Override public boolean supportsToolFallback() { return true; }

        @Override public String protocol() { return CHAT_PROTOCOL; }
    }

    /** Direct OpenAI uses Responses; tools have no separate chat fallback there. */
    final class OpenAiResponsesFormat implements WireFormat {
        static final OpenAiResponsesFormat INSTANCE = new OpenAiResponsesFormat();

        @Override public JsonObject encode(JsonObject chat, boolean dropReasoning) {
            JsonObject sent = OpenAiResponses.request(chat);
            return dropReasoning ? OpenAiResponses.withoutReasoning(sent) : sent;
        }

        @Override public JsonObject decode(JsonObject parsed, URI endpoint, String rawBody, int statusCode, String key) {
            return OpenAiResponses.completion(parsed);
        }

        @Override public String thinkingField() { return REASONING_FIELD; }

        @Override public boolean refusesThinking(JsonObject sent, String lower, boolean withTools) {
            return sent.has(REASONING_FIELD) && WireFormat.refusedReasoning(lower, false);
        }

        @Override public boolean supportsToolFallback() { return false; }

        @Override public String protocol() { return RESPONSES_PROTOCOL; }
    }
}
