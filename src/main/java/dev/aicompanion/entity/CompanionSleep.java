package dev.aicompanion.entity;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.EnumSet;
import java.util.List;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.AABB;

/** Finds a bed for the work order, then uses the game's sleeping pose and occupied bed until morning. */
final class CompanionSleep {
    static final String ACTION = "sleep";
    private static final String PLACED_BY = "AICompanionCampBed";
    private static final int BED_RADIUS = 10;
    private static final double REACH = 2.5;
    private static final int THREAT_RADIUS = 7;
    private static final long TICKS_PER_MINUTE = 1200;

    private final CompanionEntity companion;
    private final Deque<BlockPos> beds = new ArrayDeque<>();
    private boolean enabled = true;
    private int retryMinutes = 1;
    private boolean sawPlayerSleeping;
    private boolean wokeOutsideOrder;
    private boolean automaticApproach;
    private long lastNight = Long.MIN_VALUE;
    private long nextAttempt;
    private long nextThreatCheck;
    private BlockPos bed;

    CompanionSleep(CompanionEntity companion) {
        this.companion = companion;
    }

    static final class HoldPose extends Goal {
        private final CompanionEntity companion;
        HoldPose(CompanionEntity companion) {
            this.companion = companion;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
        }
        @Override public boolean canUse() { return companion.isSleeping(); }
        @Override public void start() { companion.getNavigation().stop(); }
    }

    void configure(boolean enabled, int retryMinutes) {
        int minutes = Mth.clamp(retryMinutes, 0, 10);
        if (this.retryMinutes != minutes || this.enabled != enabled) nextAttempt = 0;
        this.enabled = enabled;
        this.retryMinutes = minutes;
    }

    CompanionActionResult begin(ServerLevel level) {
        if (!enabled) return CompanionActionResult.failed("Сон Олега выключен в настройках поведения.");
        if (!BedBlock.canSetSpawn(level)) return CompanionActionResult.failed("В этом измерении на кровати спать нельзя.");
        if (!night(level)) return CompanionActionResult.failed("Ещё светло. Лягу, когда стемнеет.");
        if (!automaticApproach) beds.addAll(findBeds(level));
        return null;
    }

    private List<BlockPos> findBeds(ServerLevel level) {
        BlockPos origin = companion.blockPosition();
        var choices = new ArrayList<BlockPos>();
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-BED_RADIUS, -4, -BED_RADIUS), origin.offset(BED_RADIUS, 4, BED_RADIUS))) {
            if (pos.distSqr(origin) <= BED_RADIUS * BED_RADIUS && freeBed(level, pos)) choices.add(pos.immutable());
        }
        choices.sort(Comparator.comparingDouble(origin::distSqr));
        return choices;
    }

    void cancelApproach() {
        bed = null;
        beds.clear();
        automaticApproach = false;
    }

    boolean preparingAutomatically() { return automaticApproach; }

    void giveWayToOrder() {
        if (automaticApproach || companion.isSleeping()) companion.finishFollowing();
        deferAutomatic();
    }

    void deferAutomatic() {
        nextAttempt = Math.max(nextAttempt, companion.level().getGameTime() + retryMinutes * TICKS_PER_MINUTE);
    }

    void approach(ServerLevel level) {
        CompanionWork work = companion.work;
        if (!enabled || !night(level)) {
            work.finish(false, enabled ? "Уже светает. Вставать пора." : "Сон Олега выключен в настройках поведения.");
            return;
        }
        // The navigator has no starting cell before the first landing, including the tick a companion is spawned.
        if (!companion.onGround()) return;
        if (companion.getTarget() != null && companion.getTarget().isAlive()) return;
        if (level.getGameTime() >= nextThreatCheck) {
            nextThreatCheck = level.getGameTime() + 10;
            Mob nearby = nearbyThreat(level);
            if (nearby != null) {
                companion.setTarget(nearby);
                return;
            }
        }
        if (bed == null) {
            bed = beds.pollFirst();
            work.resetApproach();
        }
        if (bed != null) {
            if (!freeBed(level, bed)) bed = null;
            else if (companion.distanceToSqr(bed.getCenter()) <= REACH * REACH
                    && CompanionPlacement.seesBlock(companion, companion.getEyePosition(), bed)) lieDown(level, bed);
            else if (!work.approach(level, bed, REACH)) bed = null;
            return;
        }
        BedBlock carried = carriedBed();
        if (carried == null) {
            String recipe = bedRecipe();
            if (recipe == null) {
                work.finish(false, "Не нашёл свободной кровати. Для своей нужны три блока шерсти одного цвета и доски.");
                return;
            }
            if (work.crafting.approachCraftingTable(false) || !work.items.moveHandMaterialsToBag()) return;
            CompanionActionResult result = companion.craftFromBag(recipe, 1);
            if (!result.success()) work.finish(result);
            return;
        }
        BlockPos placed = deploy(level, carried);
        if (placed == null) work.finish(false, "Не нашёл рядом свободного места для кровати.");
        else lieDown(level, placed);
    }

    private void lieDown(ServerLevel level, BlockPos head) {
        companion.getNavigation().stop();
        companion.startSleeping(head);
        lastNight = Math.floorDiv(level.getDayTime(), 24000);
        ServerPlayer player = companion.getOwnerPlayer();
        sawPlayerSleeping = player != null && player.isSleeping();
        companion.work.finish(true, "Лёг спать. До утра.");
    }

    /** True while asleep, when the companion's ordinary idle activities must wait. */
    boolean tick(ServerLevel level) {
        ServerPlayer player = companion.getOwnerPlayer();
        if (wokeOutsideOrder) companion.finishFollowing();
        if (companion.isSleeping()) {
            if (player != null && player.isSleeping()) sawPlayerSleeping = true;
            boolean wokeEarly = sawPlayerSleeping && player != null && !player.isSleeping();
            if (enabled && night(level) && !wokeEarly && player != null && player.level() == level
                    && (companion.getTarget() == null || !companion.getTarget().isAlive())
                    && (level.getGameTime() % 10 != 0 || nearbyThreat(level) == null)) return true;
            companion.finishFollowing();
        }
        long now = level.getGameTime();
        if (companion.hasActiveWorkOrder()) {
            deferAutomatic();
            return false;
        }
        if (enabled && retryMinutes > 0 && player != null && companion.isFollowing()
                && !companion.hasPendingLoot() && !companion.isSelfRescuing()
                && companion.canCollectItems() && !companion.isPassenger() && companion.getTarget() == null
                && !companion.deathTrip.active() && !CompanionAgenda.suppressesDeeds(companion) && companion.distanceToSqr(player) <= 8 * 8
                && now >= nextAttempt && BedBlock.canSetSpawn(level) && night(level)
                && lastNight != Math.floorDiv(level.getDayTime(), 24000)) {
            nextAttempt = now + retryMinutes * TICKS_PER_MINUTE;
            if (nearbyThreat(level) != null) return false;
            var choices = findBeds(level);
            if (choices.isEmpty() && carriedBed() == null && bedRecipe() == null) return false;
            beds.addAll(choices);
            automaticApproach = true;
            if (companion.startWork(ACTION, "", 1).status() != CompanionActionResult.Status.ACCEPTED) cancelApproach();
        }
        return false;
    }

    void wake() {
        if (companion.isSleeping() && !companion.level().isClientSide) companion.stopSleeping();
        wokeOutsideOrder = false;
    }

    void afterWake(ServerLevel level, BlockPos head) {
        wokeOutsideOrder = true;
        sawPlayerSleeping = false;
        // The head's block entity belongs to this placement. An identical bed put back by a player is not ours.
        var blockEntity = level.getBlockEntity(head);
        if (blockEntity == null
                || !blockEntity.getPersistentData().hasUUID(PLACED_BY)
                || !blockEntity.getPersistentData().getUUID(PLACED_BY).equals(companion.getUUID())) return;
        var state = level.getBlockState(head);
        var drops = Block.getDrops(state, level, head, blockEntity, companion, ItemStack.EMPTY);
        if (level.destroyBlock(head, false, companion)) {
            companion.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            companion.dropHarvest(head, drops);
        }
    }

    private BedBlock carriedBed() {
        for (ItemStack stack : companion.work.items.carriedItems()) {
            if (!stack.isEmpty() && Block.byItem(stack.getItem()) instanceof BedBlock block) return block;
        }
        return null;
    }

    private String bedRecipe() {
        for (DyeColor color : DyeColor.values()) {
            String name = color.getName();
            var wool = BuiltInRegistries.ITEM.get(ResourceLocation.withDefaultNamespace(name + "_wool"));
            if (companion.work.items.countCarried(wool) >= 3) return "minecraft:" + name + "_bed";
        }
        return null;
    }

    private BlockPos deploy(ServerLevel level, BedBlock block) {
        BlockPos origin = companion.blockPosition();
        for (Direction toward : Direction.Plane.HORIZONTAL) {
            BlockPos foot = origin.relative(toward);
            BlockPos head = foot.relative(toward);
            if (!spaceForBed(level, foot) || !spaceForBed(level, head)) continue;
            BlockState state = block.defaultBlockState().setValue(BedBlock.FACING, toward);
            if (!level.setBlock(foot, state, Block.UPDATE_CLIENTS)) continue;
            block.setPlacedBy(level, foot, state, companion, new ItemStack(block));
            var blockEntity = level.getBlockEntity(head);
            if (blockEntity == null || !freeBed(level, head)) {
                level.removeBlock(foot, false);
                continue;
            }
            blockEntity.getPersistentData().putUUID(PLACED_BY, companion.getUUID());
            blockEntity.setChanged();
            ItemStack used = companion.work.items.takeCarried(block.asItem(), 1);
            companion.animateAction(1, foot, used);
            level.playSound(null, foot, state.getSoundType().getPlaceSound(), SoundSource.BLOCKS, .7F, 1F);
            return head;
        }
        return null;
    }

    private static boolean spaceForBed(ServerLevel level, BlockPos pos) {
        return level.hasChunkAt(pos) && level.getWorldBorder().isWithinBounds(pos)
                && level.isEmptyBlock(pos) && level.isEmptyBlock(pos.above())
                && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)
                && level.isUnobstructed(null, net.minecraft.world.phys.shapes.Shapes.create(new AABB(pos)));
    }

    private static boolean freeBed(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return false;
        BlockState head = level.getBlockState(pos);
        if (!(head.getBlock() instanceof BedBlock) || head.getValue(BedBlock.PART) != BedPart.HEAD
                || head.getValue(BedBlock.OCCUPIED) || !level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()) return false;
        Direction facing = head.getValue(BedBlock.FACING);
        BlockPos footPos = pos.relative(facing.getOpposite());
        if (!level.hasChunkAt(footPos)) return false;
        BlockState foot = level.getBlockState(footPos);
        return foot.is(head.getBlock()) && foot.getValue(BedBlock.PART) == BedPart.FOOT
                && foot.getValue(BedBlock.FACING) == facing && !foot.getValue(BedBlock.OCCUPIED);
    }

    private Mob nearbyThreat(ServerLevel level) {
        return level.getEntitiesOfClass(Mob.class, companion.getBoundingBox().inflate(THREAT_RADIUS),
                        mob -> mob.isAlive() && companion.distanceToSqr(mob) <= THREAT_RADIUS * THREAT_RADIUS
                                && CompanionCombat.hostile(mob) && companion.combat.fairTarget(mob, mob.getTarget() == companion)
                                && companion.hasLineOfSight(mob))
                .stream().min(Comparator.comparingDouble(companion::distanceToSqr)).orElse(null);
    }

    private static boolean night(ServerLevel level) {
        long time = Math.floorMod(level.getDayTime(), 24000);
        return time >= 12542 && time < 23460;
    }

    void save(CompoundTag tag) {
        if (lastNight != Long.MIN_VALUE) tag.putLong("LastSleepNight", lastNight);
        tag.putBoolean("SleepSawPlayer", sawPlayerSleeping);
        tag.putBoolean("SleepEnabled", enabled);
        tag.putInt("SleepRetryMinutes", retryMinutes);
    }

    void load(CompoundTag tag) {
        lastNight = tag.contains("LastSleepNight") ? tag.getLong("LastSleepNight") : Long.MIN_VALUE;
        sawPlayerSleeping = tag.getBoolean("SleepSawPlayer");
        configure(!tag.contains("SleepEnabled") || tag.getBoolean("SleepEnabled"),
                tag.contains("SleepRetryMinutes") ? tag.getInt("SleepRetryMinutes") : 1);
    }
}
