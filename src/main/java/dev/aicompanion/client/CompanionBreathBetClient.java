package dev.aicompanion.client;

import dev.aicompanion.CompanionActivityOfferSession;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionFishing;
import net.minecraft.client.Minecraft;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BooleanSupplier;

/** His rare offer of the underwater bet, the answer to it, and the order itself (the bet runs on the server, CompanionBreathBet). */
public final class CompanionBreathBetClient {
    public static final String COMMAND = "companion underwater_bet";
    public static final String DECLINE = "companion underwater_bet_decline";
    private static final List<String> OFFERS = List.of("Спорим, кто дольше под водой? Ты ныряешь, я засекаю.",
            "Водичка что надо. Давай на спор: кто дольше просидит под водой?",
            "Слабо продержаться под водой? Давай спор, я за секундомер.");
    private static final CompanionActivityOfferSession session = new CompanionActivityOfferSession();
    private static UUID asker;
    private static long generation;

    private CompanionBreathBetClient() { }

    public static void reset() { session.reset(); asker = null; }

    /** Another line of his took the place of the offer: «давай» after it is not about the bet. */
    static void cancel() { session.cancel(); }

    static boolean invite(CompanionEntity speaker, BooleanSupplier quiet, CompanionClientSession clientSession) {
        var client = Minecraft.getInstance();
        var player = client.player;
        if (player == null || client.level == null || !OpenRouterConfig.UNDERWATER_BET.get()) return false;
        long now = client.level.getGameTime();
        var actions = clientSession.actions();
        if (now % 20 != 0 || !session.due(now, OpenRouterConfig.UNDERWATER_BET_MINUTES.get()) || !quiet.getAsBoolean() || player.isInWater() || speaker.isInWater()
                || speaker.distanceToSqr(player) > 12 * 12 || speaker.isVisiblyBusy() || speaker.isGatheringTask() || speaker.fighting()
                || speaker.campfirePose() != dev.aicompanion.entity.CompanionCampfire.STANDING
                || actions.hasPendingRequests()) return false;
        session.checked(now);
        if (!CompanionFishing.waterNearby(client.level, player.blockPosition())) return false;
        CompanionChatScreen.autonomousReply(OFFERS.get(ThreadLocalRandom.current().nextInt(OFFERS.size())),
                dev.aicompanion.CompanionDiagnostics.newTrace(), CompanionVoiceAudio.audible(speaker));
        session.offered(now);
        asker = speaker.getUUID();
        generation = actions.currentPlanGeneration();
        return true;
    }

    /** The command an answer to his open offer gives, or null: no offer is open, or the words are about something else. */
    static String answer(String text, CompanionActionExecutor actions) {
        var level = Minecraft.getInstance().level;
        if (level == null || !session.waiting(level.getGameTime())) return null;
        var speaker = CompanionVoiceAudio.speaker();
        if (speaker == null || !speaker.getUUID().equals(asker) || generation != actions.currentPlanGeneration()) {
            session.cancel();
            return null;
        }
        var said = dev.aicompanion.entity.CompanionBreathBet.answer(session,
                CompanionActivityOfferSession.withoutName(text, CompanionChatScreen.companionName()), level.getGameTime());
        return said == CompanionActivityOfferSession.Answer.AGREED ? COMMAND : said == CompanionActivityOfferSession.Answer.REFUSED ? DECLINE : null;
    }

    static boolean run(String command, String trace) {
        if (DECLINE.equals(command)) {
            reply("Ладно, сухим и останешься.", trace);
            return true;
        }
        if (!COMMAND.equals(command)) return false;
        session.cancel();
        var client = Minecraft.getInstance();
        var server = client.getSingleplayerServer();
        if (server == null || client.player == null || client.level == null) return true;
        var playerId = client.player.getUUID();
        var world = client.level;
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(playerId);
            var companion = player == null ? null : CompanionEvents.getOwnedCompanion(player);
            String message = companion == null ? "Меня рядом нет, некому засекать." : companion.breathBet().request(player).message();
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
