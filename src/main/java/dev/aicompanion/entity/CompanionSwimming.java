package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

final class CompanionSwimming {
    final CompanionEntity c;

    CompanionSwimming(CompanionEntity c) { this.c = c; }

    /**
     * The game's float lifts a mob that has more than half a block of water on him, so in water to the knee he bobbed, out of reach
     * and sight of the block he was mining (a stone or ore at the water took a thousand ticks of restarted cracks). Like a player he
     * wades one block of water standing on the floor, and floats from the second on. It holds no flag: with JUMP it took the goals
     * of the work from him in deep water, and an order there (a flooded tunnel, ore beyond it) stood and never ticked.
     */
    static final class WadingFloatGoal extends net.minecraft.world.entity.ai.goal.FloatGoal {
        private final CompanionEntity c;
        WadingFloatGoal(CompanionEntity c) { super(c); this.c = c; setFlags(java.util.EnumSet.noneOf(Flag.class)); }
        @Override public boolean canUse() { return c.isInLava() || c.isInWater() && c.getFluidHeight(FluidTags.WATER) > 1.0; }

        /**
         * The float lifted him to the surface whatever he fought, and a drowned or a guardian a few blocks under the player was out of
         * his reach (issue 59: «Олег не бьёт водных враждебных мобов»). Like a player holding Shift: down to a foe under water, while
         * more than half his breath is left and enough of it for the way up with three seconds to spare; then up for air, as the
         * float always took him (CompanionBreath, at a third, comes after). Never under a roof: the float lifts him only straight
         * up. Only with a blade in hand and more than half his health: in a test sea a drowned with a trident killed him four times
         * in a minute, and each time he came back empty-handed and dived again. With a bow and arrows he does not dive at all: he
         * shoots from above (the owner asked so, 03.11), see CompanionArchery.
         */
        @Override public void tick() {
            // Going up for air the float has him, no dive: from half his breath to full both pulled, and he hung a block under the
            // surface over a cod 18 down until it was passed over (a test of de-flandres #178/#179).
            if (c.breath.active()) { if (!c.breath.sinks()) super.tick(); return; }
            // Diving for his things after a death (CompanionDeathDive): held to the cells of the dive, as on the way to air.
            if (c.deathTrip.dive.diving()) { if (!c.deathTrip.dive.sinks()) super.tick(); return; }
            var target = c.getTarget();
            var hand = c.getMainHandItem();
            boolean dives = target != null && target.isAlive() && c.isInWater() && !c.isInLava() && target.isInWater()
                    && target.getY() < c.getY() - .5 && c.getHealth() > c.getMaxHealth() / 2
                    && (hand.is(net.minecraft.tags.ItemTags.SWORDS) || hand.is(net.minecraft.tags.ItemTags.AXES))
                    // The bow is for a foe: a fish or a squid it never shoots, so a bow in the bag does not keep him from the dive for one.
                    && (!c.archery.armed() || !(target instanceof net.minecraft.world.entity.monster.Enemy))
                    && c.getAirSupply() > Math.max(c.getMaxAirSupply() / 2, waterOverhead(c) * TICKS_UP_A_BLOCK + 60);
            // «Подбери»: a drop that sank to the bottom of a pool is under him, and the float held him at the surface
            // over it, out of reach (game 08.11: the pork on the bottom of a four-deep pond was given up as out of reach).
            // Like the dive for a foe under water: down to it while the pickup is active and there is breath to come up.
            var chased = c.work.job == CompanionWork.Job.PICK_UP ? c.loot.chaseTarget() : null;
            boolean sinks = chased != null && chased.isAlive() && chased.isInWater() && c.isInWater() && !c.isInLava()
                    && chased.getY() < c.getY() - .4
                    && c.getAirSupply() > Math.max(c.getMaxAirSupply() / 2, waterOverhead(c) * TICKS_UP_A_BLOCK + 60);
            // gather_block: down to the kelp, the sea pickle, the coral on the bed, with breath for the way up; within reach of it he
            // is not lifted off it, and the water lets him down slowly while he breaks it.
            var bed = c.work.job == CompanionWork.Job.BLOCK ? c.work.picking.dive() : null;
            boolean picks = bed != null && c.isInWater() && !c.isInLava()
                    && c.getAirSupply() > Math.max(c.getMaxAirSupply() / 2, waterOverhead(c) * TICKS_UP_A_BLOCK + 60);
            boolean down = picks && c.getEyePosition().distanceTo(bed.getCenter()) > 2.5;
            // scoop_mob: down to the fish under him, as for a foe, though with a bucket and not a blade in hand.
            var caught = c.work.job == CompanionWork.Job.CHORE ? c.work.chores.dive() : null;
            boolean scoops = caught != null && caught.isAlive() && caught.isInWater() && c.isInWater() && !c.isInLava() && caught.getY() < c.getY() - .5
                    && c.getAirSupply() > Math.max(c.getMaxAirSupply() / 2, waterOverhead(c) * TICKS_UP_A_BLOCK + 60);
            var death = c.work.guideDiveTarget();
            boolean guidesDown = death != null && c.isInWater() && !c.isInLava() && c.getY() > death.getY() + .5
                    && BlockPos.containing(c.getX(), death.getY(), c.getZ()).equals(death)
                    && c.getAirSupply() > waterOverhead(c) * TICKS_UP_A_BLOCK + 60;
            // Digging on the bed (CompanionDiveDig): down to it and not lifted off it.
            boolean digs = c.work.dive.held() && c.isInWater() && !c.isInLava();
            // The game's own sinking for a player's Shift in water (LivingEntity.goDownInWater).
            if (dives || sinks || down || scoops || guidesDown || digs && !c.onGround()) c.setDeltaMovement(c.getDeltaMovement().add(0, -.04, 0));
            else if (picks || digs) return;
            else super.tick();
        }
    }

    /** The float lifts him about a tenth of a block a tick; a little more for the way. */
    static final int TICKS_UP_A_BLOCK = 12;

    /** Blocks of water over the eyes, up to the air; NO_WAY_UP under a roof, or deeper than any breath reaches. */
    static int waterOverhead(net.minecraft.world.entity.Entity entity) {
        var pos = BlockPos.containing(entity.getEyePosition()).mutable();
        for (int blocks = 0; blocks < 32; blocks++, pos.move(0, 1, 0)) {
            if (entity.level().getFluidState(pos).is(FluidTags.WATER)) continue;
            return entity.level().getBlockState(pos).isAir() ? blocks : NO_WAY_UP;
        }
        return NO_WAY_UP;
    }
    static final int NO_WAY_UP = 1000;

    /** Nodes of deep water at his level he must still have ahead for the fast stroke; the last of the way is an ordinary one. */
    private static final int FAST_STROKE_AHEAD = 3;
    /** The fast stroke is held a few ticks more, as a player keeps Ctrl held: see stroke(). */
    private int fastStrokeUntil;
    /** Fallen behind a player swimming at the ordinary stroke, he catches up with the fast one to this many blocks. */
    private static final int CAUGHT_UP = 6;
    private boolean catchingUp;

    /**
     * A long way through deep water like a player holding Ctrl: sprinting, lying flat. The water then holds him back less (0.9
     * instead of 0.8 a tick) and he swims twice as fast; with the ordinary stroke the player sprint-swimming left him behind
     * (seen in the owner's game). Near the bank, the end of the way, in shallow water and out of it — the ordinary stroke, upright.
     */
    void stroke() {
        var path = c.getNavigation().getPath();
        // After a player swimming at the ordinary stroke, the ordinary stroke too, unless fallen far behind (as on foot: CompanionTravel
        // runs only after a sprinting player or a far one). The fast one caught him up in seconds, he stood up at the player's heels
        // and lay down again as the player swam on (issue 58). Once catching up, he keeps on until close: his ordinary stroke is a
        // little slower than the player's, and at the edge of «far» he lay down and stood up again every second.
        var player = c.getOwnerPlayer();
        BlockPos followed = player != null && c.travel().follows(player.blockPosition()) ? player.blockPosition() : null;
        catchingUp = followed != null && (c.travel().running() || catchingUp && c.distanceToSqr(player) > CAUGHT_UP * CAUGHT_UP);
        boolean paced = followed != null && c.level().getFluidState(followed).is(FluidTags.WATER) && !player.isSprinting() && !catchingUp;
        boolean ahead = c.isInWater() && !paced && swimAhead(path, followed);
        if (ahead) fastStrokeUntil = c.tickCount + 5;
        // Between two routes (one ends, the next comes a tick later), or bobbed out of the water by the float for a tick: still the
        // same swim, not a stop (28.10: else he stood up and lay down again there). A route taken away («стой», the player
        // reached) is a stop: upright at once.
        boolean held = c.isSprinting() && c.tickCount < fastStrokeUntil && (path != null && path.isDone() || !c.isInWater());
        boolean fast = (ahead || held) && !c.onGround() && !c.isPassenger() && c.isAlive();
        // The same flag runs on land (a long way, a sprinting player): set here, or this stroke would switch it off every tick.
        // Not wading: water at his feet, even before the game has noticed it, is walked through upright (knee-deep tests).
        boolean sprint = fast || !c.isInWater() && c.level().getFluidState(c.blockPosition()).isEmpty() && !c.isPassenger() && c.isAlive() && (c.travel().running() && !(c.getNavigation() instanceof CompanionNavigation slow && slow.slowsForJump()) || c.getNavigation() instanceof CompanionNavigation nav && nav.sprintsToJump()) && !(c.getNavigation() instanceof CompanionNavigation ladder && ladder.climbs());
        if (c.isSprinting() != sprint) c.setSprinting(sprint);
        if (c.getPose() == (fast ? Pose.STANDING : Pose.SWIMMING)) c.setPose(fast ? Pose.SWIMMING : Pose.STANDING);
        // At a sprint the game sinks nothing in water (Entity.getFluidFallingAdjustedMovement): the float lifted him till he lay on
        // the water and now and then out of it. The ordinary sinking keeps him in it at the usual depth. The game takes it off after
        // the water's drag (0.8), here it comes before: a fifth more, or the float still lifted him out now and then (2 of 100 swims).
        if (fast && c.isInWater()) c.setDeltaMovement(c.getDeltaMovement().add(0, -c.getGravity() / 16 / .8, 0));
    }

    /** {@code followed}: where the player he follows is now, or null. */
    private boolean swimAhead(Path path, BlockPos followed) {
        if (path == null || path.isDone()) return false;
        int ahead = Math.min(path.getNodeCount(), path.getNextNodeIndex() + FAST_STROKE_AHEAD);
        // A route the search cut short goes on from its end (water costs the search more, and its steps ran out after fourteen
        // blocks of the pool in the tests): only the real end of the way slows him down.
        // A route to where the player was is not the end either while he swims on past it (issue 58: else Oleg stood up at every
        // old route's end and lay down on the next, over and over).
        if (ahead - path.getNextNodeIndex() < FAST_STROKE_AHEAD && path.canReach()
                && (followed == null || followed.distSqr(path.getTarget()) <= FAST_STROKE_AHEAD * FAST_STROKE_AHEAD)) return false;
        for (int index = path.getNextNodeIndex(); index < ahead; index++) {
            BlockPos node = path.getNodePos(index);
            // Two blocks deep at least: in water to the knees a player stands, and his eyes over it never start the swim.
            if (node.getY() > c.getY() + .5 || !c.level().getFluidState(node).is(FluidTags.WATER) || !c.level().getFluidState(node.below()).is(FluidTags.WATER)) return false;
        }
        return true;
    }

    /**
     * The game pushes a mob with the whole current wherever there is any, a player only as hard as the water around him runs: the
     * streams he stands in averaged, and a thin spill under .4 of a block weaker still. He is pushed like the player (ticket 66: one
     * spilt source carried him off). Looked at only where the game has just pushed him, so nothing is read on dry land.
     */
    void pushedLikeAPlayer(Runnable game) {
        Vec3 before = c.getDeltaMovement();
        game.run();
        Vec3 push = c.getDeltaMovement().subtract(before);
        if (push.lengthSqr() == 0 || c.getFluidHeight(FluidTags.LAVA) > 0) return;
        var box = c.getBoundingBox().deflate(.001);
        var pos = new BlockPos.MutableBlockPos();
        Vec3 sum = Vec3.ZERO;
        double height = 0;
        int cells = 0;
        // The game's own order and sums (Entity.updateFluidHeightAndDoFluidPushing).
        for (int x = Mth.floor(box.minX); x < Mth.ceil(box.maxX); x++)
            for (int y = Mth.floor(box.minY); y < Mth.ceil(box.maxY); y++)
                for (int z = Mth.floor(box.minZ); z < Mth.ceil(box.maxZ); z++) {
                    var water = c.level().getFluidState(pos.set(x, y, z));
                    double top = y + water.getHeight(c.level(), pos);
                    if (!water.is(FluidTags.WATER) || top < box.minY) continue;
                    height = Math.max(top - box.minY, height);
                    Vec3 flow = water.getFlow(c.level(), pos);
                    sum = sum.add(height < .4 ? flow.scale(height) : flow);
                    cells++;
                }
        // A liquid of another mod with no water tag: the game's push stays.
        if (cells == 0) return;
        Vec3 current = push.scale(sum.length() / cells);
        // As for a player standing still: the weakest of currents still shifts him.
        if (current.lengthSqr() > 0 && Math.abs(before.x) < .003 && Math.abs(before.z) < .003 && current.length() < .0045) current = current.normalize().scale(.0045);
        c.setDeltaMovement(before.add(current));
    }

    /** Out of the water at a bank, and kept from being carried off a drop by it (ticket 129). Every tick, after the stroke. */
    void climbOutOfWater() {
        climbOut();
        holdInFall();
        holdOnLedge();
    }

    /** How long the side-on approach to a bank is kept after the wall was touched: the collision flickers as he is pushed back. */
    private static final int ALIGN_TICKS = 10;
    private BlockPos alignNode;
    private int alignUntil;
    private net.minecraft.world.level.pathfinder.Path alignPath;

    /**
     * Pressed against the wall under a bank, aimed at its far side, his stroke is split between the wall and the way along it, and a flowing
     * cell's current (0.014 a tick against his 0.02) carries him down the wall into a dead end: a flooded ore hole under a roof, where there is
     * no head room to rise to the bank (#106). Along the wall first, until he is in line with the bank, then onto it.
     */
    private void alignAlongTheBank(BlockPos bank) {
        double dx = bank.getX() + .5 - c.getX(), dz = bank.getZ() + .5 - c.getZ();
        if (Math.abs(dx) >= 1.6 || Math.abs(dz) >= 1.6) return;
        // The wall is where he is pressed against, not where the bank's centre is nearer: along it only, never into it.
        boolean wallOnX = Math.abs(dx) > .05 && !c.level().noCollision(c, c.getBoundingBox().move(Math.signum(dx) * .05, 0, 0));
        boolean wallOnZ = Math.abs(dz) > .05 && !c.level().noCollision(c, c.getBoundingBox().move(0, 0, Math.signum(dz) * .05));
        if (wallOnX == wallOnZ) return;
        if (wallOnX ? Math.abs(dz) > ALIGNED : Math.abs(dx) > ALIGNED)
            c.getMoveControl().setWantedPosition(wallOnX ? c.getX() : bank.getX() + .5, c.getY(), wallOnX ? bank.getZ() + .5 : c.getZ(), 1.0);
    }
    private static final double ALIGNED = .12;

    /**
     * The same at a corner on the level (live game 31.12, sixteen minutes in a flooded passage one wide): the current presses him out of the middle
     * of his cell, his side meets the block beside the next one, and the stroke aimed past it never brings him back against the current.
     * Back to the line of the way first, then on. On dry land nothing presses him, and the walk stays the game's.
     */
    private void alignWithTheWay(Path path) {
        alignNode = path.getNextNodePos(); alignPath = path; alignUntil = c.tickCount + ALIGN_TICKS;
        alignAlongTheBank(alignNode);
    }
    /** A bank is at most this far over his feet: two out of the water (CompanionMoves); a node higher up the way is none. */
    private static final double BANK_UP = 2;

    /**
     * At a bank a block over the water, like a player: hold the jump while pressing against it, until out (marathon 23.10,
     * «берег»: the game's float stops pushing once the head is out, the lift of the water reached half a block short of the bank,
     * and he bobbed at the island's edge for minutes). Only while the route really goes up onto that bank.
     */
    private void climbOut() {
        if (c.isInWater()) c.lastInWaterTick = c.tickCount;
        // Diving from the air beside a bank, the bank is not where he is going (ticket 458: it pulled him off every dive).
        if (c.deathTrip.dive.holds()) return;
        // In the water, or just lifted out of it at the bank by the water's own push (a few ticks ago).
        if (c.tickCount - c.lastInWaterTick > 3) return;
        var path = c.getNavigation().getPath();
        boolean routed = path != null && !path.isDone();
        if (routed && c.isInWater() && c.tickCount < alignUntil && alignNode != null && path == alignPath) alignAlongTheBank(alignNode);
        // With a route he must be pressing on the bank; without one (see below) he is turned to press on it.
        if (routed && !c.horizontalCollision) return;
        // The bank a node or two ahead counts too: along an island's edge the route often keeps one more cell of water first
        // (marathon 23.10: he bobbed along the shore of the island and never got out).
        boolean bank = false;
        BlockPos bankNode = null;
        // Lifted out by the water, his feet are already less than half a block under the bank, and it is still the bank (28.10:
        // with the half block asked there too, the push off came only on the fourth lift — three seconds of bobbing at the edge).
        double above = c.isInWater() ? .5 : 0;
        if (routed)
            for (int index = path.getNextNodeIndex(); index < Math.min(path.getNodeCount(), path.getNextNodeIndex() + 3) && !bank; index++) {
                BlockPos node = path.getNodePos(index);
                bank = node.getY() > c.getY() + (c.onGround() ? above : 0) && node.getY() <= c.getY() + BANK_UP && Math.abs(node.getX() + .5 - c.getX()) < 1.6 && Math.abs(node.getZ() + .5 - c.getZ()) < 1.6;
                if (bank) bankNode = node;
            }
        // Bobbing at the bank, the game's navigation gives the route up as «stuck»: then the bank in front of him, if where he is
        // going (the player, the work) lies higher than the water.
        if (!bank && !routed) {
            BlockPos destination = c.recoveryDestination();
            if (destination == null || destination.getY() <= c.getY() + above) return;
            BlockPos front = c.blockPosition().relative(c.getDirection());
            for (int up = 1; up <= 2 && !bank; up++) bank = CompanionMiningNavigation.standable(c, front.above(up));
            // Pressing on towards it, as the route would have.
            if (bank) c.getMoveControl().setWantedPosition(front.getX() + .5, front.getY() + 1, front.getZ() + .5, 1.0);
        }
        if (!bank && routed && c.isInWater()) alignWithTheWay(path);
        if (!bank) return;
        if (c.isInWater()) {
            if (bankNode != null) { alignNode = bankNode; alignPath = path; alignUntil = c.tickCount + ALIGN_TICKS; alignAlongTheBank(bankNode); }
            c.getJumpControl().jump();
            return;
        }
        if (!c.horizontalCollision) return;
        // Lifted out at the edge, the push off is a player's ordinary jump: the water's push alone stops some way short of a block.
        if (c.getDeltaMovement().y < .2 && c.tickCount >= c.nextWaterJump) {
            c.nextWaterJump = c.tickCount + 10;
            c.setDeltaMovement(c.getDeltaMovement().x, c.jumpPower(), c.getDeltaMovement().z);
        }
    }

    /**
     * Swimming up falling water, like a player steering to stay in it: the flow pushed him off its side, and a waterfall in the open
     * put him out over a drop (mine world void-5 of seed 20261031, ticket 129: ten blocks onto the floor of a pit, three deaths a run;
     * the float lifts him up it with no route at all). Held over the middle of his cell while nothing steers him sideways out of it.
     */
    private void holdInFall() {
        if (!c.isInWater() || c.isInLava()) return;
        BlockPos at = c.blockPosition();
        var water = c.level().getFluidState(at);
        if (!water.is(FluidTags.WATER) || water.isSource() || !water.getValue(net.minecraft.world.level.material.FlowingFluid.FALLING)) return;
        var path = c.getNavigation().getPath();
        if (path != null && !path.isDone() && !sameColumn(path.getNextNodePos(), at)) return;
        var control = c.getMoveControl();
        if (control.hasWanted() && !sameColumn(BlockPos.containing(control.getWantedX(), at.getY(), control.getWantedZ()), at)) return;
        if (!overADrop(at)) return;
        var v = c.getDeltaMovement();
        c.setDeltaMovement((at.getX() + .5 - c.getX()) * HOLD, v.y, (at.getZ() + .5 - c.getZ()) * HOLD);
    }

    /**
     * A side of the cell open over more than a safe fall: air or the next falling water of a curtain down to a floor or a pool. Put
     * out onto a ledge a step away he is out of the fall, as he should be (the shaft tests of CompanionSwimTests).
     */
    private boolean overADrop(BlockPos at) {
        var level = c.level();
        var pos = new BlockPos.MutableBlockPos();
        for (var d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            int depth = 0;
            pos.set(at.getX() + d.getStepX(), at.getY(), at.getZ() + d.getStepZ());
            while (depth <= CompanionMoves.LAND_DROP + 1) {
                var state = level.getBlockState(pos);
                if (state.getFluidState().isSource() || !state.getCollisionShape(level, pos).isEmpty()) break;
                depth++;
                pos.move(0, -1, 0);
            }
            if (depth > CompanionMoves.LAND_DROP + 1) return true;
        }
        return false;
    }
    /**
     * Like a player holding Shift, in water while nothing leads him: the drift of a swim or a current does not carry him off a ledge
     * with more than a safe fall under it (ticket 129: up a waterfall onto a ledge, the route ended there, and the push of the water
     * put him over the pit, five blocks). Afloat, the same once the step takes him out of the water: at the lip of that waterfall the
     * stream carried him off it when the search for a way to the trees gave up (five blocks again). Just out of the water, on its bank
     * or still in the air, the drift is the water's yet, so a few ticks more: it put him out of a thin water on a ledge right at its
     * edge, and out of the stream half over a ledge below his feet, which he missed on the way down. Not afloat whatever lies beyond
     * the water: his way out of a pool onto his own step (CompanionExpeditionWade) is led only every other tick and stuck so. Before the
     * move control's tick, so its wanted point is still there to say he is steered; a route's drop, a blow's knockback and a step off
     * his column on dry land (CompanionTreeDescentTests) move him as before.
     */
    private void holdOnLedge() {
        if (c.isInWater()) wetUntil = c.tickCount + DRIFT_TICKS;
        else if (c.tickCount > wetUntil) return;
        if (c.hurtTime > 0 || c.isPassenger() || !c.getNavigation().isDone() || c.getMoveControl().hasWanted()) return;
        var v = c.getDeltaMovement();
        if (v.x == 0 && v.z == 0) return;
        var moved = c.getBoundingBox().move(v.x, 0, v.z);
        if (c.isInWater() && !c.onGround() && wet(moved)) return;
        if (c.level().noCollision(c, new net.minecraft.world.phys.AABB(moved.minX, moved.minY - CompanionMoves.LAND_DROP - 1, moved.minZ, moved.maxX, moved.minY, moved.maxZ)))
            c.setDeltaMovement(0, v.y, 0);
    }

    /** The box in water as the game counts it (Entity.updateFluidHeightAndDoFluidPushing): a cell of water with its surface above the box's bottom. */
    private boolean wet(net.minecraft.world.phys.AABB box) {
        box = box.deflate(1.0E-3);
        for (BlockPos p : BlockPos.betweenClosed(Mth.floor(box.minX), Mth.floor(box.minY), Mth.floor(box.minZ), Mth.floor(box.maxX), Mth.floor(box.maxY), Mth.floor(box.maxZ))) {
            var water = c.level().getFluidState(p);
            if (water.is(FluidTags.WATER) && p.getY() + water.getHeight(c.level(), p) >= box.minY) return true;
        }
        return false;
    }

    /** Out of the water, the ground's friction ends his drift within this many ticks. */
    private static final int DRIFT_TICKS = 10;
    private int wetUntil;

    /** A fifth of the way back to the middle a tick: the flow's push (0.014 a tick) never builds up. */
    private static final double HOLD = .2;

    private static boolean sameColumn(BlockPos a, BlockPos b) { return a.getX() == b.getX() && a.getZ() == b.getZ(); }

    /**
     * The game's movement control «jumps» at a point higher than a step and then holds the stroke forward, deaf to the route,
     * until the feet touch ground — in deep water never (marathon 23.10, «берег»: at the island's bank he swam straight on past
     * it, through «стой», forty blocks into the corner). In the water the jump is a stroke up and over at once: the next tick he
     * steers by his route again, or stops if there is none.
     */
    static final class SwimmingMoveControl extends net.minecraft.world.entity.ai.control.MoveControl {
        final CompanionEntity c;
        private boolean steeringOnVine;
        private boolean backing, backed;
        private float backForward, backSideways;

        SwimmingMoveControl(CompanionEntity c) { super(c); this.c = c; }
        /**
         * On a ladder the game's control hops whenever his feet are below the top of the ladder's block (it has a collision shape: a
         * mob climbs a slab so), and the hop is then held forward, deaf to the route, until the ground: off the ladder. Here he only
         * steers to the next point; up and down are the climb (CompanionJumps.climb) and the game's own hold of a climber.
         */
        private void climb() {
            operation = Operation.WAIT;
            double dx = wantedX - c.getX(), dz = wantedZ - c.getZ();
            double distanceSqr = dx * dx + dz * dz;
            if (distanceSqr < MIN_SPEED_SQR) { c.setZza(0); return; }
            c.setSpeed((float)(speedModifier * c.getAttributeValue(Attributes.MOVEMENT_SPEED)));
            if (c.getInBlockState().is(Blocks.VINE)) {
                steerOnVine(dx, dz, distanceSqr);
                return;
            }
            c.setYRot(rotlerp(c.getYRot(), (float)(Mth.atan2(dz, dx) * 57.2957763671875) - 90, 90F));
            c.setZza(1);
        }

        private void steerOnVine(double dx, double dz, double distanceSqr) {
            // Ease toward the centre on a vertical climb. Step off at walking speed without turning until clear.
            if (Mth.floor(wantedX) != c.getBlockX() || Mth.floor(wantedZ) != c.getBlockZ()) {
                double distance = Math.sqrt(distanceSqr);
                dx /= distance;
                dz /= distance;
            }
            float yaw = c.getYRot() * Mth.DEG_TO_RAD;
            float sin = Mth.sin(yaw), cos = Mth.cos(yaw);
            c.setXxa((float)(dx * cos + dz * sin));
            c.setZza((float)(dz * cos - dx * sin));
            steeringOnVine = true;
        }

        /**
         * One tick of a step that does not turn him (CompanionBowDistance, which has looked at the cells). Not the game's strafe: off a cell it
         * does not call walkable (a dirt path, soul sand, a slab, by water) it walks forward, and in a portal it asks an evaluator with no mob.
         */
        void back(float forward, float sideways) { backForward = forward; backSideways = sideways; backing = true; }
        void stand() { backing = false; }

        @Override public void tick() {
            if (backed) {
                c.setXxa(0);
                backed = false;
            }
            if (backing) {
                backing = false;
                backed = true;
                operation = Operation.WAIT;
                c.openGateUnder();
                c.setSpeed((float)(CompanionBowDistance.BACKWARDS * c.getAttributeValue(Attributes.MOVEMENT_SPEED)));
                c.setZza(backForward);
                c.setXxa(backSideways);
                return;
            }
            if (steeringOnVine) {
                c.setXxa(0);
                steeringOnVine = false;
            }
            if (operation == Operation.JUMPING && (c.isInWater() || c.isInLava()) && !c.onGround()) operation = c.getNavigation().isDone() ? Operation.WAIT : Operation.MOVE_TO;
            if (c.onClimbable() && operation != Operation.WAIT) { climb(); return; }
            // A shut gate in his cell is a step to the game's control (its 1.5-high shape is no door and no fence): open it first.
            c.openGateUnder();
            super.tick();
        }
    }
}
