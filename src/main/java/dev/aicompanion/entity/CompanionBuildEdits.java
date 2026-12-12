package dev.aicompanion.entity;

import dev.aicompanion.entity.CompanionBuildPlacement.Site;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;

import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Only actual placements by the owner after confirmation count. Positions are relative to the rotated site. */
final class CompanionBuildEdits {
    private final Map<BlockPos, Block> blocks = new HashMap<>();
    private final Map<BlockPos, Integer> indices = new HashMap<>();
    private boolean dirty;
    private BitSet steps = new BitSet();
    private Set<BlockPos> hidden = Set.of();

    boolean playerBlock(BlockPos relative) { return blocks.containsKey(relative); }
    BitSet steps() { return steps; }
    Set<BlockPos> hidden() { return hidden; }

    private void index(ServerLevel level, Site site) {
        if (!indices.isEmpty()) return;
        var read = CompanionTemplates.load(level, CompanionVillageBuildings.find(site.name()), Rotation.values()[site.rotation()]);
        if (read == null) return;
        for (int i = 0; i < read.cells().size(); i++) {
            var cell = read.cells().get(i);
            indices.put(cell.rel(), i);
            var second = new CompanionHouse.Step(cell.rel(), cell.state(), cell.stage()).second();
            if (second != null) indices.put(second, i);
        }
    }

    boolean overlaps(ServerLevel level, Site site, BlockPos corner, CompanionTemplates.Loaded read) {
        if (!site.intersects(corner, read.sizeX(), read.sizeY(), read.sizeZ())) return false;
        index(level, site);
        var offset = corner.subtract(site.corner());
        for (var cell : read.cells()) {
            var pos = offset.offset(cell.rel());
            if (indices.containsKey(pos)) return true;
            var second = new CompanionHouse.Step(pos, cell.state(), cell.stage()).second();
            if (second != null && indices.containsKey(second)) return true;
        }
        return false;
    }

    boolean record(ServerLevel level, Site site, BlockPos pos) {
        if (!site.contains(pos)) return false;
        var rel = pos.subtract(site.corner());
        index(level, site);
        var state = level.getBlockState(pos);
        if (!indices.containsKey(rel) || state.isAir()) return false;
        dirty |= blocks.put(rel, state.getBlock()) != state.getBlock();
        return dirty;
    }

    /** A removed block gives its step back. A door or bed costs one item and cannot be placed in halves. */
    boolean refresh(ServerLevel level, Site site, boolean enabled) {
        if (!blocks.isEmpty()) {
            index(level, site);
            dirty |= blocks.entrySet().removeIf(entry -> {
                var pos = site.corner().offset(entry.getKey());
                return !indices.containsKey(entry.getKey()) || level.hasChunkAt(pos) && !level.getBlockState(pos).is(entry.getValue());
            });
        }
        boolean active = enabled && !blocks.isEmpty();
        if (!dirty && active == !steps.isEmpty()) return false;
        dirty = false;
        steps = new BitSet();
        if (enabled) for (BlockPos rel : blocks.keySet()) steps.set(indices.get(rel));
        Set<BlockPos> cells = new HashSet<>();
        indices.forEach((pos, index) -> { if (steps.get(index)) cells.add(pos); });
        hidden = Set.copyOf(cells);
        return true;
    }

    void save(CompoundTag data) {
        if (blocks.isEmpty()) return;
        ListTag list = new ListTag();
        blocks.forEach((pos, block) -> {
            CompoundTag tag = new CompoundTag();
            tag.putLong("Pos", pos.asLong());
            tag.putString("Block", BuiltInRegistries.BLOCK.getKey(block).toString());
            list.add(tag);
        });
        data.put("PlayerBlocks", list);
    }

    void load(CompoundTag data) {
        for (Tag entry : data.getList("PlayerBlocks", Tag.TAG_COMPOUND)) {
            CompoundTag tag = (CompoundTag) entry;
            var id = ResourceLocation.tryParse(tag.getString("Block"));
            if (id != null) BuiltInRegistries.BLOCK.getOptional(id).ifPresent(block -> blocks.put(BlockPos.of(tag.getLong("Pos")), block));
        }
        dirty = !blocks.isEmpty();
    }
}
