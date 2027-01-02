package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionPet;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Common unambiguous work requests also function when the language model is unavailable. */
public final class CompanionWorkCommands {
    private CompanionWorkCommands() { }

    /** Whether the player is in the fight with the End's dragon: the client goes by the dragon's bar; tests set their own. */
    public static volatile java.util.function.BooleanSupplier dragonFight = () -> false;

    /** Whether the long goal under way, or else the one put aside, is the dragon's; set the same way. */
    public static volatile java.util.function.BooleanSupplier dragonGoal = () -> false;

    /** Whether a companion near the player stands guard, set the same way: a bare «хватит» ends a guard and nothing else. */
    public static volatile java.util.function.BooleanSupplier guardingNear = () -> false;
    /** The look itself, the client's supplier and a GameTest alike. */
    public static boolean guards(net.minecraft.world.level.Level level, net.minecraft.world.phys.Vec3 player) {
        return !level.getEntitiesOfClass(dev.aicompanion.entity.CompanionEntity.class, net.minecraft.world.phys.AABB.ofSize(player, 128, 128, 128),
                companion -> companion.isProtecting()
                        || companion.getActivityForAi().startsWith(dev.aicompanion.entity.CompanionPost.ON_POST)).isEmpty();
    }
    /** The switch «Прикрывать щитом по просьбе», on where the client's settings are not loaded; tests set their own. */
    public static volatile java.util.function.BooleanSupplier shieldCoverOn =
            () -> !dev.aicompanion.OpenRouterConfig.SPEC.isLoaded() || dev.aicompanion.OpenRouterConfig.SHIELD_COVER.get();
    /** Whether a frame of the End stands near the player: the client looks round him in its world; tests set their own. */
    public static volatile java.util.function.BooleanSupplier endFrameNear = () -> false;
    /** Whether the player is somewhere else than the Nether, set the same way. */
    public static volatile java.util.function.BooleanSupplier outsideNether = () -> false;
    /** The same of a lit or open portal by the player, for «заходи первым». */
    public static volatile java.util.function.BooleanSupplier portalNear = () -> false;
    /** A tool the player threw him waits to be judged or has just gone back, and the switch is on: «оставь себе» is about it. */
    public static volatile java.util.function.BooleanSupplier giftOpen = () -> false;

    /** Said for politeness or haste, they change neither an order nor a ban. */
    private static final String POLITE = "пожалуйста|пж|плиз|спасибо|ка|ну|окей|ок|ладно|хорошо|слушай|эй|олежа|бро|брат|братан|теперь|сейчас|щас";

    /** Fillers of an order of either work: how fast, how politely, and that it is all of it. */
    static final String MANNER = "не мешкая|не спеша|не торопясь|не торопись|будь добра?|будь другом|прямо сейчас|прямо|побыстрее|поскорее|дружище"
            + "|без остатка|целиком|полностью|подчистую|до конца|до последнего|" + POLITE + "|так|иди|пойди|сходи|быстро|быстренько|медленно|потихоньку|спокойно";

    /** What «сплавь всё железо» and «не плавь» are said with (CompanionWholeWork). */
    static final CompanionWholeWork SMELT = new CompanionWholeWork(
            "сплавь|переплавь|расплавь|выплавь|плавь|поплавь|пережги|переплавляй|сплавляй|пожарь|зажарь|поджарь|жарь"
                    // «Закинь всё железо в печку», «поставь жариться всё мясо»: putting into a furnace orders the same.
                    + "|(?:закинь|кинь|положи|брось|поставь|загрузи|отправь)(?=.* (?:в (?:\\p{L}+ )?(?:печь|печку|печки)|плавиться|жариться) )",
            "сплавить|переплавить|расплавить|выплавить|плавить|переплавлять|пережечь|пожарить|зажарить|поджарить|жарить",
            // «Не пережарь», «не сожги» ask for care, they forbid nothing.
            "\\p{L}*плав(?:ь|ьте|ить|ляй\\p{L}*)|(?:по|под|за)?жар(?:ь|ьте|ить)|жги(?:те)?",
            "в (?:(?:большой|своей|ближайшей|доменной) )?(?:печь|печку|печи|печке|печах|печках)|из (?:сумки|инвентаря|рюкзака)"
                    + "|(?:что|какое|которое|сколько) (?:у тебя(?: есть)?(?: (?:в сумке|в инвентаре))?|есть(?: (?:в сумке|в инвентаре))?|в сумке|в инвентаре)"
                    + "|у тебя|в сумке|в инвентаре|плавиться|жариться|в слитки|на слитки|в стекло|в камень|" + MANNER,
            POLITE + "|олег",
            "Новую плавку не начинаю. Если печи ещё заняты мной, скажи «стоп».",
            java.util.List.of(
                    smelted("(?:(?:сырое|сырого|рудное|рудного) )?(?:железо|железа)|желез(?:у|ом|е|к\\p{L}+|як\\p{L}+)", ".*iron.*", "minecraft:raw_iron"),
                    smelted("(?:(?:сырое|сырого|рудное|рудного) )?(?:золото|золота)|золот(?:у|ом|е|ишк\\p{L}+)", ".*gold.*", "minecraft:raw_gold"),
                    smelted("(?:(?:сырую|сырой) )?(?:медь|меди)|медью", ".*copper.*", "minecraft:raw_copper"),
                    smelted("пес(?:ок|ка|ку|ком)", "(red_)?sand|glass", "minecraft:sand"),
                    smelted("булыжник\\p{L}*", "cobblestone|stone", "minecraft:cobblestone"),
                    smelted("(?:(?:сырое|сырого) )?(?:мясо|мяса)|мясом", ".*(meat|beef|porkchop|chicken|mutton|rabbit|cod|salmon).*",
                            dev.aicompanion.entity.CompanionGame.ANY_MEAT)));

    private static CompanionWholeWork.Thing smelted(String named, String planned, String item) {
        return new CompanionWholeWork.Thing(named, planned, java.util.List.of(item));
    }

    /**
     * What «всю руду» and «не копай» are said with: the kinds as they are named, and «руда», all of them. «Собери», «набери»,
     * «достань» are no orders here: «всё железо» after them may lie on the ground or in a chest. A furnace, a bag or a chest said
     * beside the ore is no filler: that is a work of its own.
     */
    static final CompanionWholeWork ORE = new CompanionWholeWork(
            "добудь|добудьте|дабудь|добывай|добывайте|накопай|накопайте|выкопай|выкопайте|копай|копайте|покопай|копни|вскопай|откопай|выкапывай|накапывай"
                    + "|наковыряй|выковыряй|наколи|наколите|выруби|вырубай|выдолби|долби",
            "добыть|добуть|добывать|накопать|выкопать|копать|покопать|выкапывать|накапывать|наковырять|выковырять|наколоть|вырубить|вырубать|выдолбить|долбить",
            // No perfective infinitive: «железа не добыть» says it can not be got.
            "(?:вы|на|по|с|вс)?копа(?:й|йте)|копать|копни|копните|(?:вы|на)капыва(?:й|йте|ть)|добудь|добудьте|добывай|добывайте|добывать"
                    + "|(?:вы|на)ковыря(?:й|йте)|ковырять|долби|долбите|долбить|выруби|вырубай|вырубать",
            // Where it lies and what he sees of it, and cautions: none changes what or how much is dug.
            "(?:что|какую|какая|какое|какие|которую|которая|которое|которые|сколько)(?: ты)?(?: (?:тут|здесь|там|рядом))? (?:видишь|увидишь|найдешь|видно|есть)"
                    + "(?: (?:тут|здесь|там|рядом|поблизости|вокруг))?|там лава(?: осторожно)?|осторожно лава|берегись лавы|не лезь в лаву|не упади(?: в лаву)?"
                    + "|не сгори|не умри|не стой|хватит стоять|не спеши|не ленись|аккуратно|осторожно|поаккуратнее|аккуратнее|осторожнее"
                    + "|рядом|поблизости|вокруг|в округе|тут|здесь|со стен|в (?:этой )?(?:пещере|шахте|стене)"
                    + "|до последнего блока|до единого|без исключения|ничего не (?:оставляй|пропусти|пропускай)|ты|олежка|олежек|" + MANNER,
            POLITE + "|олег",
            "Копать не начинаю. Если я ещё копаю, скажи «стоп».",
            java.util.List.of(
                    ore("coal", "уголь|угля|уголек|уголька|угольки|угольков", "угольн", "угля"),
                    ore("iron", "железо|железа", "железн", "железа"),
                    ore("copper", "медь|меди", "медн", "меди"),
                    ore("lapis", "лазурит|лазурита|лазуриты|лазуритов", "лазуритов", "лазурита"),
                    ore("gold", "золото|золота", "золот", "золота"),
                    ore("redstone", "редстоун|редстоуна|редстоуны|(?:красный|красного) (?:камень|камня)", "редстоунов", "редстоуна"),
                    // «Алмаз» alone is also a name: «добудь всё железо, алмаз» calls him.
                    ore("diamond", "алмаза|алмазы|алмазов|алмазики|алмазиков|(?<=весь )алмаз", "алмазн", "алмазов"),
                    ore("emerald", "изумруд|изумруда|изумруды|изумрудов", "изумрудн", "изумрудов"),
                    ore("quartz", "кварц|кварца", "кварцев", "кварца"),
                    // «Руду» of no kind, after the kinds: «руду железа», «угольную руду» are theirs.
                    new CompanionWholeWork.Thing("(?:полезные )?ископаемые|руду|руды|руда", ".*_ore",
                            java.util.Arrays.stream(dev.aicompanion.entity.CompanionOre.Kind.values()).map(kind -> "minecraft:" + kind.key() + "_ore").toList())));

    /** A kind of ore: its own names, its adjective with «руда», «руда» with its genitive. */
    private static CompanionWholeWork.Thing ore(String kind, String names, String adjective, String genitive) {
        String ore = "(?:руду|руды|руда)";
        return new CompanionWholeWork.Thing(adjective + "(?:ую|ой|ая|ые|ых) " + ore + "|" + ore + " " + genitive + "|" + names,
                kind + "_ore", java.util.List.of("minecraft:" + kind + "_ore"));
    }

    /** A line of a ban of our own, of either work. */
    static boolean answers(String text) { return SMELT.answers(text) || ORE.answers(text); }

    private static final String HERE = "(?:рядом|поблизости|вокруг|в округе|тут|здесь|со стен|в этой|в пещере|в стене)";
    /**
     * Diamonds said to lie here or to be seen: the word of it comes right after them and what is listed with them, a comma only
     * before «что видишь». Anywhere else («ты тут?», «не стой тут», «уголь тут не трогай») it may be about something else. «В
     * шахте» is not one: they are searched for down there.
     */
    private static final Pattern DIAMONDS_IN_SIGHT = Pattern.compile("алмаз\\p{L}*(?: руд\\p{L})?(?: и (?:вс\\p{L}+ )?\\p{L}+(?: руду)?)*(?: все)?"
            + "(?: " + HERE + "|,? (?:что|сколько|как\\p{L}+|котор\\p{L}+)(?: ты)?(?: (?:там|найдешь|есть))? (?:" + HERE + "|видишь|увидишь|видно))");

    /** «Добудь всю руду», understood whole: all of each kind named, without the model; null for any other phrase. */
    static String mineAll(String text, String name) {
        var items = ORE.whole(text, name);
        if (items.isEmpty()) return null;
        String lower = text.toLowerCase(java.util.Locale.ROOT);
        // Diamonds named themselves, not by «руду», are the search of them down the mine, read as before; «все алмазы рядом» is
        // the ore in sight.
        if (items.contains("minecraft:diamond_ore") && lower.contains("алмаз") && !DIAMONDS_IN_SIGHT.matcher(lower.replace('ё', 'е')).find())
            return null;
        // «Всю руду, кроме железа»: gold, diamonds and the like take an iron pickaxe, and he would dig iron for it. In a phrase
        // understood whole, iron said and not taken is iron left out.
        if (!items.contains("minecraft:iron_ore") && lower.contains("желез")
                && items.stream().anyMatch(item -> dev.aicompanion.entity.CompanionOre.Kind.of(item).pickaxe == net.minecraft.world.item.Items.IRON_PICKAXE))
            return null;
        return "companion work mine_ore " + PlannedAction.ALL_CARRIED + " " + String.join(",", items);
    }

    /** «Сплавь всё железо», understood whole: every stack of it, without the model; null for any other phrase. */
    static String smeltAll(String text, String name) {
        var items = SMELT.whole(text, name);
        return items.isEmpty() ? null : "companion work smelt_items " + PlannedAction.WHOLE_STOCK + " " + String.join(",", items);
    }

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
     * «Принеси воды», «набери мне ведро воды», «набери воды» (FWR29, decided 07.11): "companion work obtain_item N minecraft:water_bucket",
     * with " give" when the water is for the player («принеси», «дай», «сходи за водой», «мне», «…и отдай»). Null for anything else,
     * which is the model's: «во все вёдра» (only the server knows his buckets), «сколько сможешь», more than {@link #MAX_WATER}.
     * «Набери всю воду» is "companion work fill_bucket 0": as many as his empty buckets, counted by the server.
     */
    public static String water(String text, String name) {
        String value = plain(text, name).replaceAll("\\s+", " ");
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
     * «Добудь обсидиан», «накопай 5 обсидиана» (decided 08.11): "companion work obtain_item N minecraft:obsidian", ten when no number is
     * said. Null for anything else, which is the model's: «принеси», «и …», «0», more than {@link #MAX_OBSIDIAN}.
     */
    public static String obsidian(String text, String name) {
        String value = plain(text, name).replaceAll("\s+", " ");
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
     * «Добудь тыкву», «сорви блок тыквы», «принеси мне 2 тыквы», «сломай вишнёвый забор» (owner, 24.11, 26.11): the thing by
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
     * «Сделай», «скрафти», «смастери» are the making, as the owner asked (27.11): the thing is crafted, never taken from the
     * world, and a bare kind is made as the member of it the chain can make of what he carries (CompanionEvents).
     *
     * Null when the verb is none of these or the registry cannot name the thing («кура», «тухлое мясо»): then the model
     * decides, as for every name it knows better.
     */
    public static String itemOrder(String text, String name, java.util.function.Function<net.minecraft.world.item.Item, String> names) {
        String value = plain(text, name).replace("-ка", "ка").replaceAll("\\s+", " ").trim();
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
        int count = amount(said.count(), 1, 64, 8);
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
        // (the owner, 02.12: «добудь аметист» answered «С этим пока не справился» over the block that stood there).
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
     * «Все такие блоки добудь что видишь», «все заборы сломай», «добудь все заборы» (owner, 26.11): every block of the kind
     * the phrase names — or of the last item order, when the words only say «такие» — that stands in his search box, as one
     * order. The count is {@link dev.aicompanion.entity.CompanionWork#ALL_VISIBLE}, which the server resolves against the
     * world, so no number is guessed here and none is invented. Null for anything else, which is the model's.
     */
    public static String allItems(String text, String name, java.util.function.Function<net.minecraft.world.item.Item, String> names) {
        String value = plain(text, name).replace("-ка", "ка").replaceAll("\\s+", " ").trim();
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

    /** Lower case, ё as е, without his name in front and the full stop or «!» at the end. */
    private static final Pattern REPAIR = Pattern.compile("^(?:почини|почини-ка|подлатай)(?: свою| свои| твою| твои)? (.+)$");
    private static final Pattern DISENCHANT = Pattern.compile("^(?:сними|снимай|убери|счисти)(?: все)? чары (?:с|со) (всех )?(.+)$");
    private static final String[][] KINDS = {{"кирк", "pickaxe"}, {"топор", "axe"}, {"меч", "sword"}, {"лопат", "shovel"}, {"мотыг", "hoe"},
            {"шлем", "helmet"}, {"нагрудник", "chestplate"}, {"понож", "leggings"}, {"ботин", "boots"}, {"тяпк", "hoe"}, {"тяпок", "hoe"}, {"штан", "leggings"}, {"кирок", "pickaxe"}};
    private static final String[][] THINGS = {{"лук", "minecraft:bow"}, {"арбалет", "minecraft:crossbow"}, {"удочк", "minecraft:fishing_rod"},
            {"ножниц", "minecraft:shears"}, {"огнив", "minecraft:flint_and_steel"}, {"трезуб", "minecraft:trident"}, {"щит", "minecraft:shield"},
            {"элитр", "minecraft:elytra"}, {"книг", "minecraft:enchanted_book"}};
    private static final String[][] MATERIALS = {{"деревян", "wooden"}, {"камен", "stone"}, {"желез", "iron"}, {"золот", "golden"},
            {"алмаз", "diamond"}, {"незерит", "netherite"}, {"кожан", "leather"}, {"кольчуж", "chainmail"}};

    /**
     * «Почини кирку» folds two alike, «сними чары с меча» takes it to a grindstone, «со всех луков» every one (CompanionGrinding).
     * Only a thing's name is read here: a material and a word of the kind, nothing more. Anything else («мой», «мне», a number,
     * a comma, «а не …», «потом») is left to the model: a wrong local guess grinds off what the player wanted kept (review 10.11).
     */
    public static String grind(String text, String name) {
        String value = plain(text, name).replaceAll("\\s+", " ");
        var repair = REPAIR.matcher(value);
        var disenchant = DISENCHANT.matcher(value);
        boolean fold = repair.matches();
        if (!fold && !disenchant.matches()) return null;
        String words = fold ? repair.group(1) : disenchant.group(2);
        // A thing named by its own words («с деревянной кирки», «с волчьей брони») is that thing.
        String exact = dev.aicompanion.entity.CompanionGrinding.named(words, !fold);
        if (exact != null) return fold ? "companion work repair_item 1 " + exact : "companion work disenchant_item " + (disenchant.group(1) != null ? 64 : 1) + " " + exact;
        if (!words.matches("(?U)\\p{L}+(?: \\p{L}+)?")) return null;
        String[] parts = words.split(" ");
        String kind = word(KINDS, parts[parts.length - 1]), thing = word(THINGS, parts[parts.length - 1]);
        String material = parts.length == 2 ? word(MATERIALS, parts[0]) : null;
        if (parts.length == 2 && (material == null || kind == null)) return null;
        String item = kind == null ? thing : material == null ? kind : "minecraft:" + material + "_" + kind;
        // «Деревянный шлем», «кольчужный меч»: no such thing; the model says so better than «У меня нет …».
        if (item == null || item.contains(":") && !net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(net.minecraft.resources.ResourceLocation.parse(item))) return null;
        return fold ? "companion work repair_item 1 " + item : "companion work disenchant_item " + (disenchant.group(1) != null ? 64 : 1) + " " + item;
    }

    /** The thing named right after the order («чары с моей алмазной…»): anything between («не с», «кроме») is not read. */
    private static final String GRIND = "(?<!не )(?<!\\p{L})(?:сними|снимай|убери|счисти)(?: все)? чары (?:с|со) ";
    private static final String SEVERAL = "(?:всех|обе|обеих|оба|обоих|кажд\\p{L}+|двух|трех|четырех|пяти|\\d+) ";
    private static final String OWN = "(?:(?:мо|сво|тво)\\p{L}+ )?";
    private static final String KIND_SAID = "(?<!\\p{L})(?:кирк|кирок|топор|меч|лопат|мотыг|тяпк|тяпок|шлем|нагрудник|понож|штан|ботин|лук|арбалет|удоч"
            + "|ножниц|огнив|трезуб|щит|элитр|книг|панцир|булав|кист|кольчуг|койф)";
    /** «Со всех кирок», and the order ends there: with a tail («…, кроме алмазной») it is not understood as «all». */
    private static final Pattern EVERY_ONE = Pattern.compile(GRIND + SEVERAL + OWN + "(?:\\p{L}+(?:ых|их) )?" + KIND_SAID + "\\p{L}*$");
    /** Adjectives only: «добудь железа» names no iron thing. */
    private static final String[][] SAID_MATERIALS = {{"wooden", "деревянн"}, {"stone", "каменн"}, {"iron", "железн"},
            {"golden", "золот(?:ой|ую|ых|ая|ые|ым)"}, {"diamond", "алмазн"}, {"netherite", "незер(?:ск|итов)"}, {"leather", "кожан"},
            {"chainmail", "(?:кольчужн|кольчуг|койф)"}, {"turtle", "черепаш"}};

    /**
     * The model's «disenchant_item» keeps the very thing and is never widened. What the words did not say goes with the step
     * (in its slot, free here), and at the order the bag decides whether to ask ({@code CompanionGrinding}).
     */
    static CompanionReply grindAsSaid(String request, CompanionReply decoded) {
        String said = plain(request, "").replaceAll("(?U)[\\s,]+(?:пожалуйста|плиз)(?!\\p{L})", "").replace(",", "");
        List<PlannedAction> steps = new java.util.ArrayList<>(decoded.actions());
        steps.replaceAll(step -> {
            if (!step.type().equals("disenchant_item")) return step;
            String path = step.item().substring(step.item().indexOf(':') + 1), material = null;
            boolean otherNamed = false;
            for (String[] one : SAID_MATERIALS) if (path.startsWith(one[0] + "_")) material = one[1];
            boolean named = material != null && found(GRIND + "(?:" + SEVERAL + ")?" + OWN + material, said);
            // A material said anywhere else may be the one to keep («кроме алмазной»): the step's own, or any for a kind.
            if (!named && material != null) otherNamed = found(material, said);
            else if (!named) for (String[] one : SAID_MATERIALS) otherNamed |= found(one[1], said);
            String unsaid = otherNamed ? dev.aicompanion.entity.CompanionGrinding.ASK
                    : !found(KIND_SAID, said) ? dev.aicompanion.entity.CompanionGrinding.BARE
                    : !named && !dev.aicompanion.entity.CompanionGrinding.KINDS.contains(step.item()) ? dev.aicompanion.entity.CompanionGrinding.UNNAMED : "auto";
            int count = EVERY_ONE.matcher(said).find() ? step.count() : 1;
            return new PlannedAction(step.type(), step.seconds(), count, step.item(), unsaid, step.location());
        });
        return steps.equals(decoded.actions()) ? decoded : new CompanionReply(decoded.text(), List.copyOf(steps), decoded.repeat());
    }

    private static boolean found(String pattern, String text) { return Pattern.compile(pattern).matcher(text).find(); }

    private static final Pattern COMPOST_MEAL = Pattern.compile("^(?:сделай|наделай|приготовь|добудь) (?:(\\d{1,2}) )?костн(?:ую|ой) мук[уи] (?:в|на|из) компостер[ае]$");
    private static final Pattern COMPOST_SCRAP = Pattern.compile("^(?:перегной|переработай|закинь|положи|кинь|засыпь) (?:весь )?(?:хлам|мусор|растительный хлам|растительный мусор) в компостер[е]?$");
    private static final Pattern COMPOST_PUT = Pattern.compile("^(?:закинь|положи|кинь|брось|засыпь|загрузи) (?:(\\d{1,2}) |все |всю )?(\\p{L}+) в компостер$", Pattern.UNICODE_CHARACTER_CLASS);
    private static final String[][] COMPOST_GROUPS = {{"саженц", "saplings"}, {"семен", "seeds"}, {"семян", "seeds"}, {"листв", "leaves"}, {"листь", "leaves"}};

    /**
     * «Сделай костную муку в компостере», «закинь саженцы в компостер» (CompanionComposting): scrap until it ends or so much bone meal,
     * or a named group, all of it or so many. Only these plain phrases; a thing by its own name, «и», «потом» go to the model.
     */
    public static String compost(String text, String name) {
        String value = plain(text, name).replaceAll("\\s+", " ");
        var meal = COMPOST_MEAL.matcher(value);
        if (meal.matches()) return number(meal.group(1)) < 0 ? null : "companion work compost_items " + number(meal.group(1)) + " scrap";
        if (COMPOST_SCRAP.matcher(value).matches()) return "companion work compost_items " + PlannedAction.ALL_CARRIED + " scrap";
        var put = COMPOST_PUT.matcher(value);
        String group = put.matches() ? word(COMPOST_GROUPS, put.group(2)) : null;
        if (group == null || number(put.group(1)) < 0) return null;
        return "companion work compost_items " + number(put.group(1)) + " " + group;
    }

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
        String words = plain(text, name).replaceAll("[,\\s]+", " ").strip();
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
        var verb = BREAK.matcher(plain(text, name).replaceAll("\\s+", " "));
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

    /** The number said, «all» when none; -1 for one the order cannot carry (a «0» is no order of one, over a stack goes to the model). */
    private static int number(String said) {
        if (said == null) return PlannedAction.ALL_CARRIED;
        int count = Integer.parseInt(said);
        return count < 1 || count > 64 ? -1 : count;
    }

    /** The id of the word's stem in the table, or null. */
    private static String word(String[][] table, String word) {
        for (String[] entry : table) if (word.startsWith(entry[0])) return entry[1];
        return null;
    }

    static String plain(String text, String name) {
        String value = text.toLowerCase(Locale.ROOT).replace('ё', 'е').replace('\u00A0', ' ').trim();
        String address = name == null ? "" : name.toLowerCase(Locale.ROOT).replace('ё', 'е').trim();
        if (!address.isEmpty()) value = value.replaceFirst("^" + Pattern.quote(address) + "[,.! ]+", "");
        value = value.replaceAll("[.!]+$", "").trim();
        // «Ну построй дом», «построй дом, Олег», «построй дом, пожалуйста»: the filler and the address are no part of the order.
        // «А» is left alone: it may open a phrase of its own («а теперь порыбачим»), not only the order.
        value = value.replaceFirst("^(?:(?:ну|пожалуйста|слушай|эй)[\\s,]+)*", "");
        if (!address.isEmpty()) value = value.replaceAll("(?sU)[\\s,]+" + Pattern.quote(address) + "[\\s,]*$", "");
        value = value.replaceAll("(?sU)[\\s,]+(?:пожалуйста|плиз)[\\s,]*$", "");
        return value.trim();
    }

    static final String INTERJECTION = "бля|блять|блядь|сука|ептель";

    private static String petReplyWords(String text, String name) {
        // Transcripts can include sounds and asides. Normalize them only while interpreting a pet reply.
        String value = plain(text.replaceAll("\\[[^\\[\\]]*\\]", " "), name);
        if (value.contains("?")) return "";
        return value.replaceAll("[,.!:«»\"]+", " ")
                .strip().replaceAll("\\s+", " ")
                .replaceFirst("^(?:(?:ну|слушай|хм|э|э?м(?:[-‑–—]?м)*|" + INTERJECTION
                        + "|(?:я )?(?:же )?(?:тебе )?(?:говорю|сказала?)(?: что)?) )+", "")
                .replaceFirst("(?: (?:" + INTERJECTION + "))+$", "");
    }

    /** «Собери», «добудь ресурсы» and nothing more: what and how much is asked back. With a purpose, a condition or a second order the phrase is the model's. */
    public static boolean asksToCollectWithoutItem(String text, String name) {
        return plain(text, name).replaceAll("[,!.?]+", " ").strip().replaceAll("\\s+", " ")
                .matches("(?:собери|добудь)(?: пожалуйста)?|(?:(?:давай|надо|нужно|можешь|иди) )?(?:собери|добудь|накопай|добывай|добыть|собрать)"
                        + "(?: (?:мне|нам|еще|больше|побольше|немного|как(?:их|ие)[- ]нибудь))* ресурс(?:ы|ов)(?: пожалуйста)?");
    }

    public static String petTripAnswer(String text, String name) {
        String value = petReplyWords(text, name);
        String refusal = "неа?|нету?|не надо(?: идти)?|не (?:пойдем|идем|ходи|хочу)(?: туда| идти)?|давай потом|останемся(?: здесь| тут)?|передумал[а]?";
        if (value.matches("(?:да )?(?:(?:неа?|нету?) )*(?:(?:я|лучше) )?(?:" + refusal + ")(?: спасибо)?"))
            return "cancel";
        String consent = "(?:да|ага|угу|давай|ок|окей|хорошо|ладно|можно|конечно|соглас(?:ен|на))";
        if (value.matches("(?:(?:да|ага|угу)[ -])?" + consent
                + "|(?:" + consent + " ){0,2}(?:пойдем|пошли|погнали|идем|веди)")) return "go";
        return "";
    }

    public static String petSighting(String text, CompanionPet kind, String name) {
        String value = petReplyWords(text, name);
        var words = PetNames.of(kind);
        String mentioned = "(?:его|ее|он|она|" + words.male + "|" + words.female + "|" + words.maleObject + "|" + words.femaleObject
                + (kind == CompanionPet.CAT ? "|ката" : "") + ")";
        String seen = "(?:нашел|нашла|вижу|заметил|заметила)";
        if (value.matches("(?:я )?(?:" + seen + "(?: " + mentioned + ")?|" + mentioned + " " + seen
                + ")|(?:вот|вон) " + mentioned)) return "found";
        return "";
    }

    public static String petAnswer(String text, CompanionPet kind, String name, boolean searchPermission) {
        String value = petReplyWords(text, name);
        String refusalPrefix = "(?:да )?(?:(?:неа?|нету?) )*";
        if (value.matches(refusalPrefix + "(?:не надо|давай потом|передумал|потом заведем|ладно потом заведем)")) return "cancel";
        var words = BaitWords.of(kind);
        if (searchPermission) {
            if (value.matches(refusalPrefix + "(?:не ходи|не ищи|не надо (?:искать|ходить))")) return "cancel";
            if (petSearchApproved(value, words.search)) return "search";
        }
        String bait = words.bait;
        if (!searchPermission && petBaitWithheld(value, words)) return "no";
        String owner = "у (?:меня|нас)";
        String item = "(?:(?:ни одной|ни одного|никаких|никакой) )?(?:" + words.unavailable + ")";
        String absence = "(?:(?:совсем|вообще|больше) )?(?:нету?|не осталось)";
        String noBeforeItem = "(?:" + owner + " )?" + absence + "(?: " + owner + ")?(?: " + item + ")?";
        String noAfterItem = "(?:" + owner + " )?" + item + "(?: " + owner + ")? (?:" + absence + "|(?:за)?кончил(?:ась|ся|ись))";
        if (value.matches("неа?|(?:да )?(?:(?:неа?|нету?) )?(?:" + noBeforeItem + "|" + noAfterItem + ")")
                || kind == CompanionPet.CAT && value.matches("(?:я )?(?:всю съел|все съел|рыбу съел)")) return searchPermission ? "cancel" : "no";
        if (value.matches("держи|на|дал|передал|вот (?:тебе )?(?:" + bait + ")")) return "gift";
        if (value.matches("да|ага|угу|(?:да )?(?:у меня )?есть(?: (?:" + bait + "))?")) return searchPermission ? "search" : "yes";
        return "";
    }

    private record BaitWords(String bait, String unavailable, String supplies, String search) {
        private static final BaitWords FISH = new BaitWords("рыба|треска|лосось", "рыбы|рыба|трески|треска|лосося|лосось",
                "рыбу|рыбой|треску|треской|лосося|лососем", "рыбу|треску|лосося|за рыбой");
        private static final BaitWords BONES = new BaitWords("кости|кость|косточка|косточки", "костей|кости|кость|косточки|косточек",
                "кость|кости|костями|косточку", "кости|кость|за костями");
        private static final BaitWords SEEDS = new BaitWords("семена|семечки", "семян|семена|семечек|семечки",
                "семена|семенами|семечки|семечками", "семена|семечки|за семенами|за семечками");

        static BaitWords of(CompanionPet kind) {
            return switch (kind) { case CAT -> FISH; case DOG -> BONES; case PARROT -> SEEDS; };
        }
    }

    private static boolean petBaitWithheld(String value, BaitWords words) {
        String item = "(?:" + words.bait + ")";
        String have = "(?:(?:у меня )?есть(?: " + item + ")?|" + item + " (?:у меня )?есть)";
        String transferObject = "(?:тебе|их|ее|его|ей|ею|ими|" + words.supplies + ")";
        String details = "(?: " + transferObject + "){0,2}";
        String give = "(?:дать|давать|отдать|отдавать|передать|поделиться|делиться)";
        String refuse = "не (?:могу|смогу|хочу|буду)";
        return value.matches("(?:(?:да )?" + have + " (?:но|только) )?(?:к сожалению )?(?:я )?(?:" + transferObject + " ){0,2}"
                + "(?:" + refuse + details + " " + give + "|" + give + details + " " + refuse
                + "|не (?:дам|отдам|передам|поделюсь))" + details + "(?: к сожалению| извини)?");
    }

    private static boolean petSearchApproved(String value, String item) {
        String consent = "(?:да|ага|угу|давай|окей|хорошо|ладно|можно)";
        String search = "сходи(?: (?:поискать|поищи|посмотреть|посмотри))?|поищи|посмотри|проверь"
                + "|можешь(?: сам)? (?:поискать|посмотреть|сходить)";
        return value.matches(consent + "|(?:" + consent + " )?(?:сам )?(?:" + search + ")"
                + "(?: сам)?(?: (?:" + item + "))?(?: в сундук(?:ах|е)| поблизости| уже)?");
    }

    private record PetNames(String male, String female, String maleObject, String femaleObject) {
        private static final PetNames CAT = new PetNames("(?:кот|котик|котенок)", "(?:кошка|кошечка)", "(?:кота|котика|котенка)", "(?:кошку|кошечку)");
        private static final PetNames DOG = new PetNames("(?:пес|песик|щенок|волк)", "(?:собака|собачка)", "(?:пса|песика|щенка|волка)", "(?:собаку|собачку)");
        private static final PetNames PARROT = new PetNames("(?:попугай|попугайчик)", "(?:птица|птичка)", "(?:попугая|попугайчика)", "(?:птицу|птичку)");

        static PetNames of(CompanionPet kind) {
            return switch (kind) { case CAT -> CAT; case DOG -> DOG; case PARROT -> PARROT; };
        }
    }

    private static PlannedAction pet(String text, CompanionPet kind) {
        boolean cat = kind == CompanionPet.CAT;
        var words = PetNames.of(kind);
        String male = words.male, female = words.female;
        String maleObject = words.maleObject, femaleObject = words.femaleObject;
        String animal = "(?:" + maleObject + "|" + femaleObject + ")";
        String ourPet = "(?:(?:наш )?" + male + "|(?:наша )?" + female + ")";
        String ourAnimal = "(?:(?:нашего|нашу|своего|свою) )?" + animal;
        String searchAnimal = cat ? "(?:" + animal + "|ката)" : animal;
        if (text.matches("(?:давай(?: (?:пошли|пойдем|погнали))?|пошли|пойдем|погнали) "
                + "(?:(?:искать|поискать) " + searchAnimal + "|" + searchAnimal + " (?:искать|поискать))"))
            return new PlannedAction("tame_" + kind.id, 0, 1, kind.habitat);
        if (kind == CompanionPet.PARROT && text.matches("(?:пошли|пойдем|давай) (?:в джунгли (?:искать|поискать) " + animal
                + "|(?:искать|поискать) " + animal + " в джунглях)|(?:найди|поищи) " + animal + " в джунглях"))
            return new PlannedAction("tame_parrot", 0, 1, kind.habitat);
        if (text.matches("где " + ourPet)) return new PlannedAction("pet_location", 0, 1, kind.id);
        if (text.matches("(?:у тебя|у нас) (?:уже )?есть (?:(?:свой )?" + male + "|(?:своя )?" + female + ")|как там " + ourPet))
            return new PlannedAction(kind.id + "_status", 0, 1);
        if (text.matches("(?:не приручай|не заводи|забудь про|хватит искать) " + animal + "|(?:ладно |давай )?потом заведем " + animal)
                || cat && text.matches("(?:ладно |давай )?потом заведем"))
            return new PlannedAction(kind.id + "_cancel", 0, 1);
        if (text.matches("(?:найди|поищи|проверь где) (?:(?:нашего|своего) " + maleObject + "|(?:нашу|свою) " + femaleObject + ")"))
            return new PlannedAction("find_" + kind.id, 0, 1);
        if (text.matches("(?:оставь|посади) " + ourAnimal + "(?: сидеть)? дома|пусть " + ourPet + " останется дома"))
            return new PlannedAction("sit_" + kind.id, 0, 1, "home");
        if (text.matches("(?:оставь|посади) " + ourAnimal + "(?: сидеть| здесь)?"))
            return new PlannedAction("sit_" + kind.id, 0, 1);
        if (kind == CompanionPet.PARROT && text.matches("(?:позови|возьми|посади) " + ourAnimal + " (?:себе )?на плечо"))
            return new PlannedAction("follow_parrot", 0, 1);
        if (text.matches("(?:позови|возьми с собой) " + ourAnimal + "|возьми " + ourAnimal + " с собой|пусть " + ourPet + " идет за тобой"))
            return new PlannedAction("follow_" + kind.id, 0, 1);
        if (text.matches("(?:(?:давай )?(?:заведем|приручим|найдем|возьмем)|(?:приручи|заведи|найди|поищи))(?: (?:себе|нам|бездомного|дикого|бездомную|дикую)){0,2} " + animal
                + "(?: (?:рядом|поблизости))?|хочу чтобы у тебя (?:был " + male + "|была " + female + ")")
                || (cat || kind == CompanionPet.PARROT) && text.matches("(?:(?:я )?хочу|надо|нужно) (?:(?:завести|приручить) " + animal + "|" + animal + " (?:завести|приручить))"))
            return new PlannedAction("tame_" + kind.id, 0, 1);
        return null;
    }

    public static PlannedAction parse(String text, String name) {
        String value = plain(text, name);
        String petRequest = plain(value.replaceFirst("^(?:привет|здорово|здравствуй)[,.! ]+", "")
                .replaceFirst("^(?:(?:я )?говорю|в смысле)[:, ]+", "").replaceAll("[«»\"]", ""), name)
                .replaceAll("[?!]+$", "").replaceAll(", *", " ").strip();
        if (petRequest.matches("где (?:(?:наш|мой|твой) )?питомец|где (?:(?:наши|мои|твои) )?питомцы"))
            return new PlannedAction("pet_location", 0, 1, "all");
        var horseOrder = CompanionMountCommands.parse(petRequest, value.endsWith("?"));
        if (horseOrder != null) return horseOrder;
        for (var kind : CompanionPet.values()) {
            var order = pet(petRequest, kind);
            if (order != null) return order;
        }
        // «Дострой», «достраивай кузницу», «продолжи стройку»: what is left unfinished goes on where it stands. A name or kind said with it never starts another building.
        // «Давай построй дом» is the same order: the word of encouragement stands before the verb.
        String order = value.replaceFirst("^(?:давай[\\s,]+)+", "");
        var resume = java.util.regex.Pattern.compile("^(?:(дострой|достраивай)|продолжи|продолжай)(?: мне| нам| себе)?(?: (.+?))?(?: рядом)?$").matcher(order);
        if (resume.matches()) {
            String said = resume.group(2);
            // «Дострой», «продолжи стройку»: what was worked on last. «Дострой дом»: the plain house first. A name or kind said goes with the word: only that building.
            if (said == null ? resume.group(1) != null : said.matches("стройку|строительство(?: дома)?|строить(?: (?:небольшой |маленький )?(?:деревянный )?(?:дом|домик))?"))
                return new PlannedAction("build_house", 0, 1, "resume");
            if (said != null && said.matches("(?:небольшой |маленький )?(?:деревянный )?(?:дом|домик)(?: из дерева| из бревен| из досок)?")) return new PlannedAction("build_house", 0, 1, "resume дом");
            String kind = said == null ? null : dev.aicompanion.entity.CompanionVillageBuildings.named(said, true);
            if (kind != null) return new PlannedAction("build_house", 0, 1, "resume " + kind);
        }
        // «Построй деревенский дом», «построй кузницу»: a building of the catalogue by its name, or a kind of it (the server picks the one for the place); any other name stays the model's.
        var named = java.util.regex.Pattern.compile("^(?:построй|сделай)(?: мне| нам| себе)? (.+?)(?: рядом)?$").matcher(order);
        String building = named.matches() ? dev.aicompanion.entity.CompanionVillageBuildings.named(named.group(1), true) : null;
        if (building != null) return new PlannedAction("build_house", 0, 1, building);
        // «Построй дом 7×7»: the size of the plot named after the house is the same plain house, which picks its own 7×7 spot.
        if (order.matches("^(?:построй|сделай)(?: мне| нам| себе)? (?:небольшой |маленький )?(?:деревянный )?(?:дом|домик)"
                + "(?:\\s+\\d+\\s*[×xх]\\s*\\d+)?(?: из дерева| из бревен| из досок)?(?: рядом)?$")) return new PlannedAction("build_house", 0, 1, "");
        // Said of the place the player stands on. A question («это наш дом?») keeps its mark and stays talk for the model.
        if (value.matches("^(?:(?:это|вот|здесь|тут)(?: и есть| теперь| будет)? (?:наш|мой) дом|наш дом (?:здесь|тут)|(?:здесь|тут) (?:будет|теперь)(?: наш)? дом|запомни(?:,)? (?:где наш дом|(?:здесь|тут) наш дом|(?:это|этот дом|это место) как (?:наш )?дом))$"))
            return new PlannedAction("set_home", 0, 1);
        // Sorting the chests by group: «разложи сундуки», not «сложи вещи в сундук» (that one is store_items).
        if (value.matches("^(?:разложи|отсортируй|рассортируй)(?: мне| нам)?(?: (?:все )?(?:вещи|предметы))?(?: (?:по|в) сундук(?:ам|ах)| сундуки)$|^наведи порядок в сундук(?:ах|е)$"))
            return new PlannedAction("sort_chests", 0, 1);
        // «Построй портал (в Незер)» (decided 08.11): the frame without its corners near the player, lit; more said is the model's.
        // «Новый», «не хочу идти» (decided 09.11): built though a portal stands near; «здесь», «возле меня»: built here, not led to one.
        if (value.matches("^(?:(?:не хочу (?:идти|туда)|не пойду|не надо)[, ]+)?(?:построй|сделай|поставь)(?: мне| нам| себе)?(?: (?:новый|другой|еще один))? портал"
                + "(?: в (?:незер|ад|нижний мир))?(?: из обсидиана)?(?: (?:рядом|здесь|тут|возле меня|рядом со мной))?$"))
            return new PlannedAction("build_portal", 0, 1,
                    value.matches(".*(?:новый|другой|еще один|не хочу|не пойду|не надо).*") ? "new"
                            : value.matches(".*(?:здесь|тут|возле меня|рядом со мной).*") ? "here" : "");
        // «Открой портал Края», «вставь очи» (decided 24.11): his eyes of ender into the empty frames near him.
        if (value.matches("^(?:открой|активируй|зажги|запусти|включи)(?: мне| нам)? портал (?:края|в край|в энд|в эндер|энда)$"
                + "|^(?:вставь|поставь|вложи|положи)(?: свои| все)? (?:очи|око|глаза)(?: края| эндера)?(?: в (?:портал|рамки|рамку|рамки портала)(?: края)?)?$"))
            return new PlannedAction("open_end_portal", 0, 1);
        // «Сбей кристаллы», «бей дракона» in the fight itself: the server takes the dragon's goal for the fight there (CompanionEndCrystals.ordered). Elsewhere the model's.
        if (value.matches("^(?:(?:давай|теперь)[ ,]+)?(?:(?:сбей|сбивай|разбей|разбивай|бей|убей|убивай|добей|добивай|атакуй|руби|собьем|убьем|бьем)(?: по)?|стреляй (?:по|в))(?: все| эти| остальные| остальным)? "
                + "(?:кристалл(?:ы|ам?)?|дракон[ау])(?: (?:края|энда))?(?: (?:на|с) (?:колонн|столб|баш)\\p{L}+)?(?: из лука)?$") && dragonFight.getAsBoolean())
            return new PlannedAction("pursue_goal", 0, 1, "defeat_ender_dragon");
        // The long goals he tells the player to ask for («Скажи «победи дракона», и займусь»): the bare order, with anything more it is the model's.
        // One that stands is taken up again by it («продолжай, победи дракона» went to the model, and that to hunting what was near).
        if (value.matches("^(?:(?:(?:давай|продолжай|теперь)[ ,]+)?(?:победи|убей|одолей|победим|убьем|одолеем)|(?:пошли|пойдем|идем|погнали|продолжай|давай)[ ,]+(?:побеждать|убивать)) (?:эндер[ -]?)?дракона(?: (?:края|энда))?$"))
            return new PlannedAction("pursue_goal", 0, 1, "defeat_ender_dragon");
        if (value.matches("^(?:давай[ ,]+)?подготовься к (?:незеру|аду|нижнему миру|походу в (?:незер|ад|нижний мир))$"))
            return new PlannedAction("pursue_goal", 0, 1, "prepare_nether");
        // A bare «активируй портал» by a frame of the End near the player is the same (stream 29.11: the model saw no frames and refused);
        // with none near it is the Nether's: the frame that stands here is lit, and none is begun for it.
        if (value.matches("^(?:открой|активируй|зажги|запусти|включи)(?: мне| нам)? портал$") && endFrameNear.getAsBoolean())
            return new PlannedAction("open_end_portal", 0, 1);
        if (value.matches("^(?:открой|активируй|зажги|разожги|подожги|запусти|включи)(?: мне| нам)? (?:этот )?портал(?: в (?:незер|ад|нижний мир))?$"))
            return new PlannedAction("build_portal", 0, 1, "light");
        // «Сделай генератор булыжника»: lava, stone and water set in a dug channel from his buckets; the buckets are not got by it.
        if (value.matches("^(?:построй|сделай|сооруди)(?: мне| нам| себе)? (?:(?:каменный|булыжниковый) генератор|генератор (?:булыжника|булыжников|булыжник|камня|камней))"
                + "(?: рядом| здесь| тут)?$"))
            return new PlannedAction("build_cobble_gen", 0, 1);
        // «Сделай железного голема», «слепи снеговика» (decisions 9–12): one golem, iron unless snow is said; a number is the model's.
        if (value.matches("^(?:построй|сделай|создай|собери|слепи)(?: мне| нам| себе)? (?:(?:железного |снежного )?голема|снеговика)(?: рядом| здесь| тут)?$"))
            return new PlannedAction("build_golem", 0, 1, value.matches(".*(?:снежного|снеговика).*") ? "snow" : "iron");
        // Numbers as people say them («пять», «двадцать», «сколько сможешь»), and the spoken «дабудь(-ка)» of the voice transcript.
        var said = CompanionNumbers.parse(value);
        if (said.count() == CompanionNumbers.UNCLEAR) return null;
        // A missing amount gets a default, an explicit zero goes to the model. The parser also folds whitespace.
        if (said.count() == 0 && !said.rest().equals(value.replaceAll("\\s+", " "))) return null;
        String bare = said.rest().replace("-ка", "ка");
        // «Порыбачь», «налови рыбы»: until he is stopped; «налови 5 рыб» so many, «поймай рыбу» one (CompanionFishing). A fish by its name is the model's.
        if (said.count() == 0 && dev.aicompanion.CompanionFishingInvitation.proposesTrip(value))
            return new PlannedAction("fish", 0, 3, dev.aicompanion.entity.CompanionFishing.ANY);
        if (said.count() == 0 && bare.matches("^(?:порыбачь(?:ка)?|рыбачь|(?:иди|сходи|пойди) (?:порыбачь|на рыбалку)|полови(?:ка)? (?:рыбу|рыбы|рыбку))(?: рядом| тут| здесь)?$"))
            return new PlannedAction("fish", 0, PlannedAction.ALL_CARRIED, dev.aicompanion.entity.CompanionFishing.ANY);
        var fishing = Pattern.compile("^(налови|поймай|вылови)(?:ка)?(?: мне| нам| себе)? (?:рыбу|рыбы|рыб|рыбку|рыбки|рыбок|рыбину|рыбин)(?: удочкой| на удочку)?$").matcher(bare);
        if (fishing.matches() && said.count() <= 64 && said.count() != CompanionNumbers.MORE)
            return new PlannedAction("fish", 0, said.count() > 0 ? said.count() : said.count() == CompanionNumbers.AS_MANY || "налови".equals(fishing.group(1)) ? PlannedAction.ALL_CARRIED : 1,
                    dev.aicompanion.entity.CompanionFishing.ANY);
        String dig = "(?:(?:до|да)будь(?:ка)?|накопай|наковыряй|собери|найди|поищи|ищи)";
        if (bare.matches("^" + dig + "(?: мне| нам| себе)?\\s+(?:камень|камня|камней|булыжник|булыжника)(?:\\s+(?:блоков|штук))?(?:\\s+(?:рядом|поблизости))?$")) {
            int count = amount(said.count(), 8, 64, 32);
            return count >= 1 && count <= 64 ? new PlannedAction("gather_stone", 0, count) : null;
        }
        // Loose blocks: the amount comes from said.count(); the anchors leave negations and compound phrases to the model.
        var loose = Pattern.compile("^(?:(?:до|да)будь(?:ка)?|накопай|набери|выкопай)(?: мне| нам| себе)?\\s+(?:(?:блоков|блока|блок|штук|штуки)\\s+)?"
                + "(красный песок|красного песка|красному песку|песок|песка|песку|гравий|гравия|гравию)(?:\\s+(?:блоков|штук))?(?:\\s+(?:рядом|поблизости))?$").matcher(bare);
        if (loose.matches()) {
            String word = loose.group(1);
            String item = word.startsWith("красн") ? "minecraft:red_sand" : word.startsWith("грави") ? "minecraft:gravel" : "minecraft:sand";
            int count = amount(said.count(), 8, 64, 32);
            return count >= 1 && count <= 64 ? new PlannedAction("gather_loose", 0, count, item) : null;
        }
        var flint = Pattern.compile("^(?:(?:до|да)будь(?:ка)?|накопай|набери|выкопай)(?: мне| нам| себе)?\\s+(?:(?:штук|штуки)\\s+)?"
                + "(кремня|кремень|кремний|кремню)(?:\\s+(?:штук))?(?:\\s+(?:рядом|поблизости))?$").matcher(bare);
        if (flint.matches()) {
            int count = amount(said.count(), 2, CompanionPlanCodec.FLINT_STEP, 4);
            return count >= 1 && count <= CompanionPlanCodec.FLINT_STEP ? new PlannedAction("gather_loose", 0, count, CompanionPlanCodec.FLINT) : null;
        }
        // Diamonds lie deep: unless the player says «рядом», the order is the long find_diamonds goal, not a search of the nearby ore.
        if (bare.matches("^(?:(?:(?:до|да)будь(?:ка)?|накопай|наковыряй|выкопай|наколи|найди|поищи|ищи)(?: мне| нам| себе)?\\s+алмаз(?:а|ов|ы)?(?:\\s+(?:руды|руда|руду))?"
                + "|сходи(?: в шахту)? за алмазами|(?:копай|выкопай|накопай|прокопай) шахту до алмазов)$")) {
            // «Алмаз» in the singular, with no number said, is one.
            boolean single = bare.matches(".*\\sалмаз(?:\\s+(?:руды|руда|руду))?");
            int count = single && said.count() == 0 ? 1
                    : amount(said.count(), dev.aicompanion.entity.CompanionPlaybooks.DIAMONDS_DEFAULT, dev.aicompanion.entity.CompanionPlaybooks.DIAMONDS_MAX, 8);
            return count >= 1 && count <= dev.aicompanion.entity.CompanionPlaybooks.DIAMONDS_MAX ? new PlannedAction("pursue_goal", 0, count, "find_diamonds") : null;
        }
        // «Добудь листву», «собери листву», «набери листья», «добудь листья» (decided 17.11): the leaves of the tree nearest him,
        // whatever species grows there, never its trunk. The species is resolved where the world is known (CompanionLeaves).
        var leaves = Pattern.compile("^(?:(?:до|да)будь(?:ка)?|собери|набери|нарви)(?: мне| нам| себе)?\\s+(листв\\p{L}*|листь\\p{L}*|листьев)"
                + "(?:\\s+(?:рядом|поблизости|с дерева|с деревьев|на дереве))?$").matcher(bare);
        if (leaves.matches()) {
            // «Два стака» is 128, «добудь 500 листвы» is a few stacks: the plan takes the order in steps of a stack each, and the
            // chain the server plans splits it the same way — a long leaf order is not refused.
            int count = amount(said.count(), 16, dev.aicompanion.entity.CompanionWork.MAX_LEAVES, 32);
            return count >= 1 && count <= dev.aicompanion.entity.CompanionWork.MAX_LEAVES
                    ? new PlannedAction("obtain_item", 0, count, dev.aicompanion.entity.CompanionLeaves.FAMILY) : null;
        }
        // «Сруби дерево», «наруби дров», «добудь древесины»: the trunk, any species — the wood order the model used to plan, now without it.
        var wood = Pattern.compile("^(?:(?:сруби|наруби|поруби|наколи)(?: мне| нам| себе)?\\s+(?:дерево|дерева|деревце|дров|дрова|дровец|бревна|бревен|древесину|древесины)"
                + "|((?:до|да)будь(?:ка)?)(?: мне| нам| себе)?\\s+(?:дерево|дерева|древесину|древесины))"
                + "(?:\\s+(?:рядом|поблизости))?$").matcher(bare);
        if (wood.matches()) {
            // «Добудь всё дерево», «добудь много дерева»: how much that is, the model says.
            if (wood.group(1) != null && (said.count() == CompanionNumbers.AS_MANY || said.count() == CompanionNumbers.MORE)) return null;
            int count = said.trees(value) ? Math.min(CompanionPlanCodec.WOOD_STEP, said.count() * CompanionNumbers.LOGS_A_TREE) : amount(said.count(), 8, 16, 16);
            return count >= 1 && count <= 16 ? new PlannedAction("gather_wood", 0, count, "") : null;
        }
        var ore = Pattern.compile("^(?:(?:до|да)будь(?:ка)?|накопай|выкопай|наколи)(?: мне| нам| себе)?\\s+(угля|уголь|железа|железо|железной|меди|медь|медной|золота|золото|золотой"
                + "|алмазов|алмазы|алмаз|изумрудов|изумруды|изумруд|лазурита|лазурит|редстоуна|редстоун)(?:\\s+(?:руды|руда|руду))?(?:\\s+(?:рядом|поблизости))?$").matcher(bare);
        if (ore.matches()) {
            String word = ore.group(1);
            String kind = word.startsWith("угл") || word.equals("уголь") ? "coal" : word.startsWith("желез") ? "iron" : word.startsWith("мед") ? "copper"
                    : word.startsWith("золот") ? "gold" : word.startsWith("алмаз") ? "diamond" : word.startsWith("изумруд") ? "emerald"
                    : word.startsWith("лазурит") ? "lapis" : "redstone";
            int max = dev.aicompanion.entity.CompanionWork.MAX_ORE;
            int count = amount(said.count(), CompanionPlanRequirements.DEFAULT_ORE, max, 8);
            // More than one order holds goes to the model, which splits it into several steps.
            return count >= 1 && count <= max ? new PlannedAction("mine_ore", 0, count, "minecraft:" + kind + "_ore") : null;
        }
        // «Сделай загон для коров», «загони овец», «разведи свиней»: the kind in any case, none for any kind.
        String animals = "(?:\\s+(коров|корову|коровы|коровок|овец|овцу|овцы|овечек|свиней|свинью|свиньи|свинок|куриц|курицу|курицы|курочек|курей|кур|кроликов|кролика|кролей))?";
        // «Построй ещё один загон»: one more, though a finished one stands.
        var another = Pattern.compile("^(?:сделай|построй)(?: мне| нам| себе)? (?:еще(?: один)?|новый|второй|другой) загон(?: для)?" + animals.replace("))?", "|животных))?") + "$").matcher(value);
        if (another.matches()) return new PlannedAction("build_pen", 0, 4, dev.aicompanion.entity.CompanionPenHerding.ANOTHER + penKind(another.group(1)));
        var pen = Pattern.compile("^(?:сделай|построй)(?: мне| нам| себе)? загон(?: для)?" + animals + "$").matcher(bare);
        var breed = Pattern.compile("^разведи" + animals + "$").matcher(bare);
        if (pen.matches() || breed.matches() && said.count() == 0) {
            String word = pen.matches() ? pen.group(1) : breed.group(1);
            String kind = penKind(word);
            return pen.matches() ? new PlannedAction("build_pen", 0, amount(said.count(), 4, 8, 8), kind) : new PlannedAction("breed_animals", 0, 1, kind);
        }
        // «Загони коров в загон», «замани кур в загон»: the same step, which brings them into a pen that stands, his or the player's, as many as it holds. «Заведи» and «замани» only
        // with the pen named.
        String whom = "(?: всех)?" + animals.replace("))?", "|животных))") + "(?: обратно)?";
        var lure = Pattern.compile("^(?:загони" + whom + "(?: в загон)?|(?:заведи|замани)" + whom + " в загон|загони(?:(?: всех)?(?: обратно)? в загон)?)$").matcher(bare);
        if (lure.matches()) {
            String word = lure.group(1) != null ? lure.group(1) : lure.group(2);
            return new PlannedAction("build_pen", 0, amount(said.count(), 8, 8, 8), dev.aicompanion.entity.CompanionPenHerding.INTO + penKind(word));
        }
        if (bare.matches("^(?:сделай|построй)(?: мне| нам| себе)? загон для (?:животных|скота|скотины|зверей)$")) return new PlannedAction("build_pen", 0, amount(said.count(), 4, 8, 8), "any");
        var smelt = Pattern.compile("^(?:переплавь|расплавь|переплави|пережги)(?: мне| нам| себе)?(?:\\s+(?:всю|весь))?\\s+(железо|железа|золото|золота|медь|меди|песок|песка|булыжник|булыжника)(?:\\s+(?:в печи|в печке))?$").matcher(bare);
        if (smelt.matches()) {
            String raw = switch (smelt.group(1)) {
                case "железо", "железа" -> "minecraft:raw_iron";
                case "золото", "золота" -> "minecraft:raw_gold";
                case "медь", "меди" -> "minecraft:raw_copper";
                case "песок", "песка" -> "minecraft:sand";
                default -> "minecraft:cobblestone";
            };
            if (said.count() <= 0) return new PlannedAction("smelt_items", 0, PlannedAction.ALL_CARRIED, raw);
            return said.count() <= 64 ? new PlannedAction("smelt_items", 0, said.count(), raw) : null;
        }
        if (value.matches("^(?:сделай|скрафти|создай)(?: нам| себе)? каменную кирку$")) return new PlannedAction("craft_item", 0, 1, "minecraft:stone_pickaxe");
        // «Сделай кровать» (BEDCR): got by the chain from the bag, of the colour of the bag's wool (CompanionBeds).
        if (value.matches("^(?:сделай|скрафти|создай)(?: мне| нам| себе)? кровать$")) return new PlannedAction("obtain_item", 0, 1, dev.aicompanion.entity.CompanionBeds.ANY);
        var iron = Pattern.compile("^(?:сделай|скрафти|создай)(?: себе)? (железную кирку|железный топор|железный меч|железную лопату|железную мотыгу)$").matcher(value);
        if (iron.matches()) return new PlannedAction("craft_item", 0, 1, switch (iron.group(1)) {
            case "железную кирку" -> "minecraft:iron_pickaxe";
            case "железный топор" -> "minecraft:iron_axe";
            case "железный меч" -> "minecraft:iron_sword";
            case "железную лопату" -> "minecraft:iron_shovel";
            default -> "minecraft:iron_hoe";
        });
        if (value.matches("^(?:убей|перебей|уничтожь|поубивай|убивай)(?: всех)?(?: ближайших| враждебных)? (?:мобов|монстров)(?: рядом| поблизости| вокруг)?$"))
            return new PlannedAction("hunt_mobs", 0, 1);
        if (value.matches("^(?:поставь|установи)(?: мне| нам| себе)? сундук(?: рядом)?$")) return new PlannedAction("place_block", 0, 1, "minecraft:chest");
        var chests = Pattern.compile("^(?:поставь|установи)(?: мне| нам| себе)? (\\d+) сундук(?:а|ов)?(?: здесь| рядом| здесь рядом)?$").matcher(value);
        if (chests.matches()) {
            try { int count = Integer.parseInt(chests.group(1));
                return count >= 1 && count <= 64 ? new PlannedAction("place_block", 0, count, "minecraft:chest") : null;
            } catch (NumberFormatException ignored) { return null; }
        }
        // «Отдай мне все свои вещи» (issue 128): the whole bag to the player's feet; the model took it for a chest. A bare «дай мне всё»
        // after «сколько у тебя железа?» is all of the iron, and «ресурсы» are without the tools: the model reads those with the talk.
        if (value.matches("^(?:отдай|дай|передай|скинь)(?: мне)? все(?: (?:свои|твои))? (?:вещи|предметы)$")) return new PlannedAction("give_items", 0, 1, "all");
        // Store and take orders, with the container they name («в бочку», «из печи»; «в сундук» as it always was).
        PlannedAction container = CompanionContainerCommands.parse(value, CompanionMarkerView.names());
        if (container != null) return container;
        // The field and the harvest need no model either: «собери урожай», «сделай огород», «посади морковь».
        if (bare.matches("^(?:собери|сними|убери)(?: мне| нам)?(?: весь| созревший)? урожай(?: рядом| вокруг| с огорода| с грядок| с фермы)?$"))
            return new PlannedAction("harvest_crops", 0, dev.aicompanion.entity.CompanionCrops.MAX_HARVEST, "any");
        // Bone meal of his bag: «удобри огород», «посыпь грядки мукой» on the young crops; «вырасти дерево» on the nearest sapling.
        if (bare.matches("^(?:удобри|подкорми)(?: мне| нам)?(?: весь)? (?:огород|грядки|грядку|урожай|посадки|ферму)(?: (?:костной )?мукой)?(?: рядом| вокруг)?$")
                || bare.matches("^(?:посыпь|посыпай)(?: мне| нам)? (?:огород|грядки|грядку|посадки|урожай) (?:костной )?мукой$"))
            return new PlannedAction("use_bone_meal", 0, Math.min(dev.aicompanion.entity.CompanionCrops.MAX_HARVEST,
                    amount(said.count(), dev.aicompanion.entity.CompanionCrops.MAX_HARVEST, dev.aicompanion.entity.CompanionCrops.MAX_HARVEST, dev.aicompanion.entity.CompanionCrops.MAX_HARVEST)), "any");
        // One sapling at a time: «вырасти два дерева» is left to the model, which can say so.
        if (said.count() <= 1 && (bare.matches("^(?:вырасти|выращи|удобри|подкорми)(?: мне| нам)? (?:дерево|деревце|саженец)(?: (?:костной )?мукой)?(?: рядом)?$")
                || bare.matches("^посыпь(?: мне| нам)? саженец (?:костной )?мукой$")))
            return new PlannedAction("use_bone_meal", 0, 1, "sapling");
        if (bare.matches("^(?:сделай|разбей|вскопай|создай)(?: мне| нам| себе)? (?:небольшой |маленький )?(?:огород|огородик|грядки|грядку|ферму(?: пшеницы)?)(?: у воды| рядом)?$"))
            return new PlannedAction("farm_crops", 0, dev.aicompanion.entity.CompanionCrops.DEFAULT_TILES, "minecraft:wheat_seeds");
        // Count 0 is all the bag holds (CompanionSowing): «всю пшеницу», «весь картофель», «все семена», «всё», and no other word of much.
        // «Пожалуйста» anywhere is no part of it.
        String planting = plain(text.replaceAll("(?iu)[,\\s]*пожалуйста[,\\s]*", " "), name);
        var every = Pattern.compile("^(?:посади|засади|посей|высади)(?: мне| нам)? все( семена| семечки)?(?: у воды| рядом)?$").matcher(planting);
        if (every.matches()) return new PlannedAction("farm_crops", 0, PlannedAction.ALL_CARRIED, every.group(1) == null ? "all" : "seeds");
        var asked = CompanionNumbers.parse(planting);
        var sow = Pattern.compile("^(?:посади|засади|посей|высади)(?: мне| нам)?( весь)?(?: семена| семечки)?\\s+(пшениц\\p{L}*|морков\\p{L}*|картош\\p{L}*|картофел\\p{L}*|свекл\\p{L}*|тыкв\\p{L}*|арбуз\\p{L}*)(?: у воды| рядом)?$").matcher(asked.rest());
        if (sow.matches()) {
            var crop = dev.aicompanion.entity.CompanionCrops.Kind.of(switch (sow.group(2).substring(0, 4)) {
                case "морк" -> "carrot";
                case "карт" -> "potato";
                case "свек" -> "beetroot";
                case "тыкв" -> "pumpkin";
                case "арбу" -> "melon";
                default -> "wheat";
            });
            boolean whole = sow.group(1) != null || asked.count() == CompanionNumbers.AS_MANY && planting.matches("(?U).*\\b(?:всю|все)\\b.*");
            int count = whole ? PlannedAction.ALL_CARRIED
                    : amount(asked.count(), dev.aicompanion.entity.CompanionCrops.DEFAULT_TILES, dev.aicompanion.entity.CompanionCrops.MAX_TILES, dev.aicompanion.entity.CompanionCrops.MAX_TILES);
            return count <= dev.aicompanion.entity.CompanionCrops.MAX_TILES ? new PlannedAction("farm_crops", 0, count, crop.seedId()) : null;
        }
        return null;
    }

    private static int amount(int said, int none, int asMany, int more) {
        return said > 0 ? said : said == CompanionNumbers.AS_MANY ? asMany : said == CompanionNumbers.MORE ? more : none;
    }

    /** The animal named in a pen or breeding phrase. */
    private static String penKind(String word) {
        return word == null || word.equals("животных") ? "any" : "minecraft:" + (word.startsWith("коров") ? "cow" : word.startsWith("ов") ? "sheep"
                : word.startsWith("свин") ? "pig" : word.startsWith("крол") ? "rabbit" : "chicken");
    }
}
