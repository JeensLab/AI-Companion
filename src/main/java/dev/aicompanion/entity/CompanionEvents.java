package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.UUID;

/** The mod's NeoForge event handlers and the small entries other parts ask of it. */
public final class CompanionEvents {
    private CompanionEvents() { }

    /**
     * The tables of what blocks and monsters give, built as the server starts, before its first tick: built at the first order
     * they held that tick 100-250 ms and 100 ms, a stall of the whole world at «make a bed».
     */
    public static void onServerStarted(net.neoforged.neoforge.event.server.ServerStartedEvent event) {
        ServerLevel level = event.getServer().overworld();
        // A modded monster that cannot be made without a spawn must not keep the world shut: then the first order builds them, as before.
        try {
            CompanionPickable.sources(level, net.minecraft.world.item.Items.AIR);
            CompanionMobDrops.sources(level, net.minecraft.world.item.Items.AIR);
        } catch (RuntimeException e) {
            AICompanionMod.LOGGER.warn("Tables of what blocks and monsters give were not built at start", e);
        }
    }
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) { CompanionLost.find(player); resolveCanonical(player, true); }
    }

    /** A respawned player is a new object that keeps none of these: without them the next order made a second, empty companion. */
    public static void onClone(PlayerEvent.Clone event) {
        CompoundTag old = event.getOriginal().getPersistentData(), data = event.getEntity().getPersistentData();
        // All of the mod's own: the registration, and what the player switched off.
        for (String key : old.getAllKeys()) if (key.startsWith("aicompanion:")) data.put(key, old.get(key).copy());
    }
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        CompanionPetBonds.joined(event);
        if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof net.minecraft.world.entity.animal.horse.AbstractHorse horse)
            CompanionHorseBonds.observe(level, horse);
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof net.minecraft.world.entity.monster.Creeper creeper)
            CompanionHostiles.join(creeper);
        if (!(event.getEntity() instanceof CompanionEntity companion) || companion.getOwnerId() == null) return;
        MinecraftServer server = event.getLevel().getServer();
        if (server == null) return;
        ServerPlayer owner = server.getPlayerList().getPlayer(companion.getOwnerId());
        if (owner == null) return;
        var data = owner.getPersistentData();
        if (CompanionLost.found(owner, companion) || !data.hasUUID(CompanionCanonical.CANONICAL_COMPANION)) {
            data.putUUID(CompanionCanonical.CANONICAL_COMPANION, companion.getUUID());
        } else if (!data.getUUID(CompanionCanonical.CANONICAL_COMPANION).equals(companion.getUUID())) {
            UUID canonicalId = data.getUUID(CompanionCanonical.CANONICAL_COMPANION);
            for (ServerLevel level : server.getAllLevels()) {
                if (level.getEntity(canonicalId) instanceof CompanionEntity canonical && canonical.isAlive() && companion.getOwnerId().equals(canonical.getOwnerId())) { // else CompanionOtherAccount
                    canonical.mergeStoredItemsFrom(companion);
                    // Not added at all, instead of removing it in the middle of being added (review 22.10, М4).
                    event.setCanceled(true);
                    return;
                }
            }
        }
    }
    public static void onPetDeath(net.neoforged.neoforge.event.entity.living.LivingDeathEvent event) {
        if (event.isCanceled()) return;
        CompanionPetBonds.died(event);
        if (event.getEntity() instanceof net.minecraft.world.entity.animal.horse.AbstractHorse horse && horse.level() instanceof ServerLevel level)
            CompanionHorseBonds.died(level, horse);
    }
    public static void onEntityLeave(net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof net.minecraft.world.entity.animal.horse.AbstractHorse horse)
            CompanionHorseBonds.observe(level, horse);
    }

    static CompanionEntity loadedCompanion(ServerLevel level, UUID owner, UUID previous) {
        return CompanionCanonical.loadedCompanion(level, owner, previous);
    }

    public static boolean answerSampleCraft(ServerPlayer player, UUID companionId, long workId, boolean craft) {
        var companion = loadedCompanion(player.serverLevel(), player.getUUID(), companionId);
        return companion != null && companion.getUUID().equals(companionId) && companion.work.sample != null
                && companion.work.sample.answerCraft(workId, craft);
    }

    public static void answerPetQuestion(ServerPlayer player, UUID companionId, CompanionPet kind, long workId, String answer) {
        var companion = loadedCompanion(player.serverLevel(), player.getUUID(), companionId);
        if (companion == null || !companion.getUUID().equals(companionId)) return;
        var pet = companion.work.activePet;
        if (pet == null || pet.kind != kind) return;
        if (workId == 0 && "cancel".equals(answer)) {
            companion.stopGatheringForPlayer();
            companion.petSay(pet.cancelLine());
        } else pet.answer(workId, answer);
    }

    public static void switchPetQuestion(ServerPlayer player, CompanionPet requested) {
        var companion = getOwnedCompanion(player);
        if (companion == null || companion.level() != player.level()) return;
        var pet = companion.work.activePet;
        if (pet != null && pet.kind != requested) pet.dismissQuestion();
    }

    public static void registerCommands(RegisterCommandsEvent event) {
        CompanionCommands.register(event);
    }

    public static CompanionActionResult executeAction(ServerPlayer player, String action, String item, int count) {
        return CompanionActionDispatcher.executeAction(player, action, item, count);
    }

    public static CompanionActionResult executeAction(ServerPlayer player, String action, String item, int count, String slot) {
        return CompanionActionDispatcher.executeAction(player, action, item, count, slot);
    }

    public static CompanionActionResult executeAction(ServerPlayer player, String action, String item, int count, String slot, String trace) {
        return CompanionActionDispatcher.executeAction(player, action, item, count, slot, trace);
    }

    public static CompanionActionResult executeAction(ServerPlayer player, String action, String item, int count, String slot, String trace, String location) {
        return CompanionActionDispatcher.executeAction(player, action, item, count, slot, trace, location);
    }

    /** A long goal's own step is being given (CompanionWaterFill tells its journal a goal's water from an order's). */
    static boolean goalDispatching() { return CompanionActionDispatcher.goalDispatching(); }

    static CompanionActionResult executeGoal(ServerPlayer player, String action, String item, int count) {
        return CompanionActionDispatcher.executeGoal(player, action, item, count);
    }

    /** A step of a goal of his (not an order of the player), with the slot, trace and place of the plan step it runs. */
    public static CompanionActionResult executeGoal(ServerPlayer player, String action, String item, int count, String slot, String trace, String location) {
        return CompanionActionDispatcher.executeGoal(player, action, item, count, slot, trace, location);
    }

    /** A deed of his own (CompanionAutonomy), given the same way as the player's order, with its own trace and workId. */
    public static CompanionActionResult executeAutonomous(ServerPlayer player, String action, String item, int count) {
        return CompanionActionDispatcher.executeAutonomous(player, action, item, count);
    }

    /** Whether the order being handed in now is a deed of his own (a batch, not the player's total). */
    static boolean autonomousDispatch() { return CompanionActionDispatcher.autonomousDispatch(); }
    /** A plan step counts its ore by what it brings, not by the stock already in the bag (CompanionServerPlanPort). */
    public static void planOreGain(boolean on) { CompanionActionDispatcher.planOreGain(on); }
    static boolean planOreGaining() { return CompanionActionDispatcher.planOreGaining(); }
    /** The counts already asked for by the earlier steps of one split ore order; -1 when this step is no continuation. */
    public static void planOreSplit(int before) { CompanionActionDispatcher.planOreSplit(before); }
    static int planOreSplitBefore() { return CompanionActionDispatcher.planOreSplitBefore(); }
    /** What dies by Oleg's hand drops for him to pick up (the hunt's meat, leather, wool, feathers). */
    public static void onLivingDrops(net.neoforged.neoforge.event.entity.living.LivingDropsEvent event) {
        if (event.getEntity().level().isClientSide) return;
        // What falls out of a dead player stays his, even when his own arrow killed him: it is not Oleg's harvest.
        if (event.getEntity() instanceof ServerPlayer) {
            for (net.minecraft.world.entity.item.ItemEntity drop : event.getDrops()) drop.getPersistentData().putBoolean(CompanionPlayersThings.MARK, true);
            CompanionDeathLoot.dropped((ServerPlayer) event.getEntity(), event.getDrops());
            return;
        }
        if (event.getSource().getEntity() instanceof CompanionEntity companion) companion.claimDrops(event.getDrops());
    }

    /** A farmer does not trample his own field: a step down or a jump onto farmland never turns it to dirt under him. */
    public static void onFarmlandTrample(net.neoforged.neoforge.event.level.BlockEvent.FarmlandTrampleEvent event) {
        if (event.getEntity() instanceof CompanionEntity) event.setCanceled(true);
    }

    public static void onBlockBroken(net.neoforged.neoforge.event.level.BlockEvent.BreakEvent event) {
        if (event.isCanceled() || !(event.getPlayer() instanceof ServerPlayer player)
                || player instanceof net.neoforged.neoforge.common.util.FakePlayer || !(event.getLevel() instanceof ServerLevel level)) return;
        var owner = loadedCompanion(level, player.getUUID(), null);
        var house = owner == null ? null : owner.work.activeHouse();
        if (house != null) house.beforePlayerBreak(level, event.getPos());
    }

    /** What the player builds tells where he lives (Oleg's own blocks are set directly and never come here). */
    public static void onBlockPlaced(net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !(player instanceof net.neoforged.neoforge.common.util.FakePlayer) && event.getLevel() instanceof ServerLevel level) {
            CompanionPlayerBuilds.get(level.getServer()).record(player.getUUID(), level, event.getPos(), event.getPlacedBlock());
            CompanionEntity owner = loadedCompanion(level, player.getUUID(), null);
            if (owner != null) owner.temporaryPillar.playerPlaced(event.getPos());
        }
    }

    public static void setLandscapeUnderstanding(CompanionEntity companion, boolean enabled) {
        companion.places.setLandscapeUnderstanding(enabled);
    }

    /** The player's switch «Понимание помещений»: «заходи» leads him in through the door, and he waits inside. */
    public static void setRoomEntry(CompanionEntity companion, boolean enabled) {
        companion.roomShelter.enabled = enabled;
    }

    public static void setSleep(CompanionEntity companion, boolean enabled, boolean sleepWithPlayer) {
        companion.sleep.configure(enabled, sleepWithPlayer);
    }

    /** The player's switch: the trail keeps its own pace (a point a second) and length (1024 points). */
    public static void setCaveExit(CompanionEntity companion, boolean enabled) {
        setCaveExitPreferences(companion, enabled, net.minecraft.SharedConstants.TICKS_PER_SECOND, CompanionCaveTrail.DEFAULT_POINTS);
    }

    /** With the pace and the length of the trail too: for GameTests, which walk a cave faster and trim a short trail. */
    public static void setCaveExitPreferences(CompanionEntity companion, boolean enabled, int sampleTicks, int maxPoints) {
        companion.places.caveTrail.preferences(enabled, sampleTicks, maxPoints);
        if (!enabled && companion.work.job == CompanionWork.Job.CAVE_EXIT)
            companion.work.finish(CompanionActionResult.cancelled("Поиск выхода выключен. Я остановился."));
    }

    public static CompanionEntity getOwnedCompanion(ServerPlayer player) {
        return resolveCanonical(player, false);
    }

    public static boolean guideBusy(CompanionEntity companion) {
        return companion.hasActiveWorkOrder() || companion.fighting() || companion.isSelfRescuing() || companion.hasPendingLoot();
    }

    /** After death the companion comes back to the player this long later, like a player respawning. */
    public static final int RETURN_TICKS = 20 * 20;

    static void companionDied(CompanionEntity companion, CompoundTag memory, String where, boolean dropped) {
        CompanionCanonical.companionDied(companion, memory, where, dropped);
    }

    /** Brings a fallen companion back to an online owner once the wait is over. */
    public static void tick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) {
        CompanionCanonical.tick(event);
    }

    /** The player's persistent UUID prevents replacements when the companion's chunk is unloaded. */
    static CompanionEntity resolveCanonical(ServerPlayer player, boolean spawnIfUnregistered) {
        return CompanionCanonical.resolveCanonical(player, spawnIfUnregistered);
    }
}
