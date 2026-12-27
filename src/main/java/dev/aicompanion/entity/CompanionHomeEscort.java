package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** «Проводишь до дома?»: the walk home of go_to_place with the player beside him. He waits for one left behind and guards on the way. */
final class CompanionHomeEscort {
    private static final int LAG = 16, REJOIN = 8, WAIT_TICKS = 20 * 60;
    private final CompanionWork work;
    private boolean leading, fought;
    private long waitingSince = -1;

    CompanionHomeEscort(CompanionWork work) { this.work = work; }

    void reset() { leading = false; fought = false; waitingSince = -1; }

    void begin() {
        leading = true;
        work.owner.enableProtectionForWork(); // the end of the walk home takes it off again (setFollowing)
    }

    /** True while this tick of the walk is not to be walked: a fight, a player behind, or the walk just ended. */
    boolean holds(ServerLevel level, BlockPos goal) {
        if (!leading) return false;
        var c = work.owner;
        var player = c.getOwnerPlayer();
        if (player == null || player.level() != level || !player.isAlive()) {
            work.finish(false, "Мы в разных местах. Остановился.");
            return true;
        }
        if (c.fighting()) { fought = true; return true; }
        // The minutes of a fight are no minutes without coming closer: the walk is measured anew after it.
        if (fought) { c.travel().reset(); fought = false; }
        double apart = Math.sqrt(c.distanceToSqr(player));
        // One who has run ahead is not waited for.
        boolean behind = apart > (waitingSince < 0 ? LAG : REJOIN)
                && player.distanceToSqr(goal.getCenter()) > c.distanceToSqr(goal.getCenter());
        if (!behind) {
            waitingSince = -1;
            return false;
        }
        if (waitingSince < 0) {
            waitingSince = level.getGameTime();
            work.route.stop();
            c.travel().reset();
            c.workStatus("Не отставай, жду тебя.");
        }
        c.getLookControl().setLookAt(player, 30, 30);
        if (level.getGameTime() - waitingSince > WAIT_TICKS) work.finish(false, "Ты отстал, дальше без тебя не пойду. Стою тут.");
        return true;
    }
}
