package dev.aicompanion.dream;

import net.minecraft.nbt.CompoundTag;

/** A player keeps one active dream in the world save. */
public final class DreamJournal {
    private Dream active;

    public Dream active() { return active; }

    void next() {
        if (active == null) active = DreamProject.LIBRARY.dream;
    }

    public CompoundTag save() {
        var tag = new CompoundTag();
        if (active != null) tag.putString("active", active.id());
        return tag;
    }

    public static DreamJournal read(CompoundTag tag) {
        var journal = new DreamJournal();
        for (Dream dream : Dream.values()) {
            if (dream.id().equals(tag.getString("active"))) journal.active = dream;
        }
        return journal;
    }
}
