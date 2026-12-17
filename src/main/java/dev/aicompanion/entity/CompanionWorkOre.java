package dev.aicompanion.entity;

import static dev.aicompanion.entity.CompanionWork.*;

import dev.aicompanion.terrain.LandmarkMemory;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The ore order's own promise and start: what the bag, the drops on the ground and the blocks about him really give, and the
 * bag-first answer of an order it already meets. Split from the work itself so both stay within the size budget.
 */
final class CompanionWorkOre {
    private CompanionWorkOre() { }

    /**
     * The start of a mine_ore order: the bag answers first, a block of the ore's own material about him is taken as it lies, and the
     * promise is what the world and the bag really give — never the number said when there is less. Null when the order started.
     */
    static CompanionActionResult begin(CompanionWork w, String item, int count, ServerLevel level) {
            w.ore = CompanionOre.Kind.of(item);
            if (w.ore == null) return CompanionActionResult.failed("Не понял, какую руду добыть: уголь, железо, медь, лазурит, золото, редстоун, алмазы или изумруды.");
            if (count > MAX_ORE) return CompanionActionResult.failed("За раз добываю до " + MAX_ORE + " блоков руды.");
            // The bag answers first, as every obtain does: an order it already holds in full — a redstone block is nine
            // redstone — is done without a dig, though an w.ore block lies about. The autonomy's own deed is a batch (gather
            // this many more), so what he already holds is no answer for it and no part of its promise.
            boolean batch = CompanionEvents.autonomous();
            int held = batch ? 0 : CompanionWorkOre.oreHeld(w);
            // A block that gives the w.ore's item lies about him — a lapis block is nine lapis, a gold block nine gold, even
            // one the player set down himself: its material is taken as it lies, and the w.ore is dug only when no block of
            // it is here. The one search answers first, as it does for every obtain (a lapis block in the air is no ore).
            List<CompanionPickable.Source> storage = CompanionPickable.storage(level, w.ore.drop);
            Item lying = storage.isEmpty() ? w.ore.drop : storage.getFirst().block().asItem();
            CompanionReach.Available blocks = CompanionWaySearch.available(w.owner, level, lying, CompanionPickingSearch.requested(w.owner, level, lying));
            // The bag answers where it meets the count the plan asked for: an order for one more is planned with a count
            // over what he holds, so the mine digs then (CompanionServerPlanPort), and the errand's own replan keeps its count.
            if (held >= count) { w.job = Job.ORE; w.phase = Phase.ORE_PICK; w.oreBatch = batch; w.oreWanted = count; return null; }
            if (blocks.some()) {
                // The promise is what lies there, never more than what is still missing: one redstone block over a four-redstone
                // order with two redstone in the bag is one block of it, and the nine it gives meet the order in the bag.
                CompanionActionResult started = w.picking.begin(BuiltInRegistries.ITEM.getKey(lying).toString(), Math.max(1, Math.min(count - held, blocks.count())));
                if (started == null) { w.job = Job.BLOCK; w.phase = Phase.BLOCK; return null; }
            }
            // The promise of the mine is what the world and the bag really give — what he already holds, the drops on the ground
            // and the blocks the one search reaches — never the number said when there is less (the owner, 26.11: «добудь
            // редстоуна» over one block of ore is one, and the work reports that, not four). The mine's own scan grows it to
            // what it finds, and the bag answers at the end: the promise met in it is the order done, never «не справился»
            // (CompanionOreMining.finishOre).
            w.job = Job.ORE; w.phase = Phase.ORE_PICK; w.oreBatch = batch;
            w.oreWanted = CompanionWorkOre.orePromise(w, item, count);
            return null;
    }

/**
     * What an ore order really promises: what the bag holds of the drop, the drops lying about him and the ore blocks the one search
     * reaches — never past the number said. The same number is the task line, the promise and the result, so the player is told one
     * honest count and not a wish of sixteen over ten blocks (the owner, 27.11: «добыть золото (16 бл. руды)» on the task line, the
     * promise ten, and «накопал только 3 из 10»).
     */
    static int orePromise(CompanionWork w, String item, int count) {
        CompanionOre.Kind kind = CompanionOre.Kind.of(item);
        if (kind == null || !(w.owner.level() instanceof ServerLevel level)) return Math.max(1, count);
        boolean batch = CompanionEvents.autonomous();
        String drop = BuiltInRegistries.ITEM.getKey(kind.drop).toString();
        int held = batch ? 0 : w.owner.carriedOfDrop(drop);
        CompanionOre.Search search = new CompanionOre.Search(level, w.owner.blockPosition(), w.owner, w.owner.getSearchRadius(), kind);
        for (int share = 0; share < 64 && !search.scan(level); share++) { }
        // The promise is what he can see from outside, not the ore sealed inside the rock: a vein with every face in stone is
        // no count of three (the review, 412). It may still be reached by a tunnel when the order runs; the promise keeps at
        // least one, so the mine can prove it, and the drops and the bag are counted as before.
        int found = search.visibleCount(level, pos -> w.owner.errand.within(pos));
        int onGround = CompanionPickUp.lying(level, w.owner.blockPosition(), w.owner.pickUpRadius(), drop, w.owner.getOwnerId());
        return orePromise(w, count, held, onGround, found);
    }

/** The promise of an ore order from its parts: the number said, the drops he holds, those on the ground and the blocks about him. */
    static int orePromise(CompanionWork w, int count, int held, int onGround, int available) {
        return Math.max(1, Math.min(count, held + onGround + available));
    }

/** How many of that drop the bag really holds: a block that makes it counts for what it gives (a redstone block is nine). */
    static int oreHeld(CompanionWork w) { return w.ore == null ? 0 : w.owner.carriedOfDrop(dropId(w)); }

/** The id of the item this ore order is about, as the bag names it. */
    static String dropId(CompanionWork w) { return w.ore == null ? "" : BuiltInRegistries.ITEM.getKey(w.ore.drop).toString(); }

/** Whether the mine has come to its own finish: its promise is met in the blocks broken or in the bag (mineOre's own first line). */
    static boolean orePromiseMet(CompanionWork w) {
        return w.job == Job.ORE && (w.oreDone || w.oreMined >= w.oreWanted || oreOrderMet(w));
    }

/**
 * Whether the ore order has its amount in the bag: an ordinary order counts the stock it already had in the promised number,
 * so after every pickup the total in the bag decides; a batch deed counts only what this batch gained. Never the blocks broken
 * alone: a lost drop is no half of the promise (the review, 415).
 */
    static boolean oreOrderMet(CompanionWork w) {
        if (w.ore == null) return false;
        if (w.oreBatch) return w.owner.obtainGathered(dropId(w)) >= w.oreWanted;
        return oreHeld(w) >= w.oreWanted;
    }

/**
     * How high above the cell's bottom he stands in it: on a low block in the cell itself (a carpet, snow), else on the floor below,
     * which a dirt path, farmland, leaves or a bottom slab (he is in the cell above it then) is too, though none has a sturdy face; not
    /**
     * the lid of a chest, it does not fill the cell, nor a cauldron or a hopper, hollow under his feet, nor a bed or anything that burns.
     * NaN: nothing to stand on. Only a sturdy floor counted before, and a chest in a
     * carpeted room was «Забрал 0» unless he already stood beside it (task 06).
     */
    static double floorIn(CompanionWork w, ServerLevel level, BlockPos pos) {
        var own = level.getBlockState(pos);
        var shape = own.getCollisionShape(level, pos);
        if (!shape.isEmpty()) return shape.max(Direction.Axis.Y) <= .5 && !net.minecraft.world.level.pathfinder.NodeEvaluator.isBurningBlock(own)
                && !own.is(Blocks.TURTLE_EGG) ? shape.max(Direction.Axis.Y) : Double.NaN;
        var below = level.getBlockState(pos.below());
        if (below.isFaceSturdy(level, pos.below(), Direction.UP)) return 0;
        if (below.is(net.minecraft.tags.BlockTags.BEDS) || net.minecraft.world.level.pathfinder.NodeEvaluator.isBurningBlock(below)) return Double.NaN;
        var under = below.getCollisionShape(level, pos.below());
        boolean fills = !under.isEmpty() && under.min(Direction.Axis.X) <= 0 && under.max(Direction.Axis.X) >= 1
                && under.min(Direction.Axis.Z) <= 0 && under.max(Direction.Axis.Z) >= 1;
        double floor = under.max(Direction.Axis.Y) - 1;
        boolean held = !level.noBlockCollision(null, new AABB(pos.getX() + .2, pos.getY() + floor - .01, pos.getZ() + .2, pos.getX() + .8, pos.getY() + floor, pos.getZ() + .8));
        return fills && held && floor >= -.5 && floor <= 0 ? floor : Double.NaN;
    }

/**
     * Stone materials this work still needs in the bag; an escape pillar must not use them (review 22.10, В8: the furnace stone
     * of the iron chain went under his feet). A stone order keeps all its stone.
     */
    static int stoneReserve(CompanionWork w) {
        if (w.job == null) return 0;
        if (w.job == Job.STONE) return Integer.MAX_VALUE;
        int need = 0;
        if (w.job == Job.SMELT || !w.ironTool.isEmpty() || "minecraft:furnace".equals(w.requestedItem)) {
            need += CompanionCraftCosts.stoneCost("minecraft:furnace");
            if (w.smelt != null && new ItemStack(w.smelt.input()).is(ItemTags.STONE_CRAFTING_MATERIALS)) need += w.smeltCount;
        }
        if (w.job == Job.CRAFT || w.job == Job.ORE || w.job == Job.PLACE_CHEST) need += CompanionCraftCosts.stoneCost(w.requestedItem) * Math.max(1, w.requestedCount);
        return need;
    }

/**
     * gather_block and mine_obsidian take the drop of what they broke only after stepping down their own column, dismantling it
     * behind them (PATH7): a drop resting on the column waits while the column comes down — it falls with the soil. A column held
     * for a drop (CompanionPillar.tickHeld) stands instead, and the drop on it is taken from its top now. A drop on a block beside
     * the column is no column's — it is taken from where he stands, or it is out of reach once he is down (19.11).
     */
    static boolean holdsDropsForItsColumn(CompanionWork w) {
        return w.job != null && (w.job == Job.OBSIDIAN || w.job == Job.BLOCK)
                && (w.owner.temporaryPillar.isRecovering() || w.owner.temporaryBridge.isRecovering());
    }
}
