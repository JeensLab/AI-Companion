package dev.aicompanion.client;

import dev.aicompanion.CompanionDiagnostics;
import dev.aicompanion.CompanionIdentity;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.entity.CompanionMarkerBoard;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static dev.aicompanion.client.CompanionChatScreen.addVoiceReply;
import static dev.aicompanion.client.CompanionChatScreen.companionAction;
import static dev.aicompanion.client.CompanionChatScreen.companionName;
import static dev.aicompanion.client.CompanionChatScreen.pickupByMeaning;
import static dev.aicompanion.client.CompanionChatScreen.refusedAway;
import static dev.aicompanion.client.CompanionChatScreen.runLocalCommand;
import static dev.aicompanion.client.CompanionChatScreen.trySampleOrder;

/** The same local replies and orders apply to chat and to a recognised phrase. */
final class CompanionMessageHandler {
    private CompanionMessageHandler() {}

    /**
     * The caller knows which craft question and target were current when the player spoke or typed.
     * Only an unhandled message goes to the model.
     */
    static boolean handle(String text, String trace, String again, long recording, BooleanSupplier craftReply, Supplier<ItemStack> sample,
                          Consumer<String> localOrder) {
        return CompanionMessageRouter.handle(text, trace, again, recording, new CompanionMessageRouter.Port() {
            @Override public boolean stockAnswer(String said) { return CompanionWholeStockQuestion.heard(said, companionName()); }
            @Override public boolean craftReply() { return craftReply.getAsBoolean(); }
            @Override public ItemStack sample() { return sample.get(); }
            @Override public boolean activityAnswer(String said, String at) { return CompanionActivityClient.answer(said, at); }
            @Override public boolean sampleOrder(String said, String at, ItemStack stack) { return trySampleOrder(said, at, stack); }
            @Override public String action(String said, String word) { return companionAction(said, word); }
            @Override public void playerSaid(String said, String order) { CompanionMemoryFlow.playerSaid(said, order); }
            @Override public boolean clarifyResources(String said, String at) { return CompanionMessageHandler.clarifyResources(said, at); }
            @Override public boolean nameQuestion(String said) { return CompanionIdentity.isNameQuestion(said); }
            @Override public void replyWithName(String said, String at) { CompanionMessageHandler.replyWithName(said, at); }
            @Override public boolean answerDream(String order, String said, String at) { return CompanionMessageHandler.answerDream(order, said, at); }
            @Override public boolean answerWorldClock(String order, String said, String at) { return CompanionMessageHandler.answerWorldClock(order, said, at); }
            @Override public boolean answerMemory(String order, String at) { return CompanionMessageHandler.answerMemoryCommand(order, at); }
            @Override public boolean answerAbilities(String order, String said, String at) { return CompanionMessageHandler.answerAbilities(order, said, at); }
            @Override public boolean answerFact(String order, String said, String at) { return CompanionMessageHandler.answerFact(order, said, at); }
            @Override public boolean whereGoing(String order, String said, String at) { return CompanionWhereGoingClient.answer(order, said, at); }
            @Override public boolean goOn(String order, String said, String at, long rec) { return CompanionMessageHandler.answerGoOn(order, said, at, rec); }
            @Override public boolean clarifyPlace(String order, String said, String at) { return CompanionMessageHandler.clarifyPlace(order, said, at); }
            @Override public boolean placeForget(String order, String said, String at) { return CompanionMessageHandler.answerPlaceForget(order, said, at); }
            @Override public boolean connected() { return Minecraft.getInstance().getConnection() != null; }
            @Override public boolean ghostOffer(String order) { return CompanionGhostPlacement.offer(order); }
            @Override public boolean refusedAway(String said, String order, String at, long rec) { return CompanionChatScreen.refusedAway(said, order, at, rec); }
            @Override public void localOrder(String order) { localOrder.accept(order); }
            @Override public boolean pickupByMeaning(String said, String at) { return CompanionChatScreen.pickupByMeaning(said, at); }
            @Override public boolean hushInFight(String said, String at) { return CompanionMessageHandler.hushInFight(said, at); }
        });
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

    /** «Сколько до рассвета?»: read on the server from the player's world; the queue and whatever he does are not touched. */
    private static boolean answerWorldClock(String action, String text, String trace) {
        String asked = "companion " + dev.aicompanion.entity.CompanionWorldClock.ACTION + " ";
        if (action == null || !action.startsWith(asked)) return false;
        var client = Minecraft.getInstance();
        var server = client.getSingleplayerServer();
        if (server == null || client.player == null || client.level == null) return false;
        var topic = dev.aicompanion.entity.CompanionWorldClock.Topic.valueOf(action.substring(asked.length()).toUpperCase(java.util.Locale.ROOT));
        CompanionDiagnostics.event(trace, "message_route", "route", "local_world_clock");
        var playerId = client.player.getUUID();
        var world = client.level;
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(playerId);
            if (player == null) return;
            String answer = dev.aicompanion.entity.CompanionWorldClock.answer(player, topic);
            client.execute(() -> {
                if (client.level != world) return;
                OpenRouterClient.recordLocalExchange(text, answer);
                addVoiceReply(answer, trace, "local_world_clock");
            });
        });
        return true;
    }

    private static boolean answerDream(String action, String text, String trace) {
        if (!CompanionDreamRoute.handles(action)) return false;
        var client = Minecraft.getInstance();
        var server = client.getSingleplayerServer();
        var player = client.player;
        if (!CompanionDreamRoute.available(server, player)) return false;
        boolean enabled = OpenRouterConfig.DREAMS.get();
        var id = player.getUUID();
        server.execute(() -> {
            var online = server.getPlayerList().getPlayer(id);
            if (online == null) return;
            String line = CompanionDreamRoute.answer(online, action, enabled);
            client.execute(() -> {
                if (!CompanionDreamRoute.current(player, client.player, server, client.getSingleplayerServer())) return;
                CompanionDreamRoute.deliver(text, line, trace, new CompanionDreamRoute.ReplySink() {
                    @Override public void recordExchange(String said, String answer) { OpenRouterClient.recordLocalExchange(said, answer); }
                    @Override public void reply(String answer, String at, String kind) { addVoiceReply(answer, at, kind); }
                });
            });
        });
        return true;
    }

    private static boolean clarifyResources(String text, String trace) {
        if (!CompanionWorkCommands.asksToCollectWithoutItem(text, companionName())) return false;
        String answer = "Что добыть и сколько — дерево, землю или камень?";
        CompanionDiagnostics.event(trace, "message_route", "route", "local_clarification", "reason", "unspecified_resource");
        OpenRouterClient.recordLocalExchange(text, answer); addVoiceReply(answer, trace, "clarification"); return true;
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

    /** «Продолжай»: the server says first whether anything waits for the word; if not, and he is at work, he answers and the plans in the queue stay. */
    private static boolean answerGoOn(String action, String text, String trace, long recording) {
        // «Дальше к дракону» names its goal, yet said to him at it, it is answered as the bare word is.
        boolean onward = "companion goal resume long".equals(action) && CompanionLocalCommands.onwardToDragon(text, companionName());
        if (!onward && !"companion goal resume".equals(action)) return false;
        var client = Minecraft.getInstance();
        var server = client.getSingleplayerServer();
        if (server == null || client.player == null || client.level == null) return false;
        var playerId = client.player.getUUID();
        var world = client.level;
        boolean queued = CompanionActionExecutor.tasks().stream().anyMatch(CompanionTaskQueue.View::open);
        var asked = CompanionActionExecutor.goOnMark();
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(playerId);
            String answer = player == null ? null : onward ? dev.aicompanion.entity.CompanionGoOn.onward(player, queued)
                    : dev.aicompanion.entity.CompanionGoOn.answer(player, queued);
            client.execute(() -> {
                if (client.level != world) return;
                asked.answered(CompanionActionExecutor.goOnMark(), trace, answer, said -> {
                    CompanionDiagnostics.event(trace, "message_route", "route", "local_go_on");
                    OpenRouterClient.recordLocalExchange(text, said);
                    addVoiceReply(said, trace, "local_go_on");
                }, () -> {
                    if (refusedAway(text, action, trace, recording)) return;
                    OpenRouterClient.recordPlayerOrder(text);
                    runLocalCommand(action, trace);
                });
            });
        });
        return true;
    }

    /** «Расскажи факт»: his answer from the knowledge base, kept in the model's history like the other local answers. */
    private static boolean answerFact(String action, String text, String trace) {
        if (!CompanionFactCommands.COMMAND.equals(action)) return false;
        var speaker = CompanionVoiceAudio.speaker();
        String fact = CompanionFactCommands.reply(Minecraft.getInstance().player, text, speaker != null && speaker.fighting());
        CompanionDiagnostics.event(trace, "message_route", "route", "local_fact");
        OpenRouterClient.recordLocalExchange(text, fact);
        addVoiceReply(fact, trace, "fact");
        return true;
    }

    /** «Что ты умеешь», «расскажи 10 умений»: his real abilities from the code's registry, answered without the model. */
    private static boolean answerAbilities(String action, String text, String trace) {
        CompanionAbilities.leadsToBuildings(OpenRouterConfig.LEAD_TO_BUILDINGS.get());
        CompanionAbilities.swordAtDragon(OpenRouterConfig.DRAGON_BLADE.get());
        CompanionAbilities.crystals(OpenRouterConfig.CRYSTAL_CAGES.get(), OpenRouterConfig.CRYSTAL_BY_HAND.get());
        CompanionAbilities.dreams(OpenRouterConfig.DREAMS.get());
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
}
