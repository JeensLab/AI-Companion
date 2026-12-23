package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.StructureTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;

/** Looks at both banks between rowing ticks and reports visible landmarks once per trip. */
final class CompanionRiverVoyage {
    enum Landmark {
        VILLAGE("деревню"), PORTAL("портал"), WATERFALL("водопад");

        final String name;
        Landmark(String name) { this.name = name; }
    }

    private record Sighting(Landmark kind, BlockPos position) { }
    private static final int[] PITCH = {-18, -10, -3, 4, 11, 19};
    private static final int HALF_SWEEP = 14;
    private final Landmark destination;
    private final ArrayDeque<Sighting> reported = new ArrayDeque<>();
    private int column;
    private long nextReport;
    private boolean oceanReported;

    CompanionRiverVoyage(Landmark destination) { this.destination = destination; }

    Vec3 observe(CompanionEntity owner, ServerLevel level, Boat boat, boolean stopAtSea) {
        Vec3 eye = owner.getEyePosition();
        int range = owner.hasEffect(MobEffects.BLINDNESS) ? 3 : level.isRaining() ? 24 : 40;
        long now = level.getGameTime();
        Sighting found = null;
        for (int side = -1; side <= 1; side += 2) {
            float yaw = boat.getYRot() + (column * 7.5f + (now / 28 % 2) * 3.75f) * side;
            for (int pitch : PITCH) {
                Vec3 end = eye.add(Vec3.directionFromRotation(pitch, yaw).scale(range));
                Sighting seen = look(owner, level, eye, end);
                if (seen == null || reported.stream().anyMatch(old -> same(old, seen))) continue;
                if (seen.kind == destination) {
                    report(owner, boat, seen, now, true);
                    return seen.position.getCenter();
                }
                if (found == null) found = seen;
            }
        }
        column = (column + 1) % HALF_SWEEP;
        if (now < nextReport) return null;
        if (found != null) report(owner, boat, found, now, false);
        else if (!stopAtSea && !oceanReported && level.getBiome(boat.blockPosition()).is(BiomeTags.IS_OCEAN)) {
            oceanReported = true;
            nextReport = now + 80;
            owner.autonomySay("Вышли в море. Продолжаю грести.", false);
        }
        return null;
    }

    private void report(CompanionEntity owner, Boat boat, Sighting seen, long now, boolean docking) {
        reported.addLast(seen);
        if (reported.size() > 24) reported.removeFirst();
        nextReport = now + 80;
        Vec3 forward = Vec3.directionFromRotation(0, boat.getYRot());
        Vec3 offset = seen.position.getCenter().subtract(boat.position());
        double side = forward.x * offset.z - forward.z * offset.x;
        String where = Math.abs(side) < offset.horizontalDistance() * .25 ? "впереди" : side > 0 ? "справа" : "слева";
        // Named now, so no first sight of it later (CompanionBuildingSight). A portal that is no ruin names none.
        if (seen.kind == Landmark.VILLAGE) owner.social.buildingSight.named(CompanionBuildingSight.Kind.VILLAGE);
        else if (seen.kind == Landmark.PORTAL && structureAt((ServerLevel) owner.level(), seen.position, StructureTags.RUINED_PORTAL))
            owner.social.buildingSight.named(CompanionBuildingSight.Kind.RUINED_PORTAL);
        owner.getLookControl().setLookAt(seen.position.getX() + .5, seen.position.getY() + .5, seen.position.getZ() + .5);
        owner.autonomySay("Вижу " + seen.kind.name + " " + where + (docking ? ". Ищу, где рядом причалить." : "."), false);
    }

    private static boolean same(Sighting old, Sighting seen) {
        return old.kind == seen.kind && old.position.distSqr(seen.position) < (seen.kind == Landmark.VILLAGE ? 48 * 48 : 16 * 16);
    }

    private static Sighting look(CompanionEntity owner, ServerLevel level, Vec3 eye, Vec3 end) {
        BlockPos from = BlockPos.containing(eye), to = BlockPos.containing(end);
        if (!level.hasChunksAt(Math.min(from.getX(), to.getX()), Math.min(from.getZ(), to.getZ()),
                Math.max(from.getX(), to.getX()), Math.max(from.getZ(), to.getZ()))) return null;
        var hit = level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.ANY, owner));
        if (hit.getType() != HitResult.Type.BLOCK) return null;
        BlockPos at = hit.getBlockPos();
        if (eye.distanceToSqr(hit.getLocation()) > 9 && level.getMaxLocalRawBrightness(at.relative(hit.getDirection())) < 4) return null;
        var state = level.getBlockState(at);
        if (state.is(Blocks.NETHER_PORTAL) || state.is(Blocks.END_PORTAL) || state.is(Blocks.END_PORTAL_FRAME)
                || (state.is(Blocks.OBSIDIAN) || state.is(Blocks.CRYING_OBSIDIAN)) && structureAt(level, at, StructureTags.RUINED_PORTAL))
            return new Sighting(Landmark.PORTAL, at);
        if ((state.is(BlockTags.PLANKS) || state.is(BlockTags.STAIRS) || state.is(BlockTags.DOORS) || state.is(Blocks.BELL)
                || state.is(Blocks.HAY_BLOCK) || state.is(Blocks.COBBLESTONE) || state.is(Blocks.SANDSTONE)
                || state.is(Blocks.TERRACOTTA)) && structureAt(level, at, StructureTags.VILLAGE))
            return new Sighting(Landmark.VILLAGE, at);
        var flow = state.getFluidState();
        if (flow.is(FluidTags.WATER) && flow.hasProperty(FlowingFluid.FALLING) && flow.getValue(FlowingFluid.FALLING)
                && level.getFluidState(at.above()).is(FluidTags.WATER) && level.getFluidState(at.below()).is(FluidTags.WATER))
            return new Sighting(Landmark.WATERFALL, at);
        return null;
    }

    private static boolean structureAt(ServerLevel level, BlockPos at, TagKey<Structure> kind) {
        var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        for (var entry : level.structureManager().getAllStructuresAt(at).entrySet()) {
            if (!registry.wrapAsHolder(entry.getKey()).is(kind)) continue;
            for (long ref : entry.getValue()) {
                var chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(ref), ChunkPos.getZ(ref));
                var start = chunk == null ? null : chunk.getStartForStructure(entry.getKey());
                if (start != null && start.isValid() && start.getPieces().stream().anyMatch(piece -> piece.getBoundingBox().isInside(at))) return true;
            }
        }
        return false;
    }
}
