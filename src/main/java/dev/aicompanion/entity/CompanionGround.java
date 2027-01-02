package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;

/** What the digging goal gathers: natural soil, or one of the loose blocks that fall when nothing holds them. */
public enum CompanionGround {
    SOIL("minecraft:dirt", null, Items.DIRT, "землю", "земли"),
    SAND("minecraft:sand", Blocks.SAND, Items.SAND, "песок", "песка"),
    RED_SAND("minecraft:red_sand", Blocks.RED_SAND, Items.RED_SAND, "красный песок", "красного песка"),
    GRAVEL("minecraft:gravel", Blocks.GRAVEL, Items.GRAVEL, "гравий", "гравия"),
    /** Flint falls out of gravel blocks at random: counted by the flint in the bag; gravel is dug, put down again and re-dug. */
    FLINT(CompanionObtain.FLINT, Blocks.GRAVEL, Items.FLINT, "кремень", "кремня");

    /** How far up a loose column is followed. */
    private static final int COLUMN_DEPTH = 48;

    private final String itemId;
    private final Block block;
    private final Item item;
    private final String accusative;
    private final String genitive;

    CompanionGround(String itemId, Block block, Item item, String accusative, String genitive) {
        this.itemId = itemId; this.block = block; this.item = item; this.accusative = accusative; this.genitive = genitive;
    }

    public String id() { return itemId; }
    /** «Ищу песок», «собирает песок». */
    public String accusative() { return accusative; }
    /** «блоков песка», «добыча песка». */
    public String genitive() { return genitive; }
    public boolean isLoose() { return this != SOIL; }
    Item item() { return item; }

    /** The dig ends here and now: «no room» is the reason, whatever the count. */
    String bagFullReport(int done, int ordered) {
        return "Сумка полна: " + (done <= 0 ? "некуда класть " + accusative : genitive + " набрал только " + done + " из " + ordered)
                + ". Освободи место и попроси снова.";
    }

    /** The ground of an ordered item id, or null for an item that is none. */
    public static CompanionGround of(String itemId) {
        for (CompanionGround ground : values()) if (ground.itemId.equals(itemId)) return ground;
        return null;
    }

    /** Exact blocks only: no suspicious sand or gravel (brushable, no drop), concrete powder or anvils. */
    boolean matches(BlockState state) {
        return this == SOIL ? CompanionQuarry.soil(state) : state.is(block);
    }

    boolean counts(ItemStack stack) {
        return this == SOIL ? CompanionTools.soilItem(stack) : stack.is(item);
    }

    /** What the bag and the hands hold of the ordered item. */
    int count(CompanionEntity owner) {
        if (this == SOIL) return CompanionTools.soil(owner);
        int total = 0;
        for (int slot = 0; slot < owner.getContainerSize(); slot++) if (owner.getItem(slot).is(item)) total += owner.getItem(slot).getCount();
        if (owner.getMainHandItem().is(item)) total += owner.getMainHandItem().getCount();
        if (owner.getOffhandItem().is(item)) total += owner.getOffhandItem().getCount();
        return total;
    }

    /** Any of the loose blocks; a column of them falls together. */
    static boolean isLooseBlock(BlockState state) {
        return state.is(Blocks.SAND) || state.is(Blocks.RED_SAND) || state.is(Blocks.GRAVEL);
    }

    boolean safeCell(ServerLevel level, BlockPos pos, CompanionEntity companion) {
        return this == SOIL ? !CompanionMiningNavigation.supportsLivingEntity(companion, pos) && !companion.work.buildingGround(pos) && CompanionQuarry.safeCell(level, pos) && companion.work.foundation.allowsSoil(level, pos)
                : safeLooseCell(level, pos, companion.work.dive.under(level, pos)) && !companion.work.besideHouse(pos);
    }

    /**
     * The soil check rejects any falling block nearby; digging one asks other things instead: no water to flood the hole, nothing
     * built on top, and nothing hanging over a hollow that the dig would bring down. A body standing on the block is no reason to
     * leave it: the block is what holds it up, so it comes down one step, as a player takes the block from under his own feet
     * (the owner, 20.11: the sixth of six sand blocks put down was left standing because he stood on it). What could fall ON
     * somebody is caught by the two checks below, not by this one.
     */
    static boolean safeLooseCell(ServerLevel level, BlockPos pos) { return safeLooseCell(level, pos, false); }

    /** {@code wet}: a block on the bed that is dived for (CompanionDiveDig): the water round it and over it is nothing to flood. */
    static boolean safeLooseCell(ServerLevel level, BlockPos pos, boolean wet) {
        if (!level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos) || level.isOutsideBuildHeight(pos)) return false;
        if (CompanionLighting.supportsLight(level, pos)) return false;
        if (level.getBlockEntity(pos) != null || !level.getFluidState(pos).isEmpty()) return false;
        for (Direction direction : Direction.values()) {
            BlockPos nearby = pos.relative(direction);
            // A bench is no build of the column's: it stands on its own and is packed up after the work, and it neither falls
            // nor breaks when a neighbour goes, so it is no reason to leave the block — over the hole it hangs until he takes
            // it, beside or under it stays put (the owner, 20.11: the bench made for a shovel stood on the last of six sand
            // blocks and kept it standing; one beside the row vetoed a block that could not fall on anyone).
            var fluid = level.getFluidState(nearby);
            if (!level.hasChunkAt(nearby) || !fluid.isEmpty() && !(wet && fluid.is(FluidTags.WATER)) || level.getBlockEntity(nearby) != null) return false;
        }
        return nothingBuiltOnTop(level, pos, wet) && nothingHangsBeside(level, pos);
    }

    /**
     * Walks up through the loose blocks of the column; what sits on its top (a cactus, sugar cane, a torch, a build) comes down or
     * breaks with it, so the first other block there must be air or something replaceable. A bench is no such thing: it does not
     * fall and does not break when the column goes, so it counts as cover. A canopy or a cave roof with a gap under it is no cover;
     * one resting right on the column is.
     */
    private static boolean nothingBuiltOnTop(ServerLevel level, BlockPos pos, boolean wet) {
        for (int up = 1; up <= COLUMN_DEPTH; up++) {
            BlockPos above = pos.above(up);
            if (level.isOutsideBuildHeight(above) || !level.hasChunkAt(above)) return false;
            BlockState cover = level.getBlockState(above);
            if (isLooseBlock(cover)) continue;
            var fluid = level.getFluidState(above);
            if (!fluid.isEmpty()) return wet && fluid.is(FluidTags.WATER) && cover.canBeReplaced();
            return cover.isAir() || cover.canBeReplaced() || cover.is(Blocks.CRAFTING_TABLE);
        }
        return false;
    }

    /**
     * A broken block wakes its neighbours, and a loose block generated hanging falls once woken, waking the next: a sand roof comes
     * down in a chain on whoever is under it or walks in, even when the dug block itself rests on sand. Every cell of the column
     * that drops wakes its own neighbours, so none of them may hang; the hollow under them counts as occupied, seen or not.
     */
    private static boolean nothingHangsBeside(ServerLevel level, BlockPos pos) {
        for (int up = 0; up <= COLUMN_DEPTH; up++) {
            BlockPos cell = pos.above(up);
            if (up > 0 && !isLooseBlock(level.getBlockState(cell))) return true;
            if (hangs(level, cell)) return false;
            for (Direction direction : Direction.values()) if (direction != Direction.UP && hangs(level, cell.relative(direction))) return false;
        }
        return true;
    }

    private static boolean hangs(ServerLevel level, BlockPos cell) {
        BlockPos below = cell.below();
        if (!level.hasChunkAt(cell) || !level.hasChunkAt(below)) return true;
        return level.getBlockState(cell).getBlock() instanceof FallingBlock && FallingBlock.isFree(level.getBlockState(below));
    }
}
