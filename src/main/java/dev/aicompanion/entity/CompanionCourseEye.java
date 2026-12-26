package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.EyeOfEnder;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.gameevent.GameEvent;

/** His eye of ender of «веди к крепости» (CompanionCourse): thrown as a player throws one, watched, and picked up where it fell. */
final class CompanionCourseEye {
    /** His fallen eye is gone for at most this long before he walks on without it (round a rock, behind a fence). */
    private static final int PICK_TICKS = 20 * 15;
    /** His fallen eye is taken where it came to lie within this many blocks of his feet up or down, and has this long to land. */
    private static final int AT_HAND = 4, LAND_TICKS = 20 * 5;

    private final CompanionCourse course;
    /**
     * His eye in the air (kept past «стоп»: it is still his), whether it goes into the ground, and of the last one down: when,
     * whether it broke, and whether he is picking it up.
     */
    EyeOfEnder flying;
    private ItemEntity lying;
    private boolean sinks, claimed;
    boolean broke, picking;
    private long fell;

    CompanionCourseEye(CompanionCourse course) { this.course = course; }

    /** An eye of his thrown as a player throws one (EnderEyeItem.use): it flies a dozen blocks toward the stronghold, or down into it. */
    boolean throwAt(ServerLevel level, BlockPos goal, boolean over) {
        var w = course.w;
        var owner = w.owner;
        if (!owner.getMainHandItem().is(Items.ENDER_EYE) && !owner.equipForWork("minecraft:ender_eye").success()) return false;
        ItemStack held = owner.getMainHandItem();
        if (!held.is(Items.ENDER_EYE)) return false;
        EyeOfEnder eye = new EyeOfEnder(level, owner.getX(), owner.getY(.5), owner.getZ());
        eye.setItem(held);
        eye.signalTo(goal);
        level.gameEvent(GameEvent.PROJECTILE_SHOOT, eye.position(), GameEvent.Context.of(owner));
        level.addFreshEntity(eye);
        level.playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.ENDER_EYE_LAUNCH, SoundSource.NEUTRAL, 1F, Mth.lerp(level.random.nextFloat(), .33F, .5F));
        held.shrink(1);
        owner.setChanged();
        owner.swing(InteractionHand.MAIN_HAND);
        owner.refreshInventorySummary();
        w.route.stop(); owner.travel().reset();
        flying = eye; sinks = over;
        return true;
    }

    /**
     * Every tick (CompanionEntity), also while a fight or the pickup has his legs and after «стоп»: the eye in the air is his until it breaks or
     * falls, and the fallen one is found the tick it falls (a tick of the walk that came late found none where it had hung and
     * called it broken). He swims for it too, with the same height limit as on land: not off a tree, not from a pit (game
     * 24.11: he went down a cave after one, thirty blocks, and the walk was over). The one thrown over the place goes into the
     * ground and is left there. One he still cannot get to is given up (that one only: what else he has to pick up is his as
     * before), so the pickup does not turn him back for it again and again. Told to stand («стой», «жди») he does not go for it;
     * at another work begun after «стоп» he does.
     */
    void watch() {
        var w = course.w;
        if (!(w.owner.level() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        if (flying != null && !flying.isAlive()) {
            // The one born this tick where his hung: not a player's own eye that lies by.
            lying = sinks ? null : level.getEntitiesOfClass(ItemEntity.class, flying.getBoundingBox().inflate(2), item -> item.getItem().is(Items.ENDER_EYE) && item.getAge() <= 2).stream().findFirst().orElse(null);
            flying = null; broke = lying == null; picking = !broke; claimed = false; fell = now;
        }
        if (lying == null) return;
        boolean after = course.seeking() || w.isActive() || w.owner.isFollowing();
        if (!claimed) {
            boolean landed = lying.onGround() || lying.isInWater();
            // The route starts at the surface. A route to the riverbed can lead all the way round the bank while the eye floats up.
            boolean rising = lying.isInWater() && level.getFluidState(lying.blockPosition().above()).is(net.minecraft.tags.FluidTags.WATER);
            if (lying.isAlive() && (!landed || rising) && now - fell <= LAND_TICKS) return;
            claimed = lying.isAlive() && landed && Math.abs(lying.getY() - w.owner.getY()) <= AT_HAND && after;
            if (claimed) w.owner.claimDrops(java.util.List.of(lying));
            else if (lying.isAlive() && landed && after) eyeLeft(lying);
        } else if (lying.isAlive() && now - fell > PICK_TICKS) { w.owner.loot.shun(lying.getUUID(), now + 20 * 300); claimed = false; eyeLeft(lying); }
        // In his bag, left where it lies, or given up.
        if (!claimed || !lying.isAlive()) { lying = null; picking = false; }
    }

    /** His eye fell where he does not go for it (up a tree, down a pit) or did not get to: said once, the player may take it. */
    private void eyeLeft(ItemEntity eye) {
        var owner = course.w.owner;
        int up = eye.blockPosition().getY() - owner.blockPosition().getY();
        String where = up > 1 ? "наверху, блоков на " + up + " выше меня" : up < -1 ? "внизу, блоков на " + -up + " ниже меня" : "вон там";
        owner.autonomySay("Моё око упало " + where + ": мне не достать. Подбери, пригодится.", false);
    }
}
