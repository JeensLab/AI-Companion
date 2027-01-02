package dev.aicompanion.client;

import java.util.regex.Pattern;

/** Whole-work phrases and bans: «сплавь всё железо», «всю руду» and what forbids them (SMELT, ORE). */
final class WorkBanCommands {
    private WorkBanCommands() { }

    /** Said for politeness or haste, they change neither an order nor a ban. */
    private static final String POLITE = "пожалуйста|пж|плиз|спасибо|ка|ну|окей|ок|ладно|хорошо|слушай|эй|олежа|бро|брат|братан|теперь|сейчас|щас";

    /** Fillers of an order of either work: how fast, how politely, and that it is all of it. */
    private static final String MANNER = "не мешкая|не спеша|не торопясь|не торопись|будь добра?|будь другом|прямо сейчас|прямо|побыстрее|поскорее|дружище"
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
}
