package dev.aicompanion.client;

import dev.aicompanion.CompanionDiagnostics;

import java.util.Random;

/**
 * The local answers of the chat/text path that need no client: «что ты умеешь» and «расскажи 10 умений» are built here
 * from the code's registry and recorded as his turn in the model's history, exactly as the other local answers are
 * recorded. The screen shows the returned line through its usual reply path. Kept out of the screen so a GameTest can
 * walk this path on a dedicated server, where the screen itself (a client class) cannot be loaded.
 */
public final class CompanionLocalAnswers {
    /**
     * The reply a routed action carries, or null when the action is not a local answer. The player's phrase and his
     * answer become the model's history, so the next request sees what the player was told.
     */
    public static String answer(String action, String text, String trace, boolean caveExitEnabled) {
        return answer(action, text, trace, caveExitEnabled, true, true, true, true, true, true, true);
    }

    public static String answer(String action, String text, String trace, boolean caveExitEnabled, boolean sampleOrderEnabled, boolean breakTargetEnabled,
                         boolean deathPlacesEnabled, boolean horseEnabled, boolean boatCrossingEnabled) {
        return answer(action, text, trace, caveExitEnabled, sampleOrderEnabled, breakTargetEnabled, deathPlacesEnabled, horseEnabled, boatCrossingEnabled, true, true);
    }

    public static String answer(String action, String text, String trace, boolean caveExitEnabled, boolean sampleOrderEnabled, boolean breakTargetEnabled,
                                boolean deathPlacesEnabled, boolean horseEnabled, boolean boatCrossingEnabled, boolean activityOffersEnabled, boolean roomEntryEnabled) {
        return answer(action, text, trace, caveExitEnabled, sampleOrderEnabled, breakTargetEnabled, deathPlacesEnabled,
                horseEnabled, boatCrossingEnabled, activityOffersEnabled, roomEntryEnabled, true, true);
    }

    public static String answer(String action, String text, String trace, boolean caveExitEnabled, boolean sampleOrderEnabled,
                                boolean breakTargetEnabled, boolean deathPlacesEnabled, boolean horseEnabled, boolean boatCrossingEnabled,
                                boolean activityOffersEnabled, boolean roomEntryEnabled, boolean playerBlocksEnabled, boolean siteChestEnabled) {
        return answer(action, text, trace, caveExitEnabled, sampleOrderEnabled, breakTargetEnabled, deathPlacesEnabled,
                horseEnabled, boatCrossingEnabled, activityOffersEnabled, roomEntryEnabled, playerBlocksEnabled, siteChestEnabled, true);
    }

    public static String answer(String action, String text, String trace, boolean caveExitEnabled, boolean sampleOrderEnabled,
                                boolean breakTargetEnabled, boolean deathPlacesEnabled, boolean horseEnabled, boolean boatCrossingEnabled,
                                boolean activityOffersEnabled, boolean roomEntryEnabled, boolean playerBlocksEnabled, boolean siteChestEnabled,
                                boolean foundationEnabled) {
        return answer(action, text, trace, caveExitEnabled, sampleOrderEnabled, breakTargetEnabled, deathPlacesEnabled,
                horseEnabled, boatCrossingEnabled, activityOffersEnabled, roomEntryEnabled, playerBlocksEnabled, siteChestEnabled,
                foundationEnabled, true, true);
    }

    public static String answer(String action, String text, String trace, boolean caveExitEnabled, boolean sampleOrderEnabled,
                                boolean breakTargetEnabled, boolean deathPlacesEnabled, boolean horseEnabled, boolean boatCrossingEnabled,
                                boolean activityOffersEnabled, boolean roomEntryEnabled, boolean playerBlocksEnabled, boolean siteChestEnabled,
                                boolean foundationEnabled, boolean chopHelpEnabled, boolean buildWayEnabled) {
        return answer(action, text, trace, caveExitEnabled, sampleOrderEnabled, breakTargetEnabled, deathPlacesEnabled,
                horseEnabled, boatCrossingEnabled, activityOffersEnabled, roomEntryEnabled, playerBlocksEnabled, siteChestEnabled,
                foundationEnabled, chopHelpEnabled, buildWayEnabled, true);
    }

    public static String answer(String action, String text, String trace, boolean caveExitEnabled, boolean sampleOrderEnabled,
                                boolean breakTargetEnabled, boolean deathPlacesEnabled, boolean horseEnabled, boolean boatCrossingEnabled,
                                boolean activityOffersEnabled, boolean roomEntryEnabled, boolean playerBlocksEnabled, boolean siteChestEnabled,
                                boolean foundationEnabled, boolean chopHelpEnabled, boolean buildWayEnabled, boolean ironDoorsEnabled) {
        return answer(action, text, trace, caveExitEnabled, sampleOrderEnabled, breakTargetEnabled, deathPlacesEnabled,
                horseEnabled, boatCrossingEnabled, activityOffersEnabled, roomEntryEnabled, playerBlocksEnabled, siteChestEnabled,
                foundationEnabled, chopHelpEnabled, buildWayEnabled, ironDoorsEnabled, true);
    }

    public static String answer(String action, String text, String trace, boolean caveExitEnabled, boolean sampleOrderEnabled,
                                boolean breakTargetEnabled, boolean deathPlacesEnabled, boolean horseEnabled, boolean boatCrossingEnabled,
                                boolean activityOffersEnabled, boolean roomEntryEnabled, boolean playerBlocksEnabled, boolean siteChestEnabled,
                                boolean foundationEnabled, boolean chopHelpEnabled, boolean buildWayEnabled, boolean ironDoorsEnabled,
                                boolean cameraEnabled) {
        return answer(action, text, trace, caveExitEnabled, sampleOrderEnabled, breakTargetEnabled, deathPlacesEnabled,
                horseEnabled, boatCrossingEnabled, activityOffersEnabled, roomEntryEnabled, playerBlocksEnabled, siteChestEnabled,
                foundationEnabled, chopHelpEnabled, buildWayEnabled, ironDoorsEnabled, cameraEnabled, true);
    }

    public static String answer(String action, String text, String trace, boolean caveExitEnabled, boolean sampleOrderEnabled,
                                boolean breakTargetEnabled, boolean deathPlacesEnabled, boolean horseEnabled, boolean boatCrossingEnabled,
                                boolean activityOffersEnabled, boolean roomEntryEnabled, boolean playerBlocksEnabled, boolean siteChestEnabled,
                                boolean foundationEnabled, boolean chopHelpEnabled, boolean buildWayEnabled, boolean ironDoorsEnabled,
                                boolean cameraEnabled, boolean dangerSenseEnabled) {
        return answer(action, text, trace, caveExitEnabled, sampleOrderEnabled, breakTargetEnabled, deathPlacesEnabled,
                horseEnabled, boatCrossingEnabled, activityOffersEnabled, roomEntryEnabled, playerBlocksEnabled, siteChestEnabled,
                foundationEnabled, chopHelpEnabled, buildWayEnabled, ironDoorsEnabled, cameraEnabled, dangerSenseEnabled, WorkContext.defaults());
    }

    public static String answer(String action, String text, String trace, boolean caveExitEnabled, boolean sampleOrderEnabled,
                                boolean breakTargetEnabled, boolean deathPlacesEnabled, boolean horseEnabled, boolean boatCrossingEnabled,
                                boolean activityOffersEnabled, boolean roomEntryEnabled, boolean playerBlocksEnabled, boolean siteChestEnabled,
                                boolean foundationEnabled, boolean chopHelpEnabled, boolean buildWayEnabled, boolean ironDoorsEnabled,
                                boolean cameraEnabled, boolean dangerSenseEnabled, WorkContext context) {
        if (action == null || !action.startsWith("companion abilities")) return null;
        return record(text, trace, CompanionAbilities.answer(action, java.util.concurrent.ThreadLocalRandom.current(), caveExitEnabled, sampleOrderEnabled,
                breakTargetEnabled, deathPlacesEnabled, horseEnabled, boatCrossingEnabled, activityOffersEnabled, roomEntryEnabled,
                playerBlocksEnabled, siteChestEnabled, foundationEnabled, chopHelpEnabled, buildWayEnabled, ironDoorsEnabled, cameraEnabled, dangerSenseEnabled, context));
    }

    /** The same reply from a given source, so a test can hold the draw still. */
    public static String answer(String action, String text, String trace, Random random, boolean caveExitEnabled, boolean sampleOrderEnabled, boolean boatCrossingEnabled) {
        if (action == null || !action.startsWith("companion abilities")) return null;
        return record(text, trace, CompanionAbilities.answer(action, random, caveExitEnabled, sampleOrderEnabled, true, true, true, boatCrossingEnabled, true, true));
    }

    private static String record(String text, String trace, String answer) {
        CompanionDiagnostics.event(trace, "message_route", "route", "local_abilities");
        OpenRouterClient.recordLocalExchange(text, answer);
        return answer;
    }

    private CompanionLocalAnswers() { }

    /** Notes the command the local parser read; true when it is answered here and nothing more is to be run. */
    static boolean parsed(String command, String trace, CompanionActionExecutor actions) {
        CompanionDiagnostics.event(trace, "message_route", "route", "local_parser", "command", command);
        if (command.startsWith(CompanionNewYearCommands.PREFIX) || command.startsWith(CompanionGestureCommands.PREFIX)) {
            newYear(command, trace);
            return true;
        }
        if (CompanionCallPhrases.COMMAND.equals(command)) {
            var player = net.minecraft.client.Minecraft.getInstance().player;
            // As «ко мне»: the queue's work stops and the rest of its plan waits for «продолжай». No step of its own, so no dimension refuses it.
            actions.interrupt(java.util.List.of(), trace, CompanionLocalCommands.URGENT_ORDER, 0);
            if (player != null) player.connection.sendCommand("companion summon");
            return true;
        }
        if (!CompanionLocalCommands.KEEP_GIFT_COMMAND.equals(command)) return false;
        keepGift(trace);
        return true;
    }

    /** The festive orders and the gestures are his own to answer, on the server thread (CompanionNewYear, CompanionGestures). */
    private static void newYear(String command, String trace) {
        var client = net.minecraft.client.Minecraft.getInstance();
        var server = client.getSingleplayerServer();
        if (server == null || client.player == null || client.level == null) return;
        var playerId = client.player.getUUID();
        var world = client.level;
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(playerId);
            if (player == null) return;
            var companion = dev.aicompanion.entity.CompanionEvents.getOwnedCompanion(player);
            boolean gesture = command.startsWith(CompanionGestureCommands.PREFIX);
            String away = gesture ? dev.aicompanion.entity.CompanionGestures.away(player, companion) : dev.aicompanion.entity.CompanionNewYear.away(player, companion);
            if (away != null) {
                client.execute(() -> {
                    if (client.level != world) return;
                    OpenRouterClient.recordSpokenLine(away);
                    CompanionChatScreen.addVoiceReply(away, trace, gesture ? "gesture" : "new_year");
                });
                return;
            }
            if (gesture)
                companion.gestures().ask(player, dev.aicompanion.entity.CompanionGestures.Kind.valueOf(command.substring(CompanionGestureCommands.PREFIX.length())));
            else if (command.startsWith(CompanionNewYearCommands.FIREWORKS))
                companion.newYear().fireworks(player, Integer.parseInt(command.substring(CompanionNewYearCommands.FIREWORKS.length())));
            else companion.newYear().snowballs(player);
        });
    }

    /** «Это тебе»: said on the server thread, answered here. */
    private static void keepGift(String trace) {
        var client = net.minecraft.client.Minecraft.getInstance();
        var server = client.getSingleplayerServer();
        if (server == null || client.player == null || client.level == null) return;
        var playerId = client.player.getUUID();
        var world = client.level;
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(playerId);
            var companion = player == null ? null : dev.aicompanion.entity.CompanionEvents.getOwnedCompanion(player);
            if (companion == null) return;
            String message = dev.aicompanion.entity.CompanionToolGift.keep(companion);
            client.execute(() -> {
                if (client.level != world) return;
                OpenRouterClient.recordSpokenLine(message);
                CompanionChatScreen.addVoiceReply(message, trace, "keep_gift");
            });
        });
    }
}
