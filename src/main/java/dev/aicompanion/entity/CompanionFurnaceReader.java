package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;

import java.util.List;

/** Reading the furnaces of loaded lots, shared by the work standing at them and by a parked batch (CompanionFurnaceBatches). */
final class CompanionFurnaceReader {
    private CompanionFurnaceReader() { }

    /** A furnace, smoker or blast furnace: the lot was taken only where the block cooks the recipe (CompanionSmelting.cooks). */
    static AbstractFurnaceBlockEntity oven(ServerLevel level, CompanionWork.Lot lot) {
        return level.hasChunkAt(lot.pos) && level.getBlockEntity(lot.pos) instanceof AbstractFurnaceBlockEntity oven ? oven : null;
    }

    /** A smoker or blast furnace: twice as fast as a furnace at its own kind of work. */
    static boolean fast(ServerLevel level, BlockPos pos) { return level.getBlockState(pos).is(Blocks.SMOKER) || level.getBlockState(pos).is(Blocks.BLAST_FURNACE); }

    /** The block's id, for the words the player reads: «в коптильню», «из плавильной печи» (CompanionContainers). */
    static String kind(ServerLevel level, BlockPos pos) { return BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).toString(); }

    /** No oven because nobody has loaded the chunk is no oven that is gone: only a loaded chunk without the furnace says that. */
    static boolean gone(ServerLevel level, CompanionWork.Lot lot) { return level.hasChunkAt(lot.pos) && oven(level, lot) == null; }

    static boolean ticking(ServerLevel level, CompanionWork.Lot lot) {
        long chunk = ChunkPos.asLong(lot.pos);
        return level.shouldTickBlocksAt(chunk) && level.areEntitiesLoaded(chunk);
    }

    /**
     * Reads a loaded furnace: new product counts as progress. Ticks in which the furnace could not run don't count towards a stall.
     * Less in the output than there was is taken by someone (the player): his own items first, then ours, which still count as
     * smelt (task 101: the product taken halfway left the progress standing, and the rest was called a stuck furnace).
     */
    static void watch(ServerLevel level, CompanionSmelting.Recipe recipe, CompanionWork.Lot lot) {
        if (!ticking(level, lot)) { lot.progressTick = level.getGameTime(); return; }
        AbstractFurnaceBlockEntity oven = oven(level, lot);
        ItemStack out = oven.getItem(2);
        int lying = ItemStack.isSameItemSameComponents(out, recipe.result()) ? out.getCount() : 0;
        int gone = lot.outputBefore + Math.max(0, lot.ready * recipe.result().getCount() - lot.tookOut) - lying;
        if (gone > 0) {
            int theirs = Math.min(gone, lot.outputBefore);
            lot.outputBefore -= theirs;
            // One made and taken between two readings was never seen in the output: the raw material used up counts it, one at most,
            // so raw material the player took from the top slot at the same time is not counted as smelt (Opus review).
            int seen = lot.tookOut + gone - theirs, per = recipe.result().getCount();
            int used = Math.max(0, lot.count - left(recipe, oven)) * per;
            lot.tookOut = Math.max(seen, Math.min(used - product(recipe, lot, oven), seen + per));
        }
        int ready = (product(recipe, lot, oven) + lot.tookOut) / recipe.result().getCount();
        if (ready > lot.ready) { lot.ready = ready; lot.progressTick = level.getGameTime(); }
    }

    static int left(CompanionSmelting.Recipe recipe, AbstractFurnaceBlockEntity oven) { return oven.getItem(0).is(recipe.input()) ? oven.getItem(0).getCount() : 0; }
    static boolean lit(ServerLevel level, CompanionWork.Lot lot) { return level.getBlockState(lot.pos).getValue(AbstractFurnaceBlock.LIT); }
    static boolean stalled(ServerLevel level, CompanionSmelting.Recipe recipe, CompanionWork.Lot lot) { return level.getGameTime() - lot.progressTick > recipe.cookTicks() * 2L + 20 * 30; }

    /** Done, out of fuel or stuck: the furnace needs him standing at it. */
    static boolean needsHands(ServerLevel level, CompanionSmelting.Recipe recipe, CompanionWork.Lot lot) {
        AbstractFurnaceBlockEntity oven = oven(level, lot);
        if (oven == null) return true; // not loaded: only walking there tells
        int left = left(recipe, oven);
        return left == 0 || lot.ready >= lot.count || stalled(level, recipe, lot) || !lit(level, lot) && oven.getItem(1).isEmpty();
    }

    /** Our product: what the output slot gained since loading. */
    static int product(CompanionSmelting.Recipe recipe, CompanionWork.Lot lot, AbstractFurnaceBlockEntity oven) {
        ItemStack out = oven.getItem(2);
        int gained = ItemStack.isSameItemSameComponents(out, recipe.result()) ? Math.max(0, out.getCount() - lot.outputBefore) : 0;
        // Of a leftover only what was left is his: what was put on top since is somebody else's.
        return lot.productOnly ? Math.max(0, Math.min(gained, lot.count * recipe.result().getCount() - lot.tookOut)) : gained;
    }

    /** Where the raw material and fuel of the lots still stand, for a result that leaves them in the furnaces. */
    static String note(List<CompanionWork.Lot> lots) {
        List<String> open = lots.stream().filter(lot -> lot.loaded && !lot.emptied).map(lot -> lot.pos.toShortString()).toList();
        String what = lots.stream().allMatch(lot -> lot.productOnly) ? " Готовое осталось в " : " Сырьё и топливо остались в ";
        return open.isEmpty() ? "" : what + (open.size() == 1 ? "печи на " + open.getFirst() : "печах на " + String.join("; ", open))
                + " — переплавленное можно забрать оттуда.";
    }
}
