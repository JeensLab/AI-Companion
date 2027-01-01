package dev.aicompanion.client;

import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionFishing;
import net.minecraft.client.Minecraft;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BooleanSupplier;

/** His rare offer of the underwater bet, the answer to it, and the order itself (the bet runs on the server, CompanionBreathBet). */
public final class CompanionBreathBetClient {
    public static final String COMMAND = CompanionBreathBetState.COMMAND;
    public static final String DECLINE = CompanionBreathBetState.DECLINE;
    private static final List<String> OFFERS = List.of("Спорим, кто дольше под водой? Ты ныряешь, я засекаю.",
            "Водичка что надо. Давай на спор: кто дольше просидит под водой?",
            "Слабо продержаться под водой? Давай спор, я за секундомер.");
    private static final CompanionBreathBetState STATE = new CompanionBreathBetState();

    private CompanionBreathBetClient() { }

    public static void reset() { STATE.reset(); }

    /** Another line of his took the place of the offer: «давай» after it is not about the bet. */
    static void cancel() { STATE.cancel(); }

    static boolean invite(CompanionEntity speaker, BooleanSupplier quiet) {
        var client = Minecraft.getInstance();
        var player = client.player;
        if (player == null || client.level == null || !OpenRouterConfig.UNDERWATER_BET.get()) return false;
        long now = client.level.getGameTime();
        if (!STATE.canInvite(OpenRouterConfig.UNDERWATER_BET_MINUTES.get(), new CompanionBreathBetState.Conditions(now,
                quiet.getAsBoolean(), player.isInWater(), speaker.isInWater(), speaker.distanceToSqr(player), speaker.isVisiblyBusy(),
                speaker.isGatheringTask(), speaker.fighting(), speaker.campfirePose(), CompanionActionExecutor.hasPendingRequests())))
            return false;
        if (!CompanionFishing.waterNearby(client.level, player.blockPosition())) return false;
        CompanionChatScreen.autonomousReply(OFFERS.get(ThreadLocalRandom.current().nextInt(OFFERS.size())),
                dev.aicompanion.CompanionDiagnostics.newTrace(), CompanionVoiceAudio.audible(speaker));
        STATE.invited(now, speaker.getUUID(), CompanionActionExecutor.currentPlanGeneration());
        return true;
    }

    /** The command an answer to his open offer gives, or null: no offer is open, or the words are about something else. */
    static String answer(String text) {
        var level = Minecraft.getInstance().level;
        if (level == null) return null;
        var speaker = CompanionVoiceAudio.speaker();
        return STATE.answer(text, CompanionChatScreen.companionName(), level.getGameTime(),
                speaker == null ? null : speaker.getUUID(), CompanionActionExecutor.currentPlanGeneration());
    }

    static boolean run(String command, String trace) {
        var kind = CompanionBreathBetState.runKind(command);
        if (kind == CompanionBreathBetState.Run.DECLINE) {
            reply("Ладно, сухим и останешься.", trace);
            return true;
        }
        if (kind != CompanionBreathBetState.Run.COMMAND) return false;
        STATE.cancel();
        var client = Minecraft.getInstance();
        var server = client.getSingleplayerServer();
        if (server == null || client.player == null || client.level == null) return true;
        var playerId = client.player.getUUID();
        var world = client.level;
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(playerId);
            var companion = player == null ? null : CompanionEvents.getOwnedCompanion(player);
            String message = CompanionBreathBetState.companionReply(companion != null,
                    () -> companion.breathBet().request(player).message());
            client.execute(() -> {
                if (client.level == world) reply(message, trace);
            });
        });
        return true;
    }

    private static void reply(String message, String trace) {
        OpenRouterClient.recordSpokenLine(message);
        CompanionChatScreen.addVoiceReply(message, trace, "underwater_bet");
    }
}
