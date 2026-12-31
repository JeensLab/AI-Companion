package dev.aicompanion.entity;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** The one item a kind order ("#minecraft:fences") names: carried, standing about him, or a craftable member. */
public final class CompanionGroupLookup {
    private CompanionGroupLookup() { }

    public static CompanionReach.Available available(CompanionEntity c, String item) {
        if (!(c.level() instanceof ServerLevel level) || item == null) return null;
        var id = net.minecraft.resources.ResourceLocation.tryParse(item);
        Item wanted = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        return wanted == null ? null : c.bag.available(level, wanted, false);
    }


    /** How many blocks of the item or kind stand in his search box now (for «все такие блоки»). */
    public static int visibleCount(CompanionEntity c, String item) {
        if (!(c.level() instanceof ServerLevel level) || item == null) return 0;
        Set<Block> blocks = new HashSet<>();
        if (item.startsWith("#")) {
            for (Item member : CompanionItemLookup.members(item)) {
                Block block = Block.byItem(member);
                if (block != Blocks.AIR) blocks.add(block);
            }
        } else {
            var id = net.minecraft.resources.ResourceLocation.tryParse(item);
            Item wanted = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
            if (wanted != null) {
                Block block = Block.byItem(wanted);
                if (block != Blocks.AIR) blocks.add(block);
            }
        }
        if (blocks.isEmpty()) return 0;
        int radius = c.getSearchRadius();
        int depth = CompanionPickingSearch.depth(c);
        BlockPos center = c.blockPosition();
        int minY = Math.max(level.getMinBuildHeight(), center.getY() - depth);
        int maxY = Math.min(level.getMaxBuildHeight() - 1, center.getY() + depth);
        double far = (double) radius * radius;
        int count = 0;
        for (int cx = (center.getX() - radius) >> 4; cx <= (center.getX() + radius) >> 4; cx++)
            for (int cz = (center.getZ() - radius) >> 4; cz <= (center.getZ() + radius) >> 4; cz++)
                for (int index = level.getSectionIndex(minY); index <= level.getSectionIndex(maxY); index++) {
                    var chunk = level.getChunkSource().getChunkNow(cx, cz);
                    if (chunk == null) continue;
                    var section = chunk.getSection(index);
                    if (section.hasOnlyAir() || !section.maybeHas(state -> blocks.contains(state.getBlock()))) continue;
                    int bottom = level.getSectionYFromSectionIndex(index) << 4;
                    for (int y = Math.max(minY, bottom); y <= Math.min(maxY, bottom + 15); y++)
                        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
                            BlockPos pos = new BlockPos((cx << 4) + x, y, (cz << 4) + z);
                            if (pos.distSqr(center) <= far && c.errand.within(pos) && blocks.contains(section.getBlockState(x, y & 15, z).getBlock())) count++;
                        }
                }
        return count;
    }

    public static String memberOf(CompanionEntity c, String group, int count) {
        List<Item> members = CompanionItemLookup.members(group);
        if (members.isEmpty()) return null;
        for (Item member : members) {
            String id = BuiltInRegistries.ITEM.getKey(member).toString();
            if (c.carriedCount(id) >= Math.max(1, count)) return id;
        }
        if (!(c.level() instanceof ServerLevel level)) return BuiltInRegistries.ITEM.getKey(members.getFirst()).toString();
        String standing = null; int most = 0;
        for (Item member : members) {
            var seen = c.bag.available(level, member, false);
            if (seen != null && seen.count() > most) { most = seen.count(); standing = BuiltInRegistries.ITEM.getKey(member).toString(); }
        }
        if (standing != null) return standing;
        for (int at = 0; at < Math.min(members.size(), 16); at++) {
            String id = BuiltInRegistries.ITEM.getKey(members.get(at)).toString();
            if (!c.obtainPlan(id, Math.max(1, count)).refused()) return id;
        }
        return BuiltInRegistries.ITEM.getKey(members.getFirst()).toString();
    }
}
