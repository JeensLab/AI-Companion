package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;
import java.util.Set;

/**
 * First through a portal on the player's order (CompanionPortals walks him in), then waiting for him on the other side: a step aside from where
 * the player will come out, one call to come, one more if he is long in coming. A fight does not lead him away, and after it he is back on his
 * place. The player come over ends it, and so does an order that reaches him there («стоп», work); «жди» is what he does already, and «иди за мной»
 * from the other world is refused (CompanionAway), so he waits on. Saved, so a world left and loaded again finds him waiting.
 */
final class CompanionFirstThrough {
    private static final String KEY = "FirstThrough";
    /** The second call; a foe farther than this from his place is not chased; the way back to it is looked for no more often than this. */
    private static final int CALL_AGAIN_TICKS = 20 * 120, LEASH = 16, RETRY_TICKS = 40;

    private final CompanionEntity c;
    /** Sent in first and not yet there. */
    private boolean going;
    /** Over there, the player not yet; the place he waits on (null until he has landed), when he calls again (0: he has). */
    private boolean waiting;
    private BlockPos post;
    private long callAt, retryAt;

    CompanionFirstThrough(CompanionEntity c) { this.c = c; }

    boolean waiting() { return waiting; }

    /**
     * He has something to say to the player yet: his world is kept awake (CompanionChunks), a world with no player in it stops ticking its entities after
     * fifteen seconds. Then it may: he waits on unharmed and for nothing, and the player's coming wakes it.
     */
    boolean calls() { return waiting && (post == null || callAt != 0); }

    /** «Жди» or «стой там» to his call asks what he does already: he waits on, and goes with the player who comes. */
    boolean keeps(String action) { return waiting && action.equals("wait"); }

    /** Ends the wait, and the way in to it. */
    void stop() { going = waiting = false; post = null; }

    /** Why he does not go first, or null: with no chunks held for him he would freeze over there the moment he came. */
    static String refusal(CompanionEntity c, ServerLevel level) {
        return CompanionErrand.holdsChunks(c, level) ? null
                : "Первым не пойду: «Работа вдали от игрока» выключена, без тебя я там просто застыну. Включи её в «Поведении» или иди сам — я за тобой.";
    }

    /** The order is taken. Into the End with nothing to fight with and nothing to eat he says so, and goes. */
    void begin(boolean intoTheEnd) {
        going = true;
        if (intoTheEnd && !c.equipment.hasMeleeWeapon() && !c.archery.armed() && !CompanionEating.hasFood(c))
            c.autonomySay("Предупреждаю: у меня ни оружия, ни еды. Но раз сказал — иду.", false);
    }

    /** The game takes him over the portal he was sent into: the entity it makes there out of his saved data is the one that waits. */
    void crossing() { waiting |= going && c.portals.walking(); }

    /** On the entity left behind, however the crossing went. */
    void crossed() { if (going) waiting = false; }

    void save(CompoundTag tag) {
        if (!waiting) return;
        CompoundTag wait = new CompoundTag();
        if (post != null) wait.putLong("Post", post.asLong());
        wait.putLong("CallAt", callAt);
        tag.put(KEY, wait);
    }

    void load(CompoundTag tag) {
        stop();
        if (!tag.contains(KEY)) return;
        CompoundTag wait = tag.getCompound(KEY);
        waiting = true;
        post = wait.contains("Post") ? BlockPos.of(wait.getLong("Post")) : null;
        callAt = wait.getLong("CallAt");
    }

    void tick(ServerLevel level) {
        if (!waiting) return;
        // A shove into the portal he stands by must not take him home: the game's wait after a crossing is kept up. An order in clears it.
        c.setPortalCooldown();
        ServerPlayer owner = c.getOwnerId() == null ? null : level.getServer().getPlayerList().getPlayer(c.getOwnerId());
        if (owner == null) return;
        // The player is here: from now on it is «иди за мной», in force since the order.
        if (owner.level() == level) {
            stop();
            if (!c.isFollowing()) c.setFollowing(true);
            return;
        }
        if (post == null) {
            if (!c.onGround() && !c.isInWater()) return;
            post = aside(level);
            callAt = level.getGameTime() + CALL_AGAIN_TICKS;
            say(owner, level.dimension() == Level.END ? "Я в Крае, на площадке. Прыгай следом!" : "Я " + where(level) + ", у портала. Заходи!");
        } else if (callAt != 0 && level.getGameTime() >= callAt) {
            callAt = 0;
            say(owner, "Всё ещё жду тебя " + where(level) + ". Никуда не ухожу, заходи.");
        }
        if (c.getTarget() != null && !c.archery.armed() && c.getTarget().distanceToSqr(post.getCenter()) > LEASH * LEASH) c.setTarget(null);
    }

    private static String where(ServerLevel level) {
        return level.dimension() == Level.END ? "в Крае" : level.dimension() == Level.NETHER ? "в Незере" : "в верхнем мире";
    }

    /**
     * Beside where he came out, not on it: the player comes out in the portal or on the very middle of the End's platform. Of the four sides, level with
     * him or a step down or up, the cell with the most floor about it, so that a shove does not take him over an edge; none fit (a portal by a lava sea),
     * he stays where he is.
     */
    private BlockPos aside(ServerLevel level) {
        BlockPos here = c.blockPosition(), best = here;
        int most = -1;
        for (int up : new int[] {0, -1, 1}) for (Direction way : Direction.Plane.HORIZONTAL) {
            BlockPos cell = here.relative(way).above(up);
            if (!fit(level, cell)) continue;
            int floor = 0;
            for (Direction side : Direction.Plane.HORIZONTAL) if (fit(level, cell.relative(side))) floor++;
            if (floor > most) { most = floor; best = cell; }
        }
        return best;
    }

    private boolean fit(ServerLevel level, BlockPos cell) {
        return CompanionMiningNavigation.standable(c, cell) && !level.getBlockState(cell).is(BlockTags.PORTALS) && CompanionFootwork.harmless(level, cell);
    }

    /** Sent to the player, who is in another world (as CompanionPortals does). */
    private void say(ServerPlayer owner, String text) { owner.sendSystemMessage(Component.literal(c.getName().getString() + ": " + text)); }

    /** To his place, from the portal he came out of or from where a fight or a shove left him. */
    static final class HoldGoal extends Goal {
        private final CompanionEntity c;
        HoldGoal(CompanionEntity c) { this.c = c; setFlags(EnumSet.of(Flag.MOVE)); }
        private boolean free() { return c.firstThrough.waiting && c.firstThrough.post != null && c.getTarget() == null && c.inventoryViewers == 0; }
        @Override public boolean canUse() { return free() && !c.blockPosition().equals(c.firstThrough.post); }
        @Override public boolean canContinueToUse() { return free() && c.position().distanceToSqr(Vec3.atBottomCenterOf(c.firstThrough.post)) > .3 * .3; }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void tick() {
            CompanionFirstThrough first = c.firstThrough;
            if (first.post == null) return;
            Vec3 place = Vec3.atBottomCenterOf(first.post);
            if (c.position().distanceToSqr(place) < 1.5 * 1.5 && Math.abs(c.getY() - place.y) < .6) {
                c.getNavigation().stop();
                c.getMoveControl().setWantedPosition(place.x, place.y, place.z, .7);
            } else if (c.getNavigation().isDone() && c.level().getGameTime() >= first.retryAt && (c.onGround() || c.isInWater())) {
                first.retryAt = c.level().getGameTime() + RETRY_TICKS;
                Path way = c.work.route.toCells(Set.of(first.post));
                if (way != null) c.work.route.walk(way);
            }
        }
        @Override public void stop() { c.getNavigation().stop(); }
    }
}
