package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * The watch against a creeper that sees him: a goal of its own at the top priority, so that nothing (an order, a pickup, a fight)
 * keeps him from it, in any stage of the mine and with no order at all.
 * <p>
 * With health to spare and a way out of the blast from where he stands, he fights a creeper as a wary player does: the moment its
 * fuse is lit he strikes it first, while the fuse is young and the creeper within a lunge, and then runs, fast and away from it, until the
 * fuse is out ({@link Creeper#getSwellDir}); the melee goal, or the creeper itself, brings them together for the next blow. His reach is a
 * player's three blocks and the fuse lights at three, so the blow needs no step in most times. A sword or an axe is taken out for it when he
 * has one; with none he fights with his fists, and the fight only takes more of these rounds. Vanilla's fuse goes out beyond 7 blocks or
 * without a line of sight, and a blast reaches 6 blocks.
 * <p>
 * By the house a blast takes the walls with it: an unlit creeper there is first walked away from it, and a lit one there is run from with no
 * blow; one that would not be walked off is fought where it is for a while. On his own stairs or tunnel a blast takes the stands with it:
 * with blocks in the bag he first shuts the way between them ({@link CompanionCreeperWall}), and fights only where that cannot be done. There
 * an unlit creeper that cannot walk to him (in a pit or a cave below with no way up) is let be: neither shut out nor stepped away from.
 * <p>
 * The rest is the fallback, for when he cannot fight it (low health, too many retreats with no blow landed, nowhere to run): he
 * walks away from a creeper whose fuse is not lit (on his own stairs or tunnel he shuts the way between them with a block from the bag, a few
 * stands off, and waits behind it; else along his own passage when he is on it, or towards it if it is farther from the creeper than he is),
 * and dashes from one whose fuse is. With a fuse lit and no run that gains on the creeper
 * he swims off it in water, and under rock sets a wall of two blocks from the bag between them ({@link CompanionCreeperWall}).
 */
final class CompanionCreeperGuard {
    /** How near a creeper in sight is a reason to act: its fuse starts at three blocks and a blast kills from full health inside about 2.5. */
    static final double NEAR = 9;
    /** A foe within reach, or just pushed out of it by his blow (a zombie lands 3.4 to 3.7 blocks off, 5.03 after a crit from his jump, CompanionCrit). */
    private static final double ON_HIM = 6;
    private static final int LOOK_EVERY = 5, FIGHT_LOOK_EVERY = 2, PLAN_EVERY = 10, EPISODE_TICKS = 20 * 12, CALM_TICKS = 20, PLACE_TRIES = 20;
    private static final int FLEE_CELLS = 6, FLEE_RANGE = 12, FLEE_HEIGHT = 6;
    /** A step away from an unlit creeper keeps this near the player, when he is within the second range (else he is off on his own work). */
    private static final double LEASH = 12, LEASH_FROM = 32;
    private static final double FLEE_SPEED = 1.3;
    /**
     * The fight. Health above which a creeper is fought; the retreats with no blow landed he bears before he gives up the fight,
     * and how long they are remembered.
     */
    static final float FIGHT_HEALTH = 12;
    private static final int GIVE_UP = 6, FORGET_TICKS = 20 * 60;
    /**
     * The blow before the run: only while the fuse has burned less than this share (the run out of a blast takes some ten of its 30 ticks),
     * and with the creeper no farther than this.
     */
    private static final float STRIKE_BEFORE = .3F;
    private static final double LUNGE = 4;
    /** {@link Creeper#getSwelling} counts the fuse over this many ticks; a creeper his blow has thrown back needs this many of them to land well off. */
    private static final int SWELL_TICKS = 28, THROW_TICKS = 8;
    /**
     * A run that gains less than this many blocks on a lit creeper in this many ticks goes nowhere ({@link #stalled}): a wall instead. The
     * ticks are enough for a run along a wall to gain a block on a creeper three blocks off (in six it gains under one, from the first slow steps).
     */
    private static final int STALL_TICKS = 12;
    private static final double STALL_GAIN = 1;
    /**
     * His wall comes down when no lit fuse has burned within this many ticks of it; a creeper's fuse is looked for this far round him. A live
     * creeper with its AI on that the wall hides from him, within {@link #NEAR}, keeps it up for up to {@link #WALL_CEILING} ticks of the last
     * fuse (it lights again the moment the wall is gone, series t123c-1 08.12): a creeper that lost sight of him gives up the chase in some sixty ticks and wanders off, so
     * fifteen seconds let it go, and he does not stand behind the wall for ever.
     */
    private static final int WALL_QUIET = 40, WALL_CEILING = 300;
    static final double FUSE_NEAR = NEAR + 3;
    /** The blow that kills a lit creeper ({@link #finishes}) is waited for only with this many ticks of the fuse to spare, and its hurt time down to this. */
    private static final int FINISH_SPARE = 2, HURT_HALF = 10;
    /**
     * The house: a creeper this near its middle is walked away before the fight, until it is this far from it; he waits for it when it falls
     * this far behind, so that it keeps after him.
     */
    private static final double HOUSE_NEAR = 10, HOUSE_CLEAR = 16, LEAD_WAIT = 6, LEAD_REACHED = 1.5;
    /** Steps away from a creeper that has not left the things he went for, before he lets them lie, and for how long. */
    private static final int FLEES_FOR_LOOT = 4, LEAVE_LOOT_TICKS = 20 * 300;
    /** The way out of a lit fuse: the fuse goes out only beyond 7 blocks (a little more for a margin); the speed of that dash. */
    static final double SAFE_GAP = 7.4;
    private static final double FIGHT_FLEE_SPEED = 1.6;
    /**
     * A fuse burns out in 30 ticks. A creeper that has kept lighting one for this long, never out for more than the gap, without blowing is not burning down: it loses sight of
     * him and gets it back, as when he bobs in water behind a block. Such a fuse is no reason to stand and wait, until it has burned this share of its length.
     */
    private static final int STALE_FUSE_TICKS = 60, FUSE_LOOK_GAP = 30;
    private static final float BURNING = .35F;
    /** A fuse seen lit below this share is a new one: the one before went all the way out, as between the blows of a fight. */
    private static final float FRESH = .1F;
    private static final double TURN_AT = 30;
    /** A creeper with a lit fuse is looked at before any other: this much nearer in the sort. */
    private static final double LIT_FIRST = 10_000;
    /**
     * The way out must not lead to another creeper: the creepers about are taken in to this range (in sight or not), the way out keeps off each
     * of them by what he has now or the blast gap, whichever is less, give or take the slack; and the places tried when his own preference fails.
     */
    private static final double THREAT_RANGE = 16, GAP_SLACK = .25;
    private static final int RING_HEADINGS = 8, AWAY_TRIES = 4, PATH_TESTS = 6;
    private static final int[] RING_RADII = {5, 9};
    /** How far the search for a way to a spot may go. */
    private static final float REACH_RANGE = 24;
    /** A blow this recent from a foe in his reach means it is on him ({@link #strikeBack}): a zombie's blows come twenty ticks apart. */
    private static final int CAUGHT_TICKS = 20;

    private final CompanionEntity owner;
    private boolean active, finished, noBlock, fighting, shielded, dashing, leading, mayStrike, room = true;
    private long begun, lastSeen, fuseAt, nextLook, nextPlan, nextProbe, lastRetreat, lastFlee, fuseSince, fuseLook, leadAgainAt, runSince, runTick, quietSince;
    /** The gap to the creeper when the run last gained on it ({@link #stalled}); below nought before the first step of the run. */
    private double runGap = -1;
    /** What {@link #walksTo} found for a creeper, for which stand, and until when it holds. */
    private record Walk(BlockPos stand, boolean near, long until) { }
    private final Map<Creeper, Walk> walks = new WeakHashMap<>();
    private int tries, retreats, flees, leadTried;
    /** The cells he shuts on his own way, and his stand on it when they were chosen: a step back is to it. */
    private List<BlockPos> cells = List.of();
    private BlockPos stand;
    private Vec3 flee, house;
    private Creeper watched, fuseOf, runOf;
    /** The creepers he opened his block on to fight: his way is not shut on them again while they live. */
    private List<Creeper> fought = List.of();
    private String shown = "";
    private final CompanionShieldGuard shield;
    /** The way out while he runs, and a second one only to judge, before the fuse is lit, whether he would have one. */
    private final CompanionFuseEscape escape, probe;
    private final CompanionCreeperWall wall;
    /** The same turn against a lit TNT ({@link CompanionTntFlee}). */
    final CompanionTntFlee tnt;

    CompanionCreeperGuard(CompanionEntity owner) {
        this.owner = owner;
        shield = new CompanionShieldGuard(owner);
        escape = new CompanionFuseEscape(owner);
        probe = new CompanionFuseEscape(owner);
        wall = new CompanionCreeperWall(owner);
        tnt = new CompanionTntFlee(owner);
    }

    /** The cells of his wall, kept over a reload: a wall left standing then is still taken down and its blocks picked up. */
    void saveWall(net.minecraft.nbt.CompoundTag tag) { wall.save(tag); }
    void loadWall(net.minecraft.nbt.CompoundTag tag) { wall.load(tag); }

    /**
     * He opens his block on creepers that would not walk off: his way is not shut on them again, they are fought. A time limit let the wall
     * come back while he was still on his way back down from his first blow (the blow drives him up the stairs, out of the fight's reach).
     */
    void leaveOpen(List<Creeper> creepers) { fought = List.copyOf(creepers); }

    /** One he opened his block on, while he still fights (armed, not too hurt): weak, he shuts his way on it again. */
    boolean leftOpen(Creeper creeper) { return fought.contains(creeper) && fights() && owner.equipment.hasMeleeWeapon(); }

    /** The shield is up against a lit fuse: the lowering of it with no other danger near ({@link CompanionShieldDefense}) waits. */
    boolean shielding() { return shield.holding(); }

    /** True when a creeper is fought: healthy, with a way out of its blast, and not after a run of retreats with no blow landed. */
    boolean fights() { return room && willing(); }

    /**
     * Healthy and not after a run of retreats with no blow landed: a creeper is his to fight. The way out of its blast is looked for when
     * one comes near ({@link #canStart}), so a hunt or a guard order picks it by this, not by a way out probed for another creeper.
     */
    boolean willing() {
        if (owner.getHealth() <= FIGHT_HEALTH) return false;
        if (retreats > 0 && owner.level().getGameTime() - lastRetreat > FORGET_TICKS) retreats = 0;
        return retreats < GIVE_UP;
    }

    boolean canStart() {
        if (!(owner.level() instanceof ServerLevel level) || !owner.isAlive()) return false;
        boolean walled = wall.standing();
        long now = level.getGameTime();
        // A creeper he is not fit to fight (hurt mid-fight) is let go: the melee goal would lead him back to it after every run (CREEP). So is the one he has walled out.
        if (owner.getTarget() instanceof Creeper held && (!willing() || walled && !owner.hasLineOfSight(held))) owner.setTarget(null);
        if (walled) { lookAtFuse(seen(level), now); return !wall.pressed(); }
        if (now < nextLook) return false;
        nextLook = now + (fights() ? FIGHT_LOOK_EVERY : LOOK_EVERY);
        Creeper creeper = seen(level);
        watched = creeper;
        noBlock = false;
        lookAtFuse(creeper, now);
        if (creeper != null && now >= nextProbe && owner.getHealth() > FIGHT_HEALTH) {
            nextProbe = now + PLAN_EVERY;
            probe.plan(level, threats(level), creeper, wall.way(level));
            room = probe.clears();
        }
        shielded = creeper != null && burns(creeper) && shield.covers(level, creeper);
        return creeper != null && (shielded || !(!lit(creeper) && engaged()) && plan(level, creeper));
    }

    /**
     * Armed on an expedition with another hostile on him that the fight goes for: a creeper whose fuse is not lit
     * is no reason to turn his back on it. The turn is the fight's; the guard takes it back when the fuse is lit, or when the fight itself
     * leaves its foes for a wound. Only one on him: within reach or just pushed out of it by his blow, as it comes straight back.
     */
    private boolean engaged() {
        if (!owner.work.expedition.active() || !owner.equipment.hasMeleeWeapon()) return false;
        return !owner.level().getEntitiesOfClass(Monster.class, owner.getBoundingBox().inflate(ON_HIM),
                foe -> !(foe instanceof Creeper) && owner.distanceTo(foe) <= ON_HIM && owner.work.expedition.fight.engages(foe)).isEmpty();
    }

    /** A creeper that can hurt him stands in sight within this many blocks, foe or not: a pickup or a torch must not take his turn then. */
    boolean nearby(double range) {
        return !owner.level().getEntitiesOfClass(Creeper.class, owner.getBoundingBox().inflate(range),
                creeper -> creeper.isAlive() && !creeper.isNoAi() && creeper.distanceTo(owner) < range && owner.hasLineOfSight(creeper)).isEmpty();
    }

    /** Vanilla sets the swell direction only on its next tick after {@code ignite()}, so the flag counts as a lit fuse too. */
    static boolean lit(Creeper creeper) { return creeper.getSwellDir() > 0 || creeper.isIgnited(); }

    /** The creeper whose fuse he has seen lit, and since when it has kept lighting. */
    private void lookAtFuse(Creeper creeper, long now) {
        if (creeper == null || !lit(creeper)) return;
        if (creeper != fuseOf || now - fuseLook > FUSE_LOOK_GAP || creeper.getSwelling(0) < FRESH) { fuseOf = creeper; fuseSince = now; }
        fuseLook = now;
    }

    /** A lit fuse that is a reason to leave everything else: not one that has stayed lit past its time without burning down (see {@link #STALE_FUSE_TICKS}). */
    boolean burns(Creeper creeper) {
        return lit(creeper) && (creeper != fuseOf || owner.level().getGameTime() - fuseSince < STALE_FUSE_TICKS || creeper.getSwelling(0) >= BURNING);
    }

    boolean canContinue() { return active && !finished && owner.isAlive() && owner.level().getGameTime() - begun < EPISODE_TICKS; }

    void start() {
        long now = owner.level().getGameTime();
        active = true;
        finished = false;
        begun = lastSeen = now;
        nextPlan = now + PLAN_EVERY;
        tries = 0;
        runGap = -1;
        owner.getNavigation().stop();
        escape.reset();
        shown = "";
        if (wall.standing()) {
            // The wall of an earlier fuse still stands: held behind, then taken down (tickWall). After a reload the last fuse is not known: now.
            quietSince = now;
            if (fuseAt == 0) fuseAt = now;
            fighting = dashing = leading = mayStrike = shielded = false;
            return;
        }
        int path = -1;
        // Neither the melee goal nor the work (with the fight's hold) runs while the guard holds the turn, so they cannot bring a weapon out for it.
        if (fighting || dashing) {
            owner.work.expedition.fight.fightBegan();
            owner.selectWeaponForCombat();
            path = escape.plan((ServerLevel) owner.level(), threats((ServerLevel) owner.level()), watched, wall.way((ServerLevel) owner.level()));
        }
        // The blow first only with a way out of the blast after it, and not by the house unless walking it off has failed: the melee goal
        // fights it there then too.
        mayStrike = fighting && escape.clears() && (houseNear(watched) == null || now < leadAgainAt);
        if (fighting && !escape.clears()) room = false;
        if (fighting) {
            retreats++;
            lastRetreat = now;
        }
        owner.workStatus(shielded ? "Крипер поджёг фитиль, прикрываюсь щитом." : leading ? "Увожу крипера от дома." : mayStrike ? "Бью крипера и отскакиваю от взрыва."
                : fighting ? "Крипер поджёг фитиль, отхожу, потом добью." : "Рядом крипер, " + (cells.isEmpty() ? "ухожу от него." : "закрываю проход блоком."));
        event(shielded ? "shield" : leading ? "lead" : mayStrike ? "strike_first" : fighting ? "retreat" : dashing ? "dash" : cells.isEmpty() ? "flee" : "block",
                watched, path, "cells", cells);
        if (!shielded && !fighting && !leading && cells.isEmpty()) leaveLootAfterFlees(now);
    }

    /** A creeper that stays by the things he goes for, with nothing to meet it, would have him step away and come back for ever: the things are let lie. */
    private void leaveLootAfterFlees(long now) {
        if (now - lastFlee > FORGET_TICKS || !owner.loot.hasPending()) flees = 0;
        lastFlee = now;
        if (!owner.loot.hasPending() || ++flees < FLEES_FOR_LOOT) return;
        flees = 0;
        owner.loot.shun(now + LEAVE_LOOT_TICKS);
        owner.autonomy().report("Крипер не отходит от вещей, оставляю их там.");
        dev.aicompanion.CompanionDiagnostics.event(owner.diagnostics.trace(), "creeper_guard", "entity", owner.getUUID(), "action", "leave_loot");
    }

    /**
     * His wall stands: behind it, no step out and no second wall, while a fuse burns near; with none for a while (the creeper's sight of him is
     * cut, so its hiss goes out, or it is dead or gone) the wall is taken down and its blocks picked up. A creeper still there then is the guard's
     * again as before. A fuse lit in his sight is on his own side of the wall, whoever lit it (run b2f-s1031b/descent: two came up from the
     * open side of the cave while he held, dead at full health; series r4 20261031 lava: the one walled out walked round the pillar of the wall
     * in an open cave, dead at full health): from that one he runs as from any. Other mobs at him there take the turn ({@link CompanionCreeperWall#pressed}).
     */
    private void tickWall(ServerLevel level, long now) {
        Creeper loose = seen(level);
        lookAtFuse(loose, now);
        if (loose != null && burns(loose)) {
            quietSince = fuseAt = now;
            wall.rest();
            // A run of its own: the stall of the run that raised the wall is no reason to raise another before a step is tried.
            runGap = -1;
            retreat(level, loose);
            return;
        }
        if (wall.pressed()) { mention("yield", null, null); finished = true; return; }
        List<Creeper> near = level.getEntitiesOfClass(Creeper.class, owner.getBoundingBox().inflate(FUSE_NEAR), Creeper::isAlive);
        boolean burning = near.stream().anyMatch(CompanionCreeperGuard::lit);
        // Held for one the wall hides from him: one in his sight is on his own side, and it is the guard's again as before.
        boolean waiting = now - fuseAt < WALL_CEILING
                && near.stream().anyMatch(creeper -> !creeper.isNoAi() && creeper.distanceTo(owner) < NEAR && !owner.hasLineOfSight(creeper));
        owner.getNavigation().stop();
        if (burning) {
            quietSince = fuseAt = now;
            wall.rest();
            wall.complete(level);
            mention("held", null, null);
        } else if (!waiting && now - quietSince >= WALL_QUIET) {
            mention("down", null, null);
            finished = wall.takeDown(level);
        }
    }

    void tick() {
        if (!(owner.level() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        if (!shielded) strikeBack(level);
        if (wall.standing()) { tickWall(level, now); return; }
        Creeper creeper = seen(level);
        lookAtFuse(creeper, now);
        if (shielded) {
            shielded = creeper != null && burns(creeper) && shield.hold(level, creeper);
            if (shielded) lastSeen = now; else finished = true;
            return;
        }
        if (creeper == null) {
            if (now - lastSeen >= CALM_TICKS) finished = true;
            return;
        }
        lastSeen = now;
        owner.getLookControl().setLookAt(creeper, 30, 30);
        if (lit(creeper) && !burns(creeper) && (fighting || dashing)) event("stale_fuse", creeper, -1);
        if ((fighting || engaged()) && !burns(creeper)) { finished = true; return; }
        if (fighting) {
            if (!mayStrike || !strikeFirst(level, creeper)) retreat(level, creeper);
            return;
        }
        if (leading) { lead(level, creeper, now); return; }
        if (dashing && burns(creeper)) { retreat(level, creeper); return; }
        if (now >= nextPlan || cells.isEmpty() && flee == null || cells.isEmpty() && dashing != burns(creeper)) {
            nextPlan = now + PLAN_EVERY;
            if (!plan(level, creeper)) { finished = true; return; }
        }
        if (!cells.isEmpty()) { shut(); return; }
        if (flee != null) owner.getNavigation().moveTo(flee.x, flee.y, flee.z, fighting ? FIGHT_FLEE_SPEED : FLEE_SPEED);
    }

    void stop() {
        if (!active) return;
        // A creeper that would not be walked off in a whole episode is fought where it is for a while.
        if (leading && owner.level().getGameTime() - begun >= EPISODE_TICKS) leadAgainAt = owner.level().getGameTime() + FORGET_TICKS;
        active = fighting = shielded = dashing = leading = mayStrike = false;
        shield.release();
        escape.reset();
        wall.rest();
        flee = null;
        cells = List.of();
        owner.getNavigation().stop();
        owner.work.credit(owner.level().getGameTime() - begun);
    }

    /** One tick of placing the blocks; with none in the bag, or after too many tries, he walks away instead. */
    private void shut() {
        List<BlockPos> left = wall.place(cells, stand, FLEE_SPEED);
        if (left == null || (tries += left.size()) > PLACE_TRIES) {
            noBlock = true;
            left = List.of();
        }
        cells = left;
        if (cells.isEmpty()) nextPlan = 0;
    }

    /** {@link CompanionCreeperWall#walks} for this creeper, held a few ticks for that stand. */
    private boolean walksTo(ServerLevel level, Creeper creeper, BlockPos stand) {
        long now = level.getGameTime();
        Walk known = walks.get(creeper);
        if (known != null && known.stand().equals(stand) && now < known.until()) return known.near();
        boolean near = wall.walks(level, creeper, stand);
        walks.put(creeper, new Walk(stand.immutable(), near, now + PLAN_EVERY));
        return near;
    }

    /** An unlit creeper found just now with no walk to him: passed over for one that can come (see {@link #walksTo}). */
    private boolean letBe(Creeper creeper, long now) {
        Walk known = walks.get(creeper);
        return known != null && !known.near() && now < known.until() && !lit(creeper);
    }

    /**
     * The nearest creeper with a way to hurt him that he can see (one with a lit fuse first, none that is let be); one with its AI off can
     * neither walk nor swell.
     */
    private Creeper seen(ServerLevel level) {
        Creeper nearest = null;
        double best = Double.MAX_VALUE;
        long now = level.getGameTime();
        for (Creeper creeper : level.getEntitiesOfClass(Creeper.class, owner.getBoundingBox().inflate(NEAR),
                creeper -> creeper.isAlive() && !creeper.isNoAi() && creeper.distanceTo(owner) < NEAR && owner.hasLineOfSight(creeper) && !letBe(creeper, now))) {
            double distance = creeper.distanceToSqr(owner) - (lit(creeper) ? LIT_FIRST : 0);
            if (distance < best) { nearest = creeper; best = distance; }
        }
        return nearest;
    }

    /**
     * What to do about this creeper. Fighting it: the blow and the run once its fuse is lit ({@link #strikeFirst}, {@link #retreat}), and
     * before that nothing, save walking it off the house. Otherwise: blocks to set on his route underground; with its fuse lit and no blocks
     * to set, the same way out as in the fight (the navigation has a start to wait for and may lead past the creeper or nowhere, and the fuse
     * is 30 ticks); else a place to walk to: along his route underground, by the player when he is near, else away. False when there is
     * nothing to do.
     */
    private boolean plan(ServerLevel level, Creeper creeper) {
        cells = List.of();
        flee = null;
        dashing = leading = false;
        if (lit(creeper) && !burns(creeper)) return false;
        // On his own way in the mine the way is shut first, before any fight or the wall of the open ground (CompanionCreeperWall#raise);
        // blocks of his bag, so only with the switch «Стенка от крипера» on (owner 02.12).
        List<BlockPos> way = wall.way(level);
        int at = wall.at(level, way);
        if (at >= 0 && !lit(creeper) && !walksTo(level, creeper, way.get(at))) return false;
        if (at >= 0 && owner.creeperWallOn && !noBlock && !leftOpen(creeper) && CompanionSeal.available(owner) > 0) {
            cells = wall.shutCells(way, at, creeper);
            stand = way.get(at);
            if (!cells.isEmpty()) return true;
        }
        if (fights()) {
            if (lit(creeper)) { fighting = true; return true; }
            house = level.getGameTime() < leadAgainAt ? null : houseNear(creeper);
            leading = house != null;
            return leading;
        }
        if (lit(creeper)) { dashing = true; return true; }
        List<Creeper> threats = threats(level);
        if (at >= 0) {
            Vec3 target = wall.alongRoute(way, at, creeper, FLEE_CELLS), clear = retreatSpot(way, threats, target);
            flee = clear != null ? clear : target;
            return flee != null;
        }
        // By the player a step away stays by him: a creeper that hunts him would else lead him off a step at a time (review of PR #95).
        var player = owner.getOwnerPlayer();
        if (player != null && player.level() == level && owner.distanceTo(player) <= LEASH_FROM) {
            flee = byThePlayer(threats, creeper, player.position());
            return true;
        }
        // Off his passage: to the nearest cell of it that is farther from the creeper than he is, else simply away from it.
        Vec3 target = wall.passageFrom(way, creeper);
        if (target == null) target = LandRandomPos.getPosAway(owner, FLEE_RANGE, FLEE_HEIGHT, creeper.position());
        Vec3 clear = retreatSpot(way, threats, target);
        flee = clear != null ? clear : target;
        return flee != null;
    }

    /**
     * A step away from the creeper no farther than {@link #LEASH} from the player: the spot that keeps clear of every creeper and gains on
     * this one most, the nearer to the player the better. With none, to the player himself: he is the one who can deal with it.
     */
    private Vec3 byThePlayer(List<Creeper> threats, Creeper creeper, Vec3 player) {
        double now = owner.distanceTo(creeper);
        List<Vec3> spots = ring();
        for (int i = 0; i < AWAY_TRIES; i++) {
            Vec3 spot = LandRandomPos.getPosAway(owner, FLEE_RANGE, FLEE_HEIGHT, creeper.position());
            if (spot != null) spots.add(spot);
        }
        List<Vec3> ranked = spots.stream().filter(spot -> spot.distanceTo(player) <= LEASH && spot.distanceTo(creeper.position()) > now
                        && clear(spot, threats, GAP_SLACK))
                .sorted(Comparator.comparingDouble((Vec3 spot) -> -gap(spot, threats)).thenComparingDouble(spot -> spot.distanceTo(player)))
                .limit(PATH_TESTS).toList();
        for (Vec3 spot : ranked) if (reachable(spot)) return spot;
        return player;
    }

    /**
     * The fuse is lit and he is to be out of its sight before it blows: along the way {@link CompanionFuseEscape} finds over the floor as it
     * is, a push at a time to the next cell. Where there is none, or the run gains nothing on the creeper ({@link #stalled}), under rock a wall
     * of blocks between him and the creeper ({@link CompanionCreeperWall#raise}); in water a swim straight off it, first of all; by the house, or
     * with no blocks, a blow at it: it throws it back, which is more than standing.
     */
    private void retreat(ServerLevel level, Creeper creeper) {
        if (finishes(creeper)) { finish(creeper); return; }
        Vec3 step = escape.step(level, threats(level), creeper, () -> wall.way(level));
        if (step != null && !escape.holding() && stalled(creeper) && !byTheHouse() && wallUp(level, creeper)) return;
        if (step != null) {
            mention(escape.holding() ? "hold" : "path", creeper, escape.goal());
            owner.getNavigation().stop();
            faceTowards(owner, step);
            owner.getMoveControl().setWantedPosition(step.x, step.y, step.z, FIGHT_FLEE_SPEED);
            return;
        }
        // Water has no floor for the way (CompanionFuseEscape.stands): he wades or swims straight off the creeper, before any wall (none is set in water).
        Vec3 off = wall.swimOff(level, creeper);
        if (off != null) {
            mention("swim", creeper, null);
            owner.getNavigation().stop();
            faceTowards(owner, off);
            owner.getMoveControl().setWantedPosition(off.x, off.y, off.z, FIGHT_FLEE_SPEED);
            return;
        }
        // No wall of cobblestone is left standing in the player's house.
        if (!byTheHouse() && wallUp(level, creeper)) return;
        mention("strike", creeper, null);
        strike(creeper);
    }

    /**
     * One blow of what he holds kills this lit creeper, it is within his reach, and his swing is ready {@link #FINISH_SPARE} ticks before the
     * fuse burns down: the blow, not the run. A dead creeper does not blow; a run may not get clear (run ct36 20261031 void-4: five health
     * left two blocks off, twenty ticks of the run through water went nowhere, and the blow came the tick it blew).
     */
    private boolean finishes(Creeper creeper) {
        int swing = owner.combat.ticksToSwing();
        // A creeper struck less than half its hurt time before the blow takes only what exceeds that hit (LivingEntity#hurt): no sure kill.
        return creeper.getHealth() <= owner.getAttributeValue(Attributes.ATTACK_DAMAGE) && owner.isWithinMeleeAttackRange(creeper)
                && creeper.invulnerableTime - swing <= HURT_HALF && swing + FINISH_SPARE <= (1 - creeper.getSwelling(0)) * SWELL_TICKS;
    }

    /** The wall between him and the creeper is set (the first block of it at least); from now on he holds behind it ({@link #tickWall}). */
    private boolean wallUp(ServerLevel level, Creeper creeper) {
        if (!owner.creeperWallOn || !wall.raise(level, creeper)) return false;
        quietSince = fuseAt = level.getGameTime();
        mention("wall", creeper, null);
        return true;
    }

    /**
     * The run has gained less than {@link #STALL_GAIN} on the creeper in the last {@link #STALL_TICKS} ticks: two zombies' blows in turn keep
     * him in the air (runs ct2 and ct52 20261031: the creeper blew under four blocks off), or water or a ledge holds him. A break in the run
     * (a fuse out and lit again, a hold) or another creeper starts the count afresh.
     */
    private boolean stalled(Creeper creeper) {
        long now = owner.level().getGameTime();
        double gap = owner.distanceTo(creeper);
        if (runGap < 0 || creeper != runOf || now - runTick > 1 || gap >= runGap + STALL_GAIN) {
            runGap = gap;
            runSince = now;
            runOf = creeper;
        }
        runTick = now;
        return now - runSince >= STALL_TICKS;
    }

    /** He stands in reach until his swing is ready, and strikes. */
    private void finish(Creeper creeper) {
        owner.getNavigation().stop();
        if (!owner.combat.swingReady()) { mention("finish", creeper, null); return; }
        // The weapon in hand is the one the kill was judged by: strike() would pick one again, and may take a bow out.
        owner.combat.swung();
        owner.swing(InteractionHand.MAIN_HAND);
        boolean landed = owner.doHurtTarget(creeper);
        if (landed) landed();
        event("finished", creeper, -1, "landed", landed);
    }

    /**
     * The blow before the run: while the fuse is young, the creeper within a lunge and his swing ready he steps in, strikes, and runs that
     * very tick. True while the blow is still to come; once it is struck or its time is gone, the run ({@link #retreat}) is all there is.
     */
    private boolean strikeFirst(ServerLevel level, Creeper creeper) {
        float left = STRIKE_BEFORE - creeper.getSwelling(0);
        if (left <= 0 || owner.distanceTo(creeper) > LUNGE) {
            mayStrike = false;
            event("strike_late", creeper, -1);
            return false;
        }
        // A blow just dealt by the melee goal was the first one. With no swing ready he runs, neither stepping in nor standing by the fuse for it: that lost the way out (run q130a-5 20261031 mobs,
        // 08.12: six ticks 2.4 blocks off, then a run round the creeper, dead at eighteen health).
        if (!owner.combat.swingReady()) {
            mayStrike = false;
            event("strike_wait", creeper, -1);
            return false;
        }
        if (!owner.isWithinMeleeAttackRange(creeper)) {
            owner.getNavigation().moveTo(creeper, FIGHT_FLEE_SPEED);
            return true;
        }
        owner.getNavigation().stop();
        mayStrike = false;
        // The way out was judged where the fuse was seen; the step in may have left it behind.
        if (escape.plan(level, threats(level), creeper, wall.way(level)) < 0 || !escape.clears()) { event("strike_cornered", creeper, -1); return false; }
        boolean landed = strike(creeper);
        if (landed) landed();
        event("struck", creeper, -1, "landed", landed);
        return false;
    }

    /**
     * By the house: he walks the creeper off it, to a spot farther from the house than he is, and waits for it when it falls behind, until
     * it stands {@link #HOUSE_CLEAR} from the house; then the fight. A lit fuse on the way, or nowhere to walk, ends the walk.
     */
    private void lead(ServerLevel level, Creeper creeper, long now) {
        if (lit(creeper)) { finished = true; return; }
        if (creeper.position().distanceTo(house) >= HOUSE_CLEAR) { event("led_away", creeper, -1); finished = true; return; }
        if (owner.distanceTo(creeper) > LEAD_WAIT) { owner.getNavigation().stop(); return; }
        // Off the ground (a jump, a step down, a teleport) no way is searched at all: that is no proof there is nowhere to go.
        if (!owner.onGround() && flee == null) return;
        if (owner.onGround() && (flee == null || now >= nextPlan || owner.position().distanceTo(flee) < LEAD_REACHED)) {
            nextPlan = now + PLAN_EVERY;
            flee = leadSpot(threats(level));
            if (flee == null) {
                leadAgainAt = now + FORGET_TICKS;
                event("lead_nowhere", creeper, -1, "candidates", leadTried);
                finished = true;
                return;
            }
        }
        owner.getNavigation().moveTo(flee.x, flee.y, flee.z, FLEE_SPEED);
    }

    /** The middle of his home when this creeper stands near enough to it for a blast to take its walls; else null. */
    private Vec3 houseNear(Creeper creeper) {
        CompanionPlaces.Home home = owner.places.home();
        if (home == null) return null;
        Vec3 middle = Vec3.atBottomCenterOf(home.pos());
        return creeper.position().distanceTo(middle) < HOUSE_NEAR ? middle : null;
    }

    /** He stands near enough to his home for a blast there to take its walls. */
    private boolean byTheHouse() {
        CompanionPlaces.Home home = owner.places.home();
        return home != null && owner.position().distanceTo(Vec3.atBottomCenterOf(home.pos())) < HOUSE_NEAR;
    }

    /** Where to walk the creeper: a spot farther from the house than he stands, whose walk keeps clear of every creeper, the farthest first. */
    private Vec3 leadSpot(List<Creeper> threats) {
        double from = owner.position().distanceTo(house);
        List<Vec3> spots = ring();
        for (int i = 0; i < AWAY_TRIES; i++) {
            Vec3 spot = LandRandomPos.getPosAway(owner, FLEE_RANGE, FLEE_HEIGHT, house);
            if (spot != null) spots.add(spot);
        }
        List<Vec3> ranked = spots.stream().filter(spot -> spot.distanceTo(house) > from && overFloor(spot) && clear(spot, threats, GAP_SLACK))
                .sorted(Comparator.comparingDouble((Vec3 spot) -> -spot.distanceTo(house))).limit(PATH_TESTS).toList();
        leadTried = ranked.size();
        for (Vec3 spot : ranked) if (reachable(spot)) return spot;
        return null;
    }

    /**
     * A spot he may stand at: the ring is drawn on his own level, so past an edge its spots hang in the air and by a slope or a wall they
     * lie inside a block. There is no way to those, and the farthest of them took every search for one from the spots he can reach.
     */
    private boolean overFloor(Vec3 spot) {
        BlockPos feet = BlockPos.containing(spot);
        var level = owner.level();
        var at = level.getBlockState(feet);
        if (at.isCollisionShapeFullBlock(level, feet)) return false;
        return !at.getCollisionShape(level, feet).isEmpty() || !level.getBlockState(feet.below()).getCollisionShape(level, feet.below()).isEmpty();
    }

    /** Spots round him on the level he stands at, in every heading and at each ring radius. */
    private List<Vec3> ring() {
        List<Vec3> spots = new ArrayList<>();
        for (int heading = 0; heading < RING_HEADINGS; heading++) for (int radius : RING_RADII) {
            double angle = heading * 2 * Math.PI / RING_HEADINGS;
            spots.add(owner.position().add(Math.cos(angle) * radius, 0, Math.sin(angle) * radius));
        }
        return spots;
    }

    /** A retreat event when the way or the mode changes, not every tick. */
    private void mention(String mode, Creeper creeper, BlockPos goal) {
        String key = mode + goal;
        if (key.equals(shown)) return;
        shown = key;
        event("retreat_" + mode, creeper, escape.length(), "goal", String.valueOf(goal));
    }

    private void event(String action, Creeper creeper, int path, Object... more) {
        List<Object> fields = new ArrayList<>(List.of("entity", owner.getUUID(), "action", action, "tick", owner.level().getGameTime(), "health", owner.getHealth(), "path", path));
        if (creeper != null) fields.addAll(List.of("distance", Math.round(owner.distanceTo(creeper) * 10) / 10.0, "swell", Math.round(creeper.getSwelling(0) * 100) / 100.0));
        fields.addAll(Arrays.asList(more));
        dev.aicompanion.CompanionDiagnostics.event(owner.diagnostics.trace(), "creeper_guard", fields.toArray());
    }

    /** The move control turns him 90 degrees a tick and walks as he faces meanwhile: from facing the creeper that first step would go sideways, so he is turned to the heading at once. */
    static void faceTowards(CompanionEntity owner, Vec3 spot) {
        float yaw = (float) (Mth.atan2(spot.z - owner.getZ(), spot.x - owner.getX()) * 180 / Math.PI) - 90;
        if (Math.abs(Mth.wrapDegrees(yaw - owner.getYRot())) > TURN_AT) owner.setYRot(yaw);
    }

    /**
     * A foe that is no creeper struck him lately and stands in his reach: it is struck back as he goes, a blow at the player's pace. The guard
     * holds the turn, so the melee goal cannot, and a zombie on his way up stops the run there (series r4 20261031 mobs: nine health, a
     * creeper's fuse by the stairs, a hundred ticks of the dash up into a zombie, none of its blows answered, dead).
     * A burning creeper in his reach takes the last blow that can still throw it off before it blows; not the ones before, with those the zombies killed him three times as often.
     */
    private void strikeBack(ServerLevel level) {
        // A lit creeper that this swing would kill takes it (finish): a blow at the zombie instead lets it blow.
        if (threats(level).stream().anyMatch(creeper -> lit(creeper) && finishes(creeper))) return;
        if (!(owner.getLastHurtByMob() instanceof Monster foe) || foe instanceof Creeper || !foe.isAlive() || owner.tickCount - owner.getLastHurtByMobTimestamp() >= CAUGHT_TICKS
                || !owner.combat.swingReady() || !owner.isWithinMeleeAttackRange(foe) || owner.combat.unarmedOnTask() || !owner.combat.fairTarget(foe, owner.combat.provokes(foe))) return;
        Creeper burning = threats(level).stream().filter(creeper -> burns(creeper) && (1 - creeper.getSwelling(0)) * SWELL_TICKS < owner.combat.weaponCooldownTicks() + THROW_TICKS && owner.isWithinMeleeAttackRange(creeper) && owner.hasLineOfSight(creeper))
                .max(Comparator.comparingDouble((Creeper creeper) -> creeper.getSwelling(0)).thenComparingDouble(creeper -> -owner.distanceToSqr(creeper))).orElse(null);
        boolean landed = strike(burning != null ? burning : foe);
        if (burning != null && landed) landed();
        event(burning != null ? "struck_off" : "struck_back", burning, -1, "foe", foe.getType().toShortString(), "landed", landed);
    }

    /** A blow of his landed on a creeper, the melee goal's or his own: the retreats behind it were a fight, not a flight. */
    void landed() { retreats = 0; }

    /** A blow at the player's pace, shared with the melee goal; true when it hurt. */
    private boolean strike(Monster target) {
        if (!owner.combat.swingReady() || !owner.isWithinMeleeAttackRange(target)) return false;
        owner.selectWeaponForCombat();
        owner.combat.swung();
        owner.swing(InteractionHand.MAIN_HAND);
        return owner.doHurtTarget(target);
    }

    /** Every creeper about that could hurt him, in sight or not: the way out of one must not lead to another. */
    private List<Creeper> threats(ServerLevel level) {
        return level.getEntitiesOfClass(Creeper.class, owner.getBoundingBox().inflate(THREAT_RANGE), creeper -> creeper.isAlive() && !creeper.isNoAi());
    }

    /**
     * The preferred place to go if the walk to it keeps clear of every creeper about; else the best place that is: farthest from the nearest
     * of them (the blast gap is enough), and one he can walk to. Null when there is none.
     */
    private Vec3 retreatSpot(List<BlockPos> way, List<Creeper> threats, Vec3 preferred) {
        if (preferred != null && clear(preferred, threats, GAP_SLACK)) return preferred;
        if (threats.isEmpty()) return null;
        List<Vec3> spots = ring();
        spots.addAll(wall.passage(way));
        Vec3 centre = Vec3.ZERO;
        for (Creeper creeper : threats) centre = centre.add(creeper.position());
        centre = centre.scale(1.0 / threats.size());
        for (int i = 0; i < AWAY_TRIES; i++) {
            Vec3 spot = LandRandomPos.getPosAway(owner, FLEE_RANGE, FLEE_HEIGHT, centre);
            if (spot != null) spots.add(spot);
        }
        List<Vec3> ranked = spots.stream().filter(spot -> clear(spot, threats, GAP_SLACK))
                .sorted(Comparator.comparingDouble((Vec3 spot) -> -gap(spot, threats)).thenComparingDouble(owner.position()::distanceToSqr)).limit(PATH_TESTS).toList();
        for (Vec3 spot : ranked) if (reachable(spot)) return spot;
        return null;
    }

    /** The walk from where he stands to the spot passes no creeper nearer than he is to it now (or than the blast gap), give or take the slack. */
    private boolean clear(Vec3 spot, List<Creeper> threats, double slack) {
        Vec3 from = owner.position();
        for (Creeper creeper : threats) {
            double floor = Math.min(from.distanceTo(creeper.position()), SAFE_GAP);
            if (segmentDistance(from, spot, creeper.position()) < floor - slack) return false;
        }
        return true;
    }

    /** How far the spot is from the nearest creeper, counted up to the blast gap and no farther. */
    private static double gap(Vec3 spot, List<Creeper> threats) {
        double nearest = SAFE_GAP + 1;
        for (Creeper creeper : threats) nearest = Math.min(nearest, spot.distanceTo(creeper.position()));
        return nearest;
    }

    private static double segmentDistance(Vec3 from, Vec3 to, Vec3 point) {
        Vec3 line = to.subtract(from);
        double length = line.lengthSqr();
        double along = length == 0 ? 0 : Math.max(0, Math.min(1, point.subtract(from).dot(line) / length));
        return from.add(line.scale(along)).distanceTo(point);
    }

    /** Searched to its end now: the navigation's createPath answers null while a search outlasts this tick's share, as for most spots tried at once. */
    private boolean reachable(Vec3 spot) {
        Path path = ((CompanionNavigation) owner.getNavigation()).search(Set.of(BlockPos.containing(spot)), 0, REACH_RANGE, true);
        return path != null && path.canReach();
    }

    /** Both fuse goals, at priority 0 (the one line of them in the entity: its file is at its budget). */
    static void addGoals(CompanionEntity c, net.minecraft.world.entity.ai.goal.GoalSelector goals) {
        goals.addGoal(0, new GuardGoal(c));
        goals.addGoal(0, new CompanionTntFlee.FleeGoal(c));
    }

    /** The goal: priority 0 beats every goal that moves him, and a pickup or an order at a higher number cannot take the turn from it. */
    static final class GuardGoal extends Goal {
        private final CompanionEntity c;

        GuardGoal(CompanionEntity c) {
            this.c = c;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override public boolean canUse() { return c.creeperGuard.canStart(); }
        @Override public boolean canContinueToUse() { return c.creeperGuard.canContinue(); }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void start() { c.creeperGuard.start(); }
        @Override public void tick() { c.creeperGuard.tick(); }
        @Override public void stop() { c.creeperGuard.stop(); }
    }
}
