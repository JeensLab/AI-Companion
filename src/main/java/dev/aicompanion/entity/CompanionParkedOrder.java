package dev.aicompanion.entity;

import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionWorkCommands;
import dev.aicompanion.client.PlannedAction;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;

/**
 * The rest of a dig that an urgent order of the player (come, wait, protect) put aside, issue #105. He does the order; once he follows
 * the player again and is free, he digs what was left, once. A stop, a cancel or another work order but a hand-over drops it. The job that was
 * interrupted ends as always; what is left is server work without a task of its own.
 * <p>The same order in a plan of several steps puts the rest of the plan aside instead (deferred plan): it waits for «продолжай», with the
 * dig it was in, and is not kept in the save. It goes as the dig does: a stop, a cancel, another work order, another world.
 * The orders that only waited in the queue behind the dig or the plan wait for «продолжай» the same way.
 * <p>A dig asked for the player («наруби мне дров», a plan of the dig and its hand-over) is put aside as a dig of one step, the hand-over with it.
 */
final class CompanionParkedOrder {
    /**
     * {@code picked}: the pickup counter of the action when the rest was counted; what he picks up after that is no longer left to dig.
     * {@code mined}, {@code dropsBefore}: of an ore order, the blocks mined before the park and the drops carried at its start.
     * {@code give}: the hand-over that follows the dig, null when it is his own; with nothing left to dig only it is owed.
     */
    record Parked(String action, String item, int remaining, String location, String dimension, int picked, int mined, int dropsBefore, PlannedAction give) {
        /** An order for all the ore stays one: no number is left of it. */
        boolean all() { return remaining == PlannedAction.ALL_CARRIED; }
        Parked withGive(PlannedAction owed) { return new Parked(action, item, remaining, location, dimension, picked, mined, dropsBefore, owed); }
    }

    /** The rest of an order for all that has nothing left to dig: its plan drops the step. */
    private static final int DONE = -1;

    private static final Set<String> ACTIONS = Set.of("gather_stone", "gather_dirt", "gather_loose", "gather_wood", "mine_ore");
    private static final int MAX_REMAINING = 64;
    /** Ticks after the park before he resumes: the urgent order that caused it is on its way to the server (up to a second in play) and must find him free of the dig. */
    private static final int PARK_GRACE_TICKS = 60;
    /** Ticks before the orders in line are told as put aside: the rest of the plan before them comes up to a second later (its next poll). */
    private static final int LINE_ANNOUNCE_TICKS = 40;
    private final CompanionEntity owner;
    private Parked parked;
    /** The work this order was resumed as, whose end he tells; 0 when none. */
    private long resumedTask;
    /** The hand-over that follows {@link #resumedTask}; {@link #giving}: the one that task is. Put aside, either stays owed. */
    private PlannedAction owed, giving;
    /** Game time of the park; a loaded park has none to wait for. */
    private long parkedAt;
    /** The dig was put aside with a plan: it waits for «продолжай» and gives the plan's first step its count. */
    private boolean forPlan;
    /** The part of an order for all put aside that the next start of its ore goes on from. */
    private Parked carried;
    /** The last job ended unfinished and its task: told by «продолжай» until the next work order. Not kept in the save. */
    private String droppedJob;
    private long droppedTask;
    /** The rest of a plan put aside, and its world; null when none. */
    private List<PlannedAction> plan;
    private String planDimension;
    /** {@link #plan} as it was when orders that had only waited in the queue became its last {@link #inLine} steps: a rest that comes later goes before them. */
    private List<PlannedAction> lined;
    private int inLine;
    /** Game time of the «Отложил: …» line, a second after the last rest came, so the rests of one cancel are said once; 0 when none. */
    private long announceAt;
    /** A hand-over lifted a «стой» over the dig and leaves him following at its end: the dig waits for «продолжай» or «за мной». */
    private boolean waits;
    /** Counts the stops and the player's work orders: a rest of a plan that arrives after one of them is stale. */
    private long epoch;
    /** Set while a step of a plan with its own «продолжай» still to come is given ({@link #keep}). */
    private boolean keeping;
    /** The dig of that plan cut while another one was held: what is left of it, for its step in the rest of the plan. */
    private Parked cut;

    CompanionParkedOrder(CompanionEntity owner) { this.owner = owner; }
    private boolean enabled = true;
    boolean enabled() { return enabled; }
    void enable(boolean on) { enabled = on; }

    /** Whether {@link #park} would keep what an order stops now; asked before an order nobody gave (a player's respawn). */
    boolean canPark() {
        CompanionWork work = owner.work;
        return enabled && work.isActive() && !owner.errand.away() && parked == null
                && (restOf(work, false) != null || resumedTask == owner.activeWorkId() && (owed != null || giving != null));
    }

    /**
     * Puts the active job aside; false when there is none or it cannot be put aside (the caller then stops it as before). {@code forPlan}:
     * the job is a step of a plan whose rest is put aside too; it says nothing of its own and is not resumed by itself.
     */
    boolean park(boolean forPlan) {
        CompanionWork work = owner.work;
        // A dig of the errand's world is not put aside: what is left of it belongs to a world he is about to leave (a stop ends it).
        if (!enabled || !work.isActive() || owner.errand.away() || owner.goals.ownsWork(owner.activeWorkId()) || owner.autonomy.running()) return false;
        // One dig is held already, kept for a «продолжай» still to come: this one stays in its plan, with what is left of it.
        if (parked != null) {
            cut = forPlan ? restOf(work, true) : null;
            return false;
        }
        Parked rest = restOf(work, forPlan);
        PlannedAction give = resumedTask != owner.activeWorkId() ? null : owed != null ? owed : giving;
        if (give != null) rest = rest == null ? handOnly(give) : rest.withGive(give);
        if (rest == null) return false;
        String line = "Отложил " + work.jobName() + " — вернусь после.";
        // Set before the cancel: it keeps a result that is already there, and the task of the job reads this one.
        work.results.record(work.taskId, CompanionActionResult.cancelled(line));
        owner.noteDeed(line, false);
        parked = rest;
        owed = giving = null;
        this.forPlan = forPlan;
        waits = false;
        parkedAt = owner.level().getGameTime();
        owner.gathering.stopGathering();
        if (!forPlan) owner.autonomySay(line);
        return true;
    }

    /** What is left of the job, counted from the bag and the world as they are now; null for a job that is not put aside. */
    private Parked restOf(CompanionWork work, boolean forPlan) {
        boolean digging = owner.gatheringLogs || owner.gatheringDirt;
        String location = work.insideHouse ? "inside_house" : "near_player";
        return switch (work.job) {
            // A broken block is not resumed after a reload: the player asks again for the block he means.
            case BREAK, FOUNDATION -> null;
            case STONE -> rest("gather_stone", "", work.wantedStone - (owner.collectedStone() - work.stoneCollectedBefore), location, forPlan);
            case ORE -> {
                // While iron is got for its pickaxe the order's own ore and numbers wait in goalOre.
                boolean iron = work.goalOre != null;
                // Not requestedItem: it holds the pickaxe once one was made for the order.
                String item = "minecraft:" + (iron ? work.goalOre : work.ore).key() + "_ore";
                int wanted = iron ? work.goalOreWanted : work.oreWanted, mined = iron ? work.goalOreMined : work.oreMined;
                // A numbered order resumes its whole number from the blocks already mined and the drops base it began with:
                // the stock counts once, and a promise short of the order can still grow back to the number asked.
                if (wanted != CompanionOreMining.ALL) {
                    int total = work.oreRequested > 0 ? work.oreRequested : wanted + mined;
                    yield new Parked("mine_ore", item, Math.min(total, MAX_REMAINING), location, dimension(),
                            owner.planProgress("mine_ore"), mined, iron ? work.goalOreDropsBefore : work.oreDropsBefore, null);
                }
                // All of it mined, the bag full or the end decided: only the way up and the bench are left. Alone the order ends as it
                // would; in a plan its step goes.
                boolean over = work.phase == CompanionWork.Phase.PACK || !iron && work.oreDone;
                yield over && !forPlan ? null : new Parked("mine_ore", item, over ? DONE : PlannedAction.ALL_CARRIED, location, dimension(),
                        owner.planProgress("mine_ore"), mined, iron ? work.goalOreDropsBefore : work.oreDropsBefore, null);
            }
            // While soil for a support is dug the logs still wanted wait aside.
            case WOOD -> rest("gather_wood", work.requestedItem, owner.supportSoilTask ? owner.savedWoodRemaining : digging ? owner.logsRemaining : 0,
                    location, forPlan && digging);
            case DIRT -> rest(work.ground.isLoose() ? "gather_loose" : "gather_dirt", work.ground.id(),
                    digging ? owner.logsRemaining : work.phase == CompanionWork.Phase.SHOVEL ? work.requestedCount : 0, location, forPlan && digging);
            case CRAFT, STORE, TAKE, PLACE_CHEST, HOUSE, COME, HUNT, GIVE, SMELT, GAME, SORT, PEN, BREED, SCOUT, TRADE, FARM, EXPEDITION, COURSE, GUIDE, CAVE_EXIT, ROW, SURVEY, WATER, OBSIDIAN, PORTAL, COBBLE_GEN, GOLEM, PICK_UP, PLACE, GRIND, SMITH, COMPOST, BLOCK, CHORE, ERRAND, PET, HORSE, BREW, SLEEP -> null;
        };
    }

    /** {@code done}: with nothing left the dig is still put aside, so that its plan drops the step and the hand-over stays. */
    private Parked rest(String action, String item, int remaining, String location, boolean done) {
        if (remaining < 1 && !done) return null;
        return new Parked(action, item, remaining < 1 ? DONE : Math.min(remaining, MAX_REMAINING), location, dimension(), owner.planProgress(action), 0, 0, null);
    }

    /** Nothing left to dig, the hand-over still owed. */
    private Parked handOnly(PlannedAction give) {
        return new Parked("give_items", give.item(), DONE, "near_player", dimension(), -1, 0, 0, give);
    }

    /**
     * The part of an ore order put aside that the next start of its ore goes on from, once; null when there is none.
     * Any ore order that starts ends the wait for it.
     */
    Parked takeCarried(String item) {
        Parked part = carried == null || !carried.item().equals(item) || !carried.dimension().equals(dimension()) ? null : carried;
        carried = null;
        return part;
    }

    /** What is left to dig now: the rest counted at the park less what he has picked up since (a drop that lay on the ground at the order). */
    private int leftOf(Parked rest) {
        int now = owner.planProgress(rest.action());
        return rest.remaining() - (now < 0 ? 0 : Math.max(0, now - rest.picked()));
    }

    private String dimension() { return owner.level().dimension().location().toString(); }

    void tick() {
        if (owner.work.brewing.dueAfterLoad()) {
            CompanionActionResult brew = resumeBrew();
            if (brew != null && !brew.success()) owner.autonomySay(brew.message(), false);
        }
        if (resumedTask != 0 && !owner.work.isActive()) tellEnd();
        // The rest of a dig belongs to the world it was made in: a summon, a portal or a save loaded elsewhere drops it, silently.
        if (parked != null && (!enabled || !parked.dimension().equals(dimension()))) parked = null;
        if (plan != null && (!enabled || !planDimension.equals(dimension()))) plan = null;
        if (announceAt != 0 && owner.level().getGameTime() >= announceAt) {
            if (plan != null) owner.autonomySay("Отложил: " + CompanionDialogue.describeAll(plan) + ". Скажи «продолжай» — доделаю.", false);
            announceAt = 0;
        }
        if (parked != null && !forPlan && !waits && free()) resume();
    }

    /** An order of the player as the autonomy hears it; {@code halted}: it finds him standing after «стой». */
    void heard(String action, boolean halted) {
        if (halted && "give_items".equals(action)) waits = true;
        else if ("follow".equals(action)) waits = false;
    }

    /** Every hold ends in following the player, so this is also what «за мной», the end of a walk to the player and of a guard mean. */
    private boolean free() {
        return owner.level().getGameTime() - parkedAt >= PARK_GRACE_TICKS && owner.isFollowing() && !owner.isProtecting()
                && !owner.hasActiveWorkOrder() && owner.canWorkNow() && !owner.isSelfRescuing() && owner.getTarget() == null
                && owner.getOwnerPlayer() != null && !owner.deathTrip.active() && !owner.newYear.active() && !owner.autonomy.running() && !goalHoldsHim()
                && !CompanionAgenda.suppressesDeeds(owner);
    }

    /** A goal that is running owns him; one that waits for the player (paused, blocked, unsupported) does not hold the rest back. */
    private boolean goalHoldsHim() {
        CompanionGoals.State state = owner.goals.state();
        return state == CompanionGoals.State.ACTIVE || state == CompanionGoals.State.PAUSED_COMBAT;
    }

    /** He takes the dig up again: the orders that waited behind it are not replaced by it, as they are by a new order of the player. */
    CompanionActionResult resume() {
        if (forPlan) return takeUp(); // a dig of the plan itself: taken up alone, it takes the place of the plan
        List<PlannedAction> behind = plan;
        plan = null;
        CompanionActionResult result = takeUp();
        plan = behind;
        return result;
    }

    /** «Продолжай»: the rest put aside, or else the later broken off of the walk he led and the brew. */
    CompanionActionResult resumeOrWalk() {
        CompanionActionResult rest = resume();
        // Only the refusal of a smelt left in a furnace with smelting switched off is passed over: it must not hold back a brew, a walk or a goal.
        if (rest != null && rest.status() == CompanionActionResult.Status.FAILED && CompanionFurnaceBatches.SMELT_OFF_REFUSAL.equals(rest.message())) rest = null;
        if (rest != null) return rest;
        boolean brewLast = owner.work.brewing.brokenAt() > owner.work.course.memory.brokenAt();
        if (brewLast) rest = resumeBrew();
        if (rest == null) rest = owner.work.course.memory.resume();
        return rest != null || brewLast ? rest : resumeBrew();
    }

    void dropped(String job, long task) { droppedJob = job; droppedTask = task; }

    /** «Продолжай» with nothing put aside: a job dropped for good («стоп») is named, so the player can ask for it anew. */
    CompanionActionResult resumeDropped() {
        return droppedJob == null || droppedTask != owner.work.taskId ? owner.goals.resume()
                : CompanionActionResult.failed("Доделывать нечего: я прервал " + droppedJob + " совсем. Попроси ещё раз — сделаю.");
    }

    /** A brew broken off by «стоп» or an urgent order: its end is said as of a resumed dig. */
    private CompanionActionResult resumeBrew() {
        CompanionActionResult result = owner.work.brewing.resume();
        if (result == null || !result.success()) return result;
        resumedTask = owner.activeWorkId();
        owed = giving = null;
        owner.autonomySay("Продолжаю варить зелья.", false);
        return result;
    }

    /** Starts the rest as a new order, once: the record is consumed first, a second park stores what is then left. */
    private CompanionActionResult takeUp() {
        if (parked == null) return collectOrphan(true, "");
        if (owner.hasActiveWorkOrder()) return CompanionActionResult.blocked(CompanionActionResult.BUSY);
        Parked rest = parked;
        parked = null;
        int left = leftOf(rest);
        if (left < 1 && !rest.all()) {
            if (rest.give() != null) {
                CompanionActionResult given = handOver(rest.give());
                if (given == null) given = CompanionActionResult.ok(PlannedAction.noneLeft(CompanionWork.itemName(rest.give().item())));
                owner.autonomySay(given.success() ? "Несу тебе, что добыл." : given.message(), false);
                return given;
            }
            String line = "Отложенную " + name(rest, false) + " уже не нужно: остаток подобрал по дороге.";
            owner.autonomySay(line, false);
            return CompanionActionResult.ok(line);
        }
        carried = "mine_ore".equals(rest.action()) ? rest : null;
        CompanionActionResult result = owner.startWork(rest.action(), rest.item(), left, rest.location());
        if (!result.success()) {
            carried = null;
            owner.autonomySay(result.message(), false);
            if (rest.give() != null) handOver(rest.give()); // what is dug already is still the player's
            return result;
        }
        resumedTask = owner.activeWorkId();
        owed = rest.give();
        giving = null;
        String line = "Возвращаюсь к " + name(rest, true) + (rest.all() ? "." : ", осталось " + left + ".");
        owner.autonomySay(line, false);
        return CompanionActionResult.accepted(line);
    }

    /**
     * No dig is put aside, but a smelt that a «стой» left in his furnaces is: «продолжай» or «забери своё железо» sends him for it.
     * Null when there is none. {@code tell}: he says the end himself, as of a resumed dig; a plan's collect step reports it on its own.
     * {@code output}: the product the player named, empty for any.
     */
    CompanionActionResult collectOrphan(boolean tell, String output) {
        long batch = owner.level() instanceof net.minecraft.server.level.ServerLevel level ? owner.batches().orphanHere(level, output) : -1;
        if (batch < 0) return null;
        if (!owner.batches().on()) return CompanionActionResult.failed(CompanionFurnaceBatches.SMELT_OFF_REFUSAL);
        if (owner.hasActiveWorkOrder()) return CompanionActionResult.blocked(CompanionActionResult.BUSY);
        CompanionActionResult result = owner.startWork("collect_smelt", String.valueOf(batch), 1);
        if (!result.success()) return result;
        String line = "Схожу заберу из печи то, что там плавилось.";
        if (tell) { resumedTask = owner.activeWorkId(); owed = giving = null; owner.autonomySay(line, false); }
        return CompanionActionResult.accepted(line);
    }

    private void tellEnd() {
        // On a column there is no result yet and no new order starts: the end and its hand-over wait for him to be down.
        if (owner.temporaryPillar.isActive() || owner.temporaryPillar.isRecovering()) return;
        CompanionActionResult result = owner.work.taskResult(resumedTask);
        PlannedAction give = owed;
        resumedTask = 0;
        owed = giving = null;
        if (result == null || result.status() == CompanionActionResult.Status.CANCELLED) return;
        // The hand-over follows, also of less than was asked: then he says why it is short. The hand-over's own end he tells too.
        CompanionActionResult given = give == null ? null : handOver(give);
        if (given == null || !result.success()) owner.autonomySay(result.message(), false);
        if (given != null && !given.success()) owner.autonomySay(given.message(), false);
    }

    /** The hand-over owed, counted as the plan counts it ({@link PlannedAction#JUST_MADE}): what came since the order. Null: nothing did. */
    private CompanionActionResult handOver(PlannedAction give) {
        int count = give.count() >= PlannedAction.JUST_MADE ? give.count()
                : owner.leftForPlayer(give.item(), owner.carriedCount(give.item()) - (PlannedAction.JUST_MADE - 1 - give.count()));
        if (give.count() < PlannedAction.JUST_MADE && count <= 0) return null;
        CompanionActionResult result = owner.startWork("give_items", give.item(), count);
        if (result.success()) { resumedTask = owner.activeWorkId(); giving = give; owed = null; }
        return result;
    }

    void drop() { parked = carried = cut = null; plan = null; owed = giving = null; epoch++; owner.meals.drinking.drop(); }

    /** «Добудь угля, потом продолжай»: the work order given meanwhile does not replace what is put aside; it waits for the word. */
    void keep(boolean keep) { keeping = keep; }

    boolean hasRest() { return parked != null || plan != null; }
    boolean hasDig() { return parked != null; }

    long epoch() { return epoch; }

    /** The orders that waited in the queue when an urgent one came, in their turn. */
    void deferLine(List<PlannedAction> orders) {
        if (!enabled) return;
        addLine(orders);
        planDimension = dimension();
        announceAt = owner.level().getGameTime() + LINE_ANNOUNCE_TICKS;
    }

    /** {@link #deferPlan}, ahead of the orders that only waited behind the plan. */
    void deferCut(List<PlannedAction> rest, long token) {
        if (plan == null || plan != lined) { deferPlan(rest, token); return; }
        int before = plan.size() - inLine;
        List<PlannedAction> orders = plan.subList(before, plan.size());
        plan = before == 0 ? null : plan.subList(0, before);
        deferPlan(rest, token);
        addLine(orders);
    }

    private void addLine(List<PlannedAction> orders) {
        List<PlannedAction> steps = new ArrayList<>(plan == null ? List.of() : plan);
        steps.addAll(orders);
        plan = lined = List.copyOf(steps);
        inLine = orders.size();
    }

    /** The step of a dig put aside: the first of its kind and item, else of its kind; -1 with none. */
    private static int stepOf(List<PlannedAction> steps, Parked dig) {
        int kind = -1;
        for (int at = 0; at < steps.size(); at++) {
            PlannedAction step = steps.get(at);
            if (!step.type().equals(dig.action())) continue;
            if (step.item().equals(dig.item())) return at;
            if (kind < 0) kind = at;
        }
        return kind;
    }

    /** A dig put aside on its own leads the orders that waited behind it, also when he has taken it up again himself; {@link #takePlan} gives it its count. */
    private void digFirst(List<PlannedAction> steps) {
        boolean digging = resumedTask != 0 && resumedTask == owner.activeWorkId() && park(true);
        if (!digging && (parked == null || forPlan)) return;
        if (parked.give() != null) { // with its hand-over, after what is left of the dig
            int left = leftOf(parked);
            steps.addFirst(parked.give());
            if (left > 0 || parked.all()) {
                steps.addFirst(new PlannedAction(parked.action(), 0, left, parked.item(), "auto", parked.location()));
                carried = "mine_ore".equals(parked.action()) ? parked : null;
            }
            parked = null;
            return;
        }
        forPlan = true;
        steps.addFirst(digStep());
    }

    private PlannedAction digStep() { return new PlannedAction(parked.action(), 0, parked.remaining(), parked.item(), "auto", parked.location()); }

    /**
     * The rest of a plan an urgent order cut ({@code token}: {@link #epoch()} when the cancel reached the server); kept for «продолжай».
     * The same cancel may cut several plans (one at its furnace, one on the slot): their rests are kept one after another.
     * A rest that is one «всё» smelt whose chain goes on in a batch of his is not kept: the batch is that order now, he collects it
     * and goes on, and «продолжай» sends him for it as for any batch of his.
     */
    void deferPlan(List<PlannedAction> rest, long token) {
        if (rest.isEmpty()) carried = null; // a resumed plan that is over: a part its ore step never took is nobody's
        if (!enabled || token != epoch || rest.isEmpty() || keptWithGift(rest)) return;
        String raw = rest.size() == 1 ? everythingOf(rest.getFirst()) : null;
        if (raw != null && owner.batches().chainOf(raw) != null) return;
        List<PlannedAction> kept = new ArrayList<>(plan == null ? List.of() : plan);
        List<PlannedAction> added = new ArrayList<>(rest);
        if (cut != null) {
            int at = stepOf(added, cut);
            if (at >= 0 && cut.remaining() == DONE) added.remove(at);
            else if (at >= 0) {
                PlannedAction step = added.get(at);
                added.set(at, new PlannedAction(step.type(), step.seconds(), cut.remaining(), step.item(), step.slot(), step.location()));
                if ("mine_ore".equals(cut.action())) carried = cut;
            }
            cut = null;
        }
        kept.addAll(added);
        // A dig that had nothing left to do when the plan was cut: its step goes now, and is not told as put aside.
        int done = forPlan && parked != null && parked.remaining() == DONE ? stepOf(kept, parked) : -1;
        if (done >= 0) { kept.remove(done); parked = null; forPlan = false; }
        if (kept.isEmpty()) return;
        plan = List.copyOf(kept);
        planDimension = dimension();
        announceAt = owner.level().getGameTime() + 20;
    }

    /**
     * A dig for the player cut short, or only its hand-over left: it comes back by itself and is saved as a dig of one step is, instead of
     * waiting for «продолжай» as the rest of a plan does. A longer plan is left as it is.
     */
    private boolean keptWithGift(List<PlannedAction> rest) {
        PlannedAction give = rest.getLast();
        if (rest.size() > 2 || !"give_items".equals(give.type())) return false;
        if (rest.size() == 1) {
            // Under way the step holds the number already («отдать 6»): the same hand-over.
            if (parked != null || !"auto".equals(give.slot()) || !dug(give.item())) return false; // another dig put aside keeps its place
            parked = handOnly(give);
            waits = false;
            parkedAt = owner.level().getGameTime();
        } else {
            PlannedAction dig = rest.getFirst();
            PlannedAction its = ACTIONS.contains(dig.type()) ? CompanionWorkCommands.gift(dig.type(), dig.item()) : null;
            if (its == null || !its.item().equals(give.item()) || parked == null || !parked.action().equals(dig.type())) return false;
            parked = parked.withGive(give);
        }
        forPlan = false;
        owner.autonomySay("Отложил " + name(parked, false) + " — вернусь после.", false);
        return true;
    }

    /** Whether a dig brings this item: what «наруби мне», «накопай мне», «добудь мне» hand over. */
    private static boolean dug(String item) {
        CompanionGround ground = CompanionGround.of(item);
        return "logs".equals(item) || "stone".equals(item) || ground != null && ground.isLoose()
                || java.util.Arrays.stream(CompanionOre.Kind.values()).anyMatch(kind -> BuiltInRegistries.ITEM.getKey(kind.drop).toString().equals(item));
    }

    /**
     * «Продолжай»: the rest of the plan put aside, once; empty when none. The dig he was in goes on with what is left of it (nothing left:
     * the step goes), a smelt left in the furnace is collected by its product while it is still his orphan here. A «всё» collection, or
     * a «всё» smelt that leads the rest, is first of all the batch that carries its chain on, which takes the bag too; with none, what
     * the bag holds is smelt, also on a second cut, when the step already names the product; with an empty bag a smelt that leads the
     * rest collects what is left of it in a furnace, or is done.
     */
    List<PlannedAction> takePlan(boolean withOrder) {
        // An isolated dig normally resumes on its own. In a combined order the queue must wait for its real outcome.
        // In a combined order a dig already taken up runs outside the queue too: it becomes the plan's step again.
        boolean taken = resumedTask != 0 && resumedTask == owner.activeWorkId();
        if (plan == null && (!withOrder || owner.goals.outstanding() || parked == null && !taken)) return List.of();
        // His «стой» ends with the word itself: the first step of the rest may be one that lifts no halt (a smelt to collect).
        owner.autonomy().playerOrder("goal_resume");
        List<PlannedAction> steps = new ArrayList<>(plan == null ? List.of() : plan);
        plan = null;
        digFirst(steps);
        if (parked != null && forPlan) {
            // Smelts to collect, or the rest of another plan the same «стой» cut, may come before the dig's step.
            int at = stepOf(steps, parked);
            PlannedAction first = at >= 0 ? steps.get(at) : null;
            if (first != null) {
                int left = leftOf(parked);
                if (left < 1 && !parked.all()) steps.remove(at);
                else {
                    steps.set(at, new PlannedAction(first.type(), first.seconds(), left, first.item(), first.slot(), first.location(), first.interrupted(), first.continuation()));
                    carried = "mine_ore".equals(parked.action()) ? parked : null;
                }
            }
            parked = null;
            forPlan = false;
        }
        var batches = owner.batches().summaries();
        for (int i = steps.size() - 1; i >= 0; i--) {
            PlannedAction step = steps.get(i);
            String raw = everythingOf(step);
            boolean smelt = "smelt_items".equals(step.type()), numbered = "collect_smelt".equals(step.type()) && step.item().matches("\\d+");
            // Only the smelt that leads the rest goes by the furnaces and the bag as they are now: a later one may get its raw material from those before.
            if (smelt ? raw == null || i > 0 : raw == null && !numbered) continue;
            String output = raw == null ? null : owner.batches().chainOf(raw);
            // A batch number is not yet turned into its product.
            if (output == null && !smelt)
                output = orphanOutput(batches, batch -> (numbered ? String.valueOf(batch.id()) : batch.output()).equals(step.item()));
            boolean bag = output == null && raw != null && carriesRaw(raw);
            if (output == null && smelt && !bag) output = orphanOutput(batches, batch -> raw.equals(batch.input()) || raw.equals(batch.output())
                    || CompanionGame.ANY_MEAT.equals(raw) && CompanionGame.Kind.of(batch.input()) != null);
            if (output != null) steps.set(i, new PlannedAction("collect_smelt", 0, step.count(), output, raw != null ? raw : step.slot()));
            else if (!bag) steps.remove(i);
            else if (!smelt) steps.set(i, new PlannedAction("smelt_items", 0, PlannedAction.WHOLE_STOCK, raw));
        }
        if (!steps.isEmpty()) owner.autonomySay("Продолжаю: " + CompanionDialogue.describeAll(steps) + ".", false);
        return List.copyOf(steps);
    }

    /** Any work order but the walk to the player, a hand-over and a fight replaces the rest: said once, in one line, not kept for later. */
    void replacedBy(String action) {
        // Only a player's work order replaces it: a step of a goal or a deed of his own leaves it for later.
        if (action.equals("come") || action.equals("enter_room") || action.equals("hunt_mobs") || action.equals("collect_smelt") || action.equals("give_items")
                || CompanionEvents.goalDispatching() || owner.autonomy.running()) return;
        // «Продолжай» said beside this order is still to come.
        if (keeping) {
            waits = true;
            return;
        }
        epoch++;
        owed = giving = null;
        List<PlannedAction> gone = new ArrayList<>(plan == null ? List.of() : plan);
        if (parked != null && (plan == null || !forPlan)) {
            if (parked.give() != null) gone.addFirst(parked.give());
            if (parked.give() == null || leftOf(parked) > 0 || parked.all()) gone.addFirst(digStep());
        }
        plan = null;
        parked = null;
        if (!gone.isEmpty()) owner.autonomySay("Отложенное отменяю: " + CompanionDialogue.describeAll(gone) + ".", false);
    }

    /** The raw material of a «всё» smelt step, or of the collection that stands for one (in its slot); null for any other step. */
    private static String everythingOf(PlannedAction step) {
        if (step.count() != PlannedAction.WHOLE_STOCK) return null;
        if ("smelt_items".equals(step.type())) return step.item();
        return "collect_smelt".equals(step.type()) && !"auto".equals(step.slot()) ? step.slot() : null;
    }

    /** The product of his first orphan batch that {@code wanted} accepts; null when none does. */
    private static String orphanOutput(List<CompanionFurnaceBatches.Summary> batches, java.util.function.Predicate<CompanionFurnaceBatches.Summary> wanted) {
        return batches.stream().filter(batch -> batch.orphan() && wanted.test(batch)).map(CompanionFurnaceBatches.Summary::output).findFirst().orElse(null);
    }

    /** Whether the bag holds raw material of a «всё» smelt ({@code raw}: its item, or any meat). */
    private boolean carriesRaw(String raw) {
        if (!(owner.level() instanceof net.minecraft.server.level.ServerLevel level)) return false;
        var carried = owner.work.items.carriedItems();
        var recipe = CompanionSmelting.resolve(level, raw, carried);
        return recipe != null && CompanionSmelting.count(carried, recipe.input()) > 0;
    }

    /** The refusal of a second work order: it names the deed he finishes first; with the setting off it is the plain refusal as before. */
    String refusal() {
        if (!enabled) return "Сначала нужно завершить или отменить текущую работу.";
        String deed = owner.work.isActive() ? owner.work.jobName()
                : owner.gatheringLogs ? "рубку дерева" : owner.gatheringDirt ? "добычу " + owner.gathering.ground.genitive() : "спуск с опоры";
        return "Погоди, доделаю " + deed + " — потом.";
    }

    /** «добычу камня» ({@code toward} false) or «добыче камня» (after «к»). */
    private static String name(Parked rest, boolean toward) {
        String dig = toward ? "добыче " : "добычу ";
        return switch (rest.action()) {
            case "give_items" -> toward ? "выдаче" : "выдачу";
            case "gather_stone" -> dig + "камня";
            case "gather_wood" -> toward ? "рубке дерева" : "рубку дерева";
            case "mine_ore" -> dig + "руды «" + CompanionOre.Kind.of(rest.item()).oreName + "»";
            default -> dig + (CompanionGround.of(rest.item()) == null ? CompanionGround.SOIL : CompanionGround.of(rest.item())).genitive();
        };
    }

    void save(CompoundTag tag) {
        tag.putBoolean("UrgentOrder", enabled);
        // A dig put aside with a plan goes with the plan, which is not saved: after a reload it must not come back on its own.
        if (parked == null || forPlan) return;
        int left = Math.min(leftOf(parked), MAX_REMAINING);
        if (left < 1 && !parked.all()) {
            if (parked.give() == null) return;
            left = DONE;
        }
        if (parked.give() != null) {
            tag.putString("ParkedGiveItem", parked.give().item());
            tag.putInt("ParkedGiveCount", parked.give().count());
        }
        tag.putString("ParkedAction", parked.action());
        tag.putBoolean("ParkedWaits", waits);
        tag.putString("ParkedItem", parked.item());
        tag.putInt("ParkedCount", left);
        tag.putString("ParkedLocation", parked.location());
        tag.putString("ParkedDimension", parked.dimension());
        if (parked.all() || "mine_ore".equals(parked.action())) {
            tag.putInt("ParkedMined", parked.mined());
            tag.putInt("ParkedDropsBefore", parked.dropsBefore());
        }
    }

    /** A save from before this existed has none of the tags: nothing is parked. */
    void load(CompoundTag tag) {
        enabled = !tag.contains("UrgentOrder") || tag.getBoolean("UrgentOrder");
        parked = carried = null;
        resumedTask = 0;
        owed = giving = null;
        waits = tag.getBoolean("ParkedWaits");
        String action = tag.getString("ParkedAction");
        int count = tag.getInt("ParkedCount");
        String item = tag.getString("ParkedItem");
        boolean all = count == PlannedAction.ALL_CARRIED && tag.contains("ParkedCount") && action.equals("mine_ore");
        PlannedAction give = tag.contains("ParkedGiveItem")
                ? new PlannedAction("give_items", 0, tag.getInt("ParkedGiveCount"), tag.getString("ParkedGiveItem")) : null;
        boolean handOnly = give != null && count == DONE && (ACTIONS.contains(action) || action.equals("give_items"));
        boolean known = (handOnly || ACTIONS.contains(action) && (all || count >= 1 && count <= MAX_REMAINING))
                && (!action.equals("mine_ore") || CompanionOre.Kind.of(item) != null);
        // A save from before the dimension was kept is taken as made here.
        String dimension = tag.contains("ParkedDimension") ? tag.getString("ParkedDimension") : dimension();
        if (known) {
            // A save from before a numbered ore order kept its mined count has no drops base: it resumes as a fresh count.
            boolean ore = "mine_ore".equals(action);
            int dropsBefore = tag.contains("ParkedDropsBefore") ? tag.getInt("ParkedDropsBefore") : ore ? -1 : 0;
            parked = new Parked(action, item, count, tag.getString("ParkedLocation"), dimension, owner.planProgress(action),
                    tag.getInt("ParkedMined"), dropsBefore, give);
        }
        parkedAt = owner.level().getGameTime() - PARK_GRACE_TICKS;
    }
}
