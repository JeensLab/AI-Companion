package dev.aicompanion.client;

import dev.aicompanion.CompanionIdentity;
import dev.aicompanion.CompanionDiagnostics;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.entity.CompanionActivityOffers.Offer;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionMusicLibrary;
import dev.aicompanion.entity.CompanionPickUp;
import dev.aicompanion.entity.CompanionMarkerBoard;
import dev.aicompanion.entity.CompanionPet;
import dev.aicompanion.entity.CompanionPlayerDeaths;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

public final class CompanionChatScreen extends Screen {
    private static final int MAX_HISTORY_LINES = 200;
    private static final List<Component> conversation = new ArrayList<>();
    private static final CompanionChatInputHistory INPUT_HISTORY = new CompanionChatInputHistory();
    private record DiscussedDeaths(WeakReference<LocalPlayer> player, WeakReference<ClientLevel> world, List<GlobalPos> places,
                                   GlobalPos offeredRoute) { }
    private static DiscussedDeaths discussedDeaths;
    private static long deathConversationTurn;
    private EditBox input;
    private int scrollOffset, ticks;

    public CompanionChatScreen() {
        super(Component.literal(companionName()));
        INPUT_HISTORY.resetNavigation();
        if (conversation.isEmpty()) conversation.add(Component.literal(companionName() + ": Привет!").withStyle(ChatFormatting.AQUA));
    }

    static String companionName() { return CompanionIdentity.cleanName(OpenRouterConfig.COMPANION_NAME.get()); }

    @Override
    protected void init() {
        int panelWidth = Math.min(420, this.width - 32);
        int left = (this.width - panelWidth) / 2;
        int inputY = this.height - 42;
        String previousInput = input == null ? "" : input.getValue();
        CompanionNavigation.tabs(this, "Чат", left, 31, panelWidth, this::addRenderableWidget);
        input = addRenderableWidget(new EditBox(this.font, left, inputY, panelWidth - 86, 20,
                Component.literal("Напиши сообщение...")));
        input.setMaxLength(1000);
        input.setValue(previousInput);
        addRenderableWidget(Button.builder(Component.literal("Отправить"), button -> sendMessage())
                .bounds(left + panelWidth - 80, inputY, 80, 20)
                .build());
        setInitialFocus(input);
    }

    @Override public void tick() { if (++ticks % 10 == 0) CompanionNavigation.refreshInventoryTab(this); }

    boolean typing() { return input != null && !input.getValue().isBlank(); }

    private void sendMessage() {
        String text = input.getValue().trim();
        if (text.isEmpty()) return;
        INPUT_HISTORY.record(text, OpenRouterConfig.CHAT_INPUT_HISTORY.get());
        input.setValue("");
        scrollOffset = 0;
        processPlayerMessage(text);
    }

    /**
     * A line the player wrote in the normal Minecraft chat that addressed him (idea KRPEW, #105): the same pipeline
     * as a line typed in his own chat, without the input field.
     */
    static void fromNormalChat(String text) {
        if (text == null || text.isBlank()) return;
        processPlayerMessage(text);
    }

    private static void processPlayerMessage(String text) {
        String trace = CompanionDiagnostics.newTrace();
        CompanionDiagnostics.event(trace, "player_message", "source", "text", "text", text);
        String again = answerToDanger(text, -1);
        CompanionAmbientClient.playerMessage(text);
        // A message typed while the last answer is still coming used to vanish silently (review 22.10, М8). It is queued,
        // and «ещё отвечает на прошлую просьбу… сделает следом» says so, as for voice.
        addLine(Component.literal("Ты: " + text).withStyle(ChatFormatting.WHITE));
        var stop = CompanionAfterStop.split(text, companionName());
        if (stop != null) { stopThenOrder(stop, trace, sampleInHand(), aimedBlock(), CompanionActionExecutor.askedNow(), 0); return; }
        // An answer to «Сколько …?» goes to the pipeline that asked: no local rule reads «давай всё» or «5» before it.
        boolean answer = CompanionWholeStockQuestion.heard(text, companionName());
        if (!answer && trySampleCraftReply(text, trace, pendingSampleCraft())) return;
        if (!answer && CompanionActivityClient.answer(text, trace)) return;
        if (!answer && trySampleOrder(text, trace, sampleInHand())) return;
        String action = answer ? null : companionAction(text, again);
        long deathTurn = deathConversationTurn;
        CompanionMemoryFlow.playerSaid(text, action);
        if (clarifyResources(text, trace)) return;
        if (CompanionIdentity.isNameQuestion(text)) { replyWithName(text, trace); return; }
        if (answerMemoryCommand(action, trace)) return;
        if (answerAbilities(action, text, trace)) return;
        if (answerWhereGoing(action, text, trace)) return;
        if (answerGoOn(action, text, trace)) return;
        if (clarifyPlace(action, text, trace)) return;
        if (answerPlaceForget(action, text, trace)) return;
        if (action != null && Minecraft.getInstance().getConnection() != null) {
            if (CompanionGhostPlacement.offer(action)) return;
            if (refusedAway(text, action, trace)) return;
            OpenRouterClient.recordPlayerOrder(text);
            runLocalCommand(action, trace);
            return;
        }
        // A «подбери» word the registry cannot answer: the model picks from the drops lying here, not a whole plan.
        if (pickupByMeaning(text, trace)) return;
        if (hushInFight(text, trace)) return;
        addLine(Component.literal("...").withStyle(ChatFormatting.GRAY));
        String context = GameContext.snapshot(text);
        boolean promised = announceThinking(OpenRouterClient.isBusy());
        long sent = CompanionActionExecutor.messageSent();
        float viewYaw = viewYaw();
        var askedAt = CompanionActionExecutor.askedNow();
        long pauseGeneration = helmPauseGeneration;

        CompanionDiagnostics.event(trace, "message_route", "route", "openrouter");
        long sessionGeneration = OpenRouterClient.generation();
        OpenRouterClient.send(text, context, trace).whenComplete((reply, error) -> Minecraft.getInstance().execute(() -> {
            CompanionThinking.answered();
            // Called off by a newer order: whatever came of it, a failure too, is no longer news to him.
            if (OpenRouterClient.generation() == sessionGeneration && answerDropped(sent, promised, text, trace)) dropThinkingLine();
            else if (OpenRouterClient.sessionEnded(error, sessionGeneration)) {
                CompanionDiagnostics.event(trace, "reply_discarded", "reason", "session_changed");
                dropThinkingLine();
            } else if (error == null) {
                if (runDeathModelAction(reply, trace, deathTurn)) {
                    dropThinkingLine();
                    return;
                }
                if (runModelBoatOrder(reply, trace, viewYaw, pauseGeneration)) {
                    dropThinkingLine();
                    return;
                }
                String replyText = modelText(reply);
                CompanionWholeStockQuestion.delivered(replyText, companionName(), System.nanoTime());
                if (replyText.isBlank()) dropThinkingLine();
                else replaceThinkingLine(Component.literal(companionName() + ": " + replyText).withStyle(ChatFormatting.AQUA));
                CompanionMemoryFlow.companionSaid("model", replyText);
                CompanionDiagnostics.event(trace, "companion_reply", "source", "model", "text", replyText);
                CompanionAmbientClient.replyDelivered(replyText);
                if (!reply.actions().isEmpty() && !refusedAway(reply.actions(), sent, trace)) {
                    long executionGeneration = CompanionActionExecutor.currentPlanGeneration(); // since the message was sent its own priority order (refusedAway) or an earlier message's may have replaced the plans
                    CompanionActionExecutor.executeByModel(reply.actions(), reply.repeat(), executionGeneration, trace, askedAt).whenComplete((actionReport, actionError) ->
                            Minecraft.getInstance().execute(() -> {
                                if (executionGeneration == CompanionActionExecutor.currentPlanGeneration()) finishActions(reply.actions(), actionReport, actionError, false, trace);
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
                if (CompanionPlanCodec.rejected(error) && pickupFallback(text, trace)) {
                    dropThinkingLine();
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
    private static String companionAction(String text, String again) {
        var client = Minecraft.getInstance();
        deathConversationTurn++;
        var context = discussedDeaths != null && client.player != null && client.level != null
                && discussedDeaths.player().get() == client.player && discussedDeaths.world().get() == client.level
                ? discussedDeaths : null;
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
                    case CANCELLING, COMPLETED, BLOCKED, CANCELLED -> false;
                })) return CompanionDeathCommands.GUIDE_STATUS;
        if (death != null && (death.startsWith("companion work guide_death ") || death.startsWith("companion work offer_death_guide ")
                || death.startsWith("companion work decline_death_guide "))) {
            if (client.player != null && client.level != null)
                discussedDeaths = new DiscussedDeaths(new WeakReference<>(client.player), new WeakReference<>(client.level),
                        context == null ? List.of() : context.places(), null);
            return death;
        }
        discussedDeaths = null;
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
                if (!answer.isEmpty()) return "companion pet_reply " + speaker.getUUID() + " " + kind.name() + " " + workId + " " + answer;
            }
        }
        // A bare «да» within five seconds of his «Опасно» asks the held attack order again (CompanionDangerAnswer).
        if (again != null) return again;
        String command = switch (CompanionAmbientClient.fishingAnswer(text)) {
            case ACCEPT -> dev.aicompanion.CompanionFishingInvitation.ORDER;
            case DECLINE -> "companion fishing_decline";
            case OTHER -> dev.aicompanion.CompanionFishingInvitation.asksAboutTrip(text)
                    ? "companion fishing_ask" : CompanionLocalCommands.route(text, companionName(), guitarOut);
        };
        return companionAtHelm && "companion stop".equals(command)
                && !CompanionLocalCommands.PLAYER_CANCEL.equals(CompanionLocalCommands.cancelReason(text, command))
                ? "companion work row_turn 1 pause" : command;
    }

    static void runLocalCommand(String command, String trace) {
        runLocalCommand(command, trace, CompanionBlockOrder.COMMAND.equals(command) ? aimedBlock() : null, CompanionActionExecutor.askedNow());
    }

    /** {@code asked}: where the player stood when he asked, for a voice order not where he is once the speech is recognised. */
    private static void runLocalCommand(String command, String trace, PlannedAction aimedBlock, dev.aicompanion.entity.CompanionAskedPoint asked) {
        if (CompanionBlockOrder.COMMAND.equals(command)) {
            CompanionDiagnostics.event(trace, "message_route", "route", CompanionBlockOrder.ACTION);
            if (!OpenRouterConfig.BREAK_TARGET.get()) {
                addVoiceReply("Копание блока под прицелом выключено в настройках.", trace, CompanionBlockOrder.ACTION, false);
            } else if (aimedBlock == null) {
                addVoiceReply(CompanionBlockOrder.NO_TARGET, trace, CompanionBlockOrder.ACTION, false);
            } else runLocalActions(List.of(aimedBlock), trace);
            return;
        }
        if (CompanionDeathCommands.GUIDE_STATUS.equals(command)) {
            String answer = "Маршрут к месту смерти уже в задачах.";
            OpenRouterClient.recordSpokenLine(answer);
            addVoiceReply(answer, trace, "guide_death");
            return;
        }
        if (command.startsWith("companion pet_reply ")) {
            var parts = command.split(" ");
            answerPet(java.util.UUID.fromString(parts[2]), CompanionPet.valueOf(parts[3]), Long.parseLong(parts[4]), parts[5]);
            return;
        }
        if (command.equals("companion fishing_ask")) {
            CompanionAmbientClient.offerFishing("Рыбачить идём?");
            return;
        }
        if (command.equals("companion fishing_decline")) {
            String answer = "Ладно, порыбачим в другой раз.";
            OpenRouterClient.recordSpokenLine(answer);
            addVoiceReply(answer, trace, "fishing_declined");
            return;
        }
        CompanionDiagnostics.event(trace, "message_route", "route", "local_parser", "command", command);
        if (CompanionLocalCommands.GUITAR_MOOD_HELP.equals(command)) {
            String answer = OpenRouterConfig.PLAYS_BY_THE_FIRE.get()
                    ? "Такого настроения в моём списке нет. Могу сыграть погрустнее, повеселее или что-нибудь из Майнкрафта."
                    : "Играть у костра выключено в настройках поведения.";
            OpenRouterClient.recordSpokenLine(answer);
            addVoiceReply(answer, trace, "guitar_mood_help");
            return;
        }
        if (command.startsWith("companion place point ")) {
            pointMarker(command.substring("companion place point ".length()), trace);
            return;
        }
        List<PlannedAction> actions = CompanionLocalCommands.actions(command);
        if (actions.size() == 1) {
            PlannedAction action = actions.getFirst();
            if ("decline_death_guide".equals(action.type())) {
                String answer = "Хорошо, остаёмся здесь.";
                OpenRouterClient.recordSpokenLine(answer);
                addVoiceReply(answer, trace, action.type());
                return;
            }
            if (java.util.Set.of("recall_landmark", "recall_death", "offer_death_guide").contains(action.type())) {
                readRememberedPlace(action, trace);
                return;
            }
            if (action.type().equals("pet_location") || action.type().equals("row_turn") || action.type().equals("row_boat")) {
                if (action.type().equals("row_turn") && action.item().equals("pause")) helmPauseGeneration++;
                runImmediateAction(withBoatView(action, viewYaw()), trace);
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
            if (!acknowledgement.isBlank()) addVoiceReply(acknowledgement, trace, "local_acknowledgement");
        }
        runLocalActions(actions, null, trace, asked);
    }

    private static void pointMarker(String name, String trace) {
        var client = Minecraft.getInstance();
        var server = client.getSingleplayerServer();
        if (server == null || client.player == null || client.level == null) return;
        var playerId = client.player.getUUID();
        var world = client.level;
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(playerId);
            if (player == null || !player.level().dimension().equals(world.dimension())) return;
            String message = CompanionMarkerBoard.addPointed(player, name).message();
            client.execute(() -> {
                if (client.level != world) return;
                OpenRouterClient.recordSpokenLine(message);
                addVoiceReply(message, trace, "point_marker");
            });
        });
    }

    private static float viewYaw() {
        var player = Minecraft.getInstance().player;
        return player == null ? 0 : net.minecraft.util.Mth.wrapDegrees(player.getViewYRot(1));
    }

    private static PlannedAction withBoatView(PlannedAction action, float yaw) {
        if (!"row_boat".equals(action.type()) || !"ride:sight".equals(action.item())) return action;
        return new PlannedAction(action.type(), action.seconds(), action.count(), action.item() + ":" + yaw, action.slot(), action.location());
    }

    private static long helmPauseGeneration;

    private static boolean runModelBoatOrder(CompanionReply reply, String trace, float viewYaw, long pauseGeneration) {
        if (!reply.boatOrder()) return false;
        if (pauseGeneration == helmPauseGeneration) runImmediateAction(withBoatView(reply.actions().getFirst(), viewYaw), trace);
        return true;
    }

    private static void runImmediateAction(PlannedAction action, String trace) {
        var client = Minecraft.getInstance();
        var server = client.getSingleplayerServer();
        if (server == null || client.player == null || client.level == null) return;
        var playerId = client.player.getUUID();
        var world = client.level;
        long generation = CompanionActionExecutor.currentPlanGeneration();
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(playerId);
            if (player == null || generation != CompanionActionExecutor.currentPlanGeneration()) return;
            var result = action.type().equals("row_boat")
                    ? dev.aicompanion.entity.CompanionBoatCrossing.retarget(player, action.item())
                    : dev.aicompanion.entity.CompanionEvents.executeAction(player, action.type(), action.item(), action.count());
            client.execute(() -> {
                if (client.level != world || generation != CompanionActionExecutor.currentPlanGeneration()) return;
                if (result == null) { runLocalActions(List.of(action), trace); return; }
                OpenRouterClient.recordSpokenLine(result.message());
                addVoiceReply(result.message(), trace, action.type());
            });
        });
    }

    private static boolean runDeathModelAction(CompanionReply reply, String trace, long deathTurn) {
        if (reply.actions().size() != 1) return false;
        PlannedAction action = reply.actions().getFirst();
        if (!CompanionDeathCommands.ACTIONS.contains(action.type())) return false;
        if (deathTurn == deathConversationTurn) {
            PlannedAction read = "guide_death".equals(action.type())
                    ? new PlannedAction("offer_death_guide", 0, action.count(), action.item()) : action;
            readRememberedPlace(read, trace);
        }
        return true;
    }

    private static void answerPet(java.util.UUID companionId, CompanionPet kind, long workId, String answer) {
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

    private static void readRememberedPlace(PlannedAction action, String trace) {
        var client = Minecraft.getInstance();
        var server = client.getSingleplayerServer();
        if (server == null || client.player == null || client.level == null) return;
        var listener = client.player;
        var playerId = listener.getUUID();
        var world = client.level;
        long deathTurn = deathConversationTurn;
        var context = discussedDeaths;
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
                        if (deathTurn != deathConversationTurn) return;
                        var places = deaths != null ? deaths.choices() : context == null ? List.<GlobalPos>of() : context.places();
                        var destination = offer == null ? null : offer.destination();
                        discussedDeaths = places.isEmpty() && destination == null ? null
                                : new DiscussedDeaths(new WeakReference<>(listener), new WeakReference<>(world), places, destination);
                    }
                    OpenRouterClient.recordSpokenLine(result.message());
                    addVoiceReply(result.message(), trace, action.type());
                }
            });
        });
    }

    static void resumeBuild(String order, boolean byPlayer) {
        var trace = CompanionDiagnostics.newTrace();
        if (byPlayer) addVoiceReply(CompanionDialogue.RESUME_BUILD, trace, "local_acknowledgement");
        runLocalActions(List.of(new PlannedAction("build_house", 0, 1, order)), trace);
    }

    private static void runLocalActions(List<PlannedAction> actions, String trace) {
        runLocalActions(actions, null, trace, CompanionActionExecutor.askedNow());
    }

    static void runActivity(Offer offer, String trace) {
        runLocalActions(offer.steps(), offer, trace, null);
    }

    private static void runLocalActions(List<PlannedAction> actions, Offer offer, String trace, dev.aicompanion.entity.CompanionAskedPoint asked) {
        long generation = CompanionActionExecutor.currentPlanGeneration();
        var execution = offer == null ? CompanionActionExecutor.execute(actions, 1, generation, trace, asked)
                : CompanionActionExecutor.executeActivity(offer, generation, trace);
        execution.whenComplete((report, error) -> Minecraft.getInstance().execute(() -> {
            if (generation == CompanionActionExecutor.currentPlanGeneration()) finishActions(actions, report, error, true, trace);
        }));
    }

    /**
     * «Подбери тухлое мясо»: the word is no item of the game's registry, so the model is asked which of the drops lying
     * here the player meant — one small request, only in this case, and it may only name one of them. Nothing lying here
     * at all is answered by the ground itself, without a question.
     */
    private static boolean pickupByMeaning(String text, String trace) {
        CompanionPickUpCommands.Ask ask = CompanionPickUpCommands.ask(text, companionName());
        Minecraft minecraft = Minecraft.getInstance();
        if (ask == null || minecraft.level == null || minecraft.player == null) return false;
        CompanionEntity speaker = companion(minecraft);
        var center = speaker == null ? minecraft.player.position() : speaker.position();
        var drops = CompanionPickUp.drops(minecraft.level, center, speaker == null ? 16.0D : speaker.pickUpRadius(), minecraft.player.getUUID());
        if (drops.isEmpty()) {
            CompanionDiagnostics.event(trace, "message_route", "route", "local_pickup_empty", "noun", ask.noun());
            runLocalActions(List.of(new PlannedAction("pick_up", 0, ask.count(), CompanionPickUp.ANY_ITEM)), trace);
            return true;
        }
        CompanionDiagnostics.event(trace, "message_route", "route", "local_pickup_meaning", "noun", ask.noun(), "drops", drops);
        boolean promised = announceThinking(OpenRouterClient.isBusy());
        long sent = CompanionActionExecutor.messageSent();
        OpenRouterClient.ask("Ты выбираешь, что подобрать с земли. Ответь только одним id предмета из списка, без пояснений.",
                CompanionPickUpCommands.prompt(ask, drops), 60, trace).whenComplete((answer, error) -> Minecraft.getInstance().execute(() -> {
            CompanionThinking.answered();
            dropThinkingLine();
            if (answerDropped(sent, promised, text, trace)) return;
            PlannedAction action = error == null ? CompanionPickUpCommands.chosen(ask, drops, answer) : null;
            if (action == null) {
                String line = "Не понял, что подобрать: «" + ask.noun() + "». Лежит рядом: " + CompanionPickUpCommands.lying(drops) + ".";
                OpenRouterClient.recordLocalExchange(text, line);
                addVoiceReply(line, trace, "local_pickup_meaning");
                return;
            }
            CompanionPickUpCommands.remember(action);
            runPickup(action, trace);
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

    /** The model's plan for a «подбери» phrase was rejected: the pickup is taken locally, with its own honest answer. */
    private static boolean pickupFallback(String text, String trace) {
        PlannedAction fallback = CompanionPickUpCommands.fallback(text, companionName());
        if (fallback == null) return false;
        CompanionDiagnostics.event(trace, "message_route", "route", "local_pickup_fallback", "action", fallback);
        runPickup(fallback, trace);
        return true;
    }

    /** What a message to the model came to: its turn is that of the model's own plans. */
    private static void runPickup(PlannedAction action, String trace) {
        List<PlannedAction> actions = List.of(action);
        long generation = CompanionActionExecutor.currentPlanGeneration();
        CompanionActionExecutor.executeByModel(actions, 1, generation, trace, CompanionActionExecutor.askedNow()).whenComplete((report, error) -> Minecraft.getInstance().execute(() -> {
            if (generation == CompanionActionExecutor.currentPlanGeneration()) finishActions(actions, report, error, true, trace);
        }));
    }

    static void processVoiceInBackground(java.util.concurrent.CompletableFuture<String> transcript, long heardActivity, long recordedAt) {
        String trace = CompanionDiagnostics.newTrace();
        CompanionDiagnostics.event(trace, "speech_transcription_pending");
        CompanionAmbientClient.transcriptionStarted();
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.gui.setOverlayMessage(Component.literal("Распознаю речь..."), false);
        long heardGeneration = OpenRouterClient.generation();
        long heardPlanGeneration = CompanionActionExecutor.currentPlanGeneration();
        var heardWorld = minecraft.level;
        var sample = sampleInHand();
        var aimed = aimedBlock();
        var askedAt = CompanionActionExecutor.askedNow();
        var craftQuestion = pendingSampleCraft();
        var heardContext = discussedDeaths;
        transcript.whenComplete((text, error) -> Minecraft.getInstance().execute(() -> {
            CompanionAmbientClient.transcriptionFinished();
            Minecraft current = Minecraft.getInstance();
            // Recordings overlap: a phrase heard before «Забудь всё» can be recognized after it and must not reach the cleared journal or the model.
            if (OpenRouterClient.sessionEnded(null, heardGeneration)) {
                CompanionDiagnostics.event(trace, "voice_discarded", "reason", "session_changed", "outcome", error != null ? "error" : "text");
                // A phrase said after «Забудь всё» shares the generation of one said before it and cannot be told apart, so the player is told; leaving the world stays silent.
                if (heardWorld != null && current.level == heardWorld) {
                    Component message = Component.literal("Фразу, сказанную вместе с просьбой забыть всё, я пропустил. Если она нужна — повтори.").withStyle(ChatFormatting.GRAY);
                    appendHistory(message);
                    current.gui.getChat().addMessage(message);
                }
                return;
            }
            // A player order can replace the plans while the microphone is open or the speech service is still answering.
            if (!CompanionActionExecutor.acceptsRecording(recordedAt)) {
                CompanionDiagnostics.event(trace, "voice_discarded", "reason", "order_replaced");
                if (heardWorld != null && current.level == heardWorld)
                    grayLine("Фразу, сказанную до нового приказа, я пропустил.");
                if (!CompanionAmbientClient.transcribing() && !AICompanionClient.recordingSpeech())
                    current.gui.setOverlayMessage(Component.empty(), false);
                return;
            }
            if (error != null) {
                CompanionDiagnostics.failure(trace, "speech_transcription", error);
                Throwable cause = error.getCause() == null ? error : error.getCause();
                Component message = Component.literal("Не удалось распознать речь: " + cause.getMessage()).withStyle(ChatFormatting.RED);
                appendHistory(message);
                current.gui.getChat().addMessage(message);
            } else if (text == null || text.isBlank()) {
                CompanionDiagnostics.event(trace, "speech_transcription_empty");
                Component message = Component.literal("Не удалось распознать речь. Попробуй сказать ещё раз.").withStyle(ChatFormatting.RED);
                appendHistory(message);
                current.gui.getChat().addMessage(message);
            } else {
                CompanionDiagnostics.event(trace, "player_message", "source", "voice_transcript", "text", text);
                appendHistory(Component.literal("Ты: " + text).withStyle(ChatFormatting.WHITE));
                current.gui.getChat().addMessage(Component.literal("Ты: " + text).withStyle(ChatFormatting.WHITE));
                if (dev.aicompanion.CompanionActivityOfferSession.staleVoiceReply(heardActivity, CompanionActivityClient.question(),
                        dev.aicompanion.CompanionActivityOfferSession.withoutName(text, companionName()))) {
                    current.gui.setOverlayMessage(Component.literal("Предложение уже сменилось или истекло."), false);
                    return;
                }
                var stop = CompanionAfterStop.split(text, companionName());
                if (stop != null) stopThenOrder(stop, trace, sample, aimed, askedAt, recordedAt);
                else sendVoiceMessage(text, trace, sample, craftQuestion, aimed, askedAt, heardPlanGeneration, heardContext, recordedAt);
            }
        }));
    }

    private static net.minecraft.world.item.ItemStack sampleInHand() {
        var player = Minecraft.getInstance().player;
        return player == null ? net.minecraft.world.item.ItemStack.EMPTY : player.getMainHandItem().copy();
    }

    private static PlannedAction aimedBlock() {
        var client = Minecraft.getInstance();
        var player = client.player;
        if (player == null || client.level == null) return null;
        var hit = client.hitResult;
        // Vanilla may stop at the player's shorter interaction range. Extend a miss, while respecting a hit on an entity.
        if (hit == null || hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS)
            hit = player.pick(CompanionBlockOrder.RANGE, 1, false);
        return CompanionBlockOrder.capture(player, hit);
    }

    private record SampleCraftQuestion(java.util.UUID companionId, long workId, long generation) { }

    private static SampleCraftQuestion pendingSampleCraft() {
        var speaker = CompanionVoiceAudio.speaker();
        if (speaker == null || speaker.sampleCraftQuestion() == 0) return null;
        return new SampleCraftQuestion(speaker.getUUID(), speaker.sampleCraftQuestion(), CompanionActionExecutor.currentPlanGeneration());
    }

    private static boolean trySampleCraftReply(String text, String trace, SampleCraftQuestion question) {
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
                if (client.level == world) addVoiceReply("Этот вопрос о крафте уже закрыт.", trace, "sample_craft_answer", false);
            });
        });
        return true;
    }

    private static boolean trySampleOrder(String text, String trace, net.minecraft.world.item.ItemStack sample) {
        if (!CompanionSampleOrder.matches(text)) return false;
        CompanionDiagnostics.event(trace, "message_route", "route", CompanionSampleOrder.ACTION);
        String refusal = !OpenRouterConfig.SAMPLE_ORDER.get() ? "Поручения по образцу выключены в настройках."
                : sample.isEmpty() ? "Возьми в основную руку предмет, который хочешь получить."
                : sample.getCount() > CompanionSampleOrder.MAX_COUNT ? "Могу принести до " + CompanionSampleOrder.MAX_COUNT + " предметов за раз." : "";
        if (!refusal.isEmpty()) {
            addVoiceReply(refusal, trace, "local_sample_order", false);
            return true;
        }
        var actions = List.of(CompanionSampleOrder.action(sample));
        String answer = "Посмотрю, есть ли у меня «" + sample.getHoverName().getString() + "» ×" + sample.getCount() + ".";
        OpenRouterClient.recordLocalExchange(text, answer);
        addVoiceReply(answer, trace, "local_sample_order", false);
        long generation = CompanionActionExecutor.currentPlanGeneration();
        CompanionActionExecutor.execute(actions, generation, trace).whenComplete((report, error) -> Minecraft.getInstance().execute(() -> {
            if (generation == CompanionActionExecutor.currentPlanGeneration()) finishActions(actions, report, error, true, trace);
        }));
        return true;
    }

    /** «Стоп. А теперь добудь камень»: he stops as at the bare word, and once he has, the order goes on as the next phrase; its line is in the chat already. */
    private static void stopThenOrder(CompanionAfterStop.Said said, String trace, net.minecraft.world.item.ItemStack sample,
                                      PlannedAction aimed, dev.aicompanion.entity.CompanionAskedPoint askedAt, long recording) {
        sendVoiceMessage(said.stop(), trace, sample, null, aimed, askedAt, CompanionActionExecutor.currentPlanGeneration(), discussedDeaths, recording);
        CompanionActionExecutor.afterStop(() -> sendVoiceMessage(said.order(), trace, sample, null, aimed, askedAt,
                CompanionActionExecutor.currentPlanGeneration(), discussedDeaths, recording));
    }

    private static void sendVoiceMessage(String text, String trace, net.minecraft.world.item.ItemStack sample, SampleCraftQuestion craftQuestion,
                                         PlannedAction aimed, dev.aicompanion.entity.CompanionAskedPoint askedAt, long heardPlanGeneration,
                                         DiscussedDeaths heardContext, long recording) {
        Minecraft minecraft = Minecraft.getInstance();
        String again = answerToDanger(text, askedAt == null ? -1 : askedAt.tick());
        // A transcript may arrive after the offer it answered was replaced or consumed.
        if (heardContext != discussedDeaths
                && (answersDeathOffer(text, heardContext) || answersDeathOffer(text, discussedDeaths))) return;
        CompanionAmbientClient.playerMessage(text);
        boolean answer = CompanionWholeStockQuestion.heard(text, companionName());
        if (!answer && trySampleCraftReply(text, trace, craftQuestion)) return;
        if (!answer && CompanionActivityClient.answer(text, trace)) return;
        if (!answer && trySampleOrder(text, trace, sample)) return;
        String action = answer ? null : companionAction(text, again);
        long deathTurn = deathConversationTurn;
        CompanionMemoryFlow.playerSaid(text, action);
        if (clarifyResources(text, trace)) return;
        if (CompanionIdentity.isNameQuestion(text)) { replyWithName(text, trace); return; }
        if (answerMemoryCommand(action, trace)) return;
        if (answerAbilities(action, text, trace)) return;
        if (answerWhereGoing(action, text, trace)) return;
        if (answerGoOn(action, text, trace)) return;
        if (clarifyPlace(action, text, trace)) return;
        if (answerPlaceForget(action, text, trace)) return;
        if (action != null && minecraft.getConnection() != null) {
            if (CompanionGhostPlacement.offer(action)) return;
            if (refusedAway(text, action, trace, recording)) return;
            if (!CompanionBlockOrder.COMMAND.equals(action) || heardPlanGeneration == CompanionActionExecutor.currentPlanGeneration()) {
                OpenRouterClient.recordPlayerOrder(text);
                runLocalCommand(action, trace, aimed, askedAt);
            }
            return;
        }
        // A «подбери» word the registry cannot answer: the model picks from the drops lying here, not a whole plan.
        if (pickupByMeaning(text, trace)) return;
        if (hushInFight(text, trace)) return;

        long sent = CompanionActionExecutor.messageSent();
        float viewYaw = viewYaw();
        long pauseGeneration = helmPauseGeneration;
        CompanionDiagnostics.event(trace, "message_route", "route", "openrouter");
        // «Распознаю речь...» is over; «думает…» used to replace it here. Not that of another phrase or a new «Запись...».
        if (!CompanionAmbientClient.transcribing() && !AICompanionClient.recordingSpeech()) minecraft.gui.setOverlayMessage(Component.empty(), false);
        String context = GameContext.snapshot(text);
        boolean promised = announceThinking(OpenRouterClient.isBusy());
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
                if (CompanionPlanCodec.rejected(error) && pickupFallback(text, trace)) return;
                Component message = Component.literal("Не удалось получить ответ: " + cause.getMessage()).withStyle(ChatFormatting.RED);
                appendHistory(message);
                minecraft.gui.getChat().addMessage(message);
                return;
            }
            if (runDeathModelAction(reply, trace, deathTurn)) return;
            if (runModelBoatOrder(reply, trace, viewYaw, pauseGeneration)) return;
            String replyText = modelText(reply);
            CompanionWholeStockQuestion.delivered(replyText, companionName(), System.nanoTime());
            if (!replyText.isBlank()) addVoiceReply(replyText, trace, "model");
            if (!reply.actions().isEmpty() && !refusedAway(reply.actions(), sent, trace)) {
                long executionGeneration = CompanionActionExecutor.currentPlanGeneration();
                CompanionActionExecutor.executeByModel(reply.actions(), reply.repeat(), executionGeneration, trace, askedAt).whenComplete((report, actionError) -> minecraft.execute(() -> {
                    if (executionGeneration == CompanionActionExecutor.currentPlanGeneration()) finishActions(reply.actions(), report, actionError, false, trace);
                }));
            }
        }));
    }

    private static boolean answersDeathOffer(String text, DiscussedDeaths context) {
        return context != null && CompanionLocalCommands.deathGuideAnswer(text, companionName(), context.offeredRoute()) != null;
    }

    /**
     * The model can take a minute or more to answer. {@link CompanionThinking} shows it until the answer comes, and when an
     * earlier one is still being answered say that this one comes next, so the player does not repeat it (game log 22.10). Returns whether it was said.
     */
    private static boolean announceThinking(boolean earlierStillAnswering) {
        CompanionThinking.asked();
        if (earlierStillAnswering) grayLine(companionName() + " ещё отвечает на прошлую просьбу. Эту услышал — сделает следом.");
        return earlierStillAnswering;
    }

    private static void grayLine(String text) {
        Component line = Component.literal(text).withStyle(ChatFormatting.GRAY);
        appendHistory(line);
        Minecraft.getInstance().gui.getChat().addMessage(line);
    }

    /** The answer to a message is thrown away after a newer order of the player's own: not in silence when it was promised to be done next. */
    private static boolean answerDropped(long sent, boolean promised, String text, String trace) {
        String line = CompanionActionExecutor.dropped(sent, promised, text);
        if (line == null) return false;
        CompanionDiagnostics.event(trace, "reply_discarded", "reason", "generation_changed");
        if (!line.isEmpty()) grayLine(line);
        return true;
    }

    /** A local order that replaces the plans drops them here, unless he refuses it from another dimension: then that is said. */
    private static boolean refusedAway(String text, String command, String trace) {
        return refusedAway(text, command, trace, 0);
    }

    private static boolean refusedAway(String text, String command, String trace, long recording) {
        if (!CompanionLocalCommands.cancelsPlans(command)) return false;
        return said(CompanionActionExecutor.interrupt(CompanionLocalCommands.actions(command), trace,
                CompanionLocalCommands.cancelReason(text, command), recording), trace);
    }

    /** The same for the model's plan that starts with a priority order; {@code sent}: when the message was (CompanionPlanGenerations). */
    private static boolean refusedAway(List<PlannedAction> actions, long sent, String trace) {
        if (!CompanionLocalCommands.priorityOrder(actions)) return false;
        return said(CompanionActionExecutor.interruptByModel(actions, sent, trace), trace);
    }

    private static boolean said(String refusal, String trace) {
        if (refusal == null) return false;
        OpenRouterClient.recordSpokenLine(refusal);
        addVoiceReply(refusal, trace, "away_refusal");
        return true;
    }

    /**
     * «Иди к озеру» with no such marker, or a name two markers fit: one honest question, no model request and no walk. The
     * router asks it where its place grammar stands, so an order it read first runs instead (task 93).
     */
    private static boolean clarifyPlace(String action, String text, String trace) {
        if (action == null || !action.startsWith(CompanionLocalCommands.PLACE_QUESTION)) return false;
        String asked = action.substring(CompanionLocalCommands.PLACE_QUESTION.length());
        String question = asked.substring(asked.indexOf(' ') + 1);
        CompanionDiagnostics.event(trace, "message_route", "route", "local_clarification", "reason", "place_" + asked.substring(0, asked.indexOf(' ')));
        OpenRouterClient.recordLocalExchange(text, question);
        addVoiceReply(question, trace, "clarification");
        return true;
    }

    private static boolean clarifyResources(String text, String trace) {
        if (!CompanionWorkCommands.asksToCollectWithoutItem(text, companionName())) return false;
        String answer = "Что добыть и сколько — дерево, землю или камень?";
        CompanionDiagnostics.event(trace, "message_route", "route", "local_clarification", "reason", "unspecified_resource");
        OpenRouterClient.recordLocalExchange(text, answer); addVoiceReply(answer, trace, "clarification"); return true;
    }

    private static void addVoiceReply(String text) {
        addVoiceReply(text, CompanionDiagnostics.newTrace(), "autonomous");
    }

    private static void addVoiceReply(String text, String trace, String source) {
        addVoiceReply(text, trace, source, true);
    }

    private static void addVoiceReply(String text, String trace, String source, boolean voiced) {
        // Everything he says aloud: his own topics are written by the model too (memory compression). A joke cut short is no joke.
        String decent = CompanionDecency.clean(text);
        if (!decent.equals(text)) {
            CompanionDiagnostics.event(trace, "reply_filtered", "source", source, "keptCharacters", decent.length());
            if (decent.isBlank() || "joke".equals(source) && !decent.equals(CompanionSwearing.soften(text))) return;
            text = decent;
        }
        CompanionMemoryFlow.companionSaid(source, text);
        CompanionDiagnostics.event(trace, "companion_reply", "source", source, "text", text);
        if ("activity_offer".equals(source)) CompanionAmbientClient.activityOffered(text);
        else if ("autonomous".equals(source) || "topic".equals(source) || "joke".equals(source) || "instant".equals(source))
            CompanionAmbientClient.initiativeDelivered(text);
        else CompanionAmbientClient.replyDelivered(text);
        Minecraft minecraft = Minecraft.getInstance();
        Component reply = Component.literal(companionName() + ": " + text).withStyle(ChatFormatting.AQUA);
        appendHistory(reply);
        minecraft.gui.getChat().addMessage(reply);
        if (!voiced) {
            CompanionSpeechBubble.said(text);
            return;
        }
        String spoken = "model".equals(source) ? CompanionDialogue.spokenModelReply(text) : text;
        var voice = "joke".equals(source) ? CompanionSpeech.speakJoke(spoken, trace) : CompanionSpeech.speak(spoken, trace);
        CompanionSpeechBubble.said(text, spoken, trace, voice);
        voice.exceptionally(speechError -> {
            dev.aicompanion.AICompanionMod.LOGGER.warn("Speech could not be played: {}", speechError.getMessage());
            return null;
        });
    }

    static void sortingNotice(String text, String trace) {
        OpenRouterClient.recordSpokenLine(text);
        addVoiceReply(text, trace, "sorting");
    }

    static void jokeReply(String story, String trace) {
        String text = "Внимание, анекдот. " + story;
        OpenRouterClient.recordSpokenLine(text);
        addVoiceReply(text, trace, "joke", true);
    }

    static void activityOffer(String text, boolean voiced) {
        // The local reply handler owns consent for this question.
        addVoiceReply(text, CompanionDiagnostics.newTrace(), "activity_offer", voiced);
    }

    static void declineActivity(String trace) {
        String text = "Хорошо, оставим это на другой раз.";
        OpenRouterClient.recordSpokenLine(text);
        addVoiceReply(text, trace, "activity_declined");
    }

    public static void autonomousReply(String text) {
        autonomousReply(text, CompanionDiagnostics.newTrace(), true);
    }

    /** His own line before or after a deed of his own (CompanionAutonomy): his words as the server wrote them, no model request. */
    static void autonomyLine(String text) {
        String trace = CompanionDiagnostics.newTrace();
        OpenRouterClient.recordActionResult("Сам, без просьбы (режим самостоятельности): " + text);
        addVoiceReply(text, trace, "autonomy");
    }

    public static void autonomousReply(String text, String trace, boolean voiced) {
        OpenRouterClient.recordSpokenLine(text);
        addVoiceReply(text, trace, "autonomous", voiced);
    }

    static void petReport(String text, boolean voiced) {
        OpenRouterClient.recordSpokenLine(text);
        addVoiceReply(text, CompanionDiagnostics.newTrace(), "pet_reply", voiced);
    }

    /** His ready words on an event (instant lines): no model request, but the model sees them in the dialogue. */
    static void instantLine(String text, String trace, boolean voiced) {
        OpenRouterClient.recordSpokenLine(text);
        addVoiceReply(text, trace, "instant", voiced);
    }

    /** A warning (creeper, TNT): in chat and in his voice at once; it leaves the pauses and an open question of the conversation alone. */
    static void warning(String text, String trace) {
        CompanionActivityClient.superseded();
        OpenRouterClient.recordSpokenLine(text);
        CompanionDiagnostics.event(trace, "companion_reply", "source", "warning", "text", text);
        Component reply = Component.literal(companionName() + ": " + text).withStyle(ChatFormatting.AQUA);
        appendHistory(reply);
        Minecraft.getInstance().gui.getChat().addMessage(reply);
        var voice = CompanionSpeech.speakWarning(text, trace);
        CompanionSpeechBubble.warned(text, trace, voice);
        voice.exceptionally(speechError -> {
            dev.aicompanion.AICompanionMod.LOGGER.warn("Warning could not be played: {}", speechError.getMessage());
            return null;
        });
    }

    /** A topic of his own: unlike a remark on an event, it goes to the memory journal with the player's answers to it. */
    static void ownTopic(String text, String trace, boolean voiced) {
        OpenRouterClient.recordOwnTopic(text);
        addVoiceReply(text, trace, "topic", voiced);
    }

    /** A fight is no time to chat: small talk gets a short brush-off without a model request; orders still go through. */
    private static boolean hushInFight(String text, String trace) {
        var speaker = CompanionVoiceAudio.speaker();
        if (!CompanionLocalCommands.hushed(speaker != null && speaker.fighting(), text)) return false;
        CompanionDiagnostics.event(trace, "message_route", "route", "local_fight_hush");
        OpenRouterClient.recordLocalExchange(text, CompanionLocalCommands.FIGHT_HUSH);
        addVoiceReply(CompanionLocalCommands.FIGHT_HUSH, trace, "fight_hush");
        return true;
    }

    private static boolean answerMemoryCommand(String action, String trace) {
        boolean forget = "companion memory forget".equals(action);
        if (!forget && !"companion memory show".equals(action)) return false;
        CompanionDiagnostics.event(trace, "message_route", "route", "local_memory", "command", action);
        boolean remembers = OpenRouterConfig.LONG_TERM_MEMORY.get();
        String answer;
        if (forget) {
            CompanionMemoryFlow.forget();
            answer = remembers ? "Всё, что ты мне рассказывал, я забыл. Наши общие дела и отношения остаются."
                    : "Всё, что ты мне рассказывал, я забыл. Долговременная память выключена, так что нового я не запоминаю.";
            // «Забудь всё» is everything: the markers of the map go too, and the same line says how many there were.
            forgetMarkers(answer, trace);
            return true;
        }
        if (remembers) answer = CompanionMemoryView.recall(CompanionMemoryView.current());
        else answer = "Долговременная память выключена в настройках: нового я не запоминаю и прежнее не вспоминаю.";
        addVoiceReply(answer, trace, "local_memory");
        return true;
    }

    /** «Забудь всё» takes every marker of the map too: the count comes from the server's list, not from the client's copy. */
    private static void forgetMarkers(String answer, String trace) {
        Minecraft minecraft = Minecraft.getInstance();
        var server = minecraft.getSingleplayerServer();
        var player = minecraft.player;
        if (server == null || player == null) { addVoiceReply(answer, trace, "local_memory"); return; }
        var playerId = player.getUUID();
        server.execute(() -> {
            var online = server.getPlayerList().getPlayer(playerId);
            CompanionMarkerBoard.Forgotten forgotten = online == null ? new CompanionMarkerBoard.Forgotten(0, "")
                    : CompanionMarkerBoard.forgetAll(online);
            String line = forgotten.count() == 0 ? answer : answer + " " + forgotten.message();
            minecraft.execute(() -> addVoiceReply(line, trace, "local_memory"));
        });
    }

    /**
     * «Забудь дачу», «удали метку дачу», «забудь все метки»: the player's own list, not an order to him — one honest
     * line from the server, and whatever he is doing goes on.
     */
    private static boolean answerPlaceForget(String action, String text, String trace) {
        String prefix = "companion place forget";
        if (action == null || (!action.equals(prefix) && !action.startsWith(prefix + " "))) return false;
        String said = action.length() > prefix.length() ? action.substring(prefix.length() + 1) : "";
        CompanionDiagnostics.event(trace, "message_route", "route", "local_place_forget", "name", said);
        Minecraft minecraft = Minecraft.getInstance();
        var server = minecraft.getSingleplayerServer();
        var player = minecraft.player;
        if (server == null || player == null) {
            String answer = "Список меток доступен в одиночном мире.";
            OpenRouterClient.recordLocalExchange(text, answer);
            addVoiceReply(answer, trace, "local_place_forget");
            return true;
        }
        var playerId = player.getUUID();
        server.execute(() -> {
            var online = server.getPlayerList().getPlayer(playerId);
            String answer;
            if (online == null) answer = "Тебя нет на сервере — метку забыть не удалось.";
            else if (said.isEmpty()) answer = CompanionMarkerBoard.forgetAll(online).message();
            else answer = CompanionMarkerBoard.forgetSpoken(online, said).message();
            minecraft.execute(() -> {
                OpenRouterClient.recordLocalExchange(text, answer);
                addVoiceReply(answer, trace, "local_place_forget");
            });
        });
        return true;
    }

    private static void replyWithName(String userText, String trace) {
        CompanionDiagnostics.event(trace, "message_route", "route", "local_identity");
        String answer = "Я " + companionName() + ".";
        OpenRouterClient.recordLocalExchange(userText, answer);
        addVoiceReply(answer, trace, "local_identity");
    }

    /** «Куда идёшь?»: asked of the server, which alone knows his walk; the question and the answer are kept in the model's history like the other local answers. */
    private static boolean answerWhereGoing(String action, String text, String trace) {
        String asked = "companion " + dev.aicompanion.entity.CompanionWhereGoing.ACTION;
        // «Что ты делаешь?» is the same kind of question («… now»), answered from the same facts.
        String here = asked + " " + dev.aicompanion.entity.CompanionWhereGoing.HERE;
        if (action == null || !action.equals(asked) && !action.equals(here) && !action.equals(asked + " " + dev.aicompanion.entity.CompanionWhereGoing.NOW)) return false;
        String item = action.substring(asked.length()).strip();
        var client = Minecraft.getInstance();
        var server = client.getSingleplayerServer();
        if (server == null || client.player == null || client.level == null) return false;
        CompanionDiagnostics.event(trace, "message_route", "route", "local_where_going");
        var playerId = client.player.getUUID();
        var world = client.level;
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(playerId);
            if (player == null) return;
            var result = dev.aicompanion.entity.CompanionEvents.executeAction(player, dev.aicompanion.entity.CompanionWhereGoing.ACTION, item, 1);
            client.execute(() -> {
                if (client.level != world) return;
                OpenRouterClient.recordLocalExchange(text, result.message());
                addVoiceReply(result.message(), trace, "local_where_going", !action.equals(here));
                // «Где ты?»: the coordinates are for the eyes, the voice stops before them.
                if (action.equals(here)) CompanionSpeech.speak(CompanionDialogue.speakable(result.message()), trace);
            });
        });
        return true;
    }

    /** «Продолжай»: the server says first whether anything waits for the word; if not, and he is at work, he answers and the plans in the queue stay. */
    private static boolean answerGoOn(String action, String text, String trace) {
        if (!"companion goal resume".equals(action)) return false;
        var client = Minecraft.getInstance();
        var server = client.getSingleplayerServer();
        if (server == null || client.player == null || client.level == null) return false;
        var playerId = client.player.getUUID();
        var world = client.level;
        boolean queued = CompanionActionExecutor.tasks().stream().anyMatch(CompanionTaskQueue.View::open);
        var asked = CompanionActionExecutor.goOnMark();
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(playerId);
            String answer = player == null ? null : dev.aicompanion.entity.CompanionGoOn.answer(player, queued);
            client.execute(() -> {
                if (client.level != world) return;
                asked.answered(CompanionActionExecutor.goOnMark(), trace, answer, said -> {
                    CompanionDiagnostics.event(trace, "message_route", "route", "local_go_on");
                    OpenRouterClient.recordLocalExchange(text, said);
                    addVoiceReply(said, trace, "local_go_on");
                }, () -> {
                    if (refusedAway(text, action, trace)) return;
                    OpenRouterClient.recordPlayerOrder(text);
                    runLocalCommand(action, trace);
                });
            });
        });
        return true;
    }

    /** «Что ты умеешь», «расскажи 10 умений»: his real abilities from the code's registry, answered without the model. */
    private static boolean answerAbilities(String action, String text, String trace) {
        CompanionAbilities.swordAtDragon(OpenRouterConfig.DRAGON_BLADE.get());
        CompanionAbilities.findsBuildings(OpenRouterConfig.FIND_BUILDINGS.get());
        String answer = CompanionLocalAnswers.answer(action, text, trace, OpenRouterConfig.CAVE_EXIT.get(), OpenRouterConfig.SAMPLE_ORDER.get(),
                OpenRouterConfig.BREAK_TARGET.get(), OpenRouterConfig.PLAYER_DEATH_PLACES.get(),
                OpenRouterConfig.PET_HORSE.get(), OpenRouterConfig.BOAT_CROSSING.get(), CompanionActivityClient.enabled(), OpenRouterConfig.ROOM_ENTRY.get(),
                OpenRouterConfig.BUILD_PLAYER_BLOCKS.get(), OpenRouterConfig.BUILD_SITE_CHEST.get(), OpenRouterConfig.BUILD_FOUNDATION.get(),
                OpenRouterConfig.CHOP_HELP.get(), OpenRouterConfig.BUILD_WAY.get(), OpenRouterConfig.IRON_DOORS.get(),
                OpenRouterConfig.COMPANION_CAMERA.get(), OpenRouterConfig.DANGER_SENSE.get());
        if (answer == null) return false;
        addVoiceReply(answer, trace, "local_abilities");
        return true;
    }

    /**
     * The model's own words for a guitar request. The code names the recording that really started (the server's answer, built from
     * the pick), so the model's sentence is dropped when it names a recording the folder does not hold — a «Lullaby» or a «Sunrise»
     * the model made up must not reach the chat. A sentence that names nothing, or names a real recording, is kept.
     */
    private static String modelText(CompanionReply reply) {
        if (reply.actions().stream().anyMatch(action -> "campfire_song".equals(action.type()))
                && CompanionMusicLibrary.namesUnknownRecording(reply.text())) return "";
        return reply.text();
    }

    private static void finishActions(List<PlannedAction> actions, String report, Throwable error, boolean local, String trace) {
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
        spoken = CompanionDialogue.heard(actions, spoken, local, now - bagNoteAt < 30_000);
        if (note) bagNoteAt = now;
        if (error == null && actions.stream().anyMatch(action -> "walk_heading".equals(action.type())) && !spoken.isBlank()) { courseSummary(raw, spoken, trace); return; }
        if (!spoken.isBlank()) addVoiceReply(spoken, trace, "engine_summary");
    }

    /**
     * The end of a walk he led (arrived, found, water ahead with a way round, lava, the player left behind) is said by the model
     * in his own words, like his other remarks; without an answer the plain summary is said instead.
     */
    private static void courseSummary(String report, String plain, String trace) {
        var speaker = CompanionVoiceAudio.speaker();
        String snapshot = speaker == null ? "" : GameContext.ambientSnapshot(speaker);
        OpenRouterClient.react("Чем кончился путь, которым я вёл товарища по его просьбе: " + report, snapshot, trace, true, true)
                .whenComplete((text, error) -> Minecraft.getInstance().execute(() ->
                        addVoiceReply(error == null && text != null && !text.isBlank() ? text : plain, trace, "engine_summary")));
    }

    /** When the chat last said the bag note of a stopped sorting. */
    private static long bagNoteAt;

    private static void addLine(Component line) {
        appendHistory(line);
        // The pipeline also runs for a normal-chat line with his chat closed, so the open screen alone is reset.
        if (Minecraft.getInstance().screen instanceof CompanionChatScreen chat) chat.scrollOffset = 0;
    }

    /** The answer to a typed message, also in the game chat: he was asked there, or his window is closed by now. */
    private static void replaceThinkingLine(Component replacement) {
        dropThinkingLine();
        addLine(replacement);
        Minecraft.getInstance().gui.getChat().addMessage(replacement);
    }

    /**
     * The oldest «...» belongs to this reply: requests are answered in order. Only the last line was checked before, so a
     * message typed while waiting («забудь всё», a second request) left a grey «...» for good (review of PR #19).
     */
    private static synchronized void dropThinkingLine() {
        for (var it = conversation.iterator(); it.hasNext(); ) {
            if (it.next().getString().equals("...")) { it.remove(); return; }
        }
    }

    private static synchronized void appendHistory(Component line) {
        conversation.add(line);
        while (conversation.size() > MAX_HISTORY_LINES) conversation.removeFirst();
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // This screen draws its own dim overlay and panel. Skipping Screen's default
        // background also prevents its blur pass from being drawn over the chat text.
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, this.width, this.height, 0x50000000);
        int panelWidth = Math.min(420, this.width - 32);
        int left = (this.width - panelWidth) / 2;
        int top = 62;
        int bottom = this.height - 52;
        graphics.fill(left - 8, top - 14, left + panelWidth + 8, bottom + 4, 0xEE10131A);
        graphics.drawCenteredString(font, title, this.width / 2, 14, 0xFFFFFF);

        int y = bottom - 8;
        List<FormattedCharSequence> wrappedLines = new ArrayList<>();
        for (Component line : conversation) {
            wrappedLines.addAll(font.split(line, panelWidth));
        }
        int visibleRows = Math.max(1, (bottom - top - 8) / font.lineHeight);
        int end = Math.max(0, wrappedLines.size() - scrollOffset);
        int start = Math.max(0, end - visibleRows);
        for (int i = end - 1; i >= start; i--) {
            y -= font.lineHeight;
            graphics.drawString(font, wrappedLines.get(i), left, y, 0xFFFFFF);
        }

        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int wrappedRows = conversation.stream().mapToInt(line -> font.split(line, Math.min(420, width - 32)).size()).sum();
        int visibleRows = Math.max(1, (height - 122) / font.lineHeight);
        int maximum = Math.max(0, wrappedRows - visibleRows);
        scrollOffset = Math.max(0, Math.min(maximum, scrollOffset + (int) Math.signum(scrollY) * 3));
        return true;
    }

    /** A clicked button takes the focus after its press; the next letters are for the field, as in the normal chat. */
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        boolean taken = super.mouseClicked(mouseX, mouseY, button);
        setFocused(input);
        return taken;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            sendMessage();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        if (input != null && input.isFocused() && (keyCode == GLFW.GLFW_KEY_UP || keyCode == GLFW.GLFW_KEY_DOWN)) {
            String current = input.getValue();
            String recalled = INPUT_HISTORY.navigate(current, keyCode == GLFW.GLFW_KEY_UP ? -1 : 1,
                    OpenRouterConfig.CHAT_INPUT_HISTORY.get());
            if (recalled != null) {
                if (!recalled.equals(current)) input.setValue(recalled);
                return true;
            }
        }
        if (input != null && input.keyPressed(keyCode, scanCode, modifiers)) return true;
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        return input != null && input.charTyped(codePoint, modifiers) || super.charTyped(codePoint, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
