package dev.aicompanion.client;

/**
 * The client's own plan queue and world lookups, made once at startup. The chat, the tasks window and the command router take
 * it as an argument instead of reaching for a shared static.
 */
public record CompanionClientSession(CompanionActionExecutor actions, WorkContext work) { }
