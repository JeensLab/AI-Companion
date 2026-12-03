package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Searches the connected water surface around the boat, including turns hidden behind a shore. */
final class CompanionBoatChannelRoute implements CompanionWaterRoute {
    private static final int RANGE = 36, RIVER_RANGE = 52;
    private static final int CELLS_PER_TICK = 96;
    private static final int OPEN_RADIUS = 9;

    enum Goal {
        HEADING(null),
        COAST_BYPASS(null),
        CHANNEL(null),
        RIVER(null),
        RIVER_VILLAGE(null),
        RIVER_PORTAL(null),
        LANDMARK_DOCK(null),
        SEA("Вышли в море. Жду твою команду."),
        OPEN_WATER("Вышли на открытую воду. Жду твою команду."),
        LAKE("Вышли на широкую воду озера. Жду твою команду."),
        MARKER(null);

        final String arrival;
        Goal(String arrival) { this.arrival = arrival; }
    }

    static Goal goal(String aim) {
        if (aim == null) return null;
        return switch (aim) {
            case "channel" -> Goal.CHANNEL;
            case "river" -> Goal.RIVER;
            case "river_village" -> Goal.RIVER_VILLAGE;
            case "river_portal" -> Goal.RIVER_PORTAL;
            case "sea" -> Goal.SEA;
            case "open_water" -> Goal.OPEN_WATER;
            case "lake" -> Goal.LAKE;
            default -> null;
        };
    }

    private record Step(Vec3 point, Step parent, double depth) { }

    private final CompanionEntity owner;
    private final Goal goal;
    private final Vec3 marker;
    private final String markerName;
    private final CompanionRiverVoyage river;
    private final int range;
    private final boolean avoidRivers;
    private Vec3 landing, bestBank;
    private Step bestBankStep;
    private double bankDistance;
    private final ArrayDeque<Step> frontier = new ArrayDeque<>();
    private final Map<Vec3, Boolean> navigable = new HashMap<>();
    private final Set<Vec3> discovered = new HashSet<>();
    private final ArrayDeque<Vec3> recent = new ArrayDeque<>();
    private Vec3 start;
    private Vec3 direction;
    private Step best;
    private double bestScore;
    private List<Vec3> path;
    private boolean exhausted, reached;

    CompanionBoatChannelRoute(CompanionEntity owner, Vec3 start, Vec3 direction, Goal goal) {
        this(owner, start, direction, goal, false);
    }

    CompanionBoatChannelRoute(CompanionEntity owner, Vec3 start, Vec3 direction, Goal goal, boolean avoidRivers) {
        this(owner, start, direction, goal, null, "", watch(goal), avoidRivers);
    }

    CompanionBoatChannelRoute(CompanionEntity owner, Vec3 start, Vec3 direction, Vec3 marker, String name) {
        this(owner, start, direction, Goal.MARKER, marker, name, null, false);
    }

    private CompanionBoatChannelRoute(CompanionEntity owner, Vec3 start, Vec3 direction, Goal goal, Vec3 marker, String name,
                                      CompanionRiverVoyage river, boolean avoidRivers) {
        this.owner = owner;
        this.direction = direction;
        this.goal = goal;
        this.marker = marker;
        this.markerName = name;
        this.river = river;
        this.avoidRivers = avoidRivers;
        range = river != null || goal == Goal.LANDMARK_DOCK ? RIVER_RANGE : RANGE;
        begin(start);
    }

    private static CompanionRiverVoyage watch(Goal goal) {
        return switch (goal) {
            case RIVER, SEA -> new CompanionRiverVoyage(null);
            case RIVER_VILLAGE -> new CompanionRiverVoyage(CompanionRiverVoyage.Landmark.VILLAGE);
            case RIVER_PORTAL -> new CompanionRiverVoyage(CompanionRiverVoyage.Landmark.PORTAL);
            case HEADING, COAST_BYPASS, CHANNEL, LANDMARK_DOCK, OPEN_WATER, LAKE, MARKER -> null;
        };
    }

    @Override public CompanionWaterRoute afterCorrection(Vec3 start, Vec3 course) {
        return new CompanionBoatChannelRoute(owner, start, course, goal, marker, markerName, river, avoidRivers);
    }

    String orderReply() {
        return switch (goal) {
            case SEA -> "Ищу проход к морю.";
            case OPEN_WATER -> "Ищу выход на открытую воду.";
            case LAKE -> "Ищу проход к озеру.";
            case RIVER -> "Ищу путь по реке.";
            case RIVER_VILLAGE -> "Ищу путь по реке. Увидев деревню, поищу берег рядом с ней.";
            case RIVER_PORTAL -> "Ищу путь по реке. Увидев портал, поищу берег рядом с ним.";
            case HEADING, COAST_BYPASS, CHANNEL, LANDMARK_DOCK, MARKER -> "Ищу путь по руслу.";
        };
    }

    CompanionBoatChannelRoute dockIfSeen(ServerLevel level, net.minecraft.world.entity.vehicle.Boat seat) {
        if (river == null) return null;
        Vec3 landmark = river.observe(owner, level, seat, goal == Goal.SEA);
        if (landmark == null) return null;
        Vec3 water = CompanionBoatRoute.departurePoint(owner, level, seat);
        return water == null ? null : new CompanionBoatChannelRoute(owner, water,
                landmark.subtract(water).multiply(1, 0, 1).normalize(), Goal.LANDMARK_DOCK, landmark, "", null, false);
    }

    private void begin(Vec3 point) {
        start = point;
        frontier.clear();
        navigable.clear();
        discovered.clear();
        best = null;
        bestBank = landing = null;
        bestBankStep = null;
        bankDistance = 16;
        bestScore = Double.NEGATIVE_INFINITY;
        path = null;
        exhausted = false;
        frontier.add(new Step(start, null, 0));
        discovered.add(start);
    }

    @Override public void search(ServerLevel level) {
        if (path != null || exhausted) return;
        for (int i = 0; i < CELLS_PER_TICK && !frontier.isEmpty(); i++) {
            Step step = frontier.removeFirst();
            if (destination(level, step)) {
                finish(level, step, true);
                return;
            }
            consider(level, step);
            if (step.depth() >= range) continue;
            boolean nearBank = false;
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                Vec3 next = step.point().add(dx, 0, dz);
                if (water(level, next)) visit(level, step, next, 1);
                else nearBank = true;
            }
            // Only use the finer grid near a bank or to rejoin the block centers.
            if (nearBank || !centered(step.point())) {
                for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) continue;
                    Vec3 next = step.point().add(dx * .5, 0, dz * .5);
                    if ((centered(next) || nearBank) && water(level, next)) visit(level, step, next, .5);
                }
            }
        }
        if (frontier.isEmpty()) {
            if (bestBankStep != null) {
                landing = bestBank;
                finish(level, bestBankStep, true);
            } else if (best == null) exhausted = true;
            else finish(level, best, false);
        }
    }

    private void visit(ServerLevel level, Step from, Vec3 next, double distance) {
        if (next.distanceToSqr(start) > range * range || discovered.contains(next) || recent.contains(next)
                || !CompanionBoatRoute.clearWaterLine(owner, level, from.point(), next, avoidRivers)) return;
        discovered.add(next);
        frontier.addLast(new Step(next, from, from.depth() + distance));
    }

    private static boolean centered(Vec3 point) {
        return point.x % 1 != 0 && point.z % 1 != 0;
    }

    private boolean water(ServerLevel level, Vec3 point) {
        return navigable.computeIfAbsent(point, pos -> CompanionBoatRoute.water(owner, level, pos)
                && CompanionBoatRoute.allowsWater(level, BlockPos.containing(pos), avoidRivers));
    }

    private boolean water(ServerLevel level, BlockPos cell) {
        return water(level, Vec3.atCenterOf(cell));
    }

    private void consider(ServerLevel level, Step step) {
        if (goal == Goal.LANDMARK_DOCK || step.depth() < 5) return;
        Vec3 offset = step.point().subtract(start);
        double forward = direction.dot(offset);
        double side = Math.abs(direction.x * offset.z - direction.z * offset.x);
        if (goal == Goal.HEADING && forward < 3) return;
        if (goal == Goal.COAST_BYPASS && (forward < -2 || offset.horizontalDistanceSqr() < 25)) return;
        // Prefer going around a bend to stopping at the end of the straight line.
        double score = forward * (goal == Goal.HEADING ? 2.0 : .55) - side * (goal == Goal.HEADING ? .85 : .13)
                + offset.horizontalDistance() - step.depth() * .14;
        if (goal == Goal.COAST_BYPASS) score += forward;
        if (river != null && level.getBiome(BlockPos.containing(step.point())).is(BiomeTags.IS_RIVER)) score += 8;
        if (marker != null) {
            double gain = offsetToMarker(start) - offsetToMarker(step.point());
            if (gain < 1) return;
            score = gain * 3 - step.depth() * .1;
        }
        if (score > bestScore) {
            best = step;
            bestScore = score;
        }
    }

    private boolean destination(ServerLevel level, Step step) {
        BlockPos cell = BlockPos.containing(step.point());
        return switch (goal) {
            case HEADING, COAST_BYPASS, CHANNEL, RIVER, RIVER_VILLAGE, RIVER_PORTAL -> false;
            case LANDMARK_DOCK -> findBank(level, step);
            case SEA -> level.getBiome(cell).is(BiomeTags.IS_OCEAN);
            case OPEN_WATER -> openWater(level, cell, false);
            case LAKE -> openWater(level, cell, true);
            case MARKER -> atMarker(level, cell);
        };
    }

    private boolean findBank(ServerLevel level, Step step) {
        Vec3 point = step.point();
        Vec3 offset = marker.subtract(point).multiply(1, 0, 1);
        if (offset.horizontalDistance() > bankDistance + 2.5) return false;
        Vec3 bank = CompanionBoatRoute.bank(owner, level, CompanionBoatRoute.surface(level, point),
                offset.horizontalDistanceSqr() < 1 ? null : offset.normalize());
        if (bank == null || offsetToMarker(bank) >= bankDistance) return false;
        bankDistance = offsetToMarker(bank);
        bestBank = bank;
        bestBankStep = step;
        if (bankDistance > 7) return false;
        landing = bank;
        return true;
    }

    private boolean openWater(ServerLevel level, BlockPos center, boolean freshwater) {
        if (freshwater && !inland(level, center)) return false;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            if (dx == 0 && dz == 0) continue;
            int distance = dx != 0 && dz != 0 ? 6 : OPEN_RADIUS;
            BlockPos end = center.offset(dx * distance, 0, dz * distance);
            if (!water(level, end) || freshwater && !inland(level, end)) return false;
        }
        // Test between the samples as well, so an island or a thin bank cannot count as open water.
        for (int dx = -OPEN_RADIUS; dx <= OPEN_RADIUS; dx++) {
            int halfWidth = (int)Math.sqrt(OPEN_RADIUS * OPEN_RADIUS - dx * dx);
            for (int dz = -halfWidth; dz <= halfWidth; dz++) {
                BlockPos cell = center.offset(dx, 0, dz);
                if (!water(level, cell) || freshwater && !inland(level, cell)) return false;
            }
        }
        return true;
    }

    private static boolean inland(ServerLevel level, BlockPos cell) {
        var biome = level.getBiome(cell);
        return !biome.is(BiomeTags.IS_RIVER) && !biome.is(BiomeTags.IS_OCEAN);
    }

    private void finish(ServerLevel level, Step target, boolean destination) {
        List<Vec3> steps = new ArrayList<>();
        for (Step step = target; step != null; step = step.parent()) steps.add(step.point());
        steps = steps.reversed();
        reached = destination;
        List<Vec3> smooth = new ArrayList<>();
        smooth.add(steps.getFirst());
        for (int i = 0; i < steps.size() - 1;) {
            int next = Math.min(steps.size() - 1, i + 35);
            while (next > i + 1 && !CompanionBoatRoute.clearWaterLine(owner, level, steps.get(i), steps.get(next), avoidRivers)) next--;
            smooth.add(steps.get(next));
            i = next;
        }
        for (int i = 0; i < steps.size() - 1; i++) recent.addLast(steps.get(i));
        while (recent.size() > 96) recent.removeFirst();
        if (goal != Goal.HEADING && smooth.size() > 1)
            direction = smooth.getLast().subtract(smooth.get(smooth.size() - 2)).normalize();
        path = List.copyOf(smooth);
    }

    void restart(Vec3 point) {
        recent.clear();
        reached = false;
        begin(point);
    }

    private boolean atMarker(ServerLevel level, BlockPos cell) {
        if (offsetToMarker(Vec3.atCenterOf(cell)) > 3.5 || Math.abs(cell.getY() + 1 - marker.y) > 4) return false;
        BlockPos sameWaterLevel = BlockPos.containing(marker.x, cell.getY(), marker.z);
        return cell.equals(sameWaterLevel) || !water(level, sameWaterLevel);
    }

    private double offsetToMarker(Vec3 point) {
        return point.subtract(marker).horizontalDistance();
    }

    String arrival() {
        if (!reached) return null;
        return marker == null ? goal.arrival : "Мы у метки «" + markerName + "». Жду на воде.";
    }

    String blocked() { return marker == null ? null : "К метке «" + markerName + "» дальше не пройти по воде."; }
    @Override public boolean exhausted() { return exhausted; }
    @Override public List<Vec3> path() { return path; }
    @Override public Vec3 landing() { return landing; }
    @Override public Vec3 bankDirection() { return null; }
    @Override public Vec3 direction() { return direction; }
    @Override public boolean continuous() { return !reached; }
    @Override public void nextSection() { begin(path.getLast()); }
}
