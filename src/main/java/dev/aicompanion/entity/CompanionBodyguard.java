package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.entity.monster.SpellcasterIllager;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.neoforged.neoforge.common.ItemAbilities;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

/**
 * «Прикрой меня щитом»: the guard order with a shield, as a player covers a friend. He stands a step from the player on the line to the mob
 * that shoots at them, shield to it, and keeps that place as the player moves, backwards too. A monster close to either of them is fought as
 * ever; a farther one is not walked at, save one whose attack a shield does not stop. It is the plain guard with no shield in the left
 * hand, while the shooters stand too far apart for one place to cover, and while the player is well above or below him.
 */
public final class CompanionBodyguard extends Goal {
    /** The shield, the player's side of the order: the item of the plan step «protect». */
    public static final String SHIELD = "shield";
    /** How far a shooter is looked for, how far from the player he still covers, and how close a foe must be to be fought. */
    private static final double SHOOTERS = 20, COVERS = 8, FIGHT_PLAYER = 4, FIGHT_HIM = 3.5;
    /** Where he stands, blocks from the player towards the shooter; aside, while the player draws on it. */
    private static final double AHEAD = 1.3, ASIDE = 1.2;
    /** His own pace and, to keep up with a player who runs, the pace of one; the spot is taken as reached within this. */
    private static final double PACE = .23, FAST = .28, THERE = .05, HEADWAY = .5;
    /** A new look for shooters this often; the one he faces is kept at least this long, and this long after it drops out of sight. */
    private static final int LOOK = 5, KEPT = 15, LOST = 20;
    private static final double SAMPLE = .4, DROP = 1.05, EDGE = .15;
    /** With several shooters: nearer to the player, the wider of them still has him between. */
    private static final double AHEAD_OF_SEVERAL = .9;
    /**
     * The widest angle between two shooters, seen from the player, that one place covers. Over APART for SPLIT ticks he fights as on guard;
     * under TOGETHER for JOINED ticks he takes the shield up again.
     */
    private static final double APART = Math.toRadians(45), TOGETHER = Math.toRadians(35);
    private static final int SPLIT = 10, JOINED = 40;
    /** The height between the player and him past which there is no line to stand on. */
    private static final double LEVEL = 1.5, EVEN = 1.1;
    /** Ticks with no safe way or no headway after which he stops trying: far from the player for CLEAR ticks, beside them as on guard for OPEN. */
    private static final int STUCK = 20, CLEAR = 40, OPEN = 100;

    private final CompanionEntity c;
    /** The switch «Прикрывать щитом по просьбе» (the player's setting, CompanionPreferences). */
    private boolean on = true;
    private boolean ordered, covering, apart, uneven;
    private Mob shooter;
    private List<Mob> shooting = List.of();
    private int chosenAt, seenAt, changingSince, unevenSince, givenUpTill;
    private double side, pushX, pushZ;
    private boolean rise, hopping;
    private Vec3 mark;
    private int markedAt, openTill;

    CompanionBodyguard(CompanionEntity c) { this.c = c; setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP)); }

    /** Switched off, a cover under way ends and the guard goes on. */
    public static void setOn(CompanionEntity companion, boolean value) {
        companion.bodyguard.on = value;
        if (!value) companion.bodyguard.clear();
    }

    /** The order, after the guard is on: the shield from the hand or the bag, or one made of what he carries; says why when there is none. */
    CompanionActionResult order() {
        if (!on) return CompanionActionResult.ok("Прикрытие щитом выключено в настройках. Охраняю так.");
        ordered = true;
        c.ownShieldOff = false;
        String why = shielded() || takeUp() ? null : make();
        return CompanionActionResult.ok(why == null ? "Прикрываю щитом, держись рядом." : why + " Охраняю так.");
    }

    private boolean takeUp() {
        if (!c.equipItem(SHIELD, "offhand").success()) return false;
        // The stack the craft put aside in this hand has traded places with the shield: the hand is equipment again.
        c.work.items.handTaken(EquipmentSlot.OFFHAND);
        return true;
    }

    /** Makes a shield and takes it up; else the line that says why not. */
    private String make() {
        CompanionCrafting.Plan plan = plan(false);
        if (plan == null || plan.shortage()) return "Щита у меня нет, и сделать не из чего.";
        // No cell and no hand to hold the made thing: the materials are kept, not turned into a shield with nowhere to be.
        if (!plan.success() && !handFree()) return "Щита у меня нет, а сделать некуда: сумка и руки заняты.";
        CompanionActionResult made = c.work.items.craftFromBagMakingRoom("minecraft:shield", 1);
        if (!made.success()) return "Щита у меня нет. " + made.message();
        if (c.work.items.gridBlockIs("minecraft:shield")) c.work.items.gridIntoLeftHand();
        boolean up = shielded() || takeUp();
        // What a hand held for the craft goes back into the bag.
        c.work.items.putHeldStackBack();
        return up ? null : "Щит сделал, но взять не во что: сумка и руки заняты.";
    }

    /** What making a shield comes to with the bag as it is, without making it; with the grid's own cell when asked. */
    private CompanionCrafting.Plan plan(boolean gridCell) {
        if (!(c.level() instanceof ServerLevel level)) return null;
        List<ItemStack> bag = new ArrayList<>(c.companionInventory);
        if (gridCell) bag.add(ItemStack.EMPTY);
        return CompanionCrafting.plan(level, bag, "minecraft:shield", 1, c.hasCraftingTableNearby(), false);
    }

    /** Whether the order would find him a shield: without one it is the full guard and is weighed like it (CompanionDanger). */
    boolean canShield() {
        if (!on) return false;
        if (shielded() || c.companionInventory.stream().anyMatch(stack -> isShield(stack) && !c.carriedForPlayer(stack))) return true;
        // The same bag and hands as make() asks for: a cell for the thing, or a hand to hold it.
        CompanionCrafting.Plan plan = plan(true), asIs = plan(false);
        return plan != null && plan.success() && (asIs.success() || handFree()) && !(plan.placeTable() && !c.newBenchAllowed && c.hasKnownCraftingTableWithin(CompanionToolSense.BENCH_WALK));
    }

    private boolean handFree() { return c.getMainHandItem().isEmpty() || c.getOffhandItem().isEmpty(); }

    /** The shield in his left hand broke: a spare goes up, whatever the «свой щит» setting; with none he says so. */
    void broke() {
        if (ordered && !takeUp()) c.autonomySay("Щит сломался. Охраняю без щита.");
    }

    /** He has just stepped out of the way of the player's block: not straight back into its cell. */
    void madeRoom() { givenUpTill = c.tickCount + 40; }

    void clear() { ordered = apart = uneven = hopping = false; openTill = givenUpTill = 0; unevenSince = 0; shooter = null; shooting = List.of(); }
    void save(CompoundTag tag) {
        tag.putBoolean("ShieldCover", ordered);
        tag.putBoolean("ShieldCoverOn", on);
    }
    void load(CompoundTag tag) {
        on = !tag.contains("ShieldCoverOn") || tag.getBoolean("ShieldCoverOn");
        ordered = on && tag.getBoolean("ShieldCover") && c.protecting;
    }

    private static boolean isShield(ItemStack stack) { return stack.canPerformAction(ItemAbilities.SHIELD_BLOCK); }
    private boolean shielded() { return isShield(c.getOffhandItem()); }

    /** The order stands and can be kept with the shield: no hiding from shots, no walking off to a far foe. */
    boolean active() { return ordered && c.protecting && shielded() && !apart && !uneven && c.tickCount >= openTill && !c.hasActiveWorkOrder(); }

    /** The order has a shooter to hold the shield to: nothing else takes his legs. */
    boolean holding() { return active() && shooter != null; }

    /** On the line this tick; the shield is up and faces {@link #shooter}. */
    boolean covering() { return covering; }
    LivingEntity shooter() { return shooter; }

    /**
     * Not a target while he covers: a foe close to neither of them, unless the shield is no answer to it (its attack goes through, or it
     * shoots at them from farther than he looks).
     */
    boolean leaves(LivingEntity target) {
        if (target == null || !active()) return false;
        ServerPlayer owner = c.getOwnerPlayer();
        if (owner == null || c.distanceToSqr(target) <= FIGHT_HIM * FIGHT_HIM || target.distanceToSqr(owner) <= FIGHT_PLAYER * FIGHT_PLAYER) return false;
        if (target instanceof Witch || target instanceof SpellcasterIllager || target instanceof Guardian || target instanceof WitherBoss) return false;
        return !(target instanceof Mob mob && (mob.getTarget() == owner || mob.getTarget() == c) && CompanionShieldDefense.shoots(mob)
                && mob.distanceToSqr(owner) > SHOOTERS * SHOOTERS);
    }

    /**
     * Every tick, whatever has his legs (the melee goal and the bow hold them in a fight): who shoots at the player, whether one place
     * covers them all, and which of them he faces.
     */
    void watch() {
        if (!ordered || !c.protecting || c.tickCount % LOOK != 0 || !(c.level() instanceof ServerLevel level)) return;
        ServerPlayer owner = c.getOwnerPlayer();
        if (owner == null) return;
        boolean none = shooting.isEmpty();
        if (owner.onGround()) level(Math.abs(owner.getY() - c.getY()), none);
        // Given up beside the player and in a fight since: seen through before the shield is tried again.
        if (c.tickCount < openTill && c.getTarget() != null) openTill = Math.max(openTill, c.tickCount + STUCK);
        shooting = level.getEntitiesOfClass(Mob.class, owner.getBoundingBox().inflate(SHOOTERS), mob -> aims(mob, owner));
        spread(owner, none);
        if (shooter != null && (!shooter.isAlive() || shooter.level() != level || shooter.distanceToSqr(owner) > SHOOTERS * SHOOTERS)) shooter = null;
        if (shooter != null && shooting.contains(shooter)) seenAt = c.tickCount;
        else if (c.tickCount - seenAt > LOST) shooter = null;
        if (active() && leaves(c.getTarget())) c.setTarget(null);
        Mob best = null;
        for (Mob mob : shooting) if (best == null || rank(mob, owner) < rank(best, owner)) best = mob;
        if (best == null || best == shooter) return;
        // Not to and fro between two: another only when it draws and this one does not, or it is much the nearer.
        if (shooter != null && (c.tickCount - chosenAt < KEPT || rank(best, owner) > rank(shooter, owner) - 3)) return;
        shooter = best;
        chosenAt = seenAt = c.tickCount;
    }

    /** The player well above or below, with two heights and two waits as for the shooters. */
    private void level(double between, boolean first) {
        boolean now = between > (uneven ? EVEN : LEVEL);
        if (now == uneven) unevenSince = 0;
        else if (first && now) uneven = true;
        else if (unevenSince == 0) unevenSince = c.tickCount;
        else if (c.tickCount - unevenSince >= (uneven ? JOINED : SPLIT)) {
            uneven = now;
            unevenSince = 0;
        }
    }

    /** Whether the shooters stand too far apart, with the two waits that keep him from going to and fro; at once when the first appear. */
    private void spread(ServerPlayer owner, boolean first) {
        double widest = 0;
        for (Mob one : shooting)
            for (Mob other : shooting) {
                double between = Math.abs(Mth.wrapDegrees(Math.toDegrees(Math.atan2(one.getZ() - owner.getZ(), one.getX() - owner.getX())
                        - Math.atan2(other.getZ() - owner.getZ(), other.getX() - owner.getX()))));
                widest = Math.max(widest, Math.toRadians(between));
            }
        boolean now = widest > (apart ? TOGETHER : APART);
        if (now == apart) changingSince = 0;
        else if (first && now) apart = true;
        else if (changingSince == 0) changingSince = c.tickCount;
        else if (c.tickCount - changingSince >= (apart ? JOINED : SPLIT)) {
            apart = now;
            changingSince = 0;
        }
    }

    /** Lower is faced first: the one drawing before any other, then the nearer to the player. */
    private static double rank(Mob mob, ServerPlayer owner) { return mob.distanceTo(owner) - (mob.isUsingItem() ? 100 : 0); }

    private boolean aims(Mob mob, ServerPlayer owner) {
        return mob.isAlive() && !mob.isNoAi() && !(mob instanceof Creeper) && (mob.getTarget() == owner || mob.getTarget() == c)
                && CompanionShieldDefense.shoots(mob) && mob.hasLineOfSight(owner);
    }

    @Override public boolean canUse() {
        if (!active() || shooter == null || !shooter.isAlive() || c.getTarget() != null || c.inventoryViewers != 0 || c.isPassenger()
                || c.isInWater() || c.tickCount < givenUpTill || c.meals.drinking.active()) return false; // the shield is down while he drinks
        ServerPlayer owner = c.getOwnerPlayer();
        return owner != null && owner.isAlive() && !owner.isSpectator() && c.distanceToSqr(owner) <= COVERS * COVERS;
    }

    @Override public boolean canContinueToUse() { return canUse(); }
    @Override public boolean requiresUpdateEveryTick() { return true; }
    @Override public void start() { c.getNavigation().stop(); mark = null; hopping = false; }
    @Override public void stop() { covering = false; }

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
        // A knock from a hit plays out: steering through its hop would carry him over an edge. His own jump is steered to its end.
        if (!c.onGround() || c.getDeltaMovement().y > 0) {
            if (hopping && c.hurtTime == 0) c.setDeltaMovement(pushX, c.getDeltaMovement().y, pushZ);
            return;
        }
        hopping = false;
        Vec3 spot = spot(level, owner);
        double dx = spot == null ? 0 : spot.x - c.getX(), dz = spot == null ? 0 : spot.z - c.getZ(), length = Math.hypot(dx, dz);
        if (mark == null || spot != null && (length < HEADWAY || Math.hypot(c.getX() - mark.x, c.getZ() - mark.z) > HEADWAY)) {
            mark = c.position();
            markedAt = c.tickCount;
        } else if (c.tickCount - markedAt >= STUCK) {
            // No safe way, or none he gets along: far from the player the following walks him the long way, beside them he guards as ever.
            if (c.distanceToSqr(owner) > 16) givenUpTill = c.tickCount + CLEAR;
            else openTill = c.tickCount + OPEN;
            mark = null;
        }
        if (spot == null || length < THERE) { halt(); return; }
        double pace = Math.min(length, owner.isSprinting() ? FAST : PACE);
        pushX = dx / length * pace;
        pushZ = dz / length * pace;
        c.setDeltaMovement(pushX, c.getDeltaMovement().y, pushZ);
        if (rise) {
            hopping = true;
            c.getJumpControl().jump();
        }
    }

    private void halt() { c.setDeltaMovement(0, c.getDeltaMovement().y, 0); }

    /** The first place on the line, or close by it, that a straight safe step reaches; its height is where he would stand. */
    private Vec3 spot(ServerLevel level, ServerPlayer owner) {
        // Towards the one he faces, or between them all when there are several.
        double ux = 0, uz = 0;
        int several = 0;
        for (Mob mob : shooting.size() > 1 ? shooting : List.of(shooter)) {
            double dx = mob.getX() - owner.getX(), dz = mob.getZ() - owner.getZ(), far = Math.hypot(dx, dz);
            if (!mob.isAlive() || far < 1.0E-3) continue;
            ux += dx / far;
            uz += dz / far;
            several++;
        }
        double length = Math.hypot(ux, uz);
        if (length < 1.0E-3) return null;
        ux /= length;
        uz /= length;
        double sideNow = (c.getX() - owner.getX()) * -uz + (c.getZ() - owner.getZ()) * ux < 0 ? -1 : 1;
        if (drawsOn(owner, ux, uz)) {
            // The side he is on already, kept while the player draws.
            if (side == 0) side = sideNow * ASIDE;
        } else side = 0;
        boolean inTheWay = false;
        for (double turn : new double[] {0, .5, -.5})
            for (double ahead : new double[] {several > 1 ? AHEAD_OF_SEVERAL : AHEAD, 2.2, .9}) {
                double x = ux * Math.cos(turn) - uz * Math.sin(turn), z = ux * Math.sin(turn) + uz * Math.cos(turn);
                double toX = owner.getX() + x * ahead - uz * side, toZ = owner.getZ() + z * ahead + ux * side;
                if (crosses(owner, toX, toZ)) { inTheWay = true; continue; }
                Vec3 end = walk(level, owner, toX, toZ);
                if (end != null) return end;
            }
        // The player is between him and his place: round by the side, not through him (he would be pushed, over an edge perhaps).
        if (inTheWay)
            // First to the corner before and beside him; else level with him; pressed against his back, away behind first.
            for (double along : new double[] {AHEAD_OF_SEVERAL, 0, -AHEAD_OF_SEVERAL})
                for (double round : new double[] {sideNow, -sideNow}) {
                    double toX = owner.getX() - uz * round * AHEAD + ux * along, toZ = owner.getZ() + ux * round * AHEAD + uz * along;
                    if (crosses(owner, toX, toZ)) continue;
                    Vec3 end = walk(level, owner, toX, toZ);
                    if (end != null) return end;
                }
        return null;
    }

    /** Whether the straight way there goes through the player's body. */
    private boolean crosses(ServerPlayer owner, double toX, double toZ) {
        double half = c.getBbWidth() / 2, y = owner.getY() + .5;
        AABB taken = owner.getBoundingBox().inflate(half, 0, half);
        Vec3 from = new Vec3(c.getX(), y, c.getZ()), to = new Vec3(toX, y, toZ);
        // Already against him: only a step that leads away.
        if (taken.contains(from)) return (toX - from.x) * (from.x - owner.getX()) + (toZ - from.z) * (from.z - owner.getZ()) < 0;
        return taken.contains(to) || taken.clip(from, to).isPresent();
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

    /**
     * Where a straight walk to the point ends, or null: a wall, a drop of more than a block, a height unlike the player's, a fluid, a portal,
     * or something that burns at his body. Beside such a thing already, he may still step to a place no nearer to it (as CompanionMakeRoom).
     */
    private Vec3 walk(ServerLevel level, ServerPlayer owner, double toX, double toZ) {
        double fromX = c.getX(), fromZ = c.getZ(), length = Math.hypot(toX - fromX, toZ - fromZ);
        int samples = Math.max(1, (int) Math.ceil(length / SAMPLE));
        AABB box = c.getBoundingBox().deflate(1.0E-4);
        double y = c.getY();
        boolean leaving = burns(level, box), first = false;
        for (int i = 1; i <= samples; i++) {
            double part = (double) i / samples, x = fromX + (toX - fromX) * part, z = fromZ + (toZ - fromZ) * part;
            AABB at = box.move(x - fromX, y - c.getY(), z - fromZ);
            double lift = level.noCollision(c, at) ? 0 : level.noCollision(c, at.move(0, c.maxUpStep(), 0)) ? c.maxUpStep()
                    : level.noCollision(c, at.move(0, DROP, 0)) ? DROP : -1;
            if (lift < 0) return null;
            // The very next stretch is higher than a step: he has to jump now.
            if (i == 1) first = lift > c.maxUpStep();
            AABB lifted = at.move(0, lift, 0);
            double down = -(lift + DROP);
            // Floor well under him, not under the rim of his box alone: from there a hair of drift takes him over the edge.
            AABB sole = lifted.deflate(EDGE, 0, EDGE);
            double fall = Shapes.collide(Direction.Axis.Y, sole, level.getBlockCollisions(c, sole.expandTowards(0, down, 0)), down);
            if (fall <= down + 1.0E-6) return null;
            y = y + lift + fall;
            AABB there = box.move(x - fromX, y - c.getY(), z - fromZ);
            if (!level.hasChunkAt(BlockPos.containing(x, y, z)) || !clear(level, there)) return null;
            if (!burns(level, there)) leaving = false;
            else if (!leaving) return null;
        }
        if (leaving || Math.abs(y - owner.getY()) > LEVEL) return null;
        BlockPos here = BlockPos.containing(fromX, c.getY() + .01, fromZ), end = BlockPos.containing(toX, y + .01, toZ);
        boolean fine = CompanionFootwork.harmless(level, end)
                || !CompanionFootwork.harmless(level, here) && hazard(level, end, toX, toZ) >= hazard(level, here, fromX, fromZ) - .01;
        if (!fine) return null;
        rise = first;
        return new Vec3(toX, y, toZ);
    }

    private static boolean clear(ServerLevel level, AABB box) {
        for (BlockPos pos : BlockPos.betweenClosed(Mth.floor(box.minX), Mth.floor(box.minY - .5), Mth.floor(box.minZ),
                Mth.floor(box.maxX), Mth.floor(box.maxY), Mth.floor(box.maxZ))) {
            BlockState state = level.getBlockState(pos);
            if (!state.getFluidState().isEmpty() || state.is(Blocks.NETHER_PORTAL) || state.is(Blocks.END_PORTAL) || state.is(Blocks.END_GATEWAY)) return false;
        }
        return true;
    }

    /** Whether his body there would be in what burns or pricks, or on magma. */
    private static boolean burns(ServerLevel level, AABB box) {
        for (BlockPos pos : BlockPos.betweenClosed(Mth.floor(box.minX), Mth.floor(box.minY - .1), Mth.floor(box.minZ),
                Mth.floor(box.maxX), Mth.floor(box.maxY), Mth.floor(box.maxZ))) {
            BlockState state = level.getBlockState(pos);
            if (CompanionFootwork.hurts(state) || state.is(Blocks.MAGMA_BLOCK) || state.getFluidState().is(FluidTags.LAVA)) return true;
        }
        return false;
    }

    /** How far the middle of the nearest burning cell about the spot is, flat. */
    private static double hazard(ServerLevel level, BlockPos feet, double x, double z) {
        double least = 9;
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-1, -1, -1), feet.offset(1, 1, 1))) {
            BlockState state = level.getBlockState(pos);
            if (CompanionFootwork.hurts(state) || state.is(Blocks.MAGMA_BLOCK) || state.getFluidState().is(FluidTags.LAVA))
                least = Math.min(least, Math.hypot(pos.getX() + .5 - x, pos.getZ() + .5 - z));
        }
        return least;
    }
}
