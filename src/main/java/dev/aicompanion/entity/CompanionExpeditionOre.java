package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The ore of the mine expedition: finds the ordered ore (and coal while the torch stock is short; on the floor every ore his pickaxes take, the
 * ordered first) that he sees, walks to it when the mode asks for that, and mines it with the best pickaxe he has. Ore with liquid beside it or
 * over a void with lava is left; ore that cannot be taken in time is skipped, not retried.
 */
final class CompanionExpeditionOre {
    /**
     * NEAR: what the hands reach from the feet while digging. WALK: up to twelve blocks off, walking there. SIGHT: what he sees from here, walking there.
     * TUNNEL: NEAR for every ore (the ordered first), and when that takes nothing, an ordered one he sees on a cell of his tunnel beside him, stepping to it.
     */
    enum Mode { NEAR, WALK, SIGHT, TUNNEL }

    /** NONE: no ore to take; WORKING: busy with one; DONE: one taken this tick; FULL: the ordered ore, and the bag has no room for it. */
    enum Result { NONE, WORKING, DONE, FULL }

    private static final int SCAN_RADIUS = 4, TUNNEL_BESIDE = 2, WALK_RADIUS = 12, SIGHT_RADIUS = 16, ORE_PATIENCE = 600;

    private final CompanionWork w;
    private final CompanionEntity owner;
    private final CompanionExpeditionDig dig;
    private final Set<BlockPos> skipped = new HashSet<>();
    private BlockPos target;
    /** The target is walked to before it is mined. */
    private boolean walking;
    private Predicate<BlockPos> allowed = pos -> true;
    private int ticks;
    /** Ore is worth looking for: set after every advance, cleared when a look finds none. */
    boolean scan;
    /** The ore of the order: diamonds unless the order names another. */
    CompanionOre.Kind kind = CompanionOre.Kind.DIAMOND;
    /** Ordered ore was seen that no pickaxe he has can take. */
    boolean missedOrdered;
    /** The ore of the last DONE was the ordered one, not coal for torches or ore on the way. */
    boolean tookOrdered;
    /** Ore seen this trip that no pickaxe he has takes, by kind: remembered in the mine ({@link CompanionMineUnbroken}) and said in the report. */
    final Map<CompanionOre.Kind, Integer> unbrokenSeen = new EnumMap<>(CompanionOre.Kind.class);
    private final Set<BlockPos> seenUnbroken = new HashSet<>();

    CompanionExpeditionOre(CompanionWork w, CompanionExpeditionDig dig) {
        this.w = w;
        this.owner = w.owner;
        this.dig = dig;
    }

    boolean pending() { return scan || target != null; }

    boolean busy() { return target != null; }

    void limit(Predicate<BlockPos> allowed) { this.allowed = allowed; }

    void reset() {
        skipped.clear();
        target = null;
        walking = false;
        allowed = pos -> true;
        ticks = 0;
        scan = missedOrdered = false;
        unbrokenSeen.clear();
        seenUnbroken.clear();
    }

    /** Ore that may be walked to and mined now: open, dry, and not under one of his steps (its stair would hang over a hole, as find() leaves such ore). */
    boolean aimable(ServerLevel level, BlockPos pos) {
        return !skipped.contains(pos) && exposed(level, pos) && !CompanionOre.liquidNear(level, pos) && !w.mine.carriesStand(pos);
    }

    /** The nearest ore remembered from an earlier trip that a pickaxe of his takes now and that is {@link #aimable}, within {@code range}; null when none. */
    BlockPos known(ServerLevel level, BlockPos from, int range) {
        // One under a step of his stairs (remembered before that was checked) must not hold back the rest.
        return w.mine.unbroken.next(level, from, range, pos -> dig.hasTool(level.getBlockState(pos)) && aimable(level, pos));
    }

    /** Ore remembered from an earlier trip, {@link #aimable}: walked to and mined before anything else. False when it is no target now. */
    boolean aim(ServerLevel level, BlockPos pos) {
        if (target != null || !aimable(level, pos)) return false;
        target = pos;
        walking = true;
        ticks = 0;
        return true;
    }

    /** One tick of mining the ore in sight. */
    Result step(ServerLevel level, Mode mode) {
        if (target == null) {
            Mode looking = mode == Mode.TUNNEL ? Mode.NEAR : mode;
            target = find(level, looking, mode == Mode.TUNNEL);
            walking = looking != Mode.NEAR;
            if (target == null && mode == Mode.TUNNEL) {
                target = findBesideTunnel(level);
                walking = target != null;
            }
            ticks = 0;
            if (target == null) {
                if (scan) report(level, looking);
                scan = false;
                return Result.NONE;
            }
        }
        if (++ticks > ORE_PATIENCE) { skip(); return Result.WORKING; }
        if (walking) {
            int reach = w.items.reachBlock(level, target, true);
            if (reach < 0) skip();
            if (reach != 1) return Result.WORKING;
        }
        boolean ordered = kind.is(level.getBlockState(target));
        CompanionExpeditionDig.Status dug = dig.dig(level, target, true);
        switch (dug) {
            case WORKING -> { }
            case DONE -> {
                dig.flush(); w.mine.unbroken.forget(target);
                target = null; walking = false; tookOrdered = ordered; return Result.DONE;
            }
            case FULL -> {
                if (ordered) return dig.makeRoom(level) ? Result.WORKING : Result.FULL;
                skip();
            }
            case NO_TOOL, NO_HAND, STUCK -> skip();
        }
        return Result.WORKING;
    }

    /** A look that found nothing: where he stood, the pickup state, and why each ore block in range was turned down. */
    private void report(ServerLevel level, Mode mode) {
        if (!dev.aicompanion.CompanionDiagnostics.enabled()) return;
        BlockPos feet = owner.blockPosition();
        int radius = mode == Mode.NEAR ? SCAN_RADIUS : mode == Mode.WALK ? WALK_RADIUS : SIGHT_RADIUS;
        Vec3 eye = owner.getEyePosition();
        StringBuilder ores = new StringBuilder();
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-radius, -radius, -radius), feet.offset(radius, radius, radius))) {
            if (!level.hasChunkAt(pos) || !kind.is(level.getBlockState(pos))) continue;
            ores.append('[').append(pos.toShortString()).append(' ').append(rejection(level, mode, eye, feet, pos)).append(']');
        }
        dev.aicompanion.CompanionDiagnostics.event(owner.diagnostics.trace(), "ore_scan_ended", "entity", owner.getUUID(), "mode", mode,
                "feet", feet.toShortString(), "diamonds", ores.length() == 0 ? "none" : ores, "loot", owner.loot.diagnosticState());
    }

    /** The first reason {@link #find} would turn this ore down for, or "taken". */
    private String rejection(ServerLevel level, Mode mode, Vec3 eye, BlockPos feet, BlockPos pos) {
        if (skipped.contains(pos)) return "skipped";
        if (!exposed(level, pos)) return "closed";
        if (CompanionOre.liquidNear(level, pos)) return "liquid";
        if (!allowed.test(pos)) return "outside";
        if (w.mine.carriesStand(pos)) return "under a step";
        if (!dig.hasTool(level.getBlockState(pos))) return "no tool";
        if (mode == Mode.NEAR) {
            double distance = eye.distanceToSqr(pos.getCenter());
            if (underFeet(feet, pos) && !floorHolds(level, pos)) return "under feet";
            if (distance > CompanionSeal.REACH * CompanionSeal.REACH) return "out of reach";
            if (!CompanionMiningNavigation.visible(owner, eye, pos)) return "not visible";
            if (!CompanionMiningNavigation.dropCollectable(level, pos, feet)) return "drop not collectable";
        }
        if (mode != Mode.NEAR && !CompanionOre.visible(level, eye, pos, new int[1])) return "not visible";
        return "taken";
    }

    private void skip() {
        skipped.add(target);
        target = null;
        walking = false;
        dig.forget();
    }

    /** {@code all}: every ore his pickaxes take, not only the ordered one (and coal for torches); the ordered is looked at first either way. */
    private BlockPos find(ServerLevel level, Mode mode, boolean all) {
        BlockPos feet = owner.blockPosition();
        int radius = mode == Mode.NEAR ? SCAN_RADIUS : mode == Mode.WALK ? WALK_RADIUS : SIGHT_RADIUS;
        // Coal in the walls of the way down keeps the torch stock up without a climb: taken whenever the stock is short, in any mode (descent of seed 20261031: down with thirty-two torches, up for light at y -30, the coal on the way passed by).
        boolean coal = w.items.countCarried(net.minecraft.world.item.Items.TORCH) < CompanionExpeditionSupply.TORCHES_STOCK;
        Vec3 eye = owner.getEyePosition();
        List<BlockPos> first = new ArrayList<>(), rest = new ArrayList<>();
        List<BlockPos> missed = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-radius, -radius, -radius), feet.offset(radius, radius, radius))) {
            if (!level.hasChunkAt(pos) || skipped.contains(pos)) continue;
            BlockState state = level.getBlockState(pos);
            boolean ordered = kind.is(state);
            if (!ordered && !(coal && state.is(BlockTags.COAL_ORES)) && !(all && CompanionOre.Kind.ofBlock(state) != null)) continue;
            // Ore under a step of his stairs is left in any mode, and not remembered for a later trip either.
            if (!exposed(level, pos) || CompanionOre.liquidNear(level, pos) || !allowed.test(pos) || w.mine.carriesStand(pos)) continue;
            if (!dig.hasTool(state)) { if (ordered || all) missed.add(pos.immutable()); continue; }
            // Ore on the way that only the iron pickaxe takes leaves its wear to the ordered ore and the rock.
            if (!ordered && dig.toolFor(state) == Items.IRON_PICKAXE && !dig.spareIron()) continue;
            (ordered ? first : rest).add(pos.immutable());
        }
        // Ore he has no pickaxe for is reported and remembered only when he has seen it.
        if (!missed.isEmpty()) seeUnbroken(level, eye, missed);
        // The ordered first, then the nearest: in one look of his eyes, or in his hands.
        if (mode != Mode.NEAR) {
            CompanionOre.Look look = new CompanionOre.Look(level, eye);
            BlockPos seen = look.nearest(first);
            return seen != null ? seen : look.nearest(rest);
        }
        for (List<BlockPos> candidates : List.of(first, rest)) {
            candidates.sort(Comparator.comparingDouble(pos -> eye.distanceToSqr(pos.getCenter())));
            for (BlockPos pos : candidates) if (withinHands(level, eye, feet, pos, eye.distanceToSqr(pos.getCenter()))) return pos;
        }
        return null;
    }

    /** Of the ore no pickaxe of his takes, what he sees and has not seen before this trip: remembered in the mine and counted for the report. */
    private void seeUnbroken(ServerLevel level, Vec3 eye, List<BlockPos> missed) {
        missed.removeIf(seenUnbroken::contains);
        missed.sort(Comparator.comparingDouble(pos -> eye.distanceToSqr(pos.getCenter())));
        CompanionOre.Look look = new CompanionOre.Look(level, eye);
        for (BlockPos pos : missed) {
            if (look.spent()) return;
            CompanionOre.Kind seen = CompanionOre.Kind.ofBlock(level.getBlockState(pos));
            if (seen == null || !look.sees(pos)) continue;
            seenUnbroken.add(pos);
            if (seen == kind) missedOrdered = true;
            w.mine.unbroken.remember(pos, seen);
            unbrokenSeen.merge(seen, 1, Integer::sum);
        }
    }

    /**
     * Ordered ore the cell he stands in does not reach (its drop rests two columns off, or the ceiling hides it) but that lies open on a cell
     * of his own tunnel beside him and that he sees: not through the rock, not round a corner, and not into a cave that is shut.
     */
    private BlockPos findBesideTunnel(ServerLevel level) {
        BlockPos feet = owner.blockPosition();
        List<BlockPos> candidates = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-SCAN_RADIUS, -SCAN_RADIUS, -SCAN_RADIUS), feet.offset(SCAN_RADIUS, SCAN_RADIUS, SCAN_RADIUS))) {
            if (!level.hasChunkAt(pos) || skipped.contains(pos) || !kind.is(level.getBlockState(pos))) continue;
            if (!exposed(level, pos) || CompanionOre.liquidNear(level, pos) || !allowed.test(pos) || w.mine.carriesStand(pos)) continue;
            if (!dig.hasTool(level.getBlockState(pos)) || !opensOnTunnel(level, feet, pos)) continue;
            candidates.add(pos.immutable());
        }
        return new CompanionOre.Look(level, owner.getEyePosition()).nearest(candidates);
    }

    /** An open face on a cell within two blocks of his feet that no cave record has shut. */
    private boolean opensOnTunnel(ServerLevel level, BlockPos feet, BlockPos pos) {
        for (Direction side : Direction.values()) {
            BlockPos next = pos.relative(side);
            if (Math.abs(next.getX() - feet.getX()) <= TUNNEL_BESIDE && Math.abs(next.getY() - feet.getY()) <= TUNNEL_BESIDE && Math.abs(next.getZ() - feet.getZ()) <= TUNNEL_BESIDE
                    && level.hasChunkAt(next) && CompanionShaftPlan.open(level, next) && !w.mine.shunned(next)) return true;
        }
        return false;
    }

    /** In reach and sight, and its drop to be picked up; the floor under his own feet only when what lies under that ore holds him, and never the floor of a step of his own stairs. */
    private boolean withinHands(ServerLevel level, Vec3 eye, BlockPos feet, BlockPos pos, double distanceSqr) {
        return !w.mine.carriesStand(pos) && (!underFeet(feet, pos) || floorHolds(level, pos)) && distanceSqr <= CompanionSeal.REACH * CompanionSeal.REACH
                && CompanionMiningNavigation.visible(owner, eye, pos) && CompanionMiningNavigation.dropCollectable(level, pos, feet);
    }

    private static boolean underFeet(BlockPos feet, BlockPos pos) {
        return pos.getX() == feet.getX() && pos.getZ() == feet.getZ() && pos.getY() < feet.getY();
    }

    /** Taking the ore he stands over drops him one block: solid and dry ground must be under it, or he would fall into a shaft or the water. */
    private static boolean floorHolds(ServerLevel level, BlockPos pos) {
        BlockPos below = pos.below();
        return level.getBlockState(below).isFaceSturdy(level, below, Direction.UP) && level.getFluidState(below).isEmpty();
    }

    /** An open face to mine it from, and no gravel or sand above to come down on him. */
    private static boolean exposed(ServerLevel level, BlockPos pos) {
        if (level.getBlockState(pos.above()).getBlock() instanceof FallingBlock) return false;
        for (Direction side : Direction.values()) {
            BlockPos next = pos.relative(side);
            if (level.hasChunkAt(next) && CompanionShaftPlan.open(level, next)) return true;
        }
        return false;
    }
}
