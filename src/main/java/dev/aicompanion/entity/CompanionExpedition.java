package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Items;

import java.util.List;

/**
 * The mine expedition of one work order: finds or reuses the entrance, walks down his own staircase, digs on down to diamond
 * depth, then 2x2 tunnels, and mines the ore he sees on the way. Every break, step and torch is a real one on the server tick;
 * it ends honestly with what was found, why it stopped and what is left undone.
 */
final class CompanionExpedition {
    enum Ending { FOUND, SUPPLIES, BLOCKED, TIMEOUT, RETREAT }

    /** Extra time past the step's end for a cave episode under way to close its breach; a reserve used up ends the step anyway. */
    private static final int CAVE_RESERVE = 20 * 60;
    /** The most time the creeper guard may add to one step: a creeper that never leaves cannot hold the step open for ever. */
    private static final int GUARD_RESERVE = 20 * 120;
    private static final int STEP_TICKS = 20 * 540, LIGHT_CLIMB_RETRY = 600;
    private static final int SOFT_RETRIES = 3, WALK_RETRY = 40, CLIMB_TICKS = 20 * 120, MAX_FRESH = 2;
    static final int OWN_STEPS = 4, MAX_TURNS = 8, FAR_ENTRANCE = 64;
    /** Liquid under the way down: this many stands back up, a level way this long off to the side, at most this many times a step. */
    private static final int WATER_RISE = 4, DRIFT = 16, MAX_DRIFTS = 3;
    /** Within this many blocks of the entrance he walks down his own stairs from it instead of searching a route to their far bottom. */
    static final int NEAR_ENTRANCE = 16;
    /** Wear of the iron pickaxe kept for the diamond itself, and how near a diamond in sight must be to spend the rest on rock. */
    static final int DIAMOND_IRON = 4, DIAMOND_SIGHT = 8;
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
    private final CompanionExpeditionSurvey survey;
    private final CompanionExpeditionFight fight;
    private final ExpeditionStage.Context context;
    private List<BlockPos> route = List.of();
    private CompanionExpeditionStep plan;
    private ExpeditionStage stage = ExpeditionStage.LOCATE;
    private boolean active, hadStone, unheld, joining, atFoot, towardOrigin, surfaceOnly, wetTurn;
    private long stepEnd, nextLightClimb;
    /** The surface entrance of the mine whose way up ended closed: kept over the steps (not cleared by {@link #reset}) until a climb gets out, so only a stop that came again climbs into the same trap. */
    private BlockPos noWayUpFrom;
    /** The walk to the stairs' foot began under the ground off the stairs, so surfacing on the way is no arrival at them. */
    private boolean joinedBelow;
    private long credited;
    private int startDiamonds;
    private int progress, stairSteps, turns, routeIndex, softFails, fresh;
    /** Landings left of the level way off from liquid under the stairs, and how many such ways this step has dug ({@link #wetTurn}: the last turn was for liquid). */
    private int drift, drifts;
    private BlockPos stand, head, sealCell;
    /** The stairs' own direction while a way off liquid runs to a side: they go on in it once that way ends. */
    private Direction dir, tunnel, driftAlong;
    private String tunnelWhy = "", digOutWhy = "", resurfaceWhy;

    CompanionExpedition(CompanionWork w) {
        this.w = w;
        this.owner = w.owner;
        this.dig = new CompanionExpeditionDig(w);
        this.supply = new CompanionExpeditionSupply(w, dig);
        this.plugOut = new CompanionExpeditionPlugOut(w, dig, supply, this::end);
        this.wade = new CompanionExpeditionWade(w, dig, supply, this::end, this::restartHere);
        this.climb = new CompanionExpeditionClimb(w, dig, supply);
        this.lead = new CompanionExpeditionWalk(dig).sealingLiquid(w);
        this.ore = new CompanionExpeditionOre(w, dig);
        this.cave = new CompanionExpeditionCave(w, dig, ore, () -> CompanionExpeditionOre.enough(w, gained()), this::cutStone);
        this.fight = new CompanionExpeditionFight(w);
        this.hazard = new CompanionExpeditionDanger(owner, cave, fight);
        this.retreat = new CompanionExpeditionRetreat(w, dig);
        this.backtrack = new CompanionExpeditionBacktrack(w, dig);
        this.digOut = new CompanionExpeditionDigOut(w, dig);
        this.bench = new CompanionExpeditionBench(w);
        this.stock = new CompanionExpeditionStock(w, dig);
        this.survey = new CompanionExpeditionSurvey(owner);
        this.context = new ExpeditionContext();
    }

    CompanionExpeditionDig dig() { return dig; }
    CompanionExpeditionCave cave() { return cave; }
    CompanionExpeditionRetreat retreat() { return retreat; }
    CompanionExpeditionFight fight() { return fight; }

    /** Diamonds taken out of the bag by hand or handed over: the step counts what it dug, so these are not counted as found. */
    void diamondsTaken(int counted) { startDiamonds -= counted; }

    /** What the stall watchdog sees move: blocks broken, steps finished, plugs placed in a cave, health regained while resting. */
    int progress() { return progress + dig.broken + dig.walked + lead.sealed() + cave.progress() + bench.progress() + stock.progress() + supply.progress() + stage.progressContribution(context); }

    boolean active() { return active; }

    /** The retreat is under way: the climb and the rest at the entrance, where health is got back. */
    boolean retreating() { return active && stage.retreat(); }
    boolean climbing() { return active && stage.climb(); }

    /** The retreat is still on the move up: a foe slower than he is left behind, not fought. */
    boolean fleeing() { return retreating() && retreat.leaving(); }

    String stageName() { return active ? stage.name() : ""; }

    String cavePhase() { return active ? cave.phaseName() : ""; }

    void expireStep(ServerLevel level) { stepEnd = level.getGameTime(); }

    long stepEnd() { return stepEnd; }

    /** The climb is cutting its way out of rock: the self-rescue may work. */
    boolean cuttingOut() { return active && stage.cuttingOut(context); }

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
        stepEnd = level.getGameTime() + STEP_TICKS;
        credited = 0;
        w.deadline = stepEnd + CAVE_RESERVE + 40;
        startDiamonds = w.items.countCarried(Items.DIAMOND);
        hadStone = w.items.countCarried(Items.STONE_PICKAXE) > 0;
        w.mine.newStep(level.getGameTime());
        unheld = !CompanionChunkTicket.hold(owner);
        if (unheld) owner.workStatus("Не смог удержать чанки вокруг шахты загруженными: если уйти далеко, могу встать.");
        if (SURFACE.equals(w.requestedItem)) {
            surfaceOnly = true;
            // The surface is needed (wood, the diamonds for the player): with no cell of his own to start from, the way up is one gap to walk, open or cut.
            climb.beginAnyway("Поднимаюсь на поверхность.", owner.blockPosition());
            stage = ExpeditionStage.CLIMB;
            owner.workStatus("Поднимаюсь по своей лестнице на поверхность.");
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

    String leftOpen() { return cave.leftOpen(); }

    void reset() {
        cave.remember(); dig.reset();
        climb.reset();
        lead.clear();
        CompanionChunkTicket.release(owner);
        active = hadStone = unheld = joining = joinedBelow = atFoot = towardOrigin = surfaceOnly = wetTurn = false;
        ore.reset();
        cave.reset();
        retreat.reset();
        backtrack.reset();
        digOut.reset();
        wade.reset();
        survey.reset();
        supply.reset();
        bench.reset();
        stock.reset();
        fight.reset();
        tunnelWhy = digOutWhy = "";
        resurfaceWhy = null;
        stage = ExpeditionStage.LOCATE;
        plan = null;
        route = List.of();
        stand = head = sealCell = null;
        dir = tunnel = driftAlong = null;
        progress = stairSteps = turns = routeIndex = softFails = fresh = drift = drifts = 0;
    }

    /** The game time of the next try after a failed walk to the stairs. */
    private long walkAgain;

    void tick(ServerLevel level) {
        if (!active) return;
        CompanionChunkTicket.follow(owner);
        boolean expired = level.getGameTime() >= stepEnd;
        boolean digging = stage.digging();
        // A foe is fought before anything else is done; the time it takes is given back to the step.
        if (!expired && fight.hold(level, stage.retreat())) return;
        // Wounded with a mob on him, the fight has let it go for the climb: the climb starts before any other turn (the cave's, a bench's, an
        // ore's), which would else keep it from starting and leave him neither fighting nor leaving (run r20261031-d2/water: two zombies, seven
        // seconds, not a blow struck). CompanionHighGround.retreatDue repeats this rule: change both.
        if (!expired && stage.fleesOnFight() && fight.fleeable()) {
            String danger = hazard.now();
            if (danger != null) { cave.abandon(); startRetreat(level, danger); return; }
        }
        // The cave looks at a breach a tick after it opens, so it must look before the timeout may end the step.
        if (expired) cave.hurry();
        boolean caveTurn = cave.tick(level, plan == null ? List.of() : plan.cells(), digging, digging || stage.walkDown());
        if (expired && (!cave.busy() || level.getGameTime() >= stepEnd + CAVE_RESERVE)) { end(Ending.TIMEOUT, "Время вылазки вышло, остановился на месте."); return; }
        BlockPos plugged = cave.takePlugged();
        if (plugged != null && plan != null && plan.needs(plugged)) { plan.why = "дальше пещера"; plan.lasting = true; w.mine.forbid(plugged); blocked(); }
        if (caveTurn) {
            if (cave.failure() != null) end(Ending.BLOCKED, cave.failure());
            return;
        }
        if (CompanionExpeditionOre.enough(w, gained()) && !cave.busy()) { end(Ending.FOUND, ""); return; }
        if (expired) return;
        // A bench he set down on a step shuts the stairs: it comes up before anything else, a retreat apart.
        if (stage.benchAllowed() && bench.tick(level)) return;
        // The first tick locates the mine and then takes his hands for a craft: with a mob on him at low health the climb comes first, not ten ticks later.
        String danger = stage.checksHazard(level, context) ? hazard.now() : null;
        if (danger != null) { startRetreat(level, danger); return; }
        if (plan == null && digging && ore.pending() && mineOre(level, stage.oreMode())) return;
        if (plan == null && stage.shapesStock() && stock.tick(level, stand, dir, List.of())) return;
        if (plan == null && (digging || stage.climb() && climb.cutsStairs()) && supply.restockPickaxe()) return;
        if (plan == null) supply.craftTorches(level);
        if (plan == null && digging && level.getGameTime() >= nextLightClimb && outOfLight(level)) {
            if (climbForLight()) {
                owner.workStatus("Факелы кончились, а сделать их не из чего: поднимаюсь за припасами.");
                return;
            }
            nextLightClimb = level.getGameTime() + LIGHT_CLIMB_RETRY;
            owner.workStatus(w.mine.noCoalAbove() ? "Факелы кончились, а угля наверху не было: копаю дальше в темноте." : "Факелы кончились, а пути наверх нет: копаю дальше в темноте.");
        }
        if (plan == null) supply.arm(level);
        if (stage.wades() && wade.stuck(progress(), plan != null && plan.busy(owner.level().getGameTime()), plan == null && stage.branch())) { w.mine.underwaterStalled(); wade.reset(); restartHere("Застрял в воде на своей лестнице."); return; }
        stage.tick(context, level);
    }

    /** Stone from the walls where he stands, for the plugs of a cave: true while it is being cut. */
    private boolean cutStone() {
        Direction along = stage.cuttingDirection(context);
        return stock.tick((ServerLevel) owner.level(), owner.blockPosition(), along, plan == null ? List.of() : plan.cells());
    }

    /** The rest of the step is the climb and the rest at the entrance: the step's time and the order's deadline grow to hold them. */
    private void startRetreat(ServerLevel level, String why) {
        // A repeat danger from a cave with health to spare is not climbed away from again: he backs up the stairs and turns off.
        hazard.reset();
        boolean bareHanded = cave.bareHanded();
        boolean again = why.equals(CompanionExpeditionDanger.CAVE_DANGER) && (w.mine.retreats() >= 1 || bareHanded) && owner.getHealth() > CompanionCaveSense.HEALTH_WARY;
        CompanionExpeditionRecord.rememberMove(w.mine, stage.moveTunnel(context), plan, stand, dir);
        plan = null;
        cave.close();
        lead.clear();
        backtrack.reset();
        dig.reset();
        if (again && backtrack.begin(level)) {
            // A bag without blocks says nothing of the cave: the next danger is no repeat of it.
            if (!bareHanded) w.mine.retreated();
            stage = ExpeditionStage.BACKTRACK;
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
        stage = ExpeditionStage.RETREAT;
    }

    private boolean mineOre(ServerLevel level, CompanionExpeditionOre.Mode mode) {
        CompanionExpeditionOre.Result result = ore.step(level, mode);
        if (result == CompanionExpeditionOre.Result.FULL) end(Ending.BLOCKED, CompanionExpeditionDig.BAG_FULL);
        return result != CompanionExpeditionOre.Result.NONE;
    }

    /** True when a fight would draw him into a cave the mine has opened: see {@link CompanionExpeditionCave#shuns}. */
    boolean shuns(net.minecraft.world.entity.LivingEntity target) {
        return active && stage.shuns(context, target);
    }

    private int gained() { return w.items.countCarried(Items.DIAMOND) - startDiamonds; }

    private boolean reachedDepth(ServerLevel level) {
        return stand.getY() <= CompanionExpeditionIron.depth(w, level);
    }

    /** The stairs end here: back up them to a stand with a side to turn off to, or start again where he stands. */
    private void startBacktrack(String why) {
        if (!backtrack.begin((ServerLevel) owner.level())) { restartHere(why + "."); return; }
        stage = ExpeditionStage.BACKTRACK;
        owner.workStatus("Лестница упёрлась, поднимаюсь по ней и сверну в сторону.");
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
            if (CompanionExpeditionRecord.deep(level, w.mine, here)) w.mine.deadEnd(here); restartAtOrigin(level, CompanionExpeditionRecord.inWater(level, here) ? "Я в подземном озере, берега не нашёл." : why);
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
     * {@code anyway}: a stop that came again, with no recorded way the whole way to the entrance is opened or cut, and a climb that ended closed is no reason not to try: it may have been elsewhere.
     */
    private boolean leaveForSurface(ServerLevel level, String why, boolean anyway) {
        CompanionMineSite mine = w.mine;
        if (!mine.exists() || mine.origin() == null || fresh >= MAX_FRESH) return false;
        if (owner.getY() >= mine.origin().getY() - CompanionMineSite.UNDERGROUND_DEPTH) return startOnSurface(level, false);
        if (!anyway && noWayUp()) return false;
        if (anyway) climb.beginAnyway(why, owner.blockPosition());
        else climb.begin(why, owner.blockPosition());
        if (!climb.walking()) { climb.reset(); return false; }
        resurfaceWhy = why;
        dropPlan();
        climbTime();
        stage = ExpeditionStage.CLIMB;
        owner.workStatus("Ни свернуть, ни начать заново здесь не выходит, поднимаюсь по своей лестнице к поверхности.");
        return true;
    }

    private BlockPos top() { return w.mine.origin() != null ? w.mine.origin() : w.mine.entrance(); }

    private boolean noWayUp() { return w.mine.exists() && noWayUpFrom != null && noWayUpFrom.equals(top()); }

    private void climbed(ServerLevel level) {
        // A climb that ended closed, still under the ground, is no way up: the next lack of light digs on instead of walking into the same trap.
        if (!CompanionExpeditionRecord.belowTop(level, w.mine, owner.blockPosition(), top())) noWayUpFrom = null;
        else if (climb.text().contains(CompanionExpeditionClimb.CLOSED)) noWayUpFrom = top().immutable();
        if (surfaceOnly) {
            if (CompanionFacts.of(owner).belowMine()) end(Ending.BLOCKED, climb.text());
            else end(Ending.FOUND, "Поднялся на поверхность.");
            return;
        }
        if (resurfaceWhy == null) { end(Ending.SUPPLIES, climb.text()); return; }
        String why = resurfaceWhy;
        resurfaceWhy = null;
        if (!startOnSurface(level, true)) end(Ending.BLOCKED, CompanionExpeditionRecord.deep(level, w.mine, owner.blockPosition()) ? climb.text() : why);
    }

    /** On the surface with the old entrance out of reach: the mine begins at another entrance near him, on a side not tried from the first one. */
    private boolean startOnSurface(ServerLevel level, boolean lookFarther) {
        CompanionMineSite mine = w.mine;
        BlockPos here = owner.blockPosition();
        // Open ground below the entrance is the surface too, as the climb that brought him there counts it.
        if (fresh >= MAX_FRESH || mine.origin() == null || here.getY() < mine.origin().getY() - CompanionMineSite.UNDERGROUND_DEPTH
                && !CompanionExpeditionClimb.surface(level, mine, CompanionExpeditionRecord.standingCell(level, owner))) return false;
        CompanionShaftPlan.Entrance entrance = CompanionShaftPlan.chooseEntrance(level, here, CompanionExpeditionSurvey.NEAR_RADIUS);
        if (entrance == null) { if (!lookFarther || !survey.lookFrom(level, here)) return false; dropPlan(); tunnel = driftAlong = null; turns = softFails = drift = 0; wetTurn = false; fresh++; stage = ExpeditionStage.LOCATE; return true; }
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
        stage = ExpeditionStage.DIG_OUT;
        owner.workStatus("Ко входу не пройти и свернуть некуда, пробую начать шахту заново, если надо, прокопав выход вниз.");
        return true;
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
        cave.restarting(at); w.mine.restart(at, side, keepCaves);
        w.mine.buried(!CompanionExpeditionRecord.underSky(level, at.above()));
        route = List.of(at);
        routeIndex = index;
        // New stairs owe nothing to a way off liquid of the old ones (its landings left, its direction).
        tunnel = driftAlong = null;
        turns = softFails = drift = 0;
        wetTurn = false;
        stage = ExpeditionStage.CHECK_NEAR;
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
                if (!dig.lackedOre && !dig.ironForRock && (w.mine.buried() && w.mine.above().isEmpty() || !hadStone || stage.branch() || supply.stuckCrafting()) && dig.spareIron()) { dig.ironForRock = true; return; }
                // A diamond in sight is worth the last wear of the iron pickaxe: the wear kept for ore is for this very ore, and the way up needs none but the staircase out of a pit.
                int last = DIAMOND_IRON + CompanionExpeditionClimb.cutWear(w.mine);
                if (!dig.lackedOre && !dig.ironForRock && dig.ironLeft(last) && dig.diamondInSight((ServerLevel) owner.level(), DIAMOND_SIGHT)) { dig.ironForRock(last); return; }
                // A pit under the ground has no supplies above it, and its entrance leads nowhere: wood and stone are at the first entrance on the surface.
                ServerLevel level = (ServerLevel) owner.level();
                if (!dig.lackedOre && !towardOrigin && w.mine.buried() && CompanionExpeditionRecord.originNear(w.mine, FAR_ENTRANCE) && CompanionExpeditionRecord.originSide(level, w.mine) != null) {
                    restartAtOrigin(level, CompanionExpeditionClimb.shortage(dig, false, hadStone));
                    return;
                }
                climbForSupplies(CompanionExpeditionClimb.shortage(dig, dig.lackedOre, hadStone));
            }
            case FULL -> end(Ending.BLOCKED, CompanionExpeditionDig.BAG_FULL);
        }
    }

    private void arrived() {
        CompanionExpeditionStep done = plan;
        plan = null;
        progress++;
        softFails = 0;
        supply.forgiveFailedCrafts();
        ore.scan = true;
        switch (done.kind) {
            case STAIR -> {
                stand = done.to;
                w.mine.reached(stand);
                stairSteps++;
                wetTurn = false;
                owner.workStatus("Спускаюсь по лестнице: ступень " + stairSteps + ", ноги на высоте " + stand.getY() + ".");
                if (reachedDepth((ServerLevel) owner.level())) enterBranchStage();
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
            case TUNNEL -> {
                w.mine.extendTunnel();
                head = done.to;
                owner.workStatus("Копаю тоннель на " + CompanionExpeditionReport.name(tunnel) + ", прошёл " + w.mine.tunnels().get(w.mine.tunnels().size() - 1).length() + ".");
            }
        }
    }

    private void blocked() {
        CompanionExpeditionStep failed = plan;
        plan = null;
        // Liquid a turn gets round (a pocket by the step) costs a landing, as before; met on that landing or right after it, it lies under the stairs.
        boolean wet = failed.kind != CompanionExpeditionStep.Kind.TUNNEL && failed.liquid;
        if (wet && (wetTurn || failed.kind == CompanionExpeditionStep.Kind.LANDING) && stage.moveOffLiquid(context)) return;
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
                if (!w.mine.refused(failed.from, dir)) return;
                Direction side = turns >= MAX_TURNS ? null : CompanionShaftPlan.chooseTurn((ServerLevel) owner.level(), failed.from, dir, w.mine.seals(), w.mine.avoid());
                if (side == null) startBacktrack("Свернуть в сторону тоже не вышло: " + failed.why);
                else plan = CompanionExpeditionStep.landing(w, dig, failed.from, side);
            }
            case TUNNEL -> { tunnel = null; tunnelWhy = failed.why; }
        }
    }

    /** Liquid a turn does not get round: a few stands back up, then a level way off to the side out from over the stairs. */
    private boolean startLiquidDetour() {
        if (stage != ExpeditionStage.DESCEND || drifts >= MAX_DRIFTS || !backtrack.beginAway((ServerLevel) owner.level(), WATER_RISE, DRIFT)) return false;
        drifts++;
        drift = 0;
        if (driftAlong == null) driftAlong = dir;
        stage = ExpeditionStage.BACKTRACK;
        owner.workStatus("Под лестницей вода или лава: поднимаюсь на пару ступеней и копаю ход в сторону.");
        return true;
    }

    /** Underground in the dark with no torch and nothing to make one of: the next stretch would be dug unlit, so the way up for supplies is taken. */
    private boolean outOfLight(ServerLevel level) {
        return w.items.countCarried(Items.TORCH) == 0 && underground() && !supply.canMakeTorch() && owner.lighting().dark(level);
    }

    private void climbForSupplies(String why) {
        climbTime();
        stage = ExpeditionStage.CLIMB;
        resurfaceWhy = null;
        climb.begin(why, owner.blockPosition());
    }

    /** The way up for light is only taken when the climb can really start; with none he digs on, and the way is looked for again after a while; nor when the surface had no coal the last time he looked: there is no light to fetch up there. */
    private boolean climbForLight() {
        if (noWayUp() || w.mine.noCoalAbove()) return false;
        climb.begin(CompanionExpeditionClimb.NO_TORCHES, owner.blockPosition());
        if (!climb.walking()) { climb.reset(); return false; }
        climbTime();
        stage = ExpeditionStage.CLIMB;
        resurfaceWhy = null;
        return true;
    }

    private void enterBranchStage() {
        stage = ExpeditionStage.BRANCH;
        stage.enterBranch(context);
    }

    private void end(Ending ending, String why) {
        dig.flush();
        if (ending == Ending.FOUND) w.mine.retreatsForgotten();
        String text = CompanionExpeditionReport.of(w, gained(), stairSteps) + (cave.notes().isEmpty() ? "" : " " + cave.notes()) + " " + why + rememberStop(ending);
        if (ore.missedDiamond && gained() == 0) text += " Видел алмазную руду, но взять её нечем: " + (dig.silkCarried() ? "на кирке «Шёлковое касание», дай обычную железную." : "нужна железная кирка.");
        if (unheld) text += " Чанки вокруг шахты удержать не удалось.";
        text = text.strip();
        w.finish(switch (ending) {
            case FOUND -> CompanionActionResult.ok(text);
            case SUPPLIES -> CompanionActionResult.shortage(text);
            case BLOCKED -> CompanionActionResult.blocked(text);
            case TIMEOUT -> CompanionActionResult.timeout(text);
            case RETREAT -> CompanionActionResult.blocked(text);
        });
    }

    /** Keeps the stop for the next order, and says so when every way from it was tried. */
    private String rememberStop(Ending ending) {
        if (surfaceOnly || ending == Ending.RETREAT) { w.mine.stopForgotten(); return ""; }
        BlockPos here = owner.blockPosition();
        if (ending == Ending.FOUND || gained() > 0 || !CompanionExpeditionRecord.deep((ServerLevel) owner.level(), w.mine, here)) { w.mine.stopForgotten(); return ""; }
        w.mine.stopped(here, ending.ordinal());
        return w.mine.stopFinal() ? " Лестницу заново отсюда и подъём наверх уже пробовал: сам отсюда не выберусь." : "";
    }

    /** Lets the stage objects work through a narrow contract while the expedition keeps its state private. */
    private final class ExpeditionContext implements ExpeditionStage.Context {
        @Override public CompanionWork work() { return w; }
        @Override public CompanionEntity owner() { return owner; }
        @Override public CompanionExpeditionDig dig() { return dig; }
        @Override public CompanionExpeditionClimb climb() { return climb; }
        @Override public CompanionExpeditionWalk lead() { return lead; }
        @Override public CompanionExpeditionOre ore() { return ore; }
        @Override public CompanionExpeditionCave cave() { return cave; }
        @Override public CompanionExpeditionRetreat retreat() { return retreat; }
        @Override public CompanionExpeditionBacktrack backtrack() { return backtrack; }
        @Override public CompanionExpeditionDigOut digOut() { return digOut; }
        @Override public CompanionExpeditionSupply supply() { return supply; }
        @Override public CompanionExpeditionPlugOut plugOut() { return plugOut; }
        @Override public CompanionExpeditionWade wade() { return wade; }
        @Override public CompanionExpeditionSurvey survey() { return survey; }
        @Override public CompanionExpeditionFight fight() { return fight; }

        @Override public void end(Ending ending, String why) { CompanionExpedition.this.end(ending, why); }
        @Override public void enter(ExpeditionStage next) { CompanionExpedition.this.stage = next; }
        @Override public void enterBranch() { enterBranchStage(); }
        @Override public void advance() { CompanionExpedition.this.advance(); }
        @Override public void startBacktrack(String why) { CompanionExpedition.this.startBacktrack(why); }
        @Override public void restartHere(String why) { CompanionExpedition.this.restartHere(why); }
        @Override public void restartAt(ServerLevel level, BlockPos at, Direction side, int index) { CompanionExpedition.this.restartAt(level, at, side, index); }
        @Override public boolean leaveForSurface(ServerLevel level, String why, boolean anyway) { return CompanionExpedition.this.leaveForSurface(level, why, anyway); }
        @Override public boolean mineOre(ServerLevel level, CompanionExpeditionOre.Mode mode) { return CompanionExpedition.this.mineOre(level, mode); }
        @Override public boolean reachedDepth(ServerLevel level) { return CompanionExpedition.this.reachedDepth(level); }
        @Override public BlockPos top() { return CompanionExpedition.this.top(); }
        @Override public void climbed(ServerLevel level) { CompanionExpedition.this.climbed(level); }

        @Override public boolean surfaceOnly() { return CompanionExpedition.this.surfaceOnly; }
        @Override public boolean hadStone() { return CompanionExpedition.this.hadStone; }
        @Override public boolean joining() { return CompanionExpedition.this.joining; }
        @Override public boolean joinedBelow() { return CompanionExpedition.this.joinedBelow; }
        @Override public void clearJoin() { CompanionExpedition.this.joining = CompanionExpedition.this.joinedBelow = false; }
        @Override public void joinFromBelow() { CompanionExpedition.this.joining = CompanionExpedition.this.joinedBelow = true; }
        @Override public void startJoining() { CompanionExpedition.this.joining = true; }
        @Override public List<BlockPos> route() { return CompanionExpedition.this.route; }
        @Override public void route(List<BlockPos> cells) { CompanionExpedition.this.route = List.copyOf(cells); }
        @Override public int routeIndex() { return CompanionExpedition.this.routeIndex; }
        @Override public void routeIndex(int index) { CompanionExpedition.this.routeIndex = index; }
        @Override public long walkAgain() { return CompanionExpedition.this.walkAgain; }
        @Override public void waitWalk(ServerLevel level) { CompanionExpedition.this.walkAgain = level.getGameTime() + WALK_RETRY; }
        @Override public boolean softFailOverLimit() { return ++CompanionExpedition.this.softFails > SOFT_RETRIES; }
        @Override public void clearSoftFails() { CompanionExpedition.this.softFails = 0; }
        @Override public BlockPos sealCell() { return CompanionExpedition.this.sealCell; }
        @Override public void sealCell(BlockPos cell) { CompanionExpedition.this.sealCell = cell; }
        @Override public void clearSealCell() { CompanionExpedition.this.sealCell = null; }

        @Override public boolean hasPlan() { return CompanionExpedition.this.plan != null; }
        @Override public void plan(CompanionExpeditionStep next) { CompanionExpedition.this.plan = next; }
        @Override public int drift() { return CompanionExpedition.this.drift; }
        @Override public int turns() { return CompanionExpedition.this.turns; }
        @Override public void resetTurnsAndSoftFails() { CompanionExpedition.this.turns = CompanionExpedition.this.softFails = 0; }
        @Override public void resumeDrift() { if (CompanionExpedition.this.driftAlong != null) CompanionExpedition.this.drift = DRIFT; }
        @Override public BlockPos stand() { return CompanionExpedition.this.stand; }
        @Override public void stand(BlockPos at) { CompanionExpedition.this.stand = at; }
        @Override public Direction dir() { return CompanionExpedition.this.dir; }
        @Override public void dir(Direction direction) { CompanionExpedition.this.dir = direction; }
        @Override public Direction tunnel() { return CompanionExpedition.this.tunnel; }
        @Override public void tunnel(Direction direction) { CompanionExpedition.this.tunnel = direction; }
        @Override public BlockPos head() { return CompanionExpedition.this.head; }
        @Override public void head(BlockPos at) { CompanionExpedition.this.head = at; }
        @Override public String tunnelWhy() { return CompanionExpedition.this.tunnelWhy; }
        @Override public void tunnelWhy(String why) { CompanionExpedition.this.tunnelWhy = why; }
        @Override public boolean atFoot() { return CompanionExpedition.this.atFoot; }
        @Override public void atFoot(boolean at) { CompanionExpedition.this.atFoot = at; }
        @Override public String digOutWhy() { return CompanionExpedition.this.digOutWhy; }
        @Override public boolean startLiquidDetour() { return CompanionExpedition.this.startLiquidDetour(); }
    }
}
