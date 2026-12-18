package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.EnderDragonPart;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * His sword or axe at the dragon sitting on the portal, once no crystal stands to heal it and under the switch of his arrows. He goes round
 * behind it, to its tail, and hits its tail, body and wings (never its head or neck, which bite for 10 a block round them). Its wings only
 * throw whoever is near them while it sits, a push of 4 over the distance every tick, so he stands behind the tail's end, out of their throw. The game lets nobody but a player hurt it (EnderDragon.hurt): his blow is the damage his weapon does by itself
 * (Mob.doHurtTarget), under a damage type of the mod that is in the tag always_hurts_ender_dragons; what the dragon makes of it stays the
 * game's, a quarter and one off anything but the head. The ring round the portal that keeps him off it is lifted behind it
 * ({@link CompanionDragonRam#letIn}); he is out of it again at once when its third breath begins or it takes off (it takes off low, forward, up to
 * fifty blocks), when he is hurt too much, or when the weapon is gone. The last blow is whoever's.
 */
final class CompanionDragonBlade {
    private static final ResourceKey<DamageType> BLADE = ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(AICompanionMod.MOD_ID, "companion_blade"));
    /** He does not go in at this health or less, and does again once above the second: a few hearts is a bite and a wing from the end. */
    static final float MIN_HEALTH = 10, RESUME_HEALTH = 14;
    /** The breath of its sitting at which he is out of it: it flies off after the fourth, and a third is time to be gone. */
    static final int LEAVES_AT_FLAME = 3;
    /** The reach of a player's blow. */
    static final double REACH = 3;
    /** A stand is picked so that a blow reaches from it with this to spare: the dragon turns a little. */
    private static final double SPARE = .4;
    /**
     * Where he stands: this far behind its middle and this far to the side of the line back from it, which puts him by its tail (the tail's end is
     * 8.5 blocks behind its middle), and no nearer the head than this (degrees off the way it looks; the ring lifts at 115).
     */
    private static final double[] BACK = {8.4, 9.2, 10.0, 7.6}, SIDE = {0, 1.5, -1.5, 3, -3};
    private static final double BEHIND = 130;
    /** Its wings throw whoever is within 4 blocks of them (EnderDragon.knockBack, a push of 4 over the distance every tick it is not just hurt): where he would have to stand against it he does not go. */
    private static final double PUSH = 4, PUSH_SPARE = .4;
    /** The stand is looked over, and the weapon and the health, this often (ticks): none of it changes faster. */
    private static final int LOOK_EVERY = 10, GEAR_EVERY = 20;
    /** How near the stand he walks to. */
    private static final double NEAR = 1.2;

    static final String GOING_IN = "Сел — бью сзади!";

    private final CompanionEntity c;
    private EnderDragon dragon;
    private boolean engaged, healthy = true, armed, flaming, told;
    private int flames, lookedAt = -LOOK_EVERY, gearAt = -GEAR_EVERY, blows;
    private BlockPos stand;

    CompanionDragonBlade(CompanionEntity c) { this.c = c; }

    /** A new fight: told about again from the start. */
    void newFight() { told = false; }

    /** The blows he has dealt in this fight, for a test and the journal. */
    int blows() { return blows; }

    /** He is to go at the dragon sitting there, or is at it (asked by the crystals' reflex, which comes first). */
    boolean wanted(ServerLevel level) {
        dragon = c.endCrystals.dragon.enabled() ? c.dragonBreath.ram.sitting() : null;
        countFlames();
        String why = dragon == null ? "not sitting" : flames >= LEAVES_AT_FLAME ? "flames" : !gear() ? "no weapon or hurt" : c.endCrystals.dragon.leftBehind(level) ? "player far" : !aim() ? "no stand" : null;
        if (engaged == (why == null)) return engaged;
        engaged = why == null;
        dev.aicompanion.CompanionDiagnostics.event(c.diagnosticTrace(), engaged ? "dragon_blade_in" : "dragon_blade_out", "why", engaged ? "" : why, "flames", flames, "blows", blows,
                "health", c.getHealth());
        if (!engaged) stand = null;
        return engaged;
    }

    /** The breaths of this sitting, counted as they begin; a new sitting starts from none. */
    private void countFlames() {
        boolean now = dragon != null && dragon.getPhaseManager().getCurrentPhase().getPhase() == EnderDragonPhase.SITTING_FLAMING;
        if (dragon == null) flames = 0;
        else if (now && !flaming) flames++;
        flaming = now;
    }

    /** A sword or an axe in the hand or the bag and health enough, looked at every second or so. */
    private boolean gear() {
        if (c.tickCount - gearAt >= GEAR_EVERY) {
            gearAt = c.tickCount;
            armed = c.equipment.hasMeleeWeapon();
            healthy = c.getHealth() > (healthy ? MIN_HEALTH : RESUME_HEALTH);
        }
        return armed && healthy;
    }

    /** Whether there is somewhere to strike from: here, or a stand behind it (looked for every few ticks, kept while it serves). */
    private boolean aim() {
        if (nearest(c.getEyePosition(), 0) != null && safe(c.getX(), c.getZ())) return true;
        if (c.tickCount - lookedAt >= LOOK_EVERY) {
            lookedAt = c.tickCount;
            if (stand == null || !safe(stand.getX() + .5, stand.getZ() + .5) || thrown(stand) || !reaches(eyeAt(stand))) stand = pickStand();
        }
        return stand != null;
    }

    private boolean safe(double x, double z) { return c.dragonBreath.ram.offFront(x, z) >= BEHIND - 10; }

    private static Vec3 eyeAt(BlockPos cell) { return new Vec3(cell.getX() + .5, cell.getY() + 1.62, cell.getZ() + .5); }

    /** The parts a blow may land on: its body, tail and wings. */
    private static boolean fair(EnderDragonPart part) { return !part.name.equals("head") && !part.name.equals("neck"); }

    /** Whether a blow from a stand, the eye at {@code eye}, reaches a part, with a little to spare. */
    private boolean reaches(Vec3 eye) { return nearest(eye, SPARE) != null; }

    private EnderDragonPart nearest(Vec3 eye, double spare) {
        EnderDragonPart best = null;
        double reach = REACH - spare, least = reach * reach;
        for (EnderDragonPart part : dragon.getSubEntities()) {
            double away = fair(part) ? part.getBoundingBox().distanceToSqr(eye) : Double.MAX_VALUE;
            if (away <= least) { best = part; least = away; }
        }
        return best;
    }

    /** The nearest to him of the cells behind it from which a blow reaches and its wings do not throw him. */
    private BlockPos pickStand() {
        double bx = -c.dragonBreath.ram.frontX(), bz = -c.dragonBreath.ram.frontZ(), height = dragon.getBlockY();
        BlockPos best = null;
        double least = Double.MAX_VALUE;
        for (double back : BACK) for (double side : SIDE) {
            BlockPos cell = c.dragonBreath.standAt(dragon.getX() + bx * back - bz * side, (int) height, dragon.getZ() + bz * back + bx * side);
            if (cell == null || !safe(cell.getX() + .5, cell.getZ() + .5) || thrown(cell) || !reaches(eyeAt(cell))) continue;
            double d = cell.distToCenterSqr(c.position());
            if (d < least) { best = cell; least = d; }
        }
        return best;
    }

    /** Whether the wings would throw him standing in this cell. */
    private boolean thrown(BlockPos cell) {
        AABB him = new AABB(cell.getX() + .5 - .3, cell.getY(), cell.getZ() + .5 - .3, cell.getX() + .5 + .3, cell.getY() + 1.8, cell.getZ() + .5 + .3).inflate(PUSH_SPARE);
        for (EnderDragonPart part : dragon.getSubEntities()) if (part.name.equals("wing") && part.getBoundingBox().inflate(PUSH, 2, PUSH).move(0, -2, 0).intersects(him)) return true;
        return false;
    }

    void tick() {
        c.dragonBreath.ram.letIn();
        if (!told) { told = true; c.endCrystals.say(GOING_IN); }
        if (!CompanionEquipment.isMelee(c.getMainHandItem())) c.equipment.takeMelee();
        EnderDragonPart part = nearest(c.getEyePosition(), 0);
        if (part != null && safe(c.getX(), c.getZ())) {
            c.travel().reset();
            c.getNavigation().stop();
            c.getLookControl().setLookAt(part.getBoundingBox().getCenter());
            strike(part);
            return;
        }
        if (stand != null && c.work.route.legs(stand, NEAR) == CompanionTravel.Step.FAILED) { stand = null; lookedAt = c.tickCount - LOOK_EVERY / 2; }
    }

    /** One blow at the pace of his weapon (CompanionCombat.swingReady). */
    private void strike(EnderDragonPart part) {
        if (!c.combat.swingReady() || !(c.level() instanceof ServerLevel level)) return;
        c.combat.swung();
        c.swing(InteractionHand.MAIN_HAND);
        ItemStack weapon = c.getMainHandItem();
        DamageSource source = new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(BLADE), c);
        float damage = EnchantmentHelper.modifyDamage(level, weapon, part, source, (float) c.getAttributeValue(Attributes.ATTACK_DAMAGE));
        if (!part.hurt(source, damage)) return;
        blows++;
        c.setLastHurtMob(dragon);
        level.playSound(null, part.getX(), part.getY(), part.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, c.getSoundSource(), 1F, 1F);
        EnchantmentHelper.doPostAttackEffects(level, dragon, source);
        if (!weapon.isEmpty() && weapon.getItem().hurtEnemy(weapon, dragon, c)) weapon.getItem().postHurtEnemy(weapon, dragon, c);
    }

    void stop() { stand = null; }
}
