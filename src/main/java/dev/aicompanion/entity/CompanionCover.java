package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Shot at by what he can reach neither with the blade nor with a bow (a blaze over the spawner, a skeleton on a cliff), he goes where
 * it does not see him, as a player steps behind a corner, and waits there a while (#265, stream 29.11: he stood in the fire and ate).
 * Once a shooter comes within reach, the fight is the melee goal's again. Eating goes on meanwhile, as in any fight. Of several shooters
 * (blazes about a spawner) he hides from all that hit him lately (CompanionShooters), not from the last one only. With nothing to
 * hide behind he steps back, farther from them; a hunt that stays under such fire is given up (CompanionHunting.underFire).
 * Hurt by blazes that keep coming, with nothing left to eat, he hides from those in his reach as well, till he is fit or fed ({@link #spent}).
 */
final class CompanionCover extends Goal {
    /** How far about him cover is looked for (blocks across, blocks up and down). */
    private static final int ACROSS = 8, UPDOWN = 2;
    /** The nearest hidden cells the way is searched to. */
    private static final int CELLS = 24;
    /** A hit this many ticks old still sends him to cover; a way is looked for again this often. */
    private static final int HIT_FRESH = 30, AGAIN = 10;
    /** How long he stays hidden after the last hit, and the longest run to the cover (ticks). */
    private static final int HOLD = 100, RUN = 100;
    /** How long a shooter found out of reach is believed to stay so (ticks). */
    private static final int BEYOND = 40;
    /** The standable cells about him whose sight lines are cast at most (open ground has hundreds, none hidden), and the busy answers retried at once. */
    private static final int CAST_CELLS = 160, RETRIES = 3;
    /**
     * A shooter that has moved this far (blocks squared) from where the cells were found, or this far from where it was found out of reach,
     * is not the same one; a bobbing blaze is. He too may move so far (squared) from where the cells were found. Ceiling: a cell at the edge
     * of a shadow may be seen after a shift of three blocks; a hit in the cover re-plans anyway.
     */
    private static final int SHOOTER_SHIFT = 9, BEYOND_SHIFT = 4, HIS_SHIFT = 4;
    /** How long a cell where he was hit in the cover is not taken again (ticks), and how many such cells are kept. */
    private static final int SPOILED = 200, SPOILED_MAX = 8;
    /** A step back with nothing to hide behind is worth this many blocks farther from the nearest shooter at least. */
    private static final int BACK = 3;
    /** A blow from a cell's middle is counted on to this far, a little short of his reach: he stands anywhere in the cell. */
    private static final double STRIKE = 2.8;
    /** The path being walked is the step back with nothing to hide behind. */
    private boolean steppingBack;

    private final CompanionEntity c;
    private final CompanionExtinguish extinguish;
    private long lookedAt = Long.MIN_VALUE / 2, begun, nextCheck;
    private int retries, retryShot;
    /** The tick of the last shot of a shooter that hit him: he holds the cover by these, not by any hurt. */
    private int shotAt, shotSeen, hurtSeen;
    private Path path;
    /** The shooters he hides from, the newest first. */
    private List<LivingEntity> hiding = List.of();
    /** The shooters last found out of his reach: where they were then, and till when that is believed. */
    private record Beyond(BlockPos at, long until) {}
    private final Map<LivingEntity, Beyond> beyond = new HashMap<>();
    /** The hidden cells last found, kept while the shooters and he have not moved far (a scan is 17x5x17 cells and sight lines). */
    private Set<BlockPos> cached = Set.of();
    private List<LivingEntity> cachedFor = List.of();
    private List<Vec3> cachedEyes = List.of();
    private BlockPos cachedAt = BlockPos.ZERO;
    private long cachedUntil;
    /** Cells where he was hit in the cover: it did not hide him there, whatever the sight lines say. */
    private final Map<BlockPos, Long> spoiled = new HashMap<>();
    private BlockPos end;
    private long until;
    /** Out of the fight for want of food: down to this health he goes, at this one he is back in it (as a hunt's retreat, CompanionHunting). */
    private static final float SPENT = 10, FIT = 16;
    /** How far about him such blazes count and how many of them, food lying this near is fetched, the pause before the word about it is said again (ticks). */
    private static final int BLAZES = 16, BLAZES_MAX = 8, FOOD = 5, TOLD_AGAIN = CompanionEating.HUNGRY_PAUSE;
    /** Following the player: this far from him he leaves the cover to go after him, and hides again only this near; a place to hide in, and one to step back to, is no farther from him than {@link #HIDE_NEAR}. */
    private static final double LEFT_BEHIND = 18, CAUGHT_UP = 8, HIDE_NEAR = 14;
    private boolean spent;
    private long toldAt = Long.MIN_VALUE / 2, nextSpent;
    /** Going after the player, who has gone on; nothing hides him from all of them, the nearer half is asked next; the search is not over, it is asked again at once. */
    private boolean catchingUp, half, unanswered;
    /** The blazes that saw him or were after him since he was spent: hidden from them, he still is. The food lying about that he has gone for already. */
    private final Set<LivingEntity> known = new java.util.LinkedHashSet<>();
    private final Set<Integer> fetched = new HashSet<>();

    CompanionCover(CompanionEntity c, CompanionExtinguish extinguish) {
        this.c = c; this.extinguish = extinguish;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
        c.waterBucket.shooters.way = this::wayAnew;
    }

    /** Whether he gets to a shooter marked beyond reach (CompanionShooters.keptFrom); null when that cannot be told now. */
    private Boolean wayAnew(LivingEntity from) {
        // At rest after a retreat he goes for one he can walk to (CompanionExpeditionFight.metAtRest): no mark is kept up then.
        if (c.work.expedition.fight.resting()) return true;
        int busy = c.work.route.busyAnswers();
        if (reaches(from)) return true;
        return canSearch() && c.work.route.busyAnswers() == busy ? false : null;
    }

    @Override public boolean canUse() {
        if (!(c.level() instanceof ServerLevel level) || c.isPassenger() || c.isInWater() || !c.waterBucket.coverOn || c.bodyguard.active() || !canSearch()) return false;
        long now = level.getGameTime();
        if (now - lookedAt >= AGAIN && now >= nextSpent) {
            if (spent = spent(level)) return hides(level, now);
            nextSpent = now + AGAIN;
        }
        if (c.tickCount - c.waterBucket.shooters.tick() > HIT_FRESH || now - lookedAt < AGAIN) return false;
        // By the shots noted when they hit: a fire tick or a burning floor has replaced the game's last damage source long before a way is found.
        List<LivingEntity> fresh = c.waterBucket.shooters.within(HIT_FRESH);
        // A monster at his side is the melee goal's: the next shot does not take him out of that fight.
        if (fresh.isEmpty() || c.combat.footwork.inReach(level) != null) return false;
        LivingEntity first = fresh.get(0);
        // Set before the way to it is asked: a reachable shooter is not searched for again every tick.
        lookedAt = now;
        if (answers(first)) return false;
        c.work.hunting.underFire();
        // The others that hit him lately and that he cannot reach: the cell must be hidden from them too, else he shuttles between two blazes.
        List<LivingEntity> from = new ArrayList<>(List.of(first));
        for (LivingEntity other : c.waterBucket.shooters.within(HOLD)) if (other != first && !reaches(other)) from.add(other);
        if (!c.work.expedition.fight.resting()) for (LivingEntity shooter : from) c.waterBucket.shooters.outOfReach(shooter, HOLD);
        if (!c.work.expedition.fight.resting()) markNeighbours(level, first, from);
        Set<BlockPos> cells = hidden(level, from);
        int busy = c.work.route.busyAnswers();
        path = cells.isEmpty() ? null : c.work.route.toCells(cells);
        steppingBack = false;
        // A search not finished in its tick goes on in the next one: asked again then, not after the pause.
        if (path == null && c.work.route.busyAnswers() != busy) retrySoon(now);
        else if (path == null && !playerUnderBlows(from)) steppingBack = (path = back(level, from, Double.MAX_VALUE)) != null;
        if (path == null) return false;
        retries = 0;
        hiding = List.copyOf(from);
        return true;
    }

    /**
     * Badly hurt, nothing to eat, and blazes that keep coming (a spawner by, or two of them and more): he fought them to his death once the
     * meat was gone (ticket 413). Not from a single blaze with no spawner by, not at an order (one to fight ends by itself, CompanionHunting.retreat),
     * not from a player who is struck and badly hurt himself, and not when the player he follows has gone on.
     */
    private boolean spent(ServerLevel level) {
        boolean hides = c.getHealth() <= (spent ? FIT - .5F : SPENT) && !c.work.isActive() && !CompanionEating.hasMeal(c) && !leftBehind(level) && !playerInTrouble();
        if (hides) {
            int blazes = blazes(level).size();
            hides = blazes > 1 || blazes == 1 && c.work.hunting.bySpawner();
        }
        if (!hides) { known.clear(); fetched.clear(); half = false; }
        return hides;
    }

    private boolean leftBehind(ServerLevel level) {
        var player = c.getOwnerPlayer();
        if (player == null || !follows()) return catchingUp = false;
        return catchingUp = player.level() != level || c.distanceToSqr(player) > (catchingUp ? CAUGHT_UP * CAUGHT_UP : LEFT_BEHIND * LEFT_BEHIND);
    }

    private boolean follows() { return c.isFollowing() || c.isProtecting(); }

    private boolean playerInTrouble() {
        var player = c.getOwnerPlayer();
        return player != null && player.getHealth() <= player.getMaxHealth() / 2 && player.getLastHurtByMob() != null && player.tickCount - player.getLastHurtByMobTimestamp() <= HOLD;
    }

    /** The blazes about him that see him, are after him or shot him lately, and those that did so before he hid. One walled in is none of them. */
    private List<LivingEntity> blazes(ServerLevel level) {
        known.removeIf(blaze -> !blaze.isAlive() || blaze.distanceToSqr(c) > BLAZES * BLAZES);
        List<LivingEntity> shots = c.waterBucket.shooters.within(HOLD);
        for (var blaze : level.getEntitiesOfClass(net.minecraft.world.entity.monster.Blaze.class, c.getBoundingBox().inflate(BLAZES), LivingEntity::isAlive))
            if (known.size() < BLAZES_MAX && !known.contains(blaze) && blaze.distanceToSqr(c) <= BLAZES * BLAZES
                    && (blaze.getTarget() == c || shots.contains(blaze) || c.hasLineOfSight(blaze))) known.add(blaze);
        return List.copyOf(known);
    }

    /**
     * To food lying by, else out of the sight of them all, else (asked in another tick, a scan is dear) of the nearer half; with nothing to hide
     * behind, farther from them; with neither he fights on.
     */
    private boolean hides(ServerLevel level, long now) {
        lookedAt = now;
        unanswered = steppingBack = false;
        List<LivingEntity> from = blazes(level);
        int busy = c.work.route.busyAnswers();
        path = toFood(level);
        if (path == null) {
            if (half) from = from.stream().sorted(Comparator.comparingDouble(c::distanceToSqr)).limit((from.size() + 1) / 2).toList();
            Set<BlockPos> cells = nearPlayer(hidden(level, from));
            path = cells.isEmpty() ? null : c.work.route.toCells(cells);
            if (path == null && c.work.route.busyAnswers() != busy) { unanswered = true; retrySoon(now); return false; }
            if (path == null && !half && from.size() > 1) { half = unanswered = true; lookedAt = now - AGAIN; return false; }
            half = false;
            if (path == null) steppingBack = (path = back(level, from, follows() ? HIDE_NEAR : Double.MAX_VALUE)) != null;
        }
        // Nothing found: not looked for again for a second and a half.
        if (path == null) { lookedAt = now + 2 * AGAIN; return false; }
        hiding = List.copyOf(from);
        if (now - toldAt >= TOLD_AGAIN && c.talksOnOwn()) {
            toldAt = now;
            c.meals.toldHungry(level);
            c.autonomySay(c.work.hunting.bySpawner() ? "Еда кончилась, отхожу от ифритов. Дай поесть или сломай спавнер." : "Еда кончилась, отхожу от ифритов. Дай поесть.");
        }
        return true;
    }

    /** The way to food lying a few steps off, thrown to him or not: gone for once each. */
    private Path toFood(ServerLevel level) {
        for (var item : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, c.getBoundingBox().inflate(FOOD, 2, FOOD),
                item -> !fetched.contains(item.getId()) && item.onGround() && !item.hasPickUpDelay() && CompanionEating.safeFood(item.getItem()) && c.loot.isLoose(item) && c.loot.hasRoomFor(item))) {
            int busy = c.work.route.busyAnswers();
            Path way = c.work.route.toCells(Set.of(item.blockPosition()));
            if (way != null || c.work.route.busyAnswers() == busy) fetched.add(item.getId());
            if (way != null) return way;
        }
        return null;
    }

    /** Of these cells, the ones not too far from the player he follows. */
    private Set<BlockPos> nearPlayer(Set<BlockPos> cells) {
        var player = c.getOwnerPlayer();
        if (player == null || !follows()) return cells;
        Set<BlockPos> near = new HashSet<>(cells);
        near.removeIf(cell -> player.distanceToSqr(cell.getBottomCenter()) > HIDE_NEAR * HIDE_NEAR);
        return near;
    }

    /**
     * A blaze beside the one that shoots has not hit him yet, and a hunt would walk at it under the fire of both: held back too, till
     * asked whether he gets to it. Not asked here: several way searches in one tick are a lag.
     */
    private void markNeighbours(ServerLevel level, LivingEntity first, List<LivingEntity> from) {
        var near = level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class, first.getBoundingBox().inflate(16),
                other -> other.isAlive() && other.getType() == first.getType() && !from.contains(other));
        for (var other : near.subList(0, Math.min(near.size(), CompanionShooters.MAX))) c.waterBucket.shooters.suspect(other);
    }

    @Override public boolean canContinueToUse() {
        if (!c.waterBucket.coverOn || c.level().getGameTime() >= until || !anyAlive()) return false;
        // A fireball that missed him lit his cell: out of the fire first, a cover is looked for again from there.
        if (c.level() instanceof ServerLevel level && extinguish.inFlames(level)) return false;
        if (spent) return staysHidden();
        // A blow of something at his side (a zombie that came after him) is the melee goal's: the cover gives way at once.
        // Goals are asked every second tick: a blow is told by its tick changing, not by being a tick or two old (it was missed half the time).
        if (c.lastHurtTick != hurtSeen) {
            hurtSeen = c.lastHurtTick;
            DamageSource source = c.getLastDamageSource();
            // Fire, poison, a fall, lava have no one behind them: they neither give the cover up nor hold it. Only a blow of a mob does.
            if (source != null && source.getDirectEntity() instanceof LivingEntity) return false;
        }
        // A shot of a mob, noted when it hit (the last damage source may be fire by now). Hit again in the cover, or by one he did not hide from:
        // the cells hidden from those are not hidden from this one or were not hidden at all, a way is looked for anew from all of them.
        if (c.waterBucket.shooters.tick() != shotSeen) {
            shotSeen = shotAt = c.waterBucket.shooters.tick();
            LivingEntity by = c.waterBucket.shooters.latest();
            boolean inCover = c.blockPosition().distSqr(end) <= 2;
            if (inCover || by == null || !hiding.contains(by)) {
                spoil(inCover);
                return false;
            }
        }
        // Come within his reach, a shooter is fought; and on fire with water to run to, the run is the extinguish goal's (equal rank, it cannot
        // interrupt this one). Asked once a second by the game clock: goals are asked every second tick, a tick modulo is missed for half the ids.
        long now = c.level().getGameTime();
        if (now >= nextCheck) {
            nextCheck = now + 20;
            if (c.level() instanceof ServerLevel level && extinguish.wouldRun(level)) return false;
            for (LivingEntity from : hiding) if (from.isAlive() && reaches(from)) return false;
            // One at his side that has not struck him yet (a zombie come up while he walks or hides) is the melee goal's too.
            if (c.level() instanceof ServerLevel level && c.combat.footwork.inReach(level) != null) return false;
            // The player is struck by one he can get to: a step back over the open floor gives way to that fight.
            if (steppingBack && playerUnderBlows(hiding)) return false;
        }
        // On the way he goes on while he is shot at; in the cover he waits a while after the last shot.
        return c.tickCount - shotAt < HOLD;
    }

    /** Fit, fed or needed, he comes out; found by one of them (or a newcomer), he looks for another place. */
    private boolean staysHidden() {
        long now = c.level().getGameTime();
        if (now < nextCheck || !(c.level() instanceof ServerLevel level)) return true;
        nextCheck = now + 20;
        if (extinguish.wouldRun(level) || !(spent = spent(level))) return false;
        until = now + RUN + HOLD;
        if (!c.work.route.legOver()) return true;
        boolean found = unanswered;
        // Stepped back with nothing to hide behind he is in their sight anyway: he stays till he is shot at there.
        if (steppingBack) found |= c.waterBucket.shooters.tick() != shotSeen;
        else for (LivingEntity blaze : blazes(level)) found |= c.hasLineOfSight(blaze);
        // Food thrown to him where he hides, or found there by a blaze: straight on to the next place, let go of, his legs would take him to the player among them.
        Path food = found ? null : toFood(level);
        if (!found && food == null) return true;
        if (food != null) path = food;
        else {
            if (c.waterBucket.shooters.tick() != shotSeen) spoil(true);
            shotSeen = c.waterBucket.shooters.tick();
            if (!hides(level, now)) { nextCheck = now + 2; return unanswered; }
        }
        end = path.getTarget();
        c.work.route.walk(path);
        return true;
    }

    @Override public boolean requiresUpdateEveryTick() { return true; }

    @Override public void start() {
        end = path.getTarget();
        shotAt = shotSeen = c.waterBucket.shooters.tick();
        hurtSeen = c.lastHurtTick;
        begun = c.level().getGameTime();
        until = c.level().getGameTime() + RUN + HOLD;
        nextCheck = begun + 20;
        c.work.route.walk(path);
        // Standing hidden is no walk that got stuck: the route's self-rescue does not dig or pillar him out of it (CompanionRecovery).
        c.movementIntent(null);
        dev.aicompanion.CompanionDiagnostics.event(c.diagnosticTrace(), "cover_run", "at", c.blockPosition().toShortString(),
                "to", end.toShortString(), "shooter", hiding.get(0).getType().toShortString(), "shooters", hiding.size(), "health", c.getHealth());
    }

    @Override public void tick() {
        if (c.work.route.legOver() && !c.blockPosition().equals(end)) c.getMoveControl().setWantedPosition(end.getX() + .5, end.getY(), end.getZ() + .5, 1);
        // One that has come after him is struck from where he is, not gone for.
        LivingEntity onHim = spent && c.level() instanceof ServerLevel level ? c.combat.footwork.inReach(level) : null;
        if (onHim != null) { c.getLookControl().setLookAt(onHim); c.selectWeaponForCombat(); c.combat.strike(onHim); return; }
        for (LivingEntity from : hiding) if (from.isAlive()) { c.getLookControl().setLookAt(from); break; }
    }

    @Override public void stop() {
        c.getNavigation().stop();
        path = null;
        for (LivingEntity from : hiding) c.waterBucket.shooters.stillOutOfReach(from, 2 * HOLD);
        hiding = List.of();
        // The time in the cover is not the order's: its deadline moves by it, as for the creeper guard.
        c.work.credit(c.level().getGameTime() - begun);
        // A way is looked for anew no sooner than the pause after.
        lookedAt = Math.max(lookedAt, c.level().getGameTime());
    }

    /** The player was struck lately by a foe he can get to, not one of those he keeps away from. */
    private boolean playerUnderBlows(List<LivingEntity> from) {
        var player = c.getOwnerPlayer();
        if (player == null || player.tickCount - player.getLastHurtByMobTimestamp() > HOLD) return false;
        LivingEntity by = player.getLastHurtByMob();
        return by != null && by.isAlive() && !from.contains(by) && c.combat.fairTarget(by, true) && reaches(by);
    }

    private boolean anyAlive() {
        for (LivingEntity from : hiding) if (from.isAlive()) return true;
        return false;
    }

    /** Hit in the cover: that cell and its neighbours did not hide him, and the cells found are not believed again. */
    private void spoil(boolean inCover) {
        cachedUntil = 0;
        if (!inCover) return;
        long now = c.level().getGameTime();
        spoiled.values().removeIf(till -> till <= now);
        if (spoiled.size() > SPOILED_MAX - 2) spoiled.clear();
        spoiled.put(end, now + SPOILED);
        spoiled.put(c.blockPosition(), now + SPOILED);
    }

    private boolean spoiledNear(BlockPos cell) {
        if (spoiled.isEmpty()) return false;
        long now = c.level().getGameTime();
        for (var entry : spoiled.entrySet()) if (entry.getValue() > now && entry.getKey().distSqr(cell) <= 2) return true;
        return false;
    }

    /** A busy answer is asked again in the next tick, but only a few times for one hit: not every goal tick for the rest of the fight. */
    private void retrySoon(long now) {
        if (retryShot != c.waterBucket.shooters.tick()) { retryShot = c.waterBucket.shooters.tick(); retries = 0; }
        lookedAt = ++retries <= RETRIES ? now - AGAIN : now;
    }

    /** The game gives no way to a mob in the air (PathNavigation.canUpdatePath): a blow that knocks him up shuts the search for a few ticks. */
    private boolean canSearch() { return c.onGround() || c.onClimbable() || c.isInWaterOrBubble() || c.isInLava(); }

    /** He can answer it himself, or cannot tell yet: a way search not finished in its tick is no answer that he cannot. */
    private boolean answers(LivingEntity from) {
        int busy = c.work.route.busyAnswers();
        if (reaches(from)) return true;
        if (c.work.route.busyAnswers() == busy) return false;
        retrySoon(c.level().getGameTime());
        return true;
    }

    /** His bow takes it, his blade reaches it (from the eyes, as far as a block's width: a blaze three blocks over his head is not), or his way leads to it. */
    private boolean reaches(LivingEntity from) {
        boolean found = reachesNow(from);
        if (found) c.waterBucket.shooters.inReach(from);
        return found;
    }

    private boolean reachesNow(LivingEntity from) {
        if (c.archery.wouldShoot(from) || c.isWithinMeleeAttackRange(from)) return true;
        // Resting after a retreat he hides from one he could walk to as well: he goes for it only where nothing hides him (CompanionExpeditionFight.metAtRest).
        if (c.work.expedition.fight.resting()) return false;
        long now = c.level().getGameTime();
        Beyond known = beyond.get(from);
        if (known != null && now < known.until && from.blockPosition().distSqr(known.at) <= BEYOND_SHIFT) return false;
        // Knocked up by the very arrow, he is in the air and no way can be searched: that is no "cannot reach", and is not remembered as one.
        if (!canSearch()) return false;
        int busy = c.work.route.busyAnswers();
        if (c.work.route.toCells(Set.of(from.blockPosition()), 1) != null) return true;
        // A skeleton on a low pillar, a blaze two blocks over the floor: no way to its own cell, and the blade takes it from beside.
        Set<BlockPos> beside = strikingCells(from);
        if (!beside.isEmpty() && c.work.route.toCells(beside) != null) return true;
        // Found out of reach: a search to a foe in the air is a long one, and it is not run again for a while.
        if (c.work.route.busyAnswers() == busy) {
            if (beyond.size() >= 2 * CompanionShooters.MAX) beyond.clear();
            beyond.put(from, new Beyond(from.blockPosition(), now + BEYOND));
        }
        return false;
    }

    /** The standable cells round it from whose middle his blade reaches it, with nothing between. */
    private Set<BlockPos> strikingCells(LivingEntity from) {
        if (!(c.level() instanceof ServerLevel level)) return Set.of();
        var box = from.getBoundingBox();
        BlockPos at = from.blockPosition();
        Set<BlockPos> cells = new HashSet<>();
        for (BlockPos cell : BlockPos.betweenClosed(at.offset(-2, -4, -2), at.offset(2, 1, 2))) {
            Vec3 eye = new Vec3(cell.getX() + .5, cell.getY() + c.getEyeHeight(), cell.getZ() + .5);
            if (box.distanceToSqr(eye) <= STRIKE * STRIKE && CompanionExtinguish.standable(level, cell)
                    && level.clip(new ClipContext(eye, box.getCenter(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, c)).getType() == HitResult.Type.MISS)
                cells.add(cell.immutable());
        }
        // Not its own cell, asked already: a part way still walked there (the melee run) answers any set of cells with it (CompanionNavigation.search).
        cells.remove(at);
        Set<BlockPos> under = ((CompanionNavigation)c.getNavigation()).cellsOf(at);
        if (under != null) cells.removeAll(under);
        return cells;
    }

    /** Standable cells about him that no shooter's eyes see even with his body's width, the nearest first. */
    private Set<BlockPos> hidden(ServerLevel level, List<LivingEntity> from) {
        BlockPos at = c.blockPosition();
        long now = level.getGameTime();
        if (now < cachedUntil && from.equals(cachedFor) && at.distSqr(cachedAt) <= HIS_SHIFT && stayed(from)) return cached;
        List<Vec3> eyes = new ArrayList<>(from.size());
        for (LivingEntity shooter : from) eyes.add(shooter.getEyePosition());
        cached = scan(level, from, eyes, at);
        cachedFor = List.copyOf(from); cachedEyes = eyes; cachedAt = at; cachedUntil = now + BEYOND;
        return cached;
    }

    /** The shooters the cells were found for have not gone far from where they were. */
    private boolean stayed(List<LivingEntity> from) {
        for (int i = 0; i < from.size(); i++) if (from.get(i).getEyePosition().distanceToSqr(cachedEyes.get(i)) > SHOOTER_SHIFT) return false;
        return true;
    }

    private Set<BlockPos> scan(ServerLevel level, List<LivingEntity> from, List<Vec3> eyes, BlockPos at) {
        List<BlockPos> standable = new ArrayList<>();
        for (BlockPos cell : BlockPos.betweenClosed(at.offset(-ACROSS, -UPDOWN, -ACROSS), at.offset(ACROSS, UPDOWN, ACROSS)))
            // Not below the plug over his stairs: the first steps past it are open to the sky and hide him, but they are the mine he has shut himself out of (ticket 159).
            if (CompanionExtinguish.standable(level, cell) && !CompanionExpeditionRetreat.shutOut(c, cell)) standable.add(cell.immutable());
        standable.sort(Comparator.comparingDouble(cell -> cell.distSqr(at)));
        // The cells on his side of the walls first: the hidden cells nearest to him may be a pocket under the floor or a ledge beyond a wall,
        // and the way is searched to the nearest few only. Not found there (a way by a ladder, a long drop, a door), all of them are tried.
        Set<BlockPos> cells = hiddenAmong(level, from, eyes, standable, walkable(at, standable));
        return cells.isEmpty() ? hiddenAmong(level, from, eyes, standable, null) : cells;
    }

    /**
     * Nothing to hide behind, or no way there (beyond the wall of a corridor): the way to the cell farthest from the shooters that he
     * walks to (the open floor of a fortress, a bridge). Not the game's route: no cell of it has a drop or lava at its side, where the
     * next hit would throw him down. Cornered, there is none and he stays. At rest after a retreat none is taken: the shooter may be
     * one he can walk to, and he goes for it (CompanionExpeditionFight.metAtRest).
     */
    private Path back(ServerLevel level, List<LivingEntity> from, double nearPlayer) {
        if (c.work.expedition.fight.resting()) return null;
        List<Vec3> eyes = new ArrayList<>(from.size());
        for (LivingEntity shooter : from) eyes.add(shooter.getEyePosition());
        BlockPos at = c.blockPosition(), end = null;
        double most = nearest(eyes, at) + BACK;
        var player = c.getOwnerPlayer();
        Map<BlockPos, BlockPos> before = new HashMap<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>(List.of(at));
        before.put(at, at);
        while (!queue.isEmpty()) {
            BlockPos cell = queue.poll();
            double distance = nearest(eyes, cell);
            // The nearest in steps among the farthest: the queue gives them in the order of steps.
            if (distance >= most && (end == null || distance > most + 1) && !spoiledNear(cell) && c.leashAllows(cell)
                    && (player == null || nearPlayer == Double.MAX_VALUE || player.distanceToSqr(cell.getBottomCenter()) <= nearPlayer * nearPlayer)
                    && CompanionFootwork.shortage(level, cell.getBottomCenter(), from) == 0) { end = cell; most = distance; }
            for (net.minecraft.core.Direction side : net.minecraft.core.Direction.Plane.HORIZONTAL)
                for (int dy = 1; dy >= -2; dy--) {
                    BlockPos next = cell.relative(side).above(dy);
                    if (Math.abs(next.getX() - at.getX()) > ACROSS || Math.abs(next.getZ() - at.getZ()) > ACROSS || Math.abs(next.getY() - at.getY()) > UPDOWN
                            || before.containsKey(next) || !CompanionExtinguish.standable(level, next) || CompanionExpeditionRetreat.shutOut(c, next)) continue;
                    // A step up or down needs room over the lower of the two.
                    BlockPos over = (dy > 0 ? cell : next).above(2);
                    if (dy != 0 && !level.getBlockState(over).getCollisionShape(level, over).isEmpty() || byADrop(level, next)) continue;
                    // The cell over a fence or a wall (a block and a half) is no step.
                    var under = level.getBlockState(next.below()).getCollisionShape(level, next.below());
                    if (!under.isEmpty() && under.max(net.minecraft.core.Direction.Axis.Y) > 1) continue;
                    before.put(next, cell);
                    queue.add(next);
                }
        }
        if (end == null) return null;
        List<Node> nodes = new ArrayList<>();
        for (BlockPos cell = end; !cell.equals(at); cell = before.get(cell)) nodes.add(0, new Node(cell.getX(), cell.getY(), cell.getZ()));
        return new Path(nodes, end, true);
    }

    /** How far across the nearest of the shooters' eyes is from the cell. */
    private static double nearest(List<Vec3> eyes, BlockPos cell) {
        double least = Double.MAX_VALUE;
        for (Vec3 eye : eyes) least = Math.min(least, Math.hypot(eye.x - cell.getX() - .5, eye.z - cell.getZ() - .5));
        return least;
    }

    /** A side of the cell he would be thrown down from (deeper than two blocks) or into lava. */
    private static boolean byADrop(ServerLevel level, BlockPos cell) {
        for (net.minecraft.core.Direction side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            BlockPos next = cell.relative(side);
            for (int down = 0; ; down++) {
                BlockPos below = next.below(down);
                if (level.getFluidState(below).is(net.minecraft.tags.FluidTags.LAVA)) return true;
                if (!level.getBlockState(below).getCollisionShape(level, below).isEmpty()) break;
                if (down >= 2) return true;
            }
        }
        return false;
    }

    /** The standable cells he gets to from his own on foot (a step up of one block, a drop of up to two), within the box of the scan. */
    private static Set<BlockPos> walkable(BlockPos at, List<BlockPos> standable) {
        Set<BlockPos> all = new HashSet<>(standable), seen = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        seen.add(at);
        queue.add(at);
        while (!queue.isEmpty()) {
            BlockPos cell = queue.poll();
            for (net.minecraft.core.Direction side : net.minecraft.core.Direction.Plane.HORIZONTAL)
                for (int dy = 1; dy >= -2; dy--) {
                    BlockPos next = cell.relative(side).above(dy);
                    if (all.contains(next) && seen.add(next)) queue.add(next);
                }
        }
        return seen;
    }

    /**
     * From {@code standable} (the nearest first): those in {@code only}, if given, that no shooter sees; CELLS at most, CAST_CELLS looked at. One where
     * a shot would throw him into lava or down a deep drop is taken only when there is no other, the farthest from the edge then: the shooter moves, and it finds him there.
     */
    private Set<BlockPos> hiddenAmong(ServerLevel level, List<LivingEntity> from, List<Vec3> eyes, List<BlockPos> standable, Set<BlockPos> only) {
        double eyeHeight = c.getEyeHeight(), half = c.getBbWidth() / 2;
        Set<BlockPos> cells = new HashSet<>();
        double least = Double.MAX_VALUE;
        // The sight lines of the far ones are not cast. A cell seen by the first shooter ends its test at once, so the shooters beyond the
        // first cost only where the first does not see.
        int looked = 0;
        for (BlockPos cell : standable) {
            if (only != null && !only.contains(cell)) continue;
            if (least == 0 && cells.size() >= CELLS || ++looked > CAST_CELLS) break;
            if (spoiledNear(cell) || !hiddenIn(level, eyes, from, cell, eyeHeight, half)) continue;
            double shortage = CompanionFootwork.shortage(level, cell.getBottomCenter(), from);
            if (shortage < least) { cells.clear(); least = shortage; }
            if (shortage == least && cells.size() < CELLS) cells.add(cell);
        }
        return cells;
    }

    /**
     * Not the cell's centre alone: by the corner of a wall the centre is hidden and the shoulder is not, and he stands wherever in the
     * cell the walk ends (a blaze's fireball found him on a cell like that, CompanionCoverTests).
     */
    private boolean hiddenIn(ServerLevel level, List<Vec3> eyes, List<LivingEntity> from, BlockPos cell, double eyeHeight, double half) {
        for (int i = 0; i < 5; i++) {
            Vec3 his = new Vec3(cell.getX() + .5 + (i == 4 ? 0 : (i & 1) == 0 ? -half : half), cell.getY() + eyeHeight,
                    cell.getZ() + .5 + (i == 4 ? 0 : (i & 2) == 0 ? -half : half));
            for (int k = 0; k < eyes.size(); k++)
                if (level.clip(new ClipContext(eyes.get(k), his, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, from.get(k))).getType() == HitResult.Type.MISS) return false;
        }
        return true;
    }
}
