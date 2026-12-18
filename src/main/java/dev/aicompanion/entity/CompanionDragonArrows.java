package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.AbstractDragonSittingPhase;
import net.minecraft.world.entity.boss.enderdragon.phases.DragonPhaseInstance;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;

/**
 * His arrows at the flying dragon, once no crystal stands to heal it. The game lets nobody but a player hurt it (EnderDragon.hurt), except by a
 * damage type of the tag always_hurts_ender_dragons: his arrow does the damage it always does, under a type of the mod that is in it. Aimed
 * ahead of the dragon along the turn it flies. Sitting on the portal it shrugs arrows off, anybody's, so none is sent then: his blade has it
 * there ({@link CompanionDragonBlade}), under the same switch.
 */
public final class CompanionDragonArrows {
    private static final ResourceKey<DamageType> ARROW = ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(AICompanionMod.MOD_ID, "companion_arrow"));
    /** He stands with the bow while the dragon is within the first, and shoots within the second: farther off it turns away before the arrow is there. */
    private static final double READY_RANGE = 64, SHOT_RANGE = 45;
    /** Following or guarding, he lets the player go this far off before he goes after them, and shoots again once this near. Level: a player up a pillar is not gone. */
    private static final double LEFT_BEHIND = 20, CAUGHT_UP = 10;
    /** So many arrows in a row past it, and he keeps the rest for this long. */
    private static final int MISSES = 12, REST = 20 * 30;
    /** Its body is a box five wide and three high on its feet (EnderDragon.body). The head is one block: not to be hit on purpose from this far. */
    private static final double BODY_MIDDLE = 1.5;

    private final CompanionEntity c;
    private boolean on = true, shooting, behind, toldStart, toldEmpty, toldRest;
    private EnderDragon dragon;
    private Vec3 moved;
    private int movedAt, misses, restUntil;

    CompanionDragonArrows(CompanionEntity c) { this.c = c; }

    /** The player's switch «Бить Дракона Края» (not saved). Off, the dragon is the player's alone, as by the game's rule. */
    public static void setOn(CompanionEntity companion, boolean on) { companion.endCrystals.dragon.on = on; }

    boolean shooting() { return shooting; }

    /** A new fight: told about again from the start. */
    void newFight() { toldStart = toldEmpty = toldRest = false; misses = restUntil = 0; dragon = null; }

    /** The fight is on and his own (asked by the crystals' reflex, which comes first): the dragon is in the air near enough, and he has arrows for it. */
    boolean wanted(ServerLevel level) {
        if (!on || c.tickCount < restUntil || leftBehind(level)) return false;
        dragon = null;
        for (EnderDragon one : c.endCrystals.dragons)
            if (flies(one) && c.distanceToSqr(one) <= READY_RANGE * READY_RANGE && (dragon == null || c.distanceToSqr(one) < c.distanceToSqr(dragon))) dragon = one;
        if (dragon == null) return false;
        if (c.archery.armed()) return true;
        if (toldStart && !toldEmpty) { toldEmpty = true; c.endCrystals.say("Стрелять по дракону больше нечем."); }
        return false;
    }

    /** Whether the switch is on: for his blade at the sitting dragon too (CompanionDragonBlade). */
    boolean enabled() { return on; }

    /** Following or guarding, the player has gone far off: he comes after them rather than fight the dragon (the same lead for the bow and the blade). */
    boolean leftBehind(ServerLevel level) {
        if (!c.following && !c.protecting) return false;
        ServerPlayer player = c.getOwnerPlayer();
        double away = player == null || player.level() != level ? 0 : player.position().subtract(c.position()).horizontalDistance();
        return behind = away > (behind ? CAUGHT_UP : LEFT_BEHIND);
    }

    /** Not by isSitting: hovering counts as that too, and is hurt by arrows. */
    private static boolean flies(EnderDragon dragon) {
        DragonPhaseInstance phase = dragon.getPhaseManager().getCurrentPhase();
        return dragon.isAlive() && !(phase instanceof AbstractDragonSittingPhase) && phase.getPhase() != EnderDragonPhase.DYING;
    }

    void tick() {
        shooting = true;
        c.travel().reset();
        c.getNavigation().stop();
        Vec3 moves = dragon.position().subtract(dragon.xo, dragon.yo, dragon.zo);
        // Its turn a tick, by the way it flies and not by its yaw, which runs ahead of it; unknown on the first tick of looking.
        double turn = moved == null || c.tickCount - movedAt != 1 ? 0 : Mth.wrapDegrees(Math.toDegrees(Math.atan2(moves.z, moves.x) - Math.atan2(moved.z, moved.x)));
        moved = moves;
        movedAt = c.tickCount;
        CompanionArrowFlight.Flight flight = c.distanceToSqr(dragon) > SHOT_RANGE * SHOT_RANGE ? null
                : CompanionArrowFlight.ahead(c.level(), new Vec3(c.getX(), c.getEyeY() - .1, c.getZ()), dragon.position().add(0, BODY_MIDDLE, 0), moves, turn);
        if (!c.archery.shootMoving(dragon, flight)) return;
        if (!toldStart) { toldStart = true; c.endCrystals.say("Стреляю по дракону."); }
        if (++misses < MISSES) return;
        misses = 0;
        restUntil = c.tickCount + REST;
        if (!toldRest) { toldRest = true; c.endCrystals.say("Мажу по дракону, поберегу стрелы."); }
    }

    void stop() { shooting = false; moved = null; }

    /**
     * An arrow of his in the dragon: the hurt the arrow would do by itself (AbstractArrow.onHitEntity), under the mod's damage type. What the
     * dragon makes of it stays the game's: a quarter off the head, nothing sitting.
     */
    public static void onImpact(ProjectileImpactEvent event) {
        if (!(event.getProjectile() instanceof AbstractArrow arrow) || !(arrow.level() instanceof ServerLevel level) || !(arrow.getOwner() instanceof CompanionEntity companion)
                || !(event.getRayTraceResult() instanceof EntityHitResult hit) || !(hit.getEntity() instanceof PartEntity<?> part) || !(part.getParent() instanceof EnderDragon dragon)
                || !companion.endCrystals.dragon.on || !flies(dragon)) return;
        DamageSource source = new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(ARROW), arrow, companion);
        double base = arrow.getBaseDamage();
        if (arrow.getWeaponItem() != null) base = EnchantmentHelper.modifyDamage(level, arrow.getWeaponItem(), part, source, (float) base);
        int damage = Mth.ceil(Math.max(0, arrow.getDeltaMovement().length() * base));
        if (arrow.isCritArrow()) damage += level.random.nextInt(damage / 2 + 2);
        if (!part.hurt(source, damage)) return;
        companion.endCrystals.dragon.misses = 0;
        arrow.playSound(SoundEvents.ARROW_HIT, 1F, 1.2F / (level.random.nextFloat() * .2F + .9F));
        arrow.discard();
        event.setCanceled(true);
    }
}
