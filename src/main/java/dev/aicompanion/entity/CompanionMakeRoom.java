package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.EnumSet;

/**
 * He is not in his owner's way. The owner puts a block where he stands: while free, he takes a step to a cell beside it (the block is then
 * placed by the button still held), over floor he can stand on only, and does not come back by himself. In a narrow passage the two
 * bodies do not shove each other. Nothing here runs by the tick unless a step is under way.
 */
@EventBusSubscriber(modid = AICompanionMod.MOD_ID)
public final class CompanionMakeRoom extends Goal {
    /** The pace of the step, the longest stretch between two looks at the floor on the way, how near the cell's middle he has arrived, how long a step may take. */
    private static final double SPEED = 1.0, SAMPLE = .34, ARRIVED = .15;
    private static final int STEP_TICKS = 30;

    private final CompanionEntity companion;
    /** The player's switch «Уступает место», not saved: it is sent again on joining. */
    private boolean on = true;
    private Vec3 step;
    private int until;

    CompanionMakeRoom(CompanionEntity companion) {
        this.companion = companion;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    public static void setOn(CompanionEntity companion, boolean on) { companion.makeRoom.on = on; }

    /**
     * The owner tries to put a block down: the packet comes even when his own game placed nothing, a body being in the cell.
     * LOWEST: a use another mod has cancelled never gets here.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void placing(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getItemStack().getItem() instanceof BlockItem item)) return;
        Player player = event.getEntity();
        // Without sneaking a chest or a bench opens and takes no block.
        if (!player.mayBuild() || !player.isSecondaryUseActive() && level.getBlockState(event.getPos()).getMenuProvider(level, event.getPos()) != null) return;
        var context = new BlockPlaceContext(player, event.getHand(), event.getItemStack(), event.getHitVec());
        if (!context.canPlace()) return;
        BlockPos pos = context.getClickedPos();
        var there = level.getEntitiesOfClass(CompanionEntity.class, new AABB(pos), found -> player.getUUID().equals(found.getOwnerId()));
        if (there.isEmpty()) return;
        BlockState state = item.getBlock().getStateForPlacement(context);
        if (state == null) return;
        VoxelShape block = state.getCollisionShape(level, pos, CollisionContext.of(player)).move(pos.getX(), pos.getY(), pos.getZ());
        for (CompanionEntity found : there) found.makeRoom.request(level, block, player.position());
    }

    private void request(ServerLevel level, VoxelShape block, Vec3 placer) {
        // A torch or a flower has no body to collide with: it goes in where he stands.
        if (!free() || !overlaps(block, companion.getBoundingBox())) return;
        Vec3 aside = aside(level, block, placer);
        if (aside == null) return;
        step = aside;
        until = companion.tickCount + STEP_TICKS;
        dev.aicompanion.CompanionDiagnostics.event(companion.diagnosticTrace(), "made_room", "entity", companion.getUUID(), "to", BlockPos.containing(aside).toShortString());
    }

    /** Not at work or in a fight, on his own feet, out of the water and not by the fire; an order «стой» changes nothing here. */
    private boolean free() {
        return on && !companion.gazeBusy() && companion.campfirePose() == CompanionCampfire.STANDING && !companion.isPassenger()
                && !companion.isInWater() && !companion.isSleeping();
    }

    /**
     * The middle of his own cell or of one beside it, clear of the block: the shortest way there, level ground before a step up or down,
     * and of equals the one farther from the player. Null when there is nowhere to stand.
     */
    private Vec3 aside(ServerLevel level, VoxelShape block, Vec3 placer) {
        BlockPos feet = companion.blockPosition();
        Vec3 from = companion.position(), best = null;
        double least = Double.MAX_VALUE;
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                double dx = feet.getX() + x + .5 - from.x, dz = feet.getZ() + z + .5 - from.z, length = Math.hypot(dx, dz);
                if (length <= ARRIVED) continue;
                int samples = Mth.ceil(length / SAMPLE);
                Vec3 end = CompanionFootwork.runTo(companion, level, dx / length, dz / length, samples, length / samples);
                if (end == null || overlaps(block, companion.getBoundingBox().move(end.subtract(from)))) continue;
                double cost = length + Math.abs(end.y - from.y);
                if (cost < least - .01 || cost < least + .01 && end.distanceToSqr(placer) > best.distanceToSqr(placer)) {
                    best = end;
                    least = cost;
                }
            }
        }
        return best;
    }

    private static boolean overlaps(VoxelShape block, AABB body) { return Shapes.joinIsNotEmpty(block, Shapes.create(body), BooleanOp.AND); }

    @Override public boolean canUse() {
        return step != null && companion.tickCount < until && free()
                && Math.hypot(step.x - companion.getX(), step.z - companion.getZ()) > ARRIVED;
    }

    @Override public void start() { companion.getNavigation().stop(); }

    @Override public void stop() { step = null; }

    @Override public boolean requiresUpdateEveryTick() { return true; }

    @Override public void tick() { companion.getMoveControl().setWantedPosition(step.x, step.y, step.z, SPEED); }

    /**
     * His owner against him in a passage walled on two opposite sides (a 1x2 tunnel): they do not shove each other. Both ways need it:
     * on the player's screen it is his push that moves the player, on the server the player's that moves him.
     */
    static boolean squeezed(CompanionEntity companion, Entity other) {
        if (!(other instanceof Player) || !other.getUUID().equals(companion.getOwnerId())) return false;
        BlockPos feet = companion.blockPosition();
        return walled(companion, feet, Direction.NORTH) && walled(companion, feet, Direction.SOUTH)
                || walled(companion, feet, Direction.EAST) && walled(companion, feet, Direction.WEST);
    }

    private static boolean walled(CompanionEntity companion, BlockPos feet, Direction side) {
        var level = companion.level();
        BlockPos low = feet.relative(side), high = low.above();
        return level.getBlockState(low).isCollisionShapeFullBlock(level, low) || level.getBlockState(high).isCollisionShapeFullBlock(level, high);
    }

    /** Solid ground under the spot, so he stays there instead of falling back into the block. */
    static boolean supported(CompanionEntity companion, AABB box) {
        var level = companion.level();
        var below = BlockPos.containing(box.getCenter().x, box.minY - 0.1D, box.getCenter().z);
        return !level.getBlockState(below).getCollisionShape(level, below).isEmpty();
    }
}
