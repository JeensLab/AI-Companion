package dev.aicompanion.entity;

import dev.aicompanion.CompanionDiagnostics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.AABB;

import java.util.List;

/**
 * Up his own staircase when it is too dangerous below: back along the last tunnel and the stairs, a plug of real blocks in the
 * step he has just left so that nothing follows him, then rest at the entrance (in a mine started again under the ground, at the end of the way to the surface
 * past it, {@link CompanionMineWay#out}; he eats, the health comes back) until he is fit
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
    private static final int TRACE_TICKS = 10;
    /** Why a rest does not heal him, as the report says it: the goal reads it to wait for food rather than count the retreat against its stops. */
    static final String NO_FOOD = "нет еды, а без сытости рана сама не заживает";

    /** He shut himself in, in the report's words: the goal does not send a man it kept from the mobs out to them for food. */
    static final String SHELTERED = "укрылся в своей лестнице";

    private final CompanionWork w;
    private final CompanionEntity owner;
    private final CompanionExpeditionWalk walk;
    private final CompanionExpeditionShelter shelter;
    private Phase phase = Phase.REST;
    private String reason = "";
    private BlockPos plugCell;
    /** The cells of the way from the stand over the plug on: the entrance, and in a mine started again under the ground the way to the surface past it. */
    private List<BlockPos> afterPlug = List.of();
    /** The stairs he shuts himself in by and the index in them of the stand he holds ({@link CompanionExpeditionShelter#hold}). */
    private List<BlockPos> shelterRoute = List.of();
    private int shelterHold;
    private boolean climbed, plugged, plugFailed, stuck, unmendable, sheltering;
    private long restEnd;
    private int tries;

    CompanionExpeditionRetreat(CompanionWork w, CompanionExpeditionDig dig) {
        this.w = w;
        this.owner = w.owner;
        this.walk = new CompanionExpeditionWalk(dig);
        this.shelter = new CompanionExpeditionShelter(w);
    }

    /**
     * Plans the way up from where he stands, in a mine started again under the ground on past the entrance to the surface ({@link CompanionMineWay#out}); with no way
     * (not on his stairs, or already at the entrance) he rests where he is. With a mob on him
     * ({@code hounded}), or one out of his reach that has struck him, a few steps off his stairs is no reason to stay: he walks back to them,
     * from as far as {@link #FLEE_REACH}.
     */
    void begin(String why, boolean hounded) {
        reset();
        reason = why;
        owner.getNavigation().stop();
        if (!w.mine.exists() || shelter(hounded)) return;
        planUp(hounded);
    }

    /** The plain retreat: up from where he stands, with the plug of the new stairs behind him. */
    private void planUp(boolean hounded) {
        CompanionMineSite mine = w.mine;
        ServerLevel level = (ServerLevel) owner.level();
        List<BlockPos> way = CompanionMineWay.out(mine, level, owner.blockPosition());
        // The cells past the entrance: in a mine started again under the ground the way goes on there, by the old stairs, to the surface.
        int past = way.size() - CompanionMineWay.up(mine, level, owner.blockPosition()).size(), end = way.size() - 1;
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
     * Wounded in a mine begun again in a cave, with no walkable way to the surface ({@link CompanionMineWay#out} stops at the entrance, in the cave
     * the mobs are in): not up to the entrance but down his own new stairs to a stand shut in rock, and a plug in the step over his head
     * ({@link CompanionExpeditionShelter#hold}); he rests shut in. True when that is the plan.
     */
    private boolean shelter(boolean hounded) {
        if (!w.expedition.fight.wounded()) return false;
        List<BlockPos> route = shelter.route();
        int at = hounded || w.expedition.fight.struckFromAfar() ? closest(route, owner.blockPosition()) : CompanionExpeditionRecord.nearest(route, owner.blockPosition(), CompanionMineSite.NEAR_STAND);
        int hold = shelter.hold(route, at);
        if (hold < 0) return false;
        shelterRoute = route;
        shelterHold = hold;
        plugCell = route.get(hold - 1).above();
        sheltering = true;
        walk.set(route.subList(0, hold + 1), at);
        phase = Phase.CLIMB;
        return true;
    }

    /** A mob has got into the niche or onto his way to it, or the rock is open: the plain retreat from where he stands. */
    private void giveUpShelter() {
        sheltering = false;
        shelterRoute = List.of();
        plugCell = null;
        tries = 0;
        phase = Phase.REST;
        planUp(true);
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

    /** Twice a second on the way up: where he is, where he is heading and what else moves him. Tells a retreat that stands still from one that is fought or pushed back. */
    private void trace() {
        if (!leaving() || owner.tickCount % TRACE_TICKS != 0 || !CompanionDiagnostics.enabled()) return;
        var move = owner.getMoveControl();
        CompanionDiagnostics.event(owner.diagnostics.trace(), "retreat_step", "entity", owner.getUUID(), "phase", phase, "sheltering", sheltering, "cell", walk.heading(),
                "feet", owner.position(), "ground", owner.onGround(), "against_wall", owner.horizontalCollision, "health", owner.getHealth(),
                "wanted", move.hasWanted() ? new BlockPos((int) Math.floor(move.getWantedX()), (int) Math.floor(move.getWantedY()), (int) Math.floor(move.getWantedZ())).toShortString() : "none",
                "target", owner.getTarget() == null ? "none" : owner.getTarget().getType().toShortString() + " " + owner.getTarget().blockPosition().toShortString());
    }

    Result tick(ServerLevel level) {
        trace();
        switch (phase) {
            case CLIMB -> climb();
            case PLUG -> plug(level);
            case UP -> up();
            case REST -> { return rest(level); }
        }
        return Result.WORKING;
    }

    private void climb() {
        // A look every half second, not every tick: a mob that came onto the way down ends the shelter before the plug is in reach.
        if (sheltering && owner.tickCount % CompanionExpeditionShelter.LOOK == 0 && !shelter.holds(shelterRoute, shelterHold)) { giveUpShelter(); return; }
        walk.past(owner);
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
        // The last look before the block goes in: a mob in the niche or in the cell of the plug is not shut in with him, nor stood by for sixty ticks.
        if (sheltering && !shelter.holds(shelterRoute, shelterHold)) { giveUpShelter(); return; }
        if (ownPlugStands(level)) plugged = true;
        else {
            // A torch he hung on the stair wall may stand in the cell: it comes out like a plant, as in a cave plug.
            if (!CompanionSeal.replaceable(level, plugCell) && CompanionShaftPlan.open(level, plugCell)) { level.destroyBlock(plugCell, true, owner); return; }
            CompanionSeal.Result result = CompanionSeal.place(owner, plugCell);
            // The plug of a shelter is a block of his the way takes out like a bench or a creeper block (the climb and the walk down know the record's temporary blocks), not the one slot of the retreat's plug.
            if (result == CompanionSeal.Result.PLACED) { if (sheltering) w.mine.temporary(plugCell); else w.mine.plugged(plugCell); plugged = true; }
            // A monster in the cell of the plug is the one after him: he does not stand at the top of his stairs under its blows waiting for it to step out (3 deaths in 64 runs), he goes on up.
            // Nor does he wait on his own body in the cell (waiting there under the crowd's blows: 3 deaths in 64); a bat or a pet is waited out as before.
            else if (result == CompanionSeal.Result.NO_BLOCK || ++tries > PLUG_TRIES || result == CompanionSeal.Result.OCCUPIED && !level.getEntitiesOfClass(Mob.class, new AABB(plugCell), mob -> mob.isAlive() && (mob instanceof Enemy || mob == owner)).isEmpty()) plugFailed = true;
            else return;
        }
        walk.set(afterPlug, 0);
        phase = Phase.UP;
    }

    /** A block of his own is in the cell of the plug already (a shelter before this one, a retreat's plug): it is the plug. */
    private boolean ownPlugStands(ServerLevel level) {
        return !CompanionShaftPlan.open(level, plugCell) && (plugCell.equals(w.mine.plug()) || w.mine.temporary().contains(plugCell));
    }

    private void up() {
        walk.past(owner);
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

    /** Nothing left to heal him: no food to eat, and a stomach that cannot heal on its own (empty, or eating switched off). */
    private boolean cannotMend() {
        return !CompanionEating.canMendFromStomach(owner) && owner.eatTicks <= 0 && !CompanionEating.hasFood(owner);
    }

    /** Still on the move up (the climb, the plug, the last stretch): a slower foe is left behind. At rest, or stuck, there is nowhere further to go. */
    boolean leaving() { return phase != Phase.REST; }

    /** The retreat goes down his stairs, to shut himself in: a foe farther down his way is the one in his way, not one farther up. */
    boolean sheltering() { return sheltering; }

    /** What he did and how it ended, for the report. */
    String text() {
        StringBuilder text = new StringBuilder("Прервал вылазку и ").append(climbed ? "отступил наверх" : sheltering && plugged ? SHELTERED : "остановился отдохнуть").append(": ").append(reason).append('.');
        if (plugged) text.append(" Поставил пробку на лестнице.");
        if (plugFailed) text.append(" Пробку на лестнице поставить не вышло.");
        if (stuck) text.append(sheltering ? " Спуститься в укрытие по своей лестнице не вышло, остался где стою." : " Подняться по своей лестнице до конца не вышло, остался где стою.");
        int health = (int) owner.getHealth();
        if (owner.getHealth() >= FIT) text.append(" Отдохнул, здоровье ").append(health).append('.');
        else text.append(" Отдохнуть до ").append((int) FIT).append(unmendable ? " здоровья не вышло: " + NO_FOOD + ", сейчас " : " здоровья не вышло, сейчас ").append(health).append('.');
        return text.toString();
    }

    /**
     * The plug of a retreat is still the top of his closed stairs (ticket 159): he stands outside the mine's column below it, in the Overworld where the mine
     * is, the plug block itself is not gone (a broken one is air, and the record keeps it until the next trip: not cleared here), and {@code pos} lies
     * below the plug in that column ({@link CompanionMineSite#belowPlug}). Whoever is there is shut out by the plug: not walked down to, not fetched.
     */
    static boolean shutOut(CompanionEntity c, BlockPos pos) {
        CompanionMineSite mine = c.work.mine;
        BlockPos plug = mine.plug();
        if (plug == null || c.level().dimension() != net.minecraft.world.level.Level.OVERWORLD || mine.belowPlug(c.blockPosition()) || !mine.belowPlug(pos)) return false;
        return !(c.level().hasChunkAt(plug) && c.level().getBlockState(plug).isAir());
    }

    void reset() {
        walk.clear();
        phase = Phase.REST;
        reason = "";
        plugCell = null;
        afterPlug = List.of();
        shelterRoute = List.of();
        climbed = plugged = plugFailed = stuck = unmendable = sheltering = false;
        restEnd = 0;
        tries = 0;
    }
}
