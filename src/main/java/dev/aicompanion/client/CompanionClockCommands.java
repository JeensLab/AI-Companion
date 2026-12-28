package dev.aicompanion.client;

import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.entity.CompanionWorldClock;
import dev.aicompanion.entity.CompanionWorldClock.Topic;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The questions of the world's clock (CompanionWorldClock): «сколько до рассвета», «который час», «какая луна», «когда кончится
 * дождь», «будут ли фантомы». Only the whole message counts, so «жди до рассвета» and «сколько до рассвета и добудь дерево» are not.
 */
final class CompanionClockCommands {
    private static final String WAIT = "(?:(?:еще|там|уже|теперь|сейчас|нам|осталось|ждать|времени|минут)\\s+)*";
    private static final String UNTIL = "(?:сколько|долго(?:\\s+ли)?)\\s+" + WAIT + "до\\s+(?:наступления\\s+)?";
    private static final String LEFT = "(?:\\s+(?:еще\\s+)?осталось)?";
    private static final String WHEN = "(?:когда\\s+(?:(?:уже|же|там|будет|наступит|настанет)\\s+)*|скоро\\s+(?:(?:уже|ли|там|будет)\\s+)*"
            + "|через\\s+сколько\\s+(?:(?:минут|уже|там|будет)\\s+)*)";

    private static final Map<Topic, Pattern> QUESTIONS = Map.of(
            Topic.DAWN, whole(UNTIL + "(?:рассвета|восхода(?:\\s+солнца)?)" + LEFT + "|" + WHEN + "(?:рассвет|рассветет|взойдет\\s+солнце|солнце\\s+взойдет)"),
            Topic.MORNING, whole(UNTIL + "утра" + LEFT + "|" + WHEN + "утро"),
            Topic.SUNSET, whole(UNTIL + "заката(?:\\s+солнца)?" + LEFT + "|" + WHEN + "(?:закат|(?:сядет|зайдет)\\s+солнце|солнце\\s+(?:сядет|зайдет))"),
            Topic.NIGHT, whole(UNTIL + "(?:ночи|темноты)" + LEFT + "|" + WHEN + "(?:ночь|стемнеет|темно)"),
            Topic.TIME, whole("(?:который|какой)\\s+(?:(?:сейчас|щас)\\s+)?час|сколько\\s+(?:(?:сейчас|щас)\\s+)?врем(?:ени|я)(?:\\s+(?:сейчас|щас))?"
                    + "|сейчас\\s+(?:день|ночь)\\s+или\\s+(?:день|ночь)"),
            Topic.MOON, whole("(?:какая|что\\s+за)\\s+(?:(?:сегодня|сейчас)\\s+)?луна(?:\\s+(?:сегодня|сейчас))?"
                    + "|" + WHEN + "(?:следующее\\s+)?полнолуние|" + UNTIL + "(?:следующего\\s+)?полнолуния" + LEFT),
            Topic.RAIN, whole(UNTIL + "(?:конца\\s+)?дождя" + LEFT + "|" + WHEN + "(?:(?:пойдет|начнется)\\s+)?дождь"
                    + "|когда\\s+(?:(?:уже|же)\\s+)?(?:кончится|закончится|пройдет|перестанет)\\s+(?:этот\\s+)?дождь"
                    + "|когда\\s+(?:(?:уже|же)\\s+)?(?:этот\\s+)?дождь\\s+(?:кончится|закончится|пройдет|перестанет)"
                    + "|скоро\\s+(?:(?:ли|уже)\\s+)*(?:кончится|закончится|пройдет|перестанет)\\s+(?:этот\\s+)?дождь"
                    + "|сколько\\s+(?:еще\\s+)?будет\\s+(?:идти|лить)\\s+дождь"),
            Topic.SLEEP, whole("сколько\\s+(?:(?:дней|ночей|суток|времени)\\s+)?я\\s+(?:уже\\s+)?(?:не\\s+спал[а]?|без\\s+сна)(?:\\s+уже)?"
                    + "|(?:будут|прилетят)\\s+(?:ли\\s+)?(?:сегодня\\s+)?фантомы(?:\\s+сегодня(?:\\s+ночью)?)?|" + WHEN + "(?:(?:будут|прилетят|появятся)\\s+)?фантомы"));

    /** «Скоро ночь!», «Когда рассветёт.»: with these first words only the mark tells a remark or an answer from a question. */
    private static final Pattern MAY_BE_SAID = Pattern.compile("(?sU)(?:когда|скоро|какая|что\\s+за)\\b.*");

    private CompanionClockCommands() { }

    /** Whether the local answer is on in the settings; on where the client's settings are not loaded (a test server). */
    static boolean on() { return !OpenRouterConfig.SPEC.isLoaded() || OpenRouterConfig.CLOCK_ANSWERS.get(); }

    /** «companion world_clock <topic>», or null, also when switched off. {@code normalized} is in lower case with «ё» read as «е». */
    static String route(String normalized, String companionName, List<String> markers) {
        if (!on()) return null;
        String name = companionName == null || companionName.isBlank() ? ""
                : "|" + Pattern.quote(companionName.toLowerCase(Locale.ROOT).replace('ё', 'е').strip());
        String asked = normalized.strip()
                .replaceFirst("(?sU)^(?:(?:а|ну|эй|слушай|скажи|подскажи|мне|пожалуйста|не\\s+знаешь|не\\s+подскажешь" + name + ")[\\s,!:—-]+)+", "")
                .replaceFirst("(?sU)[\\s?.!…]+$", "")
                .replaceFirst("(?sU)(?:[\\s,]+(?:пожалуйста|плиз|не\\s+знаешь|не\\s+подскажешь" + name + "))+$", "");
        for (var question : QUESTIONS.entrySet()) {
            if (!question.getValue().matcher(asked).matches()) continue;
            // Asked through «скажи» or «не знаешь» it is a question whatever the mark.
            if (MAY_BE_SAID.matcher(asked).matches() && normalized.matches("(?sU)[^?]*[.!…]\\s*")
                    && !normalized.matches("(?sU).*\\b(?:скажи|подскажи|подскажешь|знаешь)\\b.*")) return null;
            // «Сколько до рассвета» with a marker he named «Рассвет» may be about the way there: the model's, as before.
            if (asked.contains(" до ") && markers.stream().anyMatch(marker -> names(marker, asked))) return null;
            return "companion " + CompanionWorldClock.ACTION + " " + question.getKey().name().toLowerCase(Locale.ROOT);
        }
        return null;
    }

    private static Pattern whole(String question) { return Pattern.compile("(?sU)(?:" + question + ")"); }

    /** True when the phrase ends with «до» and the marker's whole name in whatever case. */
    private static boolean names(String marker, String asked) {
        StringBuilder name = new StringBuilder();
        for (String word : marker.toLowerCase(Locale.ROOT).replace('ё', 'е').strip().split("\\s+")) {
            String stem = word.replaceFirst("(?<=.)[аеиоуыьэяюй]+$", "");
            name.append(name.isEmpty() ? "" : "\\s+").append(Pattern.quote(stem)).append("\\p{L}{0,3}");
        }
        return !marker.isBlank() && Pattern.compile("(?sU)\\bдо\\s+" + name + "\\b").matcher(asked).find();
    }
}
