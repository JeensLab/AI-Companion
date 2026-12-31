package dev.aicompanion;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Whether a line of the normal Minecraft chat addresses the companion by his name (idea KRPEW, #105).
 * <p>
 * Pure and testable without a client: the name is matched as a whole word, case-insensitively, with punctuation
 * allowed around it, and — for a name that ends in a consonant — in its Russian case forms («Олега», «Олегу»,
 * «Олегом», «Олеге»). A name inside another word («Олегович») is not an address. The «Слушать обычный чат» switch is a
 * separate flag: with it off nothing is forwarded whatever the text says.
 */
public final class CompanionChatAddress {
    /** A name is a whole word: no letter or digit right before or after it. */
    private static final String BEFORE = "(?<![\\p{L}\\p{Nd}])";
    private static final String AFTER = "(?![\\p{L}\\p{Nd}])";
    /** The Russian case forms of a name ending in «й»: «Андрей» — «Андрея», «Андрею», «Андреем», «Андрее». */
    private static final String Y_ENDINGS = "й|я|ю|ем|е";
    /** The Russian case forms of a name ending in «а»/«я»: «Гриша» — «Гриши», «Грише», «Гришей». */
    private static final String A_ENDINGS = "а|я|е|у|ю|ой|ей|и";
    /** The Russian case endings of a name ending in a consonant: «Олег» — «Олега», «Олегу», «Олегом», «Олеге». */
    private static final String CONSONANT_ENDINGS = "а|я|у|ю|ом|ем|е|и";

    private CompanionChatAddress() { }

    /** Whether {@code message} contains {@code name} as a whole word, in any case and with punctuation around it. */
    public static boolean addresses(String message, String name) {
        if (message == null || name == null) return false;
        String who = normalize(name).strip();
        if (who.isEmpty()) return false;
        return Pattern.compile(BEFORE + forms(who) + AFTER).matcher(normalize(message)).find();
    }

    /** {@code message} without {@code name}, in any of its forms, where it opens the phrase; lower case, ё as е. */
    public static String withoutLeadingName(String message, String name) {
        String who = normalize(name).strip();
        String text = normalize(message);
        return who.isEmpty() ? text : text.replaceFirst("^\\s*" + forms(who) + AFTER + "[\\s,!.—–-]*", "");
    }

    /** Whether the listener forwards this line: the switch must be on and the line must address him. */
    public static boolean shouldForward(String message, String name, boolean listen) {
        return listen && addresses(message, name);
    }

    /**
     * The words the player typed, not the line the client shows: the chat event carries the signed content
     * («Олег, принеси воды») and the message decorated by the chat type («&lt;Player123&gt; Олег, принеси воды»).
     * The signed content is the player's own text and is used whenever it is there; the decorated line is only the
     * fallback, with its leading «&lt;name&gt; » cut off, so a work order at the start is still read as one and does
     * not go to the model. Cutting the prefix also keeps a nickname that holds the companion's name («&lt;Олег&gt;
     * привет») from being an address of its own.
     */
    public static String ownWords(String signedContent, String decorated, String senderName) {
        if (signedContent != null && !signedContent.isBlank()) return signedContent;
        if (decorated == null) return "";
        String text = decorated.strip();
        String prefix = senderName == null ? "" : "<" + senderName.strip() + ">";
        if (prefix.length() > 2 && text.regionMatches(true, 0, prefix, 0, prefix.length())) {
            return text.substring(prefix.length()).strip();
        }
        // The shown name may be a team's or a server's: cut any leading «<word>» of the chat decoration.
        return text.replaceFirst("^<[^<>\\s]{1,32}>\\s?", "").strip();
    }

    /**
     * The name and the case forms a Russian speaker would use: the plain name always, and the endings of its
     * declension when the name ends in a consonant, in «а»/«я» (the final vowel is replaced) or in «й» («Андрей» —
     * «Андрея»). Any other ending is the plain name only, so a one-letter name is never a bare vowel.
     */
    private static String forms(String name) {
        if (name.length() == 1) return Pattern.quote(name);
        char last = name.charAt(name.length() - 1);
        String stem = name.substring(0, name.length() - 1);
        if (last == 'й') return Pattern.quote(stem) + "(?:" + Y_ENDINGS + ")";
        if (last == 'а' || last == 'я') return Pattern.quote(stem) + "(?:" + A_ENDINGS + ")";
        if (Character.isLetter(last) && !isVowel(last)) return Pattern.quote(name) + "(?:" + CONSONANT_ENDINGS + ")?";
        return Pattern.quote(name);
    }

    private static String normalize(String text) {
        return text.toLowerCase(Locale.ROOT).replace('ё', 'е');
    }

    private static boolean isVowel(char letter) {
        return "аеиоуыэюяё".indexOf(Character.toLowerCase(letter)) >= 0;
    }
}
