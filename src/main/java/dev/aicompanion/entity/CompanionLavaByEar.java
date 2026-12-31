package dev.aicompanion.entity;

import dev.aicompanion.CompanionDiagnostics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Lava found under the ground by its sound (ticket 401), as a player finds it: a cell of lava with air over it pops and hums now and then,
 * and through the rock that is heard {@link #EARSHOT} blocks off. He hears it no sooner than the game would play it to a player standing there,
 * and learns the side and the rough place, not the cells: a {@link #ROUGH} blocks square, with no height. Lava shut in the rock makes no sound.
 * For a goal's obsidian he then digs there on the level ({@link CompanionStairsDown}), a lake's roof being {@link #FEET}, until he sees the lava;
 * the obsidian work goes on from there. The way down to be near enough is {@link CompanionLavaTrip}'s.
 */
public final class CompanionLavaByEar {
    /** Caves are filled with lava up to -55 (as the game makes the Overworld): with his feet here the floor he digs along is over the lake, not level with it. */
    public static final int FEET = -53;
    static final int EARSHOT = 16;
    /**
     * The client looks at 667 random cells within 16 blocks and 667 within 32 every tick (ClientLevel.animateTick), and one of them that is lava
     * under air makes a sound with a chance of 1/100 and 1/200 (LavaFluid.animateTick): ten cells of each with a chance of one are heard as often.
     */
    private static final int LOOKS = 10;
    private static final int ROUGH = 4, KEPT = 32;
    /** Heard no more than this far above or below {@link #FEET}: from the stairs higher up the lava of a cave there is not one he could come to. */
    private static final int ABOVE = 2, BELOW = 6;
    /** As far as he digs to a place, how near a place that came to nothing others are taken for the same, and the most time for one way: so much and so much a block (ticks). */
    private static final int FAR = 48, SAME = 8, DIG_TICKS = 20 * 30, BLOCK_TICKS = 20 * 5;
    /** How far off the lava seen through the opening is his to go to, and how far when the way there failed once. */
    private static final int SIGHT = 8, CLOSE = 4;
    /** The goal looks for its next step within a second or two (ticks). */
    private static final int STAY = 20 * 5;

    private final CompanionWork w;
    private final RandomSource random = RandomSource.create();
    /** «Искать лаву на слух»; the height of his feet, for GameTests: their world lies wholly below it. */
    private boolean on = true;
    public int feet = FEET;
    /** Where lava was heard and what came to nothing: the middles of squares, y 0. The second is not saved: a reload tries anew. */
    private final Set<BlockPos> heard = new LinkedHashSet<>(), spent = new HashSet<>();
    private CompanionStairsDown way;
    private BlockPos place, foot;
    private int broken;
    private long until, stays;
    /** The way to {@link #place} has opened onto lava in sight, so often. */
    private int opened;
    private boolean lookAgain;
    /** The trip under way has come to the height he listens at. */
    private boolean reached;
    private java.util.UUID told;

    CompanionLavaByEar(CompanionWork w) { this.w = w; }

    public static CompanionLavaByEar of(CompanionEntity c) { return c.work.obsidian.seen.ear; }

    public void setOn(boolean on) { this.on = on; if (!on) stop(); }

    boolean on() { return on; }

    /** Places heard and not found to be of no use, for GameTests too. */
    public int heard() { return heard.size(); }

    /** Every tick while he mines or makes obsidian down there: a few random cells, the ones the game would sound for a player in his place. */
    void listen(ServerLevel level) {
        stay(level);
        if (!on || w.job != CompanionWork.Job.EXPEDITION && w.job != CompanionWork.Job.OBSIDIAN || level.dimension() != Level.OVERWORLD) return;
        BlockPos at = w.owner.blockPosition();
        if (at.getY() > feet + ABOVE || at.getY() < feet - BELOW) return;
        reached = true;
        Vec3 ear = w.owner.getEyePosition();
        for (int look = 0; look < 2 * LOOKS; look++) {
            int range = look < LOOKS ? 16 : 32;
            BlockPos pos = at.offset(random.nextInt(range) - random.nextInt(range), random.nextInt(range) - random.nextInt(range), random.nextInt(range) - random.nextInt(range));
            if (!sounds(level, pos) || ear.distanceToSqr(pos.getX() + .5, pos.getY() + 1, pos.getZ() + .5) >= EARSHOT * EARSHOT) continue;
            BlockPos rough = new BlockPos(Math.floorDiv(pos.getX(), ROUGH) * ROUGH + ROUGH / 2, 0, Math.floorDiv(pos.getZ(), ROUGH) * ROUGH + ROUGH / 2);
            if (spent.stream().anyMatch(old -> old.closerThan(rough, SAME)) || !heard.add(rough)) continue;
            if (heard.size() > KEPT) heard.remove(heard.iterator().next());
            CompanionDiagnostics.event(w.owner.diagnosticTrace(), "lava_heard", "about", rough.getX() + " " + rough.getZ(), "at", at.toShortString());
        }
    }

    void tripBegins() { reached = false; }

    boolean reached() { return reached; }

    private static boolean sounds(ServerLevel level, BlockPos pos) {
        return level.hasChunkAt(pos) && level.getFluidState(pos).is(FluidTags.LAVA) && level.getBlockState(pos.above()).isAir();
    }

    private BlockPos nearest() {
        BlockPos at = w.owner.blockPosition().atY(0);
        return heard.stream().filter(spot -> spot.closerThan(at, FAR)).min(Comparator.comparingDouble(spot -> spot.distSqr(at))).orElse(null);
    }

    /** The way down is over: he has heard some, and stands at the height he digs to it at, not on the step above. */
    boolean found() {
        if (!ready() || w.owner.getY() >= feet + .5 || !w.owner.onGround()) return false;
        stays = w.owner.level().getGameTime() + STAY;
        return true;
    }

    /** He is on his way to a sound; for GameTests. */
    boolean onTheWay() { return way != null; }

    /** Down there between the goal's steps, and in a fight that broke one off: he does not go back up after the player, or every trip would end so. */
    boolean stays() {
        CompanionEntity c = w.owner;
        if (c.level().getGameTime() >= stays || !CompanionAgenda.suppressesDeeds(c)) return false;
        var player = c.getOwnerPlayer();
        return player == null || !CompanionGoals.playerHurtNear(c, player);
    }

    /** While he digs to it or makes the obsidian there, and while a fight goes on after that, the time runs from now. */
    private void stay(ServerLevel level) {
        long now = level.getGameTime();
        if (way != null || w.job == CompanionWork.Job.OBSIDIAN && ready() || now < stays && paused(level)) stays = now + STAY;
    }

    private boolean paused(ServerLevel level) {
        var goal = CompanionAgenda.goal(level.getServer(), w.owner.getOwnerId());
        return goal != null && goal.state() == CompanionAgenda.State.PAUSED_DANGER;
    }

    /** Lava heard, and he is under the ground near the height he digs to it at. */
    boolean ready() {
        BlockPos at = w.owner.blockPosition();
        return on && Math.abs(at.getY() - feet) <= 1 && nearest() != null && !CompanionExpeditionRecord.underSky(w.owner.level(), at.above());
    }

    /** From where he stands on towards the nearest lava heard. False when there is none, or it is no place to dig from. */
    boolean begin(ServerLevel level) {
        if (level.dimension() != Level.OVERWORLD || !ready() || !CompanionStairsDown.canDig(w)) return false;
        BlockPos to = nearest(), from = CompanionExpeditionRecord.standingCell(level, w.owner);
        if (!to.equals(place)) opened = 0;
        place = to;
        BlockPos goal = to.atY(from.getY());
        way = new CompanionStairsDown(w, level, from, Direction.getNearest(goal.getX() - from.getX(), 0, goal.getZ() - from.getZ()), goal, List.of(), List.of());
        // Not over the stairs of his own mine: a floor laid there would shut them.
        way.keepOff(CompanionMineSite.mineCells(w.mine));
        until = level.getGameTime() + DIG_TICKS + (long) BLOCK_TICKS * goal.distManhattan(from);
        broken = -1; foot = null;
        w.resetApproach();
        var goalNow = CompanionAgenda.goal(level.getServer(), w.owner.getOwnerId());
        if (goalNow != null && !goalNow.id().equals(told)) {
            told = goalNow.id();
            w.owner.autonomySay("Слышу лаву, копаю к ней.", false);
        }
        CompanionDiagnostics.event(w.owner.diagnosticTrace(), "lava_dig", "from", from.toShortString(), "to", place.getX() + " " + place.getZ());
        return true;
    }

    /** One tick of the way; false once it is over or there is none. */
    boolean digging(ServerLevel level) {
        if (way == null) return false;
        w.progressed();
        w.orderProgressTime = level.getGameTime();
        w.owner.workStatus("Копаю на звук лавы.");
        // Looked at as soon as the cells ahead are open, before the step onto them: past them may be the lake.
        if ((way.broken() != broken || !way.foot().equals(foot)) && way.open(level)) {
            broken = way.broken(); foot = way.foot();
            if (sees(level, opened == 0 ? SIGHT : CLOSE)) {
                CompanionDiagnostics.event(w.owner.diagnosticTrace(), "lava_dig_opened", "at", w.owner.blockPosition().toShortString(), "health", w.owner.getHealth());
                lookAgain = true;
                if (++opened > 1) spend();
                stop();
                return false;
            }
        }
        boolean near = foot != null && Math.abs(foot.getX() - place.getX()) + Math.abs(foot.getZ() - place.getZ()) <= 1;
        if (!near && level.getGameTime() < until && way.tick(level) == CompanionExpeditionStairsUp.Result.WORKING) return true;
        CompanionDiagnostics.event(w.owner.diagnosticTrace(), "lava_dig_given_up", "at", w.owner.blockPosition().toShortString(), "why", near ? "none in sight" : way.why);
        spend();
        stop();
        return false;
    }

    /** True once after the way has opened onto lava: what he had no way to before is looked at again. */
    boolean lookAgain() {
        boolean again = lookAgain;
        lookAgain = false;
        return again;
    }

    private void spend() {
        spent.add(place);
        heard.removeIf(spot -> spot.closerThan(place, SAME));
        opened = 0;
    }

    private boolean sees(ServerLevel level, int reach) {
        BlockPos at = w.owner.blockPosition();
        Vec3 eye = w.owner.getEyePosition();
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-reach, -5, -reach), at.offset(reach, 1, reach))) {
            if (!sounds(level, pos) || !level.getFluidState(pos).isSource()) continue;
            if (level.clip(new ClipContext(eye, Vec3.atBottomCenterOf(pos).add(0, 1, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, w.owner)).getType() == HitResult.Type.MISS) return true;
        }
        return false;
    }

    /** The order begins or ends: the pick is let go, what was heard is kept. */
    void stop() {
        if (way != null) way.pause();
        way = null;
    }

    /** «Продолжай» or a new goal. */
    void retry() { spent.clear(); opened = 0; }

    void save(CompoundTag tag) { tag.putLongArray("LavaHeard", heard.stream().mapToLong(BlockPos::asLong).toArray()); }

    void load(CompoundTag tag) {
        heard.clear();
        Arrays.stream(tag.getLongArray("LavaHeard")).limit(KEPT).forEach(packed -> heard.add(BlockPos.of(packed)));
    }
}
