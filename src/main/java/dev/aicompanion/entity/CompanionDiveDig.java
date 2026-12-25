package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Digging under water like a player: stone, ore, sand, gravel and clay on the bed of a pool, a river or the sea. A miner asks
 * {@link #reach} each tick for a block under water: he swims over a place on the bed beside it, sinks to it as with Shift held
 * (the float does not lift him meanwhile, CompanionSwimming), stands there and swings with the game's own slowness under water.
 * A block is begun only with the breath for the whole of it; short of that the water lifts him, he breathes and goes down again.
 * CompanionBreath stays the last guard. A place under a roof, or deeper than a breath takes him, is refused in words.
 */
public final class CompanionDiveDig {
    /** Ticks a block he has not come to swing at is given. */
    private static final int PATIENCE = 20 * 30;
    /** Blocks looked at for one choice. */
    private static final int LOOKED = 24;
    /** Ticks the hold lasts after the last ask: a miner's short pause between two blows does not let the water lift him. */
    private static final int HOLD = 5;

    private final CompanionWork w;
    private boolean enabled = true;
    private BlockPos block;
    private long since, heldAt = -HOLD - 1;
    private Path path;
    private String refusal = "";

    CompanionDiveDig(CompanionWork w) { this.w = w; }

    public static void setEnabled(CompanionEntity companion, boolean on) { companion.work.dive.enabled = on; }

    /** gather_block's clay: wet, it is a source only for him who dives (switched off, or on a deed of his own, he does not). */
    boolean allows(ServerLevel level, BlockPos pos) { return enabled && !w.owner.ownPlacesOnly() || !wetClay(level, pos); }

    /** Clay under water: dug only when no dry one is to be had. */
    boolean wetClay(ServerLevel level, BlockPos pos) { return level.getBlockState(pos).is(Blocks.CLAY) && CompanionPicking.wet(level, pos); }

    void reset() { block = null; path = null; refusal = ""; heldAt = -HOLD - 1; }

    /** Why the last block under water was left, for the report; empty when none was. */
    String refusal() { return refusal; }

    /** He is sinking to the bed or standing on it: the float does not lift him. */
    boolean held() { return w.owner.level().getGameTime() - heldAt <= HOLD; }

    /**
     * A block in open water two deep or more, over it or beside it, with no side of it open to dry air: nothing to flood, and his
     * eyes under water while he digs it. A deed of his own does not dive; switched off, nothing does.
     */
    boolean under(ServerLevel level, BlockPos pos) {
        if (!enabled || w.owner.ownPlacesOnly()) return false;
        boolean deep = false;
        BlockPos.MutableBlockPos near = new BlockPos.MutableBlockPos();
        for (Direction side : Direction.values())
            deep |= side != Direction.DOWN && water(level, near.setWithOffset(pos, side)) && water(level, near.move(Direction.UP));
        if (!deep) return false;
        for (Direction side : Direction.values()) {
            if (side == Direction.DOWN) continue;
            near.setWithOffset(pos, side);
            if (!water(level, near) && level.getBlockState(near).getCollisionShape(level, near).isEmpty()) return false;
        }
        return true;
    }

    private static boolean water(ServerLevel level, BlockPos pos) { return level.getFluidState(pos).is(FluidTags.WATER); }

    /** The first of these, nearest first, that he can dig on one breath; null when none, and why is kept. */
    BlockPos choose(ServerLevel level, List<BlockPos> nearestFirst) {
        for (BlockPos pos : nearestFirst.subList(0, Math.min(LOOKED, nearestFirst.size()))) {
            List<BlockPos> beds = beds(level, pos);
            String why = why(level, pos, beds);
            if (why == null) return pos;
            refusal = why;
        }
        return null;
    }

    /**
     * For a block under water, as CompanionReach.reachBlock for a dry one: 1 — swing now, 0 — on the way (or filling his lungs),
     * -1 — not to be had ({@link #refusal} says why).
     */
    int reach(ServerLevel level, BlockPos pos) {
        CompanionEntity c = w.owner;
        long now = level.getGameTime();
        if (!pos.equals(block)) { block = pos.immutable(); since = now; path = null; }
        boolean onBed = c.onGround() && c.isEyeInFluid(FluidTags.WATER) && swings(level, c.position(), pos);
        // The swings begun are finished: CompanionBreath at a third of the air is the guard.
        if (onBed && (w.breaking.swinging() || c.dirtBreaking.swinging())) { heldAt = since = now; return 1; }
        List<BlockPos> beds = beds(level, pos);
        String why = why(level, pos, beds);
        if (why != null) return give(why);
        int need = c.getMaxAirSupply() / 3 + ticks(level, pos) + 10;
        if (onBed && c.getAirSupply() > need) { c.getNavigation().stop(); heldAt = since = now; return 1; }
        BlockPos bed = null;
        double nearest = Double.MAX_VALUE;
        for (BlockPos cell : beds) {
            double distance = c.position().distanceToSqr(Vec3.atBottomCenterOf(cell));
            if (distance < nearest) { nearest = distance; bed = cell; }
        }
        // Short of breath for the whole block (the way down is breath too): not held, the water lifts him to fill his lungs.
        if (c.getAirSupply() <= need + (onBed ? 0 : wayUp(level, bed) * CompanionSwimming.TICKS_UP_A_BLOCK)) {
            c.workStatus("Набираю воздух перед нырком.");
            since = now;
            return 0;
        }
        if (now - since > PATIENCE) return give(" До блока под водой не добрался.");
        c.workStatus("Ныряю к блоку на дне.");
        if (c.isInWater() && Math.hypot(bed.getX() + .5 - c.getX(), bed.getZ() + .5 - c.getZ()) < 2) {
            heldAt = now;
            path = null;
            c.getNavigation().stop();
            c.getMoveControl().setWantedPosition(bed.getX() + .5, bed.getY(), bed.getZ() + .5, 1.0);
            return 0;
        }
        // On the surface over a bed first, by the route: the dive is straight down from there.
        if (path != null && !w.route.legOver()) return 0;
        Set<BlockPos> columns = new HashSet<>();
        for (BlockPos cell : beds)
            for (BlockPos up = cell; water(level, up); up = up.above()) columns.add(up);
        CompanionRoute.Reach found = w.route.cells(columns, 0);
        if (found.busy() || CompanionRoute.NOT_SEARCHED.equals(found.reason())) return 0;
        if (!found.found()) return give(" К воде над этим блоком не пройти.");
        path = found.path();
        w.route.walk(path);
        return 0;
    }

    private int give(String why) { refusal = why; block = null; return -1; }

    /** Null when the block can be dug from one of these places on one breath, else why not. */
    private String why(ServerLevel level, BlockPos pos, List<BlockPos> beds) {
        if (beds.isEmpty()) {
            BlockPos.MutableBlockPos up = pos.above().mutable();
            int depth = 0;
            while (water(level, up) && depth <= CompanionPicking.DEEP) { up.move(Direction.UP); depth++; }
            if (depth > CompanionPicking.DEEP) return " Под водой слишком глубоко: на дно и обратно воздуха не хватит.";
            return !level.getBlockState(up).isAir() ? " Под водой там сверху свод, назад не всплыть: не ныряю."
                    : " Под водой к этому блоку не встать.";
        }
        int depth = beds.stream().mapToInt(bed -> wayUp(level, bed)).min().getAsInt();
        return w.owner.getMaxAirSupply() / 3 + ticks(level, pos) + 10 + depth * CompanionSwimming.TICKS_UP_A_BLOCK < w.owner.getMaxAirSupply() ? null
                : " Под водой это слишком долго копать, на одном вдохе не успею.";
    }

    /** The ticks the block takes standing on the bed with the best tool he carries. */
    private int ticks(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        ItemStack tool = CompanionTools.bestToolForBlock(w.owner, state);
        float speed = Math.max(1, CompanionTools.breakSpeed(w.owner, tool, state, pos)) * (float) w.owner.getAttributeValue(Attributes.SUBMERGED_MINING_SPEED);
        float divisor = !state.requiresCorrectToolForDrops() || tool.isCorrectToolForDrops(state) ? 30 : 100;
        return (int) Math.ceil(state.getDestroySpeed(level, pos) * divisor / speed);
    }

    /** The places on the bed the block is dug from: eyes under water, open water up to the air, the block in reach and sight. */
    private List<BlockPos> beds(ServerLevel level, BlockPos pos) {
        List<BlockPos> beds = new ArrayList<>();
        for (BlockPos feet : BlockPos.betweenClosed(pos.offset(-3, -2, -3), pos.offset(3, 2, 3)))
            if (bed(level, feet) && swings(level, Vec3.atBottomCenterOf(feet), pos) && wayUp(level, feet) <= CompanionPicking.DEEP) beds.add(feet.immutable());
        return beds;
    }

    /** Water to his feet and head, a sturdy floor that does not burn, no bubbles. */
    private boolean bed(ServerLevel level, BlockPos feet) {
        if (!level.hasChunkAt(feet) || !w.owner.leashAllows(feet)) return false;
        for (BlockPos cell : new BlockPos[]{feet, feet.above()}) {
            BlockState state = level.getBlockState(cell);
            if (!water(level, cell) || state.is(Blocks.BUBBLE_COLUMN) || !state.getCollisionShape(level, cell).isEmpty()) return false;
        }
        BlockPos floor = feet.below();
        BlockState under = level.getBlockState(floor);
        return under.isFaceSturdy(level, floor, Direction.UP) && !under.is(Blocks.MAGMA_BLOCK);
    }

    /** Within the swing's reach from feet here, in sight, and not standing on the block itself. */
    private boolean swings(ServerLevel level, Vec3 feet, BlockPos pos) {
        Vec3 eye = feet.add(0, w.owner.getEyeHeight(), 0);
        return CompanionMiningNavigation.swingReach(eye, feet, pos)
                && !new AABB(feet.x - .3, feet.y, feet.z - .3, feet.x + .3, feet.y + w.owner.getBbHeight(), feet.z + .3)
                        .intersects(new AABB(pos.above()).inflate(0, .1, 0))
                && CompanionMiningNavigation.visible(w.owner, eye, pos);
    }

    /** Blocks of water from his head up to the air, standing with his feet here; more than any breath under a roof. */
    private static int wayUp(ServerLevel level, BlockPos feet) {
        BlockPos.MutableBlockPos up = feet.above().mutable();
        for (int blocks = 0; blocks <= CompanionPicking.DEEP; blocks++, up.move(Direction.UP)) {
            if (water(level, up) && level.getBlockState(up).getCollisionShape(level, up).isEmpty()) continue;
            return level.getBlockState(up).isAir() ? blocks : CompanionSwimming.NO_WAY_UP;
        }
        return CompanionSwimming.NO_WAY_UP;
    }
}
