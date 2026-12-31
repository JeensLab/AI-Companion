package dev.aicompanion.entity;

import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;

/** The one item a kind order ("#minecraft:fences") names: carried, standing about him, or a craftable member. */
public final class CompanionGroupLookup {
    private CompanionGroupLookup() { }

    public static CompanionReach.Available available(CompanionEntity c, String item) {
        if (!(c.level() instanceof ServerLevel level) || item == null) return null;
        var id = net.minecraft.resources.ResourceLocation.tryParse(item);
        Item wanted = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        return wanted == null ? null : c.bag.available(level, wanted, false);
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
