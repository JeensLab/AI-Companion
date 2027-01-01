package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionOre;

import java.util.List;
import java.util.regex.Pattern;

/** A gather or a smelt for the player that fell short, and whose yield was still handed over: why it was short is said before the hand-over. */
final class CompanionShortOrder {
    /** Marks in a report the step that fell short (CompanionPlanRunner). */
    static final String CAME_SHORT = "Не всё: ";

    private CompanionShortOrder() { }

    static String spoken(List<PlannedAction> actions, String report) {
        // The question before a thing is thrown out (CompanionThrowOut) is heard word for word, whatever the names and the length.
        if (report != null && report.endsWith(dev.aicompanion.entity.CompanionThrowOut.ASK)) {
            int stopped = report.lastIndexOf("План остановлен: ");
            return stopped < 0 ? report : report.substring(stopped + "План остановлен: ".length());
        }
        int cut = report == null ? -1 : report.indexOf(CAME_SHORT);
        if (cut < 0) {
            String shortOre = shortOre(actions, report);
            String rest = CompanionDialogue.summarizeReport(actions, report);
            if (!shortOre.isEmpty()) return (shortOre + " " + rest).strip();
            String planShort = orePlanShort(actions, report);
            return planShort.isEmpty() ? rest : planShort;
        }
        int end = report.indexOf('\n', cut);
        String why = CompanionDialogue.summarizeSteps(actions, "План остановлен: " + report.substring(cut + CAME_SHORT.length(), end < 0 ? report.length() : end));
        String rest = CompanionDialogue.summarizeReport(actions, report.substring(0, cut) + (end < 0 ? "" : report.substring(end + 1)));
        return CompanionDialogue.GENERAL.contains(why) ? rest : (why + " " + rest).strip();
    }
/** An ore promised in the bag but handed over short of the number asked: said before the hand-over. */
    private static String shortOre(List<PlannedAction> actions, String report) {
        if (report == null || actions.stream().noneMatch(action -> "give_items".equals(action.type()))) return "";
        StringBuilder out = new StringBuilder();
        for (PlannedAction action : actions) {
            if (!"mine_ore".equals(action.type()) || action.count() <= 0 || action.count() == PlannedAction.ALL_CARRIED) continue;
            var kind = CompanionOre.Kind.of(action.item());
            if (kind == null) continue;
            var dug = Pattern.compile("Добыл (\\d+) блок\\p{L}* «" + Pattern.quote(kind.oreName) + "»").matcher(report);
            int got = 0;
            while (dug.find()) got += Integer.parseInt(dug.group(1));
            if (got <= 0 || got >= action.count()) continue;
            if (!out.isEmpty()) out.append(' ');
            out.append("Добыл ").append(got).append(" из ").append(action.count()).append(" блоков «").append(kind.oreName).append("».");
        }
        return out.toString();
    }

    /** A multi-step plan whose ore count could not be met: said as the short step, with what the other steps brought. */
    private static String orePlanShort(List<PlannedAction> actions, String report) {
        if (report == null || actions.size() < 2 || actions.stream().anyMatch(action -> "give_items".equals(action.type()))) return "";
        for (PlannedAction action : actions) {
            if (!"mine_ore".equals(action.type()) || action.count() <= 0 || action.count() == PlannedAction.ALL_CARRIED) continue;
            var kind = CompanionOre.Kind.of(action.item());
            if (kind == null) continue;
            var dug = Pattern.compile("Добыл (\\d+) блок\\p{L}* «" + Pattern.quote(kind.oreName) + "»").matcher(report);
            int got = 0;
            while (dug.find()) got += Integer.parseInt(dug.group(1));
            if (got >= action.count()) continue;
            String failure = "Добыл " + got + " из " + action.count() + " блоков «" + kind.oreName
                    + "»: Больше доступной руды «" + kind.oreName + "» рядом нет.";
            return CompanionDialogue.summarizeSteps(actions, report + "\nПлан остановлен: " + failure);
        }
        return "";
    }
}
