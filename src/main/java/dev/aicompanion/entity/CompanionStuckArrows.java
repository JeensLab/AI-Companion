package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Arrows stuck in a block, taken as a player takes them: walked up to, touched, into the bag with the pickup's look and sound. The arrow
 * leaves the world only once it is in the bag, so nothing is kept here that a stop or a reload could lose. An order for them takes anybody's
 * (CompanionPickUp); by himself, with nothing to do and nothing to fear, he takes only his own misses, under «Подбирать предметы с земли».
 */
final class CompanionStuckArrows {
    private static final int LOOK_EVERY = 20;
    /** Called to the player, he gets to him before he thinks of arrows. */
    private static final int LOOK_AFTER_CALL = 20 * 10;
    /** No step taken for so long, or so long after one arrow: it is left. */
    private static final int STUCK = 20 * 3, TOO_LONG = 20 * 30;
    /** An arrow given up is not tried by himself again for so long (the game removes it after a minute in the block). */
    private static final int LEFT_FOR = 20 * 60;
    /** Fewer than this in the bag at the dragon, and his misses come before the next shot. */
    private static final int LOW = 16;
    private static final double FOE_NEAR = 10, DRAGON_NEAR = 20, PLAYER_FAR = 24;

    private final CompanionEntity c;
    private final Map<UUID, Long> givenUp = new HashMap<>();
    private AbstractArrow target;
    private Path path;
    private Vec3 pickupPoint, movedFrom;
    private long movedAt, since, nextRoute, stepped;
    private boolean any, stopped;
    private int lookAt;

    CompanionStuckArrows(CompanionEntity c) { this.c = c; }

    /** Stuck and at rest, and a player could take it: no skeleton's, none of an Infinity bow, no trident. */
    private static boolean lies(AbstractArrow arrow) {
        return arrow.pickup == AbstractArrow.Pickup.ALLOWED && stuck(arrow);
    }

    private static boolean stuck(AbstractArrow arrow) {
        return arrow.isAlive() && arrow.inGround && arrow.shakeTime <= 0 && arrow.getPickupItemStackOrigin().is(ItemTags.ARROWS);
    }

    /** The arrows of that kind stuck within the radius of {@code center}. */
    static List<AbstractArrow> find(ServerLevel level, BlockPos center, int radius, Predicate<ItemStack> wanted) {
        return level.getEntitiesOfClass(AbstractArrow.class, new AABB(center).inflate(radius), arrow ->
                arrow.position().distanceToSqr(center.getCenter()) <= (double) radius * radius
                        && wanted.test(arrow.getPickupItemStackOrigin()) && lies(arrow));
    }

    /** «Стоп» keeps him off them till another order (as off the crystals); «стоп» itself leaves him following. */
    void playerOrder(String action) { stopped = "stop".equals(action); any = false; lookAt = "follow".equals(action) || "come".equals(action) ? c.tickCount + LOOK_AFTER_CALL : 0; }

    /** Arrows of that kind stuck about that no player could take either: a skeleton's, an Infinity bow's. */
    static boolean onlyUntakeable(ServerLevel level, BlockPos center, int radius, Predicate<ItemStack> wanted) {
        return !level.getEntitiesOfClass(AbstractArrow.class, new AABB(center).inflate(radius), arrow ->
                arrow.position().distanceToSqr(center.getCenter()) <= (double) radius * radius
                        && arrow.pickup != AbstractArrow.Pickup.ALLOWED && stuck(arrow) && wanted.test(arrow.getPickupItemStackOrigin())).isEmpty();
    }

    /** A new order tries every one of them again. */
    void retry() { givenUp.clear(); }

    /** One tick toward the nearest such arrow, or the taking of it; false when there is none left to go for. */
    boolean step(ServerLevel level, Predicate<AbstractArrow> wanted) {
        // Broken off (a stop, a fight, the bag opened): the walk's clocks are old, so it starts anew.
        long now = level.getGameTime();
        if (now - stepped > 1) target = null;
        stepped = now;
        if (target == null || !wanted.test(target) || !lies(target)) {
            target = next(level, wanted);
            if (target == null) return false;
            path = null; pickupPoint = null; nextRoute = 0; movedFrom = c.position(); movedAt = since = now;
        }
        c.getLookControl().setLookAt(target.getX(), target.getY(), target.getZ());
        if (c.loot.touches(c.position(), target.getBoundingBox())) take(level);
        else walk(level);
        return true;
    }

    private AbstractArrow next(ServerLevel level, Predicate<AbstractArrow> wanted) {
        long now = level.getGameTime();
        givenUp.values().removeIf(until -> until <= now);
        return find(level, c.blockPosition(), c.pickUpRadius(), stack -> true).stream()
                .filter(arrow -> wanted.test(arrow) && !givenUp.containsKey(arrow.getUUID()) && c.canStoreDrops(List.of(arrow.getPickupItemStackOrigin())))
                .min(Comparator.comparingDouble(c::distanceToSqr)).orElse(null);
    }

    private void take(ServerLevel level) {
        ItemStack offered = target.getPickupItemStackOrigin().copy();
        c.work.route.stop();
        if (!c.storeInCompanionInventory(offered)) { giveUp(level); return; }
        dev.aicompanion.CompanionDiagnostics.event(c.diagnosticTrace(), "arrow_picked_up", "entity", c.getUUID(), "arrow", target.getUUID(),
                "position", target.position());
        c.take(target, 1);
        level.playSound(null, c.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, .2F, 1.1F);
        target.discard();
        c.refreshInventorySummary();
        target = null;
    }

    private void walk(ServerLevel level) {
        long now = level.getGameTime();
        if (c.position().distanceToSqr(movedFrom) > 1) { movedFrom = c.position(); movedAt = now; }
        if (now - movedAt > STUCK || now - since > TOO_LONG) { giveUp(level); return; }
        if (!c.onGround() && !c.isInWater()) return;
        if (pickupPoint != null && path != null && c.blockPosition().equals(path.getTarget()) && c.position().distanceToSqr(pickupPoint) < 2.25) {
            c.work.route.stop();
            c.getMoveControl().setWantedPosition(pickupPoint.x, pickupPoint.y, pickupPoint.z, .65);
            return;
        }
        if ((path == null || c.work.route.legOver()) && now >= nextRoute) {
            nextRoute = now + 5;
            // The cells a body touches it from, as for a drop (CompanionLoot.tickChase): none in a pillar or over the void.
            Set<BlockPos> feet = new HashSet<>();
            Map<BlockPos, Vec3> points = new HashMap<>();
            BlockPos center = target.blockPosition();
            for (int dy = -2; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                BlockPos spot = center.offset(dx, dy, dz);
                if (!CompanionMiningNavigation.pickupStand(c, spot)) continue;
                Vec3 point = Vec3.atBottomCenterOf(spot);
                if (c.loot.touches(point, target.getBoundingBox())) { feet.add(spot); points.put(spot, point); }
            }
            if (feet.isEmpty()) { giveUp(level); return; }
            // Asked for, the way is as to any drop; for a miss of his own nothing is dug nor bridged.
            if (c.hasActiveWorkOrder()) {
                var reach = c.work.route.cells(feet, 0);
                if (reach.busy()) { nextRoute = now + 1; return; }
                path = reach.path();
            } else {
                int busy = c.work.route.busyAnswers();
                Path walk = c.work.route.toCells(feet);
                if (walk == null && c.work.route.busyAnswers() != busy) { nextRoute = now + 1; return; }
                path = walk;
            }
            if (path == null || !path.canReach()) { giveUp(level); return; }
            pickupPoint = points.get(path.getTarget());
        }
        if (path != null) c.work.route.walk(path);
    }

    private void giveUp(ServerLevel level) {
        givenUp.put(target.getUUID(), level.getGameTime() + LEFT_FOR);
        target = null; path = null;
        c.work.route.stop();
    }

    void stop() { target = null; path = null; c.work.route.stop(); }

    /** Running short of arrows: at the dragon his misses come first (CompanionDragonArrows). */
    boolean low() { return c.companionInventory.stream().filter(stack -> stack.is(ItemTags.ARROWS)).mapToInt(ItemStack::getCount).sum() < LOW; }

    private boolean mine(AbstractArrow arrow) {
        ServerPlayer player = c.getOwnerPlayer();
        return arrow.getOwner() == c && (player == null || player.level() != c.level() || arrow.distanceToSqr(player) < PLAYER_FAR * PLAYER_FAR);
    }

    /** Whether he goes after a miss of his own now. The ground is looked over once a second. */
    boolean wants() {
        if (!(c.level() instanceof ServerLevel level) || !free()) return false;
        if (c.tickCount >= lookAt) {
            lookAt = c.tickCount + LOOK_EVERY;
            any = next(level, this::mine) != null && safe(level);
        }
        return any;
    }

    /** With the player and with nothing else to do. Told to wait, or after «стоп», he does not walk off after them. */
    private boolean free() {
        return !stopped && c.pickUpNearby() && c.canCollectItems() && (c.isFollowing() || c.isProtecting()) && !c.hasActiveWorkOrder() && !c.hasPendingLoot()
                && c.getTarget() == null && !c.isSelfRescuing() && !c.isPassenger() && !c.isSleeping()
                // After the player through a portal, and to the blade at a sitting dragon, first.
                && !c.portals.walking() && !c.endCrystals.bladeIn() && !c.firstThrough.waiting() && !c.campfire().active() && !c.newYear.active() && !c.gestures.holding();
    }

    private boolean safe(ServerLevel level) {
        if (c.combat.danger.retreats(false)) return false;
        for (EnderDragon dragon : level.getDragons()) if (dragon.isAlive() && dragon.distanceToSqr(c) < DRAGON_NEAR * DRAGON_NEAR) return false;
        return level.getEntitiesOfClass(Monster.class, c.getBoundingBox().inflate(FOE_NEAR), mob -> mob.isAlive() && !mob.isNoAi()
                && c.hasLineOfSight(mob) && c.combat.fairTarget(mob, c.combat.provokes(mob))).isEmpty();
    }

    static final class PickUpGoal extends Goal {
        final CompanionEntity c;
        PickUpGoal(CompanionEntity c) { this.c = c; setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }
        @Override public boolean canUse() { return c.stuckArrows.wants(); }
        @Override public boolean canContinueToUse() { return canUse(); }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void tick() {
            if (c.level() instanceof ServerLevel level && !c.stuckArrows.step(level, c.stuckArrows::mine)) c.stuckArrows.any = false;
        }
        @Override public void stop() { c.stuckArrows.stop(); c.getNavigation().stop(); }
    }
}
