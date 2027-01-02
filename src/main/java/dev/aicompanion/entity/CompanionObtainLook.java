package dev.aicompanion.entity;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

/** What the world about him really gives of an item, by the one reach answer; null where it is not about blocks. */
public final class CompanionObtainLook {
    private CompanionObtainLook() { }

    public static CompanionReach.Available of(CompanionEntity c, String item) {
        if (!(c.level() instanceof ServerLevel level)) return null;
        var id = ResourceLocation.tryParse(item == null ? "" : item);
        var wanted = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        return wanted == null ? null : c.bag.available(level, wanted, false);
    }
}
