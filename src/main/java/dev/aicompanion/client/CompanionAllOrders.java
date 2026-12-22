package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionOre;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.regex.Pattern;

/**
 * «Выкопай всю руду», «добудь всё железо, что видишь», «набери всю воду» (ticket 52): the ore step takes no number and the water every
 * empty bucket (PlannedAction.ALL_CARRIED). Only «всю», «всё», «весь» said of the ore itself count: «сколько сможешь» and «много» stay
 * one order's worth, a number said wins, and «всё» of something else («переплавь всё железо», «ну всё») takes nothing.
 */
final class CompanionAllOrders {
    private static final String ALL = "(?:всю|все|весь)";
    private static final String ANY_ORE = "(?:уг|желез|мед|лазурит|золот|редстоун|алмаз|изумруд|кварц)";
    /** «Руду» of no kind: every ore step of the plan; «руду железа» is the iron's. */
    private static final String GENERIC = "руд(?:а|у|ы|е|ой)?(?!\\s+" + ANY_ORE + ")";
    private static final String FILLER = "(?:эту|эти|это|этот|ту|те|доступн\\p{L}*|видим\\p{L}*|ближайш\\p{L}*|остальн\\p{L}*|оставш\\p{L}*|наш\\p{L}*|тут|здесь|там|руду|руды)";
    private static final String MINE = "(?:добуд|дабуд|добыв|добыт|накоп|выкоп|выкап|копай|копни|покоп|наковыр|наколи|выруб|долби|собер|набер)";
    private static final String AROUND = "(?:тут|здесь|рядом|поблизости)";
    /** A sentence, or the part of one where another work begins: «всё» there is not the ore's. */
    private static final Pattern PARTS = Pattern.compile("(?U)[.!?;]|\\bпотом\\b|\\bзатем\\b|(?=\\b(?:переплав|расплав|пережг|сплав|пожар|отдай|дай|сложи|положи|убери|сделай|скрафти|принеси|выброс|выкин))");
    private static final Pattern MINING = Pattern.compile("(?sU).*\\b" + MINE + ".*");
    private static final Pattern NEGATED = Pattern.compile("(?sU).*\\b(?:не|почему|зачем|сколько\\s+у\\s+тебя)\\b.*");
    /** «Накопай всё, что видишь»; «там руда, выкопай всё». */
    private static final Pattern EVERYTHING = Pattern.compile("(?U)\\bвсе,?\\s+что\\s+(?:" + AROUND + "\\s+)?(?:ты\\s+)?(?:" + AROUND + "\\s+)?(?:видишь|увидишь|найдешь|видно)\\b"
            + "|\\b" + MINE + "\\p{L}*\\s+(?:все|всю)(?:\\s+" + AROUND + ")?(?:\\s+и)?\\s*,?\\s*$");
    private static final Pattern WATER = Pattern.compile("(?sU).*\\b(?:набер|набир|начерпа|зачерпн|налей)\\p{L}*\\b.*\\b(?:всю\\s+воду|воду\\s+всю)\\b.*");

    private CompanionAllOrders() { }

    /** The model's plan by the player's words ({@code text} in lower case, ё as е): its ore steps and its water made orders for all. */
    static CompanionReply apply(String text, CompanionReply decoded) {
        if (NEGATED.matcher(text).matches()) return decoded;
        boolean water = WATER.matcher(text).matches();
        var taken = EnumSet.noneOf(CompanionOre.Kind.class);
        List<PlannedAction> result = new ArrayList<>();
        for (PlannedAction step : decoded.actions()) {
            var kind = step.type().equals("mine_ore") ? CompanionOre.Kind.of(step.item()) : null;
            if (kind != null && allOf(text, kind)) {
                // The pieces of a long order of one kind are one order for all of it.
                if (taken.add(kind)) result.add(new PlannedAction(step.type(), step.seconds(), PlannedAction.ALL_CARRIED, step.item(), step.slot(), step.location()));
            } else if (water && step.type().equals("obtain_item") && step.item().equals("minecraft:water_bucket")) {
                result.add(new PlannedAction("fill_bucket", 0, PlannedAction.ALL_CARRIED, step.item()));
            } else result.add(step);
        }
        return result.equals(decoded.actions()) ? decoded : new CompanionReply(decoded.text(), List.copyOf(result), decoded.repeat());
    }

    /** Whether {@code text} (lower case, ё as е) asks to dig all of this ore. */
    static boolean allOf(String text, CompanionOre.Kind kind) {
        String value = text.replaceAll("(?U),?\\s*\\bпожалуйста\\b", "");
        var count = CompanionNumbers.parse(value).count();
        if (count > 0 || count == CompanionNumbers.UNCLEAR || NEGATED.matcher(value).matches()) return false;
        String ore = "(?:" + noun(kind) + "|" + GENERIC + ")";
        Pattern said = Pattern.compile("(?U)\\b" + ALL + "\\s+(?:" + FILLER + "\\s+){0,2}" + ore + "\\b"
                // «Железо всё»: at the end of its part only, not «железа все равно».
                + "|\\b" + ore + "(?:\\s+руд\\p{L}*)?\\s+" + ALL + "(?=\\s*(?:$|,|(?:что|тут|здесь|рядом|поблизости)\\b))");
        for (String part : PARTS.split(value))
            if (MINING.matcher(part).matches() && (said.matcher(part).find() || EVERYTHING.matcher(part).find())) return true;
        return false;
    }

    private static String noun(CompanionOre.Kind kind) {
        return switch (kind) {
            case COAL -> "(?:уголь|угля|угольк\\p{L}*|угольн\\p{L}*)";
            case IRON -> "желез\\p{L}*";
            case COPPER -> "(?:медь|меди|медью|медн\\p{L}*)";
            case LAPIS -> "лазурит\\p{L}*";
            case GOLD -> "золот\\p{L}*";
            case REDSTONE -> "редстоун\\p{L}*";
            case DIAMOND -> "алмаз\\p{L}*";
            case EMERALD -> "изумруд\\p{L}*";
            case QUARTZ -> "кварц\\p{L}*";
        };
    }
}
