package dev.aicompanion.client;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** «Сломай печку», «разбей бочку и дай мне»: the standing block by name and its hand-over. */
final class WorkBreakCommands {
    private WorkBreakCommands() { }

private static final Pattern BREAK = Pattern.compile("(?U)^(?:сломай|разбей|разломай)(?:-?ка)?\\s+(.+)$");
    private static final String AIMED_DIG = "(?:копай|покопай|капай|копни|добывай|добудь|пробивай|пробей)";
    private static final String AIMED_GAZE = "(?:я )?(?:показываю|смотрю)";
    private static final String AIMED_HERE = "(?:(?:вот )?(?:тут|здесь|в этом месте)"
            + "|(?:(?:(?:там|туда) )?куда|(?:там )?где) " + AIMED_GAZE + ")";
    private static final String AIMED_ADDRESS = "олежа|бро|брат|братан";
    private static final Pattern BREAK_TARGET = Pattern.compile(
            "(?:(?:а|ну|давай|пожалуйста|" + AIMED_ADDRESS + ") )*"
                    + "(?:(?:" + AIMED_DIG + "|выкопай|сломай|разбей) (?:(?:вот )?этот блок|блок (?:вот )?этот|блок на который " + AIMED_GAZE + ")"
                    + "|" + AIMED_DIG + " " + AIMED_HERE + "|" + AIMED_HERE + " " + AIMED_DIG + "|копай по моей метке)"
                    + "(?: (?:пожалуйста|" + AIMED_ADDRESS + "))*");

    static boolean breakTarget(String text, String name) {
        String words = WorkPhrases.plain(text, name).replaceAll("[,\\s]+", " ").strip();
        String address = name == null ? "" : name.toLowerCase(Locale.ROOT).replace('ё', 'е').strip();
        if (!address.isEmpty() && words.endsWith(" " + address)) words = words.substring(0, words.length() - address.length() - 1);
        return BREAK_TARGET.matcher(words).matches();
    }
    /** «…и отдай мне», «, дай его мне»: the block is to be handed over after. */
    static final Pattern BREAK_GIVE = Pattern.compile("(?U)^(.*?)[,\\s]+(?:и\\s+)?(?:отдай|дай|передай|подай)(?:\\s+(?:мне|нам|его|ее|её|их|это|все|всё))*$");
    private static final Pattern BREAK_FILLER = Pattern.compile("(?U)\\b(?:вон|ту|тот|эту|этот|ближайш\\p{L}*|стоящ\\p{L}*|рядом|тут|здесь|пожалуйста|мне|нам|себе)\\b");
    private static final Pattern BREAK_NOUN = Pattern.compile("(?U)\\p{L}+(?: \\p{L}+){0,2}");
    private static final java.util.Set<String> MANY = java.util.Set.of("один", "одну", "одна", "одно", "два", "две", "три", "четыре", "пять", "шесть", "семь", "восемь", "девять", "десять",
            "пару", "пара", "несколько", "много", "все", "всё", "каждую", "каждый");
    private static final java.util.Set<String> PREPOSITIONS = java.util.Set.of("в", "во", "из", "на", "с", "со", "к", "по", "для", "под", "за", "от", "до", "и");

    /**
     * «Сломай печку», «разбей верстак и отдай мне», «разбей бочку и дай мне» (BRKBK): the block the name says (by the game's names, as
     * «подбери»), broken where it stands: "companion work break_block 1 minecraft:furnace", with " give" when it is to be handed over.
     * Null for anything else, which is the model's: a number («две печки»), a place («в сундук»), a name no block answers to. The other
     * phrases with these verbs («разбей огород», «убери вещи в сундук») are read before this, in {@link #parse}.
     */
    public static String breakBlock(String text, String name, java.util.function.Function<net.minecraft.world.item.Item, String> names) {
        var verb = BREAK.matcher(WorkPhrases.plain(text, name).replaceAll("\\s+", " "));
        if (!verb.matches()) return null;
        String rest = verb.group(1).trim();
        var give = BREAK_GIVE.matcher(rest);
        boolean toPlayer = give.matches();
        if (toPlayer) rest = give.group(1).trim();
        // One block: a number, «все», «пару» leave it to the model. (CompanionNumbers is no help here: it reads «верстак» as a stack.)
        if (rest.matches("(?U).*\\d.*") || java.util.Arrays.stream(rest.split(" ")).anyMatch(MANY::contains)) return null;
        String noun = BREAK_FILLER.matcher(rest).replaceAll(" ").replaceAll("\\s+", " ").trim().replaceAll("(?U)\\bпечк\\p{L}*", "печь");
        if (!BREAK_NOUN.matcher(noun).matches() || java.util.Arrays.stream(noun.split(" ")).anyMatch(PREPOSITIONS::contains)) return null;
        // Only a name that is the block's own: «кровать», «дверь», «доски» name many blocks, and which one is the model's to ask about.
        var found = dev.aicompanion.entity.CompanionItemLookup.resolve(noun, names);
        if (found.isEmpty()) return null;
        String exact = names.apply(found.getFirst()).toLowerCase(Locale.ROOT).replace('ё', 'е');
        if (!exact.equals(noun) && !(exact.length() == noun.length() && exact.startsWith(noun.substring(0, noun.length() - 1)))) return null;
        String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(found.getFirst()).toString();
        var key = net.minecraft.resources.ResourceLocation.parse(id);
        if (!net.minecraft.core.registries.BuiltInRegistries.BLOCK.containsKey(key) || key.getPath().equals("air")) return null;
        return "companion work break_block 1 " + id + (toPlayer ? " give" : "");
    }
}
