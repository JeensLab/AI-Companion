package dev.aicompanion.client;

import java.util.regex.Pattern;

/** Pens, breeding and the field: the animals and the crops. */
final class WorkFarmCommands {
    private WorkFarmCommands() { }

    private static final String ANIMALS = "(?:\\s+(коров|корову|коровы|коровок|овец|овцу|овцы|овечек|свиней|свинью|свиньи|свинок|куриц|курицу|курицы|курочек|курей|кур|кроликов|кролика|кролей))?";
    private static final Pattern ANOTHER_PEN = Pattern.compile("^(?:сделай|построй)(?: мне| нам| себе)? (?:еще(?: один)?|новый|второй|другой) загон(?: для)?"
            + ANIMALS.replace("))?", "|животных))?") + "$");
    private static final Pattern PEN = Pattern.compile("^(?:сделай|построй)(?: мне| нам| себе)? загон(?: для)?" + ANIMALS + "$");
    private static final Pattern BREED = Pattern.compile("^разведи" + ANIMALS + "$");
    private static final String WHOM = "(?: всех)?" + ANIMALS.replace("))?", "|животных))") + "(?: обратно)?";
    private static final Pattern LURE = Pattern.compile("^(?:загони" + WHOM + "(?: в загон)?|(?:заведи|замани)" + WHOM + " в загон|загони(?:(?: всех)?(?: обратно)? в загон)?)$");
    private static final Pattern ANY_PEN = Pattern.compile("^(?:сделай|построй)(?: мне| нам| себе)? загон для (?:животных|скота|скотины|зверей)$");

    private static final Pattern HARVEST = Pattern.compile("^(?:собери|сними|убери)(?: мне| нам)?(?: весь| созревший)? урожай(?: рядом| вокруг| с огорода| с грядок| с фермы)?$");
    private static final Pattern BONE_MEAL = Pattern.compile("^(?:удобри|подкорми)(?: мне| нам)?(?: весь)? (?:огород|грядки|грядку|урожай|посадки|ферму)(?: (?:костной )?мукой)?(?: рядом| вокруг)?$");
    private static final Pattern BONE_MEAL_DUST = Pattern.compile("^(?:посыпь|посыпай)(?: мне| нам)? (?:огород|грядки|грядку|посадки|урожай) (?:костной )?мукой$");
    private static final Pattern SAPLING = Pattern.compile("^(?:вырасти|выращи|удобри|подкорми)(?: мне| нам)? (?:дерево|деревце|саженец)(?: (?:костной )?мукой)?(?: рядом)?$");
    private static final Pattern SAPLING_DUST = Pattern.compile("^посыпь(?: мне| нам)? саженец (?:костной )?мукой$");
    private static final Pattern FARM = Pattern.compile("^(?:сделай|разбей|вскопай|создай)(?: мне| нам| себе)? (?:небольшой |маленький )?(?:огород|огородик|грядки|грядку|ферму(?: пшеницы)?)(?: у воды| рядом)?$");
    /** Count 0 is all the bag holds (CompanionSowing): «всю пшеницу», «весь картофель», «все семена», «всё», and no other word of much. */
    private static final Pattern SOW_EVERY = Pattern.compile("^(?:посади|засади|посей|высади)(?: мне| нам)? все( семена| семечки)?(?: у воды| рядом)?$");
    private static final Pattern SOW = Pattern.compile("^(?:посади|засади|посей|высади)(?: мне| нам)?( весь)?(?: семена| семечки)?\\s+(пшениц\\p{L}*|морков\\p{L}*|картош\\p{L}*|картофел\\p{L}*|свекл\\p{L}*|тыкв\\p{L}*|арбуз\\p{L}*)(?: у воды| рядом)?$");

    /** Pens, breeding and the herding of the animals. */
    static PlannedAction recognizeAnimals(WorkPhrases p) {
        String value = p.value, bare = p.bare;
        CompanionNumbers.Said said = p.said;
        // «Построй ещё один загон»: one more, though a finished one stands.
        var another = ANOTHER_PEN.matcher(value);
        if (another.matches()) return new PlannedAction("build_pen", 0, 4, dev.aicompanion.entity.CompanionPenHerding.ANOTHER + penKind(another.group(1)));
        var pen = PEN.matcher(bare);
        var breed = BREED.matcher(bare);
        if (pen.matches() || breed.matches() && said.count() == 0) {
            String word = pen.matches() ? pen.group(1) : breed.group(1);
            String kind = penKind(word);
            return pen.matches() ? new PlannedAction("build_pen", 0, WorkPhrases.amount(said.count(), 4, 8, 8), kind) : new PlannedAction("breed_animals", 0, 1, kind);
        }
        // «Загони коров в загон», «замани кур в загон»: the same step, which brings them into a pen that stands, his or the player's, as many as it holds. «Заведи» and «замани» only
        // with the pen named.
        var lure = LURE.matcher(bare);
        if (lure.matches()) {
            String word = lure.group(1) != null ? lure.group(1) : lure.group(2);
            return new PlannedAction("build_pen", 0, WorkPhrases.amount(said.count(), 8, 8, 8), dev.aicompanion.entity.CompanionPenHerding.INTO + penKind(word));
        }
        if (ANY_PEN.matcher(bare).matches()) return new PlannedAction("build_pen", 0, WorkPhrases.amount(said.count(), 4, 8, 8), "any");
        return null;
    }

    /** The harvest, bone meal, the field and the sowing, read after the storage orders. */
    static PlannedAction recognizeField(WorkPhrases p) {
        String bare = p.bare;
        CompanionNumbers.Said said = p.said;
        // The field and the harvest need no model either: «собери урожай», «сделай огород», «посади морковь».
        if (HARVEST.matcher(bare).matches())
            return new PlannedAction("harvest_crops", 0, dev.aicompanion.entity.CompanionCrops.MAX_HARVEST, "any");
        // Bone meal of his bag: «удобри огород», «посыпь грядки мукой» on the young crops; «вырасти дерево» on the nearest sapling.
        if (BONE_MEAL.matcher(bare).matches() || BONE_MEAL_DUST.matcher(bare).matches())
            return new PlannedAction("use_bone_meal", 0, Math.min(dev.aicompanion.entity.CompanionCrops.MAX_HARVEST,
                    WorkPhrases.amount(said.count(), dev.aicompanion.entity.CompanionCrops.MAX_HARVEST, dev.aicompanion.entity.CompanionCrops.MAX_HARVEST, dev.aicompanion.entity.CompanionCrops.MAX_HARVEST)), "any");
        // One sapling at a time: «вырасти два дерева» is left to the model, which can say so.
        if (said.count() <= 1 && (SAPLING.matcher(bare).matches() || SAPLING_DUST.matcher(bare).matches()))
            return new PlannedAction("use_bone_meal", 0, 1, "sapling");
        if (FARM.matcher(bare).matches())
            return new PlannedAction("farm_crops", 0, dev.aicompanion.entity.CompanionCrops.DEFAULT_TILES, "minecraft:wheat_seeds");
        // «Пожалуйста» anywhere is no part of it.
        String planting = p.planting;
        var every = SOW_EVERY.matcher(planting);
        if (every.matches()) return new PlannedAction("farm_crops", 0, PlannedAction.ALL_CARRIED, every.group(1) == null ? "all" : "seeds");
        var asked = CompanionNumbers.parse(planting);
        var sow = SOW.matcher(asked.rest());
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
                    : WorkPhrases.amount(asked.count(), dev.aicompanion.entity.CompanionCrops.DEFAULT_TILES, dev.aicompanion.entity.CompanionCrops.MAX_TILES, dev.aicompanion.entity.CompanionCrops.MAX_TILES);
            return count <= dev.aicompanion.entity.CompanionCrops.MAX_TILES ? new PlannedAction("farm_crops", 0, count, crop.seedId()) : null;
        }
        return null;
    }

    /** The animal named in a pen or breeding phrase. */
    private static String penKind(String word) {
        return word == null || word.equals("животных") ? "any" : "minecraft:" + (word.startsWith("коров") ? "cow" : word.startsWith("ов") ? "sheep"
                : word.startsWith("свин") ? "pig" : word.startsWith("крол") ? "rabbit" : "chicken");
    }

    private static final Pattern COMPOST_MEAL = Pattern.compile("^(?:сделай|наделай|приготовь|добудь) (?:(\\d{1,2}) )?костн(?:ую|ой) мук[уи] (?:в|на|из) компостер[ае]$");
    private static final Pattern COMPOST_SCRAP = Pattern.compile("^(?:перегной|переработай|закинь|положи|кинь|засыпь) (?:весь )?(?:хлам|мусор|растительный хлам|растительный мусор) в компостер[е]?$");
    private static final Pattern COMPOST_PUT = Pattern.compile("^(?:закинь|положи|кинь|брось|засыпь|загрузи) (?:(\\d{1,2}) |все |всю )?(\\p{L}+) в компостер$", Pattern.UNICODE_CHARACTER_CLASS);
    private static final String[][] COMPOST_GROUPS = {{"саженц", "saplings"}, {"семен", "seeds"}, {"семян", "seeds"}, {"листв", "leaves"}, {"листь", "leaves"}};

    /**
     * «Сделай костную муку в компостере», «закинь саженцы в компостер» (CompanionComposting): scrap until it ends or so much bone meal,
     * or a named group, all of it or so many. Only these plain phrases; a thing by its own name, «и», «потом» go to the model.
     */
    public static String compost(String text, String name) {
        String value = WorkPhrases.plain(text, name).replaceAll("\\s+", " ");
        var meal = COMPOST_MEAL.matcher(value);
        if (meal.matches()) return WorkPhrases.number(meal.group(1)) < 0 ? null : "companion work compost_items " + WorkPhrases.number(meal.group(1)) + " scrap";
        if (COMPOST_SCRAP.matcher(value).matches()) return "companion work compost_items " + PlannedAction.ALL_CARRIED + " scrap";
        var put = COMPOST_PUT.matcher(value);
        String group = put.matches() ? WorkPhrases.word(COMPOST_GROUPS, put.group(2)) : null;
        if (group == null || WorkPhrases.number(put.group(1)) < 0) return null;
        return "companion work compost_items " + WorkPhrases.number(put.group(1)) + " " + group;
    }
}
