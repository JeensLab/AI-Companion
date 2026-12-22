package dev.aicompanion.client;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Which thing each «всё» and each number of a request is said of (PR #471). The check looks for a provable contradiction
 * between the words and the plan, not for every word: what the words do not speak against passes, a whole stock that may be
 * read two ways is asked about.
 */
final class CompanionThingAmounts {
    /** An amount of a mention: a number, the whole of it, or none said. */
    static final int ALL = 0, NONE = -1;

    /** A thing by a part of its id, and the words that name it. */
    private static final String[][] NOUNS = {
            {"_pickaxe$", "кирк[ауи]|кирок"}, {"_axe$", "топор(?:а|ы|ов)?"}, {"_sword$", "меч(?:а|и|ей)?"}, {"_shovel$", "лопат[ауы]?"},
            {"_planks$", "доск[ауи]|досок"}, {"_log$|^logs$", "бревн[оа]|бревен"}, {"_log$|^logs$", "дерев(?:о|а)"}, {":stick$", "палк[ауи]|палок|палоч\\p{L}+"},
            {":torch$", "факел\\p{L}*"}, {":(?:iron_ingot|raw_iron|iron_ore)$", "желез(?:о|а|у|ом)"},
            {":(?:gold_ingot|raw_gold|gold_ore)$", "золот(?:о|а|у|ом)"}, {":(?:copper_ingot|raw_copper|copper_ore)$", "мед(?:ь|и|ью)"},
            {"coal$", "уг(?:оль|ля|лей|лю)"}, {":diamond$", "алмаз(?:а|ы|ов)?"}, {":emerald$", "изумруд(?:а|ы|ов)?"},
            {":lapis_lazuli$", "лазурит(?:а|ы|ов)?"}, {":redstone$", "редстоун(?:а|у)?"}, {":quartz$", "кварц(?:а|у)?"},
            {":cobblestone$", "булыжник(?:а|ов)?"}, {":(?:cobble)?stone$|^stone$", "камень|камня|камни|камней"}, {":dirt$", "земл[яюи]|земли"},
            {":(?:red_)?sand$", "пес(?:ок|ка|ку)"}, {":gravel$", "грави(?:й|я|ю)"}, {":obsidian$", "обсидиан(?:а|у)?"}, {"glass", "стекл(?:о|а|у)"},
            {":gunpowder$", "порох(?:а|у)?"}, {":arrow$", "стрел[ауы]?"}, {":bow$", "лук(?:а|и|ов)?"}, {":flint$", "кремень|кремня|кремни|кремней"},
            {":feather$", "перо|пера|перья|перьев"}, {":bone$", "кост(?:ь|и|ей)"}, {":string$", "нит(?:ь|и|ки|ок|ей)"}, {":leather$", "кож(?:а|и|у)"},
            {":egg$", "яйц[оа]|яиц"}, {"ender_pearl$", "жемч\\p{L}+"}, {"bucket$", "ведр[оа]|ведер"}, {"_wool$", "шерсть|шерсти"},
            {":bread$", "хлеб(?:а|ов)?"}, {"apple$", "яблок(?:о|а|и)?"}, {":wheat$", "пшениц[ауы]"}, {"_seeds$", "семя|семена|семян"},
            {":carrot$", "морков\\p{L}*"}, {"potato$", "картош\\p{L}+|картофел\\p{L}+"}, {":chest$", "сундук(?:а|и|ов)?"},
            {":crafting_table$", "верстак(?:а|и|ов)?"}, {":furnace$", "печь|печку|печки|печей"},
            // Words for a group of things: «всё» said with one is said of each thing of the group.
            {"^food$|bread$|apple$|carrot$|potato$|beef$|porkchop$|chicken$|mutton$|rabbit$|cod$|salmon$|melon_slice$|cookie$", "ед[ауы]"},
            {"^food$|meat$|beef$|porkchop$|chicken$|mutton$|rabbit$", "мяс(?:о|а|у)"},
            {"_(?:helmet|chestplate|leggings|boots)$", "брон[яюи]"}, {"_ingot$", "слит(?:ок|ка|ков|ки)"},
            {"_ore$|:raw_(?:iron|gold|copper)$", "руд[ауые]?"}, {"_block$", "блок(?:а|и|ов)?"}};
    private static final int FIRST_GROUP = NOUNS.length - 6;
    private static final String ENDING = "(?:ый|ий|ой|ая|яя|ое|ее|ые|ие|ых|их|ую|юю|ей|ого|его|ому|ым|им|ыми|ими|ом)";
    /** The adjective that tells two things of one noun apart, and the part of the id it stands for. */
    private static final String[][] VARIANTS = {
            {"oak_", "дубов"}, {"birch_", "березов"}, {"spruce_", "елов"}, {"jungle_", "тропическ|джунглев"}, {"acacia_", "акациев"},
            {"mangrove_", "мангров"}, {"cherry_", "вишнев"}, {"wooden_", "деревянн"}, {"stone_", "каменн"}, {"iron_", "железн"},
            {"gold", "золот"}, {"diamond_", "алмазн"}, {"netherite_", "незеритов"}, {"copper_", "медн"}, {"raw_", "сыр"},
            {"charcoal", "древесн"}, {"white_", "бел"}, {"black_", "черн"}, {"red_", "красн"}, {"blue_", "син"}, {"green_", "зелен"},
            {"yellow_", "желт"}, {"brown_", "коричнев"}, {"gray_", "сер"}};
    /** «Пять штук», «до 5»: beside a number these say nothing of the thing. */
    private static final Pattern UNIT = Pattern.compile("(?U)штук[уи]?|шт|куск\\p{L}*|но|только|не|больше|более|максимум|мне|нужно|надо|хватит|достаточно");
    private static final Pattern TOKEN = Pattern.compile("(?U)\\d+|\\p{L}+|[,.;:!?]");
    /** Between two things of one enumeration, and what ends it. */
    private static final Pattern JOINT = Pattern.compile(",|и"), BREAK = Pattern.compile("(?U)[.;:!?]|а|но|потом|затем");
    private static final Pattern SOURCE = Pattern.compile("(?U)\\bиз (?:всех|всего|всей)(?: \\p{L}+(?:ых|их))? \\p{L}+");
    /** What a craft eats is no thing of the plan: «все брёвна в доски», «всё сырое железо в блоки». Logs are never made. */
    static final Pattern MATERIAL = Pattern.compile("(?U)\\b(?:все|всю|весь)(?: \\p{L}+(?:ые|ие|ое|ее|ую|юю|ый|ий|ой))?"
            + " (?:бревна|дерево|\\p{L}+(?= (?:в|на) ))");
    /** Words that name no thing: the verbs of an order and what goes with them. */
    private static final Pattern NO_THING = Pattern.compile("(?U)отда\\p{L}*|дай\\p{L}*|давай|передай\\p{L}*|выдай|подай|скин\\p{L}*|кинь|принес\\p{L}*|гони|верни"
            + "|забер\\p{L}*|забирай|возьми\\p{L}*|взять|достань|достать|вытащ\\p{L}*|выгреб\\p{L}*|сделай\\p{L}*|сделать|скрафт\\p{L}*"
            + "|мне|нам|себе|пожалуйста|тогда|сюда|быстро|олег\\p{L}*|что|есть|у|тебя|там|лежит");
    /** «Из сундука» is where, not what. */
    private static final Pattern PLACE = Pattern.compile("(?U)\\b(?:из|в|во|со?) (?:\\p{L}+ )?(?:сундук|печ|бочк)\\p{L}*");

    /**
     * A thing said in the words: its noun row (-1: an adjective alone, «всю чёрную»; -2: a word not known here), its variants,
     * the amount beside it and the enumeration it stands in. {@code behind}: the amount came after the thing.
     */
    record Mention(int noun, List<String> variants, int amount, int list, boolean behind) {
        /** How closely it names this item; 0 when it does not. */
        int fits(String item) {
            if (noun == -2 || noun >= 0 && !is(item, noun) || !variants.stream().allMatch(item::contains)) return 0;
            return (noun < 0 ? 0 : noun < FIRST_GROUP ? 2 : 1) + 4 * variants.size();
        }

        private Mention with(int said) { return new Mention(noun, variants, said, list, true); }
    }

    private CompanionThingAmounts() { }

    private static boolean is(String item, int noun) { return Pattern.compile(NOUNS[noun][0]).matcher(item).find(); }

    private static int noun(String word) {
        for (int noun = 0; noun < NOUNS.length; noun++) if (word.matches("(?U)" + NOUNS[noun][1])) return noun;
        return -1;
    }

    /** Whether the word is a thing or a variant of one known here. */
    static boolean names(String word) { return noun(word) >= 0 || variant(word) != null; }

    private static String variant(String word) {
        for (String[] variant : VARIANTS) if (word.matches("(?U)(?:" + variant[1] + ")" + ENDING)) return variant[0];
        return null;
    }

    /** One thing, amount or unknown word between two joints. */
    private record Piece(int noun, List<String> variants, int amount) {
        static final int AMOUNT = -3, ADJECTIVE = -1, OTHER = -2, VERB = -4;
    }

    /** The things of {@code words} (lower case, amounts as digits). «Из всех брёвен доски» is all the planks. */
    static List<Mention> mentions(String words, boolean craft) {
        String value = SOURCE.matcher(PLACE.matcher(words).replaceAll(" ")).replaceAll("все");
        if (craft) value = MATERIAL.matcher(value).replaceAll("все");
        List<Mention> found = new ArrayList<>();
        List<Piece> piece = new ArrayList<>();
        int list = 0;
        var tokens = TOKEN.matcher(value + " .");
        while (tokens.find()) {
            String word = tokens.group();
            boolean breaks = BREAK.matcher(word).matches();
            if (breaks || JOINT.matcher(word).matches()) {
                read(piece, list, found);
                piece.clear();
                if (breaks) list++;
            } else if (word.matches("\\d+")) piece.add(new Piece(Piece.AMOUNT, null, (int) Math.max(1, Math.min(Long.parseLong(word), CompanionPlanCodec.MAX_CRAFT))));
            else if (word.matches("все|всю|весь")) piece.add(new Piece(Piece.AMOUNT, null, ALL));
            else if (noun(word) >= 0) piece.add(new Piece(noun(word), null, NONE));
            else if (variant(word) != null) piece.add(new Piece(Piece.ADJECTIVE, List.of(variant(word)), NONE));
            else if (!UNIT.matcher(word).matches()) piece.add(new Piece(NO_THING.matcher(word).matches() ? Piece.VERB : Piece.OTHER, null, NONE));
        }
        return found;
    }

    private static void read(List<Piece> piece, int list, List<Mention> found) {
        var said = piece.stream().filter(part -> part.noun != Piece.OTHER && part.noun != Piece.VERB).toList();
        // «Железа 5 золото всё»: begun by a thing and ended by an amount, each amount is of the thing on its left.
        boolean behind = said.size() > 2 && said.getFirst().noun >= 0 && said.getLast().noun == Piece.AMOUNT
                && said.stream().filter(part -> part.noun >= 0).count() > 1;
        List<String> variants = new ArrayList<>();
        int amount = NONE, first = found.size();
        boolean other = false, verb = false; // «…, 5 дай мне» is an order of its own, not the number of the thing before
        for (Piece part : piece) {
            if (part.noun == Piece.AMOUNT) {
                if (behind && found.size() > first && found.getLast().amount == NONE) found.set(found.size() - 1, found.getLast().with(part.amount));
                else if (part.amount != ALL || amount == NONE) amount = part.amount; // «все 5» is five
            } else if (part.noun == Piece.ADJECTIVE) variants.addAll(part.variants);
            else if (part.noun == Piece.OTHER) other = true;
            else if (part.noun == Piece.VERB) verb = true;
            else {
                // «Все слитки железа»: the unit word gives way to the thing it counts.
                if (amount == NONE && variants.isEmpty() && found.size() > first && NOUNS[found.getLast().noun][0].equals("_ingot$"))
                    amount = found.removeLast().amount;
                found.add(new Mention(part.noun, List.copyOf(variants), amount, list, false));
                variants.clear();
                amount = NONE;
            }
        }
        Mention last = found.isEmpty() ? null : found.getLast();
        boolean named = found.size() > first;
        if (!variants.isEmpty() && amount != NONE) found.add(new Mention(-1, List.copyOf(variants), amount, list, false));
        else if (!variants.isEmpty() && named) { // «доски дубовые»
            variants.addAll(last.variants);
            found.set(found.size() - 1, new Mention(last.noun, List.copyOf(variants), last.amount, list, last.behind));
        } else if (amount != NONE && named && last.amount == NONE) found.set(found.size() - 1, last.with(amount));
        // A piece of an amount alone belongs to the thing before it: «железо, 5 штук», «…, не больше 5».
        else if (amount != NONE && !named && !other && !(verb && last != null && last.amount == ALL) && last != null && last.list == list && (last.amount == NONE || last.amount == ALL && amount != ALL))
            found.set(found.size() - 1, last.with(amount));
        // A word not known here may be a thing: with its amount, or with none.
        else if (amount != NONE || other && !named) found.add(new Mention(-2, List.of(), amount, list, false));
    }

    /** The amounts the words say of this very item: of the mentions that name it most closely; empty when none names it. */
    static List<Integer> said(List<Mention> mentions, String item) {
        int best = mentions.stream().mapToInt(mention -> mention.fits(item)).max().orElse(0);
        var amounts = mentions.stream().filter(mention -> best > 0 && mention.fits(item) == best).map(Mention::amount).distinct().toList();
        return amounts.size() > 1 ? amounts.stream().filter(amount -> amount != NONE).toList() : amounts;
    }

    /** Whether this number is said only of something else: of another known thing, or beside the item named with no amount. */
    static boolean ofAnother(List<Mention> mentions, String item, int number) {
        var carriers = mentions.stream().filter(mention -> mention.amount == number).toList();
        return !carriers.isEmpty() && carriers.stream().noneMatch(mention -> mention.fits(item) > 0)
                && (said(mentions, item).equals(List.of(NONE)) || carriers.stream().allMatch(mention -> mention.noun >= 0));
    }

    /** Whether «всё» reaches a thing named with no amount: said earlier in its enumeration, or at the very end of it. */
    private static boolean reaches(List<Mention> mentions, int at) {
        int list = mentions.get(at).list;
        for (int i = at - 1; i >= 0 && mentions.get(i).list == list; i--) if (mentions.get(i).amount != NONE) return mentions.get(i).amount == ALL;
        for (int i = at + 1; i < mentions.size() && mentions.get(i).list == list; i++) {
            Mention next = mentions.get(i);
            if (next.amount != NONE) return next.amount == ALL && next.behind && (i + 1 == mentions.size() || mentions.get(i + 1).list != list);
        }
        return false;
    }

    /** The items of these steps of one verb whose amount the words speak against; empty when no whole stock is in doubt. */
    static List<String> disputed(String words, List<PlannedAction> steps) {
        if (steps.stream().noneMatch(step -> step.count() == PlannedAction.ALL_CARRIED)) return List.of();
        boolean every = words.matches("(?sU).*\\b(?:все|всю|весь|всех|всего|всей)\\b.*"), digit = words.matches("(?s).*\\d.*");
        if (!every && !digit) return List.of(); // «сколько влезет», «да»: nothing to be confused
        boolean craft = "craft_item".equals(steps.getFirst().type());
        List<String> items = steps.stream().map(PlannedAction::item).distinct().toList();
        // One thing to craft and one «всё»: that one is its material, «из всех слитков железа блоки».
        if (craft && items.size() == 1 && Pattern.compile("(?U)\\b(?:все|всю|весь|всех|всего|всей)\\b").matcher(words).results().count() == 1) return List.of();
        List<Mention> mentions = mentions(words, craft);
        List<String> wrong = new ArrayList<>(), unnamed = new ArrayList<>();
        for (String item : items) {
            int count = steps.stream().filter(step -> step.item().equals(item)).mapToInt(PlannedAction::count).sum();
            var amounts = said(mentions, item);
            if (amounts.isEmpty()) unnamed.add(item);
            else if (amounts.size() > 1) wrong.add(item);
            else if (amounts.getFirst() != NONE) {
                if (amounts.getFirst() != count) wrong.add(item);
            } else if (count == PlannedAction.ALL_CARRIED && java.util.stream.IntStream.range(0, mentions.size())
                    .noneMatch(at -> mentions.get(at).fits(item) > 0 && reaches(mentions, at))) wrong.add(item);
        }
        // Things not known here are held to what is left of the words.
        boolean elsewhere = mentions.stream().anyMatch(mention -> mention.amount == ALL && mention.noun != -2 && items.stream().noneMatch(item -> mention.fits(item) > 0));
        var strange = java.util.stream.IntStream.range(0, mentions.size()).filter(at -> mentions.get(at).noun == -2).boxed().toList();
        var left = strange.stream().map(at -> mentions.get(at).amount).filter(amount -> amount != NONE).toList();
        // A whole stock of one of them: its own «всё», or one that reaches it, or no amount said anywhere to take it from.
        boolean takesAll = strange.isEmpty() ? !elsewhere : left.contains(ALL)
                || strange.stream().anyMatch(at -> mentions.get(at).amount == NONE && reaches(mentions, at))
                || mentions.stream().allMatch(mention -> mention.amount == NONE);
        var counts = unnamed.stream().map(item -> steps.stream().filter(step -> step.item().equals(item)).mapToInt(PlannedAction::count).sum()).toList();
        boolean mixed = counts.stream().distinct().count() > 1 && counts.contains(PlannedAction.ALL_CARRIED);
        for (int i = 0; i < unnamed.size(); i++) {
            int count = counts.get(i);
            boolean fits = count == PlannedAction.ALL_CARRIED ? takesAll
                    : count == 1 || left.stream().allMatch(amount -> amount == ALL) || left.contains(count);
            if (mixed || !fits) wrong.add(unnamed.get(i));
        }
        return wrong;
    }
}
