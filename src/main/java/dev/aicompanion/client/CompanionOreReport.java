package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionOre;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** What the reports of ore steps mean (ticket 52): why nothing more was dug, and the kinds of «всю руду» that gave nothing. */
final class CompanionOreReport {
    private static final Pattern DUG = Pattern.compile("Добыл (\\d+)(?: из (\\d+))? блок\\p{L}* «([^»]+)»");

    private CompanionOreReport() { }

    static boolean forAll(PlannedAction action) { return action.type().equals("mine_ore") && action.count() == PlannedAction.ALL_CARRIED; }

    /** «Добудь всю руду»: so many kinds that they are not told one by one. */
    static boolean manyKinds(List<PlannedAction> steps) { return steps.stream().filter(CompanionOreReport::forAll).count() > 3; }

    /** «Всю руду» told as one, with the kinds it leaves out; null when fewer are ordered than left out: those are told one by one. */
    static String allKinds(List<PlannedAction> steps) {
        var named = steps.stream().filter(CompanionOreReport::forAll).map(step -> CompanionOre.Kind.of(step.item())).distinct().toList();
        var left = Arrays.stream(CompanionOre.Kind.values()).filter(kind -> !named.contains(kind)).map(kind -> kind.genitive).toList();
        if (named.size() <= left.size()) return null;
        return "добыть руду (всё, что вижу" + (left.isEmpty() ? ")" : ", кроме " + String.join(", ", left) + ")");
    }

    /** The line of an ore step that got nothing for want of room (CompanionOreMining). */
    private static boolean noRoom(String line) { return line.contains("В сумке нет места для добычи"); }

    /**
     * Whether a stopped plan is told from all its lines and not from the last one: «всю руду» names no kind, and the full bag an
     * earlier kind met is not lost behind a later one that was not in sight.
     */
    static boolean toldByKind(List<PlannedAction> steps, String report) {
        return manyKinds(steps) || steps.stream().anyMatch(CompanionOreReport::forAll) && report.lines().anyMatch(CompanionOreReport::noRoom);
    }

    /**
     * «Всю руду» is an order for each kind: one that gave nothing does not stop the plan while another kind is still to come or has
     * already brought ore. {@code reports}: the lines of the steps before, a null where one is still awaited.
     */
    static boolean oneKindGaveNothing(PlannedAction action, CompanionActionResult result, List<PlannedAction> later, List<String> reports) {
        return forAll(action) && (result.message().startsWith("Добыл 0 блоков «") || noRoom(result.message()) || noIronFor(result.message()) != null)
                && (later.stream().anyMatch(CompanionOreReport::forAll) || reports.stream().anyMatch(CompanionOreReport::broughtOre));
    }

    /** The ore of a step that ended for want of iron for its pickaxe (CompanionOreMining.finishOre); null for any other line. */
    private static CompanionOre.Kind noIronFor(String line) {
        for (var kind : CompanionOre.Kind.values())
            if (line.startsWith("Для «" + kind.oreName + "» нужна железная кирка")) return kind;
        return null;
    }

    private static boolean broughtOre(String line) {
        var dug = line == null ? null : DUG.matcher(line);
        return dug != null && dug.find() && !dug.group(1).equals("0");
    }

    /** Why he got no more of the ore, from the line of its step; «больше … рядом не нашёл» when it names no other reason. */
    static String why(String line, CompanionOre.Kind kind) {
        String what = kind == null ? "руды" : kind.genitive;
        boolean spring = line.toLowerCase(Locale.ROOT).contains("родник") && !dev.aicompanion.CompanionFailureMessages.mentionsLava(line);
        return spring ? "у остальной рядом родник, а заткнуть нечем"
                : line.contains("заткнуть нечем") ? "у остальной лава рядом, а заткнуть её нечем — нужен булыжник или земля"
                : line.contains("лавопад") ? "у остальной рядом лавопад, пробкой его не остановить"
                : line.contains("над лавой") ? "остальная руда над лавой, добыча бы сгорела"
                : line.contains("рядом лава") ? "остальная у лавы, туда не полез"
                // Which ore (stream 29.11, #268): «до остальной» named none.
                : line.contains("безопасного хода") ? "до остальной " + (kind == null ? "" : "руды («" + kind.oreName + "») ") + "не докопаться безопасно"
                : "больше " + what + " рядом не нашёл";
    }

    /** The spoken end of a plan with ore orders that went through: what was dug, why nothing more, what gave nothing. */
    static String ofAll(String report) {
        int blocks = 0, asked = 0;
        boolean noMore = false, full = false;
        Set<String> mined = new LinkedHashSet<>(), reasons = new LinkedHashSet<>();
        List<String> missing = new ArrayList<>(), unseen = new ArrayList<>();
        for (String line : report.split("\n")) {
            full |= noRoom(line);
            var unmade = noIronFor(line);
            if (unmade != null) { missing.add("Для " + unmade.genitive + " нужна железная кирка, а железа я не набрал."); continue; }
            var dug = DUG.matcher(line);
            if (!dug.find()) continue;
            String name = dug.group(3);
            var kind = java.util.Arrays.stream(CompanionOre.Kind.values()).filter(value -> value.oreName.equals(name)).findFirst().orElse(null);
            if (kind == null) continue;
            int count = Integer.parseInt(dug.group(1));
            // Without the list of the bag: what lies there («ведро лавы») is no reason.
            int bag = line.lastIndexOf(" В сумке: ");
            String said = bag < 0 ? line : line.substring(0, bag), why = why(said, kind);
            boolean nothingElse = why.startsWith("больше");
            if (count == 0) {
                if (nothingElse) unseen.add(capital(kind.genitive) + " не нашёл.");
                else missing.add(capital(kind.word) + " нашёл, но " + why + ".");
                continue;
            }
            blocks += count;
            asked += dug.group(2) == null ? count : Integer.parseInt(dug.group(2));
            mined.add(kind.genitive);
            if (said.contains("остальную руду оставил")) reasons.add("Сумка забита, остальную оставил.");
            else if (said.contains("Кирки не осталось")) reasons.add("Кирки не осталось, новую сделать не получилось.");
            else if (!nothingElse) reasons.add(capital(why) + ".");
            else noMore |= said.contains("Больше доступной руды");
        }
        String still = report.contains("Наверх пока не выбрался") ? " Я пока внизу, в своём ходе." : "";
        // «Всю руду» names no kind: many of them not seen are said together.
        if (unseen.size() > 2) unseen = List.of(blocks == 0 && missing.isEmpty() ? "Не нашёл руды поблизости." : "Другой руды не нашёл.");
        missing.addAll(unseen);
        // A kind that got nothing for want of room has no count of its own to say it with.
        if (full && blocks > 0) reasons.add("Сумка забита, остальную оставил.");
        else if (full) missing.addFirst("Сумка забита, нужно освободить место.");
        if (blocks == 0) {
            var kept = Pattern.compile("«([^»]+)» у меня: (\\d+) шт\\.").matcher(report);
            if (kept.find()) return "«" + kept.group(1) + "» у меня: " + kept.group(2) + " шт.";
            return (missing.isEmpty() ? "С рудой закончил." : String.join(" ", missing)) + still;
        }
        String what = String.join(" и ", mined);
        List<String> spoken = new ArrayList<>();
        if (asked > blocks) spoken.add("Накопал " + what + ": " + blocks + " из " + CompanionDialogue.blocks(asked) + " руды.");
        else spoken.add(blocks == 1 ? "Готово, накопал " + what + " — один блок руды." : "Готово, накопал " + what + ": " + CompanionDialogue.blocks(blocks) + " руды.");
        if (reasons.isEmpty() && noMore) reasons.add("Больше доступной рядом нет.");
        spoken.addAll(reasons);
        spoken.addAll(missing);
        return String.join(" ", spoken) + still;
    }

    private static String capital(String text) { return Character.toUpperCase(text.charAt(0)) + text.substring(1); }
}
