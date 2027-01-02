package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffectUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BubbleColumnBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * Air like a player's: with his eyes in water and less than a third of his air left, or no more than the way up or back to air takes,
 * he drops what he is doing (the work is only paused), swims to the nearest cell where his head is out of the water, waits there for a
 * full breath and goes back to it. Deep open water over him he simply goes straight up.
 * A flooded tunnel with a ceiling does not let him float up on his own (FloatGoal), and nothing else counts his air.
 * <p>
 * The way is his own plain search over the cells he fits in, not the route search: that one starts from the top of the water
 * column, and under a ceiling a two-high flooded tunnel has no cell to start from. With no way at all he breaks the block over the top
 * of his water, as a player in a pocket would ({@link #airCut}).
 */
final class CompanionBreath {
    /** How far around him air is looked for, in blocks across and above/below, and how many cells the look may visit. */
    private static final int RADIUS = 12, DOWN = 10, UP = 10, VISITED = 7000;
    /** Under a roof the way back to air is measured this often while less than two thirds of his air is left. */
    private static final int LOOK_BACK = 20;
    /** Ticks a block swum along takes (measured 10 to 12): air on his route this near in ticks is air he still reaches. */
    private static final int TICKS_ON_A_BLOCK = 10;
    /** The straight swim at air seen through the walls goes no deeper: far under the rock there is always some cave or the void. */
    private static final int THROUGH_WALLS_DOWN = 2;
    /** With no way it is looked for again this often (ticks). A way found is kept while he is on it and it stays open. */
    private static final int AGAIN = 10;
    /** No cell farther along the way for this long: it is looked for anew. */
    private static final int STALL = 40;
    /** The block over his water is broken only up to deepslate's hardness, and from no farther than a player's reach of it. */
    private static final float CUT_HARDNESS = 3;
    private static final double CUT_REACH = 4.5;
    /** A cut not broken in this many ticks (out of reach after all, a block that does not give) is given up for the rest of the breath. */
    private static final int CUT_PATIENCE = 200;
    private final CompanionEntity c;
    private final CompanionBlockBreaking breaking;
    /** The block over the top of his water that he breaks for air; null while there is a way to air or no such block. */
    private BlockPos cut;
    /** When the cut was chosen, and whether one has been given up in this breath. */
    private long cutSince;
    private boolean cutGivenUp;
    private boolean active;
    private int unreachable;
    private long nextSearch;
    private long nextLook;
    /** How far along the way he has got, and when he got there. */
    private int reached;
    private long progressAt;
    /** The cells to swim through, his own first; empty with no way. */
    private List<BlockPos> way = List.of();
    private BlockPos nearest;

    CompanionBreath(CompanionEntity c) { this.c = c; breaking = new CompanionBlockBreaking(c); }

    /** His eyes in water he drowns in: not in a column of bubbles rising, where a player breathes. */
    private boolean eyesInWater() {
        if (!c.isEyeInFluid(FluidTags.WATER)) return false;
        BlockState at = c.level().getBlockState(BlockPos.containing(c.getEyePosition()));
        return !at.is(Blocks.BUBBLE_COLUMN) || at.getValue(BubbleColumnBlock.DRAG_DOWN);
    }

    /** No potion or conduit lets him breathe where he is. */
    private boolean drowning() { return eyesInWater() && !MobEffectUtil.hasWaterBreathing(c); }

    // No order cancels this: «стоп» or a new order stops the work, and he still swims up for his breath like a player would.
    boolean canUse() { return c.isAlive() && (active || drowning() && shortOfAir()); }

    /**
     * A third of his air left, or less than the swim to air takes (ticket 456: at a third he had eighteen blocks of water over him, or a
     * long way back under rock). Up open water that is its depth; under a roof the steps of the way, looked for once a second.
     */
    private boolean shortOfAir() {
        int air = c.getAirSupply(), max = c.getMaxAirSupply();
        if (air < max / 3) return true;
        int overhead = CompanionSwimming.waterOverhead(c);
        if (overhead != CompanionSwimming.NO_WAY_UP) return air < overhead * CompanionSwimming.TICKS_UP_A_BLOCK;
        long now = c.level().getGameTime();
        if (air >= max * 2 / 3 || now < nextLook) return false;
        nextLook = now + LOOK_BACK;
        int back = wayToAir().size() - 1;
        return air < back * CompanionSwimming.TICKS_UP_A_BLOCK && !airAhead(air);
    }

    /**
     * Air on the route he is swimming that his breath still covers: he swims on. Else in a passage longer than half a breath takes him
     * he filled his lungs, set out, turned back at the same spot and did it for ever. A third of his air still turns him.
     */
    private boolean airAhead(int air) {
        var path = c.getNavigation().getPath();
        if (path == null || !(c.level() instanceof ServerLevel level)) return false;
        var look = new CompanionAirSearch(level);
        for (int i = path.getNextNodeIndex(); i < path.getNodeCount() && (i - path.getNextNodeIndex()) * TICKS_ON_A_BLOCK <= air; i++)
            if (look.breathing(path.getNodePos(i))) return true;
        return false;
    }
    boolean canContinue() { return active && c.isAlive() && !MobEffectUtil.hasWaterBreathing(c) && (eyesInWater() || c.getAirSupply() < c.getMaxAirSupply()); }

    void begin() {
        active = true; unreachable = 0; nextSearch = 0; way = List.of(); nearest = null; cut = null; cutGivenUp = false;
        c.getNavigation().stop();
        if (c.hasActiveWorkOrder()) c.workStatus("Выныриваю подышать, потом вернусь к делу.");
    }
    void end() { active = false; way = List.of(); nearest = null; dropCut(); c.getNavigation().stop(); }

    /** Going up for air and breathing: no dive holds him under meanwhile (CompanionSwimming, CompanionMobDrops.watch). */
    boolean active() { return active; }

    /**
     * The float must let him sink: the next cell of his way is under him, or level and he is higher in his row than its floor. Under
     * a flooded ceiling the way to air went down a row and along it, the float held him up against the rock and he drowned on a mine
     * trip by his own plugged stairs (ticket 121). On a level step he is kept in his row, not let sink out of it: along the top row
     * over deep water he sank a row on each step and climbed back. Straight up, or with no way, the float takes him as before.
     */
    boolean sinks() {
        int at = way.indexOf(c.blockPosition());
        if (at < 0 || way.size() <= at + 1) return false;
        int next = way.get(at + 1).getY();
        return next < c.getBlockY() || next == c.getBlockY() && c.getY() > next + .1;
    }

    void tick() {
        // In the air: the stroke is over, the rest is waiting for the lungs to fill.
        if (!eyesInWater()) { c.getNavigation().stop(); return; }
        c.getNavigation().stop();
        long now = c.level().getGameTime();
        int at = way.indexOf(c.blockPosition());
        if (at > reached) { reached = at; progressAt = now; }
        // The way found is held to its end: looked for anew from the middle of «down under a lip, then up», it was lost and he swung under the rock.
        if (way.isEmpty() ? now >= nextSearch : at < 0 || now - progressAt > STALL || !stillOpen(at)) { search(now); at = way.indexOf(c.blockPosition()); }
        if (way.size() > at + 1 && at >= 0) {
            BlockPos next = way.get(at + 1);
            c.getMoveControl().setWantedPosition(next.getX() + .5, next.getY(), next.getZ() + .5, 1.0);
            if (next.getY() > c.getBlockY()) c.getJumpControl().jump();
            // Down he does not sink by himself in any time: the game's own sinking for a player's Shift in water.
            else if (next.getY() < c.getBlockY() && c.isInWater()) c.setDeltaMovement(c.getDeltaMovement().add(0, -.04, 0));
        } else if (way.isEmpty() && cut != null) cutAir();
        // No way to any air and nothing over him to break: still towards the nearest through the walls, not standing still.
        else if (way.isEmpty() && nearest != null) c.getMoveControl().setWantedPosition(nearest.getX() + .5, nearest.getY(), nearest.getZ() + .5, 1.0);
    }

    /** The rest of the way is still there to swim. */
    private boolean stillOpen(int at) {
        if (!(c.level() instanceof ServerLevel level)) return false;
        var look = new CompanionAirSearch(level);
        for (int i = Math.max(at, 0) + 1; i < way.size(); i++) if (!look.fits(way.get(i))) return false;
        return look.breathing(way.getLast());
    }

    private void search(long now) {
        nextSearch = now + AGAIN; progressAt = now; reached = 0;
        way = straightUp();
        if (way.isEmpty()) way = wayToAir();
        if (!way.isEmpty()) {
            if (!cutIsQuicker()) { unreachable = 0; dropCut(); return; }
            way = List.of();
        }
        nearest = nearestAir();
        // The cut once chosen is kept while it holds (a drift of his does not move it and throw away the cracks), until its patience runs out.
        if (cut != null && (now - cutSince > CUT_PATIENCE || !cuttable(cut))) { dropCut(); cutGivenUp = true; }
        if (cut == null && !cutGivenUp && (cut = airCut()) != null) cutSince = now;
        if (cut != null) { unreachable = 0; return; }
        // No way for three looks: the work stops and says why, and he keeps swimming to the air he sees.
        if (++unreachable == 3 && c.work.isActive()) {
            c.work.finish(false, "Не могу выбраться к воздуху: путь наверх закрыт, а воздух на исходе. Остановил работу.");
        }
    }

    /** The way takes more air than he has left, and breaking out over him is sooner done. */
    private boolean cutIsQuicker() {
        int swim = (way.size() - 1) * CompanionSwimming.TICKS_UP_A_BLOCK;
        if (swim <= c.getAirSupply() || cutGivenUp) return false;
        if (cut != null) return cuttable(cut);
        BlockPos block = airCut();
        return block != null && breakTicks(block) + Math.max(0, block.getY() - c.getBlockY() - 2) * CompanionSwimming.TICKS_UP_A_BLOCK < swim;
    }

    /**
     * The block over the top of the water he is in, when breaking it lets his head out (runs m20261031 void-4 and m7 descent: a pocket of
     * water with a ceiling, no way to air, drowned where they stood); null when there is none. Only what {@link #cuttable} allows.
     */
    private BlockPos airCut() {
        var level = c.level();
        BlockPos top = c.blockPosition().above();
        // Plain water blocks only: a waterlogged slab, fence or trapdoor is no cell he swims up through.
        if (!level.getBlockState(top).is(Blocks.WATER)) return null;
        while (level.getBlockState(top.above()).is(Blocks.WATER) && top.getY() < c.getBlockY() + UP) top = top.above();
        BlockPos block = top.above();
        return cuttable(block) && breakTicks(block) <= CUT_PATIENCE ? block : null;
    }

    /** How long the blow takes with the tool he would take for it (a block of deepslate by hand is not worth the air). */
    private int breakTicks(BlockPos block) {
        var level = c.level();
        BlockState state = level.getBlockState(block);
        c.takeToolForBlock(state);
        ItemStack hand = c.getMainHandItem();
        float speed = Math.max(1, CompanionTools.breakSpeed(c, hand, state, block));
        float divisor = !state.requiresCorrectToolForDrops() || hand.isCorrectToolForDrops(state) ? 30 : 100;
        c.putToolAway();
        return Math.max(1, (int) Math.ceil(state.getDestroySpeed(level, block) * divisor / speed));
    }

    /**
     * A block he may break for air, as the way out of a pit is cut (CompanionRecovery): soil, rock or leaves no harder than deepslate,
     * not one that falls, not a plug of his mine or a cell it forbids, nothing anyone stands on, no chest or bench beside it, and no water or
     * lava over it or beside it to fill the cell. A player's planks, glass or ladder stay.
     */
    private boolean cuttable(BlockPos block) {
        var level = c.level();
        BlockState state = level.getBlockState(block);
        float hardness = state.getDestroySpeed(level, block);
        if (!(CompanionQuarry.soil(state) || CompanionRecovery.rock(state) || state.is(net.minecraft.tags.BlockTags.LEAVES))
                || hardness < 0 || hardness > CUT_HARDNESS || state.getBlock() instanceof FallingBlock) return false;
        if (c.mineSite().seals().contains(block) || c.mineSite().forbidden(block) || CompanionMiningNavigation.supportsLivingEntity(c, block)) return false;
        // A player's own: leaves he set (persistent), his buildings and the stone he placed.
        if (state.getBlock() instanceof LeavesBlock && state.getValue(LeavesBlock.PERSISTENT)) return false;
        if (level instanceof ServerLevel server && c.getOwnerId() != null
                && (CompanionPicking.sites(c, server).test(block) || CompanionPlayerBuilds.get(server.getServer()).placedStone(c.getOwnerId(), server).test(block)
                || CompanionPlayerBuilds.get(server.getServer()).placedNatural(c.getOwnerId(), server).test(block))) return false;
        for (Direction side : Direction.values()) {
            BlockPos near = block.relative(side);
            if (side != Direction.DOWN) {
                // Something that rests on it or hangs from it (torch, door, rail, carpet, sign) would pop off.
                BlockState other = level.getBlockState(near);
                if (!other.isAir() && !other.canBeReplaced() && !other.isCollisionShapeFullBlock(level, near)) return false;
            }
            var fluid = level.getFluidState(near);
            if (fluid.is(FluidTags.LAVA) || side != Direction.DOWN && fluid.is(FluidTags.WATER) || level.getBlockEntity(near) != null
                    || level.getBlockState(near).is(net.minecraft.world.level.block.Blocks.CRAFTING_TABLE)
                    || side == Direction.UP && level.getBlockState(near).getBlock() instanceof FallingBlock) return false;
        }
        return true;
    }

    private void dropCut() {
        if (cut != null) { breaking.reset(); c.putToolAway(); }
        cut = null;
    }

    /** Up the water to within reach of the block over it, then the swing with the tool for it, and the block broken and dropped like any harvest. */
    private void cutAir() {
        if (!(c.level() instanceof ServerLevel level)) return;
        if (c.getEyePosition().distanceTo(cut.getCenter()) > CUT_REACH) {
            c.getMoveControl().setWantedPosition(cut.getX() + .5, cut.getY() - 1, cut.getZ() + .5, 1.0);
            c.getJumpControl().jump();
            return;
        }
        if (!cuttable(cut)) { dropCut(); cutGivenUp = true; return; }
        BlockState state = level.getBlockState(cut);
        c.takeToolForBlock(state);
        if (!breaking.tick(level, cut)) return;
        // A player may have stepped on it since the last look.
        if (!cuttable(cut)) { dropCut(); cutGivenUp = true; return; }
        ItemStack tool = c.getMainHandItem();
        List<ItemStack> drops = CompanionTools.drops(state, level, cut, level.getBlockEntity(cut), c, tool);
        if (level.destroyBlock(cut, false, c, 512)) {
            CompanionTools.wearOnBreak(tool, level, state, cut, c);
            c.dropHarvest(cut, drops);
        }
        dropCut();
        nextSearch = 0;
    }

    /**
     * Open water deeper than the look round him: the column over him, cheap at any depth a breath reaches. Empty when shallower (the
     * nearest air may be off to a side) or shut: a roof, a block in the water, a bubble column that drags down.
     */
    private List<BlockPos> straightUp() {
        int overhead = CompanionSwimming.waterOverhead(c);
        if (overhead <= UP || overhead == CompanionSwimming.NO_WAY_UP || !(c.level() instanceof ServerLevel level)) return List.of();
        var look = new CompanionAirSearch(level);
        List<BlockPos> column = new ArrayList<>();
        for (BlockPos p = c.blockPosition(); column.size() <= overhead + 1 && look.fits(p); p = p.above()) {
            column.add(p);
            if (look.breathing(p)) return column;
        }
        return List.of();
    }

    /** From his cell to the nearest cell where he can breathe, through the water and air he fits in; empty if none. */
    List<BlockPos> wayToAir() {
        if (!(c.level() instanceof ServerLevel level)) return List.of();
        var look = new CompanionAirSearch(level);
        return look.way(c.blockPosition(), RADIUS, DOWN, UP, VISITED, p -> true);
    }

    /** The nearest cell, walls or not, where he could breathe; null if none within the look. */
    private BlockPos nearestAir() {
        if (!(c.level() instanceof ServerLevel level)) return null;
        var look = new CompanionAirSearch(level);
        BlockPos at = c.blockPosition();
        BlockPos best = null;
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-RADIUS, -THROUGH_WALLS_DOWN, -RADIUS), at.offset(RADIUS, UP, RADIUS)))
            if ((best == null || p.distSqr(at) < best.distSqr(at)) && look.breathing(p)) best = p.immutable();
        return best;
    }
}
