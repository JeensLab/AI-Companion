package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionOre;
import net.minecraft.core.registries.BuiltInRegistries;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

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
        if (cut < 0) {
            boolean gives = actions.stream().anyMatch(action -> "give_items".equals(action.type()));
            // One kind gave fewer single-item drops than asked in a plan of several steps: told as the engine would tell a short
            // step, so the other kinds and the reason are said with it.
            String stopped = oreStepShort(actions, report, gives);
            if (!stopped.isEmpty()) return CompanionDialogue.summarizeSteps(actions, report + "\nПлан остановлен: " + stopped);
            String shortOre = shortOre(actions, report, gives);
            String rest = CompanionDialogue.summarizeReport(actions, report);
            return shortOre.isEmpty() ? rest : (shortOre + " " + rest).strip();
        }
        int end = report.indexOf('\n', cut);
        String why = CompanionDialogue.summarizeSteps(actions, "План остановлен: " + report.substring(cut + CAME_SHORT.length(), end < 0 ? report.length() : end));
        String rest = CompanionDialogue.summarizeReport(actions, report.substring(0, cut) + (end < 0 ? "" : report.substring(end + 1)));
        return CompanionDialogue.GENERAL.contains(why) ? rest : (why + " " + rest).strip();
    }

    /** The ore kinds an order asked for, with their whole numbers (a long order is several steps of one kind). */
    private static Map<CompanionOre.Kind, Integer> asked(List<PlannedAction> actions) {
        Map<CompanionOre.Kind, Integer> asked = new LinkedHashMap<>();
        for (PlannedAction action : actions) {
            if (!"mine_ore".equals(action.type()) || action.count() <= 0 || action.count() == PlannedAction.ALL_CARRIED) continue;
            var kind = CompanionOre.Kind.of(action.item());
            if (kind != null) asked.merge(kind, action.count(), Integer::sum);
        }
        return asked;
    }

    /**
     * An ore step that gave fewer drops than asked, in the engine's own short-step words: used for a plan of several steps
     * where one block gives one item, so the other kinds and the plain reason of the shortfall are said with it.
     */
    private static String oreStepShort(List<PlannedAction> actions, String report, boolean gives) {
        if (report == null || gives || report.contains("План остановлен:")) return "";
        if (actions.stream().filter(action -> "mine_ore".equals(action.type())).count() < 2) return "";
        for (var entry : asked(actions).entrySet()) {
            CompanionOre.Kind kind = entry.getKey();
            int got = oreInBag(report, kind);
            if (!oneItemPerBlock(kind) || got <= 0 || got >= entry.getValue()) continue;
            String drop = CompanionDialogue.itemName(BuiltInRegistries.ITEM.getKey(kind.drop).toString());
            return "Добыл " + got + " из " + entry.getValue() + " блоков «" + kind.oreName + "»: в сумке прибавилось "
                    + got + " «" + drop + "». Больше доступной руды «" + kind.oreName + "» рядом нет.";
        }
        return "";
    }

    /**
     * An ore order that asked for more than the bag got: counted in the ore's drop — what the bag gained or already held —
     * never in the blocks broken (one redstone ore is four redstone). A report with the plan's own stop line speaks for
     * itself; an order the bag met by its stock is no short order at all, and a multi-drop ore never calls its blocks items.
     */
    private static String shortOre(List<PlannedAction> actions, String report, boolean gives) {
        if (report == null || report.contains("План остановлен:")) return "";
        if (!gives && actions.stream().filter(action -> "mine_ore".equals(action.type())).count() < 2) return "";
        StringBuilder out = new StringBuilder();
        for (var entry : asked(actions).entrySet()) {
            CompanionOre.Kind kind = entry.getKey();
            int got = oreInBag(report, kind);
            if (got <= 0 || got >= entry.getValue()) continue;
            if (!gives && oneItemPerBlock(kind)) continue;
            if (!out.isEmpty()) out.append(' ');
            out.append("Добыл ").append(got).append(" из ").append(entry.getValue()).append(' ').append(kind.genitive).append('.');
        }
        return out.toString();
    }

    /** One block gives one item: there the block count and the item count are the same. */
    private static boolean oneItemPerBlock(CompanionOre.Kind kind) {
        return switch (kind) {
            case COPPER, LAPIS, REDSTONE -> false;
            case COAL, IRON, GOLD, DIAMOND, EMERALD, QUARTZ -> true;
        };
    }

    /** What the report says the ore order brought into the bag, in the items of its drop: gained, held, in the bag's final summary or the blocks mined. */
    private static int oreInBag(String report, CompanionOre.Kind kind) {
        String drop = CompanionDialogue.itemName(BuiltInRegistries.ITEM.getKey(kind.drop).toString());
        int blocks = 0, gained = 0, held = 0, stored = 0;
        var dug = Pattern.compile("Добыл (\\d+)(?: из \\d+)? блок\\p{L}* «" + Pattern.quote(kind.oreName) + "»").matcher(report);
        while (dug.find()) blocks += Integer.parseInt(dug.group(1));
        var add = Pattern.compile("в сумке прибавилось (\\d+) «" + Pattern.quote(drop) + "»").matcher(report);
        while (add.find()) gained += Integer.parseInt(add.group(1));
        var have = Pattern.compile("«" + Pattern.quote(drop) + "» у меня: (\\d+) шт\\.").matcher(report);
        while (have.find()) held = Math.max(held, Integer.parseInt(have.group(1)));
        var bag = Pattern.compile("В сумке: ([^\\n.]*)").matcher(report);
        while (bag.find()) for (String part : bag.group(1).split(", ")) {
            int at = part.indexOf(' ');
            if (at <= 0 || !part.substring(at + 1).equals(drop)) continue;
            try { stored = Math.max(stored, Integer.parseInt(part.substring(0, at).trim())); }
            catch (NumberFormatException ignored) { }
        }
        return Math.max(blocks, Math.max(gained, Math.max(held, stored)));
    }
}
