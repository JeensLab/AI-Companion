package dev.aicompanion.entity;

import dev.aicompanion.CompanionDiagnostics;
import dev.aicompanion.terrain.LandmarkMemory;
import dev.aicompanion.terrain.LandmarkObserver;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The obsidian step of a big goal goes by itself to lava he has seen with his own eyes (LandmarkObserver), when none is about him
 * (ticket 277). He walks on foot to where he stood when he saw it; a place with no way to it, or with no lava he can use, is left
 * alone for a while and the next one taken (it is forgotten only when he sees the lava is gone). A plain order of the player never
 * goes: it names the place and waits for «веди туда». With none seen he goes and looks for some (CompanionFarRange).
 */
final class CompanionLavaSeen {
    /**
     * As far as he goes for it, straight from the player, so that one place after another never leads him further off: inside the
     * ten chunks the game keeps awake about the player, half a minute or so of walking, well short of a night.
     */
    static final int FAR = 128;
    /** Places this close are one lake (as LandmarkMemory counts them), and how long one that did not work out is left alone (ticks). */
    private static final int SAME = 16, LATER = 20 * 60 * 5;
    /** A walk not looked after for longer than this (his bag open, obsidian mined on the way) starts its patience anew (ticks). */
    private static final int PAUSE = 20;
    private final CompanionWork w;
    /** The sighting he walks to or has just walked to; whether the walk is over. */
    private LandmarkMemory.Entry going;
    private boolean there;
    /** The goal he has said he is going for: said once, however many places and fights it takes. */
    private java.util.UUID told;
    private long walkedAt;
    private final List<Skipped> skipped = new ArrayList<>();

    private record Skipped(String dimension, BlockPos pos, long until) { }

    /** Lava heard under the ground, dug to when none he has seen is left to go to. */
    final CompanionLavaByEar ear;

    CompanionLavaSeen(CompanionWork w) { this.w = w; ear = new CompanionLavaByEar(w); }

    /** A step of a goal, with a sighting near enough or country about not looked over yet: the plan may count on lava (CompanionChores.about). */
    static boolean goes(CompanionEntity c) {
        return c.getOwnerId() != null && CompanionAgenda.running(c.getOwnerId()) && c.level() instanceof ServerLevel level
                && (nearest(c, level) != null || c.work.obsidian.seen.ear.ready() || CompanionLavaTrip.possible(c) || c.work.obsidian.seen.range().wouldGo(level));
    }

    private CompanionFarRange range;
    CompanionFarRange range() {
        if (range == null) range = CompanionFarRange.rare(w, "Лавы", "Ищу лаву подальше.", () -> true);
        return range;
    }

    /** He has the obsidian: true while he walks back to where he set out from to look for lava. */
    boolean home() { return range().home(); }

    /**
     * The nearest sighting of lava here worth the walk, or null. One he sees is gone is forgotten. None while he is in no state to
     * set out: hurt as badly as sends him back from an errand (CompanionErrand), or with no room for what he would mine.
     */
    private static LandmarkMemory.Entry nearest(CompanionEntity c, ServerLevel level) {
        if (!c.places.landscapeUnderstanding() || level.dimensionType().ultraWarm() || c.getHealth() <= c.getMaxHealth() / 2
                || !c.work.items.canStore(List.of(new ItemStack(Items.OBSIDIAN)))) return null;
        var player = c.getOwnerPlayer();
        // On his search farther off the search itself keeps him within its bounds.
        BlockPos from = player != null && player.level() == level && !c.work.obsidian.seen.range().under() ? player.blockPosition() : c.blockPosition();
        String dimension = level.dimension().location().toString();
        List<Skipped> skipped = c.work.obsidian.seen.skipped;
        skipped.removeIf(place -> level.getGameTime() >= place.until);
        LandmarkMemory.Entry best = null;
        for (var seen : c.landmarks().all(dimension, "lava")) {
            if (gone(c, level, seen.pos())) {
                c.landmarks().forget(seen);
                continue;
            }
            if (seen.viewpoint().distSqr(from) > (double) FAR * FAR
                    || skipped.stream().anyMatch(place -> place.dimension.equals(dimension) && place.pos.distSqr(seen.pos()) <= SAME * SAME)) continue;
            if (best == null || seen.viewpoint().distSqr(c.blockPosition()) < best.viewpoint().distSqr(c.blockPosition())) best = seen;
        }
        return best;
    }

    /** He sees for himself that no lava stands there any more; a last source too small to pass for a pool is still lava. */
    private static boolean gone(CompanionEntity c, ServerLevel level, BlockPos pos) {
        return LandmarkObserver.visiblyGone(c, "lava", pos) && !(level.getBlockState(pos).is(Blocks.LAVA) && level.getFluidState(pos).isSource());
    }

    /** The lava sources level with this one and joined to it, open to the air: passed over together when there is no way to them. */
    static Set<BlockPos> pond(ServerLevel level, BlockPos lava, int cap) {
        Set<BlockPos> cells = new HashSet<>();
        ArrayDeque<BlockPos> next = new ArrayDeque<>(List.of(lava));
        while (!next.isEmpty() && cells.size() < cap) {
            BlockPos cell = next.poll();
            if (cells.contains(cell) || !level.hasChunkAt(cell) || !level.getFluidState(cell).isSourceOfType(net.minecraft.world.level.material.Fluids.LAVA)) continue;
            cells.add(cell.immutable());
            for (Direction side : Direction.Plane.HORIZONTAL) next.add(cell.relative(side));
        }
        return cells;
    }

    /** One tick of the walk; false once there is nothing left to walk and the lava may be looked for. {@code about}: there is some near that he can use. */
    boolean walking(ServerLevel level, java.util.function.BooleanSupplier about) {
        if (ear.digging(level)) return true;
        if (ear.lookAgain()) w.obsidian.passed.clear();
        if (going == null) return range().asking() ? range().farther(level)
                : range().walking(level, () -> level.getGameTime() % 60 == 0 && (about.getAsBoolean() || nearest(w.owner, level) != null));
        if (there) return false;
        if (!w.owner.places.landscapeUnderstanding()) { stop(); return false; }
        // Standing still for something else is no «no way»: the walk's half a minute counts only while he walks (CompanionTravel).
        long now = w.owner.level().getGameTime();
        if (now - walkedAt > PAUSE) w.route.legsEnd(false);
        walkedAt = now;
        CompanionTravel.Step step = w.route.legs(going.viewpoint(), 2);
        if (step == CompanionTravel.Step.WALKING) {
            w.owner.workStatus("Иду к лаве, которую видел.");
            return true;
        }
        // Over either way: a walk that gives up a step short of the place has still brought him to the lava; the search says.
        w.route.legsEnd(step == CompanionTravel.Step.NEAR);
        there = true;
        return false;
    }

    /**
     * No lava about him that he can use: the sighting he has come to is spent, the next is set out for. True while there is one;
     * only in a goal's step, and only with his water in the bag.
     */
    boolean next(ServerLevel level) {
        CompanionEntity c = w.owner;
        if (there) giveUp(level);
        if (c.getOwnerId() == null || !CompanionAgenda.running(c.getOwnerId()) || w.items.countCarried(Items.WATER_BUCKET) == 0) return false;
        going = nearest(c, level);
        if (going == null && ear.begin(level)) return true;
        if (going == null && !range().under() && CompanionLavaTrip.possible(c)) {
            w.obsidian.end(false, CompanionLavaTrip.BELOW);
            return true;
        }
        if (going == null) return range().farther(level);
        w.resetApproach();
        var goal = CompanionAgenda.goal(level.getServer(), c.getOwnerId());
        if (goal != null && !goal.id().equals(told)) {
            c.autonomySay("Схожу к лаве, которую видел.", false);
            told = goal.id();
        }
        CompanionDiagnostics.event(c.diagnosticTrace(), "obsidian_lava_seen_trip", "lava", going.pos().toShortString(), "from", c.blockPosition().toShortString());
        return true;
    }

    /** No way to it, or nothing there he can use: left alone for a while, forgotten only if he sees it is gone. */
    private void giveUp(ServerLevel level) {
        boolean gone = gone(w.owner, level, going.pos());
        if (gone) w.owner.landmarks().forget(going);
        else skipped.add(new Skipped(going.dimension(), going.pos(), level.getGameTime() + LATER));
        CompanionDiagnostics.event(w.owner.diagnosticTrace(), "obsidian_lava_given_up", "lava", going.pos().toShortString(), "at", w.owner.blockPosition().toShortString(), "gone", gone);
        stop();
    }

    /** «Продолжай» or a new goal: the places that did not work out are worth another try. */
    void retry() { skipped.clear(); ear.retry(); }

    /** The order begins or ends, or lava was found: no trip. */
    void stop() {
        if (going != null && !there) w.route.legsEnd(false);
        going = null;
        there = false;
        ear.stop();
    }
}
