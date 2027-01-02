package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/** Whether what is looked for on the way (CompanionCourse, «найди деревню на севере») is in sight of him. */
final class CompanionCourseSight {
    static boolean found(ServerLevel level, CompanionEntity owner, String target, CompanionGame.Kind kind, int radius) {
        AABB around = owner.getBoundingBox().inflate(radius, 8, radius);
        return switch (target) {
            case "village" -> level.structureManager().getStructureWithPieceAt(owner.blockPosition(), StructureTags.VILLAGE).isValid()
                    || !level.getEntitiesOfClass(Villager.class, around, Villager::isAlive).isEmpty();
            case "jungle" -> level.getBiome(owner.blockPosition()).is(BiomeTags.IS_JUNGLE);
            case "water", "forest" -> surface(level, owner.blockPosition(), target.equals("water"), radius) >= 3;
            default -> !level.getEntitiesOfClass(Animal.class, around, animal -> animal.isAlive()
                    && (kind == null ? CompanionGame.Kind.of(animal) != null : animal.getType() == kind.type)).isEmpty();
        };
    }

    /** Columns round him (every fourth block) whose top is water, or a tree trunk. */
    private static int surface(ServerLevel level, BlockPos at, boolean water, int radius) {
        int count = 0;
        for (int dx = -radius; dx <= radius; dx += 4) for (int dz = -radius; dz <= radius; dz += 4) {
            BlockPos column = at.offset(dx, 0, dz);
            if (!level.hasChunkAt(column)) continue;
            BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column).below();
            if (water ? level.getFluidState(top).is(FluidTags.WATER) : level.getBlockState(top).is(BlockTags.LOGS)) count++;
        }
        return count;
    }
}
