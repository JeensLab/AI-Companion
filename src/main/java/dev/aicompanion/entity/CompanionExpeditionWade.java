package dev.aicompanion.entity;

import dev.aicompanion.entity.CompanionExpedition.Ending;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.Items;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** The way out of a pool with no walk to its bank: a block under his feet, then a staircase cut and laid up towards the goal of the walk (moved out of {@link CompanionExpedition}). */
final class CompanionExpeditionWade {
    /** What the expedition does next: DONE, the way is found (the failed walks are forgotten); RETRY, the walk is tried again after a while. */
    enum Result { WORKING, DONE, RETRY }

    /** Ticks waited for the float to bring him up to the top of the water, where the block under his feet goes. */
    private static final int WADE_PATIENCE = 20 * 15;
    private static final int WET_TICKS = 100;
    /** How many times in a row the way out is begun without coming nearer to the goal than before: a step or two round a rock, no more. */
    private static final int NO_NEARER = 12;
    private final CompanionWork w;
    private final CompanionEntity owner;
    private final CompanionExpeditionDig dig;
    private final CompanionExpeditionSupply supply;
    private final CompanionExpeditionStairsUp stairs;
    private final BiConsumer<Ending, String> end;
    private final Consumer<String> restart;
    private boolean wading;
    private int ticks, steps;
    /** Ticks in water with nothing broken and no step walked since {@link #wetProgress}. */
    private int wetTicks, wetProgress;
    /** The goal of the last way out, how near to it he has come (over all, and in height), and how often it was begun since with no cell nearer. */
    private BlockPos toward;
    private int nearest, level, idle;

    CompanionExpeditionWade(CompanionWork w, CompanionExpeditionDig dig, CompanionExpeditionSupply supply, BiConsumer<Ending, String> end, Consumer<String> restart) {
        this.w = w;
        this.owner = w.owner;
        this.dig = dig;
        this.supply = supply;
        this.stairs = new CompanionExpeditionStairsUp(w, dig);
        this.end = end;
        this.restart = restart;
    }

    boolean active() { return wading; }

    void reset() {
        stairs.reset();
        wading = false;
        ticks = steps = wetTicks = 0;
        toward = null;
    }

    /**
     * His eyes in water for {@link #WET_TICKS} ticks with no progress (see {@link CompanionExpedition#progress()}), no cell being hit ({@code busy})
     * and no seal placed: the stairs are lost under the water, not a step to wait out. Mining in water is slow, so a cell under the pick is never idle time.
     * On a walk along his tunnel (no plan), water at the feet is as much a stall as water at the eyes.
     */
    boolean stuck(int progress, boolean busy, boolean walkingTunnel) {
        boolean wet = owner.isEyeInFluid(FluidTags.WATER) || walkingTunnel && owner.level().getFluidState(owner.blockPosition()).is(FluidTags.WATER);
        if (!wet || busy || progress != wetProgress) { wetTicks = 0; wetProgress = progress; return false; }
        if (++wetTicks <= WET_TICKS) return false;
        wetTicks = 0;
        wetProgress = -1;
        return true;
    }

    /** The wade is over, however it ended: the iron pickaxe it let go to its last wear for the way out of the water keeps its wear again. */
    private void over() {
        wading = false;
        dig.keepIron();
    }

    /** The stairs of an arrival are forgotten. */
    void resetStairs() { stairs.reset(); toward = null; }

    /**
     * Afloat with no walk to the goal, or on a staircase begun out of the water with none from there either: the way is a block under his feet and
     * a staircase of his own cut and laid up towards the goal, as a player climbs out of a pool under a cliff (seed 7: a water-filled pit, its
     * bank three blocks over the water). True when that is now his work. A search for the walk that is still going on ends it as a way found, so it
     * may be begun anew after every step: with no way there at all he stepped between two cells for ever (ticket 172), and the caller's own end of a failed walk is the answer.
     */
    boolean begin(BlockPos goal) {
        if (!owner.isInWater() && stairs.steps() == 0 || owner.isInLava() || !nearer(goal)) return false;
        w.route.legsEnd(false);
        owner.getNavigation().stop();
        dig.forget();
        stairs.begin(goal);
        wading = true;
        ticks = steps = 0;
        owner.workStatus(owner.isInWater() ? "Я в воде, а на берег не выйти: кладу блок под ноги и прокапываю лестницу наверх." : "Дороги к цели и отсюда нет, прокапываю лестницу дальше.");
        return true;
    }

    /**
     * He has come nearer to this goal lately: false once the way out was begun {@link #NO_NEARER} times with no cell nearer. Nearer in height counts
     * too: a staircase up goes a cell aside with each cell up, and from under the goal its distance stays the same all the way.
     */
    private boolean nearer(BlockPos goal) {
        int distance = owner.blockPosition().distManhattan(goal), height = Math.abs(owner.getBlockY() - goal.getY());
        boolean begun = goal.equals(toward);
        if (!begun || distance < nearest || height < level) {
            toward = goal.immutable();
            nearest = begun ? Math.min(nearest, distance) : distance;
            level = begun ? Math.min(level, height) : height;
            idle = 0;
            return true;
        }
        return ++idle <= NO_NEARER;
    }

    /** One tick of the way out of the water: the block under his feet at the top of the water, then the staircase; it ends once a step of it has a walk to the goal. */
    Result tick(ServerLevel level, BlockPos goal) {
        if (owner.isInWater()) {
            BlockPos top = owner.blockPosition();
            while (level.getFluidState(top.above()).is(FluidTags.WATER)) top = top.above();
            BlockPos floor = top.below();
            if (!level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)) {
                CompanionSeal.Result placed = CompanionSeal.place(owner, floor);
                if (placed.placed()) { w.mine.sealed(floor); ticks = 0; }
                else if (placed == CompanionSeal.Result.NO_BLOCK) { over(); end.accept(Ending.BLOCKED, "Я в воде, берега рядом нет, а блоков, чтобы выбраться из неё, в сумке нет."); }
                else if (++ticks > WADE_PATIENCE) { over(); return Result.RETRY; }
                return Result.WORKING;
            }
        }
        switch (stairs.tick(level)) {
            case WORKING -> {
                if (stairs.steps() == steps) return Result.WORKING;
                steps = stairs.steps();
                if (w.route.legs(goal, CompanionExpedition.ENTRANCE_NEAR) != CompanionTravel.Step.FAILED) { over(); return Result.DONE; }
            }
            case ARRIVED -> { over(); return Result.DONE; }
            case NO_TOOL -> {
                if (supply.craftStonePickaxe()) return Result.WORKING;
                if (dig.ironLeft(0) || dig.hardPickaxe() != null) { dig.ironForRock(0); return Result.WORKING; }
                over();
                end.accept(Ending.SUPPLIES, CompanionExpeditionClimb.shortage(dig, false, w.items.countCarried(Items.STONE_PICKAXE) > 0) + " Из воды наверх не выбраться.");
            }
            case STUCK -> { over(); restart.accept("Из воды наверх не выбрался: " + stairs.why() + "."); }
        }
        return Result.WORKING;
    }
}
