package dev.aicompanion.client;

import dev.aicompanion.dream.Dreams;
import net.minecraft.server.level.ServerPlayer;

/** The «Мечты Олега» local answer: its phrases, the server reply and the guard for a stale client. */
public final class CompanionDreamRoute {
    public static final String KIND = "local_dream";

    private CompanionDreamRoute() {}

    public static boolean handles(String action) {
        String question = Dreams.QUESTION;
        return question.equals(action) || (question + " help").equals(action);
    }

    /** The answer needs the integrated server and the local player; otherwise the words go to the model. */
    public static boolean available(Object server, Object player) {
        return server != null && player != null;
    }

    /** The dream switch of the client configuration, applied to the player's journal. */
    public static void configure(net.minecraft.server.level.ServerPlayer player, boolean enabled, int intervalSeconds) {
        Dreams.configure(player, enabled, intervalSeconds);
    }

    /** The server-side local answer: the configured switch is applied before the reply. */
    public static String answer(ServerPlayer online, String action, boolean enabled) {
        Dreams.configure(online, enabled);
        return Dreams.answer(online, action);
    }

    /** A reply prepared for the ask is dropped if the player or the integrated server changed meanwhile. */
    public static boolean current(Object playerAtAsk, Object playerNow, Object serverAtAsk, Object serverNow) {
        return playerAtAsk == playerNow && serverAtAsk == serverNow;
    }

    public static void deliver(String text, String line, String trace, ReplySink sink) {
        sink.recordExchange(text, line);
        sink.reply(line, trace, KIND);
    }

    public interface ReplySink {
        void recordExchange(String text, String line);
        void reply(String line, String trace, String kind);
    }
}
