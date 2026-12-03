package dev.aicompanion.client;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Slurs by race, nation, orientation and disability are cut out of the model's words before the chat and the voice: one such remark on
 * stream is a ban (tester 02.12: «тут темно, как у негра в заднице»). The prompt forbids them, but a model with swearing turned up
 * reads «без цензуры» as leave to say anything. Swearing itself stays. Only the sentence with the word goes; the rest is said.
 */
public final class CompanionDecency {
    // Word stems at the start of a word; each exception is a harmless word with the same beginning.
    private static final Pattern RUSSIAN = Pattern.compile("(?<!\\p{L})(негр(?!он)|ниг+ер(?!и)|ниг+а(?!\\p{L})|чурк|хач(?!апур|атур|кар|у(?!\\p{L}))|жид(?!к)"
            + "|пид[оа]р|пидр|пидераст|педрил|педик(?!юр|ул)|педераст|ниггаз|чучмек|кацап|китаез|пиндос|пендос|гомик|гомосек|хохл(?!ат|ом)|хохол(?!ок)|москал|черномаз|черножоп|узкоглаз|даун(?!хил|лоад|таун)|дебил)");
    private static final Pattern ENGLISH = Pattern.compile("(?<!\\p{L})(nigg|fag(?!\\p{L})|fags|faggot|retard(?!ant)|chink|kike|tranny|spic(?!\\p{L})|gook|dyke)");
    private static final String LATIN = "aeopcxykmthbi", CYRILLIC = "аеорсхукмтнви";

    private CompanionDecency() { }

    /** The text without its sentences that hold a slur; the same string when there is none. */
    public static String clean(String text) {
        if (!foul(text)) return text;
        StringBuilder kept = new StringBuilder();
        for (String sentence : text.split("(?<=[.!?…])\\s+|\\R+"))
            if (!sentence.isBlank() && !foul(sentence)) kept.append(kept.isEmpty() ? "" : " ").append(sentence.trim());
        return kept.toString();
    }

    private static boolean foul(String text) {
        String lower = text.toLowerCase(Locale.ROOT).replace('ё', 'е');
        StringBuilder look = new StringBuilder(lower.length());
        // «нeгр» with a Latin «e» reads the same on screen and in the voice.
        for (char ch : lower.toCharArray()) { int at = LATIN.indexOf(ch); look.append(at < 0 ? ch : CYRILLIC.charAt(at)); }
        return RUSSIAN.matcher(look).find() || ENGLISH.matcher(lower).find();
    }
}
