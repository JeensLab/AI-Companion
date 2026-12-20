package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionInstantLines.Event;

import java.util.List;
import java.util.Set;

/**
 * «Да» after his «Опасно» (CompanionDanger): the attack order he held is asked again by a bare yes within five seconds of his line, as if the
 * player had said it twice. Pure helper with the game time as a parameter; the client notes a held order as its report comes back
 * (CompanionActionExecutor.execute) and takes the yes in CompanionChatScreen.companionAction. Not a new command: the order is the old one.
 * The other yes: guarding, he proposed to leave (his FLEE_ASK line, a standing guard is not held); a yes within the window ends the guard and
 * has him follow ("companion flee": stop_protect, follow; he backs off behind the player), anything else the player says leaves him guarding.
 */
public final class CompanionDangerAnswer {
    /** Ticks from his line to the yes, a little under the server's five seconds, which run from his line on the server. */
    static final long WINDOW_TICKS = 90;
    /** Exact phrases after the case and the punctuation are taken off, and the companion's own name before them. */
    private static final Set<String> YES = Set.of("да", "давай", "ага", "угу", "го", "ну да", "ну давай", "да давай", "давай давай");
    /** Beyond a bare yes, what takes his proposal to leave. */
    private static final Set<String> FLEE = Set.of("бежим", "валим", "уходим", "убегаем", "отходим", "уходить", "валить", "давай бежим", "давай валим", "давай уходить", "давай уйдем", "да бежим", "да валим",
            "бежим отсюда", "валим отсюда", "уходим отсюда", "давай валить");
    private static final long NONE = Long.MIN_VALUE / 2;
    private static String held;
    private static long heldAt;
    /** The game time of his proposal to leave still waiting for an answer, and of the one last seen. */
    private static long fleeAt = NONE, fleeSeen = NONE;

    private CompanionDangerAnswer() { }

    /** A plan's report came back: if it holds his line, the attack step of the plan is kept for a yes. */
    public static synchronized void noted(List<PlannedAction> actions, String report, long tick) {
        if (report == null || !saysDanger(report)) return;
        for (PlannedAction action : actions) {
            if ("hunt_mobs".equals(action.type())) { held = "companion work hunt_mobs 1 resources"; heldAt = tick; return; }
            if ("hunt_drop".equals(action.type()) && !action.item().isBlank()) { held = "companion work hunt_drop " + action.count() + " " + action.item(); heldAt = tick; return; }
            if ("protect".equals(action.type())) { held = "companion guard"; heldAt = tick; return; }
        }
    }

    /**
     * His latest word (the companion's observation and the time it was said), seen by the client every tick (CompanionAmbientClient), not when the
     * player speaks: a later remark of his must not hide a proposal to leave. True once for each proposal, the moment it is first seen.
     */
    public static synchronized boolean spoken(String observation, long time) {
        if (observation == null || time == fleeSeen) return false;
        fleeSeen = time;
        for (String line : Event.FLEE_ASK.lines()) if (observation.contains(line)) { fleeAt = time; return true; }
        return false;
    }

    /** A new world: nothing of the last one is waited for. */
    public static synchronized void reset() { held = null; heldAt = 0; fleeAt = fleeSeen = NONE; }

    /** The command that asks the held order again, or ends the guard he proposed to leave, if {@code text} is a bare yes within the window; taken once. Else null. */
    public static synchronized String confirm(String text, long tick, String name) {
        if (fleeAt != NONE && tick >= fleeAt) {
            boolean fresh = tick - fleeAt <= WINDOW_TICKS, flee = fresh && (isYes(text, name) || isFlee(text, name));
            fleeAt = NONE;
            if (flee) return "companion flee";
        }
        if (held == null) return null;
        String order = held;
        if (tick - heldAt > WINDOW_TICKS || tick < heldAt) { held = null; return null; }
        if (!isYes(text, name)) return null;
        held = null;
        return order;
    }

    /** A bare yes: «да», «давай», «ага», «го», «ну давай»; nothing else, so «да ну его» is a word for the model. */
    public static boolean isYes(String text, String name) { return YES.contains(plain(text, name)); }

    /** The phrase as bare words; the companion's name is taken off the front («Олег, давай») or the back («да, Олег»). */
    private static String plain(String text, String name) {
        String said = words(text), own = words(name);
        if (own.isEmpty()) return said;
        if (said.startsWith(own + " ")) return said.substring(own.length() + 1);
        return said.endsWith(" " + own) ? said.substring(0, said.length() - own.length() - 1) : said;
    }

    /** Lower case, «ё» as «е», anything but letters (punctuation, digits, a hyphen) as a space, the spaces single. */
    private static String words(String text) {
        return text == null ? "" : text.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е').replaceAll("[^\\p{L}\\s]", " ").trim().replaceAll("\\s+", " ");
    }

    /** A word for leaving: the bare yes or one of {@link #FLEE}. */
    static boolean isFlee(String text, String name) { return FLEE.contains(plain(text, name)); }

    private static boolean saysDanger(String report) {
        for (Event event : List.of(Event.DANGER, Event.DANGER_ARMOUR, Event.DANGER_HEALTH))
            for (String line : event.lines()) if (report.contains(line)) return true;
        return false;
    }
}
