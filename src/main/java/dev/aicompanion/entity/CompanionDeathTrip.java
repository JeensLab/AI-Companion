package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The walk back to where he fell. The place carries the manifest of the stacks that fell from him, and the walk is a walk
 * to those stacks, one by one: the pickup's own reach decides arrival, the game's own route (CompanionMiningNavigation)
 * decides the way — through water, up steps, down drops — and the manifest decides what is his.
 * <p>
 * Every stack is judged in a ledger: taken, part of it, gone (somebody else had it), or unreachable with a reason. The
 * report is written from that ledger alone, so «Забрал свои вещи» is said only when every stack of the walk is in his bag.
 * <p>
 * A place in a chunk nobody has loaded is walked to all the same; what lies there is judged only once the chunk is loaded,
 * because an unloaded chunk is not an empty one.
 */
public final class CompanionDeathTrip {
    /** What became of one stack of his: the ledger the report is written from. */
    public enum Fate { PENDING, TAKEN, PARTIAL, GONE, UNREACHABLE }

    /** One stack's outcome: how many of it reached the bag, what stayed, and why. */
    public record Verdict(Fate fate, int taken, int left, String reason) { }

    /** A walk longer than this, with a block's worth of time for every block of the way, is a walk that got stuck. */
    private static final int PATIENCE_TICKS = 20 * 120;
    private static final int TICKS_PER_BLOCK = 8;
    /** A walk that has come no nearer to the place for this long ends, whatever the game clock says. */
    private static final int STUCK_TICKS = 20 * 90;
    /** Standing in the pickup's reach this long: it did not take the stack, name the reason and go on. */
    private static final int WAIT_IN_REACH = 60;
    /** Walking at one stack this long without getting into its reach: give it up with a reason and go on. */
    private static final int APPROACH_PATIENCE = 200;
    /** The stack drifts (water, a slope, a shove): the way to it is searched again this often. */
    private static final int REPATH = 5;
    /** After an order of the player took the walk away, it waits this long before he sets out again. */
    private static final long ORDER_HOLD_TICKS = 20 * 120;
    /** Hurt by somebody this lately and down to half his health, he gets his breath back before he goes; no longer, or with nothing to eat he would never go. */
    private static final int BREATHER_TICKS = 20 * 30;
    /** A place that keeps something behind is not tried again for this long (his bag may be full). */
    private static final int RETRY_TICKS = 20 * 30;
    /** No way to a place from where he stood: from within this many blocks of there it is asked for again only after so long. */
    private static final int SAME_SPOT = 8, NO_WAY_TICKS = 20 * 120;
    /** A stack is struck off the manifest only after this many looks in a row that found nothing. */
    private static final int MISSES_BEFORE_GONE = 2;
    /** A step that brings him nearer is progress; a stack is given up only after walking this long without any. */
    private static final int APPROACH_PER_BLOCK = 8;
    /** Things in another dimension are spoken of only when they are really dear: cheaper ones are left there. */
    private static final double TELL_WORTH = 20;
    private static final String LOST = "Мои вещи упали в пустоту, их не вернуть.";
    /** Standing within this of the place itself is close enough to start judging it on foot. */
    private static final double NEAR = 1.2;

    private final CompanionEntity c;
    /** The stacks under water. */
    final CompanionDeathDive dive;
    private CompanionDeathSpots.Spot spot;
    /** Every stack the walk set out for, as the manifest stood when it began: the report covers all of them. */
    private List<CompanionDeathSpots.Entry> original = List.of();
    /** The ledger: what became of each stack of this walk. */
    private final Map<UUID, Verdict> ledger = new LinkedHashMap<>();
    private UUID target;
    private BlockPos routedPos;
    private int repathAt;
    private int entryTicks;
    private int approach;
    /** How near he has got to the stack he is walking at, so real progress starts the patience over. */
    private double closest;
    /** Looks at a stack's own place that found nothing, in a row: one look is not proof that the stack is gone. */
    private final Map<UUID, Integer> misses = new HashMap<>();
    /** What each stack's own entity had given him when the walk began: only what the walk takes is part of its ledger. */
    private final Map<UUID, Integer> takenAtStart = new HashMap<>();
    /** Of a stack the game merged away, what a neighbour's surplus has already covered, by item. */
    private final Map<String, Integer> mergedCredit = new HashMap<>();
    private long giveUpAt;
    /** No dive puts the end of the walk off past this. */
    private long latestEnd;
    /** The trip's own ticks: the game's counter advances only for entities the level ticks, a trip is bounded by its own. */
    private int ticks;
    /** How near he has got to the place, and at which of those ticks: a long way is no stuck walk while he comes nearer. */
    private double nearest;
    private int nearerAt;
    /** The game clock before which a walk the player's order put off is not started again. */
    private long heldUntil;
    /** The place's number in the settings list, as he said it when he set out. */
    private int placeNumber;
    /** The number of the last place dropped in this pass, said once at the end. */
    private int lastDropped = -1;
    /** When this place was last tried (the game clock), so a place that keeps refusing is not tried again at once. */
    private final Map<BlockPos, Long> triedAt = new HashMap<>();
    /** Where he stood when there was no way to a place, and where he set out from this time. */
    private final Map<BlockPos, BlockPos> noWayFrom = new HashMap<>();
    private BlockPos setOutFrom = BlockPos.ZERO;
    /** There was no way last time: not a word till there is one. */
    private boolean quiet;
    /** The answer to an order says it already ({@link #sentFor}). */
    private boolean answered;
    private String lastLine = "";

    /** The place a long goal sent him to ({@link #beginAt}), null once that walk gave way to an order. Not saved: after a reload the goal sends him again. */
    private BlockPos sent;

    CompanionDeathTrip(CompanionEntity c) { this.c = c; dive = new CompanionDeathDive(c); }

    boolean sentTo(BlockPos place) { return place.equals(sent); }

    public boolean active() { return spot != null; }

    /** Where he is walking to, for the death hook. */
    public BlockPos place() { return spot == null ? null : spot.pos(); }

    /** The id of the place he is walking to, so a death on the way is charged to this record and not to a neighbour. */
    public UUID spotId() { return spot == null ? null : spot.id(); }

    /** The dimension of the place he is walking to, for the death hook. */
    public net.minecraft.resources.ResourceKey<Level> dimension() {
        return spot == null ? null : spot.dimension();
    }

    /** The last thing he said about the walk, for the tests that check he does not claim what he did not take. */
    public String lastLine() { return lastLine; }

    /** The ledger of the walk, by stack: the truth the report is written from (for the task screen and the tests). */
    public Map<UUID, Verdict> ledger() { return Map.copyOf(ledger); }

    /** What became of one stack of this walk, or null when it is not part of it. */
    public Verdict verdict(UUID stack) { return ledger.get(stack); }

    /** Where this place stands in the list he would walk right now, not where it stood when the walk began. */
    private int number() {
        if (spot == null || c.level().getServer() == null) return placeNumber;
        var ranked = CompanionDeathSpots.get(c.level().getServer()).ranked(c.getOwnerId());
        for (int i = 0; i < ranked.size(); i++) if (ranked.get(i).id().equals(spot.id())) return i + 1;
        return placeNumber;
    }

    /** What he is about, for the task screen. */
    public String describe() {
        if (spot == null) return "";
        int left = 0;
        for (CompanionDeathSpots.Entry entry : original) {
            Verdict verdict = ledger.get(entry.id());
            if (verdict == null || verdict.fate() == Fate.PENDING) left++;
        }
        return "Иду за вещами №" + number() + (left > 0 ? ", осталось " + left + "." : ".");
    }

    /**
     * Not the moment to set out: he burns, or has just come out of a fight half dead. The full run of 30.12: hit by the blazes that had killed
     * him, on fire, unarmoured, at nine health, he turned back to them for his armour and died there, three times in ten minutes. Once under way he
     * grabs and runs as before.
     */
    boolean notYet() {
        int since = c.tickCount - c.getLastHurtByMobTimestamp();
        return c.isOnFire() || c.getHealth() <= c.getMaxHealth() / 2 && c.getLastHurtByMobTimestamp() > 0 && since >= 0 && since < BREATHER_TICKS;
    }

    /**
     * The player asks for things that do not lie here but where he fell («забери свои вещи», «подбери меч»): no wait after an order or a vain try holds him.
     * What he answers, or null when there is nothing of it to go for and the order is to say so.
     */
    String sentFor(java.util.function.Predicate<ItemStack> wanted) {
        if (!c.deathRecovery() || c.getOwnerId() == null || c.level().getServer() == null) return null;
        var mine = new ArrayList<>(CompanionDeathSpots.get(c.level().getServer()).ranked(c.getOwnerId()).stream()
                .filter(place -> place.manifest().stream().anyMatch(entry -> itemOf(entry) != null && wanted.test(new ItemStack(itemOf(entry))))).toList());
        if (mine.isEmpty()) return null;
        if (mine.removeIf(this::lost) && mine.isEmpty()) return LOST;
        if (mine.stream().noneMatch(place -> place.dimension().equals(c.level().dimension())))
            return "Мои вещи остались " + CompanionPlayerDeaths.dimensionName(GlobalPos.of(mine.get(0).dimension(), mine.get(0).pos())) + ", пойдём — заберу.";
        heldUntil = 0;
        triedAt.clear();
        noWayFrom.clear();
        dive.askedAgain();
        if (toldToStay()) c.setFollowing(true);
        answered = true;
        boolean off = begin();
        answered = false;
        return off ? "Тут их нет, они там, где я погиб. Иду за вещами №" + placeNumber + "." : null;
    }

    /** Sets out for the dearest place with a stack still lying there; false when there is nothing worth or possible to walk to. */
    public boolean begin() { return begin(null); }

    /** The walk of a long goal to the very place it remembers, however far; a walk an order put off earlier does not hold this one. */
    boolean beginAt(BlockPos place) { return begin(place); }

    private boolean begin(BlockPos only) {
        if (spot != null || !c.deathRecovery() || !(c.level() instanceof ServerLevel level) || c.getOwnerId() == null) return false;
        // Waiting for the player on the far side of a portal, he does not leave his place (CompanionFirstThrough).
        if (c.firstThrough.waiting()) return false;
        var server = level.getServer();
        // On his errand in the Nether he comes back when it is done: a walk from there would leave him too far from the portal.
        if (server == null || only == null && level.getGameTime() < heldUntil || c.errand.away() || toldToStay()) return false;
        CompanionDeathSpots data = CompanionDeathSpots.get(server);
        CompanionDeathSpots.Spot elsewhere = null;
        // The number he says is the place's position in the settings list: the same order, the dearest first. A place
        // that leaves the list takes its number with it, so the ranking is read again after every drop and the number
        // of the next place is its position in the list the player will see, not the one it had before the drop.
        List<CompanionDeathSpots.Spot> places = data.ranked(c.getOwnerId());
        int index = 0;
        while (index < places.size()) {
            CompanionDeathSpots.Spot place = places.get(index);
            int number = index + 1;
            if (only != null && !(place.pos().equals(only) && place.dimension().equals(level.dimension()))) { index++; continue; }
            if (place.attempts() >= c.deathRecoveryAttempts() || place.deaths() >= c.deathRecoveryDeaths()) {
                data.taken(c.getOwnerId(), place.id());
                lastDropped = number;
                places = data.ranked(c.getOwnerId());
                continue;
            }
            if (dive.waitsForHealth(place.id())) { index++; continue; }
            Long tried = triedAt.get(place.pos());
            if (tried != null && level.getGameTime() - tried < RETRY_TICKS) { index++; continue; }
            BlockPos stood = noWayFrom.get(place.pos());
            if (stood != null && tried != null && level.getGameTime() - tried < NO_WAY_TICKS && stood.closerThan(c.blockPosition(), SAME_SPOT)) { index++; continue; }
            // Only the stacks of the manifest that still lie there are walked to: a stack somebody took is struck off
            // before the walk starts, so a looted place costs no walk at all.
            boolean lost = lost(place);
            List<CompanionDeathSpots.Entry> live = lost ? place.manifest() : liveEntries(level, place);
            if (!lost && live.isEmpty()) {
                // A stack looked for once and not found may still be on its way into the world: the place is asked
                // again in a moment instead of being struck off on that one look.
                if (missedOnce(level, place)) { index++; continue; }
                // Nothing is left there: the place goes, and a death not worth a walk is not spoken of.
                data.taken(c.getOwnerId(), place.id());
                places = data.ranked(c.getOwnerId());
                continue;
            }
            if (lost || !place.dimension().equals(level.dimension())) {
                if (place.worth() < TELL_WORTH) {
                    data.taken(c.getOwnerId(), place.id());
                    places = data.ranked(c.getOwnerId());
                    continue;
                }
                // He does not go through a portal alone: the player is told, and the place waits until they are both there.
                // Out of earshot the line never reaches him: it waits, and the place is not marked as told of.
                if (elsewhere == null && inEarshot(level) && !data.told(place.id())) elsewhere = place;
                index++;
                continue;
            }
            data.attempted(c.getOwnerId(), place.id());
            if (only != null) sent = only;
            start(place, live, level, number);
            quiet = stood != null;
            if (!quiet && !answered) say("Иду за вещами №" + number + ".");
            return true;
        }
        // A drop is said once, at the end of the pass, whether or not another place was found.
        if (lastDropped >= 0) { say("№" + lastDropped + " — бросил."); lastDropped = -1; }
        // One line at a time: the client shows only the last of a tick, so this one waits for a pass with nothing else to say.
        else if (elsewhere != null) {
            if (lost(elsewhere)) data.taken(c.getOwnerId(), elsewhere.id()); else data.tell(elsewhere.id());
            say(lost(elsewhere) ? LOST : "Мои вещи остались " + CompanionPlayerDeaths.dimensionName(GlobalPos.of(elsewhere.dimension(), elsewhere.pos())) + ", пойдём — заберу.");
        }
        return false;
    }

    /**
     * «Стой», «охраняй» and the end of «иди к даче» hold him until an order moves him: whether he stands there counts, not the last
     * order («возьми меч» leaves him at his post). «Стоп» does not hold him, he follows on after it; nor does a goal's work under way.
     */
    private boolean toldToStay() { return c.isProtecting() || !c.isFollowing() && !c.isRoaming() && !c.hasActiveWorkOrder(); }

    /** Fallen out of the bottom of the world: gone for good. */
    private boolean lost(CompanionDeathSpots.Spot place) { return c.level().getServer().getLevel(place.dimension()) instanceof ServerLevel there && place.pos().getY() < there.getMinBuildHeight(); }

    private boolean inEarshot(ServerLevel level) {
        var owner = c.getOwnerPlayer();
        double voice = CompanionHappeningEvents.voiceBlocks();
        return owner != null && owner.level() == level && c.distanceToSqr(owner) <= voice * voice;
    }

    /** The stacks of a place that still lie there, judged only where they can be seen. */
    private List<CompanionDeathSpots.Entry> liveEntries(ServerLevel level, CompanionDeathSpots.Spot place) {
        ServerLevel there = place.dimension().equals(level.dimension()) ? level : level.getServer().getLevel(place.dimension());
        List<CompanionDeathSpots.Entry> live = new ArrayList<>();
        for (CompanionDeathSpots.Entry entry : place.manifest()) {
            // A chunk that is not yet full keeps its entities queued: what lies there is walked to, not judged.
            if (!judgeable(there, entry)) { live.add(entry); continue; }
            if (alive(there, entry) != null) { found(entry); live.add(entry); continue; }
            // One look that found nothing does not strike the stack off: it is looked for again before it is believed gone.
            if (missingAgain(entry)) CompanionDeathSpots.get(level.getServer()).pruneEntry(c.getOwnerId(), place.id(), entry.id());
        }
        return live;
    }

    /** A stack looked for and not found once, but not yet often enough to be struck off: the place is asked again in a moment. */
    private boolean missedOnce(ServerLevel level, CompanionDeathSpots.Spot place) {
        ServerLevel there = place.dimension().equals(level.dimension()) ? level : level.getServer().getLevel(place.dimension());
        for (CompanionDeathSpots.Entry entry : place.manifest()) {
            Integer count = misses.get(entry.id());
            if (count != null && count < MISSES_BEFORE_GONE && judgeable(there, entry)) return true;
        }
        return false;
    }

    /**
     * Whether a look at a stack's own place means anything: the chunk is full and its entities are in place. A chunk
     * that is loaded but not yet full keeps whatever falls into it in a queue nobody hands out — {@code
     * isPositionEntityTicking} is false there too — and a full chunk hands out nothing saved in it until its entities
     * are read from disk, which the level does ticks later. A look that finds nothing in either proves nothing. Once
     * both are done the scan sees the stack even where the chunk does not tick it.
     */
    private boolean judgeable(ServerLevel level, CompanionDeathSpots.Entry entry) {
        if (level == null) return false;
        BlockPos pos = entry.blockPos();
        var chunk = level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
        return chunk != null && chunk.getFullStatus().isOrAfter(FullChunkStatus.FULL)
                && level.areEntitiesLoaded(ChunkPos.asLong(pos));
    }

    /** Counts a look that found nothing; true only once the stack has been missed twice in a row. */
    private boolean missingAgain(CompanionDeathSpots.Entry entry) {
        return misses.merge(entry.id(), 1, Integer::sum) >= MISSES_BEFORE_GONE;
    }

    /** A stack was seen: whatever it was missed for, the count starts over. */
    private void found(CompanionDeathSpots.Entry entry) {
        misses.remove(entry.id());
    }

    private void start(CompanionDeathSpots.Spot place, List<CompanionDeathSpots.Entry> live, ServerLevel level, int number) {
        spot = place;
        placeNumber = number;
        setOutFrom = c.blockPosition();
        if (lastDropped >= 0) { say("№" + lastDropped + " — бросил."); lastDropped = -1; }
        original = List.copyOf(live);
        dive.forget();
        ledger.clear();
        takenAtStart.clear();
        mergedCredit.clear();
        for (CompanionDeathSpots.Entry entry : live) {
            ledger.put(entry.id(), new Verdict(Fate.PENDING, 0, entry.count(), ""));
            // What he picked up on his way here is not this walk's doing: the ledger counts what the walk itself took.
            takenAtStart.put(entry.id(), c.loot.takenByMe(entry.id()));
        }
        target = null;
        routedPos = null;
        repathAt = 0;
        entryTicks = 0;
        approach = 0;
        closest = Double.MAX_VALUE;
        ticks = 0;
        nearest = Double.MAX_VALUE;
        nearerAt = 0;
        giveUpAt = level.getGameTime() + PATIENCE_TICKS * 2
                + (long) (Math.sqrt(c.blockPosition().distSqr(place.pos())) * TICKS_PER_BLOCK);
        latestEnd = giveUpAt + PATIENCE_TICKS * 2;
        // Water is walked like a player walks it: he wades, and he swims where it is deep enough to float.
        c.getNavigation().setCanFloat(true);
    }

    /** One tick of the walk: true while it goes on. */
    public boolean tick() {
        if (spot == null) return false;
        if (!(c.level() instanceof ServerLevel level)) { stop(); return false; }
        // The player turned the feature off: the walk ends here, as he asked, without a word about it.
        if (!c.deathRecovery()) { stop(); return false; }
        // A typed «/companion stay» or «guard» comes past the plan's way in, where an order takes the walk away.
        if (toldToStay()) { giveWay(); return false; }
        ticks++;
        // Moved out of the dimension by something else: the place waits, and the try was none of its own.
        if (!level.dimension().equals(spot.dimension())) {
            CompanionDeathSpots.get(level.getServer()).refundAttempt(c.getOwnerId(), spot.id());
            stop();
            return false;
        }
        double way = Math.sqrt(c.distanceToSqr(spot.pos().getCenter()));
        if (way + 1 < nearest) { nearest = way; nearerAt = ticks; }
        if (ticks - nearerAt > STUCK_TICKS || level.getGameTime() > giveUpAt) {
            finish(level);
            return false;
        }
        // Not loaded yet: the walk goes to the coordinates and the chunk loads on the way; nothing can be judged before that.
        if (!level.hasChunkAt(spot.pos())) {
            underWay();
            c.movementIntent(spot.pos());
            c.travel().toward(spot.pos(), NEAR);
            return true;
        }
        refresh(level);
        // Down for a stack or on the way back with it: nothing else is chosen till he is at the air again.
        if (dive.tick(level)) { diveOn(level); return true; }
        CompanionDeathSpots.Entry entry = nextEntry(level);
        if (entry == null) {
            // Nothing left to walk at now, but a stack in a chunk nobody has loaded yet is not gone: walk to the place.
            if (unjudged(level)) { c.movementIntent(spot.pos()); c.travel().toward(spot.pos(), NEAR); return true; }
            finish(level);
            return false;
        }
        ItemEntity item = alive(level, entry);
        if (item == null) return true;
        // A new stack to fetch: the patience and the way belong to this stack, not to the walk.
        if (!entry.id().equals(target)) { target = entry.id(); entryTicks = 0; approach = 0; closest = Double.MAX_VALUE; repathAt = 0; routedPos = null; }
        c.movementIntent(item.blockPosition());
        // Arrival is the pickup's own reach, not a guess of two blocks: from there the game's pickup takes the stack.
        if (c.loot.touches(c.position(), item)) {
            c.getNavigation().stop();
            if (entryTicks == 0 && !c.canStoreDrops(List.of(item.getItem().copyWithCount(1)))) makeRoom(level);
            entryTicks++;
            if (entryTicks > WAIT_IN_REACH) giveUpEntry(entry, item, dive.inReachReason(item));
            return true;
        }
        // A step that brings him nearer is progress, whatever the clock says: a long way to a stack is not a stuck walk.
        double distance = c.distanceToSqr(item);
        if (distance + .05 < closest) { closest = distance; approach = 0; }
        else approach++;
        if (approach > approachPatience(distance)) { if (dive.otherAir()) approach = 0; else giveUpEntry(entry, item, "не дошёл"); return true; }
        boolean drifted = routedPos == null || !routedPos.equals(item.blockPosition());
        if (drifted || ticks >= repathAt || c.getNavigation().isDone() || c.getNavigation().isStuck()) {
            repathAt = ticks + REPATH;
            routedPos = item.blockPosition().immutable();
            if (!CompanionLava.safeToFetch(level, routedPos)) {
                giveUpEntry(entry, item, CompanionLava.at(level, routedPos) ? "в лаве" : "рядом течёт лава");
                return true;
            }
            Set<BlockPos> cells = dive.standCells(level, item);
            if (cells.isEmpty()) { giveUpEntry(entry, item, CompanionDeathDive.standReason(level, item)); return true; }
            // Under water it is a dive from the air beside it, not a walk: no walking route goes down, and none counts air.
            var plan = dive.plan(level, item, cells);
            if (plan != null) {
                if (plan.leave() != null) { giveUpEntry(entry, item, plan.leave()); return true; }
                if (!c.canStoreDrops(List.of(item.getItem().copyWithCount(1)))) {
                    makeRoom(level);
                    if (!c.canStoreDrops(List.of(item.getItem().copyWithCount(1)))) { dive.reset(); giveUpEntry(entry, item, "сумка полна"); return true; }
                }
                if (plan.busy()) { if (dive.diving()) { underWay(); diveOn(level); } return true; }
                cells = plan.walkTo();
            }
            if (!(c.getNavigation() instanceof CompanionNavigation nav)) return true;
            // The way is searched in this tick's share, not whole: whole, a way to a stack he cannot reach took 38-49 ms of one tick
            // (02.12, dark forest). Not done yet: the same search goes on next tick (a few ticks; a leg he walks goes on meanwhile).
            Path path = nav.search(cells, 0);
            if (path == CompanionNavigation.BUSY) { repathAt = ticks; return true; }
            // No cell to stand in yet (he is in the air, on a ladder): not a verdict, ask again next tick.
            if (path == null) return true;
            if (!path.canReach()) {
                // A search that ran out of its cells saw only part of the world: it proves nothing about the way it did
                // not look at, so the leg it did find is walked and the way is asked again from there. So is a way as long as
                // one search goes: slantwise a stack within its range by the straight line is past it by the cells walked.
                double range = c.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.FOLLOW_RANGE);
                if (nav.lastSearchExhausted() || path.getEndNode() != null && path.getEndNode().walkedDistance > range - 2) { underWay(); CompanionMiningNavigation.walk(c, path); return true; }
                if (item.distanceToSqr(c) <= range * range) {
                    dev.aicompanion.AICompanionMod.LOGGER.debug("[death] no route from {} to {} ({} cells)",
                            c.blockPosition(), item.blockPosition(), cells.size());
                    // The air beside it may be a shut pocket: the next one is tried.
                    if (!dive.otherAir()) giveUpEntry(entry, item, "нет пути");
                    return true;
                }
                // A stack farther than one search sees: walk the leg it does see, and search again from there.
            }
            underWay();
            CompanionMiningNavigation.walk(c, path);
        }
        return true;
    }

    /** A dive is the walk going on, not a stuck one; each stack has only so many dives. Waiting at the air is not held open for ever. */
    private void diveOn(ServerLevel level) {
        nearerAt = ticks;
        approach = 0;
        giveUpAt = Math.min(latestEnd, Math.max(giveUpAt, level.getGameTime() + PATIENCE_TICKS));
    }

    /** There is a way this time: now he says that he goes. */
    private void underWay() {
        if (!quiet) return;
        quiet = false;
        say("Иду за вещами №" + number() + ".");
    }

    /** Walking at one stack this long without getting any nearer gives it up: the patience covers the way's length too. */
    private static int approachPatience(double distance) {
        return APPROACH_PATIENCE + (int) (Math.sqrt(distance) * APPROACH_PER_BLOCK);
    }

    /** Judges every stack of the manifest that can be seen: gone ones leave it, taken ones are entered in the ledger. */
    private void refresh(ServerLevel level) {
        for (CompanionDeathSpots.Entry entry : original) {
            Verdict known = ledger.get(entry.id());
            if (known != null && known.fate() != Fate.PENDING) continue;
            // Not judged where the chunk is not full: a look there sees nothing, and nothing is not gone.
            if (!judgeable(level, entry)) continue;
            ItemEntity item = alive(level, entry);
            int mine = takenOf(entry);
            if (item != null) {
                found(entry);
                // Still lying there: part of it in his bag is a part taken, the rest is still his errand.
                if (mine > 0) ledger.put(entry.id(), new Verdict(Fate.PENDING, mine, item.getItem().getCount(), ""));
                continue;
            }
            // A stack looked for once and not found is asked for again next tick before it is called gone.
            if (!missingAgain(entry)) continue;
            // Vanilla merges stacks of one item into one entity: what went into a neighbour is in the bag with it, not lost.
            int credited = withMergedSurplus(level, entry, mine);
            Verdict now;
            if (credited >= entry.count()) now = new Verdict(Fate.TAKEN, entry.count(), 0, "");
            else if (credited > 0) now = new Verdict(Fate.PARTIAL, credited, 0, "остальное пропало");
            else now = new Verdict(Fate.GONE, 0, 0, goneReason(level, entry));
            ledger.put(entry.id(), now);
            CompanionDeathSpots.get(level.getServer()).pruneEntry(c.getOwnerId(), spot.id(), entry.id());
        }
    }

    /** What this walk has taken of one stack: what its own entity gave him since the walk began. */
    private int takenOf(CompanionDeathSpots.Entry entry) {
        return Math.max(0, c.loot.takenByMe(entry.id()) - takenAtStart.getOrDefault(entry.id(), 0));
    }

    /**
     * What of a stack the game merged into a neighbour of the same item is accounted for: his own take of this entity,
     * plus the count that went into the neighbour, read off what the walk has of that item beyond the record of the
     * stacks it took it from (taken into the bag or still lying in them). A merged stack is not a lost one: its count
     * went where the ledger can see it, and «остальное пропало» must not be said of what is in the bag.
     */
    private int withMergedSurplus(ServerLevel level, CompanionDeathSpots.Entry entry, int mine) {
        int need = entry.count() - mine;
        if (need <= 0) return mine;
        int surplus = 0;
        for (CompanionDeathSpots.Entry other : original) {
            if (!other.item().equals(entry.item())) continue;
            ItemEntity floor = alive(level, other);
            int held = takenOf(other) + (floor == null ? 0 : floor.getItem().getCount());
            surplus += Math.max(0, held - other.count());
        }
        int available = Math.max(0, surplus - mergedCredit.getOrDefault(entry.item(), 0));
        int credited = Math.min(need, available);
        if (credited > 0) mergedCredit.merge(entry.item(), credited, Integer::sum);
        return mine + credited;
    }

    /** The nearest stack still to fetch, among the manifest entries that lie in a loaded chunk. */
    private CompanionDeathSpots.Entry nextEntry(ServerLevel level) {
        CompanionDeathSpots.Entry best = null;
        double bestDistance = Double.MAX_VALUE;
        for (CompanionDeathSpots.Entry entry : original) {
            Verdict verdict = ledger.get(entry.id());
            if (verdict == null || verdict.fate() != Fate.PENDING) continue;
            ItemEntity item = alive(level, entry);
            if (item == null) continue;
            double distance = item.distanceToSqr(c);
            if (distance < bestDistance) { bestDistance = distance; best = entry; }
        }
        return best;
    }

    /**
     * A stack of the walk not judged yet: its chunk not loaded, or a look that found nothing not yet repeated. The walk
     * goes to the place meanwhile; the next ticks ask again, and only then is the stack called gone.
     */
    private boolean unjudged(ServerLevel level) {
        for (CompanionDeathSpots.Entry entry : original) {
            Verdict verdict = ledger.get(entry.id());
            if (verdict != null && verdict.fate() != Fate.PENDING) continue;
            if (!judgeable(level, entry)) return true;
            // An entry still lying there would have been picked by nextEntry: one without a stack is a miss to confirm.
            if (alive(level, entry) == null) return true;
        }
        return false;
    }

    private ItemEntity alive(ServerLevel level, CompanionDeathSpots.Entry entry) {
        Entity entity = level.getEntity(entry.id());
        if (entity instanceof ItemEntity item && item.isAlive() && !item.getItem().isEmpty()) return item;
        if (entity != null) return null;
        // A chunk that does not tick its entities need not hand them out by id: the scan of the loaded sections is what
        // sees the stack there, and the walk is not fooled into calling it gone.
        var found = level.getEntitiesOfClass(ItemEntity.class, new AABB(entry.pos().add(-1, -1, -1), entry.pos().add(1, 1, 1)),
                item -> item.getUUID().equals(entry.id()) && item.isAlive() && !item.getItem().isEmpty());
        return found.isEmpty() ? null : found.get(0);
    }

    /** What the death line says of the things that fell at {@code cell}. */
    public static String fellNote(Level level, BlockPos cell, boolean dropped) {
        if (!dropped) return ".";
        // By the cell, not the damage: burning to death on dry ground leaves the things whole. Netherite outlives lava, hence «скорее всего».
        if (cell.getY() < level.getMinBuildHeight()) return ". Его вещи упали в пустоту.";
        if (CompanionLava.at(level, cell)) return ". Его вещи упали в лаву и, скорее всего, сгорели.";
        if (level.getBlockState(cell).is(net.minecraft.tags.BlockTags.FIRE)) return ". Его вещи упали в огонь и, скорее всего, сгорели.";
        return ". Все его вещи выпали там и не пропадут — их можно забрать.";
    }

    /** Why a stack that is no longer there is gone, in the game's own terms. */
    private String goneReason(ServerLevel level, CompanionDeathSpots.Entry entry) {
        if (CompanionLava.at(level, entry.blockPos())) return "сгорело в лаве";
        var state = level.getBlockState(entry.blockPos());
        if (state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE)) return "сгорело";
        // Vanilla merges a stack into a neighbour of the same item within half a block; the survivor is not this entity.
        for (ItemEntity other : level.getEntitiesOfClass(ItemEntity.class, new AABB(entry.pos().add(-.5, -.5, -.5), entry.pos().add(.5, .5, .5)),
                found -> found.isAlive() && !found.getItem().isEmpty() && found.getItem().getItem() == itemOf(entry)))
            return "слилось с соседней стопкой";
        return "пропало";
    }

    private static net.minecraft.world.item.Item itemOf(CompanionDeathSpots.Entry entry) {
        ResourceLocation id = ResourceLocation.tryParse(entry.item());
        return id == null ? null : BuiltInRegistries.ITEM.get(id);
    }

    /** Records what became of one stack and moves on to the next: never a long stand at one place. */
    private void giveUpEntry(CompanionDeathSpots.Entry entry, ItemEntity item, String reason) {
        int mine = takenOf(entry);
        int left = item == null ? 0 : item.getItem().getCount();
        Fate fate;
        if (left > 0) fate = mine > 0 ? Fate.PARTIAL : Fate.UNREACHABLE;
        else if (mine >= entry.count()) fate = Fate.TAKEN;
        else fate = mine > 0 ? Fate.PARTIAL : Fate.GONE;
        ledger.put(entry.id(), new Verdict(fate, mine, left, reason));
        target = null;
        routedPos = null;
        repathAt = 0;
        entryTicks = 0;
        approach = 0;
        closest = Double.MAX_VALUE;
        c.getNavigation().stop();
        c.work.route.stop();
        dev.aicompanion.AICompanionMod.LOGGER.debug("[death] stack {}: {} ({})", entry.id(), fate, reason);
    }

    /**
     * Done for now: the report comes from the ledger alone, and it is a notice, never an explanation. Everything of the
     * walk in his bag is «Забрал свои вещи»; a part of it is «Забрал часть вещей» and the place waits for the next walk;
     * nothing taken at all is «Не смог забрать вещи». A place with nothing left is forgotten and not spoken of again.
     */
    private void finish(ServerLevel level) {
        refresh(level);
        int taken = 0;
        boolean anythingLeft = false;
        for (CompanionDeathSpots.Entry entry : original) {
            Verdict verdict = ledger.get(entry.id());
            if (verdict == null) verdict = new Verdict(Fate.PENDING, 0, entry.count(), "не дошёл");
            switch (verdict.fate()) {
                case TAKEN -> taken++;
                case GONE -> { }
                // Nothing of it left is taken, whatever the merges did to its count.
                case PARTIAL -> { if (verdict.left() <= 0) taken++; else anythingLeft = true; }
                case UNREACHABLE -> anythingLeft = true;
                case PENDING -> anythingLeft = true;
            }
        }
        if (taken > 0 && !anythingLeft) CompanionAgendaBelongings.fetched(c.level().getServer(), c.getOwnerId(), spot.dimension(), spot.pos());
        if (!original.isEmpty() && taken == original.size()) {
            forget(level);
            say("Забрал свои вещи.");
            return;
        }
        boolean noWay = false;
        // Why the water keeps a stack, and where it lies; null with none.
        var wet = wetLeft(level);
        UUID place = spot.id();
        if (anythingLeft) {
            // A walk that turned back only because the bag was full costs no try: the place waits for room, not for a budget.
            // Nor does one that never began, with no way from where he stands: the full run of 30.12, back beside the player far below the fortress he
            // had died in, he spent five tries in three minutes without a step and left a whole diamond set there for good.
            noWay = taken == 0 && setOutFrom.closerThan(c.blockPosition(), SAME_SPOT) && onlyReason("нет пути");
            // Too far or too hurt for a dive costs no try; dives in vain do, or the walk would be tried without end.
            boolean deep = onlyReason(CompanionDeathDive.UNDER_WATER), tooHurt = wet != null && CompanionDeathDive.HURT.equals(wet.getKey());
            if (noWay || deep || onlyReason(CompanionDeathDive.DIVED)) noWayFrom.put(spot.pos(), c.blockPosition()); else noWayFrom.remove(spot.pos());
            if (noWay || deep || tooHurt || onlyReason("сумка полна")) CompanionDeathSpots.get(level.getServer()).refundAttempt(c.getOwnerId(), spot.id());
            // Something of his is still lying there: the place waits, and is tried again in tens of seconds, not minutes.
            triedAt.put(spot.pos(), level.getGameTime());
            stop();
        } else {
            forget(level);
        }
        if (wet != null) {
            String line = dive.line(place, wet.getKey(), wet.getValue(), taken > 0);
            if (line != null) say(line); else if (taken > 0) say("Забрал часть вещей.");
        } else if (taken > 0 || !quiet) say(taken > 0 ? "Забрал часть вещей." : noWay ? "К своим вещам отсюда не пройду. Подведи ближе — заберу." : "Не смог забрать вещи.");
    }

    /** The water's reason and the place of a stack it keeps; his hurt first, for that one he comes back by himself. */
    private Map.Entry<String, BlockPos> wetLeft(ServerLevel level) {
        Map.Entry<String, BlockPos> found = null;
        for (CompanionDeathSpots.Entry entry : original) {
            Verdict verdict = ledger.get(entry.id());
            ItemEntity item = alive(level, entry);
            if (item == null || verdict == null || !CompanionDeathDive.wet(verdict.reason())) continue;
            if (found == null || CompanionDeathDive.HURT.equals(verdict.reason())) found = Map.entry(verdict.reason(), item.blockPosition());
        }
        return found;
    }

    /** Whether every stack that stayed stayed for this: the bag was full, or there was no way. */
    private boolean onlyReason(String reason) {
        boolean anyLeft = false;
        for (CompanionDeathSpots.Entry entry : original) {
            Verdict verdict = ledger.get(entry.id());
            if (verdict == null) return false;
            if (verdict.fate() == Fate.TAKEN || verdict.fate() == Fate.GONE) continue;
            anyLeft = true;
            if (!reason.equals(verdict.reason())) return false;
        }
        return anyLeft;
    }

    private void forget(ServerLevel level) {
        CompanionDeathSpots.get(level.getServer()).taken(c.getOwnerId(), spot.id());
        stop();
    }

    /** A full bag is made room in by letting the cheapest junk go, never a diamond; what is dropped is marked as junk. */
    private void makeRoom(ServerLevel level) {
        while (room() == 0) {
            int worst = -1;
            double worstWorth = Double.MAX_VALUE;
            for (int slot = 0; slot < c.getContainerSize(); slot++) {
                ItemStack stack = c.getItem(slot);
                if (stack.isEmpty()) continue;
                double worth = CompanionBelongings.worth(stack);
                if (worth < worstWorth) { worstWorth = worth; worst = slot; }
            }
            if (worst < 0 || worstWorth >= CompanionBelongings.WORTH_GOING) return;
            ItemStack stack = c.getItem(worst);
            c.setItem(worst, ItemStack.EMPTY);
            ItemEntity junk = c.spawnAtLocation(stack, .5F);
            // Junk he let go to make room: never part of a death place again, whoever picks it up.
            if (junk != null) junk.getPersistentData().putBoolean(CompanionBag.JUNK, true);
        }
    }

    /** An empty slot: a new stack needs one, a half stack of dirt will not take a diamond. */
    private int room() {
        int free = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).isEmpty()) free++;
        return free;
    }

    /**
     * An order of the player arrived: it comes first, so the walk gives way at once. The place stays (his things are still
     * lying there), the try it cost is given back, and he sets out again only once the order is done and a while has passed:
     * «за мной» leaves him idle, and he must not walk off a second after being told. «Стой» and «охраняй» hold longer (toldToStay).
     */
    void giveWay() {
        if (spot == null) return;
        if (c.getOwnerId() != null && c.level().getServer() != null)
            CompanionDeathSpots.get(c.level().getServer()).refundAttempt(c.getOwnerId(), spot.id());
        stop();
        sent = null;
        heldUntil = c.level().getGameTime() + ORDER_HOLD_TICKS;
        say("Ладно, за вещами схожу потом.");
    }

    /** A new fall at a place clears the wait that a previous walk there left behind. */
    public void freshPlace(net.minecraft.core.BlockPos pos) { triedAt.remove(pos); noWayFrom.remove(pos); }

    /** He fell on the way: the death is charged to the place, and a long goal has had its one try for it (the body that comes back would not know). */
    void died() {
        var server = c.level().getServer();
        if (spot != null && c.getOwnerId() != null && server != null) {
            CompanionDeathSpots.get(server).deathOnTheWay(c.getOwnerId(), spot.id());
            CompanionAgendaBelongings.fetched(server, c.getOwnerId(), spot.dimension(), spot.pos());
        }
        stop();
    }

    /** Stops the walk but keeps the place: his things are still there. */
    void stop() {
        dive.reset();
        spot = null;
        original = List.of();
        c.travel().reset();
        c.movementIntent(null);
        c.getNavigation().stop();
    }

    void cancel() {
        if (spot != null && c.level().getServer() != null) CompanionDeathSpots.get(c.level().getServer()).taken(c.getOwnerId(), spot.id());
        stop();
    }

    private void say(String line) {
        lastLine = line;
        c.autonomySay(line);
        dev.aicompanion.AICompanionMod.LOGGER.debug("[death] says: {}", line);
    }
}
