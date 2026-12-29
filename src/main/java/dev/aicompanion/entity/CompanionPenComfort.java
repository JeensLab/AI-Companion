package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;

import java.util.function.Predicate;

/**
 * What a pen has besides the fences, done once the place is chosen and before the ring closes in the way of his hand: the flowers
 * and bushes on the ring cleared (only where no clean site was found), a torch or lantern when it is dark, a water source sunk in the
 * floor so that it does not run. All from the bag and by hand; what is missing is said.
 */
public final class CompanionPenComfort {
    private static final int TRIES = 200;
    private final CompanionPen pen;
    private final CompanionWork w;
    private boolean on = true;
    /** No clean site: the search is repeated with plants on the ring allowed. */
    private boolean tight;
    private boolean lit, watered;
    private int spent;
    private Path path;
    private String said = "";
    /** The player's buildings, taken once an order: flowers there are his own. */
    private Predicate<BlockPos> home;

    CompanionPenComfort(CompanionPen pen) { this.pen = pen; this.w = pen.w; }

    public static void setOn(CompanionEntity companion, boolean on) { companion.work.pen.comfort.on = on; }

    /** A new order. */
    void begin() { tight = lit = watered = false; said = ""; home = null; next(); }
    boolean tight() { return tight; }
    /** True when the search for a site is worth repeating. */
    boolean loosen() {
        if (!on || tight) return false;
        return tight = true;
    }
    String said() { return said; }

    /** A flower or a bush on wild ground; nothing a player builds with, no pot, crop or farmland, nothing by his home. */
    boolean plant(ServerLevel level, BlockPos cell) {
        if (home == null) home = CompanionPicking.sites(w.owner, level);
        if (home.test(cell)) return false;
        BlockState state = level.getBlockState(cell), floor = level.getBlockState(cell.below());
        return (state.is(BlockTags.SMALL_FLOWERS) || state.is(BlockTags.TALL_FLOWERS) || state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.AZALEA))
                && (floor.is(BlockTags.DIRT) || floor.is(state.getBlock()));
    }

    /** True when there is nothing left to do here; false while he walks, digs or places. */
    boolean tick(ServerLevel level, BlockPos base) {
        if (!on) return true;
        if (tight) for (BlockPos cell : pen.ring()) if (level.hasChunkAt(cell) && plant(level, cell)) { clear(level, cell); return false; }
        if (!lit && !light(level, base)) return false;
        lit = true;
        if (!watered && !water(level, base)) return false;
        watered = true;
        return true;
    }

    /** A light or a hole inside: the pen is begun though not a fence stands, and either would spoil the site for a new choice. */
    boolean begun(ServerLevel level, BlockPos base) {
        for (int x = 1; x <= CompanionPen.INSIDE; x++) for (int z = 1; z <= CompanionPen.INSIDE; z++) {
            BlockPos at = base.offset(x, -1, z);
            if (!level.hasChunkAt(at)) continue;
            BlockState over = level.getBlockState(at.above());
            if (over.is(Blocks.TORCH) || over.is(Blocks.LANTERN)
                    || (level.getFluidState(at).isSource() || level.getBlockState(at).isAir()) && holds(level, at)) return true;
        }
        return false;
    }

    private void next() { spent = 0; path = null; }

    /** True once the cell is under his hand; {@code null} when he cannot get to it. */
    private Boolean reach(ServerLevel level, BlockPos cell) {
        if (++spent > TRIES * 3) return null;
        w.owner.getLookControl().setLookAt(cell.getX() + .5, cell.getY() + .5, cell.getZ() + .5);
        if (pen.canPlaceFromHere(level, cell)) { w.owner.getNavigation().stop(); return true; }
        if (spent > TRIES) return null;
        if (path == null || w.owner.getNavigation().isDone() || w.owner.getNavigation().isStuck()) {
            int busy = w.route.busyAnswers();
            path = pen.route(level, cell);
            if (path == null) return w.route.busyAnswers() != busy ? false : null;
        }
        CompanionMiningNavigation.walk(w.owner, path);
        w.owner.workStatus("Обустраиваю загон.");
        return false;
    }

    private void clear(ServerLevel level, BlockPos cell) {
        Boolean there = reach(level, cell);
        if (there == null) { w.finish(false, "Не могу расчистить место под ограду на " + cell.toShortString() + "."); return; }
        if (!there || !w.breaking.tick(level, cell)) return;
        level.destroyBlock(cell, true, w.owner);
        w.breaking.reset();
        next();
    }

    private boolean light(ServerLevel level, BlockPos base) {
        // Block light of a torch or lantern anywhere inside reaches the whole 4×4.
        if (level.getMaxLocalRawBrightness(base.offset(1, 0, 1)) >= 8) return true;
        boolean lantern = w.items.countCarried(Items.LANTERN) > 0;
        if (!lantern && w.items.countCarried(Items.TORCH) == 0 && !w.owner.craftFromBag("minecraft:torch", 1).success())
            return give(" Внутри темно, а факела и фонаря у меня нет.");
        BlockState state = (lantern ? Blocks.LANTERN : Blocks.TORCH).defaultBlockState();
        BlockPos cell = lightCell(level, base, state);
        if (cell == null) return give(" Свет внутри поставить негде.");
        Boolean there = reach(level, cell);
        if (there == null) return give(" До места для света не дотянулся.");
        if (!there) return false;
        if (!level.getBlockState(cell).canBeReplaced()) {
            if (!w.breaking.tick(level, cell)) { spent = 0; return false; }
            level.destroyBlock(cell, true, w.owner);
            w.breaking.reset();
            return false;
        }
        ItemStack taken = w.items.takeCarried(lantern ? Items.LANTERN : Items.TORCH, 1);
        if (taken.isEmpty() || !level.setBlock(cell, state, 3)) return give(" Свет поставить не вышло.");
        w.owner.animateAction(1, cell, taken);
        w.owner.swing(InteractionHand.MAIN_HAND);
        level.playSound(null, cell, state.getSoundType().getPlaceSound(), SoundSource.BLOCKS, .7F, 1F);
        return give(lantern ? " Повесил внутрь фонарь." : " Поставил внутрь факел.");
    }

    /** A free cell for the light, else one with a wild flower to clear; never over a corner the water may take. */
    private BlockPos lightCell(ServerLevel level, BlockPos base, BlockState light) {
        BlockPos flower = null;
        for (int x = 1; x <= CompanionPen.INSIDE; x++) for (int z = 1; z <= CompanionPen.INSIDE; z++) {
            boolean corner = (x == 1 || x == CompanionPen.INSIDE) && (z == 1 || z == CompanionPen.INSIDE);
            if (corner && (x > 1 || z > 1)) continue;
            BlockPos cell = base.offset(x, 0, z);
            if (!level.getFluidState(cell).isEmpty() || !light.canSurvive(level, cell)) continue;
            if (level.getBlockState(cell).canBeReplaced()) return cell;
            if (flower == null && plant(level, cell)) flower = cell;
        }
        return flower;
    }

    private boolean water(ServerLevel level, BlockPos base) {
        BlockPos hole = null;
        for (int x = 1; x <= CompanionPen.INSIDE; x++) for (int z = 1; z <= CompanionPen.INSIDE; z++)
            if (level.getFluidState(base.offset(x, -1, z)).isSource()) return true;
        if (level.dimensionType().ultraWarm()) return give(" Воды внутри нет: здесь она испаряется.");
        if (w.items.countCarried(Items.WATER_BUCKET) == 0) return give(" Воды внутри нет: у меня нет ведра воды.");
        // The far corner first: a hole already dug before a «стоп» is found again.
        for (BlockPos at : new BlockPos[]{base.offset(4, -1, 4), base.offset(4, -1, 1), base.offset(1, -1, 4)})
            if (holds(level, at)) { hole = at; break; }
        if (hole == null) return give(" Воду налить некуда: в этом полу она растечётся.");
        Boolean there = reach(level, hole);
        if (there == null) return give(" До пола внутри не дотянулся, воду не налил.");
        if (!there) return false;
        if (!level.getBlockState(hole).isAir()) {
            if (!w.breaking.tick(level, hole)) { spent = 0; return false; }
            level.destroyBlock(hole, true, w.owner);
            w.breaking.reset();
            return false;
        }
        ItemStack bucket = w.items.takeCarried(Items.WATER_BUCKET, 1);
        if (bucket.isEmpty() || !level.setBlock(hole, Blocks.WATER.defaultBlockState(), 3)) return give(" Воду налить не вышло.");
        w.owner.animateAction(3, hole, bucket);
        w.owner.swing(InteractionHand.MAIN_HAND);
        level.playSound(null, hole, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 1F, 1F);
        w.owner.storeLoot(new ItemStack(Items.BUCKET));
        return give(" Налил внутри воды для питья.");
    }

    /** Earth, or the hole already in it, walled on all four sides and floored: the water stays where it is poured. */
    private boolean holds(ServerLevel level, BlockPos at) {
        BlockState state = level.getBlockState(at), over = level.getBlockState(at.above());
        // Digging under a flower or a sapling pops it: only a wild flower may go.
        if (!over.canBeReplaced() && !plant(level, at.above())) return false;
        if (!state.isAir() && !state.is(BlockTags.DIRT) && !state.is(Blocks.WATER) || !level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP)) return false;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos wall = at.relative(side);
            if (!level.getBlockState(wall).isFaceSturdy(level, wall, side.getOpposite())) return false;
        }
        return true;
    }

    private boolean give(String line) { said += line; next(); return true; }
}
