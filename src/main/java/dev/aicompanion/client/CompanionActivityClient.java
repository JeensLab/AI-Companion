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
    private static final CompanionActivityState STATE = new CompanionActivityState();

    private CompanionActivityClient() { }

    static boolean enabled() { return OpenRouterConfig.ACTIVITY_OFFERS.get() && OpenRouterConfig.AUTONOMOUS_SPEECH.get(); }

    public static void reset() { STATE.reset(); }

    static void superseded() { STATE.superseded(); }

    static long question() {
        var client = Minecraft.getInstance();
        var level = client.level;
        var player = client.player;
        return level == null ? 0 : STATE.question(level.getGameTime(), player, level, player != null && player.isAlive(),
                enabled(), CompanionActionExecutor.currentPlanGeneration());
    }

    static boolean waiting(long now) { return STATE.waiting(now, enabled()); }

    static boolean poll(CompanionEntity speaker, long conversationRevision) {
        var client = Minecraft.getInstance();
        var level = client.level;
        var server = client.getSingleplayerServer();
        if (server == null || client.player == null || level == null || !enabled()) return false;
        long now = level.getGameTime();
        if (now % CompanionActivityOfferSession.CHECK_TICKS != 0) return false;
        boolean errand = STATE.due(now, OpenRouterConfig.ACTIVITY_OFFER_MINUTES.get());
        boolean home = STATE.homeDue(now, CompanionHomeOffer.night(level));
        if (!errand && !home || !CompanionAmbientClient.activityAllowed(speaker, conversationRevision)) return false;
        if (errand) STATE.checked(now);
        if (home) STATE.homeChecked(now);
        var owner = client.player.getUUID();
        var speakerId = speaker.getUUID();
        var dimension = level.dimension();
        var previous = STATE.last();
        var plan = CompanionActionExecutor.currentPlanGeneration();
        var attempt = new CompanionActivityState.Attempt(level, speakerId, STATE.revision(), plan);
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(owner);
            if (player == null || !player.level().dimension().equals(dimension)) return;
            var led = home ? CompanionHomeOffer.choose(player, speakerId) : null;
            var offer = led != null || !errand ? led : CompanionActivityOffers.choose(player, speakerId, previous, ThreadLocalRandom.current());
            if (offer == null) return;
            client.execute(() -> {
                var current = CompanionVoiceAudio.speaker();
                if (!STATE.accepts(client.level, attempt, enabled(), CompanionActionExecutor.currentPlanGeneration(),
                        current == null ? null : current.getUUID(),
                        current != null && CompanionAmbientClient.activityAllowed(current, conversationRevision))) return;
                STATE.offer(level, client.player, offer, plan, level.getGameTime());
                if (offer.kind() == CompanionActivityOffers.Kind.LEAD_HOME) server.execute(() -> {
                    var told = server.getPlayerList().getPlayer(owner);
                    if (told != null) CompanionHomeOffer.asked(told);
                });
                CompanionChatScreen.activityOffer(offer.question(), CompanionVoiceAudio.audible(current));
            });
        });
        return true;
    }

    static boolean answer(String text, String trace) {
        var client = Minecraft.getInstance();
        var level = client.level;
        if (level == null || !enabled()) return false;
        var player = client.player;
        var speaker = CompanionVoiceAudio.speaker();
        var decision = STATE.answer(new CompanionActivityState.AnswerInput(text, level.getGameTime(), enabled(), level, player,
                player != null && player.isAlive(), CompanionActionExecutor.currentPlanGeneration(),
                speaker == null ? null : speaker.getUUID(), level.dimension()), CompanionChatScreen.companionName());
        if (!decision.handled()) return false;
        CompanionMemoryFlow.playerSaid(text, decision.command());
        if (decision.answer() == CompanionActivityOfferSession.Answer.AGREED) CompanionChatScreen.runActivity(decision.offer(), trace);
        else CompanionChatScreen.declineActivity(trace);
        return true;
    }
}
