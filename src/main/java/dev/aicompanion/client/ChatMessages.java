package dev.aicompanion.client;

import com.google.gson.JsonObject;

/** One chat-API message row {@code {role, content}} shared by the model requests and the memory request. */
public final class ChatMessages {
    private ChatMessages() { }

    public static JsonObject message(String role, String content) {
        JsonObject message = new JsonObject();
        message.addProperty("role", role);
        message.addProperty("content", content);
        return message;
    }
}
