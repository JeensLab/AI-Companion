package dev.aicompanion.client;

import java.util.List;

/** Turns the model's words with a checked plan into the reply the player hears. */
final class CompanionPlanReply {
    private CompanionPlanReply() { }

    static CompanionReply finish(String reply, List<PlannedAction> actions, int repeat) {
        reply = CompanionDialogue.cleanReply(reply);
        String decent = CompanionDecency.clean(reply);
        if (!decent.equals(reply)) {
            dev.aicompanion.CompanionDiagnostics.event("", "reply_filtered", "keptCharacters", decent.length(), "cutCharacters", reply.length() - decent.length());
            // Nothing left to say is silence, not «the model returned an empty answer».
            if (decent.isBlank() && actions.isEmpty()) return new CompanionReply("", List.of(), 1);
            reply = decent;
        }

        if (reply.isBlank() || (!actions.isEmpty() && reply.matches("(?s).*(План принят|Понял, выполняю|Результат сообщу после действий).*"))) {
            if (actions.isEmpty()) throw new IllegalStateException("Модель вернула пустой ответ без команд. Попробуй повторить просьбу или выбрать другую модель в настройках.");
            reply = CompanionDialogue.acknowledge(actions, repeat);
        }

        // A plan is an intention. Completion is spoken only after the server verifies the result.
        if (!actions.isEmpty()) reply = CompanionDialogue.acknowledge(actions, repeat);

        // The acknowledgement may quote the model's own words: a place name it chose.
        return new CompanionReply(CompanionDecency.clean(reply), List.copyOf(actions), repeat);
    }
}
