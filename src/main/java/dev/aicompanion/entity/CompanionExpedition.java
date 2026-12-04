package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

/**
 * The mine expedition of one work order: finds or reuses the entrance, walks down his own staircase, digs on down to the floor of the
 * ordered ore (diamonds unless the order names another), then corridors and branches there ({@link CompanionExpeditionBranch}), and mines
 * the ore he sees on the way. Every break, step and torch is a real one on the server tick;
 * it ends honestly with what was found, why it stopped and what is left undone.
 */
final class CompanionExpedition {
    private enum Stage { LOCATE, CHECK_NEAR, WALK_DOWN, DESCEND, BRANCH, BACKTRACK, DIG_OUT, CLIMB, RETREAT }

    enum Ending { FOUND, SUPPLIES, BLOCKED, TIMEOUT, RETREAT, HOME }

    /** Extra time past the step's end for a cave episode under way to close its breach; a reserve used up ends the step anyway. */
    private static final int CAVE_RESERVE = CompanionShaftPlan.CAVE_RESERVE_TICKS;
    /** The most time the creeper guard may add to one step: a creeper that never leaves cannot hold the step open for ever. */
    private static final int GUARD_RESERVE = CompanionShaftPlan.GUARD_RESERVE_TICKS;
    private static final int STEP_TICKS = 20 * 540, NEAR_RADIUS = 12, LIGHT_CLIMB_RETRY = 600;
    private static final int SOFT_RETRIES = 3, WALK_RETRY = 40, OWN_STEPS = 4, MAX_TURNS = 8, FAR_ENTRANCE = 64, CLIMB_TICKS = 20 * 120, MAX_FRESH = 2;
    /** Liquid under the way down: this many stands back up, a level way this long off to the side, at most this many times a step. */
    private static final int WATER_RISE = 4, DRIFT = 16, MAX_DRIFTS = 3;
    /** Within this many blocks of the entrance he walks down his own stairs from it instead of searching a route to their far bottom. */
    private static final int NEAR_ENTRANCE = 16;
    /** Afloat in a pool under a cliff, the surface lies above the reach of the entrance search from his height: it is looked for this much higher, up to the limit. */
    private static final int POOL_RISE = 8, MAX_POOL_RISE = 32;
    /** Wear of the iron pickaxe kept for the diamond itself, and how near a diamond in sight must be to spend the rest on rock. */
    private static final int DIAMOND_IRON = 4, DIAMOND_SIGHT = 8;
    static final double ENTRANCE_NEAR = 1.0;
    private static final String NO_WAY_HERE = "Отсюда не свернуть и наверх не выйти.";
    /** The item of an order that is only the way up his own stairs, for a goal whose step needs the surface (wood) while he is deep in the mine. */
    static final String SURFACE = "surface";

    private final CompanionWork w;
    private final CompanionEntity owner;
    private final CompanionExpeditionDig dig;
    private final CompanionExpeditionClimb climb;
    private final CompanionExpeditionWalk lead;
    private final CompanionExpeditionOre ore;
    private final CompanionExpeditionCave cave;
    private final CompanionExpeditionDanger hazard;
    private final CompanionExpeditionRetreat retreat;
    private final CompanionExpeditionBacktrack backtrack;
    private final CompanionExpeditionDigOut digOut;
    private final CompanionExpeditionSupply supply;
    private final CompanionExpeditionPlugOut plugOut;
    private final CompanionExpeditionBench bench;
    private final CompanionExpeditionStock stock;
    private final CompanionExpeditionWade wade;
    private final CompanionExpeditionEnd finish;
    private final CompanionExpeditionBranch floor;
    final CompanionExpeditionFight fight;
    final CompanionExpeditionTrip trip;
    private List<BlockPos> route = List.of();
    private CompanionExpeditionStep plan;
    private Stage stage = Stage.LOCATE;
    private boolean active, hadStone, unheld, joining, towardOrigin, surfaceOnly, wetTurn;
    private long stepEnd, nextLightClimb, begun;
    /** The surface entrance of the mine whose way up ended closed: kept over the steps (not cleared by {@link #reset}) until a climb gets out, so no climb walks into the same trap again. */
    private BlockPos noWayUpFrom;
    /** The walk to the stairs' foot began under the ground off the stairs, so surfacing on the way is no arrival at them. */
    private boolean joinedBelow;
    private long credited;
    private int startOre, progress, stairSteps, turns, routeIndex, softFails, fresh;
    /** Landings left of the level way off from liquid under the stairs, and how many such ways this step has dug ({@link #wetTurn}: the last turn was for liquid). */
    private int drift, drifts;
    private BlockPos stand, sealCell;
    /** The stairs' own direction while a way off liquid runs to a side: they go on in it once that way ends. */
    private Direction dir, driftAlong;
    private String digOutWhy = "", resurfaceWhy, homeWhy; private Ending homeEnding; // a trip climbing home (goHome): how it ends once up
    /** The ore of the order: its floor, what counts as gained, and which ore is taken first. */
    private CompanionOre.Kind kind = CompanionOre.Kind.DIAMOND;

    CompanionExpedition(CompanionWork w) {
        this.w = w;
        this.owner = w.owner;
        this.dig = new CompanionExpeditionDig(w);
        this.supply = new CompanionExpeditionSupply(w);
        this.plugOut = new CompanionExpeditionPlugOut(w, dig, supply, this::end);
        this.wade = new CompanionExpeditionWade(w, dig, supply, this::end, this::restartHere);
        this.climb = new CompanionExpeditionClimb(w, dig, supply);
        this.lead = new CompanionExpeditionWalk(dig).sealingLiquid(w);
        this.ore = new CompanionExpeditionOre(w, dig);
        this.cave = new CompanionExpeditionCave(w, dig, ore, () -> gained() >= w.requestedCount, this::cutStone);
        this.floor = new CompanionExpeditionBranch(w, dig, lead, cave);
        this.fight = new CompanionExpeditionFight(w);
        this.hazard = new CompanionExpeditionDanger(owner, cave, fight);
        this.retreat = new CompanionExpeditionRetreat(w, dig);
        this.backtrack = new CompanionExpeditionBacktrack(w, dig);
        this.digOut = new CompanionExpeditionDigOut(w, dig);
        this.bench = new CompanionExpeditionBench(w);
        this.stock = new CompanionExpeditionStock(w, dig);
        this.finish = new CompanionExpeditionEnd(w);
        this.trip = new CompanionExpeditionTrip(w);
    }

    /** What the stall watchdog sees move: blocks broken, steps finished, plugs placed in a cave, health regained while resting. */
    int progress() { return progress + dig.broken + dig.walked + lead.sealed() + cave.progress() + bench.progress() + stock.progress() + (stage == Stage.RETREAT ? (int) owner.getHealth() : 0); }

    boolean active() { return active; }

    /** The retreat is under way: the climb and the rest at the entrance, where health is got back. */
    boolean retreating() { return active && stage == Stage.RETREAT; }
    boolean climbing() { return active && stage == Stage.CLIMB; }

    /** On the floor of the mine, in its corridors and branches: the torches go down a little closer there. */
    boolean onFloor() { return active && stage == Stage.BRANCH; }

    /** The retreat is still on the move up: a foe slower than he is left behind, not fought. */
    boolean fleeing() { return retreating() && retreat.leaving(); }

    String stageName() { return active ? stage.name() : ""; }

    String cavePhase() { return active ? cave.phaseName() : ""; }

    void expireStep(ServerLevel level) { stepEnd = level.getGameTime(); }

    long stepEnd() { return stepEnd; }

    /** The climb is cutting its way out of rock: the self-rescue may work. */
    boolean cuttingOut() { return active && stage == Stage.CLIMB && climb.cuttingOut(); }

    /** The whole time of a climb from now on: a cut out of a pit can start with that time nearly gone. */
    void climbTime() { holdStep(CLIMB_TICKS); }

    private void holdStep(long ticks) {
        stepEnd = Math.max(stepEnd, owner.level().getGameTime() + ticks);
        w.deadline = Math.max(w.deadline, stepEnd + 40);
    }

    /** The time the creeper guard took from the work is given back to the step, its order and the cave's explore time, up to a reserve. */
    void credit(long ticks) {
        long given = Math.min(ticks, GUARD_RESERVE - credited);
        if (!active || given <= 0) return;
        credited += given;
        stepEnd += given;
        w.deadline += given;
        cave.delay(given);
    }

    /** Below the mine's entrance, or in a buried mine: the dark there is deeper than on the surface (the light check, the torches). */
    boolean underground() { return active && w.mine.exists() && (owner.getY() < w.mine.entrance().getY() - CompanionMineSite.UNDERGROUND_DEPTH || w.mine.buried()); }

    void begin(ServerLevel level) {
        reset();
        active = true;
        begun = level.getGameTime();
        trip.begin(w.requestedItem);
        // A trip for ore lasts a game day from its start, the stairs included (spec 9).
        stepEnd = begun + (trip.on ? CompanionShaftPlan.FLOOR_TICKS : STEP_TICKS);
        credited = 0;
        w.deadline = stepEnd + CAVE_RESERVE + 40;
        // The order names its ore («iron», «minecraft:raw_gold»); a dig for diamonds, or for the way up, names none; a trip for any ore works the deepest floor.
        CompanionOre.Kind named = trip.any ? CompanionExpeditionRecord.deepestFloor(w.mine, level.getMinBuildHeight()) : CompanionOre.Kind.of(w.requestedItem);
        kind = named == null ? CompanionOre.Kind.DIAMOND : named;
        ore.kind = kind;
        startOre = w.items.countCarried(kind.drop);
        hadStone = w.items.countCarried(Items.STONE_PICKAXE) > 0;
        w.mine.newStep(level.getGameTime());
        unheld = !CompanionChunkTicket.hold(owner);
        if (unheld) owner.workStatus("Не смог удержать чанки вокруг шахты загруженными: если уйти далеко, могу встать.");
        if (SURFACE.equals(w.requestedItem)) {
            surfaceOnly = true;
            // The surface is needed (wood, the diamonds for the player): with no cell of his own to start from, the way up is one gap to walk, open or cut.
            climb.beginAnyway("Под землёй дерева нет.", owner.blockPosition());
            stage = Stage.CLIMB;
            owner.workStatus("Поднимаюсь по своей лестнице на поверхность: под землёй дерева нет.");
        } else changeWay(level);
    }

    /**
     * The same stop came again: not the chain of the last order once more, but the next way of getting on. First the stairs anew from the spot, the
     * refusals forgotten and the dangers kept; with no side for that, and at the next repeat, the way up whatever it takes, to a new mine on the surface.
     */
    private void changeWay(ServerLevel level) {
        int repeats = w.mine.stopRepeats();
        BlockPos here = CompanionExpeditionRecord.standingCell(level, owner);
        if (repeats < 1 || repeats > CompanionMineSite.STOP_WAYS || !CompanionExpeditionRecord.deep(level, w.mine, here)) return;
        dev.aicompanion.CompanionDiagnostics.event(owner.diagnostics.trace(), "stop_again", "here", here.toShortString(), "repeats", repeats, "restarts", w.mine.restarts());
        w.mine.refusalsForgotten();
        Direction side = repeats == 1 ? CompanionExpeditionRecord.cleanSide(level, w.mine, here) : null;
        if (side != null) {
            restartAt(level, here, side, 0, true);
            owner.workStatus("Снова встал на том же месте: начинаю лестницу заново отсюда, в другую сторону.");
        } else leaveForSurface(level, NO_WAY_HERE, true);
    }

    void reset() {
        dig.reset();
        climb.reset();
        lead.clear();
        CompanionChunkTicket.release(owner);
        active = hadStone = unheld = joining = joinedBelow = towardOrigin = surfaceOnly = wetTurn = false;
        floor.reset();
        ore.reset();
        cave.reset();
        retreat.reset();
        backtrack.reset();
        digOut.reset();
        wade.reset();
        supply.reset();
        bench.reset();
        stock.reset();
        fight.reset();
        digOutWhy = "";
        resurfaceWhy = homeWhy = null; homeEnding = null;
        stage = Stage.LOCATE;
        plan = null;
        route = List.of();
        stand = sealCell = null;
        dir = driftAlong = null;
        progress = stairSteps = turns = routeIndex = softFails = fresh = drift = drifts = 0;
    }

    /** The game time of the next try after a failed walk to the stairs. */
    private long walkAgain;

    void tick(ServerLevel level) {
        if (!active) return;
        CompanionChunkTicket.follow(owner);
        boolean expired = level.getGameTime() >= stepEnd;
        boolean digging = stage == Stage.DESCEND || stage == Stage.BRANCH;
        // A foe is fought before anything else is done; the time it takes is given back to the step.
        if (!expired && fight.hold(level, stage == Stage.RETREAT)) return;
        // Wounded with a mob on him, the fight has let it go for the climb: the climb starts before any other turn (the cave's, a bench's, an
        // ore's), which would else keep it from starting and leave him neither fighting nor leaving (run r20261031-d2/water: two zombies, seven
        // seconds, not a blow struck).
        if (!expired && stage != Stage.LOCATE && stage != Stage.CLIMB && stage != Stage.RETREAT && fight.fleeable()) {
            String danger = hazard.now();
            if (danger != null) { cave.abandon(); startRetreat(level, danger); return; }
        }
        // The cave looks at a breach a tick after it opens, so it must look before the timeout may end the step.
        if (expired) cave.hurry();
        boolean caveTurn = cave.tick(level, plan == null ? List.of() : plan.cells(), digging);
        if (expired && (!cave.busy() || level.getGameTime() >= stepEnd + CAVE_RESERVE)) { leave(Ending.TIMEOUT, trip.on ? CompanionExpeditionTrip.DAY : "Время вылазки вышло, остановился на месте."); return; }
        BlockPos plugged = cave.takePlugged();
        if (plugged != null && plan != null && plan.needs(plugged)) { plan.why = "дальше пещера"; plan.lasting = true; w.mine.forbid(plugged); blocked(); }
        if (caveTurn) {
            if (cave.failure() != null) end(Ending.BLOCKED, cave.failure());
            return;
        }
        if (homeEnding == null && gained() >= w.requestedCount && !cave.busy()) { if (trip.on) goHome(Ending.FOUND, ""); else end(Ending.FOUND, ""); return; }
        if (expired) return;
        // A bench he set down on a step shuts the stairs: it comes up before anything else, a retreat apart.
        if (stage != Stage.LOCATE && stage != Stage.RETREAT && bench.tick(level)) return;
        // The first tick locates the mine and then takes his hands for a craft: with a mob on him at low health the climb comes first, not ten ticks later.
        String danger = stage == Stage.CLIMB || stage == Stage.RETREAT || stage == Stage.LOCATE && !(w.mine.exists() && fight.hounded(level)) ? null : hazard.now();
        if (danger != null) { startRetreat(level, danger); return; }
        String home = stage == Stage.CLIMB || stage == Stage.RETREAT || cave.busy() || !underground() ? null : trip.home(level.getGameTime() % 20 == 0); // spec 9: after a retreat
        if (home != null) { goHome(Ending.HOME, home); return; }
        if (plan == null && digging && ore.pending() && mineOre(level, stage == Stage.BRANCH ? CompanionExpeditionOre.Mode.TUNNEL : CompanionExpeditionOre.Mode.NEAR)) return;
        if (plan == null && stage == Stage.DESCEND && stock.tick(level, stand, dir)) return;
        if (plan == null && !SURFACE.equals(w.requestedItem)) supply.craftTorches(level); // the climb out with a trip's coal: the player's, not torches
        if (plan == null && digging && level.getGameTime() >= nextLightClimb && outOfLight(level)) {
            if (trip.on) { goHome(Ending.HOME, CompanionExpeditionClimb.NO_TORCHES); return; }
            if (climbForLight()) {
                owner.workStatus("Факелы кончились, а сделать их не из чего: поднимаюсь за припасами.");
                return;
            }
            nextLightClimb = level.getGameTime() + LIGHT_CLIMB_RETRY;
            owner.workStatus(w.mine.noCoalAbove() ? "Факелы кончились, а угля наверху не было: копаю дальше в темноте." : "Факелы кончились, а пути наверх нет: копаю дальше в темноте.");
        }
        if (plan == null) supply.arm(level);
        if ((digging || stage == Stage.CHECK_NEAR || stage == Stage.WALK_DOWN) && wade.stuck(progress(), plan != null && plan.busy(owner.level().getGameTime()), plan == null && stage == Stage.BRANCH)) { w.mine.underwaterStalled(); wade.reset(); restartHere("Застрял в воде на своей лестнице."); return; }
        switch (stage) {
            case LOCATE -> locate(level);
            case CHECK_NEAR -> { if (!mineOre(level, CompanionExpeditionOre.Mode.WALK)) stage = Stage.WALK_DOWN; }
            case WALK_DOWN -> walkDown(level);
            case DESCEND -> descend();
            case BRANCH -> branch();
            case BACKTRACK -> backtrack();
            case DIG_OUT -> digOut();
            case CLIMB -> { if (climb.tick() == CompanionExpeditionClimb.Result.DONE) climbed(level); }
            case RETREAT -> { if (retreat.tick(level) == CompanionExpeditionRetreat.Result.DONE) leave(Ending.RETREAT, retreat.text()); }
        }
    }

    /** Stone from the walls where he stands, for the plugs of a cave: true while it is being cut. */
    private boolean cutStone() {
        Direction along = stage == Stage.BRANCH && floor.along() != null ? floor.along() : dir;
        return stand != null && along != null && stock.tick((ServerLevel) owner.level(), owner.blockPosition(), along);
    }

    /** The rest of the step is the climb and the rest at the entrance: the step's time and the order's deadline grow to hold them. */
    private void startRetreat(ServerLevel level, String why) {
        // A repeat danger from a cave with health to spare is not climbed away from again: he backs up the stairs and turns off.
        hazard.reset();
        boolean bareHanded = cave.bareHanded();
        boolean again = why.equals(CompanionExpeditionDanger.CAVE_DANGER) && (w.mine.retreats() >= 1 || bareHanded) && owner.getHealth() > CompanionCaveSense.HEALTH_WARY;
        CompanionExpeditionRecord.rememberMove(w.mine, stage == Stage.BRANCH ? floor.corridor : null, plan, stand, dir);
        plan = null;
        cave.close();
        lead.clear();
        backtrack.reset();
        dig.reset();
        if (again && backtrack.begin(level)) {
            // A bag without blocks says nothing of the cave: the next danger is no repeat of it.
            if (!bareHanded) w.mine.retreated();
            stage = Stage.BACKTRACK;
            owner.workStatus(bareHanded ? "Заделать пещеру нечем, поднимаюсь по лестнице и сверну в сторону." : "Пещера снова опасна, поднимаюсь по лестнице и сверну в сторону.");
            return;
        }
        // No block to plug with, no stone to cut round him and no stairs to back up (a fight took him into the cave, the mine began again
        // there): new stairs from the surface, in whole rock, instead of a stop (runs fin3-s7/void, e54-s7/water stopped so, again and again).
        // After such a cave any danger counts, fire too: a mere retreat from burning by the water of s7/void stalled at the shore (r4 05.12).
        if (bareHanded && owner.getHealth() > CompanionCaveSense.HEALTH_WARY && leaveForSurface(level, why, false)) return;
        w.mine.retreated();
        holdStep(CLIMB_TICKS + CompanionExpeditionRetreat.REST_TICKS);
        retreat.begin(why, fight.hounded(level));
        stage = Stage.RETREAT;
    }

    private boolean mineOre(ServerLevel level, CompanionExpeditionOre.Mode mode) {
        CompanionExpeditionOre.Result result = ore.step(level, mode);
        if (result == CompanionExpeditionOre.Result.FULL) leave(Ending.BLOCKED, CompanionExpeditionTrip.FULL_BAG);
        if (result == CompanionExpeditionOre.Result.DONE) floor.oreTaken();
        return result != CompanionExpeditionOre.Result.NONE;
    }

    /** True when a fight would draw him into a cave the mine has opened: see {@link CompanionExpeditionCave#shuns}. */
    boolean shuns(net.minecraft.world.entity.LivingEntity target) {
        return active && (cave.shuns(target) || fight.avoids(target, stage == Stage.RETREAT)
                || target instanceof net.minecraft.world.entity.monster.Creeper && !owner.creeperGuard.fights());
    }

    private int gained() { return trip.any ? trip.gainedAll() : trip.on ? trip.gained(kind) : w.items.countCarried(kind.drop) - startOre; }

    private void locate(ServerLevel level) {
        if (level.dimension() != Level.OVERWORLD) { end(Ending.BLOCKED, "Шахту копаю только в Верхнем мире."); return; }
        CompanionMineSite mine = w.mine;
        BlockPos here = owner.blockPosition();
        joining = joinedBelow = false;
        // Nothing to dig with and nothing to make a pickaxe of: the walk down his stairs would end at their foot with the climb back.
        // Not in a pit under the ground (a restarted mine's entrance is the pit itself): there the climb for wood is the way, and ending here would repeat for ever.
        // Nor in a cave far from the stairs: a mine begun bare-handed there ends buried in a pit (run void-5 of 20261031); below the surface a worn iron pickaxe is still a pickaxe, for ore in sight.
        boolean inPit = mine.buried() && !CompanionExpeditionRecord.underSky(level, here.above());
        boolean above = mine.exists() && here.getY() >= mine.entrance().getY() - CompanionMineSite.UNDERGROUND_DEPTH;
        if (mine.exists() && !inPit && !hadStone && !dig.hasRockTool() && (above || !dig.ironLeft(0)) && !supply.canMakePickaxe()) {
            end(Ending.SUPPLIES, CompanionExpeditionClimb.shortage(false, false) + (above ? " Копать нечем, остался наверху." : " Копать нечем, остался на месте."));
            return;
        }
        if (mine.exists()) {
            mine.verify(level, here);
            int shunned = mine.firstShunned();
            if (shunned >= 0) { sealCell = mine.stands().get(shunned).above(); mine.forbid(sealCell); mine.truncate(shunned); }
            route = new ArrayList<>();
            // On the surface with a mine started again under the ground, the way down is the way he climbed, reversed: from the entrance on the surface down to the pit.
            boolean onSurface = mine.buried() && !mine.above().isEmpty() && mine.origin() != null && here.getY() >= mine.origin().getY() - CompanionMineSite.UNDERGROUND_DEPTH && CompanionExpeditionRecord.underSky(level, here.above());
            if (onSurface) for (int i = mine.above().size() - 1; i >= 0; i--) route.add(mine.above().get(i));
            route.add(mine.entrance());
            route.addAll(mine.stands());
            routeIndex = CompanionExpeditionRecord.nearest(route, here);
            if (routeIndex < 0 && CompanionExpeditionRecord.atTunnel(mine, here)) routeIndex = route.size() - 1;
            boolean nearEntrance = here.distSqr(mine.entrance()) <= NEAR_ENTRANCE * NEAR_ENTRANCE;
            if (routeIndex < 0 && !nearEntrance && !mine.stands().isEmpty() && here.getY() < mine.entrance().getY() - CompanionMineSite.UNDERGROUND_DEPTH && !CompanionExpeditionRecord.underSky(level, here.above())) { joining = joinedBelow = true; stage = Stage.CHECK_NEAR; return; }
            if (routeIndex < 0 && onSurface) { stage = Stage.CHECK_NEAR; return; }
            if (routeIndex >= 0 || here.distSqr(mine.entrance()) <= FAR_ENTRANCE * FAR_ENTRANCE) { stage = Stage.CHECK_NEAR; return; }
        }
        // Far from the entrance and under the ground with no stairs around: a new mine starts from where he stands, as the surface is no place to choose from.
        // A buried record is no reason to start again while he stands on the surface: only under the ground is the pit the place to go on from.
        if (mine.exists() && (mine.buried() && !CompanionExpeditionRecord.underSky(level, here.above()) || here.getY() < mine.entrance().getY() - CompanionMineSite.UNDERGROUND_DEPTH && !CompanionExpeditionRecord.underSky(level, here.above()))) { restartHere("Я под землёй, а своей лестницы рядом нет."); return; }
        CompanionShaftPlan.Entrance entrance = CompanionShaftPlan.chooseEntrance(level, here, NEAR_RADIUS);
        // Afloat in a pool at the foot of a cliff (a water-filled pit), the surface is out of the search's reach from his height: higher up, the walk or the way he cuts out of the water gets him there.
        for (int up = POOL_RISE; entrance == null && owner.isInWater() && up <= MAX_POOL_RISE; up += POOL_RISE) entrance = CompanionShaftPlan.chooseEntrance(level, here.above(up), NEAR_RADIUS);
        // No spot for a new entrance here (a lake shore): the known mine is the way out, the walk to it ends in a restart at the entrance if it fails.
        if (entrance == null && mine.exists()) { stage = Stage.CHECK_NEAR; return; }
        if (entrance == null) { end(Ending.BLOCKED, "Рядом нет места для входа в шахту: нужна твёрдая земля без построек и воды."); return; }
        mine.start(entrance.feet(), entrance.direction());
        route = List.of(entrance.feet());
        routeIndex = -1;
        stage = Stage.CHECK_NEAR;
    }

    private void walkDown(ServerLevel level) {
        if (level.getGameTime() < walkAgain) return;
        if (routeIndex < 0) {
            if (wade.active()) {
                switch (wade.tick(level, route.get(joining ? route.size() - 1 : 0))) {
                    case DONE -> softFails = 0;
                    case RETRY -> walkAgain = level.getGameTime() + WALK_RETRY;
                    case WORKING -> { }
                }
                return;
            }
            // A failed search can leave him on a partial path out to the surface: the way down is then his own stairs from the entrance, not the far foot.
            if (joining && joinedBelow && !w.mine.buried() && !CompanionExpeditionRecord.belowTop((ServerLevel) owner.level(), w.mine, owner.blockPosition(), top()) && owner.getY() >= w.mine.entrance().getY() - CompanionMineSite.UNDERGROUND_DEPTH) {
                w.route.legsEnd(false);
                joining = joinedBelow = false;
                softFails = 0;
            }
            int target = joining ? route.size() - 1 : 0;
            // A search stops up to two blocks short of its goal: the last steps are his own.
            if (owner.blockPosition().distManhattan(route.get(target)) <= OWN_STEPS) {
                if (dig.reach(route.get(target))) { routeIndex = target; softFails = 0; wade.resetStairs(); }
                else if (dig.walkStuck() && wade.begin(route.get(target))) return;
                else if (dig.walkStuck() && ++softFails > SOFT_RETRIES) restartHere(joining ? "Не смог вернуться на свою лестницу." : "Не смог дойти до входа в шахту.");
                else if (dig.walkStuck()) walkAgain = level.getGameTime() + WALK_RETRY;
                return;
            }
            CompanionTravel.Step walk = w.route.legs(route.get(target), ENTRANCE_NEAR);
            if (walk == CompanionTravel.Step.NEAR) { routeIndex = target; softFails = 0; wade.resetStairs(); }
            else if (walk == CompanionTravel.Step.FAILED && wade.begin(route.get(target))) return;
            // A failed search can be a passing one (a mob in the way), and a restart gives up the whole staircase.
            else if (walk == CompanionTravel.Step.FAILED && ++softFails > SOFT_RETRIES) restartHere(joining ? "Не смог вернуться на свою лестницу." : "Не смог дойти до входа в шахту.");
            else if (walk == CompanionTravel.Step.FAILED) walkAgain = level.getGameTime() + WALK_RETRY;
            return;
        }
        if (routeIndex + 1 < route.size()) {
            if (route.get(routeIndex + 1).equals(w.mine.plug())) { plugOut.takeOut(level, hadStone); return; }
            if (dig.reach(route.get(routeIndex + 1))) routeIndex++;
            // No way round to the next step (a chamber he cut beside the stairs): back to the stairs as a whole, the search of the walk finds a stand.
            else if (dig.walkStuck()) { joining = true; routeIndex = -1; softFails = 0; }
            return;
        }
        if (sealCell != null) {
            if (backtrack.seal(level, sealCell)) sealCell = null;
            return;
        }
        stand = route.get(routeIndex);
        dir = CompanionExpeditionRecord.facing(route, w.mine);
        ore.scan = true;
        if (reachedDepth(level)) enterFloor(); else stage = Stage.DESCEND;
    }

    /** On the floor of the ore the trip lasts a game day from its start (spec 9), not the short time of the stairs. */
    private void enterFloor() {
        stage = Stage.BRANCH;
        floor.enter(owner.blockPosition());
        // Ore seen on an earlier trip with no pickaxe for it is the first thing the floor gives, once a pickaxe of his takes it (spec 7).
        BlockPos known = w.mine.unbroken.next((ServerLevel) owner.level(), owner.blockPosition(), CompanionShaftPlan.MAX_TUNNEL_CELLS, pos -> dig.hasTool(owner.level().getBlockState(pos)));
        if (known != null) ore.aim((ServerLevel) owner.level(), known);
        holdStep(begun + CompanionShaftPlan.FLOOR_TICKS - owner.level().getGameTime());
        w.deadline = Math.max(w.deadline, stepEnd + CAVE_RESERVE + 40);
    }

    /**
     * The floor of the ordered ore is reached. ponytail: the mine has one floor, at its foot; a mine already deeper than this ore's floor works the
     * floor it has, and stairs that go on down from a floor leave its corridors as worked air ({@link CompanionMineFloors}), not to be dug on.
     * Upgrade: floors to go back to, kept by their stand on the stairs (ticket 03).
     */
    private boolean reachedDepth(ServerLevel level) {
        return stand.getY() <= CompanionShaftPlan.floorFeetY(kind, level.getMinBuildHeight());
    }

    private void descend() {
        if (plan == null && drift > 0) plan = CompanionExpeditionStep.landing(w, dig, stand, dir);
        if (plan == null) {
            plan = CompanionExpeditionDetour.next(w, dig, (ServerLevel) owner.level(), stand, dir, turns < MAX_TURNS);
            if (plan == null) { startBacktrack("Дальше лестницу не прокопать: некуда свернуть"); return; }
        }
        advance();
    }

    /** The stairs end here: back up them to a stand with a side to turn off to, or start again where he stands. */
    private void startBacktrack(String why) {
        if (!backtrack.begin((ServerLevel) owner.level())) { restartHere(why + "."); return; }
        stage = Stage.BACKTRACK;
        owner.workStatus("Лестница упёрлась, поднимаюсь по ней и сверну в сторону.");
    }

    /** Liquid under the way down that a turn does not get round: a few stands back up, then a level way off to the side out from over it. */
    private boolean moveOffLiquid() {
        if (stage != Stage.DESCEND || drifts >= MAX_DRIFTS || !backtrack.beginAway((ServerLevel) owner.level(), WATER_RISE, DRIFT)) return false;
        drifts++;
        drift = 0;
        if (driftAlong == null) driftAlong = dir;
        stage = Stage.BACKTRACK;
        owner.workStatus("Под лестницей вода или лава: поднимаюсь на пару ступеней и копаю ход в сторону.");
        return true;
    }

    private void backtrack() {
        CompanionExpeditionBacktrack.Result ticked = backtrack.tick((ServerLevel) owner.level());
        switch (ticked) {
            case WORKING -> { }
            case STUCK -> restartHere("Не смог подняться по своей лестнице, чтобы свернуть в сторону.");
            case DONE -> {
                stand = backtrack.target();
                dir = backtrack.side();
                turns = softFails = 0;
                if (driftAlong != null) drift = DRIFT;
                plan = CompanionExpeditionStep.landing(w, dig, stand, dir);
                stage = Stage.DESCEND;
            }
        }
    }

    /** The stairs are lost: the mine starts again where he stands, if the ground there allows and the restarts are not used up. */
    private void restartHere(String why) {
        ServerLevel level = (ServerLevel) owner.level();
        BlockPos here = CompanionExpeditionRecord.standingCell(level, owner);
        Direction side = CompanionExpeditionRecord.restartSide(level, w.mine, here);
        if (side == null) {
            CompanionExpeditionRecord.Shore shore = CompanionExpeditionRecord.shore(level, w.mine, here);
            if (shore != null) {
                restartAt(level, shore.cell(), shore.side(), -1);
                joining = false;
                owner.workStatus("Я в воде, выбираюсь на берег и начну шахту там.");
                return;
            }
            restartAtOrigin(level, CompanionExpeditionRecord.inWater(level, here) ? "Я в подземном озере, берега не нашёл." : why);
            return;
        }
        restartAt(level, here, side, 0);
        owner.workStatus("Потерял свою лестницу, начинаю шахту заново отсюда.");
    }

    /** No side is left where he stands: back to the entrance on the surface, once, to begin stairs to a side not tried from it. */
    private void restartAtOrigin(ServerLevel level, String why) {
        // A walk to the entrance that failed once is not tried again through yet another restart: the order ends instead of burning them all.
        Direction side = towardOrigin || !CompanionExpeditionRecord.originNear(w.mine, FAR_ENTRANCE) ? null : CompanionExpeditionRecord.originSide(level, w.mine);
        if (side == null) {
            if (startDigOut()) digOutWhy = why;
            else if (!leaveForSurface(level, why, false)) end(Ending.BLOCKED, why);
            return;
        }
        towardOrigin = true;
        restartAt(level, w.mine.origin(), side, -1);
        joining = false;
        owner.workStatus("Здесь не свернуть, возвращаюсь ко входу и начну лестницу в другую сторону.");
    }

    /**
     * Nothing left to restart from under the ground: up the recorded way to the surface, where a mine starts at an entrance of the ground there.
     * False when there is no way up or the surface starts are used up; on the surface already, the new mine starts at once.
     * {@code anyway}: a stop that came again, with no recorded way the whole way to the entrance is opened or cut.
     */
    private boolean leaveForSurface(ServerLevel level, String why, boolean anyway) {
        CompanionMineSite mine = w.mine;
        if (!mine.exists() || mine.origin() == null || fresh >= MAX_FRESH) return false;
        if (owner.getY() >= mine.origin().getY() - CompanionMineSite.UNDERGROUND_DEPTH) return startOnSurface(level);
        if (noWayUp()) return false;
        if (anyway) climb.beginAnyway(why, owner.blockPosition());
        else climb.begin(why, owner.blockPosition());
        if (!climb.walking()) { climb.reset(); return false; }
        resurfaceWhy = why;
        dropPlan();
        climbTime();
        stage = Stage.CLIMB;
        owner.workStatus("Ни свернуть, ни начать заново здесь не выходит, поднимаюсь по своей лестнице к поверхности.");
        return true;
    }

    private BlockPos top() { return w.mine.origin() != null ? w.mine.origin() : w.mine.entrance(); }

    private boolean noWayUp() { return w.mine.exists() && noWayUpFrom != null && noWayUpFrom.equals(top()); }

    private void climbed(ServerLevel level) {
        // A climb that ended closed, still under the ground, is no way up: the next lack of light digs on instead of walking into the same trap.
        if (!CompanionExpeditionRecord.belowTop(level, w.mine, owner.blockPosition(), top())) noWayUpFrom = null;
        else if (climb.text().contains(CompanionExpeditionClimb.CLOSED)) noWayUpFrom = top().immutable();
        if (homeEnding != null) { end(homeEnding, homeWhy); return; }
        if (surfaceOnly) {
            if (CompanionFacts.of(owner).belowMine()) end(Ending.BLOCKED, climb.text());
            else end(Ending.FOUND, "Поднялся на поверхность.");
            return;
        }
        if (resurfaceWhy == null) { end(Ending.SUPPLIES, climb.text()); return; }
        String why = resurfaceWhy;
        resurfaceWhy = null;
        if (!startOnSurface(level)) end(Ending.BLOCKED, CompanionExpeditionRecord.deep(level, w.mine, owner.blockPosition()) ? climb.text() : why);
    }

    /** On the surface with the old entrance out of reach: the mine begins at another entrance near him, on a side not tried from the first one. */
    private boolean startOnSurface(ServerLevel level) {
        CompanionMineSite mine = w.mine;
        BlockPos here = owner.blockPosition();
        // Open ground below the entrance is the surface too, as the climb that brought him there counts it.
        if (fresh >= MAX_FRESH || mine.origin() == null || here.getY() < mine.origin().getY() - CompanionMineSite.UNDERGROUND_DEPTH
                && !CompanionExpeditionClimb.surface(level, mine, CompanionExpeditionRecord.standingCell(level, owner))) return false;
        CompanionShaftPlan.Entrance entrance = CompanionShaftPlan.chooseEntrance(level, here, NEAR_RADIUS);
        if (entrance == null) return false;
        Direction side = entrance.direction();
        if (entrance.feet().equals(mine.origin())) {
            for (Direction d : Direction.Plane.HORIZONTAL) {
                if (mine.originTried(d) || CompanionShaftPlan.assessStep(level, entrance.feet(), d, mine.seals(), mine.avoid()).kind() == CompanionShaftPlan.Kind.BLOCKED) continue;
                side = d;
                break;
            }
        }
        fresh++;
        restartAt(level, entrance.feet(), side, -1);
        mine.buried(false);
        joining = false;
        owner.workStatus("Ко входу не пройти, начинаю шахту в другом месте на поверхности.");
        return true;
    }

    /** No side and no way to the entrance: the last restart, past the cap, here or, if his own plugs wall him in, below the ring he digs out of. */
    private boolean startDigOut() {
        if (!digOut.begin()) return false;
        dropPlan();
        stage = Stage.DIG_OUT;
        owner.workStatus("Ко входу не пройти и свернуть некуда, пробую начать шахту заново, если надо, прокопав выход вниз.");
        return true;
    }

    private void digOut() {
        ServerLevel level = (ServerLevel) owner.level();
        CompanionExpeditionDigOut.Result ticked = digOut.tick(level);
        switch (ticked) {
            case WORKING -> { }
            case STUCK -> { if (!leaveForSurface(level, digOutWhy, false)) end(Ending.BLOCKED, digOutWhy); }
            case DONE -> {
                restartAt(level, digOut.at(), digOut.side(), 0);
                owner.workStatus("Потерял свою лестницу, начинаю шахту заново отсюда.");
            }
        }
    }

    private void dropPlan() {
        plan = null;
        sealCell = null;
        lead.clear();
        backtrack.reset();
        dig.reset();
    }

    private void restartAt(ServerLevel level, BlockPos at, Direction side, int index) { restartAt(level, at, side, index, false); }

    private void restartAt(ServerLevel level, BlockPos at, Direction side, int index, boolean keepCaves) {
        dropPlan();
        w.mine.restart(at, side, keepCaves);
        w.mine.buried(!CompanionExpeditionRecord.underSky(level, at.above()));
        route = new ArrayList<>(List.of(at));
        routeIndex = index;
        // New stairs owe nothing to a way off liquid of the old ones (its landings left, its direction).
        floor.reset();
        driftAlong = null;
        turns = softFails = drift = 0;
        wetTurn = false;
        stage = Stage.CHECK_NEAR;
    }

    private void branch() {
        if (plan == null) {
            if (floor.corridor == null && !startTunnel()) return;
            plan = floor.next();
            if (plan == null) return;
        }
        advance();
    }

    /** The next direction from the stairs' foot; the way back is skipped, it would break through the step above. */
    private boolean startTunnel() {
        List<Direction> order = CompanionShaftPlan.tunnelOrder(dir);
        int used = w.mine.tunnels().size();
        if (used >= order.size() - 1) {
            CompanionExpeditionRecord.Base base = CompanionExpeditionRecord.moveBase(w.mine, floor.atFoot);
            if (base == null) { startBacktrack("Все тоннели от лестницы пройдены" + (floor.why.isEmpty() ? "" : " (" + floor.why + ")")); return false; }
            dir = base.direction();
            order = CompanionShaftPlan.tunnelOrder(dir);
            used = 0;
            lead.set(base.path(), 0);
            owner.workStatus("Все тоннели пройдены, переношу начало тоннелей на конец длинного.");
        } else if (used > 0 && !floor.atFoot) floor.walkToFoot(owner.blockPosition());
        floor.begin(order.get(used));
        return true;
    }

    private void advance() {
        switch (plan.tick((ServerLevel) owner.level())) {
            case WORKING -> { }
            case DONE -> arrived();
            case BLOCKED -> blocked();
            case NO_TOOL -> {
                plan = null;
                if (dig.reserved) { owner.workStatus(CompanionExpeditionClimb.LAST_PICKAXE); climbForSupplies(CompanionExpeditionClimb.LAST_PICKAXE); return; }
                if (!dig.lackedOre && supply.craftStonePickaxe()) return;
                // Normally the iron one is kept for ore and he goes up for supplies; from a mine started under the ground with no cells of the way up in the record there is no way up,
                // a step that began without a stone pickaxe has been up for them already: the way back down with nothing new is no use; and from a tunnel at the foot the climb costs more than the wear.
                if (!dig.lackedOre && !dig.ironForRock && (w.mine.buried() && w.mine.above().isEmpty() || !hadStone || stage == Stage.BRANCH || supply.stuckCrafting()) && dig.spareIron()) { dig.ironForRock = true; return; }
                // A diamond in sight is worth the last wear of the iron pickaxe: the wear kept for ore is for this very ore, and the way up needs none but the staircase out of a pit.
                int last = DIAMOND_IRON + CompanionExpeditionClimb.cutWear(w.mine);
                if (!dig.lackedOre && !dig.ironForRock && dig.ironLeft(last) && dig.oreInSight((ServerLevel) owner.level(), kind, DIAMOND_SIGHT)) { dig.ironForRock(last); return; }
                // A pit under the ground has no supplies above it, and its entrance leads nowhere: wood and stone are at the first entrance on the surface.
                ServerLevel level = (ServerLevel) owner.level();
                if (!trip.on && !dig.lackedOre && !towardOrigin && w.mine.buried() && CompanionExpeditionRecord.originNear(w.mine, FAR_ENTRANCE) && CompanionExpeditionRecord.originSide(level, w.mine) != null) {
                    restartAtOrigin(level, CompanionExpeditionClimb.shortage(false, hadStone));
                    return;
                }
                climbForSupplies(CompanionExpeditionClimb.shortage(dig.lackedOre, hadStone));
            }
            case FULL -> leave(Ending.BLOCKED, CompanionExpeditionTrip.FULL_BAG);
        }
    }

    private void arrived() {
        CompanionExpeditionStep done = plan;
        plan = null;
        progress++;
        softFails = 0;
        supply.forgiveFailedCrafts();
        // The iron pickaxe digging the rock never runs out of a tool, so the stone one that failed for want of room is tried again on each new stand.
        if (dig.ironForRock && w.items.countCarried(Items.STONE_PICKAXE) == 0 && supply.canMakePickaxe() && supply.craftStonePickaxe()) dig.keepIron();
        ore.scan = true;
        switch (done.kind) {
            case STAIR -> {
                stand = done.to;
                w.mine.reached(stand);
                stairSteps++;
                wetTurn = false;
                owner.workStatus("Спускаюсь по лестнице: ступень " + stairSteps + ", ноги на высоте " + stand.getY() + ".");
                if (reachedDepth((ServerLevel) owner.level())) enterFloor();
            }
            case LANDING -> {
                dir = done.turn;
                stand = done.to;
                w.mine.reached(stand);
                if (drift > 0) {
                    owner.workStatus("Копаю ход в сторону: прошёл " + (DRIFT - drift + 1) + " из " + DRIFT + ".");
                    if (--drift == 0) { dir = driftAlong; driftAlong = null; }
                    return;
                }
                turns++;
                owner.workStatus("Лестницу пришлось повернуть на " + CompanionExpeditionReport.name(dir) + ".");
            }
            case TUNNEL -> floor.arrived(done);
        }
    }

    private void blocked() {
        CompanionExpeditionStep failed = plan;
        plan = null;
        // Liquid a turn gets round (a pocket by the step) costs a landing, as before; met on that landing or right after it, it lies under the stairs.
        boolean wet = failed.kind != CompanionExpeditionStep.Kind.TUNNEL && failed.liquid;
        if (wet && (wetTurn || failed.kind == CompanionExpeditionStep.Kind.LANDING) && moveOffLiquid()) return;
        wetTurn |= wet;
        // A way off liquid that meets rock it cannot pass ends where it is: the stairs go on from there in their own direction.
        if (drift > 0 && failed.lasting) { drift = 0; dir = driftAlong; driftAlong = null; return; }
        switch (failed.kind) {
            case STAIR -> {
                if (!failed.lasting && ++softFails <= SOFT_RETRIES) return;
                if (failed.lasting) w.mine.refuse(stand, dir);
                if (failed.lost) { restartHere("Потерял свою лестницу: " + failed.why + "."); return; }
                Direction side = turns >= MAX_TURNS ? null : CompanionShaftPlan.chooseTurn((ServerLevel) owner.level(), stand, dir, w.mine.seals(), w.mine.avoid());
                if (side == null) startBacktrack("Дальше лестницу не прокопать: " + failed.why);
                else plan = CompanionExpeditionStep.landing(w, dig, stand, side);
            }
            case LANDING -> {
                if (!failed.lasting && ++softFails <= SOFT_RETRIES) { plan = CompanionExpeditionStep.landing(w, dig, failed.from, failed.turn); return; }
                if (failed.lost) { restartHere("Потерял свою лестницу: " + failed.why + "."); return; }
                if (!failed.lasting) { startBacktrack("Свернуть в сторону тоже не вышло: " + failed.why); return; }
                w.mine.refuse(failed.from, failed.turn);
                Direction side = turns >= MAX_TURNS ? null : CompanionShaftPlan.chooseTurn((ServerLevel) owner.level(), failed.from, dir, w.mine.seals(), w.mine.avoid());
                if (side == null) startBacktrack("Свернуть в сторону тоже не вышло: " + failed.why);
                else plan = CompanionExpeditionStep.landing(w, dig, failed.from, side);
            }
            case TUNNEL -> floor.blocked(failed);
        }
    }

    /** Underground in the dark with no torch and nothing to make one of: the next stretch would be dug unlit, so the way up for supplies is taken. */
    private boolean outOfLight(ServerLevel level) {
        return w.items.countCarried(Items.TORCH) == 0 && underground() && !supply.canMakeTorch() && owner.lighting().dark(level);
    }

    /** A trip ends at home by his stairs (spec 9): up first, then the end; with no way up, where he stands. Any other step ends in place, as {@code other}. */
    private void leave(Ending other, String why) { if (trip.on) goHome(Ending.HOME, why); else end(other, why); }
    private void goHome(Ending ending, String why) {
        if (homeEnding == null && underground() && !noWayUp()) {
            climb.begin(why.isEmpty() ? "Набрал, сколько нужно." : why, owner.blockPosition());
            if (climb.walking()) { homeEnding = ending; homeWhy = why; dropPlan(); climbTime(); stage = Stage.CLIMB; return; }
            climb.reset();
        }
        end(ending, why);
    }

    private void climbForSupplies(String why) {
        if (trip.on) { goHome(Ending.HOME, why); return; }
        climbTime();
        stage = Stage.CLIMB;
        resurfaceWhy = null;
        climb.begin(why, owner.blockPosition());
    }

    /** The way up for light is only taken when the climb can really start; with none he digs on, and the way is looked for again after a while; nor when the surface had no coal the last time he looked: there is no light to fetch up there. */
    private boolean climbForLight() {
        if (noWayUp() || w.mine.noCoalAbove()) return false;
        climb.begin(CompanionExpeditionClimb.NO_TORCHES, owner.blockPosition());
        if (!climb.walking()) { climb.reset(); return false; }
        climbTime();
        stage = Stage.CLIMB;
        resurfaceWhy = null;
        return true;
    }

    private void end(Ending ending, String why) {
        dig.flush();
        if (ending == Ending.FOUND) w.mine.retreatsForgotten();
        boolean home = ending == Ending.HOME || ending == Ending.FOUND;
        if (trip.on) trip.ended(owner.activeWorkId(), home, ending == Ending.FOUND ? "набрал, сколько нужно." : why);
        String tripReport = trip.on ? trip.report(ending == Ending.FOUND, why, kind, ore.unbrokenSeen) : null;
        w.finish(CompanionExpeditionEnd.result(ending, gained() > 0, finish.text(ending, why, kind, gained(), stairSteps, cave.notes(), !trip.on && ore.missedOrdered, unheld, surfaceOnly, tripReport)));
    }
}
