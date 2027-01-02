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

    /** How a trip behaves: what it looks for, its reach, its words and how it scores a candidate. */
    enum Goal {
        HEADING(null, RANGE, "Ищу путь по руслу.") {
            @Override double score(CompanionBoatChannelRoute route, Step step) {
                return route.shallow(step) || route.forward(step) < 3 ? Double.NEGATIVE_INFINITY : route.considerScore(step, 2.0, .85, 0);
            }
            @Override boolean keepsHeading() { return true; }
        },
        COAST_BYPASS(null, RANGE, "Ищу путь по руслу.") {
            @Override double score(CompanionBoatChannelRoute route, Step step) {
                if (route.shallow(step) || route.forward(step) < -2 || route.offset(step).horizontalDistanceSqr() < 25) return Double.NEGATIVE_INFINITY;
                return route.considerScore(step, .55, .13, 1);
            }
        },
        CHANNEL(null, RANGE, "Ищу путь по руслу."),
        RIVER(null, RIVER_RANGE, "Ищу путь по реке.") {
            @Override CompanionRiverVoyage voyage() { return new CompanionRiverVoyage(null); }
        },
        RIVER_VILLAGE(null, RIVER_RANGE, "Ищу путь по реке. Увидев деревню, поищу берег рядом с ней.") {
            @Override CompanionRiverVoyage voyage() { return new CompanionRiverVoyage(CompanionRiverVoyage.Landmark.VILLAGE); }
        },
        RIVER_PORTAL(null, RIVER_RANGE, "Ищу путь по реке. Увидев портал, поищу берег рядом с ним.") {
            @Override CompanionRiverVoyage voyage() { return new CompanionRiverVoyage(CompanionRiverVoyage.Landmark.PORTAL); }
        },
        LANDMARK_DOCK(null, RIVER_RANGE, "Ищу путь по руслу.") {
            @Override double score(CompanionBoatChannelRoute route, Step step) { return Double.NEGATIVE_INFINITY; }
            @Override boolean destination(CompanionBoatChannelRoute route, ServerLevel level, Step step) { return route.findBank(level, step); }
        },
        SEA("Вышли в море. Жду твою команду.", RIVER_RANGE, "Ищу проход к морю.") {
            @Override CompanionRiverVoyage voyage() { return new CompanionRiverVoyage(null); }
            @Override boolean stopsAtSea() { return true; }
            @Override boolean destination(CompanionBoatChannelRoute route, ServerLevel level, Step step) {
                return level.getBiome(BlockPos.containing(step.point())).is(BiomeTags.IS_OCEAN);
            }
        },
        OPEN_WATER("Вышли на открытую воду. Жду твою команду.", RANGE, "Ищу выход на открытую воду.") {
            @Override boolean destination(CompanionBoatChannelRoute route, ServerLevel level, Step step) {
                return route.openWater(level, BlockPos.containing(step.point()), false);
            }
        },
        LAKE("Вышли на широкую воду озера. Жду твою команду.", RANGE, "Ищу проход к озеру.") {
            @Override boolean destination(CompanionBoatChannelRoute route, ServerLevel level, Step step) {
                return route.openWater(level, BlockPos.containing(step.point()), true);
            }
        },
        MARKER(null, RANGE, "Ищу путь по руслу.") {
            @Override boolean destination(CompanionBoatChannelRoute route, ServerLevel level, Step step) {
                return route.atMarker(level, BlockPos.containing(step.point()));
            }
            @Override double score(CompanionBoatChannelRoute route, Step step) {
                if (route.shallow(step)) return Double.NEGATIVE_INFINITY;
                double gain = route.offsetToMarker(route.start) - route.offsetToMarker(step.point());
                return gain < 1 ? Double.NEGATIVE_INFINITY : gain * 3 - step.depth() * .1;
            }
        };

        final String arrival, reply;
        final int range;

        Goal(String arrival, int range, String reply) { this.arrival = arrival; this.range = range; this.reply = reply; }

        /** The river voyage that watches the banks for this goal, or null. */
        CompanionRiverVoyage voyage() { return null; }

        /** What ends the search; false for a route that only ends at its reach or at a bank. */
        boolean destination(CompanionBoatChannelRoute route, ServerLevel level, Step step) { return false; }

        /** The candidate's score, or negative infinity when it is no candidate. */
        double score(CompanionBoatChannelRoute route, Step step) {
            return route.shallow(step) ? Double.NEGATIVE_INFINITY : route.considerScore(step, .55, .13, 0);
        }

        /** Whether the end of the route keeps the starting direction (a heading keeps it; the rest turn along the last leg). */
        boolean keepsHeading() { return false; }

        /** Whether the river voyage stops at the open sea seen on the way. */
        boolean stopsAtSea() { return false; }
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
        this(owner, start, direction, goal, null, "", goal.voyage(), avoidRivers);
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
        range = goal.range;
        begin(start);
    }

    @Override public CompanionWaterRoute afterCorrection(Vec3 start, Vec3 course) {
        return new CompanionBoatChannelRoute(owner, start, course, goal, marker, markerName, river, avoidRivers);
    }

    String orderReply() { return goal.reply; }

    CompanionBoatChannelRoute dockIfSeen(ServerLevel level, net.minecraft.world.entity.vehicle.Boat seat) {
        if (river == null) return null;
        Vec3 landmark = river.observe(owner, level, seat, goal.stopsAtSea());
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
        double score = goal.score(this, step);
        if (score == Double.NEGATIVE_INFINITY) return;
        if (river != null && level.getBiome(BlockPos.containing(step.point())).is(BiomeTags.IS_RIVER)) score += 8;
        if (score > bestScore) {
            best = step;
            bestScore = score;
        }
    }

    private Vec3 offset(Step step) { return step.point().subtract(start); }

    private double forward(Step step) { return direction.dot(offset(step)); }

    private boolean shallow(Step step) { return step.depth() < 5; }

    /** The common score: forward weighted, side penalised, nearer and shallower preferred, with an optional forward bonus. */
    private double considerScore(Step step, double forwardWeight, double sideWeight, double forwardBonus) {
        Vec3 offset = offset(step);
        double forward = direction.dot(offset);
        double side = Math.abs(direction.x * offset.z - direction.z * offset.x);
        return forward * forwardWeight - side * sideWeight + offset.horizontalDistance() - step.depth() * .14 + forward * forwardBonus;
    }

    private boolean destination(ServerLevel level, Step step) {
        return goal.destination(this, level, step);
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
        if (!goal.keepsHeading() && smooth.size() > 1)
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
