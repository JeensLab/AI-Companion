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

    /** Inventory order, stack sizes and work counters all contribute to progress. */
    private long progressSignature() {
        long hash = 17;
        for (ItemStack stack : work.items.carriedItems()) {
            long value = stack.isEmpty() ? 0 : BuiltInRegistries.ITEM.getId(stack.getItem()) * 131L + stack.getCount();
            hash = hash * 31 + value;
        }
        for (int counter : new int[]{work.gathered, work.transferred, work.newChests, work.huntKills, work.furnacesPlaced,
                work.owner.collectedStone(), work.oreMined, work.gameKills, work.expedition.progress(), work.obsidian.mined(),
                work.picking.due()}) {
            hash = hash * 31 + counter;
        }
        return hash;
    }
}
