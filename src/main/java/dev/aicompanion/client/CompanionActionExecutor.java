package dev.aicompanion.client;

import dev.aicompanion.CompanionDiagnostics;
import dev.aicompanion.entity.CompanionActivityOffers.Offer;
import dev.aicompanion.entity.CompanionAskedPoint;
import dev.aicompanion.entity.CompanionBuildPlacement.Site;
import net.minecraft.client.Minecraft;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Observable request queue; the server owns physical actions and results. */
public final class CompanionActionExecutor {
    private static final CompanionParkLink link = new CompanionParkLink();
    private static final CompanionPlanGenerations planGeneration = new CompanionPlanGenerations();
    private CompanionActionExecutor() { }
    public static long currentPlanGeneration() { return planGeneration.get(); }
    /** See {@link CompanionPlanGenerations}: {@code asked} is the generation the message for the model was sent in. */
    static boolean stands(long sent) { return planGeneration.stands(sent); }
    static String dropped(long sent, boolean promised, String text) { return planGeneration.dropped(sent, promised, text); }
    /** The moment a message to the model is sent at (CompanionPlanGenerations). */
    static long messageSent() { return planGeneration.sent(); }
    static long beginRecording() { return planGeneration.beginRecording(); }
    static boolean acceptsRecording(long recording) { return planGeneration.acceptsRecording(recording); }
    public static List<CompanionTaskQueue.View> tasks() { return link.tasks(); }
    /** The model's plan was refused: the companion holds back new deeds of his own, and {@code say} names one already running. */
    static void planRefused(java.util.function.Consumer<String> say) {
        var client = Minecraft.getInstance();
        var server = client.getSingleplayerServer();
        if (server == null || client.player == null) return;
        var playerId = client.player.getUUID();
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(playerId);
            var companion = player == null ? null : dev.aicompanion.entity.CompanionEvents.getOwnedCompanion(player);
            String own = companion == null ? "" : companion.autonomy().planRefused();
            if (!own.isEmpty()) client.execute(() -> { if (client.getSingleplayerServer() == server) say.accept(own); });
        });
    }
    static CompanionGoOnMark goOnMark() { return CompanionGoOnMark.of(planGeneration.get(), link.newest()); }
    static boolean hasPendingRequests() { return link.busy(); }
    public static boolean cancelTask(long id) {
        var task = tasks().stream().filter(t -> t.id() == id).findFirst().orElse(null);
        if (!link.cancel(id)) return false;
        CompanionGoOnMark.heard();
        if (task != null) for (var step : task.steps()) {
            if (!"build_house".equals(step.type())) continue;
            var site = Site.parse(step.item());
            if (site != null) CompanionBuildSites.remove(site);
        }
        return true;
    }
    /** «Прервать дело»: a placed house is only paused, as by its board; the site is given up by «Отменить» alone. */
    static void interruptTask(CompanionTaskQueue.View task) {
        if (task.site() == null) { cancelTask(task.id()); return; }
        CompanionGoOnMark.heard();
        CompanionBuildSites.pause(task.site());
    }
    /** A placed build has its own one-step request. A chat order without coordinates is stopped by the server. */
    static void stopBuild(Site site, boolean cancel) {
        for (var task : tasks()) {
            if (!task.open() || !site.equals(task.site())) continue;
            if (cancel) link.cancel(task.id());
            else link.pauseBuild(task.id());
            return;
        }
    }
    public static boolean setPriority(long id, int priority) { return link.priority(id, priority); }

    public static CompletableFuture<String> execute(List<PlannedAction> actions, long generation) {
        return execute(actions, generation, CompanionDiagnostics.newTrace());
    }
    public static CompletableFuture<String> execute(List<PlannedAction> actions, long generation, String trace) {
        return execute(actions, 1, generation, trace);
    }
    /** {@code repeat} copies of a walking route are queued as written steps, so cancel, progress and reporting stay as they are. */
    public static CompletableFuture<String> execute(List<PlannedAction> actions, int repeat, long generation, String trace) {
        return execute(actions, repeat, generation, trace, askedNow());
    }

    /**
     * Where the player stands and in which dimension, read on the client thread: the point his request is made at. A model plan takes it when the
     * message is sent, not when the reply comes (a minute later); an order that waits in the queue is still done there. Null with no world.
     */
    public static CompanionAskedPoint askedNow() {
        Minecraft client = Minecraft.getInstance();
        return client.player == null || client.level == null ? null : CompanionAskedPoint.of(client.level.dimension(), client.player.position(), client.level.getGameTime());
    }

    /** {@code asked}: see {@link #askedNow()}. */
    public static CompletableFuture<String> execute(List<PlannedAction> actions, int repeat, long generation, String trace, CompanionAskedPoint asked) {
        return execute(actions, repeat, generation, trace, asked, null);
    }

    private static synchronized CompletableFuture<String> execute(List<PlannedAction> actions, int repeat, long generation, String trace, CompanionAskedPoint asked,
                                                                  CompanionAcknowledgement words) {
        actions = CompanionPlanCodec.repeated(actions, repeat);
        if (actions.isEmpty()) return CompletableFuture.completedFuture("");
        Minecraft client = Minecraft.getInstance();
        var server = client.getSingleplayerServer();
        var playerId = client.player == null ? null : client.player.getUUID();
        CompanionDiagnostics.event(trace, "plan_queued", "generation", generation, "repeat", repeat, "actions", actions);
        link.bind(server, playerId);
        List<PlannedAction> planned = actions;
        // A request for the guitar reads the folder afresh on this client first: a recording put there since the last resource
        // reload must be known to the sound engine before the tune starts, so the switch is heard without pressing F3+T.
        CompletableFuture<Void> ready = planned.stream().anyMatch(action -> "campfire_song".equals(action.type()))
                ? CompanionMusicPack.refreshForRequest() : CompletableFuture.completedFuture(null);
        // The report is what the player hears: a step this plan had refused with his line (CompanionServerPlanPort) can be answered with a «да» from now (CompanionDangerAnswer).
        return CompanionDangerAnswer.whenHeard(trace, ready.thenCompose(unused -> submitWhenCurrent(planned, generation, trace, asked, words)));
    }

    /** Queues the plan unless it was invalidated meanwhile or the same plan is already queued. */
    private static CompletableFuture<String> submitWhenCurrent(List<PlannedAction> actions, long generation, String trace, CompanionAskedPoint asked,
                                                               CompanionAcknowledgement words) {
        if (generation != planGeneration.get()) return CompletableFuture.completedFuture("План отменён игроком.");
        if (link.contains(actions, asked)) {
            CompanionDiagnostics.event(trace, "duplicate_plan_rejected", "actions", actions, "generation", generation);
            return CompletableFuture.completedFuture("Такое поручение уже выполняется или стоит в очереди. Повторно не запускаю.");
        }
        return link.submit(actions, trace, () -> generation != planGeneration.get(), asked, notice -> Minecraft.getInstance().execute(() -> {
            if (generation == planGeneration.get()) CompanionChatScreen.sortingNotice(notice, trace);
        }), words);
    }
    public static CompletableFuture<String> execute(List<PlannedAction> actions) { return execute(actions, currentPlanGeneration()); }
    /** The plan of the model's answer: those of the messages already sent by then go behind it. A meal or a drink goes beside the queue, so nothing waits for it. */
    static CompletableFuture<String> executeByModel(List<PlannedAction> actions, int repeat, long generation, String trace, CompanionAskedPoint asked) {
        return executeByModel(actions, repeat, generation, trace, asked, null);
    }

    static CompletableFuture<String> executeByModel(List<PlannedAction> actions, int repeat, long generation, String trace, CompanionAskedPoint asked,
                                                    CompanionAcknowledgement words) {
        var plan = execute(actions, repeat, generation, trace, asked, words);
        if (!actions.stream().allMatch(action -> "eat_food".equals(action.type()) || "drink_potion".equals(action.type()))) planGeneration.taken(plan);
        return plan;
    }

    static synchronized CompanionTaskQueue.Task executeFoundation(CompanionFoundationOrder order) {
        var client = Minecraft.getInstance();
        var server = client.getSingleplayerServer();
        if (server == null || client.player == null) return null;
        var plan = List.of(order.step());
        if (link.contains(plan)) return null;
        long generation = currentPlanGeneration();
        link.bind(server, client.player.getUUID());
        return link.enqueue(plan, CompanionDiagnostics.newTrace(), () -> generation != planGeneration.get());
    }

    static synchronized CompletableFuture<String> executeActivity(Offer offer, long generation, String trace) {
        if (generation != planGeneration.get() || link.busy())
            return CompletableFuture.completedFuture("План остановлен: уже есть другое поручение.");
        var client = Minecraft.getInstance();
        link.bind(client.getSingleplayerServer(), client.player == null ? null : client.player.getUUID());
        return link.submitActivity(offer, trace, () -> generation != planGeneration.get());
    }
    /**
     * The order said in one breath after a «стоп» or a «стой» goes on when the stop is carried out: at once, an order that replaces the plans would drop the stop
     * before it reached the server. Not after a newer order or in another world.
     */
    static void afterStop(Runnable next) {
        long generation = planGeneration.get();
        var client = Minecraft.getInstance();
        // Queued once more on the client: his answer to the stop comes from the same completion and is said first.
        link.stopped().whenComplete((report, error) -> client.execute(() -> client.tell(() -> { if (generation == planGeneration.get()) next.run(); })));
    }
    /** Drops the plans for an order, unless he would refuse it from where he is: then the refusal, and nothing is touched. */
    static String interrupt(List<PlannedAction> actions, String trace, String reason, long recording) {
        return link.interrupt(actions, () -> planGeneration.byPlayer(() -> cancelPendingPlans(trace, reason, recording)));
    }
    /** The same for the model's plan: the messages sent after the one it answers stay to be answered, and the plans of those go behind it. */
    static String interruptByModel(List<PlannedAction> actions, long sent, String trace) {
        return link.interrupt(actions, () -> planGeneration.byModel(sent, actions, reason -> cancelPendingPlans(trace, reason)));
    }

    static boolean lineWaits() { return link.moreThanAWalk(); }

    public static void cancelPendingPlans() { cancelPendingPlans("", "world_or_command_change"); }
    public static void cancelPendingPlans(String trace, String reason) { cancelPendingPlans(trace, reason, 0); }
    private static synchronized void cancelPendingPlans(String trace, String reason, long recording) {
        boolean call = reason.equals(CompanionPlanGenerations.URGENT_CALL), urgent = call || reason.equals(CompanionLocalCommands.URGENT_ORDER);
        if (urgent) link.markUrgent(call);
        planGeneration.incrementAndGet(recording);
        CompanionDangerAnswer.orderCancelled(link.busy(), reason);
        CompanionWholeStockQuestion.forget(); // «стоп», another world: what was asked about is cancelled too
        link.cancelAll(reason.equals("world_changed"), reason.equals(CompanionLocalCommands.PLAYER_CANCEL), urgent);
        CompanionDiagnostics.event(trace, "plans_invalidated", "generation", planGeneration.get(), "reason", reason);
    }
}
