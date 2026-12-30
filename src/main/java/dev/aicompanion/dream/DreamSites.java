package dev.aicompanion.dream;

import dev.aicompanion.entity.CompanionBuildPlacement;
import dev.aicompanion.entity.CompanionBuildPlacement.Site;
import dev.aicompanion.entity.CompanionVillageBuildings;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** Read only loaded cells of a finished construction board. A missing condition can be fixed in place. */
final class DreamSites {
    private DreamSites() { }

    static String missing(ServerLevel level, DreamProject project, Site site) {
        var building = CompanionVillageBuildings.find(site.name());
        var start = site.corner();
        boolean turn = site.rotation() % 2 != 0;
        int width = turn ? building.depth() : building.width(), depth = turn ? building.width() : building.depth();
        if (!level.hasChunksAt(start, start.offset(width - 1, 0, depth - 1))) return "Давай подойдём к постройке.";
        var inside = new AABB(start.getX() + 1, start.getY(), start.getZ() + 1,
                start.getX() + width - 1, start.getY() + 4, start.getZ() + depth - 1);
        String need = switch (project) {
            case LIBRARY -> null;
            case CITY -> level.dimension() != Level.OVERWORLD || start.getY() < 200
                    ? "Город должен быть над облаками в обычном мире, на Y от 200." : null;
            case RESERVE -> pasture(level, start, inside);
            case KINGDOM -> level.getEntitiesOfClass(Villager.class, inside, v -> v.isAlive() && !v.isBaby()
                    && inside.contains(v.position())).size() >= 2 ? null : "Ждём двух взрослых жителей внутри крепости.";
        };
        if (need != null) return need;
        var preview = CompanionBuildPlacement.preview(level, site.name(), site.rotation());
        if (preview == null) return "Не могу сверить чертёж.";
        for (var cell : preview.blocks()) {
            var pos = start.offset(cell.rel());
            var actual = level.getBlockState(pos);
            if (!matches(cell.state(), actual))
                return "Сверь с чертежом блок на " + pos.toShortString() + " — там нужен «" + cell.state().getBlock().getName().getString() + "».";
            if (project == DreamProject.RESERVE && actual.getBlock() instanceof FenceGateBlock && actual.getValue(FenceGateBlock.OPEN))
                return "Закрой калитки, чтобы животные не разбежались.";
            if (project == DreamProject.CITY && cell.rel().getY() == 0) {
                for (int i = 1; i <= 3; i++) if (!level.isEmptyBlock(pos.below(i)))
                    return "Убери временную опору под островами, начиная с " + pos.below(i).toShortString() + ".";
            }
        }
        return null;
    }

    private static boolean matches(BlockState plan, BlockState actual) {
        if (plan.is(actual.getBlock())) return true;
        // House materials adapt the wood to the local forest.
        return plan.is(BlockTags.LOGS) && actual.is(BlockTags.LOGS)
                || plan.is(BlockTags.PLANKS) && actual.is(BlockTags.PLANKS)
                || plan.is(BlockTags.WOODEN_STAIRS) && actual.is(BlockTags.WOODEN_STAIRS)
                || plan.is(BlockTags.WOODEN_DOORS) && actual.is(BlockTags.WOODEN_DOORS)
                || plan.is(BlockTags.WOODEN_FENCES) && actual.is(BlockTags.WOODEN_FENCES)
                || plan.is(BlockTags.FENCE_GATES) && actual.is(BlockTags.FENCE_GATES)
                || plan.is(BlockTags.LEAVES) && actual.is(BlockTags.LEAVES);
    }

    private static final Set<EntityType<?>> HERD = Set.of(EntityType.COW, EntityType.SHEEP, EntityType.PIG, EntityType.CHICKEN);

    /** Each herd needs a connected meadow with grass, access to shallow water and room to move. */
    private static String pasture(ServerLevel level, BlockPos origin, AABB inside) {
        List<Mob> mobs = level.getEntitiesOfClass(Mob.class, inside, m -> m.isAlive() && inside.contains(m.position()));
        var counts = new HashMap<EntityType<?>, Integer>();
        for (var mob : mobs) {
            if (mob instanceof Enemy || mob.getType() == EntityType.FOX || mob.getType() == EntityType.WOLF || mob.getTarget() != null)
                return "Уведи хищников и монстров из заповедника.";
            if (!(mob instanceof Animal animal)) continue;
            if (animal.hurtTime > 0 || animal.isOnFire() || animal.isLeashed() || animal.isPassenger()
                    || animal.getHealth() < animal.getMaxHealth()) return "Пусть животные поправятся и свободно гуляют без поводков.";
            if (HERD.contains(mob.getType())) counts.merge(mob.getType(), 1, Integer::sum);
        }
        if (!HERD.stream().allMatch(type -> counts.getOrDefault(type, 0) >= 2))
            return "Нужны хотя бы две коровы, две овцы, две свиньи и две курицы.";
        Set<BlockPos> meadow = new HashSet<>(), ponds = new HashSet<>();
        for (int x = (int) inside.minX; x < inside.maxX; x++) for (int z = (int) inside.minZ; z < inside.maxZ; z++) {
            var ground = new BlockPos(x, origin.getY(), z);
            for (int y = 0; y <= 2; y++) {
                var state = level.getBlockState(ground.above(y));
                if (state.is(Blocks.SWEET_BERRY_BUSH) || state.is(BlockTags.FIRE) || state.is(Blocks.CACTUS) || state.is(Blocks.MAGMA_BLOCK)
                        || state.is(Blocks.LAVA) || state.is(Blocks.POWDER_SNOW) || state.is(Blocks.POINTED_DRIPSTONE)
                        || state.is(BlockTags.CAMPFIRES) || state.is(Blocks.WITHER_ROSE))
                    return "Убери опасный блок на " + ground.above(y).toShortString() + ".";
            }
            if (level.isEmptyBlock(ground) && !level.getBlockState(ground.below()).isFaceSturdy(level, ground.below(), Direction.UP))
                return "Засыпь яму на " + ground.toShortString() + ".";
            if (level.getBlockState(ground).is(Blocks.WATER)) {
                if (!level.getBlockState(ground.below()).isFaceSturdy(level, ground.below(), Direction.UP))
                    return "Оставь у прудов глубину в один блок.";
                ponds.add(ground);
            } else if (level.getBlockState(ground).isFaceSturdy(level, ground, Direction.UP)
                    && level.getBlockState(ground.above()).getCollisionShape(level, ground.above()).isEmpty()
                    && level.getBlockState(ground.above(2)).getCollisionShape(level, ground.above(2)).isEmpty()) {
                meadow.add(ground);
            }
        }
        int fields = 0;
        var safe = new HashSet<BlockPos>();
        while (!meadow.isEmpty()) {
            var queue = new ArrayDeque<BlockPos>();
            var field = new HashSet<BlockPos>();
            var water = new HashSet<BlockPos>();
            int grass = 0;
            var start = meadow.iterator().next();
            meadow.remove(start);
            queue.add(start);
            while (!queue.isEmpty()) {
                var pos = queue.remove();
                field.add(pos);
                if (level.getBlockState(pos).is(Blocks.GRASS_BLOCK)) grass++;
                for (var side : Direction.Plane.HORIZONTAL) {
                    var next = pos.relative(side);
                    if (meadow.remove(next)) queue.add(next);
                    if (ponds.contains(next)) water.add(next);
                }
            }
            if (field.size() >= 120 && grass >= 32 && water.size() >= 2) {
                long animals = mobs.stream().filter(m -> m instanceof Animal && field.contains(m.blockPosition().atY(origin.getY()))).count();
                if (animals == 0 || animals * 12 > field.size()) return "Раздели животных между лугами, оставив каждому место для прогулок.";
                safe.addAll(field);
                safe.addAll(water);
                fields++;
            }
        }
        if (fields != 2) return "В каждом из двух лугов нужны 120 свободных клеток, 32 блока травы и мелкий пруд хотя бы из двух блоков.";
        for (var mob : mobs) if (mob instanceof Animal && !safe.contains(mob.blockPosition().atY(origin.getY())))
            return "Проверь, все ли животные могут выйти на луг.";
        return null;
    }
}
