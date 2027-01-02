package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** What a player looking from an eye position can click: the cell of a block, within the reach of 4.5 blocks, with no other block in the way. */
public final class CompanionSight {
    /** A player's reach from the eyes to a block, one rule for every way and pickup ({@link CompanionReach#WORK_REACH}). */
    public static final double REACH = CompanionReach.WORK_REACH;
    public static final double REACH_SQR = REACH * REACH;
    /** How close a cell he stands at must be to work a block from there: a walk ends off its centre, so this keeps a margin. */
    public static final double STAND_REACH = REACH - .6;

    private CompanionSight() { }

    /** A block is in sight from the eye: the nearest point of its cell, its middle, and the middle of each face turned to the eye. */
    public static boolean visible(ServerLevel level, Entity viewer, Vec3 eye, BlockPos pos) {
        // A ray to the cube center alone is hidden by the finished wall beneath a roof tile or by an adjacent half-slab.
        double x = Math.clamp(eye.x, pos.getX() + .01, pos.getX() + .99);
        double z = Math.clamp(eye.z, pos.getZ() + .01, pos.getZ() + .99);
        double y = Math.clamp(eye.y, pos.getY() + .01, pos.getY() + .99);
        Vec3 center = pos.getCenter();
        for (Vec3 aim : new Vec3[]{new Vec3(x, y, z), new Vec3(x, pos.getY() + .49, z), center}) if (sees(level, viewer, eye, aim, pos, REACH)) return true;
        // Every aim above grazes the blocks round a cell that is open on one side only (the top of a wall between two beams seen at a slant):
        // the middle of each face the eye is in front of is aimed at, a hair inside the cell so a ray ending on a face next to a block hits that block first.
        for (Direction face : Direction.values()) {
            double front = (eye.x - center.x) * face.getStepX() + (eye.y - center.y) * face.getStepY() + (eye.z - center.z) * face.getStepZ();
            if (front > .5 && sees(level, viewer, eye, center.add(face.getStepX() * .48, face.getStepY() * .48, face.getStepZ() * .48), pos, REACH)) return true;
        }
        return false;
    }

    /** One ray from the eye to an aim point of the cell, within {@code reach}: nothing in the way, or the cell itself. */
    public static boolean sees(ServerLevel level, Entity viewer, Vec3 eye, Vec3 aim, BlockPos pos, double reach) {
        if (eye.distanceToSqr(aim) > reach * reach) return false;
        return clearAim(level, viewer, eye, aim, pos);
    }

    /** The ray from the eye to an aim point, as the game casts it through blocks. */
    public static BlockHitResult ray(net.minecraft.world.level.Level level, Entity viewer, Vec3 eye, Vec3 aim) {
        return level.clip(new ClipContext(eye, aim, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, viewer));
    }

    /** One ray from the eye to an aim point of the cell: nothing in the way, or the cell itself; no reach check. */
    public static boolean clearAim(ServerLevel level, Entity viewer, Vec3 eye, Vec3 aim, BlockPos pos) {
        var hit = ray(level, viewer, eye, aim);
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos);
    }

    /** The cell in sight from the eye to its middle, within {@code reach}. */
    public static boolean inSight(ServerLevel level, Entity viewer, Vec3 eye, BlockPos pos, double reach) {
        return sees(level, viewer, eye, pos.getCenter(), pos, reach);
    }

    /**
     * As a player's hand reaches a block: to its nearest face, and in sight. With {@code fromFeet}, also from the middle of the
     * cell he stands in, as the places to stand are chosen; his eyes off the middle see the ground beside instead.
     */
    public static boolean handReaches(CompanionEntity c, ServerLevel level, BlockPos cell, boolean fromFeet) {
        Vec3 eyes = c.getEyePosition();
        if (new AABB(cell).distanceToSqr(eyes) <= REACH_SQR && inSight(level, c, eyes, cell, REACH + 1)) return true;
        return fromFeet && inSight(level, c, Vec3.atBottomCenterOf(c.blockPosition()).add(0, c.getEyeHeight(), 0), cell, STAND_REACH);
    }
}
