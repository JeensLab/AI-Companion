package dev.aicompanion.entity;

import dev.aicompanion.CompanionDiagnostics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/** Smelts handed over to their furnaces: the companion is free meanwhile and collects the batch when it is done. One per companion, saved with him. */
public final class CompanionFurnaceBatches {
    public enum Status { WAITING, READY, LOST }
    /** {@code nearest}: the open furnace closest to the companion in his dimension, or null; null with {@code here} true means none is left. */
    public record State(Status status, int ready, int total, BlockPos nearest, boolean orphan, boolean here) { }
    /**
     * A batch as the queue sees it: item ids and the note that names where the leftovers are. {@code further}: a later round of a «всё»
     * smelt. {@code inBag}: how many of the product he carries. {@code here}: its furnaces are in his dimension.
     */
    public record Summary(long id, String input, String output, String note, boolean orphan, boolean further, int inBag, boolean here) { }

    /** The snapshot names this many batches (and furnaces per batch); the rest is only counted. */
    private static final int AI_MAX_LISTED = 3;
    /** Less than this left on the clock and standing by is cheaper than a trip back. */
    static final int PARK_MIN_TICKS = 400;
    /** Walking pace for the deadline of a collection: generous, a trip back is no race. */
    private static final int COLLECT_TICKS_PER_BLOCK = 8;
    private static final int REFUEL_ALLOWANCE_TICKS = 20 * 180;
    /** A collection that ends with product still in the furnaces this many times is given up: the leftovers are named and the furnaces freed. */
    private static final int MAX_COLLECT_FAILURES = 3;

    static final class Batch {
        final long id;
        final ResourceKey<Level> dimension;
        final CompanionSmelting.Recipe recipe;
        final int requestedCount, smeltCount;
        final boolean smeltAll, whole, mixedMeat, furnacesShort;
        final int mixedCooked, mixedKinds, tookEarlier, goneEarlier, burntEarlier;
        final Set<Item> mixedInputs;
        /** The «всё» chain is over (a stop, a cancel, a failure): what is in the furnaces is collected, nothing more is loaded. */
        boolean lastRound;
        /** He began this smelt on his own; a batch of the player's order is an orphan too once that order is cut, but not his to drop. */
        boolean ownChain;
        final List<CompanionWork.Lot> lots;
        final Set<CompanionWork.Lot> settled = new HashSet<>();
        Status status = Status.WAITING;
        boolean orphan;
        /** Taken up by the companion himself (it was an orphan when the collection began): the end of that collection is his to judge, not a plan's. */
        boolean ownCollect;
        int failures;
        /** What the runner reads for the parked work, however many orders came after it. */
        CompanionActionResult parked;

        Batch(long id, ResourceKey<Level> dimension, CompanionWork w, List<CompanionWork.Lot> lots) {
            this.id = id; this.dimension = dimension; this.recipe = w.smelt; this.lots = lots;
            // The loaded lots are the batch: what is still in the bag of a round half loaded is a later load, not part of it.
            requestedCount = w.requestedCount; smeltCount = lots.stream().mapToInt(lot -> lot.count).sum(); smeltAll = w.smeltAll; whole = w.whole; mixedMeat = w.mixedMeat; lastRound = w.lastRound; ownChain = w.ownChain;
            furnacesShort = w.furnacesShort; mixedCooked = w.mixedCooked; mixedKinds = w.mixedKinds; tookEarlier = w.tookEarlier; mixedInputs = new HashSet<>(w.mixedInputs);
            goneEarlier = w.goneEarlier; burntEarlier = w.burntEarlier;
        }
        Batch(long id, ResourceKey<Level> dimension, CompanionSmelting.Recipe recipe, int requestedCount, int smeltCount, boolean smeltAll, boolean whole, boolean mixedMeat,
              boolean furnacesShort, int mixedCooked, int mixedKinds, int tookEarlier, int goneEarlier, int burntEarlier, Set<Item> mixedInputs, List<CompanionWork.Lot> lots) {
            this.id = id; this.dimension = dimension; this.recipe = recipe; this.lots = lots;
            this.requestedCount = requestedCount; this.smeltCount = smeltCount; this.smeltAll = smeltAll; this.whole = whole; this.mixedMeat = mixedMeat;
            this.furnacesShort = furnacesShort; this.mixedCooked = mixedCooked; this.mixedKinds = mixedKinds; this.tookEarlier = tookEarlier; this.mixedInputs = mixedInputs;
            this.goneEarlier = goneEarlier; this.burntEarlier = burntEarlier;
        }
        boolean further() { return whole && mixedCooked + tookEarlier + goneEarlier > 0; }
        /** Only product is left in his furnaces ({@link #keepLeftover}): nothing cooks there. */
        boolean leftover() { return lots.stream().allMatch(lot -> lot.productOnly); }
        Status evaluate() {
            List<CompanionWork.Lot> live = lots.stream().filter(lot -> lot.loaded && !lot.emptied).toList();
            if (live.stream().allMatch(lot -> lot.gaveUp)) return Status.LOST;
            return live.stream().allMatch(lot -> lot.gaveUp || settled.contains(lot)) ? Status.READY : Status.WAITING;
        }
    }

    private static final String STATUS_PREFIX = "Жарится «";
    /** Refusal of smelting work while the player's «Плавить и готовить в печах» switch is off. */
    static final String SMELT_OFF_REFUSAL = "Плавка у меня выключена в настройках.";
    /** What a save may bring back: more is a damaged or hand-edited file, and every lot holds a chunk ticket. */
    public static final int MAX_BATCHES = 32;
    public static final int MAX_LOTS = 16;

    private final CompanionEntity owner;
    private final Map<Long, Batch> batches = new LinkedHashMap<>();
    private long parkableId = -1;
    /** The parkable work is a deed of his own: its batch has no queue behind it, so it is his from the moment it parks. */
    private boolean parkableIsDeed;
    /** The batch whose lots the collecting work holds right now; it is not in {@code batches} meanwhile but is still saved and given back. */
    private Batch inFlight;
    /** What a batch lost on reading has to tell the player, said once he is there to hear it. */
    private final List<String> lostNotes = new ArrayList<>();
    /** Whether the request queue holds a request, running or waiting its turn: he does not go for orphans then. Read on the server thread. */
    private BooleanSupplier queueBusy = () -> false;
    /** The player's switch «Плавить и готовить в печах». */
    private boolean on = true;

    CompanionFurnaceBatches(CompanionEntity owner) { this.owner = owner; }

    /** The player's switch for smelting, its orders and its automatic collection, sent by the client like the others. */
    public static void setOn(CompanionEntity c, boolean on) { c.batches.on = on; }

    /** Whether smelting and its collection are allowed at all. */
    boolean on() { return on; }

    public void queueBusy(BooleanSupplier busy) { queueBusy = busy; }

    /** Only a work marked by whoever manages the orders may park; a direct order keeps standing at its furnaces. */
    void markParkable(long workId) { parkableId = workId; parkableIsDeed = false; }

    /** A deed of his own may park too; the batch it leaves is an orphan, collected by the same path as any other. */
    void markDeedParkable(long workId) { parkableId = workId; parkableIsDeed = true; }

    /** Hands a long wait to a batch: true when the work was parked and has nothing more to do. */
    boolean parkIfLong(CompanionWork w, ServerLevel level) {
        // A building waits for its glass: parked, the order would end with the smelt's success for its own.
        if (w.ironPrep || w.job == CompanionWork.Job.HOUSE || parkableId != w.taskId) return false;
        List<CompanionWork.Lot> open = w.lots.stream().filter(CompanionWork.Lot::open).toList();
        long remaining = 0;
        for (CompanionWork.Lot lot : open) {
            AbstractFurnaceBlockEntity oven = CompanionFurnaceReader.oven(level, lot);
            // A smoker or blast furnace cooks in half the furnace's time.
            if (oven != null) remaining = Math.max(remaining, (long) CompanionFurnaceReader.left(w.smelt, oven) * w.smelt.cookTicks() / (CompanionFurnaceReader.fast(level, lot.pos) ? 2 : 1));
        }
        if (remaining <= PARK_MIN_TICKS) return false;
        Batch batch = new Batch(w.taskId, level.dimension(), w, new ArrayList<>(w.lots.stream().filter(lot -> lot.loaded).toList()));
        batch.orphan = parkableIsDeed;
        batches.put(batch.id, batch);
        inFlight = null;
        refresh(batch, level);
        CompanionDiagnostics.event(owner.diagnosticTrace(), "furnace_parked", "entity", owner.getUUID(), "batch", batch.id,
                "furnaces", open.size(), "remainingTicks", remaining);
        String name = CompanionWork.itemName(w.smelt.input());
        int loaded = open.stream().mapToInt(lot -> lot.count).sum();
        String message = "Заложил " + loaded + " «" + name + "» в " + places(open, "печь", "печи") + ". Жарится дольше 20 секунд, вернусь за продуктом, когда всё будет готово.";
        batch.parked = CompanionActionResult.parked(message, new CompanionActionResult.Evidence(w.taskId, "smelt_items",
                BuiltInRegistries.ITEM.getKey(w.smelt.input()).toString(), w.smeltCount, null, null, null));
        w.park(batch.parked);
        return true;
    }

    /**
     * Ready food that had no room in his bag stays a batch of his own, fetched once it has: the next meal comes from there before any hunt.
     */
    void keepLeftover(CompanionWork w, ServerLevel level) {
        if (w.ironPrep || !CompanionMilestones.READY_FOOD.contains(w.smelt.result().getItem())) return;
        List<CompanionWork.Lot> left = new ArrayList<>();
        for (CompanionWork.Lot used : w.lots) {
            AbstractFurnaceBlockEntity oven = used.stuck ? CompanionFurnaceReader.oven(level, used) : null;
            int count = oven == null ? 0 : CompanionFurnaceReader.product(w.smelt, used, oven) / w.smelt.result().getCount();
            if (count <= 0) continue;
            CompanionWork.Lot lot = new CompanionWork.Lot(used.pos, used.placed);
            lot.count = count; lot.outputBefore = used.outputBefore; lot.loaded = lot.productOnly = true; lot.progressTick = level.getGameTime();
            left.add(lot);
        }
        if (left.isEmpty()) return;
        int count = left.stream().mapToInt(lot -> lot.count).sum();
        Batch batch = new Batch(w.taskId, level.dimension(), w.smelt, count, count, false, false, false, false, 0, 0, 0, 0, 0, new HashSet<>(), left);
        batch.orphan = true;
        batches.put(batch.id, batch);
        refresh(batch, level);
        CompanionDiagnostics.event(owner.diagnosticTrace(), "furnace_leftover_kept", "entity", owner.getUUID(), "batch", batch.id, "count", count);
    }

    /** A leftover is fetched only once it fits the bag, and no farther than he walks to his own furnace for an order. */
    private boolean fetchable(Batch batch) {
        return !batch.leftover() || owner.work.items.canStore(List.of(batch.recipe.result().copyWithCount(1))) && batch.lots.stream()
                .anyMatch(lot -> lot.open() && owner.blockPosition().distSqr(lot.pos) <= (double) CompanionHomeTrip.STATION_TRIP * CompanionHomeTrip.STATION_TRIP);
    }

    /** Somebody has taken all of a leftover, or its furnace is gone: there is nothing to walk for. */
    private static boolean takenAway(Batch batch, ServerLevel level) {
        return batch.leftover() && batch.lots.stream().allMatch(lot -> {
            AbstractFurnaceBlockEntity oven = CompanionFurnaceReader.oven(level, lot);
            return oven == null ? CompanionFurnaceReader.gone(level, lot) : CompanionFurnaceReader.product(batch.recipe, lot, oven) == 0;
        });
    }

    /**
     * Some batch of his, parked or being collected, holds items the predicate accepts: another smelt of the same kind would only want a
     * second furnace. Only a batch that can still progress here counts: one in another dimension, in a chunk that does not tick or
     * stalled in its furnaces would hold the deed back for good. A cooked batch waiting to be collected counts however long it waited:
     * a stalled reading is no reason to start another smelt beside it.
     */
    boolean smelting(ServerLevel level, Predicate<Item> input) {
        List<Batch> all = new ArrayList<>(batches.values());
        if (inFlight != null) all.add(inFlight);
        return all.stream().filter(batch -> !batch.leftover() && canProgress(batch, level))
                .anyMatch(batch -> input.test(batch.recipe.input()) || batch.mixedInputs.stream().anyMatch(input));
    }

    private static boolean canProgress(Batch batch, ServerLevel level) {
        return batch.dimension == level.dimension() && (batch.status == Status.READY || batch.lots.stream().anyMatch(lot -> lot.open()
                && CompanionFurnaceReader.ticking(level, lot) && !CompanionFurnaceReader.stalled(level, batch.recipe, lot)));
    }

    /** A batch still cooking in this world, which goes on as long as the world ticks. */
    boolean cooking(ServerLevel level) {
        return batches.values().stream().anyMatch(batch -> batch.status == Status.WAITING && canProgress(batch, level));
    }

    /**
     * A cooked batch of his own waits here and he is free for it: true while a new deed would only come before it. The furnaces are read
     * afresh, since the once-a-second reading may come after the decision for the same second.
     */
    boolean ownReadyWaiting(ServerLevel level) {
        if (!on || queueBusy.getAsBoolean()) return false;
        for (Batch batch : List.copyOf(batches.values())) {
            if (!batch.orphan || batch.dimension != level.dimension() || batch.failures >= MAX_COLLECT_FAILURES) continue;
            refresh(batch, level);
            if (!fetchable(batch)) continue;
            // A refused collection (its deed on a break) lets the deeds run: the batch is tried again when the break is over.
            if (batch.status == Status.READY) return owner.autonomy().collectOrphan(batch.id);
        }
        return false;
    }

    private static String places(List<CompanionWork.Lot> lots, String one, String many) {
        List<String> coords = lots.stream().map(lot -> lot.pos.toShortString()).toList();
        return (coords.size() == 1 ? one : many) + " на " + String.join("; ", coords);
    }

    /** Once a second: reads the furnaces of loaded chunks; the ones that are not ticking keep their clock still. */
    void tick(ServerLevel here) {
        for (Batch batch : List.copyOf(batches.values())) {
            ServerLevel level = here.getServer().getLevel(batch.dimension);
            if (level != null && takenAway(batch, level)) batches.remove(batch.id);
            else if (level != null) refresh(batch, level);
        }
        announce();
        if (!lostNotes.isEmpty() && owner.getOwnerPlayer() != null) owner.autonomy().report(lostNotes.removeFirst());
        collectOrphans(here);
    }

    /**
     * A batch nobody waits for is his own business: with no order, no work, no deed and no «стоп» he goes for the cooked ones as a deed of his
     * own (never through an order, which would lift the «стоп»). A cooked one in another dimension waits until he is there; one whose
     * dimension is gone, whose furnaces are lost or that he gave up on is released wherever it lies, also with smelting switched off.
     */
    private void collectOrphans(ServerLevel here) {
        if (owner.hasActiveWorkOrder() || owner.goals().outstanding() || queueBusy.getAsBoolean()
                || owner.autonomy().running() || owner.autonomy().playerStopped()) return;
        if (releaseLost(here) || !on) return;
        boolean goalWorks = CompanionAgenda.suppressesDeeds(owner);
        for (Batch batch : List.copyOf(batches.values())) {
            if (!batch.orphan) continue;
            if (!goalWorks && batch.dimension == here.dimension() && batch.status == Status.READY && fetchable(batch) && owner.autonomy().collectOrphan(batch.id)) return;
        }
    }

    /** Releases one orphan whose dimension is gone, whose furnaces are lost or that he gave up on, with a word where its product lies. */
    private boolean releaseLost(ServerLevel here) {
        for (Batch batch : List.copyOf(batches.values())) {
            if (!batch.orphan) continue;
            boolean gone = here.getServer().getLevel(batch.dimension) == null;
            if (!gone && batch.failures < MAX_COLLECT_FAILURES && batch.status != Status.LOST) continue;
            String name = CompanionWork.itemName(batch.recipe.result().getItem());
            String note = release(batch.id);
            String why = gone ? "Печи с «" + name + "» остались в измерении, которого больше нет."
                    : batch.status == Status.LOST ? "Плавка «" + name + "» не удалась: печей с продуктом не осталось."
                    : "Не вышло забрать «" + name + "» из печей.";
            owner.autonomy().report(why + (note.isBlank() ? "" : " " + note.strip()));
            return true;
        }
        return false;
    }

    /**
     * With nothing else to do he follows the player; the status line says what is cooking. It replaces only an empty result, its own earlier
     * text or the park message, never the result of other work (a plan may still be reading it), and it goes when no batch is left to report.
     */
    private void announce() {
        if (owner.hasActiveWorkOrder() || owner.autonomy().running()) return;
        String current = owner.getLastTaskResult();
        Batch live = batches.values().stream().filter(batch -> !batch.orphan).findFirst().orElse(null);
        if (live == null) {
            if (current.startsWith(STATUS_PREFIX)) owner.workStatus("");
            return;
        }
        boolean ours = current.isEmpty() || current.startsWith(STATUS_PREFIX)
                || batches.values().stream().anyMatch(batch -> batch.parked != null && current.equals(batch.parked.message()));
        if (!ours) return;
        int ready = live.lots.stream().mapToInt(lot -> lot.ready).sum(), total = live.lots.stream().mapToInt(lot -> lot.count).sum();
        String text = STATUS_PREFIX + CompanionWork.itemName(live.recipe.result().getItem()) + "»: готово " + ready + " из " + total + ".";
        if (!text.equals(current)) owner.workStatus(text);
    }

    private void refresh(Batch batch, ServerLevel level) {
        for (CompanionWork.Lot lot : batch.lots) {
            if (!lot.loaded || lot.emptied) continue;
            if (lot.gaveUp) { batch.settled.add(lot); continue; }
            if (!CompanionFurnaceReader.ticking(level, lot)) { lot.progressTick = level.getGameTime(); continue; }
            if (CompanionFurnaceReader.oven(level, lot) == null) { lot.gaveUp = true; batch.settled.add(lot); continue; }
            CompanionFurnaceReader.watch(level, batch.recipe, lot);
            if (CompanionFurnaceReader.needsHands(level, batch.recipe, lot)) batch.settled.add(lot); else batch.settled.remove(lot);
        }
        Status now = batch.evaluate();
        if (now == batch.status) return;
        batch.status = now;
        if (now == Status.READY) CompanionDiagnostics.event(owner.diagnosticTrace(), "furnace_batch_ready", "entity", owner.getUUID(), "batch", batch.id);
        if (now == Status.LOST) CompanionDiagnostics.event(owner.diagnosticTrace(), "furnace_batch_lost", "entity", owner.getUUID(), "batch", batch.id);
    }

    /** A cooked orphan here: a long goal collects it at the boundary of its steps, before anything else. -1 when there is none. */
    long readyOrphan(ServerLevel level) {
        if (!on) return -1;
        for (Batch batch : List.copyOf(batches.values())) {
            if (!batch.orphan || batch.dimension != level.dimension() || batch.failures >= MAX_COLLECT_FAILURES) continue;
            refresh(batch, level);
            if (batch.status == Status.READY && fetchable(batch)) return batch.id;
        }
        return -1;
    }

    /** What every batch {@link #readyOrphan} would send him for holds: whether the trip can wait is asked of all of them. */
    List<Item> readyOutputs(ServerLevel level) {
        if (!on) return List.of();
        List<Item> outputs = new ArrayList<>();
        for (Batch batch : List.copyOf(batches.values())) {
            if (!batch.orphan || batch.dimension != level.dimension() || batch.failures >= MAX_COLLECT_FAILURES) continue;
            refresh(batch, level);
            if (batch.status == Status.READY && fetchable(batch)) outputs.add(batch.recipe.result().getItem());
        }
        return outputs;
    }

    /**
     * An orphan here, cooked first, then still cooking, that the player may send him for («продолжай», «забери своё железо»); {@code output}
     * the product he named («minecraft:iron_ingot»), empty for any. -1 when there is none.
     */
    long orphanHere(ServerLevel level, String output) {
        for (Status wanted : List.of(Status.READY, Status.WAITING))
            for (Batch batch : List.copyOf(batches.values())) {
                if (!batch.orphan || batch.dimension != level.dimension() || batch.failures >= MAX_COLLECT_FAILURES) continue;
                if (!output.isEmpty() && !BuiltInRegistries.ITEM.getKey(batch.recipe.result().getItem()).toString().equals(output)) continue;
                // «Продолжай» naming nothing does not walk for a leftover that does not fit the bag or lies too far.
                if (output.isEmpty() && !fetchable(batch)) continue;
                refresh(batch, level);
                if (batch.status == wanted) return batch.id;
            }
        return -1;
    }

    /**
     * The product of a batch of his here whose «всё» chain still takes {@code raw} (its raw material, its product, or any meat for a
     * meat chain): that batch is what is left of such a smelt, it takes what is in the bag too. Null when none. The round being
     * loaded or collected counts, a drop of that work gives it back; orphan or not, as at a cut the queue may flag it a moment later.
     */
    String chainOf(String raw) {
        List<Batch> all = new ArrayList<>(batches.values());
        Batch held = held();
        if (held != null) all.add(held);
        return all.stream().filter(batch -> batch.whole && !batch.lastRound && batch.dimension == owner.level().dimension() && batch.failures < MAX_COLLECT_FAILURES
                        && (batch.mixedMeat && CompanionGame.ANY_MEAT.equals(raw) || BuiltInRegistries.ITEM.getKey(batch.recipe.input()).toString().equals(raw)
                        || BuiltInRegistries.ITEM.getKey(batch.recipe.result().getItem()).toString().equals(raw)))
                .map(batch -> BuiltInRegistries.ITEM.getKey(batch.recipe.result().getItem()).toString()).findFirst().orElse(null);
    }

    /**
     * His own batch still cooking here whose raw material or product is {@code item}: a new smelt of it would only set down another furnace
     * beside the loaded one. -1 when there is none.
     */
    public long cookingFor(ServerLevel level, String item) {
        var wanted = net.minecraft.resources.ResourceLocation.tryParse(item == null ? "" : item.trim());
        if (wanted == null) return -1;
        for (Batch batch : batches.values()) {
            if (!batch.orphan || batch.mixedMeat || batch.status != Status.WAITING || !canProgress(batch, level)) continue;
            if (wanted.equals(BuiltInRegistries.ITEM.getKey(batch.recipe.input())) || wanted.equals(BuiltInRegistries.ITEM.getKey(batch.recipe.result().getItem()))) return batch.id;
        }
        return -1;
    }

    /** An earlier round left its product in his bag; of meat only what he carries counts: a later kind has none there yet. */
    private boolean productInBag(Batch batch) {
        return batch.whole && batch.mixedCooked > 0 && (!batch.mixedMeat
                || CompanionSmelting.count(owner.work.items.carriedItems(), batch.recipe.result().getItem()) > 0);
    }

    /** What his own batches still cooking here will give: a long goal does not make that item itself meanwhile. */
    public List<Item> cookingOutputs(ServerLevel level) {
        // Not a further round: that product is in the bag already, and a goal does not wait for the rest of the whole stock.
        return batches.values().stream().filter(batch -> batch.orphan && !productInBag(batch) && batch.status == Status.WAITING && canProgress(batch, level))
                .map(batch -> batch.recipe.result().getItem()).toList();
    }

    /** A cooked batch of a request in the queue: the request takes him back for it, so a long goal starts no step meanwhile. */
    boolean readyForQueue() {
        return queueBusy.getAsBoolean() && batches.values().stream().anyMatch(batch -> !batch.orphan && batch.status == Status.READY && batch.dimension == owner.level().dimension());
    }

    /** The park report of the work {@code id} while its batch lives; null otherwise. */
    CompanionActionResult parkedResult(long id) {
        Batch batch = batches.get(id);
        return batch == null ? null : batch.parked;
    }

    public State state(long id) {
        Batch batch = batches.get(id);
        if (batch == null) return null;
        int ready = batch.lots.stream().mapToInt(lot -> lot.ready).sum(), total = batch.lots.stream().mapToInt(lot -> lot.count).sum();
        boolean here = owner.level().dimension() == batch.dimension;
        BlockPos nearest = !here ? null
                : batch.lots.stream().filter(CompanionWork.Lot::open).map(lot -> lot.pos)
                        .min(Comparator.comparingDouble(pos -> owner.distanceToSqr(pos.getCenter()))).orElse(null);
        return new State(batch.status, ready, total, nearest, batch.orphan, here);
    }

    public List<Summary> summaries() {
        return batches.values().stream().map(batch -> new Summary(batch.id, BuiltInRegistries.ITEM.getKey(batch.recipe.input()).toString(),
                BuiltInRegistries.ITEM.getKey(batch.recipe.result().getItem()).toString(), CompanionFurnaceReader.note(batch.lots), batch.orphan,
                batch.further(), CompanionSmelting.count(owner.work.items.carriedItems(), batch.recipe.result().getItem()),
                owner.level().dimension() == batch.dimension)).toList();
    }

    /** A word of his about a request that waits for these furnaces. */
    public void tell(String line) { owner.autonomy().report(line); }

    /** One short line for the model's snapshot: what each batch holds, where it stands and how much is ready; empty when no batch is left. */
    public String forAi() {
        List<Batch> all = new ArrayList<>(batches.values());
        if (inFlight != null) all.add(inFlight);
        if (all.isEmpty()) return "";
        String more = all.size() > AI_MAX_LISTED ? "; ещё партий: " + (all.size() - AI_MAX_LISTED) : "";
        return "в печах: " + all.stream().limit(AI_MAX_LISTED).map(this::lineForAi).collect(java.util.stream.Collectors.joining("; ")) + more;
    }

    private String lineForAi(Batch batch) {
        int ready = batch.lots.stream().mapToInt(lot -> lot.ready).sum(), total = batch.lots.stream().mapToInt(lot -> lot.count).sum();
        String input = batch.mixedMeat ? "разное сырое мясо" : CompanionWork.itemName(batch.recipe.input());
        List<String> at = batch.lots.stream().filter(CompanionWork.Lot::open).limit(AI_MAX_LISTED)
                .map(lot -> lot.pos.getX() + "," + lot.pos.getY() + "," + lot.pos.getZ()).toList();
        String where = batch.dimension != owner.level().dimension() ? " в другом измерении" : at.isEmpty() ? "" : " у " + String.join(" ", at);
        String state = batch.status == Status.READY ? "ждёт сбора" : batch.status == Status.LOST ? "печей с продуктом не осталось" : "ещё жарится";
        return total + " " + input + where + " — готово " + ready + " из " + total + " (" + state + ")";
    }

    /** A furnace of a batch is spoken for: no other smelt loads into it. A leftover only lies there and holds nothing back. */
    boolean reserved(ServerLevel level, BlockPos pos) {
        return batches.values().stream().anyMatch(batch -> batch.dimension == level.dimension() && batch.lots.stream().anyMatch(lot -> lot.open() && !lot.productOnly && lot.pos.equals(pos)));
    }

    /** Gives the batch up; its product stays where it is. Returns where the leftovers are, for the report. */
    public String release(long id) {
        Batch batch = batches.remove(id);
        if (batch == null && inFlight != null && inFlight.id == id) { batch = inFlight; inFlight = null; }
        if (batch == null) return "";
        CompanionDiagnostics.event(owner.diagnosticTrace(), "furnace_batch_released", "entity", owner.getUUID(), "batch", id);
        return CompanionFurnaceReader.note(batch.lots);
    }

    /** A reload makes every batch an orphan; the ones a queue task still awaits are that task's again, so he does not collect them from under it. */
    public void adopt(Set<Long> owned) {
        for (Batch batch : batches.values()) if (batch.orphan && owned.contains(batch.id)) batch.orphan = false;
    }

    public void orphan(long id) {
        Batch batch = batches.get(id);
        if (batch == null && inFlight != null && inFlight.id == id) batch = inFlight;
        if (batch == null) return;
        batch.orphan = true;
        CompanionDiagnostics.event(owner.diagnosticTrace(), "furnace_batch_orphaned", "entity", owner.getUUID(), "batch", id);
    }

    /**
     * The queue's task is done with a batch it collected and judged: a plan's own collection that ended without the product (it timed out, it
     * failed) already told the player and named the furnaces, so the batch is not his to retry. An orphan, or one he is collecting, stays.
     */
    public void collectEnded(long id) {
        Batch batch = batches.get(id);
        if (batch == null || batch.orphan) return;
        release(id);
    }

    /** Set while a deed of his is dropped for monsters or a fight: the collection it cuts short counts no failure. */
    boolean cutByDanger;

    /**
     * The collecting work ends with product still in the furnaces. His own collection goes back as an orphan with a failure counted, finished
     * or interrupted; under a long goal an interruption (a fight, the player's request) is no failure, the goal comes back for the batch after it.
     * A plan's collection that finished has told its result: the batch is released. One that was interrupted stays the queue's
     * until the queue settles it: the player's cancel releases it, any other end orphans it (a reload or his death orphans it anyway).
     * A round of «всё» a finished work leaves half loaded means that work failed: it is kept, to be collected.
     */
    void reclaim(boolean finished) {
        Batch round = loadingRound(finished), batch = round != null ? round : inFlight;
        inFlight = null;
        if (batch == null || batch.lots.stream().noneMatch(CompanionWork.Lot::open)) return;
        if (batch.ownCollect) {
            batch.orphan = true;
            if (finished || !cutByDanger && !CompanionAgenda.suppressesDeeds(owner)) batch.failures++;
        } else if (finished && round == null) {
            CompanionDiagnostics.event(owner.diagnosticTrace(), "furnace_batch_released", "entity", owner.getUUID(), "batch", batch.id, "reason", "collection_finished");
            return;
        }
        batches.put(batch.id, batch);
        CompanionDiagnostics.event(owner.diagnosticTrace(), "furnace_batch_returned", "entity", owner.getUUID(), "batch", batch.id, "orphan", batch.orphan, "finished", finished);
    }

    /**
     * A round of «всё» still in the work's hands, the first one too: nothing else names its furnaces, so they are a batch, nobody's
     * until a queue task takes it back (adopt). It goes under the number of the batch being collected, which that task already owns, so
     * the task's end settles it as it would that one; with no batch being collected, or of a work that {@code failed}, under the work's
     * own number, and a failure ends the chain. Null when the work holds no such round: a parked round is a batch already.
     */
    private Batch loadingRound(boolean failed) {
        CompanionWork w = owner.work;
        if (w.job != CompanionWork.Job.SMELT || !w.whole || w.lots.stream().noneMatch(CompanionWork.Lot::open)
                || inFlight != null && inFlight.lots.stream().anyMatch(CompanionWork.Lot::open) || batches.containsKey(w.taskId)) return null;
        Batch batch = new Batch(inFlight != null && !failed ? inFlight.id : w.taskId, inFlight != null ? inFlight.dimension : owner.level().dimension(), w,
                new ArrayList<>(w.lots.stream().filter(lot -> lot.loaded).toList()));
        batch.orphan = true;
        batch.lastRound |= failed;
        return batch;
    }

    /** The player's cancel of the work in hand ends its own «всё» chain, the round it loads and the batch it collects: parked ones go on. */
    public void endChain() {
        if (inFlight != null) inFlight.lastRound = true;
        owner.work.lastRound = true;
    }

    /** His own activity is switched off: a «всё» he began himself only collects what is in the furnaces. The player's goes on. */
    void endOwnChains() {
        batches.values().forEach(batch -> batch.lastRound |= batch.ownChain);
        if (owner.work.ownChain) endChain();
    }

    /** «Стоп» and «отмена» end every «всё» chain, parked ones too. */
    void endChains() {
        batches.values().forEach(batch -> batch.lastRound = true);
        endChain();
    }

    /** The collection was refused at the start (it said why): a batch that keeps being refused is given up, not retried every second. */
    void collectRefused(long id) {
        Batch batch = batches.get(id);
        if (batch != null) batch.failures++;
    }

    /**
     * The batches, those in the hands of the work too, for the save of the companion and for what he remembers after his death; and where the
     * work a load cuts off has its things, for what he says then.
     */
    void save(CompoundTag tag) {
        ListTag list = new ListTag();
        batches.values().forEach(batch -> list.add(CompanionFurnaceBatchNbt.save(batch)));
        Batch held = held();
        if (held != null) {
            list.add(CompanionFurnaceBatchNbt.save(held));
            tag.putString(CompanionFurnaceBatchNbt.CUT_NOTE, CompanionFurnaceReader.note(held.lots));
        }
        if (!list.isEmpty()) tag.put(CompanionFurnaceBatchNbt.KEY, list);
    }

    /** What the work in hand holds with something still in its furnaces: a round it is loading, the batch it collects or the smelt it stands at; null when none. */
    private Batch held() {
        Batch round = loadingRound(false), held = round != null ? round : inFlight;
        return held != null && held.lots.stream().anyMatch(CompanionWork.Lot::open) ? held : standing();
    }

    /**
     * A smelt the work stands at, a counted one too short to park or the iron step of a tool: the work names its furnaces only while it lives, so
     * the save makes a batch of it. The iron step is part of another order, and the fields of a smelt may still be those of the one before.
     */
    private Batch standing() {
        CompanionWork w = owner.work;
        if (w.lots.stream().noneMatch(CompanionWork.Lot::open)) return null;
        List<CompanionWork.Lot> loaded = w.lots.stream().filter(lot -> lot.loaded).toList();
        return w.ironPrep ? new Batch(w.taskId, owner.level().dimension(), w.smelt, w.requestedCount, loaded.stream().mapToInt(lot -> lot.count).sum(),
                false, false, false, w.furnacesShort, 0, 0, 0, 0, 0, Set.of(), loaded) : new Batch(w.taskId, owner.level().dimension(), w, loaded);
    }

    /** Every batch read is an orphan; one whose recipe the world lost is told to the player instead. An older save has no batches. */
    void load(CompoundTag tag) {
        batches.clear(); lostNotes.clear(); inFlight = null;
        if (!(owner.level() instanceof ServerLevel level)) return;
        ListTag saves = tag.getList(CompanionFurnaceBatchNbt.KEY, Tag.TAG_COMPOUND);
        for (Tag entry : saves.subList(0, Math.min(saves.size(), MAX_BATCHES))) {
            CompoundTag saved = (CompoundTag) entry;
            Batch batch = CompanionFurnaceBatchNbt.load(saved, level);
            if (batch == null) {
                lostNotes.add(CompanionFurnaceBatchNbt.lostNote(saved));
                CompanionDiagnostics.event(owner.diagnosticTrace(), "furnace_batch_lost", "entity", owner.getUUID(), "batch", saved.getLong("Id"), "reason", "unreadable");
                continue;
            }
            batches.put(batch.id, batch);
            CompanionDiagnostics.event(owner.diagnosticTrace(), "furnace_batch_loaded", "entity", owner.getUUID(), "batch", batch.id, "lots", batch.lots.size());
        }
    }

    /** Chunks of the open furnaces, parked or in the work that collects them: they must keep ticking while the companion is away or on his way. */
    Set<Long> chunks(ServerLevel level) {
        Set<Long> chunks = new HashSet<>();
        for (Batch batch : batches.values()) if (batch.dimension == level.dimension())
            for (CompanionWork.Lot lot : batch.lots) if (lot.open() && !lot.productOnly) chunks.add(ChunkPos.asLong(lot.pos));
        if (owner.level() == level) for (CompanionWork.Lot lot : owner.work.lots) if (lot.open()) chunks.add(ChunkPos.asLong(lot.pos));
        return chunks;
    }

    /** Why a collection cannot even begin; null when it can. */
    String collectRefusal(String item) {
        Batch batch = find(item);
        if (batch == null) return "Партии плавки нет: её уже забрали или отпустили.";
        if (owner.level().dimension() != batch.dimension) return "Печи этой партии в другом измерении, отсюда за ними не сходить.";
        return null;
    }

    private Batch find(String item) {
        try { return batches.get(Long.parseLong(item == null ? "" : item.trim())); } catch (NumberFormatException e) { return null; }
    }

    /** The batch being collected was nobody's when the collection began: he went for it, or was sent for it by name. */
    boolean collectingOrphan() { return inFlight != null && inFlight.ownCollect; }

    /** At least what a standing smelt gets per furnace (the cooking left plus the service allowance), and on top of that the walk there and a refuel. */
    private long collectDeadline(Batch batch, ServerLevel level, long current) {
        long cooking = 0, walking = 0;
        for (CompanionWork.Lot lot : batch.lots) {
            if (!lot.open()) continue;
            AbstractFurnaceBlockEntity oven = CompanionFurnaceReader.oven(level, lot);
            if (oven != null) cooking = Math.max(cooking, (long) CompanionFurnaceReader.left(batch.recipe, oven) * batch.recipe.cookTicks());
            walking += (long) (Math.sqrt(owner.distanceToSqr(lot.pos.getCenter())) * COLLECT_TICKS_PER_BLOCK);
        }
        return Math.max(current, level.getGameTime() + cooking + CompanionFurnaces.SERVICE_ALLOWANCE_TICKS + walking + REFUEL_ALLOWANCE_TICKS);
    }

    /** Turns the batch back into the smelt it was: same recipe, lots and counts, so the report is the one a standing smelt would give. */
    String restore(String item, CompanionWork w, ServerLevel level) {
        Batch batch = find(item);
        batches.remove(batch.id);
        inFlight = batch;
        batch.ownCollect = batch.orphan;
        w.smelt = batch.recipe; w.smeltCount = batch.smeltCount; w.requestedCount = batch.requestedCount;
        w.smeltAll = batch.smeltAll; w.whole = batch.whole; w.mixedMeat = batch.mixedMeat; w.mixedCooked = batch.mixedCooked; w.mixedKinds = batch.mixedKinds; w.tookEarlier = batch.tookEarlier; w.goneEarlier = batch.goneEarlier; w.burntEarlier = batch.burntEarlier;
        w.mixedInputs.clear(); w.mixedInputs.addAll(batch.mixedInputs);
        w.furnaces.woodless = false; w.furnacesShort = batch.furnacesShort; w.lastRound = batch.lastRound; w.ownChain = batch.ownChain;
        w.requestedItem = BuiltInRegistries.ITEM.getKey(batch.recipe.input()).toString();
        w.deadline = collectDeadline(batch, level, w.deadline);
        w.lots.addAll(batch.lots);
        CompanionDiagnostics.event(owner.diagnosticTrace(), "furnace_collected", "entity", owner.getUUID(), "batch", batch.id, "status", batch.status);
        List<CompanionWork.Lot> open = batch.lots.stream().filter(CompanionWork.Lot::open).toList();
        String name = CompanionWork.itemName(batch.recipe.result().getItem());
        if (open.isEmpty()) return "Схожу посмотреть, что осталось от плавки «" + name + "».";
        return batch.status == Status.READY ? "Готово, схожу заберу «" + name + "» из " + places(open, "печи", "печей") + "."
                : "Схожу к " + places(open, "печи", "печам") + ", заберу «" + name + "», что успело.";
    }
}
