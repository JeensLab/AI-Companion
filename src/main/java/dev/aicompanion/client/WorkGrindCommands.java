package dev.aicompanion.client;

import java.util.List;
import java.util.regex.Pattern;

/** «Почини кирку», «сними чары с меча» and what the words said of the model's disenchant step. */
final class WorkGrindCommands {
    private WorkGrindCommands() { }

/** Lower case, ё as е, without his name in front and the full stop or «!» at the end. */
    private static final Pattern REPAIR = Pattern.compile("^(?:почини|почини-ка|подлатай)(?: свою| свои| твою| твои)? (.+)$");
    private static final Pattern DISENCHANT = Pattern.compile("^(?:сними|снимай|убери|счисти)(?: все)? чары (?:с|со) (всех )?(.+)$");
    private static final String[][] KINDS = {{"кирк", "pickaxe"}, {"топор", "axe"}, {"меч", "sword"}, {"лопат", "shovel"}, {"мотыг", "hoe"},
            {"шлем", "helmet"}, {"нагрудник", "chestplate"}, {"понож", "leggings"}, {"ботин", "boots"}, {"тяпк", "hoe"}, {"тяпок", "hoe"}, {"штан", "leggings"}, {"кирок", "pickaxe"}};
    private static final String[][] THINGS = {{"лук", "minecraft:bow"}, {"арбалет", "minecraft:crossbow"}, {"удочк", dev.aicompanion.entity.CompanionFishing.ROD},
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
        String value = WorkPhrases.plain(text, name).replaceAll("\\s+", " ");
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
        String kind = WorkPhrases.word(KINDS, parts[parts.length - 1]), thing = WorkPhrases.word(THINGS, parts[parts.length - 1]);
        String material = parts.length == 2 ? WorkPhrases.word(MATERIALS, parts[0]) : null;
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
        String said = WorkPhrases.plain(request, "").replaceAll("(?U)[\\s,]+(?:пожалуйста|плиз)(?!\\p{L})", "").replace(",", "");
        List<PlannedAction> steps = new java.util.ArrayList<>(decoded.actions());
        steps.replaceAll(step -> {
            if (!step.type().equals(dev.aicompanion.entity.CompanionGrinding.ACTION)) return step;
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
        if (steps.equals(decoded.actions())) return decoded;
        List<PlannedAction> checked = List.copyOf(steps);
        CompanionPlanCodec.requireValidSteps(checked);
        return new CompanionReply(decoded.text(), checked, decoded.repeat());
    }

    private static boolean found(String pattern, String text) { return Pattern.compile(pattern).matcher(text).find(); }
}
