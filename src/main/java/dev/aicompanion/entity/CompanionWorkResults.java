package dev.aicompanion.entity;

import net.minecraft.nbt.CompoundTag;

/** The last server result and the descent warning belong to specific orders, even across a handoff. */
final class CompanionWorkResults {
    private long lastId = -1;
    private CompanionActionResult last;
    private long warningId = -1;
    private String warning = "";

    long lastId() { return lastId; }
    CompanionActionResult last() { return last; }

    void record(long id, CompanionActionResult result) {
        lastId = id;
        last = result;
    }

    void warn(long id, String message) {
        warningId = id;
        warning = message;
    }

    void clearWarning() { warn(-1, ""); }

    String pendingWarning(long currentId) {
        return !warning.isBlank() && (warningId == currentId || warningId == lastId) ? warning : "";
    }

    String withWarning(long id, String message) {
        return warningId == id && !warning.isBlank() && !message.contains(warning) ? message + " " + warning : message;
    }

    /** A null result tells the plan to keep waiting for this exact order. */
    CompanionActionResult lookup(long id, CompanionEntity owner, boolean current) {
        if (id == lastId) {
            if (last == null || owner.temporaryPillar.isRecovering()
                    || owner.temporaryBridge.isActive() || owner.temporaryBridge.isRecovering()
                    || owner.temporaryDescent.isActive() || owner.temporaryDescent.isRecovering()) return null;
            String message = withWarning(id, last.message());
            if (message.equals(last.message())) return last;
            owner.workStatus(message);
            return new CompanionActionResult(last.success(), message, last.status(), last.evidence());
        }
        // A portal crossing is finished by the arriving entity on the next tick.
        if (owner.errand.arriving(id) || owner.portals.leg.arriving(id)) return null;
        CompanionActionResult parked = owner.batches().parkedResult(id);
        if (parked != null || current) return parked;
        return CompanionActionResult.cancelled("Работа была прервана другой командой.");
    }

    void save(CompoundTag tag) {
        if (last == null) return;
        tag.putLong("CompletedWorkId", lastId);
        tag.put("CompletedWorkResult", last.save());
    }

    void load(CompoundTag tag) {
        if (tag.contains("CompletedWorkResult")) {
            record(tag.getLong("CompletedWorkId"), CompanionActionResult.load(tag.getCompound("CompletedWorkResult")));
        } else {
            lastId = -1;
            last = null;
        }
    }
}
