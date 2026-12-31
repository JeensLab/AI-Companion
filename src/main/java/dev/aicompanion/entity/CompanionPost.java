package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;

/**
 * «Охраняй дачу», «отгони мобов от дачи»: his post is a named place, not the player. He walks to it and round it, the guard watch
 * ({@link CompanionGuardWatch}) picks monsters by the post, and no foe farther than {@link #LEASH} from it is walked to. He stands
 * there as on «стой» (neither following nor protecting), so the caution of a free companion (CompanionDanger) is his own here.
 * A sweep ends after a quiet round and brings him back to the player; a guard stays until another order. «Стоп» and «хватит» keep
 * the post for «продолжай», after «хватит» behind a long goal.
 */
public final class CompanionPost {
    public static final String GUARD = "post:", SWEEP = "sweep:";
    /** How his synced activity begins at a post: the client's bare «хватит» and «за мной» go by it. */
    public static final String ON_POST = "на посту у метки";
    /** How far from the post a monster is watched, and how far one may get before he lets it go. */
    static final int WATCH = 16, LEASH = 20;
    private static final int ROUND = 4, NEAR = 6, PAUSE = 40, SWEEP_TICKS = 20 * 150, REPORT_NEAR = 16;
    /** Words that are no order to leave the post. */
    private static final Set<String> STAYS = Set.of("stop", "goal_resume", "goal_status", "goal_cancel", "goal_defer",
            "verify_item", "equip_item", "unequip_item");

    private record Post(String dimension, BlockPos pos, String name, boolean sweep) { }

    private final CompanionEntity c;
    private Post post, kept;
    private Vec3 stood;
    /** The kept post was ended by «хватит», not held by «стоп». */
    private boolean over;
    private boolean arrived;
    private long since;
    /** The end of a sweep, told when the player is beside him again. */
    private String report = "";
    /** Monsters he has had as a target at this post: the dead among them are what a sweep reports. */
    private final Set<LivingEntity> met = new HashSet<>();
    private int quiet;

    CompanionPost(CompanionEntity c) { this.c = c; }

    public static boolean is(String item) { return item != null && (item.startsWith(GUARD) || item.startsWith(SWEEP)); }

    /** The step's type as the long goal hears it: a sweep is work it comes back from by itself, a guard holds it. */
    public static String type(String action, String item) {
        if (!"protect".equals(action) || !is(item)) return action;
        return item.startsWith(SWEEP) ? "hunt_mobs" : "wait";
    }

    boolean active() { return post != null && post.dimension.equals(c.level().dimension().location().toString()); }

    /** The middle of what he watches, or null when he has no post here. */
    Vec3 center() { return active() ? Vec3.atBottomCenterOf(post.pos) : null; }

    boolean arrived() { return active() && arrived; }

    /** A foe too far from the post to be walked to; one already in his reach is still struck. */
    boolean strayed(LivingEntity foe) {
        return active() && arrived && foe != null && foe.distanceToSqr(center()) > LEASH * LEASH && !c.isWithinMeleeAttackRange(foe);
    }

    /** What he answers to «что ты делаешь», or null without a post. */
    String doing() {
        if (!active()) return null;
        String where = "метку «" + post.name + "»";
        if (post.sweep) return (arrived ? "Гоняю мобов у метки «" + post.name + "»." : "Иду гонять мобов от метки «" + post.name + "».");
        return arrived ? "Сторожу " + where + "." : "Иду сторожить " + where + ".";
    }

    CompanionActionResult take(String item) {
        boolean sweep = item.startsWith(SWEEP);
        var target = c.placeTarget(item.substring((sweep ? SWEEP : GUARD).length()));
        if (!target.refusal().isEmpty()) return CompanionActionResult.failed(target.refusal());
        if (target.across() != null) return CompanionActionResult.failed("Метка «" + target.name() + "» в другом измерении ("
                + CompanionWorldNames.worldName(target.across()) + "), пешком отсюда туда не дойти.");
        stand(new Post(c.level().dimension().location().toString(), target.pos(), target.name(), sweep));
        String line = sweep ? "Иду гонять мобов от метки «" + post.name + "», потом вернусь." : "Иду сторожить метку «" + post.name + "».";
        if (c.level() instanceof ServerLevel level && !CompanionErrand.holdsChunks(c, level)) {
            String frozen = "Только «Работа вдали от игрока» выключена: уйдёшь далеко — я там замру.";
            c.autonomySay(frozen);
            line += " " + frozen;
        }
        return CompanionActionResult.ok(line);
    }

    private void stand(Post next) {
        c.setFollowing(false); // ends the work and the guard, and the post before this one
        post = next;
        kept = null;
        // Work of its own: «продолжай» after it is no walk broken off before (game 29.12: «хватит», «продолжай», and he led on to an old biome).
        c.work.course.memory.forget();
        report = "";
        arrived = false;
        since = c.level().getGameTime();
        quiet = 0;
        met.clear();
    }

    /** Another order of the player: the post is over, and he follows until that order says otherwise. */
    void order(String action) {
        if (STAYS.contains(action)) return;
        kept = action.equals("stop_protect") && post != null && !post.sweep ? post : null;
        over = kept != null;
        report = "";
        if (post != null) c.setFollowing(true);
    }

    /** The player went on to something named: the stopped post is not come back to. */
    void forget() { kept = null; }

    /** For a test of a long walk. */
    void age(long ticks) { since -= ticks; }

    /** «Стоп»: kept for «продолжай». */
    void halt() {
        if (post != null) { kept = post; over = false; }
        post = null;
        report = "";
    }

    /** Something else moved him on (a follow, a stay, a guard of the player). */
    void leave() { post = null; stood = c.position(); }

    /**
     * Where he was told to wait, for what moves him about there by itself ({@link CompanionOffEdge}): so far from it and no farther, however often.
     * Taken off by more than that (work done elsewhere, a blow), he waits where he is now.
     */
    Vec3 stood(double strayed) {
        if (stood == null || stood.subtract(c.position()).horizontalDistance() > strayed) stood = c.position();
        return stood;
    }

    /** The last order to follow, to stay or to guard, the same object until the next one: what moves him about by itself lets go at a new one. */
    Object order() { return stood; }

    /** «Продолжай» after «стоп» ({@code ended} false) or after «хватит», or null when no post was left that way. */
    CompanionActionResult resume(boolean ended) {
        if (!c.markersEnabled()) kept = null;
        if (kept == null || over != ended) return null;
        Post back = kept;
        if (!back.dimension.equals(c.level().dimension().location().toString()))
            return CompanionActionResult.failed("Пост у метки «" + back.name + "» в другом измерении, отсюда не вернусь.");
        stand(back);
        return CompanionActionResult.ok("Возвращаюсь к метке «" + back.name + "».");
    }

    void died() {
        var server = c.level().getServer();
        var owner = post == null || server == null || c.getOwnerId() == null ? null : server.getPlayerList().getPlayer(c.getOwnerId());
        if (owner != null) owner.sendSystemMessage(Component.literal("Пост у метки «" + post.name + "» брошен: я погиб."));
        post = kept = null;
    }

    void tick() {
        if (strayed(c.getTarget())) c.setTarget(null);
        if (active() && c.getTarget() != null) { met.add(c.getTarget()); quiet = 0; }
        if (c.tickCount % 20 != 0) return;
        if (!c.markersEnabled()) {
            kept = null;
            if (post != null) c.setFollowing(true);
        }
        if (arrived() && post.sweep && c.level().getGameTime() - since > SWEEP_TICKS) finishSweep();
        var owner = c.getOwnerPlayer();
        if (!report.isEmpty() && owner != null && c.distanceToSqr(owner) <= REPORT_NEAR * REPORT_NEAR) {
            c.autonomySay(report);
            report = "";
        }
    }

    private void finishSweep() {
        long killed = met.stream().filter(LivingEntity::isDeadOrDying).count();
        boolean left = met.stream().anyMatch(foe -> foe.isAlive() && foe.distanceToSqr(center()) <= WATCH * WATCH);
        String at = "У метки «" + post.name + "»";
        String line = !arrived ? "До метки «" + post.name + "» не добрался, мобов там не гонял."
                : left ? at + " не всех достал: кто-то там ещё остался."
                : killed > 0 ? at + " убил врагов: " + killed + "." : "Был у метки «" + post.name + "», никого не бил.";
        c.setFollowing(true);
        report = line;
    }

    void save(CompoundTag tag) {
        if (post != null) tag.put("Post", write(post));
        if (kept != null) { tag.put("PostKept", write(kept)); tag.putBoolean("PostOver", over); }
        if (!report.isEmpty()) tag.putString("PostReport", report);
        tag.putBoolean("PostArrived", arrived);
    }

    void load(CompoundTag tag) {
        post = tag.contains("Post") ? read(tag.getCompound("Post")) : null;
        kept = tag.contains("PostKept") ? read(tag.getCompound("PostKept")) : null;
        over = tag.getBoolean("PostOver");
        report = tag.getString("PostReport");
        arrived = tag.getBoolean("PostArrived");
        since = c.level().getGameTime();
    }

    private static CompoundTag write(Post post) {
        CompoundTag tag = new CompoundTag();
        tag.putString("Dimension", post.dimension);
        tag.putLong("Pos", post.pos.asLong());
        tag.putString("Name", post.name);
        tag.putBoolean("Sweep", post.sweep);
        return tag;
    }

    private static Post read(CompoundTag tag) {
        return new Post(tag.getString("Dimension"), BlockPos.of(tag.getLong("Pos")), tag.getString("Name"), tag.getBoolean("Sweep"));
    }

    Goal walk() { return new Walk(); }

    /** The way to the post and the slow round about it, whenever no foe or urgent goal has his legs. */
    private final class Walk extends Goal {
        private int point, waitTill;
        private boolean travelling, walking;

        Walk() { setFlags(EnumSet.of(Flag.MOVE)); }

        @Override public boolean canUse() {
            return active() && !c.hasActiveWorkOrder() && c.inventoryViewers == 0 && !c.isPassenger() && c.getTarget() == null;
        }

        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void start() { walking = false; waitTill = 0; }

        @Override public void tick() {
            // A running goal is ticked once more after the post is gone (an order, the end of a sweep).
            if (!active() || c.tickCount < waitTill) return;
            double far = c.distanceToSqr(center());
            // The round stays within NEAR: farther off he is on his way there, or on his way back after a fight.
            if (travelling || far > NEAR * NEAR) {
                var step = c.travel().toward(post.pos, 3);
                travelling = step == CompanionTravel.Step.WALKING;
                if (travelling) return;
                if (step == CompanionTravel.Step.FAILED) {
                    c.travel().reset();
                    if (post.sweep) { finishSweep(); return; }
                    if (!arrived) c.autonomySay("Не могу пройти к метке «" + post.name + "», попробую ещё.");
                    waitTill = c.tickCount + 20 * 15;
                    return;
                }
                c.travel().arrived();
                c.getNavigation().stop();
            }
            if (!arrived) {
                arrived = true;
                since = c.level().getGameTime();
                if (!post.sweep) c.autonomySay("Я у метки «" + post.name + "», сторожу.");
            }
            if (!c.getNavigation().isDone()) return;
            if (walking) { walking = false; waitTill = c.tickCount + PAUSE; return; }
            // A sweep is over after a whole round with nobody to fight.
            if (post.sweep && quiet >= ROUND) { finishSweep(); return; }
            Boolean stepped = step(point);
            if (stepped == null) return; // the search goes on at the next tick
            walking = stepped;
            point++;
            quiet++;
            if (!walking) waitTill = c.tickCount + PAUSE;
        }

        /** To the next of four spots about the post, only by a whole short way over dry harmless ground. */
        private Boolean step(int index) {
            if (!(c.level() instanceof ServerLevel level) || !(c.getNavigation() instanceof CompanionNavigation nav)) return false;
            double angle = Math.PI / 2 * (index % ROUND);
            BlockPos side = post.pos.offset((int) Math.round(Math.cos(angle) * ROUND), 0, (int) Math.round(Math.sin(angle) * ROUND));
            for (int dy : new int[] {0, 1, -1, 2, -2}) {
                BlockPos feet = side.above(dy);
                if (!level.getBlockState(feet).getCollisionShape(level, feet).isEmpty() || !level.getFluidState(feet).isEmpty()
                        || level.getBlockState(feet.below()).getCollisionShape(level, feet.below()).isEmpty()
                        || !CompanionFootwork.harmless(level, feet)) continue;
                var path = nav.search(Set.of(feet), 0);
                if (path == CompanionNavigation.BUSY) return null;
                return path != null && path.canReach() && path.getNodeCount() <= ROUND * 4 && nav.moveTo(path, 0.6D);
            }
            return false;
        }

        @Override public void stop() {
            if (travelling) { c.travel().reset(); travelling = false; }
            walking = false;
            c.getNavigation().stop();
        }
    }
}
