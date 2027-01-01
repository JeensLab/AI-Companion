package dev.aicompanion.client;

import net.minecraft.world.item.ItemStack;

/**
 * The order of the message rules: which local answer or order claims a line first. The effects stay behind {@link Port},
 * so the priority table is tested without a client and only an unclaimed line goes to the model.
 */
public final class CompanionMessageRouter {
    public interface Port {
        boolean stockAnswer(String text);
        boolean craftReply();
        ItemStack sample();
        boolean activityAnswer(String text, String trace);
        boolean sampleOrder(String text, String trace, ItemStack sample);
        String action(String text, String again);
        void playerSaid(String text, String action);
        boolean clarifyResources(String text, String trace);
        boolean nameQuestion(String text);
        void replyWithName(String text, String trace);
        boolean answerDream(String action, String text, String trace);
        boolean answerWorldClock(String action, String text, String trace);
        boolean answerMemory(String action, String trace);
        boolean answerAbilities(String action, String text, String trace);
        boolean answerFact(String action, String text, String trace);
        boolean whereGoing(String action, String text, String trace);
        boolean goOn(String action, String text, String trace, long recording);
        boolean clarifyPlace(String action, String text, String trace);
        boolean placeForget(String action, String text, String trace);
        boolean connected();
        boolean ghostOffer(String action);
        boolean refusedAway(String text, String action, String trace, long recording);
        void localOrder(String action);
        boolean pickupByMeaning(String text, String trace);
        boolean hushInFight(String text, String trace);
    }

    private CompanionMessageRouter() {}

    public static boolean handle(String text, String trace, String again, long recording, Port port) {
        boolean stock = port.stockAnswer(text);
        if (!stock && port.craftReply()) return true;
        if (!stock && port.activityAnswer(text, trace)) return true;
        if (!stock && port.sampleOrder(text, trace, port.sample())) return true;
        String action = stock ? null : port.action(text, again);
        port.playerSaid(text, action);
        if (port.clarifyResources(text, trace)) return true;
        if (port.nameQuestion(text)) { port.replyWithName(text, trace); return true; }
        if (port.answerDream(action, text, trace)) return true;
        if (port.answerWorldClock(action, text, trace)) return true;
        if (port.answerMemory(action, trace)) return true;
        if (port.answerAbilities(action, text, trace)) return true;
        if (port.answerFact(action, text, trace)) return true;
        if (port.whereGoing(action, text, trace)) return true;
        if (port.goOn(action, text, trace, recording)) return true;
        if (port.clarifyPlace(action, text, trace)) return true;
        if (port.placeForget(action, text, trace)) return true;
        if (action != null && port.connected()) {
            if (port.ghostOffer(action)) return true;
            if (port.refusedAway(text, action, trace, recording)) return true;
            port.localOrder(action);
            return true;
        }
        // For an unknown pickup name the model picks from nearby drops, without planning a whole order.
        return port.pickupByMeaning(text, trace) || port.hushInFight(text, trace);
    }
}
