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
import dev.aicompanion.entity.CompanionReach;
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
            "build_house", "craft_item", "place_block", "come", "enter_room", "hunt_mobs", "give_items", "give_wood", "smelt_items", "mine_ore", "hunt_animals", "collect_smelt", "build_pen", "breed_animals", "scout_traders", "trade_items", "farm_crops", "harvest_crops", "dig_for_diamonds", "use_bone_meal", "compost_meal", "survey_terrain", "guide_landmark", "guide_death", "find_cave_exit", "row_boat", "walk_heading", "fill_bucket", "mine_obsidian", "gather_block", "hunt_drop", "build_portal", "build_cobble_gen", "build_golem", "pick_up", "go_to_place", "disenchant_item", "compost_items", "shear_sheep", "milk_animal", "collect_eggs", "strip_log", "harvest_hive", "scoop_mob", "scoop_block", "nether_go", "nether_back",
            "tame_cat", "find_cat", "sit_cat", "tame_dog", "find_dog", "sit_dog", "tame_parrot", "find_parrot", "sit_parrot", "tame_horse", "ride_horse");
    private static final Set<String> PARKABLE_WORK = Set.of("smelt_items", "collect_smelt");
    /** A leaf order's refusals: no leaf of any tree he can come at, a crown above him that only soil would let him reach, or one too high for even a full column. */
    private static final String NO_LEAVES = "Рядом листвы не вижу.";
    private static final String NO_SOIL_FOR_LEAVES = "До листвы не достану — дай земли.";
    private static final String TOO_HIGH_FOR_A_COLUMN = "До листвы не достану даже со столбом.";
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
    /** The work of a goal's collection that stands by its furnace to the end instead of parking again. Server thread only. */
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
    /** A long goal's own steps (CompanionAgenda): his own work, not orders of the player, and its smelts park as his own batches. */
    private final boolean goal;
    /** The plan as the runner has it now: the class of the whole request decides how it interrupts a long goal. */
    private volatile List<PlannedAction> plan = List.of();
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

    /** What a sort_chests step carries as its item: the point it was asked at (the sorting checks it), never what the model wrote. */
    private String sortItem() { return asked == null ? "" : asked.encode(); }

    @Override public void progress(java.util.List<PlannedAction> plan, int index) { this.plan = List.copyOf(plan); progress.accept(plan, index); }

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
                if (byPlayer && !urgent) companion.stopGatheringForPlayer();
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
            List<PlannedAction> rest = companion == null ? List.<PlannedAction>of() : companion.takeDeferredPlan();
            resumedRest |= !rest.isEmpty();
            return rest;
        });
    }
    /** This plan runs a rest put aside: even one step of it is put aside again with the plan, not as a dig of its own. */
    private volatile boolean resumedRest;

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

    private CompletableFuture<Attempt> dispatchStep(PlannedAction action, boolean standBy) {
        return dispatchStep(action, standBy, null);
    }

    private CompletableFuture<Attempt> dispatchStep(PlannedAction action, boolean standBy, GuideWait wait) {
        return onServer(player -> {
            if (cancelled()) return new Dispatch(CompanionActionResult.cancelled("План отменён."), 0, 0);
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
                    return new Dispatch(null, 0, 0, wait == null ? new GuideWait(player, player.serverLevel(), now) : wait);
                }
            }
            long previousWork = before == null ? 0 : before.activeWorkId();
            boolean stoppedBefore = before != null && before.autonomy().playerStopped();
            if (!goal) dev.aicompanion.entity.CompanionAgenda.request(playerId, plan.stream().map(PlannedAction::type).toList());
            CompanionActionResult result;
            try {
                if (offer != null && offer.steps().getFirst().type().equals(action.type())) result = offer.start(player, trace);
                else if (goal) result = CompanionEvents.executeGoal(player, action.type(), action.item(), action.count(), action.slot(), trace, action.location());
                else result = CompanionEvents.executeAction(player, action.type(), "sort_chests".equals(action.type()) ? sortItem() : action.item(), action.count(), action.slot(), trace, action.location());
            } finally {
                if (!goal) dev.aicompanion.entity.CompanionAgenda.request(playerId, List.of());
            }
            CompanionEntity companion = CompanionEvents.getOwnedCompanion(player);
            if (dispatched && "wait".equals(action.type()) && companion != null) companion.autonomy().clearHalt(before != null && stoppedBefore);
            dispatched = true;
            long work = companion == null ? 0 : companion.activeWorkId();
            if (result.success() && work != previousWork) ownedWorkId = work;
            if (standBy && result.success() && work != previousWork) standByWork = work;
            else if (parkable() && work > 0 && result.success() && work != previousWork && PARKABLE_WORK.contains(action.type())) markParkable(companion, work);
            return new Dispatch(result, result.success() && work != previousWork ? work : 0, player.level().getGameTime());
        }).thenCompose(dispatch -> {
            if (dispatch.guideWait() != null) return pause(1).thenCompose(unused -> dispatchStep(action, standBy, dispatch.guideWait()));
            CompanionActionResult result = dispatch.result();
            if (!result.success()) return CompletableFuture.completedFuture(new Attempt(result, false));
            CompletableFuture<CompanionActionResult> verified;
            if (dispatch.workId() > 0 && tracksWork(action.type())) verified = waitForWork(dispatch.workId(), dispatch.tick(), limitSeconds(action));
            else if ("gather_wood".equals(action.type())) verified = waitForGathering(dispatch.workId(), dispatch.tick());
            else if ("wait".equals(action.type())) verified = waitSeconds(action.seconds(), result);
            // The meal the order began is eaten in 32 ticks: the answer is what it did, not that it began.
            else if ("eat_food".equals(action.type()) && result.status() == CompanionActionResult.Status.ACCEPTED) verified = waitForMeal(dispatch.tick());
            else verified = CompletableFuture.completedFuture(result);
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
                    return new Attempt(new CompanionActionResult(true, message, CompanionActionResult.Status.ACCEPTED, done.evidence()), true);
                }
                return new Attempt(!note || message.contains(CompanionDialogue.BAG_NOTE) ? done
                        : new CompanionActionResult(done.success(), message + " " + CompanionDialogue.BAG_NOTE, done.status(), done.evidence()), true);
            });
        });
    }

    @Override public CompletableFuture<CompanionPlanRunner.Expansion> expand(PlannedAction action) {
        // An ore order is no chain: its promise is the number the world and the bag really give, and the task line says that number,
        // not the wish the model said (the owner, 27.11: «добыть золото (16 бл. руды)» over ten ore blocks, the promise ten, and
        // «накопал только 3 из 10» — one honest number on the line, in the promise and in the report).
        if ("mine_ore".equals(action.type())) return onServer(player -> {
            CompanionEntity companion = CompanionEvents.getOwnedCompanion(player);
            if (companion == null) return new CompanionPlanRunner.Expansion(java.util.List.of(), "Компаньон выгружен из мира.");
            int promise = companion.orePromise(action.item(), action.count());
            return new CompanionPlanRunner.Expansion(java.util.List.of(new PlannedAction(action.type(), action.seconds(), promise,
                    action.item(), action.slot(), action.location())), null);
        });
        return onServer(player -> {
            CompanionEntity companion = CompanionEvents.getOwnedCompanion(player);
            if (companion == null) return new CompanionPlanRunner.Expansion(java.util.List.of(), "Компаньон выгружен из мира.");
            // The bag that meets the order is the answer whatever tree stands by: sixteen oak leaves beside a spruce are not cut
            // from the spruce (the owner, 17.11). «Листва» is no item of its own: else the leaf block of a tree he can really
            // gather from, whatever species grows here (CompanionLeaves).
            net.minecraft.server.level.ServerLevel level = (net.minecraft.server.level.ServerLevel) companion.level();
            boolean family = dev.aicompanion.entity.CompanionLeaves.isFamily(action.item());
            // A leaf order is leaves of any kind, whatever species the order named: the bag that meets it answers, else the
            // species named when its leaves can be come at, else the leaves of any other tree or hedge about (any #minecraft:leaves).
            boolean leafOrder = family || dev.aicompanion.entity.CompanionLeaves.isLeaf(action.item());
            String item = leafOrder ? dev.aicompanion.entity.CompanionLeaves.inBag(companion, action.count()) : action.item();
            boolean byTheBag = item != null;
            if (item == null) item = leafOrder ? dev.aicompanion.entity.CompanionLeaves.leafTarget(companion, level, action.item(), Math.max(1, action.count() - dev.aicompanion.entity.CompanionLeaves.carried(companion)))
                    : dev.aicompanion.entity.CompanionLeaves.resolve(companion, level, action.item());
            // A species the order named that no other tree or hedge about answers is left to the chain: it says what it sees
            // («Рядом не вижу …»), as it did before the leaves of any kind were tried.
            if (item == null) item = dev.aicompanion.entity.CompanionLeaves.resolve(companion, level, action.item());
            // Nothing to take and not enough carried: the reason and the count he holds — never a flat refusal that hides the part he did bring.
            if (item == null) return new CompanionPlanRunner.Expansion(java.util.List.of(), leavesRefusal(companion, level, action.count()));
            // «Кровать» of no colour is the bed the bag makes or holds, rather than a sheep sought for white wool (BEDCR).
            item = dev.aicompanion.entity.CompanionBeds.forBag(companion, item, action.count());
            // A kind order («добудь забор», «все заборы») names a group, not a species: the member of the kind that stands here
            // is the one taken, so the cherry fence that stands answers an order for a fence, as the game's own tag says.
            boolean all = action.count() == dev.aicompanion.entity.CompanionWork.ALL_VISIBLE;
            if (item.startsWith("#")) {
                String member = memberOf(companion, item, all ? 0 : action.count(), all);
                if (member == null) return new CompanionPlanRunner.Expansion(java.util.List.of(), "Не понял, какой предмет нужен.");
                item = member;
            }
            // «Все такие блоки добудь что видишь»: every block of the kind that really stands in the search box, resolved
            // against the world — the client guessed no number, and none is invented here. Nothing of it about is said.
            // Leaves are no blocks of an item (their own chain sizes the crown): an all-order for them is a stack, as any
            // leaf order without a number is.
            int asked = action.count();
            if (all) {
                if (leafOrder) asked = 64;
                else {
                    CompanionReach.Available seen = companion.obtainAvailable(item);
                    asked = seen == null ? 0 : seen.count();
                    if (asked <= 0) return new CompanionPlanRunner.Expansion(java.util.List.of(),
                            "Рядом не вижу «" + itemName(item) + "»: нечего добывать.");
                }
            }
            // A bag of several kinds meets the leaf order as one count: the check counts them all, and no tree is cut for it.
            if (byTheBag && dev.aicompanion.entity.CompanionLeaves.isFamily(item))
                return new CompanionPlanRunner.Expansion(java.util.List.of(
                        new PlannedAction("verify_item", 0, action.count(), dev.aicompanion.entity.CompanionLeaves.FAMILY)), null);
            // A leaf order short of its count takes only the part the bag lacks — the leaves of every kind he carries count
            // toward it — and is checked as one count of leaves, not as the species of the tree he came at.
            String check = item;
            int need = asked;
            if (leafOrder && !byTheBag) {
                need = asked - dev.aicompanion.entity.CompanionLeaves.carried(companion) + companion.carriedCount(item);
                check = dev.aicompanion.entity.CompanionLeaves.FAMILY;
            }
            // An order is done when the thing is in the bag, in the count asked — never because a block of it still stands in the
            // world. The bag answers before any search and any plan: a block mined and its drop picked up leaves no block to find,
            // and a search finding none must not call a met order a failure (the owner, 25.11).
            // THE BAG IS NOT THE ARBITER while a block of the item still stands (the owner's reports, 28.11): a second «добудь
            // калитку» over a gate already in the bag answered «готово» and never went for the gate on the map, and gold from
            // the blocks of before met an order whose planned gold block still stood on his staircase. So the bag answers only
            // when the order itself brought the count (what it held at its start is no part of it), or when a number was said
            // («добудь 2 калитки»), or when no block of the item is about him at all — and then it says so honestly.
            int have = companion.carriedCount(item);
            // In the Nether on the errand the way home is part of the chain (nether_back): the bag's answer must not drop it, so
            // there the plan is made as before and its own steps carry him out.
            boolean away = level.dimension() == net.minecraft.world.level.Level.NETHER;
            // An order for more than the world gives promises only what is there (PATH7: «добудь обсидиан» is a portal frame's
            // ten, and one block above him is one): the same reach answer the work asks, so the phrasing cannot change it.
            CompanionReach.Available world = leafOrder || away ? null : companion.obtainAvailable(item);
            boolean standing = world != null && world.some();
            boolean counted = asked > 1;
            int gathered = leafOrder ? have : companion.obtainGathered(item);
            if (!away && (counted ? have >= asked : gathered >= asked || !standing && have >= asked))
                return new CompanionPlanRunner.Expansion(java.util.List.of(new PlannedAction("verify_item", 0, asked, check)), null);
            // The chain is asked for the total it must hold, not only the part missing: the bag's own count is no part of the
            // plan's work, so a block that stands is taken even where the bag already meets a count that was not said (one of
            // them at least, the owner 28.11). A leaf order counts every kind of leaf it carries and keeps its own part.
            // On the errand in the Nether the chain is asked for the count it asked (the way home is part of it): the bag
            // that already meets it must not make it ask for more.
            if (!leafOrder) need = away ? asked : all ? asked + have : have + Math.max(1, asked - have);
            // What lies about him of the thing is taken before anything is made or dug for it — the same rule a block lying there
            // follows: a drop still waiting is fetched by the pickup, and the bag is checked after it. A re-search that finds no
            // block of the item is no reason to give the order up while its drop lies on the ground.
            int lying = 0;
            // The pickup is no step of the errand's own (only the digging and the way back run there): a drop in the Nether is
            // fetched by the chase as he digs, not by a step of the chain.
            if (!leafOrder && !away) lying = dev.aicompanion.entity.CompanionPickUp.lyingOf(level, companion.blockPosition(), companion.pickUpRadius(),
                    item, companion.getOwnerId());
            var plan = companion.obtainPlan(item, need);
            if (plan.refused() && lying == 0) return new CompanionPlanRunner.Expansion(java.util.List.of(), plan.refusal());
            // The promise is what the chain really produces (one block of his own lava is one obsidian), never more. The errand's
            // own walk to the portal and back is no produce: the last step that gives the item is counted.
            int produced = 0;
            for (var step : plan.steps())
                if (!step.type().equals("nether_go") && !step.type().equals("nether_back")) produced = step.count();
            int promised = world == null ? need : Math.min(need, have + lying + produced);
            java.util.List<PlannedAction> steps = new java.util.ArrayList<>();
            // What lies about him of the thing goes first: the pickup claims it and walks to it, and the plan's own work is made
            // from the bag it left (a replan after the pickup drops the step it made needless).
            if (lying > 0) steps.add(new PlannedAction("pick_up", 0, Math.clamp(need - have, 1, 64), item));
            // A crown above every stand cell is climbed on soil he digs himself: the dirt for the column comes first, and
            // «дай земли» is left for a world with no soil about him (the owner, 18.11: «до листвы не достану — дай земли»
            // over dirt he could dig). Sized for the leaves the order will come at, not only the first: a stair that serves part
            // of a crown still needs the soil for the far leaves (19.11).
            int soil = dev.aicompanion.entity.CompanionLeaves.isLeaf(item)
                    ? dev.aicompanion.entity.CompanionLeaves.soilToDig(companion, level, item, Math.max(1, action.count() - dev.aicompanion.entity.CompanionLeaves.carried(companion))) : 0;
            // No gather left in the chain (the bag meets the order): the soil for a column is not dug for nothing.
            if (soil > 0 && !plan.steps().isEmpty()) steps.add(new PlannedAction("gather_dirt", 0, soil, ""));
            for (var step : plan.steps()) steps.add(new PlannedAction(step.type(), 0, step.count(), step.item()));
            steps.add(new PlannedAction("verify_item", 0, world == null ? asked : promised, check));
            return new CompanionPlanRunner.Expansion(java.util.List.copyOf(steps), null);
        });
    }

    /**
     * Why the leaves cannot be got, with the count he already holds: «У меня 15 из 16 — рядом листвы не вижу.» A leaf order short
     * of its count names what it did bring — every kind of leaf in the bag counted together — never a flat refusal over a bag
     * that already has most of it (the owner, 17.11).
     */
    private static String leavesRefusal(CompanionEntity companion, net.minecraft.server.level.ServerLevel level, int count) {
        boolean soil = dev.aicompanion.entity.CompanionLeaves.soilForACrown(companion, level);
        boolean tooHigh = !soil && dev.aicompanion.entity.CompanionLeaves.aboveAnyColumn(companion, level);
        int have = dev.aicompanion.entity.CompanionLeaves.carried(companion);
        if (have <= 0) return soil ? NO_SOIL_FOR_LEAVES : tooHigh ? TOO_HIGH_FOR_A_COLUMN : NO_LEAVES;
        String why = soil ? "до листвы не достану, дай земли."
                : tooHigh ? "до листвы не достану даже со столбом." : "рядом листвы не вижу.";
        return "У меня " + have + " из " + count + " — " + why;
    }

    /**
     * The one item a kind order takes («#minecraft:fences»): what he already carries of the kind answers first — the bag that
     * meets the order is the answer — then the member of the kind that stands in his search box, and only then a member the
     * chain can make of what he carries. Null when the game's tag names nothing.
     */
    private static String memberOf(CompanionEntity companion, String group, int count, boolean all) {
        java.util.List<net.minecraft.world.item.Item> members = dev.aicompanion.entity.CompanionItemLookup.members(group);
        if (members.isEmpty()) return null;
        // Every block of the kind is what an all-order wants: the bag is no answer there, the world is.
        if (!all && count > 0) for (var member : members) {
            String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(member).toString();
            if (companion.carriedCount(id) >= count) return id;
        }
        String standing = null;
        int most = 0;
        for (var member : members) {
            String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(member).toString();
            var seen = companion.obtainAvailable(id);
            if (seen != null && seen.count() > most) { most = seen.count(); standing = id; }
        }
        if (standing != null) return standing;
        // None of the kind about: a member the chain can make of what he carries, else the first of the kind.
        for (int at = 0; at < Math.min(members.size(), 16); at++) {
            String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(members.get(at)).toString();
            if (!companion.obtainPlan(id, Math.max(1, count)).refused()) return id;
        }
        return net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(members.getFirst()).toString();
    }

    /** The name the game shows for an item id, for a refusal that names it. */
    private static String itemName(String id) {
        var key = net.minecraft.resources.ResourceLocation.tryParse(id);
        var item = key == null ? null : net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(key).orElse(null);
        return item == null ? id : new net.minecraft.world.item.ItemStack(item).getHoverName().getString();
    }

    /** A new obtain order begins: the bag it starts with is no part of what it brings (CompanionBag.beginObtain). */
    @Override public CompletableFuture<Void> beginObtain(PlannedAction action) {
        return onServer(player -> {
            CompanionEntity companion = CompanionEvents.getOwnedCompanion(player);
            if (companion != null) companion.beginObtain(action.item());
            return null;
        });
    }

    @Override public CompletableFuture<Integer> carried(String item) {
        return onServer(player -> {
            CompanionEntity companion = CompanionEvents.getOwnedCompanion(player);
            return companion == null ? 0 : companion.carriedCount(item);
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

    /** Smelting waits for the recipe time on top of the preparation: ten seconds an item, so the server ends it first. */
    public static int limitSeconds(PlannedAction action) {
        if ("survey_terrain".equals(action.type())) return 12;
        if ("row_boat".equals(action.type())) return dev.aicompanion.entity.CompanionBoatCrossing.planLimitSeconds(action.item());
        // The construction deadline on the server is renewed by progress, even for builds that take over eleven minutes.
        if ("build_house".equals(action.type())) return 0;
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

    private CompletableFuture<CompanionActionResult> waitForMeal(long startTick) {
        if (cancelled()) return CompletableFuture.completedFuture(CompanionActionResult.cancelled("План отменён."));
        return onServer(player -> {
            CompanionEntity companion = CompanionEvents.getOwnedCompanion(player);
            if (companion == null) return CompanionActionResult.failed("Компаньон выгружен из мира.");
            CompanionActionResult outcome = companion.mealOutcome();
            if (outcome != null) return outcome;
            return player.level().getGameTime() - startTick >= MEAL_LIMIT_TICKS ? CompanionActionResult.timeout("Не успел доесть.") : (CompanionActionResult) null;
        }).thenCompose(result -> result == null ? pause(1).thenCompose(unused -> waitForMeal(startTick)) : CompletableFuture.completedFuture(result));
    }

    /** Server thread: the queue owns the parked batch at once, even if this poll's answer never arrives, and its note is in the snapshot before any cancel releases it. */
    private void parkedSeen(CompanionActionResult parked) {
        if (parked.evidence() != null) own(parked.evidence().workId());
        if (link != null) link.publish(server);
    }

    /**
     * A cancel can land right after the work parked its batch, or while it collected one: the result is still read once. A parked one
     * must not become nobody's; a collection cancelled on its way tells where the product stayed.
     */
    private CompletableFuture<CompanionActionResult> parkedBeforeCancel(long workId) {
        return onServer(player -> {
            CompanionEntity companion = CompanionEvents.getOwnedCompanion(player);
            CompanionActionResult result = companion == null ? null : companion.workResult(workId);
            if (result != null && result.status() == CompanionActionResult.Status.PARKED) parkedSeen(result);
            return result != null && (result.status() == CompanionActionResult.Status.PARKED || result.status() == CompanionActionResult.Status.CANCELLED)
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
        try {
            dev.aicompanion.entity.CompanionAgenda.requestStarted(player, companion, plan.stream().map(PlannedAction::type).toList());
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

    private record Sleeper(MinecraftServer server, int wakeTick, CompletableFuture<Void> wake) { }
    private record GuideWait(ServerPlayer player, ServerLevel level, int since) { }
    private record Dispatch(CompanionActionResult result, long workId, long tick, GuideWait guideWait) {
        Dispatch(CompanionActionResult result, long workId, long tick) { this(result, workId, tick, null); }
    }
    private record GatherState(boolean active, CompanionActionResult result) { }
}
