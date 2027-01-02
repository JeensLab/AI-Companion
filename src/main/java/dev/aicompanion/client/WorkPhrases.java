package dev.aicompanion.client;

import java.util.Locale;
import java.util.regex.Pattern;

/** One work phrase, normalized once for every recognizer of the chain. */
final class WorkPhrases {
    final String text;
    final String name;
    final String value;
    /** The phrase with a greeting or «говорю» taken off, for the pets and the horse. */
    final String petRequest;
    /** The phrase without the urging «давай» in front, for the building orders. */
    final String order;
    final CompanionNumbers.Said said;
    final String bare;
    /** The phrase with only «пожалуйста» taken out, for the sowing. */
    final String planting;

    WorkPhrases(String text, String name) {
        this.text = text;
        this.name = name;
        value = plain(text, name);
        petRequest = plain(value.replaceFirst("^(?:привет|здорово|здравствуй)[,.! ]+", "")
                .replaceFirst("^(?:(?:я )?говорю|в смысле)[:, ]+", "").replaceAll("[«»\"]", ""), name)
                .replaceAll("[?!]+$", "").replaceAll(", *", " ").strip();
        order = value.replaceFirst("^(?:давай[\\s,]+)+", "");
        said = CompanionNumbers.parse(value);
        bare = said.rest().replace("-ка", "ка");
        planting = plain(text.replaceAll("(?iu)[,\\s]*пожалуйста[,\\s]*", " "), name);
    }

    /** Whether the numbers said forbid the orders below the building phrases. */
    boolean numbersUnderstood() {
        return said.count() != CompanionNumbers.UNCLEAR
                && !(said.count() == 0 && !said.rest().equals(value.replaceAll("\\s+", " ")));
    }

    /** Lower case, ё as е, without his name in front and the full stop or «!» at the end. */
    static String plain(String text, String name) {
        String value = text.toLowerCase(Locale.ROOT).replace('ё', 'е').replace('\u00A0', ' ').trim();
        String address = name == null ? "" : name.toLowerCase(Locale.ROOT).replace('ё', 'е').trim();
        if (!address.isEmpty()) value = value.replaceFirst("^" + Pattern.quote(address) + "[,.! ]+", "");
        value = value.replaceAll("[.!]+$", "").trim();
        // «Ну построй дом», «построй дом, Олег», «построй дом, пожалуйста»: the filler and the address are no part of the order.
        // «А» is left alone: it may open a phrase of its own («а теперь порыбачим»), not only the order.
        value = value.replaceFirst("^(?:(?:ну|пожалуйста|слушай|эй)[\\s,]+)*", "");
        if (!address.isEmpty()) value = value.replaceAll("(?sU)[\\s,]+" + Pattern.quote(address) + "[\\s,]*$", "");
        value = value.replaceAll("(?sU)[\\s,]+(?:пожалуйста|плиз)[\\s,]*$", "");
        return value.trim();
    }

    /** The number said, «all» when none; -1 for one the order cannot carry (a «0» is no order of one, over a stack goes to the model). */
    static int number(String said) {
        if (said == null) return PlannedAction.ALL_CARRIED;
        int count = Integer.parseInt(said);
        return count < 1 || count > 64 ? -1 : count;
    }

    /** A missing amount takes the default; «сколько сможешь» and «больше» take theirs; a said number stays. */
    static int amount(int said, int none, int asMany, int more) {
        return said > 0 ? said : said == CompanionNumbers.AS_MANY ? asMany : said == CompanionNumbers.MORE ? more : none;
    }

    /** The id of the word's stem in the table, or null. */
    static String word(String[][] table, String word) {
        for (String[] entry : table) if (word.startsWith(entry[0])) return entry[1];
        return null;
    }
}
