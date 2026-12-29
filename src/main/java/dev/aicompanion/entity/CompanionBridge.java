package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.pathfinder.Path;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A floor across a gap, laid of what he carries and taken back when he comes home — the same way as a column, sideways (idea
 * PATH7, #105: «мост через провал»). He walks to the bank, sets the cells of floor one by one, crosses to the cell he works the
 * block from, and on the way back breaks his own cells behind him, the drop of each going into his bag. Geometry comes from
 * CompanionReach.bridge: this class only walks, lays and breaks — it never asks what the block it is reaching for is.
 */
final class CompanionBridge {
    /** The speed modifier of a crouched step: a mob's pace goes by its square, and a player crouching walks at three tenths of his pace. */
    private static final double CROUCHED = .55;
    /** From the centre of the last cell that holds him: where he lays the next block from, and where he walks to till then. */
    private static final double LAYS_AT = .4, EDGE = .62, LOW_EDGE = .1;
    /** Something alive stands where the block goes (a strider in the lava): it is waited out this long. */
    private static final int CROWDED_WAIT = 100;

    private boolean crouches;
    enum Outcome { WORKING, READY, FAILED }

    /** How many walks to one cell of the floor one bridge may spend — the bank, each cell laid, the far cell — and how long it waits for a search. */
    private static final int LEGS = 12, WAIT = 60;
    /** Ticks between two cells laid, and between two of his own taken back. */
    private static final int LAY_INTERVAL = 4, BREAK_INTERVAL = 5;
    /** Ticks the bridge may stand without the block coming in reach. */
    private static final int PATIENCE = 400;
    /** Ticks the way back may spend before his own floor is left standing (another player may need it), and the least per cell. */
    private static final int CLEANUP_TICKS = 600, CLEANUP_PER_CELL = 50;
    /** Ticks the pickup is given for the drop of a cell just taken back before the next cell goes. */
    private static final int DROP_WAIT = 40;

    /**
     * A cell of floor he set down himself: the block he set there. A cell whose block is no longer that one is somebody else's
     * now — a player may have put his own block in its place — and is left standing.
     */
    private record Support(BlockPos pos, Block block) { }

    private final CompanionEntity owner;
    private final CompanionBlockBreaking breaking;
    private CompanionReach.BridgePlan plan;
    private BlockPos target;
    /** Every cell of the plan the walk has crossed: his own floor, or a cell already solid that he only walked over. */
    private final List<BlockPos> dealt = new ArrayList<>();
    /** The cells of floor he set down himself, in the order they were laid: the only ones the way back takes up. */
    private final List<Support> laid = new ArrayList<>();
    /** The banks this floor's walk could not come to: asked again without them, so another cell beside the block or the other side of the gap is taken. */
    private final Set<BlockPos> refusedBanks = new HashSet<>();
    private Path path;
    /** The cell the current walk is to: a new cell of the floor is a new walk, with its own budget. */
    private BlockPos walking;
    private int legs, waited, cooldown, ticks, cleanupTicks, cleanupBudget, stalledTicks;
    private double best;
    private boolean recovering;
    /** The way back goes from the far end again after a fight pause, not from the bank where his own cells are out of reach. */
    private boolean farFirst;
    private boolean fightNear;
    private int fightLookedAt = -1, fightWaited;
    /** A cleanup asked while the drops the floor was the walk to are still not in his bag: it goes once they are. */
    private boolean held;
    /** Where the drop of the last cell taken back lies until the pickup has it: no next cell goes while it is there. */
    private BlockPos awaitingDrop;
    private int awaitingTicks;
    private String failureReason = "";

    CompanionBridge() { this.owner = null; this.breaking = null; }
    CompanionBridge(CompanionEntity owner) { this.owner = owner; this.breaking = new CompanionBlockBreaking(owner); }

    boolean isActive() { return plan != null || !laid.isEmpty(); }
    boolean isRecovering() { return recovering; }
    /** Whether the floor is laid from bank to bank: a walk across the gap, not one still being laid. */
    boolean isWalk() { return !recovering && plan != null && dealt.size() >= plan.cells().size(); }
    boolean hasSupports() { return !laid.isEmpty(); }
    int supportCount() { return laid.size(); }
    /** The cells of his own floor still standing, for the GameTest observer. */
    java.util.List<BlockPos> cells() { return laid.stream().map(Support::pos).toList(); }
    String failureReason() { return failureReason; }

    /** One tick toward a block no walk reaches: to the bank, the floor laid, across, and the block in reach. */
    Outcome tickToward(BlockPos block) {
        if (!(owner.level() instanceof ServerLevel level) || recovering) return Outcome.FAILED;
        if (!level.hasChunkAt(block) || level.getBlockState(block).isAir()) return Outcome.FAILED;
        // Another target needs the floor that is already laid: it comes back first, never forgotten in the air with nothing
        // to take it back (the review, 411).
        if (target != null && !block.equals(target) && !laid.isEmpty()) { requestCleanup(); return Outcome.WORKING; }
        // The floor is laid to the cell he works the block from before he works it: a floor stopped short leaves the drop on the
        // far bank with no way walked to it (the owner, 2.12: the lapis of his pumpkin left lying across the gap).
        if (inReach(level, block) && (plan == null || dealt.size() >= plan.cells().size())) { stalledTicks = 0; return Outcome.READY; }
        if (plan == null || !block.equals(target)) {
            if (!block.equals(target)) refusedBanks.clear();
            CompanionReach.BridgePlan found = CompanionReach.bridge(owner, level, block, CompanionReach.WORK_REACH, true,
                    owner.temporaryPillar.waySpan(), false, bank -> !refusedBanks.contains(bank));
            if (found == null) return fail(refusedBanks.isEmpty() ? "негде класть мост" : "не дошёл до берега");
            plan = found;
            target = block.immutable();
            dealt.clear();
            laid.clear();
            path = null;
            walking = null;
            legs = waited = ticks = stalledTicks = 0;
            bankNoWay = false;
            best = owner.distanceToSqr(block.getCenter());
            CompanionReach.decision(owner, block, new CompanionReach.How(CompanionReach.Way.BRIDGE, 0, found.length(), ""));
            dev.aicompanion.CompanionDiagnostics.event(owner.diagnosticTrace(), "bridge_planned", "entity", owner.getUUID(),
                    "target", block.toShortString(), "start", found.start().toShortString(), "end", found.end().toShortString(),
                    "cells", found.length());
        }
        if (++ticks > PATIENCE && dealt.size() == plan.cells().size()) return fail("мост есть, а не достаю");
        if (cooldown > 0) cooldown--;
        // The bank first: the floor is laid from the side he can walk to, never from across the gap.
        if (dealt.isEmpty() && !at(plan.start())) {
            owner.workStatus("Иду к берегу провала.");
            if (walkTo(plan.start())) return Outcome.WORKING;
            // A bank no walk comes to is no bank: the floor is asked again without it — another cell beside the block, the other
            // side of the gap — and only when no bank is left is the floor given up (the owner, 2.12: «не дошёл до берега» over a
            // gap of two, its bank on a frame's top edge four above the ground no walk climbs to). A floor with no cell to lay has
            // nothing another bank could lay better: the first bank is the whole answer, and the walk to it either comes or not.
            if (bankNoWay && !plan.cells().isEmpty()) {
                refusedBanks.add(plan.start().immutable());
                plan = null;
                dealt.clear();
                laid.clear();
                path = null;
                walking = null;
                legs = waited = ticks = stalledTicks = 0;
                return Outcome.WORKING;
            }
            return fail("не дошёл до берега");
        }
        if (dealt.size() < plan.cells().size()) {
            BlockPos cell = plan.cells().get(dealt.size());
            BlockState floor = level.getBlockState(cell);
            // A cell of floor already standing is walked over, not his: it may be the world's ledge or a player's own block, and
            // the way back takes up only what he set down (the owner, 12.12: the red wool a player put in place of his dirt).
            if (!floor.getCollisionShape(level, cell).isEmpty()) { dealt.add(cell); return Outcome.WORKING; }
            // A torch, a sign or another replaceable-free block has no collision; do not lay over the player's block.
            if (!floor.canBeReplaced()) return fail("клетка пола занята: " + floor.getBlock().getName().getString());
            // A player lays the cell of floor in front of himself and steps onto it: the cell he stands on is the bank, or the
            // cell he laid before this one — never a cell across the gap (the owner, 2.12: the floor went down on the far island,
            // as if he built from a distance).
            BlockPos stand = dealt.isEmpty() ? plan.start() : dealt.getLast().above();
            if (!at(stand)) {
                owner.workStatus("Иду по мосту.");
                if (!walkTo(stand)) return fail("по мосту не прошёл");
                return Outcome.WORKING;
            }
            if (cooldown > 0) return Outcome.WORKING;
            String why = lay(level, cell, plan.cells().size() - dealt.size());
            if (!why.isEmpty()) return fail(why);
            cooldown = LAY_INTERVAL;
            return Outcome.WORKING;
        }
        if (!at(plan.end())) {
            owner.workStatus("Иду по мосту.");
            if (!walkTo(plan.end())) return fail("по мосту не прошёл");
            return Outcome.WORKING;
        }
        owner.getNavigation().stop();
        if (inReach(level, block)) return Outcome.READY;
        // He stands where the geometry said the block is in reach: the world changed (a block was set there since).
        if (owner.distanceToSqr(block.getCenter()) < best - .04D) { best = owner.distanceToSqr(block.getCenter()); stalledTicks = 0; }
        else if (++stalledTicks > 60) return fail("мост проложен, а блок не в руках");
        return Outcome.WORKING;
    }

    /** The floor comes back first, then the drops: he walks back over his own cells, breaking each behind him. */
    void requestCleanup() {
        breaking.reset();
        if (recovering) return;
        if (!isActive()) { clear(); return; }
        // A floor across a gap is the walk to the drops it was laid for: while one of them is not in his bag, the floor stays
        // under it and the pickup walks over it to take it — the cleanup asked for goes on once they are in (the owner, 24.11:
        // the drop behind a bridge taken back before it was picked up).
        if (isWalk() && owner.hasPendingLoot()) { held = true; return; }
        held = false;
        // A floor is a way of his own and comes back once it is done: always, whether a village or a marker is near or not
        // (the review, 411; the owner's promise that the blocks return to his bag).
        recovering = true;
        path = null;
        walking = null;
        legs = waited = 0;
        bankNoWay = false;
        owner.getNavigation().stop();
        cleanupTicks = 0;
        cleanupBudget = Math.max(CLEANUP_TICKS, CLEANUP_PER_CELL * Math.max(1, laid.size()));
        farFirst = true;
        fightLookedAt = -1; fightWaited = 0; fightNear = false;
    }

    /** The way back waits for a fight as a column's descent does: its floor is his way out of the crowd's reach. */
    boolean waitsForFight() {
        if (!recovering) return false;
        if (fightLookedAt < 0 || owner.tickCount - fightLookedAt >= 20) {
            int near = CompanionHighGround.nearby(owner);
            if (near == 0 && owner.getTarget() instanceof net.minecraft.world.entity.monster.Monster foe && foe.isAlive()
                    && owner.distanceToSqr(foe) < 49) near = 2;
            if (near != 0 && fightLookedAt >= 0) fightWaited += Math.min(owner.tickCount - fightLookedAt, 40);
            fightLookedAt = owner.tickCount;
            fightNear = near != 0 && fightWaited <= (near == 2 ? 20 * 120 : 20 * 30);
        }
        if (fightNear) farFirst = true;
        return fightNear;
    }

    /** Called every tick: a floor held for the drops it was the walk to comes back as soon as the pickup has them. */
    void tickHeld() {
        if (held && !owner.hasPendingLoot()) requestCleanup();
    }

    /** Called every tick by the recovery goal: true once the last of his own floor is back in his bag or left standing. */
    boolean tickCleanup() {
        if (!(owner.level() instanceof ServerLevel level)) return true;
        if (!recovering) return true;
        if (++cleanupTicks > Math.max(CLEANUP_TICKS, cleanupBudget) && owner.onGround()) {
            failureReason = "Мост оставил на месте: не успел разобрать";
            owner.work.warnPillar(failureReason);
            owner.workStatus(failureReason);
            clear();
            return true;
        }
        // The drop of the cell just taken back is taken before the next cell goes: a cell of floor over the gap has nothing under
        // it, so its block is set down where he stands and the pickup takes it there — walking on first left the blocks of ten
        // cells lying at the bottom of the gap (the owner, 12.12).
        if (awaitingDrop != null) {
            if (owner.loot.pendingNear(awaitingDrop, 1) && ++awaitingTicks <= DROP_WAIT) return false;
            awaitingDrop = null;
        }
        if (laid.isEmpty()) { clear(); return true; }
        if (cooldown > 0) { cooldown--; return false; }
        // A player may have broken or replaced a cell of his floor: that block is not his to take, and it stays where it is.
        laid.removeIf(cell -> !stillMine(level, cell));
        if (laid.isEmpty()) { clear(); return true; }
        BlockPos bank = plan == null ? null : plan.start();
        double mine = bank == null ? 0 : owner.distanceToSqr(bank.getCenter());
        if (farFirst && bank != null && !laid.isEmpty()) {
            BlockPos farStand = laid.stream().max(java.util.Comparator.comparingDouble(cell -> cell.pos().distSqr(bank)))
                    .map(cell -> cell.pos().above()).orElse(null);
            if (farStand != null && !at(farStand)) {
                owner.workStatus("Иду к дальнему концу моста.");
                if (!walkTo(farStand)) { leaveCleanup("Мост оставил на месте: дальние ступени недосягаемы"); return true; }
                return false;
            }
            owner.getNavigation().stop();
            path = null;
            walking = null;
            farFirst = false;
        }
        // The farthest of his own cells behind him that he can reach: breaking it never takes the floor from under his feet.
        Support pick = null;
        double far = -1;
        for (Support cell : laid) {
            BlockPos pos = cell.pos();
            if (pos.above().equals(owner.blockPosition())) continue;
            if (owner.distanceToSqr(pos.getCenter()) > 16.0D) continue;
            double distance = bank == null ? 0 : pos.distSqr(bank);
            if (distance <= mine + .01D) continue;
            if (distance > far) { far = distance; pick = cell; }
        }
        if (pick != null) {
            owner.getNavigation().stop();
            path = null;
            walking = null;
            if (!breakCell(level, pick)) return false;
            laid.remove(pick);
            cooldown = BREAK_INTERVAL;
            return false;
        }
        // Nothing behind him in reach: back to the bank, or out to the nearest cell still standing.
        if (bank != null && !at(bank)) {
            owner.workStatus("Возвращаюсь по мосту.");
            walkTo(bank);
            return false;
        }
        BlockPos nearest = laid.stream().map(Support::pos).min(java.util.Comparator.comparingDouble(cell -> owner.distanceToSqr(cell.getCenter()))).orElse(null);
        if (nearest != null && !owner.blockPosition().equals(nearest.above())) walkTo(nearest.above());
        return false;
    }

    /** Leave the remaining cells standing, telling the player why, instead of waiting out the cleanup clock. */
    private void leaveCleanup(String why) {
        failureReason = why;
        owner.work.warnPillar(why);
        owner.workStatus(why);
        clear();
    }

    /** Whether the block standing in this cell of his floor is still the one he set down there. */
    private boolean stillMine(ServerLevel level, Support cell) {
        BlockState state = level.getBlockState(cell.pos());
        if (state.isAir()) return false;
        if (owner.getOwnerId() != null && CompanionPlayerBuilds.get(level.getServer()).placedNatural(owner.getOwnerId(), level).test(cell.pos())) return false;
        return cell.block() != null && state.getBlock() == cell.block();
    }

    private boolean inReach(ServerLevel level, BlockPos block) {
        return owner.distanceToSqr(block.getCenter()) <= 16.0D
                && CompanionMiningNavigation.visible(owner, owner.getEyePosition(), block);
    }

    private boolean at(BlockPos cell) {
        return owner.blockPosition().equals(cell) && Math.abs(owner.getY() - cell.getY()) < .5D;
    }

    /** A walk to the bank, to a cell just laid, or to the far cell: false when there is no way (or no progress). */
    private boolean walkTo(BlockPos cell) {
        CompanionRoute route = owner.work.route;
        // Every cell of the floor is a walk of its own: the budget of one is not spent on the next.
        if (!cell.equals(walking)) {
            walking = cell;
            legs = 0;
            path = null;
            owner.getNavigation().stop();
        }
        if (path != null && !route.legOver()) return true;
        if (path != null && route.done() && path.getEndNode() != null && path.getEndNode().asBlockPos().equals(cell)
                && owner.distanceToSqr(cell.getX() + .5D, cell.getY(), cell.getZ() + .5D) < 4.0D) {
            // Last stretch on the found way: stop on the cell itself, never walk a straight line to a far one.
            owner.getNavigation().stop();
            owner.getMoveControl().setWantedPosition(cell.getX() + .5D, cell.getY(), cell.getZ() + .5D, .7);
            return true;
        }
        if (++legs > LEGS) return false;
        CompanionRoute.Reach reach = route.cells(Set.of(cell), 0);
        if (reach.busy() || CompanionRoute.NOT_SEARCHED.equals(reach.reason())) { legs--; return ++waited < WAIT; }
        bankNoWay = !reach.found();
        if (!reach.found()) return false;
        waited = 0;
        path = reach.path();
        route.walk(path);
        return true;
    }

    /** The last walk to a bank found no way at all: the cell is no bank, not a walk he has not finished. */
    private boolean bankNoWay;

    /**
     * One cell of floor of what he carries: a block item of the bag set down, with its sound and his hand. Null when the cell is
     * laid, and the reason when it is not — the real one: what he carries against what the floor still asks, the hand that would
     * not take the block, or the world that refused it.
     */
    private String lay(ServerLevel level, BlockPos cell, int stillAsks) {
        BlockState now = level.getBlockState(cell);
        if (!now.getCollisionShape(level, cell).isEmpty()) { dealt.add(cell.immutable()); return ""; }
        if (!now.canBeReplaced()) return "клетка пола занята: " + now.getBlock().getName().getString();
        ItemStack material = CompanionReach.bridgeMaterial(owner);
        if (material.isEmpty()) return "нечем мостить: у меня " + CompanionWorkItems.blocks(CompanionReach.bridgeBlocks(owner))
                + ", а надо ещё " + CompanionWorkItems.blocks(stillAsks);
        // The stack the block is taken from may be emptied by the very act of taking one of it into his hand — a stack of one
        // answers Items.AIR once split, and a block held in his hand would be refused as no block at all. The item is read
        // before the hand is changed, never after.
        Item materialItem = material.getItem();
        if (!owner.getMainHandItem().is(materialItem)) {
            String id = BuiltInRegistries.ITEM.getKey(materialItem).toString();
            CompanionActionResult equipped = owner.equipForSupport(id);
            if (!equipped.success() || !owner.getMainHandItem().is(materialItem))
                return "не смог взять «" + new ItemStack(materialItem).getHoverName().getString() + "» в руку";
        }
        ItemStack hand = owner.getMainHandItem();
        BlockState state = ((BlockItem) hand.getItem()).getBlock().defaultBlockState();
        if (!state.canSurvive(level, cell) || !level.setBlockAndUpdate(cell, state))
            return "мир не принял «" + hand.getHoverName().getString() + "» в " + cell.toShortString();
        owner.rememberPlaced(cell);
        laid.add(new Support(cell.immutable(), state.getBlock()));
        dealt.add(cell.immutable());
        owner.animateAction(1, cell, hand);
        hand.shrink(1);
        if (hand.isEmpty()) owner.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        owner.setChanged();
        owner.swing(InteractionHand.MAIN_HAND);
        var sound = state.getSoundType(level, cell, owner);
        level.playSound(null, cell, sound.getPlaceSound(), SoundSource.BLOCKS, (sound.getVolume() + 1.0F) * 0.5F, sound.getPitch() * 0.8F);
        level.gameEvent(GameEvent.BLOCK_PLACE, cell, GameEvent.Context.of(owner, state));
        return "";
    }

    /**
     * One of his own cells taken back, its drop into the world for the pickup; false while the tool cannot take it. The drop is
     * set down where he stands, not at the cell taken back: a cell of floor over a gap has nothing under it, and its block would
     * fall out of the pickup's reach into the bottom of the gap. The pickup takes it there before the next cell goes.
     */
    private boolean breakCell(ServerLevel level, Support support) {
        BlockPos pos = support.pos();
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) return true;
        // A player's block stands in this cell now: not his to take, and it is left as it is.
        if (!stillMine(level, support)) return true;
        owner.takeToolForBlock(state);
        if (state.requiresCorrectToolForDrops() && !owner.getMainHandItem().isCorrectToolForDrops(state)) { owner.putToolAway(); return false; }
        ItemStack tool = owner.getMainHandItem();
        var drops = CompanionTools.drops(state, level, pos, null, owner, tool);
        if (!level.destroyBlock(pos, false, owner, 512)) { owner.putToolAway(); return false; }
        CompanionTools.wearOnBreak(tool, level, state, pos, owner);
        owner.swing(InteractionHand.MAIN_HAND);
        owner.dropHarvest(owner.blockPosition(), drops);
        awaitingDrop = owner.blockPosition().immutable();
        awaitingTicks = 0;
        owner.putToolAway();
        return true;
    }

    private Outcome fail(String reason) {
        failureReason = reason;
        dev.aicompanion.CompanionDiagnostics.event(owner.diagnosticTrace(), "bridge_failed", "entity", owner.getUUID(),
                "target", target, "why", reason, "placed", laid.size(), "cells", plan == null ? 0 : plan.length());
        requestCleanup();
        return Outcome.FAILED;
    }

    private void clear() {
        breaking.reset();
        plan = null;
        target = null;
        dealt.clear();
        laid.clear();
        refusedBanks.clear();
        path = null;
        walking = null;
        legs = waited = cooldown = ticks = cleanupTicks = cleanupBudget = stalledTicks = 0;
        best = 0;
        recovering = false;
        farFirst = false;
        fightNear = false; fightLookedAt = -1; fightWaited = 0;
        held = false;
        awaitingDrop = null;
        awaitingTicks = 0;
    }

    /** What the bridge holds, for the journal of a save and a reload. */
    void save(net.minecraft.nbt.CompoundTag tag) {
        if (plan == null && laid.isEmpty()) return;
        tag.putString("BridgeDimension", owner.level().dimension().location().toString());
        if (plan != null) {
            tag.putLong("BridgeStart", plan.start().asLong());
            tag.putLong("BridgeEnd", plan.end().asLong());
            net.minecraft.nbt.ListTag cells = new net.minecraft.nbt.ListTag();
            for (BlockPos cell : plan.cells()) cells.add(net.minecraft.nbt.LongTag.valueOf(cell.asLong()));
            tag.put("BridgeCells", cells);
        }
        net.minecraft.nbt.ListTag crossed = new net.minecraft.nbt.ListTag();
        for (BlockPos cell : dealt) crossed.add(net.minecraft.nbt.LongTag.valueOf(cell.asLong()));
        tag.put("BridgeDealt", crossed);
        // His own floor with the block he set there: the block is what says on a reload whether the cell is still his.
        net.minecraft.nbt.ListTag own = new net.minecraft.nbt.ListTag();
        for (Support cell : laid) {
            net.minecraft.nbt.CompoundTag one = new net.minecraft.nbt.CompoundTag();
            one.putLong("Pos", cell.pos().asLong());
            if (cell.block() != null) one.putString("Block", BuiltInRegistries.BLOCK.getKey(cell.block()).toString());
            own.add(one);
        }
        tag.put("BridgeLaid", own);
    }

    void load(net.minecraft.nbt.CompoundTag tag) {
        clear();
        if (!owner.level().dimension().location().toString().equals(tag.getString("BridgeDimension"))) return;
        List<BlockPos> cells = new ArrayList<>();
        var saved = tag.getList("BridgeCells", net.minecraft.nbt.Tag.TAG_LONG);
        for (int index = 0; index < saved.size(); index++) cells.add(BlockPos.of(((net.minecraft.nbt.LongTag) saved.get(index)).getAsLong()));
        if (!cells.isEmpty()) {
            BlockPos start = BlockPos.of(tag.getLong("BridgeStart"));
            BlockPos end = BlockPos.of(tag.getLong("BridgeEnd"));
            plan = new CompanionReach.BridgePlan(start, end, List.copyOf(cells));
        }
        var crossed = tag.getList("BridgeDealt", net.minecraft.nbt.Tag.TAG_LONG);
        for (int index = 0; index < crossed.size(); index++) dealt.add(BlockPos.of(((net.minecraft.nbt.LongTag) crossed.get(index)).getAsLong()));
        var own = tag.getList("BridgeLaid", net.minecraft.nbt.Tag.TAG_COMPOUND);
        for (int index = 0; index < own.size(); index++) {
            net.minecraft.nbt.CompoundTag one = (net.minecraft.nbt.CompoundTag) own.get(index);
            BlockPos pos = BlockPos.of(one.getLong("Pos"));
            Block block = one.contains("Block", net.minecraft.nbt.Tag.TAG_STRING)
                    ? BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse(one.getString("Block"))) : null;
            laid.add(new Support(pos, block));
        }
        // A save of an earlier build kept one list for both his floor and the cells already solid. With no block of their own
        // in the old record, those cells cannot prove they are still his: they count only as walked over and are left standing.
        if (dealt.isEmpty() && laid.isEmpty()) {
            var old = tag.getList("BridgePlaced", net.minecraft.nbt.Tag.TAG_LONG);
            for (int index = 0; index < old.size(); index++) {
                BlockPos pos = BlockPos.of(((net.minecraft.nbt.LongTag) old.get(index)).getAsLong());
                dealt.add(pos);
            }
        }
        if (plan == null && laid.isEmpty()) return;
        requestCleanup();
    }

    boolean crouches() { return crouches; }

    /** Called by the navigation each tick; true when the tick was his (the path is not followed this tick). */
    boolean tick(CompanionNavigation nav, CompanionEntity c, ServerLevel level, Path path) {
        int at = path == null || path.isDone() ? 0 : path.getNextNodeIndex();
        if (at == 0 || !(path.getNode(at) instanceof CompanionNodeEvaluator.Laid next)) { rise(c); return false; }
        if (!crouches) { crouches = true; waited = 0; }
        if (c.getPose() == Pose.STANDING) c.setPose(Pose.CROUCHING);
        var from = path.getNode(at - 1);
        // A way searched anew while he hung over the end of his bridge starts in the air beside its last block: that block first.
        boolean hangs = c.onGround() && missing(level, from.asBlockPos().below());
        BlockPos cell = (hangs ? from : next).asBlockPos().below();
        if (!missing(level, cell)) { waited = 0; return false; }
        int dx = next.x - from.x, dz = next.z - from.z;
        double x = c.getX() - from.x - .5, z = c.getZ() - from.z - .5, along = x * dx + z * dz, aside = Math.abs(x * dz + z * dx);
        // A fight since the way was searched, or fewer blocks in his bag than there are cells ahead (given to the player): not one laid, and no
        // step over the edge; the way is searched again. So is one he is not by any more.
        if (c.getTarget() != null || CompanionLava.plugsCarried(c) < ahead(level, path, at) || Math.abs(along) > 1.6 || aside > 1.6 || waited > CROWDED_WAIT) return stop(nav, c);
        c.getLookControl().setLookAt(cell.getX() + .5, cell.getY() + .5, cell.getZ() + .5, 30, 40);
        // On soul sand or a slab his feet are under the lava's surface beside: he keeps his body off the lava's cell and lays from there.
        boolean low = c.getY() < cell.getY() + .99;
        double edge = low ? LOW_EDGE : EDGE;
        c.getMoveControl().setWantedPosition(from.x + .5 + dx * edge, c.getY(), from.z + .5 + dz * edge, CROUCHED);
        waited++;
        if (!hangs && (along < (low ? 0 : LAYS_AT) || aside > (low ? .18 : .35) || !c.onGround())) return true;
        if (!level.getEntitiesOfClass(LivingEntity.class, new AABB(cell), LivingEntity::isAlive).isEmpty()) return true;
        return !nav.layOwn(cell, () -> CompanionLava.lay(c, level, cell)) && stop(nav, c);
    }

    /**
     * His legs stopped on the bridge: the step he was steering to is forgotten too. It lies over what is not laid yet, and a place he steers to
     * himself is one no edge holds him from (CompanionLava.steersOver).
     */
    void halt(Mob mob) {
        if (crouches) mob.getMoveControl().setWantedPosition(mob.getX(), mob.getY(), mob.getZ(), CROUCHED);
    }

    /** Off the bridge slowly too: no faster than he lays it. */
    void slow(Mob mob) {
        var move = mob.getMoveControl();
        if (move.hasWanted()) move.setWantedPosition(move.getWantedX(), move.getWantedY(), move.getWantedZ(), CROUCHED);
    }

    /** No floor yet: lava, or air over a drop. */
    static boolean missing(ServerLevel level, BlockPos cell) { return level.getBlockState(cell).getCollisionShape(level, cell).isEmpty(); }

    /** The blocks the bridge he is at still takes to its end, from this cell of the way on. */
    private static int ahead(ServerLevel level, Path path, int at) {
        int count = 0;
        for (int i = at; i < path.getNodeCount() && path.getNode(i) instanceof CompanionNodeEvaluator.Laid; i++) if (missing(level, path.getNode(i).asBlockPos().below())) count++;
        return count;
    }

    private boolean stop(CompanionNavigation nav, CompanionEntity c) { nav.stop(); rise(c); return true; }

    private void rise(CompanionEntity c) {
        if (!crouches) return;
        halt(c);
        crouches = false;
        if (c.getPose() == Pose.CROUCHING) c.setPose(Pose.STANDING);
    }
}
