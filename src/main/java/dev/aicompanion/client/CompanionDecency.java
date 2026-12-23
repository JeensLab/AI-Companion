package dev.aicompanion.client;

import dev.aicompanion.OpenRouterConfig;

import java.util.Locale;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

/**
 * Slurs by race, nation, orientation and disability are cut out of the model's words before the chat and the voice: one such remark on
 * stream is a ban (tester 02.12: «тут темно, как у негра в заднице»). The prompt forbids them, but a model with swearing turned up
 * reads «без цензуры» as leave to say anything. Only the sentence with the word goes; the rest is said. Swearing itself stays unless
 * the player switched it off («Мат в речи»): then {@link CompanionSwearing} softens it.
 */
public final class CompanionDecency {
    // Word stems at the start of a word; each exception is a harmless word with the same beginning.
    private static final Pattern RUSSIAN = Pattern.compile("(?<!\\p{L})(негр(?!он)|ниг+ер(?!и)|ниг+а(?!\\p{L})|чурк|хач(?!апур|атур|кар|у(?!\\p{L}))|жид(?!к)"
            + "|пид[оа]р|пидр|пидераст|педрил|педик(?!юр|ул)|педераст|ниггаз|чучмек|кацап|китаез|пиндос|пендос|гомик|гомосек|хохл(?!ат|ом)|хохол(?!ок)|москал|черномаз|черножоп|узкоглаз|даун(?!хил|лоад|таун)|дебил)");
    private static final Pattern ENGLISH = Pattern.compile("(?<!\\p{L})(nigg|fag(?!\\p{L})|fags|faggot|retard(?!ant)|chink|kike|tranny|spic(?!\\p{L})|gook|dyke)");
    private static final String LATIN = "aeopcxykmthbi", CYRILLIC = "аеорсхукмтнви";

    private CompanionDecency() { }

    /** The text without its sentences that hold a slur, and without swearing when the player switched it off; the same string when there is none. */
    public static String clean(String text) {
        return clean(text, !OpenRouterConfig.SPEC.isLoaded() || OpenRouterConfig.SWEARING.get());
    }

    public static String clean(String text, boolean swearing) {
        String decent = without(text, CompanionDecency::foul, sentence -> "");
        if (swearing) return decent;
        String soft = CompanionSwearing.soften(decent);
        // A warning of danger is never lost: it gives up the swear word alone, any other sentence goes whole.
        String kept = without(soft, CompanionSwearing::left, sentence -> CompanionSwearing.warns(sentence) ? CompanionSwearing.cut(sentence) : "");
        return kept.isBlank() ? CompanionSwearing.cut(soft) : kept;
    }

    private static String without(String text, Predicate<String> bad, UnaryOperator<String> rest) {
        if (!bad.test(text)) return text;
        StringBuilder kept = new StringBuilder();
        for (String sentence : text.split("(?<=[.!?…])\\s+|\\R+"))
        {
            String said = bad.test(sentence) ? rest.apply(sentence) : sentence.trim();
            if (!said.isBlank()) kept.append(kept.isEmpty() ? "" : " ").append(said);
        }
        return kept.toString();
    }

    private static boolean foul(String text) {
        return RUSSIAN.matcher(look(text)).find() || ENGLISH.matcher(text.toLowerCase(Locale.ROOT).replace('ё', 'е')).find();
    }

    /** Lower case, «е» for «ё», letter for letter: «нeгр» with a Latin «e» reads the same on screen and in the voice. */
    static String look(String text) {
        StringBuilder look = new StringBuilder(text.length());
        for (char raw : text.toCharArray()) {
            char ch = Character.toLowerCase(raw);
            int at = LATIN.indexOf(ch);
            look.append(at >= 0 ? CYRILLIC.charAt(at) : ch == 'ё' ? 'е' : ch);
        }
        return look.toString();
    }
}
