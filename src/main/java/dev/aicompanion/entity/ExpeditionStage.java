package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Creeper;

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

    String name();

    default boolean digging() { return false; }
    default boolean retreat() { return false; }
    default boolean climb() { return false; }
    default boolean locate() { return false; }
    default boolean branch() { return false; }
    default boolean descend() { return false; }
    default boolean checkNear() { return false; }
    default boolean walkDown() { return false; }
    default boolean benchAllowed() { return true; }
    default boolean fleesOnFight() { return true; }
    default boolean checksHazard(ServerLevel level, CompanionExpedition expedition) { return true; }
    default boolean shapesStock() { return false; }
    default boolean wades() { return digging() || checkNear() || walkDown(); }
    default CompanionExpeditionOre.Mode oreMode() { return CompanionExpeditionOre.Mode.NEAR; }
    default int progressContribution(CompanionExpedition expedition) { return 0; }
    default boolean cuttingOut(CompanionExpedition expedition) { return false; }
    default Direction cuttingDirection(CompanionExpedition expedition) {
        return expedition.dir != null ? expedition.dir : expedition.w.mine.stairDirection();
    }
    default Direction moveTunnel(CompanionExpedition expedition) { return null; }
    default boolean shuns(CompanionExpedition expedition, LivingEntity target) {
        return expedition.cave.shuns(target) || expedition.fight.avoids(target, false)
                || target instanceof Creeper && !expedition.owner.creeperGuard.fights();
    }
    default boolean moveOffLiquid(CompanionExpedition expedition) { return false; }
    default void enterBranch(CompanionExpedition expedition) { }
    default void tick(CompanionExpedition expedition, ServerLevel level) { }
}

final class LocateStage implements ExpeditionStage {
    @Override public String name() { return "LOCATE"; }
    @Override public boolean locate() { return true; }
    @Override public boolean benchAllowed() { return false; }
    @Override public boolean fleesOnFight() { return false; }

    @Override public boolean checksHazard(ServerLevel level, CompanionExpedition e) {
        return e.w.mine.exists() && e.fight.hounded(level);
    }

    @Override public void tick(CompanionExpedition e, ServerLevel level) {
        CompanionMineSite mine = e.w.mine;
        if (level.dimension() != net.minecraft.world.level.Level.OVERWORLD || mine.exists() && !mine.buried() && CompanionShaftPlan.noDepth(level, mine.entrance())) {
            e.end(CompanionExpedition.Ending.BLOCKED, level.dimension() != net.minecraft.world.level.Level.OVERWORLD ? "Шахту копаю только в Верхнем мире." : CompanionShaftPlan.NO_DEPTH);
            return;
        }
        if (e.dig.silkOnly()) { e.end(CompanionExpedition.Ending.BLOCKED, CompanionExpeditionDig.SILK_ONLY); return; }
        BlockPos here = e.owner.blockPosition(); e.joining = e.joinedBelow = false;
        CompanionExpeditionIron.begin(e.w, e.surfaceOnly);
        if (CompanionExpeditionIron.entranceTooDeep(e.w) && e.leaveForSurface(level, CompanionExpeditionIron.tooDeep(e.w), false)) return;
        // Nothing to dig with and nothing to make a pickaxe of: the walk down his stairs would end at their foot with the climb back.
        // Not in a pit under the ground (a restarted mine's entrance is the pit itself): there the climb for wood is the way, and ending here would repeat for ever.
        // Nor in a cave far from the stairs: a mine begun bare-handed there ends buried in a pit (run void-5 of 20261031); below the surface a worn iron pickaxe is still a pickaxe, for ore in sight.
        boolean inPit = mine.buried() && !CompanionExpeditionRecord.underSky(level, here.above());
        boolean above = mine.exists() && here.getY() >= mine.entrance().getY() - CompanionMineSite.UNDERGROUND_DEPTH;
        if (mine.exists() && !inPit && !e.hadStone && !e.dig.hasRockTool() && (above || !e.dig.ironLeft(0)) && !e.supply.canMakePickaxe()) {
            e.end(CompanionExpedition.Ending.SUPPLIES, CompanionExpeditionClimb.shortage(e.dig, false, false) + (above ? " Копать нечем, остался наверху." : " Копать нечем, остался на месте."));
            return;
        }
        if (mine.exists() && !e.survey.away()) {
            mine.verify(level, here);
            int shunned = mine.firstShunned();
            if (shunned >= 0) { e.sealCell = mine.stands().get(shunned).above(); mine.forbid(e.sealCell); mine.truncate(shunned); }
            e.route = new java.util.ArrayList<>();
            // On the surface with a mine started again under the ground, the way down is the way he climbed, reversed: from the entrance on the surface down to the pit.
            boolean onSurface = mine.buried() && !mine.above().isEmpty() && mine.origin() != null && here.getY() >= mine.origin().getY() - CompanionMineSite.UNDERGROUND_DEPTH && CompanionExpeditionRecord.underSky(level, here.above());
            if (onSurface) for (int i = mine.above().size() - 1; i >= 0; i--) e.route.add(mine.above().get(i));
            e.route.add(mine.entrance());
            e.route.addAll(mine.stands());
            e.routeIndex = CompanionExpeditionRecord.nearest(e.route, here);
            if (e.routeIndex < 0) e.routeIndex = CompanionExpeditionRecord.atTunnel(mine, level, here, e.route);
            CompanionExpeditionIron.Way way = CompanionExpeditionIron.way(e.w, level, e.route, e.routeIndex);
            e.route = way.route(); e.routeIndex = way.index();
            boolean nearEntrance = here.distSqr(mine.entrance()) <= CompanionExpedition.NEAR_ENTRANCE * CompanionExpedition.NEAR_ENTRANCE;
            if (e.routeIndex < 0 && !nearEntrance && !mine.stands().isEmpty() && here.getY() < mine.entrance().getY() - CompanionMineSite.UNDERGROUND_DEPTH && !CompanionExpeditionRecord.underSky(level, here.above())) {
                e.joining = e.joinedBelow = true; e.stage = ExpeditionStage.CHECK_NEAR; return;
            }
            if (e.routeIndex < 0 && onSurface) { e.stage = ExpeditionStage.CHECK_NEAR; return; }
            if (e.routeIndex >= 0 || !CompanionExpeditionSurvey.forgets(level, mine, here) && here.distSqr(mine.entrance()) <= CompanionExpedition.FAR_ENTRANCE * CompanionExpedition.FAR_ENTRANCE) {
                e.stage = ExpeditionStage.CHECK_NEAR; return;
            }
        }
        // Far from the entrance and under the ground with no stairs around: a new mine starts from where he stands, as the surface is no place to choose from.
        // A buried record is no reason to start again while he stands on the surface: only under the ground is the pit the place to go on from.
        if (mine.exists() && (mine.buried() && !CompanionExpeditionRecord.underSky(level, here.above())
                || here.getY() < mine.entrance().getY() - CompanionMineSite.UNDERGROUND_DEPTH && !CompanionExpeditionRecord.underSky(level, here.above()))) {
            e.restartHere("Я под землёй, а своей лестницы рядом нет."); return;
        }
        CompanionShaftPlan.Entrance entrance = e.survey.near(level, here);
        // No spot for a new entrance here or farther off (a lake shore): the known mine is the way out, the walk to it ends in a restart at the entrance if it fails.
        if (entrance == null) entrance = e.survey.far(level, here);
        if (entrance == null && mine.exists() && !e.survey.away()) { if (e.survey.over()) e.stage = ExpeditionStage.CHECK_NEAR; return; }
        if (entrance == null || CompanionShaftPlan.noDepth(level, entrance.feet())) {
            if (entrance != null || e.survey.over()) {
                boolean trap = entrance == null && e.survey.away();
                e.end(CompanionExpedition.Ending.BLOCKED, entrance == null ? CompanionExpeditionSurvey.NO_GROUND : CompanionShaftPlan.NO_DEPTH);
                if (trap) mine.clear();
            }
            return;
        }
        mine.start(entrance.feet(), entrance.direction());
        e.route = java.util.List.of(entrance.feet());
        e.routeIndex = -1;
        e.stage = ExpeditionStage.CHECK_NEAR;
    }
}

final class CheckNearStage implements ExpeditionStage {
    @Override public String name() { return "CHECK_NEAR"; }
    @Override public boolean checkNear() { return true; }

    @Override public void tick(CompanionExpedition e, ServerLevel level) {
        if (!e.mineOre(level, CompanionExpeditionOre.Mode.WALK)) e.stage = ExpeditionStage.WALK_DOWN;
    }
}

final class WalkDownStage implements ExpeditionStage {
    @Override public String name() { return "WALK_DOWN"; }
    @Override public boolean walkDown() { return true; }

    @Override public void tick(CompanionExpedition e, ServerLevel level) {
        if (level.getGameTime() < e.walkAgain) return;
        if (e.routeIndex < 0) {
            if (e.wade.active()) {
                switch (e.wade.tick(level, e.route.get(e.joining ? e.route.size() - 1 : 0))) {
                    case DONE -> e.softFails = 0;
                    case RETRY -> e.walkAgain = level.getGameTime() + CompanionExpedition.WALK_RETRY;
                    case WORKING -> { }
                }
                return;
            }
            // A failed search can leave him on a partial path out to the surface: the way down is then his own stairs from the entrance, not the far foot.
            if (e.joining && e.joinedBelow && !e.w.mine.buried() && !CompanionExpeditionRecord.belowTop((ServerLevel) e.owner.level(), e.w.mine, e.owner.blockPosition(), e.top())
                    && e.owner.getY() >= e.w.mine.entrance().getY() - CompanionMineSite.UNDERGROUND_DEPTH) {
                e.w.route.legsEnd(false);
                e.joining = e.joinedBelow = false;
                e.softFails = 0;
            }
            int target = e.joining ? e.route.size() - 1 : 0;
            // A search stops up to two blocks short of its goal: the last steps are his own.
            if (e.owner.blockPosition().distManhattan(e.route.get(target)) <= CompanionExpedition.OWN_STEPS) {
                if (e.dig.reach(e.route.get(target))) { e.routeIndex = target; e.softFails = 0; e.wade.resetStairs(); }
                else if (e.dig.walkStuck() && e.wade.begin(e.route.get(target))) return;
                else if (e.dig.walkStuck() && ++e.softFails > CompanionExpedition.SOFT_RETRIES) e.restartHere(e.joining ? "Не смог вернуться на свою лестницу." : CompanionExpeditionSurvey.noWay(e.w.mine));
                else if (e.dig.walkStuck()) e.walkAgain = level.getGameTime() + CompanionExpedition.WALK_RETRY;
                return;
            }
            CompanionTravel.Step walk = e.w.route.legs(e.route.get(target), CompanionExpedition.ENTRANCE_NEAR);
            if (walk == CompanionTravel.Step.NEAR) { e.routeIndex = target; e.softFails = 0; e.wade.resetStairs(); }
            else if (walk == CompanionTravel.Step.FAILED && e.wade.begin(e.route.get(target))) return;
            // A failed search can be a passing one (a mob in the way), and a restart gives up the whole staircase.
            else if (walk == CompanionTravel.Step.FAILED && ++e.softFails > CompanionExpedition.SOFT_RETRIES) e.restartHere(e.joining ? "Не смог вернуться на свою лестницу." : CompanionExpeditionSurvey.noWay(e.w.mine));
            else if (walk == CompanionTravel.Step.FAILED) e.walkAgain = level.getGameTime() + CompanionExpedition.WALK_RETRY;
            return;
        }
        if (e.routeIndex + 1 < e.route.size()) {
            if (e.route.get(e.routeIndex + 1).equals(e.w.mine.plug())) { e.plugOut.takeOut(level, e.hadStone); return; }
            if (e.dig.reach(e.route.get(e.routeIndex + 1))) e.routeIndex++;
            // No way round to the next step (a chamber he cut beside the stairs): back to the stairs as a whole, the search of the walk finds a stand.
            else if (e.dig.walkStuck()) { e.joining = true; e.routeIndex = -1; e.softFails = 0; }
            return;
        }
        if (e.sealCell != null) {
            if (e.backtrack.seal(level, e.sealCell)) e.sealCell = null;
            return;
        }
        java.util.List<BlockPos> cutAt = CompanionExpeditionIron.arrive(e.w, level);
        if (cutAt != null) { e.route = cutAt; e.routeIndex = e.route.size() - 1; }
        e.stand = e.route.get(e.routeIndex);
        e.dir = CompanionExpeditionIron.facing(e.route, e.w.mine.stairDirection());
        e.ore.scan = true;
        e.stage = e.reachedDepth(level) ? ExpeditionStage.BRANCH : ExpeditionStage.DESCEND;
        if (e.stage.branch()) e.stage.enterBranch(e);
    }
}

final class DescendStage implements ExpeditionStage {
    @Override public String name() { return "DESCEND"; }
    @Override public boolean descend() { return true; }
    @Override public boolean digging() { return true; }
    @Override public boolean shapesStock() { return true; }
    @Override public boolean wades() { return true; }

    @Override public void tick(CompanionExpedition e, ServerLevel level) {
        if (e.plan == null && e.drift > 0) e.plan = CompanionExpeditionStep.landing(e.w, e.dig, e.stand, e.dir);
        if (e.plan == null) {
            e.plan = CompanionExpeditionDetour.next(e.w, e.dig, e.cave, level, e.stand, e.dir, e.turns < CompanionExpedition.MAX_TURNS, e.turns < CompanionExpedition.MAX_TURNS / 2);
            if (e.plan == null) { e.startBacktrack("Дальше лестницу не прокопать: некуда свернуть"); return; }
        }
        e.advance();
    }

    @Override public boolean moveOffLiquid(CompanionExpedition e) {
        if (e.drifts >= CompanionExpedition.MAX_DRIFTS || !e.backtrack.beginAway((ServerLevel) e.owner.level(), CompanionExpedition.WATER_RISE, CompanionExpedition.DRIFT)) return false;
        e.drifts++;
        e.drift = 0;
        if (e.driftAlong == null) e.driftAlong = e.dir;
        e.stage = ExpeditionStage.BACKTRACK;
        e.owner.workStatus("Под лестницей вода или лава: поднимаюсь на пару ступеней и копаю ход в сторону.");
        return true;
    }
}

final class BranchStage implements ExpeditionStage {
    @Override public String name() { return "BRANCH"; }
    @Override public boolean branch() { return true; }
    @Override public boolean digging() { return true; }
    @Override public boolean wades() { return true; }
    @Override public CompanionExpeditionOre.Mode oreMode() { return CompanionExpeditionOre.Mode.TUNNEL; }
    @Override public Direction moveTunnel(CompanionExpedition e) { return e.tunnel; }

    @Override public Direction cuttingDirection(CompanionExpedition e) {
        return e.tunnel != null ? e.tunnel : ExpeditionStage.super.cuttingDirection(e);
    }

    @Override public void tick(CompanionExpedition e, ServerLevel level) {
        if (e.plan == null) {
            if (e.tunnel == null && !startTunnel(e)) return;
            if (!e.lead.done()) {
                if (e.lead.tick() == CompanionExpeditionWalk.Result.STUCK) e.tunnel = null;
                return;
            }
            java.util.List<CompanionMineSite.Tunnel> tunnels = e.w.mine.tunnels();
            if (tunnels.get(tunnels.size() - 1).length() >= CompanionShaftPlan.MAX_TUNNEL_CELLS) { e.tunnel = null; return; }
            if (e.cave.crossesSeal(CompanionShaftPlan.tunnelCells(e.head, e.tunnel))) { e.tunnel = null; e.tunnelWhy = "дальше пещера"; return; }
            e.plan = CompanionExpeditionStep.tunnel(e.w, e.dig, e.head, e.tunnel);
        }
        e.advance();
    }

    /** Back into the last tunnel of a mine from before, or none yet. A refused last tunnel leaves him at the foot only when he stands there: after a reload he may be at its far end, and the next tunnel starts with the walk back. */
    @Override public void enterBranch(CompanionExpedition e) {
        java.util.List<CompanionMineSite.Tunnel> tunnels = e.w.mine.tunnels();
        if (tunnels.isEmpty()) { e.tunnel = null; return; }
        CompanionMineSite.Tunnel last = tunnels.get(tunnels.size() - 1);
        if (e.w.mine.refused(e.w.mine.foot(), last.direction())) { e.tunnel = null; e.atFoot = e.w.mine.foot().distSqr(e.owner.blockPosition()) <= CompanionMineSite.NEAR_STAND; return; }
        e.tunnel = last.direction();
        e.head = e.w.mine.foot().relative(e.tunnel, last.length());
        e.lead.inTunnel(e.w.mine.foot(), last, true, e.owner.blockPosition());
    }

    /** The next direction from the stairs' foot; the way back is skipped, it would break through the step above. */
    private boolean startTunnel(CompanionExpedition e) {
        java.util.List<Direction> order = CompanionShaftPlan.tunnelOrder(e.dir);
        int used = e.w.mine.tunnels().size();
        if (used >= order.size() - 1) {
            CompanionExpeditionRecord.Base base = CompanionExpeditionRecord.moveBase(e.w.mine, e.atFoot);
            if (base == null) { e.startBacktrack("Все тоннели от лестницы пройдены" + (e.tunnelWhy.isEmpty() ? "" : " (" + e.tunnelWhy + ")")); return false; }
            e.dir = base.direction();
            order = CompanionShaftPlan.tunnelOrder(e.dir);
            used = 0;
            e.lead.set(base.path(), 0);
            e.owner.workStatus("Все тоннели пройдены, переношу начало тоннелей на конец длинного.");
        } else if (used > 0 && !e.atFoot) e.lead.inTunnel(e.w.mine.foot(), e.w.mine.tunnels().get(used - 1), false, e.owner.blockPosition());
        e.atFoot = false;
        e.tunnel = order.get(used);

        e.w.mine.openTunnel(e.tunnel);
        e.head = e.w.mine.foot();
        // Over the stairs put aside for iron there is no floor: that side stays a tunnel of no length.
        if (e.w.mine.deep().stairsGo(e.head, e.tunnel)) { e.tunnel = null; return false; }
        return true;
    }
}

final class BacktrackStage implements ExpeditionStage {
    @Override public String name() { return "BACKTRACK"; }

    @Override public void tick(CompanionExpedition e, ServerLevel level) {
        CompanionExpeditionBacktrack.Result ticked = e.backtrack.tick(level);
        switch (ticked) {
            case WORKING -> { }
            case STUCK -> e.restartHere("Не смог подняться по своей лестнице, чтобы свернуть в сторону.");
            case DONE -> {
                e.stand = e.backtrack.target();
                e.dir = e.backtrack.side();
                e.turns = e.softFails = 0;
                if (e.driftAlong != null) e.drift = CompanionExpedition.DRIFT;
                e.plan = CompanionExpeditionStep.landing(e.w, e.dig, e.stand, e.dir);
                e.stage = ExpeditionStage.DESCEND;
            }
        }
    }
}

final class DigOutStage implements ExpeditionStage {
    @Override public String name() { return "DIG_OUT"; }

    @Override public void tick(CompanionExpedition e, ServerLevel level) {
        CompanionExpeditionDigOut.Result ticked = e.digOut.tick(level);
        switch (ticked) {
            case WORKING -> { }
            case STUCK -> { if (!e.leaveForSurface(level, e.digOutWhy, false)) e.end(CompanionExpedition.Ending.BLOCKED, e.digOutWhy); }
            case DONE -> {
                e.restartAt(level, e.digOut.at(), e.digOut.side(), 0);
                e.owner.workStatus("Потерял свою лестницу, начинаю шахту заново отсюда.");
            }
        }
    }
}

final class ClimbStage implements ExpeditionStage {
    @Override public String name() { return "CLIMB"; }
    @Override public boolean climb() { return true; }
    @Override public boolean fleesOnFight() { return false; }
    @Override public boolean checksHazard(ServerLevel level, CompanionExpedition expedition) { return false; }
    @Override public boolean cuttingOut(CompanionExpedition e) { return e.climb.cuttingOut(); }

    @Override public void tick(CompanionExpedition e, ServerLevel level) {
        if (e.climb.tick() == CompanionExpeditionClimb.Result.DONE) e.climbed(level);
    }
}

final class RetreatStage implements ExpeditionStage {
    @Override public String name() { return "RETREAT"; }
    @Override public boolean retreat() { return true; }
    @Override public boolean benchAllowed() { return false; }
    @Override public boolean fleesOnFight() { return false; }
    @Override public boolean checksHazard(ServerLevel level, CompanionExpedition expedition) { return false; }
    @Override public int progressContribution(CompanionExpedition e) { return (int) e.owner.getHealth(); }

    @Override public boolean shuns(CompanionExpedition e, LivingEntity target) {
        return e.cave.shuns(target) || e.fight.avoids(target, true)
                || target instanceof Creeper && !e.owner.creeperGuard.fights();
    }

    @Override public void tick(CompanionExpedition e, ServerLevel level) {
        if (e.retreat.tick(level) == CompanionExpeditionRetreat.Result.DONE) e.end(CompanionExpedition.Ending.RETREAT, e.retreat.text());
    }
}
