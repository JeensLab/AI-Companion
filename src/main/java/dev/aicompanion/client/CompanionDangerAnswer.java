package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionInstantLines.Event;

import java.util.List;
import java.util.Set;

/**
 * «Да» after his «Опасно» (CompanionDanger): the attack order he held is asked again by a bare yes within five seconds of his line, as if the
 * player had said it twice. Pure helper with the game time as a parameter; the client notes a held order as its report comes back
 * (CompanionActionExecutor.execute) and takes the yes in CompanionChatScreen.companionAction. Not a new command: the order is the old one.
 */
public final class CompanionDangerAnswer {
    /** Ticks from his line to the yes, a little under the server's five seconds, which run from his line on the server. */
    static final long WINDOW_TICKS = 90;
    /** Exact phrases after the case and the punctuation are taken off, and the companion's own name before them. */
    private static final Set<String> YES = Set.of("да", "давай", "ага", "угу", "го", "ну да", "ну давай", "да давай", "давай давай");
    private static String held;
    private static long heldAt;

    private CompanionDangerAnswer() { }

    /** A plan's report came back: if it holds his line, the attack step of the plan is kept for a yes. */
    public static synchronized void noted(List<PlannedAction> actions, String report, long tick) {
        if (report == null || !saysDanger(report)) return;
        for (PlannedAction action : actions) {
            if ("hunt_mobs".equals(action.type())) { held = "companion work hunt_mobs 1 resources"; heldAt = tick; return; }
            if ("protect".equals(action.type())) { held = "companion guard"; heldAt = tick; return; }
        }
    }

    /** The command that asks the held order again, if {@code text} is a bare yes within the window; taken once. Else null. */
    public static synchronized String confirm(String text, long tick, String name) {
        if (held == null) return null;
        String order = held;
        if (tick - heldAt > WINDOW_TICKS || tick < heldAt) { held = null; return null; }
        if (!isYes(text, name)) return null;
        held = null;
        return order;
    }

    /** A bare yes: «да», «давай», «ага», «го», «ну давай»; nothing else, so «да ну его» is a word for the model. */
    public static boolean isYes(String text, String name) {
        String said = text == null ? "" : text.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е').replaceAll("[^\\p{L}\\s]", " ").trim().replaceAll("\\s+", " ");
        String own = name == null ? "" : name.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е');
        if (!own.isEmpty() && said.startsWith(own + " ")) said = said.substring(own.length() + 1);
        return YES.contains(said);
    }

    private static boolean saysDanger(String report) {
        for (Event event : List.of(Event.DANGER, Event.DANGER_ARMOUR, Event.DANGER_HEALTH))
            for (String line : event.lines()) if (report.contains(line)) return true;
        return false;
    }
}
