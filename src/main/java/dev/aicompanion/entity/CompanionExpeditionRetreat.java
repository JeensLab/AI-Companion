package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;

/**
 * Up his own staircase when it is too dangerous below: back along the last tunnel and the stairs, a plug of real blocks in the
 * step he has just left so that nothing follows him, then rest at the entrance (in a mine started again under the ground, at the end of the way to the surface
 * past it, {@link CompanionMineSite#wayOut}; he eats, the health comes back) until he is fit
 * again or the time is up. The next step takes the plug out ({@link CompanionMineSite#plug}).
 * Wounded in a mine begun again in a cave whose way to the surface has a gap, he does not go up to the cave at all: down his new stairs, shut in
 * under a plug over his head ({@link #shelter}); the climb up, or the way down past it, takes the plug out.
 */
final class CompanionExpeditionRetreat {
    enum Result { WORKING, DONE }

    private enum Phase { CLIMB, PLUG, UP, REST }

    /** The fit health he rests up to, the longest rest and the ticks a plug may take. */
    static final float FIT = 18;
    /** How far off his way a blow may have pulled him for the way up to still be his way. */
    static final double FLEE_REACH = 24;
    static final int REST_TICKS = 20 * 240, PLUG_TRIES = 60;
    /** How many stairs down he shuts himself in at, when he is above that: the stairs cut in the rock, not the cave floor they begin on. */
    private static final int SHELTER_STEPS = 3;
    /** Why a rest does not heal him, as the report says it: the goal reads it to wait for food rather than count the retreat against its stops. */
    static final String NO_FOOD = "нет еды, а без сытости рана сама не заживает";

    private final CompanionWork w;
    private final CompanionEntity owner;
    private final CompanionExpeditionWalk walk;
    private Phase phase = Phase.REST;
    private String reason = "";
    private BlockPos plugCell;
    /** The cells of the way from the stand over the plug on: the entrance, and in a mine started again under the ground the way to the surface past it. */
    private List<BlockPos> afterPlug = List.of();
    private boolean climbed, plugged, plugFailed, stuck, unmendable, sheltering;
    private long restEnd;
    private int tries;

    CompanionExpeditionRetreat(CompanionWork w, CompanionExpeditionDig dig) {
        this.w = w;
        this.owner = w.owner;
        this.walk = new CompanionExpeditionWalk(dig);
    }

    /**
     * Plans the way up from where he stands, in a mine started again under the ground on past the entrance to the surface ({@link CompanionMineSite#wayOut}); with no way
     * (not on his stairs, or already at the entrance) he rests where he is. With a mob on him
     * ({@code hounded}), or one out of his reach that has struck him, a few steps off his stairs is no reason to stay: he walks back to them,
     * from as far as {@link #FLEE_REACH}.
     */
    void begin(String why, boolean hounded) {
        reset();
        reason = why;
        owner.getNavigation().stop();
        CompanionMineSite mine = w.mine;
        if (!mine.exists() || shelter(why, hounded)) return;
        List<BlockPos> way = CompanionMineSite.wayOut(mine);
        // The cells past the entrance: in a mine started again under the ground the way goes on there, by the old stairs, to the surface.
        int past = way.size() - CompanionMineSite.wayUp(mine).size(), end = way.size() - 1;
        int at = hounded || w.expedition.fight.struckFromAfar() ? closest(way, owner.blockPosition()) : CompanionExpeditionRecord.nearest(way, owner.blockPosition(), CompanionMineSite.NEAR_STAND);
        plugCell = mine.stands().size() >= 2 ? mine.stands().get(1) : null;
        int hold = plugCell == null ? end : end - 1 - past;
        // At the entrance already, or past it on the way to the surface: no plug of the new stairs behind him, on up.
        if (at > hold && past > 0) { plugCell = null; hold = end; }
        if (at < 0 || at > hold) { plugCell = null; return; }
        climbed = at < end;
        walk.set(way.subList(0, hold + 1), at);
        afterPlug = way.subList(hold + 1, way.size());
        phase = Phase.CLIMB;
    }

    /**
     * Wounded in a mine begun again in a cave, with no walkable way to the surface ({@link CompanionMineSite#wayOut} stops at the entrance, in the cave
     * the mobs are in): not up to the entrance but down his own new stairs, which are cut in rock, a few steps, and a plug in the step over his head
     * (the head cell of the stand he came from, so that not even a small mob passes it); he rests shut in. True when that is the plan.
     */
    private boolean shelter(String why, boolean hounded) {
        if (!why.startsWith(CompanionExpeditionDanger.LOW_HEALTH)) return false;
        List<BlockPos> route = shelterRoute(w.mine);
        int at = hounded || w.expedition.fight.struckFromAfar() ? closest(route, owner.blockPosition()) : CompanionExpeditionRecord.nearest(route, owner.blockPosition(), CompanionMineSite.NEAR_STAND);
        int hold = shelterHold(w, route, at);
        if (hold < 0) return false;
        plugCell = route.get(hold - 1).above();
        sheltering = true;
        walk.set(route.subList(0, hold + 1), at);
        phase = Phase.CLIMB;
        return true;
    }

    /** The entrance, then the stands down. */
    private static List<BlockPos> shelterRoute(CompanionMineSite mine) {
        if (!mine.exists()) return List.of();
        List<BlockPos> route = new ArrayList<>(mine.stands().size() + 1);
        route.add(mine.entrance());
        route.addAll(mine.stands());
        return route;
    }

    /** A wounded man could go down his stairs and shut himself in: see {@link #shelterHold}. */
    static boolean shelterable(CompanionWork w) {
        if (!w.mine.exists() || !w.mine.buried()) return false;
        List<BlockPos> route = shelterRoute(w.mine);
        return shelterHold(w, route, closest(route, w.owner.blockPosition())) >= 0;
    }

    /**
     * The index in the route of the stand he shuts himself in at (the third of the new stairs, or where he is when that is lower), or -1 when shelter is no
     * plan: not a mine begun again under the ground with a gap in the way to the surface, fewer than two stairs (the first is in the cave's own floor), no block in
     * the bag to shut with, no stairs under him, or a mob on the stairs from him down, which he would shut in with himself.
     */
    private static int shelterHold(CompanionWork w, List<BlockPos> route, int at) {
        CompanionMineSite mine = w.mine;
        if (at < 0 || route.size() < 3 || !mine.buried() || CompanionMineSite.wayOut(mine).size() != CompanionMineSite.wayUp(mine).size() || CompanionSeal.available(w.owner) <= 0) return -1;
        int hold = Math.max(at, Math.min(route.size() - 1, SHELTER_STEPS));
        if (route.get(hold - 1).getY() != route.get(hold).getY() + 1 || !(w.owner.level() instanceof ServerLevel level)) return -1;
        // The first stair lies in the cave floor, where the mobs that chase him walk: only one standing in it is on the stairs; from the second on, one beside is.
        int below = Math.max(at, 1);
        BlockPos from = route.get(below), to = route.get(route.size() - 1);
        AABB box = new AABB(Math.min(from.getX(), to.getX()), Math.min(from.getY(), to.getY()), Math.min(from.getZ(), to.getZ()),
                Math.max(from.getX(), to.getX()) + 1, Math.max(from.getY(), to.getY()) + 3, Math.max(from.getZ(), to.getZ()) + 1).inflate(2);
        for (Monster foe : level.getEntitiesOfClass(Monster.class, box, mob -> mob.isAlive() && !mob.isNoAi())) {
            for (int i = below; i < route.size(); i++) if (route.get(i).distSqr(foe.blockPosition()) <= (i > 1 ? 2 : 0)) return -1;
        }
        return hold;
    }

    /** The cell of the way nearest to him within FLEE_REACH, or -1. */
    static int closest(List<BlockPos> way, BlockPos here) {
        int closest = -1;
        double best = FLEE_REACH * FLEE_REACH;
        for (int i = 0; i < way.size(); i++) {
            double d = way.get(i).distSqr(here);
            if (d < best) { closest = i; best = d; }
        }
        return closest;
    }

    Result tick(ServerLevel level) {
        switch (phase) {
            case CLIMB -> climb();
            case PLUG -> plug(level);
            case UP -> up();
            case REST -> { return rest(level); }
        }
        return Result.WORKING;
    }

    private void climb() {
        CompanionExpeditionWalk.Result walked = walk.tick();
        switch (walked) {
            case WORKING -> { }
            case DONE -> phase = plugCell == null ? Phase.UP : Phase.PLUG;
            case STUCK -> { stuck = true; phase = Phase.REST; }
            case NO_BLOCK -> { }
        }
    }

    /** The first step up is closed behind him, from the stand above it; nothing is made up, the block is from the bag. */
    private void plug(ServerLevel level) {
        // A torch he hung on the stair wall may stand in the cell: it comes out like a plant, as in a cave plug.
        if (!CompanionSeal.replaceable(level, plugCell) && CompanionShaftPlan.open(level, plugCell)) { level.destroyBlock(plugCell, true, owner); return; }
        CompanionSeal.Result result = CompanionSeal.place(owner, plugCell);
        if (result == CompanionSeal.Result.PLACED) { w.mine.plugged(plugCell); plugged = true; }
        else if (result == CompanionSeal.Result.NO_BLOCK || ++tries > PLUG_TRIES) plugFailed = true;
        else return;
        walk.set(afterPlug, 0);
        phase = Phase.UP;
    }

    private void up() {
        CompanionExpeditionWalk.Result walked = walk.tick();
        switch (walked) {
            case WORKING -> { }
            case DONE -> phase = Phase.REST;
            case STUCK -> { stuck = true; phase = Phase.REST; }
            case NO_BLOCK -> { }
        }
    }

    private Result rest(ServerLevel level) {
        if (restEnd == 0) restEnd = level.getGameTime() + REST_TICKS;
        boolean fit = owner.getHealth() >= FIT;
        unmendable = !fit && cannotMend();
        return fit || level.getGameTime() >= restEnd || unmendable ? Result.DONE : Result.WORKING;
    }

    /** Nothing left to heal him: no food to eat, and a stomach too empty to heal on its own. */
    private boolean cannotMend() {
        return owner.satiety <= 0 && owner.eatTicks <= 0 && !CompanionEating.hasFood(owner);
    }

    /** Still on the move up (the climb, the plug, the last stretch): a slower foe is left behind. At rest, or stuck, there is nowhere further to go. */
    boolean leaving() { return phase != Phase.REST; }

    /** The retreat goes down his stairs, to shut himself in: a foe farther down his way is the one in his way, not one farther up. */
    boolean sheltering() { return sheltering; }

    /** What he did and how it ended, for the report. */
    String text() {
        StringBuilder text = new StringBuilder("Прервал вылазку и ").append(climbed ? "отступил наверх" : sheltering ? "укрылся в своей лестнице" : "остановился отдохнуть").append(": ").append(reason).append('.');
        if (plugged) text.append(" Поставил пробку на лестнице.");
        if (plugFailed) text.append(" Пробку на лестнице поставить не вышло.");
        if (stuck) text.append(" Подняться по своей лестнице до конца не вышло, остался где стою.");
        int health = (int) owner.getHealth();
        if (owner.getHealth() >= FIT) text.append(" Отдохнул, здоровье ").append(health).append('.');
        else text.append(" Отдохнуть до ").append((int) FIT).append(unmendable ? " здоровья не вышло: " + NO_FOOD + ", сейчас " : " здоровья не вышло, сейчас ").append(health).append('.');
        return text.toString();
    }

    void reset() {
        walk.clear();
        phase = Phase.REST;
        reason = "";
        plugCell = null;
        afterPlug = List.of();
        climbed = plugged = plugFailed = stuck = unmendable = sheltering = false;
        restEnd = 0;
        tries = 0;
    }
}
