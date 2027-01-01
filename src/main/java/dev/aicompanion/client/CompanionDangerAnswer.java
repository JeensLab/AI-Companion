package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionDanger;
import dev.aicompanion.entity.CompanionInstantLines.Event;
import dev.aicompanion.entity.CompanionThrowOut;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.Set;

/**
 * «Да» after his «Опасно» (CompanionDanger): the attack order he held is asked again by a bare yes within five seconds of his line, as if the
 * player had said it twice. Pure helper with the game time as a parameter; the plan port notes the refused step
 * (CompanionServerPlanPort.dispatchStep: an obtain_item chain's drop step too) and the yes is taken in CompanionChatScreen.companionAction. Not a new command: the order is the old one.
 * The other yes: guarding, he proposed to leave (his FLEE_ASK line, a standing guard is not held); a yes within the window ends the guard and
 * has him follow ("companion flee": stop_protect, follow; he backs off behind the player), anything else the player says leaves him guarding.
 */
public final class CompanionDangerAnswer {
    /** Ticks from his line to the yes: the five seconds the player is promised, as on the server (CompanionDanger.REPEAT_TICKS); both count from his line to the moment the player spoke. */
    static final long WINDOW_TICKS = 100;
    /** Exact phrases after the case and the punctuation are taken off, and the companion's own name before them. */
    private static final Set<String> YES = Set.of("да", "давай", "ага", "угу", "го", "ну да", "ну давай", "да давай", "давай давай");
    /** Beyond a bare yes, what takes his proposal to leave. */
    private static final Set<String> FLEE = Set.of("бежим", "валим", "уходим", "убегаем", "отходим", "уходить", "валить", "давай бежим", "давай валим", "давай уходить", "давай уйдем", "да бежим", "да валим",
            "бежим отсюда", "валим отсюда", "уходим отсюда", "давай валить");
    private static final long ASK_TICKS = 1200;
    /** Beyond a bare yes, what takes the question about a thing to throw out. */
    private static final Set<String> DROP_YES = Set.of("выбрасывай", "выбрось", "выкидывай", "выкинь", "да выбрасывай", "да выбрось", "да выкидывай", "да выкинь", "да точно", "точно");
    private static final long NONE = Long.MIN_VALUE / 2;
    private static final List<Event> DANGER_EVENTS = List.of(Event.DANGER, Event.DANGER_ARMOUR, Event.DANGER_HEALTH);
    private static boolean stoppedWork;
    private static String held, refused, refusedTrace;
    private static long heldAt = NONE, refusedAt = NONE;
    /** The game time of his proposal to leave still waiting for an answer, and of the one last seen. */
    private static long fleeAt = NONE, fleeSeen = NONE;

    private CompanionDangerAnswer() { }

    /** A step of a plan ({@code trace}) was refused with his line (the plan port, at the tick of his line on the server): that step, with its item and count, waits to be heard. A later refusal replaces it. */
    public static synchronized void refused(PlannedAction step, String message, long tick, String trace) {
        if (message == null || !(step.type().equals("drop_items") ? message.endsWith(CompanionThrowOut.ASK) : saysDanger(message))) return;
        String order = switch (step.type()) {
            case "hunt_mobs" -> "companion work hunt_mobs 1 resources";
            case "hunt_drop" -> step.item().isBlank() ? null : "companion work hunt_drop " + step.count() + " " + step.item();
            case "protect" -> "companion guard";
            // A thing he asks about before throwing it out (CompanionThrowOut): the same step with the yes in its slot.
            case "drop_items" -> "companion work drop_items " + step.count() + " " + step.item() + " near_player confirm";
            default -> null;
        };
        if (order != null) { refused = order; refusedAt = tick; refusedTrace = trace; }
    }

    /**
     * The report of the plan {@code trace} came back: the player hears his line now, so the step it refused can be answered with a yes. Armed no
     * sooner, and by no other plan's report (a meal, a duplicate, a cancel): the plan may go on after a refused part of an obtain_item for minutes and
     * speak at its end, and a yes said meanwhile is for something else. The window runs from his line, so a reply heard late has the rest of it, or none.
     */
    public static synchronized void reported(String trace) {
        if (refused == null || !java.util.Objects.equals(refusedTrace, trace)) return;
        held = refused; heldAt = refusedAt; refused = null; refusedAt = NONE; refusedTrace = null;
    }

    /** The plan {@code trace} ended with an error and has no report: its refusal is not waited for. */
    public static synchronized void dropped(String trace) {
        if (refused != null && java.util.Objects.equals(refusedTrace, trace)) { refused = refusedTrace = null; refusedAt = NONE; }
    }

    /**
     * The plan's future ({@link CompanionActionExecutor#execute}): its report arms the refusal of that plan, its failure drops it. Returns the same result,
     * save that a refusal of an order that had already taken the queue's work away says so ({@link #orderCancelled}).
     */
    public static synchronized CompletableFuture<String> whenHeard(String trace, CompletableFuture<String> report) {
        boolean stopped = stoppedWork;
        stoppedWork = false;
        return report.whenComplete((text, error) -> { if (error == null) reported(trace); else dropped(trace); })
                .thenApply(text -> stopped ? withStopped(text) : text);
    }

    /** Tests: a refusal of a plan that ended with it, heard at once. */
    public static synchronized void noted(PlannedAction step, String report, long tick) { refused(step, report, tick, ""); reported(""); }

    /**
     * A line of his that reaches the player (CompanionMemoryFlow.companionSaid): a new question of his ends the order still held, so that
     * the «да» to it asks nothing old. The question of that order itself (CompanionThrowOut.ASK) does not.
     */
    public static synchronized void said(String line) {
        if (line != null && line.replace(CompanionThrowOut.ASK, "").indexOf('?') >= 0) forgetHeld();
    }

    private static void forgetHeld() { held = null; heldAt = NONE; }

    /**
     * His latest word (the companion's observation and the time it was said), seen by the client every tick (CompanionAmbientClient), not when the
     * player speaks: a later remark of his must not hide a proposal to leave. True once for each proposal, the moment it is first seen.
     */
    public static synchronized boolean spoken(String observation, long time) {
        if (observation == null || time == fleeSeen) return false;
        fleeSeen = time;
        // A proposal to leave asks too, though it ends with no question mark.
        for (String line : Event.FLEE_ASK.lines()) if (observation.contains(line)) { fleeAt = time; forgetHeld(); return true; }
        return false;
    }

    /**
     * An order is about to take the queue's work away (CompanionActionExecutor.instance().cancelPendingPlans), before the server weighs it: the refusal of the next
     * plan ({@link #whenHeard}) says so. An urgent order puts the dig aside and comes back to it, so nothing is said then.
     */
    public static synchronized void orderCancelled(boolean busy, String reason) {
        stoppedWork = busy && !reason.startsWith("urgent_") && !CompanionLocalCommands.PLAYER_CANCEL.equals(reason); // his own «отмена» needs no telling
    }

    private static String withStopped(String report) {
        for (Event event : DANGER_EVENTS)
            for (String line : event.lines()) if (report.contains(line)) return report.replace(line, line + " Прежнее дело остановил, скажи ещё раз, если нужно.");
        return report;
    }

    /** A new world: nothing of the last one is waited for. */
    public static synchronized void reset() { held = refused = refusedTrace = null; heldAt = refusedAt = fleeAt = fleeSeen = NONE; stoppedWork = false; CompanionDanger.forgetSaid(); }

    /**
     * The command that asks the held order again, or ends the guard he proposed to leave, if {@code text} is a bare yes within the window; taken once. Else null.
     * A phrase spoken before his line (voice recognised after it) is no answer: it neither takes the offer away nor counts as said between, the
     * line still waiting for its plan's report included.
     */
    public static synchronized String confirm(String text, long tick, String name) {
        // Called for every reply of the player (CompanionChatScreen, before any other taker of it); the server learns that something was said (CompanionDanger.holds).
        boolean before = held != null && tick < heldAt;
        boolean unheard = refused != null && tick < refusedAt;
        if (!before && !unheard) CompanionDanger.playerSaid(tick);
        // A refusal not yet heard is no proposal to answer: whatever he says after it is about something else.
        if (!unheard) { refused = refusedTrace = null; refusedAt = NONE; }
        if (fleeAt != NONE && tick >= fleeAt) {
            boolean fresh = tick - fleeAt <= WINDOW_TICKS, flee = fresh && (isYes(text, name) || isFlee(text, name));
            fleeAt = NONE;
            if (flee) { held = null; heldAt = NONE; return "companion flee"; }
        }
        if (held == null || before) return null;
        // Whatever the player says first answers it: a yes asks the order, anything else (a no in any words, another order, a remark) takes it away.
        String order = held;
        long since = tick - heldAt;
        held = null; heldAt = NONE;
        boolean drop = order.startsWith("companion work drop_items ");
        // A question about a thing waits a minute, as «всё или числом?» does; a danger line is answered in the five seconds it promises.
        return since >= 0 && since <= (drop ? ASK_TICKS : WINDOW_TICKS) && (isYes(text, name) || drop && !asks(text) && DROP_YES.contains(plain(text, name))) ? order : null;
    }

    /** A bare yes: «да», «давай», «ага», «го», «ну давай»; nothing else, so «да ну его» is a word for the model, and neither a yes that asks («Да?») nor one with a number («Да, 2») is a consent. */
    public static boolean isYes(String text, String name) { return !asks(text) && YES.contains(plain(text, name)); }

    private static boolean asks(String text) { return text != null && text.chars().anyMatch(c -> "?？❓❔".indexOf(c) >= 0); }

    /** The phrase as bare words; the companion's name is taken off the front («Олег, давай») or the back («да, Олег»). */
    private static String plain(String text, String name) {
        String said = words(text), own = words(name);
        if (own.isEmpty()) return said;
        if (said.startsWith(own + " ")) return said.substring(own.length() + 1);
        return said.endsWith(" " + own) ? said.substring(0, said.length() - own.length() - 1) : said;
    }

    /** Lower case, «ё» as «е», anything but letters and digits (punctuation, a hyphen) as a space, the spaces single. */
    private static String words(String text) {
        return text == null ? "" : text.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е').replaceAll("[^\\p{L}\\p{N}\\s]", " ").trim().replaceAll("\\s+", " ");
    }

    /** A word for leaving, one of {@link #FLEE}, and not a question («Уходим?»). */
    static boolean isFlee(String text, String name) { return !asks(text) && FLEE.contains(plain(text, name)); }

    private static boolean saysDanger(String report) {
        for (Event event : DANGER_EVENTS)
            for (String line : event.lines()) if (report.contains(line)) return true;
        return false;
    }
}
