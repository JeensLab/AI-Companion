package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Blocks;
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
 * placed by the button still held), over floor he can stand on only, stops dead there and does not come back by himself. In a narrow passage the two
 * bodies do not shove each other. Nothing here runs by the tick unless a step is under way.
 */
@EventBusSubscriber(modid = AICompanionMod.MOD_ID)
public final class CompanionMakeRoom extends Goal {
    /** The pace of the step, the longest stretch between two looks at the floor on the way, how near the cell's middle he has arrived, how long a step may take. */
    private static final double SPEED = 1.0, SAMPLE = .34, ARRIVED = .15, SETTLED = .001;
    private static final int STEP_TICKS = 30;

    private final CompanionEntity companion;
    /** The player's switch «Уступает место», not saved: it is sent again on joining. */
    private boolean on = true;
    /** Where the step under way ends and where it began. */
    private Vec3 step, origin;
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
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getItemStack().getItem() instanceof BlockItem item) || event.getUseItem().isFalse()) return;
        Player player = event.getEntity();
        // Without sneaking a block that answers the click itself takes no block: a chest opens, a door swings.
        if (!player.mayBuild() || !player.isSecondaryUseActive() && answers(level, event.getPos())) return;
        var context = new BlockPlaceContext(player, event.getHand(), event.getItemStack(), event.getHitVec());
        if (!context.canPlace()) return;
        BlockPos pos = context.getClickedPos();
        // Half a block above the cell too: a fence or a wall stands that much over it, and the game refuses it for a body there.
        var there = level.getEntitiesOfClass(CompanionEntity.class, new AABB(pos).expandTowards(0, .5, 0), found -> player.getUUID().equals(found.getOwnerId()));
        if (there.isEmpty()) return;
        BlockState state = item.getBlock().getStateForPlacement(context);
        // The game's own refusal first: a cactus on bare stone is never put.
        if (state == null || !state.canSurvive(level, pos)) return;
        VoxelShape block = state.getCollisionShape(level, pos, CollisionContext.of(player)).move(pos.getX(), pos.getY(), pos.getZ());
        for (CompanionEntity found : there) found.makeRoom.request(level, block, player);
    }

    /** A right click the block takes for itself, by hand: a menu, the ender chest, a lever, a button, a bed, a gate, a door or a trapdoor (not of iron). */
    private static boolean answers(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getMenuProvider(level, pos) != null || state.is(Blocks.ENDER_CHEST) || state.is(Blocks.LEVER) || state.is(BlockTags.BUTTONS)
                || state.is(BlockTags.BEDS) || state.is(BlockTags.FENCE_GATES)
                || (state.is(BlockTags.DOORS) || state.is(BlockTags.TRAPDOORS)) && !state.is(Blocks.IRON_DOOR) && !state.is(Blocks.IRON_TRAPDOOR);
    }

    /** A step is wanted and not over: the wait in a room lets it through (CompanionRoomEntry.ShelterGoal). */
    boolean pending() { return step != null && companion.tickCount < until; }

    private void request(ServerLevel level, VoxelShape block, Player player) {
        // A torch or a flower has no body to collide with: it goes in where he stands.
        if (!free() || !overlaps(block, companion.getBoundingBox())) return;
        Vec3 aside = aside(level, block, player);
        if (aside == null) return;
        origin = companion.position();
        step = aside;
        until = companion.tickCount + STEP_TICKS;
    }

    /** Not at work or in a fight, on his own feet, out of the water and not by the fire; an order «стой» changes nothing here. */
    private boolean free() {
        return on && !companion.gazeBusy() && companion.campfirePose() == CompanionCampfire.STANDING && !companion.isPassenger()
                && !companion.isInWater() && !companion.isSleeping();
    }

    /**
     * The middle of his own cell or of one beside it, clear of the block and of the player, whom the way does not cross either: the shortest
     * way there, level ground before a step up or down, and of equals the one farther from the player. Null when there is nowhere to stand.
     */
    private Vec3 aside(ServerLevel level, VoxelShape block, Player player) {
        BlockPos feet = companion.blockPosition();
        Vec3 from = companion.position(), best = null;
        double least = Double.MAX_VALUE;
        AABB body = companion.getBoundingBox();
        // Where his feet would put his body into the player's.
        AABB taken = player.getBoundingBox().inflate(body.getXsize() / 2, 0, body.getZsize() / 2).expandTowards(0, -body.getYsize(), 0);
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                double dx = feet.getX() + x + .5 - from.x, dz = feet.getZ() + z + .5 - from.z, length = Math.hypot(dx, dz);
                if (length <= ARRIVED) continue;
                int samples = Mth.ceil(length / SAMPLE);
                Vec3 end = walk(level, dx / length, dz / length, samples, length / samples);
                if (end == null || overlaps(block, body.move(end.subtract(from))) || taken.contains(end) || taken.clip(from, end).isPresent()) continue;
                double cost = length + Math.abs(end.y - from.y);
                if (cost < least - .01 || cost < least + .01 && end.distanceToSqr(player.position()) > best.distanceToSqr(player.position())) {
                    best = end;
                    least = cost;
                }
            }
        }
        return best;
    }

    /**
     * Where a straight step along the heading ends, on whatever is under his feet within a block of where he stands: a path, a carpet, a slab
     * too (the fight's footwork wants full blocks). Null where there is no floor, he does not fit or would wade, or his body would touch
     * what burns or pricks; and it ends no nearer to such a thing than he is already.
     */
    private Vec3 walk(ServerLevel level, double dx, double dz, int samples, double stride) {
        Vec3 from = companion.position(), at = from;
        AABB body = companion.getBoundingBox().deflate(SETTLED);
        for (int i = 1; i <= samples; i++) {
            double x = from.x + dx * i * stride, z = from.z + dz * i * stride;
            if (!level.hasChunkAt(BlockPos.containing(x, at.y, z))) return null;
            AABB here = body.move(x - from.x, at.y - from.y, z - from.z);
            double floor = Double.NEGATIVE_INFINITY;
            for (VoxelShape under : level.getBlockCollisions(companion, new AABB(here.minX, at.y - 1 - SETTLED, here.minZ, here.maxX, at.y + 1 + SETTLED, here.maxZ))) {
                double top = under.max(Direction.Axis.Y);
                if (top <= at.y + 1 + SETTLED) floor = Math.max(floor, top);
            }
            if (Math.abs(floor - from.y) > 1 + SETTLED) return null;
            at = new Vec3(x, floor, z);
            AABB there = body.move(x - from.x, floor - from.y, z - from.z);
            BlockPos inside = BlockPos.containing(x, floor + SETTLED, z);
            if (level.getBlockCollisions(companion, there).iterator().hasNext() || !level.getFluidState(inside).isEmpty()
                    || !level.getFluidState(inside.above()).isEmpty()) return null;
            for (BlockPos touched : BlockPos.betweenClosed(Mth.floor(there.minX), Mth.floor(there.minY - .1), Mth.floor(there.minZ),
                    Mth.floor(there.maxX), Mth.floor(there.maxY), Mth.floor(there.maxZ))) {
                BlockState state = level.getBlockState(touched);
                if (CompanionFootwork.hurts(state) || state.is(Blocks.MAGMA_BLOCK) || state.getFluidState().is(FluidTags.LAVA)) return null;
            }
        }
        return CompanionFootwork.harmless(level, cell(at)) || !CompanionFootwork.harmless(level, cell(from)) ? at : null;
    }

    /** The cell his body is in: on a path, farmland or a slab his feet are inside the floor's own block. */
    private static BlockPos cell(Vec3 feet) { return BlockPos.containing(feet.x, feet.y + .5, feet.z); }

    private static boolean overlaps(VoxelShape block, AABB body) { return Shapes.joinIsNotEmpty(block, Shapes.create(body), BooleanOp.AND); }

    @Override public boolean canUse() { return pending() && free(); }

    @Override public void start() {
        companion.getNavigation().stop();
        dev.aicompanion.CompanionDiagnostics.event(companion.diagnosticTrace(), "made_room", "entity", companion.getUUID(), "to", BlockPos.containing(step).toShortString());
    }

    @Override public void stop() { step = null; }

    @Override public boolean requiresUpdateEveryTick() { return true; }

    @Override public void tick() {
        double dx = step.x - companion.getX(), dz = step.z - companion.getZ();
        // There, or past it: stopped dead, or on ice he would slide on over an edge.
        if (Math.hypot(dx, dz) <= ARRIVED || dx * (step.x - origin.x) + dz * (step.z - origin.z) <= 0) {
            companion.setDeltaMovement(0, companion.getDeltaMovement().y, 0);
            until = 0;
        } else {
            companion.getMoveControl().setWantedPosition(step.x, step.y, step.z, SPEED);
        }
    }

    /**
     * His owner against him in a passage walled on two opposite sides (a 1x2 tunnel): they do not shove each other. Both ways need it:
     * on the player's screen it is his push that moves the player, on the server the player's that moves him.
     */
    static boolean squeezed(CompanionEntity companion, Entity other) {
        if (!(other instanceof Player) || !other.getUUID().equals(companion.getOwnerId())) return false;
        BlockPos feet = cell(companion.position());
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
