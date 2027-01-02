package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.pathfinder.Path;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;

final class CompanionEntityGoals {
    private CompanionEntityGoals() {}

    /** Descent survives command changes, interrupted mining and world reloads. */
    static final class RecoverSupportsGoal extends Goal {
        final CompanionEntity c;
        RecoverSupportsGoal(CompanionEntity c) { this.c = c; setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP)); }
        @Override public boolean canUse() {
            // A foe on him wins over the descent: the column's blocks wait while he fights (a zombie striking him on the ground
            // while he stood taking the column down had him dead before its last support was in the bag).
            if (c.getTarget() != null && c.getTarget().isAlive() && c.distanceToSqr(c.getTarget()) <= 9) return false;
            return ((c.temporaryPillar.isRecovering() && !c.temporaryPillar.waitsForFight())
                    || (c.temporaryBridge.isRecovering() && !c.temporaryBridge.waitsForFight())
                    || (c.temporaryDescent.isRecovering() && !c.temporaryDescent.waitsForFight())) && c.inventoryViewers == 0;
        }
        @Override public boolean canContinueToUse() { return canUse(); }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void start() { c.getNavigation().stop(); }
        @Override public void tick() {
            if (c.temporaryPillar.tickCleanup()) c.syncWorkState();
            if (c.temporaryBridge.tickCleanup()) c.syncWorkState();
            if (c.temporaryDescent.tickCleanup()) c.syncWorkState();
        }
    }

    static final class WorkGoal extends Goal {
        final CompanionEntity c;
        WorkGoal(CompanionEntity c) { this.c = c; setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP)); }
        @Override public boolean canUse() { return c.work.isActive() && !c.gatheringLogs && !c.gatheringDirt && c.canWorkNow(); }
        @Override public boolean canContinueToUse() { return canUse(); }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void tick() { if (canUse()) c.work.tick(); }
        @Override public void stop() { c.work.pause(); c.getNavigation().stop(); }
    }

    static final class PickupLootGoal extends Goal {
        final CompanionEntity c;
        PickupLootGoal(CompanionEntity c) { this.c = c; setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }
        @Override public boolean canUse() { return !c.bodyguard.holding() && c.loot.chases(); }
        @Override public boolean canContinueToUse() { return canUse(); }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void tick() { c.loot.tickChase(); }
        @Override public void stop() { c.loot.pause(); c.getNavigation().stop(); }
    }

    static final class RecoverRouteGoal extends Goal {
        final CompanionEntity c;
        RecoverRouteGoal(CompanionEntity c) { this.c = c; setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP)); }
        @Override public boolean canUse() { return c.recovery.canStart() && !c.combat.danger.fights(); }
        /** It holds his legs and outranks the melee goal: a foe that strikes him while he cuts steps gets a blow from where he is (strikeWhileHeld), the steps go on. In the open they let go of him when he would back off. */
        @Override public boolean canContinueToUse() { return c.recovery.active() && c.canCollectItems() && !c.combat.danger.leavesTheSteps(); }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void start() { c.recovery.begin(); }
        @Override public void tick() { c.recovery.tick(); c.combat.strikeWhileHeld(); }
        // A rescue that ended by itself keeps its own wait: a cancel here cut the wait of a failed one to 40 ticks (ticket 272).
        @Override public void stop() { if (c.recovery.active()) c.recovery.cancel(); c.getNavigation().stop(); }
    }

    /** His own things after a death: the walk to the place he fell, until the pickup has them or the road gives up. */
    static final class RecoverBelongingsGoal extends Goal {
        final CompanionEntity c;
        RecoverBelongingsGoal(CompanionEntity c) { this.c = c; setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP)); }
        /** He grabs and runs: a monster on him does not stop the walk, as the owner asked. */
        @Override public boolean canUse() { return c.deathTrip.active() && c.canCollectItems(); }
        @Override public boolean canContinueToUse() { return c.deathTrip.active() && c.canCollectItems(); }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void tick() { c.deathTrip.tick(); }
        @Override public void stop() { c.getNavigation().stop(); c.travel().reset(); }
    }

    /** Low on air under water: the work waits while he swims to air and breathes (CompanionBreath). The float goal beside it holds no flag (WadingFloatGoal). */
    static final class BreatheGoal extends Goal {
        final CompanionEntity c;
        BreatheGoal(CompanionEntity c) { this.c = c; setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }
        @Override public boolean canUse() { return c.breath.canUse(); }
        @Override public boolean canContinueToUse() { return c.breath.canContinue(); }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void start() { c.breath.begin(); }
        @Override public void tick() { c.breath.tick(); }
        @Override public void stop() { c.breath.end(); }
    }

    /** In the dragon's breath or near its edge: the work waits while he walks out of it (CompanionDragonBreath). */
    static final class DragonBreathGoal extends Goal {
        final CompanionEntity c;
        DragonBreathGoal(CompanionEntity c) { this.c = c; setFlags(EnumSet.of(Flag.MOVE, Flag.JUMP)); }
        @Override public boolean canUse() { return c.dragonBreath.canUse(); }
        @Override public boolean canContinueToUse() { return c.dragonBreath.canContinue(); }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void start() { c.dragonBreath.begin(); }
        @Override public void tick() { c.dragonBreath.tick(); }
        @Override public void stop() { c.dragonBreath.end(); }
    }

    static final class RoamGoal extends Goal {
        final CompanionEntity c;
        private int nextAttempt;
        private static final int JOKE_WALK_LIMIT = 20 * 30;
        private int jokeWalkStarted = -1, jokeRetryAt;
        // The places picked for a walk, kept while the search to them goes on (a new pick would be a new search, never finished).
        private Set<BlockPos> picked, pickedNear;
        RoamGoal(CompanionEntity c) { this.c = c; setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }
        @Override public boolean canUse() { return c.roaming && c.inventoryViewers == 0; }
        @Override public boolean canContinueToUse() { return canUse(); }
        @Override public void start() { nextAttempt = 0; picked = pickedNear = null; }
        @Override public void tick() {
            if (!(c.level() instanceof ServerLevel serverLevel)) return;
            if (!c.onGround() && !c.isInWater()) return;
            // Following already brings him within earshot. A free walk can instead take him farther away.
            if (c.tickCount >= jokeRetryAt && c.social.approachForJoke()) {
                if (jokeWalkStarted < 0) {
                    c.getNavigation().stop();
                    picked = pickedNear = null;
                    jokeWalkStarted = c.tickCount;
                }
                var step = c.work.route.follow(c.getOwnerPlayer().blockPosition(), FollowPlayerGoal.FOLLOW_NEAR);
                if (step == CompanionTravel.Step.WALKING && c.tickCount - jokeWalkStarted < JOKE_WALK_LIMIT) return;
                // An unreachable or constantly moving listener must not turn a stroll into a permanent chase.
                if (step != CompanionTravel.Step.NEAR) jokeRetryAt = c.tickCount + JOKE_WALK_LIMIT;
            }
            if (jokeWalkStarted >= 0) {
                stop();
                nextAttempt = c.tickCount + 60;
            }
            if (!c.getNavigation().isDone() && !c.getNavigation().isStuck()) return;
            if (c.tickCount < nextAttempt) return;
            nextAttempt = c.tickCount + 60;
            if (c.roamOrigin == null) c.roamOrigin = c.blockPosition();
            if (picked != null) { walkTo(picked, pickedNear); return; }
            Set<BlockPos> destinations = new HashSet<>();
            Set<BlockPos> nearbyDestinations = new HashSet<>();
            double preferredDistance = Math.max(8.0D, c.searchRadius * 0.7D);
            for (int attempt = 0; attempt < 12; attempt++) {
                int x = c.roamOrigin.getX() + c.getRandom().nextInt(c.searchRadius * 2 + 1) - c.searchRadius;
                int z = c.roamOrigin.getZ() + c.getRandom().nextInt(c.searchRadius * 2 + 1) - c.searchRadius;
                if (serverLevel.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) continue;
                BlockPos feet = findStandingPosition(serverLevel, x, z);
                if (feet == null) continue;
                if (feet.distSqr(c.blockPosition()) < 64 || feet.distSqr(c.roamOrigin) > (double) c.searchRadius * c.searchRadius) continue;
                nearbyDestinations.add(feet);
                if (feet.distSqr(c.blockPosition()) >= preferredDistance * preferredDistance) destinations.add(feet);
            }
            walkTo(destinations, nearbyDestinations);
        }

        private void walkTo(Set<BlockPos> destinations, Set<BlockPos> nearbyDestinations) {
            int busy = c.work.route.busyAnswers();
            Path path = c.work.route.toCells(destinations);
            if (path == null) path = c.work.route.toCells(nearbyDestinations);
            boolean searching = path == null && c.work.route.busyAnswers() != busy;
            picked = searching ? destinations : null; pickedNear = searching ? nearbyDestinations : null;
            if (searching) nextAttempt = c.tickCount + 1;
            if (path != null) c.work.route.walk(path, 0.9D);
        }

        private BlockPos findStandingPosition(ServerLevel serverLevel, int x, int z) {
            // Prefer the current ground level. A heightmap can point to an inaccessible
            // tree canopy or a roof while there is a perfectly walkable route underneath.
            for (int dy = 0; dy <= 12; dy++) {
                BlockPos above = new BlockPos(x, c.blockPosition().getY() + dy, z);
                if (isWalkable(serverLevel, above)) return above;
                if (dy > 0) {
                    BlockPos below = new BlockPos(x, c.blockPosition().getY() - dy, z);
                    if (isWalkable(serverLevel, below)) return below;
                }
            }
            return null;
        }

        private boolean isWalkable(ServerLevel serverLevel, BlockPos feet) {
            return serverLevel.getFluidState(feet).isEmpty() && serverLevel.getFluidState(feet.above()).isEmpty()
                    && serverLevel.getBlockState(feet.below()).isFaceSturdy(serverLevel, feet.below(), Direction.UP)
                    && serverLevel.getBlockState(feet).getCollisionShape(serverLevel, feet).isEmpty()
                    && serverLevel.getBlockState(feet.above()).getCollisionShape(serverLevel, feet.above()).isEmpty();
        }
        @Override public void stop() {
            if (jokeWalkStarted >= 0) c.travel().reset();
            jokeWalkStarted = -1;
            c.getNavigation().stop();
        }
    }

    static final class FollowPlayerGoal extends Goal {
        private final CompanionEntity companion;
        private ServerPlayer owner;

        FollowPlayerGoal(CompanionEntity companion) {
            this.companion = companion;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            if (companion.horse.isRiding() || companion.autonomy.staysAtWork() || CompanionLavaByEar.of(companion).stays() || (!companion.following && !companion.protecting) || companion.inventoryViewers > 0 || companion.ownerId == null || !(companion.level() instanceof ServerLevel serverLevel)
                    || companion.temporaryBridge.isRecovering() || companion.temporaryDescent.isRecovering() || companion.recovery.heldOff()) {
                return false;
            }
            owner = serverLevel.getServer().getPlayerList().getPlayer(companion.ownerId);
            if (owner == null || owner.level() != companion.level()) return false;
            double distance = companion.distanceToSqr(owner);
            double stopDistance = companion.protecting ? 6.25 : 16;
            if (distance <= stopDistance) resumeAfterTreeDescent = false;
            // Near him again (the following ends at four blocks, or was interrupted before): the next time he is out of reach is a new occasion to say so.
            if (distance <= 16) toldAbout = null;
            // The player in a boat with a seat for him: over to it from any distance, till he is in (CompanionBoatRide).
            return distance > (companion.protecting ? 16 : 64) || companion.social.approachForJoke()
                    || companion.boatRide.boatToJoin(owner) != null
                    || companion.treeDescent.abovePlayerOnColumn(owner)
                    || resumeAfterTreeDescent || companion.boatRide.catchingUp() && distance > stopDistance
                    || companion.equipment.gifts.holdsFor(owner);
        }

        @Override public void start() {
            resumeAfterTreeDescent = false;
            if (companion.boatRide.catchingUp()) waitingFor = null;
        }

        @Override
        public boolean canContinueToUse() {
            return !companion.autonomy.staysAtWork() && (companion.following || companion.protecting) && companion.inventoryViewers == 0 && owner != null && owner.isAlive()
                    && !companion.temporaryBridge.isRecovering() && !companion.temporaryDescent.isRecovering() && !companion.recovery.heldOff()
                    && owner.level() == companion.level() && (companion.distanceToSqr(owner) > (companion.protecting ? 6.25 : 16.0D)
                    || companion.onClimbable() && !companion.onGround() || companion.boatRide.boatToJoin(owner) != null
                    || companion.treeDescent.abovePlayerOnColumn(owner) || companion.equipment.gifts.holdsFor(owner));
        }

        @Override
        public void tick() {
            if (owner == null) return;
            companion.travel().watch(owner);
            // The eyes follow the bond (CompanionGaze, owner 29.10): on the player while it is warm, past his shoulder while he is
            // only wary, and left to themselves once it is bad.
            switch (CompanionGaze.eyesFor(companion.gazeBondScore())) {
                case AT_PLAYER -> companion.getLookControl().setLookAt(owner, 20.0F, 30.0F);
                case PAST_PLAYER -> {
                    var past = CompanionGaze.past(companion, owner);
                    companion.getLookControl().setLookAt(past.x, past.y, past.z);
                }
                // The eyes rest on the ground ahead, not on the player (CompanionGaze, owner 29.10).
                case DOWN -> {
                    var ground = CompanionGaze.groundAhead(companion);
                    companion.getLookControl().setLookAt(ground.x, ground.y, ground.z);
                }
            }
            // A tool to give back to a player a few steps off: that walk instead, plain and shorter than the following's (ticket 77).
            if (companion.equipment.gifts.holdsFor(owner)) {
                if (travelling) { companion.travel().reset(); travelling = false; }
                companion.equipment.gifts.walkBack(owner);
                return;
            }
            // Like a player who lost sight of a friend: on foot, in legs round walls and over ridges, as far as the way goes and with
            // no time limit while he is in this world; never a teleport (marathon 23.10). With no way, he says so once and waits
            // where he stands until the player moves, then tries again.
            if (waitingFor != null) {
                // Blocks given for a bridge over lava (he asked for them, CompanionLava.noWayLine) are a new chance too, and so is a flame gone out in the way.
                if (owner.blockPosition().distSqr(waitingFor) < 9 && CompanionLava.plugsCarried(companion) <= waitingPlugs && !nav().flameOut(waitingFlames)) return;
                waitingFor = null;
            }
            if (companion.level().getGameTime() < retryAt) return;
            if (!companion.onGround() && !companion.isInWater()) return;
            // The player in the dragon's breath: no farther than its edge (CompanionDragonBreath).
            BlockPos meet = companion.dragonBreath.meetingPoint(owner, true);
            if (meet == null) { companion.getNavigation().stop(); return; }
            boolean edge = !meet.equals(owner.blockPosition());
            var step = companion.work.route.follow(meet, FOLLOW_NEAR, owner.isSprinting());
            if (step == CompanionTravel.Step.WALKING) {
                travelling = true;
                // A whole route to him exists again: the next time there is none is a new occasion to say so.
                if (companion.travel().onRoute()) toldAbout = null;
                return;
            }
            travelling = false;
            companion.travel().reset();
            if (step == CompanionTravel.Step.FAILED) {
                companion.getNavigation().stop();
                // The breath walls the way off only while it lasts: tried again in two seconds, without a word.
                if (edge || companion.dragonBreath.onTheWay(owner.blockPosition())) { retryAt = companion.level().getGameTime() + 40; return; }
                if (companion.treeDescent.request(owner)) {
                    // Finish the original walk even if the landing puts him inside its ordinary start radius.
                    resumeAfterTreeDescent = true;
                    return;
                }
                waitingFor = owner.blockPosition();
                waitingPlugs = CompanionLava.plugsCarried(companion);
                // Told only where the route search sees there is no way, once per place of the player; a stuck walk is the
                // self-rescue's, silently (not «no way»), and is tried anew in a few seconds.
                Boolean none = companion.work.route.noWay(owner.blockPosition());
                // Not known yet (the search goes by the shares of the ticks): asked again next tick.
                if (none == null) { waitingFor = null; retryAt = companion.level().getGameTime() + 1; }
                else if (none) {
                    // Not to a player falling, flying or swimming; again only to one standing at a new place, and a minute after the
                    // last time at the soonest: a falling one moves every tick (skyblock probe: 24 lines in 3 s), and one pacing by
                    // the lava came within four blocks and left again, each time a new occasion (issue #263: 8+ lines in a row).
                    long now = companion.level().getGameTime();
                    // Flames go out one by one: a search for each, but no more often than every two seconds.
                    waitingFlames = nav().flames();
                    if (!waitingFlames.isEmpty()) retryAt = now + 40;
                    boolean passing = owner.fallDistance > 1 || owner.isFallFlying() || owner.getAbilities().flying || owner.isSwimming();
                    // Not waited for at a place he passes through: a fall ends within three blocks of its last place, and the wait
                    // would keep the landing unsaid. Asked again in a second instead.
                    if (passing) { waitingFor = null; retryAt = now + 20; }
                    else if (companion.recovery.bridgeSpeaks()) { waitingFor = null; retryAt = now + 100; }
                    else if (now - toldAt >= 1200 && (toldAbout == null || owner.onGround() && toldAbout.distSqr(owner.blockPosition()) >= 9)) {
                        toldAbout = owner.blockPosition(); toldAt = now;
                        if (CompanionLava.digsPlugs(companion, owner)) return;
                        companion.autonomySay(CompanionLava.noWayLine(companion, owner), companion.hasActiveWorkOrder());
                    }
                } else { waitingFor = null; retryAt = companion.level().getGameTime() + 100; }
            } else toldAbout = null;
        }

        @Override
        public void stop() {
            // Ended within the goal's own stop distance: the walk arrived (told NEAR), else it was dropped.
            if (travelling) {
                if (owner != null && companion.distanceToSqr(owner) <= (companion.protecting ? 6.25 : 16.0D)) companion.travel().arrived(); else companion.travel().reset();
                travelling = false;
            }
            owner = null; waitingFor = null;
            companion.getNavigation().stop();
        }
        private boolean travelling;
        private boolean resumeAfterTreeDescent;
        // Where the player stood when he was told there is no way: kept while the goal is interrupted (self-rescue, pickup, fight, inventory).
        private BlockPos toldAbout;
        private long toldAt = -1200;
        private long retryAt;
        // Where the player was when there was no way to him; he waits until the player is elsewhere.
        private BlockPos waitingFor;
        private int waitingPlugs;
        private it.unimi.dsi.fastutil.longs.LongSet waitingFlames = it.unimi.dsi.fastutil.longs.LongSets.EMPTY_SET;
        private CompanionNavigation nav() { return (CompanionNavigation)companion.getNavigation(); }
        private static final int FOLLOW_NEAR = 3;
    }
}
