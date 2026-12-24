package dev.aicompanion.client;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * «Мат в речи» off: the common swear words of the model become mild ones, so «Бля, лава рядом!» still warns. What has no mild
 * word here is {@link #left}, and {@link #rest} of its sentence is said: without the word when it was said of another one,
 * else without the whole part between the signs, unless what is left there still warns.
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
                {"хуя[рч]ь(?=(?:те)? (?:его|ее|их|крипер|зомби|скелет|паук|ведьм|эндермен|дракон|моб|врага))", "бей"}, {"с[ъь]?ебался" + end, "сбежал"},
                {"с[ъь]?ебалась" + end, "сбежала"}, {"с[ъь]?ебались" + end, "сбежали"},
                {"бля+(?:[тд]+ь?)?" + end, "блин"}, {"бл[*@#]+(?:т?ь|дь)" + end, "блин"}, {"блядск", "чертовск"},
                {branch + "су+ка+" + end + tree, "зараза"}, {branch + "суки" + end + tree, "заразы"}, {branch + "сук(?=(?:у|е|ой)" + end + ")", "зараз"},
                {"пизде+ц" + end, "капец"}, {"пиздат", "классн"}, {"заебись" + end, "отлично"}, {"заеба(?!т(?!ь))", "задолба"},
                {"[оа]хуенн", "офигенн"}, {"[оа]ху(?=е(?:л|т|в))", "офиг"}, {"на\\s?хуя" + end, "зачем"}, {"нахрена" + end, "зачем"}, {"на\\s?х(?:уй|ер)" + end, "нафиг"},
                {"по\\s?хуй" + end, "пофиг"}, {"поебать" + end, "пофиг"}, {"ни\\s?хуя" + end, "нифига"}, {"до\\s?хуя" + end, "дофига"}, {"схуяли" + end, "с чего"},
                {"хул[ие]" + end, "чего"}, {"хуйн(?=[яюией])", "фигн"}, {"хуев", "фигов"}, {"хуй" + end, "фиг"}, {"еб\\s?твою\\s?мать" + end, "ёлки-палки"},
                {"еба+ть" + end, "офигеть"}, {"ебуч", "вонюч"}, {"ебан(?=[ыоау])", "долбан"}, {"долб[оа]еб", "балбес"}, {"мудак", "дурак"}, {"мудацк", "дурацк"}};
        for (String[] word : words) MILD.put(Pattern.compile("(?<!\\p{L})" + word[0]), word[1]);
    }
    /** Swearing by its root; the prefixes before «ху» and «еб» are listed, or «подстрахую» and «хлеба» would match. */
    private static final Pattern ROOT = Pattern.compile("пи+зд|бляд|(?<!\\p{L})(?:бля(?![хшм])|муд(?:ак|ац|ач|ил|озв)|с?хул[ие](?!\\p{L})|сучк[аиу](?!\\p{L})|сучар|сукин(?!\\p{L})"
            + "|(?:[оау]|на|по|ни|до|за|от|вы|рас|при|не|с|пере|под|раз|одно)?ху(?:[йеяию](?!\\p{L}*дож)|ев)"
            + "|(?:за|на|вы|у|про|подъ?|отъ?|[св][ъь]|раз[ъь]?|вз[ъь]?|из[ъь]?|объ|до|при|пере|долбо|о|не|недо|по|подза|осто|зло|хитро(?:вы)?)?еб(?:[аулеины]|ыр|ок|он|ск|тв|$|(?!\\p{L}))"
            // A model told not to swear hides it behind signs; a prefix is needed where bare signs are markdown: «**Бабочка**».
            + "|бл[*@#]+(?:\\p{L}|(?!\\p{L}))|с[*@#]+к[аиу](?!\\p{L})|(?:на|по|ни|до|(?<![\\d.*]))х[*@#]{2,}(?![\\p{L}\\d])|[её][*@#]+(?:ать|ал|ан|нут)|(?<!\\p{L})[её][*@#]+ут(?:ый|ая|ые)|еб[*@#]+\\p{L}|[*@#]+бать(?!\\p{L})|[её][*@#]+б(?:а|у|и|ть)"
            + "|(?:за|на|вы|у|про|от|по|долбо)[*@#]+б(?:а|у|и|ть)"
            + "|(?:[оау]|на|по|ни|до|за|от|вы|рас|при|не|с|пере|под|раз)?х[*@#]+(?:[йяюе]|л[ие](?!\\p{L})|н[яюие])"
            + "|(?:на|с|рас|за|от|по|вы|при|о)?п(?:[*@#]+(?:зд|дец)|и[*@#]+д(?:ец|ар|ю|я)|из[*@#]+(?:ец|ц)))");
    /** Names a danger, tells to get away from one or forbids, in any case form; matched on {@link CompanionDecency#look}. */
    private static final Pattern WARNING = Pattern.compile("(?<!\\p{L})(?:крипер|зомби|скелет|паук|пауч|эндермен|эндермит|ведьм|визер|дракон|слизн|слизен|гаст|ифрит|блейз"
            + "|варден|фантом|разбойник|пиллагер|разоритель|утоп|кадавр|пиглин|хоглин|зоглин|чешуйниц|монстр|враг|твар[ьи]"
            + "|моб(?:ы|а|у|ов|ом|ами|ах|е)?(?!\\p{L})"
            + "|лав(?:а|ы|е|у|ой|ою)(?!\\p{L})|ог(?:онь|н(?:я|ю|ем|е|и|ей|ях|ями)(?!\\p{L}))|пожар|плам|гор(?:ю|ишь|ит|им|ите|ят)(?!\\p{L})|загор(?:ел|ишь|ит)"
            + "|обрыв|пропаст|ям(?:а|ы|у|е|ой)(?!\\p{L})|(?:у|с|по|вы)?пад(?:а|ешь|ет|ем|ут)|(?:у|с|по|вы)?пал(?:а|и)?(?!\\p{L})|свал(?:иш|ит|ься)|сорв(?:еш|ет|ал)"
            + "|стрел|взрыв|взорв|рван(?:ет|ут)|динамит|т[нn]т(?!\\p{L})"
            + "|хранител|страж|голем|пчел|магм|кактус|яд(?!\\p{L})|сверху|снизу|справа|слева|наступ|упад|прыгн|долбан|свалишь"
            + "|обернись|смотри|отход|бежать|беги|бегом|бежим|убега|осторож|аккуратн|сзади|позади|спаса|опасн|берег(?:ись|итесь)|назад|внимание|отойди|отбега|уходи|прячь|пригнись|уклоняй"
            + "|стой(?:те)?(?!\\p{L})|тон(?:у|ешь|ет)(?!\\p{L})|задохн|умр(?:у|ешь|ем)|сдохн"
            // Any prohibition, by the form of its verb: «не жми», «не открывай», «не лезьте».
            + "|не (?!очень|мо[йи]|тво[йи]|эти|так|они|вес)\\p{L}{2,}[йиь](?:те)?(?:с[яь])?(?!\\p{L}))");
    private static final Pattern WORD = Pattern.compile("[\\p{L}*@#]+");
    private static final Pattern TOKEN = Pattern.compile("[\\p{L}\\d*@#]+");
    /** Words that name nothing by themselves: pronouns, prepositions, particles and the adverbs said of a predicate. */
    private static final Set<String> HOLLOW = Set.of(("я ты он она оно они мы вы меня тебя его ее нас вас их мне тебе ему ей нам вам им мной тобой ним ней нами вами ими него нее них "
            + "себя себе собой это этот эта эти то те все всех всем всю весь вся не ни же ли бы б и а но да как что че чего так уж вот ну такой такая такое такие какой какая какие "
            + "нибудь совсем вообще реально полностью просто сегодня вчера опять снова уже еще сейчас щас теперь всегда тоже только ваще туда сюда оттуда отсюда "
            + "в во на с со к ко у по за из от о об до для без под над при про перед через").split(" "));
    private static final Set<String> PLACE = Set.of("там", "тут", "здесь", "впереди", "сзади", "позади", "внизу", "наверху", "сверху", "снизу", "слева", "справа", "вокруг");
    private static final String ENDING = "(?:ый|ий|ой|ая|яя|ое|ее|ые|ие|ого|его|ому|ему|ым|им|ых|их|ую|юю|ей|ыми|ими)";
    /** An adjective or adverb, a word said of another one. No «ом» after «ан»: «с ебланом» is a noun. */
    private static final Pattern DESCRIBES = Pattern.compile("(?:тельно|[сц]ки|(?:ан|ов|ев)" + ENDING
            + "|(?:нут|ат|ейш|ущ|ющ|щн|шн|лив|тельн|нн|ск|цк|[*@#]+\\p{L}{0,3})(?:" + ENDING + "|ом|ем))$");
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

    static boolean left(String text) { return ROOT.matcher(CompanionDecency.look(text)).find(); }

    /** What is left to say of a sentence with a swear word: its parts that make sense without it, else nothing. */
    static String rest(String sentence) {
        Matcher end = END.matcher(sentence);
        int body = end.find() ? end.start() : sentence.length();
        Matcher split = BREAK.matcher(sentence).region(0, body);
        StringBuilder said = new StringBuilder();
        boolean dropped = false, meant = false, more = true;
        String join = "";
        for (int from = 0; more; ) {
            more = split.find();
            String part = spared(sentence.substring(from, more ? split.start() : body));
            // A part whose swear word says what happens goes, «Они выебываются», unless what is left of it warns.
            boolean clean = !left(part);
            if (clean || warns(part)) {
                said.append(said.isEmpty() ? "" : join).append(part);
                meant |= !clean || words(part).stream().anyMatch(word -> !HOLLOW.contains(word));
            } else dropped = true;
            if (more) {
                join = split.group();
                from = split.end();
            }
        }
        // «А ты, еблан?» leaves only «А ты».
        return dropped && !meant ? "" : cut(said + sentence.substring(body));
    }

    /** The part without the swear words said of another word: «ёбнутая ловушка», «ловушка ёбнутая», «пиздецки холодно». */
    private static String spared(String part) {
        List<MatchResult> found = TOKEN.matcher(CompanionDecency.look(part)).results().toList();
        List<String> words = words(part);
        boolean[] swear = new boolean[found.size()];
        for (int i = 0; i < swear.length; i++) swear[i] = left(found.get(i).group());
        char[] said = part.toCharArray();
        for (int i = 0; i < swear.length; i++) {
            if (!swear[i] || !DESCRIBES.matcher(words.get(i)).find()) continue;
            int before = i - 1, next = i + 1;
            while (before >= 0 && swear[before]) before--;
            while (next < swear.length && swear[next]) next++;
            // «ёбнутая и опасная ловушка»: the «и» goes with the word it joined.
            int and = next + 1 < swear.length && words.get(next).equals("и") ? next++ : -1;
            // Said of the word after it, or at the end of a part of the named word before it; not «ты ёбнутый», «выглядишь ёбнутым».
            boolean of = next < swear.length ? !HOLLOW.contains(words.get(next))
                    : before >= 0 && names(words.get(before)) && !words.get(i).matches(".*(?:ым|им|ыми|ими)");
            if (!of) continue;
            Arrays.fill(said, found.get(i).start(), found.get(i).end(), ' ');
            if (and >= 0) Arrays.fill(said, found.get(and).start(), found.get(and).end(), ' ');
        }
        return new String(said);
    }

    /** What is left of such a part still names a danger, forbids, or says what is there: «Там раздатчик», «Меня скелет». */
    private static boolean warns(String part) {
        String bare = CompanionDecency.look(cut(part));
        List<String> words = words(bare);
        return WARNING.matcher(bare).find()
                || words.stream().dropWhile(HOLLOW::contains).findFirst().filter(PLACE::contains).isPresent() && words.stream().anyMatch(CompanionSwearing::names);
    }

    private static boolean names(String word) { return !HOLLOW.contains(word) && !PLACE.contains(word); }

    /** As {@link CompanionDecency#look} has them, without the signs of markdown around them. */
    private static List<String> words(String text) {
        return TOKEN.matcher(CompanionDecency.look(text)).results().map(word -> word.group().replaceAll("^[*@#]+|[*@#]+$", "")).toList();
    }

    /** The text without the swear words themselves: a warning of one sentence must not become silence. */
    static String cut(String text) {
        String kept = WORD.matcher(text).replaceAll(word -> left(word.group()) ? "" : Matcher.quoteReplacement(word.group()));
        kept = kept.replaceAll("[(«]\\s*[)»]", "").replaceAll("\\s+", " ").replaceAll("(?<=[(«]) | (?=[)»])", "").replaceAll("\\s+(?=[,.!?…])", "").replaceAll(",(?=[,.!?…])", "").replaceFirst("^[\\s,.:;!?…—-]+", "").trim();
        return kept.isEmpty() ? kept : capital(kept);
    }

    private static String capital(String text) { return Character.toUpperCase(text.charAt(0)) + text.substring(1); }
}
