package dev.aicompanion.client;

import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.entity.CompanionMarkerNames;

import java.util.List;
import java.util.regex.Pattern;

/**
 * «Перенеси всё из этого сундука на дачу», «перенеси вещи из старого дома в новый»: one order to move what the chests of one
 * place hold into the chests of another. Only the whole phrase with two places he knows counts: a «не», a question, a number,
 * an unknown name or a second order leaves it to the model.
 */
public final class CompanionMoveCommands {
    static final String COMMAND = "companion move ";
    private static final Pattern PHRASE = Pattern.compile("(?:перенеси|перетащи|перевези|переложи) "
            + "(?<what>(?:все )?(?:вещи|ресурсы|ресы|добро|барахло|добычу|лут)|все) (?:из|с|со) (?<from>.+?) (?:(?<home>домой)|(?:в|во|на) (?<to>.+))");
    private static final Pattern THIS = Pattern.compile("(?<one>этого сундука)|этих сундуков");
    private static final Pattern MARKED = Pattern.compile("(?:сундук(?:а|ов) )?(?:у|возле|около) метки (.+)|сундук(?:а|ов) (?:на|у) метк[еи] (.+)");
    private static final Pattern ADJECTIVE = Pattern.compile("\\p{L}+(?:ый|ий|ой|ую|юю|ая|яя|ое|ее)");

    private CompanionMoveCommands() { }

    /** Whether the order is on in the settings; on where the client's settings are not loaded (a test server). */
    static boolean on() { return !OpenRouterConfig.SPEC.isLoaded() || OpenRouterConfig.MOVE_THINGS.get(); }

    /** The local command of the phrase, or null when it is none or the setting is off. {@code markers}: the names he knows. */
    public static String route(String text, String companionName, List<String> markers, boolean enabled) {
        if (!enabled) return null;
        String value = CompanionWorkCommands.plain(text, companionName).replaceAll("\\s+", " ")
                .replaceAll("(?U)-ка\\b|,? (?:пожалуйста|плиз)\\b,?", "").replaceFirst("^(?:(?:а|ну|давай|теперь),? )+", "")
                .replaceFirst("(?: (?:и|а потом|потом))? (?:возвращайся|вернись)(?: назад| обратно| ко мне)?$", "");
        var said = PHRASE.matcher(value);
        // Names are compared word by word, without punctuation: a comma or a question mark must be refused here.
        if (value.contains("?") || value.contains(",") || !said.matches()) return null;
        String source = said.group("from");
        var here = THIS.matcher(source);
        String from = here.matches() ? here.group("one") != null ? "here" : "these" : place(source, markers);
        String target = said.group("home") != null ? "дом" : said.group("to");
        // «Из старого дома в новый»: the noun is said once.
        String[] words = source.split(" ");
        if (ADJECTIVE.matcher(target).matches() && words.length == 2) target += " " + words[1];
        String to = place(target, markers);
        if (from == null || to == null || from.equals(to)) return null;
        String what = said.group("what");
        return COMMAND + (what.equals("все") || what.startsWith("все ") ? "all " : "resources ") + from + "|" + to;
    }

    /** «home», the marker's own name, or null for a place he does not know. */
    private static String place(String said, List<String> markers) {
        var marked = MARKED.matcher(said);
        if (marked.matches()) said = marked.group(1) != null ? marked.group(1) : marked.group(2);
        int words = CompanionMarkerNames.tokens(said).size();
        for (String marker : markers)
            if (CompanionMarkerNames.tokens(marker).size() == words && CompanionMarkerNames.matches(marker, said))
                return words == 1 && CompanionMarkerNames.isHome(marker) ? "home" : marker;
        return words == 1 && CompanionMarkerNames.isHome(said) ? "home" : null;
    }

    /** The move, then back to the player. */
    static List<PlannedAction> plan(String command) {
        String[] parts = command.substring(COMMAND.length()).split(" ", 2);
        return List.of(new PlannedAction("store_items", 0, 1, parts[0], "auto", "move:" + parts[1]), new PlannedAction("come", 0, 1));
    }

    /** The step put aside by «стоп», marked so «продолжай» keeps the chest «этот» meant then; other steps as they are. */
    static PlannedAction kept(PlannedAction step) {
        if (!moves(step) || step.location().split("\\|").length > 2) return step;
        return new PlannedAction(step.type(), step.seconds(), step.count(), step.item(), step.slot(), step.location() + "|resumed",
                step.interrupted(), step.continuation());
    }

    static boolean moves(PlannedAction step) { return "store_items".equals(step.type()) && step.location().startsWith("move:"); }
}
