package dev.aicompanion.entity;

import dev.aicompanion.CompanionDiagnostics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ItemAbilities;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * «Fight or not» (ticket 44): his reserve (weapon, bow, shield, armour, times his share of health) against the summed weights of the
 * hostile mobs he can see, after Borya's «Уверенность» (borya/3-combat.md). Dangerous: the reserve is the smaller. Dangerous and not ordered,
 * he does not strike (CompanionCombat.leavesAlone) and backs off: behind the player when he is near, else away from the foe, and on a mine
 * trip, only from a crowd twice his gear (the reserve at full health), by the trip's own retreat (CompanionExpeditionDanger); below that, on a trip, he fights as with no danger sense. One climb from a crowd is all one place gets: on a trip within {@code FLED_REACH} of where he went up from one he neither goes up from a crowd again nor holds off (a wound still sends him up), and with no way up he stands up to the crowd the same way until nobody has been near for {@code CALM_TICKS}. A standing guard order stays in force: guarding, he does not hold off but proposes
 * once per fight to leave, and the player's yes ends the guard (CompanionDangerAnswer). An order to attack (hunt_mobs, hunt_drop, protect) in danger is held once with a line of his
 * own; the same order again within five seconds of that line (the same kind: a held guard is not asked again by a hunt), or one already on foot (a hunt, for monsters or for a drop),
 * is obeyed until the fight is over: ten seconds with no foe in sight. A foe in sight that strikes the player brings him in to the end of the fight, dangerous or not, unless it is hopeless:
 * the foes in sight weigh twice his reserve ({@link #standsUp}). Cornered (nowhere to step back to) he fights. Only mobs in his line of sight count: what is behind a wall is no danger
 * to him yet (what he hears is ticket 85). A back-off that does not get him clear is no way out: a foe on him that has struck him with its hand corners him, but only a blow {@code BLOW_GRACE} ticks or more after the back-off began (the blow of a foe that stood on him as it began says nothing: a wounded man in good gear outruns it), and so do shots: while he backs off, a foe in sight that hits him with a ranged attack (an arrow,
 * a potion, a fireball: it need not be near) twice, the second {@code SHOT_GRACE} ticks or more after the first, with no pause of more than {@code SHOT_SERIES} ticks between two hits, shows that the back-off does not take him out of its fire
 * (the first hit alone never corners him, and a back-off that starts again after a pause does not start the count again; a hit the shield took is no hit). A corner lasts while a foe is on him or a shot keeps coming, for fifteen seconds and five at most.
 * A crowd twice his gear, whatever his wounds, or a boss is no fight to be cornered into by a blow, a shot or a stall, and its corner is not renewed; there the back-off goes on, with a new search every half second.
 * Only no way at all corners him whatever the crowd: with a foe on him, no path to the spot behind the player, no step back and no walk away found by a search. Looked at every half second to a second, and only when something asks: switched off, one boolean.
 */
public final class CompanionDanger {
    /** How far he looks for foes; how many ticks between two looks with a foe in sight and with none. */
    private static final double SIGHT = 16;
    private static final int LOOK_EVERY = 10, LOOK_IDLE = 20;
    /** A danger found stands this many ticks past the look that found it: a foe stepping out of sight for a moment does not turn him round. */
    private static final int HOLD = 60;
    /** The window for the same order again, from his line; no foe in sight for this long ends a fight he was ordered into; a corner makes him fight for this long. */
    private static final int REPEAT_TICKS = 5 * 20, FIGHT_OVER = 10 * 20, CORNERED_TICKS = 5 * 20;
    /** Reserve without any gear; the bonuses of Borya's table: a bow with arrows, a shield. */
    private static final double BASE = 10, BOW = 3, SHIELD = 6;
    /** Health share above which the reserve is whole. */
    private static final double HEALTHY = .75;
    /** A foe this near sets him backing off, and this far he stops; how near the player he must be for «behind him»; how far behind the player he goes; how near the spot is «there». */
    private static final double START = 7, STOP = 9, NEAR_PLAYER = 16, BEHIND = 2, ARRIVED = 1.5, RUN = 1.3;
    /** With a bow he shoots from afar and backs off only from a foe within the blade's reach (CompanionArchery); how far from the foes' middle the way away from them is looked for; a blow from a mob this lately makes him back off from any foe in sight; the pause between two path searches. */
    private static final double BOW_START = CompanionArchery.BLADE_RANGE, BOW_STOP = CompanionArchery.BOW_RANGE, AWAY = 6;
    private static final int SHOT_TICKS = 60, SEARCH_EVERY = 10, AIR_TICKS = 20;
    /** A foe this near is on him: with no step back left from it, or one that has struck him since the back-off began (the game keeps a damage source forty ticks), he is cornered, and stays so while it is on him, up to {@code RENEW_TICKS} since the corner began. */
    private static final double ON_HIM = 3;
    private static final int RENEW_TICKS = 15 * 20;
    /** A crowd this many times his gear is the only one that sends him off a mine trip, and no blow, stall or shot corners him against it; this many times his reserve, he does not stand up for the player either. */
    private static final double OVERWHELMING = 2;
    /** The player's own record of who struck him is asked about for this long, as the goal that answers for him does (CompanionCombat.OwnerDefenseGoal). */
    private static final int PLAYER_STRUCK = 100;
    /** He stands up for a player no farther than this. */
    private static final double PLAYER_BY = 24;
    /** With no way up ({@link #standFast}): this long with nobody near ends the fight. */
    private static final int CALM_TICKS = 100;
    /** This near a place he has gone up from a crowd at, a trip does not go up from one again ({@link #fledFrom}). */
    private static final double FLED_REACH = 24;
    /** With a foe on him, this many ticks of backing off without getting this many blocks from where he was is no way out: a corner. */
    private static final int STALLED_TICKS = 30;
    /**
     * Shots at him: a hit this many ticks (one second) after the first of a series, with the back-off on, shows it does not take him out of the foe's fire; the first hit, or one in the same volley, says nothing yet. A pause longer than this between two hits ends the series;
     * a hit counts for this many ticks (as long as the game keeps a damage source). A blow corners him only this many ticks after the back-off began, or later.
     */
    private static final int SHOT_GRACE = 20, SHOT_SERIES = 100, SHOT_AGE = 40, BLOW_GRACE = 20;
    private static final double HEADWAY = 1;
    /** The weight of a boss (always dangerous) and of a mob not in the table. */
    static final int BOSS = 1000, UNKNOWN = 30;
    /** A system property for the runs that have no client to set the switch (a mine series on a GameTest server): {@code -Daicompanion.dangerSense=true}. */
    private static final String PROPERTY = "aicompanion.dangerSense";

    private final CompanionEntity c;
    /**
     * The player's setting «Оценивать опасность» (CompanionPreferences, not saved). Off until the client's first sync, which comes within two
     * seconds of joining a world: a world and the GameTests that never get one stand as they always did.
     */
    private boolean on = Boolean.getBoolean(PROPERTY);
    private List<Mob> foes = List.of();
    /** The foes of the last look that was a danger, until he is a match for those left of them: known also when he has walked out of their sight. */
    private List<Mob> crowd = List.of();
    /** The weight of the foes in sight, his reserve now and his gear alone (the reserve at full health, what {@link #overwhelming} is measured against): all as of the last look. */
    private double weight, reserve, gear;
    /** He stands up to a crowd he has no way up from: since {@link #standFast}, a foe last near at {@code stoodNear}. */
    private boolean stood;
    private long stoodNear;
    private long looked = Long.MIN_VALUE / 2, holdUntil = Long.MIN_VALUE / 2, lastFoe = Long.MIN_VALUE / 2, corneredUntil = Long.MIN_VALUE / 2, corneredSince = Long.MIN_VALUE / 2, askedAt = Long.MIN_VALUE / 2, searchAt;
    /** The kind of order held last, at {@code askedAt}: only the same one again within the window is obeyed. */
    private String askedOrder = "";
    /** Ticks off the ground, in a row. */
    private int airTicks;
    /** Where he stood when the foe on him began to stand over him, and since when: the back-off's headway is measured from here. */
    private Vec3 pressedAt;
    private long pressedSince;
    /** The companion's tick count when the back-off began: only a blow after it shows that the back-off does not take him clear. */
    private int backOffTick = Integer.MIN_VALUE / 2;
    /** The companion's tick count at the first and at the last ranged hit of the series now going (a shot noted while he backs off, {@link #shotCorner}); not reset when the back-off starts again. */
    private int shotFirst = Integer.MIN_VALUE / 2, shotLast = Integer.MIN_VALUE / 2;
    /** The last ranged hit of a mob that landed on him (not one the shield took): when (his tick count) and whose; {@link #landed}. */
    private int shotAt = Integer.MIN_VALUE / 2;
    /** The tick of the blow a look was forced for ({@link #fights}): one forced look for each blow; and how many searches for foes were made (for the tests). */
    private int lookedForBlow = Integer.MIN_VALUE / 2, looks;
    private Mob shotBy;
    /** Where he stood at each retreat from a crowd under the ground ({@link #fledFrom}); not saved. */
    private final List<BlockPos> climbs = new ArrayList<>();
    /** Obeying an order to attack until the fight is over; the guard's proposal to flee made in this fight; a foe has struck the player in it ({@link #standsUp}). */
    private boolean obeying, proposed, playerStruck;
    /** The game time the player last called him off the fight at: only a strike after it brings him in again. */
    private long calledOff = Long.MIN_VALUE / 2;
    /** When he last said that he backs off (ticks), and the pause before he says it again. */
    private long saidBackOff = Long.MIN_VALUE / 2;
    private static final int BACK_OFF_PAUSE = 20 * 20;
    /**
     * The game time the order being dispatched was asked at (the plan port sets it round each step, on the server thread), or -1: a held order's
     * five seconds count to the player's phrase, not to the moment a model's plan arrives.
     */
    private static long sentTick = -1;
    private static final java.util.Set<String> STOPS = java.util.Set.of("stop", "wait", "follow", "come", "enter_room", "stop_protect");

    CompanionDanger(CompanionEntity c) { this.c = c; }

    /** The player's setting. */
    public static void configure(CompanionEntity companion, boolean on) {
        CompanionDanger danger = companion.combat.danger;
        danger.on = on;
        if (!on) { danger.foes = List.of(); danger.obeying = danger.proposed = danger.playerStruck = danger.stood = false; danger.holdUntil = danger.askedAt = Long.MIN_VALUE / 2; danger.askedOrder = ""; danger.shotFirst = danger.shotLast = danger.shotAt = Integer.MIN_VALUE / 2; danger.shotBy = null; danger.climbs.clear(); }
    }

    /** Whether he holds back from a fight now, by a look made this tick (the GameTests and the orders; the goals use the look of the last half second). */
    public static boolean dangerous(CompanionEntity companion) {
        CompanionDanger danger = companion.combat.danger;
        danger.looked = Long.MIN_VALUE / 2;
        return danger.holdsOff();
    }

    /**
     * The plan port, round each step it dispatches: the game time the player asked at, -1 when not known (then the order's arrival counts).
     * Two clocks: the asked tick is the client's world time, the line's tick the server's; they differ by a tick or two (more when the server lags), and there is no margin: the client's yes (CompanionDangerAnswer) is judged by the same two numbers.
     */
    public static void sentAt(long tick) { sentTick = tick; }

    /** The two latest replies of the player, by the game time he spoke at (the client notes each: CompanionDangerAnswer.confirm), or {@code NO_REPLY}. Client state in a server class, one for the whole game (a LAN guest has no plans of his own). */
    private static final long NO_REPLY = Long.MIN_VALUE / 2;
    private static volatile long saidNow = NO_REPLY, saidBefore = NO_REPLY;
    /** The latest reply known when the last order was held; the replies are compared with it, on the client's clock alone (never with the server's tick of his line: the two clocks differ). */
    private long saidAtLine = NO_REPLY;

    /** The player said something (any reply, an order or not): it is the latest now, the one before it the one before. */
    public static void playerSaid(long tick) { saidBefore = saidNow; saidNow = tick; }

    /** A new world, or a test's end: no replies known, the check of replies is off. */
    public static void forgetSaid() { saidNow = saidBefore = NO_REPLY; }

    /** How many searches for foes he has made (for the tests: the looks are what costs). */
    public static int looks(CompanionEntity companion) { return companion.combat.danger.looks; }

    /** What he weighs now, for the journal and the tests: {@code {reserve, weight}} as of the last look. */
    public static double[] scales(CompanionEntity companion) { return new double[] {companion.combat.danger.reserve, companion.combat.danger.weight}; }

    /**
     * He holds back from a fight (CompanionCombat.leavesAlone): dangerous, not ordered into it (an order on foot, a hunt of either kind, or one obeyed), not
     * cornered, and not in the middle of a trip's climb or retreat, whose own fight rules stand. On a trip he holds off only from an overwhelming crowd ({@link #overwhelming}),
     * which takes him off the fight so the trip's retreat can start ({@link #tripAlarm}); below that he fights as with no danger sense, since the trip no longer retreats from it.
     */
    boolean holdsOff() {
        if (!on) return false;
        long now = c.level().getGameTime();
        boolean hot = look(now);
        // A standing guard stays (he proposes to flee instead, in look); swimming there is no stepping back, he fights or swims as ever; on a trip the retreat or climb has its own rules, the locating of the mine has no alarm to go up on, and below an overwhelming crowd the trip's wound rule stands.
        if (!hot || obeying || standsUp() || now < corneredUntil || c.work.fightsByOrder() || c.isProtecting() || c.isUnderWater() || stands()) return false;
        var trip = c.work.expedition;
        return !(trip.retreating() || trip.climbing() || trip.active() && ("LOCATE".equals(trip.stageName()) || !overwhelming()));
    }

    /**
     * The player is struck by one of a crowd too many for him: to the end of that fight he does not hold off, whoever the rest have turned on since, but for a hopeless one, twice his
     * reserve. Wounds count here: he goes behind the player when he is down to his last, and comes back when he has eaten or the crowd is thinner. The fight is over ten seconds after the
     * last danger, or with the player dead or gone.
     */
    private boolean standsUp() { return playerStruck && weight < OVERWHELMING * reserve; }

    /** A foe of the last look has struck the player within {@link #PLAYER_STRUCK} ticks. */
    private boolean strikesPlayer() {
        var player = c.getOwnerPlayer();
        if (!playerBy() || !(player.getLastHurtByMob() instanceof Mob foe) || !foes.contains(foe)) return false;
        int ago = player.tickCount - player.getLastHurtByMobTimestamp();
        return ago < PLAYER_STRUCK && c.level().getGameTime() - ago > calledOff;
    }

    private boolean playerBy() {
        var player = c.getOwnerPlayer();
        return player != null && player.isAlive() && player.level() == c.level() && c.distanceToSqr(player) <= PLAYER_BY * PLAYER_BY;
    }

    /**
     * A foe on him strikes him with its hand and no crowd twice his gear is the reason to go on: the blow is answered, dangerous or not (a loaf eaten between two blows
     * ends the danger). Asked by a goal that holds his legs and outranks both the melee goal and the back-off, where a blow corners him ({@link #fallBack}): the steps cut up out of
     * a pit (CompanionEntityGoals.RecoverRouteGoal), which lets go of him while this is true; neither of the two would get a turn, and nobody would ask whether he was struck
     * (run y44on, seed 20261031: fifteen blows in 290 ticks after a trip's alarm, no stroke back). With the setting off, never; unarmed on a task, or against a foe the trip
     * shuns (CompanionExpedition.shuns), not either: the steps go on there as before, since the melee goal would not fight it.
     * Asked every other tick while the steps go: the cheap tests come first (a hand's blow within reach, the game's own record of it), a search for foes only when the blow
     * is new and its giver was not seen at the last look, one such search for each blow, and the ordinary pace of looks otherwise.
     */
    boolean fights() {
        if (!on) return false;
        var source = c.getLastDamageSource();
        var attacker = c.getLastHurtByMob();
        if (source == null || !source.is(DamageTypes.MOB_ATTACK) || attacker == null || !attacker.isAlive() || c.distanceToSqr(attacker) >= ON_HIM * ON_HIM) return false;
        // The foe that struck him came after the last look (the half second, the second with nothing in sight): looked at again, so that the crowd it belongs to is weighed too.
        int blow = c.getLastHurtByMobTimestamp();
        if (blow != lookedForBlow && !foes.contains(attacker)) { lookedForBlow = blow; looked = Long.MIN_VALUE / 2; }
        look(c.level().getGameTime());
        return (!overwhelming() || stands()) && struckByFoeOnHim() && !c.work.expedition.shuns(attacker) && !c.combat.unarmedOnTask();
    }

    /**
     * A crowd twice his gear and more (the reserve at full health: wounds alone make no crowd overwhelming, they make him fight from a corner all the more) or a boss: the only danger that sends him off a mine trip. Below it he fights as with no danger sense and a wound still sends him up
     * (CompanionExpeditionFight.fleeable); an alarm at every crowd above his reserve sent him up for ordinary skirmishes (mine series on 1210aac28, scenarios mobs and water), and in a cave
     * episode, with a breach being sealed or the cave looked over, left the breach open and shunned the cave's air, so the mine was cut back to above it and the way down was lost
     * (run d44on7/descent, two creepers and a crowd at a breach).
     */
    private boolean overwhelming() { return weight >= OVERWHELMING * gear; }

    /**
     * On a mine trip, an overwhelming crowd ({@link #overwhelming}: twice his gear) he is not ordered into that is close or coming: the reason for the trip's own retreat (CompanionExpeditionDanger.now),
     * asked every tick. A crowd across a ravine or in a far corner of a cave is no reason to end the order: only a foe within {@link #START}
     * blocks or one set on him counts (as the back-off's).
     */
    boolean tripAlarm() {
        if (!on || !c.work.expedition.active() || obeying || !look(c.level().getGameTime()) || !overwhelming() || stands()) return false;
        return crowdNear();
    }

    /** Foes are close or coming, whatever sent him on the retreat he is in (CompanionExpeditionRetreat.rest): not only twice his gear, since a crowd he has thinned while resting is still about him. */
    boolean amongCrowd() { return on && crowdNear(); }

    /** No way up from this crowd (CompanionExpeditionRetreat.wayUp): no alarm and no holding off, the trip goes on by its own rules until nobody has been near for {@link #CALM_TICKS}. A wound still sends him up. */
    void standFast() {
        stood = true;
        stoodNear = c.level().getGameTime();
    }

    /** He does not go up from the crowd here: he has done so from this place, or found no way to; one gone round a corner for a moment is the same fight still. */
    private boolean stands() {
        if (wentUpHere()) return true;
        if (!stood) return false;
        long now = c.level().getGameTime();
        // Run out first: nobody asks while no danger is seen, and the next crowd would else take the silence over.
        if (now - stoodNear >= CALM_TICKS) stood = false;
        else if (crowdNear()) stoodNear = now;
        return stood;
    }

    /** A foe of the last look is close or coming: within {@link #START} blocks, or set on him. */
    boolean crowdNear() {
        look(c.level().getGameTime());
        for (Mob foe : foes) if (foe.isAlive() && (c.distanceToSqr(foe) < START * START || foe.getTarget() == c)) return true;
        return false;
    }

    /** A trip goes up from this crowd: the place is remembered, as one climb is all it gets (the goal ran the step again half a minute later, to a second climb from the same cave). */
    void fledFrom() {
        stood = false;
        climbs.add(c.blockPosition().immutable());
    }

    /** On a trip, near a place of an earlier climb. */
    private boolean wentUpHere() {
        if (!c.work.expedition.active()) return false;
        for (BlockPos place : climbs) if (c.blockPosition().distSqr(place) < FLED_REACH * FLED_REACH) return true;
        return false;
    }

    /** The journal's line of an alarm: what was weighed, who was seen, how far off and set on whom, and whether there is a way up. */
    void alarmed(boolean wayUp) {
        CompanionDiagnostics.event("", "danger_trip_alarm", "weight", weight, "gear", gear, "reserve", reserve, "way_up", wayUp, "foes", foes.stream().filter(Mob::isAlive)
                .map(foe -> foe.getType().toShortString() + " " + Math.round(c.distanceTo(foe) * 10) / 10.0 + (foe.getTarget() == null ? "" : foe.getTarget() == c ? " on him" : " on " + foe.getTarget().getType().toShortString())).toList());
    }

    /**
     * Those of the crowd who stand nearer to this place than he does are too many for him as well: a way through its midst is no way out (CompanionExpeditionWayBack). One foe alone
     * before him is struck down on the way.
     */
    boolean cutOff(Vec3 place) {
        double ahead = 0, his = c.distanceToSqr(place);
        for (Mob foe : foes) if (foe.isAlive() && foe.distanceToSqr(place) < his) ahead += weight(foe);
        return ahead > reserve;
    }

    /**
     * The same on his own way up, its cell {@code at} the nearest to him: those of the crowd on the cells above his, one coming off the next step over his head among them. One in his own cell, beside
     * his way or behind him is in nobody's way, though on stairs that turn it may be nearer their top in a straight line. Where he is not on that cell himself (beside his stairs, or on a step he has
     * cut and not yet written down, which CompanionExpedition does on his arrival), he has yet to get to it, and those on it are before him too (run q457 mobs-10).
     */
    boolean cutOff(List<BlockPos> way, int at) {
        BlockPos here = c.blockPosition();
        int next = way.get(at).equals(here) ? at + 1 : at;
        List<BlockPos> behind = way.subList(0, next), above = way.subList(next, way.size());
        double ahead = 0;
        for (Mob foe : foes) {
            BlockPos cell = foe.blockPosition();
            if (foe.isAlive() && !cell.equals(here) && !behind.contains(cell) && CompanionExpeditionRecord.nearest(above, cell, 1) >= 0) ahead += weight(foe);
        }
        return ahead > reserve;
    }

    /**
     * A foe he holds off from that keeps its distance and goes for nobody is no target of his: it stayed one for as long as it was in sight, and the
     * long goal stood «in danger» with it (series w44on, seed 314159, come: skeletons in the shade of a wood, four and a half minutes by the player).
     */
    boolean letsGo(LivingEntity target) {
        return target != null && !c.work.expedition.active() && c.distanceToSqr(target) >= START * START && holdsOff() && c.combat.leavesAlone(target) && !c.combat.provokes(target);
    }

    /** A foe of the crowd he backed off from stands so near this place that he would back off from it again there. */
    boolean guards(BlockPos place) {
        double range = c.archery.armed() ? BOW_STOP : STOP;
        for (Mob foe : crowd) if (foe.isAlive() && foe.distanceToSqr(Vec3.atCenterOf(place)) < range * range) return true;
        return false;
    }

    /** His tick count when he last began to back off: the work he had to leave asks whether that was since it last looked. */
    int backedOffAt() { return backOffTick; }

    /** Those left of the crowd he backed off from are too many for him no longer (dead, gone for good, or he is stronger now), or the setting is off. Merely out of his sight they still are. */
    boolean overcome() {
        double left = 0;
        for (Mob foe : crowd) if (foe.isAlive()) left += weight(foe);
        return !on || left <= reserve;
    }

    /** A look when it is due, then whether the danger stands. */
    private boolean look(long now) {
        if (now - looked >= (foes.isEmpty() ? LOOK_IDLE : LOOK_EVERY)) {
            looked = now;
            looks++;
            foes = c.level() instanceof ServerLevel level ? see(level) : List.of();
            // Ten seconds with no foe in sight since the last one end the fight he was ordered into; the next one is a new fight.
            if (now - lastFoe > FIGHT_OVER) obeying = proposed = false;
            if (playerStruck && (now - holdUntil > FIGHT_OVER || !playerBy())) playerStruck = false;
            if (!foes.isEmpty() || !crowd.isEmpty()) {
                gear = gear();
                reserve = gear * Math.min(1, c.getHealth() / c.getMaxHealth() / HEALTHY);
                if (overcome()) crowd = List.of();
            }
            if (!foes.isEmpty()) {
                lastFoe = now;
                weight = 0;
                for (Mob foe : foes) weight += weight(foe);
                if (!playerStruck && reserve < weight && strikesPlayer()) {
                    playerStruck = true;
                    CompanionDiagnostics.event("", "danger_player_struck", "weight", weight, "reserve", reserve, "stands_up", standsUp());
                }
                // A corner lasts while a foe is on him: the five seconds run from the last look that found one, so he is not sent off again with the foe at his side.
                // Not against a crowd he cannot take (a warden he never strikes would hold him there) and not for ever: after RENEW_TICKS the back-off is tried again.
                if (now < corneredUntil && now - corneredSince < RENEW_TICKS && !overwhelming() && (shotByFoe() || onHim())) corneredUntil = now + CORNERED_TICKS;
                if (reserve < weight) { holdUntil = now + HOLD; crowd = foes; if (c.isProtecting() && !proposed && !obeying) propose(); }
            }
        }
        return now < holdUntil;
    }

    /** The hostile mobs (what he fights, and an {@code Enemy} he does not: a slime, a shulker; a flying one, a ghast or a phantom, is left out: he cannot step back from it) in his line of sight within {@link #SIGHT} that he would fight: a neutral one only when it is set on him or the player; a warden is counted though he never fights it. */
    private List<Mob> see(ServerLevel level) {
        return level.getEntitiesOfClass(Mob.class, c.getBoundingBox().inflate(SIGHT), foe -> foe.isAlive() && !(foe instanceof net.minecraft.world.entity.FlyingMob)
                && (CompanionCombat.hostile(foe) || foe instanceof net.minecraft.world.entity.monster.Enemy)
                && c.distanceToSqr(foe) <= SIGHT * SIGHT && (foe instanceof net.minecraft.world.entity.monster.warden.Warden || c.combat.fairTarget(foe, c.combat.provokes(foe))) && c.hasLineOfSight(foe));
    }

    /**
     * What a foe weighs against him (Borya's table, cut to the mobs of this game, with the owner's reckoning on top: a skeleton 8, a wither skeleton 25,
     * a vindicator and an enderman 24, a ravager 60, a tiny slime 0). A zombie is the unit.
     */
    static int weight(Mob foe) {
        if (foe instanceof net.minecraft.world.entity.boss.wither.WitherBoss || foe instanceof net.minecraft.world.entity.monster.ElderGuardian
                || foe instanceof net.minecraft.world.entity.monster.warden.Warden) return BOSS;
        if (foe instanceof net.minecraft.world.entity.monster.Ravager) return 60;
        if (foe instanceof net.minecraft.world.entity.monster.Evoker) return 30;
        if (foe instanceof net.minecraft.world.entity.monster.Vindicator || foe instanceof net.minecraft.world.entity.monster.EnderMan) return 24;
        // A wither skeleton is an AbstractSkeleton too: asked before the common one.
        if (foe instanceof net.minecraft.world.entity.monster.WitherSkeleton) return 25;
        if (foe instanceof net.minecraft.world.entity.monster.Illusioner) return 20;
        if (foe instanceof net.minecraft.world.entity.monster.Guardian || foe instanceof net.minecraft.world.entity.monster.breeze.Breeze
                || foe instanceof net.minecraft.world.entity.monster.Zoglin || foe instanceof net.minecraft.world.entity.monster.Shulker) return 16;
        if (foe instanceof net.minecraft.world.entity.monster.piglin.Piglin) return 10;
        if (foe instanceof net.minecraft.world.entity.monster.Creeper) return 12;
        if (foe instanceof net.minecraft.world.entity.monster.AbstractSkeleton) return 8;
        if (foe instanceof net.minecraft.world.entity.monster.Witch || foe instanceof net.minecraft.world.entity.monster.Blaze
                || foe instanceof net.minecraft.world.entity.monster.Pillager || foe instanceof net.minecraft.world.entity.monster.piglin.PiglinBrute
                || foe instanceof net.minecraft.world.entity.monster.hoglin.Hoglin || foe instanceof net.minecraft.world.entity.monster.Vex) return 16;
        if (foe instanceof net.minecraft.world.entity.monster.Zombie zombie) return zombie.isBaby() ? 8 : 6;
        if (foe instanceof net.minecraft.world.entity.monster.Spider) return 6;
        if (foe instanceof net.minecraft.world.entity.monster.Slime slime) return slime.isTiny() && !(slime instanceof net.minecraft.world.entity.monster.MagmaCube) ? 0 : Math.min(8, 2 * slime.getSize());
        if (foe instanceof net.minecraft.world.entity.monster.Silverfish || foe instanceof net.minecraft.world.entity.monster.Endermite) return 2;
        return UNKNOWN;
    }

    /** His gear: 10 + the best blade + a bow with arrows + a shield + armour; his reserve is this times the share of his health (whole above three quarters, then in proportion). */
    private double gear() {
        double blade = blade(c.getMainHandItem());
        for (ItemStack stack : c.companionInventory) if (!c.carriedForPlayer(stack)) blade = Math.max(blade, blade(stack));
        return BASE + blade + (c.archery.armed() ? BOW : 0) + (c.getOffhandItem().canPerformAction(ItemAbilities.SHIELD_BLOCK) ? SHIELD : 0)
                + c.getArmorValue() / 2.0 + c.getAttributeValue(Attributes.ARMOR_TOUGHNESS) / 2;
    }

    /** Borya's blade: three for each point of damage above three, damage taken at the pace of a sword (an axe, a blow in two seconds, is worth half). Wood 3, stone 6, iron 9, diamond 12, netherite 15. */
    private static double blade(ItemStack stack) {
        if (!CompanionEquipment.isMelee(stack)) return 0;
        double damage = 1;
        for (var entry : stack.getAttributeModifiers().modifiers())
            if (entry.attribute().is(Attributes.ATTACK_DAMAGE) && entry.slot().test(EquipmentSlot.MAINHAND)
                    && entry.modifier().operation() == AttributeModifier.Operation.ADD_VALUE) damage += entry.modifier().amount();
        return Math.max(0, 3 * (damage * CompanionCombat.attackSpeed(stack) / 1.6 - 3));
    }

    /**
     * An order to attack (CompanionEvents.executeAction): null lets it through; else the result that holds it, his line in the message. The
     * first order in a danger is held; the same order again, asked within five seconds after that line, is obeyed to the end of the fight. The same: a hunt
     * for a drop is the drop and the count asked for (another item or count is another order, held in its turn), a hunt of monsters and a guard are known by the kind alone.
     * The same order from a plan counts only from the player's latest reply, with nothing said between the reply that gave the held order and it ({@link #playerSaid}); the steps of one plan share the moment of the reply, so a step before the attack does not spoil it.
     * The five seconds run to the moment the player asked ({@link #sentAt}, taken from the plan's asked point; a model's plan reaches the server
     * seconds later), or to the order's arrival where that is not known (a command from a test or the server's own).
     */
    CompanionActionResult holds(String kind, String item, int count) {
        String order = "hunt_drop".equals(kind) ? kind + " " + count + " " + item : kind;
        if (!on) return null;
        // An order that ends what he was ordered into (stop, wait, follow, come, leaving the guard) ends the obeying too, and the player's fight until he is struck again.
        if (STOPS.contains(kind)) { obeying = playerStruck = false; calledOff = c.level().getGameTime(); askedAt = Long.MIN_VALUE / 2; askedOrder = ""; return null; }
        if (!kind.equals("hunt_mobs") && !kind.equals("hunt_drop") && !kind.equals("protect")) return null;
        long now = c.level().getGameTime();
        looked = Long.MIN_VALUE / 2;
        look(now);
        // The look the order asks for is the freshest: no foe left in sight, or none that outweighs him, and a danger held from before is over.
        if (foes.isEmpty() || reserve >= weight) holdUntil = Long.MIN_VALUE / 2;
        if (!holdsOff()) return null;
        long asked = sentTick >= 0 ? sentTick : now;
        // A plan's order is a repeat only from the player's latest reply with nothing said between the reply that gave the held order and it: the bare «да» the model turned into this attack after a «какая погода» is not.
        boolean ownReply = sentTick < 0 || saidNow == NO_REPLY || asked == saidNow && saidBefore == saidAtLine;
        if (ownReply && order.equals(askedOrder) && asked >= askedAt && asked - askedAt <= REPEAT_TICKS) {
            obeying = true; lastFoe = now; askedAt = Long.MIN_VALUE / 2; askedOrder = "";
            CompanionDiagnostics.event("", "danger_obeyed", "order", order, "weight", weight, "reserve", reserve);
            return null;
        }
        askedAt = now; askedOrder = order; saidAtLine = saidNow;
        CompanionInstantLines.Event reason = reason(CompanionInstantLines.Event.DANGER);
        CompanionDiagnostics.event("", "danger_held", "order", order, "weight", weight, "reserve", reserve, "reason", reason.name());
        return CompanionActionResult.blocked(c.social.quip(reason));
    }

    /** The line by what is wrong with him: health under half, then no armour at all, else {@code crowd}. */
    private CompanionInstantLines.Event reason(CompanionInstantLines.Event crowd) {
        return c.getHealth() < c.getMaxHealth() / 2 ? CompanionInstantLines.Event.DANGER_HEALTH
                : c.getArmorValue() == 0 ? CompanionInstantLines.Event.DANGER_ARMOUR : crowd;
    }

    /** The back-off begins (CompanionCombat.StepOffGoal.start): a word of his own about it, at most once in twenty seconds, if he is near enough to be heard. */
    void backOffBegan() {
        airTicks = 0;
        pressedAt = null;
        backOffTick = c.tickCount;
        long now = c.level().getGameTime();
        if (now - saidBackOff >= BACK_OFF_PAUSE && c.social.shout(reason(CompanionInstantLines.Event.BACK_OFF))) saidBackOff = now;
    }

    /** Guarding when a crowd comes: one proposal to leave in a fight, said aloud even with his own talk switched off, as the refusal of an order is (the player's yes ends the guard; silence or a no leaves him guarding). Tried again at the next look when the player was out of earshot. */
    private void propose() {
        if (c.social.offer(CompanionInstantLines.Event.FLEE_ASK)) {
            proposed = true;
            CompanionDiagnostics.event("", "danger_flee_asked", "weight", weight, "reserve", reserve);
        }
    }

    /** Nowhere to step back to: he fights for the next five seconds. */
    void cornered() {
        pressedAt = null;
        long now = c.level().getGameTime();
        if (now >= corneredUntil) corneredSince = now;
        corneredUntil = now + CORNERED_TICKS;
        CompanionDiagnostics.event("", "danger_cornered", "weight", weight, "reserve", reserve);
    }

    /**
     * He backs off now (CompanionCombat.StepOffGoal): dangerous, a foe in sight within {@link #START} (once on the move, {@link #STOP}), and not on a
     * mine trip, whose retreat is its own. At a job of his only the foes set on him or the player count: from a crowd that goes for nobody the back-off
     * took his legs and the job walked him back, over and over, until the order's time was out. Wood waits such a crowd out by its own rule
     * (GatherLogsGoal.leaveToFoes).
     */
    boolean retreats(boolean going) {
        if (!holdsOff() || c.work.expedition.active()) return false;
        // With a bow he shoots from afar and backs off from a foe within the blade's reach; shot at by a mob, he backs off from any foe in sight.
        boolean bow = c.archery.armed(), shot = !bow && c.getLastHurtByMob() != null && c.tickCount - c.getLastHurtByMobTimestamp() < SHOT_TICKS;
        double range = shot ? SIGHT : bow ? going ? BOW_STOP : BOW_START : going ? STOP : START;
        boolean job = c.work.isActive() && !c.gatheringLogs || c.gatheringDirt;
        for (Mob foe : foes) if (foe.isAlive() && (!job || c.combat.provokes(foe)) && c.distanceToSqr(foe) < range * range) return true;
        return false;
    }

    /**
     * One tick of the back-off, false when he is cornered: a foe is on him ({@link #ON_HIM}) and there is no step back from it and no way
     * away. Near the player, he walks to a spot two blocks behind him, away from the foes (the path made again every half second, not every
     * tick); with no player near, or no way to the spot, a step back from the foe on him (CompanionFootwork.withdraw, within six blocks of
     * where he stands) and, when that finds none (a foe it does not see: a bowman, a creeper), a walk of six blocks away from the foes' middle.
     * With nobody on him he walks away the same way. At the spot, or on his way to it, with nobody on him, he is not cornered. In the air
     * there is nothing to do and a path is not searched; a fall of more than a second corners him (he fights, or swims, as ever). Cornered is only what a search found, a back-off that gets him nowhere under a foe on him ({@link #stalled}), a blow some time after it began ({@link #BLOW_GRACE}), or shots that keep coming ({@link #shotCorner}); none of them against a crowd twice his gear ({@link #overwhelming}): between two searches he waits.
     * Against any crowd, a foe on him and no way at all, the search that found no way to the spot nor away, and no step back, corners him.
     */
    boolean fallBack(ServerLevel level) {
        if (!c.onGround() && !c.onClimbable()) return ++airTicks <= AIR_TICKS;
        airTicks = 0;
        boolean pressed = onHim();
        long now = level.getGameTime();
        boolean stalled = stalled(pressed, now), shots = shotCorner();
        if (!overwhelming() && (stalled || pressed && struckSinceBackOff() || shots)) return false;
        boolean noWay = false;
        Vec3 spot = behindPlayer();
        boolean there = spot != null && c.position().distanceToSqr(spot) <= ARRIVED * ARRIVED;
        if (!there) {
            var route = c.work.route;
            if (!route.done() && !route.stuck() && now < searchAt) return true;
            if (spot != null && now >= searchAt) {
                if (attempt(spot, now)) return true;
                noWay = true;
            }
        }
        if (!pressed) {
            if (spot == null && now >= searchAt) attempt(null, now);
            return true;
        }
        // Between two searches (the last walk is over, the next try not due) he is not cornered: that is known only from a try that found no way, which a try of this tick (the spot, then away) may have been.
        return withdraw(level) || !noWay && (now < searchAt || attempt(null, now));
    }

    /** Some foe in sight is within {@link #ON_HIM}. */
    private boolean onHim() {
        for (Mob foe : foes) if (foe.isAlive() && c.distanceToSqr(foe) < ON_HIM * ON_HIM) return true;
        return false;
    }

    /**
     * A hit landed on him (CompanionEntity.hurt, so not one the shield stopped): a ranged one of a mob (an arrow, a potion, a fireball: the thing that struck is not the mob itself) is noted with its tick and its shooter.
     * The game's own last damage source and hurt-by stamp are moved by a blow the shield stops and by a fire or poison tick, and do not tell a shot from a blow.
     */
    void landed(net.minecraft.world.damagesource.DamageSource source) {
        if (on && source.getEntity() instanceof Mob shooter && source.getDirectEntity() != shooter) { shotAt = c.tickCount; shotBy = shooter; }
    }

    /** The last ranged hit ({@link #landed}) is not older than {@link #SHOT_AGE} ticks and is of a foe in sight (a creeper's blast is not a shot: what struck is the creeper itself). */
    private boolean shotByFoe() {
        return c.tickCount - shotAt <= SHOT_AGE && shotBy != null && shotBy.isAlive() && foes.contains(shotBy);
    }

    /**
     * Noted every tick of the back-off (not in the air, and not while a corner stands): a ranged hit of a foe in sight ({@link #landed}) opens a series of hits when none came within {@link #SHOT_SERIES} ticks before it, else joins the series going; a hit that landed up to {@link #SHOT_AGE} ticks before the back-off began is noted with its first tick.
     * A corner when one is on him that came {@link #SHOT_GRACE} ticks or more after the first of its series: the back-off has not taken him out of the foe's fire, however far the foe stands. The first hit never is one, nor is a hit of the
     * same volley, nor a skeleton's first arrow after a long back-off from something else; a back-off that starts again after a pause does not start the count again, since the series is not the back-off's.
     * Only while what he sees still outweighs him: the crowd at the edge of his sight may be one foe of it at a look, and no danger is no corner to fight from.
     */
    private boolean shotCorner() {
        boolean shot = shotByFoe();
        if (shot && shotAt != shotLast) {
            if (shotAt - shotLast > SHOT_SERIES) shotFirst = shotAt;
            shotLast = shotAt;
        }
        return shot && reserve < weight && shotLast - shotFirst >= SHOT_GRACE;
    }

    /**
     * A foe on him struck him with its own hand (the game's last damage source; an arrow or a blast is not) {@link #BLOW_GRACE} ticks or more after the back-off began: the back-off has not taken him out of its reach.
     * A blow from before it says nothing of it, nor does one of a foe that stood on him as it began: a wounded man in good gear outruns zombies, which a corner at the first blow would hold among them.
     */
    private boolean struckSinceBackOff() {
        return c.getLastHurtByMobTimestamp() - backOffTick >= BLOW_GRACE && struckByFoeOnHim();
    }

    /** A foe in sight within {@link #ON_HIM} struck him with its own hand lately (the game's last damage source, kept forty ticks; an arrow or a blast is not one). */
    private boolean struckByFoeOnHim() {
        var source = c.getLastDamageSource();
        if (source == null || !source.is(DamageTypes.MOB_ATTACK)) return false;
        var attacker = c.getLastHurtByMob();
        for (Mob foe : foes) if (foe == attacker && foe.isAlive() && c.distanceToSqr(foe) < ON_HIM * ON_HIM) return true;
        return false;
    }

    /**
     * A back-off that answers «going» and does not go (a way that leads nowhere, a step the body cannot make, a search that is never done) while a foe is on him
     * is a corner all the same: no headway for {@link #STALLED_TICKS} with a foe on him. One position check a tick, no search.
     */
    private boolean stalled(boolean pressed, long now) {
        if (!pressed || pressedAt == null || c.position().distanceToSqr(pressedAt) > HEADWAY * HEADWAY) {
            pressedAt = pressed ? c.position() : null;
            pressedSince = now;
            return false;
        }
        return now - pressedSince >= STALLED_TICKS;
    }

    /** One try at a way, a search a half second: to the spot behind the player, and when that is not reachable (a pillar, a ledge), away from the foes as with no spot. */
    private boolean attempt(Vec3 spot, long now) {
        return spot != null && walkTo(Set.of(BlockPos.containing(spot)), 1, false, now) || walkTo(awayFrom(), 2, true, now);
    }

    /**
     * Walks to one of these cells ({@code away}: from the foes) by the single route (pathfinding ticket 06), as every way he walks to a spot; false when there is none.
     * The search goes on over some ticks and answers null meanwhile: that is no way known yet, not none, and it is asked again next tick.
     */
    private boolean walkTo(Set<BlockPos> cells, int accuracy, boolean away, long now) {
        var route = c.work.route;
        searchAt = now + SEARCH_EVERY;
        int busy = route.busyAnswers();
        var path = cells.isEmpty() ? null : route.toCells(cells, accuracy);
        if (path != null && (!away || movesAway(path))) { route.walk(path, RUN); return true; }
        if (path != null || route.busyAnswers() == busy) return false;
        searchAt = now;
        return true;
    }

    /** A way away from the foes starts away from them: a path out of a pocket past the crowd, which the search does not mind, is no step back. */
    private boolean movesAway(net.minecraft.world.level.pathfinder.Path path) {
        Vec3 middle = middle();
        if (middle == null || path.getNodeCount() < 2) return true;
        var node = path.getNode(Math.min(2, path.getNodeCount() - 1));
        return Math.hypot(node.x + .5 - middle.x, node.z + .5 - middle.z) > Math.hypot(c.getX() - middle.x, c.getZ() - middle.z);
    }

    private boolean withdraw(ServerLevel level) {
        c.combat.footwork.begin();
        return c.combat.footwork.withdraw(level);
    }

    /** The middle of the foes in sight, or null with none. */
    private Vec3 middle() {
        double x = 0, z = 0;
        int n = 0;
        for (Mob foe : foes) if (foe.isAlive()) { x += foe.getX(); z += foe.getZ(); n++; }
        return n == 0 ? null : new Vec3(x / n, 0, z / n);
    }

    /** Two blocks behind the player, on the line from the foes' middle through him, or null when the player is not near or no foe is about. */
    private Vec3 behindPlayer() {
        var player = c.getOwnerPlayer();
        Vec3 middle = middle();
        // With a bow, not behind the player: that is on the line from the foes through him, and he would not loose an arrow through the player.
        if (player == null || middle == null || c.archery.armed() || player.level() != c.level() || c.distanceToSqr(player) > NEAR_PLAYER * NEAR_PLAYER) return null;
        double dx = player.getX() - middle.x, dz = player.getZ() - middle.z, length = Math.hypot(dx, dz);
        if (length < 1.0E-3) return null;
        return new Vec3(player.getX() + dx / length * BEHIND, player.getY(), player.getZ() + dz / length * BEHIND);
    }

    /** Cells {@link #AWAY} blocks from him straight away from the foes' middle and turned off it by a quarter and a half turn each way, within the follow distance of the player when he is near. */
    private Set<BlockPos> awayFrom() {
        Vec3 middle = middle();
        if (middle == null) return Set.of();
        double dx = c.getX() - middle.x, dz = c.getZ() - middle.z, length = Math.hypot(dx, dz);
        if (length < 1.0E-3) { dx = 1; dz = 0; length = 1; }
        var player = c.getOwnerPlayer();
        boolean near = player != null && player.level() == c.level() && c.distanceToSqr(player) <= NEAR_PLAYER * NEAR_PLAYER;
        Set<BlockPos> cells = new java.util.HashSet<>();
        for (double turn : new double[] {0, Math.PI / 4, -Math.PI / 4, Math.PI / 2, -Math.PI / 2}) {
            double x = c.getX() + (dx * Math.cos(turn) - dz * Math.sin(turn)) / length * AWAY, z = c.getZ() + (dx * Math.sin(turn) + dz * Math.cos(turn)) / length * AWAY;
            // Near the player he stays within his reach of him: a cell farther from the player than the follow distance is no way away.
            if (!near || player.distanceToSqr(x, player.getY(), z) <= NEAR_PLAYER * NEAR_PLAYER) cells.add(BlockPos.containing(x, c.getY(), z));
        }
        return cells;
    }
}
