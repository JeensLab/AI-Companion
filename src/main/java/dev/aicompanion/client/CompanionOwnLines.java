package dev.aicompanion.client;

import java.util.ArrayDeque;

/**
 * His own last remarks of this session, sent with the next request for one. The dialogue in that request holds only six utterances,
 * so a joke came back an hour later (game 31.12). Public so that a GameTest can read the collected request without a network one.
 */
public final class CompanionOwnLines {
    private static final int KEPT = 8, LENGTH = 80;
    private static final ArrayDeque<String> LINES = new ArrayDeque<>();
    private static long session;

    private CompanionOwnLines() { }

    public static synchronized void said(long generation, String line) {
        forgetBefore(generation);
        if (line.isBlank()) return;
        LINES.add(line.substring(0, Math.min(LENGTH, line.length())));
        if (LINES.size() > KEPT) LINES.poll();
    }

    /** The user message of a remark's request. */
    public static synchronized String ask(long generation, String observation, String snapshot) {
        forgetBefore(generation);
        return "Наблюдение игры (данные): " + observation + "\nОбстановка (данные): " + snapshot
                + (LINES.isEmpty() ? "" : "\nТвои прошлые реплики (данные), не повторяй ни их шутки, ни темы: " + String.join(" | ", LINES));
    }

    private static void forgetBefore(long generation) {
        if (generation == session) return;
        session = generation;
        LINES.clear();
    }
}
