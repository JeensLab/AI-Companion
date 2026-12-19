package dev.aicompanion.entity;

import dev.aicompanion.CompanionDiagnostics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ItemAbilities;

import java.util.List;

/**
 * «Fight or not» (ticket 44): his reserve (weapon, bow, shield, armour, times his share of health) against the summed weights of the
 * hostile mobs he can see, after Borya's «Уверенность» (borya/3-combat.md). Dangerous: the reserve is the smaller. Dangerous and not ordered,
 * he does not strike (CompanionCombat.leavesAlone) and backs off: behind the player when he is near, else away from the foe, and on a mine
 * trip by the trip's own retreat (CompanionExpeditionDanger). An order to attack (hunt_mobs, protect) in danger is held once with a line of his
 * own; the same order again within five seconds of that line, or one already on foot (a hunt), is obeyed until the fight is over: ten seconds
 * with no foe in sight. Cornered (nowhere to step back to) he fights. Only mobs in his line of sight count: what is behind a wall is no danger
 * to him yet (what he hears is ticket 85). Looked at every half second to a second, and only when something asks: switched off, one boolean.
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
    /** A foe this near is on him: with no step back left from it he is cornered. */
    private static final double ON_HIM = 3;
    /** The weight of a boss (always dangerous) and of a mob not in the table. */
    static final int BOSS = 1000, UNKNOWN = 30;

    private final CompanionEntity c;
    /**
     * The player's setting «Оценивать опасность» (CompanionPreferences, not saved). Off until the client's first sync, which comes within two
     * seconds of joining a world: a world and the GameTests that never get one stand as they always did.
     */
    private boolean on;
    private List<Mob> foes = List.of();
    private double weight, reserve;
    private long looked = Long.MIN_VALUE / 2, holdUntil = Long.MIN_VALUE / 2, lastFoe = Long.MIN_VALUE / 2, corneredUntil = Long.MIN_VALUE / 2, askedAt = Long.MIN_VALUE / 2;
    private boolean obeying;
    /** When he last said that he backs off (ticks), and the pause before he says it again. */
    private long saidBackOff = Long.MIN_VALUE / 2;
    private static final int BACK_OFF_PAUSE = 20 * 20;
    /**
     * The game time the order being dispatched was asked at (the plan port sets it round each step, on the server thread), or -1: a held order's
     * five seconds count to the player's phrase, not to the moment a model's plan arrives.
     */
    private static long sentTick = -1;

    CompanionDanger(CompanionEntity c) { this.c = c; }

    /** The player's setting. */
    public static void configure(CompanionEntity companion, boolean on) {
        CompanionDanger danger = companion.combat.danger;
        danger.on = on;
        if (!on) { danger.foes = List.of(); danger.obeying = false; danger.holdUntil = danger.askedAt = Long.MIN_VALUE / 2; }
    }

    /** Whether he holds back from a fight now, by a look made this tick (the GameTests and the orders; the goals use the look of the last half second). */
    public static boolean dangerous(CompanionEntity companion) {
        CompanionDanger danger = companion.combat.danger;
        danger.looked = Long.MIN_VALUE / 2;
        return danger.holdsOff();
    }

    /** The plan port, round each step it dispatches: the game time the player asked at, -1 when not known (then the order's arrival counts). */
    public static void sentAt(long tick) { sentTick = tick; }

    /** What he weighs now, for the journal and the tests: {@code {reserve, weight}} as of the last look. */
    public static double[] scales(CompanionEntity companion) { return new double[] {companion.combat.danger.reserve, companion.combat.danger.weight}; }

    /**
     * He holds back from a fight (CompanionCombat.leavesAlone): dangerous, not ordered into it (an order on foot, a hunt, or one obeyed), not
     * cornered, and not in the middle of a trip's climb or retreat, whose own fight rules stand. On a trip it only takes him off the fight, so the
     * trip's retreat can start ({@link #tripAlarm}).
     */
    boolean holdsOff() {
        if (!on) return false;
        long now = c.level().getGameTime();
        boolean hot = look(now);
        if (!hot || obeying || now < corneredUntil || c.work.isHunting()) return false;
        var trip = c.work.expedition;
        return !(trip.retreating() || trip.climbing());
    }

    /** On a mine trip, a danger he is not ordered into: the reason for the trip's own retreat (CompanionExpeditionDanger.now), asked every tick. */
    boolean tripAlarm() {
        return on && c.work.expedition.active() && !obeying && look(c.level().getGameTime());
    }

    /** A look when it is due, then whether the danger stands. */
    private boolean look(long now) {
        if (now - looked >= (foes.isEmpty() ? LOOK_IDLE : LOOK_EVERY)) {
            looked = now;
            foes = c.level() instanceof ServerLevel level ? see(level) : List.of();
            // Ten seconds with no foe in sight since the last one end the fight he was ordered into; the next one is a new fight.
            if (obeying && now - lastFoe > FIGHT_OVER) obeying = false;
            if (!foes.isEmpty()) {
                lastFoe = now;
                weight = 0;
                for (Mob foe : foes) weight += weight(foe);
                reserve = reserve();
                if (reserve < weight) holdUntil = now + HOLD;
            }
        }
        return now < holdUntil;
    }

    /** The hostile mobs in his line of sight within {@link #SIGHT} that he would fight: a neutral one only when it is set on him or the player. */
    private List<Mob> see(ServerLevel level) {
        return level.getEntitiesOfClass(Mob.class, c.getBoundingBox().inflate(SIGHT), foe -> foe.isAlive() && CompanionCombat.hostile(foe)
                && c.distanceToSqr(foe) <= SIGHT * SIGHT && c.combat.fairTarget(foe, c.combat.provokes(foe)) && c.hasLineOfSight(foe));
    }

    /** What a foe weighs against him (Borya's table, cut to the mobs of this game). A zombie is the unit. */
    static int weight(Mob foe) {
        if (foe instanceof net.minecraft.world.entity.boss.wither.WitherBoss || foe instanceof net.minecraft.world.entity.monster.ElderGuardian) return BOSS;
        if (foe instanceof net.minecraft.world.entity.monster.Creeper) return 12;
        if (foe instanceof net.minecraft.world.entity.monster.AbstractSkeleton) return 15;
        if (foe instanceof net.minecraft.world.entity.monster.Witch || foe instanceof net.minecraft.world.entity.monster.Blaze
                || foe instanceof net.minecraft.world.entity.monster.Vindicator || foe instanceof net.minecraft.world.entity.monster.Pillager
                || foe instanceof net.minecraft.world.entity.monster.piglin.PiglinBrute || foe instanceof net.minecraft.world.entity.monster.EnderMan
                || foe instanceof net.minecraft.world.entity.monster.hoglin.Hoglin || foe instanceof net.minecraft.world.entity.monster.Vex) return 16;
        if (foe instanceof net.minecraft.world.entity.monster.Zombie zombie) return zombie.isBaby() ? 8 : 6;
        if (foe instanceof net.minecraft.world.entity.monster.Spider) return 6;
        if (foe instanceof net.minecraft.world.entity.monster.Slime slime) return Math.min(8, 2 * slime.getSize());
        if (foe instanceof net.minecraft.world.entity.monster.Silverfish || foe instanceof net.minecraft.world.entity.monster.Endermite) return 2;
        return UNKNOWN;
    }

    /** His reserve: (10 + the best blade + a bow with arrows + a shield + armour) times the share of his health (whole above three quarters, then in proportion). */
    private double reserve() {
        double blade = blade(c.getMainHandItem());
        for (ItemStack stack : c.companionInventory) if (!c.carriedForPlayer(stack)) blade = Math.max(blade, blade(stack));
        double gear = blade + (c.archery.armed() ? BOW : 0) + (c.getOffhandItem().canPerformAction(ItemAbilities.SHIELD_BLOCK) ? SHIELD : 0)
                + c.getArmorValue() / 2.0 + c.getAttributeValue(Attributes.ARMOR_TOUGHNESS) / 2;
        return (BASE + gear) * Math.min(1, c.getHealth() / c.getMaxHealth() / HEALTHY);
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
     * first order in a danger is held; the same kind of order again, asked within five seconds after that line, is obeyed to the end of the fight.
     * The five seconds run to the moment the player asked ({@link #sentAt}, taken from the plan's asked point; a model's plan reaches the server
     * seconds later), or to the order's arrival where that is not known (a command from a test or the server's own).
     */
    CompanionActionResult holds(String order) {
        if (!on || !order.equals("hunt_mobs") && !order.equals("protect")) return null;
        looked = Long.MIN_VALUE / 2;
        if (!holdsOff()) return null;
        long now = c.level().getGameTime(), asked = sentTick >= 0 ? sentTick : now;
        if (asked >= askedAt && asked - askedAt <= REPEAT_TICKS) {
            obeying = true; lastFoe = now; askedAt = Long.MIN_VALUE / 2;
            CompanionDiagnostics.event("", "danger_obeyed", "order", order, "weight", weight, "reserve", reserve);
            return null;
        }
        askedAt = now;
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
        long now = c.level().getGameTime();
        if (now - saidBackOff >= BACK_OFF_PAUSE && c.social.shout(reason(CompanionInstantLines.Event.BACK_OFF))) saidBackOff = now;
    }

    /** Nowhere to step back to: he fights for the next five seconds. */
    void cornered() {
        corneredUntil = c.level().getGameTime() + CORNERED_TICKS;
        CompanionDiagnostics.event("", "danger_cornered", "weight", weight, "reserve", reserve);
    }

    /**
     * He backs off now (CompanionCombat.StepOffGoal): dangerous, a foe in sight within {@link #START} (once on the move, {@link #STOP}), and not on a
     * mine trip, whose retreat is its own.
     */
    boolean retreats(boolean going) {
        if (!holdsOff() || c.work.expedition.active()) return false;
        double range = going ? STOP : START;
        for (Mob foe : foes) if (foe.isAlive() && c.distanceToSqr(foe) < range * range) return true;
        return false;
    }

    /**
     * One tick of the back-off, false when he is cornered: a foe is on him ({@link #ON_HIM}) and there is no step back from it. Near the player,
     * to a spot two blocks behind him, away from the foes; with no player near, or no way to the spot, a step back from the foe on him
     * (CompanionFootwork.withdraw, within six blocks of where he began). At the spot, or on his way there, with nobody on him, he is not cornered.
     */
    boolean fallBack(ServerLevel level) {
        boolean pressed = false;
        for (Mob foe : foes) pressed |= foe.isAlive() && c.distanceToSqr(foe) < ON_HIM * ON_HIM;
        Vec3 spot = behindPlayer();
        if (spot != null && c.position().distanceToSqr(spot) > ARRIVED * ARRIVED) {
            // On the way he is not re-routed every tick: the path is made again every half second, or when it is done.
            if (c.tickCount % 10 != 0 && !c.getNavigation().isDone()) return true;
            if (c.getNavigation().moveTo(spot.x, spot.y, spot.z, RUN)) return true;
        }
        return !pressed || c.combat.footwork.withdraw(level);
    }

    /** Two blocks behind the player, on the line from the foes' middle through him, or null when the player is not near or no foe is about. */
    private Vec3 behindPlayer() {
        var player = c.getOwnerPlayer();
        if (player == null || player.level() != c.level() || c.distanceToSqr(player) > NEAR_PLAYER * NEAR_PLAYER) return null;
        double x = 0, z = 0;
        int n = 0;
        for (Mob foe : foes) if (foe.isAlive()) { x += foe.getX(); z += foe.getZ(); n++; }
        if (n == 0) return null;
        double dx = player.getX() - x / n, dz = player.getZ() - z / n, length = Math.hypot(dx, dz);
        if (length < 1.0E-3) return null;
        return new Vec3(player.getX() + dx / length * BEHIND, player.getY(), player.getZ() + dz / length * BEHIND);
    }
}
