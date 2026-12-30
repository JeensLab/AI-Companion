package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionMarkerNames;
import dev.aicompanion.entity.CompanionPost;

import java.util.List;
import java.util.regex.Pattern;

/**
 * The phrases of a post at a named place (CompanionPost) that {@link CompanionPlaceSpeech} does not take whole, and the plan
 * step of the order. «Охраняй дачу» itself is read there; here are «…, пока меня нет», the home with no marker, «отгони мобов
 * от дачи» and «хватит охранять». Anything said besides is the model's.
 */
public final class CompanionPostSpeech {
    private static final String LEAD = "(?:(?:ну|а|давай|пожалуйста|слушай)[\\s,]+)*", TAIL = "(?:[\\s,]+пожалуйста)?[\\s.!]*";
    private static final String GUARD = "(?:охраняй|охраняйте|посторожи|сторожи|сторожите|постереги|покарауль|карауль|защищай)";
    private static final Pattern WHILE_AWAY = Pattern.compile("(?U)[\\s,]+пока\\s+(?:меня\\s+(?:нет|не\\s+будет|нету)|я\\s+не\\s+(?:вернусь|приду))(?=" + TAIL + "$)");
    private static final Pattern HOME = Pattern.compile("(?U)^" + LEAD + GUARD + "\\s+(?:(?:наш|мой)\\s+)?(?:дом|домик)" + TAIL + "$");
    private static final Pattern SWEEP = Pattern.compile("(?U)^" + LEAD + "(?:отгони|прогони|разгони|отгоните|прогоните)\\s+(?:всех\\s+)?"
            + "(?:мобов|монстров|врагов|нечисть|тварей|зомби|скелетов)\\s+(?:от|у|возле|около)\\s+(?:(?:нашего|нашей|моего|моей)\\s+)?(.+?)" + TAIL + "$");
    private static final Pattern ENOUGH = Pattern.compile("(?U)^" + LEAD + "(?:хватит|перестань|прекрати|заканчивай|можешь\\s+не)\\s+(?:охранять|сторожить|караулить)" + TAIL + "$");
    private static final Pattern ASKED = Pattern.compile("(?U)^" + LEAD + "(?:" + GUARD + "|охраняешь|защищаешь|сторожишь)\\b.*\\?[\\s.!]*$");

    private CompanionPostSpeech() { }

    /** The command of the phrase, "" for one that is the model's whatever the place grammar makes of it, or null to read it as before. */
    static String route(String text, String companionName, List<String> markers, boolean enabled) {
        String said = CompanionPlaceSpeech.plain(text, companionName);
        if (ENOUGH.matcher(said).matches()) return "companion unguard";
        if (!enabled) return null;
        var sweep = SWEEP.matcher(said);
        boolean asked = text.strip().endsWith("?");
        if (sweep.matches()) {
            if (asked) return "";
            List<String> named = CompanionMarkerNames.named(markers, sweep.group(1), true);
            if (named.size() == 1 && CompanionLocalCommands.oneStep(CompanionMarkerNames.without(named.getFirst(), sweep.group(1))))
                return "companion place sweep " + named.getFirst();
            return sweep.group(1).matches("(?U)(?:дома|дому|домика)") ? "companion place sweep дом" : null;
        }
        if (asked && ASKED.matcher(said).matches() && !CompanionMarkerNames.named(markers, said, true).isEmpty()) return "";
        var away = WHILE_AWAY.matcher(said);
        boolean cut = away.find();
        String order = cut ? away.replaceFirst("") : said;
        if (asked) return null;
        var place = CompanionPlaceSpeech.parse(order, companionName, markers, true);
        if (place.kind() == CompanionPlaceSpeech.Kind.GUARD && cut && CompanionLocalCommands.oneStep(place.leftover()))
            return "companion place guard " + place.name();
        return HOME.matcher(order).matches() && CompanionMarkerNames.named(markers, "дом", false).isEmpty() ? "companion place guard дом" : null;
    }

    static PlannedAction step(String kind, String name) {
        return new PlannedAction("protect", 0, 1, ("sweep".equals(kind) ? CompanionPost.SWEEP : CompanionPost.GUARD) + name);
    }

    /** What he says on taking the order, {@code otherwise} for a guard of the player. */
    static String said(String item, String otherwise) {
        if (!CompanionPost.is(item)) return otherwise;
        String name = item.substring(item.indexOf(':') + 1);
        return item.startsWith(CompanionPost.SWEEP) ? "Ладно, прогоню мобов от метки «" + name + "» и вернусь." : "Ладно, посторожу метку «" + name + "».";
    }

    static String described(String item, String otherwise) {
        if (!CompanionPost.is(item)) return otherwise;
        String name = item.substring(item.indexOf(':') + 1);
        return (item.startsWith(CompanionPost.SWEEP) ? "отогнать мобов от метки «" : "сторожить метку «") + name + "»";
    }
}
