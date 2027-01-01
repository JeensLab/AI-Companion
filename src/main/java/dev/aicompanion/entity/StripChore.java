package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** strip_log: a log of his own set down, stripped with his axe, broken and picked up; nothing stands in the world. */
final class StripChore implements Chore {
    private final CompanionChores ctx;
    /** The block as it grows and as it is asked for, and his log that stands to be stripped. */
    private Block raw, bare;
    private BlockPos placed;
    private boolean stripped;

    StripChore(CompanionChores ctx) { this.ctx = ctx; }

    @Override public boolean accepts(Item item) { return CompanionChores.unstripped(item) != null; }

    @Override
    public void begin() {
        raw = CompanionChores.unstripped(ctx.item());
        bare = raw == null ? null : ((BlockItem) ctx.item()).getBlock();
        placed = null;
        stripped = false;
    }

    @Override
    public void tick(ServerLevel level) {
        CompanionEntity c = ctx.c();
        CompanionWork w = ctx.w();
        int got = ctx.got();
        if (placed != null && !level.getBlockState(placed).is(stripped ? bare : raw)) { placed = null; stripped = false; w.breaking.reset(); }
        if (placed == null && w.items.countCarried(raw.asItem()) == 0) { ctx.out(got, "Нет брёвен, чтобы обтесать: «" + ctx.name() + "»."); return; }
        if (!CompanionTools.equip(c, ItemTags.AXES, raw.defaultBlockState())) { ctx.end(CompanionActionResult.blocked("Топора нет: обтёсывать нечем." + ctx.part(got))); return; }
        ItemStack axe = c.getMainHandItem();
        if (placed == null) {
            // Set down by this work itself, as his own composter is: a log a time through place_block would fill his journal of deeds.
            BlockPos at = c.placement.findPlacementPosition(level, raw, c.blockPosition(), pos -> true);
            ItemStack log = c.companionInventory.stream().filter(stack -> stack.is(raw.asItem())).findFirst().orElse(ItemStack.EMPTY);
            if (at == null || log.isEmpty()) { ctx.end(CompanionActionResult.blocked("Негде поставить бревно, чтобы обтесать." + ctx.part(got))); return; }
            level.setBlock(at, raw.defaultBlockState(), 3);
            c.animateAction(1, at, log);
            log.shrink(1);
            c.refreshInventorySummary();
            level.playSound(null, at, raw.defaultBlockState().getSoundType().getPlaceSound(), SoundSource.BLOCKS, .7F, 1F);
            placed = at.immutable();
            w.cooldown = 6;
            return;
        }
        BlockState state = level.getBlockState(placed);
        if (!stripped) {
            BlockState peeled = bare.defaultBlockState();
            if (state.hasProperty(BlockStateProperties.AXIS) && peeled.hasProperty(BlockStateProperties.AXIS)) peeled = peeled.setValue(BlockStateProperties.AXIS, state.getValue(BlockStateProperties.AXIS));
            c.animateAction(1, placed, axe);
            level.setBlock(placed, peeled, 3);
            level.playSound(null, placed, SoundEvents.AXE_STRIP, SoundSource.BLOCKS, 1F, 1F);
            axe.hurtAndBreak(1, c, EquipmentSlot.MAINHAND);
            stripped = true;
            w.cooldown = 6;
            return;
        }
        c.workStatus("Обтёсываю: " + ctx.name() + ".");
        c.takeToolForBlock(state);
        axe = c.getMainHandItem();
        if (!w.breaking.tick(level, placed)) return;
        var drops = CompanionTools.drops(state, level, placed, null, c, axe);
        if (level.destroyBlock(placed, false, c, 512)) {
            c.dropHarvest(placed, drops);
            CompanionTools.wearOnBreak(axe, level, state, placed, c);
        }
        c.putToolAway();
        placed = null; stripped = false;
        w.breaking.reset();
    }

    /** The log still stands (the axe broke, the bag is full, the order was called off): taken back at once. */
    @Override
    public void cancel() {
        CompanionEntity c = ctx.c();
        if (placed != null && c != null && c.level() instanceof ServerLevel level) {
            BlockState state = level.getBlockState(placed);
            if (state.is(raw) || state.is(bare)) {
                // No swing to count: the block goes at once, but with the tool he has for it, not with whatever is in his hand.
                c.takeToolForBlock(state);
                ItemStack tool = c.getMainHandItem();
                var drops = CompanionTools.drops(state, level, placed, null, c, tool);
                if (level.destroyBlock(placed, false, c, 512)) {
                    CompanionTools.wearOnBreak(tool, level, state, placed, c);
                    c.dropHarvest(placed, drops);
                }
                c.putToolAway();
            }
        }
        placed = null; stripped = false;
    }

    @Override public String jobName() { return "обтёсывание брёвен"; }
}
