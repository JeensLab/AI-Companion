package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.neoforged.neoforge.common.ItemAbilities;

import java.util.EnumSet;
import java.util.List;

/**
 * «Прикрой меня щитом»: the guard order with a shield, as a player covers a friend. He stands a step from the player on the line to the mob
 * that shoots at them, shield to it, and keeps that place as the player moves, backwards too. A monster close to either of them is fought as
 * ever; a farther one is never walked at. With no shield in the left hand it is the plain guard.
 */
public final class CompanionBodyguard extends Goal {
    /** The shield, the player's side of the order: the item of the plan step «protect». */
    public static final String SHIELD = "shield";
    /** How far a shooter is looked for, how far from the player he still covers, and how close a foe must be to be fought. */
    private static final double SHOOTERS = 20, COVERS = 8, FIGHT_PLAYER = 4, FIGHT_HIM = 3.5;
    /** Where he stands, blocks from the player towards the shooter; aside, while the player draws on it. */
    private static final double AHEAD = 1.3, ASIDE = 1.2;
    /** His own pace and, to keep up with a player who runs, the pace of one; the spot is taken as reached within this. */
    private static final double PACE = .23, FAST = .28, THERE = .05;
    /** A new look for shooters this often; the one he faces is kept at least this long, and this long after it drops out of sight. */
    private static final int LOOK = 5, KEPT = 15, LOST = 20;
    private static final double SAMPLE = .4, DROP = 1.05, EDGE = .15;

    private final CompanionEntity c;
    private boolean ordered, covering;
    private Mob shooter;
    private int lookAt, chosenAt, seenAt, givenUpTill;
    private double side;

    CompanionBodyguard(CompanionEntity c) { this.c = c; setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP)); }

    /** The order, after the guard is on: the shield from the bag, or one made of what he carries; says so when there is none. */
    CompanionActionResult order() {
        ordered = true;
        c.ownShieldOff = false;
        if (!shielded() && !c.equipItem(SHIELD, "offhand").success()) {
            if (c.work.items.craftFromBagMakingRoom("minecraft:shield", 1).success()) c.equipItem(SHIELD, "offhand");
        }
        return CompanionActionResult.ok(shielded() ? "Прикрываю щитом, держись рядом."
                : "Щита у меня нет, и сделать не из чего. Охраняю так.");
    }

    void clear() { ordered = false; shooter = null; }
    void save(CompoundTag tag) { tag.putBoolean("ShieldCover", ordered); }
    void load(CompoundTag tag) { ordered = tag.getBoolean("ShieldCover") && c.protecting; }

    private boolean shielded() { return c.getOffhandItem().canPerformAction(ItemAbilities.SHIELD_BLOCK); }

    /** The order stands and he has a shield for it: no hiding from shots, no walking off to a far foe. */
    boolean active() { return ordered && c.protecting && shielded() && !c.hasActiveWorkOrder(); }

    /** On the line this tick; the shield is up and faces {@link #shooter}. */
    boolean covering() { return covering; }
    LivingEntity shooter() { return shooter; }

    /** Not a target while he covers: a foe close to neither of them. */
    boolean leaves(LivingEntity target) {
        if (target == null || !active()) return false;
        ServerPlayer owner = c.getOwnerPlayer();
        return owner != null && c.distanceToSqr(target) > FIGHT_HIM * FIGHT_HIM && target.distanceToSqr(owner) > FIGHT_PLAYER * FIGHT_PLAYER;
    }

    @Override public boolean canUse() {
        if (!active() || c.getTarget() != null || c.inventoryViewers != 0 || c.isPassenger() || c.isInWater() || c.tickCount < givenUpTill
                || !(c.level() instanceof ServerLevel level)) return false;
        ServerPlayer owner = c.getOwnerPlayer();
        if (owner == null || !owner.isAlive() || owner.isSpectator() || c.distanceToSqr(owner) > COVERS * COVERS) return false;
        look(level, owner);
        return shooter != null;
    }

    @Override public boolean canContinueToUse() { return canUse(); }
    @Override public boolean requiresUpdateEveryTick() { return true; }
    @Override public void start() { c.getNavigation().stop(); }
    @Override public void stop() { covering = false; }

    private void look(ServerLevel level, ServerPlayer owner) {
        if (shooter != null && (!shooter.isAlive() || shooter.level() != level || shooter.distanceToSqr(owner) > SHOOTERS * SHOOTERS)) shooter = null;
        if (c.tickCount < lookAt && c.tickCount >= lookAt - LOOK) return;
        lookAt = c.tickCount + LOOK;
        List<Mob> shooting = level.getEntitiesOfClass(Mob.class, owner.getBoundingBox().inflate(SHOOTERS), mob -> aims(mob, owner));
        if (shooter != null && shooting.contains(shooter)) seenAt = c.tickCount;
        else if (c.tickCount - seenAt > LOST) shooter = null;
        Mob best = null;
        for (Mob mob : shooting) if (best == null || rank(mob, owner) < rank(best, owner)) best = mob;
        if (best == null || best == shooter) return;
        // Not to and fro between two: another only when it draws and this one does not, or it is much the nearer.
        if (shooter != null && (c.tickCount - chosenAt < KEPT || rank(best, owner) > rank(shooter, owner) - 3)) return;
        shooter = best;
        chosenAt = seenAt = c.tickCount;
    }

    /** Lower is faced first: the one drawing before any other, then the nearer to the player. */
    private static double rank(Mob mob, ServerPlayer owner) { return mob.distanceTo(owner) - (mob.isUsingItem() ? 100 : 0); }

    private boolean aims(Mob mob, ServerPlayer owner) {
        return mob.isAlive() && !mob.isNoAi() && !(mob instanceof Creeper) && (mob.getTarget() == owner || mob.getTarget() == c)
                && (mob.getMainHandItem().getItem() instanceof ProjectileWeaponItem || mob instanceof Blaze) && mob.hasLineOfSight(owner);
    }

    @Override public void tick() {
        ServerPlayer owner = c.getOwnerPlayer();
        if (owner == null || shooter == null || !(c.level() instanceof ServerLevel level)) return;
        covering = true;
        c.movementIntent(null);
        c.getNavigation().stop();
        float yaw = (float) (Mth.atan2(shooter.getZ() - c.getZ(), shooter.getX() - c.getX()) * Mth.RAD_TO_DEG) - 90.0F;
        c.setYRot(yaw);
        c.setYBodyRot(yaw);
        c.setYHeadRot(yaw);
        // A knock from a hit plays out: steering through its hop would carry him over an edge.
        if (!c.onGround() || c.getDeltaMovement().y > 0) return;
        Vec3 spot = spot(level, owner);
        if (spot == null) {
            // No straight safe step to any place on the line: far from the player, the following walks him the long way.
            if (c.distanceToSqr(owner) > 16) givenUpTill = c.tickCount + 40;
            halt();
            return;
        }
        double dx = spot.x - c.getX(), dz = spot.z - c.getZ(), length = Math.hypot(dx, dz);
        if (length < THERE) { halt(); return; }
        double pace = Math.min(length, owner.isSprinting() ? FAST : PACE);
        c.setDeltaMovement(dx / length * pace, c.getDeltaMovement().y, dz / length * pace);
        if (spot.y > c.getY() + c.maxUpStep() && length < 1.2) c.getJumpControl().jump();
    }

    private void halt() { c.setDeltaMovement(0, c.getDeltaMovement().y, 0); }

    /** The first place on the line, or close by it, that a straight safe step reaches; its height is where he would stand. */
    private Vec3 spot(ServerLevel level, ServerPlayer owner) {
        double dx = shooter.getX() - owner.getX(), dz = shooter.getZ() - owner.getZ(), far = Math.hypot(dx, dz);
        if (far < 1.0E-3) return null;
        double ux = dx / far, uz = dz / far;
        if (drawsOn(owner, ux, uz)) {
            // The side he is on already, kept while the player draws.
            if (side == 0) side = (c.getX() - owner.getX()) * -uz + (c.getZ() - owner.getZ()) * ux < 0 ? -ASIDE : ASIDE;
        } else side = 0;
        for (double turn : new double[] {0, .5, -.5})
            for (double ahead : new double[] {AHEAD, 2.2, .9}) {
                double x = ux * Math.cos(turn) - uz * Math.sin(turn), z = ux * Math.sin(turn) + uz * Math.cos(turn);
                Vec3 end = walk(level, owner.getX() + x * ahead - uz * side, owner.getZ() + z * ahead + ux * side);
                if (end != null) return end;
            }
        return null;
    }

    private static boolean drawsOn(ServerPlayer owner, double ux, double uz) {
        var held = owner.getMainHandItem();
        boolean drawing = owner.isUsingItem() && owner.getUseItem().getItem() instanceof ProjectileWeaponItem
                || held.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(held);
        if (!drawing) return false;
        Vec3 view = owner.getViewVector(1.0F);
        double flat = Math.hypot(view.x, view.z);
        return flat > 1.0E-3 && (view.x * ux + view.z * uz) / flat > .9;
    }

    /** Where a straight walk to the point ends, or null: a wall, a drop of more than a block, a fluid, something that burns, or a portal. */
    private Vec3 walk(ServerLevel level, double toX, double toZ) {
        double fromX = c.getX(), fromZ = c.getZ(), length = Math.hypot(toX - fromX, toZ - fromZ);
        int samples = Math.max(1, (int) Math.ceil(length / SAMPLE));
        AABB box = c.getBoundingBox().deflate(1.0E-4);
        double y = c.getY();
        for (int i = 1; i <= samples; i++) {
            double part = (double) i / samples, x = fromX + (toX - fromX) * part, z = fromZ + (toZ - fromZ) * part;
            AABB at = box.move(x - fromX, y - c.getY(), z - fromZ);
            double lift = level.noCollision(c, at) ? 0 : level.noCollision(c, at.move(0, c.maxUpStep(), 0)) ? c.maxUpStep()
                    : level.noCollision(c, at.move(0, DROP, 0)) ? DROP : -1;
            if (lift < 0) return null;
            AABB lifted = at.move(0, lift, 0);
            double down = -(lift + DROP);
            // Floor well under him, not under the rim of his box alone: from there a hair of drift takes him over the edge.
            AABB sole = lifted.deflate(EDGE, 0, EDGE);
            double fall = Shapes.collide(Direction.Axis.Y, sole, level.getBlockCollisions(c, sole.expandTowards(0, down, 0)), down);
            if (fall <= down + 1.0E-6) return null;
            y = y + lift + fall;
            if (!clear(level, box.move(x - fromX, y - c.getY(), z - fromZ), BlockPos.containing(x, y + .01, z))) return null;
        }
        return new Vec3(toX, y, toZ);
    }

    private static boolean clear(ServerLevel level, AABB box, BlockPos feet) {
        if (!level.hasChunkAt(feet) || !CompanionFootwork.harmless(level, feet)) return false;
        for (BlockPos pos : BlockPos.betweenClosed(Mth.floor(box.minX), Mth.floor(box.minY - .5), Mth.floor(box.minZ),
                Mth.floor(box.maxX), Mth.floor(box.maxY), Mth.floor(box.maxZ))) {
            BlockState state = level.getBlockState(pos);
            if (!state.getFluidState().isEmpty() || state.is(Blocks.NETHER_PORTAL) || state.is(Blocks.END_PORTAL) || state.is(Blocks.END_GATEWAY)) return false;
        }
        return true;
    }
}
