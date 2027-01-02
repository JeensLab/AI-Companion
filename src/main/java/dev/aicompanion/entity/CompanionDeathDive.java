package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffectUtil;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A stack of his lying under water (CompanionDeathTrip), fetched like a player does it: from the air nearest to it he dives, takes
 * it and swims back the same way, and only as far as one breath takes him there and back with a third to spare, so that
 * CompanionBreath never has to save him. No walking route goes down into water, and one that swims under a roof counts no air
 * (ticket 458: items floating under the stone roof of a flooded cave, three steps from the hole he breathed through).
 */
final class CompanionDeathDive {
    /** Why a stack is left: the ledger's reasons. Too far for a breath; dived for in vain; he is too hurt to dive. */
    static final String UNDER_WATER = "под водой", DIVED = "нырял зря", HURT = "ранен для нырка";
    /** The look for the way from a stack to air, as CompanionBreath's own. */
    private static final int RADIUS = 12, DOWN = 10, UP = 10, VISITED = 3000;
    /** Ticks at the stack before the pickup takes it. */
    private static final int GRAB_TICKS = 20;
    /** No cell farther along the way for this long: turn back, or leave it to CompanionBreath. */
    private static final int STALL = 40;
    /** Dives at one stack that came back without it before it is left. */
    private static final int TRIES = 3;
    /** Airs tried for one stack when no way leads to the nearest one, and the most cells of one pocket of air. */
    private static final int AIRS = 3, POCKET = 256;
    /** A stack no breath reaches is not looked for again this long, unless the player asks: his hole may be broken by then. */
    private static final int REFUSED_TICKS = 20 * 60;
    /** Between the looks of two stacks: one search a while, never one a tick down the whole list. */
    private static final int LOOK_EVERY = 5;

    /** What to do about a stack: swimming (or waiting for air or for the next look), walk to these cells first, or leave it for this reason. */
    record Plan(Set<BlockPos> walkTo, String leave) {
        private static final Plan BUSY = new Plan(null, null);
        boolean busy() { return walkTo == null && leave == null; }
    }

    private final CompanionEntity c;
    private final Map<UUID, Integer> tries = new HashMap<>();
    /** From the air to the stack, and back by the same cells; empty while he is not diving. */
    private List<BlockPos> way = List.of();
    private UUID stack;
    private boolean back;
    private int reached, progressAt, grabbing;
    private float health;
    private int lastTick;
    /** The way found to air from a stack, kept a second while it lies in the same cell: asked every tick while he waits or walks there. */
    private List<BlockPos> found = List.of();
    private BlockPos lies;
    private UUID looked;
    private int lookAt, nextLook, heldAt;
    /** Cells of stacks no breath reaches, and till when (the game clock) that is taken as known. */
    private final Map<BlockPos, Long> refused = new HashMap<>();
    /** Airs no way leads to, and the ones he is being sent to now. */
    private final Set<BlockPos> noWayAir = new HashSet<>(), heading = new HashSet<>();
    private final Map<UUID, Integer> otherAirs = new HashMap<>();
    /** The stack {@link #plan} was last asked about. */
    private UUID asked;
    /** Places waiting for his health, and what was already said of a place, so it is not said again. */
    private final Set<UUID> hurt = new HashSet<>();
    private final Set<String> said = new HashSet<>();

    CompanionDeathDive(CompanionEntity c) { this.c = c; }

    /** Between the air and the stack; not while another goal has him (CompanionBreath above all). */
    boolean diving() { return !way.isEmpty() && c.tickCount - lastTick <= 1; }

    /** The float must let him sink, as on the way to air. */
    boolean sinks() {
        int at = way.indexOf(c.blockPosition());
        if (at < 0) return false;
        int next = at + (back ? -1 : 1);
        if (next < 0 || next >= way.size()) return false;
        int y = way.get(next).getY();
        return y < c.getBlockY() || y == c.getBlockY() && c.getY() > y + .1;
    }

    void reset() { way = List.of(); stack = null; }

    void forget() { reset(); tries.clear(); noWayAir.clear(); heading.clear(); otherAirs.clear(); looked = null; }

    /** The player asks for his things: every stack is looked at again, and he may say again why one stays. */
    void askedAgain() { refused.clear(); hurt.clear(); said.clear(); }

    /** His legs and eyes are the dive's: diving, or holding in the air for his breath. */
    boolean holds() { return diving() || c.tickCount - heldAt <= 1; }

    /** The place keeps his things till he is over half his health again. */
    boolean waitsForHealth(UUID place) {
        if (c.getHealth() > c.getMaxHealth() / 2) hurt.remove(place);
        return hurt.contains(place);
    }

    /** No way to the air he was sent to: true while another air may be tried for the stack. The whole pocket of that air is out. */
    boolean otherAir() {
        if (heading.isEmpty() || otherAirs.getOrDefault(asked, 0) >= AIRS || !(c.level() instanceof ServerLevel level)) return false;
        otherAirs.merge(asked, 1, Integer::sum);
        var look = new CompanionAirSearch(level);
        var queue = new ArrayDeque<>(heading);
        noWayAir.addAll(heading);
        // The water breathed over beside it is the same pocket; dry floor is not followed, it may lead anywhere.
        for (int seen = 0; !queue.isEmpty() && seen < POCKET; ) {
            BlockPos cell = queue.poll();
            for (Direction side : Direction.values()) {
                BlockPos next = cell.relative(side);
                if (!level.getFluidState(next).is(FluidTags.WATER) || !look.breathing(next) || !noWayAir.add(next)) continue;
                queue.add(next);
                seen++;
            }
        }
        heading.clear();
        looked = null;
        return true;
    }

    /** Whether this reason is the water's. */
    static boolean wet(String reason) { return UNDER_WATER.equals(reason) || DIVED.equals(reason) || HURT.equals(reason); }

    /** What he says of the stacks the water keeps, once for a place and reason; null when said already. */
    String line(UUID place, String why, BlockPos where, boolean took) {
        if (HURT.equals(why)) hurt.add(place);
        if (!said.add(place + why)) return null;
        String first = took ? "Забрал часть вещей. " : "";
        String at = where.toShortString();
        return first + switch (why) {
            case HURT -> "Я ранен, за вещами под водой на " + at + " пока не нырну: поправлюсь и заберу.";
            case DIVED -> "Нырял за вещами на " + at + " и возвращался пустым: не даются.";
            default -> (took ? "Остальное" : "Мои вещи") + " под водой на " + at + ": на одном вдохе туда и обратно не донырну. Будет воздух рядом — достану.";
        };
    }

    /**
     * Null when the stack is no dive and the ordinary walk takes it. Else: at the air beside it with full lungs he goes down, from
     * elsewhere he is sent to that air first, and a stack he cannot dive for is left with the reason.
     */
    Plan plan(ServerLevel level, ItemEntity item, Set<BlockPos> cells) {
        heading.clear();
        asked = item.getUUID();
        if (!level.getFluidState(item.blockPosition()).is(FluidTags.WATER)) return null;
        var look = new CompanionAirSearch(level);
        // A cell with his head out takes it: a walk, unless no way led there.
        var dry = cells.stream().filter(p -> look.breathing(p) && !noWayAir.contains(p)).toList();
        if (!dry.isEmpty()) { heading.addAll(dry); return null; }
        if (tries.getOrDefault(item.getUUID(), 0) >= TRIES) return new Plan(null, DIVED);
        long now = level.getGameTime();
        if (refused.getOrDefault(item.blockPosition(), 0L) > now) return new Plan(null, UNDER_WATER);
        if (!item.getUUID().equals(looked) || !item.blockPosition().equals(lies) || c.tickCount >= lookAt) {
            if (c.tickCount < nextLook) return hold(null);
            nextLook = c.tickCount + LOOK_EVERY;
            looked = item.getUUID();
            lies = item.blockPosition();
            lookAt = c.tickCount + 20;
            List<BlockPos> starts = cells.stream().filter(look::fits).toList();
            found = look.way(starts, RADIUS, DOWN, UP, VISITED, p -> !noWayAir.contains(p));
            // The air he is at is taken if it reaches too, though another is nearer the stack.
            if (!found.isEmpty() && !at(found.getLast()) && !c.isEyeInFluid(FluidTags.WATER)) {
                var here = look.way(starts, RADIUS, DOWN, UP, VISITED, this::at);
                if (!here.isEmpty() && here.size() - 1 <= reach()) found = here;
            }
        }
        if (found.isEmpty() || found.size() - 1 > reach()) {
            // With an air already given up as out of his way (a walled puddle, a shut pocket), it is the way that fails, not his breath.
            if (otherAirs.containsKey(asked)) return new Plan(null, "нет пути");
            refused.put(item.blockPosition(), now + REFUSED_TICKS);
            return new Plan(null, UNDER_WATER);
        }
        if (c.getHealth() <= c.getMaxHealth() / 2) return new Plan(null, HURT);
        BlockPos air = found.getLast();
        heading.add(air);
        if (!at(air)) return new Plan(Set.of(air), null);
        // Lungs first: he stays in the air till they are full.
        if (c.getAirSupply() < c.getMaxAirSupply()) return hold(air);
        way = new ArrayList<>(found);
        Collections.reverse(way);
        stack = item.getUUID();
        back = false;
        reached = 0;
        grabbing = 0;
        health = c.getHealth();
        progressAt = lastTick = c.tickCount;
        c.getNavigation().stop();
        return Plan.BUSY;
    }

    /** Wait: in the air where he is to breathe, kept in it; {@code air} null while only the next look is awaited. */
    private Plan hold(BlockPos air) {
        if (air != null) {
            heldAt = c.tickCount;
            c.getNavigation().stop();
            c.getMoveControl().setWantedPosition(air.getX() + .5, air.getY(), air.getZ() + .5, 1.0);
        }
        return Plan.BUSY;
    }

    private boolean at(BlockPos air) {
        double dx = air.getX() + .5 - c.getX(), dz = air.getZ() + .5 - c.getZ();
        return dx * dx + dz * dz < .64 && Math.abs(c.getY() - air.getY()) < 1.2;
    }

    /**
     * A block of a dive takes this many ticks of air (measured: nine to ten; seven blocks there and back took 132 of 300, ten left 99, so the limit is nine;
     * CompanionSwimming's own twelve is the float straight up).
     */
    private static final int TICKS_A_BLOCK = 11;

    /** The blocks from air he may go and come back with a third of his breath still in him. */
    private int reach() {
        if (MobEffectUtil.hasWaterBreathing(c)) return RADIUS;
        return (c.getMaxAirSupply() - c.getMaxAirSupply() / 3) / (2 * TICKS_A_BLOCK);
    }

    /** One tick of a dive; false once he is back at the air (or was taken off it). */
    boolean tick(ServerLevel level) {
        if (way.isEmpty()) return false;
        // Another goal had him meanwhile: the dive is over, counted as one in vain, and planned anew from where he is now.
        if (c.tickCount - lastTick > 1) { tries.merge(stack, 1, Integer::sum); reset(); return false; }
        lastTick = c.tickCount;
        c.getNavigation().stop();
        int at = way.indexOf(c.blockPosition());
        if (at >= 0 && (back ? at < reached : at > reached)) { reached = at; progressAt = c.tickCount; }
        var item = level.getEntity(stack) instanceof ItemEntity found && found.isAlive() && !found.getItem().isEmpty() ? found : null;
        if (!back) {
            boolean short_ = !MobEffectUtil.hasWaterBreathing(c)
                    && c.getAirSupply() < reached * TICKS_A_BLOCK + c.getMaxAirSupply() / 3;
            boolean there = reached == way.size() - 1;
            if (there) grabbing++;
            if (item == null || short_ || c.getHealth() < health || grabbing > GRAB_TICKS || !there && c.tickCount - progressAt > STALL) {
                if (item != null) tries.merge(stack, 1, Integer::sum);
                back = true;
                progressAt = c.tickCount;
            }
        }
        if (back && (reached == 0 && !c.isEyeInFluid(FluidTags.WATER) || c.tickCount - progressAt > STALL)) { reset(); return false; }
        int next = back ? Math.max(0, reached - 1) : Math.min(way.size() - 1, reached + 1);
        Vec3 to = Vec3.atBottomCenterOf(way.get(next));
        // At the end of the way towards the stack itself: it bobs, and may have drifted a little.
        if (!back && reached == way.size() - 1 && item != null) to = new Vec3(item.getX(), to.y, item.getZ());
        c.getMoveControl().setWantedPosition(to.x, to.y, to.z, 1.0);
        int y = way.get(next).getY();
        if (y > c.getBlockY()) c.getJumpControl().jump();
        else if (y < c.getBlockY() && c.isInWater()) c.setDeltaMovement(c.getDeltaMovement().add(0, -.04, 0));
        return true;
    }

    /** The cells he can be in and take the stack from: the pickup's own reach decides, the game's own standability the rest. */
    Set<BlockPos> standCells(ServerLevel level, ItemEntity item) {
        Set<BlockPos> cells = new HashSet<>();
        BlockPos center = item.blockPosition();
        for (int dy = -2; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            BlockPos cell = center.offset(dx, dy, dz);
            if (!canBeAt(level, cell)) continue;
            if (!c.loot.touches(Vec3.atBottomCenterOf(cell), item)) continue;
            cells.add(cell.immutable());
        }
        return cells;
    }

    /**
     * A cell he can be in: standing on a floor, holding a ladder or vine (nothing under his feet there), or swimming where
     * the water is deep enough to float him.
     */
    private boolean canBeAt(ServerLevel level, BlockPos cell) {
        if (CompanionMiningNavigation.standable(c, cell)) return true;
        if (CompanionLava.at(level, cell)) return false;
        if (level.getBlockState(cell).is(net.minecraft.tags.BlockTags.CLIMBABLE)) return level.noCollision(c, bodyAt(cell));
        if (!level.getFluidState(cell).is(FluidTags.WATER)) return false;
        return level.noCollision(c, bodyAt(cell));
    }

    private AABB bodyAt(BlockPos cell) {
        return new AABB(cell.getX() + .2, cell.getY(), cell.getZ() + .2,
                cell.getX() + .8, cell.getY() + c.getBbHeight(), cell.getZ() + .8);
    }

    /** Why no cell takes the stack: fire, a cactus in the way, or simply nowhere to stand. */
    static String standReason(ServerLevel level, ItemEntity item) {
        BlockPos at = item.blockPosition();
        var state = level.getBlockState(at);
        if (state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE)) return "в огне";
        if (at.getY() < level.getMinBuildHeight()) return "в пустоте";
        return "негде встать";
    }

    /** Why a stack in reach was not taken: the game's own reasons, not a guess. */
    String inReachReason(ItemEntity item) {
        if (item.hasPickUpDelay()) return "нельзя взять сразу";
        // The game lets only the stack's target take it, and that is never the companion.
        if (item.getTarget() != null) return "метит в другого";
        if (!c.canStoreDrops(List.of(item.getItem().copyWithCount(1)))) return "сумка полна";
        return "не берётся";
    }
}
