package dev.aicompanion.client;

import dev.aicompanion.CompanionFailures;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionDiagnostics;
import dev.aicompanion.client.CompanionParkHold.Parked;
import dev.aicompanion.entity.CompanionActivityOffers.Offer;
import dev.aicompanion.entity.CompanionAskedPoint;
import dev.aicompanion.entity.CompanionAway;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionFurnaceBatches.Summary;
import dev.aicompanion.entity.CompanionGoOn;
import dev.aicompanion.entity.CompanionPet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * Joins the request queue to the companion's furnace batches on the server. The queue lives on whichever thread asks, so
 * everything it needs from the world (the hold rule, the note of a released batch) comes from a snapshot that only the server
 * thread writes; what it does to the world (release, orphan) is handed to the server thread. No client classes: GameTests use
 * this link exactly as the game does.
 */
public final class CompanionParkLink implements CompanionTaskQueue.BatchOwner {
    private record Binding(MinecraftServer server, UUID playerId) { }
    /** How long a companion who is not in the world keeps his batches held and his collection waiting: five minutes of server ticks. */
    public static final int MISSING_COMPANION_TICKS = 20 * 60 * 5;
    /** Said for the moment: alone in line, such an order gives way to the newer one and is not kept for «продолжай» («дай кирку» said again after a «стой» would give two). */
    private static final Set<String> GOAL_ORDERS = Set.of("pursue_goal", "goal_cancel", "goal_defer", "goal_resume");
    private static final Set<String> FOR_NOW = Set.of("come", "enter_room", "wait", "follow", "protect", "stop_protect", "stop", "goal_resume", "give_items");

    private final CompanionTaskQueue queue;
    private final PortFactory ports;
    private volatile Binding binding = new Binding(null, null);
    /** Queued requests he has already said to wait with. */
    private final Set<Long> toldWaiting = new HashSet<>();
    private volatile List<Parked> parked = List.of();
    /** Where the leftovers of each batch are, as of the last publish; kept past the batch itself, for the release of a collection that was cancelled. */
    private final Map<Long, String> notes = new ConcurrentHashMap<>();
    /** Server tick at which the companion was first missing in a row; -1 while he is there. Server thread only. */
    private long missingSince = -1;
    /** Crafted item to the items its recipes consume, from the recipe data; null until the first parked batch needs it. */
    private volatile Map<String, Set<String>> recipes;
    /** How long a «стой» that did not cancel the request keeps its collection waiting. */
    private volatile int haltedCapTicks = MISSING_COMPANION_TICKS;

    /** The request a second port is made for; the default factory builds the server port of the game. */
    public record PortRequest(MinecraftServer server, UUID playerId, String trace, BooleanSupplier cancelled,
                              BiConsumer<List<PlannedAction>, Integer> progress, CompanionTaskQueue.Task task,
                              CompanionParkLink link, Offer offer) { }

    @FunctionalInterface
    public interface PortFactory {
        CompanionServerPlanPort create(PortRequest request);
    }

    private static final BiConsumer<List<PlannedAction>, Integer> NO_PROGRESS = (plan, index) -> { };
    private static final PortFactory SERVER_PORTS = request -> new CompanionServerPlanPort(request.server(), request.playerId(),
            request.trace(), request.cancelled(), request.progress(), request.task(), request.link(), request.offer());

    public CompanionParkLink() {
        queue = new CompanionTaskQueue(this::held, this);
        ports = SERVER_PORTS;
    }

    /** The queue and the port factory belong to the caller; the queue's hooks and the world stay with this link. */
    public CompanionParkLink(CompanionTaskQueue queue, PortFactory ports) {
        this.queue = queue;
        this.ports = ports;
    }

    private CompanionServerPlanPort port(MinecraftServer server, UUID playerId, String trace, BooleanSupplier cancelled,
                                         BiConsumer<List<PlannedAction>, Integer> progress, CompanionTaskQueue.Task task, Offer offer) {
        return ports.create(new PortRequest(server, playerId, trace, cancelled, progress, task, this, offer));
    }

    /** A hand-over asked for alone, and whether he has promised it aloud. */
    private record Promise(CompanionTaskQueue.Task task, PlannedAction give, AtomicBoolean said) { }
    private final List<Promise> promises = new ArrayList<>();
    /** The promised hand-overs a call has just dropped: the call's own submit says so, on its generation. */
    private String dropped = "";

    int haltedCapTicks() { return haltedCapTicks; }
    /** For GameTests: the cap of a halt on a collection, much shorter than the game's. */
    public void setHaltedCapTicks(int ticks) { haltedCapTicks = ticks; }

    private record Late(int dueTick, Consumer<CompanionEntity> action) { }
    private final java.util.Queue<Late> late = new ConcurrentLinkedQueue<>();
    private volatile int settleDelayTicks;
    /** For GameTests: the queue's release, orphan and collected calls reach the companion this many server ticks late, as when a cancel and the end of its task are far apart. */
    public void setSettleDelayTicks(int ticks) { settleDelayTicks = ticks; }

    /** Where the requests run; called with every new request. Either part may be null when no world is open. */
    public void bind(MinecraftServer server, UUID playerId) {
        MinecraftServer previous = binding.server();
        binding = new Binding(server, playerId);
        if (previous != null && previous != server) ParkLinkRegistry.of(previous).unregister(this);
        if (server != null) ParkLinkRegistry.of(server).register(this);
    }

    /** Where he is as of the last server tick; read by the thread that asks. */
    private volatile CompanionAway.Reach reach = CompanionAway.Reach.NEAR;

    /**
     * The one gate before an order drops what he is busy with, for the player's phrases and the model's plans alike: an order he will
     * refuse for being in another dimension drops nothing, and the refusal is returned to be said. Else {@code cancel} runs and null.
     */
    public String interrupt(List<PlannedAction> actions, Runnable cancel) {
        String refusal = actions.isEmpty() ? null : CompanionAway.refusalFor(reach, actions.getFirst().type());
        if (refusal != null) return refusal;
        // «Стоп», «отмена» and other orders drop a hand-over as asked; «иди ко мне» alone does not mean to, so he says it.
        boolean call = !actions.isEmpty() && actions.stream().allMatch(action -> "come".equals(action.type()));
        var open = promises.stream().filter(one -> call && one.said().get() && !one.task().cancelled() && !one.task().completion().isDone()).toList();
        cancel.run();
        // One kept whole is put aside for «продолжай», and «Отложил…» says so.
        dropped = open.stream().filter(one -> !one.task().keptWhole()).map(one -> CompanionDialogue.describe(one.give())).collect(Collectors.joining(" и "));
        return null;
    }

    /** Every server tick: a portal must not leave the gate deciding by the world of a second ago. */
    void watch(MinecraftServer current) {
        Binding bound = binding;
        if (bound.server() != current) return;
        var player = current.getPlayerList().getPlayer(bound.playerId());
        reach = player == null ? CompanionAway.Reach.NEAR : CompanionAway.reach(player);
    }

    /**
     * Whether a change of the client's level is a way out of the world, which drops every plan: no level left, or another integrated
     * server. A portal and a respawn in another dimension make a new level on the same one (none for a guest, who leaves through no level).
     */
    public static boolean leavesWorld(Object serverBefore, Object server, boolean hasLevel) {
        return !hasLevel || serverBefore != server;
    }

    public boolean contains(List<PlannedAction> actions) { return queue.contains(CompanionServerPlanPort.unplaced(actions)); }
    /** A sorting or a place named at another spot than the queued one is not a repeat of it. */
    public boolean contains(List<PlannedAction> actions, CompanionAskedPoint asked) {
        boolean sorts = asked != null && actions.stream().anyMatch(action -> "sort_chests".equals(action.type()) || CompanionServerPlanPort.HERE.contains(action.type()));
        return queue.contains(CompanionServerPlanPort.unplaced(actions), task -> !sorts || task.asked() == null || !asked.elsewhere(task.asked()));
    }
    boolean busy() { return queue.busy(); }
    public List<CompanionTaskQueue.View> tasks() { return queue.snapshot(); }
    public long newest() { return queue.newest(); }
    /** See {@link CompanionTaskQueue#moreThanAWalk}. */
    public boolean moreThanAWalk() { return queue.moreThanAWalk(); }
    public CompletableFuture<String> stopped() { return queue.stopped(); }
    public boolean cancel(long id) { return queue.cancel(id); }
    public void pauseBuild(long id) { queue.pauseBuild(id); }
    public boolean priority(long id, int priority) { return queue.priority(id, priority); }
    public void cancelAll(boolean clearHistory) { queue.cancelAll(clearHistory, false); }
    /** {@code byPlayer}: the player's cancel, which releases the smelts the tasks held; otherwise they are orphaned. */
    public void cancelAll(boolean clearHistory, boolean byPlayer) { queue.cancelAll(clearHistory, byPlayer); }
    /**
     * {@code urgent}: the order that follows cannot wait, so the dig that is running is put aside for later, not ended, and the orders in line
     * behind it wait for «продолжай» on the companion, as the rest of a cut plan does. A sorting and a named place keep the spot they were
     * asked at.
     */
    public void cancelAll(boolean clearHistory, boolean byPlayer, boolean urgent) {
        var line = queue.cancelAll(clearHistory, byPlayer, urgent);
        if (!urgent) return;
        List<PlannedAction> orders = line.stream().filter(steps -> steps.size() != 1 || !FOR_NOW.contains(steps.getFirst().type())).flatMap(List::stream).toList();
        if (!orders.isEmpty()) onServer(companion -> CompanionGoOn.keepLine(companion, orders));
    }
    /** Before the plans go stale for an urgent order: the running plan reads urgent and its token is taken on the server. */
    public void markUrgent() { markUrgent(false); }
    /** {@code whole}: a plan of one step waits for «продолжай» too; a dig puts itself aside. */
    public void markUrgent(boolean whole) { queue.markUrgent(whole); }

    /** Takes the plan into the queue; the future completes with the report. {@code stale} says the plan was invalidated from outside. */
    public CompletableFuture<String> submit(List<PlannedAction> actions, String trace, BooleanSupplier stale) {
        return submit(actions, trace, stale, (CompanionAskedPoint) null);
    }

    /** {@code asked}: where the player stood when he asked (taken by the caller on the client thread), for the orders done around him. */
    public CompletableFuture<String> submit(List<PlannedAction> actions, String trace, BooleanSupplier stale, CompanionAskedPoint asked) {
        return submit(actions, trace, stale, asked, ignored -> {});
    }

    public CompletableFuture<String> submit(List<PlannedAction> actions, String trace, BooleanSupplier stale, CompanionAskedPoint asked,
                                            Consumer<String> sortingNotice) {
        return submit(actions, trace, stale, asked, sortingNotice, null);
    }

    /** {@code words}: the acknowledgement of a model plan, said when the server takes it; null for an order that has none. */
    public CompletableFuture<String> submit(List<PlannedAction> actions, String trace, BooleanSupplier stale, CompanionAskedPoint asked,
                                            Consumer<String> sortingNotice, CompanionAcknowledgement words) {
        // A meal is a side act: answered beside whatever runs, never queued behind it and never replacing it (like auto-eating).
        if (!actions.isEmpty() && actions.stream().allMatch(action -> "drink_potion".equals(action.type()))) return meal(actions, trace, stale);
        if (!actions.isEmpty() && actions.stream().allMatch(action -> "eat_food".equals(action.type()))) return meal(actions, trace, stale);
        // Naming the home or a place is a word, not an order: saved at once, while the player still stands there, whatever runs.
        if (!actions.isEmpty() && actions.stream().allMatch(action -> CompanionServerPlanPort.HERE.contains(action.type())) && binding.server() != null && binding.playerId() != null)
            return CompanionPlanRunner.run(CompanionServerPlanPort.askedAt(actions, asked), port(binding.server(), binding.playerId(), trace, stale, NO_PROGRESS, null, null))
                    .thenApply(CompanionPlanRunner.Outcome::report);
        // Throwing a thing out is done at once, beside whatever runs, like a meal (#271).
        if (!actions.isEmpty() && actions.stream().allMatch(action -> "drop_items".equals(action.type())) && binding.server() != null && binding.playerId() != null)
            return CompanionPlanRunner.run(actions, port(binding.server(), binding.playerId(), trace, stale, NO_PROGRESS, null, null)).thenApply(CompanionPlanRunner.Outcome::report);
        // «Как там цель?» is a question, not an order: answered at once, not behind the very work it is asked during.
        // While an order about the goal is still in line, the question stands behind it: the saved goal does not know of it yet.
        if (!actions.isEmpty() && actions.stream().allMatch(action -> "goal_status".equals(action.type())) && binding.server() != null && binding.playerId() != null
                && queue.snapshot().stream().noneMatch(view -> view.open() && view.steps().stream().anyMatch(step -> GOAL_ORDERS.contains(step.type()))))
            return CompanionPlanRunner.run(actions, port(binding.server(), binding.playerId(), trace, stale, NO_PROGRESS, null, null)).thenApply(CompanionPlanRunner.Outcome::report);
        // Asked for a thing while at something else: it comes after, and he says so at once — once, whether the wait is in this queue
        // or at the companion, whose own work (a dig taken up by «продолжай») the queue does not hold.
        var said = new AtomicBoolean();
        Runnable handOverWaits = () -> {
            if (said.compareAndSet(false, true)) sortingNotice.accept("Закончу дело — посмотрю, смогу ли отдать. Нужно сразу — скажи «стой» и повтори.");
        };
        if (words != null) words.notices(sortingNotice);
        var task = enqueue(actions, trace, stale, null, asked, handOverWaits, words);
        if (actions.size() == 1 && "give_items".equals(actions.getFirst().type())) {
            promises.removeIf(one -> one.task().completion().isDone());
            promises.add(new Promise(task, actions.getFirst(), said));
        }
        if (!dropped.isEmpty() && "come".equals(actions.getFirst().type())) {
            sortingNotice.accept("Иду. Не успел " + dropped + " — попроси ещё раз.");
            dropped = "";
        }
        if (!actions.isEmpty() && "sort_chests".equals(actions.getFirst().type())) {
            var status = task.status();
            if (status == CompanionTaskQueue.Status.QUEUED) sortingNotice.accept("Сортировка в очереди. Сначала закончу текущее дело.");
            if (status == CompanionTaskQueue.Status.RUNNING) sortingNotice.accept("Проверю сундуки.");
        }
        if (!actions.isEmpty() && "give_items".equals(actions.getFirst().type()) && task.status() == CompanionTaskQueue.Status.QUEUED)
            handOverWaits.run();
        // A plan or a long goal in line says so at once: it is met with silence until its turn otherwise. Not behind a task only being cancelled.
        String first = actions.isEmpty() ? "" : actions.getFirst().type();
        if (("pursue_goal".equals(first) || words != null && !"sort_chests".equals(first) && !"give_items".equals(first))
                && task.status() == CompanionTaskQueue.Status.QUEUED
                && queue.snapshot().stream().anyMatch(view -> view.status() == CompanionTaskQueue.Status.RUNNING || view.status() == CompanionTaskQueue.Status.WAITING)) {
            if (words != null) words.queued();
            else sortingNotice.accept(CompanionAcknowledgement.LATER);
        }
        return task.completion();
    }

    public CompletableFuture<String> submitActivity(Offer offer, String trace, BooleanSupplier stale) {
        return enqueue(offer.steps(), trace, stale, offer, null, () -> {}, null).completion();
    }

    CompanionTaskQueue.Task enqueue(List<PlannedAction> actions, String trace, BooleanSupplier stale) {
        return enqueue(actions, trace, stale, null, null, () -> {}, null);
    }

    private CompanionTaskQueue.Task enqueue(List<PlannedAction> request, String trace, BooleanSupplier stale, Offer offer, CompanionAskedPoint asked,
                                            Runnable handOverWaits, CompanionAcknowledgement words) {
        List<PlannedAction> actions = CompanionServerPlanPort.unplaced(request);
        var queued = queue.submit(actions, task -> {
            Binding bound = binding;
            if (bound.server() == null || bound.playerId() == null)
                return CompletableFuture.failedFuture(new IllegalStateException(CompanionFailures.NEEDS_SINGLEPLAYER_WORLD));
            long started = System.nanoTime();
            CompanionServerPlanPort port = port(bound.server(), bound.playerId(), trace,
                    () -> task.cancelled() || stale.getAsBoolean(), task::progress, task, offer).askedAt(asked);
            port.onHandOverWaits(handOverWaits);
            port.acknowledges(words);
            task.onCancel(port::cancelWork);
            task.onUrgent(port::markDeferToken);
            return CompanionPlanRunner.run(CompanionServerPlanPort.askedAt(actions, asked), port).thenApply(outcome -> {
                // An urgent order («стой», «иди сюда», «защищай») cut a plan of several steps: the rest waits on the companion for «продолжай».
                // The token is read on the server, behind the urgent mark's and the cancel's own reads there.
                boolean whole = task.keptWhole() && outcome.cancelled() && actions.size() == 1 && CompanionPlanRunner.keptAlone(actions.getFirst().type());
                // The rest comes from the steps as run, already marked with the spot; a whole order kept alone is marked here.
                List<PlannedAction> rest = outcome.rest().isEmpty() && whole ? CompanionServerPlanPort.askedAt(actions, asked) : outcome.rest();
                if (offer == null && task.urgent() && !rest.isEmpty()) {
                    MinecraftServer server = bound.server();
                    // Queued, never run in place: a plan cut between two steps ends on the server thread, where execute() would run
                    // this before the cancel's own server check and the token would turn the rest away.
                    if (server != null && server.isRunning()) server.tell(new TickTask(server.getTickCount(), () -> {
                        CompanionEntity companion = companion(server, bound.playerId());
                        if (companion != null) companion.deferPlan(rest, port.deferToken());
                    }));
                }
                // A resumed plan that ends for good takes with it what its ore step never picked up again; one cut anew keeps it.
                else if (port.resumedRest()) {
                    MinecraftServer server = bound.server();
                    if (server != null && server.isRunning()) server.tell(new TickTask(server.getTickCount(), () -> {
                        CompanionEntity companion = companion(server, bound.playerId());
                        if (companion != null) companion.deferPlan(List.of(), port.deferToken());
                    }));
                }
                CompanionDiagnostics.event(trace, "plan_outcome", "partial", outcome.partial(), "recoveries", outcome.recoveries(), "skipped", outcome.skipped());
                return new CompanionTaskQueue.Result(outcome.report(), outcome.completed(), outcome.partial());
            }).whenComplete((report, error) -> {
                if (error != null) CompanionDiagnostics.failure(trace, "plan_execution", error);
                CompanionDiagnostics.event(trace, "plan_finished", "elapsedMs", (System.nanoTime() - started) / 1_000_000,
                        "generationCurrent", !stale.getAsBoolean(), "report", report, "exception", error != null);
            });
        });
        queued.asked(asked);
        if (actions.size() == 1) {
            switch (actions.getFirst().type()) {
                case "tame_cat" -> switchPetQuestion(queued, stale, CompanionPet.CAT);
                case "tame_dog" -> switchPetQuestion(queued, stale, CompanionPet.DOG);
                case "tame_parrot" -> switchPetQuestion(queued, stale, CompanionPet.PARROT);
            }
        }
        return queued;
    }

    /** The meal in flight, if any: one answer per meal, so a second «поешь» meanwhile is dropped, not answered again. */
    private CompletableFuture<String> mealRun;
    private List<PlannedAction> mealAsked = List.of();

    /** The meal runs on its own plan, outside the queue: the queue holds one task at a time, and the dig in it must neither wait the meal out nor be cancelled by it. */
    private synchronized CompletableFuture<String> meal(List<PlannedAction> actions, String trace, BooleanSupplier stale) {
        Binding bound = binding;
        if (bound.server() == null || bound.playerId() == null)
            return CompletableFuture.failedFuture(new IllegalStateException(CompanionFailures.NEEDS_SINGLEPLAYER_WORLD));
        if (mealRun != null && !mealRun.isDone()) {
            CompanionDiagnostics.event(trace, "duplicate_plan_rejected", "actions", actions, "reason", "meal_in_flight");
            // The same words again are the same order; another one is told it has to wait.
            if (actions.equals(mealAsked)) return CompletableFuture.completedFuture("");
            return CompletableFuture.completedFuture("eat_food".equals(mealAsked.getFirst().type()) ? "Сначала доем." : "Сначала допью.");
        }
        mealAsked = actions;
        long started = System.nanoTime();
        mealRun = CompanionPlanRunner.run(actions, port(bound.server(), bound.playerId(), trace, stale, NO_PROGRESS, null, null)).thenApply(outcome -> {
            CompanionDiagnostics.event(trace, "plan_outcome", "partial", outcome.partial(), "recoveries", outcome.recoveries(), "skipped", outcome.skipped());
            return outcome.report();
        }).whenComplete((report, error) -> {
            if (error != null) CompanionDiagnostics.failure(trace, "plan_execution", error);
            CompanionDiagnostics.event(trace, "plan_finished", "elapsedMs", (System.nanoTime() - started) / 1_000_000,
                    "generationCurrent", !stale.getAsBoolean(), "report", report, "exception", error != null);
        });
        return mealRun;
    }

    private void switchPetQuestion(CompanionTaskQueue.Task queued, BooleanSupplier stale, CompanionPet requested) {
        Binding bound = binding;
        if (bound.server() == null || bound.playerId() == null) return;
        // The new order is already queued. Release the old question before the new order needs the slot.
        bound.server().execute(() -> {
            if (queued.cancelled() || queued.completion().isDone() || stale.getAsBoolean() || !bound.equals(binding)) return;
            var player = bound.server().getPlayerList().getPlayer(bound.playerId());
            if (player != null) CompanionEvents.switchPetQuestion(player, requested);
        });
    }

    /** A queued request waits while its first step needs a product that is still cooking. Reads the snapshot only: it runs under the queue lock. */
    private boolean held(List<PlannedAction> steps) {
        List<Parked> now = parked;
        Map<String, Set<String>> known = recipes;
        if (steps.isEmpty() || now.isEmpty()) return false;
        // The recipes are read within a second of the first batch; until then a craft may need the product, so it waits.
        if (known == null) return CompanionParkHold.RECIPE_BOUND.contains(steps.getFirst().type()) || CompanionParkHold.held(steps, now);
        return CompanionParkHold.held(steps, now, item -> known.getOrDefault(item, Set.of()));
    }

    /**
     * Server thread: puts the batches of the companion into the snapshot. Orphans are nobody's business here, so they hold nothing.
     * A companion who is not found (unloaded, far, dead) leaves the last snapshot in place for a while: his batches still exist.
     */
    public void publish(MinecraftServer current) {
        Binding bound = binding;
        if (bound.server() != current) return;
        CompanionEntity companion = companion(current, bound.playerId());
        for (Late next = late.peek(); next != null && next.dueTick() <= current.getTickCount(); next = late.peek()) {
            late.poll();
            if (companion != null) next.action().accept(companion);
        }
        if (companion != null) companion.batches().queueBusy(queue::busy);
        if (companion == null) {
            if (missingSince < 0) missingSince = current.getTickCount();
            if (current.getTickCount() - missingSince >= MISSING_COMPANION_TICKS) parked = List.of();
            return;
        }
        missingSince = -1;
        companion.batches().adopt(queue.ownedBatches());
        List<Summary> batches = companion.batches().summaries();
        batches.forEach(batch -> notes.put(batch.id(), batch.note()));
        Set<Long> live = queue.ownedBatches();
        batches.forEach(batch -> live.add(batch.id()));
        notes.keySet().retainAll(live);
        // A further round of «всё» holds only what would take its raw material or more of its product than the bag has: the chain is no short wait.
        parked = CompanionParkHold.of(batches);
        if (!parked.isEmpty() && recipes == null) recipes = recipesOf(current);
        // A «дай» that waits for the further rounds is said so, once: otherwise the order seems not heard.
        for (var task : queue.snapshot()) {
            if (task.status() != CompanionTaskQueue.Status.QUEUED || task.steps().isEmpty()) continue;
            PlannedAction first = task.steps().getFirst();
            if (first.type().equals("give_items") && parked.stream().anyMatch(batch -> batch.further() && CompanionParkHold.held(List.of(first), List.of(batch))
                    && CompanionParkHold.id(first.item()).equals(CompanionParkHold.id(batch.output()))) && toldWaiting.add(task.id()))
                companion.batches().tell("Отдам, когда доплавлю: столько ещё не готово.");
        }
    }

    /** Once a second on the server thread: refresh this link of the server, then let its queue resume what is ready. */
    void tickQueue(MinecraftServer current) {
        if (binding.server() != current) return;
        try { publish(current); queue.tick(); }
        catch (RuntimeException error) { AICompanionMod.LOGGER.warn("Plan queue tick failed: {}", error.getMessage()); }
    }

    /** The world is closing: the next one must not hold requests for batches of this one. */
    void resetAfterStop(MinecraftServer stopping) {
        if (binding.server() != stopping) return;
        parked = List.of();
        reach = CompanionAway.Reach.NEAR;
        notes.clear();
        recipes = null;
        binding = new Binding(null, null);
    }

    /** For GameTests: leaves the tick list and gives up whatever the queue still holds. */
    public void close() {
        MinecraftServer server = binding.server();
        if (server != null) ParkLinkRegistry.of(server).unregister(this);
        queue.cancelAll(false);
    }

    /** The player cancelled the owner: the product stays in the furnace; the note comes from the last publish, so it is there even if the batch is already collected. */
    @Override public String release(long batchId) {
        String note = notes.remove(batchId);
        settle(companion -> companion.batches().release(batchId));
        return note == null ? "" : note;
    }

    @Override public void orphan(long batchId) { settle(companion -> companion.batches().orphan(batchId)); }
    @Override public void collected(long batchId) { settle(companion -> companion.batches().collectEnded(batchId)); }

    private void settle(Consumer<CompanionEntity> action) {
        Binding bound = binding;
        int delay = settleDelayTicks;
        if (delay > 0 && bound.server() != null) late.add(new Late(bound.server().getTickCount() + delay, action));
        else onServer(action);
    }

    private void onServer(Consumer<CompanionEntity> action) {
        Binding bound = binding;
        MinecraftServer server = bound.server();
        if (server == null || !server.isRunning()) return;
        server.execute(() -> {
            CompanionEntity companion = companion(server, bound.playerId());
            if (companion != null) action.accept(companion);
        });
    }

    private static CompanionEntity companion(MinecraftServer server, UUID playerId) {
        var player = playerId == null ? null : server.getPlayerList().getPlayer(playerId);
        return player == null ? null : CompanionEvents.getOwnedCompanion(player);
    }

    private static Map<String, Set<String>> recipesOf(MinecraftServer current) {
        Map<String, Set<String>> result = new HashMap<>();
        for (var holder : current.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING)) {
            var recipe = holder.value();
            ItemStack product = recipe.getResultItem(current.registryAccess());
            if (product.isEmpty()) continue;
            Set<String> needed = result.computeIfAbsent(id(product), key -> new HashSet<>());
            for (Ingredient ingredient : recipe.getIngredients()) for (ItemStack option : ingredient.getItems()) needed.add(id(option));
        }
        result.replaceAll((item, needed) -> Set.copyOf(needed));
        return Map.copyOf(result);
    }

    private static String id(ItemStack stack) { return CompanionParkHold.id(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString()); }
}
