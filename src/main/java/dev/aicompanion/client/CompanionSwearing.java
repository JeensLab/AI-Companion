package dev.aicompanion.client;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * «Мат в речи» off: the common swear words of the model become mild ones, so «Бля, лава рядом!» still warns. What has no mild
 * word here is {@link #left}, and {@link CompanionDecency} drops its sentence, or the word alone when the sentence {@link #warns}
 * or nothing else would remain.
 */
final class CompanionSwearing {
    /** Matched on {@link CompanionDecency#look}: lower case, «е» for «ё». A key without an end keeps the ending: «охуенный» — «офигенный». */
    private static final Map<Pattern, String> MILD = new LinkedHashMap<>();
    static {
        String end = "(?!\\p{L})", branch = "(?<!сухи[ех] )(?<!сухая )(?<!(?:^|\\P{L})(?:с|на) )(?<!обрубаю )(?<!по (?=суку))(?<!(?:ому|этом|том|ном|стом) (?=сук[уа]))", tree = "(?! (?:у )?(?:дуб|дерев|берез|ели|елк))";
        // «Уёбывай, крипер сзади!» only loses the verb; «Съёбывай от крипера!» needs one, or nothing tells to run.
        String go = "(?:с[ъь]?|у)еб";
        String[][] words = {{go + "ывай(?!(?:те)?,)", "беги"}, {"с[ъь]?ебись(?!,)", "беги"}, {"с[ъь]?ебитесь(?!,)", "бегите"},
                {"пиздуй(?=(?:те)? (?:от|из) )", "беги"}, {"хуяр(?:ь|ч(?=ь))ь?", "бей"}, {"с[ъь]?ебал(?=ся" + end + ")ся", "сбежал"},
                {"с[ъь]?ебал(?=ась" + end + ")ась", "сбежала"}, {"с[ъь]?ебал(?=ись" + end + ")ись", "сбежали"}, {"бля+(?:[тд]+ь?)?" + end, "блин"}, {"бл[*@#]+(?:т?ь|дь)" + end, "блин"}, {"блядск", "чертовск"},
                {branch + "су+ка+" + end + tree, "зараза"}, {branch + "суки" + end + tree, "заразы"}, {branch + "сук(?=(?:у|е|ой)" + end + ")", "зараз"},
                {"пизде+ц" + end, "капец"}, {"пиздат", "классн"}, {"заебись" + end, "отлично"}, {"заеба(?!т(?!ь))", "задолба"},
                {"[оа]хуенн", "офигенн"}, {"[оа]ху(?=е(?:л|т|в))", "офиг"}, {"на\\s?хуя" + end, "зачем"}, {"нахрена" + end, "зачем"}, {"на\\s?х(?:уй|ер)" + end, "нафиг"},
                {"по\\s?хуй" + end, "пофиг"}, {"поебать" + end, "пофиг"}, {"ни\\s?хуя" + end, "нифига"}, {"до\\s?хуя" + end, "дофига"}, {"схуяли" + end, "с чего"},
                {"хул[ие]" + end, "чего"}, {"хуйн(?=[яюией])", "фигн"}, {"хуев", "фигов"}, {"хуй" + end, "фиг"}, {"еб\\s?твою\\s?мать" + end, "ёлки-палки"},
                {"еба+ть" + end, "офигеть"}, {"ебуч", "вонюч"}, {"ебан(?=[ыоау])", "долбан"}, {"долбоеб", "балбес"}, {"мудак", "дурак"}, {"мудацк", "дурацк"}};
        for (String[] word : words) MILD.put(Pattern.compile("(?<!\\p{L})" + word[0]), word[1]);
    }
    /** Swearing by its root; the prefixes before «ху» and «еб» are listed, or «подстрахую» and «хлеба» would match. */
    private static final Pattern ROOT = Pattern.compile("пи+зд|бляд|(?<!\\p{L})(?:бля(?![хшм])|муд(?:ак|ац|ач|ил|озв)|с?хул[ие](?!\\p{L})|сучк[аиу](?!\\p{L})"
            + "|(?:[оау]|на|по|ни|до|за|от|вы|рас|при|не|с|пере|под|раз|одно)?ху(?:[йеяию](?!\\p{L}*дож)|ев)"
            + "|(?:за|на|вы|у|про|подъ?|отъ?|[св][ъь]|раз[ъь]?|вз[ъь]?|из[ъь]?|объ|до|при|пере|долбо|о|не|недо|по|подза|осто|зло)?еб(?:[аулеины]|ыр|ок|он|ск|тв|$|(?!\\p{L}))"
            // A model told not to swear hides it behind signs; a prefix is needed where bare signs are markdown: «**Бабочка**».
            + "|бл[*@#]+\\p{L}|еб[*@#]+\\p{L}|[её][*@#]+б(?:а|у|и|ть)"
            + "|(?:за|на|вы|у|про|от|по|долбо)[*@#]+б(?:а|у|и|ть)"
            + "|(?:[оау]|на|по|ни|до|за|от|вы|рас|при|не|с|пере|под|раз)?х[*@#]+(?:[йяюе]|л[ие](?!\\p{L})|н[яюие])"
            + "|(?:на|с|рас|за|от|по|вы|при|о)?п(?:[*@#]+зд|и[*@#]+д(?:ец|ар|ю|я)|из[*@#]+(?:ец|ц)))");
    /** A sentence that names a danger or tells to get away from one, in any case form; matched on {@link CompanionDecency#look}. */
    private static final Pattern WARNING = Pattern.compile("(?<!\\p{L})(?:крипер|зомби|скелет|паук|пауч|эндермен|эндермит|ведьм|визер|дракон|слизн|слизен|гаст|ифрит|блейз"
            + "|варден|фантом|разбойник|пиллагер|разоритель|утоп|кадавр|пиглин|хоглин|зоглин|чешуйниц|монстр|враг|твар[ьи]"
            + "|моб(?:ы|а|у|ов|ом|ами|ах|е)?(?!\\p{L})"
            + "|лав(?:а|ы|е|у|ой|ою)(?!\\p{L})|ог(?:онь|н(?:я|ю|ем|е|и|ей|ях|ями)(?!\\p{L}))|пожар|плам|гор(?:ю|ишь|ит|им|ите|ят)(?!\\p{L})|загор(?:ел|ишь|ит)"
            + "|обрыв|пропаст|ям(?:а|ы|у|е|ой)(?!\\p{L})|(?:у|с|по|вы)?пад(?:а|ешь|ет|ем|ут)|(?:у|с|по|вы)?пал(?:а|и)?(?!\\p{L})|свал(?:иш|ит|ься)|сорв(?:еш|ет|ал)"
            + "|стрел|взрыв|взорв|рван(?:ет|ут)|динамит|тнт(?!\\p{L})"
            + "|беги|бегом|бежим|убега|осторож|аккуратн|сзади|позади|спаса|опасн|берег(?:ись|итесь)|назад|внимание|отойди|отбега|уходи|прячь|пригнись|уклоняй"
            + "|стой(?:те)?(?!\\p{L})|не (?:лезь|подходи|суйся|ходи|прыгай|трогай|копай|стой)|тон(?:у|ешь|ет)(?!\\p{L})|задохн|умр(?:у|ешь|ем)|сдохн)");
    private static final Pattern WORD = Pattern.compile("[\\p{L}*@#]+");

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

    static boolean warns(String text) { return WARNING.matcher(CompanionDecency.look(text)).find(); }

    /** The text without the swear words themselves: a warning of one sentence must not become silence. */
    static String cut(String text) {
        String kept = WORD.matcher(text).replaceAll(word -> left(word.group()) ? "" : Matcher.quoteReplacement(word.group()));
        kept = kept.replaceAll("\\s+", " ").replaceAll("\\s+(?=[,.!?…])", "").replaceAll(",(?=[,.!?…])", "").replaceFirst("^[\\s,.!?…—-]+", "").trim();
        return kept.isEmpty() ? kept : capital(kept);
    }

    private static String capital(String text) { return Character.toUpperCase(text.charAt(0)) + text.substring(1); }
}
