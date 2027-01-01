package dev.aicompanion.client;

import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.entity.CompanionWhereGoing;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;

/**
 * «Пойдём в деревню», «отведи меня к хижине ведьмы», «найди клад», «веди в пустыню» (CompanionBiomeWords) — the walk to a building or
 * a biome of the overworld (walk_heading to_…), and
 * «где ближайшая деревня?» — only the direction and how far. As with the other walks the whole phrase is the order: «не пойдём в
 * деревню», «в деревне был», «построй деревню» go to the model. A word that may mean several buildings gets one question, and the bare
 * answer to it («в пустыне») is taken for half a minute.
 */
public final class CompanionBuildingCommands {
    private static final String WALK = "companion work walk_heading 0 ";
    private static final String ASK = "companion " + CompanionWhereGoing.ACTION + " " + CompanionWhereGoing.BUILDING;
    private static final long ASKED_FOR = 30_000;

    record Noun(String item, String stem, Pattern words) { }
    static Noun noun(String item, String stem, String words) { return new Noun(item, stem, Pattern.compile("(?U)" + words)); }

    /** The first that fits wins: the closer name before the wider one. */
    private static final List<Noun> NOUNS = List.of(
            village("to_village_plains", "равнинн"), village("to_village_desert", "пустынн"), village("to_village_savanna", "саванн"),
            village("to_village_snowy", "(?:снежн|заснеженн)"), village("to_village_taiga", "(?:таежн|елов)"),
            noun("to_village_savanna", "деревн", "деревн(?:я|ю|е|и) саванны"),
            noun("to_village_desert", "деревн", "деревн(?:я|ю|е|и) в пустыне"), noun("to_village_snowy", "деревн", "деревн(?:я|ю|е|и) в снегах"),
            noun("to_village_taiga", "деревн", "деревн(?:я|ю|е|и) в тайге"), noun("to_village_savanna", "деревн", "деревн(?:я|ю|е|и) в саванне"),
            noun("to_village", "деревн", "(?:деревн(?:я|ю|е|и|ей)|деревушк(?:а|у|е|и)|деревеньк(?:а|у|е|и)|село|селу|села|поселени(?:е|ю|я)|поселок|поселку|жител(?:ям|ей|и))"),
            noun("to_swamp_hut", "ведьм", "(?:(?:хижин|избушк|изб|домик|дом)(?:а|у|е|ы|ой|ку)? (?:ведьмы|ведьм|на болоте)|ведьмин(?:а|у|ой)? (?:хижин|избушк|домик|дом)(?:а|у|е|ку)?|ведьм(?:а|е|у|ы))"),
            noun("to_jungle_pyramid", "джунгл", "(?:(?:храм|пирамид)(?:а|у|е|ы)? в джунглях|джунглев(?:ый|ому|ая|ую|ой) (?:храм|пирамид)(?:а|у|е|ы)?)"),
            noun("to_desert_pyramid", "пирамид", "(?:пустынн(?:ый|ому|ая|ую|ой) (?:храм|пирамид)(?:а|у|е|ы)?|(?:храм|пирамид)(?:а|у|е|ы)? в пустыне|пирамид(?:а|у|е|ы|ка|ку|ке))"),
            noun("to_igloo", "иглу", "иглу"),
            noun("to_mansion", "особняк", "(?:(?:лесн(?:ой|ому|ого) )?особняк(?:а|у|е|и|ов)?|лесн(?:ой|ому) дом(?:у)?)"),
            noun("to_outpost", "аванпост", "(?:аванпост(?:а|у|е|ы)?(?: разбойников| пиллагеров)?|(?:вышк|башн)(?:а|у|е|и) (?:разбойников|пиллагеров)|разбойник(?:ам|ов|и))"),
            noun("to_monument", "монумент", "(?:(?:(?:океанск|подводн|морск)(?:ий|ому|ая|ую|ой) )?монумент(?:а|у|е|ы)?|(?:океанск|подводн|морск)(?:ий|ому|ая|ую|ой) (?:храм|крепост)(?:а|у|е|ь|и)?)"),
            noun("to_shipwreck", "корабл", "(?:(?:(?:затонувш|разбит|потопленн|выброшенн|брошенн)(?:ий|ему|ому|ого|ый) )?корабл(?:ь|я|ю|и|ик|ику)|обломк(?:ам|и) корабля)"),
            noun("to_ocean_ruin", "руин", "(?:(?:подводн|океанск|морск)(?:ые|ым|ых) руин(?:ы|ам)?|руин(?:ы|ам) (?:под водой|в океане|на дне))"),
            noun("to_treasure", "клад", "(?:(?:зарыт(?:ый|ому|ые|ым) )?(?:клад(?:у|а|ы)?|сокровищ(?:е|у|а|ам)))"),
            noun("to_mineshaft", "шахт", "(?:(?:заброшенн(?:ая|ую|ой) )?шахт(?:а|у|е|ы))"),
            noun("to_trial_chambers", "испытан", "(?:(?:камер|зал|комнат)(?:а|у|е|ы|ам)? (?:испытаний|триалов)|испытательн(?:ая|ую|ой|ые|ым|ый|ому) (?:камер|зал|комнат)(?:а|у|е|ы|ам)?|триал(?:ам|ы)?(?: камер(?:ам|ы)?)?)"),
            noun("to_ancient_city", "древн", "(?:древн(?:ий|ему|его) город(?:у|а)?|город(?:у)? вардена|вардену)"),
            noun("to_trail_ruins", "руин", "(?:троп(?:а|у|е|ы) руин|руин(?:ы|ам)? троп(?:ы)?|археологическ(?:ие|им) раскоп(?:ки|кам))"),
            noun("to_ruined_portal", "портал", "(?:(?:разрушенн|сломанн|разбит)(?:ый|ому|ого) портал(?:у|а)?|руин(?:ы|ам) портала)"),
            noun("to_stronghold", "крепост", "подземн(?:ая|ую|ой) крепост(?:ь|и)"),
            noun("to_end_city", "город", "(?:город(?:у|а)? (?:края|эндера)|энд[- ]?сити)"),
            // Named whole it is still the walk by the eye (CompanionHeadingCommands); only the question is answered here.
            noun("stronghold", "крепост", "крепост(?:ь|и) (?:края|эндера)"),
            // Bare «крепость» to walk to is the older order (CompanionHeadingCommands, by the eye of ender); only the question is here.
            noun("fortress_here", "крепост", "крепост(?:ь|и)"),
            // Several buildings by one word: one question.
            noun("which temple", "храм", "храм(?:а|у|е|ы)?"), noun("which ruins", "руин", "руин(?:а|ы|ам)?"), noun("which city", "город", "город(?:а|у|е)?"));

    private static Noun village(String item, String kind) {
        return noun(item, "деревн", kind + "(?:ая|ую|ой) (?:деревн(?:я|ю|е|и)|деревушк(?:а|у|е|и))");
    }

    private static final String POLITE = "(?:(?:ну|а|и|давай|давайте|пожалуйста|тогда|слушай|ты|сейчас|теперь)[\\s,]+)*";
    private static final String GO = "(?:пойдем|пойдемте|пошли|пошлите|идем|идемте|пойди|иди|веди|поведи|отведи|проведи|проводи|своди|сходим|погнали|айда|двигаем|топаем)(?:[- ]ка)?";
    private static final String FIND = "(?:найди|найдем|поищи|поищем|ищи|отыщи)(?:[- ]ка)?";
    /** «Пойдём со мной в шахту» is no walk to a building: he is called along (CompanionLocalCommands follows). */
    private static final String US = "(?:\\s+(?:меня|нас|мне|нам))?";
    /** «Иди в город» is told to him about a place of the player's: a word of several buildings is not asked about then. */
    private static final Pattern GO_HIMSELF = Pattern.compile("(?U)\\b(?:иди|пойди)\\b");
    private static final String WHICHEVER = "(?:(?:ближайш\\p{L}+|какую-нибудь|какую нибудь|какой-нибудь|какой нибудь|эту|тот|нашу)\\s+)*";
    private static final String NEARBY = "(?:\\s+(?:рядом|поблизости|тут|здесь|пожалуйста|бро|находится))*";
    private static final Pattern ORDER = Pattern.compile("(?U)" + POLITE + "(?:" + GO + US + "\\s+(?:в|во|к|ко|на|до)|" + FIND + US + ")\\s+"
            + WHICHEVER + "(?<noun>.+?)" + NEARBY + "[\\s,.!]*");
    private static final Pattern QUESTION = Pattern.compile("(?U)" + POLITE
            + "(?:где|в какой стороне|далеко(?: ли)? до|покажи[\\s,]+где|подскажи[\\s,]+где|есть(?: ли)?)"
            + "(?:\\s+(?:тут|здесь|рядом|поблизости|у нас|находится|найти|искать|ближайш\\p{L}+|какая-нибудь|какой-нибудь))*\\s+(?<noun>.+?)" + NEARBY + "[\\s,.!?]*");
    private static final Pattern OTHER = Pattern.compile("(?U)" + POLITE + "(?:(?:" + GO + "|не эту[\\s,]+" + GO + "?)" + US + "\\s+)?"
            + "(?:в|во|к|ко|на) (?:друг(?:ую|ой|ому|ое|ие|им)|следующ(?:ую|ий|ему|ие))(?:\\s+(?<noun>.+?))?" + NEARBY + "[\\s,.!]*");
    private static final Pattern STOP = Pattern.compile("(?U)(?:(?:все|ладно|отбой|нет|стоп)[\\s,]+)*(?:(?:больше|никуда)(?: больше| никуда)?(?: мы)? не "
            + "(?:идем|пойдем|идти|веди|ведешь)|не веди(?: меня| нас)? (?:больше|никуда)|передумал(?:а)?(?: идти)?)(?: туда)?[\\s,.!]*");
    /** «Пошли в шахту» is going mining, the model's, as before; «найди шахту», «веди к шахте» are the walk to an abandoned one. */
    private static final Pattern MINING = Pattern.compile("(?U)(?:пошли|пошлите|пойдем|пойдемте|идем|идемте|иди|пойди|сходим|погнали|айда|двигаем|топаем)"
            + "(?:[- ]ка)?(?:\\s+(?:меня|нас))?\\s+в\\s+шахту\\b");
    /** «Нашу шахту», «в старую шахту»: the player's own mine or an old one they know, not an abandoned one of the map. */
    private static final Pattern OWN_MINE = Pattern.compile("(?U)\\b(?:наш|мо[юейя]|стар)\\p{L}*\\s+(?:стар\\p{L}+\\s+)?шахт");
    /** «В другой», «к другому», «передумал» say nothing of buildings unless a walk goes on or has just been: so long after the order. */
    private static final long WALKED_FOR = 20 * 60_000;
    /** The bare answer to «какой храм?»: word of the answer → building, by the question asked. */
    private static final Pattern ANSWER = Pattern.compile("(?U)" + POLITE + "(?:(?:" + GO + "|" + FIND + ")" + US + "\\s+)?(?:(?:в|во|к|ко|на|под) )?"
            + "(?<word>.+?)[\\s,.!]*");

    private final BooleanSupplier on;
    private String asked, askedPrefix;
    private long askedAt, walkedAt;

    public CompanionBuildingCommands(BooleanSupplier on) { this.on = on; }

    /** The client's own: the switch «Водить к постройкам»; a GameTest, whose server loads no settings of the client, passes its own. */
    public static CompanionBuildingCommands client() {
        return new CompanionBuildingCommands(() -> !OpenRouterConfig.SPEC.isLoaded() || OpenRouterConfig.LEAD_TO_BUILDINGS.get());
    }

    /** A GameTest starts with no walk ordered and nothing asked. */
    public void forget() { asked = null; walkedAt = 0; }

    /** The command for the phrase, or null. {@code rest}: lower case, ё as е, without his name; {@code markers}: names the player gave. */
    public String parse(String rest, List<String> markers) {
        // Switched off, the phrases are the model's, as before there was such a walk.
        if (!on.getAsBoolean()) return null;
        String command = match(rest, markers);
        if (command != null && command.startsWith(WALK)) walkedAt = System.currentTimeMillis();
        return command;
    }

    private String match(String rest, List<String> markers) {
        String pending = asked;
        boolean walked = System.currentTimeMillis() - walkedAt <= WALKED_FOR;
        asked = null;
        if (STOP.matcher(rest).matches() && (walked || !rest.contains("передумал"))) return "companion stop";
        var other = OTHER.matcher(rest);
        if (other.matches()) {
            String named = other.group("noun");
            if (named == null) return walked || rest.contains("другую") ? WALK + "to_other" : null;
            Noun noun = find(named);
            return noun == null || !noun.item().startsWith("to_") ? null : WALK + noun.item() + "_other";
        }
        var question = QUESTION.matcher(rest);
        var order = ORDER.matcher(rest);
        boolean only = question.matches();
        if ((only || order.matches() && !MINING.matcher(rest).find()) && !OWN_MINE.matcher(rest).find()) {
            String words = (only ? question : order).group("noun");
            Noun noun = find(words);
            // «Веди в джунгли» to «какой храм?» is the answer, not a walk into a biome: the question asked comes first.
            if (noun != null && noun.item().startsWith("to_biome_") && answerTo(pending, rest) != null) return answerTo(pending, rest);
            // «Иди к жителям» is told to him about the people by here, «иди в горы» to go himself: no walk across the map.
            if (noun != null && (words.contains("жител") || noun.item().startsWith("to_biome_")) && GO_HIMSELF.matcher(rest).find()) return null;
            // The player's own place of that name comes first («иди к даче»).
            if (noun != null && markers.stream().noneMatch(name -> names(name, noun.stem(), words))) {
                if (noun.item().startsWith("which ")) {
                    if (GO_HIMSELF.matcher(rest).find()) return null;
                    asked = noun.item().substring(6); askedPrefix = only ? ASK : WALK; askedAt = System.currentTimeMillis();
                    return ASK + noun.item();
                }
                if (only) return ASK + noun.item();
                return noun.item().startsWith("to_") ? WALK + noun.item() : null;
            }
        }
        return answerTo(pending, rest);
    }

    /** The command a bare answer to the pending question gives, or null. */
    private String answerTo(String pending, String rest) {
        if (pending == null || System.currentTimeMillis() - askedAt > ASKED_FOR) return null;
        var answer = ANSWER.matcher(rest);
        String item = answer.matches() ? answered(pending, answer.group("word")) : null;
        return item == null ? null : askedPrefix + item;
    }

    /** The marker is about these words: it has the building's stem, or is the very word said in another case («село»). */
    private static boolean names(String marker, String stem, String words) {
        String name = marker.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е');
        // «К хвойному лесу» names the marker «хвойный лес»; as many words as it has, so «лес» is not «тёмный лес».
        if (name.split(" ").length == words.split(" ").length
                && !dev.aicompanion.entity.CompanionMarkerNames.named(List.of(marker), words).isEmpty()) return true;
        return name.contains(stem) || Math.abs(words.length() - name.length()) <= 2
                && words.startsWith(name.substring(0, Math.min(name.length(), Math.max(3, name.length() - 1))));
    }

    private static String answered(String question, String word) {
        return switch (question) {
            case "temple" -> word.matches("(?U)(?:пустын\\p{L}+)(?: храм\\p{L}*)?") ? "to_desert_pyramid"
                    : word.matches("(?U)джунгл\\p{L}+(?: храм\\p{L}*)?") ? "to_jungle_pyramid"
                    : word.matches("(?U)(?:подводн|океан|морск|водой)\\p{L}*(?: храм\\p{L}*)?") ? "to_monument" : null;
            case "ruins" -> word.matches("(?U)(?:подводн|океан|морск|водой)\\p{L}*(?: руин\\p{L}*)?") ? "to_ocean_ruin"
                    : word.matches("(?U)(?:троп|археолог)\\p{L}*(?: руин\\p{L}*)?") ? "to_trail_ruins"
                    : word.matches("(?U)(?:разрушенн\\p{L}+ )?портал\\p{L}*") ? "to_ruined_portal" : null;
            case "city" -> word.matches("(?U)(?:древн\\p{L}+|землей)(?: город\\p{L}*)?") ? "to_ancient_city"
                    : word.matches("(?U)(?:край|края|эндер\\p{L}*)") ? "to_end_city" : null;
            default -> null;
        };
    }

    private static Noun find(String words) {
        String said = words.strip().replaceAll("\\s+", " ");
        for (Noun noun : NOUNS) if (noun.words().matcher(said).matches()) return noun;
        for (Noun noun : CompanionBiomeWords.NOUNS) if (noun.words().matcher(said).matches()) return noun;
        return null;
    }
}
