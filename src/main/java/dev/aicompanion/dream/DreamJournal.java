package dev.aicompanion.dream;

import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;

/** A project stays active between the last block, the throw and the owner's pickup. */
public final class DreamJournal {
    private final EnumSet<Dream> received = EnumSet.noneOf(Dream.class);
    private Dream active;
    private boolean fulfilled;
    private UUID gift;
    private String announcement = "";

    public Dream active() { return active; }
    public boolean fulfilled() { return fulfilled; }
    public UUID gift() { return gift; }
    public Set<Dream> received() { return Set.copyOf(received); }

    public int hearts() {
        int count = received.size();
        return count >= 7 ? 3 : count >= 3 ? 2 : count >= 1 ? 1 : 0;
    }

    void next() {
        if (active != null) return;
        for (DreamProject project : DreamProject.values()) if (!received.contains(project.dream)) {
            active = project.dream;
            return;
        }
    }

    boolean finish(Dream dream) {
        if (dream == null || dream != active || fulfilled) return false;
        fulfilled = true;
        announcement = "";
        return true;
    }

    public boolean announce(String stage) {
        if (stage.equals(announcement)) return false;
        announcement = stage;
        return true;
    }

    public void thrown(UUID id) {
        if (!fulfilled || gift != null) throw new IllegalStateException("No gift pending");
        gift = id;
    }

    boolean receive(Dream dream, UUID id) {
        if (!fulfilled || active != dream || gift == null || !gift.equals(id) || !received.add(dream)) return false;
        active = null;
        fulfilled = false;
        gift = null;
        announcement = "";
        next();
        return true;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        for (Dream dream : received) tag.putBoolean(dream.id(), true);
        if (active != null) {
            tag.putString("active", active.id());
            tag.putBoolean("fulfilled", fulfilled);
            if (gift != null) tag.putUUID("gift", gift);
            if (!announcement.isEmpty()) tag.putString("announcement", announcement);
        }
        return tag;
    }

    public static DreamJournal read(CompoundTag tag) {
        var journal = new DreamJournal();
        for (Dream dream : Dream.values()) {
            if (tag.getBoolean(dream.id())) journal.received.add(dream);
            else if (dream.id().equals(tag.getString("active")) && DreamProject.of(dream) != null) {
                journal.active = dream;
                journal.fulfilled = tag.getBoolean("fulfilled");
                journal.announcement = tag.getString("announcement");
                if (journal.fulfilled && tag.hasUUID("gift")) journal.gift = tag.getUUID("gift");
            }
        }
        return journal;
    }
}
