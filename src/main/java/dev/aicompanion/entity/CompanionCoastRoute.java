package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Finds and follows the outside of a band of water set back from the shore. */
final class CompanionCoastRoute implements CompanionWaterRoute {
    private static final int SHORE_LEG = 24, ISLAND_LIMIT = 1024, COAST_LIMIT = 192, PER_TICK = 24;
    static final int DEFAULT_SETBACK = 10;
    private static final int MAX_SETBACK = 24, MIN_SETBACK = 2, BOAT_SEARCH_LIMIT = 4096, REACQUIRE_RANGE = 48;
    private static final int REJOIN_RANGE = 8, REJOIN_LIMIT = 128, DETOUR_MIN_SQR = 4 * 4;
    private static final int MAX_SHORE_RANGE = MAX_SETBACK + 2;
    private static final List<ShoreOffset> SHORE_OFFSETS = offsets();
    private record ShoreOffset(BlockPos offset, int distanceSqr) { }
    private record Facing(BlockPos cell, Direction tangent, boolean right) {
        Direction shoreSide() { return right ? tangent.getClockWise() : tangent.getCounterClockWise(); }
    }

    private final CompanionEntity owner;
    private final BlockPos islandCenter;
    private final int setback, setbackEdgeSqr, shoreRangeSqr;
    private BlockPos start;
    private Vec3 startPoint;
    private Vec3 direction;
    private final boolean guided, cruise, avoidRivers;
    private final Set<BlockPos> island = new HashSet<>();
    private final ArrayDeque<BlockPos> landToCheck = new ArrayDeque<>();
    private final ArrayDeque<BlockPos> waterToCheck = new ArrayDeque<>();
    private final Map<BlockPos, BlockPos> entryParents = new HashMap<>();
    private final Map<BlockPos, Integer> shoreDistances = new HashMap<>();
    private final Map<BlockPos, Boolean> landCells = new HashMap<>();
    private final Map<BlockPos, Integer> islandDistances = new HashMap<>();
    private final Set<Facing> visited = new HashSet<>();
    private final List<BlockPos> traced = new ArrayList<>();
    private final ArrayDeque<Facing> recentContour = new ArrayDeque<>();
    private final List<Facing> legContour = new ArrayList<>();
    private Boolean shoreOnRight;
    private List<Vec3> path, coastOption;
    private final ArrayDeque<BlockPos> detourStarts = new ArrayDeque<>();
    private CompanionBoatChannelRoute detour;
    private Vec3 landing;
    private Facing entry, facing, fallbackEntry, legStart;
    private double winding;
    private boolean exhausted;

    CompanionCoastRoute(CompanionEntity owner, Vec3 startPoint, Vec3 direction, Vec3 islandPoint, boolean guided, String aim) {
        this(owner, startPoint, direction, islandPoint, guided, requestedSetback(aim), "coast_ocean".equals(aim));
    }

    private CompanionCoastRoute(CompanionEntity owner, Vec3 startPoint, Vec3 direction, Vec3 islandPoint, boolean guided,
                               int setback, boolean avoidRivers) {
        this.owner = owner;
        this.avoidRivers = avoidRivers;
        this.setback = setback;
        setbackEdgeSqr = (setback - 1) * (setback - 1);
        shoreRangeSqr = (setback + 2) * (setback + 2);
        this.startPoint = startPoint;
        start = BlockPos.containing(startPoint);
        this.direction = direction;
        this.guided = guided;
        cruise = guided && islandPoint == null;
        islandCenter = islandPoint == null ? null : BlockPos.containing(islandPoint).atY(start.getY());
        if (islandCenter != null) {
            landToCheck.add(islandCenter);
            island.add(islandCenter);
        }
        waterToCheck.add(start);
        entryParents.put(start, start);
    }

    static boolean isCoastal(String aim) { return requestedSetback(aim) > 0; }

    static boolean invalidOrder(String aim) {
        if (aim == null) return false;
        String course = aim.startsWith("ride:") ? aim.substring("ride:".length()) : aim;
        return course.startsWith("coast:") && !isCoastal(course);
    }

    static int requestedSetback(String aim) {
        if ("coast".equals(aim) || "coast_ocean".equals(aim) || "island".equals(aim)) return DEFAULT_SETBACK;
        if (aim == null || !aim.startsWith("coast:")) return 0;
        try {
            int distance = Integer.parseInt(aim.substring("coast:".length()));
            return distance >= MIN_SETBACK && distance <= MAX_SETBACK ? distance : 0;
        } catch (NumberFormatException invalid) {
            return 0;
        }
    }

    static String setbackHint() {
        return "Назови отступ от " + MIN_SETBACK + " до " + MAX_SETBACK + " блоков.";
    }

    String courseReply() {
        String distance = "Буду держаться в " + setback + " блоках от берега, где хватит места.";
        return avoidRivers ? "Речные рукава обойду. " + distance : "Ищу путь вдоль берега. " + distance;
    }

    boolean matches(String aim, int distance) {
        if ("coast_ocean".equals(aim)) return avoidRivers;
        return !"island".equals(aim) && distance == setback;
    }

    boolean avoidsRivers() { return avoidRivers; }

    CompanionCoastRoute retarget(Vec3 point, Vec3 course, String aim) {
        boolean keepSea = "coast_ocean".equals(aim);
        return withSetback(point, course, keepSea ? setback : requestedSetback(aim), avoidRivers || keepSea);
    }

    private CompanionCoastRoute withSetback(Vec3 point, Vec3 course, int distance, boolean keepSea) {
        var adjusted = new CompanionCoastRoute(owner, point, course, islandCenter == null ? null : Vec3.atCenterOf(islandCenter),
                guided, distance, keepSea);
        adjusted.shoreOnRight = shoreOnRight;
        if (distance == setback && keepSea == avoidRivers) adjusted.recentContour.addAll(recentContour);
        return adjusted;
    }

    @Override public CompanionWaterRoute afterCorrection(Vec3 point, Vec3 course) {
        return withSetback(point, course, setback, avoidRivers);
    }

    @Override public boolean exhausted() { return exhausted; }
    @Override public List<Vec3> path() { return path; }
    @Override public Vec3 landing() { return landing; }
    @Override public Vec3 direction() { return direction; }
    @Override public Vec3 bankDirection() { return null; }
    @Override public boolean continuous() { return cruise; }
    static String completedTrip(CompanionWaterRoute route, String aim) {
        if (route instanceof CompanionCoastRoute coast) return coast.islandCenter == null ? "Проплыл вдоль берега" : "Обогнул остров";
        return isCoastal(aim) ? "Проплыл вдоль берега" : "Переплыл";
    }

    @Override public void nextSection() {
        if (detour != null) {
            Vec3 traveled = path.getLast().subtract(path.getFirst());
            restart(path.getLast(), traveled);
            return;
        }
        recentContour.addAll(legContour);
        while (recentContour.size() > SHORE_LEG * 3) recentContour.removeFirst();
        legContour.clear();
        path = null;
        legStart = facing;
        traced.clear();
        visited.clear();
        if (facing != null) visited.add(facing);
        entryParents.clear();
        if (entry == null) entryParents.put(start, start);
        shoreDistances.clear();
        landCells.clear();
    }

    void restart(Vec3 position, Vec3 course) {
        startPoint = position;
        start = BlockPos.containing(position);
        if (course.horizontalDistanceSqr() > .01) direction = course.normalize();
        detour = null;
        coastOption = null;
        path = null;
        exhausted = false;
        entry = facing = fallbackEntry = legStart = null;
        waterToCheck.clear();
        waterToCheck.add(start);
        entryParents.clear();
        entryParents.put(start, start);
        legContour.clear();
        traced.clear();
        visited.clear();
        shoreDistances.clear();
        landCells.clear();
    }

    @Override public void search(ServerLevel level) {
        if (path != null) return;
        if (cruise && exhausted && detour == null) beginDetour(level);
        if (exhausted) return;
        if (detour != null) {
            detour.search(level);
            path = detour.path();
            exhausted = detour.exhausted();
            if (coastOption != null && (path != null || exhausted)) chooseBypass();
            return;
        }
        if (!landToCheck.isEmpty()) { surveyIsland(level); return; }
        if (entry == null) findEntry(level);
        else for (int i = 0; i < PER_TICK && path == null && !exhausted; i++) trace(level);
        if (cruise && path != null) considerBypass(level);
        if (cruise && exhausted && path == null && detour == null) beginDetour(level);
    }

    private void considerBypass(ServerLevel level) {
        if (legStart == null) return;
        BlockPos anchor = legStart.cell();
        Direction forward = legStart.tangent();
        int advance = path.stream().mapToInt(point -> along(anchor, BlockPos.containing(point), forward)).max().orElse(0);
        if (advance >= SHORE_LEG / 2) return;
        BlockPos ahead = anchor.relative(forward, SHORE_LEG);
        if (water(level, ahead) && CompanionBoatRoute.clearWaterLine(owner, level, anchor, ahead,
                cell -> water(level, cell))) return;
        Vec3 from = path.getFirst();
        if (!startDetour(from, forwardVector(forward), CompanionBoatChannelRoute.Goal.HEADING)) return;
        coastOption = path;
        path = null;
    }

    private void chooseBypass() {
        BlockPos anchor = legStart.cell();
        Direction forward = legStart.tangent();
        int coastAdvance = coastOption.stream().mapToInt(point -> along(anchor, BlockPos.containing(point), forward)).max().orElse(0);
        if (path == null || along(anchor, BlockPos.containing(path.getLast()), forward) < coastAdvance + 4) {
            path = coastOption;
            detour = null;
            exhausted = false;
        }
        coastOption = null;
    }

    private void beginDetour(ServerLevel level) {
        // A narrow passage may have no contour at the requested distance. Reacquire one after crossing the restriction.
        BlockPos from = facing == null ? start : facing.cell();
        if (facing == null && coastDistance(level, from) > shoreRangeSqr) return;
        Vec3 ahead = legStart == null ? direction : forwardVector(legStart.tangent());
        startDetour(facing == null ? startPoint : Vec3.atCenterOf(from), ahead, CompanionBoatChannelRoute.Goal.COAST_BYPASS);
    }

    private boolean startDetour(Vec3 from, Vec3 ahead, CompanionBoatChannelRoute.Goal goal) {
        BlockPos cell = BlockPos.containing(from);
        if (detourStarts.stream().anyMatch(old -> old.distSqr(cell) < 16)) return false;
        detourStarts.addLast(cell);
        if (detourStarts.size() > 8) detourStarts.removeFirst();
        detour = new CompanionBoatChannelRoute(owner, from, ahead, goal, avoidRivers);
        exhausted = false;
        return true;
    }

    private static Vec3 forwardVector(Direction direction) { return Vec3.atLowerCornerOf(direction.getNormal()); }

    private static int along(BlockPos from, BlockPos to, Direction direction) {
        return (to.getX() - from.getX()) * direction.getStepX() + (to.getZ() - from.getZ()) * direction.getStepZ();
    }

    private void surveyIsland(ServerLevel level) {
        if (island.size() == 1 && !landAt(level, islandCenter)) { exhausted = true; return; }
        for (int i = 0; i < PER_TICK && !landToCheck.isEmpty(); i++) {
            BlockPos shore = landToCheck.remove();
            for (Direction side : Direction.Plane.HORIZONTAL) {
                var next = shore.relative(side);
                if (!level.hasChunkAt(next)) { exhausted = true; return; }
                if (!landAt(level, next) || !island.add(next)) continue;
                if (island.size() > ISLAND_LIMIT || next.distSqr(islandCenter) > 48 * 48) { exhausted = true; return; }
                landToCheck.add(next);
            }
        }
    }

    private void findEntry(ServerLevel level) {
        if (!startPoint.equals(Vec3.atCenterOf(start))
                && !CompanionBoatRoute.clearWaterLine(owner, level, startPoint, Vec3.atCenterOf(start), avoidRivers)) {
            exhausted = true;
            return;
        }
        boolean reacquiring = cruise && coastDistance(level, start) > shoreRangeSqr;
        int range = islandCenter != null ? 96 : reacquiring ? REACQUIRE_RANGE : Math.max(16, setback + 6);
        for (int i = 0; i < PER_TICK && !waterToCheck.isEmpty(); i++) {
            BlockPos cell = waterToCheck.remove();
            if (offShore(level, cell) && (shoreOnRight == null && !reacquiring || progressFromStart(cell) >= -2)) {
                Facing tangent = tangent(level, cell);
                if (tangent != null) {
                    if (islandCenter != null || alignment(tangent.tangent()) >= .5) { enter(tangent); return; }
                    if (fallbackEntry == null) fallbackEntry = tangent;
                }
            }
            if (entryParents.size() >= BOAT_SEARCH_LIMIT) continue;
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos next = cell.relative(side);
                if (next.distSqr(start) > range * range || entryParents.containsKey(next)
                        || reacquiring && progressFromStart(next) < -8 || !water(level, next)) continue;
                entryParents.put(next, cell);
                waterToCheck.add(next);
            }
        }
        if (waterToCheck.isEmpty()) {
            if (fallbackEntry == null) exhausted = true;
            else enter(fallbackEntry);
        }
    }

    private double progressFromStart(BlockPos cell) {
        return direction.x * (cell.getX() - start.getX()) + direction.z * (cell.getZ() - start.getZ());
    }

    private void enter(Facing tangent) {
        entry = facing = legStart = tangent;
        if (cruise) shoreOnRight = tangent.right();
        visited.add(tangent);
    }

    private double alignment(Direction heading) { return direction.x * heading.getStepX() + direction.z * heading.getStepZ(); }

    private Facing tangent(ServerLevel level, BlockPos cell) {
        double best = -2;
        Facing result = null;
        for (Direction heading : Direction.Plane.HORIZONTAL) for (boolean right : new boolean[]{true, false}) {
            var possible = new Facing(cell, heading, right);
            double along = alignment(heading);
            if (along <= best || shoreOnRight != null && (right != shoreOnRight || along < -.01 || doublesBack(possible))
                    || coastDistance(level, cell.relative(possible.shoreSide())) > setbackEdgeSqr) continue;
            best = along;
            result = possible;
        }
        return result;
    }

    private void trace(ServerLevel level) {
        Direction shore = facing.shoreSide();
        for (Direction turn : new Direction[]{shore, facing.tangent(), shore.getOpposite(), facing.tangent().getOpposite()}) {
            BlockPos next = facing.cell().relative(turn);
            var following = new Facing(next, turn, facing.right());
            if (cruise && (turn == facing.tangent().getOpposite() || visited.contains(following) || doublesBack(following))) continue;
            if (!offShore(level, next)) continue;
            if (islandCenter != null) {
                Vec3 before = Vec3.atCenterOf(facing.cell()).subtract(Vec3.atCenterOf(islandCenter));
                Vec3 after = Vec3.atCenterOf(next).subtract(Vec3.atCenterOf(islandCenter));
                winding += Math.atan2(before.x * after.z - before.z * after.x, before.dot(after));
            }
            facing = following;
            traced.add(next);
            if (cruise) legContour.add(following);
            boolean loop = islandCenter != null && next.equals(entry.cell()) && Math.abs(winding) >= 6;
            if (cruise && traced.size() >= SHORE_LEG || guided && loop) {
                path = waypoints(coastPath(level));
            } else if (!cruise && (islandCenter == null && traced.size() >= SHORE_LEG || loop)) {
                finish(level, next);
            } else if (!visited.add(facing) || traced.size() >= COAST_LIMIT) {
                exhausted = true;
            }
            return;
        }
        if (cruise && rejoin(level)) {
            if (traced.size() >= SHORE_LEG) path = waypoints(coastPath(level));
            return;
        }
        if (cruise && !traced.isEmpty()) path = waypoints(coastPath(level));
        exhausted = true;
    }

    private boolean doublesBack(Facing next) {
        return recentContour.stream().anyMatch(old -> retraces(next, old))
                || legContour.stream().anyMatch(old -> retraces(next, old));
    }

    private static boolean retraces(Facing next, Facing old) {
        double distance = next.cell().distSqr(old.cell());
        return distance == 0 || next.tangent() == old.tangent().getOpposite() && distance <= 25;
    }

    /** Cross a short break in the contour, then resume the normal setback on the same side. */
    private boolean rejoin(ServerLevel level) {
        BlockPos origin = facing.cell();
        Direction ahead = facing.tangent();
        var queue = new ArrayDeque<BlockPos>();
        var parents = new HashMap<BlockPos, BlockPos>();
        queue.add(origin);
        parents.put(origin, origin);
        while (!queue.isEmpty()) {
            BlockPos cell = queue.remove();
            if (cell != origin && offShore(level, cell)) {
                Facing continuation = rejoinFacing(level, cell);
                if (continuation != null) {
                    var detour = pathFrom(cell, origin, parents);
                    traced.addAll(detour.subList(1, detour.size()));
                    legContour.add(continuation);
                    facing = continuation;
                    visited.add(continuation);
                    return true;
                }
            }
            if (parents.size() >= REJOIN_LIMIT) continue;
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos next = cell.relative(side);
                int progress = along(origin, next, ahead);
                if (parents.containsKey(next) || next.distSqr(origin) > REJOIN_RANGE * REJOIN_RANGE || progress < -1
                        || distance(level, next, false) < Math.min(DETOUR_MIN_SQR, setback * setback) || !water(level, next)) continue;
                parents.put(next, cell);
                queue.add(next);
            }
        }
        return false;
    }

    private Facing rejoinFacing(ServerLevel level, BlockPos cell) {
        Direction shore = facing.shoreSide();
        for (Direction tangent : new Direction[]{facing.tangent(), shore, shore.getOpposite()}) {
            Facing resumed = new Facing(cell, tangent, facing.right());
            BlockPos ahead = cell.relative(tangent);
            if (!visited.contains(resumed) && !visited.contains(new Facing(ahead, tangent, facing.right()))
                    && !doublesBack(resumed) && !doublesBack(new Facing(ahead, tangent, facing.right())) && coastDistance(level, cell.relative(resumed.shoreSide())) <= setbackEdgeSqr && offShore(level, ahead))
                return resumed;
        }
        return null;
    }

    private void finish(ServerLevel level, BlockPos last) {
        // The contour ends out on the water. Find a short final approach to a dry step off the boat.
        var queue = new ArrayDeque<BlockPos>();
        var parents = new HashMap<BlockPos, BlockPos>();
        queue.add(last);
        parents.put(last, last);
        while (!queue.isEmpty()) {
            BlockPos cell = queue.remove();
            Vec3 bank = CompanionBoatRoute.bank(owner, level, CompanionBoatRoute.surface(level, cell), null);
            if (bank != null) {
                var result = coastPath(level);
                appendSmoothed(level, result, pathFrom(cell, last, parents), false);
                path = waypoints(result);
                landing = bank;
                return;
            }
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos next = cell.relative(side);
                if (next.distSqr(last) > shoreRangeSqr || parents.containsKey(next) || !water(level, next)) continue;
                parents.put(next, cell);
                queue.add(next);
            }
        }
        exhausted = true;
    }

    private boolean offShore(ServerLevel level, BlockPos cell) {
        return distance(level, cell, false) > setbackEdgeSqr && water(level, cell)
                && coastDistance(level, cell) <= shoreRangeSqr;
    }

    private ArrayList<BlockPos> coastPath(ServerLevel level) {
        var result = new ArrayList<BlockPos>();
        if (!entryParents.isEmpty()) appendSmoothed(level, result, pathFrom(entry.cell(), start, entryParents), false);
        appendSmoothed(level, result, traced, true);
        return result;
    }

    private List<Vec3> waypoints(List<BlockPos> cells) {
        if (cells.isEmpty()) return List.of();
        var points = new ArrayList<Vec3>();
        if (cells.getFirst().equals(start) && !startPoint.equals(Vec3.atCenterOf(start))) points.add(startPoint);
        cells.forEach(cell -> points.add(Vec3.atCenterOf(cell)));
        return List.copyOf(points);
    }

    private void appendSmoothed(ServerLevel level, List<BlockPos> path, List<BlockPos> points, boolean keepSetback) {
        CompanionBoatRoute.appendShortcuts(owner, level, path, points,
                cell -> keepSetback ? offShore(level, cell) : water(level, cell));
    }

    boolean withinSetback(ServerLevel level, BlockPos turn, BlockPos cell) {
        return allows(level, cell) && (!offShore(level, turn) || offShore(level, cell));
    }

    boolean allows(ServerLevel level, BlockPos cell) {
        return CompanionBoatRoute.allowsWater(level, cell, avoidRivers);
    }

    /** Vanilla drag and collisions can end a diagonal step in either cell beside its destination. */
    boolean allowsStep(ServerLevel level, Vec3 from, Vec3 to) {
        BlockPos start = BlockPos.containing(from);
        BlockPos end = BlockPos.containing(to);
        if (start.equals(end)) return true;
        if (!allows(level, end)) return false;
        if (start.getX() == end.getX() || start.getZ() == end.getZ()) return true;
        return allows(level, new BlockPos(end.getX(), end.getY(), start.getZ()))
                && allows(level, new BlockPos(start.getX(), end.getY(), end.getZ()));
    }

    private boolean water(ServerLevel level, BlockPos cell) {
        return allows(level, cell) && CompanionBoatRoute.water(owner, level, cell);
    }

    private int coastDistance(ServerLevel level, BlockPos cell) { return distance(level, cell, islandCenter != null); }

    private int distance(ServerLevel level, BlockPos cell, boolean onlyIsland) {
        return (onlyIsland ? islandDistances : shoreDistances).computeIfAbsent(cell, at -> {
            for (ShoreOffset sample : SHORE_OFFSETS) {
                if (sample.distanceSqr() > shoreRangeSqr) break;
                BlockPos candidate = at.offset(sample.offset());
                if (onlyIsland ? island.contains(candidate) : landCells.computeIfAbsent(candidate, pos -> landAt(level, pos)))
                    return sample.distanceSqr();
            }
            return shoreRangeSqr + 1;
        });
    }

    private static boolean landAt(ServerLevel level, BlockPos cell) {
        return level.hasChunkAt(cell) && !level.getFluidState(cell).is(FluidTags.WATER)
                && (!level.getBlockState(cell).getCollisionShape(level, cell).isEmpty()
                || !level.getBlockState(cell.above()).getCollisionShape(level, cell.above()).isEmpty());
    }

    private static List<BlockPos> pathFrom(BlockPos end, BlockPos start, Map<BlockPos, BlockPos> parents) {
        var result = new ArrayList<BlockPos>();
        for (BlockPos step = end; !step.equals(start); step = parents.get(step)) result.add(step);
        result.add(start);
        return result.reversed();
    }

    private static List<ShoreOffset> offsets() {
        var result = new ArrayList<ShoreOffset>();
        int limit = MAX_SHORE_RANGE * MAX_SHORE_RANGE;
        for (BlockPos offset : BlockPos.betweenClosed(-MAX_SHORE_RANGE, 0, -MAX_SHORE_RANGE, MAX_SHORE_RANGE, 0, MAX_SHORE_RANGE)) {
            int distanceSqr = offset.getX() * offset.getX() + offset.getZ() * offset.getZ();
            if (distanceSqr <= limit) result.add(new ShoreOffset(offset.immutable(), distanceSqr));
        }
        result.sort(Comparator.comparingInt(ShoreOffset::distanceSqr));
        return List.copyOf(result);
    }
}
