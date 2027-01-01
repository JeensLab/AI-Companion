package dev.aicompanion.client;

import java.util.List;

/**
 * The chain of local work phrase parsers: each family reads the phrases it owns and returns null for the rest, in the
 * order their phrases have always taken priority.
 */
final class WorkCommandParser {
    interface Recognizer {
        PlannedAction recognize(WorkPhrases phrases, WorkContext context);
    }

    /** The families read before the numbers: pets, the horse, the building and the goals. */
    private static final List<Recognizer> BEFORE_NUMBERS = List.of(
            (phrases, context) -> WorkPetCommands.recognize(phrases),
            WorkBuildCommands::recognize);
    /** The families read once the count is known: gathering, animals, smelting and crafting, then the field. */
    private static final List<Recognizer> AFTER_NUMBERS = List.of(
            (phrases, context) -> WorkGatherCommands.recognize(phrases),
            (phrases, context) -> WorkFarmCommands.recognizeAnimals(phrases),
            (phrases, context) -> WorkCraftCommands.recognize(phrases),
            (phrases, context) -> WorkFarmCommands.recognizeField(phrases));

    private final WorkContext context;

    WorkCommandParser(WorkContext context) {
        this.context = context;
    }

    PlannedAction parse(String text, String name) {
        WorkPhrases phrases = new WorkPhrases(text, name);
        for (var recognizer : BEFORE_NUMBERS) {
            PlannedAction action = recognizer.recognize(phrases, context);
            if (action != null) return action;
        }
        // Numbers as people say them («пять», «двадцать», «сколько сможешь»), and the spoken «дабудь(-ка)» of the voice transcript.
        // A missing amount gets a default, an explicit zero goes to the model. The parser also folds whitespace.
        if (!phrases.numbersUnderstood()) return null;
        for (var recognizer : AFTER_NUMBERS) {
            PlannedAction action = recognizer.recognize(phrases, context);
            if (action != null) return action;
        }
        return null;
    }
}
