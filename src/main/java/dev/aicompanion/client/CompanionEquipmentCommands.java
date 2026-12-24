package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionMarkerNames;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** Small local grammar for explicit requests; whatever says more than one thing taken or put away is left to the model. */
public final class CompanionEquipmentCommands {
    /** What is taken in hand, put on or put away. */
    private static final Pattern THING = Pattern.compile("(кирк|топор|меч|лопат|мотыг|щит|шлем|нагрудник|понож|ботин)\\p{L}*|(?:сет|брон|комплект|доспех)\\p{L}*");
    /** The words an order about one thing may hold besides it, his name and {@link CompanionEatCommands#FILLERS}. */
    private static final Pattern KNOWN = Pattern.compile("(?:убери|сними|спрячь|возьми|достань|используй|экипируй|наден|надева|одень|одева)\\p{L}*|надеть|одеть"
            // What it is made of and which one it is.
            + "|(?:деревян|камен|желез|золот|алмаз|незерит|кожан|кольчуж|зачарован)\\p{L}*(?:ый|ий|ой|ую|ая|ое|ые)|железа|золота|алмаза|алмазов|незерита"
            + "|(?:лучш|хорош|нов|сво|тво|сам)\\p{L}+|эт(?:от|у|а|и|о)|его|ее|их|все|всю|весь|вот|оружие|инструмент|предмет|вещь"
            // Where on him: his hands, his body, his bag.
            + "|в|во|на|из|с|со|(?:рук|голов|ног|груд|сумк|инвентар|рюкзак)\\p{L}*|(?:лев|прав)(?:ую|ой|ая)|вторую|себ[яе]|собой"
            + "|у|тебя|тебе|есть|как(?:ая|ой|ие)|котор\\p{L}+"
            // Words around the order: «хорошо, возьми меч», «возьми меч, крипер!».
            + "|олежа|брат|ладно|ок|окей|ok|спасибо|слушай|так|теперь|тогда|срочно|просто|опять|снова|обратно|осторожно|там|тут|сзади|зомби|(?:крипер|скелет|паук|моб|монстр|враг)[ыи]?");

    private CompanionEquipmentCommands() { }

    public static String parse(String text, String companionName) {
        String normalized = text.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е');
        if (!oneThing(normalized, companionName)) return null;
        if (wholeSet(normalized)) return "companion equip armor auto";
        boolean remove = normalized.matches("(?s).*(убери|сними|спрячь).*");
        boolean equip = normalized.matches("(?s).*(возьми|достань|экипируй|надень|одень|используй).*");
        // Neither, or both: «убери меч, возьми кирку».
        if (remove == equip) return null;
        String category = normalized.contains("кирк") ? "pickaxe" : normalized.contains("топор") ? "axe"
                : normalized.contains("меч") ? "sword" : normalized.contains("лопат") ? "shovel"
                : normalized.contains("мотыг") ? "hoe" : normalized.contains("щит") ? "shield"
                : normalized.contains("шлем") ? "helmet" : normalized.contains("нагрудник") ? "chestplate"
                : normalized.contains("понож") ? "leggings" : normalized.contains("ботин") ? "boots" : null;
        if (category == null) return remove && normalized.contains("рук") ? "companion unequip mainhand" : null;
        String slot = switch (category) {
            case "helmet" -> "head";
            case "chestplate" -> "chest";
            case "leggings" -> "legs";
            case "boots" -> "feet";
            case "shield" -> "offhand";
            default -> normalized.contains("лев") || normalized.contains("вторую руку") ? "offhand" : "mainhand";
        };
        if (remove) return "companion unequip " + slot;
        String material = normalized.contains("деревян") ? "wooden" : normalized.contains("камен") ? "stone"
                : normalized.contains("желез") ? "iron" : normalized.contains("золот") ? "golden"
                : normalized.contains("алмаз") ? "diamond" : normalized.contains("незерит") ? "netherite"
                : normalized.contains("кожан") ? "leather" : normalized.contains("кольчуж") ? "chainmail" : null;
        String item = material == null || "shield".equals(category) ? category : "minecraft:" + material + "_" + category;
        return "companion equip " + item + " " + slot;
    }

    /**
     * True when every word is understood and one thing at most is named. A chest, another order, a second thing, a negation or an
     * enchantment («из сундука», «сруби дерево», «меч, щит», «чары с меча») is more than taking one thing in hand, and it would be lost.
     */
    private static boolean oneThing(String normalized, String companionName) {
        List<String> name = CompanionMarkerNames.tokens(companionName);
        Set<String> things = new HashSet<>();
        for (String word : CompanionMarkerNames.tokens(normalized)) {
            var thing = THING.matcher(word);
            if (thing.matches()) things.add(thing.group(1) == null ? "set" : thing.group(1));
            else if (!KNOWN.matcher(word).matches() && !CompanionEatCommands.FILLERS.contains(word) && !name.contains(word)) return false;
        }
        return things.size() <= 1;
    }

    /**
     * «Надень сетик», «надевай всё», «оденься в броню»: the whole set at once, not one piece through the model (stream 29.11,
     * #271). Not a negation, a question, taking off, a named piece or material (the old path keeps those), or armor for someone else.
     */
    private static boolean wholeSet(String normalized) {
        return normalized.matches("(?sU).*\\b(?:наден\\p{L}*|надева\\p{L}*|надеть|одень\\p{L}*|одева\\p{L}*|одеть|экипируй\\p{L}*)\\b.*")
                && normalized.matches("(?sU).*\\b(?:сет\\p{L}*|брон\\p{L}*|все|всю|весь|комплект\\p{L}*|доспех\\p{L}*)\\b.*")
                && !normalized.matches("(?sU).*(?:\\?|\\bне\\b|убери|сними|снять|спрячь).*")
                && !normalized.matches("(?sU).*(?:шлем|нагрудник|понож|ботин|щит|меч|кирк|топор|лопат|мотыг|деревян|камен|желез|золот"
                        + "|алмаз|незерит|кожан|кольчуж).*")
                && !normalized.matches("(?sU).*\\b(?:меня|мне|ему|ей|на\\s+(?!себя\\b)\\p{L}+)\\b.*");
    }
}
