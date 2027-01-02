package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * What lava does, as a player sees it: a lake stands and is walked along like a wall; a flow or a fall, even one that has stopped
 * changing, lava that is running now, fire and magma are danger. One judgement for walking, for his things after a death and for
 * mining, where lava that would run into an opened cell is plugged with a block from his bag. No state: it asks the world.
 */
final class CompanionLava {
    /** The game's malus of a cell by fire or lava (8) makes a step 5 times as dear; by a lake that stands, a step costs 1.5 times. */
    static final float SETTLED_MALUS = 1;

    /** What he plugs lava with, cheapest first. Never sand or gravel (they fall through lava), never tools or valuables. */
    private static final List<Item> PLUGS = List.of(Items.COBBLESTONE, Items.COBBLED_DEEPSLATE, Items.DIRT, Items.NETHERRACK,
            Items.STONE, Items.ANDESITE, Items.DIORITE, Items.GRANITE, Items.TUFF, Items.BLACKSTONE, Items.BASALT, Items.END_STONE);

    /**
     * Why an ore may not be opened now: its drop would fall into lava, lava would run in and there is nothing to plug it with, a lava fall
     * stands beside it, a spring would run in and nothing is left to plug it with (the plugs go to lava first), or open water (a pond,
     * a lake, an aquifer) would run in, which no plug holds back.
     */
    enum Opening { SAFE, OVER_LAVA, NO_PLUG, NO_SPRING, FALL, FLOOD }

    private CompanionLava() {}

    /** Lava in this cell that is changing now: a fluid tick is scheduled for it (a fresh pour, a flow that goes on, lava let out of a wall). */
    static boolean spreading(Level level, BlockPos pos) {
        FluidState fluid = level.getFluidState(pos);
        return fluid.is(FluidTags.LAVA) && level.getFluidTicks().hasScheduledTick(pos, fluid.getType());
    }

    /** Lava (source or flow) in this cell: the one liquid he keeps away from at work; water he swims in. */
    static boolean at(Level level, BlockPos pos) { return level.getFluidState(pos).is(FluidTags.LAVA); }

    /** A lake: lava source that is not changing. A flow or a fall that has stopped changing is no lake: it is still running lava. */
    static boolean lake(Level level, BlockPos pos) {
        FluidState fluid = level.getFluidState(pos);
        return fluid.is(FluidTags.LAVA) && fluid.isSource() && !level.getFluidTicks().hasScheduledTick(pos, fluid.getType());
    }

    /**
     * The lava cells that run into this cell when it is opened: the one above, and of the four beside it those that spread sideways.
     * A flow with lava or nothing under it falls and does not spread (the game's FlowingFluid.spread, isWaterHole): a fall past the
     * cell is no inflow, and a plug in it would give the fall above a floor to spill from.
     */
    static List<BlockPos> inflow(Level level, BlockPos opened) { return inflow(level, opened, FluidTags.LAVA); }

    /**
     * The springs that run into this cell when it is opened: water in a wall, as the same rule as lava finds it, that nothing but this
     * cell opens to. A pond, a flooded passage, water that lies in his tunnel (a cell of {@code own}) or where he stands is no spring:
     * it runs in again whatever is put into it, and a plug there only walls him off.
     */
    static List<BlockPos> waterInflow(Level level, BlockPos opened, Collection<BlockPos> own) {
        List<BlockPos> springs = new ArrayList<>(2);
        for (BlockPos cell : inflow(level, opened, FluidTags.WATER)) if (!own.contains(cell) && closedSpring(level, cell, opened)) springs.add(cell);
        return springs;
    }

    /**
     * Water runs into this cell when it is opened and it is no spring and no water of his own way ({@code own}): a pond, a lake, an
     * aquifer, a flooded cave, a waterlogged block (seagrass, lichen, a slab: its water runs out too). It runs in again whatever is put
     * into it, so the cell is not opened.
     */
    static boolean floods(Level level, BlockPos opened, Collection<BlockPos> own) {
        for (BlockPos cell : inflow(level, opened, FluidTags.WATER)) if (!own.contains(cell) && !closedSpring(level, cell, opened)) return true;
        return false;
    }

    /** The springs that run in when all these cells are opened (a spring beside two of them is counted once). */
    static Set<BlockPos> springs(Level level, Collection<BlockPos> opened, Collection<BlockPos> own) {
        Set<BlockPos> cells = new LinkedHashSet<>();
        for (BlockPos cell : opened) cells.addAll(waterInflow(level, cell, own));
        return cells;
    }

    /**
     * The block itself is water (not a chest or a slab with water in it) and every side of it but the opened cell is something solid
     * (not air, not liquid, not replaceable, not a block holding water).
     */
    private static boolean closedSpring(Level level, BlockPos cell, BlockPos opened) {
        return level.getBlockState(cell).is(Blocks.WATER) && pocket(level, cell, List.of(opened));
    }

    /** Every side of this cell but those of {@code way} is something solid: a pocket in the rock, not the edge of a pond or a passage. */
    static boolean pocket(Level level, BlockPos cell, Collection<BlockPos> way) {
        for (Direction d : Direction.values()) {
            BlockPos next = cell.relative(d);
            if (way.contains(next)) continue;
            if (!level.isLoaded(next)) return false;
            BlockState state = level.getBlockState(next);
            if (state.isAir() || state.canBeReplaced() || !state.getFluidState().isEmpty()) return false;
        }
        return true;
    }

    private static List<BlockPos> inflow(Level level, BlockPos opened, TagKey<Fluid> liquid) {
        List<BlockPos> cells = new ArrayList<>(5);
        for (Direction d : Direction.values()) {
            if (d == Direction.DOWN) continue;
            BlockPos next = opened.relative(d);
            if (level.isLoaded(next) && level.getFluidState(next).is(liquid) && (d == Direction.UP || spreadsSideways(level, next, liquid))) cells.add(next);
        }
        return cells;
    }

    /** A source, or a flow standing on something solid. */
    private static boolean spreadsSideways(Level level, BlockPos fluid, TagKey<Fluid> liquid) {
        if (level.getFluidState(fluid).isSource()) return true;
        BlockPos under = fluid.below();
        return level.isLoaded(under) && !level.getFluidState(under).is(liquid) && !level.getBlockState(under).canBeReplaced();
    }

    /**
     * A lava fall stands at the foot of this cell: lava that runs in is flowing lava with flowing lava over it. A plug there only
     * lifts the spill by a block (the fall above gets a floor and spreads into the opened cell), so such a cell is not opened at
     * all. A source over it (a lake two layers deep) is not a fall: its plug holds.
     */
    static boolean besideFall(Level level, Collection<BlockPos> opened) {
        for (BlockPos cell : opened)
            for (BlockPos lava : inflow(level, cell)) {
                BlockPos above = lava.above();
                if (!level.getFluidState(lava).isSource() && level.isLoaded(above) && at(level, above) && !level.getFluidState(above).isSource()) return true;
            }
        return false;
    }

    /** The lava cells that run in when all these cells are opened (a cell next to two of them is counted once). */
    static Set<BlockPos> inflow(Level level, Collection<BlockPos> opened) {
        Set<BlockPos> cells = new LinkedHashSet<>();
        for (BlockPos cell : opened) cells.addAll(inflow(level, cell));
        return cells;
    }

    static final String NO_WAY = "Не могу пройти к тебе. Подожду, пока ты сдвинешься.";
    static final String NO_WAY_LAVA = "Не могу пройти к тебе: между нами лава. Дай пару булыжников — положу мостик.";

    /** How far ahead on the way to the player lava is looked for (blocks): the lava he stands at, not a cave under a hill. */
    private static final double LAVA_AHEAD = 6;

    /**
     * What he says when there is no way to the player: at lava a bridge could cross (one or two cells, CompanionMoves.bridge) with
     * fewer blocks than it takes, he asks for them (stream 29.11, #263). The lava is looked for on the straight line to the player, at
     * the level of his floor (on soul sand too), within a few blocks of him; wider lava is no way all the same.
     */
    static String noWayLine(CompanionEntity owner, net.minecraft.world.entity.Entity player) { return plugsShort(owner, player) > 0 ? NO_WAY_LAVA : NO_WAY; }

    /** Plug blocks he is short of for that bridge; 0 when it is not such lava, or his blocks do. */
    private static int plugsShort(CompanionEntity owner, net.minecraft.world.entity.Entity player) {
        var from = owner.position();
        double dx = player.getX() - from.x, dz = player.getZ() - from.z, length = Math.sqrt(dx * dx + dz * dz);
        int y = net.minecraft.util.Mth.floor(owner.getY() - .5);
        Level level = owner.level();
        // Counted along the main axis of the way: a slant across lava two wide steps through three cells.
        Set<Integer> lava = new java.util.HashSet<>();
        for (double t = .5; t < Math.min(length, LAVA_AHEAD); t += .25) {
            BlockPos cell = BlockPos.containing(from.x + dx * t / length, y, from.z + dz * t / length);
            if (level.isLoaded(cell) && at(level, cell)) lava.add(Math.abs(dx) >= Math.abs(dz) ? cell.getX() : cell.getZ());
        }
        return owner.lavaBridgeOn && lava.size() <= 2 ? Math.max(0, lava.size() - plugsCarried(owner)) : 0;
    }

    /**
     * Free of orders, he digs the blocks for that bridge himself and does not ask (ticket 68): dirt, or stone with a pickaxe where no dirt
     * is near; not in the Nether. The follow takes the bridge up when the dig ends. False: nothing to dig, or nothing with.
     */
    static boolean digsPlugs(CompanionEntity owner, net.minecraft.world.entity.Entity player) {
        int missing = plugsShort(owner, player);
        if (missing == 0 || owner.hasActiveWorkOrder() || owner.parked.hasRest() || !(owner.level() instanceof ServerLevel level)) return false;
        // Not in the Nether: all its ground is netherrack, and looking it over (CompanionPicking.near) held one tick for up to 2 s. There he asks.
        if (level.dimension() == Level.NETHER) return false;
        boolean pickaxe = owner.work.items.carriedItems().stream().anyMatch(stack -> stack.is(net.minecraft.tags.ItemTags.PICKAXES));
        // Only the few cells by him are looked at here: CompanionPicking.near held this tick for 0.2 s on plain ground; the gather searches for itself.
        boolean near = dirtBeside(level, owner.blockPosition());
        if (!near && !pickaxe) return false;
        owner.autonomySay("Между нами лава — накопаю " + (near ? "земли" : "камня") + " на мостик.", false);
        return (near ? owner.startWork("gather_block", "minecraft:dirt", missing) : owner.startWork("gather_stone", "", missing)).success();
    }

    /** Some of it lies open by him, about at his level: ground far below or across the land is no «накопаю» while the player waits. */
    private static boolean dirtBeside(ServerLevel level, BlockPos feet) {
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-12, -3, -12), feet.offset(12, 2, 12))) {
            if (!level.isLoaded(pos)) continue;
            BlockState state = level.getBlockState(pos);
            if ((state.is(Blocks.DIRT) || state.is(Blocks.GRASS_BLOCK)) && level.getBlockState(pos.above()).isAir()) return true;
        }
        return false;
    }

    /** Plug blocks in his bag. */
    static int plugsCarried(CompanionEntity owner) {
        int count = 0;
        for (int slot = 0; slot < owner.getContainerSize(); slot++)
            if (plugRank(owner, slot) >= 0) count += owner.getItem(slot).getCount() - owner.work.handOver.reserved(owner.getItem(slot));
        return count;
    }

    /**
     * Whether he may break this ore: not on lava, and with enough plugs for the lava that runs in once it is gone. When it is picked
     * ({@code own} null) that is all: his bag is not full yet (the way to the ore gives cobblestone) and his way is not dug. When it is
     * about to break, open water that would run in is a refusal (unless he stands in water himself: nothing left to flood), and the
     * plugs must cover the springs too ({@code own}: his tunnel, his feet and head, are no springs).
     */
    static Opening opening(CompanionEntity owner, Level level, BlockPos ore, Collection<BlockPos> own) {
        if (at(level, ore.below())) return Opening.OVER_LAVA;
        if (besideFall(level, List.of(ore))) return Opening.FALL;
        if (own == null) return plugsFor(owner, inflow(level, ore).size(), 0);
        if (!owner.isInWater() && floods(level, ore, own)) return Opening.FLOOD;
        return plugsFor(owner, inflow(level, ore).size(), springs(level, List.of(ore), own).size());
    }

    /** SAFE if the plugs in his bag cover the lava and the springs that run in, else the first thing they fall short of: lava goes first. */
    static Opening plugsFor(CompanionEntity owner, int lava, int springs) {
        int plugs = plugsCarried(owner);
        return lava > plugs ? Opening.NO_PLUG : lava + springs > plugs ? Opening.NO_SPRING : Opening.SAFE;
    }

    /** The rank of the plug in this slot (0 is the cheapest), or -1 if what lies there is no plug or is carried for the player. */
    private static int plugRank(CompanionEntity owner, int slot) {
        ItemStack stack = owner.getItem(slot);
        // Nor what an order to hand over keeps for the player on the way to him. The End's stone, the dearest of them, comes back only to a pickaxe.
        if (owner.carriedForPlayer(stack) || stack.getCount() <= owner.work.handOver.reserved(stack)) return -1;
        return stack.is(Items.END_STONE) && !CompanionPillarPlan.hasPickaxe(owner.temporaryPillar) ? -1 : PLUGS.indexOf(stack.getItem());
    }

    /**
     * Plugs each of these lava or water cells with a block from his bag, the cheapest first, like a player who puts a cobblestone into the
     * flow: a real item used up, the swing, the sound and the game's placement event. Called in the tick the cell is broken, before
     * lava moves (30 ticks later in the Overworld, 10 in the Nether). Only a block that is the liquid itself is replaced, never one that
     * holds it (a waterlogged chest).
     */
    static void plug(CompanionEntity owner, ServerLevel level, Collection<BlockPos> lava) {
        for (BlockPos cell : lava) if (level.getBlockState(cell).is(Blocks.WATER) || level.getBlockState(cell).is(Blocks.LAVA)) lay(owner, level, cell);
    }

    /** The same block from his bag laid into one cell, of a bridge too (CompanionBridge: over a drop the cell is air); false if he has none or it was not set. */
    static boolean lay(CompanionEntity owner, ServerLevel level, BlockPos cell) {
        int best = -1;
        for (int slot = 0; slot < owner.getContainerSize(); slot++)
            if (plugRank(owner, slot) >= 0 && (best < 0 || plugRank(owner, slot) < plugRank(owner, best))) best = slot;
        if (best < 0) return false;
        BlockState state = ((BlockItem) owner.getItem(best).getItem()).getBlock().defaultBlockState();
        var shut = level.getFluidState(cell);
        if (!level.setBlockAndUpdate(cell, state)) return false;
        CompanionSeal.lavaShut(owner, level, cell, shut);
        ItemStack used = owner.removeItem(best, 1);
        owner.animateAction(1, cell, used);
        var sound = state.getSoundType(level, cell, owner);
        level.playSound(null, cell, sound.getPlaceSound(), SoundSource.BLOCKS, (sound.getVolume() + 1.0F) * 0.5F, sound.getPitch() * 0.8F);
        level.gameEvent(GameEvent.BLOCK_PLACE, cell, GameEvent.Context.of(owner, state));
        return true;
    }

    /**
     * True if the game's «fire near» of this cell (its 3x3x3 neighbourhood) comes from lava that stands and nothing else.
     * {@code typeOf} is the game's own judgement of a block (the evaluator's, which alone may call it). Only a lake stands for a way:
     * by a flow or a fall the step keeps the game's price (5 times), so his way goes round it where it can.
     */
    static boolean onlySettledLavaNear(Level level, int x, int y, int z, Function<BlockPos, PathType> typeOf) {
        boolean lava = false;
        for (BlockPos pos : BlockPos.betweenClosed(x - 1, y - 1, z - 1, x + 1, y + 1, z + 1)) {
            if (!level.isLoaded(pos)) continue; // never loads a chunk at the edge of the loaded world
            if (lake(level, pos)) { lava = true; continue; }
            PathType type = typeOf.apply(pos);
            if (type == PathType.DAMAGE_FIRE || type == PathType.LAVA) return false;
        }
        return lava;
    }

    /** Looked down from an edge this far. ponytail: a floor deeper than that counts as a fatal fall, whatever his armour and boots. */
    private static final int LOOK_DOWN = 72;

    /**
     * The step he makes this tick, held at the edge of a drop into lava or one that would kill him, as a player crouches there: his run
     * carried him past the corner of a ledge into the sea of the Nether, six walks of eight (probe of ticket 69). No way leads over such an
     * edge (CompanionMoves drops to a floor near or into water, and jumps only a safe pit); a step down to a floor is not held. Nor is
     * the step to a cell over such a drop that he steers to himself: off his column with his bucket (CompanionTreeDescent), into a
     * portal over its lava (CompanionPortals). A blow throws him off as it would a player: up, and nothing holds him till he stands again,
     * or along the ground for the four ticks such a push lasts, no longer, or a run under arrows would take him off. Fire and drowning
     * come from no place and throw nobody.
     */
    static Vec3 heldAtEdge(CompanionEntity c, Vec3 step) {
        var blow = c.hurtTime > 5 ? c.getLastDamageSource() : null;
        if (blow != null && blow.getSourcePosition() != null) c.thrown = true;
        else if (c.onGround()) c.thrown = false;
        boolean rises = step.y > 0;
        if (c.thrown || step.x == 0 && step.z == 0) return step;
        AABB box = c.getBoundingBox().deflate(1e-3, 0, 1e-3);
        if (!deadly(c, box.move(step.x, 0, step.z), rises) || deadly(c, box, rises) || steersOver(c, box, rises)) return step;
        if (!deadly(c, box.move(step.x, 0, 0), rises)) return new Vec3(step.x, step.y, 0);
        return new Vec3(0, step.y, deadly(c, box.move(0, 0, step.z), rises) ? 0 : step.z);
    }

    /**
     * The place he steers to lies over such a drop itself: he means to go there, no run takes him. Not on a way he walks: no way leads over
     * such a place, and one that does is older than the world (a floor dug since), or has a cell of a bridge yet to lay.
     */
    private static boolean steersOver(net.minecraft.world.entity.Mob c, AABB box, boolean rises) {
        if (!c.getNavigation().isDone()) return false;
        double x = c.getMoveControl().getWantedX() - c.getX(), z = c.getMoveControl().getWantedZ() - c.getZ();
        return x * x + z * z <= 4 && deadly(c, box.move(x, 0, z), rises);
    }

    /**
     * He would touch lava here, or come down to his death: no water and nothing to hold on to within a drop he may take, and the highest
     * floor under any part of him, where a fall ends, lies under lava or so far down that it takes half his health (falls of 17 and 22 left him 7 hp and 1). {@code rises}: he is jumping, a block
     * a step high is a floor to him.
     */
    private static boolean deadly(net.minecraft.world.entity.LivingEntity c, AABB box, boolean rises) {
        Level level = c.level();
        int feet = net.minecraft.util.Mth.floor(box.minY - 1e-4), none = feet - LOOK_DOWN, floor = none, lava = none, landing = none;
        boolean open = false;
        int west = net.minecraft.util.Mth.floor(box.minX), east = net.minecraft.util.Mth.floor(box.maxX);
        int north = net.minecraft.util.Mth.floor(box.minZ), south = net.minecraft.util.Mth.floor(box.maxZ);
        // Lava at his feet first, under any part of him: a floor found under another part must not answer before it is seen.
        for (BlockPos pos : BlockPos.betweenClosed(west, feet + 1, north, east, feet + 1, south)) if (at(level, pos)) return true;
        for (int x = west; x <= east; x++)
            columns: for (int z = north; z <= south; z++) {
                BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, feet + 1, z);
                if (!level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) {
                    if (rises && level.getBlockState(pos.setY(feet + 2)).getCollisionShape(level, pos).isEmpty()) return false;
                    continue; // a wall he is pressed against is no floor
                }
                // Come down from a hop beside it, its top still over his feet: the same wall (a floor to him once, and he slid off his bridge along it, to his death).
                if (!rises && level.getBlockState(pos.setY(feet)).getCollisionShape(level, pos).max(net.minecraft.core.Direction.Axis.Y) + feet > box.minY + (c.onGround() ? c.maxUpStep() : 1e-3)) continue;
                open = true;
                for (int y = feet; y > feet - LOOK_DOWN; y--) {
                    BlockState state = level.getBlockState(pos.setY(y));
                    if (state.isAir()) continue;
                    if (state.getFluidState().is(FluidTags.LAVA)) { lava = Math.max(lava, y); continue columns; }
                    boolean near = feet - y <= CompanionMoves.LAND_DROP;
                    if (!state.getFluidState().isEmpty() || near && state.is(net.minecraft.tags.BlockTags.CLIMBABLE)) return false;
                    if (state.getCollisionShape(level, pos).isEmpty()) continue;
                    if (near) { landing = Math.max(landing, y); continue columns; }
                    floor = Math.max(floor, y);
                    continue columns;
                }
            }
        // Onto a floor he may step down to; but lava over it, at the side he comes down by, is at his feet there (twice in one walk by a sea, the second his death).
        if (landing != none) return lava > landing;
        // Crouching, on a bridge he lays, he steps off no edge deeper than a step down, whatever the fall costs.
        return open && (c.isCrouching() || lava > floor || floor == none || feet - floor - CompanionMoves.LAND_DROP >= c.getHealth() / 2);
    }

    /** A steady flow or fall still makes the things beside it unsafe. Only a settled lake is a safe shore. */
    static boolean safeToFetch(Level level, BlockPos pos) {
        return safeBank(level, pos, false);
    }

    /** A bucket leaves a flow in the hole it made. He can fill the next bucket once that flow stops changing. */
    static boolean safeToScoop(Level level, BlockPos pos) {
        return safeBank(level, pos, true);
    }

    private static boolean safeBank(Level level, BlockPos pos, boolean scooping) {
        if (at(level, pos)) return false;
        for (BlockPos near : BlockPos.betweenClosed(pos.offset(-2, -2, -2), pos.offset(2, 2, 2))) {
            if (!level.isLoaded(near)) continue;
            if (scooping ? spreading(level, near) : at(level, near) && !lake(level, near)) return false;
        }
        return true;
    }
}
