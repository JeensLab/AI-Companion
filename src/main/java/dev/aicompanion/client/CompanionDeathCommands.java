package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionPlayerDeaths;
import net.minecraft.core.GlobalPos;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Local questions and orders about the player's own saved death positions. */
final class CompanionDeathCommands {
    static final Set<String> ACTIONS = Set.of("recall_death", "guide_death", "offer_death_guide");
    static final String GUIDE_STATUS = "companion work death_guide_status 1";
    private static final String SINGLE_DEATH = "(?:умер(?:ла)?|погиб(?:ла)?|(?:с|по)дох(?:ла)?|помер(?:ла)?|утонул[а]?|разбил(?:ся|ась))";
    private static final String MEMORY_VERB = "(?:помнишь|вспомнишь|знаешь|запоминаешь|запомнил[а]?|записываешь|записал[а]?|пометил[а]?|сохранил[а]?|можешь вспомнить)";
    private static final String WHERE_I_DIED = "(?:(?:ты )?(?:не )?" + MEMORY_VERB + "(?: ли ты)? )?(?:где(?: именно)?|в каком месте) я ";
    private static final String REMEMBER = "(?: (?:ты )?" + MEMORY_VERB + ")?";
    private static final String NUMBER = "[1-9][0-9]?|один|одну|два|две|три|четыре|пять|шесть|семь|восемь|девять|десять";
    private static final String POINT_NUMBER = "(?:номер *|№ *)?(" + NUMBER + ")";
    private static final String AGO = "(" + NUMBER + ") (?:раз(?:а|ов)?|смерт(?:ь|и|ей)) (?:назад|до этого)";
    private static final String RECENT = "(?:(?:пред)?последн(?:ий|яя|юю|ей|ему|его)|прошл(?:ый|ая|ую|ой))";
    private static final String JUST_NOW = "(?:(?:прямо |буквально )?(?:толь?ко|ток) ч ?то|прямо сейчас|(?:совсем )?недавно)";
    private static final String BEFORE_LAST = "перед последн(?:им(?: разом)?|ей(?: смертью)?)";
    private static final String TIME = "(?:(?:в )?" + RECENT + " раз\\p{L}?|" + AGO + "|(?:вот )?" + JUST_NOW + ")";
    private static final String TAKE_ME = "(?:(?:можешь|сможешь) (?:отвести|провести|довести)|отведи|проведи|проводи|веди|доведи)(?: меня| нас)?";
    private static final String DEATH_SITE = "(?:на (?:то |" + RECENT + " )?место|к (?:тому |" + RECENT
            + " )?месту|до (?:того |" + RECENT + " )?места)";
    private static final Pattern QUESTION = Pattern.compile(WHERE_I_DIED + "(?:" + TIME + " )?"
            + "(?:умирал[а]?|" + SINGLE_DEATH + ")(?: " + TIME + ")?" + REMEMBER);
    private static final Pattern DEATH_FOLLOW_UP = Pattern.compile("(?:я )?" + SINGLE_DEATH + " (?:(?:да|ну|а) )*где" + REMEMBER);
    /** «К последней смерти», «где я умер», «к моим вещам»: said right after a death, with no «месту» in it (game 30.12). */
    private static final Pattern GUIDE_SHORT = Pattern.compile(TAKE_ME + " (?:(?:(?:к|до) (?:точк[еи] )?|на точку )(?:моей )?(?:" + RECENT
            + " )?(?:моей )?(?:смерти|гибели)|где я (?:" + TIME + " )?" + SINGLE_DEATH + "(?: " + TIME + ")?"
            + "|(?:к моим|до моих) (?:вещам|вещей|шмоткам|шмоток)|(?:к моему|до моего) (?:луту|лута|дропу|дропа))");
    private static final Pattern GUIDE_TO_WHERE = Pattern.compile(QUESTION.pattern() + " (?:и )?" + TAKE_ME + " туда"
            + "|" + TAKE_ME + " (?:туда|" + DEATH_SITE + ") " + QUESTION.pattern());
    private static final Pattern GUIDE_TO_DEATH = Pattern.compile(TAKE_ME + " " + DEATH_SITE + " (?:(?:моей )?(?:"
            + RECENT + " )?|" + RECENT + " моей )(?:смерти|гибели)(?: " + POINT_NUMBER + ")?");
    private static final String WALK = "(?:иди|идем|пошли|пойдем)";
    private static final Pattern GUIDE_BY_NUMBER = Pattern.compile("(?:" + TAKE_ME + " (?:на (?:точку )?|к (?:точке )?)|"
            + WALK + " (?:на точку |к точке ))" + POINT_NUMBER);
    private static final String LOOT = "(?:лута|вещей|добра)";
    private static final String DEAREST_POINT = "(?:" + TAKE_ME + "|" + WALK + ") (?:к самой (?:дорогой|ценной|жирной) (?:точке|смерти)"
            + "|на самую (?:дорогую|ценную|жирную) точку)";
    private static final Pattern GUIDE_TO_DEAREST = Pattern.compile(DEAREST_POINT);
    /** «Где больше лута» says nothing of deaths: ours only right after the list of them. */
    private static final Pattern GUIDE_TO_LOOT = Pattern.compile("(?:" + TAKE_ME + "|" + WALK + ") (?:туда )?где (?:больше всего|больше) " + LOOT);
    private static final Pattern WHERE_MOST = Pattern.compile("где (?:у меня )?(?:больше всего|больше) " + LOOT
            + "|(?:какая|где) (?:тут )?самая (?:дорогая|ценная|жирная)(?: точка)?");
    private static final String CHOICE_INTRO = "(?:(?:меня интересует|я про|да) )?(?:вот )?";
    private static final String CHOICE_NOUN = "(?:раз\\p{L}?|смерть|гибель)";
    private static final Pattern DEATH_CHOICE = Pattern.compile(CHOICE_INTRO + "(?:(?:в )?(?:сам(?:ый|ая|ую) )?"
            + RECENT + "(?: " + CHOICE_NOUN + ")?|" + AGO
            + "|(?:(?:тот|та|то) (?:что|который|которая|которое)(?: был[ао]?)? )?" + BEFORE_LAST
            + "|(?:я )?(?:" + JUST_NOW + "(?: " + SINGLE_DEATH + ")?|" + SINGLE_DEATH + " " + JUST_NOW + "))");
    private static final Pattern NUMBER_CHOICE = Pattern.compile(POINT_NUMBER);
    private static final List<String> ORDINALS = List.of("перв", "втор", "трет", "четверт", "пят", "шест", "седьм", "восьм", "девят", "десят");
    private static final Pattern ORDINAL_CHOICE = Pattern.compile(CHOICE_INTRO + "(?:в )?(" + String.join("|", ORDINALS)
            + ")(?:ый|ой|ий|ую|ью|ом|ем|ая|ья)(?: " + CHOICE_NOUN + ")?(?: по счету)?");
    private static final Pattern DEATHS_AGO = Pattern.compile(AGO);
    private static final Pattern BEFORE_LAST_WORDS = Pattern.compile(BEFORE_LAST);
    private static final Pattern JUST_NOW_WORDS = Pattern.compile(JUST_NOW);
    private static final Set<String> ACCEPT_GUIDE = Set.of("да", "давай", "веди", "отведи", "пошли", "да веди", "да отведи",
            "давай веди", "давай отведи", "веди туда", "отведи меня туда", "отведи туда", "хочу", "ага", "конечно", "согласен",
            "согласна", "го", "погнали", "ну го", "ну погнали", "да го", "да погнали");
    private static final Set<String> DECLINE_GUIDE = Set.of("нет", "нет спасибо", "не надо", "не хочу", "не веди", "неа", "не сейчас");
    private static final Pattern ASKS_TO_GUIDE = Pattern.compile("(?:ну )?(?:(?:че|что) )?(?:ты )?(?:меня )?"
            + "(?:отведешь|проведешь|поведешь)(?: меня)?(?: туда)?");
    private static final Pattern DEATH_WORD = Pattern.compile("(?U)\\b(?:" + SINGLE_DEATH
            + "|умирал[а]?|смерт\\p{L}*|гибел\\p{L}*|погиб\\p{L}*|утон\\p{L}*)\\b");
    private static final Pattern ASK_ABOUT_RECORD = Pattern.compile("(?:а )?(?:ты )?(?:не )?(?:запомнил|записал|помнишь) координаты");
    private static final Pattern CLARIFICATION = Pattern.compile("(?:а )?(?:в ?смысле|как это|что (?:ты )?имеешь в виду)");
    private static final String LATIN_KEYS = "`qwertyuiop[]asdfghjkl;'zxcvbnm,.";
    private static final String RUSSIAN_KEYS = "ёйцукенгшщзхъфывапролджэячсмитьбю";

    private CompanionDeathCommands() { }

    static String route(String rest, List<GlobalPos> choices) {
        String words = choiceWords(rest);
        if (GUIDE_TO_WHERE.matcher(words).matches() || GUIDE_SHORT.matcher(words).matches()) return select("guide_death", Math.max(1, deathRank(words)), choices);
        var explicit = GUIDE_TO_DEATH.matcher(words);
        if (explicit.matches())
            return select("guide_death", explicit.group(1) == null ? Math.max(1, deathRank(words)) : pointNumber(explicit.group(1)), choices);
        if (QUESTION.matcher(words).matches()) {
            int rank = deathRank(words);
            return rank == 0 ? "companion work recall_death 1" : select("offer_death_guide", rank, choices);
        }
        if (DEATH_FOLLOW_UP.matcher(words).matches()) return "companion work recall_death 1";
        if (GUIDE_TO_DEAREST.matcher(words).matches()) return dearest("guide_death");
        if (choices.isEmpty()) return null;
        var followUp = GUIDE_BY_NUMBER.matcher(words);
        if (followUp.matches()) return select("guide_death", pointNumber(followUp.group(1)), choices);
        if (GUIDE_TO_LOOT.matcher(words).matches()) return dearest("guide_death");
        if (WHERE_MOST.matcher(words).matches()) return dearest("offer_death_guide");
        String corrected = choiceWords(russianKeys(rest));
        if (rest.indexOf('?') < 0 && (ACCEPT_GUIDE.contains(words) || ACCEPT_GUIDE.contains(corrected)))
            return "companion work recall_death 1";
        int rank = choiceRank(words);
        if (rank == 0 && !corrected.equals(words)) rank = choiceRank(corrected);
        return rank == 0 ? null : select("offer_death_guide", rank, choices);
    }

    private static int choiceRank(String words) {
        if (DEATH_CHOICE.matcher(words).matches()) return deathRank(words);
        var ordinal = ORDINAL_CHOICE.matcher(words);
        if (ordinal.matches()) return ORDINALS.indexOf(ordinal.group(1)) + 1;
        var number = NUMBER_CHOICE.matcher(words);
        return number.matches() ? pointNumber(number.group(1)) : 0;
    }

    static boolean mentionsDeath(String text) { return DEATH_WORD.matcher(text).find(); }

    static boolean asksToGuide(String text) {
        return ASKS_TO_GUIDE.matcher(words(text.toLowerCase(Locale.ROOT).replace('ё', 'е'))).matches();
    }

    static String answer(String text, GlobalPos offered) {
        if (offered == null) return null;
        if (asksToGuide(text)) return select("guide_death", 1, List.of(offered));
        if (text.indexOf('?') >= 0) return null;
        String reply = words(text);
        String corrected = words(russianKeys(text));
        if (ACCEPT_GUIDE.contains(reply) || ACCEPT_GUIDE.contains(corrected)) return select("guide_death", 1, List.of(offered));
        return DECLINE_GUIDE.contains(reply) || DECLINE_GUIDE.contains(corrected) ? "companion work decline_death_guide 1" : null;
    }

    /** An elliptical question about coordinates refers to a death only while that topic is active. */
    static boolean asksAboutRecord(String text) {
        String normalized = text.toLowerCase(Locale.ROOT);
        if (ASK_ABOUT_RECORD.matcher(words(normalized)).matches()) return true;
        String keys = normalized.strip().replaceFirst("[.!?]+$", "");
        return ASK_ABOUT_RECORD.matcher(words(russianKeys(keys))).matches();
    }

    private static String russianKeys(String keys) {
        var russian = new StringBuilder(keys.length());
        for (int i = 0; i < keys.length(); i++) {
            char key = keys.charAt(i);
            int index = LATIN_KEYS.indexOf(key);
            russian.append(index >= 0 ? RUSSIAN_KEYS.charAt(index) : key);
        }
        return russian.toString();
    }

    static boolean asksForClarification(String text) {
        return CLARIFICATION.matcher(words(text.toLowerCase(Locale.ROOT))).matches();
    }

    private static String words(String text) { return text.replaceAll("(?U)[\\s,.!?;:…—<>«»()]+", " ").strip(); }

    private static String choiceWords(String text) {
        return words(text).replaceFirst("^(?:(?:а|ну|так|давай|пожалуйста|слушай|скажи|подскажи) )+", "")
                .replaceFirst(" пожалуйста$", "").replace("послдедн", "последн").replace("послдн", "последн");
    }

    private static int deathRank(String words) {
        var ago = DEATHS_AGO.matcher(words);
        // The last death is first. Two deaths before it is the third entry.
        if (ago.find()) return pointNumber(ago.group(1)) + 1;
        if (words.contains("предпоследн") || BEFORE_LAST_WORDS.matcher(words).find()) return 2;
        return words.contains("последн") || words.contains("прошл") || JUST_NOW_WORDS.matcher(words).find() ? 1 : 0;
    }

    private static String dearest(String action) {
        return "companion work " + action + " 1 " + CompanionPlayerDeaths.DEAREST;
    }

    private static String select(String action, int number, List<GlobalPos> choices) {
        String command = "companion work " + action + " " + number;
        if (choices.isEmpty()) return command;
        return command + " " + (number <= choices.size() ? CompanionPlayerDeaths.key(choices.get(number - 1)) : "unlisted");
    }

    private static int pointNumber(String word) {
        return switch (word) {
            case "один", "одну" -> 1;
            case "два", "две" -> 2;
            case "три" -> 3;
            case "четыре" -> 4;
            case "пять" -> 5;
            case "шесть" -> 6;
            case "семь" -> 7;
            case "восемь" -> 8;
            case "девять" -> 9;
            case "десять" -> 10;
            default -> Integer.parseInt(word);
        };
    }
}
