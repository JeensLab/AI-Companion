package dev.aicompanion.entity;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import static dev.aicompanion.entity.CompanionWork.Phase;

/** Measures idle work ticks for one companion. Travel and the overall order deadline have their own clocks. */
final class CompanionWorkProgress {
    private static final int MAX_STATUSES = 256;
    private final CompanionWork work;
    private final Set<String> seen = new HashSet<>();
    private Vec3 anchor;
    private long signature;
    private int idleTicks;

    CompanionWorkProgress(CompanionWork work) {
        this.work = work;
    }

    /** The first observation of a new order establishes its position and inventory. */
    void reset() {
        anchor = null;
        seen.clear();
        idleTicks = 0;
    }

    /** Waiting for space or for another activity keeps the history of this order. */
    void waiting() {
        idleTicks = 0;
    }

    boolean timedOut() {
        if (waitingForActivity()) {
            waiting();
            return false;
        }

        long current = progressSignature();
        boolean newStatus = seen.size() < MAX_STATUSES && seen.add(work.phase + "|" + work.owner.getLastTaskResult());
        Vec3 position = work.owner.position();
        if (newStatus || anchor == null || current != signature || position.distanceToSqr(anchor) >= 2 * 2) {
            anchor = position;
            signature = current;
            idleTicks = 0;
            return false;
        }
        return ++idleTicks >= CompanionWork.STALL_TICKS;
    }

    private boolean waitingForActivity() {
        if (work.phase == Phase.COOK || work.phase == Phase.PET || work.awaitingHouse() != null) return true;
        CompanionHouse house = work.activeHouse();
        if (house != null && house.waitingForRoom()) return true;
        // A held column may still be needed to reach a drop. Descent and cleanup have to finish first.
        var pillar = work.owner.temporaryPillar;
        return pillar.isRecovering() || pillar.isHeld() || pillar.waitingForFight();
    }

    /** Read both hands and then the bag in carriedItems() order without copying the inventory every tick. */
    private long progressSignature() {
        CompanionEntity owner = work.owner;
        long hash = withStack(17, owner.getMainHandItem());
        hash = withStack(hash, owner.getOffhandItem());
        for (int slot = 0; slot < owner.getContainerSize(); slot++) {
            hash = withStack(hash, owner.getItem(slot));
        }
        hash = hash * 31 + work.gathered;
        hash = hash * 31 + work.transferred;
        hash = hash * 31 + work.newChests;
        hash = hash * 31 + work.huntKills;
        hash = hash * 31 + work.furnacesPlaced;
        hash = hash * 31 + owner.collectedStone();
        hash = hash * 31 + work.oreMined;
        hash = hash * 31 + work.gameKills;
        hash = hash * 31 + work.expedition.progress();
        hash = hash * 31 + work.obsidian.mined();
        return hash * 31 + work.picking.due();
    }

    private static long withStack(long hash, ItemStack stack) {
        long value = stack.isEmpty() ? 0 : BuiltInRegistries.ITEM.getId(stack.getItem()) * 131L + stack.getCount();
        return hash * 31 + value;
    }
}
