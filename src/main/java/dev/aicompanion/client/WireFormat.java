package dev.aicompanion.client;

import com.google.gson.JsonObject;

import java.net.URI;

/**
 * The wire format chosen once per endpoint: request encoding, response decoding and the refusal rules that
 * format's provider uses.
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

    static WireFormat of(URI endpoint) {
        if (OpenRouterClient.isOpenAi(endpoint)) return OpenAiResponsesFormat.INSTANCE;
        if (OpenRouterClient.isOpenRouter(endpoint)) return OpenRouterFormat.INSTANCE;
        return ChatCompletionsFormat.INSTANCE;
    }

    /** Any other OpenAI-compatible server keeps Chat Completions as it is. */
    final class ChatCompletionsFormat implements WireFormat {
        static final ChatCompletionsFormat INSTANCE = new ChatCompletionsFormat();

        @Override public JsonObject encode(JsonObject chat, boolean dropReasoning) { return chat; }

        @Override public JsonObject decode(JsonObject parsed, URI endpoint, String rawBody, int statusCode, String key) {
            return OpenRouterClient.decodeChatCompletions(parsed, endpoint, rawBody, statusCode, key);
        }

        @Override public String thinkingField() { return CHAT_TEMPLATE_FIELD; }

        @Override public boolean refusesThinking(JsonObject sent, String lower, boolean withTools) {
            return sent.has(CHAT_TEMPLATE_FIELD) && OpenRouterClient.refusedUnknownField(lower, withTools);
        }

        @Override public boolean supportsToolFallback() { return true; }

        @Override public String protocol() { return CHAT_PROTOCOL; }
    }

    /** OpenRouter carries the thinking switch in its own reasoning field. */
    final class OpenRouterFormat implements WireFormat {
        static final OpenRouterFormat INSTANCE = new OpenRouterFormat();

        @Override public JsonObject encode(JsonObject chat, boolean dropReasoning) {
            return OpenRouterClient.openRouterBody(chat, dropReasoning);
        }

        @Override public JsonObject decode(JsonObject parsed, URI endpoint, String rawBody, int statusCode, String key) {
            return OpenRouterClient.decodeChatCompletions(parsed, endpoint, rawBody, statusCode, key);
        }

        @Override public String thinkingField() { return REASONING_FIELD; }

        @Override public boolean refusesThinking(JsonObject sent, String lower, boolean withTools) {
            return sent.has(REASONING_FIELD) && OpenRouterClient.refusedReasoning(lower, true);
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
            return sent.has(REASONING_FIELD) && OpenRouterClient.refusedReasoning(lower, false);
        }

        @Override public boolean supportsToolFallback() { return false; }

        @Override public String protocol() { return RESPONSES_PROTOCOL; }
    }
}
