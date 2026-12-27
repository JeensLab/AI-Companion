package dev.aicompanion.client;

import dev.aicompanion.CompanionActivityOfferSession;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.entity.CompanionActivityOffers;
import dev.aicompanion.entity.CompanionActivityOffers.Offer;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;

import java.util.concurrent.ThreadLocalRandom;

/** Connects the server's suggestions with the next text or transcribed answer in the same world. */
public final class CompanionActivityClient {
    private static final CompanionActivityOfferSession session = new CompanionActivityOfferSession();
    private static CompanionActivityOffers.Kind last;
    private static Offer offered;
    private static ClientLevel offeredWorld;
    private static long generation;
    private static int revision;

    private CompanionActivityClient() { }

    static boolean enabled() { return OpenRouterConfig.ACTIVITY_OFFERS.get() && OpenRouterConfig.AUTONOMOUS_SPEECH.get(); }

    public static void reset() {
        session.reset();
        last = null;
        offered = null;
        offeredWorld = null;
        revision++;
    }

    static void superseded() {
        offered = null;
        offeredWorld = null;
        session.cancel();
        revision++;
    }

    static long question() {
        var level = Minecraft.getInstance().level;
        return level != null && level == offeredWorld && enabled()
                && generation == CompanionActionExecutor.currentPlanGeneration() ? session.question(level.getGameTime()) : 0;
    }

    static boolean waiting(long now) { return enabled() && session.waiting(now); }

    static boolean poll(CompanionEntity speaker, long conversationRevision) {
        var client = Minecraft.getInstance();
        var level = client.level;
        var server = client.getSingleplayerServer();
        if (server == null || client.player == null || level == null || !enabled()) return false;
        long now = level.getGameTime();
        if (now % 20 != 0 || !session.due(now, OpenRouterConfig.ACTIVITY_OFFER_MINUTES.get())
                || !CompanionAmbientClient.activityAllowed(speaker, conversationRevision)) return false;
        session.checked(now);
        var owner = client.player.getUUID();
        var speakerId = speaker.getUUID();
        var dimension = level.dimension();
        var previous = last;
        var plan = CompanionActionExecutor.currentPlanGeneration();
        int request = revision;
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(owner);
            if (player == null || !player.level().dimension().equals(dimension)) return;
            var offer = CompanionActivityOffers.choose(player, speakerId, previous, ThreadLocalRandom.current());
            if (offer == null) return;
            client.execute(() -> {
                if (client.level != level || revision != request || !enabled()
                        || plan != CompanionActionExecutor.currentPlanGeneration()) return;
                var current = CompanionVoiceAudio.speaker();
                if (current == null || !speakerId.equals(current.getUUID())
                        || !CompanionAmbientClient.activityAllowed(current, conversationRevision)) return;
                offered = offer;
                offeredWorld = level;
                last = offer.kind();
                generation = plan;
                session.offered(level.getGameTime());
                CompanionChatScreen.activityOffer(offer.question(), CompanionVoiceAudio.audible(current));
            });
        });
        return true;
    }

    static boolean answer(String text, String trace) {
        var client = Minecraft.getInstance();
        if (client.level == null || !enabled()) return false;
        Offer offer = offered;
        ClientLevel level = offeredWorld;
        offered = null;
        offeredWorld = null;
        var answer = session.answer(CompanionActivityOfferSession.withoutName(text, CompanionChatScreen.companionName()), client.level.getGameTime());
        if (offer == null || answer == CompanionActivityOfferSession.Answer.UNRELATED) return false;
        var speaker = CompanionVoiceAudio.speaker();
        if (client.level != level || speaker == null || !speaker.getUUID().equals(offer.companion())
                || !client.level.dimension().equals(offer.dimension()) || generation != CompanionActionExecutor.currentPlanGeneration()) return false;
        String command = answer == CompanionActivityOfferSession.Answer.AGREED ? offer.steps().getFirst().type() : null;
        CompanionMemoryFlow.playerSaid(text, command);
        if (answer == CompanionActivityOfferSession.Answer.AGREED) CompanionChatScreen.runActivity(offer, trace);
        else CompanionChatScreen.declineActivity(trace);
        return true;
    }
}
