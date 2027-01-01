package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BellAttachType;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;

import java.util.EnumSet;
import java.util.HashMap;

/**
 * A fallback when following on foot fails from a tree: walk onto the trunk, then descend one safe drop at a time. A column of the
 * blocks he raises his own of (dirt, cobblestone, netherrack: CompanionPillar) standing free — 120 high under him, tester 02.12 — is
 * come down the same way, block by block into the bag; one he raised himself to get out (CompanionRecovery) against anything too: a
 * crystal's tower, a cliff, an older column (the End, 31.12: left on top of it, into the void with all he had). With no tool that gives it back (cobblestone and no pickaxe) he breaks it
 * by hand all the same, slow and for nothing, and says so once: helpless on top for good is worse (the owner, 02.12).
 * Quicker than any of that, a column is stepped off: with a water bucket onto flat ground, from a height the bucket catches (one
 * block or two broken first if it does not), or into water at its foot. The column stays.
 */
final class CompanionTreeDescent extends Goal {
    private static final int CANOPY_RADIUS = 4;
    private static final int MAX_DROP = 3;
    /** The player's setting «Слезает со столба» (not saved); off, only a tree is come down, a column is waited on as before. */
    boolean columnOn = true;
    /** How deep the column under him is looked down: a column he raised may reach from the bottom of the world to its top. */
    private static final int MAX_DEPTH = 384;
    private final CompanionEntity c;
    private final CompanionBlockBreaking breaking;
    private Path approach;
    private BlockPos floor;
    private LivingEntity guardThreat;
    /** Coming down to guard at the foot: where the player stands, out of reach from the top; null on any other descent. */
    private BlockPos outOfReach;
    private long approachUntil, retryAt, footRetryAt;
    /** The side he steps off his column to, down into water at its foot or onto the ground with his bucket; null while he digs. */
    private Direction off;
    /** Where his feet were and when he set off to that side: down, or still up there after a while, the step is over. */
    private double offY;
    private long offAt;
    private BlockPos offFrom;
    /**
     * The support the sides were last looked at for (once a block: they are scanned the column's whole height down), the side found
     * and whether his bucket has ground to go down to; a support he could not step off is dug instead.
     */
    private BlockPos looked, failedAt;
    private Direction lookedSide;
    private boolean lookedBucket;
    private static final int STEP_OFF = 40;
    /** When he last said the column goes by hand: once a descent, not at every restart of the goal. */
    private long handSaidAt = -HAND_SAID_AGAIN;
    private static final int HAND_SAID_AGAIN = 6000;
    static final String BY_HAND = "Кирки нет — ломаю столб рукой, булыжник пропадёт, и это надолго. Дашь кирку или ведро воды — слезу быстрее.";

    CompanionTreeDescent(CompanionEntity c) {
        this.c = c;
        breaking = new CompanionBlockBreaking(c);
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    boolean abovePlayerOnColumn(ServerPlayer player) {
        if (c.getY() - player.getY() <= MAX_DROP) return columnOn && c.recovery.endsShortOf(player);
        BlockPos below = c.blockPosition().below();
        BlockState support = c.level().getBlockState(below);
        boolean natural = support.is(BlockTags.LOGS) || naturalLeaves(support);
        if (!(c.level() instanceof ServerLevel level)) return natural;
        if (!natural && !(columnOn && post(level, below))) return false;
        return !theirs(level, below);
    }

    /** Called after the ordinary walking route fails; true also covers a search waiting for its next tick's budget. */
    boolean request(ServerPlayer player) {
        if (!(c.level() instanceof ServerLevel level) || !abovePlayerOnColumn(player) || !c.onGround()) return false;
        long now = level.getGameTime();
        if (now < retryAt) return false;
        if (floor != null && canUse()) return true;
        guardThreat = null;
        outOfReach = null;
        BlockPos feet = c.blockPosition();
        BlockPos underfoot = columnFloor(level, feet.below());
        if (underfoot != null) {
            approach = null;
            floor = underfoot;
            approachUntil = now + 80;
            return true;
        }
        var columns = new HashMap<BlockPos, BlockPos>();
        for (BlockPos entry : BlockPos.betweenClosed(feet.offset(-CANOPY_RADIUS, -1, -CANOPY_RADIUS),
                feet.offset(CANOPY_RADIUS, 1, CANOPY_RADIUS))) {
            BlockPos ground = columnFloor(level, entry.below());
            if (ground != null && dryCell(level, entry) && dryCell(level, entry.above())
                    && level.noCollision(c, c.getBoundingBox().move(entry.getX() + .5 - c.getX(),
                    entry.getY() - c.getY(), entry.getZ() + .5 - c.getZ()))) columns.put(entry.immutable(), ground);
        }
        if (!columns.isEmpty()) {
            int busy = c.work.route.busyAnswers();
            Path path = c.work.route.toCells(columns.keySet());
            if (path != null) {
                approach = path;
                floor = columns.get(path.getTarget());
                approachUntil = now + 80;
                return true;
            }
            if (busy != c.work.route.busyAnswers()) return true;
        }
        retryAt = now + 100;
        return false;
    }

    @Override public boolean canUse() {
        if (floor == null && canDescend() && c.getOwnerPlayer() != null) requestForGuard();
        if (floor == null && canDescend() && c.getOwnerPlayer() != null) requestToFoot();
        return c.level().getGameTime() < approachUntil && canContinueToUse();
    }

    /** A guard can have an enemy below his column even while the player is still on higher ground. */
    private void requestForGuard() {
        LivingEntity threat = c.getTarget();
        if (!columnOn || !c.protecting || threat == null || !threat.isAlive() || !c.onGround()
                || c.getY() - threat.getY() <= MAX_DROP || c.hasActiveWorkOrder()
                || !(c.level() instanceof ServerLevel level) || level.getGameTime() < retryAt) return;
        BlockPos support = c.blockPosition().below();
        if (!post(level, support) || c.isWithinMeleeAttackRange(threat) || c.archery.takes(threat)
                || c.combat.holdsBack(threat) || !Boolean.TRUE.equals(c.work.route.provenNoWay(threat.blockPosition()))) return;
        BlockPos underfoot = columnFloor(level, support);
        if (underfoot == null) {
            retryAt = level.getGameTime() + 100;
            return;
        }
        floor = underfoot;
        guardThreat = threat;
        approachUntil = level.getGameTime() + 80;
    }

    /**
     * Ordered to guard on a column of his, and the player is out of reach from it, his blocks too few to get there (the rescue
     * builds and bridges with them): down, to guard at the foot (issue #260). Not off a column still standing as his support, nor
     * to lava or to a crowd he has backed off from, nor while the top serves him better ({@link #betterOnTop}).
     */
    private void requestToFoot() {
        ServerPlayer player = c.getOwnerPlayer();
        if (!columnOn || !c.protecting || !c.onGround() || !(c.level() instanceof ServerLevel level) || level.getGameTime() < Math.max(retryAt, footRetryAt)
                || player.level() != level || player.fallDistance > 1 || player.isFallFlying() || player.getAbilities().flying || c.getY() - player.getY() > MAX_DROP || c.distanceToSqr(player) <= 16
                || c.temporaryPillar.supportCount() > 0 || c.recovery.active()) return;
        int blocks = c.recovery.blocksCarried();
        if (blocks > 0 && player.getY() - c.getY() <= blocks) return;
        BlockPos support = c.blockPosition().below();
        if (!post(level, support) || betterOnTop()) return;
        BlockPos underfoot = columnFloor(level, support);
        if (underfoot == null || CompanionWaterBucket.touchesLava(level, underfoot.above()) || c.combat.danger.guards(underfoot.above())) {
            footRetryAt = level.getGameTime() + 100;
            return;
        }
        Boolean none = c.work.route.provenNoWay(player.blockPosition());
        if (none == null) return;
        if (!none) {
            footRetryAt = level.getGameTime() + 100;
            return;
        }
        floor = underfoot;
        outOfReach = player.blockPosition();
        approachUntil = level.getGameTime() + 80;
    }

    /** Wounded, he does not go down to whoever is at the foot; the foe he strikes or shoots from here is fought from here, the dragon and the crystals too. */
    private boolean betterOnTop() {
        LivingEntity foe = c.getTarget();
        return c.work.expedition.fight.wounded() || c.endCrystals.doing() != null
                || foe != null && foe.isAlive() && (c.isWithinMeleeAttackRange(foe) || c.archery.takes(foe));
    }

    @Override public boolean canContinueToUse() {
        if (floor == null || !canDescend()) return false;
        ServerPlayer player = c.getOwnerPlayer();
        if (player == null || !player.isAlive() || c.getY() <= floor.getY() + 1) return false;
        if (outOfReach != null) return columnOn && c.protecting && c.distanceToSqr(player) > 16 && !betterOnTop();
        if (guardThreat == null) return c.getY() > player.getY() || c.recovery.farOff(player.position());
        return columnOn && c.protecting && guardThreat.isAlive() && c.getTarget() == guardThreat
                && c.getY() > guardThreat.getY();
    }

    private boolean canDescend() {
        return c.canCollectItems() && !c.isPassenger() && !c.isInWater() && !c.isInLava()
                && (c.work.job == CompanionWork.Job.COME
                || (c.following || c.protecting) && !c.autonomy.staysAtWork() && !c.hasActiveWorkOrder());
    }

    @Override public boolean requiresUpdateEveryTick() { return true; }

    @Override public void start() {
        if (approach != null) c.work.route.walk(approach, .75);
        else c.getNavigation().stop();
    }

    @Override public void tick() {
        if (!(c.level() instanceof ServerLevel level) || floor == null) return;
        if (approach != null) {
            if (!c.blockPosition().equals(approach.getTarget())) {
                if (level.getGameTime() >= approachUntil || c.work.route.legOver()) floor = null;
                return;
            }
            approach = null;
            c.getNavigation().stop();
        }
        if (!c.onGround()) return;
        if (off != null) {
            if (c.getY() < offY - .5) { floor = null; return; }
            if (level.getGameTime() - offAt > STEP_OFF) { failedAt = offFrom; floor = null; return; }
            // Off the edge at a walk: from the middle of the column he clears it with little to carry him past the next cell.
            BlockPos to = c.blockPosition().relative(off);
            c.getMoveControl().setWantedPosition(to.getX() + .5, c.getY(), to.getZ() + .5, .45);
            return;
        }
        BlockPos support = c.blockPosition().below();
        if (support.getX() != floor.getX() || support.getZ() != floor.getZ() || !cuttable(level, support) && !post(level, support)
                || landingBelow(level, support) == null) { floor = null; return; }
        double x = support.getX() + .5, z = support.getZ() + .5;
        if (Math.hypot(c.getX() - x, c.getZ() - z) > .12) {
            breaking.reset();
            c.getMoveControl().setWantedPosition(x, c.getY(), z, .45);
            return;
        }
        // His own feet are expected here; never break the support of another living entity.
        if (!level.getEntities(c, new AABB(support.above()).inflate(.05, .1, .05),
                e -> e instanceof LivingEntity && e.isAlive()).isEmpty()) { floor = null; return; }
        BlockState state = level.getBlockState(support);
        // Quicker than any pickaxe (the owner, 02.12): his bucket at a height it catches, else water at the foot of the column.
        boolean bucket = false;
        if (!cuttable(level, support) && !support.equals(failedAt)) {
            if (!support.equals(looked)) look(level, support);
            if (lookedSide != null) {
                off = lookedSide;
                offY = c.getY();
                offAt = level.getGameTime();
                offFrom = support.immutable();
                return;
            }
            bucket = lookedBucket;
        }
        c.takeToolForBlock(state);
        // With the bucket he breaks a block or two only, to a height it catches: no long work to tell of.
        if (!bucket && state.requiresCorrectToolForDrops() && !c.getMainHandItem().isCorrectToolForDrops(state)
                && level.getGameTime() - handSaidAt >= HAND_SAID_AGAIN) {
            handSaidAt = level.getGameTime();
            c.autonomySay(BY_HAND, false);
        }
        if (breaking.tick(level, support)) {
            if (!mine(level, support)) floor = null;
            else c.recovery.leftColumn(support, outOfReach);
            breaking.reset();
        }
    }

    @Override public void stop() {
        breaking.reset();
        c.putToolAway();
        c.getNavigation().stop();
        approach = null;
        floor = null;
        guardThreat = null;
        outOfReach = null;
        off = null;
        retryAt = c.level().getGameTime() + 40;
    }

    /** The side to step off to from this support, water first, then ground his bucket catches him on from here. */
    private void look(ServerLevel level, BlockPos support) {
        looked = support.immutable();
        lookedSide = null;
        lookedBucket = false;
        boolean bucketAt = c.waterBucket.hasBucketFor(level);
        BlockPos feet = support.above();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos down = landing(level, feet, side);
            if (down == null) continue;
            if (level.getBlockState(down).is(Blocks.WATER)) { lookedSide = side; return; }
            if (!bucketAt) continue;
            lookedBucket = true;
            if (c.waterBucket.catches(level, c.getY() - (down.getY() + 1), down)) { lookedSide = side; return; }
        }
    }

    /**
     * Where stepping off his column to this side comes down: water (a water block itself, any depth: the game ends the fall in it; not
     * a waterlogged root or slab, whose top stands over the water, nor a bubble column) or flat dry ground the bucket may be poured on.
     * The same under all six cells a step at a walk may carry him over (the next two out, and a little to either side), else null:
     * a ledge or a torch on the way down would land him at a height the bucket was not reckoned for.
     */
    private static BlockPos landing(ServerLevel level, BlockPos feet, Direction side) {
        BlockPos next = feet.relative(side);
        if (!level.getBlockState(next.above()).isAir()) return null;
        BlockPos down = ground(level, next);
        if (down == null) return null;
        boolean water = level.getBlockState(down).is(Blocks.WATER);
        for (int out = 1; out <= 2; out++) for (int across = -1; across <= 1; across++) {
            BlockPos cell = ground(level, feet.relative(side, out).relative(side.getClockWise(), across));
            if (cell == null || cell.getY() != down.getY()
                    || (water ? !level.getBlockState(cell).is(Blocks.WATER) : !pourable(level, cell))) return null;
        }
        return down;
    }

    /** The first block from this cell down that is not air, or null within the depth he looks. */
    private static BlockPos ground(ServerLevel level, BlockPos from) {
        for (BlockPos at = from; from.getY() - at.getY() < MAX_DEPTH; at = at.below()) {
            if (level.isOutsideBuildHeight(at) || !level.hasChunkAt(at)) return null;
            if (!level.getBlockState(at).isAir()) return at;
        }
        return null;
    }

    /** Ground to land on with the bucket: a full top, nothing that burns or is lava, room for the water over it and no lava beside. */
    private static boolean pourable(ServerLevel level, BlockPos ground) {
        BlockState state = level.getBlockState(ground);
        return state.isFaceSturdy(level, ground, Direction.UP) && state.getFluidState().isEmpty() && !state.is(Blocks.MAGMA_BLOCK)
                && !state.is(BlockTags.CAMPFIRES) && level.getBlockState(ground.above()).isAir()
                && !CompanionWaterBucket.touchesLava(level, ground.above());
    }

    private BlockPos columnFloor(ServerLevel level, BlockPos top) {
        // A tree is come down as a tree: a leaf over the trunk stands free too, and is no column of its own.
        boolean posts = columnOn && !cuttable(level, top) && post(level, top);
        if (!posts && !cuttable(level, top)) return null;
        boolean crown = false, trunk = false;
        BlockPos support = top;
        while (top.getY() - support.getY() < MAX_DEPTH) {
            BlockState state = level.getBlockState(support);
            trunk |= state.is(BlockTags.LOGS);
            crown |= !posts && (naturalLeaves(state) || CompanionBuildings.crownBeside(level, support));
            BlockPos landing = landingBelow(level, support);
            if (landing == null) return null;
            // A column is posts all the way down: the first block with a neighbour is the ground it stands on.
            if (posts ? !post(level, landing) : !cuttable(level, landing)) {
                BlockState ground = level.getBlockState(landing);
                return (posts || crown && trunk) && top.getY() - landing.getY() > MAX_DROP && !ground.is(BlockTags.LOGS)
                        && !ground.is(BlockTags.LEAVES) ? landing : null;
            }
            support = landing;
        }
        return null;
    }

    /**
     * A block of a column standing free: of the kind he raises his own columns of, open air on its four sides (no lava or water
     * running by, no torch or button on it), nothing built by it. A player's column of anything else stays. What he raised himself is
     * known by the block, not by its looks: of any kind and with anything beside it but lava, water or a thing hung on it.
     */
    private boolean theirs(ServerLevel level, BlockPos pos) {
        if (c.getOwnerId() == null || level.getBlockState(pos).isAir()) return false;
        var builds = CompanionPlayerBuilds.get(level.getServer());
        return builds.anyonesPlaced(level).test(pos) || builds.placedStone(c.getOwnerId(), level).test(pos);
    }

    /** Something set on this block that comes off with it: a sign, a torch, a ladder, a lever, a vine, a carpet, a frame or a painting. */
    private static boolean holds(ServerLevel level, BlockPos pos) {
        BlockState over = level.getBlockState(pos.above());
        if (!over.isAir() && !over.is(Blocks.SNOW) && !over.isCollisionShapeFullBlock(level, pos.above())) return true;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos near = pos.relative(side);
            BlockState state = level.getBlockState(near);
            if (state.isAir()) continue;
            if (state.is(Blocks.BELL)) {
                if (state.getValue(BellBlock.ATTACHMENT) != BellAttachType.FLOOR && state.getValue(BellBlock.ATTACHMENT) != BellAttachType.CEILING
                        && state.getValue(BellBlock.FACING).getAxis() == side.getAxis()) return true;
                continue;
            }
            if (!state.getCollisionShape(level, near).isEmpty() && !state.is(Blocks.LADDER) && !(state.getBlock() instanceof AmethystClusterBlock)) continue;
            // A lever or a button on the floor beside faces some way too, and stands on its own.
            if (state.hasProperty(BlockStateProperties.ATTACH_FACE) && state.getValue(BlockStateProperties.ATTACH_FACE) != AttachFace.WALL) continue;
            if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING) && state.getValue(BlockStateProperties.HORIZONTAL_FACING) == side
                    || state.hasProperty(BlockStateProperties.FACING) && state.getValue(BlockStateProperties.FACING) == side) return true;
            var face = PipeBlock.PROPERTY_BY_DIRECTION.get(side.getOpposite());
            if (state.hasProperty(face) && state.getValue(face)) return true;
        }
        return !level.getEntitiesOfClass(HangingEntity.class, new AABB(pos).inflate(.05)).isEmpty();
    }

    private boolean post(ServerLevel level, BlockPos pos) {
        if (theirs(level, pos) || !dryCell(level, pos)) return false;
        if (c.recovery.raised(pos)) return Direction.Plane.HORIZONTAL.stream().allMatch(side -> dryCell(level, pos.relative(side))) && !holds(level, pos);
        if (CompanionPicking.sites(c, level).test(pos)) return false;
        BlockState state = level.getBlockState(pos);
        if (!CompanionPillar.isSoilBlock(state.getBlock()) || CompanionBuildings.nearCrafted(level, pos)) return false;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos near = pos.relative(side);
            if (!level.hasChunkAt(near) || !level.getBlockState(near).isAir()) return false;
        }
        return true;
    }

    /** Breaks the support under him: a log or a leaf as a gather does, a post with the tool in his hand, its drop for the bag. */
    private boolean mine(ServerLevel level, BlockPos pos) {
        if (theirs(level, pos)) return false;
        if (cuttable(level, pos)) return c.gathering.mineLog(pos, false);
        BlockState state = level.getBlockState(pos);
        ItemStack tool = c.getMainHandItem();
        var drops = CompanionTools.drops(state, level, pos, null, c, tool);
        if (!level.destroyBlock(pos, false, c, 512)) return false;
        CompanionTools.wearOnBreak(tool, level, state, pos, c);
        c.swing(InteractionHand.MAIN_HAND);
        c.dropHarvest(pos, drops);
        c.putToolAway();
        return true;
    }

    private boolean cuttable(ServerLevel level, BlockPos pos) {
        if (theirs(level, pos) || !dryCell(level, pos)) return false;
        BlockState state = level.getBlockState(pos);
        return (state.is(BlockTags.LOGS) || naturalLeaves(state)) && state.getDestroySpeed(level, pos) >= 0
                && state.isCollisionShapeFullBlock(level, pos) && !CompanionBuildings.nearCrafted(level, pos);
    }

    private static BlockPos landingBelow(ServerLevel level, BlockPos support) {
        for (int drop = 1; drop <= MAX_DROP; drop++) {
            BlockPos below = support.below(drop);
            if (!dryCell(level, below)) return null;
            BlockState state = level.getBlockState(below);
            if (state.isAir()) continue;
            return (state.isFaceSturdy(level, below, Direction.UP) || naturalLeaves(state) && state.isCollisionShapeFullBlock(level, below))
                    && !state.is(Blocks.MAGMA_BLOCK)
                    && !state.is(BlockTags.CAMPFIRES) ? below : null;
        }
        return null;
    }

    private static boolean dryCell(ServerLevel level, BlockPos pos) {
        return !level.isOutsideBuildHeight(pos) && level.getWorldBorder().isWithinBounds(pos) && level.hasChunkAt(pos)
                && level.getFluidState(pos).isEmpty();
    }

    private static boolean naturalLeaves(BlockState state) {
        return state.getBlock() instanceof LeavesBlock && !state.getValue(LeavesBlock.PERSISTENT);
    }
}
