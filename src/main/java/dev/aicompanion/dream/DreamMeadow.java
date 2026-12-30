package dev.aicompanion.dream;

import static dev.aicompanion.dream.DreamWorkshop.timber;

import dev.aicompanion.dream.DreamWorkshop.Piece;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.phys.AABB;

final class DreamMeadow {
    private DreamMeadow() { }

    private static final int RADIUS = 6;

    static int plan(List<Piece> plan) {
        for (int x : new int[]{-2, 2}) for (int y = 0; y <= 2; y++) timber(plan, x, y, 4);
        for (int x = -2; x <= 2; x++) for (int z = 2; z <= 4; z++) timber(plan, x, 3, z);
        for (int i = 2; i <= RADIUS; i++) fence(plan, i, -RADIUS);
        for (int i = -RADIUS + 1; i <= RADIUS; i++) fence(plan, RADIUS, i);
        for (int i = RADIUS - 1; i >= -RADIUS; i--) fence(plan, i, RADIUS);
        for (int i = RADIUS - 1; i >= -RADIUS; i--) fence(plan, -RADIUS, i);
        for (int i = -RADIUS + 1; i < -1; i++) fence(plan, i, -RADIUS);
        // Leave a three-block opening until both animals are safely inside.
        fence(plan, -1, -RADIUS);
        fence(plan, 1, -RADIUS);
        plan.add(new Piece(new BlockPos(0, 0, -RADIUS), Blocks.OAK_FENCE_GATE.defaultBlockState()));
        return RADIUS;
    }

    private static void fence(List<Piece> plan, int x, int z) {
        plan.add(new Piece(new BlockPos(x, 0, z), Blocks.OAK_FENCE.defaultBlockState()));
    }

    static boolean suitable(ServerLevel level, BlockPos center) {
        return check(level, center, true) == null;
    }

    static String check(ServerLevel level, BlockPos center) {
        return check(level, center, false);
    }

    private static String check(ServerLevel level, BlockPos center, boolean scouting) {
        int grass = 0, water = 0;
        for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++) {
            var pos = center.offset(x, 0, z);
            if (Math.abs(x) == 2 && z == 4) continue;
            var ground = level.getBlockState(pos.below());
            if (ground.is(Blocks.GRASS_BLOCK)) grass++;
            if (ground.is(Blocks.WATER) && level.getBlockState(pos.below(2)).isFaceSturdy(level, pos.below(2), Direction.UP)) water++;
            else if (!ground.is(Blocks.GRASS_BLOCK) && !ground.is(Blocks.DIRT)) return "Ищу ровный луг без ям.";
            for (int y = 0; y < 3; y++) {
                var space = level.getBlockState(pos.above(y));
                if (!space.isAir() && !space.is(Blocks.SHORT_GRASS) && !space.is(Blocks.TALL_GRASS)
                        && (!space.is(net.minecraft.tags.BlockTags.SMALL_FLOWERS) || space.is(Blocks.WITHER_ROSE)))
                    return "На лугу должно быть безопасно и просторно.";
            }
        }
        if (grass < 90 || water == 1) return "Ищу просторный луг с травой. Если есть пруд, нужен мелкий берег.";
        var gate = level.getBlockState(center.north(RADIUS));
        if (gate.getBlock() instanceof FenceGateBlock && gate.getValue(FenceGateBlock.OPEN)) return "Нужно закрыть калитку.";
        var animals = new java.util.HashMap<EntityType<?>, Integer>();
        var field = new AABB(center).inflate(5, 2, 5);
        int count = 0;
        for (var mob : level.getEntitiesOfClass(Mob.class, field, Mob::isAlive)) {
            if (mob instanceof Enemy || mob.getType() == EntityType.FOX || mob.getType() == EntityType.WOLF || mob.getTarget() != null)
                return "Сначала нужно защитить животных от хищников.";
            if (!(mob instanceof Animal animal)) continue;
            if (animal.isLeashed() || animal.isPassenger() || animal.isOnFire() || animal.hurtTime > 0
                    || animal.getHealth() < animal.getMaxHealth()) return "Животным нужен покой и свобода.";
            if (field.contains(animal.position())) animals.merge(mob.getType(), 1, Integer::sum);
            count++;
        }
        if (count > 9) return "На этом лугу тесно.";
        if (animals.values().stream().anyMatch(n -> n >= 2)) return null;
        return scouting && !nearbyPair(level, center).isEmpty() ? null : "Ищу луг с парой здоровых животных.";
    }

    private static List<Animal> nearbyPair(ServerLevel level, BlockPos center) {
        var byKind = new java.util.HashMap<EntityType<?>, Animal>();
        var nearby = level.getEntitiesOfClass(Animal.class, new AABB(center).inflate(24, 4, 24), Animal::isAlive);
        nearby.sort(java.util.Comparator.comparingDouble(a -> a.distanceToSqr(center.getCenter())));
        for (var a : nearby) {
            if (!(a.getType() == EntityType.COW || a.getType() == EntityType.SHEEP || a.getType() == EntityType.CHICKEN
                    || a.getType() == EntityType.PIG) || a.isBaby() || a.isLeashed() || a.isPassenger() || a.hasCustomName()
                    || a.isOnFire() || a.getHealth() < a.getMaxHealth() || a.getTarget() != null) continue;
            var other = byKind.put(a.getType(), a);
            // Use separate lanes through the opening instead of swapping targets as their distances change.
            if (other != null) return other.getX() <= a.getX() ? List.of(other, a) : List.of(a, other);
        }
        return List.of();
    }

    /** Free adults walk through the unfinished gate under their own navigation. Leave a blocked route alone. */
    static void invitePair(ServerLevel level, BlockPos center) {
        int side = -1;
        for (var animal : nearbyPair(level, center)) {
            var dest = center.offset(side, 0, 1);
            side = 1;
            if (new AABB(center).inflate(3, 2, 3).contains(animal.position())) continue;
            // Close the distance in legs when the pasture is beyond the animal's pathfinding range.
            if (animal.distanceToSqr(dest.getCenter()) > 14 * 14) {
                var middle = BlockPos.containing(animal.position().lerp(dest.getCenter(), .5));
                if (level.hasChunkAt(middle)) {
                    var ground = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, middle);
                    if (Math.abs(ground.getY() - center.getY()) <= 4 && walk(animal, ground)) continue;
                }
            }
            int z = animal.getBlockZ() - center.getZ();
            // A halfway point can land on the fence. Approach the opening before aiming through it.
            if (z < -RADIUS - 2 && walk(animal, dest.north(RADIUS + 3))) continue;
            if (walk(animal, dest) || walk(animal, center.north(RADIUS + 2)) || z <= 0) continue;
            int edge = animal.getX() < center.getX() + .5 ? -RADIUS - 2 : RADIUS + 2;
            if (!walk(animal, center.offset(edge, 0, -2)) && z > RADIUS)
                walk(animal, center.offset(edge, 0, RADIUS + 2));
        }
    }

    private static boolean walk(Animal animal, BlockPos dest) {
        var path = animal.getNavigation().createPath(dest, 0);
        return path != null && path.canReach() && animal.getNavigation().moveTo(path, 1.0);
    }
}
