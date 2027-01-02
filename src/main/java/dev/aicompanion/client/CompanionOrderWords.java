package dev.aicompanion.client;

import java.util.regex.Pattern;

/** The words and numbers shared by the order parsers: «всё», a noun phrase, a word and digits. */
final class CompanionOrderWords {
    /** «Всё», «всю», «весь» as an order's every one of a thing. */
    static final Pattern EVERY = Pattern.compile("(?U)\\b(?:все|всю|весь)\\b");
    /** A noun phrase of one or two words («блок тыквы», «золотой блок»). */
    static final Pattern NOUN = Pattern.compile("(?U)\\p{L}+(?:[ -]\\p{L}+)*");
    /** A number or a word of the tokenized phrase. */
    static final Pattern WORD = Pattern.compile("(?U)\\d+|\\p{L}+");
    /** A run of digits. */
    static final Pattern DIGITS = Pattern.compile("\\d+");

    private CompanionOrderWords() { }
}
