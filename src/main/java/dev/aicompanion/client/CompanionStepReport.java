package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionGame;
import dev.aicompanion.entity.CompanionOre;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** What the lines of several steps say together (ticket 222): a large order runs in steps of 16, each with a line of its own, and one order may name two kinds. */
final class CompanionStepReport {
    /** «добыл 2 коровы», «Добыл 1 свинью из 3», «3 животных»: the hunt's own count, not the blocks of stone or ore in the same report. */
    private static final Pattern HUNTED = Pattern.compile("(?iu)добыл (\\d+) (" + Arrays.stream(CompanionGame.Kind.values())
            .flatMap(kind -> Stream.of(kind.one, kind.few, kind.many)).collect(Collectors.joining("|")) + "|животное|животных)(?![а-яё])");
    /** «Добыл 16 блоков «железная руда»», «Добыл 5 из 8 блоков «железная руда»», «выпало 8 кремня», «Выпало 3 из 8 кремня». */
    private static final Pattern DUG = Pattern.compile("(?iu)(?:добыл|выпало) (\\d+)(?: из (\\d+))? (?:блок\\p{L}* «([^»]+)»|кремня)");
    private static final String FLINT = "кремня";
    /** «Добыл 10 из 64. Проверил доступные выходы камня», «Нашёл только 10 из 64 блоков песка»: a step of stone or sand that fell short. */
    private static final Pattern BULK_CUT = Pattern.compile("(?:Добыл|Нашёл только) (\\d+) из (\\d+)"), STONE_DONE = Pattern.compile("Добыл \\d+ блоков камня");
    /** The line of a craft refused as a repeat (CompanionEntity.alreadyMade). */
    private static final Pattern REPEAT = Pattern.compile("^«([^»]+)» я только что сделал");

    /** The line of CompanionThrowOut: what left the bag, then anything else it had to say. */
    private static final Pattern THROWN = Pattern.compile("^Выбросил: ((?:«.*?» ×\\d+(?:, )?)+)\\.(.*)$"), THROWN_ONE = Pattern.compile("«(.*?)» ×(\\d+)");

    /** Said for the throws after the step the plan stopped at: they are still in the bag. */
    private static final String NOT_REACHED = "Остальное пока не выбрасывал.";

    private CompanionStepReport() { }

    /**
     * «Выброси диорит, туф и семена» planned as a step for each: one line of all that went, then why a step did not (ticket 340: only the
     * last step was heard). Null for any other plan and when nothing went: the usual summary says that.
     */
    static String thrownOut(List<PlannedAction> actions, String report) {
        if (report == null || actions.size() < 2 || !actions.stream().allMatch(step -> "drop_items".equals(step.type()))) return null;
        Map<String, Integer> thrown = new LinkedHashMap<>();
        Set<String> also = new LinkedHashSet<>();
        for (String line : report.split("\n")) {
            var done = THROWN.matcher(line);
            if (done.find()) {
                THROWN_ONE.matcher(done.group(1)).results().forEach(one -> thrown.merge(one.group(1), Integer.parseInt(one.group(2)), Integer::sum));
                if (!done.group(2).isBlank()) also.add(done.group(2).strip());
            } else if (line.contains("отменён")) also.add("Ладно, остановился.");
            else if (line.startsWith("План остановлен: ")) also.add(line.substring("План остановлен: ".length()));
            else if (line.startsWith(CompanionDialogue.SKIPPED_PREFIX)) also.add(NOT_REACHED);
        }
        if (thrown.isEmpty()) return null;
        String list = thrown.entrySet().stream().map(of -> "«" + of.getKey() + "» ×" + of.getValue()).collect(Collectors.joining(", "));
        return Stream.concat(Stream.of("Выбросил: " + list + "."), also.stream()).collect(Collectors.joining(" "));
    }

    /** All the logs felled; 0 when no line names any. */
    static int felled(String report) { return sum(Pattern.compile("(?iu)срубил (\\d+)").matcher(report).results()); }

    static String logs(int count) {
        int last = count % 10, tens = count % 100;
        return count + (last == 1 && tens != 11 ? " бревно" : last >= 2 && last <= 4 && (tens < 12 || tens > 14) ? " бревна" : " брёвен");
    }

    /** «лист», «листа», «листьев»: how a Russian player counts leaves. */
    static String leavesWord(int count) {
        int lastTwo = count % 100, last = count % 10;
        if (lastTwo >= 11 && lastTwo <= 14) return "листьев";
        return last == 1 ? "лист" : last >= 2 && last <= 4 ? "листа" : "листьев";
    }

    /** «Набрал 37 брёвен из 48. »: what an order of wood gave before the trees ran out; empty when that was nothing or all. */
    static String woodCutShort(List<PlannedAction> actions, String report) {
        int got = felled(report), wanted = actions.stream().filter(step -> "gather_wood".equals(step.type())).mapToInt(PlannedAction::count).sum();
        return got == 0 || got >= wanted ? "" : "Набрал " + logs(got) + " из " + wanted + ". ";
    }

    /** «2 коровы и 3 свиньи»: each kind once with its whole number; empty when nothing was taken. */
    static String hunted(String report) {
        Map<CompanionGame.Kind, Integer> taken = new LinkedHashMap<>(); // null: animals of several kinds
        HUNTED.matcher(report).results().forEach(line -> taken.merge(kind(line.group(2)), Integer.parseInt(line.group(1)), Integer::sum));
        return taken.entrySet().stream().map(of -> of.getKey() != null ? of.getKey().count(of.getValue())
                : of.getValue() + (of.getValue() % 10 == 1 && of.getValue() % 100 != 11 ? " животное" : " животных")).collect(Collectors.joining(" и "));
    }

    private static final Pattern HUNT_CUT = Pattern.compile("(?m)^Добыл \\d+ [^\\n:]*? из (\\d+)");
    /** « из 3» for the one hunt of the order that came short of the number asked; a food run has a number of its own, not the player's. */
    static String huntedOf(List<PlannedAction> actions, String report) {
        var hunts = actions.stream().filter(action -> "hunt_animals".equals(action.type())).toList();
        var cut = HUNT_CUT.matcher(report);
        return hunts.size() == 1 && !CompanionGame.foodRun(hunts.getFirst().item()) && cut.find() ? " из " + cut.group(1) : "";
    }

    private static CompanionGame.Kind kind(String word) {
        return Arrays.stream(CompanionGame.Kind.values()).filter(kind -> Stream.of(kind.one, kind.few, kind.many).anyMatch(word::equalsIgnoreCase)).findFirst().orElse(null);
    }

    /**
     * The line of the step that fell short, with the numbers of the whole order in place of its own: «Добыл 5 из 8» of the third step of forty is
     * «Добыл 37 из 40». As it is when the order is that one step.
     */
    static String whole(List<PlannedAction> actions, String report, String line) {
        var cut = DUG.matcher(line);
        if (!cut.find() || cut.group(2) == null) return wholeBulk(actions, report, line);
        String thing = thing(cut.toMatchResult());
        var steps = actions.stream().filter(step -> thing.equals(thing(step))).toList();
        int got = dug(report, thing), wanted = steps.stream().mapToInt(PlannedAction::count).sum();
        return steps.size() < 2 || got >= wanted ? line : line.substring(0, cut.start(1)) + got + " из " + wanted + line.substring(cut.end(2));
    }

    /** The same for stone, sand and gravel, dug in steps of 64: each step before the one that fell short gave the count asked of it. */
    private static String wholeBulk(List<PlannedAction> actions, String report, String line) {
        var cut = BULK_CUT.matcher(line);
        var failed = actions.stream().filter(step -> "gather_loose".equals(step.type()) ? line.contains("блоков " + CompanionDialogue.looseGenitive(step))
                : "gather_stone".equals(step.type()) && line.contains("камн")).findFirst().orElse(null);
        if (failed == null || !cut.find()) return line;
        String loose = "gather_loose".equals(failed.type()) ? "Добыча " + CompanionDialogue.looseGenitive(failed) + " завершена" : null;
        long finished = report.lines().filter(step -> loose != null ? step.contains(loose) : STONE_DONE.matcher(step).find()).count();
        int[] counts = actions.stream().filter(step -> failed.type().equals(step.type()) && Objects.equals(failed.item(), step.item())).mapToInt(PlannedAction::count).toArray();
        if (counts.length < 2 || finished >= counts.length) return line;
        int got = Integer.parseInt(cut.group(1)) + Arrays.stream(counts).limit(finished).sum();
        return line.substring(0, cut.start(1)) + got + " из " + Arrays.stream(counts).sum() + line.substring(cut.end(2));
    }

    /** «Накопал железа: 5 блоков руды»: what the order's other kinds gave before {@code failed} fell short; empty when there is none. */
    static String otherOre(List<PlannedAction> actions, String report, CompanionOre.Kind failed) {
        var others = actions.stream().filter(step -> "mine_ore".equals(step.type())).map(step -> CompanionOre.Kind.of(step.item())).distinct()
                .filter(kind -> kind != null && kind != failed && dug(report, kind.oreName) > 0).toList();
        return others.isEmpty() ? "" : "Накопал " + others.stream().map(kind -> kind.genitive).collect(Collectors.joining(" и ")) + ": "
                + CompanionDialogue.blocks(others.stream().mapToInt(kind -> dug(report, kind.oreName)).sum()) + " руды";
    }

    private static int dug(String report, String thing) { return sum(DUG.matcher(report).results().filter(line -> thing.equals(thing(line)))); }

    private static String thing(MatchResult line) { return line.group(3) == null ? FLINT : line.group(3); }

    /** What the step's line calls the thing it digs; empty for a step of another work. */
    private static String thing(PlannedAction step) {
        if ("gather_loose".equals(step.type()) && CompanionPlanCodec.FLINT.equals(step.item())) return FLINT;
        var ore = "mine_ore".equals(step.type()) ? CompanionOre.Kind.of(step.item()) : null;
        return ore == null ? "" : ore.oreName;
    }

    private static int sum(Stream<MatchResult> lines) { return lines.mapToInt(line -> Integer.parseInt(line.group(1))).sum(); }

    /**
     * «Сделай ещё одну кирку» right after the first is refused, yet its step counts as done, so that a longer plan goes on with the one he has.
     * What the other steps did is told by {@code tell}, then the refusal: nothing was made. Null when no craft was refused.
     */
    static String refusedCrafts(List<PlannedAction> actions, String report, BiFunction<List<PlannedAction>, String, String> tell) {
        Set<String> names = new LinkedHashSet<>();
        List<String> refusals = new ArrayList<>(), others = new ArrayList<>();
        for (String line : report.split("\n")) {
            var refused = REPEAT.matcher(line);
            if (refused.find()) { names.add(refused.group(1)); refusals.add(line); } else others.add(line);
        }
        if (names.isEmpty()) return null;
        var rest = actions.stream().filter(step -> !"craft_item".equals(step.type()) || !names.contains(CompanionDialogue.itemName(step.item()))).toList();
        String refusal = names.size() == 1 ? refusals.getFirst() : names.stream().map(name -> "«" + name + "»").collect(Collectors.joining(", "))
                + " я только что сделал, они у меня. Ещё раз не делаю — если нужны вторые, попроси отдельно чуть позже.";
        return (tell.apply(rest, String.join("\n", others)) + " " + CompanionDialogue.speakable(refusal)).strip();
    }

    private static final java.util.regex.Pattern RAW_NOTE = java.util.regex.Pattern.compile("Слитков (?:железа|золота|меди) не нашёл, взял [^.]+\\.");

    /** What raw metal was taken for ingots is said, however the outcome of the plan is worded. */
    static String withRaw(String report, String spoken) {
        if (report == null) return spoken;
        String notes = RAW_NOTE.matcher(report).results().map(java.util.regex.MatchResult::group).distinct()
                .filter(note -> !spoken.contains(note)).collect(java.util.stream.Collectors.joining(" "));
        return (notes + " " + spoken).strip();
    }

    private static final java.util.regex.Pattern TOOK = java.util.regex.Pattern.compile("Забрал (\\d+)(?: из (\\d+))?(?: предметов)?[^.]*\\.\\s*");
    private static final java.util.regex.Pattern MORE = java.util.regex.Pattern.compile("Ещё [^.]*\\.");
    private static final java.util.Map<String, String> GROUPS = java.util.Map.of("food", "еда", "logs", "брёвна", "stone", "камень");

    /**
     * Several takes of which one fell short, told the same whichever it was: what came, what did not and why.
     * {@code spoken} for any other plan or outcome.
     */
    static String takes(java.util.List<PlannedAction> actions, String report, String spoken) {
        if (report == null || actions.size() < 2 || !actions.stream().allMatch(step -> "take_items".equals(step.type()))) return spoken;
        var lines = report.lines().filter(line -> !line.startsWith(CompanionDialogue.SKIPPED_PREFIX)).toList();
        String stopped = "План остановлен: ", lower = report.toLowerCase(java.util.Locale.ROOT);
        if (lines.size() != actions.size() || lower.contains("отмен") || lower.contains("прерван")
                || lines.stream().noneMatch(line -> line.startsWith(CompanionDialogue.PARTIAL_PREFIX) || line.startsWith(stopped))) return spoken;
        var got = new java.util.ArrayList<String>();
        var missed = new java.util.LinkedHashSet<String>();
        var whys = new java.util.LinkedHashSet<String>();
        var notes = new java.util.LinkedHashSet<String>();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i), item = took(line, actions.get(i).item()), rest = line;
            boolean failed = true;
            if (line.startsWith(stopped)) rest = line.substring(stopped.length());
            else if (line.startsWith(CompanionDialogue.PARTIAL_PREFIX))
                rest = line.substring(CompanionDialogue.PARTIAL_PREFIX.length()).replaceFirst("^«[^»]*»: ", "");
            else failed = false;
            String name = "«" + (item.contains(":") ? CompanionDialogue.itemName(item) : GROUPS.getOrDefault(item, "вещи")) + "»";
            var took = TOOK.matcher(rest);
            int count = 0;
            if (took.lookingAt()) {
                count = Integer.parseInt(took.group(1));
                if (count > 0) got.add(count + (took.group(2) == null ? "" : " из " + took.group(2)) + " " + name);
                rest = rest.substring(took.end());
            }
            if (failed) {
                String why = CompanionDialogue.speakable(RAW_NOTE.matcher(rest).replaceAll(""));
                if (count == 0) { missed.add(name); whys.add(why); } else notes.add(why);
            } else MORE.matcher(rest).results().forEach(more -> notes.add(CompanionDialogue.speakable(more.group())));
        }
        String why = String.join(" ", whys);
        String told = got.isEmpty() ? "" : "Забрал " + String.join(", ", got) + ".";
        if (!missed.isEmpty()) told += " Не вышло: " + String.join(", ", missed)
                + (why.isEmpty() ? "." : " — " + Character.toLowerCase(why.charAt(0)) + why.substring(1));
        return (told + " " + String.join(" ", notes)).strip();
    }

    /** The item of a take's line: the raw one when the line says it stood in. */
    static String took(String line, String item) {
        return RAW_NOTE.matcher(line).find() ? item.replace("minecraft:", "minecraft:raw_").replace("_ingot", "") : item;
    }

    static final String NEXT_TAKE = "next_take";

    /**
     * «Возьми железо и уголь»: a take that failed does not call off the takes after it (ticket 276). Only when takes alone
     * are left: any other step may need what did not come.
     */
    static boolean nextTake(PlannedAction action, CompanionPlanRunner.Attempt attempt, java.util.List<PlannedAction> later) {
        return attempt.started() && attempt.result().status() == dev.aicompanion.entity.CompanionActionResult.Status.FAILED
                && "take_items".equals(action.type()) && !later.isEmpty()
                && later.stream().allMatch(step -> "take_items".equals(step.type()) && !step.item().equals(action.item()));
    }

    /** The report line of a step the plan goes on after: a failed take is named as a part that did not come out. */
    static String goneOn(PlannedAction action, String reason, String message) {
        if (!NEXT_TAKE.equals(reason)) return message;
        String name = action.item().contains(":") ? "«" + CompanionDialogue.itemName(action.item()) + "»: " : "";
        return CompanionDialogue.PARTIAL_PREFIX + name + message.replaceFirst("^Забрал 0 (?:из \\d+|предметов)\\. ", "");
    }
}
