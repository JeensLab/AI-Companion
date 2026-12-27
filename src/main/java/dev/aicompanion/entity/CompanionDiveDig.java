package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Digging under water like a player: stone, ore, sand, gravel and clay on the bed of a pool, a river or the sea. A miner asks
 * {@link #reach} each tick for a block under water. One rule picks the place: a spot on the bed the block is in reach from, a
 * way to the water over it, and breath for the way down, the swings and the way up. The breath is settled once, at the surface;
 * then he sinks as with Shift held (the float does not lift him, CompanionSwimming) and swings with the game's slowness under
 * water. What falls is dived for the same way ({@link #fetch}); a drop he cannot get ends the digging under water for the order.
 * CompanionBreath stays the last guard.
 */
public final class CompanionDiveDig {
    /** Ticks a block he has not come to swing at, or a drop he has not got, is given. */
    private static final int PATIENCE = 20 * 30;
    /** Stone and soil are dived for only this close: farther off, stairs or a dry walk as before. */
    static final int NEAR = 8;
    /** Blocks looked at for one choice. */
    private static final int LOOKED = 24;
    /** Ticks the hold lasts after the last ask: a miner's short pause between two blows does not let the water lift him. */
    private static final int HOLD = 5;
    /** Sinking takes about five ticks a block; more for the way over the bed. */
    private static final int TICKS_DOWN_A_BLOCK = 8;
    /** Dives for one block: CompanionBreath taking him up again and again is no progress. */
    private static final int DIVES = 4;

    private final CompanionWork w;
    private boolean enabled = true;
    /** The block dived for, the place on the bed for it, and the block whose dive has its breath settled. */
    private BlockPos block, stand, diving;
    /** The block of the order being swung at: slowed by the water (CompanionBlockBreaking). Mine, stairs and rescue are not. */
    private BlockPos slowed;
    private long since, asked, heldAt = -HOLD - 1, fetchAt;
    private int dives, fetched;
    private UUID fetching;
    private boolean lost;
    private Path path;
    private String refusal = "";

    CompanionDiveDig(CompanionWork w) { this.w = w; }

    public static void setEnabled(CompanionEntity companion, boolean on) { companion.work.dive.enabled = on; }

    private boolean on() { return enabled && !w.owner.ownPlacesOnly(); }

    /** gather_block's clay: wet, it is a source only where no dry room is under it or beside it, and never switched off. */
    boolean allows(ServerLevel level, BlockPos pos) { return !wetClay(level, pos) || on() && !lost && sealed(level, pos); }

    /** Clay under water: dug only when no dry one is to be had. */
    boolean wetClay(ServerLevel level, BlockPos pos) { return level.getBlockState(pos).is(Blocks.CLAY) && CompanionPicking.wet(level, pos); }

    void reset() { block = stand = diving = slowed = null; path = null; fetching = null; lost = false; refusal = ""; heldAt = -HOLD - 1; }

    /** Why the last block under water was left, for the report; empty when none was. */
    String refusal() { return refusal; }

    /** He is sinking to the bed or standing on it: the float does not lift him. */
    boolean held() { return w.owner.level().getGameTime() - heldAt <= HOLD; }

    boolean slows(BlockPos pos) { return on() && pos.equals(slowed); }

    /** A swing of the order's own block from where he is: true when, his eyes under water, it would outlast a breath. */
    boolean outlasts(ServerLevel level, BlockPos pos) {
        slowed = pos.immutable();
        if (!on() || !w.owner.isEyeInFluid(FluidTags.WATER) || ticks(level, pos) * (afloat() ? 5 : 1) <= w.owner.getMaxAirSupply() * 2 / 3) return false;
        refusal = " Под водой это слишком долго копать: воздуха на один вдох не хватит.";
        return true;
    }

    /** Off any floor in the water: the game digs another five times slower. Bobbed a little off one by the float is standing. */
    boolean afloat() { return !w.owner.onGround() && w.owner.level().noCollision(w.owner, w.owner.getBoundingBox().move(0, -.5, 0)); }

    /**
     * A block in open water two deep or more, over it or beside it, with no dry room under it or beside it: nothing to flood,
     * and his eyes under water while he digs it. A deed of his own does not dive; switched off, nothing does.
     */
    boolean under(ServerLevel level, BlockPos pos) { return on() && loaded(level, pos) && deep(level, pos) && sealed(level, pos); }

    /**
     * Only for one who stands in the water; on dry land the miners judge the water as without diving. Breaking it would let water
     * that runs (CompanionLava.floods) from over or beside it into a dry place: left.
     */
    boolean drains(ServerLevel level, BlockPos pos) {
        if (!on() || !w.owner.isInWater() || !loaded(level, pos) || !CompanionLava.floods(level, pos, List.of())) return false;
        return deep(level, pos) ? !sealed(level, pos) : dry(level, pos.below());
    }

    private static boolean loaded(ServerLevel level, BlockPos pos) { return level.hasChunksAt(pos.offset(-1, 0, -1), pos.offset(1, 0, 1)); }

    private static boolean deep(ServerLevel level, BlockPos pos) {
        for (Direction side : Direction.values())
            if (side != Direction.DOWN && water(level, pos.relative(side)) && water(level, pos.relative(side).above())) return true;
        return false;
    }

    private static boolean sealed(ServerLevel level, BlockPos pos) {
        for (Direction side : Direction.values()) if (dry(level, pos.relative(side))) return false;
        return true;
    }

    /** A cell water would run into. */
    private static boolean dry(ServerLevel level, BlockPos pos) { return !water(level, pos) && level.getBlockState(pos).getCollisionShape(level, pos).isEmpty(); }

    private static boolean water(ServerLevel level, BlockPos pos) { return level.getFluidState(pos).is(FluidTags.WATER); }

    /** The first of these, nearest first, that he can dig on one breath; null when none, and why is kept. */
    BlockPos choose(ServerLevel level, List<BlockPos> nearestFirst) {
        if (lost) return null;
        BlockPos refused = null;
        for (BlockPos pos : nearestFirst.subList(0, Math.min(LOOKED, nearestFirst.size()))) {
            if (inHand(level, pos) || !places(level, pos).isEmpty()) return pos;
            refused = pos;
        }
        if (refused != null) refusal = why(level, refused);
        return null;
    }

    /** {@link #choose} among those within {@link #NEAR} of him on the level: the stairs come before a swim to a far one. */
    BlockPos chooseNear(ServerLevel level, List<BlockPos> nearestFirst) {
        if (lost) return null; // the reason already said stands
        List<BlockPos> near = nearestFirst.stream().filter(pos -> Math.hypot(pos.getX() + .5 - w.owner.getX(), pos.getZ() + .5 - w.owner.getZ()) <= NEAR).toList();
        if (near.isEmpty() && !nearestFirst.isEmpty()) refusal = places(level, nearestFirst.getFirst()).isEmpty() ? why(level, nearestFirst.getFirst())
                : " Камень под водой есть, но дальше " + NEAR + " блоков: подведи меня ближе к воде.";
        return choose(level, near);
    }

    /**
     * For a block under water, as CompanionReach.reachBlock for a dry one: 1 — swing now, 0 — on the way (filling his lungs, or
     * after what the last block gave), -1 — not to be had ({@link #refusal} says why).
     */
    int reach(ServerLevel level, BlockPos pos) {
        CompanionEntity c = w.owner;
        long now = level.getGameTime();
        if (lost) return -1;
        // A fight or a breath taken in between (nothing asked): the patience for this block starts over.
        if (now - asked > HOLD) since = now;
        asked = now;
        if (!pos.equals(block)) {
            ItemEntity left = left(level);
            if (left != null && fetch(left)) return 0;
            if (lost) return -1;
            block = pos.immutable(); since = now; path = null; stand = null; diving = null; dives = 0;
        }
        boolean onBed = c.onGround() && c.isEyeInFluid(FluidTags.WATER) && swings(level, c.position(), pos);
        boolean going = pos.equals(diving) && held();
        // The swings begun are finished: CompanionBreath at a third of the air is the guard.
        if (onBed && (w.breaking.swinging() || c.dirtBreaking.swinging())) return swing(now);
        List<BlockPos> places = places(level, pos);
        if (places.isEmpty()) {
            if (!inHand(level, pos)) return give(why(level, pos));
            slowed = block; // no dive to be had, but it is in his reach where he is
            return 1;
        }
        if (onBed && (going || c.getAirSupply() >= need(level, ticks(level, pos), c.blockPosition(), 0))) {
            diving = block;
            c.getNavigation().stop();
            return swing(now);
        }
        if (now - since > PATIENCE) return give(" До блока под водой не добрался.");
        if (onBed) return breathe(now);
        // Out on the bank right beside it, «over it» is not in the water: the way is searched again.
        if (stand == null || !places.contains(stand) || !going && (path == null || w.route.legOver()) && (!c.isInWater() || !over(stand))) {
            // The place and the way to it are one choice: the route goes to the water over any of the places.
            Map<BlockPos, BlockPos> columns = new LinkedHashMap<>();
            for (BlockPos place : places)
                for (BlockPos up = place; water(level, up); up = up.above()) columns.putIfAbsent(up, place);
            stand = columns.get(c.blockPosition());
            path = null;
            if (stand == null) {
                CompanionRoute.Reach found = w.route.cells(columns.keySet(), 0);
                if (found.busy() || CompanionRoute.NOT_SEARCHED.equals(found.reason())) return 0;
                if (!found.found()) return give(" К воде над этим блоком не пройти.");
                path = found.path();
                stand = columns.getOrDefault(path.getTarget(), places.getFirst());
            }
        }
        if (!c.isInWater() || !going && !over(stand)) {
            if (path != null) w.route.walk(path);
            c.workStatus("Плыву к блоку под водой.");
            return 0;
        }
        if (!going) {
            // Settled here, once: the way down, the swings and the way up. Short of it the water lifts him to fill his lungs.
            if (c.getAirSupply() < need(level, ticks(level, pos), stand, Math.max(0, c.getY() - stand.getY()))) return breathe(now);
            if (++dives > DIVES) return give(" Под водой это слишком долго копать: воздуха на один вдох не хватит.");
            diving = block;
        }
        c.workStatus("Ныряю к блоку на дне.");
        sink(Vec3.atBottomCenterOf(stand));
        return 0;
    }

    private int swing(long now) { heldAt = since = now; slowed = block; return 1; }

    private int breathe(long now) {
        w.owner.getNavigation().stop();
        w.owner.workStatus("Набираю воздух перед нырком.");
        since = now;
        return 0;
    }

    private boolean over(BlockPos place) { return Math.hypot(place.getX() + .5 - w.owner.getX(), place.getZ() + .5 - w.owner.getZ()) < 2; }

    private void sink(Vec3 to) {
        heldAt = w.owner.level().getGameTime();
        path = null;
        w.owner.getNavigation().stop();
        w.owner.getMoveControl().setWantedPosition(to.x, to.y, to.z, 1.0);
    }

    /** What the block dived for gave and still lies on the bed. */
    private ItemEntity left(ServerLevel level) {
        if (block == null) return null;
        return level.getEntitiesOfClass(ItemEntity.class, new AABB(block).inflate(2.5), this::onTheBed).stream().findFirst().orElse(null);
    }

    private boolean onTheBed(ItemEntity item) {
        return item.isAlive() && item.isInWater() && block != null && item.getY() < block.getY() + 1.2 && item.blockPosition().distSqr(block) <= 9
                && CompanionLoot.harvestedBy(item, w.owner) && w.owner.canStoreDrops(List.of(item.getItem().copyWithCount(1)));
    }

    /**
     * A drop on the bed, lower than the float lets him be: down to it as to a block (CompanionLoot's chase and {@link #reach} ask
     * each tick). False when it is no such drop, or given up: then nothing more is dug under water.
     */
    boolean fetch(ItemEntity item) {
        CompanionEntity c = w.owner;
        if (!on() || lost || !(c.level() instanceof ServerLevel level) || !onTheBed(item)) return false;
        long now = level.getGameTime();
        if (!item.getUUID().equals(fetching)) { fetching = item.getUUID(); fetched = 0; fetchAt = now; }
        // Only the ticks he is after it count: a fight in between is no patience spent.
        if (now - fetchAt <= HOLD) fetched += (int) (now - fetchAt);
        fetchAt = now;
        if (fetched > PATIENCE) {
            lost = true;
            refusal = " Выпавшее со дна не достал: дальше под водой не копаю.";
            // The ore is not his while it lies there.
            if (w.job == CompanionWork.Job.ORE && w.oreMined > 0) w.oreMined--;
            return false;
        }
        w.route.stop();
        c.workStatus("Ныряю за выпавшим.");
        double down = Math.max(0, c.getY() - item.getY());
        if (!held() && c.getAirSupply() < c.getMaxAirSupply() / 2 + (int) (down * TICKS_DOWN_A_BLOCK)) c.getNavigation().stop();
        // Over the middle of its cell: off it, the rim of a one-block hole holds him up.
        else sink(Vec3.atBottomCenterOf(item.blockPosition()));
        return true;
    }

    /** The air a dive needs: down to the place, the block, and what CompanionBreath keeps or the way up takes. */
    private int need(ServerLevel level, int swing, BlockPos place, double down) {
        return (int) (down * TICKS_DOWN_A_BLOCK) + swing + 10
                + Math.max(w.owner.getMaxAirSupply() / 3, wayUp(level, place) * CompanionSwimming.TICKS_UP_A_BLOCK);
    }

    private int give(String why) { refusal = why; block = null; return -1; }

    /** Why there is no place for this block. */
    private String why(ServerLevel level, BlockPos pos) {
        if (!beds(level, pos).isEmpty()) return " Под водой это слишком долго копать: воздуха на один вдох не хватит.";
        BlockPos.MutableBlockPos up = pos.above().mutable();
        int depth = 0;
        while (water(level, up) && depth <= CompanionPicking.DEEP) { up.move(Direction.UP); depth++; }
        if (depth > CompanionPicking.DEEP) return " Под водой слишком глубоко: на дно и обратно воздуха не хватит.";
        return !level.getBlockState(up).isAir() ? " Под водой там сверху свод, назад не всплыть: не ныряю."
                : " Под водой к этому блоку не встать.";
    }

    /** The places on the bed the block is dug from on one breath. */
    private List<BlockPos> places(ServerLevel level, BlockPos pos) {
        List<BlockPos> beds = beds(level, pos);
        if (beds.isEmpty()) return beds;
        int swing = ticks(level, pos);
        beds.removeIf(bed -> need(level, swing, bed, wayUp(level, bed)) > w.owner.getMaxAirSupply());
        return beds;
    }

    /** In the water with the block in reach and sight and its drop to be had from here: the swing of a miner afloat. */
    private boolean inHand(ServerLevel level, BlockPos pos) {
        CompanionEntity c = w.owner;
        return c.isInWater() && c.distanceToSqr(pos.getCenter()) <= 3.8 * 3.8 && CompanionMiningNavigation.visible(c, c.getEyePosition(), pos)
                && CompanionMiningNavigation.dropCollectable(level, pos, c.blockPosition());
    }

    /** The ticks the block takes standing under water with the best tool he carries. */
    private int ticks(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        ItemStack tool = CompanionTools.bestToolForBlock(w.owner, state);
        float speed = Math.max(1, CompanionTools.breakSpeed(w.owner, tool, state, pos)) * (float) w.owner.getAttributeValue(Attributes.SUBMERGED_MINING_SPEED);
        float divisor = !state.requiresCorrectToolForDrops() || tool.isCorrectToolForDrops(state) ? 30 : 100;
        return (int) Math.ceil(state.getDestroySpeed(level, pos) * divisor / speed);
    }

    /** Where he can stand for the block: eyes under water, open water up to the air, the block in reach and sight. */
    private List<BlockPos> beds(ServerLevel level, BlockPos pos) {
        List<BlockPos> beds = new ArrayList<>();
        for (BlockPos feet : BlockPos.betweenClosed(pos.offset(-3, -2, -3), pos.offset(3, 2, 3)))
            if (bed(level, feet) && swings(level, Vec3.atBottomCenterOf(feet), pos) && wayUp(level, feet) <= CompanionPicking.DEEP) beds.add(feet.immutable());
        return beds;
    }

    /** Water to his feet and head, a sturdy floor that does not burn, no bubbles there and none beside. */
    private boolean bed(ServerLevel level, BlockPos feet) {
        if (!level.hasChunkAt(feet) || !w.owner.leashAllows(feet)) return false;
        for (BlockPos cell : new BlockPos[]{feet, feet.above()}) {
            BlockState state = level.getBlockState(cell);
            if (!water(level, cell) || state.is(Blocks.BUBBLE_COLUMN) || !state.getCollisionShape(level, cell).isEmpty()) return false;
        }
        BlockPos floor = feet.below();
        BlockState under = level.getBlockState(floor);
        for (Direction side : Direction.Plane.HORIZONTAL)
            if (level.getBlockState(feet.relative(side)).is(Blocks.BUBBLE_COLUMN) || level.getBlockState(floor.relative(side)).is(Blocks.MAGMA_BLOCK)) return false;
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
