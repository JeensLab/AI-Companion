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
    /** Farther up or down only where he can walk to it, so far up or down and so long a way; sunk deep it floats up this long. */
    private static final int BY_A_WAY = 16, WAY = 48, RISE_TICKS = 20 * 20;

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
    /** Where the eye was thrown from whose flight this walk goes by, with none thrown anew; null when it goes by its own. */
    BlockPos from;

    CompanionCourseEye(CompanionCourse course) { this.course = course; }

    /** How many eyes have shown the way to this place already: none, one (its flight is walked), two (the place is known). */
    int recall(ServerLevel level, BlockPos place) {
        from = null;
        if (course.memory.knows(level, place)) return 2;
        from = course.memory.flewFrom(level, place);
        if (from == null) return 0;
        // With no eye he still leads as far as that flight tells, and says so at once: the player may have been about to make some.
        if (course.w.items.countCarried(Items.ENDER_EYE) == 0) course.w.owner.autonomySay("Очей Края у меня нет: веду по прошлому броску, оно летело на "
                + flewTo(level, place) + ". Дальше понадобится ещё одно.", false);
        return 1;
    }

    /** «Восток»: where his one eye flew, from where he threw it; the line he walks now may lead to another side of that. */
    String flewTo(ServerLevel level, BlockPos place) {
        BlockPos start = course.memory.flewFrom(level, place);
        if (start == null) return course.side();
        double dx = place.getX() - start.getX(), dz = place.getZ() - start.getZ(), far = Math.max(1, Math.hypot(dx, dz));
        return CompanionCourse.byVector((int) Math.round(dx / far), (int) Math.round(dz / far)).name();
    }

    /** What the line is laid to: with one remembered flight, the point on it where the second eye is due, or here when he is far from its start. */
    BlockPos toward(BlockPos goal, int thrown) {
        if (thrown != 1 || from == null) return goal;
        BlockPos here = course.w.owner.blockPosition();
        double dx = goal.getX() - from.getX(), dz = goal.getZ() - from.getZ(), far = Math.max(1, Math.hypot(dx, dz));
        // No farther than the place itself, as the first walk goes (ticket 308). With no eye to throw there he walks the whole
        // way: stopping sooner would tell the place by one eye.
        double out = course.w.items.countCarried(Items.ENDER_EYE) > 0 ? Math.min(CompanionCourse.secondThrow, far) : CompanionCourse.secondThrow;
        if (Math.hypot(here.getX() - from.getX(), here.getZ() - from.getZ()) >= out)
            return here.offset((int) Math.round(dx / far * 2), 0, (int) Math.round(dz / far * 2));
        return from.offset((int) Math.round(dx / far * out), 0, (int) Math.round(dz / far * out));
    }

    /** Why the walk ends at one throw with no eye left. */
    String noMore() {
        return from != null ? "Где крепость, по одному броску не понять: нужно ещё око Края." : broke ? "Око разбилось, больше нет." : "Око подобрать не смог, больше нет.";
    }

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
            lying = sinks ? null : level.getEntitiesOfClass(ItemEntity.class, flying.getBoundingBox().inflate(2),
                    item -> item.isAlive() && item.getAge() <= 2 && item.getOwner() == null && item.getTarget() == null
                            && ItemStack.isSameItemSameComponents(item.getItem(), flying.getItem()))
                    .stream().min(java.util.Comparator.comparingDouble(flying::distanceToSqr)).orElse(null);
            flying = null; broke = lying == null; picking = !broke; claimed = false; fell = now;
        }
        if (lying == null) return;
        boolean after = course.seeking() || w.isActive() || w.owner.isFollowing();
        if (!claimed) {
            boolean landed = lying.onGround() || lying.isInWater();
            // The route starts at the surface. A route to the riverbed can lead all the way round the bank while the eye floats up.
            boolean rising = lying.isInWater() && level.getFluidState(lying.blockPosition().above()).is(net.minecraft.tags.FluidTags.WATER);
            if (lying.isAlive() && (!landed || rising) && now - fell <= (rising ? RISE_TICKS : LAND_TICKS)) return;
            double off = Math.abs(lying.getY() - w.owner.getY());
            claimed = lying.isAlive() && landed && off <= AT_HAND && after;
            if (!claimed && lying.isAlive() && landed && after && off <= BY_A_WAY) {
                Boolean way = way(level);
                // This tick's search went elsewhere: asked again.
                if (way == null && now - fell <= RISE_TICKS) return;
                claimed = Boolean.TRUE.equals(way);
            }
            // The time to get to it counts from when he sets out: rising out of deep water took most of it (game 26.12).
            if (claimed) { w.owner.claimDrops(java.util.List.of(lying)); fell = now; }
            else if (lying.isAlive() && landed && after) eyeLeft(lying);
        } else if (lying.isAlive() && now - fell > PICK_TICKS) { w.owner.loot.shun(lying.getUUID(), now + 20 * 300); claimed = false; eyeLeft(lying); }
        // In his bag, left where it lies, or given up.
        if (!claimed || !lying.isAlive()) { lying = null; picking = false; }
    }

    /** Whether he walks to where it lies, with no drop on the way that would leave him down a pit; null when not searched yet. */
    private Boolean way(ServerLevel level) {
        var owner = course.w.owner;
        if (!owner.onGround() && !owner.isInWater()) return null;
        java.util.Set<BlockPos> feet = new java.util.HashSet<>();
        for (BlockPos spot : BlockPos.betweenClosed(lying.blockPosition().offset(-1, -1, -1), lying.blockPosition().offset(1, 0, 1)))
            if (CompanionMiningNavigation.pickupStand(owner, spot)) feet.add(spot.immutable());
        if (feet.isEmpty()) return false;
        var reach = course.w.route.cells(feet, 0);
        if (reach.busy()) return null;
        return reach.found() && reach.length() <= WAY && !CompanionMiningNavigation.drops(owner, reach.path());
    }

    /** His eye fell where he does not go for it (up a tree, down a pit) or did not get to: said once, the player may take it. */
    private void eyeLeft(ItemEntity eye) {
        var owner = course.w.owner;
        int up = eye.blockPosition().getY() - owner.blockPosition().getY();
        String where = up > 1 ? "наверху, блоков на " + up + " выше меня" : up < -1 ? "внизу, блоков на " + -up + " ниже меня" : "вон там";
        owner.autonomySay("Моё око упало " + where + ": мне не достать. Подбери, пригодится.", false);
    }

    /** «В 21 блоке», «в 1578 блоках». */
    static String within(int blocks) { return blocks + (blocks % 10 == 1 && blocks % 100 != 11 ? " блоке" : " блоках"); }

    /** «Около 21 блока», «около 62 блоков». */
    static String about(int blocks) { return "около " + blocks + (blocks % 10 == 1 && blocks % 100 != 11 ? " блока" : " блоков"); }
}
