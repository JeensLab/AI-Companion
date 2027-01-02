package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * The one walk over the loaded sections of a box about him: the way's search and the ore's search look through the same box,
 * the player's own search distance («Дальность поиска») across and above and below, capped at {@link CompanionWaySearch#MAX_SPAN}.
 * A section's palette says whether any of its cells holds a kind before a cell is read, so a box of a hundred and twenty-eight
 * costs no more than the blocks in it.
 */
final class CompanionSectionScan {
    /** A loaded section of the box, by chunk and section index. */
    record Section(int cx, int cz, int index) { }

    private CompanionSectionScan() { }

    /** The sections of the box that hold a block of these kinds; a section of an unloaded chunk is no section. */
    static List<Section> sections(ServerLevel level, BlockPos center, int radius, int depth, Predicate<BlockState> kind) {
        int minY = Math.max(level.getMinBuildHeight(), center.getY() - depth);
        int maxY = Math.min(level.getMaxBuildHeight() - 1, center.getY() + depth);
        return sections(level, center.getX(), center.getZ(), radius, minY, maxY, kind);
    }

    /** The sections of the flat box between {@code minY} and {@code maxY} that hold a block of these kinds. */
    static List<Section> sections(ServerLevel level, int centerX, int centerZ, int radius, int minY, int maxY, Predicate<BlockState> kind) {
        return sections(level, centerX, centerZ, radius, minY, maxY, kind, checked -> { });
    }

    /** The same sections, reporting how many sections of loaded chunks were looked at to find them. */
    static List<Section> sections(ServerLevel level, int centerX, int centerZ, int radius, int minY, int maxY, Predicate<BlockState> kind,
                                  java.util.function.LongConsumer checked) {
        List<Section> found = new ArrayList<>();
        long looked = 0;
        for (int cx = (centerX - radius) >> 4; cx <= (centerX + radius) >> 4; cx++)
            for (int cz = (centerZ - radius) >> 4; cz <= (centerZ + radius) >> 4; cz++) {
                var chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (int index = level.getSectionIndex(minY); index <= level.getSectionIndex(maxY); index++) {
                    looked++;
                    var section = chunk.getSection(index);
                    if (section.hasOnlyAir() || !section.maybeHas(kind)) continue;
                    found.add(new Section(cx, cz, index));
                }
            }
        checked.accept(looked);
        return found;
    }

    /** The same sections, nearest to {@code center} first: a search for the nearest block stops at the first far enough section. */
    static List<Section> nearestFirst(ServerLevel level, BlockPos center, int radius, int minY, int maxY, Predicate<BlockState> kind) {
        List<Section> found = sections(level, center.getX(), center.getZ(), radius, minY, maxY, kind);
        found.sort(java.util.Comparator.comparingDouble(section -> centerDistSqr(level, section, center)));
        return found;
    }

    /** Distance squared from the middle of a section to the point its sort uses. */
    static double centerDistSqr(ServerLevel level, Section section, BlockPos center) {
        return new BlockPos((section.cx << 4) + 8, (level.getSectionYFromSectionIndex(section.index) << 4) + 8, (section.cz << 4) + 8).distSqr(center);
    }

    /** What a block walk does with each block of a section. */
    interface Cells {
        void visit(BlockPos pos, BlockState state);
    }

    /** Walks the blocks of a section between {@code minY} and {@code maxY} that hold a kind, giving each position and state. */
    static void forEachBlock(ServerLevel level, Section section, int minY, int maxY, Predicate<BlockState> kind, Cells cells) {
        var chunk = level.getChunkSource().getChunkNow(section.cx, section.cz);
        if (chunk == null) return;
        var data = chunk.getSection(section.index);
        int bottom = level.getSectionYFromSectionIndex(section.index) << 4;
        for (int y = Math.max(minY, bottom); y <= Math.min(maxY, bottom + 15); y++) for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
            BlockState state = data.getBlockState(x, y & 15, z);
            if (!kind.test(state)) continue;
            cells.visit(new BlockPos((section.cx << 4) + x, y, (section.cz << 4) + z), state);
        }
    }

    /** Every cell of this section that holds a block of these kinds and lies in the box: the flat radius and the depth, as the line names them. */
    static List<BlockPos> cells(ServerLevel level, Section section, BlockPos center, int radius, int depth, Predicate<BlockState> kind) {
        int minY = Math.max(level.getMinBuildHeight(), center.getY() - depth);
        int maxY = Math.min(level.getMaxBuildHeight() - 1, center.getY() + depth);
        var chunk = level.getChunkSource().getChunkNow(section.cx(), section.cz());
        if (chunk == null) return List.of();
        var data = chunk.getSection(section.index());
        int bottom = level.getSectionYFromSectionIndex(section.index()) << 4;
        long far = (long) radius * radius;
        List<BlockPos> found = new ArrayList<>();
        for (int y = Math.max(minY, bottom); y <= Math.min(maxY, bottom + 15); y++) for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
            if (!kind.test(data.getBlockState(x, y & 15, z))) continue;
            BlockPos cell = new BlockPos((section.cx() << 4) + x, y, (section.cz() << 4) + z);
            long dx = cell.getX() - center.getX(), dz = cell.getZ() - center.getZ();
            if (dx * dx + dz * dz > far || Math.abs(cell.getY() - center.getY()) > depth) continue;
            found.add(cell.immutable());
        }
        return found;
    }
}
