package dev.aicompanion.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * How much the player asked for, said the way people say it: «20», «двадцать», «пять», «пару», «десяток», «стак»,
 * «сколько сможешь». Game log 22.10: «добудь пять руды», «сколько сможешь», «бесконечно» all became a single block.
 */
public final class CompanionNumbers {
    /** «Сколько сможешь», «бесконечно», «много»: as much as one order allows. */
    public static final int AS_MANY = -2;
    /** «Больше», «побольше» without a number. */
    public static final int MORE = -3;
    /** Two different numbers in one request: which one belongs where is left to the model. */
    public static final int UNCLEAR = -1;

    private static final Map<String, Integer> UNITS = Map.ofEntries(
            Map.entry("один", 1), Map.entry("одну", 1), Map.entry("одного", 1), Map.entry("одна", 1), Map.entry("одно", 1),
            Map.entry("два", 2), Map.entry("две", 2), Map.entry("двух", 2), Map.entry("пару", 2), Map.entry("пара", 2), Map.entry("парочку", 2),
            Map.entry("три", 3), Map.entry("трех", 3), Map.entry("четыре", 4), Map.entry("четырех", 4),
            Map.entry("пять", 5), Map.entry("пяток", 5), Map.entry("пяти", 5), Map.entry("шесть", 6), Map.entry("семь", 7),
            Map.entry("восемь", 8), Map.entry("девять", 9));
    private static final Map<String, Integer> WHOLE = Map.ofEntries(
            Map.entry("десять", 10), Map.entry("десяток", 10), Map.entry("одиннадцать", 11), Map.entry("двенадцать", 12),
            Map.entry("дюжину", 12), Map.entry("тринадцать", 13), Map.entry("четырнадцать", 14), Map.entry("пятнадцать", 15),
            Map.entry("шестнадцать", 16), Map.entry("семнадцать", 17), Map.entry("восемнадцать", 18), Map.entry("девятнадцать", 19),
            Map.entry("стак", 64), Map.entry("стопку", 64), Map.entry("стопка", 64), Map.entry("полстака", 32), Map.entry("сотню", 100), Map.entry("сто", 100));
    private static final Map<String, Integer> TENS = Map.of("двадцать", 20, "тридцать", 30, "сорок", 40, "пятьдесят", 50, "шестьдесят", 60);
    private static final Pattern AS_MANY_WORDS = Pattern.compile("(?U)(сколько\\s+(сможешь|получится|найдешь|влезет|унесешь)|бесконечно|без\\s+конца"
            + "|до\\s+упора|максимум|как\\s+можно\\s+больше|\\bмного\\b|\\bвсё\\s+что|\\bвсе\\s+что|\\bвсю\\b|\\bвсе\\b|\\bвсё\\b)");
    private static final Pattern MORE_WORDS = Pattern.compile("(?U)\\b(больше|побольше|еще|ещё)\\b");
    private static final Pattern TOKEN = Pattern.compile("(?U)\\d+|[\\p{L}]+");
    /**
     * «Два стака», «полтора стака», «три стопки»: a stack is 64, and the amount is said before it. The stack word is a word of
     * its own: «верстак» and «стакан» hold «стак» inside them and are no stack at all (the owner's live order, 02.12:
     * «добудь 4 верстака» became 256 tables and went to the model).
     */
    private static final Pattern STACKS = Pattern.compile("(?U)(?:(\\d{1,3}|полтора|полутора|[\\p{L}]+)\\s+)?(?<![\\p{L}])(стак\\p{L}*|стопк\\p{L}*)(?![\\p{L}])");

    private CompanionNumbers() { }

    /** «1 блок», «3 блока», «5 блоков»: the Russian form of a count, one place for the whole mod. */
    public static String plural(int count, String one, String few, String many) {
        int last = count % 10, tens = count % 100;
        return last == 1 && tens != 11 ? one : last >= 2 && last <= 4 && (tens < 12 || tens > 14) ? few : many;
    }

    /** The same for counts that outgrow an int, as the world clock counts ticks. */
    public static String plural(long count, String one, String few, String many) {
        long last = count % 10, tens = count % 100;
        return last == 1 && tens != 11 ? one : last >= 2 && last <= 4 && (tens < 12 || tens > 14) ? few : many;
    }

    /** «1 блок», «3 блока», «200 блоков». */
    public static String blocks(int count) {
        return count + " " + plural(count, "блок", "блока", "блоков");
    }

    /** ponytail: about what a tree of the overworld gives, so three trees may come out as four; the way up is an order that counts felled trees. */
    static final int LOGS_A_TREE = 5;

    /**
     * The request with its quantity taken out, and the quantity: a count, 0 for none, or one of the markers above. {@code before} and
     * {@code after}: the word a said number follows and the one it counts, empty where there is none; a stack counts as «стак».
     */
    public record Said(int count, String rest, String before, String after) {
        Said(int count, String rest) { this(count, rest, "", ""); }

        /** «На 2 печки», «в один сундук», «через 10 минут»: the number is of something else, how much to get was not said. A hunt is «на двух коров». */
        boolean ofSomethingElse(boolean hunt) {
            return before.matches("в|через|для|высоте|уровне|глубине") || !hunt && before.equals("на") && !after.matches("|(?:блок|штук|кус|стак)\\p{L}*")
                    || after.matches("(?:минут|секунд|метр|шаг|заход)\\p{L}*|час(?:а|ов)?|д(?:ень|ня|ней)|раза?");
        }

        /** «Сруби три дерева», «пять деревьев»: trees, not logs. «10 дерева» is wood, and so is what one does not fell: «добудь 3 дерева». */
        boolean trees(String text) {
            return count > 1 && (after.matches("деревьев|дубов|берез|елей|сосен|акаций")
                    || count < 5 && after.matches("дерева|дуба|березы|ели|сосны|акации") && text.matches("(?sU).*\\b(?:(?:с|по|вы)руб(?:и|ай)|спили|повали|свали).*"));
        }
    }

    public static Said parse(String text) {
        String said = text.toLowerCase(Locale.ROOT).replace('ё', 'е'), value = stacks(said);
        record Token(String word, int start, int end) { }
        List<Token> words = new ArrayList<>();
        for (Matcher matcher = TOKEN.matcher(value); matcher.find(); ) words.add(new Token(matcher.group(), matcher.start(), matcher.end()));
        List<Integer> found = new ArrayList<>();
        StringBuilder rest = new StringBuilder();
        String before = "", after = "";
        int copied = 0;
        for (int index = 0; index < words.size(); index++) {
            Token token = words.get(index);
            int first = index;
            String word = token.word();
            Integer number = word.chars().allMatch(Character::isDigit) ? Integer.valueOf(word.length() > 4 ? 9999 : Integer.parseInt(word))
                    : WHOLE.containsKey(word) ? WHOLE.get(word) : TENS.containsKey(word) ? TENS.get(word) : UNITS.get(word);
            if (number == null) continue;
            int end = token.end();
            // «двадцать пять»: tens followed by a unit are one number.
            if (TENS.containsKey(word) && index + 1 < words.size() && UNITS.containsKey(words.get(index + 1).word())) {
                number += UNITS.get(words.get(++index).word()); end = words.get(index).end();
            }
            if (found.isEmpty()) {
                int counted = index + 1;
                while (counted < words.size() && words.get(counted).word().matches(".+[ыи]х")) counted++; // «3 больших дерева»
                before = first == 0 ? "" : words.get(first - 1).word();
                after = !value.equals(said) || word.equals("полстака") ? "стак" : counted == words.size() ? "" : words.get(counted).word();
            }
            found.add(number);
            rest.append(value, copied, token.start()).append(' ');
            copied = end;
        }
        rest.append(value.substring(copied));
        String remaining = rest.toString().replaceAll("\\s+", " ").trim();
        if (found.stream().distinct().count() > 1) return new Said(UNCLEAR, remaining);
        if (!found.isEmpty()) return new Said(found.getFirst(), remaining, before, after);
        Matcher many = AS_MANY_WORDS.matcher(remaining);
        if (many.find()) return new Said(AS_MANY, many.replaceAll(" ").replaceAll("\\s+", " ").trim());
        if (MORE_WORDS.matcher(remaining).find()) return new Said(MORE, MORE_WORDS.matcher(remaining).replaceAll(" ").replaceAll("\\s+", " ").trim());
        return new Said(0, remaining);
    }

    /**
     * «Два стака» said as a number: the amount before a stack word counts stacks of 64, «полтора» a stack and a half. A stack
     * word with no amount before it is one stack, as it always was; an unknown word before it is left for the tokenizer.
     */
    private static String stacks(String value) {
        Matcher matcher = STACKS.matcher(value);
        StringBuilder result = new StringBuilder();
        int copied = 0;
        while (matcher.find()) {
            String many = matcher.group(1);
            int count;
            if (many == null) count = 64;
            else if ("полтора".equals(many) || "полутора".equals(many)) count = 96;
            else {
                Integer amount = many.chars().allMatch(Character::isDigit) ? Integer.valueOf(many)
                        : WHOLE.containsKey(many) ? WHOLE.get(many) : TENS.containsKey(many) ? TENS.get(many) : UNITS.get(many);
                if (amount == null) continue;
                count = amount * 64;
            }
            result.append(value, copied, matcher.start()).append(count);
            copied = matcher.end();
        }
        return result.append(value.substring(copied)).toString();
    }
}
