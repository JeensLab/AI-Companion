package dev.aicompanion.client;

import dev.aicompanion.CompanionDiagnostics;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;


import static dev.aicompanion.client.CompanionChat.companionName;

/**
 * What Oleg says in the chat and aloud: the voice replies, shouts, warnings and the visible lines of the window. The
 * diagnostics rows keep metadata only ({@link CompanionChatLog}); the lines live in the session.
 */
final class CompanionChatOutput {
    private final CompanionChatSession session;

    CompanionChatOutput(CompanionChatSession session) { this.session = session; }

    boolean announceThinking(boolean earlierStillAnswering) {
        CompanionThinking.asked();
        if (earlierStillAnswering) grayLine(companionName() + " ещё отвечает на прошлую просьбу. Эту услышал — сделает следом.");
        return earlierStillAnswering;
    }

    void grayLine(String text) {
        Component line = Component.literal(text).withStyle(ChatFormatting.GRAY);
        session.appendHistory(line);
        Minecraft.getInstance().gui.getChat().addMessage(line);
    }


    void addVoiceReply(String text, String trace, String source) {
        addVoiceReply(text, trace, source, true);
    }

    void addVoiceReply(String text, String trace, String source, boolean voiced) {
        // Everything he says aloud: his own topics are written by the model too (memory compression). A joke cut short is no joke.
        String decent = CompanionDecency.clean(text);
        if (!decent.equals(text)) {
            CompanionDiagnostics.event(trace, "reply_filtered", "source", source, "keptCharacters", decent.length());
            if (decent.isBlank() || "joke".equals(source) && !decent.equals(CompanionSwearing.soften(text))) return;
            text = decent;
        }
        CompanionMemoryFlow.companionSaid(source, text);
        CompanionChatLog.companionReply(trace, source, text);
        if ("activity_offer".equals(source)) CompanionAmbientClient.activityOffered(text);
        else if ("autonomous".equals(source) || "topic".equals(source) || "joke".equals(source) || "instant".equals(source))
            CompanionAmbientClient.initiativeDelivered(text);
        else CompanionAmbientClient.replyDelivered(text);
        Minecraft minecraft = Minecraft.getInstance();
        Component reply = Component.literal(companionName() + ": " + text).withStyle(ChatFormatting.AQUA);
        session.appendHistory(reply);
        minecraft.gui.getChat().addMessage(reply);
        if (!voiced) {
            CompanionSpeechBubble.said(text);
            return;
        }
        String spoken = "model".equals(source) ? CompanionDialogue.spokenModelReply(text) : CompanionDialogue.spokenGoal(text);
        var voice = "joke".equals(source) ? CompanionSpeech.speakJoke(spoken, trace) : CompanionSpeech.speak(spoken, trace, source);
        CompanionSpeechBubble.said(text, spoken, trace, voice);
        voice.exceptionally(speechError -> {
            dev.aicompanion.AICompanionMod.LOGGER.warn("Speech could not be played: {}", speechError.getMessage());
            return null;
        });
    }

    void sortingNotice(String text, String trace) {
        OpenRouterClient.recordSpokenLine(text);
        addVoiceReply(text, trace, "sorting");
    }

    void jokeReply(String story, String trace) {
        String text = CompanionSpeech.JOKE_INTRO + story;
        OpenRouterClient.recordSpokenLine(text);
        addVoiceReply(text, trace, "joke", true);
    }

    void activityOffer(String text, boolean voiced) {
        // The local reply handler owns consent for this question.
        addVoiceReply(text, CompanionDiagnostics.newTrace(), "activity_offer", voiced);
    }

    void declineActivity(String trace) {
        String text = "Хорошо, оставим это на другой раз.";
        OpenRouterClient.recordSpokenLine(text);
        addVoiceReply(text, trace, "activity_declined");
    }

    public void autonomousReply(String text) {
        autonomousReply(text, CompanionDiagnostics.newTrace(), true);
    }

    /** His own line before or after a deed of his own (CompanionAutonomy): his words as the server wrote them, no model request. */
    void autonomyLine(String text) {
        String trace = CompanionDiagnostics.newTrace();
        OpenRouterClient.recordActionResult("Сам, без просьбы (режим самостоятельности): " + text);
        addVoiceReply(text, trace, "autonomy");
    }

    public void autonomousReply(String text, String trace, boolean voiced) {
        OpenRouterClient.recordSpokenLine(text);
        addVoiceReply(text, trace, "autonomous", voiced);
    }

    void petReport(String text, boolean voiced) {
        OpenRouterClient.recordSpokenLine(text);
        addVoiceReply(text, CompanionDiagnostics.newTrace(), "pet_reply", voiced);
    }

    /** His ready words on an event (instant lines): no model request, but the model sees them in the dialogue. */
    void instantLine(String text, String trace, boolean voiced) {
        OpenRouterClient.recordSpokenLine(text);
        addVoiceReply(text, trace, "instant", voiced);
    }

    /** A battle shout (CompanionShoutClient): in chat only; it stays out of the model's history, where it would push out real talk. */
    void shout(String text, String trace) {
        CompanionChatLog.companionReply(trace, "shout", text);
        Component reply = Component.literal(companionName() + ": " + text).withStyle(ChatFormatting.AQUA);
        session.appendHistory(reply);
        Minecraft.getInstance().gui.getChat().addMessage(reply);
    }

    /** A warning (creeper, TNT): in chat and in his voice at once; it leaves the pauses and an open question of the conversation alone. */
    void warning(String text, String trace) {
        CompanionActivityClient.superseded();
        CompanionBreathBetClient.cancel();
        OpenRouterClient.recordSpokenLine(text);
        CompanionChatLog.companionReply(trace, "warning", text);
        Component reply = Component.literal(companionName() + ": " + text).withStyle(ChatFormatting.AQUA);
        session.appendHistory(reply);
        Minecraft.getInstance().gui.getChat().addMessage(reply);
        var voice = CompanionSpeech.speakWarning(text, trace);
        CompanionSpeechBubble.warned(text, trace, voice);
        voice.exceptionally(speechError -> {
            dev.aicompanion.AICompanionMod.LOGGER.warn("Warning could not be played: {}", speechError.getMessage());
            return null;
        });
    }

    /** A topic of his own: unlike a remark on an event, it goes to the memory journal with the player's answers to it. */
    void ownTopic(String text, String trace, boolean voiced) {
        OpenRouterClient.recordOwnTopic(text);
        addVoiceReply(text, trace, "topic", voiced);
    }

}
