package dev.aicompanion.client;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Which thing each «всё» and each number of a request is said of (PR #471): the things by their Russian nouns and variant
 * adjectives, each with the amount beside it. What is not recognised here is asked about, never guessed.
 */
final class CompanionThingAmounts {
    /** An amount of a mention: a number, the whole of it, or none said. */
    static final int ALL = 0, NONE = -1;

    /** A thing by the end or a part of its id, and the words that name it. A tool is read before its material. */
    private static final String[][] NOUNS = {
            {"_pickaxe$", "кирк[ауи]|кирок"}, {"_axe$", "топор(?:а|ы|ов)?"}, {"_sword$", "меч(?:а|и|ей)?"}, {"_shovel$", "лопат[ауы]?"},
            {"_planks$", "доск[ауи]|досок"}, {"_log$|^logs$", "бревн[оа]|бревен"}, {"_log$|^logs$", "дерев(?:о|а)"}, {":stick$", "палк[ауи]|палок|палоч\\p{L}+"},
            {":torch$", "факел\\p{L}*"}, {"_ore$", "руд[ауые]?"}, {":(?:iron_ingot|raw_iron|iron_ore)$", "желез(?:о|а|у|ом)"},
            {":(?:gold_ingot|raw_gold|gold_ore)$", "золот(?:о|а|у|ом)"}, {":(?:copper_ingot|raw_copper|copper_ore)$", "мед(?:ь|и|ью)"},
            {"coal$", "уг(?:оль|ля|лей|лю)"}, {":diamond$", "алмаз(?:а|ы|ов)?"}, {":emerald$", "изумруд(?:а|ы|ов)?"},
            {":lapis_lazuli$", "лазурит(?:а|ы|ов)?"}, {":redstone$", "редстоун(?:а|у)?"}, {":quartz$", "кварц(?:а|у)?"},
            {":cobblestone$", "булыжник(?:а|ов)?"}, {":(?:cobble)?stone$|^stone$", "камень|камня|камни|камней"}, {":dirt$", "земл[яюи]|земли"},
            {":gunpowder$", "порох(?:а|у)?"}, {":arrow$", "стрел[ауы]?"}, {":flint$", "кремень|кремня|кремни|кремней"},
            {"_wool$", "шерсть|шерсти"}, {":bread$", "хлеб(?:а|ов)?"}, {"^food$", "ед[ауы]"}};
    private static final String ENDING = "(?:ый|ий|ой|ая|яя|ое|ее|ые|ие|ых|их|ую|юю|ого|его|ому|ым|им|ыми|ими|ом)";
    /** The adjective that tells two things of one noun apart, and the part of the id it stands for. */
    private static final String[][] VARIANTS = {
            {"oak_", "дубов"}, {"birch_", "березов"}, {"spruce_", "елов"}, {"jungle_", "тропическ|джунглев"}, {"acacia_", "акациев"},
            {"mangrove_", "мангров"}, {"cherry_", "вишнев"}, {"wooden_", "деревянн"}, {"stone_", "каменн"}, {"iron_", "железн"},
            {"gold", "золот"}, {"diamond_", "алмазн"}, {"netherite_", "незеритов"}, {"copper_", "медн"}, {"raw_", "сыр"},
            {"charcoal", "древесн"}};
    private static final Pattern TOKEN = Pattern.compile("(?U)\\d+|\\p{L}+|[,.;:!?]");
    /** Where the amount of one thing stops being the next one's. */
    private static final Pattern BOUNDARY = Pattern.compile("(?U)[,.;:!?]|и|а|но|потом|затем");
    private static final Pattern SOURCE = Pattern.compile("(?U)\\bиз (?:всех|всего|всей)(?: \\p{L}+(?:ых|их))? \\p{L}+");
    /** What a craft eats is no thing of the plan: «все брёвна в доски», «всё железо на мечи». Logs are never made. */
    private static final Pattern MATERIAL = Pattern.compile("(?U)\\b(?:все|всю|весь) (?:бревна|дерево|\\p{L}+(?= (?:в|на) ))");

    /** A thing named in the words: its noun (-1: «все берёзовые»), its variants and the amount beside it. */
    record Mention(int noun, List<String> variants, int amount) {
        /** How closely it names this item; 0 when it does not. */
        int fits(String item) {
            if (noun >= 0 && !is(item, noun) || !variants.stream().allMatch(item::contains)) return 0;
            return (noun >= 0 ? 1 : 0) + 2 * variants.size();
        }
    }

    private CompanionThingAmounts() { }

    private static boolean is(String item, int noun) { return Pattern.compile(NOUNS[noun][0]).matcher(item).find(); }

    /** The words for an item as one alternation; null when it has none here. */
    static String nameOf(String item) {
        List<String> names = new ArrayList<>();
        for (int noun = 0; noun < NOUNS.length; noun++) if (is(item, noun)) names.add(NOUNS[noun][1]);
        return names.isEmpty() ? null : String.join("|", names);
    }

    static boolean namesAThing(String piece) {
        for (String[] noun : NOUNS) if (Pattern.compile("(?U)\\b(?:" + noun[1] + ")\\b").matcher(piece).find()) return true;
        return false;
    }

    private static int noun(String word) {
        for (int noun = 0; noun < NOUNS.length; noun++) if (word.matches("(?U)" + NOUNS[noun][1])) return noun;
        return -1;
    }

    private static String variant(String word) {
        for (String[] variant : VARIANTS) if (word.matches("(?U)(?:" + variant[1] + ")" + ENDING)) return variant[0];
        return null;
    }

    /**
     * The things of {@code words} (lower case, amounts as digits). An amount stands before its thing or, with no thing after
     * it, behind it; «из всех брёвен доски» is all the planks.
     */
    static List<Mention> mentions(String words, boolean craft) {
        List<Mention> found = new ArrayList<>();
        List<String> variants = new ArrayList<>();
        int amount = NONE, inPiece = 0;
        String value = SOURCE.matcher(words).replaceAll("все");
        var tokens = TOKEN.matcher((craft ? MATERIAL.matcher(value).replaceAll("все") : value) + " .");
        while (tokens.find()) {
            String word = tokens.group();
            if (BOUNDARY.matcher(word).matches()) {
                if (!variants.isEmpty() && amount != NONE) found.add(new Mention(-1, List.copyOf(variants), amount));
                else if (amount != NONE && !found.isEmpty() && found.getLast().amount() == NONE)
                    found.set(found.size() - 1, new Mention(found.getLast().noun(), found.getLast().variants(), amount));
                // «Доски дубовые»: the adjective behind its noun.
                else if (!variants.isEmpty() && inPiece > 0) {
                    var last = found.removeLast();
                    var both = new ArrayList<>(last.variants()); both.addAll(variants);
                    found.add(new Mention(last.noun(), both, last.amount()));
                }
                variants.clear();
                amount = NONE; inPiece = 0;
            } else if (word.matches("\\d+")) amount = (int) Math.max(1, Math.min(Long.parseLong(word), CompanionPlanCodec.MAX_CRAFT));
            else if (word.matches("все|всю|весь")) { if (amount == NONE) amount = ALL; }
            else if (noun(word) >= 0) {
                found.add(new Mention(noun(word), List.copyOf(variants), amount));
                variants.clear();
                amount = NONE; inPiece++;
            } else if (variant(word) != null) variants.add(variant(word));
        }
        return found;
    }

    /**
     * Whether the words bear out every whole stock of these steps of one verb: each item of several is named with exactly its
     * count, and a single one is not left beside another thing's «всё».
     */
    static boolean bornOut(String words, List<PlannedAction> steps) {
        List<String> items = steps.stream().map(PlannedAction::item).distinct().toList();
        if (steps.stream().noneMatch(step -> step.count() == PlannedAction.ALL_CARRIED)) return true;
        List<Mention> mentions = mentions(words, "craft_item".equals(steps.getFirst().type()));
        boolean every = words.matches("(?sU).*\\b(?:все|всю|весь|всех|всего|всей)\\b.*"), digit = words.matches("(?s).*\\d.*");
        if (!every && !digit) return true; // «сколько влезет», «да»: nothing to be confused
        for (String item : items) {
            int best = mentions.stream().mapToInt(mention -> mention.fits(item)).max().orElse(0);
            var amounts = mentions.stream().filter(mention -> best > 0 && mention.fits(item) == best).map(Mention::amount).distinct().toList();
            int count = steps.stream().filter(step -> step.item().equals(item)).mapToInt(PlannedAction::count).sum();
            if (items.size() == 1) {
                if (count != PlannedAction.ALL_CARRIED || amounts.contains(ALL)) continue;
                if (mentions.stream().anyMatch(mention -> mention.amount() == ALL && mention.fits(item) == 0)) return false;
                if (best == 0 && every && digit) return false;
                continue;
            }
            if (amounts.size() != 1) return false;
            int said = amounts.getFirst();
            // A thing named with no amount takes the model's one piece or zero.
            if (said == NONE ? count > 1 : said != count) return false;
        }
        return true;
    }
}
