package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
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
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** Finds a bed for the work order, then uses the game's sleeping pose and occupied bed until morning. */
@EventBusSubscriber(modid = AICompanionMod.MOD_ID)
final class CompanionSleep {
    static final String ACTION = "sleep";
    private static final String PLACED_BY = "AICompanionCampBed";
    private static final int BED_RADIUS = 10;
    private static final double REACH = 2.5;
    private static final int THREAT_RADIUS = 7;

    private final CompanionEntity companion;
    private final Deque<BlockPos> beds = new ArrayDeque<>();
    private boolean enabled = true;
    private boolean sleepWithPlayer = true;
    private boolean sawPlayerSleeping;
    private boolean wokeOutsideOrder;
    private boolean automaticApproach;
    private boolean triedSleepingWithPlayer;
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

    void configure(boolean enabled, boolean sleepWithPlayer) {
        this.enabled = enabled;
        this.sleepWithPlayer = sleepWithPlayer;
    }

    CompanionActionResult begin(ServerLevel level) {
        if (!enabled) return CompanionActionResult.failed("Сон Олега выключен в настройках поведения.");
        if (!BedBlock.canSetSpawn(level)) return CompanionActionResult.failed("В этом измерении на кровати спать нельзя.");
        if (!night(level)) return CompanionActionResult.failed("Ещё светло. Лягу, когда стемнеет.");
        if (!automaticApproach) beds.addAll(findBeds(level, companion.blockPosition()));
        return null;
    }

    private List<BlockPos> findBeds(ServerLevel level, BlockPos origin) {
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

    /** An errand of his own beside the player (the bed, the room for the night): not an order and not reported as one. */
    boolean preparingAutomatically() { return automaticApproach || companion.roomShelter.comingIn(); }

    void giveWayToOrder() {
        if (preparingAutomatically() || companion.isSleeping()) companion.finishFollowing();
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
                    && CompanionPlacement.seesBlock(companion, companion.getEyePosition(), bed)) lieDown(bed);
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
        else lieDown(placed);
    }

    private void lieDown(BlockPos head) {
        companion.getNavigation().stop();
        companion.startSleeping(head);
        ServerPlayer player = companion.getOwnerPlayer();
        sawPlayerSleeping = player != null && player.isSleeping();
        companion.work.finish(true, "Лёг спать. До утра.");
    }

    /** He follows the player, is near and has nothing of his own in hand: free to do as the player does for the night. */
    boolean freeBeside(ServerPlayer player) {
        return companion.isFollowing() && !companion.hasActiveWorkOrder()
                && !companion.hasPendingLoot() && !companion.isSelfRescuing()
                && companion.canCollectItems() && !companion.isPassenger() && companion.getTarget() == null
                && !companion.deathTrip.active() && !companion.newYear.active() && !companion.lift.running() && !CompanionAgenda.suppressesDeeds(companion) && companion.distanceToSqr(player) <= 8 * 8;
    }

    /** True while asleep, when the companion's ordinary idle activities must wait. */
    boolean tick(ServerLevel level) {
        companion.roomShelter.comeInForTheNight(level);
        ServerPlayer player = companion.getOwnerPlayer();
        boolean playerSleeping = player != null && player.level() == level && player.isSleeping();
        if (!playerSleeping) triedSleepingWithPlayer = false;
        if (automaticApproach && (!playerSleeping || !enabled || !sleepWithPlayer)) companion.finishFollowing();
        if (wokeOutsideOrder) companion.finishFollowing();
        if (companion.isSleeping()) {
            if (playerSleeping) {
                sawPlayerSleeping = true;
                triedSleepingWithPlayer = true;
            }
            boolean wokeEarly = sawPlayerSleeping && !playerSleeping;
            if (enabled && night(level) && !wokeEarly && player != null && player.level() == level
                    && (companion.getTarget() == null || !companion.getTarget().isAlive())
                    && (level.getGameTime() % 10 != 0 || nearbyThreat(level) == null)) return true;
            companion.finishFollowing();
        }
        // A game keeps its turn: the one try of the night is not spent on it.
        if (!playerSleeping || !enabled || !sleepWithPlayer || triedSleepingWithPlayer || companion.roomShelter.holdingByOrder()
                || companion.newYear.active() || companion.lift.running() || companion.newYear.walkingBack(player)) return false;
        triedSleepingWithPlayer = true;
        // Still on his way in from the night: that walk is no order, and left running it would cost him this one try.
        if (companion.roomShelter.comingIn()) companion.finishFollowing();
        if (freeBeside(player) && BedBlock.canSetSpawn(level) && night(level)) {
            if (nearbyThreat(level) != null) return false;
            // The free bed beside the player's: he may stand on the far side of the player, out of ten blocks of it.
            var choices = findBeds(level, player.blockPosition());
            if (choices.isEmpty() && carriedBed() == null && bedRecipe() == null) return false;
            beds.addAll(choices);
            automaticApproach = true;
            if (companion.startWork(ACTION, "", 1).status() != CompanionActionResult.Status.ACCEPTED) cancelApproach();
        }
        return false;
    }

    /**
     * The player wants the bed he lies in: he gets up, as a villager does, and the same click lays the player down. His own camp bed stays his.
     * The game has read the block before this event and would still call it occupied, so the click is answered here, by the bed as it is now.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void givesTheBedBack(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getLevel() instanceof ServerLevel level) || event.getUseBlock().isFalse()) return;
        BlockPos pos = event.getPos();
        BlockState state = level.getBlockState(pos);
        Player player = event.getEntity();
        // Sneaking with something in hand uses the thing, not the bed.
        if (!(state.getBlock() instanceof BedBlock) || player.isSpectator()
                || player.isSecondaryUseActive() && !(player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty())) return;
        BlockPos head = state.getValue(BedBlock.PART) == BedPart.HEAD ? pos : pos.relative(state.getValue(BedBlock.FACING));
        for (CompanionEntity sleeper : level.getEntitiesOfClass(CompanionEntity.class, new AABB(head), found -> found.getSleepingPos().filter(head::equals).isPresent())) {
            if (sleeper.sleep.ownBed(level, head)) return;
            sleeper.stopSleeping();
            event.setCanceled(true);
            event.setCancellationResult(level.getBlockState(pos).useWithoutItem(level, player, event.getHitVec()));
            return;
        }
    }

    void wake() {
        if (companion.isSleeping() && !companion.level().isClientSide) companion.stopSleeping();
        wokeOutsideOrder = false;
    }

    void afterWake(ServerLevel level, BlockPos head) {
        wokeOutsideOrder = true;
        sawPlayerSleeping = false;
        if (!ownBed(level, head)) return;
        var state = level.getBlockState(head);
        var drops = Block.getDrops(state, level, head, level.getBlockEntity(head), companion, ItemStack.EMPTY);
        if (level.destroyBlock(head, false, companion)) {
            companion.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            companion.dropHarvest(head, drops);
        }
    }

    /** The camp bed he put down. The head's block entity belongs to this placement: an identical bed put back by a player is not ours. */
    private boolean ownBed(ServerLevel level, BlockPos head) {
        var blockEntity = level.getBlockEntity(head);
        return blockEntity != null && blockEntity.getPersistentData().hasUUID(PLACED_BY)
                && blockEntity.getPersistentData().getUUID(PLACED_BY).equals(companion.getUUID());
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
                && CompanionPlacement.bare(level, pos) && level.isEmptyBlock(pos.above())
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

    /** The game's own rule for a player's bed: dark enough, which a thunderstorm is by day too. */
    private static boolean night(ServerLevel level) { return !level.isDay(); }

    void save(CompoundTag tag) {
        tag.putBoolean("SleepSawPlayer", sawPlayerSleeping);
        tag.putBoolean("SleepEnabled", enabled);
        tag.putBoolean("SleepWithPlayer", sleepWithPlayer);
    }

    void load(CompoundTag tag) {
        sawPlayerSleeping = tag.getBoolean("SleepSawPlayer");
        configure(!tag.contains("SleepEnabled") || tag.getBoolean("SleepEnabled"),
                !tag.contains("SleepWithPlayer") || tag.getBoolean("SleepWithPlayer"));
    }
}
