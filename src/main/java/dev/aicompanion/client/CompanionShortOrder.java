package dev.aicompanion.client;

import java.util.List;

/** A gather or a smelt for the player that fell short, and whose yield was still handed over: why it was short is said before the hand-over. */
final class CompanionShortOrder {
    /** Marks in a report the step that fell short (CompanionPlanRunner). */
    static final String CAME_SHORT = "Не всё: ";

    private CompanionShortOrder() { }

    static String spoken(List<PlannedAction> actions, String report) {
        String thrown = CompanionStepReport.thrownOut(actions, report);
        if (thrown != null) return thrown;
        // The question before a thing is thrown out (CompanionThrowOut) is heard word for word, whatever the names and the length.
        if (report != null && report.endsWith(dev.aicompanion.entity.CompanionThrowOut.ASK)) {
            int stopped = report.lastIndexOf("План остановлен: ");
            return stopped < 0 ? report : report.substring(stopped + "План остановлен: ".length());
        }
        int cut = report == null ? -1 : report.indexOf(CAME_SHORT);
        if (cut < 0) return CompanionDialogue.summarizeReport(actions, report);
        int end = report.indexOf('\n', cut);
        String why = CompanionDialogue.summarizeSteps(actions, "План остановлен: " + report.substring(cut + CAME_SHORT.length(), end < 0 ? report.length() : end));
        String rest = CompanionDialogue.summarizeReport(actions, report.substring(0, cut) + (end < 0 ? "" : report.substring(end + 1)));
        return CompanionDialogue.GENERAL.contains(why) ? rest : (why + " " + rest).strip();
    }
}
