package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionMarkerNames;

import java.util.List;
import java.util.Set;

/**
 * «Поешь», «съешь что-нибудь», «перекуси»: the bare request to eat is a local order; a request with more in it is the model's, which
 * has the eat_food step. A question, a negation and an object («съешь его») are neither.
 */
public final class CompanionEatCommands {
    private static final Set<String> VERBS = Set.of("поешь", "съешь", "перекуси", "похавай", "покушай");
    /** Words that only soften or address the request; any other word makes it more than a bare «поешь». */
    private static final Set<String> FILLERS = Set.of("пожалуйста", "пожалуста", "плиз", "ну", "эй", "давай", "ка", "бро", "братан", "друг", "дружище", "быстро", "быстрее",
            "скорее", "уже", "сейчас", "что", "чего", "нибудь", "то", "хоть", "немного", "чуть", "чутка", "сам");
    /** Right after the verb these make it a thing eaten, not a meal: «съешь его». */
    private static final Set<String> OBJECTS = Set.of("его", "ее", "их", "это", "этого", "эту", "этот", "эти", "тебя");

    private CompanionEatCommands() { }

    /** The whole phrase is a request to eat and nothing else (the name of the companion and the softening words aside). */
    public static boolean bare(String text, String companionName) {
        if (text.contains("?")) return false;
        List<String> name = CompanionMarkerNames.tokens(companionName);
        boolean verb = false;
        for (String word : CompanionMarkerNames.tokens(text)) {
            if (VERBS.contains(word)) verb = true;
            else if (!FILLERS.contains(word) && !name.contains(word)) return false;
        }
        return verb;
    }

    /** The phrase asks him to eat, with whatever else: not a question, not «не поешь», not a thing to eat. For the model to be made to plan it. */
    public static boolean asks(String text) {
        if (text.contains("?")) return false;
        List<String> words = CompanionMarkerNames.tokens(text);
        for (int i = 0; i < words.size(); i++) {
            if (!VERBS.contains(words.get(i))) continue;
            boolean negated = i > 0 && (words.get(i - 1).equals("не") || words.get(i - 1).equals("ни"));
            boolean object = i + 1 < words.size() && OBJECTS.contains(words.get(i + 1));
            if (!negated && !object) return true;
        }
        return false;
    }
}
