package dev.aicompanion.client;

import dev.aicompanion.CompanionIdentity;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.entity.CompanionActivityOffers.Offer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * The client's shared chat pipeline and the entry points other client subsystems use: ambient remarks, offers, shouts
 * and orders. The screen only draws and reads input; the state and the flow live in
 * {@link CompanionChatController} and its {@link CompanionChatSession}.
 */
public final class CompanionChat {
    private static final CompanionChatController SHARED = new CompanionChatController(new CompanionChatSession());

    private CompanionChat() { }

    /** The shared controller; for tests and probes that drive the chat state directly. */
    public static CompanionChatController controller() { return SHARED; }

    /** The lines of the chat window, for the client probes. */
    public static List<Component> lines() { return SHARED.session().lines(); }

    static String companionName() { return CompanionIdentity.cleanName(OpenRouterConfig.COMPANION_NAME.get()); }

    static void fromNormalChat(String text) { SHARED.fromNormalChat(text); }

    static void enterWorld(String world) { SHARED.enterWorld(world); }

    static String companionAction(String text, String again) { return SHARED.companionAction(text, again); }

    static void runLocalCommand(String command, String trace) { SHARED.actions().runLocalCommand(command, trace); }

    static void resumeBuild(String order, boolean byPlayer) { SHARED.actions().resumeBuild(order, byPlayer); }

    static void runActivity(Offer offer, String trace) { SHARED.actions().runActivity(offer, trace); }

    static boolean pickupByMeaning(String text, String trace) { return SHARED.pickupByMeaning(text, trace); }

    static void processVoiceInBackground(CompletableFuture<String> transcript, long heardActivity, long recordedAt) {
        SHARED.processVoiceInBackground(transcript, heardActivity, recordedAt);
    }

    static boolean trySampleOrder(String text, String trace, ItemStack sample) { return SHARED.trySampleOrder(text, trace, sample); }

    static long deathTurn() { return SHARED.deathTurn(); }

    static void askModel(String text, String trace, dev.aicompanion.entity.CompanionAskedPoint askedAt, long deathTurn) {
        SHARED.askModel(text, trace, askedAt, deathTurn);
    }

    static boolean refusedAway(String text, String command, String trace, long recording) {
        return SHARED.actions().refusedAway(text, command, trace, recording);
    }

    static void addVoiceReply(String text, String trace, String source) { SHARED.output().addVoiceReply(text, trace, source); }

    static void addVoiceReply(String text, String trace, String source, boolean voiced) { SHARED.output().addVoiceReply(text, trace, source, voiced); }

    static void sortingNotice(String text, String trace) { SHARED.output().sortingNotice(text, trace); }

    static void jokeReply(String story, String trace) { SHARED.output().jokeReply(story, trace); }

    static void activityOffer(String text, boolean voiced) { SHARED.output().activityOffer(text, voiced); }

    static void declineActivity(String trace) { SHARED.output().declineActivity(trace); }

    public static void autonomousReply(String text) { SHARED.output().autonomousReply(text); }

    public static void autonomousReply(String text, String trace, boolean voiced) { SHARED.output().autonomousReply(text, trace, voiced); }

    static void autonomyLine(String text) { SHARED.output().autonomyLine(text); }

    static void petReport(String text, boolean voiced) { SHARED.output().petReport(text, voiced); }

    static void instantLine(String text, String trace, boolean voiced) { SHARED.output().instantLine(text, trace, voiced); }

    static void shout(String text, String trace) { SHARED.output().shout(text, trace); }

    static void warning(String text, String trace) { SHARED.output().warning(text, trace); }

    static void ownTopic(String text, String trace, boolean voiced) { SHARED.output().ownTopic(text, trace, voiced); }
}
