package dev.aicompanion.client;

import dev.aicompanion.CompanionActivityOfferSession;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.entity.CompanionActivityOffers;
import dev.aicompanion.entity.CompanionActivityOffers.Offer;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionHomeOffer;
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
    /** Who was asked: after a death the player is another object, and the old question is theirs no more. */
    private static Object asked;
    private static long nextHomeLook;

    private CompanionActivityClient() { }

    static boolean enabled() { return OpenRouterConfig.ACTIVITY_OFFERS.get() && OpenRouterConfig.AUTONOMOUS_SPEECH.get(); }

    public static void reset() {
        session.reset();
        last = null;
        forgetQuestion();
        nextHomeLook = 0;
        revision++;
    }

    /** The player goes with the world: through the former one the whole former world would stay in memory. */
    private static void forgetQuestion() {
        offered = null;
        offeredWorld = null;
        asked = null;
    }

    static void superseded() {
        forgetQuestion();
        session.cancel();
        revision++;
    }

    static long question(CompanionClientSession clientSession) {
        var level = Minecraft.getInstance().level;
        return level != null && level == offeredWorld && samePlayer() && enabled()
                && generation == clientSession.actions().currentPlanGeneration() ? session.question(level.getGameTime()) : 0;
    }

    private static boolean samePlayer() {
        var player = Minecraft.getInstance().player;
        return player == asked && player != null && player.isAlive();
    }

    static boolean waiting(long now) { return enabled() && session.waiting(now); }

    static boolean poll(CompanionEntity speaker, long conversationRevision, CompanionClientSession clientSession) {
        var client = Minecraft.getInstance();
        var level = client.level;
        var server = client.getSingleplayerServer();
        if (server == null || client.player == null || level == null || !enabled()) return false;
        long now = level.getGameTime();
        if (now % 20 != 0) return false;
        boolean errand = session.due(now, OpenRouterConfig.ACTIVITY_OFFER_MINUTES.get());
        boolean home = now >= nextHomeLook && CompanionHomeOffer.night(level);
        if (!errand && !home || !CompanionAmbientClient.activityAllowed(speaker, conversationRevision, clientSession)) return false;
        if (errand) session.checked(now);
        if (home) nextHomeLook = now + 100;
        var owner = client.player.getUUID();
        var speakerId = speaker.getUUID();
        var dimension = level.dimension();
        var previous = last;
        var actions = clientSession.actions();
        var plan = actions.currentPlanGeneration();
        int request = revision;
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(owner);
            if (player == null || !player.level().dimension().equals(dimension)) return;
            var led = home ? CompanionHomeOffer.choose(player, speakerId) : null;
            var offer = led != null || !errand ? led : CompanionActivityOffers.choose(player, speakerId, previous, ThreadLocalRandom.current());
            if (offer == null) return;
            client.execute(() -> {
                if (client.level != level || revision != request || !enabled()
                        || plan != actions.currentPlanGeneration()) return;
                var current = CompanionVoiceAudio.speaker();
                if (current == null || !speakerId.equals(current.getUUID())
                        || !CompanionAmbientClient.activityAllowed(current, conversationRevision, clientSession)) return;
                offered = offer;
                offeredWorld = level;
                asked = client.player;
                if (offer.kind() == CompanionActivityOffers.Kind.LEAD_HOME) server.execute(() -> {
                    var told = server.getPlayerList().getPlayer(owner);
                    if (told != null) CompanionHomeOffer.asked(told);
                });
                if (offer.kind() != CompanionActivityOffers.Kind.LEAD_HOME) last = offer.kind(); // the errands take turns among themselves
                generation = plan;
                session.offered(level.getGameTime());
                CompanionChatScreen.activityOffer(offer.question(), CompanionVoiceAudio.audible(current));
            });
        });
        return true;
    }

    static boolean answer(String text, String trace, CompanionClientSession clientSession) {
        var client = Minecraft.getInstance();
        if (client.level == null || !enabled()) return false;
        Offer offer = offered;
        ClientLevel level = offeredWorld;
        if (offer != null && !samePlayer()) { superseded(); return false; }
        forgetQuestion();
        var answer = session.answer(CompanionActivityOfferSession.withoutName(text, CompanionChatScreen.companionName()), client.level.getGameTime(),
                offer != null && offer.kind() == CompanionActivityOffers.Kind.LEAD_HOME);
        if (offer == null || answer == CompanionActivityOfferSession.Answer.UNRELATED) return false;
        var speaker = CompanionVoiceAudio.speaker();
        if (client.level != level || speaker == null || !speaker.getUUID().equals(offer.companion())
                || !client.level.dimension().equals(offer.dimension()) || generation != clientSession.actions().currentPlanGeneration()) return false;
        String command = answer == CompanionActivityOfferSession.Answer.AGREED ? offer.steps().getFirst().type() : null;
        CompanionMemoryFlow.playerSaid(text, command);
        if (answer == CompanionActivityOfferSession.Answer.AGREED) CompanionChatScreen.runActivity(offer, trace, clientSession);
        else CompanionChatScreen.declineActivity(trace);
        return true;
    }
}
