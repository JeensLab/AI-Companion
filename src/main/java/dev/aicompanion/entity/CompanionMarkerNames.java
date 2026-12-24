package dev.aicompanion.entity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The names of the player's map markers: what a name may be, and whether a spoken phrase names a marker.
 * <p>
 * A name is the player's own word («дача», «колодец», «железный рудник», «дом2»), never a coordinate. Recognition is
 * generic: a phrase word is compared with a name word by its stem, so Russian case forms and the fleeting vowel of
 * «колодец/колодцу» meet, without a list of known place words.
 */
public final class CompanionMarkerNames {
    public static final int MAX = 24;
    private static final Pattern COORDINATES = Pattern.compile("-?\\d+\\s*[,;]\\s*-?\\d+.*");
    private static final Pattern SPLIT = Pattern.compile("[^\\p{L}\\p{N}]+");
    /** One word of a phrase, with the span it takes there: the same words {@link #SPLIT} cuts. */
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+");
    /** Longest first: an ending is taken once, and only while the stem stays at least three letters. */
    private static final List<String> ENDINGS = List.of("ыми", "ими", "ого", "его", "ому", "ему", "ами", "ями", "ах", "ях",
            "ов", "ев", "ей", "ой", "ый", "ий", "ом", "ем", "ою", "ею", "ам", "ям", "ая", "яя", "ую", "юю", "ое", "ее", "ые", "ие",
            "ых", "их", "ым", "им", "а", "я", "о", "е", "у", "ю", "ы", "и", "й", "ь");
    private static final String VOWELS = "аеёиоуыэюя";
    /** What stands between «это место» and its name: «тут», «здесь будет», «под названием». */
    private static final Pattern LEAD = Pattern.compile("(?iU)^(?:(?:это|вот|тут|здесь|там|теперь|есть(?!\\s+ли\\b)|будет|находится|называется|назови"
            + "|(?:под|с)\\s+(?:названием|именем))\\b[\\s,:;—–-]*)+");
    /** How the genitive of a word is spelled when its plural is spelled the same: «шахта» and «шахты», «дача» and «дачи», «остров» and «острова». */
    private static final Set<String> GENITIVES = Set.of(">а", "а>ы", "а>и", "я>и", "о>а", "е>а", "е>я", "ь>и", "ь>я");
    /** «Наш дом» and «моя шахта» are the places «дом» and «шахта»: so they are asked for later. */
    private static final Pattern OURS = Pattern.compile("(?iU)^(?:наш(?:а|е|и|у|его|ей|ему|им|их|ем|ими)?|мо(?:й|я|е|ё|и|ю|его|ей|ему|им|их|ем|ём|ими))\\b[\\s,:;—–-]*");

    private CompanionMarkerNames() { }

    /** Trimmed, without wrapping quotes, doubled spaces and trailing punctuation; a name keeps its digits («дом2»). */
    public static String clean(String raw) {
        if (raw == null) return "";
        String value = raw.strip().replaceAll("^[\"'«»„“”]+|[\"'«»„“”]+$", "").replaceAll("\\s+", " ").strip();
        return value.replaceAll("[.,;:!?]+$", "").strip();
    }

    /** The name in what was said about a place: «здесь спавнер», «под названием дача» and «это наш дом» name «спавнер», «дача» and «дом». */
    public static String nameIn(String raw) {
        return clean(OURS.matcher(LEAD.matcher(raw == null ? "" : raw.strip()).replaceFirst("")).replaceFirst(""));
    }

    /** 1..24 characters and not a coordinate triple. */
    public static boolean valid(String name) {
        return refusal(name).isEmpty();
    }

    /**
     * The honest line for a name that is not a marker name, or "" when it is one: empty, longer than {@link #MAX} or a
     * coordinate triple. One source for speech, the store, the codec and the screen, so a name one of them accepts is a
     * name all of them accept.
     */
    public static String refusal(String name) {
        String clean = clean(name);
        if (clean.isEmpty()) return "Название метки не может быть пустым.";
        if (clean.length() > MAX)
            return "Название метки — до " + MAX + " символов: «" + clean + "» длиннее на " + (clean.length() - MAX) + ".";
        if (COORDINATES.matcher(clean).matches()) return "«" + clean + "» — это координаты, а не название.";
        return "";
    }

    /** True when the spoken phrase (a marker name in any case form) means this marker. */
    public static boolean matches(String markerName, String said) {
        return span(markerName, said) != null;
    }

    /** «дом» and «домик» in any case form («дому», «домику»): the home he knows, which needs no marker of its own. */
    public static boolean isHome(String said) {
        for (String word : tokens(said)) {
            if (matches("дом", word) || matches("домик", word)) return true;
        }
        return false;
    }

    /**
     * The words of the phrase the name takes («дача» in «иди к даче, потом домой»), as the index of its first and last
     * word, or null when it fits none of them: the same window {@link #matches} finds.
     */
    public static int[] span(String markerName, String said) {
        return span(markerName, List.of(), said);
    }

    /** The same among all the names he knows: words that a longer name or the exact one takes are not this name's ({@link #named}). */
    public static int[] span(String markerName, List<String> names, String said) {
        return span(tokens(markerName), names.stream().map(CompanionMarkerNames::tokens).toList(), tokens(said), false);
    }

    /**
     * Which of the names the phrase means. The longer name wins: the words «старой шахте» are «старая шахта» and no «шахта» as
     * well, while «к старой шахте, потом к шахте» names both. So does the name said word for word: «на острова» is «острова»,
     * not «остров». Two names that fit the same words equally well («колодец» and «колодцы» for «к колодцу») stay two.
     */
    public static List<String> named(List<String> names, String said) {
        return named(names, said, false);
    }

    /**
     * The same for a phrase that asks in the genitive («до шахты», «метку шахты»): there «шахты» is «шахта» as much as «шахты», so
     * being one of them word for word decides nothing and both are named. «До колодца» and «метку колодцы» leave no such doubt.
     */
    public static List<String> named(List<String> names, String said, boolean genitive) {
        List<List<String>> known = names.stream().map(CompanionMarkerNames::tokens).toList();
        List<String> words = tokens(said), found = new ArrayList<>();
        for (int at = 0; at < names.size(); at++) if (span(known.get(at), known, words, genitive) != null) found.add(names.get(at));
        return found;
    }

    private static int[] span(List<String> name, List<List<String>> known, List<String> words, boolean genitive) {
        for (int from = 0; !name.isEmpty() && from + name.size() <= words.size(); from++) {
            int first = from, last = from + name.size() - 1;
            if (standsAt(name, words, from) && known.stream().noneMatch(other -> beats(other, name, words, first, last, genitive))) return new int[]{first, last};
        }
        return null;
    }

    /** True when these words of the phrase are rather the other name's: it holds them and more, or is the one said word for word. */
    private static boolean beats(List<String> other, List<String> name, List<String> words, int first, int last, boolean genitive) {
        if (other.size() == name.size())
            return !other.equals(name) && other.equals(words.subList(first, last + 1)) && !(genitive && genitiveOf(name, other));
        for (int from = Math.max(0, last - other.size() + 1); other.size() > name.size() && from <= first && from + other.size() <= words.size(); from++)
            if (standsAt(other, words, from)) return true;
        return false;
    }

    /** True when the other name is this one in the genitive, word by word: «дачи 2» of «дача 2», but no «колодцы» of «колодец». */
    private static boolean genitiveOf(List<String> name, List<String> other) {
        for (int at = 0; at < name.size(); at++) {
            String word = name.get(at), said = other.get(at);
            int alike = 0;
            while (alike < Math.min(word.length(), said.length()) && word.charAt(alike) == said.charAt(alike)) alike++;
            if (!word.equals(said) && !GENITIVES.contains(word.substring(alike) + ">" + said.substring(alike))) return false;
        }
        return true;
    }

    private static boolean standsAt(List<String> name, List<String> words, int from) {
        for (int at = 0; at < name.size(); at++) if (!sameWord(name.get(at), words.get(from + at))) return false;
        return true;
    }

    /**
     * The spoken phrase without the words the name matched: «даче, потом домой» without «дача» is «потом домой»,
     * and a phrase that is only the name leaves nothing. The words are dropped by their own span, so the punctuation
     * and the words around them stay as the player said them; only «наш» or «мой» in front goes with the name.
     */
    public static String without(String markerName, String said) {
        int[] span = span(markerName, said);
        if (span == null) return said == null ? "" : said;
        List<int[]> words = new ArrayList<>();
        var word = WORD.matcher(said);
        while (word.find()) words.add(new int[]{word.start(), word.end()});
        int from = span[0];
        if (from > 0 && OURS.matcher(said.substring(words.get(from - 1)[0], words.get(from - 1)[1])).matches()) from--;
        return (said.substring(0, words.get(from)[0]) + " " + said.substring(words.get(span[1])[1])).strip();
    }

    /** The words of a name or a phrase, lower case, ё as е, punctuation dropped. */
    public static List<String> tokens(String text) {
        String value = text == null ? "" : text.toLowerCase(Locale.ROOT).replace('ё', 'е').strip();
        List<String> words = new ArrayList<>();
        for (String word : SPLIT.split(value)) if (!word.isBlank()) words.add(word);
        return words;
    }

    /** Two forms of one word: «руины» and «руинам», «старая» and «старую» by the ending, «колодец» and «колодцу» by the fleeting vowel. */
    private static boolean sameWord(String a, String b) {
        // «База2», «базу2»: the number is the same, the word before it is compared.
        while (!a.isEmpty() && !b.isEmpty() && a.charAt(a.length() - 1) == b.charAt(b.length() - 1) && Character.isDigit(a.charAt(a.length() - 1))) {
            a = a.substring(0, a.length() - 1);
            b = b.substring(0, b.length() - 1);
        }
        if (a.equals(b)) return true;
        int shorter = Math.min(a.length(), b.length()), alike = 0;
        while (alike < shorter && a.charAt(alike) == b.charAt(alike)) alike++;
        // One beginning, and nothing but an ending after it in both; a word of two or three letters («ад», «яма») begins with two.
        for (int at = alike; at >= (shorter <= 3 ? 2 : 3); at--) if (ending(a.substring(at)) && ending(b.substring(at))) return true;
        String left = stem(a), right = stem(b);
        String longer = left.length() > right.length() ? left : right, brief = longer == left ? right : left;
        int vowel = longer.length() - 2;
        return brief.length() == longer.length() - 1 && vowel > 0 && VOWELS.indexOf(longer.charAt(vowel)) >= 0
                && (longer.substring(0, vowel) + longer.substring(vowel + 1)).equals(brief);
    }

    /** An ending or none; the soft sign before one belongs to it: «ручей», «ручью». */
    private static boolean ending(String rest) {
        return rest.isEmpty() || ENDINGS.contains(rest) || rest.startsWith("ь") && ENDINGS.contains(rest.substring(1));
    }

    private static String stem(String word) {
        for (String ending : ENDINGS) {
            if (word.length() - ending.length() < 3 || !word.endsWith(ending)) continue;
            return word.substring(0, word.length() - ending.length());
        }
        return word;
    }
}
