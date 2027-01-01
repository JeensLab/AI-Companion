package dev.aicompanion.client;

import dev.aicompanion.CompanionDiagnostics;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.entity.CompanionActivityOffers.Offer;
import dev.aicompanion.entity.CompanionMusicLibrary;
import dev.aicompanion.entity.CompanionMarkerBoard;
import dev.aicompanion.entity.CompanionPet;
import dev.aicompanion.entity.CompanionPlayerDeaths;

import net.minecraft.client.Minecraft;
import net.minecraft.core.GlobalPos;

import java.lang.ref.WeakReference;
import java.util.List;

import static dev.aicompanion.client.CompanionChat.companionName;

/**
 * The local and model orders the chat runs: local commands, immediate boat and death orders, plan submission and the
 * final report he says. The decisions read the session; every spoken line goes through the output.
 */
final class CompanionChatActions {
    private final CompanionChatSession session;
    private final CompanionChatOutput output;

    CompanionChatActions(CompanionChatSession session, CompanionChatOutput output) {
        this.session = session;
        this.output = output;
    }

    void runLocalCommand(String command, String trace) {
        runLocalCommand(command, trace, CompanionBlockOrder.COMMAND.equals(command) ? CompanionCamera.aimedBlock() : null, CompanionCamera.sight(), CompanionActionExecutor.askedNow());
    }

    /** {@code asked}: where the player stood when he asked, for a voice order not where he is once the speech is recognised; {@code sight}: CompanionCamera.sight() then. */
    void runLocalCommand(String command, String trace, PlannedAction aimedBlock, String sight, dev.aicompanion.entity.CompanionAskedPoint asked) {
        if (CompanionBlockOrder.COMMAND.equals(command)) {
            CompanionDiagnostics.event(trace, "message_route", "route", CompanionBlockOrder.ACTION);
            if (!OpenRouterConfig.BREAK_TARGET.get()) {
                output.addVoiceReply("Копание блока под прицелом выключено в настройках.", trace, CompanionBlockOrder.ACTION, false);
            } else if (aimedBlock == null) {
                output.addVoiceReply(CompanionBlockOrder.noTarget(sight), trace, CompanionBlockOrder.ACTION, false);
            } else runLocalActions(List.of(aimedBlock), trace);
            return;
        }
        if (CompanionDeathCommands.GUIDE_STATUS.equals(command)) {
            String answer = "Маршрут к месту смерти уже в задачах.";
            OpenRouterClient.recordSpokenLine(answer);
            output.addVoiceReply(answer, trace, "guide_death");
            return;
        }
        if (command.startsWith(CompanionLocalCommands.PET_REPLY_PREFIX)) {
            var parts = command.split(" ");
            answerPet(java.util.UUID.fromString(parts[2]), CompanionPet.valueOf(parts[3]), Long.parseLong(parts[4]), parts[5]);
            return;
        }
        if (command.equals(CompanionLocalCommands.FISHING_ASK)) {
            CompanionAmbientClient.offerFishing("Рыбачить идём?");
            return;
        }
        if (command.equals(CompanionLocalCommands.FISHING_DECLINE)) {
            String answer = "Ладно, порыбачим в другой раз.";
            OpenRouterClient.recordSpokenLine(answer);
            output.addVoiceReply(answer, trace, "fishing_declined");
            return;
        }
        if (CompanionLocalAnswers.parsed(command, trace)) return;
        if (CompanionBreathBetClient.run(command, trace)) return;
        if (CompanionLocalCommands.GUITAR_MOOD_HELP.equals(command)) {
            String answer = OpenRouterConfig.PLAYS_BY_THE_FIRE.get()
                    ? "Такого настроения в моём списке нет. Могу сыграть погрустнее, повеселее или что-нибудь из Майнкрафта."
                    : "Играть у костра выключено в настройках поведения.";
            OpenRouterClient.recordSpokenLine(answer);
            output.addVoiceReply(answer, trace, "guitar_mood_help");
            return;
        }
        if (command.startsWith(CompanionLocalCommands.PLACE_POINT_PREFIX)) {
            pointMarker(command.substring(CompanionLocalCommands.PLACE_POINT_PREFIX.length()), sight, trace);
            return;
        }
        List<PlannedAction> actions = CompanionLocalCommands.actions(command);
        if (actions.size() == 1) {
            PlannedAction action = actions.getFirst();
            if ("decline_death_guide".equals(action.type())) {
                String answer = "Хорошо, остаёмся здесь.";
                OpenRouterClient.recordSpokenLine(answer);
                output.addVoiceReply(answer, trace, action.type());
                return;
            }
            if (java.util.Set.of("recall_landmark", "recall_death", "offer_death_guide").contains(action.type())) {
                readRememberedPlace(action, trace);
                return;
            }
            if (action.type().equals("pet_location") || action.type().equals("row_turn") || action.type().equals("row_boat")) {
                if (action.type().equals("row_turn") && action.item().equals("pause")) session.helmPaused();
                runImmediateAction(action, new CompanionOrderView(viewYaw(), sight), trace);
                return;
            }
            for (var kind : CompanionPet.values()) {
                if (!actions.getFirst().type().equals(kind.id + "_cancel")) continue;
                var speaker = CompanionVoiceAudio.speaker();
                if (speaker != null) answerPet(speaker.getUUID(), kind, 0, "cancel");
                return;
            }
        }
        if ("build_house".equals(actions.getFirst().type()) || "guide_death".equals(actions.getFirst().type())) {
            String acknowledgement = CompanionDialogue.acknowledge(actions);
            if (!acknowledgement.isBlank()) output.addVoiceReply(acknowledgement, trace, "local_acknowledgement");
        }
        runLocalActions(actions, null, trace, asked);
    }

    private void pointMarker(String name, String sight, String trace) {
        var client = Minecraft.getInstance();
        var server = client.getSingleplayerServer();
        if (server == null || client.player == null || client.level == null) return;
        var playerId = client.player.getUUID();
        var world = client.level;
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(playerId);
            if (player == null || !player.level().dimension().equals(world.dimension())) return;
            String message = CompanionMarkerBoard.addPointed(player, name, sight).message();
            client.execute(() -> {
                if (client.level != world) return;
                OpenRouterClient.recordSpokenLine(message);
                output.addVoiceReply(message, trace, "point_marker");
            });
        });
    }

    static float viewYaw() {
        var player = Minecraft.getInstance().player;
        return player == null ? 0 : net.minecraft.util.Mth.wrapDegrees(player.getViewYRot(1));
    }

    boolean runModelBoatOrder(CompanionReply reply, String trace, CompanionOrderView view, long pauseGeneration) {
        if (!reply.boatOrder()) return false;
        if (pauseGeneration == session.helmPauseGeneration()) runImmediateAction(reply.actions().getFirst(), view, trace);
        return true;
    }

    private void runImmediateAction(PlannedAction action, CompanionOrderView view, String trace) {
        var client = Minecraft.getInstance();
        var server = client.getSingleplayerServer();
        if (server == null || client.player == null || client.level == null) return;
        var playerId = client.player.getUUID();
        var world = client.level;
        long generation = CompanionActionExecutor.currentPlanGeneration();
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(playerId);
            if (player == null || generation != CompanionActionExecutor.currentPlanGeneration()) return;
            String slot = view.slot(action);
            String item = "row_boat".equals(action.type()) ? view.item(action) : action.item();
            var result = action.type().equals("row_boat")
                    ? dev.aicompanion.entity.CompanionBoatCrossing.retarget(player, item, slot)
                    : dev.aicompanion.entity.CompanionEvents.executeAction(player, action.type(), item, action.count(), slot);
            client.execute(() -> {
                if (client.level != world || generation != CompanionActionExecutor.currentPlanGeneration()) return;
                if (result == null) { runLocalActions(List.of(view.apply(action)), trace); return; }
                OpenRouterClient.recordSpokenLine(result.message());
                output.addVoiceReply(result.message(), trace, action.type());
            });
        });
    }

    boolean runDeathModelAction(CompanionReply reply, String trace, long deathTurn) {
        if (reply.actions().size() != 1) return false;
        PlannedAction action = reply.actions().getFirst();
        if (!CompanionDeathCommands.ACTIONS.contains(action.type())) return false;
        if (deathTurn == session.deathConversationTurn()) readRememberedPlace(localDeathAction(action), trace);
        return true;
    }

    /** The local action behind a model death step: the offer is built only after the written step passes the codec. */
    static PlannedAction localDeathAction(PlannedAction action) {
        PlannedAction checked = CompanionPlanCodec.validateStep(action);
        return "guide_death".equals(checked.type())
                ? new PlannedAction("offer_death_guide", 0, checked.count(), checked.item()) : checked;
    }

    private void answerPet(java.util.UUID companionId, CompanionPet kind, long workId, String answer) {
        var client = Minecraft.getInstance();
        var server = client.getSingleplayerServer();
        if (client.player == null || server == null || client.level == null) return;
        var playerId = client.player.getUUID();
        var dimension = client.level.dimension();
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(playerId);
            if (player != null && dimension.equals(player.level().dimension()))
                dev.aicompanion.entity.CompanionEvents.answerPetQuestion(player, companionId, kind, workId, answer);
        });
    }

    private void readRememberedPlace(PlannedAction action, String trace) {
        var client = Minecraft.getInstance();
        var server = client.getSingleplayerServer();
        if (server == null || client.player == null || client.level == null) return;
        var listener = client.player;
        var playerId = listener.getUUID();
        var world = client.level;
        long deathTurn = session.deathConversationTurn();
        var context = session.discussedDeaths();
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(playerId);
            if (player == null) return;
            var deaths = "recall_death".equals(action.type()) ? CompanionPlayerDeaths.recall(player, "explain".equals(action.item())) : null;
            var offer = "offer_death_guide".equals(action.type()) ? CompanionPlayerDeaths.offerGuide(player, action.count(), action.item()) : null;
            var result = deaths != null ? deaths.answer() : offer != null ? offer.answer()
                    : dev.aicompanion.entity.CompanionEvents.executeAction(player, action.type(), action.item(), action.count(), action.slot(), trace, action.location());
            client.execute(() -> {
                if (client.level == world && client.player == listener) {
                    if (deaths != null || offer != null) {
                        if (deathTurn != session.deathConversationTurn()) return;
                        var places = deaths != null ? deaths.choices() : context == null ? List.<GlobalPos>of() : context.places();
                        var destination = offer == null ? null : offer.destination();
                        session.discussedDeaths(places.isEmpty() && destination == null ? null
                                : new CompanionChatSession.DiscussedDeaths(new WeakReference<>(listener), new WeakReference<>(world), places, destination));
                    }
                    OpenRouterClient.recordSpokenLine(result.message());
                    output.addVoiceReply(result.message(), trace, action.type());
                }
            });
        });
    }

    void resumeBuild(String order, boolean byPlayer) {
        var trace = CompanionDiagnostics.newTrace();
        if (byPlayer) output.addVoiceReply(CompanionDialogue.RESUME_BUILD, trace, "local_acknowledgement");
        runLocalActions(List.of(new PlannedAction("build_house", 0, 1, order)), trace);
    }

    void runLocalActions(List<PlannedAction> actions, String trace) {
        runLocalActions(actions, null, trace, CompanionActionExecutor.askedNow());
    }

    void runActivity(Offer offer, String trace) {
        runLocalActions(offer.steps(), offer, trace, null);
    }

    private void runLocalActions(List<PlannedAction> actions, Offer offer, String trace, dev.aicompanion.entity.CompanionAskedPoint asked) {
        long generation = CompanionActionExecutor.currentPlanGeneration();
        var execution = offer == null ? CompanionActionExecutor.execute(actions, 1, generation, trace, asked)
                : CompanionActionExecutor.executeActivity(offer, generation, trace);
        execution.whenComplete((report, error) -> Minecraft.getInstance().execute(() -> {
            if (generation == CompanionActionExecutor.currentPlanGeneration()) finishActions(actions, report, error, true, trace);
        }));
    }

    /** The model's plan for a «подбери» phrase was rejected: the pickup is taken locally, with its own honest answer. */
    boolean pickupFallback(String text, String trace) {
        PlannedAction fallback = CompanionPickUpCommands.fallback(text, companionName());
        if (fallback == null) return false;
        CompanionDiagnostics.event(trace, "message_route", "route", "local_pickup_fallback", "action", fallback);
        runPickup(fallback, trace);
        return true;
    }

    /** What a message to the model came to: its turn is that of the model's own plans. */
    void runPickup(PlannedAction action, String trace) {
        List<PlannedAction> actions = List.of(action);
        long generation = CompanionActionExecutor.currentPlanGeneration();
        CompanionActionExecutor.executeByModel(actions, 1, generation, trace, CompanionActionExecutor.askedNow()).whenComplete((report, error) -> Minecraft.getInstance().execute(() -> {
            if (generation == CompanionActionExecutor.currentPlanGeneration()) finishActions(actions, report, error, true, trace);
        }));
    }


    boolean refusedAway(String text, String command, String trace, long recording) {
        if (!CompanionLocalCommands.cancelsPlans(command) && !CompanionHeadingCommands.leavesTheRound(command, CompanionVoiceAudio.speaker(), CompanionActionExecutor.lineWaits())) return false;
        return said(CompanionActionExecutor.interrupt(CompanionLocalCommands.actions(command), trace, CompanionLocalCommands.cancelReason(text, command), recording), trace);
    }

    /** The same for the model's plan that starts with a priority order; {@code sent}: when the message was (CompanionPlanGenerations). */
    boolean refusedAway(List<PlannedAction> actions, long sent, String trace) {
        var speaker = CompanionVoiceAudio.speaker(); // a walk in place of the one he leads, as a phrase of the player's own does
        if (!CompanionLocalCommands.priorityOrder(actions) && !(!actions.isEmpty() && "walk_heading".equals(actions.getFirst().type())
                && speaker != null && dev.aicompanion.entity.CompanionSites.leading(speaker) && !CompanionActionExecutor.lineWaits())) return false;
        return said(CompanionActionExecutor.interruptByModel(actions, sent, trace), trace);
    }

    private boolean said(String refusal, String trace) {
        if (refusal == null) return false;
        OpenRouterClient.recordSpokenLine(refusal);
        output.addVoiceReply(refusal, trace, "away_refusal");
        return true;
    }


    /**
     * The model's own words for a guitar request. The code names the recording that really started (the server's answer, built from
     * the pick), so the model's sentence is dropped when it names a recording the folder does not hold — a «Lullaby» or a «Sunrise»
     * the model made up must not reach the chat. A sentence that names nothing, or names a real recording, is kept.
     */
    static String modelText(CompanionReply reply) {
        if (reply.actions().stream().anyMatch(action -> "campfire_song".equals(action.type()))
                && CompanionMusicLibrary.namesUnknownRecording(reply.text())) return "";
        return reply.text();
    }

    /** The canned words of a model plan, said when the server takes it; not after a «стоп» or another world. */
    CompanionAcknowledgement acknowledgement(CompanionReply reply, String trace, long generation) {
        String text = modelText(reply);
        String held = CompanionAcknowledgement.saidAtOnce(reply, text).isEmpty() ? text : "";
        return new CompanionAcknowledgement(held, words -> Minecraft.getInstance().execute(() -> {
            if (generation == CompanionActionExecutor.currentPlanGeneration()) output.addVoiceReply(words, trace, "model");
        }));
    }

    void finishActions(List<PlannedAction> actions, String report, Throwable error, boolean local, String trace) {
        // An order dropped before its place was set (given up, or another building chosen) is not an interruption to tell about.
        if (error == null && report != null && report.contains(dev.aicompanion.entity.CompanionBuildPlacement.DROPPED)) { CompanionDiagnostics.event(trace, "execution_report", "report", report); return; }
        String raw = error == null ? (report == null ? "Без отчёта." : report) : "Не завершено: " + error.getMessage();
        OpenRouterClient.recordActionResult(raw);
        CompanionDiagnostics.event(trace, "execution_report", "report", raw);
        dev.aicompanion.AICompanionMod.LOGGER.debug("Companion action result: {}", raw);
        var catalogue = CompanionGhostPlacement.OPEN;
        String catalogueKey = catalogue.isUnbound() ? "" : CompanionGhostPlacement.keyName(catalogue);
        String spoken = error == null ? CompanionDialogue.summarize(actions, raw, catalogueKey) : "Не вышло, бля. Поручение не завершено.";
        // A stop heard from the tasks window or /companion stop leaves the note for the next order on the server too: it is said once.
        long now = System.currentTimeMillis();
        boolean note = spoken.contains(CompanionDialogue.BAG_NOTE);
        spoken = CompanionDialogue.heard(actions, spoken, local, now - session.bagNoteAt() < 30_000);
        if (note) session.bagNoteAt(now);
        if (error == null && actions.stream().anyMatch(action -> "walk_heading".equals(action.type())) && !spoken.isBlank()) { courseSummary(raw, spoken, trace); return; }
        if (!spoken.isBlank()) output.addVoiceReply(spoken, trace, "engine_summary");
    }

    /**
     * The end of a walk he led (arrived, found, water ahead with a way round, lava, the player left behind) is said by the model
     * in his own words, like his other remarks; without an answer the plain summary is said instead.
     */
    private void courseSummary(String report, String plain, String trace) {
        var speaker = CompanionVoiceAudio.speaker();
        String snapshot = speaker == null ? "" : GameContext.ambientSnapshot(speaker);
        OpenRouterClient.react("Чем кончился путь, которым я вёл товарища по его просьбе: " + report, snapshot, trace, true, true)
                .whenComplete((text, error) -> Minecraft.getInstance().execute(() ->
                        output.addVoiceReply(error == null && text != null && !text.isBlank() ? text : plain, trace, "engine_summary")));
    }
}
