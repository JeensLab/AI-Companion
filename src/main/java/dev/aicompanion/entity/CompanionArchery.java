package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.monster.breeze.Breeze;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * The bow in a fight, as a player has it: a bow and arrows from his bag, a full draw, a real arrow that is gone from the bag and lies
 * where it fell, wear on the bow. An enemy at range gets arrows, one that comes close the sword. A fight reflex like the melee, no step
 * of a plan, and never a shot with someone who is no enemy on the line. Things he carries for the player stay untouched. A slow foe of
 * hand to hand he backs away from with the bow ({@link CompanionBowDistance}).
 */
final class CompanionArchery {
    /** A full draw of a player's bow. */
    private static final int DRAW_TICKS = 20, BETWEEN_SHOTS = 6;
    /** Inside this the sword comes out; back to the bow only from farther off, so the two do not change hands at one distance. */
    static final double BLADE_RANGE = 3.5, BOW_RANGE = 6;
    /** What hangs higher over his feet than this the blade does not reach: the bow stays out for it right below it too. */
    private static final double OVERHEAD = 3;
    /** Past this he does not shoot; past the second he walks closer while drawing. */
    private static final double FARTHEST = 32;
    static final double WALK_UP_FROM = 20;
    /** A full draw's arrow, as BowItem shoots it; the game's gravity on arrows. */
    private static final float ARROW_SPEED = 3F, SPREAD = 1F;
    /** A stationary crystal gives him time to sight the bow. On a long lob the ordinary spread can carry the arrow three blocks wide. */
    private static final float CRYSTAL_SPREAD = .3F;
    private static final double ARROW_GRAVITY = .05;
    /** Blocks of water over a foe's eyes an arrow still gets through to it. */
    private static final int ARROW_WATER_REACH = 4;
    /** How far past the target a missed arrow is still looked after, in blocks: whoever is dear and stands there must not get it. */
    private static final double PAST = 8;
    /** Someone stays on the line for this long: he goes in with the blade for the next ticks instead of standing there with a drawn bow. */
    private static final int HOLD_FIRE_TICKS = 30, BLADE_AFTER_HOLD_TICKS = 60;
    /** The blade's turn came to nothing (a blaze in the air, a skeleton on a wall): he steps out from behind the one on the line, this far at most, looked for after so many held ticks. */
    private static final int ASIDE = 4, ASIDE_AFTER = 5, ASIDE_TICKS = 40;

    final CompanionEntity c;
    final CompanionBowDistance distance;
    private boolean aiming;
    private int pause, held, bladeUntil, asideUntil;
    /** Arrows in a row that took no health of one foe: from one spot he sent fifty at one blaze (game 31.12), and with the blade had its rod in half a minute. */
    private static final int VAIN = 6, VAIN_TICKS = 200;
    /** Whether the sword may go for a foe on foot (lava, the way) is looked at once in so many ticks. */
    private static final int WAY_EVERY = 20;
    /** Lava this near him or the foe: a blow knocks into it. A hoglin met with the blade beside it had him in it 16 fights of 64, with the bow 3. */
    private static final int LAVA_NEAR = 4;
    private final Map<LivingEntity, Way> ways = new WeakHashMap<>();
    private record Way(int asked, boolean open) { }
    private LivingEntity shotAt;
    private float shotHealth;
    private int vain, vainUntil;
    /** The cell he steps aside to, and the foe he last put the bow down for with someone on the line. */
    private BlockPos aside;
    private LivingEntity blocked;

    CompanionArchery(CompanionEntity c) { this.c = c; distance = new CompanionBowDistance(c); }

    private boolean ownBow(ItemStack stack) { return stack.getItem() instanceof BowItem && !c.carriedForPlayer(stack); }

    /** A bow in the hand or the bag, and an arrow in the bag, none of them the player's. */
    boolean armed() {
        if (c.inventoryViewers != 0) return false;
        boolean bow = ownBow(c.getMainHandItem());
        boolean arrows = false;
        for (ItemStack stack : c.companionInventory) {
            bow |= ownBow(stack);
            arrows |= arrow(stack);
        }
        return bow && arrows;
    }

    private boolean arrow(ItemStack stack) { return stack.is(ItemTags.ARROWS) && stack.getItem() instanceof ArrowItem && !c.carriedForPlayer(stack); }

    /** This target is for the bow now. Only enemies: the hunt's animals are taken by hand, their drops counted where they fall. */
    boolean wants(LivingEntity target) {
        boolean was = aiming;
        aiming = aiming(target);
        // Only for a foe come close: a blink of the line of sight, or one gone out of range, is no change to the blade.
        if (was && !aiming && target != null && target.isAlive() && c.distanceTo(target) < BLADE_RANGE) distance.gaveUp();
        return aiming;
    }

    /** The bow would take this target now; asking does not take it. */
    boolean takes(LivingEntity target) { return aiming(target); }

    private boolean aiming(LivingEntity target) {
        if (target == null || c.meals.drinking.active() || !target.isAlive() || !(target instanceof Enemy) || c.tickCount < bladeUntil || target == shotAt && c.tickCount < vainUntil || c.work.drops.byBlade(target) || !armed() || CompanionCombat.wakesLava(target)) return false;
        // An enderman teleports away from every arrow and takes none of it (EnderMan.hurt): the sword, however far off it is.
        if (target instanceof net.minecraft.world.entity.monster.EnderMan) return false;
        double range = c.distanceTo(target);
        if (range > FARTHEST || !c.getSensing().hasLineOfSight(target) || spares(target)) return false;
        // In water an arrow loses two fifths of its speed a tick and is spent after four blocks or so: a foe deeper than that is left
        // alone (he does not dive with a bow either, CompanionSwimming.WadingFloatGoal); one under him within it is shot at any distance.
        if (target.isInWater() && CompanionSwimming.waterOverhead(target) > ARROW_WATER_REACH) return false;
        if (target.isInWater() && c.isInWater() && target.getY() < c.getY() - .5) return true;
        return target instanceof FlyingMob || range >= (aiming || beyondTheBlade(target) ? BLADE_RANGE : BOW_RANGE) || distance.holdsBow(target, range, aiming);
    }

    /**
     * Arrows are kept for the End: while the goal of the dragon is unfinished (put off, it is not) and they are no more than it wants
     * (CompanionMilestones.ARROWS_ENOUGH), a foe on foot that the sword can meet gets the sword. Not when he is down to half his
     * health, and not in the End, where they are for.
     */
    boolean spares(LivingEntity foe) { return keeping() && !needsBow(foe); }

    /** A bow and arrows that he would use on this foe. */
    boolean armedAgainst(LivingEntity foe) { return armed() && !spares(foe); }

    private boolean keeping() {
        if (c.level().dimension() == Level.END || c.getServer() == null || c.getHealth() <= c.getMaxHealth() / 2) return false;
        var goal = CompanionAgendaData.get(c.getServer()).active(c.getOwnerId());
        // The one goal that ends with the dragon (Kind.DRAGON), by its name: the playbook is built anew on every look.
        if (goal == null || !goal.state().outstanding() || !goal.playbook().equals("defeat_ender_dragon")) return false;
        int arrows = 0;
        for (ItemStack stack : c.companionInventory) if (arrow(stack)) arrows += stack.getCount();
        return arrows <= CompanionMilestones.ARROWS_ENOUGH && c.equipment.hasMeleeWeapon();
    }

    /** What flies, blows up or shoots, what the sword does not get to, and a fight beside lava. */
    private boolean needsBow(LivingEntity foe) {
        return foe instanceof FlyingMob || foe instanceof Blaze || foe instanceof Creeper || foe instanceof AbstractSkeleton || foe instanceof Witch
                || foe instanceof Vex || foe instanceof Guardian || foe instanceof Shulker || foe instanceof Breeze || foe instanceof WitherBoss
                || foe.getMainHandItem().getItem() instanceof ProjectileWeaponItem || foe.getMainHandItem().getItem() instanceof TridentItem
                || beyondTheBlade(foe) || !swordMayGo(foe);
    }

    private boolean lavaBy(BlockPos at) {
        for (BlockPos near : BlockPos.betweenClosed(at.offset(-LAVA_NEAR, -2, -LAVA_NEAR), at.offset(LAVA_NEAR, 1, LAVA_NEAR)))
            if (c.level().getFluidState(near).is(FluidTags.LAVA)) return true;
        return false;
    }

    /** No lava by either of them, and a way to it. No answer about the way yet (in the air, a search not done) leaves the last one. */
    private boolean swordMayGo(LivingEntity foe) {
        Way last = ways.get(foe);
        if (last != null && c.tickCount - last.asked < WAY_EVERY) return last.open;
        if (lavaBy(c.blockPosition()) || lavaBy(foe.blockPosition())) return seen(foe, false);
        if (c.isWithinMeleeAttackRange(foe)) return seen(foe, true);
        boolean open = last == null || last.open;
        if (!(c.getNavigation() instanceof CompanionNavigation nav) || !nav.canSearch()) return open;
        Path way = nav.search(Set.of(foe.blockPosition()), 1, nav.followRange(1));
        return way == null || way == CompanionNavigation.BUSY ? open : seen(foe, way.canReach());
    }

    private boolean seen(LivingEntity foe, boolean open) {
        ways.put(foe, new Way(c.tickCount, open));
        return open;
    }

    /** The blade does not get to it: it hangs over his head, or is a shooter there is no way to, at which the melee goal does not go (game 30.12: a blaze four blocks off shot at him while he stood with the sword). */
    private boolean beyondTheBlade(LivingEntity target) { return target.getY() - c.getY() > OVERHEAD || c.waterBucket.shooters.beyondReach(target); }

    /** Whether the bow would take this foe, without touching the hand-over between bow and blade (CompanionCover asks of another foe). */
    boolean wouldShoot(LivingEntity target) { return aiming(target); }

    /** While the bow is out the shield stays down: both are held with the same use of the hands. */
    boolean aiming() { return aiming; }

    void lowerBow() {
        distance.rest();
        if (c.isUsingItem() && c.getUsedItemHand() == InteractionHand.MAIN_HAND && c.getMainHandItem().getItem() instanceof BowItem) c.stopUsingItem();
        held = 0;
    }

    private void tick(LivingEntity target) {
        c.getLookControl().setLookAt(target, 30F, 30F);
        c.lookAt(target, 30F, 30F);
        if (c.distanceTo(target) > WALK_UP_FROM) { if (c.getNavigation().isDone()) c.getNavigation().moveTo(target, 1D); }
        else if (!steppingAside()) c.getNavigation().stop();
        // The walk is over within a block of the cell: the line past a friend beside him wants its very middle.
        else if (c.getNavigation().isDone()) c.getMoveControl().setWantedPosition(aside.getX() + .5, aside.getY(), aside.getZ() + .5, 1);
        distance.step(target);
        ItemStack bow = c.getMainHandItem();
        if (!(bow.getItem() instanceof BowItem)) { c.selectWeaponForCombat(); return; }
        // Someone dear is behind it before the bow is drawn: in with the blade at once, not after a draw and a wait. What flies the blade does not reach.
        if (!c.isUsingItem() && !(target instanceof FlyingMob) && friendBehind(c.getEyePosition(), aim(target))) {
            if (!steppingAside() && !(blocked == target && stepAside(target))) blade(target);
            return;
        }
        if (!drawn() || CompanionCombat.wakesLava(target)) return;
        Vec3 aim = aim(target);
        if (!friendBehind(c.getEyePosition(), aim) && loose(target, aim, List.of(c.getEyePosition(), aim))) { held = 0; count(target); }
        else if (!steppingAside() && ++held >= ASIDE_AFTER && !(held == ASIDE_AFTER && blocked == target && stepAside(target)) && held >= HOLD_FIRE_TICKS) blade(target);
    }

    /** An arrow is off at it: the sixth in a row to no effect, and it is the blade's for ten seconds. What only flies the blade does not get to. */
    private void count(LivingEntity target) {
        if (target != shotAt || target.getHealth() < shotHealth) vain = 0;
        shotAt = target; shotHealth = target.getHealth();
        if (++vain <= VAIN || target instanceof FlyingMob) return;
        vain = 0; vainUntil = c.tickCount + VAIN_TICKS;
    }

    private void blade(LivingEntity target) {
        bladeUntil = c.tickCount + BLADE_AFTER_HOLD_TICKS;
        held = 0;
        blocked = target;
    }

    private boolean steppingAside() { return c.tickCount < asideUntil && Math.hypot(c.getX() - aside.getX() - .5, c.getZ() - aside.getZ() - .5) > .3; }

    /**
     * Game 30.12, a blaze spawner with the player in front of him: the bow for a second and a half, the blade for three, and so on for two
     * minutes with no arrow. A few steps to the nearest cell the foe is seen from with nobody on the line or behind the foe.
     */
    private boolean stepAside(LivingEntity target) {
        if (!(c.level() instanceof ServerLevel level) || !c.onGround()) return false;
        BlockPos from = c.blockPosition();
        Vec3 aim = aim(target);
        Set<BlockPos> clear = new HashSet<>();
        for (BlockPos at : BlockPos.betweenClosed(from.offset(-ASIDE, -1, -ASIDE), from.offset(ASIDE, 1, ASIDE))) {
            Vec3 eye = Vec3.atBottomCenterOf(at).add(0, c.getEyeHeight(), 0);
            if (at.equals(from) || eye.distanceTo(aim) < BLADE_RANGE || !CompanionMiningNavigation.standsAtCellBottom(c, at) || CompanionLavaExit.beside(level, at)
                    || level.clip(new ClipContext(eye, target.getEyePosition(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, c)).getType() != HitResult.Type.MISS
                    || friendBehind(eye, aim) || someoneOnTheLine(level, List.of(eye, aim), target)) continue;
            clear.add(at.immutable());
        }
        Path way = clear.isEmpty() ? null : c.work.route.toCells(clear);
        if (way == null) return false;
        c.work.route.walk(way);
        aside = way.getTarget();
        asideUntil = c.tickCount + ASIDE_TICKS;
        held = 0;
        return true;
    }

    /**
     * A shot at something still that is no living foe, a crystal on a pillar: the same full draw, real arrow and wear as in a fight,
     * sent along the worked-out flight. Drawn early, it is held until the tick {@code notBefore}. True when the arrow left.
     */
    boolean shootStill(Entity target, CompanionArrowFlight.Flight flight, int notBefore) {
        Vec3 aim = flight.aim();
        c.getLookControl().setLookAt(aim.x, aim.y, aim.z, 30F, 30F);
        if (!(c.getMainHandItem().getItem() instanceof BowItem)) { c.equipForSupport("minecraft:bow"); return false; }
        return drawn() && c.tickCount >= notBefore && loose(target, aim, flight.path());
    }

    /** A shot at what flies past: drawn and held until {@code flight} (worked out anew each tick, null for none) leads an arrow to it. True when the arrow left. */
    boolean shootMoving(Entity target, CompanionArrowFlight.Flight flight) {
        if (flight != null) return shootStill(target, flight, 0);
        c.getLookControl().setLookAt(target, 30F, 30F);
        if (!(c.getMainHandItem().getItem() instanceof BowItem)) c.equipForSupport("minecraft:bow");
        else drawn();
        return false;
    }

    /** The bow drawn full in the main hand: the arrow may leave now. */
    private boolean drawn() {
        if (c.meals.drinking.active()) return false;
        if (!c.isUsingItem()) {
            if (--pause <= 0) c.startUsingItem(InteractionHand.MAIN_HAND);
            return false;
        }
        if (c.getUsedItemHand() != InteractionHand.MAIN_HAND) { c.stopUsingItem(); return false; }
        return c.getTicksUsingItem() >= DRAW_TICKS && c.level() instanceof ServerLevel;
    }

    /** Sends the arrow toward {@code aim}, unless someone who is no enemy is near its way ({@code line}); false when it is held. */
    private boolean loose(Entity target, Vec3 aim, List<Vec3> line) {
        ServerLevel level = (ServerLevel) c.level();
        if (someoneOnTheLine(level, line, target)) return false;
        shoot(level, c.getMainHandItem(), aim, target instanceof EndCrystal ? CRYSTAL_SPREAD : SPREAD);
        c.stopUsingItem();
        pause = BETWEEN_SHOTS;
        return true;
    }

    /** Where the arrow is sent: the body of the target where it will be, as high over it as the arrow sinks on the way. */
    private Vec3 aim(LivingEntity target) {
        Vec3 at = target.getBoundingBox().getCenter();
        double flight = c.getEyePosition().distanceTo(at) / ARROW_SPEED;
        Vec3 moves = target.getDeltaMovement();
        return at.add(moves.x * flight, target.onGround() ? 0 : moves.y * flight, moves.z * flight).add(0, ARROW_GRAVITY / 2 * flight * flight, 0);
    }

    /** Anyone alive who is no enemy, near the way of the arrow, piece by piece of it: the player, his pets, a cow. */
    private boolean someoneOnTheLine(ServerLevel level, List<Vec3> line, Entity target) {
        for (int i = 1; i < line.size(); i++) {
            Vec3 from = line.get(i - 1), to = line.get(i);
            if (!level.getEntitiesOfClass(LivingEntity.class, new AABB(from, to).inflate(1), other -> other != c && other != target
                    && !(other instanceof Enemy) && !other.isSpectator() && inTheWay(other, from, to)).isEmpty()) return true;
        }
        return false;
    }

    /**
     * Someone dear stands behind the target, where the arrow goes on after a miss or when the target has just died. A cow or a villager there
     * does not count: near a farm the bow would never be used.
     */
    private boolean friendBehind(Vec3 eye, Vec3 aim) {
        Vec3 way = aim.subtract(eye).normalize().scale(ARROW_SPEED);
        double there = eye.distanceTo(aim) / ARROW_SPEED, past = there + PAST / ARROW_SPEED;
        Vec3 from = eye.add(way.scale(there)).subtract(0, ARROW_GRAVITY / 2 * there * there, 0), to = eye.add(way.scale(past)).subtract(0, ARROW_GRAVITY / 2 * past * past, 0);
        Vec3 end = c.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, c)).getLocation();
        return !c.level().getEntitiesOfClass(LivingEntity.class, new AABB(from, end).inflate(1), other -> other != c && !other.isSpectator()
                && (friend(other) || other instanceof IronGolem) && inTheWay(other, from, end)).isEmpty();
    }

    /** Near the way of the arrow. One right before him has its beginning inside the room left round a body, where a box finds no crossing: then it counts when it is ahead. */
    private static boolean inTheWay(LivingEntity one, Vec3 from, Vec3 to) {
        AABB room = one.getBoundingBox().inflate(.6);
        return room.contains(from) ? room.getCenter().subtract(from).dot(to.subtract(from)) > 0 : room.clip(from, to).isPresent();
    }

    /** A player, another companion, a pet of his player. */
    boolean friend(LivingEntity one) {
        return one instanceof Player || one instanceof CompanionEntity || CompanionPetBonds.belongsTo(c, one)
                || one instanceof OwnableEntity pet && c.ownerId != null && c.ownerId.equals(pet.getOwnerUUID());
    }

    private void shoot(ServerLevel level, ItemStack bow, Vec3 aim, float spread) {
        ItemStack ammo = ItemStack.EMPTY;
        for (ItemStack stack : c.companionInventory) if (arrow(stack)) { ammo = stack; break; }
        if (ammo.isEmpty()) return;
        AbstractArrow arrow = ((ArrowItem) ammo.getItem()).createArrow(level, ammo.copyWithCount(1), c, bow);
        int spent = EnchantmentHelper.processAmmoUse(level, bow, ammo, 1);
        // Lies where it fell for whoever picks it up, like a player's; an arrow of an Infinity bow left no gap in the bag to fill.
        arrow.pickup = spent > 0 ? AbstractArrow.Pickup.ALLOWED : AbstractArrow.Pickup.CREATIVE_ONLY;
        arrow.setCritArrow(true);
        arrow.shoot(aim.x - arrow.getX(), aim.y - arrow.getY(), aim.z - arrow.getZ(), ARROW_SPEED, spread);
        level.addFreshEntity(arrow);
        level.playSound(null, c.getX(), c.getY(), c.getZ(), SoundEvents.ARROW_SHOOT, c.getSoundSource(), 1F, 1F / (c.getRandom().nextFloat() * .4F + 1.2F) + .5F);
        bow.hurtAndBreak(1, c, EquipmentSlot.MAINHAND);
        // Shot in the middle of «собери стрелы»: what left the bag is not taken off what he picked up.
        if (c.work.pickUp != null && c.work.pickUp.is(ammo)) c.work.pickUpBefore -= spent;
        ammo.shrink(spent);
        c.refreshInventorySummary();
    }

    /** The game looks only four blocks up and down for a target: a ghast or a phantom hangs higher. */
    static final class FlierTargetGoal extends NearestAttackableTargetGoal<FlyingMob> {
        FlierTargetGoal(CompanionEntity c) { super(c, FlyingMob.class, 10, true, false, target -> c.archery.armed() && c.combat.fliesAtOwner(target)); }
        @Override protected AABB getTargetSearchArea(double range) { return mob.getBoundingBox().inflate(range); }
    }

    /** Beside the melee goal: only one of the two has a target at a time, and they hand it over by distance. */
    static final class BowAttackGoal extends Goal {
        final CompanionEntity c;
        BowAttackGoal(CompanionEntity c) { this.c = c; setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }
        @Override public boolean canUse() { return c.archery.wants(c.getTarget()) && !c.work.hunting.retreats() && !c.combat.danger.retreats(false); }
        @Override public boolean canContinueToUse() { return canUse(); }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void start() { c.selectWeaponForCombat(); }
        @Override public void tick() { if (c.getTarget() != null) c.archery.tick(c.getTarget()); }
        @Override public void stop() { c.archery.lowerBow(); c.getNavigation().stop(); }
    }
}
