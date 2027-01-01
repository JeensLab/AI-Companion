package dev.aicompanion.entity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** The one item a kind order ("#minecraft:fences") names: carried, standing about him, or a craftable member. */
public final class CompanionGroupLookup {
    private CompanionGroupLookup() { }


    /** How many blocks of each item of the kind stand in his search box now (for «все такие блоки»). */
    public static Map<String, Integer> visibleCounts(CompanionEntity c, String item) {
        Map<String, Integer> counts = new HashMap<>();
        if (!(c.level() instanceof ServerLevel level) || item == null) return counts;
        Map<Block, String> blocks = new HashMap<>();
        if (item.startsWith("#")) {
            for (Item member : CompanionItemLookup.members(item)) {
                Block block = Block.byItem(member);
                if (block != Blocks.AIR) blocks.put(block, BuiltInRegistries.ITEM.getKey(member).toString());
            }
        } else {
            var id = net.minecraft.resources.ResourceLocation.tryParse(item);
            Item wanted = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
            if (wanted != null) {
                Block block = Block.byItem(wanted);
                if (block != Blocks.AIR) blocks.put(block, BuiltInRegistries.ITEM.getKey(wanted).toString());
            }
        }
        if (blocks.isEmpty()) return counts;
        int radius = c.getSearchRadius();
        int depth = CompanionPickingSearch.depth(c);
        BlockPos center = c.blockPosition();
        int minY = Math.max(level.getMinBuildHeight(), center.getY() - depth);
        int maxY = Math.min(level.getMaxBuildHeight() - 1, center.getY() + depth);
        double far = (double) radius * radius;
        List<BlockPos> logs = new ArrayList<>();
        for (int cx = (center.getX() - radius) >> 4; cx <= (center.getX() + radius) >> 4; cx++)
            for (int cz = (center.getZ() - radius) >> 4; cz <= (center.getZ() + radius) >> 4; cz++)
                for (int index = level.getSectionIndex(minY); index <= level.getSectionIndex(maxY); index++) {
                    var chunk = level.getChunkSource().getChunkNow(cx, cz);
                    if (chunk == null) continue;
                    var section = chunk.getSection(index);
                    if (section.hasOnlyAir() || !section.maybeHas(state -> blocks.containsKey(state.getBlock()))) continue;
                    int bottom = level.getSectionYFromSectionIndex(index) << 4;
                    for (int y = Math.max(minY, bottom); y <= Math.min(maxY, bottom + 15); y++)
                        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
                            BlockPos pos = new BlockPos((cx << 4) + x, y, (cz << 4) + z);
                            if (pos.distSqr(center) > far || !c.errand.within(pos)) continue;
                            String id = blocks.get(section.getBlockState(x, y & 15, z).getBlock());
                            if (id == null) continue;
                            if (section.getBlockState(x, y & 15, z).is(BlockTags.LOGS)) logs.add(pos);
                            else counts.merge(id, 1, Integer::sum);
                        }
                }
        // The gathering leaves a building's logs, so they are no part of «all». The nearest groups are judged, and only so many:
        // one tick of a forest must not read every tree. Past them the count may be long, the gathering still leaves a building.
        var timber = CompanionBuildings.timber(level, c, COUNTED_GROUPS);
        logs.sort(Comparator.comparingDouble(pos -> pos.distSqr(center)));
        for (BlockPos pos : logs) if (!timber.test(pos)) counts.merge(blocks.get(level.getBlockState(pos).getBlock()), 1, Integer::sum);
        return counts;
    }

    /** Groups of logs one count of «все такие блоки» judges. */
    private static final int COUNTED_GROUPS = 32;


    /** What «все такие блоки» says when {@link #visibleCounts}, asked this tick, counted none. */
    public static String noneVisible(CompanionEntity c) {
        return "Не нашёл рядом подходящих блоков" + (c.level() instanceof ServerLevel level && CompanionBuildings.refusedTimber(level, c)
                ? ": " + CompanionBuildings.BUILT_LEFT + "." : ".");
    }

    public static String memberOf(CompanionEntity c, String group, int count) {
        List<Item> members = CompanionItemLookup.members(group);
        if (members.isEmpty()) return null;
        // «Сломай 5 досок»: the kind he began with, while any of it stands.
        if (c.bag.breaksPlanks && c.level() instanceof ServerLevel level) for (Item member : members) {
            String id = BuiltInRegistries.ITEM.getKey(member).toString();
            if (c.hasObtainBaseline(id) && c.bag.available(level, member, true) instanceof CompanionReach.Available seen && seen.some()) return id;
        }
        // What he carries answers no order to break.
        if (!c.bag.breaksPlanks) for (Item member : members) {
            String id = BuiltInRegistries.ITEM.getKey(member).toString();
            if (c.carriedCount(id) >= Math.max(1, count)) return id;
        }
        if (!(c.level() instanceof ServerLevel level)) return BuiltInRegistries.ITEM.getKey(members.getFirst()).toString();
        String standing = mostStanding(c, level, members, false);
        // Told to break them, he takes the player's own too when there are no others: the home's planks are the ones meant.
        if (standing == null && c.bag.breaksPlanks) standing = mostStanding(c, level, members, true);
        if (standing != null) return standing;
        String fallback = null;
        for (int at = 0; at < Math.min(members.size(), 16); at++) {
            String id = BuiltInRegistries.ITEM.getKey(members.get(at)).toString();
            var plan = c.obtainPlan(id, Math.max(1, count), false, true, java.util.Set.of());
            if (plan.refused() || c.bag.breaksPlanks && plan.steps().isEmpty()) continue;
            if (fallback == null) fallback = id;
            if (plan.steps().stream().noneMatch(step -> java.util.Set.of("gather_wood", "gather_block", "gather_stone", "gather_dirt",
                    "gather_loose", "mine_ore", "hunt_animals").contains(step.type()))) return id;
        }
        return fallback != null ? fallback : BuiltInRegistries.ITEM.getKey(members.getFirst()).toString();
    }

    private static String mostStanding(CompanionEntity c, ServerLevel level, List<Item> members, boolean own) {
        String standing = null; int most = 0;
        for (Item member : members) {
            var seen = c.bag.available(level, member, own);
            if (seen != null && seen.count() > most) { most = seen.count(); standing = BuiltInRegistries.ITEM.getKey(member).toString(); }
        }
        return standing;
    }
}
