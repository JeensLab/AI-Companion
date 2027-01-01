package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

final class CompanionOreMining {
    /** Where ore is worked from: within reach, in sight, not on the ore's own block, where its drop can be picked up. */
    private static final CompanionRoute.Need APPROACH = new CompanionRoute.Need(CompanionReach.WORK_REACH, false, true, true, true);
    final CompanionWork w;
    /** Ores left alone this order, for the report: lava runs in and he has nothing to plug it with / a spring runs in and nothing is left to plug it with / the ore lies on lava / a lava fall stands beside it. */
    private final Set<BlockPos> lackedPlugs = new HashSet<>(), lackedSpringPlugs = new HashSet<>(), overLava = new HashSet<>(), lavaFalls = new HashSet<>();
    /** What each item the ore blocks of this order dropped was worth in his bag before the first of them broke: «lost» is when none of it came. */
    private final Map<Item, Integer> oreDrops = new HashMap<>();
    /** The items the ore block broken last dropped: the drop is taken before the next block goes, as a player picks up what he cut free. */
    private final Set<Item> brokenDrop = new HashSet<>();
    /** The flooded cells of his tunnel he has passed: his own way, not a pond, whatever is dug beside them. */
    private final Set<BlockPos> wayWater = new HashSet<>();
    /** Where the order began, the way out when no tunnel of it set a better exit; the stand the stair dug out of a pit leads to; the steps of that stair so far. */
    private BlockPos home, pitStand, lastPitStand;
    private int pitSteps, dugCells;
    /** A block was broken since the last look for ore: what it opened is looked at once, when the candidates run out. */
    private boolean opened;
    /** Blocks already known (the rest of a vein, a block seen a moment ago) kept across a re-look that starts before they were tried. */
    private List<BlockPos> keptCandidates;
    /** Whether no walk leads from where he is to {@link #home} (the order ended in a pit); null while that is not known. */
    private Boolean noWalkHome;
    /** An order for all of it has met a full bag: nothing more is dug but what lets him out, while the drops still fit. */
    private boolean bagFull;
    /** Ores of an order for all left because what lies on the way to them does not fit into the bag. */
    private final Set<BlockPos> noRoom = new HashSet<>();
    /** Of an order for all: the pickaxe is gone and no new one could be made. */
    private boolean noPickaxe;
    /** The blocks of this order for all mined before it was put aside (CompanionParkedOrder): counted with the rest. */
    private int minedBefore;
    private long homeWork = -1;
    private static final int MAX_PIT_STEPS = 24, PIT_DEPTH = 2, PLAYER_NEAR = 8;
    /** The refusal when no ore of the kind is in sight; the goal of diamonds reads it as «go down the mine» (CompanionAgendaWaits). */
    static final String NOT_SEEN = "Не вижу рядом руды";
    static final String NO_MORE = "Больше доступной руды";
    /**
     * Blocks wanted by an order for «всё» (CompanionWork.ALL_CARRIED): a number never reached, so it ends with the reachable ore in sight
     * or with the room in the bag. Each block of it mined gives the order its ten minutes anew.
     */
    static final int ALL = Integer.MAX_VALUE;
    private static final String BAG_FULL = "В сумке нет места для добычи. Освободи место или попроси сложить ресурсы в сундук.";

    static int wanted(int count) { return count == CompanionWork.ALL_CARRIED ? ALL : count; }

    /** «3 из 5»; with no number ordered, only what is mined. */
    static String tally(int mined, int wanted) { return wanted == ALL ? "добыто " + mined : mined + " из " + wanted; }

    CompanionOreMining(CompanionWork w) { this.w = w; }

    /** Every ore order as it starts: the rest of an order for all put aside goes on from what that had mined. */
    void carryOn() {
        oreDrops.clear(); noRoom.clear(); noPickaxe = false; minedBefore = 0;
        mayLookByPlayer = !CompanionEvents.goalDispatching() && !w.owner.autonomy().running();
        var part = w.owner.parked.takeCarried(w.oreWanted == ALL ? "minecraft:" + w.ore.key() + "_ore" : null);
        if (part == null) return;
        w.oreMined = minedBefore = part.mined();
        w.oreDropsBefore = part.dropsBefore();
    }

    /**
     * A preparation of an order for all that failed (no new pickaxe) after ore was mined is no failure: the order ends as one with no
     * more to dig, by way of the climb out, and keeps its count.
     */
    boolean endsWithWhatWasMined(CompanionActionResult result) {
        boolean preparing = w.job == CompanionWork.Job.ORE && (w.ironPrep || w.phase != CompanionWork.Phase.ORE && w.phase != CompanionWork.Phase.PACK);
        if (!preparing || result.success() || result.status() == CompanionActionResult.Status.CANCELLED) return false;
        boolean goal = w.goalOre != null;
        if ((goal ? w.goalOreWanted : w.oreWanted) != ALL || (goal ? w.goalOreMined : w.oreMined) == 0) return false;
        if (goal) ironStageDone();
        // Raw iron from the bag goes to the furnace with no goal ore aside: its stage is over too, or the end starts it again.
        w.ironPrep = false;
        noPickaxe = w.oreDone = true;
        w.phase = CompanionWork.Phase.ORE; w.oreTunnel.clear(); w.resetTarget();
        w.deadline = Math.max(w.deadline, w.owner.level().getGameTime() + 20 * 300);
        return true;
    }

    /** Farther than this from the player he does not go to him for a second look. */
    private static final int LOOK_BY_PLAYER_BLOCKS = 32;
    /** The player's own order, and he has not been to the player for a second look yet. */
    private boolean mayLookByPlayer;

    /**
     * Not one ore in sight from where he stood: the player may well ask for what lies before his own eyes, round a corner from him. Once an
     * order he walks up to the player and looks from there; nothing there either, and the refusal is the old one.
     */
    private boolean lookByPlayer(ServerLevel level) {
        var player = w.owner.getOwnerPlayer();
        if (!mayLookByPlayer) return false;
        if (w.oreFound > 0 || w.oreMined > 0 || w.ironPrep || player == null || !player.isAlive() || player.level() != level
                || w.owner.distanceToSqr(player) > LOOK_BY_PLAYER_BLOCKS * LOOK_BY_PLAYER_BLOCKS
                || w.oreSearch != null && w.owner.blockPosition().distSqr(w.oreSearch.origin()) <= 1 && w.owner.distanceToSqr(player) <= 9 && w.owner.hasLineOfSight(player)) { mayLookByPlayer = false; return false; }
        w.owner.workStatus("Отсюда «" + w.ore.oreName + "» не видно. Подойду к тебе и посмотрю.");
        w.owner.movementIntent(player.blockPosition());
        if (w.route.follow(player.blockPosition(), 3) == CompanionTravel.Step.WALKING) return true;
        // Beside him, or as near as the way goes: either is another place to look from.
        mayLookByPlayer = false;
        w.owner.travel().reset(); w.route.stop();
        w.oreSearch = null; w.oreCandidates = null;
        return true;
    }

    void beginOrder() {
        long order = w.owner.activeWorkId();
        if (order == homeWork) return;
        homeWork = order; home = w.owner.blockPosition(); pitStand = lastPitStand = null; pitSteps = dugCells = 0; noWalkHome = null; opened = bagFull = false; keptCandidates = null;
        w.oreWaitAnswers = 0;
        // Every order starts its own wait for the last drop: the ticks a previous order stood waiting are not this one's.
        w.oreLootWait = 0;
    }

    /** The pickaxe this ore needs: the best carried one that really drops it, otherwise made the usual way. */
    /**
     * Iron for a tool, recounted from the bag at every step: enough ingots — the tool; raw iron — the furnace;
     * nothing — iron ore first. Each stage reports back here instead of ending the work.
     */
    void ironStep(ServerLevel level) {
        beginOrder();
        // Each stage of the chain gets its own five minutes; one ten-minute budget for ore, furnace, bench and goal was too tight.
        w.deadline = Math.max(w.deadline, level.getGameTime() + 20 * 300);
        int ingots = w.items.countCarried(Items.IRON_INGOT), missing = w.ironNeeded - ingots;
        String tool = "«" + CompanionWork.itemName(w.ironTool) + "»";
        if (missing <= 0) {
            w.requestedItem = w.ironTool; w.requestedCount = w.ironToolCount; w.craftAttempts = 0;
            w.owner.workStatus("Железа хватает, делаю " + tool + ".");
            w.phase = CompanionWork.Phase.CRAFT; w.resetTarget();
            return;
        }
        int raw = w.items.countCarried(Items.RAW_IRON);
        if (raw > 0) {
            if (++w.ironSmelts > 3) { w.finish(false, "Для " + tool + " не хватает железных слитков: печь не отдала нужное. Вещи у меня."); return; }
            w.smelt = CompanionSmelting.resolve(level, "minecraft:raw_iron", w.items.carriedItems());
            if (w.smelt == null) { w.finish(false, "В этом мире нет рецепта плавки сырого железа."); return; }
            w.smeltCount = Math.min(raw, missing); w.requestedCount = w.smeltCount; w.smeltAll = w.whole = false;
            w.lots.clear(); w.triedFurnaces.clear(); w.heading = w.furnaceRoom = null; w.ownFurnaceFailed = w.furnacesShort = false; w.furnacesPlaced = 0; w.craftAttempts = 0;
            w.ironPrep = true; w.phase = CompanionWork.Phase.FURNACE; w.resetTarget();
            w.owner.workStatus("Для " + tool + " переплавлю " + w.smeltCount + " сырого железа.");
            return;
        }
        if (++w.ironMines > 2) { w.finish(false, "Для " + tool + " нужно ещё " + missing + " железных слитков, а железной руды больше не набрал. Вещи у меня."); return; }
        if (w.job == CompanionWork.Job.ORE && w.goalOre == null) {
            w.goalOre = w.ore; w.goalOreWanted = w.oreWanted; w.goalOreMined = w.oreMined; w.goalOreDropsBefore = w.oreDropsBefore; w.goalOreExit = w.oreExit;
        }
        w.ore = CompanionOre.Kind.IRON; w.oreWanted = missing; w.oreMined = w.oreFound = w.oreUnreachable = w.orePickaxeAttempts = 0;
        w.oreDone = w.oreChoosing = w.oreLootRetried = false; w.oreLootWait = 0; w.oreSearch = null; w.oreCandidates = null; w.oreRejected.clear(); w.oreOffFoot.clear(); w.oreNoTunnel.clear(); w.oreNoReturn.clear(); w.oreTunnel.clear(); w.oreExit = null;
        w.oreDropsBefore = w.items.countCarried(Items.RAW_IRON);
        w.orePromised = false;
        w.ironPrep = true; w.phase = CompanionWork.Phase.ORE_PICK; w.resetTarget();
        w.owner.workStatus("Для " + tool + " нужно " + w.ironNeeded + " железных слитков. Иду за железной рудой.");
    }

    /** The preparation stage is over: the ore the order is about comes back, and the iron is recounted. */
    void ironStageDone() {
        w.ironPrep = false;
        if (w.goalOre != null) {
            w.ore = w.goalOre; w.oreWanted = w.goalOreWanted; w.oreMined = w.goalOreMined; w.oreDropsBefore = w.goalOreDropsBefore;
            w.oreFound = w.oreUnreachable = w.orePickaxeAttempts = 0; w.oreDone = w.oreChoosing = w.oreLootRetried = false; w.oreLootWait = 0; w.orePromised = false;
            w.oreSearch = null; w.oreCandidates = null; w.oreRejected.clear(); w.oreOffFoot.clear(); w.oreNoTunnel.clear(); w.oreNoReturn.clear(); w.oreTunnel.clear(); w.oreExit = w.goalOreExit; w.goalOre = null;
        }
        w.phase = CompanionWork.Phase.IRON; w.resetTarget();
    }

    /**
     * The mine is done by its promise met in the bag or by its blocks broken: the way comes down, the drops are looked for,
     * he climbs out — a pit with no walk out of it gets a stair dug up (CompanionOreMining#climbOutOfOre).
     */
    private void finishMine(ServerLevel level) {
        w.oreDone = true;
        // The rest of the tunnel to an ore the order no longer needs is not dug (only the stair out of a pit is, from here on).
        if (pitSteps == 0) w.oreTunnel.clear();
        // The way's own column comes down before the drop is looked for (PATH7): he steps down dismantling it behind him,
        // and a bridge of his stays standing as any bridge does. The pickup waits while the way is his.
        if (w.owner.temporaryPillar.isActive() || w.owner.temporaryPillar.isRecovering()) {
            w.owner.temporaryPillar.requestCleanup();
            return;
        }
        // A drop that fell into a pocket while the rest of the vein still closed it is reachable now: one more round.
        if (!w.oreLootRetried && !CompanionWorkOre.oreOrderMet(w) && CompanionLootWatches.stillLies(w.owner.loot, brokenDrop)) {
            w.oreLootRetried = true; w.owner.retryHarvestPickup(); return;
        }
        // The last drop may still be falling, lying below the column that was the way, or on its way to the bag: the order waits
        // for it, bounded, so it ends with the drop in the bag rather than «выпавшее не достал» while the pickup is still walking
        // to it (the owner, 27.11: the drop fell below the column, the column stood, and the order stood with it). A drop the
        // pickup gave up is no pending loot, so an unreachable one costs no wait.
        if (!CompanionWorkOre.oreOrderMet(w) && CompanionLootWatches.stillLies(w.owner.loot, brokenDrop) && w.oreLootWait++ < CompanionPickUp.ORDER_TICKS) return;
        climbOutOfOre(level);
    }

    void mineOre(ServerLevel level) {
        beginOrder();
        // The drop of the block just broken fell below the column that was the way to it: nothing brings it up to him where he
        // stands, so the column comes down now and the drop is taken from the ground (the owner, 27.11: half a minute on top of
        // the column over a drop below it, then the column broken by hand).
        if (!w.oreDone && CompanionLootWatches.waitsBelowHisColumn(w.owner.loot)) { w.owner.temporaryPillar.requestCleanup(); return; }
        // His own way down is being walked: no next ore and no walk until it is down (the pickup waits for the same descent).
        if (w.owner.temporaryPillar.isRecovering() || w.owner.temporaryBridge.isRecovering()) return;
        // The bag answers, not the blocks broken: the drop it gained in the promise met is the order done (the owner, 26.11:
        // the ore mined, its drop picked up, and «с этим пока не справился»). What the world gave is promised separately: ore
        // opened by a break or in the vein is still taken while the player's own number is not met. Blocks mined are the count
        // for an ore whose drop is another item (silk touch, nether gold), and a promise short of the order looks again at what
        // the break has opened before it ends.
        if (w.oreDone || requestMet()) { finishMine(level); return; }
        if (w.oreMined >= w.oreWanted && (w.ironPrep || w.oreWanted >= w.oreRequested || !opened)) { finishMine(level); return; }
        if (w.oreMined >= w.oreWanted && w.oreCandidates != null) {
            keptCandidates = new ArrayList<>(w.oreCandidates);
            w.oreSearch = new CompanionOre.Search(level, w.oreSearch.origin(), w.owner, w.owner.getSearchRadius(), CompanionOre.MAX_DROP + 1, w.ore);
            w.oreCandidates = null;
            return;
        }
        // The drop of the ore just broken is taken first: a player picks up what he cut free before the next swing, and the
        // pickup has its own priority — the mine waits for it here rather than starting the next block over the drop (the
        // owner, 1.12: «должен как сломает сразу идти подбирать а не тупить»). A drop the pickup gave up is no wait.
        if (!brokenDrop.isEmpty() && CompanionLootWatches.stillLies(w.owner.loot, brokenDrop)) return;
        // The way's own climb is ticked every tick of its arc, the jump included: a body in the air is no reason to skip it.
        if (!w.owner.onGround() && !w.owner.isInWater()
                && !w.owner.temporaryPillar.isWayActive() && !w.owner.temporaryBridge.isActive()) return;
        if (w.oreCandidates == null) {
            if (w.oreSearch == null) {
                w.oreSearch = new CompanionOre.Search(level, w.owner.blockPosition(), w.owner, w.owner.getSearchRadius(), CompanionOre.MAX_DROP + 1, w.ore);
                lackedPlugs.clear(); lackedSpringPlugs.clear(); wayWater.clear(); overLava.clear(); lavaFalls.clear(); noRoom.clear();
            }
            if (!w.oreSearch.scan(level)) { w.owner.workStatus("Ищу «" + w.ore.oreName + "» в пределах " + w.oreSearch.radius() + " блоков."); return; }
            w.oreCandidates = new ArrayList<>(w.oreSearch.results(level)); w.oreCandidates.removeIf(pos -> !w.owner.errand.within(pos));
            // A block already known before this look — the rest of a vein the break opened — is no less there for not being in the
            // new scan's sight from where he now stands: it stays a candidate and is counted in what the world gives.
            int keptVisible = 0;
            if (keptCandidates != null) {
                Set<BlockPos> seen = new HashSet<>(w.oreCandidates);
                for (BlockPos pos : keptCandidates) {
                    if (!w.ore.is(level.getBlockState(pos)) || !w.owner.errand.within(pos) || w.oreRejected.contains(pos) || !seen.add(pos)) continue;
                    w.oreCandidates.add(pos); keptVisible++;
                }
                keptCandidates = null;
            }
            w.oreFound = w.oreCandidates.size();
            // The promise is what the world and the bag really give — what he holds, the drops on the ground and the ore in sight —
            // never past the number said (the owner, 26.11: one ore block over an order without a number is one, not four). A break
            // that opens more ore to his eyes grows the promise; what was promised once is never taken back.
            if (!w.ironPrep && w.oreWanted != ALL) {
                int onGround = CompanionPickUp.lying(level, w.owner.blockPosition(), w.owner.pickUpRadius(), w.dropId(), w.owner.getOwnerId());
                // What the order itself has given: blocks mined (silk touch, nether gold) or the raw drop that came of them, never
                // the same block as both and never the stock twice.
                int gained = CompanionWorkOre.oreGained(w);
                int held = w.oreBatch ? 0 : w.oreHeld();
                int stock = Math.max(0, held - gained);
                int delivered = CompanionWorkOre.oreDelivered(w);
                int bag = stock + Math.max(delivered, gained);
                int known = stock + Math.max(delivered, gained + onGround);
                int available = w.oreSearch.visibleCount(level, pos -> w.owner.errand.within(pos)) + keptVisible;
                int promised = bag + onGround + available == 0 && w.orePromised ? w.oreWanted
                        : CompanionWork.orePromise(w.oreRequested, known, available);
                w.oreWanted = w.orePromised ? Math.max(w.oreWanted, promised) : promised;
                w.orePromised = true;
                // The search has now said what the world gives: an order the bag already meets in that promise is done without a
                // dig, as every obtain is (the owner, 26.11: a redstone block in the bag, an ore about, and nothing to swing at).
                if (bag >= w.oreWanted) { finishMine(level); return; }
            }
            // The re-look has spoken: a promise it grew is in force for the stop by blocks.
            opened = false;
        }
        if (!w.oreTunnel.isEmpty()) { digOreTunnel(level); return; }
        if (w.target == null) {
            w.target = nextOre(level);
            if (w.target == null) {
                if (w.oreChoosing) { w.owner.workStatus("Ищу подход к «" + w.ore.oreName + "»."); return; }
                // A block broken since the last look may have opened the line to more ore: look again, once per such break, while the order is short.
                // The zone and the depth stay those of the round's own first look (the order's start, or where the iron stage began); only the eyes are where he stands now.
                if (opened && !requestMet()) {
                    w.oreSearch = new CompanionOre.Search(level, w.oreSearch.origin(), w.owner, w.owner.getSearchRadius(), CompanionOre.MAX_DROP + 1, w.ore);
                    w.oreCandidates = null;
                    return;
                }
                if (lookByPlayer(level)) return;
                w.oreDone = true; climbOutOfOre(level); return;
            }
            if (!w.oreTunnel.isEmpty()) return;
        }
        BlockState state = level.getBlockState(w.target);
        if (!w.ore.is(state)) { w.resetTarget(); return; }
        if (!opensSafely(level, w.target, false)) { rejectOre(); return; }
        if (!safeOreSwing(level, w.target)) return;
        if (w.items.prepareMiningTool(state)) return;
        w.owner.selectToolForBlock(state);
        if (!w.owner.getMainHandItem().isCorrectToolForDrops(state)) { w.resetTarget(); w.phase = CompanionWork.Phase.ORE_PICK; return; }
        // Ore at the feet in a wall leaves a one-high pocket: its drop and the rest of the vein would be out of sight and reach.
        // Like a player's 1x2, the block above goes first, unless it lets in lava or a spring he has nothing to plug: then the ore
        // goes from the pocket, as before (game 30.10: a spring behind that block cost him the ore).
        BlockPos head = w.target.above();
        BlockState above = level.getBlockState(head);
        // Under water there is no pocket to open and no spring to plug: the water is there already.
        boolean dive = w.dive.under(level, w.target);
        if (!dive && w.target.getY() <= w.owner.getBlockY() && head.getY() >= w.owner.getBlockY() && level.getBlockState(w.target.below()).isFaceSturdy(level, w.target.below(), Direction.UP)
                && !above.isAir() && !w.ore.is(above) && CompanionOre.tunnelable(above) && CompanionOre.safeTunnelCell(level, head)
                && lacksPlugs(level, List.of(head), null, ownWater(), true) == CompanionLava.Opening.SAFE) {
            w.oreTunnel.addFirst(head.immutable()); return;
        }
        // After the block over the ore: the cobblestone it gives may be the plug for a spring behind the ore.
        if (!dive && !opensSafely(level, w.target, true)) { rejectOre(); return; }
        int reach = dive ? w.dive.reach(level, w.target) : w.route.approachOre(level, w.target);
        if (reach < 0) { unreachable(w.target); rejectOre(); return; }
        if (reach == 0) return;
        if (w.dive.outlasts(level, w.target)) { rejectOre(); return; }
        w.owner.workStatus("Добываю «" + w.ore.oreName + "»: " + tally(w.oreMined, w.oreWanted) + ".");
        if (!w.breaking.tick(level, w.target)) return;
        if (harvestOreCell(level, w.target)) w.resetTarget();
    }

    /**
     * The count this stage must bring: the missing ingots while iron is prepared (raw iron only — an ore block under Silk
     * Touch is no ingot), else the player's own number from the drops and blocks the order gave, with the stock it began with.
     */
    private boolean requestMet() {
        int target = w.ironPrep ? w.oreWanted : w.oreRequested;
        if (w.oreWanted == ALL || target <= 0) return false;
        // Iron for a tool comes only from carried raw iron: a storage block of raw iron is nine in stock but goes not into a furnace.
        if (w.ironPrep) return w.items.countCarried(w.ore.drop) >= target;
        int raw = w.oreBatch ? CompanionWorkOre.oreGained(w) : CompanionWorkOre.oreHeld(w);
        int stock = w.oreBatch ? 0 : Math.max(0, raw - CompanionWorkOre.oreGained(w));
        return stock + CompanionWorkOre.oreDelivered(w) >= target;
    }

    /** The next ore that can really be reached: in sight from a standing place, or behind a short safe tunnel. A few per tick. */
    /**
     * Like stone: ore he can hit from here first, then the ore nearest on foot (one route search for the nearest ones in
     * sight), and a short tunnel only when walking plus digging it is less than the walk to the nearest ore in sight.
     */
    private BlockPos nextOre(ServerLevel level) {
        w.oreChoosing = false;
        for (var iterator = w.oreCandidates.iterator(); iterator.hasNext(); ) {
            BlockPos candidate = iterator.next();
            if (w.oreRejected.contains(candidate) || !w.owner.leashAllows(candidate)
                    || w.owner.autonomy().running() && candidate.getY() < w.owner.autonomy().center().getY() - CompanionOre.MAX_DROP
                    || !level.hasChunkAt(candidate) || !w.ore.is(level.getBlockState(candidate))) { iterator.remove(); continue; }
            if (!opensSafely(level, candidate, false)) { w.oreRejected.add(candidate); iterator.remove(); continue; }
            // Neither on foot nor by a tunnel from here — but a block in the air still has a way of its own (a column, a floor
            // across the gap, PATH7): the last-resort answer below decides it, so it is not rejected here. The gold ore of a
            // portal's top corner is such a block: no walk reaches it and no tunnel runs to it in the air, while one step of his
            // own soil puts the swing at it (the owner's two portals, 30.11).
        }
        // What he can hit from here first, wet or dry; then dry ore; what lies under water is dived for after it (CompanionDiveDig).
        List<BlockPos> all = w.oreCandidates.stream().sorted(Comparator.comparingDouble(pos -> w.owner.distanceToSqr(pos.getCenter()))).toList();
        var byWater = all.stream().collect(Collectors.partitioningBy(pos -> w.dive.under(level, pos)));
        List<BlockPos> sorted = byWater.get(false);
        for (BlockPos candidate : all) {
            // The hand's reach from the eye, as a player swings — not 3.8 from the feet alone: the gold ore of a portal's top
            // corner, three above the ground and two across, is 4.0 from the feet and refused as out of reach while the swing
            // from where he stood was well inside it (the owner's two portals, 30.11: he jumped at them instead of mining).
            // The gate is the swing's own (CompanionMiningNavigation.swingReach), the one the walk's stand is asked by too.
            // Skipped, not the end of the list: the order here is the distance from his feet, and a nearer block may be out of
            // the hand's reach while one behind it is inside it (a portal's corner at his own height beside one three above).
            // The gate is the swing's own (CompanionMiningNavigation.swingReach) and sight: the drop is no part of it — a player
            // swings at what the hand reaches and walks or jumps for the drop afterwards (the owner, 1.12).
            // The gate is the hand and the sight only: whether the drop is taken from here or from the cell the walk takes him
            // to is the walk's own question (CompanionRoute.nearest filters the stands by dropOrAbove), so a corner whose drop
            // needs a step aside is no reason to walk past it to a farther one.
            if (!CompanionMiningNavigation.swingReach(w.owner.getEyePosition(), w.owner.position(), candidate)) continue;
            if (CompanionMiningNavigation.visible(w.owner, w.owner.getEyePosition(), candidate) && dropTakenFromHere(level, candidate))
                return chosenOre(candidate, null);
        }
        List<BlockPos> group = sorted.stream().filter(pos -> !w.oreOffFoot.contains(pos)).limit(CompanionWork.STONE_GROUP).toList();
        CompanionRoute.Reach walk = group.isEmpty() ? null : w.route.nearest(group, APPROACH);
        if (walk != null && walk.busy()) { w.oreChoosing = true; return null; }
        if (walk != null && !walk.found()) walk = null;
        if (walk != null && !safeOreApproach(walk.path())) { w.oreOffFoot.add(walk.block()); w.oreNoReturn.add(walk.block()); walk = null; }
        int budget = 2;
        for (BlockPos candidate : sorted) {
            if (walk != null && Math.sqrt(w.owner.distanceToSqr(candidate.getCenter())) >= walk.length()) break;
            if (w.oreNoTunnel.contains(candidate)) continue;
            if (budget-- <= 0) { w.oreChoosing = true; return null; }
            if (!w.oreOffFoot.contains(candidate) && (walk == null || !group.contains(candidate))) {
                // Its own walk: beyond the compared group, or the group search spent its steps on an ore it cannot reach.
                CompanionRoute.Reach own = w.route.to(candidate, APPROACH);
                // The tick's cells are spent: the choice already found (the group's walk) stands, it is not cancelled.
                if (own.busy()) { if (walk != null) break; w.oreChoosing = true; return null; }
                boolean safe = safeOreApproach(own.path());
                if (safe && (walk == null || own.length() < walk.length())) return chosenOre(candidate, own.path());
                if (!safe) {
                    w.oreOffFoot.add(candidate);
                    if (own.path() != null) w.oreNoReturn.add(candidate);
                }
            }
            int tries = 0;
            boolean lacked = false, fall = false;
            for (BlockPos stand : CompanionOre.stands(w.owner, candidate)) {
                if (tries >= 6) break;
                List<BlockPos> cells = CompanionOre.tunnel(level, stand, candidate);
                if (cells == null || cells.stream().anyMatch(cell -> blockedOreCell(level, cell))) continue;
                if (CompanionLava.besideFall(level, cells)) { fall = true; continue; }
                // Open water along the way is judged here, springs only when a cell is opened: the cobblestone of the way is not in the bag yet.
                // His own water is what digOreTunnel will count as his: the stand is his only once he stands there (a stand in a pond is the pond),
                // and water on the line of the tunnel only as a pocket in the rock: the edge of a pond on it would run down his stairs (review 6).
                Set<BlockPos> own = ownWater();
                for (BlockPos cell : cells) if (!level.getFluidState(cell).isEmpty() && CompanionLava.pocket(level, cell, cells)) own.add(cell);
                var lack = lacksPlugs(level, cells, candidate, own, false);
                if (lack != CompanionLava.Opening.SAFE) { if (lack == CompanionLava.Opening.NO_PLUG) lacked = true; continue; }
                tries++;
                if (w.owner.autonomy().running() && w.oreExit != null && !CompanionMiningNavigation.canWalkBackUp(w.owner, stand, w.oreExit.getY())) continue;
                int busy = w.route.busyAnswers();
                Path way = w.owner.blockPosition().equals(stand) ? null : w.route.toCells(Set.of(stand));
                // This tick's cells went elsewhere: the tunnel is not ruled out, the choice is made again next tick.
                if (way == null && w.route.busyAnswers() != busy) { w.oreChoosing = true; return null; }
                if (way == null && !w.owner.blockPosition().equals(stand)) continue;
                // Each cell is a few swings; a walk to the ore in sight that is shorter wins.
                if (walk != null && (way == null ? 0 : CompanionMiningNavigation.length(w.owner, way)) + CompanionOre.toDig(level, cells).size() * 2 >= walk.length()) continue;
                w.oreTunnel.addAll(cells);
                if (w.oreExit == null && stand.getY() > candidate.getY()) w.oreExit = stand;
                dev.aicompanion.CompanionDiagnostics.event(w.owner.diagnosticTrace(), "ore_tunnel_planned", "entity", w.owner.getUUID(),
                        "ore", candidate, "stand", stand, "cells", cells.size());
                return chosenOre(candidate, null);
            }
            w.oreNoTunnel.add(candidate);
            if (lacked) lackedPlugs.add(candidate.immutable());
            if (fall) lavaFalls.add(candidate.immutable());
            boolean offFoot = w.oreOffFoot.contains(candidate);
            if (offFoot || exposedOre(candidate)) {
                // Neither on foot nor by a tunnel: a block in the air is still a way of its own — a column of his soil up to it
                // or a floor across the gap before it, the same geometry answer as for any block (PATH7, #105). The ore is then
                // handed to the route with no path of its own, and the route builds the way to it (CompanionRoute#approach).
                // An ore closed in stone keeps the mine's own answer: a column would stand beside stone that hides it.
                CompanionReach.How way = CompanionReach.how(w.owner, level, candidate, CompanionReach.WORK_REACH, true, true, w.owner.temporaryPillar.waySpan());
                CompanionReach.decision(w.owner, candidate, way);
                if (way.up() || way.bridge() || offFoot && way.yes() && !w.oreNoReturn.contains(candidate)) return chosenOre(candidate, null);
                // A search still running is no answer yet: keep the order going, or use a walk already found for another ore.
                if (way.way() == CompanionReach.Way.WAIT) {
                    w.oreNoTunnel.remove(candidate);
                    w.oreWaitAnswers++;
                    if (walk != null) break;
                    w.oreChoosing = true;
                    return null;
                }
                // Off his feet a plain walk is taken when he can return (a ceiling ore included); one he cannot return from is refused.
                if (!way.yes() || w.oreNoReturn.contains(candidate)) { unreachable(candidate); w.oreRejected.add(candidate); w.oreCandidates.remove(candidate); }
            }
        }
        if (walk != null) return chosenOre(walk.block(), walk.path());
        BlockPos below = w.dive.choose(level, byWater.get(true));
        if (below != null) return chosenOre(below, null);
        for (BlockPos left : byWater.get(true)) { unreachable(left); w.oreRejected.add(left); w.oreCandidates.remove(left); }
        return null;
    }
    /** A drop is taken from this swing, or from a stand the walk can bring him to: otherwise the way is a tunnel's. */
    private boolean dropTakenFromHere(ServerLevel level, BlockPos candidate) {
        if (CompanionMiningNavigation.dropCollectable(level, candidate, w.owner.blockPosition())) return true;
        if (CompanionMiningNavigation.dropWalkable(level, candidate)) return true;
        for (BlockPos stand : CompanionMiningNavigation.standCells(w.owner, candidate, CompanionReach.WORK_REACH, false, true))
            if (CompanionMiningNavigation.dropCollectable(level, candidate, stand)) return true;
        return false;
    }
    private boolean safeOreApproach(Path route) {
        if (route == null || !route.canReach() || route.getEndNode() == null) return false;
        return !w.owner.autonomy().running() || w.oreExit == null
                || CompanionMiningNavigation.canWalkBackUp(w.owner, route.getEndNode().asBlockPos(), w.oreExit.getY());
    }
    private boolean exposedOre(BlockPos pos) {
        for (Direction side : Direction.values())
            if (w.owner.level().getBlockState(pos.relative(side)).getCollisionShape(w.owner.level(), pos.relative(side)).isEmpty()) return true;
        return false;
    }
    private BlockPos chosenOre(BlockPos candidate, Path route) {
        w.oreCandidates.remove(candidate); w.oreOffFoot.clear(); w.oreNoTunnel.clear(); w.oreNoReturn.clear();
        w.resetApproach(); w.path = route;
        return candidate;
    }

    private void digOreTunnel(ServerLevel level) {
        BlockPos cell = w.oreTunnel.peekFirst();
        if (!w.owner.leashAllows(cell)) { rejectOre(); return; }
        BlockState state = level.getBlockState(cell);
        if (state.isAir() || state.canBeReplaced() && !state.getFluidState().is(net.minecraft.tags.FluidTags.LAVA)) {
            if (state.getFluidState().is(net.minecraft.tags.FluidTags.WATER)) wayWater.add(cell.immutable());
            w.oreTunnel.removeFirst(); w.resetApproach(); return;
        }
        // The world may have changed since planning: never dig into lava, under sand or into something built.
        if (!CompanionOre.tunnelable(state) || !CompanionOre.safeTunnelCell(level, cell)) { unreachable(w.target); rejectOre(); return; }
        if (CompanionLava.besideFall(level, List.of(cell))) { if (w.target != null) lavaFalls.add(w.target.immutable()); rejectOre(); return; }
        var lack = lacksPlugs(level, List.of(cell), null, ownWater(), true);
        if (lack == CompanionLava.Opening.FLOOD) { unreachable(w.target); rejectOre(); return; }
        if (lack != CompanionLava.Opening.SAFE) { if (w.target != null) (lack == CompanionLava.Opening.NO_PLUG ? lackedPlugs : lackedSpringPlugs).add(w.target.immutable()); rejectOre(); return; }
        if (!safeOreSwing(level, cell)) return;
        if (w.items.prepareMiningTool(state)) return;
        w.owner.selectToolForBlock(state);
        // Another ore on the way that this pickaxe would only destroy is not dug through.
        if (state.is(net.neoforged.neoforge.common.Tags.Blocks.ORES) && !w.owner.getMainHandItem().isCorrectToolForDrops(state)) { unreachable(w.target); rejectOre(); return; }
        int reach = w.items.reachBlock(level, cell, false);
        if (reach < 0) { unreachable(w.target); rejectOre(); return; }
        if (reach == 0) return;
        w.owner.workStatus(pitStand != null ? "Прокладываю ступень, чтобы выбраться из ямы." : "Прокладываю ход к «" + w.ore.oreName + "».");
        if (!w.breaking.tick(level, cell)) return;
        if (harvestOreCell(level, cell)) { w.oreTunnel.removeFirst(); w.resetApproach(); w.cooldown = 2; }
    }

    /** Breaks a block like a player: real drops for the tool in hand, wear, the drops fall into the world to be picked up. */
    boolean harvestOreCell(ServerLevel level, BlockPos pos) {
        // Leave the step used to get back up, as in stone mining. A vein can contain that very step.
        if (!safeOreSwing(level, pos, true)) return false;
        BlockState state = level.getBlockState(pos);
        // The tool of the ore in his hand, not whatever the tunnel left there: its drop and its wear are the pickaxe's.
        w.owner.takeToolForBlock(state);
        ItemStack tool = w.owner.getMainHandItem();
        var drops = CompanionTools.drops(state, level, pos, level.getBlockEntity(pos), w.owner, tool);
        if (!drops.isEmpty() && !w.owner.freeCell.forDrops(drops)) {
            if (w.oreWanted == ALL) {
                // Nothing more to dig for the order, and the way out does not fit either: it ends where he stands.
                if (w.oreDone) { finishOre(); return false; }
                // Stone or soil on the way to an ore: that one is left, the ore that needs no digging may still fit.
                if (!w.ore.is(state)) { if (w.target != null) noRoom.add(w.target.immutable()); rejectOre(); return false; }
                // All of it ends where the room for the ore does: done, with what he got.
                if (w.oreMined > 0) { bagFull = w.oreDone = true; w.oreTunnel.clear(); w.resetTarget(); return false; }
            }
            w.finish(false, BAG_FULL); return false;
        }
        if (w.ore.is(state)) {
            // The first ore of the order (or of a stage of it): what its drops are worth in the bag now is the base for «lost».
            if (w.oreMined == 0) oreDrops.clear();
            for (ItemStack drop : drops) oreDrops.putIfAbsent(drop.getItem(), w.items.countCarried(drop.getItem()));
            // What this very break dropped: the pickup takes it before the next block goes.
            brokenDrop.clear();
            for (ItemStack drop : drops) if (!drop.isEmpty()) brokenDrop.add(drop.getItem());
        } else {
            // Any block of the way drops its item too: taken before the ore's next swing, so a plug of
            // cobblestone is in the bag when the spring behind the ore is judged.
            brokenDrop.clear();
            for (ItemStack drop : drops) if (!drop.isEmpty()) brokenDrop.add(drop.getItem());
        }
        // Lava that runs in when this cell is open: plugged in this very tick, before it moves.
        List<BlockPos> lava = CompanionLava.inflow(level, pos);
        // Water too, with what is left of the plugs, but only a spring in the wall: the cells of his own way (a flooded one too) and any pond are open, not plugged.
        boolean wet = w.dive.under(level, pos);
        List<BlockPos> water = wet ? List.of() : CompanionLava.waterInflow(level, pos, ownWater());
        if (!level.destroyBlock(pos, false, w.owner, 512)) { blockOreCell(level, pos, "destroy_rejected"); return false; }
        CompanionTools.wearOnBreak(tool, level, state, pos, w.owner);
        w.owner.dropHarvest(pos, drops);
        if (!wet) dugCells++; // a block taken off the bed is no hole he has to climb out of
        opened = true;
        CompanionLava.plug(w.owner, level, lava);
        CompanionLava.plug(w.owner, level, water);
        if (w.ore.is(state)) {
            w.oreMined++;
            if (w.oreWanted == ALL) w.deadline = Math.max(w.deadline, level.getGameTime() + 20 * 600);
            w.owner.observeEvent("ore", "Добыл блок руды «" + w.ore.oreName + "», подбираю выпавшее. Работа ещё может продолжаться.");
            // The rest of the vein first: same kind touching the mined block. All of it has no count to stop at, so a vein is followed
            // no further than the zone and the depth of the look.
            if (!w.oreDone && w.ore.is(state)) for (Direction side : Direction.values()) {
                BlockPos next = pos.relative(side);
                if (level.hasChunkAt(next) && w.ore.is(level.getBlockState(next)) && !w.oreRejected.contains(next)
                        && (w.oreWanted != ALL || w.oreSearch.covers(next))) { w.oreCandidates.remove(next); w.oreCandidates.addFirst(next.immutable()); }
            }
        }
        return true;
    }

    /** The water that is no spring of the wall but his own way: the cells of his tunnel (those passed too), his feet and head. */
    private Set<BlockPos> ownWater() {
        Set<BlockPos> own = new HashSet<>(w.oreTunnel);
        own.addAll(wayWater);
        own.add(w.owner.blockPosition()); own.add(w.owner.blockPosition().above());
        return own;
    }

    /**
     * The ore may be broken now: not on lava, and with plugs enough for the lava that runs in; at the break also no open water runs in
     * and the plugs cover the springs ({@link CompanionLava#opening}). If not, the reason is kept for the report.
     */
    private boolean opensSafely(ServerLevel level, BlockPos ore, boolean atBreak) {
        if (w.dive.drains(level, ore)) { unreachable(ore); return false; }
        switch (CompanionLava.opening(w.owner, level, ore, atBreak ? ownWater() : null)) {
            case FLOOD -> unreachable(ore);
            case OVER_LAVA -> overLava.add(ore.immutable());
            case NO_PLUG -> lackedPlugs.add(ore.immutable());
            case NO_SPRING -> lackedSpringPlugs.add(ore.immutable());
            case FALL -> lavaFalls.add(ore.immutable());
            case SAFE -> { return true; }
        }
        return false;
    }

    /**
     * Open water runs into one of the solid cells among these (FLOOD), or more lava, then more lava and (if {@code springs}) springs
     * together, run into them (and into the ore at their end, if any) than he has plugs for. {@code own} is his way: the water in it is
     * no spring and no flood.
     */
    private CompanionLava.Opening lacksPlugs(ServerLevel level, List<BlockPos> cells, BlockPos ore, Collection<BlockPos> own, boolean springs) {
        List<BlockPos> dig = CompanionOre.toDig(level, cells), opened = new ArrayList<>(dig);
        for (BlockPos cell : dig) if (CompanionLava.floods(level, cell, own)) return CompanionLava.Opening.FLOOD;
        if (ore != null) opened.add(ore);
        return CompanionLava.plugsFor(w.owner, CompanionLava.inflow(level, opened).size(), springs ? CompanionLava.springs(level, opened, own).size() : 0);
    }

    /** One ore, one reason: an ore already left for lava or a spring (no plugs, over lava, a fall beside it) is not counted again as «no safe way». */
    private void unreachable(BlockPos ore) {
        // Once the order is done nothing more is an ore he failed to reach: the cells dug now are the way out of a pit.
        if (w.oreDone) return;
        if (ore == null || !lackedPlugs.contains(ore) && !lackedSpringPlugs.contains(ore) && !overLava.contains(ore) && !lavaFalls.contains(ore)) w.oreUnreachable++;
    }

    /** How many of these ores still stand: the ones he took after all are no refusal. */
    private int standing(Set<BlockPos> ores) {
        return (int) ores.stream().filter(pos -> w.ore.is(w.owner.level().getBlockState(pos))).count();
    }

    private void rejectOre() {
        if (w.target != null) w.oreRejected.add(w.target);
        w.oreTunnel.clear(); w.resetTarget();
    }

    /** No cracks until a block is safe. A shared stair must not be swung at again for every ore behind it. */
    private boolean safeOreSwing(ServerLevel level, BlockPos pos) { return safeOreSwing(level, pos, false); }
    /** {@code blow}: the block breaks now, so the way back is looked for anew; between blows one look holds (keepsReturnWhileSwinging). */
    private boolean safeOreSwing(ServerLevel level, BlockPos pos, boolean blow) {
        if (blockedOreCell(level, pos)) { unreachable(w.target); rejectOre(); return false; }
        if (CompanionLighting.supportsLight(level, pos)) { blockOreCell(level, pos, "path_light"); return false; }
        // A tunnel he came down by is his way up whoever gave the order: its steps are left in a player's or a goal's order too.
        if (w.oreExit == null && !w.owner.autonomy().running() && !w.owner.autonomy().protectsReturn()) return true;
        if (CompanionMiningNavigation.supportsLivingEntity(w.owner, pos)) {
            w.breaking.reset();
            if (level.getGameTime() - w.lastProgressTick > 160) { blockOreCell(level, pos, "occupied_support"); return false; }
            if (w.path == null || w.route.legOver()) {
                var reach = w.route.to(pos, new CompanionRoute.Need(3.5, false, true, false));
                if (reach.busy()) return false;
                w.path = reach.path();
            }
            if (w.path == null || !safeOreApproach(w.path)) { blockOreCell(level, pos, "occupied_support"); return false; }
            w.owner.movementIntent(pos); w.route.walk(w.path); return false;
        }
        if (blow ? !CompanionMiningNavigation.preservesAutonomousReturn(w.owner, pos) || w.oreExit != null && w.owner.getY() < w.oreExit.getY() - .5
                && !CompanionMiningNavigation.canWalkBackUp(w.owner, w.owner.blockPosition(), w.oreExit.getY(), pos)
                : !CompanionMiningNavigation.keepsReturnWhileSwinging(w.owner, pos, w.oreExit)) {
            blockOreCell(level, pos, "return_stair"); return false;
        }
        return true;
    }
    private boolean blockedOreCell(ServerLevel level, BlockPos pos) {
        // The floor of a step of his own mine is no cell for a tunnel: dug out, it leaves the way up with a hole.
        if (w.mine.carriesStand(pos)) return true;
        BlockState blocked = w.oreBlockedCells.get(pos);
        if (blocked == null) return false;
        if (blocked.equals(level.getBlockState(pos))) return true;
        w.oreBlockedCells.remove(pos); return false;
    }
    private void blockOreCell(ServerLevel level, BlockPos pos, String reason) {
        w.oreBlockedCells.put(pos.immutable(), level.getBlockState(pos));
        dev.aicompanion.CompanionDiagnostics.event(w.owner.diagnosticTrace(), "ore_cell_skipped", "entity", w.owner.getUUID(), "pos", pos, "reason", reason);
        unreachable(w.target); rejectOre();
    }

    /**
     * The one way out of the mine before it reports: back up his own tunnel (a stair dug up when no walk leads out of a pit) —
     * {@link #stairUp} adds its cells to that same tunnel and he walks it. A column of {@link CompanionReach} is the way TO a
     * block, not a second exit: it comes down with its soil, and the tunnel is what leaves the pit.
     */
    private void climbOutOfOre(ServerLevel level) {
        if (!pitKnown()) return;
        BlockPos exit = exitCell();
        if (exit == null || w.owner.getY() >= exit.getY() - .5) { finishOre(); return; }
        if (!w.owner.onGround() && !w.owner.isInWater()) return;
        if (!w.oreTunnel.isEmpty()) { digOreTunnel(level); return; }
        if (pitStand != null) { walkToPitStand(); return; }
        if (w.orderHasStalled(level, 300)) { if (!stairUp(level, exit)) finishOre(); return; }
        w.owner.movementIntent(exit);
        w.owner.workStatus("Поднимаюсь по своему ходу наверх.");
        // The exact start cell may have been a temporary support (autonomous work): near it, any safe cell at its height is an exit.
        boolean exact = !w.owner.autonomy().running();
        var step = w.route.legs(exit, exact ? 2.5 : 3.5);
        if (step == CompanionTravel.Step.WALKING) return;
        if (step == CompanionTravel.Step.FAILED) { if (!stairUp(level, exit)) finishOre(); return; }
        // Near it but not up on its level: the last steps by one search.
        if (w.path == null || w.route.legOver()) {
            Set<BlockPos> exits = new HashSet<>();
            if (exact) exits.add(exit);
            else for (BlockPos cell : BlockPos.betweenClosed(exit.offset(-3,0,-3), exit.offset(3,1,3)))
                if (CompanionMiningNavigation.standable(w.owner, cell)) exits.add(cell.immutable());
            w.path = exits.isEmpty() ? null : w.route.toCells(exits);
        }
        if (w.path != null) w.route.walk(w.path);
    }

    /**
     * The tunnel's stand above the ore; else, only for a pit this order dug him into (below its start by more than a step, no walk back to
     * the start, no player beside him), the place the order began. A cave or a slope he walked down, an order that dug nothing, or one that
     * ends beside the player, ends where it stands.
     */
    private BlockPos exitCell() {
        if (w.oreExit != null) return w.oreExit;
        boolean below = home != null && dugCells > 0 && (pitSteps > 0 || w.owner.getY() < home.getY() - PIT_DEPTH);
        if (!below || w.owner.level().getNearestPlayer(w.owner, PLAYER_NEAR) != null) return null;
        return pitSteps > 0 || Boolean.TRUE.equals(noWalkHome) ? home : null;
    }

    /** Asks once whether a walk leads back to where the order began; false while the answer is not in. */
    private boolean pitKnown() {
        if (noWalkHome != null || pitSteps > 0 || w.oreExit != null || home == null || dugCells == 0 || w.owner.getY() >= home.getY() - PIT_DEPTH) return true;
        // Airborne (after a fall from the ore under his feet) no search runs, and «not searched» is no «there is a way»: ask again on the ground.
        if (!w.owner.onGround() && !w.owner.isInWater()) return false;
        noWalkHome = w.route.provenNoWay(home);
        return noWalkHome != null;
    }

    /**
     * No walk leads out of the pit: one step of a stair up toward the exit is dug (the cells over his head and the next stand, its floor
     * the wall at his feet), then he walks onto it, and so on until the exit level. False when no side lets a safe step be dug.
     */
    private boolean stairUp(ServerLevel level, BlockPos exit) {
        if (pitSteps >= MAX_PIT_STEPS || w.oreExit != null) return false;
        BlockPos here = w.owner.blockPosition();
        Direction toward = Math.abs(exit.getX() - here.getX()) >= Math.abs(exit.getZ() - here.getZ())
                ? (exit.getX() > here.getX() ? Direction.EAST : Direction.WEST) : (exit.getZ() > here.getZ() ? Direction.SOUTH : Direction.NORTH);
        List<Direction> sides = new ArrayList<>(List.of(toward));
        for (Direction side : Direction.Plane.HORIZONTAL) if (side != toward) sides.add(side);
        for (Direction side : sides) {
            BlockPos floor = here.relative(side), stand = floor.above();
            if (!level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)) continue;
            List<BlockPos> cells = new ArrayList<>();
            boolean open = true;
            for (BlockPos cell : new BlockPos[]{here.above(2), stand, stand.above()}) {
                BlockState state = level.getBlockState(cell);
                if (state.isAir() || state.canBeReplaced() && state.getFluidState().isEmpty()) continue;
                if (!CompanionOre.tunnelable(state) || !CompanionOre.safeTunnelCell(level, cell) || blockedOreCell(level, cell)
                        || CompanionLava.besideFall(level, List.of(cell))) { open = false; break; }
                cells.add(cell.immutable());
            }
            if (!open || !cells.isEmpty() && lacksPlugs(level, cells, null, ownWater(), true) != CompanionLava.Opening.SAFE) continue;
            // A stand that is open already and was walked to once (no walk to it was found) is no new step.
            if (cells.isEmpty() && stand.equals(lastPitStand)) continue;
            w.oreTunnel.addAll(cells); w.resetApproach();
            pitStand = lastPitStand = stand.immutable(); pitSteps++;
            dev.aicompanion.CompanionDiagnostics.event(w.owner.diagnosticTrace(), "ore_pit_stair", "entity", w.owner.getUUID(), "from", here, "stand", stand, "cells", cells.size());
            return true;
        }
        return false;
    }

    private void walkToPitStand() {
        if (w.owner.getY() >= pitStand.getY() - .5 && w.owner.blockPosition().distSqr(pitStand) <= 2) { pitStand = null; w.route.stop(); return; }
        w.owner.movementIntent(pitStand);
        w.owner.workStatus("Выбираюсь из ямы по ступеням.");
        int busy = w.route.busyAnswers();
        if (w.path == null || w.route.legOver()) w.path = w.route.toCells(Set.of(pitStand));
        // This tick's cells went elsewhere: not "no walk", asked again next tick.
        if (w.path == null) { if (w.route.busyAnswers() == busy) pitStand = null; return; }
        w.route.walk(w.path);
    }

    private void finishOre() {
        BlockPos exit = exitCell();
        w.route.legsEnd(exit == null || w.owner.getY() >= exit.getY() - .5); w.route.abandon();
        int gained = Math.max(0, w.items.countCarried(w.ore.drop) - w.oreDropsBefore);
        int dropGain = 0;
        for (var drop : oreDrops.entrySet()) dropGain += Math.max(0, w.items.countCarried(drop.getKey()) - drop.getValue());
        int actualGained = Math.max(gained, dropGain);
        int have = w.oreHeld();
        // Whether the surface has coal for torches is kept with the mine: out of light below, he climbs for coal only where some was found.
        if (w.ore == CompanionOre.Kind.COAL && CompanionExpeditionRecord.up(w.owner.level(), w.mine, w.owner.blockPosition())) w.mine.coalAbove(gained > 0);
        String got = dropsGainedText(gained);
        String below = exit != null && w.owner.getY() < exit.getY() - .5
                ? " Наверх пока не выбрался: стою на " + w.owner.blockPosition().toShortString() + "." : "";
        String bag = " В сумке: " + w.owner.getStoredItemsSummary() + ".";
        if (w.ironPrep && gained > 0) {
            w.owner.noteDeed("Для «" + CompanionWork.itemName(w.ironTool) + "» добыл " + CompanionWorkItems.blocks(w.oreMined) + " " + got, true);
            ironStageDone(); return;
        }
        // The block is broken but its drop is not in the bag (it floated off, it lies where he cannot get at it): not «done».
        // Any drop of the ore counts (nuggets, the ore block under Silk Touch, more under Fortune), not only the usual one; iron for a tool counts only as raw iron.
        // For a resumed order for all, only the drops of this part tell whether its blocks came; the bag answers otherwise.
        // A resumed order for all counts only the drops of this part: what sat in the bag before the park is no new drop.
        boolean anyDrop = minedBefore == 0 && gained > 0 || dropGain > 0;
        boolean all = w.oreWanted == ALL;
        boolean filled = all ? w.oreMined > 0 : w.oreMined >= w.oreWanted;
        boolean lost = all ? w.oreMined > minedBefore && !anyDrop : filled && !anyDrop;
        boolean bagLeft = bagFull || standing(noRoom) > 0;
        // Nothing mined and only the bag kept him from it: the refusal of a full bag, as of any order.
        if (all && !filled && bagLeft && !w.ironPrep) { w.finish(false, BAG_FULL + below); return; }
        // The bag answers, not the blocks broken: the drop it gained in the promise met is the order done (the owner, 26.11: the
        // one ore mined, its drop in the bag, and no «1 из 4»). An order the bag already holds in full — a redstone block is nine
        // redstone — is done too, never «не справился». The blocks the promise names are the answer while their drop came: a vein
        // taken with Silk Touch gives the blocks, and they are the order's.
        // A batch deed is met by what it gained: the bag it already had is no answer for it (the autonomy's stock deeds).
        // A hazard he saw and would not touch is no silent success while the order asked for more than it promised; an order
        // whose own drops and blocks met the player's number is done (requestMet counts them, silk touch and nether gold too).
        boolean refused = standing(overLava) > 0 || standing(lavaFalls) > 0 || standing(lackedPlugs) > 0 || standing(lackedSpringPlugs) > 0;
        boolean met = w.oreBatch ? actualGained >= w.oreWanted
                : Math.max(have, w.oreDropsBefore + actualGained) >= w.oreWanted;
        if (!w.ironPrep && met && (!refused || requestMet())) {
            // A numbered order short of its number in the world says the shortfall («Добыл 1 из 16»); four is the unnumbered default.
            String taken = w.oreWanted < w.oreRequested && w.oreRequested > CompanionWork.DEFAULT_ORE
                    ? "Добыл " + w.oreMined + " из " + CompanionWorkItems.blocks(w.oreRequested)
                    : "Добыл " + CompanionWorkItems.blocks(w.oreMined);
            w.finish(true, w.oreMined > 0 || gained > 0 ? taken + " " + got + below + bag
                    : "«" + CompanionWork.itemName(w.ore.drop) + "» у меня: " + have + " шт." + below + bag);
            return;
        }
        int radius = w.oreSearch == null ? w.owner.getSearchRadius() : w.oreSearch.radius(), depth = w.oreSearch == null ? CompanionOre.MAX_DROP : w.oreSearch.depth();
        String why = lost ? " Выпавшее не достал: оно осталось там, где мне его не взять."
                : w.ironPrep && w.oreMined >= w.oreWanted ? " Руда выпала целыми блоками: кирка с «Шёлковым касанием» не даёт сырого железа."
                : noPickaxe ? " Кирки не осталось, новую сделать не получилось."
                : bagLeft ? " В сумке больше нет места, остальную руду оставил."
                : w.oreFound == 0 && w.oreMined == 0 ? " " + NOT_SEEN + " «" + w.ore.oreName + "»: в пределах " + radius + " блоков и до " + depth + " блоков вниз ни одной на виду, а в породе наугад не ищу."
                : " " + NO_MORE + " «" + w.ore.oreName + "» рядом нет.";
        if (w.ore == CompanionOre.Kind.DIAMOND && why.contains(NOT_SEEN)) why += CompanionAgendaMine.hint(w.owner, w.oreWanted - w.oreMined);
        if (standing(overLava) > 0) why += " " + CompanionWorkItems.blocks(standing(overLava)) + " руды над лавой — не трогал, добыча сгорит.";
        if (standing(lavaFalls) > 0) why += " У " + CompanionWorkItems.blocks(standing(lavaFalls)) + " рядом лавопад — пробкой его не остановить, не трогал.";
        if (standing(lackedPlugs) > 0) why += " У " + CompanionWorkItems.blocks(standing(lackedPlugs)) + " рядом лава, заткнуть нечем — нужен булыжник или земля.";
        if (standing(lackedSpringPlugs) > 0) why += " У " + CompanionWorkItems.blocks(standing(lackedSpringPlugs)) + " рядом родник, заткнуть нечем — нужен булыжник или земля.";
        if (w.oreUnreachable > 0) why += " К " + w.oreUnreachable + " не нашёл безопасного хода: не глубже " + CompanionOre.MAX_DROP
                + " блоков, без гравия, песка, лавы и открытой воды рядом.";
        why += w.dive.refusal();
        if (w.ironPrep) {
            String goal = w.goalOre != null ? "Для «" + w.goalOre.oreName + "» нужна железная кирка, а на неё нужно " : "Для «" + CompanionWork.itemName(w.ironTool) + "» нужно ";
            w.finish(CompanionActionResult.blocked(goal + w.ironNeeded + " железных слитков, и железа я не набрал." + why + below + bag)); return;
        }
        // All of it has no number to fall short of: done with whatever was in sight and fitted, and it says why nothing more.
        w.finish(all && filled && !lost, "Добыл " + (lost || all ? CompanionWorkItems.blocks(w.oreMined) : w.oreMined + " из " + CompanionWorkItems.blocks(w.oreWanted)) + " " + got + why + below + bag);
    }

    /**
     * What the ore's drops put into the bag, as the player reads it: the raw item when it came, else the items the ore really
     * gave — the block itself under Silk Touch, the nuggets of nether gold. The zero of the usual item stays when nothing came.
     */
    private String dropsGainedText(int gained) {
        if (gained > 0 || oreDrops.isEmpty()) return rawGainedText(gained);
        List<String> parts = new ArrayList<>();
        for (var drop : oreDrops.entrySet()) {
            int gain = Math.max(0, w.items.countCarried(drop.getKey()) - drop.getValue());
            if (gain > 0) parts.add(gain + " «" + CompanionWork.itemName(drop.getKey()) + "»");
        }
        return parts.isEmpty() ? rawGainedText(gained)
                : "«" + w.ore.oreName + "»: в сумке прибавилось " + String.join(", ", parts) + ".";
    }

    private String rawGainedText(int gained) {
        return "«" + w.ore.oreName + "»: в сумке прибавилось " + gained + " «" + CompanionWork.itemName(w.ore.drop) + "».";
    }
}
