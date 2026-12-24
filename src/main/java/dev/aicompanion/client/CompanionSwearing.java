package dev.aicompanion.client;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * «Мат в речи» off: the common swear words of the model become mild ones, so «Бля, лава рядом!» still warns. What has no mild
 * word here is {@link #left} and goes alone; a part of the sentence goes with it only when nothing but pronouns and the like is
 * left there ({@link #rest}). So no warning is lost, whatever it names; the sentence may read clumsily.
 */
final class CompanionSwearing {
    /** Matched on {@link CompanionDecency#look}: lower case, «е» for «ё». A key without an end keeps the ending: «охуенный» — «офигенный». */
    private static final Map<Pattern, String> MILD = new LinkedHashMap<>();
    static {
        String end = "(?!\\p{L})", branch = "(?<!сухи[ех] )(?<!сухая )(?<!(?:^|\\P{L})(?:с|на) )(?<!обрубаю )(?<!(?:по|к) (?=суку))(?<!(?:ому|[^п]том|ном|шом|гом|хом|ком) (?=суку))", tree = "(?! (?:у )?(?:дуб|дерев|берез|ели|елк))";
        // The go-away verbs are the warning itself: «Уёбывай, крипер сзади!».
        String go = "(?:с[ъь]?|у)ебыва";
        String[][] words = {{go + "йтесь" + end, "бегите"}, {go + "й(?:ся)?", "беги"}, {go + "ем(?:ся)?" + end, "бежим"}, {go + "ть(?:ся)?" + end, "бежать"},
                {"с[ъь]?ебись" + end, "беги"}, {"с[ъь]?ебитесь" + end, "бегите"},
                {"пиздую" + end, "бегу"}, {"пиздуй", "беги"}, {"(?:еба?|пизда)нет" + end, "долбанёт"}, {"(?:на)?ебнешься" + end, "свалишься"}, {"(?:на)?ебнись" + end, "свались"},
                {"хуя[рч]ь(?=(?:те)? блоки? под(?!\\p{L}))", "ставь"},
                // Only at a foe: «хуярь факелы по стенам» puts them up, «хуярь отсюда» is «go».
                {"(?:хуя[рч]|еб[ао]ш)ь(?=(?:те)? (?:его|ее|их|крипер|зомби|скелет|паук|ведьм|эндермен|дракон|моб|врага))", "бей"}, {"с[ъь]?ебался" + end, "сбежал"},
                {"с[ъь]?ебалась" + end, "сбежала"}, {"с[ъь]?ебались" + end, "сбежали"},
                {"бля+(?:[тд]+ь?)?" + end, "блин"}, {"бл[*@#]+(?:т?ь|дь)" + end, "блин"}, {"блядск", "чертовск"},
                {branch + "су+ка+" + end + tree, "зараза"}, {branch + "суки" + end + tree, "заразы"}, {branch + "сук(?=(?:у|е|ой)" + end + ")", "зараз"},
                {"пизде+ц" + end, "капец"}, {"пиздат", "классн"}, {"заебись" + end, "отлично"}, {"заеба(?!т(?!ь)|ш)", "задолба"},
                {"[оа]хуенн", "офигенн"}, {"[оа]ху(?=е(?:л|т|в))", "офиг"}, {"на\\s?хуя" + end, "зачем"}, {"нахрена" + end, "зачем"}, {"на\\s?х(?:уй|ер)" + end, "нафиг"},
                // The «не» is in the word: cut out with it, «Нехуй лезть в лаву!» would become an order to.
                {"не\\s?ху[йя]" + end, "нечего"}, {"не ебу" + end, "не знаю"}, {"в\\s?пизду" + end, "нафиг"}, {"от[ъь]?ебись" + end, "отстань"}, {"пи+зд?жу" + end, "вру"}, {"спизди(?=л|т)", "стащи"},
                {"по\\s?хуй" + end, "пофиг"}, {"поебать" + end, "пофиг"}, {"ни\\s?хуя" + end, "нифига"}, {"до\\s?хуя" + end, "дофига"}, {"схуяли" + end, "с чего"},
                {"хул[ие]" + end, "чего"}, {"хуйн(?=[яюией])", "фигн"}, {"хуев", "фигов"}, {"хуй" + end, "фиг"}, {"еб\\s?твою\\s?мать" + end, "ёлки-палки"},
                {"еба+ть" + end, "офигеть"}, {"(?:еб[ао]ш|ебач|хуя[рч])(?=и[тлш])", "долб"}, {"проеба(?=л)", "потеря"},
                {"наебнется" + end, "рухнет"}, {"разъеба(?=л[оаи])", "разнес"}, {"выебет" + end, "прикончит"}, {"ебуч", "вонюч"}, {"ебан(?=[ыоау])", "долбан"}, {"долб[оа]еб", "балбес"}, {"мудак", "дурак"}, {"мудацк", "дурацк"}};
        for (String[] word : words) MILD.put(Pattern.compile("(?<!\\p{L})" + word[0]), word[1]);
    }
    /** Swearing by its root; the prefixes before «ху» and «еб» are listed, or «подстрахую» and «хлеба» would match. */
    private static final Pattern ROOT = Pattern.compile("п[ие]+з[дж]|бляд|(?<!\\p{L})(?:бля(?![хшм])|муд(?:ак|ац|ач|ил|озв)|с?хул[ие](?!\\p{L})|сучк[аиу](?!\\p{L})|сучар|сукин[аы]?(?!\\p{L})|сучий(?!\\p{L})"
            + "|(?:[оау]|на|по|ни|до|за|от|вы|рас|при|не|[св][ъь]?|пере|под|раз|одно)?ху(?:[йеяию](?!\\p{L}*дож)|ев)"
            + "|(?:за|на|вы|у|про|под[ъь]?|от[ъь]?|[св][ъь]|нев[ъь]|раз[ъь]?|вз[ъь]?|из[ъь]?|об[ъь]|до|при|пере|[дм][оа][лз][бг][оа]|об?о|не|недо|по|подза|осто|зло|хитро(?:вы)?)?еб(?!енов|оник)(?:[аулеинты]|ыр|ок|к[аиуео]|о[нтс]|ош(?!ир)|с[кья]|тв|$|(?!\\p{L}))"
            // A model told not to swear hides it behind signs; a prefix is needed where bare signs are markdown: «**Бабочка**».
            + "|бл[*@#]+(?:\\p{L}|(?!\\p{L}))|с[*@#]+к[аиу](?!\\p{L})|(?:на|по|ни|до|(?<![\\d.*]))х[*@#]{2,}(?![\\p{L}\\d])|[её][*@#]+(?:ать|ал|ан|нут)|(?<!\\p{L})[её][*@#]+ут(?:ый|ая|ые)|еб[*@#]+\\p{L}|[*@#]+бать(?!\\p{L})|[её][*@#]+б(?:а|у|и|ть)"
            + "|(?:за|на|вы|у|про|от|по|долбо)[*@#]+б(?:а|у|и|ть)"
            + "|(?:[оау]|на|по|ни|до|за|от|вы|рас|при|не|с|пере|под|раз)?х[*@#]+(?:[йяюе]|л[ие](?!\\p{L})|н[яюие])"
            + "|(?:на|с|рас|за|от|по|вы|при|о)?п(?:[*@#]+(?:зд|дец)|и[*@#]+д(?:ец|ар|ю|я)|из[*@#]+(?:ец|ц)))");
    /** Any other word with signs inside it, «зае*ись», «на**й»; «x*y» is a sum, «**Лава**» is bold. */
    private static final Pattern HIDDEN = Pattern.compile("(?iu)(?<![\\p{L}*@#])(?=[\\p{L}*@#]*[а-яё])\\p{L}+[*@#]+\\p{L}");
    /** Where a word was cut out: a sign no text holds. */
    private static final String CUT = "\uE000";
    private static final Pattern WORD = Pattern.compile("[\\p{L}*@#]+");
    /** Words that say nothing alone: pronouns, prepositions, particles, adverbs of time and manner. */
    private static final Set<String> HOLLOW = Set.of(("я ты он она оно они мы вы меня тебя его ее нас вас их мне тебе ему ей нам вам им мной тобой ним ней нами вами ими него нее них "
            + "себя себе собой это этот эта эти то те все всех всем всю весь вся не ни же ли бы б и а но да как что че чего так уж вот ну такой такая такое такие какой какая какие "
            + "там тут здесь нибудь совсем вообще реально полностью просто сегодня вчера опять снова уже еще сейчас щас теперь всегда тоже только ваще блин "
            + "в во на с со к ко у по за из от о об до для без под над при про перед через").split(" "));
    /** Said beside a swear word and set off from it, only these say nothing: «А ты, еблан?», but «Не туда, еблан!» is a warning. */
    private static final Set<String> BARE = Set.of("я", "ты", "он", "она", "оно", "они", "мы", "вы", "и", "а", "но", "ну", "вот", "так", "же", "блин");
    /** Where a sentence splits into parts that can be said alone. */
    private static final Pattern BREAK = Pattern.compile("\\s*(?:[,;:—](?!\\d)|(?<=\\s)[–-](?=\\s))\\s*");
    private static final Pattern END = Pattern.compile("[.!?…]+[»\")]*$");

    private CompanionSwearing() { }

    static String soften(String text) {
        for (var word : MILD.entrySet()) {
            // Letter for letter with the text, so a match in the look is the same place in the words as written.
            Matcher found = word.getKey().matcher(CompanionDecency.look(text));
            StringBuilder soft = new StringBuilder();
            int from = 0;
            while (found.find()) {
                String written = text.substring(found.start(), found.end()), mild = word.getValue();
                boolean capital = Character.isUpperCase(written.charAt(0)), loud = capital && written.length() > 1 && written.equals(written.toUpperCase(Locale.ROOT));
                soft.append(text, from, found.start()).append(loud ? mild.toUpperCase(Locale.ROOT) : capital ? capital(mild) : mild);
                from = found.end();
            }
            if (from > 0) text = soft.append(text.substring(from)).toString();
        }
        return text;
    }

    static boolean left(String text) { return ROOT.matcher(CompanionDecency.look(text)).find() || HIDDEN.matcher(text).find(); }

    /** The sentence without its swear words, and without the parts between the signs that say nothing once they are gone: «Не открывай сундук, он ёбнутый!». */
    static String rest(String sentence) {
        Matcher end = END.matcher(sentence);
        int body = end.find() ? end.start() : sentence.length();
        Matcher split = BREAK.matcher(sentence).region(0, body);
        StringBuilder said = new StringBuilder();
        boolean meant = false, more = true;
        String join = "";
        for (int from = 0; more; ) {
            more = split.find();
            String part = sentence.substring(from, more ? split.start() : body);
            boolean swears = left(part);
            Set<String> empty = swears ? HOLLOW : BARE;
            boolean means = part.chars().anyMatch(Character::isDigit)
                    || WORD.matcher(part).results().map(MatchResult::group).anyMatch(word -> !left(word) && !empty.contains(CompanionDecency.look(word).replaceAll("[*@#]", "")));
            if (means || !swears) said.append(said.isEmpty() ? "" : join).append(part);
            meant |= means;
            if (more) {
                join = split.group();
                from = split.end();
            }
        }
        // «А ты, еблан?» leaves only «А ты».
        return meant ? cut(said + sentence.substring(body)) : "";
    }

    /** The text without the swear words themselves: a warning of one sentence must not become silence. */
    static String cut(String text) {
        String kept = WORD.matcher(text).replaceAll(word -> left(word.group()) ? CUT : Matcher.quoteReplacement(word.group()));
        // «Иди в …», «Не … и копай»: a small word that has lost what it was said with.
        kept = kept.replaceAll("(?iu)(?<!\\p{L})(?:не|ни|в|с|на|к|у|по|за|из|от|о|об|до|под|про)\\s+" + CUT + "(?=\\s*(?:[,.!?…;:]|$|(?:и|а|но)\\s))", "").replace(CUT, "");
        kept = kept.replaceAll("[(«]\\s*[)»]", "").replaceAll("\\s+", " ").replaceAll("(?<=[(«]) | (?=[)»])", "").replaceAll("\\s+(?=[,.!?…])", "").replaceAll(",(?=[,.!?…])", "").replaceFirst("^[\\s,.:;!?…—-]+", "").trim();
        return kept.isEmpty() ? kept : capital(kept);
    }

    private static String capital(String text) { return Character.toUpperCase(text.charAt(0)) + text.substring(1); }
}
