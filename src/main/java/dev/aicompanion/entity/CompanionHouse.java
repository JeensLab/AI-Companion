package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One modest house, built from real items. The saved blueprint also allows interrupted work to resume. The same loop builds the
 * 5×5 plank house or, in an instance made for it, a building of the catalogue from the game's structure template.
 */
final class CompanionHouse {
    static final String TEMPLATE_KEY = "TemplateBuild";
    enum State { WORKING, NEED_WOOD, DONE, FAILED }
    record Result(State state, String message, int logs) {
        static Result working() { return new Result(State.WORKING, "", 0); }
        static Result failed(String message) { return new Result(State.FAILED, message, 0); }
    }
    record Step(BlockPos pos, BlockState state, int stage) {
        boolean door() { return state.getBlock() instanceof DoorBlock; }
        /** The cell of the other half put down with this one (a door's upper half, a bed's head), or null for a single block. */
        BlockPos second() { return door() ? pos.above() : state.getBlock() instanceof BedBlock ? pos.relative(state.getValue(BedBlock.FACING)) : null; }
        BlockState secondState() { return door() ? state.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER) : state.setValue(BedBlock.PART, BedPart.HEAD); }
        Item item() { return state.getBlock().asItem(); }
    }
    private final CompanionEntity owner;
    /** Builds a building of the catalogue (saved under its own key) instead of the plank house. */
    final boolean template;
    CompanionVillageBuildings.Building building;
    /** The turn of the template the building is built in; saved with it (a save without one is not turned). */
    Rotation rotation = Rotation.NONE;
    /** The game time the building waits for the player to set it down until (CompanionBuildPlacement); -1 while it waits for no one. */
    private long awaitUntil = -1;
    /** What the player was told of the building: shown while he is asked for the place. */
    private String awaitText = "";
    CompanionTemplates.Loaded loaded;
    /** The number of blocks of the saved building: known before its template is read again after a load. */
    int total;
    BlockPos base;
    private String wood = "oak";
    final BitSet placed = new BitSet();
    /** The plank house was finished once and the order puts back what is gone of it: the end is told as a repair (not saved). */
    boolean repair;
    private final BitSet playerBreaks = new BitSet();
    List<Step> steps = List.of();
    private boolean prepared;
    private int target = -1;
    private int cooldown;
    private Path path;
    private BlockPos workbench;
    /** His house in another dimension, kept as saved until he is back there: a summon across dimensions goes through the save. */
    private CompoundTag elsewhere;
    private long progressTime;
    private double bestDistance;
    final java.util.HashSet<Integer> unreachable = new java.util.HashSet<>();
    /** Dirt scaffolding of a building (template instance): what is out of reach from the ground is placed from a column he stands on. */
    final CompanionScaffold scaffold;
    boolean onScaffold;
    int scaffolds;
    static final int MAX_SCAFFOLDS = 12;
    /** The feet of the columns put up since the last block was set down: one that did not help is not put up again, another spot may. */
    final java.util.HashSet<BlockPos> scaffoldTried = new java.util.HashSet<>();
    /** Blocks of the stage no column reaches, found so far this pass: a few blocks are searched per tick, the rest the next. */
    final java.util.HashSet<Integer> noColumn = new java.util.HashSet<>();
    /** Cells somebody stands in (the player too), and what is above them: left alone while others can be set down. */
    final CompanionHouseRoom room;
    /** The end of the work (done or failed) waits for the scaffolding to come down: none stands in a building reported done. */
    private Result afterScaffold;
    /** The site of a template building: its floor is sunk into the ground, what stands on it is cleared (read from the world again after a load). */
    final CompanionSiteClearing clearing;
    boolean cleared;
    private int clearedSeen;
    final CompanionHouseSite site;
    private final CompanionSiteWalk walk;
    /** The wood and the rounds of getting what a template building lacks. */
    final CompanionHouseMaterials materials;
    /** Which block of the building comes next, and what the bag allows. */
    final CompanionBuildOrder order;
    /** The blocks the bag has material for cannot be reached: the next round gets the rest first. Set down a block, and it is over. */
    boolean skipAffordable;
    /** The game time of the last tick of this house's work: with two houses unfinished, «дострой» goes on with the one worked on last (saved with it). */
    private long touched;
    /** An order for a building whose place the player has not chosen yet (it waits, or the work was stopped while it did). */
    private boolean unplaced;
    /** What an order for another building left of the old one while its place is asked for (as it would be saved): kept until the place is confirmed, restored if it is not. */
    private CompoundTag stash;
    private String stashName = "", dropNote = "";
    /** What the scaffolding left on the ground (the bag was full on the way down), said with the end of the work. */
    private String lost = "";

    CompanionHouse(CompanionEntity owner) { this(owner, false); }
    CompanionHouse(CompanionEntity owner, boolean template) { this.owner = owner; this.template = template; scaffold = new CompanionScaffold(owner); clearing = new CompanionSiteClearing(owner, this); site = new CompanionHouseSite(this, owner, template, clearing); walk = new CompanionSiteWalk(owner); room = new CompanionHouseRoom(owner, site); materials = new CompanionHouseMaterials(owner); order = new CompanionBuildOrder(this, owner); }

    /**
     * A building of the catalogue: the one already under way goes on, any other (or a finished one) starts at a new site. What is left of the old
     * one is kept (as it would be saved) until the new one has its place: a player who gives the place up still has it to finish. Returns what
     * the player is told when an unfinished building of another name is dropped for it (empty when nothing is).
     */
    String begin(CompanionVillageBuildings.Building next, CompanionBuildPlacement.Site requested) {
        String dropped = "";
        CompoundTag kept = null;
        String keptName = "";
        if (building != next || base != null && (placed.cardinality() == total || requested != null && !requested.equals(siteId()))) {
            if (unfinished() || elsewhere != null) kept = record();
            if (building != next && blocksLeft() && !owner.work.buildPlans.contains(siteId())) dropped = "Бросаю недостроенную «" + building.name() + "» на " + base.toShortString() + " и начинаю «" + next.name() + "». ";
            else if (building == null && elsewhereWhat() != null) dropped = "Бросаю недостроенную " + elsewhereWhat() + " в другом измерении и начинаю «" + next.name() + "». ";
            keptName = dropped.isEmpty() ? "" : building != null ? building.name() : elsewhere.getString("Building");
            resetSite(next);
        }
        begin();
        unplaced = false; stash = kept; stashName = keptName; dropNote = "";
        return dropped;
    }

    private void resetSite(CompanionVillageBuildings.Building next) {
        building = next; loaded = null; steps = List.of(); total = 0; base = null;
        placed.clear(); workbench = null; elsewhere = null; materials.reset(); rotation = Rotation.NONE;
    }

    /** Cancel the exact board, including the previous house held while the player aims a new one. Keep real scaffolding for cleanup. */
    void forgetSite(CompanionBuildPlacement.Site site) {
        if (sited() && site.equals(siteId())) resetSite(null);
        if (stash != null && stash.contains("Base") && site.corner().asLong() == stash.getLong("Base")
                && site.rotation() == stash.getInt("Rotation") && site.name().equals(stash.getString("Building"))
                && owner.level().dimension().location().toString().equals(stash.getString("Dimension"))) {
            stash = null;
            stashName = "";
        }
    }

    /** A board pause or an abandoned placement belongs to this cancellation only. */
    String stopReason;
    boolean sited() { return base != null; }
    CompanionBuildPlacement.Site siteId() { return new CompanionBuildPlacement.Site(building.name(), base, rotation.ordinal()); }
    CompanionVillageBuildings.Building building() { return building; }
    /** From a fresh order until the player confirms where it goes (or the game time {@code until} comes): nothing is placed, dug or gathered. */
    void awaitPlacement(long until, String told) { awaitUntil = until; awaitText = told; unplaced = true; }
    boolean awaiting() { return awaitUntil >= 0; }
    /** The player gave the place up: nothing waits for it any more. */
    void forgetPlacement() { unplaced = false; }
    /** A building was ordered and no place chosen for it. */
    boolean unplaced() { return template && unplaced && building != null && base == null; }
    /** What is told to the player while the place for a new building is asked for and an unfinished one is kept for now; empty when there is none. */
    String waitingNote() { return stash == null || stashName.isEmpty() ? "" : "Недостроенную «" + stashName + "» пока не бросаю: брошу, когда выберешь место для новой. "; }
    /** What the player is told once the place is confirmed and the unfinished building is dropped (once). */
    String takeDropNote() { String note = dropNote; dropNote = ""; return note; }
    long touched() { return touched; }
    boolean is(String said) { return building != null && CompanionVillageBuildings.is(building, said); }
    /** What this house is called to the player. */
    String what() { return template ? "«" + building.name() + "»" : "дом 5×5"; }
    private boolean elsewhereUnbuilt() { return elsewhere != null && (!elsewhere.contains("Total") || elsewhere.getInt("Total") > BitSet.valueOf(elsewhere.getLongArray("Placed")).cardinality()); }
    /** The unfinished house kept for another dimension, named; null when there is none. */
    String elsewhereWhat() { return !elsewhereUnbuilt() ? null : template ? "«" + elsewhere.getString("Building") + "»" : "дом 5×5"; }
    /** A round of getting materials is under way. */
    boolean gathering() { return materials.gathering(); }

    /** Sets the building down with its lowest corner at {@code corner}, turned; the reason it cannot stand there, or null once it is set. */
    String place(ServerLevel level, BlockPos corner, Rotation turn, boolean confirmed) {
        var read = CompanionTemplates.load(level, building, turn);
        if (read == null) return "не нашёл в игре шаблон постройки «" + building.name() + "».";
        if (level.isOutsideBuildHeight(corner.below(2)) || level.isOutsideBuildHeight(corner.above(read.sizeY()))) return "это за пределами высоты мира.";
        if (!confirmed && owner.work.buildPlans.overlaps(level, corner, read)) return "здесь уже запланирована другая постройка.";
        clearing.use(read);
        var edits = owner.work.buildPlans.edits(level, new CompanionBuildPlacement.Site(building.name(), corner, turn.ordinal()));
        var playerSites = clearing.playerSites(level);
        var hidden = edits == null ? Set.<BlockPos>of() : edits.hidden();
        if (clearing.assess(level, corner, true, playerSites, false, hidden) < 0
                && (!owner.work.foundation.supportsHouse(level, corner.below(), read.sizeX(), read.sizeZ())
                    || clearing.assessFoundation(level, corner, playerSites, hidden, false) < 0)) return clearing.refusal();
        Entity inTheWay = site.standingIn(level, corner, read.sizeX(), read.sizeY(), read.sizeZ());
        if (inTheWay != null) return "на площадке «" + inTheWay.getName().getString() + "» (" + inTheWay.blockPosition().toShortString() + "): рамки, картины и стойки я не трогаю; убери её или сдвинь призрак.";
        loaded = read; rotation = turn; base = corner.immutable(); awaitUntil = -1; unplaced = false;
        // The place is confirmed: now the old building is dropped (its scaffolding is still his to take down first).
        dropNote = stashName.isEmpty() ? "" : "Бросил недостроенную «" + stashName + "». "; stash = null; stashName = "";
        return null;
    }

    /** A saved building or house with blocks still to place. */
    boolean blocksLeft() {
        int size = steps.isEmpty() ? total : steps.size();
        return base != null && (size == 0 || placed.cardinality() < size);
    }
    /** A saved building or house with blocks still to place or scaffolding still to take down. */
    boolean unfinished() { return blocksLeft() || base != null && scaffold.hasBlocks(); }

    void begin() {
        prepared = false;
        cancel();
        unreachable.clear(); forgetColumns(); afterScaffold = null; materials.restart(); skipAffordable = false; lost = "";
        // Scaffolding left by an interruption comes down first.
        if (scaffold.hasBlocks()) scaffold.startDescend();
    }

    // The break hook runs before the removal. Mark only built cells, including the other half of a door or bed.
    void beforePlayerBreak(ServerLevel level, BlockPos pos) {
        for (int i = placed.nextSetBit(0); i >= 0 && i < steps.size(); i = placed.nextSetBit(i + 1)) {
            var step = steps.get(i);
            if ((pos.equals(step.pos()) || pos.equals(step.second())) && site.matches(level, step)) playerBreaks.set(i);
        }
    }

    boolean pauseIfDismantled(ServerLevel level) {
        if (playerBreaks.isEmpty()) return false;
        playerBreaks.and(placed);
        for (int i = playerBreaks.nextSetBit(0); i >= 0; i = playerBreaks.nextSetBit(i + 1)) {
            var step = steps.get(i);
            if (!level.hasChunkAt(step.pos()) || site.matches(level, step)) playerBreaks.clear(i);
        }
        if (playerBreaks.isEmpty()) return false;
        placed.andNot(playerBreaks);
        owner.work.park(CompanionActionResult.cancelled("Ты разбираешь дом, я приостановил стройку. Скажи «дострой», когда продолжим."));
        return true;
    }

    void cancel() {
        playerBreaks.clear();
        target = -1;
        path = null;
        stopReason = null;
        if (template) owner.work.buildPlans.pauseWork(this);
        cooldown = 0;
        onScaffold = false; scaffold.reset();
        clearing.reset(); cleared = false; room.reset(); walk.reset(); site.reset();
        // An order that waited for its place and ended without one: what it was to replace is still his.
        if (stash != null && awaiting()) restoreDropped(); else stash = null;
        awaitUntil = -1;
        // Placed blocks and the blueprint belong to the world, not the active command.
    }
    private void restoreDropped() {
        CompoundTag tag = new CompoundTag();
        tag.put(key(), stash);
        stash = null;
        load(tag);
    }

    boolean needsPreparation() { return !prepared && !(template && (scaffold.hasBlocks() || !cleared)); }
    /** The climb and the descent need a tick in the air too, between two jumps. */
    boolean scaffolding() { return template && scaffold.busy(); }
    BlockPos interiorAnchor() { return base == null ? null : base.offset(2, 1, 2); }
    boolean inside(BlockPos pos) { return CompanionPlankHouse.inside(base, pos); }
    /** Inside the house he finished; null while it is not finished and once a loaded chunk shows it gone. An unloaded house is taken on memory. */
    BlockPos finishedAnchor(ServerLevel level) {
        if (base == null || steps.isEmpty() || placed.cardinality() != steps.size()) return null;
        BlockPos center = interiorAnchor();
        boolean loaded = level.hasChunkAt(center) && level.hasChunkAt(center.above(3));
        return !loaded || interiorAvailable(level) ? center : null;
    }
    boolean interiorAvailable(ServerLevel level) { return CompanionPlankHouse.interiorAvailable(level, base); }
    private String key() { return template ? TEMPLATE_KEY : "SmallHouse"; }
    private int width() { return template ? loaded.sizeX() : 5; }
    private int depth() { return template ? loaded.sizeZ() : 5; }
    private int height() { return template ? loaded.sizeY() : 6; }
    boolean planks(Item item) { return template ? new ItemStack(item).is(ItemTags.PLANKS) : item == block("planks").asItem(); }
    private String label() { return template ? building.name() : "дом"; }

    private Result loadTemplate(ServerLevel level) {
        if (!template || loaded != null) return null;
        loaded = CompanionTemplates.load(level, building, rotation);
        if (loaded != null) clearing.use(loaded);
        return loaded == null ? Result.failed("Не нашёл в игре шаблон постройки «" + building.name() + "».") : null;
    }

    /** Null once the building has its place (or waits for the player to set it down); working while the place is searched for. */
    Result ensureSite(ServerLevel level) {
        if (awaiting()) return null;
        Result unreadable = loadTemplate(level);
        if (unreadable != null) return unreadable;
        if (base != null) return null;
        int busy = owner.work.route.busyAnswers();
        base = findSite(level);
        if (base != null) return null;
        // A site it could not search to for want of this tick's cells is not rejected: it is looked at again next tick.
        return owner.work.route.busyAnswers() != busy ? Result.working() : Result.failed("Не нашёл ровную свободную площадку " + (width() + 2) + "×" + (depth() + 2) + " рядом. Давай выберем место попросторнее.");
    }

    Result tick(ServerLevel level) { touched = level.getGameTime(); return step(level); }
    /** What the scaffolding left on the ground, to be said with the end of the order, whichever way it ends (once: it is taken). */
    String takeLost() { String said = lost; lost = ""; return said.isEmpty() ? "" : " " + said; }

    private Result step(ServerLevel level) {
        if (awaiting()) {
            if (level.getGameTime() < awaitUntil) { owner.workStatus(awaitText); return Result.working(); }
            String said = "Место для «" + building.name() + "» не выбрано за " + CompanionBuildPlacement.TIMEOUT_TICKS / 1200 + " минуты, " + CompanionBuildPlacement.TIMED_OUT
                    + (stash == null || stashName.isEmpty() ? "" : " Недостроенная «" + stashName + "» осталась: скажи «дострой», чтобы продолжить её.");
            awaitUntil = -1; unplaced = false;
            if (stash != null) restoreDropped();
            return Result.failed(said);
        }
        if (!template) return build(level);
        // Far from the site (or from the scaffolding to take down) the walk there comes first; at his bench with materials to prepare he is where he is wanted.
        Result away = owner.work.buildPlans.fetching() || needsPreparation() && owner.hasCraftingTableNearby() ? null : walk.go(level, scaffold.descending() && !scaffold.roof() ? scaffold.blocks() : List.of(), base, loaded, building.name());
        if (away != null) return away;
        Result onTheColumn = scaffoldStep(level);
        if (onTheColumn != null) return onTheColumn;
        Result result = build(level);
        if ((result.state() == State.DONE || result.state() == State.FAILED) && scaffold.hasBlocks()) {
            afterScaffold = result; onScaffold = false; scaffold.startDescend();
            return Result.working();
        }
        return result;
    }

    /** The climb up the column, the descent from it; null when the building itself is what to do now. */
    private Result scaffoldStep(ServerLevel level) {
        if (scaffold.descending()) {
            var outcome = scaffold.descend(level);
            if (outcome == CompanionScaffold.Outcome.WORKING) { owner.workStatus("Разбираю леса."); return Result.working(); }
            onScaffold = false; target = -1; path = null; lost = (lost + " " + scaffold.takeNote()).strip();
            if (outcome == CompanionScaffold.Outcome.FAILED) { afterScaffold = null; return Result.failed(scaffold.failure() + " Стройку сохранил; скажи «дострой», когда будет можно."); }
            Result end = afterScaffold;
            afterScaffold = null;
            return end;
        }
        if (!scaffold.climbing()) return null;
        var outcome = scaffold.climb(level);
        if (outcome == CompanionScaffold.Outcome.WORKING) { owner.workStatus("Поднимаюсь на леса."); return Result.working(); }
        if (outcome == CompanionScaffold.Outcome.FAILED) {
            // A column that failed for its spot (taken, no room above, pushed off it) is no end of the order: the rest comes down and the block gets a
            // column on another spot, or again after a fall; their number since the last block is limited.
            boolean again = scaffold.elsewhere();
            if (scaffold.slipped()) scaffoldTried.clear();
            Result failed = Result.failed(scaffold.failure() + (scaffold.hasBlocks() ? " Леса разберу." : ""));
            if (!scaffold.hasBlocks()) return again ? Result.working() : failed;
            afterScaffold = again ? null : failed;
            return Result.working();
        }
        if (!onScaffold) { onScaffold = true; target = -1; path = null; unreachable.clear(); }
        return null;
    }

    private Result build(ServerLevel level) {
        if (!owner.onGround() && !owner.isInWater()) return Result.working();
        if (template) materials.settle();
        Result unreadable = loadTemplate(level);
        if (unreadable != null) return unreadable;
        if (!prepared) {
            // A supply trip can take hundreds of ticks. Recheck the site at departure and after delivery.
            if (!multiLoad() || !cleared || steps.isEmpty() || !owner.work.buildPlans.fetching()) {
                if (placed.isEmpty() && !template) wood = chooseWood();
                if (template && !materials.decided() && !woodPlaced()) materials.chooseWoods(level, loaded.cells());
                steps = blueprint();
                total = steps.size();
                Result checked = checkBlueprint(level);
                if (checked != null) return checked;
                if (placed.cardinality() == steps.size()) return finished();
            }
            if (template && !cleared) {
                if (clearing.cleared() != clearedSeen) { clearedSeen = clearing.cleared(); forgetColumns(); }
                switch (clearing.tick(level, base, builtCells(), onScaffold)) {
                    case WORKING -> { return Result.working(); }
                    case BLOCKED -> { return diagnosed(level, "clearing", Result.failed(clearing.message())); }
                    // Out of reach from the ground: a column of dirt, as for the building's own blocks; none helps: a cell round the box is left, a block of it ends the order.
                    case HIGH -> { Result up = columnFor(level, clearing.high(), null, List.of()); return up != null ? up : clearing.noColumn(level) ? diagnosed(level, "clearing", Result.failed(clearing.message())) : Result.working(); }
                    case DOWN -> { onScaffold = false; scaffold.startDescend(); return Result.working(); }
                    case READY -> { cleared = true; if (onScaffold) { onScaffold = false; scaffold.startDescend(); return Result.working(); } }
                }
            }
            if (template && !onScaffold) {
                Result delivery = owner.work.buildPlans.fetch(level, this);
                if (delivery != null) return delivery;
                // A recipe for a later storey must not pull him to a bench before he checks the supply chests.
                if (multiLoad() && owner.work.buildPlans.needsBench(level, this) && owner.work.crafting.approachCraftingTable())
                    return Result.working();
            }
            Result stocked = multiLoad() && !skipAffordable && order.anyBuildable() ? null : prepareMaterials(level);
            if (stocked != null) return stocked;
            if (template) {
                Result round = round(level);
                if (round != null) return round;
            }
            prepared = true;
            owner.workStatus("Материалы готовы. Строю дом на " + base.toShortString() + ".");
        }
        if (cooldown > 0) { cooldown--; return Result.working(); }
        if (placed.cardinality() == steps.size()) {
            Result checked = checkBlueprint(level);
            if (checked != null) return checked;
            if (placed.cardinality() != steps.size()) { prepared = false; return Result.working(); }
            return finished();
        }
        if (target < 0) {
            if (template && !onScaffold) {
                Result uncovered = clearing.uncoverFloor(level);
                if (uncovered != null) return uncovered;
            }
            room.refresh(level, steps, placed);
            var pick = order.choose(level);
            if (pick.result() != null) return pick.result();
            if (pick.index() >= 0) { select(pick.index(), level); path = pick.path(); }
            // Nothing more can be set down. A cell somebody stands in is waited for only when no material is left to get first (the plank house has it all).
            else if (!room.isEmpty() && (!template || pick == CompanionBuildOrder.Choice.NO_BLOCK && (skipAffordable || !order.lacksMaterial()))) return room.wait(level, steps);
            else if (template && pick == CompanionBuildOrder.Choice.NO_BLOCK) {
                // The scaffolding comes down before the trip for materials.
                if (onScaffold) { onScaffold = false; scaffold.startDescend(); return Result.working(); }
                if (!room.isEmpty()) skipAffordable = true;
                prepared = false; return Result.working();
            } else {
                if (onScaffold) { onScaffold = false; scaffold.startDescend(); return Result.working(); }
                if (template && !skipAffordable && order.lacksMaterial()) { skipAffordable = true; prepared = false; return Result.working(); }
                return diagnosed(level, "loop", order.stuck(level));
            }
        }
        Step step = steps.get(target);
        if (!site.free(level, step)) {
            if (!template) return Result.failed("Место для следующего блока занято. Сохранил стройку; продолжу, когда освободишь место.");
            return switch (clearing.clear(level, base, site.vacant(level, step.pos) ? step.second() : step.pos)) {
                // What he cannot dig out or get to holds only this block back: the rest goes on, and the end of the order names it.
                case BLOCKED -> { unreachable.add(target); target = -1; path = null; yield Result.working(); }
                case WORKING, READY, HIGH, DOWN -> Result.working();
            };
        }
        owner.getLookControl().setLookAt(step.pos.getX() + .5, step.pos.getY() + .5, step.pos.getZ() + .5);
        double distance = owner.distanceToSqr(step.pos.getCenter());
        if (distance + .05 < bestDistance) { bestDistance = distance; progressTime = level.getGameTime(); }
        if (canPlaceFromHere(level, step)) {
            owner.getNavigation().stop();
            ItemStack material = heldMaterial(step.item());
            if (material.isEmpty()) { prepared = false; cancel(); return Result.working(); }
            if (!site.supported(level, step) || !step.state.canSurvive(level, step.pos)) return Result.failed("Опора дома изменилась. Сначала нужно восстановить площадку.");
            // Somebody standing in the cell (the player too) keeps the block out of it: the other blocks go first, this one when he steps aside.
            if (room.occupant(level, step) != null) { room.add(target); target = -1; path = null; return Result.working(); }
            BlockState previous = level.getBlockState(step.pos);
            BlockPos second = step.second();
            BlockState beside = second == null ? null : level.getBlockState(second);
            if (!level.setBlock(step.pos, step.state, 3)) return Result.failed("Не получилось поставить блок дома. Материалы сохранил.");
            if (second != null && !level.setBlock(second, step.secondState(), 3)) {
                level.setBlock(step.pos, previous, 3);
                level.setBlock(second, beside, 3);
                return Result.failed("Не получилось установить дверь или кровать. Материалы сохранил.");
            }
            owner.animateAction(1, step.pos, material);
            owner.rememberPlaced(step.pos);
            material.shrink(1);
            owner.setChanged();
            owner.swing(InteractionHand.MAIN_HAND);
            var sound = step.state.getSoundType();
            level.playSound(null, step.pos, sound.getPlaceSound(), SoundSource.BLOCKS, .65F, 1F);
            placed.set(target); skipAffordable = false; room.placed();
            owner.workStatus("Строю " + label() + ": " + placed.cardinality() + " из " + steps.size() + " блоков. Место: " + base.toShortString() + ".");
            target = -1; path = null; cooldown = 5; unreachable.clear(); forgetColumns();
            owner.work.progressed();
        } else {
            if (onScaffold && !scaffold.roof()) { target = -1; path = null; return Result.working(); }
            if (level.getGameTime() - progressTime > 160) {
                unreachable.add(target); target = -1; path = null; owner.getNavigation().stop();
                return Result.working();
            }
            if (path == null || owner.getNavigation().isDone() || owner.getNavigation().isStuck()) path = route(level, step);
            // The route search had no cells left this tick: that is a wait, not a block he cannot get to.
            if (path == null && routeBusy) progressTime = level.getGameTime();
            if (path != null) {
                owner.work.route.walk(path, scaffold.roof() ? .65D : 1D);
            }
        }
        return Result.working();
    }

    /** What the building takes of the item: exactly what its unbuilt cells still need, the template being read when that has not been done (after a load, or before the place is chosen). */
    int reserved(Item item) { return readable() ? stillNeeded(item) : 0; }
    /** The template building is known (read again when that has not been done since a load, or before the place was chosen). */
    private boolean readable() { return template && building != null && owner.level() instanceof ServerLevel level && loadTemplate(level) == null; }
    /** What the blocks not yet built still take of an item: the scaffolding does not stand on the building's own material. */
    int stillNeeded(Item item) { return (int) unbuilt().filter(item::equals).count(); }
    /** The items of the blocks not yet built: of the blueprint, or of the template (the same cells in the same order) before the blueprint is made. */
    private java.util.stream.Stream<Item> unbuilt() {
        int size = !steps.isEmpty() ? steps.size() : loaded == null ? 0 : loaded.cells().size();
        return java.util.stream.IntStream.range(0, size).filter(index -> !placed.get(index))
                .mapToObj(index -> !steps.isEmpty() ? steps.get(index).item() : loaded.cells().get(index).state().getBlock().asItem());
    }

    /** A column of dirt from whose top the block at {@code pos} (and its other half) is within reach: working once it is put up, or dirt is dug for it, or the search goes on; null when no column helps. */
    Result columnFor(ServerLevel level, BlockPos pos, BlockPos second, List<Integer> layer) {
        if (scaffolds >= MAX_SCAFFOLDS) return null;
        Set<BlockPos> cells = new java.util.HashSet<>();
        for (Step step : steps) { cells.add(step.pos); if (step.second() != null) cells.add(step.second()); }
        CompanionScaffoldColumns.Column column = CompanionScaffoldColumns.find(this, owner, level, base.getY(), pos, second, cells, scaffoldTried, layer);
        if (column == CompanionScaffoldColumns.BUSY) return Result.working();
        if (column == null) return null;
        int have = CompanionScaffold.supply(owner, this::stillNeeded);
        if (have < column.levels()) {
            // Dirt is dug where it lies; only when none is found is it asked of the player.
            Result dig = materials.dirt(level, column.levels() - have);
            return dig != null ? dig : Result.failed("Не хватает земли для лесов: нужно " + column.levels() + ", в сумке " + have + ". Положи землю в сумку и скажи «дострой».");
        }
        scaffoldTried.add(column.ground()); scaffolds++;
        scaffold.begin(column.ground(), column.levels(), this::stillNeeded);
        return Result.working();
    }

    /** He is waiting for a cell somebody stands in (the work does not count it as standing idle). */
    boolean waitingForRoom() { return owner.level() instanceof ServerLevel level && room.waiting(level); }
    private void forgetColumns() { scaffoldTried.clear(); scaffolds = 0; noColumn.clear(); }
    private void select(int index, ServerLevel level) {
        target = index; path = null; progressTime = level.getGameTime(); bestDistance = Double.MAX_VALUE;
    }

    private Result finished() {
        if (template) owner.work.buildPlans.finish(this);
        if (template) return new Result(State.DONE, "Построил: " + building.name() + ". Место: " + base.toShortString() + ".", 0);
        String done = repair ? "Починил дом 5×5: чего не хватало, вернул на место." : "Дом готов.";
        repair = false;
        return new Result(State.DONE, done + " Вход с северной стороны, координаты: " + base.offset(2, 1, 0).toShortString() + ".", 0);
    }

    private List<Step> blueprint() {
        List<Step> result = new ArrayList<>();
        if (template) {
            for (var cell : loaded.cells()) result.add(new Step(base.offset(cell.rel()), materials.adapt(cell.state()), cell.stage()));
            return List.copyOf(result);
        }
        return CompanionPlankHouse.blueprint(base, wood);
    }

    private Block block(String suffix) { return CompanionPlankHouse.block(wood, suffix); }

    private String chooseWood() {
        List<ItemStack> carried = inventory();
        carried.add(owner.getMainHandItem()); carried.add(owner.getOffhandItem());
        return CompanionPlankHouse.chooseWood(carried, wood);
    }

    /** All recipes are simulated before changing the bag or the workbench in the world. */
    private Result prepareMaterials(ServerLevel level) {
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
            if (owner.getItemBySlot(slot).is(ItemTags.LOGS) || owner.getItemBySlot(slot).is(ItemTags.PLANKS)
                    || steps.stream().anyMatch(step -> owner.getItemBySlot(slot).is(step.item()))) {
                CompanionActionResult putAway = owner.unequipForSupport(slot.getName());
                if (!putAway.success()) return Result.failed(putAway.message());
            }
        }
        Map<Item, Integer> required = order.shipment();
        List<ItemStack> trial = inventory();
        boolean tableNearby = owner.hasCraftingTableNearby();
        boolean needsStation = false;
        for (var entry : required.entrySet()) if (!planks(entry.getKey()) && count(trial, entry.getKey()) < entry.getValue()) needsStation = true;
        if (needsStation && !tableNearby && workbench != null && level.hasChunkAt(workbench) && level.getBlockState(workbench).is(Blocks.CRAFTING_TABLE)
                && site.shouldReturnToBench(level, workbench)) {
            Step station = new Step(workbench, Blocks.CRAFTING_TABLE.defaultBlockState(), 0);
            Path returnPath = route(level, station);
            // No cells left this tick: a wait, not a bench he cannot get to (a new one would be set down beside it).
            if (returnPath == null && routeBusy) return Result.working();
            if (returnPath != null && returnPath.canReach()) {
                owner.work.route.walk(returnPath);
                owner.workStatus("Вернусь к верстаку подготовить материалы для дома.");
                return Result.working();
            }
        }
        boolean placeTable = false;
        for (var entry : required.entrySet()) {
            while (count(trial, entry.getKey()) < entry.getValue()) {
                String made = BuiltInRegistries.ITEM.getKey(entry.getKey()).toString();
                int want = Math.min(64, entry.getValue() - count(trial, entry.getKey()));
                // A building takes what the bag makes now, as much as it can; the rest is got afterwards (CompanionHouseMaterials).
                var plan = template ? CompanionHouseMaterials.craftMost(level, trial, made, want, tableNearby || placeTable)
                        : CompanionCrafting.plan(level, trial, made, want, tableNearby || placeTable);
                if (!plan.success()) {
                    if (plan.message().contains("места") || !template && plan.message().contains("сложная")) return Result.failed(plan.message());
                    if (template) break;
                    int equivalent = required.getOrDefault(block("planks").asItem(), 0)
                            + ((required.getOrDefault(block("slab").asItem(), 0) + 5) / 6) * 3
                            + ((required.getOrDefault(block("stairs").asItem(), 0) + 3) / 4) * 6
                            + ((required.getOrDefault(block("door").asItem(), 0) + 2) / 3) * 6 + (tableNearby ? 0 : 4);
                    int available = 0;
                    for (ItemStack stack : inventory()) {
                        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
                        if (stack.is(block("planks").asItem())) available += stack.getCount();
                        if (stack.is(ItemTags.LOGS) && (id.startsWith(wood + "_") || id.startsWith("stripped_" + wood + "_"))) available += stack.getCount() * 4;
                    }
                    return new Result(State.NEED_WOOD, "Для дома нужно ещё немного дерева.", Math.clamp((equivalent - available + 3) / 4, 4, 32));
                }
                trial = plan.inventory();
                placeTable |= plan.placeTable();
            }
        }
        if (placeTable) {
            // A bench within a short walk was already walked to by the work (approachCraftingTable). One farther away is not
            // worth the trip: like a player at a new building site, set down one here (game log 22.10: the house was refused).
            BlockPos table = site.tableSite(level, base, width(), depth());
            if (table == null || !level.setBlock(table, Blocks.CRAFTING_TABLE.defaultBlockState(), 3)) return Result.failed("Не нашёл безопасное место для верстака рядом со стройкой. Материалы сохранил.");
            workbench = table.immutable();
            owner.rememberPlaced(table);
        } else if (workbench == null) {
            for (BlockPos pos : BlockPos.betweenClosed(owner.blockPosition().offset(-4, -2, -4), owner.blockPosition().offset(4, 2, 4))) {
                if (level.hasChunkAt(pos) && level.getBlockState(pos).is(Blocks.CRAFTING_TABLE)) { workbench = pos.immutable(); break; }
            }
        }
        for (int slot = 0; slot < owner.getContainerSize(); slot++) owner.setItem(slot, trial.get(slot).copy());
        owner.setChanged();
        return null;
    }

    /** Stone the unfinished building still takes: not to be made into a tool. */
    int stoneReserve() { return readable() ? (int) unbuilt().filter(item -> new ItemStack(item).is(ItemTags.STONE_TOOL_MATERIALS)).count() : 0; }
    /** The ground the building stands on and walks in from (its box and a block around it, two below the floor), and its scaffolding: no dirt is dug and no path torch set there. */
    boolean holds(BlockPos pos) {
        return base != null && (scaffold.owns(pos) || (!template || loaded != null) && pos.getX() >= base.getX() - 1 && pos.getX() <= base.getX() + width() && pos.getZ() >= base.getZ() - 1
                && pos.getZ() <= base.getZ() + depth() && pos.getY() >= base.getY() - 2 && pos.getY() <= base.getY() + height());
    }
    /** The species of the logs being cut for the building; null for any. */
    CompanionWoodKind logKind() { return materials.logKind(); }

    /**
     * Nothing in the bag can be set down (or what can is out of reach): get what is missing, a few kinds at a time, or say what he
     * cannot get. Null when there is a block to set down, or nothing more to try.
     */
    private Result round(ServerLevel level) {
        boolean buildable = order.anyBuildable();
        if (buildable && !skipAffordable) return null;
        var next = materials.next(level, order.remainingMaterials());
        if (next.gather() != null) {
            // A new round is a new start for the scaffolding: its limits were for the blocks set down from the bag as it was.
            forgetColumns();
            return materials.start(level, next.gather());
        }
        if (!next.lacking().isEmpty()) {
            // What he cannot get does not hold the layers above it back: the rest is built first, and only then the player is asked.
            if (!skipAffordable && order.anyBuildable()) return null;
            return Result.failed(materials.lackingText(next.lacking(), placed.cardinality(), steps.size(), building.name(), owner.work.buildPlans.hasChest(siteId())));
        }
        return buildable ? null : Result.failed("Не получается собрать материалы для «" + building.name() + "». Положи недостающее в сумку и скажи «дострой».");
    }

    boolean multiLoad() { return template && building != null && building.upperFloor() > 1; }

    private List<ItemStack> inventory() {
        List<ItemStack> result = new ArrayList<>();
        for (int slot = 0; slot < owner.getContainerSize(); slot++) result.add(owner.getItem(slot).copy());
        return result;
    }
    private static int count(List<ItemStack> bag, Item item) { return bag.stream().filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum(); }
    private ItemStack heldMaterial(Item item) {
        if (!owner.getMainHandItem().is(item)) {
            var equipped = owner.equipForWork(BuiltInRegistries.ITEM.getKey(item).toString());
            if (!equipped.success()) return ItemStack.EMPTY;
        }
        return owner.getMainHandItem();
    }

    private BlockPos findSite(ServerLevel level) { return site.find(level, width(), depth(), height()); }

    void playerEdited(BitSet previous, BitSet current) {
        placed.andNot(previous);
        placed.or(current);
        // Leave his current route alone when the player is working on another part of the building.
        if (!cleared) clearing.reset();
        if (target >= 0 && current.get(target)) {
            target = -1;
            path = null;
        }
        unreachable.clear();
        if (previous.stream().anyMatch(i -> !current.get(i))) prepared = false;
    }

    private Result checkBlueprint(ServerLevel level) {
        var edits = template ? owner.work.buildPlans.edits(level, siteId()) : null;
        for (int index = 0; index < steps.size(); index++) {
            Step step = steps.get(index);
            if (!level.hasChunkAt(step.pos)) return Result.failed("Стройка сейчас за пределами загруженной области. Вернёмся поближе и продолжим.");
            if (edits != null && edits.steps().get(index)) { placed.set(index); continue; }
            // What the player set in place of a block of the plank house is his house now, not a hole in it.
            if (placed.get(index) && (template ? !site.matches(level, step) : site.free(level, step))) placed.clear(index);
            // A building is judged by its blocks in the world: one that already stands (a saved bit lost, a hole the player mended) is not placed again.
            if (!placed.get(index) && site.matches(level, step)) placed.set(index);
            if (!placed.get(index) && !site.free(level, step)) {
                if (!template) return Result.failed("На месте дома появились чужие блоки. Не буду их ломать; освободи площадку и попроси достроить дом.");
                String why = obstruction(level, step);
                if (why != null) return Result.failed(why);
            }
        }
        return null;
    }
    /** A block of wood of the template stands already: the species the building is made of is no longer a choice. */
    private boolean woodPlaced() {
        for (int index = placed.nextSetBit(0); index >= 0 && index < loaded.cells().size(); index = placed.nextSetBit(index + 1))
            if (CompanionHouseMaterials.wooden(loaded.cells().get(index).state())) return true;
        return false;
    }
    /** Why a cell of the step cannot be dug out by him; null when each is vacant or his to dig. */
    String obstruction(ServerLevel level, Step step) {
        for (BlockPos cell : step.second() == null ? new BlockPos[]{step.pos} : new BlockPos[]{step.pos, step.second()}) {
            String why = site.vacant(level, cell) ? null : clearing.obstruction(level, cell);
            if (why != null) return why;
        }
        return null;
    }
    /** What of the building already stands as planned: not to be cleared away with the rest of the box. */
    private Set<BlockPos> builtCells() {
        Set<BlockPos> cells = new java.util.HashSet<>();
        for (int index = 0; index < steps.size(); index++) if (placed.get(index)) { cells.add(steps.get(index).pos); if (steps.get(index).second() != null) cells.add(steps.get(index).second()); }
        return cells;
    }
    boolean canPlaceFromHere(ServerLevel level, Step step) {
        if (!owner.onGround() || !template && step.door() && owner.getZ() >= base.getZ()) return false;
        AABB box = new AABB(step.pos);
        if (step.second() != null) box = box.minmax(new AABB(step.second()));
        // A block is never set down into his own cell: it would lift him onto it, and the wall grows under his feet (the cell is asked for from where he stands beside it).
        // A fence's collision box extends into the empty cell above it. The site's vacancy test checks both
        // cells before placement; the room check still protects occupants, including the player.
        return !owner.getBoundingBox().intersects(box) && site.free(level, step)
                && visible(level, owner.getEyePosition(), step.pos);
    }
    boolean visible(ServerLevel level, Vec3 eye, BlockPos pos) { return site.visible(level, eye, pos); }
    private boolean routeBusy;  boolean routeBusy() { return routeBusy; }
    private Result diagnosed(ServerLevel level, String where, Result result) { CompanionBuildDiagnostics.blocked(this, level, owner, where, result); return result; }
    /** The way to a cell from which the block at {@code pos} is within reach and in sight (for the site clearing); null when there is none. */
    Path routeToBlock(ServerLevel level, BlockPos pos) { return route(level, new Step(pos, Blocks.AIR.defaultBlockState(), 0)); }
    Path route(ServerLevel level, Step step) {
        Set<BlockPos> feet = new java.util.HashSet<>();
        int low = site.lowestStand(step.pos), high = site.highestStand(step.pos);
        for (int y = low; y <= high; y++) for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) {
            BlockPos pos = new BlockPos(step.pos.getX() + dx, base.getY() + y, step.pos.getZ() + dz);
            if (multiLoad() && y > 1 && !scaffold.roof() && !CompanionScaffoldColumns.insideBalcony(this, pos)) continue;
            if (!template && step.door() && pos.getZ() >= base.getZ()) continue;
            // A bench is used from its reach (CompanionPlacement.reaches), not from a spot only in sight: that one ends the walk short of it for good.
            if (step.state().is(Blocks.CRAFTING_TABLE) && Vec3.atBottomCenterOf(pos).distanceToSqr(step.pos.getCenter()) > 3.2 * 3.2) continue;
            if (!level.hasChunkAt(pos) || !level.hasChunkAt(pos.below()) || !level.getFluidState(pos).isEmpty() || !level.getFluidState(pos.above()).isEmpty()) continue;
            var support = level.getBlockState(pos.below());
            if (!support.isFaceSturdy(level, pos.below(), Direction.UP) && !(scaffold.roof()
                    && (support.is(net.minecraft.tags.BlockTags.STAIRS) || support.is(net.minecraft.tags.BlockTags.SLABS)))) continue;
            AABB body = new AABB(pos.getX() + .2, pos.getY(), pos.getZ() + .2, pos.getX() + .8, pos.getY() + owner.getBbHeight(), pos.getZ() + .8);
            if (body.intersects(new AABB(step.pos)) || step.second() != null && body.intersects(new AABB(step.second()))) continue;
            if (!level.noCollision(owner, body) || !visible(level, Vec3.atBottomCenterOf(pos).add(0, owner.getEyeHeight(), 0), step.pos)) continue;
            feet.add(pos);
        }
        var reach = feet.isEmpty() ? null : owner.work.route.cells(feet, 0);
        routeBusy = reach != null && reach.busy();
        if (reach != null && reach.found() && scaffold.roof() && !scaffold.canReturn(reach.path())) return null;
        return reach == null ? null : reach.path();
    }

    void save(CompoundTag tag) {
        // While the place of a new building is asked for, the old one is what the world keeps.
        CompoundTag data = awaiting() && stash != null ? stash : record();
        if (data != null) tag.put(key(), data.copy());
    }
    /** The record of this house as the world keeps it; null when there is none. Only the scaffolding of a building not yet set down is kept. */
    private CompoundTag record() {
        if (base == null) {
            if (elsewhere != null) return elsewhere.copy();
            if (!template || !scaffold.hasBlocks()) return null;
            CompoundTag only = new CompoundTag();
            scaffold.save(only); only.putString("Dimension", owner.level().dimension().location().toString());
            return only;
        }
        CompoundTag data = new CompoundTag();
        data.putLong("Base", base.asLong());
        if (template) { data.putString("Building", building.name()); data.putInt("Rotation", rotation.ordinal()); data.putInt("Total", total); scaffold.save(data); data.put("Woods", materials.save()); }
        else data.putString("Wood", wood);
        data.putString("Dimension", owner.level().dimension().location().toString());
        data.putLongArray("Placed", placed.toLongArray());
        data.putLong("Touched", touched);
        if (workbench != null) data.putLong("Workbench", workbench.asLong());
        return data;
    }
    void load(CompoundTag tag) {
        base = null; workbench = null; placed.clear(); scaffold.forget(); begin(); elsewhere = null; unplaced = false; stash = null; touched = 0; repair = false;
        if (template) { building = null; loaded = null; steps = List.of(); total = 0; materials.reset(); rotation = Rotation.NONE; }
        CompoundTag data = tag.getCompound(key());
        // The scaffolding of a building not set down yet (an order for another one was waiting for its place) is taken down by the next order.
        if (template && !data.contains("Base") && data.contains("Scaffold") && owner.level().dimension().location().toString().equals(data.getString("Dimension"))) { scaffold.load(data); return; }
        if (!data.contains("Base") || (template ? CompanionVillageBuildings.find(data.getString("Building")) == null : !CompanionPlankHouse.WOODS.contains(data.getString("Wood")))) return;
        if (!owner.level().dimension().location().toString().equals(data.getString("Dimension"))) { elsewhere = data.copy(); return; }
        base = BlockPos.of(data.getLong("Base")); touched = data.getLong("Touched");
        if (template) {
            building = CompanionVillageBuildings.find(data.getString("Building")); total = data.getInt("Total"); scaffold.load(data);
            rotation = Rotation.values()[Math.floorMod(data.getInt("Rotation"), Rotation.values().length)];
            if (data.contains("Woods")) materials.load(data.getCompound("Woods"));
        }
        else { wood = data.getString("Wood"); steps = blueprint(); }
        if (data.contains("Workbench")) workbench = BlockPos.of(data.getLong("Workbench"));
        placed.or(BitSet.valueOf(data.getLongArray("Placed")));
        int size = template ? total : steps.size();
        placed.clear(size, Math.max(size, placed.length()));
    }
}
