package dev.aicompanion.client;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The queue policy of local orders: which commands replace the plans in the queue, which only ask and let the work
 * go on, and which are urgent enough to put the running dig aside instead of stopping it.
 */
final class CompanionOrderPolicy {
    /** The reason {@code cancelPendingPlans} gets for a cancel word: the queue ends its tasks as the player's cancel, so a parked smelt is released. */
    static final String PLAYER_CANCEL = "player_cancel";
    /** The reason for an order that cannot wait for the dig to end («иди сюда», «стой», «защищай»): the dig is put aside for later, not stopped. */
    static final String URGENT_ORDER = "urgent_order";
    private static final Set<String> URGENT_COMMANDS = Set.of("companion summon", "companion stay", "companion guard", "companion guard shield", "companion enter_room");
    private static final Set<String> URGENT_ACTIONS = Set.of("come", "wait", "protect", "enter_room");

    private CompanionOrderPolicy() { }

    /** Every local command but a work request, and the model's plans that start with these, replace the plans in the queue. */
    static boolean cancelsPlans(String command) {
        if (CompanionLocalCommands.GUITAR_MOOD_HELP.equals(command)) return false;
        // Refused on the server while he is at work (CompanionNewYear), so no plan of the player's is dropped for it.
        if (command.startsWith(CompanionNewYearCommands.PREFIX) || command.startsWith(CompanionGestureCommands.PREFIX)) return false;
        if (command.equals("companion fishing_ask") || command.equals("companion fishing_decline")) return false;
        if (command.startsWith(CompanionBreathBetClient.COMMAND)) return false;
        if (command.startsWith("companion pet_reply ")) return false;
        // The mode of his own deeds is no order to drop the plans the player gave.
        if (command.equals("companion goal status") || command.equals("companion goal cancel") || command.equals("companion goal defer")) return false;
        if (command.startsWith("companion memory ")) return false;
        if (command.equals(CompanionLocalCommands.KEEP_GIFT_COMMAND)) return false;
        // It has no step of its own for another dimension to refuse: the chat drops the queue itself (CompanionLocalAnswers).
        if (command.equals(CompanionCallPhrases.COMMAND)) return false;
        // A meal is a side act: whatever he is busy with goes on, and it is answered without waiting for it (CompanionParkLink.submit).
        if (command.equals("companion eat") || command.startsWith("companion drink ")) return false;
        // «Продолжай работу и добудь угля»: both wait their turn, the work he is on is not broken off.
        if (CompanionLocalCommands.RESUME_PAIR.matcher(command).matches()) return false;
        // Naming a place is a word, not an order: whatever he is busy with goes on, as with the home.
        if (command.startsWith("companion place remember ") || command.startsWith("companion place point ")) return false;
        // Forgetting a marker is a word about the player's list too: the walk he is on goes on.
        if (command.startsWith("companion place forget")) return false;
        // «Куда идёшь?» is a question: whatever he is busy with goes on.
        if (command.startsWith("companion where_going")) return false;
        if (command.startsWith("companion world_clock ")) return false;
        // «Построй новый портал» answers his offer to lead the player to one: it replaces that walk.
        return !command.startsWith("companion work ") && !command.startsWith("companion autonomy ") || command.startsWith("companion work hunt_mobs ")
                // In the fight itself it comes before the work he is on; away from it the long goal waits its turn.
                || command.equals("companion work pursue_goal 1 defeat_ender_dragon") && CompanionWorkCommands.dragonFight.getAsBoolean()
                || command.equals("companion work build_portal 1 new");
    }

    /**
     * «Отмена» and «отмени…» cancel for good; «стоп» and the other stop words only stop, and a smelt parked meanwhile is orphaned for him to collect.
     * «Иди сюда», «стой» and «защищай» give URGENT_ORDER: the dig that is running is put aside for later instead.
     */
    static String cancelReason(String text, String action) {
        boolean cancel = "companion stop".equals(action) && CompanionLocalCommands.MENTIONED_STOP.matcher(text.toLowerCase(Locale.ROOT).replace('ё', 'е'))
                .replaceAll(" ").matches("(?sU).*\\b(отмена|отмени)\\b.*");
        // The «отмени» in «Стоп! Отмени цель, если что» belongs to the condition, not to the immediate pause.
        if (cancel && CompanionLocalCommands.PLAIN_STOP.matcher(text).find() && CompanionLocalCommands.GOAL_CONDITION.matcher(text).find()
                && text.matches("(?isU).*\\b(?:отмени|отмена)\\b[^.!?]*\\b(?:цель|цели|дракона)\\b.*")) return "local_command";
        return cancel ? PLAYER_CANCEL : URGENT_COMMANDS.contains(action) ? URGENT_ORDER : "local_command";
    }

    /** The reason a model's plan that starts with a priority order cancels the queue for. */
    static String priorityReason(List<PlannedAction> actions) {
        return URGENT_ACTIONS.contains(actions.getFirst().type()) ? URGENT_ORDER : "priority_player_order";
    }

    static boolean priorityOrder(List<PlannedAction> actions) {
        return !actions.isEmpty() && (List.of("stop", "come", "enter_room", "equip_item", "unequip_item", "hunt_mobs", "follow", "wait", "protect", "stop_protect", "enter_portal")
                .contains(actions.getFirst().type())
                || "build_portal".equals(actions.getFirst().type()) && "new".equals(actions.getFirst().item())
                || "defeat_ender_dragon".equals(actions.getFirst().item()) && CompanionWorkCommands.dragonFight.getAsBoolean());
    }
}
