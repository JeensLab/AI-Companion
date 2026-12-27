package dev.aicompanion.client;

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
    private static final String WAIT = "(?:(?:еще|там|уже|теперь|сейчас|нам|осталось|ждать|времени)\\s+)*";
    private static final String UNTIL = "(?:сколько|долго)\\s+" + WAIT + "до\\s+(?:наступления\\s+)?";
    private static final String LEFT = "(?:\\s+(?:еще\\s+)?осталось)?";
    private static final String WHEN = "(?:когда\\s+(?:(?:уже|же|там|будет|наступит|настанет)\\s+)*|скоро\\s+(?:(?:уже|ли|там|будет)\\s+)*)";

    private static final Map<Topic, Pattern> QUESTIONS = Map.of(
            Topic.DAWN, whole(UNTIL + "(?:рассвета|восхода(?:\\s+солнца)?)" + LEFT + "|" + WHEN + "(?:рассвет|рассветет|взойдет\\s+солнце)"),
            Topic.MORNING, whole(UNTIL + "утра" + LEFT + "|" + WHEN + "утро"),
            Topic.SUNSET, whole(UNTIL + "заката(?:\\s+солнца)?" + LEFT + "|" + WHEN + "(?:закат|(?:сядет|зайдет)\\s+солнце)"),
            Topic.NIGHT, whole(UNTIL + "(?:ночи|темноты)" + LEFT + "|" + WHEN + "(?:ночь|стемнеет|темно)"),
            Topic.TIME, whole("(?:который|какой)\\s+(?:(?:сейчас|щас)\\s+)?час|сколько\\s+(?:(?:сейчас|щас)\\s+)?времени(?:\\s+(?:сейчас|щас))?"
                    + "|сейчас\\s+(?:день|ночь)\\s+или\\s+(?:день|ночь)"),
            Topic.MOON, whole("(?:какая|что\\s+за)\\s+(?:(?:сегодня|сейчас)\\s+)?луна(?:\\s+(?:сегодня|сейчас))?"
                    + "|" + WHEN + "(?:следующее\\s+)?полнолуние|" + UNTIL + "(?:следующего\\s+)?полнолуния" + LEFT),
            Topic.RAIN, whole(UNTIL + "(?:конца\\s+)?дождя" + LEFT + "|" + WHEN + "(?:(?:пойдет|начнется)\\s+)?дождь"
                    + "|когда\\s+(?:(?:уже|же)\\s+)?(?:кончится|закончится|пройдет|перестанет)\\s+(?:этот\\s+)?дождь"
                    + "|когда\\s+(?:(?:уже|же)\\s+)?(?:этот\\s+)?дождь\\s+(?:кончится|закончится|пройдет|перестанет)"
                    + "|сколько\\s+(?:еще\\s+)?будет\\s+(?:идти|лить)\\s+дождь"),
            Topic.SLEEP, whole("сколько\\s+(?:(?:дней|ночей|суток|времени)\\s+)?я\\s+(?:уже\\s+)?(?:не\\s+спал[а]?|без\\s+сна)(?:\\s+уже)?"
                    + "|(?:будут|прилетят)\\s+(?:ли\\s+)?фантомы|" + WHEN + "(?:(?:будут|прилетят|появятся)\\s+)?фантомы"));

    private CompanionClockCommands() { }

    /** «companion world_clock <topic>», or null. {@code normalized} is in lower case with «ё» read as «е». */
    static String route(String normalized, String companionName, List<String> markers) {
        String name = companionName == null || companionName.isBlank() ? ""
                : "|" + Pattern.quote(companionName.toLowerCase(Locale.ROOT).replace('ё', 'е').strip());
        String asked = normalized.strip()
                .replaceFirst("(?sU)^(?:(?:а|ну|эй|слушай|скажи|подскажи|мне|пожалуйста" + name + ")[\\s,!:—-]+)+", "")
                .replaceFirst("(?sU)[\\s?.!…]+$", "")
                .replaceFirst("(?sU)(?:[\\s,]+(?:пожалуйста|плиз|не\\s+знаешь|не\\s+подскажешь" + name + "))+$", "");
        for (var question : QUESTIONS.entrySet()) {
            if (!question.getValue().matcher(asked).matches()) continue;
            // «Сколько до рассвета» with a marker he named «Рассвет» may be about the way there: the model's, as before.
            if (asked.contains(" до ") && markers.stream().anyMatch(marker -> names(marker, asked))) return null;
            return "companion " + CompanionWorldClock.ACTION + " " + question.getKey().name().toLowerCase(Locale.ROOT);
        }
        return null;
    }

    private static Pattern whole(String question) { return Pattern.compile("(?sU)(?:" + question + ")"); }

    /** True when the phrase ends with «до» and the marker's whole name in whatever case. */
    private static boolean names(String marker, String asked) {
        String stem = marker.toLowerCase(Locale.ROOT).replace('ё', 'е').strip().replaceFirst("[аеиоуыьяюй]$", "");
        return !stem.isEmpty() && Pattern.compile("(?sU)\\bдо\\s+" + Pattern.quote(stem) + "\\p{L}{0,2}\\b").matcher(asked).find();
    }
}
