package dev.aicompanion.entity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.Drowned;
import net.minecraft.world.entity.monster.MagmaCube;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.monster.hoglin.Hoglin;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.TridentItem;

import java.util.EnumSet;

final class CompanionCombat {
    final CompanionEntity c;
    final CompanionFootwork footwork;
    final CompanionGuardWatch guardWatch;
    final CompanionCrit crit;
    final CompanionDanger danger;
    final CompanionPost post;
    /** The player's switch «Олег бьёт мечом с размахом»: off, his sword blow takes the target alone. */
    boolean sweep = true;
    /** The attacker of the player that the owner-defense goal has made his target: like the guard's pick, not swapped for a foe on him. */
    LivingEntity defended;

    CompanionCombat(CompanionEntity c) { this.c = c; footwork = new CompanionFootwork(c); guardWatch = new CompanionGuardWatch(c); crit = new CompanionCrit(c); danger = new CompanionDanger(c); post = new CompanionPost(c); }

    /**
     * Swings as often as the weapon in hand lets a player (a stone sword 1.6 a second, an axe 0.8), not the mob's once a second
     * (marathon 23.10, night: a zombie and a skeleton killed him with a stone sword — the zombie struck as often as he did and
     * he fell a single swing short). The damage is the weapon's, as before.
     */
    static final class PlayerPaceAttackGoal extends MeleeAttackGoal {
        final CompanionEntity c;
        PlayerPaceAttackGoal(CompanionEntity c) { super(c, 1.15D, true); this.c = c; }
        /** A foe already in reach is met this tick, not at vanilla's next once-a-second check: every tick of delay is a blow taken. At range the bow has him, when he has one (CompanionArchery). */
        @Override public boolean canUse() {
            LivingEntity target = c.getTarget();
            // Held back from his target, he takes the foe in his reach instead: the switch in tick() (footwork.nearer) runs only while this goal does,
            // and the target goals keep the one they chose (the far zombie that struck him first, the player's attacker) while it lives: a zombie on
            // him would strike unanswered. The player's defense lets go once he has another target; the guard's pick is not swapped, the guard
            // would pick its own again at once, every other tick.
            // A shooter he keeps from (CompanionShooters.keptFrom) is such a target too.
            boolean kept = c.waterBucket.shooters.keptFrom(target);
            boolean lost = c.combat.lostSight(target);
            if (kept || lost || c.combat.holdsBack(target)) {
                LivingEntity held = target;
                target = (kept || lost || !c.combat.guardWatch.holds(target)) && c.level() instanceof ServerLevel level ? c.combat.footwork.inReach(level) : null;
                // Held by the plug alone he drops the target: kept, it counts as a fight (no sleep, no deeds, «Сражается») until the next trip.
                // One lost from sight is dropped too: kept, it would read as a fight for as long as a target goal holds it.
                if (target == null) { if (lost || c.combat.heldByPlugOnly(held)) c.setTarget(null); return false; }
                c.setTarget(target);
            }
            if (c.archery.wants(target) || target == null || !target.isAlive() || c.work.hunting.retreats() || c.work.expedition.shuns(target) || c.combat.leavesAlone(target)) return false;
            return c.isWithinMeleeAttackRange(target) || c.work.expedition.fight().engages(target) || super.canUse();
        }
        @Override public boolean canContinueToUse() {
            return !c.archery.wants(c.getTarget()) && !c.work.hunting.retreats() && super.canContinueToUse() && !c.work.expedition.shuns(c.getTarget()) && !c.combat.holdsBack(c.getTarget()) && !c.combat.lostSight(c.getTarget()) && !c.combat.leavesAlone(c.getTarget()) && !c.waterBucket.shooters.keptFrom(c.getTarget());
        }
        /** The best weapon before the first swing, not after the ten-tick check: otherwise the first blow goes with the digging pickaxe. */
        @Override public void start() { c.work.expedition.fight().fightBegan(); c.combat.footwork.begin(); super.start(); c.selectWeaponForCombat(); }
        /**
         * What is on him is struck before what is not, save the guard order's own pick: the monster nearest to the player stays the target (#129).
         * Between two swings he steps out of the foe's reach (CompanionFootwork).
         */
        @Override public void tick() {
            if (c.level() instanceof ServerLevel level) {
                LivingEntity nearer = c.combat.guardWatch.holds(c.getTarget()) || c.getTarget() == c.combat.defended ? null : c.combat.footwork.nearer(level, c.getTarget());
                if (nearer != null) c.setTarget(nearer);
                LivingEntity foe = c.getTarget();
                c.combat.footwork.follow(foe);
                if (foe != null && c.combat.footwork.keepOut(level, c.combat.swingReady())) {
                    c.getLookControl().setLookAt(foe);
                    c.work.expedition.fight().fightGoing();
                    return;
                }
            }
            // Wounded out of a trip he strikes from where he stands: vanilla's tick walks him on to the foe even in his reach.
            LivingEntity target = c.getTarget();
            if (target != null && c.combat.standsGround(target)) {
                c.getNavigation().stop();
                c.getLookControl().setLookAt(target, 30.0F, 30.0F);
                checkAndPerformAttack(target);
            } else super.tick();
            c.work.expedition.fight().fightGoing();
        }
        /** The goal is stopped every other tick only, and it swings every tick: no blow the tick he is to step out. */
        @Override protected void checkAndPerformAttack(LivingEntity target) { if (!c.work.hunting.retreats()) c.combat.strike(target); }
    }

    /**
     * Wounded, anywhere but on a mine trip, he does not walk to a monster of the blade or the fist out of his reach, the player's guard too:
     * he strikes the one that reaches him, as a player at a few hearts waits for the zombie rather than runs at it (the owner 07.12, ticket
     * 123: up his stairs from a crowd at four health, the trip over, he went straight back down to it and died). A trip has its own fight
     * rules. A shooter is still met: standing, he would be shot where he stands. Game is still hunted, the bow is not held back.
     * Healthy too, with a retreat's plug standing over his stairs and the foe under it in the mine, a shooter as well (ticket 159, {@link #standsGround}).
     */
    boolean holdsBack(LivingEntity target) {
        // The cheap reach test first: standsGround searches the mobs about him, and a foe in reach is never held back.
        return target != null && !c.isWithinMeleeAttackRange(target) && standsGround(target);
    }

    /**
     * The same wound: the foe in his reach is struck from where he stands, with no step to it. It comes to him, and down his stairs a step
     * to it is a step into the crowd (ticket 123's test: the zombies up to his third step, he went down to them one by one and died there).
     * So on a trip's retreat too, wounded or not: at the top of his stairs a step down to the one that caught up was a step to the rest of
     * the crowd behind it (10 deaths in 64 runs of the crowd on his stairs). And on a trip the foe under the edge he stands at, whole or not.
     * Past a retreat too, whole: while its plug stands over his stairs the foe below the plug, in the mine, is not walked down to, a bow among them too, and is no target of his ({@link #shutOutByPlug}: not so a foe within four blocks of the player).
     */
    boolean standsGround(LivingEntity target) {
        if (!hostile(target)) return false;
        // Under the plug a shooter is no exception: a bow among the crowd below it does not draw him down into the crowd either.
        if (!c.work.expedition.active() && shutOutByPlug(target)) return true;
        return !shooter(target) && (c.work.expedition.fight().underTheEdge(target) || c.work.expedition.retreating()
                || !c.work.expedition.active() && c.work.expedition.fight().wounded());
    }

    /** Held back from this foe by the plug alone (not wounded, not on a retreat): the target goals must not keep it as his target, nor his status read a fight (ticket 159). */
    boolean heldByPlugOnly(LivingEntity target) {
        return hostile(target) && !c.work.expedition.active() && !c.work.expedition.fight().wounded() && shutOutByPlug(target);
    }

    /** A short moment: this long without a sight of a foe, and with no way to it, it no longer holds his legs. */
    private static final int UNSEEN_TICKS = 20;
    /** The foe the melee goal was last asked about, when he last saw it and when it was asked; those given up ({@link #givenUp}). */
    private LivingEntity sought;
    private final java.util.Set<LivingEntity> gaveUp = new java.util.HashSet<>();
    private int seenAt, askedAt;
    /** The cell the way to an unseen foe is being searched to: the same one till the search answers, or a foe on the move would begin it anew each time. */
    private net.minecraft.core.BlockPos asked;

    /**
     * A monster he neither sees nor has a way to (behind rock, in a pocket beside his stairs) is no fight: the melee goal held his legs by it for
     * good, neither striking nor going on with the work (ticket 213). One round a corner that a walk leads to is still walked to, and one that comes
     * out is met as ever. Not on a hunt, where the game is walked to over hills.
     */
    boolean lostSight(LivingEntity foe) {
        if (foe == null || !hostile(foe) || c.work.isHunting()) return false;
        // Not asked for a while (a goal above held his legs): the moment without sight is counted anew.
        boolean anew = c.tickCount - askedAt > UNSEEN_TICKS / 4;
        askedAt = c.tickCount;
        if (givenUp(foe)) return true;
        if (foe != sought || anew || c.getSensing().hasLineOfSight(foe)) {
            sought = foe;
            seenAt = c.tickCount;
            asked = null;
            return false;
        }
        if (c.tickCount - seenAt < UNSEEN_TICKS) return false;
        // Standing his ground (a retreat, a wound) nothing takes him to the foe, a way to it or none.
        if (!standsGround(foe)) {
            // No answer is no proof of no way: no search can be made (in the air), there is no cell to start it from, or it is not done yet.
            if (!(c.getNavigation() instanceof CompanionNavigation nav) || !nav.canSearch()) return false;
            if (asked == null) asked = foe.blockPosition();
            var path = nav.search(java.util.Set.of(asked), 0, nav.followRange(1));
            if (path == null || path == CompanionNavigation.BUSY) return false;
            asked = null;
            if (path.canReach()) {
                // Walked to at once: the melee goal's own next search may be a second off, and a step back from the foe has stopped the last one.
                // Not to one he would not fight now (a bow on his retreat, a foe in the cave he is shutting off, a crowd he holds off from):
                // nobody would own the walk, and it takes his legs from the retreat or from the plug.
                if (!c.work.expedition.shuns(foe) && !leavesAlone(foe)) nav.moveTo(path, 1.15D);
                seenAt = c.tickCount;
                return false;
            }
            // A search that ran out of cells (lastSearchExhausted) proves nothing about a way farther round. He lets go all the same, not to be
            // held for ever: the foe is taken again the moment he sees it.
        }
        gaveUp.removeIf(one -> !one.isAlive() || one.isRemoved());
        gaveUp.add(foe);
        return true;
    }

    /** The foe he has let go of from want of sight and way, and still does not see: the one answer for all who would take it up. Seen again, it is a foe as ever. */
    boolean givenUp(LivingEntity foe) {
        if (!gaveUp.contains(foe)) return false;
        if (!c.getSensing().hasLineOfSight(foe)) return true;
        gaveUp.remove(foe);
        sought = null;
        return false;
    }

    /**
     * Not to be chosen as his target by the nearest-attackable and guard scans: below the plug and not near the player ({@link #shutOutByPlug}), and not a
     * creeper (it is met by its own rules). A hollow near the entrance, lower than a shallow plug, must not hide a mob coming at him. The player's defense and the hurt-by goal keep their picks: a foe that hits him or the
     * player is answered, in his reach with the blade, out of it with the bow, and the melee goal lets go of what he is held back from.
     */
    boolean shutOutBelow(LivingEntity foe) {
        return foe != null && !(foe instanceof net.minecraft.world.entity.monster.Creeper) && !c.work.expedition.active() && shutOutByPlug(foe);
    }

    /**
     * {@link #belowHisPlug}, and not within four blocks of the player (3D), for the choice of a target, the holding back from it and the walk to it alike:
     * a foe near the player is reachable from the surface, not down the closed stairway (a pit by the entrance, lower than the plug, with a zombie at the
     * player on its ramp: review of #452), and the crowd on the stairs is four or more blocks from where he stands by the entrance.
     */
    private boolean shutOutByPlug(LivingEntity foe) {
        if (!belowHisPlug(foe)) return false;
        var player = c.getOwnerPlayer();
        return player == null || player.distanceToSqr(foe) > NEAR_PLAYER * NEAR_PLAYER;
    }

    /**
     * The trip ended by a retreat, the plug of it still stands over his stairs and the foe is below it in the mine's own column: healthy again, he does not
     * go down to the crowd the plug shut out (ticket 159). The player's attacker and the guard target are held too: on his stairs under the plug it cannot reach
     * the player either, and a step down to it is the step into the crowd; a foe elsewhere on lower ground is none of this. Unless the player is down in the
     * mine himself, where it is the player he goes to. Not on a hunt, and only in the Overworld, where the mine is.
     */
    private boolean belowHisPlug(LivingEntity foe) {
        if (c.work.job == CompanionWork.Job.HUNT || !CompanionExpeditionRetreat.shutOut(c, foe.blockPosition())) return false;
        var player = c.getOwnerPlayer();
        return player == null || !c.work.mine.belowPlug(player.blockPosition());
    }

    /**
     * Wounded out of a trip, with a monster after him about, he does not go after his drops either: the pickup would walk him to them as
     * the blade would to the foe (ticket 123: back down his stairs past the zombies, after his cobblestone). Nor on a trip's retreat, wounded
     * or not: the drop of a zombie he struck down on his way up took him back down his stairs to the rest of the crowd.
     */
    boolean waitsForDrops() {
        if (!c.work.expedition.retreating() && (c.work.expedition.active() || !c.work.expedition.fight().wounded()) || !(c.level() instanceof ServerLevel level)) return false;
        return !level.getEntitiesOfClass(Mob.class, c.getBoundingBox().inflate(HUNTED_RANGE), mob -> hostile(mob) && mob.isAlive() && mob.getTarget() == c).isEmpty();
    }

    /** One that strikes from afar (a witch too). A skeleton, a drowned or a piglin fights hand to hand as well: it shoots only with a bow, a crossbow or a trident in hand. */
    static boolean shooter(LivingEntity mob) {
        if (!(mob instanceof RangedAttackMob)) return false;
        Item hand = mob.getMainHandItem().getItem();
        return !(mob instanceof AbstractSkeleton || mob instanceof Drowned || mob instanceof AbstractPiglin) || hand instanceof ProjectileWeaponItem || hand instanceof TridentItem;
    }

    /** One blow at the pace of his weapon, when the foe is in his reach and in sight. */
    void strike(LivingEntity target) { strike(target, c.getSensing().hasLineOfSight(target)); }

    /**
     * The same with the sight of the foe judged by the caller: from his column he sees over its edge ({@link CompanionHighGround}). The column's
     * blows are dealt where he stands, with no jump for a crit: a jump off its top or while it is raised costs the blow and may cost the column.
     */
    void strike(LivingEntity target, boolean seen) { strike(target, seen, true); }

    void strike(LivingEntity target, boolean seen, boolean mayJump) {
        // The jump for a crit goes from where the step back left him, out of reach: the goal carries him in during it and the fall meets the blade.
        // Both hands are at the bottle while he drinks.
        if (!seen || c.meals.drinking.active() || mayJump && crit.holds(target, ticksToSwing()) || !c.isWithinMeleeAttackRange(target) || !swingReady()) return;
        swung();
        footwork.struck(target);
        c.swing(InteractionHand.MAIN_HAND);
        if (!crit.strike(target)) return;
        if (target instanceof net.minecraft.world.entity.monster.Creeper) c.creeperGuard.landed();
        if (sweep) CompanionSweep.after(c, target);
    }

    /** A blow of a foe's this recent means it is on him: a skeleton beside him shoots every two seconds, the game keeps the damage source as long. */
    private static final int STRUCK_TICKS = 40;

    /**
     * Asked each tick by a goal that holds his legs to save him and outranks the melee goal (steps cut out of a pit, the walk back to his water, the run out of a fire,
     * the way out of falling water): a foe that struck him lately and stands in his reach and sight is struck, a plain blow at the pace of his weapon, the choice of foes
     * that of the hit-back and melee goals. The rescue goes on: no step to the foe, and what was in his hand is back after the blow. With «Оценивать опасность» on as well,
     * in a danger too, but not at a crowd twice his gear (CompanionDanger.tooManyToStrike). {@link #unarmedOnTask} is not asked: it keeps him from going into a fight,
     * and this blow takes him nowhere, so with no sword or axe his pickaxe strikes on a mine trip and the diamond goal too.
     */
    void strikeWhileHeld() {
        LivingEntity foe = c.getLastHurtByMob();
        if (c.inventoryViewers != 0 || foe == null || c.tickCount - c.getLastHurtByMobTimestamp() >= STRUCK_TICKS || !swingReady() || c.work.hunting.retreats()
                || foe instanceof net.minecraft.world.entity.monster.Creeper || !(foe instanceof net.minecraft.world.entity.monster.Enemy || provokes(foe))
                || !fairTarget(foe, true) || c.waterBucket.shooters.keptFrom(foe) || c.work.expedition.shuns(foe)
                || !c.isWithinMeleeAttackRange(foe) || !c.getSensing().hasLineOfSight(foe) || danger.tooManyToStrike(foe)) return;
        c.getLookControl().setLookAt(foe);
        c.equipment.blowWithWeapon(() -> {
            swung();
            c.swing(InteractionHand.MAIN_HAND);
            // The game throws the foe the way the striker faces: towards it for the blow, then back to the way of the rescue.
            float yaw = c.getYRot();
            c.setYRot((float) (net.minecraft.util.Mth.atan2(foe.getZ() - c.getZ(), foe.getX() - c.getX()) * 180 / Math.PI) - 90);
            c.doHurtTarget(foe);
            c.setYRot(yaw);
        });
    }

    /**
     * With no sword or axe a fist is no fight: a zombie has the better of it (one health a blow, half of them missing, against three). In his mine
     * or while the diamond goal is his work (going, or paused for a danger), he leaves a monster alone and walks off from one that is on him (see
     * {@link StepOffGoal}). Anywhere else nothing changes: on the other long goals, and on the diamond goal held by an order («охраняй меня», «стой»),
     * blocked or interrupted, he fights with his fists and stands up for the player. An ordered hunt is still fought.
     */
    boolean unarmedOnTask() {
        if (c.work.isHunting() || !(c.work.expedition.active() || c.level() instanceof ServerLevel level && diamondGoal(level))) return false;
        return !c.equipment.hasMeleeWeapon();
    }

    private boolean diamondGoal(ServerLevel level) {
        var goal = CompanionAgenda.goal(level.getServer(), c.ownerId);
        return goal != null && (goal.state() == CompanionAgenda.State.ACTIVE || goal.state() == CompanionAgenda.State.PAUSED_DANGER) && goal.playbook().equals("find_diamonds");
    }

    /**
     * Unarmed on a task he leaves a monster alone, save a creeper: that one is fought with the fists as anywhere, a blow and a run (CompanionCreeperGuard).
     * In a danger he holds off from, a creeper is left alone like the rest (its fuse is still the guard's).
     */
    boolean leavesAlone(LivingEntity foe) { return !(foe instanceof net.minecraft.world.entity.monster.Creeper) && unarmedOnTask() || danger.holdsOff() && !c.archery.wouldShoot(foe); }

    /**
     * Two kinds of stepping off, both a walk away from a monster until it is left behind. Unarmed on a task, with a monster on him: the faster of
     * the two, and the work goes on from there. In danger (CompanionDanger: the foes in sight outweigh him, he is not ordered into the fight): a foe
     * within seven blocks (with a bow, within the blade's reach; at a job, only one set on him or the player) sets him walking, behind the player when he is near, and when there is no step
     * left, cornered, he fights. The foes in sight are looked for within sixteen blocks every half second with a foe in sight and every second
     * without, not every tick: this goal asks every tick but only reads the last look.
     */
    static final class StepOffGoal extends Goal {
        private static final int GIVE_UP_TICKS = 40;
        final CompanionEntity c;
        private boolean cornered;
        private int retryAt;
        StepOffGoal(CompanionEntity c) { this.c = c; setFlags(EnumSet.of(Flag.MOVE)); }
        @Override public boolean canUse() {
            if (c.tickCount < retryAt || !(c.level() instanceof ServerLevel level)) return false;
            return c.combat.unarmedOnTask() ? c.combat.footwork.onHim(level) : c.combat.danger.retreats(false);
        }
        @Override public boolean canContinueToUse() {
            if (cornered || !(c.level() instanceof ServerLevel level)) return false;
            return c.combat.unarmedOnTask() ? c.combat.footwork.near(level, CompanionFootwork.SAFE) : c.combat.danger.retreats(true);
        }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void start() { cornered = false; c.combat.footwork.begin(); if (!c.combat.unarmedOnTask()) c.combat.danger.backOffBegan(); }
        @Override public void tick() {
            if (!(c.level() instanceof ServerLevel level)) return;
            boolean unarmed = c.combat.unarmedOnTask();
            if (unarmed ? c.combat.footwork.withdraw(level) : c.combat.danger.fallBack(level)) return;
            // Nowhere to step to: the work goes on for a while instead of this goal taking its turn every tick; in danger, he fights from the corner.
            cornered = true;
            retryAt = c.tickCount + GIVE_UP_TICKS;
            if (!unarmed) c.combat.danger.cornered();
        }
    }

    /** One pace for every blow he deals, the melee goal's and the creeper guard's: no second blow a tick after the first. */
    private int nextSwing;
    /** No blow of any kind while both hands are at a bottle. */
    boolean swingReady() { return ticksToSwing() == 0 && !c.meals.drinking.active(); }
    int ticksToSwing() { return Math.max(0, nextSwing - c.tickCount); }
    void swung() { nextSwing = c.tickCount + weaponCooldownTicks(); }

    int weaponCooldownTicks() { return Math.max(6, Math.min(40, (int) Math.ceil(20 / Math.max(.5, attackSpeed(c.getMainHandItem()))))); }

    static double attackSpeed(net.minecraft.world.item.ItemStack stack) {
        double speed = 4.0;
        for (var entry : stack.getAttributeModifiers().modifiers())
            if (entry.attribute().is(Attributes.ATTACK_SPEED) && entry.slot().test(EquipmentSlot.MAINHAND)
                    && entry.modifier().operation() == net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE) speed += entry.modifier().amount();
        return speed;
    }

    /** Vanilla «hit back whoever hurt me»; review 22.10, В1: it also hit back the player after a stray blow. */
    static final class HitBackGoal extends net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal {
        final CompanionEntity c;
        HitBackGoal(CompanionEntity c) { super(c); this.c = c; }
        /** A snow golem's stray snowball is no attack: whoever is no monster is hit back only while it goes for him or the player, as his own dog does (CompanionPetBonds). */
        @Override public boolean canUse() {
            return super.canUse() && c.combat.fairTarget(c.getLastHurtByMob(), true) && !c.combat.leavesAlone(c.getLastHurtByMob()) && !playersComeFirst(c.getLastHurtByMob())
                    && (c.getLastHurtByMob() instanceof net.minecraft.world.entity.monster.Enemy || c.combat.provokes(c.getLastHurtByMob()));
        }
        /** Vanilla goes on with its own pick when the target was cleared, and keeps the target flag, so no other target goal starts: let go of a foe he is held back from by the plug (ticket 159), and of somebody's. */
        @Override public boolean canContinueToUse() {
            LivingEntity foe = c.getTarget() != null ? c.getTarget() : targetMob;
            return !(foe != null && (c.combat.kept(foe) || c.combat.givenUp(foe) || c.combat.heldByPlugOnly(foe) && !c.isWithinMeleeAttackRange(foe) || playersComeFirst(foe))) && super.canContinueToUse();
        }
        /**
         * A shooter he keeps from stays his target, to be met when it comes within reach, till another strikes the player: this goal would
         * hold the target flag against the player's defence.
         */
        private boolean playersComeFirst(LivingEntity foe) {
            var player = c.getOwnerPlayer();
            return player != null && player.getLastHurtByMob() != null && player.getLastHurtByMob() != foe && player.tickCount - player.getLastHurtByMobTimestamp() < 100
                    && c.waterBucket.shooters.keptFrom(foe);
        }
    }

    /** A visible recent attacker of the owner interrupts work without waiting for an LLM. */
    static final class OwnerDefenseGoal extends Goal {
        final CompanionEntity c;
        private int handledTimestamp = Integer.MIN_VALUE;
        private LivingEntity attacker;
        private int timestamp;
        OwnerDefenseGoal(CompanionEntity c) { this.c = c; setFlags(EnumSet.of(Flag.TARGET)); }
        @Override public boolean canUse() {
            ServerPlayer player = c.getOwnerPlayer();
            if (player == null || c.inventoryViewers != 0) return false;
            timestamp = player.getLastHurtByMobTimestamp();
            attacker = player.getLastHurtByMob();
            return timestamp != handledTimestamp && player.tickCount - timestamp < 100 && !c.combat.leavesAlone(attacker) && !c.waterBucket.shooters.keptFrom(attacker)
                    && hostile(attacker) && c.combat.fairTarget(attacker, true) && c.distanceToSqr(attacker) <= 18 * 18 && c.hasLineOfSight(attacker);
        }
        @Override public void start() {
            handledTimestamp = timestamp; c.combat.defended = attacker; c.setTarget(attacker); c.selectWeaponForCombat();
            dev.aicompanion.CompanionDiagnostics.event(c.diagnosticTrace(), "owner_defense", "entity", c.getUUID(), "attacker", attacker.getUUID(), "reason", "recent_visible_attack");
        }
        @Override public boolean canContinueToUse() {
            var player = c.getOwnerPlayer();
            return player != null && attacker != null && attacker.isAlive() && c.getTarget() == attacker
                    && c.distanceToSqr(player) <= 24 * 24 && attacker.distanceToSqr(player) <= 18 * 18 && !wakesLava(attacker) && !c.combat.kept(attacker) && !c.waterBucket.shooters.keptFrom(attacker);
        }
        @Override public void stop() { if (c.getTarget() == attacker) c.setTarget(null); attacker = null; c.combat.defended = null; }
    }

    /**
     * A hoglin attacks on sight like any monster, but the game's classes make it an Animal, and a slime and a magma cube plain mobs. The smallest
     * green slime deals no damage and is left alone, the smallest magma cube burns as the big ones do.
     */
    static boolean hostile(net.minecraft.world.entity.Entity entity) {
        return entity instanceof Monster || entity instanceof Hoglin || entity instanceof MagmaCube || entity instanceof Slime slime && !slime.isTiny();
    }

    /**
     * Who may be fought (review 22.10, В1–В2): never the player, his pets or another companion; never the warden. Neutral mobs
     * — endermen, (zombified) piglins, spiders — only once they attack (provoked): hitting a zombified piglin raises the whole group.
     */
    boolean fairTarget(LivingEntity entity, boolean provoked) {
        if (entity == null || !entity.isAlive() || entity == c || entity instanceof Player || entity instanceof CompanionEntity) return false;
        if (CompanionPetBonds.belongsTo(c, entity)
                || c.ownerId != null && entity instanceof net.minecraft.world.entity.OwnableEntity pet && c.ownerId.equals(pet.getOwnerUUID())) return false;
        if (entity instanceof net.minecraft.world.entity.monster.warden.Warden) return false;
        // Nobody but a player hurts the dragon (EnderDragon.hurt): a blade of his is spent for nothing. His arrows and its crystals are CompanionEndCrystals.
        if (entity instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon) return false;
        if (wakesLava(entity) || kept(entity) || post.strayed(entity)) return false;
        return !neutral(entity) || provoked;
    }

    /**
     * Somebody's monster: a zombie villager being cured, or held in a boat or a cart for it, and one with a name tag. In its cell it is after the
     * player all the same, so a target is no attack: only a named one that has struck him or the player is answered.
     */
    boolean kept(LivingEntity entity) {
        if (entity instanceof net.minecraft.world.entity.animal.Animal && dev.aicompanion.dream.Dreams.sheltered(c.getOwnerPlayer(), entity.blockPosition())) return true;
        if (entity instanceof net.minecraft.world.entity.monster.ZombieVillager villager && (villager.isConverting() || villager.hasEffect(net.minecraft.world.effect.MobEffects.WEAKNESS)
                || villager.getVehicle() instanceof net.minecraft.world.entity.vehicle.VehicleEntity)) return true;
        if (!entity.hasCustomName() || entity == c.getLastHurtByMob()) return false;
        ServerPlayer player = c.getOwnerPlayer();
        return player == null || entity != player.getLastHurtByMob();
    }

    /** Endermen, (zombified) piglins and spiders: fought, and named as a foe (CompanionFoeSight), only once they attack. */
    static boolean neutral(net.minecraft.world.entity.Entity entity) {
        return entity instanceof net.minecraft.world.entity.NeutralMob || entity instanceof net.minecraft.world.entity.monster.piglin.AbstractPiglin
                || entity instanceof net.minecraft.world.entity.monster.Spider;
    }

    /**
     * An enderman or a zombified piglin angry at nobody and set on neither him nor the owner: no danger to put his deed off for, as he
     * would not fight it either (PEACE); nor is somebody's monster. A piglin, a brute and a spider stay a danger: they turn on the player as soon as they see him.
     */
    boolean calm(LivingEntity entity) {
        return kept(entity) || (entity instanceof net.minecraft.world.entity.monster.EnderMan || entity instanceof net.minecraft.world.entity.monster.ZombifiedPiglin)
                && ((net.minecraft.world.entity.NeutralMob) entity).getPersistentAngerTarget() == null && !provokes(entity);
    }

    /**
     * A silverfish with lava near: a hit one wakes the infested blocks round it (ten blocks across, five up and down, where it stands
     * a second later, a few blocks on) and they crumble (Silverfish.SilverfishWakeUpFriendsGoal); one beside lava lets it out — in a stronghold's portal
     * room on the floor by the pool, twice his death in game (24.11). It goes for no one who did not hit it. Asked often, so a part of
     * a chunk whose palette has no lava is not looked through, and a chunk not loaded is not loaded for it.
     */
    static boolean wakesLava(net.minecraft.world.entity.Entity entity) {
        if (!(entity instanceof net.minecraft.world.entity.monster.Silverfish)) return false;
        net.minecraft.core.BlockPos from = entity.blockPosition().offset(-14, -7, -14), to = entity.blockPosition().offset(14, 7, 14);
        java.util.function.Predicate<net.minecraft.world.level.block.state.BlockState> lava = state -> state.getFluidState().is(net.minecraft.tags.FluidTags.LAVA);
        for (int cx = from.getX() >> 4; cx <= to.getX() >> 4; cx++) for (int cz = from.getZ() >> 4; cz <= to.getZ() >> 4; cz++) {
            var chunk = entity.level().getChunkSource().getChunkNow(cx, cz);
            if (chunk == null) continue;
            for (int sy = from.getY() >> 4; sy <= to.getY() >> 4; sy++) {
                int index = chunk.getSectionIndexFromSectionY(sy);
                if (index < 0 || index >= chunk.getSectionsCount()) continue;
                var section = chunk.getSection(index);
                if (section.hasOnlyAir() || !section.maybeHas(lava)) continue;
                for (net.minecraft.core.BlockPos pos : net.minecraft.core.BlockPos.betweenClosed(Math.max(from.getX(), cx << 4), Math.max(from.getY(), sy << 4), Math.max(from.getZ(), cz << 4),
                        Math.min(to.getX(), (cx << 4) + 15), Math.min(to.getY(), (sy << 4) + 15), Math.min(to.getZ(), (cz << 4) + 15)))
                    if (section.getFluidState(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15).is(net.minecraft.tags.FluidTags.LAVA)) return true;
            }
        }
        return false;
    }

    /**
     * The neutral ones an order «убей монстров» takes as if they had attacked (Oleg 02.12, task 20): endermen and spiders, by day too.
     * Not piglins: one hit raises the whole group.
     */
    static boolean ordered(LivingEntity entity) {
        return entity instanceof net.minecraft.world.entity.monster.EnderMan || entity instanceof net.minecraft.world.entity.monster.Spider;
    }

    /** The neutral mob is going for the player or for Oleg himself. */
    boolean provokes(LivingEntity entity) {
        if (!(entity instanceof net.minecraft.world.entity.Mob mob) || mob.getTarget() == null) return false;
        return mob.getTarget() == c || c.ownerId != null && c.ownerId.equals(mob.getTarget().getUUID());
    }

    /**
     * Without a guard order, like a friend (the player 22.10: «когда рядом со мной монстр, он его не бьёт, только если он уже на меня
     * напал»): a monster at the player's side, or one going for the player or for Oleg, is met first. Only while Oleg is near the
     * player; never his own hunt. A creeper only when he fights it, striking and running from its fuse
     * (CompanionCreeperGuard), and only one going for the player or for him: one that just stands by the player is left alone, as
     * a hit wakes it to a blast beside him — wolves leave them alone too. In an expedition any hostile mob near him is met.
     */
    boolean comesForOwner(net.minecraft.world.entity.LivingEntity target) {
        if (!(c.level() instanceof ServerLevel serverLevel) || c.ownerId == null || c.inventoryViewers != 0 || c.work.isHunting()
                || !hostile(target) || !(target instanceof Mob monster) || monster instanceof net.minecraft.world.entity.monster.Creeper && !c.creeperGuard.fights() || leavesAlone(monster)) return false;
        if (!fairTarget(monster, provokes(monster))) return false;
        if (c.work.expedition.fight().engages(monster)) return true;
        // Deep in his own mine, the player far above: a monster that has chosen him is met before its first blow, not after it;
        // waiting for the hit gives a zombie the lead in an even trade.
        if (monster.getTarget() == c && c.work.expedition.underground() && monster.distanceToSqr(c) <= MINE_RANGE * MINE_RANGE) return true;
        ServerPlayer owner = serverLevel.getServer().getPlayerList().getPlayer(c.ownerId);
        if (owner == null || owner.level() != c.level() || owner.isSpectator() || c.distanceToSqr(owner) > GUARD_RANGE * GUARD_RANGE) return false;
        boolean hunts = monster.getTarget() == owner || monster.getTarget() == c;
        if (monster instanceof net.minecraft.world.entity.monster.Creeper) return hunts && monster.distanceToSqr(owner) <= GUARD_RANGE * GUARD_RANGE;
        return monster.distanceToSqr(owner) <= 6 * 6 || monster.distanceToSqr(c) <= 4 * 4
                || hunts && monster.distanceToSqr(owner) <= GUARD_RANGE * GUARD_RANGE;
    }
    /**
     * Not a creeper, or one he is fit to fight (CompanionCreeperGuard.willing: health above 12, not after a run of retreats). One he would
     * not fight is no target of a guard order, a hunt or his sword: the guard leads him off it, and a target would lead him back (CREEP).
     */
    boolean fightsCreeper(net.minecraft.world.entity.LivingEntity target) {
        return !(target instanceof net.minecraft.world.entity.monster.Creeper) || c.creeperGuard.willing();
    }

    /** A flier near the player, while Oleg is near him too: no Monster, so comesForOwner does not see it. */
    boolean fliesAtOwner(net.minecraft.world.entity.LivingEntity target) {
        if (!(c.level() instanceof ServerLevel serverLevel) || c.ownerId == null || c.work.isHunting()
                || !(target instanceof net.minecraft.world.entity.monster.Enemy) || !fairTarget(target, true)) return false;
        ServerPlayer owner = serverLevel.getServer().getPlayerList().getPlayer(c.ownerId);
        return owner != null && owner.level() == c.level() && !owner.isSpectator() && c.distanceToSqr(owner) <= GUARD_RANGE * GUARD_RANGE
                && target.distanceToSqr(owner) <= FLIER_RANGE * FLIER_RANGE;
    }

    /** How far from the player Oleg still steps in for him, and how far a fight may take him; how close a monster hunting him in his mine is met. */
    private static final int NEAR_PLAYER = 4;
    private static final int GUARD_RANGE = 16, MINE_RANGE = 8, FLIER_RANGE = 32, HUNTED_RANGE = 16;

    boolean isThreateningOwner(net.minecraft.world.entity.LivingEntity target) {
        if (!(c.level() instanceof ServerLevel serverLevel) || c.ownerId == null || !hostile(target) || !(target instanceof Mob monster)) return false;
        if (c.work.isHunting()) return c.work.isHuntTarget(target.getUUID()) && fightsCreeper(monster);
        if (!fairTarget(monster, provokes(monster)) || !fightsCreeper(monster)) return false;
        ServerPlayer owner = serverLevel.getServer().getPlayerList().getPlayer(c.ownerId);
        return owner != null && owner.level() == c.level()
                && (monster.getTarget() == owner || monster.getTarget() == c || monster.distanceToSqr(owner) <= 100.0D || monster.distanceToSqr(c) < 36);
    }
}
