package dev.aicompanion.client;

import java.util.List;
import java.util.regex.Pattern;

/** The first supported outcome. Order of recipients and request words is deliberately free. */
public final class CompanionGoalCommands {
    private static final List<Pattern> PAIR = List.of(
            Pattern.compile("(?U)\\b(?:сделай|скрафти|создай|изготовь|нужны)\\b"),
            Pattern.compile("(?U)\\b(?:(?:(?:две|2) )?(?:каменн(?:ые|ых) кирки|кирки из камня)"
                    + "|(?:пару|парочку) (?:каменных кирок|кирок из камня)|по (?:одной )?(?:каменной кирке|кирке из камня))\\b"),
            Pattern.compile("(?U)\\b(?:нам(?: обоим| двоим| с тобой)?|(?:для )?нас(?: обоих| двоих| с тобой)?"
                    + "|(?:себе|тебе) и мне|мне и (?:себе|тебе)|(?:для )?(?:(?:себя|тебя) и меня|меня и (?:себя|тебя)))\\b"));

    private CompanionGoalCommands() { }

    public static boolean pickaxesForTwo(String text, String name) {
        if (!text.contains("кирк") && !text.contains("кирок")) return false;
        String order = CompanionWorkCommands.plain(text, name).replaceAll("(?U)\\bпожалуйста\\b", " ").replaceAll("(?U)[\\s,]+", " ").strip()
                .replaceFirst(" и (?:отдай|дай|передай) мне (?:мою|одну)$", "");
        // Only the pair and its own handover fit this goal. Leave the whole order to the planner if anything else remains.
        for (Pattern part : PAIR) {
            var match = part.matcher(order);
            if (!match.find()) return false;
            order = match.replaceFirst("").strip();
        }
        return order.isEmpty();
    }
}
