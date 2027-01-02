package dev.aicompanion.client;

import dev.aicompanion.client.CompanionPlanRunner.Attempt;
import dev.aicompanion.client.CompanionPlanRunner.State;
import dev.aicompanion.CompanionDiagnostics;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionActivityOffers.Offer;
import dev.aicompanion.entity.CompanionAskedPoint;
import dev.aicompanion.entity.CompanionAutonomy;
import dev.aicompanion.entity.CompanionCourse;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionFurnaceBatches;
import dev.aicompanion.entity.CompanionPet;
import dev.aicompanion.entity.CompanionPlayerDeaths;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Executes plan steps on the server thread and waits for the result of their own workId. Shared by the client and GameTests. */
public final class CompanionServerPlanPort implements CompanionPlanRunner.Port {
    public static final int WORK_LIMIT_SECONDS = 660;
    private static final int DIG_RETREAT_SECONDS = 360;
    public static final int GATHER_LIMIT_SECONDS = 185;
    private static final Set<String> TRACKED_WORK = Set.of(CompanionSampleOrder.ACTION, CompanionBlockOrder.ACTION, CompanionFoundationOrder.ACTION, "gather_wood", "gather_dirt", "gather_loose", "gather_stone", "store_items", "take_items", "sort_chests",
            "build_house", "craft_item", "place_block", "come", "enter_room", "hunt_mobs", "give_items", "give_wood", "smelt_items", "mine_ore", "brew_potions", "upgrade_gear", "hunt_animals", "collect_smelt", "build_pen", "breed_animals", "scout_traders", "trade_items", "farm_crops", "harvest_crops", "dig_for_diamonds", "use_bone_meal", "compost_meal", "survey_terrain", "guide_landmark", "guide_death", "find_cave_exit", "row_boat", "walk_heading", "fill_bucket", "mine_obsidian", "gather_block", "hunt_drop", "build_portal", "build_cobble_gen", "build_golem", "pick_up", "go_to_place", "disenchant_item", "compost_items", "shear_sheep", "milk_animal", "collect_eggs", "strip_log", "harvest_hive", "scoop_mob", "scoop_block", "nether_go", "nether_back",
            "tame_cat", "find_cat", "sit_cat", "tame_dog", "find_dog", "sit_dog", "tame_parrot", "find_parrot", "sit_parrot", "tame_horse", "ride_horse");
    private static final Set<String> PARKABLE_WORK = Set.of("smelt_items", "collect_smelt");
    private static final Queue<Sleeper> SLEEPERS = new ConcurrentLinkedQueue<>();
    private final MinecraftServer server;
    private final UUID playerId;
    private final String trace;
    private final BooleanSupplier cancelled;
    private final java.util.function.BiConsumer<java.util.List<PlannedAction>, Integer> progress;
    private final CompanionTaskQueue.Task task;
    private final CompanionParkLink link;
    private final Offer offer;
    private long ownedWorkId;
    /** The work of a collection asked for by name: it stands by that batch's furnaces instead of parking; a further round of «всё» parks itself. Server thread only. */
    private long standByWork;
    /** Server tick at which the companion was first missing in a row; -1 while he is there. Written by the queue's tick only. */
    private long missingSince = -1;
    /** Server tick at which the companion was first seen halted in a row; -1 while he is not. Written by the queue's tick only. */
    private long haltedSince = -1;
    /** Server tick at which the companion was first missing while a work was waited for; -1 while he is there. Server thread only. */
    private long absentSince = -1;
    private static final int ABSENT_TICKS = 20 * 10;
    /** Whether a step was already dispatched: a «wait» after it is a pause inside the plan. Server thread only. */
    private boolean dispatched;
    /** Whether the request's first move already told the agenda (CompanionAgenda.requestStarted). Server thread only. */
    private boolean began;
    /** The plan's first step, weighed with that call and let through (CompanionDanger.weigh), or the answer it was refused with. Both are for the first dispatch only; another step sent first (the drop an obtain_item unfolds to) is weighed at its own. */
    private PlannedAction weighed;
    private CompanionActionResult refused;
    /** A long goal's own steps (CompanionAgenda): his own work, not orders of the player, and its smelts park as his own batches. */
    private final boolean goal;
    /** The plan as the runner has it now: the class of the whole request decides how it interrupts a long goal. */
    private volatile List<PlannedAction> plan = List.of();
    private volatile int step;
    /** An obtain_item chain is running: its mine_ore steps ask for the shortage only and count by what they bring. Server thread only. */
    private boolean obtainActive;
    /** Where the player stood when he asked (taken on the client thread by the caller), or null. Fixed before the first step. */
    private volatile CompanionAskedPoint asked;

    public CompanionServerPlanPort(MinecraftServer server, UUID playerId, String trace, BooleanSupplier cancelled) {
        this(server, playerId, trace, cancelled, (plan, index) -> { });
    }

    public CompanionServerPlanPort(MinecraftServer server, UUID playerId, String trace, BooleanSupplier cancelled,
            java.util.function.BiConsumer<java.util.List<PlannedAction>, Integer> progress) {
        this(server, playerId, trace, cancelled, progress, null, null);
    }

    /** With a queue task the plan's long smelt parks: it gives the slot to other requests and takes it back when the batch is ready. */
    public CompanionServerPlanPort(MinecraftServer server, UUID playerId, String trace, BooleanSupplier cancelled,
            java.util.function.BiConsumer<java.util.List<PlannedAction>, Integer> progress, CompanionTaskQueue.Task task, CompanionParkLink link) {
        this(server, playerId, trace, cancelled, progress, task, link, null);
    }

    CompanionServerPlanPort(MinecraftServer server, UUID playerId, String trace, BooleanSupplier cancelled,
            java.util.function.BiConsumer<java.util.List<PlannedAction>, Integer> progress, CompanionTaskQueue.Task task,
            CompanionParkLink link, Offer offer) {
        this(server, playerId, trace, cancelled, progress, task, link, false, offer);
    }

    private CompanionServerPlanPort(MinecraftServer server, UUID playerId, String trace, BooleanSupplier cancelled,
            java.util.function.BiConsumer<java.util.List<PlannedAction>, Integer> progress, CompanionTaskQueue.Task task, CompanionParkLink link,
            boolean goal, Offer offer) {
        this.server = server; this.playerId = playerId; this.trace = trace; this.cancelled = cancelled;
        this.progress = progress; this.task = task; this.link = link; this.goal = goal; this.offer = offer;
    }

    /** Whether he is fed enough for the dig that ends a goal's plan with a hunt or a cooking; null for any other plan. */
    private java.util.function.Predicate<CompanionEntity> fedForDig;

    /** The refusal of that dig: the goal knows by it that no trip into the mine was made. */
    public static final String SHORT_FOR_DIG = "Еды мало, вниз пока не пойду.";

    public void holdDigUntil(java.util.function.Predicate<CompanionEntity> fed) { fedForDig = fed; }

    /** The port of a long goal's run: called on the server thread by CompanionAgenda, which owns the cancel. */
    public static CompanionServerPlanPort forGoal(MinecraftServer server, UUID playerId, String trace, BooleanSupplier cancelled) {
        return new CompanionServerPlanPort(server, playerId, trace, cancelled, (plan, index) -> { }, null, null, true, null);
    }

    /** The work this port started last; the goal stops it on an interrupt only while it is still the active one. */
    public long ownedWorkId() { return ownedWorkId; }

    /** Whether a step of this kind is waited for by its own work id (the plan must not report it before the walk ends). */
    public static boolean tracksWork(String action) { return TRACKED_WORK.contains(action) || "fish".equals(action) || "break_block".equals(action) || "open_end_portal".equals(action) || "sleep".equals(action); }

    /** The point the player asked at, for the steps done around him (sort_chests). Returns this. */
    CompanionServerPlanPort askedAt(CompanionAskedPoint point) { asked = point; return this; }

    /** What a sort_chests step carries as its item: the point it was asked at (the sorting checks it). One that was put aside has its own. */
    private String sortItem(PlannedAction action) { return CompanionAskedPoint.parse(action.item()) != null || asked == null ? action.item() : asked.encode(); }
    /** The words that name the spot the player stands on. */
    static final java.util.Set<String> HERE = java.util.Set.of("set_home", "remember_place");
    /** The steps after which the player is elsewhere than where he asked: he is led, or walks along. */
    private static final java.util.Set<String> LEADS = java.util.Set.of("go_to_place", "walk_heading", "guide_landmark", "guide_death",
            "find_cave_exit", "row_boat", "enter_portal");
    /**
     * The steps of a request with the spot they were asked at, marked once, before they run or wait: the turn of a step comes later and
     * «продолжай» is said elsewhere. A sorting carries it in the item, a named place in the slot (its item is the name). After a step
     * of {@link #LEADS} «this place» is where the walk ends, so there the live position is meant. A rest put aside is not marked again:
     * the walk may be done and gone from it.
     */
    static java.util.List<PlannedAction> askedAt(java.util.List<PlannedAction> steps, CompanionAskedPoint asked) {
        if (asked == null) return steps;
        var result = new java.util.ArrayList<>(placed(steps, step -> step.item().isEmpty() ? asked.encode() : step.item()));
        for (int i = 0; i < result.size() && !LEADS.contains(result.get(i).type()); i++) {
            PlannedAction step = result.get(i);
            if (HERE.contains(step.type()) && CompanionAskedPoint.parse(step.slot()) == null)
                result.set(i, new PlannedAction(step.type(), step.seconds(), step.count(), step.item(), asked.encode(), step.location()));
        }
        return result;
    }
    /** The steps of a new request: what the model wrote as the place of a sorting is none. */
    static java.util.List<PlannedAction> unplaced(java.util.List<PlannedAction> steps) { return placed(steps, step -> ""); }
    private static java.util.List<PlannedAction> placed(java.util.List<PlannedAction> steps, java.util.function.Function<PlannedAction, String> place) {
        return steps.stream().map(step -> "sort_chests".equals(step.type())
                ? new PlannedAction(step.type(), step.seconds(), step.count(), place.apply(step), step.slot(), step.location()) : step).toList();
    }

    @Override public void progress(java.util.List<PlannedAction> plan, int index) { this.plan = List.copyOf(plan); step = index; progress.accept(plan, index); }

    /** Ordered on the same server executor as dispatch, restricted to this request's own work ID. */
    public void cancelWork() {
        if (!server.isRunning()) return;
        boolean urgent = task != null && task.urgent();
        boolean byPlayer = task != null && task.byPlayer();
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(playerId);
            var companion = player == null ? null : CompanionEvents.getOwnedCompanion(player);
            // The orders he took since this cancel; a rest of the plan put aside later must find none (CompanionParkLink).
            if (companion != null) deferToken = companion.planDeferToken();
            // A dig in a plan of several steps is put aside with the plan: it waits for «продолжай», not for «за мной».
            if (companion != null && ownedWorkId > 0 && companion.activeWorkId() == ownedWorkId && !(urgent && companion.parkWork(plan.size() > 1 || resumedRest))) {
                // Only the player's own cancel ends the dig that was put aside; another order on the way («иди за мной») leaves it for later.
                // The cancel releases the order's smelt too: a round of «всё» this work was loading has just become a batch.
                // A collection asked for by name goes back to him as his own batch, so its chain ends first.
                if (byPlayer && !urgent) { companion.batches().endChain(); companion.stopGatheringForPlayer(); companion.releaseBatch(ownedWorkId); }
                else companion.stopGathering();
            }
        });
    }

    /**
     * Takes the token on the server ahead of an urgent order's new generation: a plan cut between two steps puts its rest aside
     * behind this in the server queue, even when the cancel itself comes later.
     */
    void markDeferToken() {
        if (!server.isRunning()) return;
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(playerId);
            var companion = player == null ? null : CompanionEvents.getOwnedCompanion(player);
            if (companion != null) deferToken = companion.planDeferToken();
        });
    }

    /** What {@link #cancelWork} or {@link #markDeferToken} found on the server; -1 when neither ran there. */
    long deferToken() { return deferToken; }
    private volatile long deferToken = -1;

    @Override public CompletableFuture<java.util.List<PlannedAction>> resume() {
        if (goal) return CompletableFuture.completedFuture(List.of());
        return onServer(player -> {
            CompanionEntity companion = CompanionEvents.getOwnedCompanion(player);
            List<PlannedAction> rest = companion == null ? List.<PlannedAction>of() : companion.takeDeferredPlan(plan.size() > 1);
            resumedRest |= !rest.isEmpty();
            return rest;
        });
    }
    @Override public CompletableFuture<Boolean> resumesLongGoal() {
        return onServer(player -> {
            CompanionEntity companion = CompanionEvents.getOwnedCompanion(player);
            return companion != null && dev.aicompanion.entity.CompanionGoOn.resumesLongGoal(player, companion);
        });
    }
    @Override public CompletableFuture<Boolean> apart() { return onServer(dev.aicompanion.entity.CompanionAway::apart); }
    /** This plan runs a rest put aside: even one step of it is put aside again with the plan, not as a dig of its own. */
    private volatile boolean resumedRest;
    boolean resumedRest() { return resumedRest; }

    @Override public boolean parkable() { return task != null || goal; }
    @Override public void own(long batchId) { if (task != null) task.own(batchId); }
    @Override public CompletableFuture<Void> park(long batchId) {
        if (goal) return CompletableFuture.failedFuture(new java.util.concurrent.CancellationException("Цель прервана."));
        return task == null ? CompletableFuture.completedFuture(null) : task.await(batchId, () -> collectable(batchId));
    }

    private void markParkable(CompanionEntity companion, long workId) {
        if (goal) companion.markDeedParkable(workId); else companion.markParkable(workId);
    }
    @Override public void collected(long batchId) { if (task != null) task.collected(batchId); }

    /**
     * Server thread (the queue's tick): the batch is cooked and the companion can walk to its furnaces. A vanished batch is ready too:
     * the collection reports it. A companion who is held or stopped is not sent anywhere; one who stays missing for long is, so the
     * collection says why it cannot happen instead of the task waiting for ever.
     */
    private boolean collectable(long batchId) {
        var player = server.getPlayerList().getPlayer(playerId);
        CompanionEntity companion = player == null ? null : CompanionEvents.getOwnedCompanion(player);
        if (companion == null) {
            if (missingSince < 0) missingSince = server.getTickCount();
            return server.getTickCount() - missingSince >= CompanionParkLink.MISSING_COMPANION_TICKS;
        }
        missingSince = -1;
        if (companion.autonomy().halted()) {
            // A «стой» that did not cancel this request (a server command, a later plan) holds the collection back, but not for ever.
            if (haltedSince < 0) haltedSince = server.getTickCount();
            if (server.getTickCount() - haltedSince < (link == null ? CompanionParkLink.MISSING_COMPANION_TICKS : link.haltedCapTicks())) return false;
        } else haltedSince = -1;
        var state = companion.batchState(batchId);
        // He followed the player away from the furnaces: the collection says so at once, instead of holding the queue in silence.
        if (state != null && !state.here() && companion.level() == player.level()) return true;
        return state == null || state.status() != CompanionFurnaceBatches.Status.WAITING && state.here();
    }

    /** The vertical reach of a visit that is worth a detour between two steps. */
    private static final int NEAR_VERTICAL = 8;

    /**
     * A cooked batch is worth fetching between two steps of another request: it is in the companion's dimension and its nearest open
     * furnace is within the leash horizontally and {@value #NEAR_VERTICAL} blocks vertically. Anything else waits for the request to end.
     */
    public static boolean worthAVisit(CompanionFurnaceBatches.State state, BlockPos from) {
        if (state == null || state.status() == CompanionFurnaceBatches.Status.WAITING || !state.here() || state.nearest() == null) return false;
        BlockPos furnace = state.nearest();
        return Math.abs(furnace.getX() - from.getX()) <= CompanionAutonomy.LEASH && Math.abs(furnace.getZ() - from.getZ()) <= CompanionAutonomy.LEASH
                && Math.abs(furnace.getY() - from.getY()) <= NEAR_VERTICAL;
    }

    /**
     * Between two steps: gives the slot to a cooked batch of another request when its furnace is near, or back to the request that
     * lent it. Not while the companion is still finishing the last step (a pillar descent, a loot pickup).
     */
    @Override public CompletableFuture<Boolean> checkpoint() {
        if (task == null) return CompletableFuture.completedFuture(false);
        List<Long> ready = task.readyBatches();
        boolean borrowed = task.borrowed();
        if (ready.isEmpty() && !borrowed) return CompletableFuture.completedFuture(false);
        return onServer(player -> {
            CompanionEntity companion = CompanionEvents.getOwnedCompanion(player);
            if (companion == null || companion.busyForOrders()) return Optional.<Set<Long>>empty();
            Set<Long> near = ready.stream().filter(batch -> worthAVisit(companion.batchState(batch), companion.blockPosition())).collect(Collectors.toSet());
            return borrowed || !near.isEmpty() ? Optional.of(near) : Optional.<Set<Long>>empty();
        }).thenCompose(near -> {
            if (near.isEmpty()) return CompletableFuture.completedFuture(false);
            CompanionDiagnostics.event(trace, "slot_yielded", "borrowed", borrowed, "ready", ready, "near", near.get());
            return task.yieldSlot(near.get()).thenApply(unused -> true);
        });
    }

    private Runnable handOverWaits = () -> {};
    void onHandOverWaits(Runnable say) { handOverWaits = say; }
    private CompanionAcknowledgement acknowledgement;
    void acknowledges(CompanionAcknowledgement words) { acknowledgement = words; }
    @Override public void waitsBusy(String type) {
        if ("give_items".equals(type)) handOverWaits.run();
        else if (acknowledgement != null && !"sort_chests".equals(type)) acknowledgement.busy(); // a sorting says its own wait
    }
    @Override public void gaveUpPart() { if (acknowledgement != null) acknowledgement.gaveUp(); }

    @Override public String trace() { return trace; }
    @Override public boolean cancelled() { return cancelled.getAsBoolean(); }

    @Override public CompletableFuture<State> state(PlannedAction action) {
        return onServer(player -> {
            CompanionEntity companion = CompanionEvents.getOwnedCompanion(player);
            return companion == null ? new State(false, -1)
                    : new State(companion.busyForOrders(), companion.planProgress(action.type()));
        });
    }

    /**
     * A goal's smelt of what his own furnace is already cooking does not set down another furnace: the parked batch cancelled the step,
     * the stage started again, and the new smelt would only duplicate it. He goes to that furnace and stands by it until it is done.
     */
    @Override public CompletableFuture<Attempt> run(PlannedAction planned) {
        // «Забери своё железо» names no batch: he stands by his own orphan as he does here, it is not parked as a smelt he just loaded.
        if ("collect_smelt".equals(planned.type()) && !planned.item().matches("\\d+")) return dispatchStep(planned, true);
        if (!goal || !"smelt_items".equals(planned.type())) return dispatchStep(planned, false);
        return onServer(player -> {
            CompanionEntity companion = CompanionEvents.getOwnedCompanion(player);
            return companion != null && companion.level() instanceof ServerLevel level ? companion.batches().cookingFor(level, planned.item()) : -1L;
        }).thenCompose(batch -> {
            if (batch < 0) return dispatchStep(planned, false);
            CompanionDiagnostics.event(trace, "own_batch_awaited", "batch", batch, "item", planned.item());
            return dispatchStep(new PlannedAction("collect_smelt", 0, 1, String.valueOf(batch)), true);
        });
    }

    /** A walk to a place takes a portal only when the plan needs no player after it («отнеси к даче» does): «веди» brings the player. */
    private String slot(PlannedAction action) {
        boolean stays = "go_to_place".equals(action.type()) && !PlannedAction.LEAD.equals(action.slot())
                && plan.stream().skip(step + 1L).anyMatch(next -> !dev.aicompanion.entity.CompanionAway.runsAlone(next.type()));
        return stays ? CompanionPlaceSpeech.SLOT_STAY : action.slot();
    }

    private CompletableFuture<Attempt> dispatchStep(PlannedAction action, boolean standBy) {
        return dispatchStep(action, standBy, null);
    }

    private CompletableFuture<Attempt> dispatchStep(PlannedAction action, boolean standBy, GuideWait wait) {
        return onServer(player -> {
            if (cancelled()) return new Dispatch(CompanionActionResult.cancelled("План отменён."), 0, 0);
            CompanionActionResult no = refused;
            refused = null;
            if (no != null) return new Dispatch(no, 0, player.level().getGameTime());
            CompanionEntity before = CompanionEvents.getOwnedCompanion(player);
            if ("guide_death".equals(action.type())) {
                if (!player.isAlive() || wait != null && (wait.player() != player || wait.level() != player.serverLevel()))
                    return new Dispatch(CompanionActionResult.cancelled("Маршрут отменён после возрождения или смены мира."), 0, 0);
                if (before != null && before.level() == player.level() && CompanionEvents.guideBusy(before)
                        && "auto".equals(action.slot()) && "near_player".equals(action.location())
                        && CompanionPlayerDeaths.offerGuide(player, action.count(), action.item()).destination() != null) {
                    int now = server.getTickCount();
                    if (wait != null && now - wait.since() >= WORK_LIMIT_SECONDS * 20)
                        return new Dispatch(CompanionActionResult.timeout("Я так и не освободился. Маршрут к месту смерти остановлен."), 0, 0);
                    return new Dispatch(null, 0, 0, wait == null ? new GuideWait(player, player.serverLevel(), now) : wait, false);
                }
            }
            if (fedForDig != null && before != null && "dig_for_diamonds".equals(action.type()) && !fedForDig.test(before))
                return new Dispatch(CompanionActionResult.blocked(SHORT_FOR_DIG), 0, player.level().getGameTime());
            long previousWork = before == null ? 0 : before.activeWorkId();
            boolean stoppedBefore = before != null && before.autonomy().playerStopped();
            if (!goal) dev.aicompanion.entity.CompanionAgenda.request(playerId, plan.stream().map(step -> dev.aicompanion.entity.CompanionPost.type(step.type(), step.item())).toList());
            CompanionActionResult result;
            // A «продолжай» of this plan is still to come: the order being given now does not replace what waits for it.
            boolean keeps = before != null && plan.stream().anyMatch(step -> "goal_resume".equals(step.type()) && PlannedAction.BESIDE.equals(step.slot()));
            try {
                if (keeps) before.keepPutAside(true);
                // The moment the player asked, for the five seconds of a held attack order (CompanionDanger.holds).
                dev.aicompanion.entity.CompanionDanger.sentAt(asked == null ? -1 : asked.tick());
                if (action.equals(weighed)) dev.aicompanion.entity.CompanionDanger.alreadyWeighed();
                weighed = null;
                int split = "mine_ore".equals(action.type()) && !obtainActive ? oreSplitBefore(action) : -1;
                CompanionEvents.planOreGain("mine_ore".equals(action.type()) && (obtainActive || split >= 0));
                CompanionEvents.planOreSplit(split);
                if (offer != null && offer.steps().getFirst().type().equals(action.type())) result = offer.start(player, trace);
                else if (goal) result = CompanionEvents.executeGoal(player, action.type(), action.item(), action.count(), action.slot(), trace, action.location());
                else result = CompanionEvents.executeAction(player, action.type(), "sort_chests".equals(action.type()) ? sortItem(action) : action.item(), action.count(), slot(action), trace, action.location());
            } finally {
                CompanionEvents.planOreGain(false);
                CompanionEvents.planOreSplit(-1);
                if (keeps) before.keepPutAside(false);
                dev.aicompanion.entity.CompanionDanger.sentAt(-1);
                if (!goal) dev.aicompanion.entity.CompanionAgenda.request(playerId, List.of());
            }
            CompanionEntity companion = CompanionEvents.getOwnedCompanion(player);
            if (dispatched && "wait".equals(action.type()) && companion != null) companion.autonomy().clearHalt(before != null && stoppedBefore);
            dispatched = true;
            long work = companion == null ? 0 : companion.activeWorkId();
            if (result.success() && work != previousWork) ownedWorkId = work;
            if (standBy && result.success() && work != previousWork) standByWork = work;
            else if (parkable() && work > 0 && result.success() && work != previousWork && PARKABLE_WORK.contains(action.type())) markParkable(companion, work);
            return new Dispatch(result, result.success() && work != previousWork ? work : 0, player.level().getGameTime(), null,
                    "go_to_place".equals(action.type()) && dev.aicompanion.entity.CompanionPortalLeg.on(companion));
        }).thenCompose(dispatch -> {
            if (wait == null && dispatch.guideWait() != null) waitsBusy(action.type());
            if (dispatch.guideWait() != null) return pause(1).thenCompose(unused -> dispatchStep(action, standBy, dispatch.guideWait()));
            CompanionActionResult result = dispatch.result();
            // The step his danger line refused, with its item and count, is what a «да» asks again (CompanionDangerAnswer); the tick is the line's, on the server clock the window runs on.
            if (result.status() == CompanionActionResult.Status.BLOCKED) CompanionDangerAnswer.refused(action, result.message(), dispatch.tick(), trace);
            if (!result.success()) return CompletableFuture.completedFuture(new Attempt(result, false));
            CompletableFuture<CompanionActionResult> verified;
            if (dispatch.workId() > 0 && tracksWork(action.type())) verified = waitForWork(dispatch.workId(), dispatch.tick(), dispatch.portal() ? PORTAL_WALK_SECONDS : limitSeconds(action));
            else if ("gather_wood".equals(action.type())) verified = waitForGathering(dispatch.workId(), dispatch.tick());
            else if ("wait".equals(action.type())) verified = waitSeconds(action.seconds(), result);
            // The meal the order began is eaten in 32 ticks: the answer is what it did, not that it began.
            else if (("eat_food".equals(action.type()) || "drink_potion".equals(action.type())) && result.status() == CompanionActionResult.Status.ACCEPTED) verified = waitForMeal(dispatch.tick(), "drink_potion".equals(action.type()) ? "Не успел допить зелье." : "Не успел доесть.");
            else verified = CompletableFuture.completedFuture(result);
            if (acknowledgement != null && !cancelled()) acknowledgement.taken(action, result, verified.isDone());
            // The bag note of a sorting this order ended came with the acceptance; the player hears the outcome (review round 3, finding 1).
            boolean note = result.message().contains(CompanionDialogue.BAG_NOTE);
            // A «подбери» whose fallback work started is not a refusal: its work is waited for, and the honest answer about
            // what lies around stays in the report while the plan goes on with the following steps (PR #133 remark).
            boolean fallback = "pick_up".equals(action.type()) && result.status() == CompanionActionResult.Status.ACCEPTED
                    && result.evidence() != null && result.evidence().workId() > 0;
            return verified.thenApply(done -> {
                String message = done.message();
                if (fallback) {
                    if (!result.message().isBlank() && !message.contains(result.message())) message = result.message() + " " + message;
                    if (note && !message.contains(CompanionDialogue.BAG_NOTE)) message = message + " " + CompanionDialogue.BAG_NOTE;
                    return new Attempt(new CompanionActionResult(done.success(), message, done.status(), done.evidence()), true, true);
                }
                return new Attempt(!note || message.contains(CompanionDialogue.BAG_NOTE) ? done
                        : new CompanionActionResult(done.success(), message + " " + CompanionDialogue.BAG_NOTE, done.status(), done.evidence()), true);
            });
        });
    }

    @Override public boolean wholeBagObtains() { return goal; }

    @Override public CompletableFuture<Boolean> beginObtain(PlannedAction action, boolean newOnly, boolean resumed) {
        return onServer(player -> {
            CompanionEntity companion = CompanionEvents.getOwnedCompanion(player);
            if (companion == null) return newOnly;
            companion.breaksPlanks(PlannedAction.STANDING.equals(action.slot()));
            // A resumed order keeps the starting bag and counting mode of the interrupted one: the baseline is still in the bag.
            String item = action.item();
            if (item != null && item.startsWith("#")) {
                String member = dev.aicompanion.entity.CompanionGroupLookup.memberOf(companion, item, action.count());
                if (member != null) item = member;
            }
            boolean keep = resumed && companion.hasObtainBaseline(item);
            boolean mode = resumed ? keep : newOnly;
            companion.beginObtain(item, mode, keep);
            obtainActive = true;
            return mode;
        });
    }

    @Override public void endObtain(String item) {
        onServer(player -> {
            CompanionEntity companion = CompanionEvents.getOwnedCompanion(player);
            obtainActive = false;
            if (companion != null) companion.endObtain(item);
            return null;
        });
    }

    /**
     * How much of one split ore order the steps before this one already asked for; -1 when this step is no continuation.
     * The parts of one order are consecutive in the plan; a later order of the same ore stands apart and keeps its own stock.
     * A continuation whose earlier parts were done before a plan was cut counts only what it brings (the max value leaves no stock).
     */
    private int oreSplitBefore(PlannedAction action) {
        List<PlannedAction> current = plan;
        int at = Math.min(step, current.size());
        int before = 0;
        for (int i = at - 1; i >= 0; i--) {
            PlannedAction earlier = current.get(i);
            if (!"mine_ore".equals(earlier.type()) || earlier.item() == null || !earlier.item().equals(action.item())) break;
            before += earlier.count();
        }
        if (before > 0) return before;
        return action.continuation() ? Integer.MAX_VALUE / 2 : -1;
    }

    @Override public CompletableFuture<CompanionPlanRunner.Expansion> expand(PlannedAction action) { return expand(action, false, false, java.util.Set.of()); }

    @Override public CompletableFuture<CompanionPlanRunner.Expansion> expand(PlannedAction action, boolean newOnly, boolean ownBuilds) {
        return expand(action, newOnly, ownBuilds, java.util.Set.of());
    }

    @Override public CompletableFuture<CompanionPlanRunner.Expansion> expand(PlannedAction action, boolean newOnly, boolean ownBuilds, java.util.Set<String> barren) {
        return onServer(player -> {
            CompanionEntity companion = CompanionEvents.getOwnedCompanion(player);
            if (companion == null) return new CompanionPlanRunner.Expansion(java.util.List.of(), "Компаньон выгружен из мира.");
            companion.breaksPlanks(PlannedAction.STANDING.equals(action.slot()));
            // The bag that meets the order is the answer whatever tree stands by: sixteen oak leaves beside a spruce are not cut
            // from the spruce (the owner, 17.11). «Листва» is no item of its own: else the leaf block of a tree he can really
            // gather from, whatever species grows here (CompanionLeaves).
            net.minecraft.server.level.ServerLevel level = (net.minecraft.server.level.ServerLevel) companion.level();
            if ("obtain_item".equals(action.type()) && action.count() == dev.aicompanion.entity.CompanionWork.ALL_VISIBLE) {
                var counts = dev.aicompanion.entity.CompanionGroupLookup.visibleCounts(companion, action.item());
                counts.entrySet().removeIf(entry -> entry.getValue() <= 0);
                if (counts.isEmpty()) return new CompanionPlanRunner.Expansion(java.util.List.of(), dev.aicompanion.entity.CompanionGroupLookup.noneVisible(companion));
                // «Все такие блоки»: only the blocks that stand, of every member of the kind, with no craft ahead of them.
                java.util.List<PlannedAction> all = new java.util.ArrayList<>();
                for (var entry : counts.entrySet()) {
                    // A step gathers at most a stack: more that stands is taken in several.
                    for (int left = entry.getValue(); left > 0; left -= 64)
                        all.add(new PlannedAction("gather_block", 0, Math.min(64, left), entry.getKey()));
                    all.add(new PlannedAction("verify_item", 0, entry.getValue(), entry.getKey()));
                }
                return new CompanionPlanRunner.Expansion(java.util.List.copyOf(all), null);
            }
            int asked = action.count();
            boolean family = dev.aicompanion.entity.CompanionLeaves.isFamily(action.item());
            // A leaf order is leaves of any kind, whatever species the order named: the bag that meets it answers, else the
            // species named when its leaves can be come at, else the leaves of any other tree or hedge about (any #minecraft:leaves).
            boolean leafOrder = family || dev.aicompanion.entity.CompanionLeaves.isLeaf(action.item());
            boolean newOnlyOrder = newOnly && !leafOrder && !"minecraft:obsidian".equals(action.item());
            String item = leafOrder ? dev.aicompanion.entity.CompanionLeaves.inBag(companion, asked) : action.item();
            boolean byTheBag = item != null;
            if (item == null) item = leafOrder ? dev.aicompanion.entity.CompanionLeaves.leafTarget(companion, level, action.item(), Math.max(1, asked - dev.aicompanion.entity.CompanionLeaves.carried(companion)))
                    : dev.aicompanion.entity.CompanionLeaves.resolve(companion, level, action.item());
            // A species the order named that no other tree or hedge about answers is left to the chain: it says what it sees
            // («Рядом не вижу …»), as it did before the leaves of any kind were tried.
            if (item == null) item = dev.aicompanion.entity.CompanionLeaves.resolve(companion, level, action.item());
            // Nothing to take and not enough carried: the reason and the count he holds — never a flat refusal that hides the part he did bring.
            if (item == null) return new CompanionPlanRunner.Expansion(java.util.List.of(), dev.aicompanion.entity.CompanionLeaves.refusal(companion, level, asked));
            // «Кровать» of no colour is the bed the bag makes or holds, rather than a sheep sought for white wool (BEDCR).
            item = dev.aicompanion.entity.CompanionBeds.forBag(companion, item, asked);
            if (item != null && item.startsWith("#")) {
                String member = dev.aicompanion.entity.CompanionGroupLookup.memberOf(companion, item, Math.max(1, asked));
                if (member == null) return new CompanionPlanRunner.Expansion(java.util.List.of(), "Не понял, какой предмет нужен.");
                item = member;
            }
            // A bag of several kinds meets the leaf order as one count: the check counts them all, and no tree is cut for it.
            if (byTheBag && dev.aicompanion.entity.CompanionLeaves.isFamily(item))
                return new CompanionPlanRunner.Expansion(java.util.List.of(
                        new PlannedAction("verify_item", 0, asked, dev.aicompanion.entity.CompanionLeaves.FAMILY)), null);
            // A leaf order short of its count takes only the part the bag lacks — the leaves of every kind he carries count
            // toward it — and is checked as one count of leaves, not as the species of the tree he came at.
            String check = item;
            int need = asked;
            if (leafOrder && !byTheBag) {
                need = asked - dev.aicompanion.entity.CompanionLeaves.carried(companion) + companion.carriedCount(item);
                check = dev.aicompanion.entity.CompanionLeaves.FAMILY;
            }
            var plan = companion.obtainPlan(item, need, newOnlyOrder, ownBuilds && !goal, barren);
            if (plan.refused()) return new CompanionPlanRunner.Expansion(java.util.List.of(), dev.aicompanion.entity.CompanionLookAround.told(companion, item, plan.refusal()));
            java.util.List<PlannedAction> steps = new java.util.ArrayList<>();
            // A crown above every stand cell is climbed on soil he digs himself: the dirt for the column comes first, and
            // «дай земли» is left for a world with no soil about him (the owner, 18.11: «до листвы не достану — дай земли»
            // over dirt he could dig). Sized for the leaves the order will come at, not only the first: a stair that serves part
            // of a crown still needs the soil for the far leaves (19.11).
            int soil = dev.aicompanion.entity.CompanionLeaves.isLeaf(item)
                    ? dev.aicompanion.entity.CompanionLeaves.soilToDig(companion, level, item, Math.max(1, asked - dev.aicompanion.entity.CompanionLeaves.carried(companion))) : 0;
            // No gather left in the chain (the bag meets the order): the soil for a column is not dug for nothing.
            if (soil > 0 && !plan.steps().isEmpty()) steps.add(new PlannedAction("gather_dirt", 0, soil, ""));
            for (var step : plan.steps()) steps.add(new PlannedAction(step.type(), 0, step.count(), step.item()));
            steps.add(new PlannedAction("verify_item", 0, asked, check));
            return new CompanionPlanRunner.Expansion(java.util.List.copyOf(steps), null);
        });
    }

    @Override public CompletableFuture<Integer> carried(String item) {
        return onServer(player -> {
            CompanionEntity companion = CompanionEvents.getOwnedCompanion(player);
            return companion == null ? 0 : companion.carriedCount(item);
        });
    }

    @Override public CompletableFuture<Integer> stock(String item) {
        return onServer(player -> {
            CompanionEntity companion = CompanionEvents.getOwnedCompanion(player);
            return companion == null ? 0 : companion.carriedCount(item) - companion.owed(item);
        });
    }

    @Override public CompletableFuture<Integer> made(String item, int stock) {
        return onServer(player -> {
            CompanionEntity companion = CompanionEvents.getOwnedCompanion(player);
            return companion == null ? 0 : companion.leftForPlayer(item, companion.carriedCount(item) - stock);
        });
    }

    @Override public CompletableFuture<java.util.List<PlannedAction>> craftTakes(PlannedAction craft, boolean forPlayer) {
        return offServer(player -> CompanionEvents.getOwnedCompanion(player) instanceof CompanionEntity companion
                ? dev.aicompanion.entity.CompanionCraftSupply.takesLater(companion, craft.item(), craft.count(), forPlayer) : java.util.List::of);
    }

    @Override public CompletableFuture<java.util.List<PlannedAction>> chestInstead(PlannedAction gather) {
        return offServer(player -> CompanionEvents.getOwnedCompanion(player) instanceof CompanionEntity companion
                ? dev.aicompanion.entity.CompanionCraftSupply.instead(companion, gather) : java.util.List::of);
    }

    @Override public CompletableFuture<java.util.List<String>> craftLacking(String item, int count) {
        return offServer(player -> CompanionEvents.getOwnedCompanion(player) instanceof CompanionEntity companion
                ? dev.aicompanion.entity.CompanionCraftSupply.lackingLater(companion, item, count) : java.util.List::of);
    }

    @Override public CompletableFuture<dev.aicompanion.entity.CompanionCrafting.Lack> craftLack(String requested, int count, java.util.List<PlannedAction> chain) {
        return onServer(player -> {
            CompanionEntity companion = CompanionEvents.getOwnedCompanion(player);
            return companion == null ? null : dev.aicompanion.entity.CompanionCrafting.lack(companion, requested, count, lacked -> CompanionPlanRunner.haul(chain, lacked));
        });
    }

    /** Pauses count server ticks: they stop while singleplayer is paused and follow the GameTest tick rate. */
    @Override public CompletableFuture<Void> pause(int seconds) {
        lease();
        CompletableFuture<Void> wake = new CompletableFuture<>();
        if (!server.isRunning()) wake.completeExceptionally(new IllegalStateException("Мир закрыт, поручение остановлено."));
        else SLEEPERS.add(new Sleeper(server, server.getTickCount() + seconds * 20, wake));
        return wake;
    }

    public static void tick(ServerTickEvent.Post event) {
        MinecraftServer current = event.getServer();
        CompanionParkLink.watchAll(current);
        if (current.getTickCount() % 20 == 0) CompanionParkLink.tickAll(current);
        for (var iterator = SLEEPERS.iterator(); iterator.hasNext(); ) {
            Sleeper sleeper = iterator.next();
            if (sleeper.server() == current ? current.getTickCount() < sleeper.wakeTick() : sleeper.server().isRunning()) continue;
            iterator.remove();
            if (sleeper.server() == current) sleeper.wake().complete(null);
            else sleeper.wake().completeExceptionally(new IllegalStateException("Мир закрыт, поручение остановлено."));
        }
    }

    /** A plan waiting on a closed world must fail, or it would block the plan queue of the next world. */
    public static void stop(MinecraftServer stopping) {
        CompanionParkLink.stop(stopping);
        for (var iterator = SLEEPERS.iterator(); iterator.hasNext(); ) {
            Sleeper sleeper = iterator.next();
            if (sleeper.server() != stopping) continue;
            iterator.remove();
            sleeper.wake().completeExceptionally(new IllegalStateException("Мир закрыт, поручение остановлено."));
        }
    }

    /** A walk through a portal («веди») waits for the player up to three minutes on each side, and that is no time of the walk. */
    public static final int PORTAL_WALK_SECONDS = 2 * WORK_LIMIT_SECONDS + 360;

    /** Smelting waits for the recipe time on top of the preparation: ten seconds an item, so the server ends it first. */
    public static int limitSeconds(PlannedAction action) {
        // «Всё» takes as many rounds as the bag needs: the server's deadline, renewed by every load, ends it.
        if ("smelt_items".equals(action.type()) && action.count() == PlannedAction.WHOLE_STOCK) return 0;
        if ("survey_terrain".equals(action.type())) return 12;
        if ("row_boat".equals(action.type())) return dev.aicompanion.entity.CompanionBoatCrossing.planLimitSeconds(action.item());
        // All the ore in sight has no number to time by: the server's deadline is renewed by every block mined, as for a build.
        if ("mine_ore".equals(action.type()) && action.count() == PlannedAction.ALL_CARRIED) return 0;
        // The construction deadline on the server is renewed by progress, even for builds that take over eleven minutes.
        if ("build_house".equals(action.type()) || CompanionFoundationOrder.ACTION.equals(action.type())) return 0;
        // A field of all the seeds in the bag is the same: every planted tile renews the server's deadline.
        if ("farm_crops".equals(action.type()) && action.count() == PlannedAction.ALL_CARRIED) return 0;
        int items = action.count() == PlannedAction.ALL_CARRIED ? 64 : action.count();
        if ("smelt_items".equals(action.type())) return WORK_LIMIT_SECONDS + 10 * items + 120;
        // A retreat may start as the step ends: its climb and rest grow the server's deadline, and the client must not cut them short.
        if ("dig_for_diamonds".equals(action.type())) return WORK_LIMIT_SECONDS + DIG_RETREAT_SECONDS;
        // A safety net over the server's own deadline of a collection (CompanionFurnaceBatches.collectDeadline): the cooking left, a refuel, the walk.
        if ("collect_smelt".equals(action.type())) return WORK_LIMIT_SECONDS + 10 * 64 + 120 + 180;
        // A walk until «стоп» ends on the server by its own bound (CompanionCourse.LIMIT_SECONDS).
        if ("walk_heading".equals(action.type()) || "guide_landmark".equals(action.type()) || "guide_death".equals(action.type())
                || "find_cave_exit".equals(action.type()))
            return dev.aicompanion.entity.CompanionCourse.LIMIT_SECONDS + 120;
        var tame = CompanionPet.forTamingAction(action.type());
        if (tame != null && CompanionCourse.petSearchCourse(action.item(), tame) != null)
            return dev.aicompanion.entity.CompanionCourse.LIMIT_SECONDS + WORK_LIMIT_SECONDS + 60;
        // Fishing until «стоп» the same (CompanionFishing.LIMIT_SECONDS).
        if ("fish".equals(action.type())) return dev.aicompanion.entity.CompanionFishing.LIMIT_SECONDS + 120;
        // A scout of a remembered village: the walk there has its own eight minutes on the server, the round three more (CompanionScouting).
        if ("scout_traders".equals(action.type())) return 8 * 60 + 3 * 60 + 120;
        // A far trade: up to two remembered traders, each an eight-minute walk and a three-minute approach, on the server's deadline (CompanionTrading).
        if ("trade_items".equals(action.type())) return 2 * (8 + 3) * 60 + 60 + 120;
        // Iron tools and gold or diamonds without an iron pickaxe: ore, furnace and bench in one order, each stage with its
        // own time on the server (review 22.10, М5); the client waits for all of them.
        var kind = "mine_ore".equals(action.type()) ? dev.aicompanion.entity.CompanionOre.Kind.of(action.item()) : null;
        boolean ironChain = "craft_item".equals(action.type()) && dev.aicompanion.entity.CompanionCraftCosts.ingotCost(action.item()) > 0
                || kind != null && kind.pickaxe == net.minecraft.world.item.Items.IRON_PICKAXE;
        return ironChain ? WORK_LIMIT_SECONDS + 900 : WORK_LIMIT_SECONDS;
    }

    /** Stops the companion only while the active work is still {@code workId} (0: the legacy gathering): a late timeout never cuts a newer order of the player or a goal's step. */
    public static boolean stopOwnWork(CompanionEntity companion, long workId) {
        if (companion.activeWorkId() != workId) return false;
        companion.stopGathering();
        return true;
    }

    // Limits count game ticks, not wall seconds: a paused singleplayer game must not time out real work.
    private CompletableFuture<CompanionActionResult> waitForWork(long workId, long startTick, int limitSeconds) {
        var completion = new CompletableFuture<CompanionActionResult>();
        pollWork(workId, startTick, limitSeconds, completion);
        return completion;
    }

    private void pollWork(long workId, long startTick, int limitSeconds, CompletableFuture<CompanionActionResult> completion) {
        if (cancelled()) {
            if (parkable()) parkedBeforeCancel(workId).whenComplete((result, error) -> {
                if (error != null) completion.completeExceptionally(error);
                else completion.complete(result);
            });
            else completion.complete(CompanionActionResult.cancelled("План отменён."));
            return;
        }
        onServer(player -> {
            CompanionEntity companion = CompanionEvents.getOwnedCompanion(player);
            // Just through a portal the new entity waits a few ticks for the entities of its chunk to load: not unloaded yet.
            if (companion == null && absentSince < 0) absentSince = server.getTickCount();
            if (companion == null && server.getTickCount() - absentSince < ABSENT_TICKS) return (CompanionActionResult) null;
            if (companion == null) return CompanionActionResult.failed("Компаньон выгружен из мира.");
            absentSince = -1;
            if (parkable() && workId != standByWork && companion.activeWorkId() == workId) markParkable(companion, workId);
            CompanionActionResult result = companion.workResult(workId);
            if (result != null) {
                if (result.status() == CompanionActionResult.Status.PARKED) parkedSeen(result);
                // The bag as this work left it, before the task frees the slot: the next order is judged by it (a hand-over empties it).
                else if (link != null) link.publish(server);
                return result;
            }
            if (limitSeconds == 0 && companion.activeWorkId() != workId) return CompanionActionResult.cancelled("Поручение уже остановлено.");
            if (limitSeconds > 0 && player.level().getGameTime() - startTick >= limitSeconds * 20L) {
                companion.diagnosticSnapshot("step_timeout");
                stopOwnWork(companion, workId);
                return CompanionActionResult.timeout("Остановил работу по тайм-ауту." + companion.takeSortNote());
            }
            return (CompanionActionResult) null;
        }).thenCompose(result -> result == null ? pause(1).thenApply(unused -> result)
                : CompletableFuture.completedFuture(result)).whenComplete((result, error) -> {
                    if (error != null) completion.completeExceptionally(error);
                    else if (result != null) completion.complete(result);
                    else pollWork(workId, startTick, limitSeconds, completion);
                });
    }

    /** A meal is 32 ticks; five seconds never cut a normal one, and a meal that never ends (he died, left the world) is no success. */
    private static final int MEAL_LIMIT_TICKS = 100;

    private CompletableFuture<CompanionActionResult> waitForMeal(long startTick, String late) {
        if (cancelled()) return CompletableFuture.completedFuture(CompanionActionResult.cancelled("План отменён."));
        return onServer(player -> {
            CompanionEntity companion = CompanionEvents.getOwnedCompanion(player);
            if (companion == null) return CompanionActionResult.failed("Компаньон выгружен из мира.");
            CompanionActionResult outcome = companion.mealOutcome();
            if (outcome != null) return outcome;
            return player.level().getGameTime() - startTick >= MEAL_LIMIT_TICKS ? CompanionActionResult.timeout(late) : (CompanionActionResult) null;
        }).thenCompose(result -> result == null ? pause(1).thenCompose(unused -> waitForMeal(startTick, late)) : CompletableFuture.completedFuture(result));
    }

    /** Server thread: the queue owns the parked batch at once, even if this poll's answer never arrives, and its note is in the snapshot before any cancel releases it. */
    private void parkedSeen(CompanionActionResult parked) {
        if (parked.evidence() != null) own(parked.evidence().workId());
        if (link != null) link.publish(server);
    }

    /**
     * A cancel can land right after the work parked its batch, or while it collected one: the result is still read once. A parked one
     * must not become nobody's; a collection cancelled on its way tells where the product stayed; a work already finished is done, and
     * the rest of a plan starts after it (CompanionPlanRunner).
     */
    private CompletableFuture<CompanionActionResult> parkedBeforeCancel(long workId) {
        return onServer(player -> {
            CompanionEntity companion = CompanionEvents.getOwnedCompanion(player);
            CompanionActionResult result = companion == null ? null : companion.workResult(workId);
            if (result != null && result.status() == CompanionActionResult.Status.PARKED) parkedSeen(result);
            return result != null && (result.status() == CompanionActionResult.Status.PARKED || result.status() == CompanionActionResult.Status.CANCELLED || result.status() == CompanionActionResult.Status.SUCCESS)
                    ? result : CompanionActionResult.cancelled("План отменён.");
        }).exceptionally(error -> CompanionActionResult.cancelled("План отменён."));
    }

    private CompletableFuture<CompanionActionResult> waitForGathering(long workId, long startTick) {
        if (cancelled()) return CompletableFuture.completedFuture(CompanionActionResult.cancelled("План отменён."));
        return onServer(player -> {
            CompanionEntity companion = CompanionEvents.getOwnedCompanion(player);
            if (companion == null) return new GatherState(false, CompanionActionResult.failed("Компаньон выгружен из мира."));
            if (player.level().getGameTime() - startTick >= GATHER_LIMIT_SECONDS * 20L && companion.isGatheringTask()) {
                companion.diagnosticSnapshot("step_timeout");
                stopOwnWork(companion, workId);
                return new GatherState(false, CompanionActionResult.timeout("Остановил работу по тайм-ауту."));
            }
            return new GatherState(companion.isGatheringTask(),
                    new CompanionActionResult(companion.didLastTaskSucceed(), companion.getLastTaskResult()));
        }).thenCompose(state -> state.active() ? pause(1).thenCompose(unused -> waitForGathering(workId, startTick))
                : CompletableFuture.completedFuture(state.result()));
    }

    private CompletableFuture<CompanionActionResult> waitSeconds(int remaining, CompanionActionResult result) {
        if (cancelled()) return CompletableFuture.completedFuture(CompanionActionResult.cancelled("План отменён."));
        if (remaining <= 0) return CompletableFuture.completedFuture(result);
        return pause(1).thenCompose(unused -> waitSeconds(remaining - 1, result));
    }

    /**
     * Every move of the player's request (a step, a poll, a pause between steps, a «wait N») renews the lease that keeps a long
     * goal from stepping in between; the lease outlives the request by a few seconds, which also spans the gap to the next request.
     */
    private void lease() { if (!goal) dev.aicompanion.entity.CompanionAgenda.lease(server, playerId); }

    /** The first move of a player's request: a long goal's step stops now, not only at the first order, which can come after a busy poll or a pause. */
    private void begin(ServerPlayer player) {
        if (began || goal || offer != null || plan.isEmpty()) return;
        began = true;
        if (cancelled()) return;
        CompanionEntity companion = CompanionEvents.getOwnedCompanion(player);
        if (companion == null) return;
        // An attack order he refuses takes nothing away: it is weighed before the long goal or the mine trip gives way to it (CompanionDanger).
        PlannedAction first = plan.getFirst();
        try {
            dev.aicompanion.entity.CompanionDanger.sentAt(asked == null ? -1 : asked.tick());
            refused = dev.aicompanion.entity.CompanionDanger.weigh(companion, first.type(), first.item(), first.count());
        } finally { dev.aicompanion.entity.CompanionDanger.sentAt(-1); }
        if (refused != null) return;
        weighed = first;
        try {
            dev.aicompanion.entity.CompanionAgenda.requestStarted(player, companion, plan.stream().map(step -> dev.aicompanion.entity.CompanionPost.type(step.type(), step.item())).toList());
        } catch (RuntimeException exception) {
            // The goal's bookkeeping must never fail the first step of the player's own request.
            dev.aicompanion.AICompanionMod.LOGGER.warn("The long goal could not be paused for the player's request", exception);
        }
    }

    private <T> CompletableFuture<T> onServer(Function<ServerPlayer, T> action) {
        lease();
        CompletableFuture<T> result = new CompletableFuture<>();
        if (!server.isRunning()) {
            result.completeExceptionally(new IllegalStateException("Для действий компаньона нужен открытый одиночный мир."));
            return result;
        }
        server.execute(() -> {
            try {
                ServerPlayer player = server.getPlayerList().getPlayer(playerId);
                if (player == null) throw new IllegalStateException("Игрок вышел из мира.");
                begin(player);
                result.complete(action.apply(player));
            } catch (Exception exception) { result.completeExceptionally(exception); }
        });
        return result.orTimeout(15, TimeUnit.SECONDS);
    }

    /**
     * The world is read on the server thread, the long count runs off it, and the plan goes on on the server thread. The way back
     * waits longer than onServer: a server busy with chunks for more than its 15 seconds must not fail a plan that is under way.
     */
    private <T> CompletableFuture<T> offServer(Function<ServerPlayer, java.util.function.Supplier<T>> read) {
        return onServer(read).thenCompose(count -> CompletableFuture.supplyAsync(count, net.minecraft.Util.backgroundExecutor()))
                .thenApplyAsync(answer -> answer, server).orTimeout(120, TimeUnit.SECONDS);
    }

    private record Sleeper(MinecraftServer server, int wakeTick, CompletableFuture<Void> wake) { }
    private record GuideWait(ServerPlayer player, ServerLevel level, int since) { }
    private record Dispatch(CompanionActionResult result, long workId, long tick, GuideWait guideWait, boolean portal) {
        Dispatch(CompanionActionResult result, long workId, long tick) { this(result, workId, tick, null, false); }
    }
    private record GatherState(boolean active, CompanionActionResult result) { }
}
