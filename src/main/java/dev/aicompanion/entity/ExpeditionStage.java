package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

/** One state of the mine expedition: its predicates, its turn and its own rules. */
sealed interface ExpeditionStage permits LocateStage, CheckNearStage, WalkDownStage, DescendStage, BranchStage,
        BacktrackStage, DigOutStage, ClimbStage, RetreatStage {
    ExpeditionStage LOCATE = new LocateStage();
    ExpeditionStage CHECK_NEAR = new CheckNearStage();
    ExpeditionStage WALK_DOWN = new WalkDownStage();
    ExpeditionStage DESCEND = new DescendStage();
    ExpeditionStage BRANCH = new BranchStage();
    ExpeditionStage BACKTRACK = new BacktrackStage();
    ExpeditionStage DIG_OUT = new DigOutStage();
    ExpeditionStage CLIMB = new ClimbStage();
    ExpeditionStage RETREAT = new RetreatStage();

    /** The narrow view of one expedition a stage works through: its collaborators and the state changes it may ask for. */
    interface Context {
        CompanionWork work();
        CompanionEntity owner();
        CompanionExpeditionDig dig();
        CompanionExpeditionClimb climb();
        CompanionExpeditionWalk lead();
        CompanionExpeditionOre ore();
        CompanionExpeditionCave cave();
        CompanionExpeditionRetreat retreat();
        CompanionExpeditionBacktrack backtrack();
        CompanionExpeditionDigOut digOut();
        CompanionExpeditionSupply supply();
        CompanionExpeditionPlugOut plugOut();
        CompanionExpeditionWade wade();
        CompanionExpeditionSurvey survey();
        CompanionExpeditionFight fight();

        void end(CompanionExpedition.Ending ending, String why);
        void enter(ExpeditionStage stage);
        void enterBranch();
        void advance();
        void startBacktrack(String why);
        void restartHere(String why);
        void restartAt(ServerLevel level, BlockPos at, Direction side, int index);
        boolean leaveForSurface(ServerLevel level, String why, boolean anyway);
        boolean mineOre(ServerLevel level, CompanionExpeditionOre.Mode mode);
        boolean reachedDepth(ServerLevel level);
        BlockPos top();
        void climbed(ServerLevel level);

        boolean surfaceOnly();
        boolean hadStone();
        boolean joining();
        boolean joinedBelow();
        void clearJoin();
        void joinFromBelow();
        void startJoining();
        List<BlockPos> route();
        void route(List<BlockPos> cells);
        int routeIndex();
        void routeIndex(int index);
        long walkAgain();
        void waitWalk(ServerLevel level);
        boolean softFailOverLimit();
        void clearSoftFails();
        BlockPos sealCell();
        void sealCell(BlockPos cell);
        void clearSealCell();

        boolean hasPlan();
        void plan(CompanionExpeditionStep plan);
        int drift();
        int turns();
        void resetTurnsAndSoftFails();
        void resumeDrift();
        BlockPos stand();
        void stand(BlockPos stand);
        Direction dir();
        void dir(Direction dir);
        Direction tunnel();
        void tunnel(Direction tunnel);
        BlockPos head();
        void head(BlockPos head);
        String tunnelWhy();
        void tunnelWhy(String why);
        boolean atFoot();
        void atFoot(boolean atFoot);
        String digOutWhy();
        boolean startLiquidDetour();
    }

    String name();

    default boolean digging() { return false; }
    default boolean retreat() { return false; }
    default boolean climb() { return false; }
    default boolean branch() { return false; }
    default boolean checkNear() { return false; }
    default boolean walkDown() { return false; }
    default boolean benchAllowed() { return true; }
    default boolean fleesOnFight() { return true; }
    default boolean checksHazard(ServerLevel level, Context context) { return true; }
    default boolean shapesStock() { return false; }
    default boolean wades() { return digging() || checkNear() || walkDown(); }
    default CompanionExpeditionOre.Mode oreMode() { return CompanionExpeditionOre.Mode.NEAR; }
    default int progressContribution(Context context) { return 0; }
    default boolean cuttingOut(Context context) { return false; }
    default Direction cuttingDirection(Context context) {
        Direction dir = context.dir();
        return dir != null ? dir : context.work().mine.stairDirection();
    }
    default Direction moveTunnel(Context context) { return null; }
    default boolean shuns(Context context, LivingEntity target) {
        return context.cave().shuns(target) || context.fight().avoids(target, retreat())
                || target instanceof Creeper && !context.owner().creeperGuard.fights();
    }
    /** Liquid under the way down that a turn does not get round: a few stands back up, then a level way off to the side out from over it. */
    default boolean moveOffLiquid(Context context) { return false; }
    default void enterBranch(Context context) { }
    default void tick(Context context, ServerLevel level) { }
}

final class LocateStage implements ExpeditionStage {
    @Override public String name() { return "LOCATE"; }
    @Override public boolean benchAllowed() { return false; }
    @Override public boolean fleesOnFight() { return false; }

    @Override public boolean checksHazard(ServerLevel level, Context c) {
        return c.work().mine.exists() && c.fight().hounded(level);
    }

    @Override public void tick(Context c, ServerLevel level) {
        CompanionMineSite mine = c.work().mine;
        if (level.dimension() != Level.OVERWORLD || mine.exists() && !mine.buried() && CompanionShaftPlan.noDepth(level, mine.entrance())) {
            c.end(CompanionExpedition.Ending.BLOCKED, level.dimension() != Level.OVERWORLD ? "Шахту копаю только в Верхнем мире." : CompanionShaftPlan.NO_DEPTH);
            return;
        }
        if (c.dig().silkOnly()) { c.end(CompanionExpedition.Ending.BLOCKED, CompanionExpeditionDig.SILK_ONLY); return; }
        BlockPos here = c.owner().blockPosition(); c.clearJoin();
        CompanionExpeditionIron.begin(c.work(), c.surfaceOnly());
        if (CompanionExpeditionIron.entranceTooDeep(c.work()) && c.leaveForSurface(level, CompanionExpeditionIron.tooDeep(c.work()), false)) return;
        // Nothing to dig with and nothing to make a pickaxe of: the walk down his stairs would end at their foot with the climb back.
        // Not in a pit under the ground (a restarted mine's entrance is the pit itself): there the climb for wood is the way, and ending here would repeat for ever.
        // Nor in a cave far from the stairs: a mine begun bare-handed there ends buried in a pit (run void-5 of 20261031); below the surface a worn iron pickaxe is still a pickaxe, for ore in sight.
        boolean inPit = mine.buried() && !CompanionExpeditionRecord.underSky(level, here.above());
        boolean above = mine.exists() && here.getY() >= mine.entrance().getY() - CompanionMineSite.UNDERGROUND_DEPTH;
        if (mine.exists() && !inPit && !c.hadStone() && !c.dig().hasRockTool() && (above || !c.dig().ironLeft(0)) && !c.supply().canMakePickaxe()) {
            c.end(CompanionExpedition.Ending.SUPPLIES, CompanionExpeditionClimb.shortage(c.dig(), false, false) + (above ? " Копать нечем, остался наверху." : " Копать нечем, остался на месте."));
            return;
        }
        if (mine.exists() && !c.survey().away()) {
            mine.verify(level, here);
            int shunned = mine.firstShunned();
            if (shunned >= 0) {
                BlockPos seal = mine.stands().get(shunned).above();
                c.sealCell(seal);
                mine.forbid(seal);
                mine.truncate(shunned);
            }
            List<BlockPos> route = new ArrayList<>();
            // On the surface with a mine started again under the ground, the way down is the way he climbed, reversed: from the entrance on the surface down to the pit.
            boolean onSurface = mine.buried() && !mine.above().isEmpty() && mine.origin() != null && here.getY() >= mine.origin().getY() - CompanionMineSite.UNDERGROUND_DEPTH && CompanionExpeditionRecord.underSky(level, here.above());
            if (onSurface) for (int i = mine.above().size() - 1; i >= 0; i--) route.add(mine.above().get(i));
            route.add(mine.entrance());
            route.addAll(mine.stands());
            int index = CompanionExpeditionRecord.nearest(route, here);
            if (index < 0) index = CompanionExpeditionRecord.atTunnel(mine, level, here, route);
            CompanionExpeditionIron.Way way = CompanionExpeditionIron.way(c.work(), level, route, index);
            route = way.route(); index = way.index();
            c.route(route); c.routeIndex(index);
            boolean nearEntrance = here.distSqr(mine.entrance()) <= CompanionExpedition.NEAR_ENTRANCE * CompanionExpedition.NEAR_ENTRANCE;
            if (index < 0 && !nearEntrance && !mine.stands().isEmpty() && here.getY() < mine.entrance().getY() - CompanionMineSite.UNDERGROUND_DEPTH && !CompanionExpeditionRecord.underSky(level, here.above())) {
                c.joinFromBelow(); c.enter(ExpeditionStage.CHECK_NEAR); return;
            }
            if (index < 0 && onSurface) { c.enter(ExpeditionStage.CHECK_NEAR); return; }
            if (index >= 0 || !CompanionExpeditionSurvey.forgets(level, mine, here) && here.distSqr(mine.entrance()) <= CompanionExpedition.FAR_ENTRANCE * CompanionExpedition.FAR_ENTRANCE) {
                c.enter(ExpeditionStage.CHECK_NEAR); return;
            }
        }
        // Far from the entrance and under the ground with no stairs around: a new mine starts from where he stands, as the surface is no place to choose from.
        // A buried record is no reason to start again while he stands on the surface: only under the ground is the pit the place to go on from.
        if (mine.exists() && (mine.buried() && !CompanionExpeditionRecord.underSky(level, here.above())
                || here.getY() < mine.entrance().getY() - CompanionMineSite.UNDERGROUND_DEPTH && !CompanionExpeditionRecord.underSky(level, here.above()))) {
            c.restartHere("Я под землёй, а своей лестницы рядом нет."); return;
        }
        CompanionShaftPlan.Entrance entrance = c.survey().near(level, here);
        // No spot for a new entrance here or farther off (a lake shore): the known mine is the way out, the walk to it ends in a restart at the entrance if it fails.
        if (entrance == null) entrance = c.survey().far(level, here);
        if (entrance == null && mine.exists() && !c.survey().away()) { if (c.survey().over()) c.enter(ExpeditionStage.CHECK_NEAR); return; }
        if (entrance == null || CompanionShaftPlan.noDepth(level, entrance.feet())) {
            if (entrance != null || c.survey().over()) {
                boolean trap = entrance == null && c.survey().away();
                c.end(CompanionExpedition.Ending.BLOCKED, entrance == null ? CompanionExpeditionSurvey.NO_GROUND : CompanionShaftPlan.NO_DEPTH);
                if (trap) mine.clear();
            }
            return;
        }
        mine.start(entrance.feet(), entrance.direction());
        c.route(List.of(entrance.feet()));
        c.routeIndex(-1);
        c.enter(ExpeditionStage.CHECK_NEAR);
    }
}

final class CheckNearStage implements ExpeditionStage {
    @Override public String name() { return "CHECK_NEAR"; }
    @Override public boolean checkNear() { return true; }

    @Override public void tick(Context c, ServerLevel level) {
        if (!c.mineOre(level, CompanionExpeditionOre.Mode.WALK)) c.enter(ExpeditionStage.WALK_DOWN);
    }
}

final class WalkDownStage implements ExpeditionStage {
    @Override public String name() { return "WALK_DOWN"; }
    @Override public boolean walkDown() { return true; }

    @Override public void tick(Context c, ServerLevel level) {
        if (level.getGameTime() < c.walkAgain()) return;
        List<BlockPos> route = c.route();
        if (c.routeIndex() < 0) {
            if (c.wade().active()) {
                switch (c.wade().tick(level, route.get(c.joining() ? route.size() - 1 : 0))) {
                    case DONE -> c.clearSoftFails();
                    case RETRY -> c.waitWalk(level);
                    case WORKING -> { }
                }
                return;
            }
            // A failed search can leave him on a partial path out to the surface: the way down is then his own stairs from the entrance, not the far foot.
            if (c.joining() && c.joinedBelow() && !c.work().mine.buried() && !CompanionExpeditionRecord.belowTop((ServerLevel) c.owner().level(), c.work().mine, c.owner().blockPosition(), c.top())
                    && c.owner().getY() >= c.work().mine.entrance().getY() - CompanionMineSite.UNDERGROUND_DEPTH) {
                c.work().route.legsEnd(false);
                c.clearJoin();
                c.clearSoftFails();
            }
            int target = c.joining() ? route.size() - 1 : 0;
            // A search stops up to two blocks short of its goal: the last steps are his own.
            if (c.owner().blockPosition().distManhattan(route.get(target)) <= CompanionExpedition.OWN_STEPS) {
                if (c.dig().reach(route.get(target))) { c.routeIndex(target); c.clearSoftFails(); c.wade().resetStairs(); }
                else if (c.dig().walkStuck() && c.wade().begin(route.get(target))) return;
                else if (c.dig().walkStuck() && c.softFailOverLimit()) c.restartHere(c.joining() ? "Не смог вернуться на свою лестницу." : CompanionExpeditionSurvey.noWay(c.work().mine));
                else if (c.dig().walkStuck()) c.waitWalk(level);
                return;
            }
            CompanionTravel.Step walk = c.work().route.legs(route.get(target), CompanionExpedition.ENTRANCE_NEAR);
            if (walk == CompanionTravel.Step.NEAR) { c.routeIndex(target); c.clearSoftFails(); c.wade().resetStairs(); }
            else if (walk == CompanionTravel.Step.FAILED && c.wade().begin(route.get(target))) return;
            // A failed search can be a passing one (a mob in the way), and a restart gives up the whole staircase.
            else if (walk == CompanionTravel.Step.FAILED && c.softFailOverLimit()) c.restartHere(c.joining() ? "Не смог вернуться на свою лестницу." : CompanionExpeditionSurvey.noWay(c.work().mine));
            else if (walk == CompanionTravel.Step.FAILED) c.waitWalk(level);
            return;
        }
        int index = c.routeIndex();
        if (index + 1 < route.size()) {
            if (route.get(index + 1).equals(c.work().mine.plug())) { c.plugOut().takeOut(level, c.hadStone()); return; }
            if (c.dig().reach(route.get(index + 1))) c.routeIndex(index + 1);
            // No way round to the next step (a chamber he cut beside the stairs): back to the stairs as a whole, the search of the walk finds a stand.
            else if (c.dig().walkStuck()) { c.startJoining(); c.routeIndex(-1); c.clearSoftFails(); }
            return;
        }
        BlockPos seal = c.sealCell();
        if (seal != null) {
            if (c.backtrack().seal(level, seal)) c.clearSealCell();
            return;
        }
        List<BlockPos> cutAt = CompanionExpeditionIron.arrive(c.work(), level);
        if (cutAt != null) { c.route(cutAt); c.routeIndex(cutAt.size() - 1); route = c.route(); }
        c.stand(route.get(c.routeIndex()));
        c.dir(CompanionExpeditionIron.facing(route, c.work().mine.stairDirection()));
        c.ore().scan = true;
        if (c.reachedDepth(level)) c.enterBranch(); else c.enter(ExpeditionStage.DESCEND);
    }
}

final class DescendStage implements ExpeditionStage {
    @Override public String name() { return "DESCEND"; }
    @Override public boolean digging() { return true; }
    @Override public boolean shapesStock() { return true; }

    @Override public void tick(Context c, ServerLevel level) {
        if (!c.hasPlan() && c.drift() > 0) c.plan(CompanionExpeditionStep.landing(c.work(), c.dig(), c.stand(), c.dir()));
        if (!c.hasPlan()) {
            CompanionExpeditionStep next = CompanionExpeditionDetour.next(c.work(), c.dig(), c.cave(), level, c.stand(), c.dir(), c.turns() < CompanionExpedition.MAX_TURNS, c.turns() < CompanionExpedition.MAX_TURNS / 2);
            if (next == null) { c.startBacktrack("Дальше лестницу не прокопать: некуда свернуть"); return; }
            c.plan(next);
        }
        c.advance();
    }

    @Override public boolean moveOffLiquid(Context c) { return c.startLiquidDetour(); }
}

final class BranchStage implements ExpeditionStage {
    @Override public String name() { return "BRANCH"; }
    @Override public boolean branch() { return true; }
    @Override public boolean digging() { return true; }
    @Override public CompanionExpeditionOre.Mode oreMode() { return CompanionExpeditionOre.Mode.TUNNEL; }
    @Override public Direction moveTunnel(Context c) { return c.tunnel(); }

    @Override public Direction cuttingDirection(Context c) {
        Direction tunnel = c.tunnel();
        return tunnel != null ? tunnel : ExpeditionStage.super.cuttingDirection(c);
    }

    @Override public void tick(Context c, ServerLevel level) {
        if (!c.hasPlan()) {
            if (c.tunnel() == null && !startTunnel(c)) return;
            if (!c.lead().done()) {
                if (c.lead().tick() == CompanionExpeditionWalk.Result.STUCK) c.tunnel(null);
                return;
            }
            List<CompanionMineSite.Tunnel> tunnels = c.work().mine.tunnels();
            if (tunnels.get(tunnels.size() - 1).length() >= CompanionShaftPlan.MAX_TUNNEL_CELLS) { c.tunnel(null); return; }
            if (c.cave().crossesSeal(CompanionShaftPlan.tunnelCells(c.head(), c.tunnel()))) { c.tunnel(null); c.tunnelWhy("дальше пещера"); return; }
            c.plan(CompanionExpeditionStep.tunnel(c.work(), c.dig(), c.head(), c.tunnel()));
        }
        c.advance();
    }

    /** Back into the last tunnel of a mine from before, or none yet. A refused last tunnel leaves him at the foot only when he stands there: after a reload he may be at its far end, and the next tunnel starts with the walk back. */
    @Override public void enterBranch(Context c) {
        List<CompanionMineSite.Tunnel> tunnels = c.work().mine.tunnels();
        if (tunnels.isEmpty()) { c.tunnel(null); return; }
        CompanionMineSite.Tunnel last = tunnels.get(tunnels.size() - 1);
        if (c.work().mine.refused(c.work().mine.foot(), last.direction())) {
            c.tunnel(null);
            c.atFoot(c.work().mine.foot().distSqr(c.owner().blockPosition()) <= CompanionMineSite.NEAR_STAND);
            return;
        }
        c.tunnel(last.direction());
        c.head(c.work().mine.foot().relative(last.direction(), last.length()));
        c.lead().inTunnel(c.work().mine.foot(), last, true, c.owner().blockPosition());
    }

    /** The next direction from the stairs' foot; the way back is skipped, it would break through the step above. */
    private boolean startTunnel(Context c) {
        List<Direction> order = CompanionShaftPlan.tunnelOrder(c.dir());
        int used = c.work().mine.tunnels().size();
        if (used >= order.size() - 1) {
            CompanionExpeditionRecord.Base base = CompanionExpeditionRecord.moveBase(c.work().mine, c.atFoot());
            if (base == null) { c.startBacktrack("Все тоннели от лестницы пройдены" + (c.tunnelWhy().isEmpty() ? "" : " (" + c.tunnelWhy() + ")")); return false; }
            c.dir(base.direction());
            order = CompanionShaftPlan.tunnelOrder(c.dir());
            used = 0;
            c.lead().set(base.path(), 0);
            c.owner().workStatus("Все тоннели пройдены, переношу начало тоннелей на конец длинного.");
        } else if (used > 0 && !c.atFoot()) c.lead().inTunnel(c.work().mine.foot(), c.work().mine.tunnels().get(used - 1), false, c.owner().blockPosition());
        c.atFoot(false);
        c.tunnel(order.get(used));

        c.work().mine.openTunnel(c.tunnel());
        c.head(c.work().mine.foot());
        // Over the stairs put aside for iron there is no floor: that side stays a tunnel of no length.
        if (c.work().mine.deep().stairsGo(c.head(), c.tunnel())) { c.tunnel(null); return false; }
        return true;
    }
}

final class BacktrackStage implements ExpeditionStage {
    @Override public String name() { return "BACKTRACK"; }

    @Override public void tick(Context c, ServerLevel level) {
        CompanionExpeditionBacktrack.Result ticked = c.backtrack().tick(level);
        switch (ticked) {
            case WORKING -> { }
            case STUCK -> c.restartHere("Не смог подняться по своей лестнице, чтобы свернуть в сторону.");
            case DONE -> {
                c.stand(c.backtrack().target());
                c.dir(c.backtrack().side());
                c.resetTurnsAndSoftFails();
                c.resumeDrift();
                c.plan(CompanionExpeditionStep.landing(c.work(), c.dig(), c.stand(), c.dir()));
                c.enter(ExpeditionStage.DESCEND);
            }
        }
    }
}

final class DigOutStage implements ExpeditionStage {
    @Override public String name() { return "DIG_OUT"; }

    @Override public void tick(Context c, ServerLevel level) {
        CompanionExpeditionDigOut.Result ticked = c.digOut().tick(level);
        switch (ticked) {
            case WORKING -> { }
            case STUCK -> { if (!c.leaveForSurface(level, c.digOutWhy(), false)) c.end(CompanionExpedition.Ending.BLOCKED, c.digOutWhy()); }
            case DONE -> {
                c.restartAt(level, c.digOut().at(), c.digOut().side(), 0);
                c.owner().workStatus("Потерял свою лестницу, начинаю шахту заново отсюда.");
            }
        }
    }
}

final class ClimbStage implements ExpeditionStage {
    @Override public String name() { return "CLIMB"; }
    @Override public boolean climb() { return true; }
    @Override public boolean fleesOnFight() { return false; }
    @Override public boolean checksHazard(ServerLevel level, Context context) { return false; }
    @Override public boolean cuttingOut(Context c) { return c.climb().cuttingOut(); }

    @Override public void tick(Context c, ServerLevel level) {
        if (c.climb().tick() == CompanionExpeditionClimb.Result.DONE) c.climbed(level);
    }
}

final class RetreatStage implements ExpeditionStage {
    @Override public String name() { return "RETREAT"; }
    @Override public boolean retreat() { return true; }
    @Override public boolean benchAllowed() { return false; }
    @Override public boolean fleesOnFight() { return false; }
    @Override public boolean checksHazard(ServerLevel level, Context context) { return false; }
    @Override public int progressContribution(Context c) { return (int) c.owner().getHealth(); }

    @Override public void tick(Context c, ServerLevel level) {
        if (c.retreat().tick(level) == CompanionExpeditionRetreat.Result.DONE) c.end(CompanionExpedition.Ending.RETREAT, c.retreat().text());
    }
}
