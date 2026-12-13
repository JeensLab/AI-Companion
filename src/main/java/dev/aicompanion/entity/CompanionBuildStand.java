package dev.aicompanion.entity;

import dev.aicompanion.entity.CompanionBuildPlacement.Block;
import dev.aicompanion.entity.CompanionBuildPlacement.Preview;
import dev.aicompanion.entity.CompanionBuildPlacement.Site;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.Comparator;

/** The renderer, player interaction and companion all use the same entrance and chest position. */
public record CompanionBuildStand(Vec3 base, Direction facing) {
    public static final float HALF_WIDTH = .9F;
    public static final float CHEST_SCALE = .62F, CHEST_RIGHT = 1.45F, CHEST_FORWARD = .64F;

    Vec3 chestCenter() { return chest(base, facing).getCenter(); }

    public static AABB chest(Vec3 base, Direction facing) {
        var bottom = base.relative(facing.getCounterClockWise(), CHEST_RIGHT).relative(facing, CHEST_FORWARD);
        double r = CHEST_SCALE * 7 / 16;
        return new AABB(bottom.x - r, bottom.y, bottom.z - r, bottom.x + r, bottom.y + 2 * r, bottom.z + r);
    }

    public static CompanionBuildStand at(Preview model, Site site, Level level) {
        Block door = door(model);
        Direction front = door == null ? Rotation.values()[site.rotation()].rotate(Direction.NORTH) : front(model, door);
        Direction right = front.getCounterClockWise();
        BlockPos entry = door == null ? new BlockPos(model.sizeX() / 2, 0, model.sizeZ() / 2) : door.rel();
        // Start outside both leaves, even if the template lists the left door first.
        BlockPos next = entry.relative(right);
        if (model.blocks().stream().anyMatch(b -> b.rel().equals(next) && b.state().getBlock() instanceof DoorBlock))
            entry = next;
        // Keep the board close to the doorway but outside projecting logs, steps and wall torches.
        // The rear pair of feet reaches one block back from the front pair.
        double distance = 1.62;
        for (Block block : model.blocks()) {
            BlockPos delta = block.rel().subtract(entry);
            int column = delta.getX() * right.getStepX() + delta.getZ() * right.getStepZ();
            if (column < 1 || column > 4 || block.rel().getY() < 1 || block.rel().getY() > 3) continue;
            int depth = delta.getX() * front.getStepX() + delta.getZ() * front.getStepZ();
            distance = Math.max(distance, depth + 1.60);
        }
        Vec3 foot = Vec3.atBottomCenterOf(site.corner().offset(entry.getX(), 1, entry.getZ()))
                .relative(front, distance).relative(right, .65 + HALF_WIDTH);
        // The terrain outside the footprint can be higher or lower than the threshold.
        var floor = level.clip(new ClipContext(foot.add(0, 2, 0), foot.add(0, -8, 0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
        return new CompanionBuildStand(floor.getType() == HitResult.Type.MISS ? foot : floor.getLocation(), front);
    }

    public static Block door(Preview model) {
        return model.blocks().stream().filter(b -> b.state().getBlock() instanceof DoorBlock)
                .min(Comparator.comparingInt((Block b) -> b.rel().getY()).thenComparingInt(b -> {
                    BlockPos p = b.rel();
                    return b.state().getValue(DoorBlock.FACING).getAxis() == Direction.Axis.X
                            ? Math.min(p.getX(), model.sizeX() - 1 - p.getX())
                            : Math.min(p.getZ(), model.sizeZ() - 1 - p.getZ());
                })).orElse(null);
    }

    public static Direction front(Preview model) {
        Block door = door(model);
        return door == null ? Direction.NORTH : front(model, door);
    }

    /** Door states can face inward. Use their axis and the side of the rotated footprint. */
    private static Direction front(Preview model, Block door) {
        if (door.state().getValue(DoorBlock.FACING).getAxis() == Direction.Axis.X)
            return door.rel().getX() * 2 + 1 < model.sizeX() ? Direction.WEST : Direction.EAST;
        return door.rel().getZ() * 2 + 1 < model.sizeZ() ? Direction.NORTH : Direction.SOUTH;
    }
}
