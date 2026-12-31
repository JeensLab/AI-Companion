package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;

/** What an ore order promises: what the bag, the drops on the ground and the ore in sight really give. */
final class CompanionWorkOre {
    private CompanionWorkOre() { }

    static int orePromise(CompanionWork w, String item, int count) {
        CompanionOre.Kind kind = CompanionOre.Kind.of(item);
        if (kind == null || w == null || !(w.owner.level() instanceof ServerLevel level)) return Math.max(1, count);
        int held = w.items.countCarried(kind.drop);
        CompanionOre.Search search = new CompanionOre.Search(level, w.owner.blockPosition(), w.owner, w.owner.getSearchRadius(), kind);
        for (int share = 0; share < 64 && !search.scan(level); share++) { }
        int found = search.visibleCount(level, pos -> w.owner.errand.within(pos));
        String drop = BuiltInRegistries.ITEM.getKey(kind.drop).toString();
        int onGround = CompanionPickUp.lying(level, w.owner.blockPosition(), w.owner.pickUpRadius(), drop, w.owner.getOwnerId());
        return orePromise(w, count, held, onGround, found);
    }

    static int orePromise(CompanionWork w, int count, int held, int onGround, int available) {
        return Math.max(1, Math.min(count, held + onGround + available));
    }
}
