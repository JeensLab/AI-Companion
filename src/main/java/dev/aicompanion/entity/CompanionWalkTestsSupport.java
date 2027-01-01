package dev.aicompanion.entity;

import dev.aicompanion.client.CompanionHeadingCommands;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionParkLink;
import net.minecraft.server.level.ServerLevel;

/** Shared routing and queue plumbing for the walk order GameTests. */
final class CompanionWalkTestsSupport {
    static final String WALK = "companion work walk_heading 0 ", ASK = "companion where_going building ";

    private CompanionWalkTestsSupport() { }

    /** Delivers a chat phrase as the chat screen does before the order is queued: plan drops and the queue. */
    static void say(CompanionParkLink link, CompanionEntity companion, String text, String tag, boolean lineWaits) {
        String command = CompanionLocalCommands.route(text, "Олег");
        if (CompanionLocalCommands.cancelsPlans(command) || CompanionHeadingCommands.leavesTheRound(command, companion, lineWaits))
            link.cancelAll(false, false, false);
        if (!"companion stop".equals(command)) link.submit(CompanionLocalCommands.actions(command), tag, () -> false);
        else CompanionEvents.executeAction(((ServerLevel) companion.level()).getServer().getPlayerList().getPlayer(companion.getOwnerId()), "stop", "", 1);
    }
}
