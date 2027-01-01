package dev.aicompanion.client;

import java.util.regex.Pattern;

/** Gathering: fishing, stone, loose blocks, flint, diamonds, leaves, wood and ore, once the count is read. */
final class WorkGatherCommands {
    private WorkGatherCommands() { }

    private static final Pattern FISH_TRIP = Pattern.compile("^(?:порыбачь(?:ка)?|рыбачь|(?:иди|сходи|пойди) (?:порыбачь|на рыбалку)|полови(?:ка)? (?:рыбу|рыбы|рыбку))(?: рядом| тут| здесь)?$");
    private static final Pattern FISH_ORDER = Pattern.compile("^(налови|поймай|вылови)(?:ка)?(?: мне| нам| себе)? (?:рыбу|рыбы|рыб|рыбку|рыбки|рыбок|рыбину|рыбин)(?: удочкой| на удочку)?$");
    private static final String DIG = "(?:(?:до|да)будь(?:ка)?|накопай|наковыряй|собери|найди|поищи|ищи)";
    private static final Pattern STONE = Pattern.compile("^" + DIG + "(?: мне| нам| себе)?\\s+(?:камень|камня|камней|булыжник|булыжника)(?:\\s+(?:блоков|штук))?(?:\\s+(?:рядом|поблизости))?$");
    private static final Pattern LOOSE = Pattern.compile("^(?:(?:до|да)будь(?:ка)?|накопай|набери|выкопай)(?: мне| нам| себе)?\\s+(?:(?:блоков|блока|блок|штук|штуки)\\s+)?"
            + "(красный песок|красного песка|красному песку|песок|песка|песку|гравий|гравия|гравию)(?:\\s+(?:блоков|штук))?(?:\\s+(?:рядом|поблизости))?$");
    private static final Pattern FLINT = Pattern.compile("^(?:(?:до|да)будь(?:ка)?|накопай|набери|выкопай)(?: мне| нам| себе)?\\s+(?:(?:штук|штуки)\\s+)?"
            + "(кремня|кремень|кремний|кремню)(?:\\s+(?:штук))?(?:\\s+(?:рядом|поблизости))?$");
    private static final Pattern DIAMONDS = Pattern.compile("^(?:(?:(?:до|да)будь(?:ка)?|накопай|наковыряй|выкопай|наколи|найди|поищи|ищи)(?: мне| нам| себе)?\\s+алмаз(?:а|ов|ы)?(?:\\s+(?:руды|руда|руду))?"
            + "|сходи(?: в шахту)? за алмазами|(?:копай|выкопай|накопай|прокопай) шахту до алмазов)$");
    private static final Pattern ONE_DIAMOND = Pattern.compile(".*\\sалмаз(?:\\s+(?:руды|руда|руду))?");
    private static final Pattern LEAVES = Pattern.compile("^(?:(?:до|да)будь(?:ка)?|собери|набери|нарви)(?: мне| нам| себе)?\\s+(листв\\p{L}*|листь\\p{L}*|листьев)"
            + "(?:\\s+(?:рядом|поблизости|с дерева|с деревьев|на дереве))?$");
    private static final Pattern WOOD = Pattern.compile("^(?:(?:сруби|наруби|поруби|наколи)(?: мне| нам| себе)?\\s+(?:дерево|дерева|деревце|дров|дрова|дровец|бревна|бревен|древесину|древесины)"
            + "|((?:до|да)будь(?:ка)?)(?: мне| нам| себе)?\\s+(?:дерево|дерева|древесину|древесины))"
            + "(?:\\s+(?:рядом|поблизости))?$");
    private static final Pattern ORE = Pattern.compile("^(?:(?:до|да)будь(?:ка)?|накопай|выкопай|наколи)(?: мне| нам| себе)?\\s+(угля|уголь|железа|железо|железной|меди|медь|медной|золота|золото|золотой"
            + "|алмазов|алмазы|алмаз|изумрудов|изумруды|изумруд|лазурита|лазурит|редстоуна|редстоун)(?:\\s+(?:руды|руда|руду))?(?:\\s+(?:рядом|поблизости))?$");

    static PlannedAction recognize(WorkPhrases p) {
        String value = p.value, bare = p.bare;
        CompanionNumbers.Said said = p.said;
        // «Порыбачь», «налови рыбы»: until he is stopped; «налови 5 рыб» so many, «поймай рыбу» one (CompanionFishing). A fish by its name is the model's.
        if (said.count() == 0 && dev.aicompanion.CompanionFishingInvitation.proposesTrip(value))
            return new PlannedAction("fish", 0, 3, dev.aicompanion.entity.CompanionFishing.ANY);
        if (said.count() == 0 && FISH_TRIP.matcher(bare).matches())
            return new PlannedAction("fish", 0, PlannedAction.ALL_CARRIED, dev.aicompanion.entity.CompanionFishing.ANY);
        var fishing = FISH_ORDER.matcher(bare);
        if (fishing.matches() && said.count() <= 64 && said.count() != CompanionNumbers.MORE)
            return new PlannedAction("fish", 0, fishCount(fishing.group(1), said.count()),
                    dev.aicompanion.entity.CompanionFishing.ANY);
        if (STONE.matcher(bare).matches()) {
            int count = WorkPhrases.amount(said.count(), 8, 64, 32);
            return count >= 1 && count <= 64 ? new PlannedAction("gather_stone", 0, count) : null;
        }
        // Loose blocks: the amount comes from said.count(); the anchors leave negations and compound phrases to the model.
        var loose = LOOSE.matcher(bare);
        if (loose.matches()) {
            String item = looseItem(loose.group(1));
            int count = WorkPhrases.amount(said.count(), 8, 64, 32);
            return count >= 1 && count <= 64 ? new PlannedAction("gather_loose", 0, count, item) : null;
        }
        if (FLINT.matcher(bare).matches()) {
            int count = WorkPhrases.amount(said.count(), 2, CompanionPlanCodec.FLINT_STEP, 4);
            return count >= 1 && count <= CompanionPlanCodec.FLINT_STEP ? new PlannedAction("gather_loose", 0, count, CompanionPlanCodec.FLINT) : null;
        }
        // Diamonds lie deep: unless the player says «рядом», the order is the long find_diamonds goal, not a search of the nearby ore.
        if (DIAMONDS.matcher(bare).matches()) {
            // «Алмаз» in the singular, with no number said, is one.
            boolean single = ONE_DIAMOND.matcher(bare).matches();
            int count = diamondCount(said, single);
            return count >= 1 && count <= dev.aicompanion.entity.CompanionPlaybooks.DIAMONDS_MAX ? new PlannedAction("pursue_goal", 0, count, "find_diamonds") : null;
        }
        // «Добудь листву», «собери листву», «набери листья», «добудь листья»: the leaves of the tree nearest him,
        // whatever species grows there, never its trunk. The species is resolved where the world is known (CompanionLeaves).
        if (LEAVES.matcher(bare).matches()) {
            // «Два стака» is 128, «добудь 500 листвы» is a few stacks: the plan takes the order in steps of a stack each, and the
            // chain the server plans splits it the same way — a long leaf order is not refused.
            int count = WorkPhrases.amount(said.count(), 16, dev.aicompanion.entity.CompanionWork.MAX_LEAVES, 32);
            return count >= 1 && count <= dev.aicompanion.entity.CompanionWork.MAX_LEAVES
                    ? new PlannedAction("obtain_item", 0, count, dev.aicompanion.entity.CompanionLeaves.FAMILY) : null;
        }
        // «Сруби дерево», «наруби дров», «добудь древесины»: the trunk, any species — the wood order the model used to plan, now without it.
        var wood = WOOD.matcher(bare);
        if (wood.matches()) {
            // «Добудь всё дерево», «добудь много дерева»: how much that is, the model says.
            if (wood.group(1) != null && (said.count() == CompanionNumbers.AS_MANY || said.count() == CompanionNumbers.MORE)) return null;
            int count = woodCount(said, value);
            return count >= 1 && count <= 16 ? new PlannedAction("gather_wood", 0, count, "") : null;
        }
        var ore = ORE.matcher(bare);
        if (ore.matches()) {
            String kind = oreKind(ore.group(1));
            int max = dev.aicompanion.entity.CompanionWork.MAX_ORE;
            int count = WorkPhrases.amount(said.count(), CompanionPlanRequirements.DEFAULT_ORE, max, 8);
            // More than one order holds goes to the model, which splits it into several steps.
            return count >= 1 && count <= max ? new PlannedAction("mine_ore", 0, count, "minecraft:" + kind + "_ore") : null;
        }
        return null;
    }

    /** A fish order's count: the number said, all the bag for «налови» or «сколько сможешь», one for «поймай рыбу». */
    private static int fishCount(String verb, int said) {
        if (said > 0) return said;
        if (said == CompanionNumbers.AS_MANY || "налови".equals(verb)) return PlannedAction.ALL_CARRIED;
        return 1;
    }

    /** The loose block named: red sand, gravel or plain sand. */
    private static String looseItem(String word) {
        if (word.startsWith("красн")) return "minecraft:red_sand";
        if (word.startsWith("грави")) return "minecraft:gravel";
        return "minecraft:sand";
    }

    /** A diamond order's count: one for a singular «алмаз» with no number, the playbook's default otherwise. */
    private static int diamondCount(CompanionNumbers.Said said, boolean single) {
        if (single && said.count() == 0) return 1;
        return WorkPhrases.amount(said.count(), dev.aicompanion.entity.CompanionPlaybooks.DIAMONDS_DEFAULT,
                dev.aicompanion.entity.CompanionPlaybooks.DIAMONDS_MAX, 8);
    }

    /** A wood order's count: trees turned into logs, or the usual amount for the words said. */
    private static int woodCount(CompanionNumbers.Said said, String value) {
        if (said.trees(value)) return Math.min(CompanionPlanCodec.WOOD_STEP, said.count() * CompanionNumbers.LOGS_A_TREE);
        return WorkPhrases.amount(said.count(), 8, 16, 16);
    }

    /** The ore kind named by the word of the ore order. */
    private static String oreKind(String word) {
        if (word.startsWith("угл") || word.equals("уголь")) return "coal";
        if (word.startsWith("желез")) return "iron";
        if (word.startsWith("мед")) return "copper";
        if (word.startsWith("золот")) return "gold";
        if (word.startsWith("алмаз")) return "diamond";
        if (word.startsWith("изумруд")) return "emerald";
        if (word.startsWith("лазурит")) return "lapis";
        return "redstone";
    }
}
