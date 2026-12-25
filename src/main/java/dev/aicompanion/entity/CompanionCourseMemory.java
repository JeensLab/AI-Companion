package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;

/**
 * What he remembers past the end of a walk he led (CompanionCourse): the walk «стой» or a trouble on the way broke off, which «продолжай» takes
 * up, and the place of the stronghold once two eyes have shown it, so that ordered there again he goes straight on and spends no eye anew.
 */
final class CompanionCourseMemory {
    /** «Продолжай» is about a walk broken off no longer ago than this. */
    private static final long KEPT = 20L * 60 * 30;

    private final CompanionWork w;
    private String item;
    private int left;
    private ResourceKey<Level> world, placeWorld;
    private long at;
    // ponytail: not saved, a player who left the world pays with an eye or two again. Upgrade: keep it with the work's record.
    private BlockPos place;
    private boolean sunk;

    CompanionCourseMemory(CompanionWork w) { this.w = w; }

    /** A walk is over: kept unless it came to its end. {@code left}: blocks still to walk, 0 for no count. */
    void over(String item, int left) {
        var result = w.completedId == w.taskId ? w.completedResult : null;
        if (result == null || result.success()) return;
        this.item = item; this.left = left; world = w.owner.level().dimension(); at = w.owner.level().getGameTime();
    }

    void begun() { item = null; }

    /** «Продолжай»: the walk broken off, as ordered; null when there is none here. */
    CompanionActionResult resume() {
        if (item == null || world != w.owner.level().dimension() || w.owner.level().getGameTime() - at > KEPT) return null;
        if (w.owner.hasActiveWorkOrder()) return CompanionActionResult.blocked("Сначала закончу текущую работу.");
        return w.owner.startWork("walk_heading", item, left);
    }

    /** Two eyes have shown the place; {@code sunk}: one went into the ground over it. */
    void found(ServerLevel level, BlockPos place, boolean sunk) {
        this.sunk = sunk || this.sunk && knows(level, place);
        this.place = place; placeWorld = level.dimension();
    }

    boolean knows(ServerLevel level, BlockPos found) { return found.equals(place) && level.dimension() == placeWorld; }
    boolean sunk(ServerLevel level, BlockPos found) { return sunk && knows(level, found); }

    /** His eye fell where he does not go for it (up a tree, down a pit) or did not get to: said once, the player may take it. */
    void eyeLeft(ItemEntity eye) {
        var owner = w.owner;
        int up = eye.blockPosition().getY() - owner.blockPosition().getY();
        String where = up > 1 ? "наверху, блоков на " + up + " выше меня" : up < -1 ? "внизу, блоков на " + -up + " ниже меня" : "вон там";
        owner.autonomySay("Моё око упало " + where + ": мне не достать. Подбери, пригодится.", false);
    }
}
