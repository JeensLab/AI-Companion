package dev.aicompanion.client;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeoutException;

/** Why the voice of a cloud service is not heard, for the chat: once for each reason and settings, so a key pasted wrong twice is told twice. */
final class CloudVoiceHint {
    private final Set<Integer> given = new HashSet<>();

    /** The line the first time; null after that, without an error, and for one the player can do nothing about. */
    synchronized String take(Throwable error, String settings) {
        Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
        String reason;
        if (cause instanceof IOException || cause instanceof TimeoutException) reason = "Эту фразу озвучить не вышло: сервис не отвечает, проверь интернет.";
        // The clients of the services refuse with it, in words for the player; a cancellation only extends it.
        else if (cause instanceof IllegalStateException && !(cause instanceof CancellationException)) reason = "Олег молчит. " + cause.getMessage();
        else return null;
        return given.add((settings + reason).hashCode()) ? reason : null;
    }

    /** Refuses a failed synthesis; its status alone does not tell a wrong key from an empty account. */
    static void requireVoice(String service, int status) {
        if (status >= 200 && status < 300) return;
        throw new IllegalStateException(service + ", озвучка (HTTP " + status + ")."
                + (status < 500 ? " Проверь ключ и ID голоса в настройках мода и остаток на счёте." : ""));
    }
}
