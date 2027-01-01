package dev.aicompanion.client;

import dev.aicompanion.CompanionDiagnostics;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionPickUp;
import dev.aicompanion.entity.CompanionPet;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.lang.ref.WeakReference;
import java.util.List;

/**
 * The client chat pipeline: player messages, local commands, model requests, plan execution and spoken replies. The
 * screen owns only its widgets and calls this controller; the state of the conversation lives in its
 * {@link CompanionChatSession}. One shared controller serves the client ({@link CompanionChat}), while a test may build
 * another with its own session.
 */
import static dev.aicompanion.client.CompanionChat.companionName;

public final class CompanionChatController {
    private final CompanionChatSession session;
    private final CompanionChatOutput output;
    private final CompanionChatActions actions;

    public CompanionChatController(CompanionChatSession session) {
        this.session = session;
        this.output = new CompanionChatOutput(session);
        this.actions = new CompanionChatActions(session, output);
    }

    public CompanionChatSession session() { return session; }

    CompanionChatOutput output() { return output; }

    CompanionChatActions actions() { return actions; }

    /** A line typed in the chat window: kept in its input history and handled as any other player message. */
    void send(String text) {
        session.inputHistory().record(text, OpenRouterConfig.CHAT_INPUT_HISTORY.get());
        processPlayerMessage(text);
    }

    /**
     * A line the player wrote in the normal Minecraft chat that addressed him (idea KRPEW, #105): the same pipeline
     * as a line typed in his own chat, without the input field.
     */
    void fromNormalChat(String text) {
        if (text == null || text.isBlank()) return;
        processPlayerMessage(text);
    }

    private void processPlayerMessage(String text) {
        String trace = CompanionDiagnostics.newTrace();
        CompanionChatLog.playerMessage(trace, "text", text);
        String again = answerToDanger(text, -1);
        CompanionAmbientClient.playerMessage(text);
        // A message typed while the last answer is still coming used to vanish silently (review 22.10, М8). It is queued,
        // and «ещё отвечает на прошлую просьбу… сделает следом» says so, as for voice.
        addLine(Component.literal("Ты: " + text).withStyle(ChatFormatting.WHITE));
        var stop = CompanionAfterStop.split(text, companionName());
        if (stop != null) { stopThenOrder(stop, trace, sampleInHand(), CompanionCamera.aimedBlock(), CompanionCamera.sight(), CompanionActionExecutor.askedNow(), 0); return; }
        // An answer to «Сколько …?» goes to the pipeline that asked: no local rule reads «давай всё» or «5» before it.
        if (CompanionMessageHandler.handle(text, trace, again, 0, () -> trySampleCraftReply(text, trace, pendingSampleCraft()),
                CompanionChatController::sampleInHand, action -> {
            OpenRouterClient.recordPlayerOrder(text);
            actions.runLocalCommand(action, trace);
        })) return;
        long deathTurn = session.deathConversationTurn();
        addLine(Component.literal("...").withStyle(ChatFormatting.GRAY));
        String context = GameContext.snapshot(text);
        boolean promised = output.announceThinking(OpenRouterClient.isBusy());
        long sent = CompanionActionExecutor.messageSent();
        float viewYaw = CompanionChatActions.viewYaw();
        String sight = CompanionCamera.sight();
        var view = new CompanionOrderView(viewYaw, sight);
        var askedAt = CompanionActionExecutor.askedNow();
        long pauseGeneration = session.helmPauseGeneration();

        CompanionDiagnostics.event(trace, "message_route", "route", "openrouter");
        long sessionGeneration = OpenRouterClient.generation();
        OpenRouterClient.send(text, context, trace).whenComplete((reply, error) -> Minecraft.getInstance().execute(() -> {
            CompanionThinking.answered();
            // Called off by a newer order: whatever came of it, a failure too, is no longer news to him.
            if (OpenRouterClient.generation() == sessionGeneration && answerDropped(sent, promised, text, trace)) session.dropThinkingLine();
            else if (OpenRouterClient.sessionEnded(error, sessionGeneration)) {
                CompanionDiagnostics.event(trace, "reply_discarded", "reason", "session_changed");
                session.dropThinkingLine();
            } else if (error == null) {
                if (actions.runDeathModelAction(reply, trace, deathTurn)) {
                    session.dropThinkingLine();
                    return;
                }
                if (actions.runModelBoatOrder(reply, trace, view, pauseGeneration)) {
                    session.dropThinkingLine();
                    return;
                }
                String replyText = CompanionAcknowledgement.saidAtOnce(reply, CompanionChatActions.modelText(reply));
                CompanionWholeStockQuestion.delivered(replyText, companionName(), System.nanoTime());
                if (replyText.isBlank()) session.dropThinkingLine();
                else replaceThinkingLine(Component.literal(companionName() + ": " + replyText).withStyle(ChatFormatting.AQUA));
                CompanionMemoryFlow.companionSaid("model", replyText);
                CompanionChatLog.companionReply(trace, "model", replyText);
                CompanionAmbientClient.replyDelivered(replyText);
                if (!reply.actions().isEmpty() && !actions.refusedAway(reply.actions(), sent, trace)) {
                    long executionGeneration = CompanionActionExecutor.currentPlanGeneration(); // since the message was sent its own priority order (refusedAway) or an earlier message's may have replaced the plans
                    CompanionActionExecutor.executeByModel(reply.actions(), reply.repeat(), executionGeneration, trace, askedAt,
                            actions.acknowledgement(reply, trace, executionGeneration)).whenComplete((actionReport, actionError) ->
                            Minecraft.getInstance().execute(() -> {
                                if (executionGeneration == CompanionActionExecutor.currentPlanGeneration()) actions.finishActions(reply.actions(), actionReport, actionError, false, trace);
                            }));
                }
                if (!replyText.isBlank()) {
                    String spoken = CompanionDialogue.spokenModelReply(replyText);
                    var voice = CompanionSpeech.speak(spoken, trace);
                    CompanionSpeechBubble.said(replyText, spoken, trace, voice);
                    voice.exceptionally(speechError -> {
                        dev.aicompanion.AICompanionMod.LOGGER.warn("Speech could not be played: {}", speechError.getMessage());
                        return null;
                    });
                }
            } else {
                CompanionDiagnostics.failure(trace, "chat_response", error);
                Throwable cause = error.getCause() == null ? error : error.getCause();
                // A plan the codec rejected must not dead-end for a «подбери» phrase: the ground is taken locally instead.
                if (CompanionPlanCodec.rejected(error) && actions.pickupFallback(text, trace)) {
                    session.dropThinkingLine();
                    return;
                }
                replaceThinkingLine(Component.literal("Не удалось получить ответ: " + cause.getMessage())
                        .withStyle(ChatFormatting.RED));
            }
        }));
    }

    /**
     * Every reply of the player meets his held order first, before any other taker of it (a sample, an activity, a death offer, a pet, the boat): only the bare «да»
     * asks the order again (the command returned, taken at {@link #companionAction}); anything else takes the held order away (CompanionDangerAnswer.confirm).
     * {@code askedTick}: the game time the player spoke at (a voice transcript arrives later), -1 for now.
     */
    private static String answerToDanger(String text, long askedTick) {
        var level = Minecraft.getInstance().level;
        return CompanionDangerAnswer.confirm(text, askedTick >= 0 ? askedTick : level == null ? 0 : level.getGameTime(), companionName());
    }

    /** {@code again}: what {@link #answerToDanger} returned. */
    String companionAction(String text, String again) {
        var client = Minecraft.getInstance();
        session.nextDeathConversationTurn();
        var discussed = session.discussedDeaths();
        var context = discussed != null && client.player != null && client.level != null
                && discussed.player().get() == client.player && discussed.world().get() == client.level
                ? discussed : null;
        String confirmation = context == null ? null : CompanionLocalCommands.deathGuideAnswer(text, companionName(), context.offeredRoute());
        String death = confirmation != null ? confirmation
                : CompanionLocalCommands.deathCommand(text, companionName(), context == null ? List.of() : context.places());
        if (death == null && context != null) {
            if (CompanionDeathCommands.asksForClarification(text)) death = "companion work recall_death 1 explain";
            else if (CompanionDeathCommands.asksAboutRecord(text)) death = "companion work recall_death 1";
        }
        if (death == null && CompanionDeathCommands.asksToGuide(text) && CompanionActionExecutor.tasks().stream().anyMatch(task ->
                switch (task.status()) {
                    case QUEUED, RUNNING, WAITING -> task.steps().stream().anyMatch(step -> "guide_death".equals(step.type()));
                    case CANCELLING, COMPLETED, PARTIAL, BLOCKED, CANCELLED -> false;
                })) return CompanionDeathCommands.GUIDE_STATUS;
        if (death != null && (death.startsWith("companion work guide_death ") || death.startsWith("companion work offer_death_guide ")
                || death.startsWith("companion work decline_death_guide "))) {
            if (client.player != null && client.level != null)
                session.discussedDeaths(new CompanionChatSession.DiscussedDeaths(new WeakReference<>(client.player), new WeakReference<>(client.level),
                        context == null ? List.of() : context.places(), null));
            return death;
        }
        session.discussedDeaths(null);
        if (death != null) return death;
        var speaker = CompanionVoiceAudio.speaker();
        boolean companionAtHelm = false, guitarOut = speaker != null && speaker.campfirePose() != dev.aicompanion.entity.CompanionCampfire.STANDING;
        if (speaker != null) {
            if (dev.aicompanion.entity.CompanionBoatSeats.waitingForReady(speaker, Minecraft.getInstance().player)) {
                String answer = CompanionHeadingCommands.boardingAnswer(text, companionName());
                if (answer != null) return answer;
            }
            if (dev.aicompanion.entity.CompanionBoatSeats.sharesBoat(speaker, Minecraft.getInstance().player)) {
                companionAtHelm = Minecraft.getInstance().player.getVehicle().getFirstPassenger() == speaker;
                if (companionAtHelm && CompanionHeadingCommands.resumesRowing(text, companionName())) return "companion work row_turn 1 resume";
                String course = CompanionHeadingCommands.aboardCourse(text, companionName());
                if (course != null) return course;
            }
            for (var kind : CompanionPet.values()) {
                long workId = speaker.petQuestion(kind);
                if (workId <= 0) continue;
                var question = speaker.petQuestionMode();
                String answer = switch (question) {
                    case HABITAT_PERMISSION -> CompanionWorkCommands.petTripAnswer(text, companionName());
                    case HABITAT_SEARCH -> CompanionWorkCommands.petSighting(text, kind, companionName());
                    case BAIT, BAIT_PERMISSION -> CompanionWorkCommands.petAnswer(text, kind, companionName(), speaker.awaitsPetSearchPermission());
                };
                if (question == CompanionPet.Question.HABITAT_PERMISSION && answer.isEmpty()) {
                    String local = CompanionLocalCommands.route(text, companionName(), guitarOut);
                    if (local != null && !local.startsWith("companion work walk_heading ")) return local;
                    answer = "clarify";
                }
                if (!answer.isEmpty()) return CompanionLocalCommands.petReply(speaker.getUUID(), kind, workId, answer);
            }
        }
        // A bare «да» within five seconds of his «Опасно» asks the held attack order again (CompanionDangerAnswer).
        if (again != null || (again = CompanionHeadingCommands.roundAnswer(text, companionName(), speaker)) != null) return again;
        String bet = CompanionBreathBetClient.answer(text);
        if (bet != null) return bet;
        String command = switch (CompanionAmbientClient.fishingAnswer(text)) {
            case ACCEPT -> dev.aicompanion.CompanionFishingInvitation.ORDER;
            case DECLINE -> CompanionLocalCommands.FISHING_DECLINE;
            case OTHER -> dev.aicompanion.CompanionFishingInvitation.asksAboutTrip(text)
                    ? CompanionLocalCommands.FISHING_ASK : CompanionLocalCommands.route(text, companionName(), guitarOut);
        };
        return companionAtHelm && "companion stop".equals(command)
                && !CompanionLocalCommands.PLAYER_CANCEL.equals(CompanionLocalCommands.cancelReason(text, command))
                ? "companion work row_turn 1 pause" : command;
    }
    /**
     * «Подбери тухлое мясо»: the word is no item of the game's registry, so the model is asked which of the drops lying
     * here the player meant — one small request, only in this case, and it may only name one of them. Nothing lying here
     * at all is answered by the ground itself, without a question.
     */
    boolean pickupByMeaning(String text, String trace) {
        CompanionPickUpCommands.Ask ask = CompanionPickUpCommands.ask(text, companionName());
        Minecraft minecraft = Minecraft.getInstance();
        if (ask == null || minecraft.level == null || minecraft.player == null) return false;
        CompanionEntity speaker = companion(minecraft);
        var center = speaker == null ? minecraft.player.position() : speaker.position();
        var drops = CompanionPickUp.drops(minecraft.level, center, speaker == null ? 16.0D : speaker.pickUpRadius(), minecraft.player.getUUID());
        if (drops.isEmpty()) {
            CompanionDiagnostics.event(trace, "message_route", "route", "local_pickup_empty", "noun", ask.noun());
            actions.runLocalActions(List.of(new PlannedAction("pick_up", 0, ask.count(), CompanionPickUp.ANY_ITEM)), trace);
            return true;
        }
        CompanionDiagnostics.event(trace, "message_route", "route", "local_pickup_meaning", "noun", ask.noun(), "drops", drops);
        boolean promised = output.announceThinking(OpenRouterClient.isBusy());
        long sent = CompanionActionExecutor.messageSent();
        OpenRouterClient.ask("Ты выбираешь, что подобрать с земли. Ответь только одним id предмета из списка, без пояснений.",
                CompanionPickUpCommands.prompt(ask, drops), 60, trace).whenComplete((answer, error) -> Minecraft.getInstance().execute(() -> {
            CompanionThinking.answered();
            session.dropThinkingLine();
            if (answerDropped(sent, promised, text, trace)) return;
            PlannedAction action = error == null ? CompanionPickUpCommands.chosen(ask, drops, answer) : null;
            if (action == null) {
                String line = "Не понял, что подобрать: «" + ask.noun() + "». Лежит рядом: " + CompanionPickUpCommands.lying(drops) + ".";
                OpenRouterClient.recordLocalExchange(text, line);
                output.addVoiceReply(line, trace, "local_pickup_meaning");
                return;
            }
            CompanionPickUpCommands.remember(action);
            actions.runPickup(action, trace);
        }));
        return true;
    }

    /** The companion of this player near them, or null when he is elsewhere: the ground around him is what is picked up. */
    private static CompanionEntity companion(Minecraft minecraft) {
        if (minecraft.level == null || minecraft.player == null) return null;
        var found = minecraft.level.getEntitiesOfClass(CompanionEntity.class, minecraft.player.getBoundingBox().inflate(128.0D),
                entity -> minecraft.player.getUUID().equals(entity.getOwnerId()));
        return found.isEmpty() ? null : found.getFirst();
    }

    void processVoiceInBackground(java.util.concurrent.CompletableFuture<String> transcript, long heardActivity, long recordedAt) {
        String trace = CompanionDiagnostics.newTrace();
        CompanionDiagnostics.event(trace, "speech_transcription_pending");
        CompanionAmbientClient.transcriptionStarted();
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.gui.setOverlayMessage(Component.literal("Распознаю речь..."), false);
        long heardGeneration = OpenRouterClient.generation();
        long heardPlanGeneration = CompanionActionExecutor.currentPlanGeneration();
        var heardWorld = minecraft.level;
        var sample = sampleInHand();
        var aimed = CompanionCamera.aimedBlock();
        String sight = CompanionCamera.sight();
        var askedAt = CompanionActionExecutor.askedNow();
        var craftQuestion = pendingSampleCraft();
        var heardContext = session.discussedDeaths();
        transcript.whenComplete((text, error) -> Minecraft.getInstance().execute(() -> {
            CompanionAmbientClient.transcriptionFinished();
            Minecraft current = Minecraft.getInstance();
            // Recordings overlap: a phrase heard before «Забудь всё» can be recognized after it and must not reach the cleared journal or the model.
            if (OpenRouterClient.sessionEnded(null, heardGeneration)) {
                var discarded = CompanionVoiceDiscard.sessionChanged(heardWorld, current.level, error);
                CompanionDiagnostics.event(trace, "voice_discarded", "reason", "session_changed", "outcome", discarded.outcome());
                // A phrase said after «Забудь всё» shares the generation of one said before it and cannot be told apart, so the player is told; leaving the world stays silent.
                if (discarded.notice().isPresent()) {
                    Component message = discarded.notice().get();
                    session.appendHistory(message);
                    current.gui.getChat().addMessage(message);
                }
                return;
            }
            // A player order can replace the plans while the microphone is open or the speech service is still answering.
            if (!CompanionActionExecutor.acceptsRecording(recordedAt)) {
                CompanionDiagnostics.event(trace, "voice_discarded", "reason", "order_replaced");
                if (heardWorld != null && current.level == heardWorld)
                    output.grayLine("Фразу, сказанную до нового приказа, я пропустил.");
                if (!CompanionAmbientClient.transcribing() && !AICompanionClient.recordingSpeech())
                    current.gui.setOverlayMessage(Component.empty(), false);
                return;
            }
            if (error != null) {
                CompanionDiagnostics.failure(trace, "speech_transcription", error);
                Throwable cause = error.getCause() == null ? error : error.getCause();
                Component message = Component.literal("Не удалось распознать речь: " + cause.getMessage()).withStyle(ChatFormatting.RED);
                session.appendHistory(message);
                current.gui.getChat().addMessage(message);
            } else if (text == null || text.isBlank()) {
                CompanionDiagnostics.event(trace, "speech_transcription_empty");
                Component message = Component.literal("Не удалось распознать речь. Попробуй сказать ещё раз.").withStyle(ChatFormatting.RED);
                session.appendHistory(message);
                current.gui.getChat().addMessage(message);
            } else {
                CompanionChatLog.playerMessage(trace, "voice_transcript", text);
                session.appendHistory(Component.literal("Ты: " + text).withStyle(ChatFormatting.WHITE));
                current.gui.getChat().addMessage(Component.literal("Ты: " + text).withStyle(ChatFormatting.WHITE));
                if (dev.aicompanion.CompanionActivityOfferSession.staleVoiceReply(heardActivity, CompanionActivityClient.question(),
                        dev.aicompanion.CompanionActivityOfferSession.withoutName(text, companionName()))) {
                    current.gui.setOverlayMessage(Component.literal("Предложение уже сменилось или истекло."), false);
                    return;
                }
                var stop = CompanionAfterStop.split(text, companionName());
                if (stop != null) stopThenOrder(stop, trace, sample, aimed, sight, askedAt, recordedAt);
                else sendVoiceMessage(text, trace, sample, craftQuestion, aimed, sight, askedAt, heardPlanGeneration, heardContext, recordedAt);
            }
        }));
    }

    private static net.minecraft.world.item.ItemStack sampleInHand() {
        var player = Minecraft.getInstance().player;
        return player == null ? net.minecraft.world.item.ItemStack.EMPTY : player.getMainHandItem().copy();
    }

    private record SampleCraftQuestion(java.util.UUID companionId, long workId, long generation) { }

    private static SampleCraftQuestion pendingSampleCraft() {
        var speaker = CompanionVoiceAudio.speaker();
        if (speaker == null || speaker.sampleCraftQuestion() == 0) return null;
        return new SampleCraftQuestion(speaker.getUUID(), speaker.sampleCraftQuestion(), CompanionActionExecutor.currentPlanGeneration());
    }

    private boolean trySampleCraftReply(String text, String trace, SampleCraftQuestion question) {
        if (question == null) return false;
        var answer = CompanionSampleOrder.craftAnswer(text, companionName());
        if (answer == CompanionSampleOrder.CraftAnswer.OTHER) return false;
        var client = Minecraft.getInstance();
        var server = client.getSingleplayerServer();
        if (server == null || client.level == null || client.player == null) return true;
        var world = client.level;
        var owner = client.player.getUUID();
        var dimension = world.dimension();
        CompanionDiagnostics.event(trace, "message_route", "route", "sample_craft_answer", "answer", answer);
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(owner);
            if (player == null || !dimension.equals(player.level().dimension())
                    || question.generation() != CompanionActionExecutor.currentPlanGeneration()) return;
            boolean craft = answer == CompanionSampleOrder.CraftAnswer.YES && OpenRouterConfig.SAMPLE_ORDER.get();
            boolean accepted = dev.aicompanion.entity.CompanionEvents.answerSampleCraft(player, question.companionId(), question.workId(), craft);
            if (!accepted) client.execute(() -> {
                if (client.level == world) output.addVoiceReply("Этот вопрос о крафте уже закрыт.", trace, "sample_craft_answer", false);
            });
        });
        return true;
    }

    boolean trySampleOrder(String text, String trace, net.minecraft.world.item.ItemStack sample) {
        if (!CompanionSampleOrder.matches(text)) return false;
        CompanionDiagnostics.event(trace, "message_route", "route", CompanionSampleOrder.ACTION);
        String refusal = !OpenRouterConfig.SAMPLE_ORDER.get() ? "Поручения по образцу выключены в настройках."
                : sample.isEmpty() ? "Возьми в основную руку предмет, который хочешь получить."
                : sample.getCount() > CompanionSampleOrder.MAX_COUNT ? "Могу принести до " + CompanionSampleOrder.MAX_COUNT + " предметов за раз." : "";
        if (!refusal.isEmpty()) {
            output.addVoiceReply(refusal, trace, "local_sample_order", false);
            return true;
        }
        var steps = List.of(CompanionSampleOrder.action(sample));
        String answer = "Посмотрю, есть ли у меня «" + sample.getHoverName().getString() + "» ×" + sample.getCount() + ".";
        OpenRouterClient.recordLocalExchange(text, answer);
        output.addVoiceReply(answer, trace, "local_sample_order", false);
        long generation = CompanionActionExecutor.currentPlanGeneration();
        CompanionActionExecutor.execute(steps, generation, trace).whenComplete((report, error) -> Minecraft.getInstance().execute(() -> {
            if (generation == CompanionActionExecutor.currentPlanGeneration()) this.actions.finishActions(steps, report, error, true, trace);
        }));
        return true;
    }

    /** «Стоп. А теперь добудь камень»: he stops as at the bare word, and once he has, the order goes on as the next phrase; its line is in the chat already. */
    private void stopThenOrder(CompanionAfterStop.Said said, String trace, net.minecraft.world.item.ItemStack sample,
                               PlannedAction aimed, String sight, dev.aicompanion.entity.CompanionAskedPoint askedAt, long recording) {
        sendVoiceMessage(said.stop(), trace, sample, null, aimed, sight, askedAt, CompanionActionExecutor.currentPlanGeneration(), session.discussedDeaths(), recording);
        CompanionActionExecutor.afterStop(() -> sendVoiceMessage(said.order(), trace, sample, null, aimed, sight, askedAt, CompanionActionExecutor.currentPlanGeneration(), session.discussedDeaths(), recording));
    }

    private void sendVoiceMessage(String text, String trace, net.minecraft.world.item.ItemStack sample, SampleCraftQuestion craftQuestion,
                                  PlannedAction aimed, String sight, dev.aicompanion.entity.CompanionAskedPoint askedAt, long heardPlanGeneration,
                                  CompanionChatSession.DiscussedDeaths heardContext, long recording) {
        Minecraft minecraft = Minecraft.getInstance();
        session.voiceSight(sight);
        String again = answerToDanger(text, askedAt == null ? -1 : askedAt.tick());
        var discussed = session.discussedDeaths();
        // A transcript may arrive after the offer it answered was replaced or consumed.
        if (heardContext != discussed
                && (answersDeathOffer(text, heardContext) || answersDeathOffer(text, discussed))) return;
        CompanionAmbientClient.playerMessage(text);
        if (CompanionMessageHandler.handle(text, trace, again, recording, () -> trySampleCraftReply(text, trace, craftQuestion),
                () -> sample, action -> {
            if (!CompanionBlockOrder.COMMAND.equals(action) || heardPlanGeneration == CompanionActionExecutor.currentPlanGeneration()) {
                OpenRouterClient.recordPlayerOrder(text);
                actions.runLocalCommand(action, trace, aimed, sight, askedAt);
            }
        })) return;
        long deathTurn = session.deathConversationTurn();

        askModel(text, trace, askedAt, deathTurn);
    }

    /** The spoken way to the model; also for a question the server has no data to answer itself ({@link CompanionWhereGoingClient}). */
    void askModel(String text, String trace, dev.aicompanion.entity.CompanionAskedPoint askedAt, long deathTurn) {
        Minecraft minecraft = Minecraft.getInstance();
        long sent = CompanionActionExecutor.messageSent();
        float viewYaw = CompanionChatActions.viewYaw();
        var view = new CompanionOrderView(viewYaw, session.voiceSight());
        long pauseGeneration = session.helmPauseGeneration();
        CompanionDiagnostics.event(trace, "message_route", "route", "openrouter");
        // «Распознаю речь...» is over; «думает…» used to replace it here. Not that of another phrase or a new «Запись...».
        if (!CompanionAmbientClient.transcribing() && !AICompanionClient.recordingSpeech()) minecraft.gui.setOverlayMessage(Component.empty(), false);
        String context = GameContext.snapshot(text);
        boolean promised = output.announceThinking(OpenRouterClient.isBusy());
        long sessionGeneration = OpenRouterClient.generation();
        OpenRouterClient.send(text, context, trace).whenComplete((reply, error) -> minecraft.execute(() -> {
            CompanionThinking.answered();
            // As for a typed message: called off by a newer order, a failure of it is no news either.
            if (OpenRouterClient.generation() == sessionGeneration && answerDropped(sent, promised, text, trace)) return;
            if (OpenRouterClient.sessionEnded(error, sessionGeneration)) {
                CompanionDiagnostics.event(trace, "reply_discarded", "reason", "session_changed");
                return;
            }
            if (error != null) {
                CompanionDiagnostics.failure(trace, "voice_chat_response", error);
                Throwable cause = error.getCause() == null ? error : error.getCause();
                // A rejected plan for a «подбери» phrase is taken from the ground locally, not left as a red error.
                if (CompanionPlanCodec.rejected(error) && actions.pickupFallback(text, trace)) return;
                Component message = Component.literal("Не удалось получить ответ: " + cause.getMessage()).withStyle(ChatFormatting.RED);
                session.appendHistory(message);
                minecraft.gui.getChat().addMessage(message);
                return;
            }
            if (actions.runDeathModelAction(reply, trace, deathTurn)) return;
            if (actions.runModelBoatOrder(reply, trace, view, pauseGeneration)) return;
            String replyText = CompanionAcknowledgement.saidAtOnce(reply, CompanionChatActions.modelText(reply));
            CompanionWholeStockQuestion.delivered(replyText, companionName(), System.nanoTime());
            if (!replyText.isBlank()) output.addVoiceReply(replyText, trace, "model");
            if (!reply.actions().isEmpty() && !actions.refusedAway(reply.actions(), sent, trace)) {
                long executionGeneration = CompanionActionExecutor.currentPlanGeneration();
                CompanionActionExecutor.executeByModel(reply.actions(), reply.repeat(), executionGeneration, trace, askedAt,
                            actions.acknowledgement(reply, trace, executionGeneration)).whenComplete((report, actionError) -> minecraft.execute(() -> {
                    if (executionGeneration == CompanionActionExecutor.currentPlanGeneration()) actions.finishActions(reply.actions(), report, actionError, false, trace);
                }));
            }
        }));
    }

    long deathTurn() { return session.deathConversationTurn(); }

    private boolean answersDeathOffer(String text, CompanionChatSession.DiscussedDeaths context) {
        return context != null && CompanionLocalCommands.deathGuideAnswer(text, companionName(), context.offeredRoute()) != null;
    }

    /** The answer to a message is thrown away after a newer order of the player's own: not in silence when it was promised to be done next. */
    private boolean answerDropped(long sent, boolean promised, String text, String trace) {
        String line = CompanionActionExecutor.dropped(sent, promised, text);
        if (line == null) return false;
        CompanionDiagnostics.event(trace, "reply_discarded", "reason", "generation_changed");
        if (!line.isEmpty()) output.grayLine(line);
        return true;
    }

    private void addLine(Component line) {
        session.appendHistory(line);
        // The pipeline also runs for a normal-chat line with his chat closed, so the open screen alone is reset.
        if (Minecraft.getInstance().screen instanceof CompanionChatScreen chat) chat.resetScroll();
    }

    /** The answer to a typed message, also in the game chat: he was asked there, or his window is closed by now. */
    private void replaceThinkingLine(Component replacement) {
        session.dropThinkingLine();
        addLine(replacement);
        Minecraft.getInstance().gui.getChat().addMessage(replacement);
    }

    void enterWorld(String world) {
        session.enterWorld(world);
    }

}
