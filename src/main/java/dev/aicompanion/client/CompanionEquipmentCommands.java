package dev.aicompanion.client;

/** Small local grammar for explicit requests; compound requests are left to the model. */
public final class CompanionEquipmentCommands {
    private CompanionEquipmentCommands() { }

    public static String parse(String text) {
        String normalized = text.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е');
        if (normalized.contains(" и ")) return null;
        // «Сними, пожалуйста, чары с меча» is the grindstone (the model reads that order), not the sword out of his hand.
        if (normalized.matches("(?sU).*\\b(?:чары|зачаровани\\p{L}*)\\b.*")) return null;
        if (normalized.matches("(?sU).*\\bне\\s+(используй|возьми|экипируй|надень|одень|достань).*")) return null;
        if (wholeSet(normalized)) return "companion equip armor auto";
        boolean remove = normalized.matches("(?s).*(убери|сними|спрячь).*");
        boolean equip = normalized.matches("(?s).*(возьми|достань|экипируй|надень|одень|используй).*");
        if (!remove && !equip) return null;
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
