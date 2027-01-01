package dev.aicompanion.client;

import dev.aicompanion.CompanionDiagnostics;
import dev.aicompanion.entity.CompanionRoad;
import dev.aicompanion.entity.CompanionWhereGoing;
import net.minecraft.client.Minecraft;

/** «Куда идёшь?»: asked of the server, which alone knows his walk; the question and the answer are kept in the model's history like the other local answers. */
final class CompanionWhereGoingClient {
    private CompanionWhereGoingClient() { }

    static boolean answer(String action, String text, String trace, CompanionClientSession session) {
        String asked = "companion " + CompanionWhereGoing.ACTION;
        // «Что ты делаешь?» is the same kind of question («… now»), answered from the same facts.
        String here = asked + " " + CompanionWhereGoing.HERE;
        if (action == null || !action.equals(asked) && !action.startsWith(asked + " ")) return false;
        String item = action.substring(asked.length()).strip();
        var client = Minecraft.getInstance();
        var server = client.getSingleplayerServer();
        if (server == null || client.player == null || client.level == null) return false;
        CompanionDiagnostics.event(trace, "message_route", "route", "local_where_going");
        var playerId = client.player.getUUID();
        var world = client.level;
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(playerId);
            if (player == null) return;
            var result = dev.aicompanion.entity.CompanionEvents.executeAction(player, CompanionWhereGoing.ACTION, item, 1);
            client.execute(() -> {
                if (client.level != world) return;
                // The server has no data for the question about the road: the model answers, nothing is made up.
                if (CompanionRoad.ASK_MODEL.equals(result.message())) {
                    CompanionChatScreen.askModel(text, trace, session.actions().askedNow(), CompanionChatScreen.deathTurn(), session);
                    return;
                }
                OpenRouterClient.recordLocalExchange(text, result.message());
                CompanionChatScreen.addVoiceReply(result.message(), trace, "local_where_going", !action.equals(here));
                // «Где ты?»: the coordinates are for the eyes, the voice stops before them.
                if (action.equals(here)) CompanionSpeech.speak(CompanionDialogue.speakable(result.message()), trace);
            });
        });
        return true;
    }
}
