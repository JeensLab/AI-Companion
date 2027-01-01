package dev.aicompanion.client;

import java.util.regex.Pattern;

/** Orders for things by name: water, obsidian, item orders, all-visible blocks and the hand-over of what a step brings. */
final class WorkItemCommands {
    private WorkItemCommands() { }

    /** Buckets of water fetched at most without the model: a stack of empty buckets. */
    private static final int MAX_WATER = 16;
    private static final Pattern WATER = Pattern.compile("^(?:(принеси|дай|набери)( мне)?(?: (?:ведро|ведра|ведер))? воды(?: в (?:ведро|ведра))?( и (?:принеси|дай|отдай)(?: мне)?)?"
            + "|(сходи) за водой|наполни (?:ведро|ведра)(?: водой)?)$");

    private static final Pattern FOR_ME = Pattern.compile("(?U)\\bмне\\b");

    /**
     * «Наруби мне дров», «накопай мне камня», «добудь мне железа», «переплавь мне железо», «сделай мне кровать»: the word says whose it is, so
     * the command gets " give" as the water and the crafts do. «Нам», «себе» and no word at all leave it with him, as before.
     * ponytail: an order of several things in one command (every ore, every metal) is not handed over; give each step its own gift when asked for.
     */
    static String forMe(String command, String text) {
        if (command == null || !command.startsWith("companion work ") || !FOR_ME.matcher(text.toLowerCase(java.util.Locale.ROOT)).find()) return command;
        String[] parts = command.split(" ");
        return parts.length == 5 && (gift(parts[2], parts[4]) != null || "obtain_item".equals(parts[2]) && dev.aicompanion.entity.CompanionBeds.ANY.equals(parts[4]))
                ? command + " give" : command;
    }

    /**
     * The hand-over of what such a step brings: all that came into the bag by it, however little, not his own from before. Null for any other step.
     * «Stone» is the kind, so that cobbled deepslate and blackstone are handed over as cobblestone is.
     */
    public static PlannedAction gift(String step, String item) {
        String brought = switch (step) {
            case "gather_wood" -> "logs";
            case "gather_stone" -> "stone";
            case "gather_loose" -> item;
            case "mine_ore" -> {
                var kind = item.contains(",") ? null : dev.aicompanion.entity.CompanionOre.Kind.of(item);
                yield kind == null ? null : net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(kind.drop).toString();
            }
            case "smelt_items" -> switch (item) {
                case "minecraft:raw_iron", "minecraft:raw_gold", "minecraft:raw_copper" -> item.replace("raw_", "") + "_ingot";
                case "minecraft:sand" -> "minecraft:glass";
                case "minecraft:cobblestone" -> "minecraft:stone";
                default -> null;
            };
            case "brew_potions" -> dev.aicompanion.entity.CompanionPotion.giftOf(item);
            default -> null;
        };
        return brought == null ? null : new PlannedAction("give_items", 0, PlannedAction.JUST_MADE, brought);
    }

    /**
     * «Принеси воды», «набери мне ведро воды», «набери воды»: "companion work obtain_item N minecraft:water_bucket",
     * with " give" when the water is for the player («принеси», «дай», «сходи за водой», «мне», «…и отдай»). Null for anything else,
     * which is the model's: «во все вёдра» (only the server knows his buckets), «сколько сможешь», more than {@link #MAX_WATER}.
     * «Набери всю воду» is "companion work fill_bucket 0": as many as his empty buckets, counted by the server.
     */
    public static String water(String text, String name) {
        String value = WorkPhrases.plain(text, name).replaceAll("\\s+", " ");
        if (value.matches("^(?:набери|набирай)(?:-?ка)? (?:всю воду|воду всю)(?: в (?:ведро|ведра))?$")
                || value.matches("^(?:наполни|заполни)(?:-?ка)? все(?: пустые)? (?:ведра|ведер)(?: (?:водой|воды))?$"))
            return "companion work fill_bucket " + PlannedAction.ALL_CARRIED + " minecraft:water_bucket";
        var said = CompanionNumbers.parse(value);
        String rest = said.rest();
        // A missing amount can mean one bucket. A number parsed as zero or an uncounted plural cannot.
        if (said.count() == 0 && (!rest.equals(value) || rest.matches("(?U).*\\b(?:ведра|ведер)\\b.*"))) return null;
        int count = said.count() == 0 ? 1 : said.count();
        var water = WATER.matcher(rest);
        if (!water.matches() || count < 1 || count > MAX_WATER) return null;
        boolean give = "принеси".equals(water.group(1)) || "дай".equals(water.group(1)) || water.group(2) != null || water.group(3) != null || water.group(4) != null;
        return "companion work obtain_item " + count + " minecraft:water_bucket" + (give ? " give" : "");
    }

    /** Obsidian got without the model at most (a stack) and when no number is said (a portal's frame without its corners). */
    private static final int MAX_OBSIDIAN = 64, OBSIDIAN = 10;
    private static final Pattern OBSIDIAN_ORDER = Pattern.compile("^(?:добудь|накопай|выкопай|сделай|набери)(?: (?:блоков|блока|блок|штук|штуки))? обсидиана?$");

    /**
     * «Добудь обсидиан», «накопай 5 обсидиана»: "companion work obtain_item N minecraft:obsidian", ten when no number is
     * said. Null for anything else, which is the model's: «принеси», «и …», «0», more than {@link #MAX_OBSIDIAN}.
     */
    public static String obsidian(String text, String name) {
        String value = WorkPhrases.plain(text, name).replaceAll("\s+", " ");
        var said = CompanionNumbers.parse(value);
        // Nothing taken out of what was said: no number at all, so ten («блок» alone is one); a «0» taken out is no order of one.
        int count = said.rest().equals(value) ? ((" " + value + " ").contains(" блок ") ? 1 : OBSIDIAN) : said.count();
        if (!OBSIDIAN_ORDER.matcher(said.rest()).matches() || count < 1 || count > MAX_OBSIDIAN) return null;
        return "companion work obtain_item " + count + " minecraft:obsidian";
    }

    /**
     * The verbs of an order for a thing by name: «добудь тыкву», «сорви блок тыквы», «принеси мне 2 тыквы», «достань бочку»,
     * «раздобудь забор», «сломай калитку» — and the verbs of making: «сделай забор», «скрафти калитку», «смастери доски».
     * The thing is one or two words — «блок тыквы», «золотой блок» — and the words after it are the ones that only say where
     * to look. Anything else in the phrase («и вернись», «потом домой») is no plain order of one thing: the model's.
     */
    private static final Pattern ANY_ORDER = Pattern.compile("^(?:(?<verb>(?:до|да)будь(?:ка)?|раздобудь(?:ка)?|сломай(?:ка)?|разбей|ломай|выломай"
            + "|накопай|выкопай|сорви|нарви|принеси|притащи|дай"
            + "|сделай|скрафти|смастери|создай|изготовь))"
            + "(?: мне| нам| себе)?\\s+(?:(?<measure>блоков|блока|блок|штук|штуки|шт)\\s+)?(?<thing>\\p{L}+(?: (?!рядом\\b|поблизости\\b|с земли\\b|с дерева\\b|тут\\b|здесь\\b)\\p{L}+)?)"
            + "(?:\\s+(?:рядом|поблизости|с земли|с дерева|тут|здесь))?$", Pattern.UNICODE_CHARACTER_CLASS);

    /** «Принеси», «дай»: the thing is for the player, not only for his bag. */
    private static final java.util.Set<String> GIVING = java.util.Set.of("принеси", "дай", "притащи");
    /** «Сделай», «скрафти», «смастери»: the thing is made, not taken from the world. */
    private static final java.util.Set<String> MAKING = java.util.Set.of("сделай", "скрафти", "смастери", "создай", "изготовь");

    /**
     * «Добудь тыкву», «сорви блок тыквы», «принеси мне 2 тыквы», «сломай вишнёвый забор»: the thing by
     * the name the game shows, whatever it is — the registry answers ({@link dev.aicompanion.entity.CompanionItemLookup}),
     * never a list here, so a mod's own thing answers to its own name too. The order is the same obtain path obsidian and the
     * ore take (obtain_item), never a sentence of the model that leaves nothing done.
     *
     * The order is answered by the world first, whatever it names: a fence, a stair, a slab, wool or glass that stands about
     * him is broken and picked up, and only a thing that is nowhere in the search box is crafted (CompanionObtain). The word
     * «блок» is no part of that rule — it only asks for the block OF a thing («блок лазурита» is the lapis block, not the
     * lapis) — and a bare kind («забор») names the whole group by the game's own tag, so any member of it that stands answers
     * the order. «Сломай» and «раздобудь» are mining orders like «добудь»: only «принеси» and «дай» add the hand-over after it.
     *
     * «Сделай», «скрафти», «смастери» are the making: the thing is crafted, never taken from the
     * world, and a bare kind is made as the member of it the chain can make of what he carries (CompanionEvents).
     *
     * Null when the verb is none of these or the registry cannot name the thing («кура», «тухлое мясо»): then the model
     * decides, as for every name it knows better.
     */
    public static String itemOrder(String text, String name, java.util.function.Function<net.minecraft.world.item.Item, String> names) {
        String value = WorkPhrases.plain(text, name).replace("-ка", "ка").replaceAll("\\s+", " ").trim();
        // «Все/всю» is no plain order of one item: the model decides how many and what lies about the player's build.
        if (value.matches("(?sU).*\\b(все|всё|всю)\\b.*")) return null;
        var said = CompanionNumbers.parse(value);
        if (said.count() == CompanionNumbers.UNCLEAR) return null;
        var order = ANY_ORDER.matcher(said.rest());
        if (!order.matches()) return null;
        String measure = order.group("measure");
        String thing = order.group("thing");
        String id;
        // «Блок лазурита» is the lapis block, not the lapis its own break gives: the measure word asks for the block of the
        // thing, and only when no block answers the name is the thing itself the answer («блок тыквы» is the pumpkin).
        if (measure != null && measure.startsWith("блок")) {
            id = dev.aicompanion.entity.CompanionItemLookup.blockFor(thing, names);
            if (id == null) id = named(thing, names);
        } else id = named(thing, names);
        if (id == null) return null;
        // One when no number is said, a stack for «сколько сможешь», a few for «побольше»; more than a stack is the model's,
        // which splits it into steps of a stack each.
        int count = WorkPhrases.amount(said.count(), 1, 64, 8);
        if (count < 1 || count > 64) return null;
        boolean making = MAKING.contains(order.group("verb"));
        // «Сделай доски» is still the model's: only the two clear making kinds name a group on a make order.
        if (making && id.startsWith("#") && !java.util.Set.of("#minecraft:fences", "#minecraft:fence_gates").contains(id)) return null;
        // «Сделай седло» names a thing the game has no recipe of: the model decides it, not a craft step that cannot run.
        if (making && !id.startsWith("#") && !dev.aicompanion.entity.CompanionCraftCosts.supportsCraft(id, count)) return null;
        lastItem = id;
        // «Сломай доски»: the planks that stand, a build's too; «добудь доски» leaves the builds (CompanionBag.available).
        if (ALL_VERBS.contains(order.group("verb")) && planks(id)) return "companion work obtain_item " + count + " " + id + " near_player " + PlannedAction.STANDING;
        return "companion work " + (making ? "craft_item" : "obtain_item") + " " + count + " " + id
                + (!making && GIVING.contains(order.group("verb")) ? " give" : "");
    }

    /** Planks by group tag or item: a breaking order takes the ones that stand, a making or bringing order does not. */
    static boolean planks(String id) {
        if (id.startsWith("#")) return id.equals("#minecraft:planks");
        return new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(id))).is(net.minecraft.tags.ItemTags.PLANKS);
    }

    /** The thing by its name: a group («забор» — every fence) when the game's own tag names exactly that group, else one item. */
    private static String named(String thing, java.util.function.Function<net.minecraft.world.item.Item, String> names) {
        String group = dev.aicompanion.entity.CompanionItemLookup.groupFor(thing, names);
        if (group != null) return group;
        // «Дубовую калитку»: a kind word the game's names do not answer, and the member of it the species word names.
        String member = dev.aicompanion.entity.CompanionItemLookup.memberFor(thing, names);
        if (member != null) return member;
        // A bare material word is the block of it: no item is named «аметист», and what a player means by the word is the
        // amethyst block that stands in the world — never the budding amethyst, which gives nothing when broken, nor a shard
        // («добудь аметист» must not answer «С этим пока не справился» over the block that stood there).
        String block = dev.aicompanion.entity.CompanionItemLookup.blockOfWord(thing, names);
        if (block != null) return block;
        // Only the exact name the game shows (or its word forms): no approximate guess («дерево» is no
        // «Деревянный меч», «корова» no spawn egg, «портал» no End portal frame). The model decides the rest.
        if (dev.aicompanion.entity.CompanionItemLookup.exactly(thing, names).isEmpty()) return null;
        return dev.aicompanion.entity.CompanionItemLookup.itemFor(thing, names);
    }

    /** The verbs of an order for every block of a kind, and the words that only fill the phrase. */
    private static final java.util.Set<String> ALL_VERBS = java.util.Set.of("сломай", "сломайка", "разбей", "ломай", "выломай");
    private static final java.util.Set<String> ALL_WORDS = java.util.Set.of("все", "всё", "такие", "такой", "такая", "такое",
            "эти", "этот", "это", "что", "видишь", "найдешь", "мне", "нам", "себе", "рядом", "поблизости", "тут", "здесь", "и", "же");
    private static final java.util.Set<String> ALL_MEASURES = java.util.Set.of("блоков", "блока", "блок", "блоки", "штук", "штуки", "шт");
    /** The thing the last item order named: «все такие блоки» names no thing of its own. */
    private static String lastItem;

    /**
     * «Все такие блоки добудь что видишь», «все заборы сломай», «добудь все заборы»: every block of the kind
     * the phrase names — or of the last item order, when the words only say «такие» — that stands in his search box, as one
     * order. The count is {@link dev.aicompanion.entity.CompanionWork#ALL_VISIBLE}, which the server resolves against the
     * world, so no number is guessed here and none is invented. Null for anything else, which is the model's.
     */
    public static String allItems(String text, String name, java.util.function.Function<net.minecraft.world.item.Item, String> names) {
        String value = WorkPhrases.plain(text, name).replace("-ка", "ка").replaceAll("\\s+", " ").trim();
        if (value.matches("(?sU).*\\b(не|нельзя|нет)\\b.*")) return null;
        java.util.List<String> tokens = java.util.List.of(value.split(" "));
        if (!tokens.contains("все") && !tokens.contains("всё")) return null;
        var said = CompanionNumbers.parse(value);
        if (said.count() == CompanionNumbers.UNCLEAR) return null;
        String verb = null;
        StringBuilder thing = new StringBuilder();
        for (String word : said.rest().split(" ")) {
            if (ALL_VERBS.contains(word)) { if (verb != null) return null; verb = word; }
            else if (ALL_WORDS.contains(word) || ALL_MEASURES.contains(word)) continue;
            else thing.append(thing.isEmpty() ? "" : " ").append(word);
        }
        String words = thing.toString();
        if (verb == null || words.split(" ").length > 2) return null;
        // «Собери всё» is no «все такие блоки»: the demonstrative word is required for the last item order.
        boolean demonstrative = tokens.contains("такие");
        if (words.isEmpty() && !demonstrative) return null;
        String id = words.isEmpty() ? lastItem : named(words, names);
        if (words.isEmpty()) lastItem = null;
        if (id == null) return null;
        if (!words.isEmpty()) lastItem = id;
        return "companion work obtain_item " + dev.aicompanion.entity.CompanionWork.ALL_VISIBLE + " " + id;
    }
}
