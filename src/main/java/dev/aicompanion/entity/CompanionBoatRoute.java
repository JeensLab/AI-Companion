package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

/** A bounded search over the water surface. Both the hull and its rider must fit. */
final class CompanionBoatRoute implements CompanionWaterRoute {
    private static final int RANGE = 96, HALF_WIDTH = 16, VISITS = 4096, PER_TICK = 64, ONWARD = 8;
    private static final double STEP = 2.5, LANDMARK_BANK_RANGE = 16, RIVER_MARGIN = .35;
    record Launch(BlockPos water, Vec3 bank) { }

    private final CompanionEntity owner;
    private final BlockPos start;
    private final Vec3 direction;
    private final boolean alreadyAfloat;
    private final Vec3 requiredSide, landmark;
    private final ArrayDeque<BlockPos> open = new ArrayDeque<>();
    private final Map<BlockPos, BlockPos> parents = new HashMap<>();
    private List<Vec3> path;
    private Vec3 landing;
    /** The ferry's (CompanionFerryRoute): which land will do; null, any. */
    private Predicate<Vec3> accepts;

    void accept(Predicate<Vec3> land) { accepts = land; }
    private BlockPos bestDock;
    private double bestLandmarkDistance = LANDMARK_BANK_RANGE * LANDMARK_BANK_RANGE;

    CompanionBoatRoute(CompanionEntity owner, BlockPos start, Vec3 direction, boolean alreadyAfloat, Vec3 requiredSide, Vec3 landmark) {
        this.owner = owner;
        this.start = start;
        this.direction = direction;
        this.alreadyAfloat = alreadyAfloat;
        this.requiredSide = requiredSide;
        this.landmark = landmark;
        open.add(start);
        parents.put(start, start);
    }

    @Override public CompanionWaterRoute afterCorrection(Vec3 point, Vec3 course) {
        if (landmark == null && !direction.equals(Vec3.ZERO)) return null;
        Vec3 toward = landmark == null ? direction : landmark.subtract(point).multiply(1, 0, 1).normalize();
        return new CompanionBoatRoute(owner, BlockPos.containing(point), toward, true, null, landmark);
    }

    @Override public List<Vec3> path() { return path; }
    @Override public Vec3 landing() { return landing; }
    @Override public Vec3 direction() { return direction; }
    @Override public boolean exhausted() { return open.isEmpty(); }
    @Override public Vec3 bankDirection() { return direction.equals(Vec3.ZERO) ? null : direction; }

    static CompanionBoatRoute nearestBank(CompanionEntity owner, ServerLevel level, Vec3 water) {
        var route = new CompanionBoatRoute(owner, BlockPos.containing(water), Vec3.ZERO, true, null, null);
        Vec3 shore = bank(owner, level, surface(level, water), null);
        if (shore != null && !water.equals(Vec3.atCenterOf(route.start))) {
            route.landing = shore;
            route.path = List.of(water);
        }
        return route;
    }

    @Override public void search(ServerLevel level) {
        for (int i = 0; i < PER_TICK && !open.isEmpty() && path == null; i++) {
            BlockPos cell = open.remove();
            Vec3 offset = Vec3.atCenterOf(cell).subtract(Vec3.atCenterOf(start));
            double ahead = offset.dot(direction);
            double spread = requiredSide == null ? .75 : .3;
            if (ahead >= (alreadyAfloat ? 0 : 3) && side(offset) <= Math.max(2, ahead * spread)
                    && (landmark == null || horizontalDistanceSqr(landmark, Vec3.atCenterOf(cell))
                        <= (LANDMARK_BANK_RANGE + STEP) * (LANDMARK_BANK_RANGE + STEP))) {
                Vec3 shore = bank(owner, level, surface(level, cell), bankDirection());
                // At the far corner of its reach there is no getting out once the boat stops a little short (the ferry leaves that margin).
                if (shore != null && (accepts == null || accepts.test(shore) && horizontalDistanceSqr(shore, Vec3.atCenterOf(cell)) <= (STEP - .3) * (STEP - .3))
                        && (requiredSide == null || shore.subtract(Vec3.atCenterOf(start)).dot(requiredSide) >= 3)) {
                    if (landmark == null) { landing = shore; buildPath(level, cell); return; }
                    double distance = horizontalDistanceSqr(landmark, shore);
                    if (distance <= bestLandmarkDistance && (bestDock == null || distance < bestLandmarkDistance)) {
                        bestLandmarkDistance = distance;
                        bestDock = cell;
                        landing = shore;
                    }
                }
            }
            if (parents.size() >= VISITS) continue;
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos next = cell.relative(side);
                Vec3 delta = Vec3.atCenterOf(next).subtract(Vec3.atCenterOf(start));
                if (parents.containsKey(next) || delta.horizontalDistanceSqr() > RANGE * RANGE
                        || delta.dot(direction) < -2 || side(delta) > HALF_WIDTH || !water(owner, level, next)) continue;
                parents.put(next, cell);
                open.add(next);
            }
        }
        if (open.isEmpty() && bestDock != null) buildPath(level, bestDock);
    }

    private void buildPath(ServerLevel level, BlockPos dock) {
        var route = new ArrayList<BlockPos>();
        for (BlockPos step = dock; !step.equals(start); step = parents.get(step)) route.add(step);
        route.add(start);
        var steps = route.reversed();
        var direct = new ArrayList<BlockPos>();
        int offshore = steps.size() - 1;
        while (landing != null && offshore > 0 && horizontalDistanceSqr(Vec3.atCenterOf(steps.get(offshore)), landing) < 16) offshore--;
        appendShortcuts(owner, level, direct, steps.subList(0, offshore + 1), cell -> water(owner, level, cell));
        appendShortcuts(owner, level, direct, steps.subList(offshore + 1, steps.size()), cell -> water(owner, level, cell));
        path = direct.stream().map(Vec3::atCenterOf).toList();
    }

    static Vec3 pointedLandmark(ServerPlayer player, String slot) {
        var hit = aimedBlock(player, slot, ClipContext.Fluid.NONE);
        return hit == null ? null : hit.getLocation();
    }

    static String noLandmark(String slot) {
        return CompanionOrderSight.missing(slot, "Наведи прицел на ориентир на другом берегу и повтори команду.", "Не нашёл посередине экрана ориентира на другом берегу.");
    }

    /** {@code slot}: the picture the order was given over (CompanionOrderSight), or «auto» for the player's own look. */
    static net.minecraft.world.phys.BlockHitResult aimedBlock(ServerPlayer player, String slot, ClipContext.Fluid fluids) {
        ServerLevel level = player.serverLevel();
        var shown = CompanionOrderSight.parse(slot);
        if (shown != null && !shown.near(CompanionEvents.getOwnedCompanion(player), level)) return null;
        Vec3 from = shown != null ? shown.eye() : player.getEyePosition();
        Vec3 to = from.add((shown != null ? shown.look() : player.getLookAngle()).scale(128));
        ClipContext ray = new ClipContext(from, to, ClipContext.Block.COLLIDER, fluids, player);
        Optional<net.minecraft.world.phys.BlockHitResult> aimed = BlockGetter.traverseBlocks(from, to, ray, (context, pos) -> {
            if (!level.hasChunkAt(pos)) return Optional.empty();
            var state = level.getBlockState(pos);
            var hit = level.clipWithInteractionOverride(from, to, pos, context.getBlockShape(state, level, pos), state);
            var fluid = context.getFluidShape(level.getFluidState(pos), level, pos).clip(from, to, pos);
            if (hit == null || fluid != null && from.distanceToSqr(fluid.getLocation()) < from.distanceToSqr(hit.getLocation())) hit = fluid;
            return hit == null ? null : Optional.of(hit);
        }, context -> Optional.empty());
        return aimed.orElse(null);
    }

    private static double horizontalDistanceSqr(Vec3 a, Vec3 b) { return a.subtract(b).horizontalDistanceSqr(); }

    private double side(Vec3 offset) { return Math.abs(offset.x * direction.z - offset.z * direction.x); }

    static List<Launch> launches(CompanionEntity owner, ServerLevel level, Vec3 direction) {
        var starts = new ArrayList<Launch>();
        var seen = new HashSet<BlockPos>();
        Vec3 ahead = direction == null ? new Vec3(0, 0, 1) : direction;
        Vec3 right = new Vec3(-ahead.z, 0, ahead.x);
        int minimum = direction == null ? -10 : 0, maximum = direction == null ? 10 : 24;
        int width = direction == null ? 10 : 6;
        for (int forward = minimum; forward <= maximum; forward++) for (int lateral = -width; lateral <= width; lateral++) {
            BlockPos column = BlockPos.containing(owner.position().add(ahead.scale(forward)).add(right.scale(lateral)));
            if (!seen.add(column) || !level.hasChunkAt(column)) continue;
            // A wooded slope stands five and more blocks over its water: down to it he walks (game 30.12: «плывём» refused on the very shore he asked at).
            for (int dy = -8; dy <= 2; dy++) {
                BlockPos cell = column.offset(0, dy, 0);
                if (!water(owner, level, cell)) continue;
                Vec3 bank = bank(owner, level, surface(level, cell), direction == null ? null : direction.scale(-1));
                if (bank != null) starts.add(new Launch(cell, bank));
            }
        }
        starts.sort(Comparator.comparingDouble(site -> owner.distanceToSqr(site.bank())));
        return starts.stream().limit(4).toList();
    }

    static Vec3 surface(ServerLevel level, BlockPos cell) {
        return new Vec3(cell.getX() + .5, cell.getY() + level.getFluidState(cell).getHeight(level, cell) - .04, cell.getZ() + .5);
    }

    static Vec3 boardingPoint(CompanionEntity owner, ServerLevel level, Boat seat, boolean boardOnly, boolean withPlayer) {
        if (boardOnly) return fits(owner, level, seat.position()) ? Vec3.atCenterOf(seat.blockPosition()) : null;
        return departure(owner, level, seat, withPlayer ? .5 : 1);
    }

    static boolean seekLooseBoat(CompanionEntity owner, ServerLevel level) {
        var found = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, owner.getBoundingBox().inflate(12),
                item -> item.isAlive() && owner.distanceToSqr(item) <= 144 && owner.hasLineOfSight(item) && owner.loot.isLoose(item)
                        && item.getItem().getItem() instanceof net.minecraft.world.item.BoatItem
                        && !item.getItem().is(net.minecraft.tags.ItemTags.CHEST_BOATS)
                        && !item.getPersistentData().getBoolean(CompanionPlayersThings.MARK));
        var nearest = found.stream().min(Comparator.comparingDouble(owner::distanceToSqr));
        nearest.ifPresent(item -> owner.loot.claim(List.of(item)));
        return nearest.isPresent();
    }

    /** By the player's own look. */
    static List<Boat> nearbyBoats(CompanionEntity owner, ServerLevel level, ServerPlayer player, Predicate<Boat> available) { return nearbyBoats(owner, level, player, "auto", available); }

    static List<Boat> nearbyBoats(CompanionEntity owner, ServerLevel level, ServerPlayer player, String slot, Predicate<Boat> available) {
        Vec3 eye = player.getEyePosition();
        var shown = CompanionOrderSight.parse(slot);
        Vec3 from = shown != null ? shown.eye() : eye;
        Vec3 sight = from.add((shown != null ? shown.look() : player.getLookAngle()).scale(16));
        var boats = level.getEntitiesOfClass(Boat.class, owner.getBoundingBox().inflate(16),
                boat -> boat.getBoundingBox().distanceToSqr(eye) <= 16 * 16 && available.test(boat));
        boats.sort(Comparator.<Boat, Boolean>comparing(boat -> boat.getBoundingBox().inflate(.2).clip(from, sight).isEmpty())
                .thenComparingDouble(boat -> boat.getBoundingBox().distanceToSqr(eye)));
        return boats;
    }

    private static final double BOARDING_REACH = 3;

    static boolean withinReach(CompanionEntity owner, ServerLevel level, Boat seat) {
        Vec3 eye = owner.getEyePosition();
        var bounds = seat.getBoundingBox();
        if (bounds.distanceToSqr(eye) > BOARDING_REACH * BOARDING_REACH) return false;
        if (clearReach(owner, level, eye, bounds.getCenter())) return true;
        var box = bounds.inflate(-.05);
        Vec3 edge = new Vec3(Mth.clamp(eye.x, box.minX, box.maxX), Mth.clamp(eye.y, box.minY, box.maxY),
                Mth.clamp(eye.z, box.minZ, box.maxZ));
        return eye.distanceToSqr(edge) <= BOARDING_REACH * BOARDING_REACH && clearReach(owner, level, eye, edge);
    }

    private static boolean clearReach(CompanionEntity owner, ServerLevel level, Vec3 eye, Vec3 target) {
        return level.clip(new ClipContext(eye, target, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, owner)).getType() == HitResult.Type.MISS;
    }

    static void appendShortcuts(CompanionEntity owner, ServerLevel level, List<BlockPos> path, List<BlockPos> points,
                                Predicate<BlockPos> allowed) {
        if (points.isEmpty()) return;
        if (path.isEmpty()) path.add(points.getFirst());
        for (int i = 0; i < points.size();) {
            BlockPos from = path.getLast();
            if (from.equals(points.get(i))) { i++; continue; }
            int next = Math.min(points.size() - 1, i + 35);
            while (next > i && !clearWaterLine(owner, level, from, points.get(next), allowed)) next--;
            path.add(points.get(next));
            i = next + 1;
        }
    }

    static boolean clearWaterLine(CompanionEntity owner, ServerLevel level, BlockPos from, BlockPos to, Predicate<BlockPos> allowed) {
        return clearWaterLine(owner, level, surface(level, from), surface(level, to), from.getY(), allowed, false);
    }

    static boolean clearWaterLine(CompanionEntity owner, ServerLevel level, Vec3 from, Vec3 to, int waterY,
                                  Predicate<BlockPos> allowed, boolean includeEnd) {
        int samples = Math.max(1, (int)Math.ceil(from.distanceTo(to) * 4));
        int last = includeEnd ? samples : samples - 1;
        for (int i = 1; i <= last; i++) {
            Vec3 point = from.lerp(to, (double)i / samples);
            BlockPos cell = BlockPos.containing(point.x, waterY, point.z);
            if (!allowed.test(cell) || !fits(owner, level, point)) return false;
        }
        return true;
    }

    static boolean water(CompanionEntity owner, ServerLevel level, BlockPos cell) {
        return surfaceWater(level, cell) && fits(owner, level, surface(level, cell));
    }

    static boolean surfaceWater(ServerLevel level, BlockPos cell) {
        if (!level.hasChunkAt(cell)) return false;
        var fluid = level.getFluidState(cell);
        return fluid.is(FluidTags.WATER) && fluid.isSource() && !level.getFluidState(cell.above()).is(FluidTags.WATER);
    }

    static Vec3 surface(ServerLevel level, Vec3 point) {
        BlockPos cell = BlockPos.containing(point);
        return new Vec3(point.x, surface(level, cell).y, point.z);
    }

    static boolean water(CompanionEntity owner, ServerLevel level, Vec3 point) {
        return surfaceWater(level, BlockPos.containing(point)) && fits(owner, level, surface(level, point));
    }

    static boolean clearWaterLine(CompanionEntity owner, ServerLevel level, Vec3 from, Vec3 to) {
        return clearWaterLine(owner, level, from, to, false);
    }

    static boolean clearWaterLine(CompanionEntity owner, ServerLevel level, Vec3 from, Vec3 to, boolean avoidRivers) {
        return Mth.floor(from.y) == Mth.floor(to.y) && surfaceWater(level, BlockPos.containing(from))
                && surfaceWater(level, BlockPos.containing(to)) && clearWaterLine(owner, level, surface(level, from), surface(level, to),
                        Mth.floor(from.y), cell -> surfaceWater(level, cell) && allowsWater(level, cell, avoidRivers), true)
                && (!avoidRivers || clearOfRivers(level, from, to));
    }

    /**
     * The boat rides a few tenths off its line, and the helm refuses a step into a river cell: keep those cells off the line's sides too.
     * Not in the cell the line starts from: he is there already, and the helm lets him move inside one cell.
     */
    private static boolean clearOfRivers(ServerLevel level, Vec3 from, Vec3 to) {
        Vec3 along = to.subtract(from).multiply(1, 0, 1);
        Vec3 side = along.lengthSqr() < 1e-6 ? Vec3.ZERO : new Vec3(-along.z, 0, along.x).normalize().scale(RIVER_MARGIN);
        int samples = Math.max(1, (int)Math.ceil(from.distanceTo(to) * 4));
        for (int i = 0; i <= samples; i++) {
            Vec3 point = from.lerp(to, (double)i / samples);
            if (BlockPos.containing(point).equals(BlockPos.containing(from))) continue;
            if (!allowsWater(level, BlockPos.containing(point.add(side)), true)
                    || !allowsWater(level, BlockPos.containing(point.subtract(side)), true)) return false;
        }
        return true;
    }

    static boolean allowsWater(ServerLevel level, BlockPos cell, boolean avoidRivers) {
        return !avoidRivers || level.hasChunkAt(cell) && !level.getBiome(cell).is(BiomeTags.IS_RIVER);
    }

    /** A hull at the shoreline can be afloat even when the center of its block is obstructed. */
    static Vec3 departurePoint(CompanionEntity owner, ServerLevel level, Boat seat) {
        return departure(owner, level, seat, .5);
    }

    private static Vec3 departure(CompanionEntity owner, ServerLevel level, Boat seat, double spacing) {
        var hull = seat.getBoundingBox();
        AABB bottom = new AABB(hull.minX, hull.minY - .3, hull.minZ, hull.maxX, hull.minY, hull.maxZ);
        if (!loaded(level, bottom) || !seat.onGround() && !touchesWater(level, bottom)) return null;
        Vec3 spot = seat.position();
        BlockPos center = seat.blockPosition();
        Vec3 best = null;
        double nearest = STEP * STEP;
        for (int dy = -1; dy <= 1; dy++) for (double dx = -2; dx <= 2; dx += spacing) for (double dz = -2; dz <= 2; dz += spacing) {
            Vec3 point = Vec3.atCenterOf(center).add(dx, dy, dz);
            double distance = horizontalDistanceSqr(spot, point);
            if (distance >= nearest || !water(owner, level, point)) continue;
            Vec3 target = surface(level, point);
            if (Math.abs(target.y - spot.y) > .7 || !clearDeparture(owner, level, spot, target)) continue;
            best = point;
            nearest = distance;
        }
        return best;
    }

    private static boolean touchesWater(ServerLevel level, AABB bottom) {
        for (BlockPos cell : BlockPos.betweenClosed(BlockPos.containing(bottom.minX, bottom.minY, bottom.minZ),
                BlockPos.containing(bottom.maxX, bottom.maxY, bottom.maxZ))) {
            var fluid = level.getFluidState(cell);
            if (fluid.is(FluidTags.WATER) && cell.getY() + fluid.getHeight(level, cell) >= bottom.minY) return true;
        }
        return false;
    }

    private static boolean clearDeparture(CompanionEntity owner, ServerLevel level, Vec3 from, Vec3 surface) {
        Vec3 to = new Vec3(surface.x, from.y, surface.z);
        int samples = Math.max(1, (int)Math.ceil(from.distanceTo(to) * 4));
        for (int i = 1; i <= samples; i++) {
            Vec3 point = from.lerp(to, (double)i / samples);
            if (!fits(owner, level, point)) return false;
            // A beached boat can row over its sandy lip. Do not lead it across an unsupported drop.
            var hull = EntityType.BOAT.getDimensions().makeBoundingBox(point);
            var bottom = new AABB(hull.minX, hull.minY - .3, hull.minZ, hull.maxX, hull.minY, hull.maxZ);
            if (level.noBlockCollision(owner, bottom) && !touchesWater(level, bottom)) return false;
        }
        return true;
    }

    static boolean fits(CompanionEntity owner, ServerLevel level, Vec3 spot) {
        AABB hull = EntityType.BOAT.getDimensions().makeBoundingBox(spot);
        AABB rider = owner.getType().getDimensions().makeBoundingBox(spot.add(0, .4, 0));
        AABB space = hull.minmax(rider);
        if (!loaded(level, space) || !level.getWorldBorder().isWithinBounds(space)
                || !level.noBlockCollision(owner, hull) || !level.noBlockCollision(owner, rider)) return false;
        for (BlockPos cell : BlockPos.betweenClosed(BlockPos.containing(space.minX, space.minY, space.minZ),
                BlockPos.containing(space.maxX, space.maxY, space.maxZ))) {
            if (CompanionLava.at(level, cell)) return false;
        }
        return true;
    }

    /** The last step of a launch or a boarding: straight to the bank cell beside him. */
    static boolean approachBank(CompanionEntity owner, ServerLevel level, Vec3 bank) {
        Vec3 offset = bank.subtract(owner.position());
        if (!owner.onGround() || offset.lengthSqr() <= .09 || offset.lengthSqr() > 4 || Math.abs(offset.y) >= .15
                || !level.noBlockCollision(owner, owner.getBoundingBox().expandTowards(offset))
                || !CompanionMiningNavigation.standable(owner, BlockPos.containing(owner.position().lerp(bank, .5)))) return false;
        owner.getNavigation().stop();
        owner.getMoveControl().setWantedPosition(bank.x, bank.y, bank.z, .7);
        return true;
    }

    static boolean walkToBank(CompanionWork work, Vec3 bank) {
        var owner = work.owner;
        if (!work.route.legOver()) return true;
        if (!owner.onGround() && !owner.isInWater()) return true;
        // Launching needs the actual bank cell. A nearby higher step can still be out of reach.
        var reach = work.route.cells(Set.of(BlockPos.containing(bank)), 0);
        if (reach.busy() || CompanionRoute.NOT_SEARCHED.equals(reach.reason())) return true;
        if (!reach.found() || reach.path().getNodeCount() < 2) return false;
        work.route.walk(reach.path());
        return true;
    }

    /** No bank in reach: the way to the farthest water seen ahead, to look again from there; null when it is hardly any farther. */
    List<Vec3> onward(ServerLevel level) {
        BlockPos far = parents.keySet().stream().max(Comparator.comparingDouble(this::ahead)).orElse(start);
        if (ahead(far) < ONWARD) return null;
        buildPath(level, far);
        return path;
    }

    private double ahead(BlockPos cell) { return Vec3.atCenterOf(cell).subtract(Vec3.atCenterOf(start)).dot(direction); }

    static Vec3 bank(CompanionEntity owner, ServerLevel level, Vec3 boat, Vec3 direction) {
        Vec3 best = null;
        BlockPos center = BlockPos.containing(boat);
        AABB hull = EntityType.BOAT.getDimensions().makeBoundingBox(boat);
        if (!loaded(level, hull.inflate(STEP, 0, STEP))) return null;
        for (BlockPos feet : BlockPos.betweenClosed(center.offset(-2, 0, -2), center.offset(2, 2, 2))) {
            Vec3 offset = Vec3.atBottomCenterOf(feet).subtract(boat);
            if (offset.horizontalDistanceSqr() > STEP * STEP || direction != null && offset.dot(direction) < .5
                    || !level.getFluidState(feet).isEmpty() || !level.getFluidState(feet.below()).isEmpty()) continue;
            Vec3 spot = DismountHelper.findSafeDismountLocation(owner.getType(), level, feet, true);
            if (spot == null || spot.y < boat.y - .5 || spot.y > boat.y + 1.8
                    || best != null && spot.distanceToSqr(boat) >= best.distanceToSqr(boat)) continue;
            AABB box = owner.getType().getDimensions().makeBoundingBox(spot);
            if (box.intersects(hull) || !level.getWorldBorder().isWithinBounds(box)
                    || !DismountHelper.canDismountTo(level, owner, box)) continue;
            Vec3 eye = boat.add(0, 1.5, 0);
            if (level.clip(new ClipContext(eye, spot.add(0, .9, 0), ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, owner)).getType() == HitResult.Type.MISS) best = spot;
        }
        return best;
    }

    private static boolean loaded(ServerLevel level, AABB box) {
        return level.hasChunksAt(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ));
    }
}
