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
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The ore of the mine expedition: finds diamond (and coal while the torch stock is short) with an open face, walks to it when the mode
 * asks for that, and mines it with the best pickaxe he has. Ore that cannot be taken in time is skipped, not retried.
 */
final class CompanionExpeditionOre {
    /**
     * NEAR: what the hands reach from the feet while digging. WALK: up to twelve blocks off, walking there. SIGHT: what he sees from here, walking there.
     * TUNNEL: NEAR, and when that takes nothing, a diamond open on a cell of his tunnel that the lane he walks does not reach, stepping to it.
     */
    enum Mode { NEAR, WALK, SIGHT, TUNNEL }

    /** NONE: no ore to take; WORKING: busy with one; DONE: one taken this tick; FULL: a diamond, and the bag has no room for it. */
    enum Result { NONE, WORKING, DONE, FULL }

    private static final int SCAN_RADIUS = 4, TUNNEL_BESIDE = 2, WALK_RADIUS = 12, SIGHT_RADIUS = 16, ORE_PATIENCE = 600, SETTLE_IN = 40;

    /**
     * The item of a long goal's dig step, followed by how many iron ingots and raw iron the stages ahead are made of: {@code IRON} takes the iron
     * he sees on the way for diamonds, {@code IRON_ONLY} is a trip that ends with that much of it.
     */
    static final String IRON = "iron:", IRON_ONLY = "iron_only:";

    static boolean ironShort(CompanionWork w) {
        String item = w.requestedItem;
        return (item.startsWith(IRON) || item.startsWith(IRON_ONLY))
                && w.items.countCarried(Items.IRON_INGOT) + w.items.countCarried(Items.RAW_IRON) < Integer.parseInt(item.substring(item.indexOf(':') + 1));
    }

    /** The step has what it went for. */
    static boolean enough(CompanionWork w, int diamondsGained) {
        if (CompanionLavaTrip.trip(w)) return !w.obsidian.seen.ear.on() || w.obsidian.seen.ear.found();
        return w.requestedItem.startsWith(IRON_ONLY) ? !ironShort(w) : diamondsGained >= w.requestedCount;
    }

    private final CompanionWork w;
    private final CompanionEntity owner;
    private final CompanionExpeditionDig dig;
    private final Set<BlockPos> skipped = new HashSet<>();
    /** Ore beside the tunnel with no cell to stand at yet: looked at again once the tunnel or the stairs have gone on. */
    private final Set<BlockPos> notYet = new HashSet<>();
    private final CompanionExpeditionVein vein;
    private BlockPos target;
    private boolean beside;
    /** The target is of the vein ({@code rock}: on a face of it, not ore), worked from {@code spot}; {@code there}: ticks he has stood on it. */
    private boolean ofVein, rock;
    private BlockPos spot;
    private int there;
    private int openedAt;
    /** The target is walked to before it is mined. */
    private boolean walking;
    private Predicate<BlockPos> allowed = pos -> true;
    private int ticks;
    /** Ore is worth looking for: set after every advance, cleared when a look finds none. */
    boolean scan;
    /** A diamond with an open face was seen that no pickaxe he has can take. */
    boolean missedDiamond;
    /** The ore of the last DONE was a diamond, not coal taken for torches. */
    boolean tookDiamond;

    CompanionExpeditionOre(CompanionWork w, CompanionExpeditionDig dig) {
        this.w = w;
        this.owner = w.owner;
        this.dig = dig;
        this.vein = new CompanionExpeditionVein(w, dig);
    }

    boolean pending() { return scan || target != null || vein.pending(); }

    boolean busy() { return target != null; }

    void limit(Predicate<BlockPos> allowed) { this.allowed = allowed; }

    void reset() {
        skipped.clear();
        notYet.clear();
        target = null;
        walking = ofVein = rock = false;
        allowed = pos -> true;
        ticks = 0;
        scan = missedDiamond = false;
    }

    /** One tick of mining the ore in sight. */
    Result step(ServerLevel level, Mode mode) {
        if (target == null) {
            // The tunnel or the stairs have gone on: what had no cell to stand at may have one now.
            if (w.mine.openedTotal() != openedAt) {
                openedAt = w.mine.openedTotal();
                skipped.removeAll(notYet);
                notYet.clear();
            }
            Mode looking = mode == Mode.TUNNEL ? Mode.NEAR : mode;
            target = find(level, looking);
            walking = looking != Mode.NEAR;
            beside = ofVein = rock = false;
            spot = null;
            there = 0;
            // Faces left by an earlier trip are nothing to a trip after something else, or with the diamond mine switched off.
            if (!dig.diamondTrip() || !owner.diamondMine()) vein.clear();
            else if (target == null && looking == Mode.NEAR) {
                // The rock first: a diamond deep in a hole is reached once the cells before it are open.
                BlockPos face = vein.face(level);
                // The rock under a diamond waits for the diamonds in sight too.
                BlockPos diamond = face != null && !vein.under(face) ? null
                        : vein.shown(level).stream().filter(pos -> fit(level, pos) && vein.reachable(level, pos) && !skipped.contains(pos)).findFirst().orElse(null);
                // The rock over a hole just made a face goes before the rock under a diamond.
                if (diamond == null && (face == null || vein.under(face))) face = vein.face(level);
                target = diamond != null ? diamond : face;
                rock = diamond == null && face != null;
                ofVein = target != null;
            }
            if (target == null && mode == Mode.TUNNEL) {
                target = findBesideTunnel(level);
                walking = beside = target != null;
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
            if (reach < 0) {
                // Refused at once, before any walk. A walk that failed took its seconds: it is not repeated at every step of the tunnel.
                if (beside && ticks < 20) notYet.add(target);
                skip();
            }
            if (reach != 1) return Result.WORKING;
        }
        if (ofVein && !vein.inSight(level, target, !rock)) {
            if (spot == null) spot = vein.spot(level, target, !rock, null);
            if (spot == null) skip();
            else if (dig.reach(spot)) {
                // The view through a hole is narrow: on to the middle of the cell, and no longer than a walk's settling.
                Vec3 middle = Vec3.atBottomCenterOf(spot);
                owner.getMoveControl().setWantedPosition(middle.x, middle.y, middle.z, 1);
                if (++there > SETTLE_IN) skip();
            } else if (dig.walkStuck()) skip();
            return Result.WORKING;
        }
        if (rock) return openFace(level);
        // A walk may have brought him over it.
        if (ofVein && CompanionExpeditionVein.underFeet(owner.blockPosition(), target) && !floorHolds(level, target)) { skip(); return Result.WORKING; }
        boolean diamond = level.getBlockState(target).is(BlockTags.DIAMOND_ORES);
        // The plain pickaxe broke on the way here: the ore stays, and is reported as seen.
        if (diamond && !dig.takes(level.getBlockState(target))) { missedDiamond = true; skip(); return Result.WORKING; }
        CompanionExpeditionDig.Status dug = dig.dig(level, target, true);
        switch (dug) {
            case WORKING -> { }
            case DONE -> {
                dig.flush();
                if (diamond && dig.diamondTrip()) vein.mined(target);
                target = null;
                walking = ofVein = false;
                tookDiamond = diamond;
                return Result.DONE;
            }
            case FULL -> {
                // Room is made for what the trip went for: the diamond, or the iron of a trip after iron alone.
                if (level.getBlockState(target).is(BlockTags.DIAMOND_ORES) || w.requestedItem.startsWith(IRON_ONLY) && ironShort(w) && level.getBlockState(target).is(BlockTags.IRON_ORES))
                    return dig.makeRoom(level) ? Result.WORKING : Result.FULL;
                skip();
            }
            case NO_TOOL, NO_HAND, STUCK -> skip();
        }
        return Result.WORKING;
    }

    /** One tick of the rock on a face of the vein; with no pickaxe to spare for it the vein is left. */
    private Result openFace(ServerLevel level) {
        if (CompanionExpeditionVein.underFeet(owner.blockPosition(), target)) { skip(); return Result.WORKING; }
        switch (dig.dig(level, target, true)) {
            case WORKING -> { }
            case DONE -> {
                vein.opened(target);
                // What of the vein could not be taken is tried again through the new hole.
                vein.shown(level).forEach(skipped::remove);
                target = null;
                ofVein = rock = false;
                scan = true;
            }
            case NO_TOOL -> { vein.clear(); skip(); }
            case FULL, NO_HAND, STUCK -> skip();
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
            if (!level.hasChunkAt(pos) || !level.getBlockState(pos).is(BlockTags.DIAMOND_ORES)) continue;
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
        if (!dig.takes(level.getBlockState(pos))) return "no tool";
        if (w.mine.carriesStand(pos)) return "under a step";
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
        if (rock) vein.drop(target);
        skipped.add(target);
        target = null;
        walking = ofVein = rock = false;
        dig.forget();
    }

    /** Cells the looks for ore went through so far: counted for their GameTest, read by nothing else. */
    static int looked;

    BlockPos find(ServerLevel level, Mode mode) {
        BlockPos feet = owner.blockPosition();
        int radius = mode == Mode.NEAR ? SCAN_RADIUS : mode == Mode.WALK ? WALK_RADIUS : SIGHT_RADIUS;
        // Coal in the walls of the way down keeps the torch stock up without a climb: taken whenever the stock is short, in any mode (descent of seed 20261031: down with thirty-two torches, up for light at y -30, the coal on the way passed by).
        boolean coal = w.items.countCarried(Items.TORCH) < CompanionExpeditionSupply.TORCHES_STOCK, iron = ironShort(w);
        Vec3 eye = owner.getEyePosition();
        List<BlockPos> candidates = new ArrayList<>();
        List<BlockPos> missed = new ArrayList<>();
        Predicate<BlockState> wanted = state -> state.is(BlockTags.DIAMOND_ORES) || coal && state.is(BlockTags.COAL_ORES) || iron && state.is(BlockTags.IRON_ORES);
        for (BlockPos pos : mode == Mode.NEAR ? cube(feet, radius) : about(level, feet, radius, wanted)) {
            looked++;
            if (!level.hasChunkAt(pos) || skipped.contains(pos)) continue;
            BlockState state = level.getBlockState(pos);
            if (!wanted.test(state)) continue;
            // Ore under a step of his own stairs stays, the diamond too: the look from afar would else take the stair from under itself.
            if (w.mine.carriesStand(pos)) continue;
            if (!exposed(level, pos) || CompanionOre.liquidNear(level, pos) || !allowed.test(pos)) continue;
            if (!dig.takes(state)) { if (state.is(BlockTags.DIAMOND_ORES)) missed.add(pos.immutable()); continue; }
            candidates.add(pos.immutable());
        }
        // A diamond he has no pickaxe for is reported only when he has seen it.
        if (!missed.isEmpty() && !missedDiamond) missedDiamond = new CompanionOre.Look(level, eye).nearest(missed) != null;
        // The nearest first: in his hands, or in one look of his eyes.
        if (mode != Mode.NEAR) return new CompanionOre.Look(level, eye).nearest(candidates);
        candidates.sort(Comparator.comparingDouble(pos -> eye.distanceToSqr(pos.getCenter())));
        for (BlockPos pos : candidates) if (withinHands(level, eye, feet, pos, eye.distanceToSqr(pos.getCenter()))) return pos;
        return null;
    }

    private static Iterable<BlockPos> cube(BlockPos feet, int radius) { return BlockPos.betweenClosed(feet.offset(-radius, -radius, -radius), feet.offset(radius, radius, radius)); }

    /**
     * The ore of {@link #cube} in the same order (so of two equally near the same one is taken), read only from the sections that
     * hold any: the wide looks are up to thirty-six thousand cells, four times a second about a cave.
     */
    private static List<BlockPos> about(ServerLevel level, BlockPos feet, int radius, Predicate<BlockState> ore) {
        int corner = (int) Math.ceil(radius * Math.sqrt(2));
        List<BlockPos> found = new ArrayList<>();
        for (CompanionSectionScan.Section section : CompanionSectionScan.sections(level, feet, corner, radius, ore))
            for (BlockPos pos : CompanionSectionScan.cells(level, section, feet, corner, radius, ore))
                if (Math.abs(pos.getX() - feet.getX()) <= radius && Math.abs(pos.getZ() - feet.getZ()) <= radius) found.add(pos);
        found.sort(Comparator.comparingInt((BlockPos pos) -> pos.getZ()).thenComparingInt(pos -> pos.getY()).thenComparingInt(pos -> pos.getX()));
        return found;
    }

    /**
     * A diamond (or iron he is short of) the lane he walks does not reach (its drop rests two columns off, or the ceiling hides it) but that lies open on a cell
     * of his own tunnel beside him: not through the rock (a line of sight to its open face, like any ore he picks out), and not into a cave
     * that is shut.
     */
    BlockPos findBesideTunnel(ServerLevel level) {
        BlockPos feet = owner.blockPosition();
        Vec3 eye = owner.getEyePosition();
        List<BlockPos> candidates = new ArrayList<>();
        boolean iron = ironShort(w);
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-SCAN_RADIUS, -SCAN_RADIUS, -SCAN_RADIUS), feet.offset(SCAN_RADIUS, SCAN_RADIUS, SCAN_RADIUS))) {
            if (!level.hasChunkAt(pos) || skipped.contains(pos)) continue;
            BlockState state = level.getBlockState(pos);
            if (!state.is(BlockTags.DIAMOND_ORES) && !(iron && state.is(BlockTags.IRON_ORES))) continue;
            if (!exposed(level, pos) || CompanionOre.liquidNear(level, pos) || !allowed.test(pos) || w.mine.carriesStand(pos)) continue;
            if (dig.takes(state) && opensOnTunnel(level, feet, pos)) candidates.add(pos.immutable());
        }
        // The rays of the look go to the nearest first, like every other look for ore.
        return new CompanionOre.Look(level, eye).nearest(candidates);
    }

    /** Ore of the vein that may be taken, by the same rules as ore seen. */
    private boolean takable(ServerLevel level, BlockPos pos) { return !skipped.contains(pos) && fit(level, pos); }

    /** As {@link #takable}, one skipped before too: no cell to take it from then says nothing of the rock that may be opened for it now. */
    private boolean fit(ServerLevel level, BlockPos pos) {
        return !w.mine.carriesStand(pos) && exposed(level, pos) && !CompanionOre.liquidNear(level, pos) && allowed.test(pos)
                && dig.takes(level.getBlockState(pos));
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
