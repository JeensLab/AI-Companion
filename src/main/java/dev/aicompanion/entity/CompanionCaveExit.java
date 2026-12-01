package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** One player order. Follow the last descent backwards, then try a walk to daylight before cutting stairs. */
final class CompanionCaveExit {
    private static final int MAX_LEAD = 8, REJOIN = 5, OPENING_RADIUS = 12;
    private final CompanionWork work;
    private final CompanionEntity owner;
    private final List<BlockPos> trail;
    private int cursor;
    private Set<BlockPos> openings;
    private CompanionCaveStairs stairs;
    private long waitingSince = -1;
    private int legTicks;
    private BlockPos progressAt;
    private int missedSteps;
    private boolean nearExitSaid;
    private boolean stairsClimbed;

    CompanionCaveExit(CompanionWork work) {
        this.work = work;
        owner = work.owner;
        trail = owner.places.caveTrail.routeFrom(owner.blockPosition());
        cursor = trail.size() - 1;
    }

    static CompanionActionResult start(CompanionWork work, ServerLevel level, String item, int count, String location) {
        CompanionEntity owner = work.owner;
        if (count != 1 || !"".equals(item) || !"near_player".equals(location))
            return CompanionActionResult.failed("Чтобы искать выход, достаточно попросить вывести тебя из пещеры.");
        if (!owner.places.caveTrail.enabled()) return CompanionActionResult.blocked("Поиск выхода из пещеры выключен в настройках.");
        if (!level.dimensionType().hasSkyLight() || level.dimensionType().hasCeiling())
            return CompanionActionResult.blocked("Здесь я не смогу вывести тебя под открытое небо.");
        var player = owner.getOwnerPlayer();
        if (player == null || !player.isAlive()) return CompanionActionResult.blocked("Мне нужно видеть, кого вести за собой.");
        if (CompanionCaveExit.surface(level, owner.blockPosition()) && CompanionCaveExit.surface(level, player.blockPosition()))
            return CompanionActionResult.ok("Мы уже на поверхности.");
        work.job = CompanionWork.Job.CAVE_EXIT;
        work.phase = CompanionWork.Phase.CAVE_EXIT;
        work.caveExit = new CompanionCaveExit(work);
        work.taskId++;
        work.deadline = level.getGameTime() + 20L * CompanionCourse.LIMIT_SECONDS;
        owner.autonomySay("Иди за мной. Я покажу дорогу наверх.");
        return CompanionActionResult.accepted("Ищу выход из пещеры.");
    }

    static boolean surface(ServerLevel level, BlockPos feet) {
        if (!level.dimensionType().hasSkyLight() || level.dimensionType().hasCeiling() || !outdoorStand(level, feet)) return false;
        // A skylight over a one-block shaft is not a way out. There must be ground to walk onto outside.
        for (var side : Direction.Plane.HORIZONTAL) {
            BlockPos adjacent = feet.relative(side);
            if (!level.hasChunkAt(adjacent)) continue;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, adjacent.getX(), adjacent.getZ());
            if (Math.abs(y - feet.getY()) <= 1 && outdoorStand(level, adjacent.atY(y))) return true;
        }
        return false;
    }

    private static boolean outdoorStand(ServerLevel level, BlockPos feet) {
        return CompanionCaveStairs.skyAbove(level, feet) && CompanionCaveStairs.floor(level, feet.below())
                && CompanionCaveStairs.open(level, feet) && CompanionCaveStairs.open(level, feet.above());
    }

    void tick(ServerLevel level) {
        ServerPlayer player = owner.getOwnerPlayer();
        if (player == null || !player.isAlive()) {
            work.finish(false, "Потерял тебя из виду. Остановлюсь здесь.");
            return;
        }
        BlockPos here = owner.blockPosition();
        boolean outside = (stairs == null || stairsClimbed) && surface(level, here);
        double distance = owner.distanceToSqr(player);
        if (outside && distance <= REJOIN * REJOIN && surface(level, player.blockPosition())
                && (stairs == null || player.blockPosition().getY() >= stairs.exit().getY())) {
            var facts = new CompanionActionResult.Evidence(work.activeTaskId(), "find_cave_exit", "", 1,
                    player.getUUID(), null, null);
            work.finish(CompanionActionResult.ok("Мы вышли из пещеры. Дальше я за тобой.").withEvidence(facts));
            return;
        }
        int lead = waitingSince >= 0 ? REJOIN : MAX_LEAD;
        if (outside || distance > lead * lead) {
            if (waitingSince < 0) {
                waitingSince = level.getGameTime();
                pause();
                owner.autonomySay(outside ? "Я у выхода. Поднимайся ко мне!" : "Подожду тебя здесь. Иди за мной.");
            }
            owner.getLookControl().setLookAt(player, 30, 30);
            if (level.getGameTime() - waitingSince >= 20 * 60)
                work.finish(CompanionActionResult.timeout("Мы разминулись. Я закончил ждать у прохода."));
            return;
        }
        if (waitingSince >= 0) {
            waitingSince = -1;
            owner.workStatus("Ты здесь. Идём дальше.");
        }

        if (stairs != null) {
            announceNear(stairs.exit());
            switch (stairs.tick(level)) {
                case BLOCKED -> work.finish(false, "Дальше по этой лестнице пройти не получается. Остановлюсь здесь.");
                case ARRIVED -> stairsClimbed = true;
                case RUNNING -> { }
            }
            return;
        }
        while (cursor >= 0 && (here.equals(trail.get(cursor)) || hangingRung(level, trail.get(cursor)))) {
            cursor--;
            legTicks = 0;
            missedSteps = 0;
        }
        if (cursor >= 0) {
            BlockPos target = trail.get(cursor);
            if (!walk(Set.of(target), (float)Math.clamp(Math.sqrt(here.distSqr(target)) + 16, 24, 96))) {
                legTicks = 0;
                work.route.stop();
                // A single recorded cell can be occupied while the passage beside it remains open.
                if (--cursor >= 0 && ++missedSteps < 3) return;
                cursor = -1;
            } else {
                announceNear(trail.getFirst());
                return;
            }
        }
        if (openings == null) openings = nearbyOpenings(level, here);
        if (!openings.isEmpty() && walk(openings, 24)) {
            var path = owner.getNavigation().getPath();
            if (path != null) announceNear(path.getTarget());
            return;
        }
        stairs = new CompanionCaveStairs(owner);
        if (stairs.begin(level, trail.isEmpty() ? null : trail.getFirst()))
            owner.autonomySay("Прорублю ступеньки наверх. Держись за мной.");
        else work.finish(CompanionActionResult.blocked("Безопасного выхода рядом не вижу. Для лестницы нужен сухой проход с опорой."));
    }

    private boolean hangingRung(ServerLevel level, BlockPos pos) {
        // A ladder can be part of a route, but the pathfinder must aim for a landing, not end halfway up a rung.
        return level.hasChunkAt(pos) && level.getBlockState(pos).is(net.minecraft.tags.BlockTags.CLIMBABLE)
                && !CompanionCaveStairs.floor(level, pos.below());
    }

    private void announceNear(BlockPos exit) {
        if (!nearExitSaid && exit != null && owner.blockPosition().distSqr(exit) < 10 * 10) {
            nearExitSaid = true;
            owner.autonomySay("Выход близко.");
        }
    }

    private Set<BlockPos> nearbyOpenings(ServerLevel level, BlockPos here) {
        Set<BlockPos> targets = new HashSet<>();
        for (int dx = -OPENING_RADIUS; dx <= OPENING_RADIUS; dx++) {
            for (int dz = -OPENING_RADIUS; dz <= OPENING_RADIUS; dz++) {
                var column = here.offset(dx, 0, dz);
                if (!level.hasChunkAt(column) || !level.getWorldBorder().isWithinBounds(column)) continue;
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ());
                BlockPos top = column.atY(y);
                if (here.distSqr(top) <= OPENING_RADIUS * OPENING_RADIUS && surface(level, top)) targets.add(top);
            }
        }
        return targets;
    }

    private boolean walk(Set<BlockPos> targets, float range) {
        if (progressAt == null || owner.blockPosition().distSqr(progressAt) >= 4) {
            progressAt = owner.blockPosition();
            legTicks = 0;
        }
        if (++legTicks > 160) return false;
        var nav = (CompanionNavigation)owner.getNavigation();
        if (!nav.isDone() && !nav.isStuck() && targets.contains(nav.getPath().getTarget())) return true;
        if (!owner.onGround() && !owner.onClimbable() && !owner.isInWater()) return true;
        var path = nav.search(targets, 0, range);
        if (path == CompanionNavigation.BUSY) return true;
        return path != null && path.canReach() && path.getEndNode() != null
                && targets.contains(path.getEndNode().asBlockPos()) && nav.moveTo(path, 1.0);
    }

    void pause() {
        if (stairs != null) stairs.pause();
        else work.route.stop();
    }
}
