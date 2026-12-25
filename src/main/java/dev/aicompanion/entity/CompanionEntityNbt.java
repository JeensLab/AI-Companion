package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;

import java.util.Optional;

final class CompanionEntityNbt {
    final CompanionEntity c;

    CompanionEntityNbt(CompanionEntity c) { this.c = c; }

    void save(CompoundTag tag) {
        if (c.ownerId != null) tag.putUUID("Owner", c.ownerId);
        tag.putBoolean("Following", c.following);
        tag.putBoolean("Protecting", c.protecting);
        tag.putBoolean("ChunkLoading", c.chunkLoading); tag.putBoolean("AutonomousSpeech", c.autonomousSpeech);
        tag.putString("PreferredWeapon", c.preferredWeapon);
        tag.putBoolean("OwnShieldOff", c.ownShieldOff);
        tag.putString("CompanionName", c.getName().getString());
        tag.putInt("SearchRadius", c.searchRadius);
        tag.putBoolean("Roaming", c.roaming);
        if (c.roamOrigin != null) tag.putLong("RoamOrigin", c.roamOrigin.asLong());
        tag.putBoolean("GatheringLogs", c.gatheringLogs);
        tag.putBoolean("GatheringDirt", c.gatheringDirt);
        tag.putString("GatheringGround", c.gathering.ground.name());
        tag.putBoolean("SupportSoilTask", c.supportSoilTask);
        tag.putInt("LogsRemaining", c.logsRemaining);
        tag.putInt("RequestedLogs", c.requestedLogs);
        tag.putString("LastTaskResult", c.getLastTaskResult());
        tag.putInt("Satiety", c.satiety);
        ContainerHelper.saveAllItems(tag, c.companionInventory, c.level().registryAccess());
        c.playersThings.save(tag);
        c.temporaryPillar.save(tag);
        c.creeperGuard.saveWall(tag);
        c.recovery.save(tag);
        c.loot.patience.save(tag);
        c.work.save(tag);
        c.work.mine.save(tag);
        c.parked.save(tag);
        c.batches().save(tag);
        c.places.save(tag);
        c.traders().save(tag);
        c.landmarks().save(tag);
        if (c.level() instanceof net.minecraft.server.level.ServerLevel level) c.places.caveTrail.save(tag, level);
        c.deeds.save(tag);
        c.autonomy.save(tag);
        c.sleep.save(tag);
        tag.putBoolean("DeathRecovery", c.deathRecovery());
        tag.putBoolean("BoatRide", c.boatRide());
        tag.putBoolean("BoatCrossing", c.boatCrossing());
        tag.putBoolean("BoatCrossingWork", c.work.rowing != null);
        tag.putBoolean("GuardByPlayer", c.guardByPlayer());
        tag.putBoolean("OtherContainers", c.otherContainers());
        tag.putBoolean("BoatClutch", c.boatClutch());
        tag.putBoolean("PlaysByTheFire", c.playsByTheFire());
        c.attention.save(tag);
        tag.putBoolean("Replant", c.replantSaplings());
        tag.putBoolean("RightTool", c.rightToolForBlock());
        tag.putBoolean("BuildWay", c.buildWay());
        tag.putInt("DeathRecoveryAttempts", c.deathRecoveryAttempts());
        tag.putInt("DeathRecoveryDeaths", c.deathRecoveryDeaths());
        c.goals.save(tag);
        c.social.save(tag); c.social.world.save(tag);
        c.errand.save(tag);
    }

    void load(CompoundTag tag) {
        c.chunkLoading = !tag.contains("ChunkLoading") || tag.getBoolean("ChunkLoading");
        c.autonomousSpeech = !tag.contains("AutonomousSpeech") || tag.getBoolean("AutonomousSpeech");
        c.preferredWeapon = tag.getString("PreferredWeapon");
        c.ownShieldOff = tag.getBoolean("OwnShieldOff");
        if (tag.contains("CompanionName")) c.setCompanionName(tag.getString("CompanionName"));
        c.setSearchRadius(tag.contains("SearchRadius") ? tag.getInt("SearchRadius") : 64);
        // The game loads an attribute's base from the save: a world saved before the pace became a player's (0.30) kept him slower.
        var speed = c.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) speed.setBaseValue(DefaultAttributes.getSupplier(dev.aicompanion.AICompanionMod.COMPANION.get()).getBaseValue(Attributes.MOVEMENT_SPEED));
        c.roaming = tag.getBoolean("Roaming");
        c.roamOrigin = tag.contains("RoamOrigin") ? BlockPos.of(tag.getLong("RoamOrigin")) : c.blockPosition();
        c.getEntityData().set(CompanionEntity.DATA_ROAMING, c.roaming);
        if (tag.hasUUID("Owner")) c.ownerId = tag.getUUID("Owner");
        c.getEntityData().set(CompanionEntity.DATA_OWNER, Optional.ofNullable(c.ownerId));
        c.following = !tag.contains("Following") || tag.getBoolean("Following");
        c.getEntityData().set(CompanionEntity.DATA_FOLLOWING, c.following);
        c.protecting = tag.getBoolean("Protecting");
        c.getEntityData().set(CompanionEntity.DATA_PROTECTING, c.protecting);
        c.gatheringLogs = tag.getBoolean("GatheringLogs");
        c.gatheringDirt = tag.getBoolean("GatheringDirt");
        c.gathering.ground = java.util.Arrays.stream(CompanionGround.values()).filter(ground -> ground.name().equals(tag.getString("GatheringGround")))
                .findFirst().orElse(CompanionGround.SOIL);
        c.getEntityData().set(CompanionEntity.DATA_GATHERING_LOGS, c.gatheringLogs || c.gatheringDirt);
        c.logsRemaining = Math.max(0, Math.min(64, tag.getInt("LogsRemaining")));
        c.getEntityData().set(CompanionEntity.DATA_LOGS_REMAINING, c.logsRemaining);
        c.requestedLogs = Math.max(0, Math.min(64, tag.getInt("RequestedLogs")));
        c.satiety = Math.max(0, Math.min(40, tag.getInt("Satiety"))); // absent in older saves: 0
        ContainerHelper.loadAllItems(tag, c.companionInventory, c.level().registryAccess());
        c.playersThings.load(tag);
        c.recovery.load(tag);
        c.loot.patience.load(tag);
        c.deeds.load(tag); c.places.load(tag); c.traders().load(tag); c.refreshTraders(); c.autonomy.load(tag); c.setDeathRecovery(!tag.contains("DeathRecovery") || tag.getBoolean("DeathRecovery"));
        c.setBoatRide(!tag.contains("BoatRide") || tag.getBoolean("BoatRide"));
        c.setBoatCrossing(!tag.contains("BoatCrossing") || tag.getBoolean("BoatCrossing"));
        c.landmarks().load(tag);
        if (c.level() instanceof net.minecraft.server.level.ServerLevel level) c.places.caveTrail.load(tag, level);
        c.setGuardByPlayer(!tag.contains("GuardByPlayer") || tag.getBoolean("GuardByPlayer"));
        c.setOtherContainers(!tag.contains("OtherContainers") || tag.getBoolean("OtherContainers"));
        c.setBoatClutch(!tag.contains("BoatClutch") || tag.getBoolean("BoatClutch"));
        c.setPlaysByTheFire(!tag.contains("PlaysByTheFire") || tag.getBoolean("PlaysByTheFire"));
        c.attention.load(tag);
        c.setReplantSaplings(!tag.contains("Replant") || tag.getBoolean("Replant"));
        c.setRightToolForBlock(!tag.contains("RightTool") || tag.getBoolean("RightTool"));
        c.setBuildWay(!tag.contains("BuildWay") || tag.getBoolean("BuildWay"));
        c.setDeathRecoveryLimits(tag.contains("DeathRecoveryAttempts") ? tag.getInt("DeathRecoveryAttempts") : 5,
                tag.contains("DeathRecoveryDeaths") ? tag.getInt("DeathRecoveryDeaths") : 10); c.refreshPlaces();
        c.social.load(tag); c.social.world.load(tag);
        c.getEntityData().set(CompanionEntity.DATA_LAST_TASK_RESULT, tag.getString("LastTaskResult"));
        c.refreshInventorySummary();
        if (c.protecting || c.roaming) c.following = false;
        if (c.gatheringLogs || c.gatheringDirt) {
            c.following = false;
            c.protecting = false;
        }
        c.getEntityData().set(CompanionEntity.DATA_FOLLOWING, c.following);
        c.getEntityData().set(CompanionEntity.DATA_PROTECTING, c.protecting);
        c.getEntityData().set(CompanionEntity.DATA_GATHERING_LOGS, c.gatheringLogs || c.gatheringDirt);
        c.temporaryPillar.load(tag);
        c.creeperGuard.loadWall(tag);
        c.work.load(tag);
        c.parked.load(tag);
        c.batches().load(tag);
        c.setCanPickUpLoot(false);
        // The work that walked into a portal is not lost: the new entity finishes it (CompanionErrand); a world loaded is another thing.
        boolean crossed = c.errand.load(tag);
        boolean continuingBuild = !crossed && c.work.buildPlans.restoreOrder(tag);
        if (!continuingBuild && (c.temporaryPillar.isRecovering() || tag.getBoolean("WorkActive") && !crossed || tag.getBoolean("SupportSoilTask"))) {
            boolean rowing = tag.getBoolean("BoatCrossingWork");
            c.setFollowing(!rowing);
            c.lastTaskSucceeded = false;
            c.getEntityData().set(CompanionEntity.DATA_LAST_TASK_RESULT, c.temporaryPillar.isRecovering()
                    ? "Добыча была прервана выходом из мира. Сначала спущусь и уберу свою опору."
                    : rowing ? "Переправа прервалась выходом из мира. Остановился."
                    : "Работа прервалась выходом из мира." + (tag.contains(CompanionFurnaceBatchNbt.CUT_NOTE) ? tag.getString(CompanionFurnaceBatchNbt.CUT_NOTE) : " Вещи остались у меня."));
            // Pickup/navigation statuses soon replace the visible line. Keep the interruption in saved factual memory too.
            c.noteDeed(c.getEntityData().get(CompanionEntity.DATA_LAST_TASK_RESULT), false);
            // The plan that polls the work's id is told the same: a world loaded in the middle of the errand's crossing, not another command.
            if (tag.getBoolean("WorkActive") && c.errand.lostInTransit()) {
                c.work.results.record(tag.getLong("WorkSequence"), CompanionActionResult.failed(c.getEntityData().get(CompanionEntity.DATA_LAST_TASK_RESULT)));
            }
        }
        // His own harvest still lying round him (it carries his UUID) is picked up after the world is entered again, like a player
        // who comes back to the tree he was cutting (marathon 23.10: a log stayed on the ground after the reload).
        if (c.following || tag.getBoolean("WorkActive") || c.gatheringLogs) c.loot.resumeCollection();
        c.goals.load(tag);
        // Interrupted gathering belongs to the outcome now: old remaining counts are not a new order.
        if (c.goals.outstanding() && !continuingBuild) {
            boolean savedFollowing = tag.getBoolean("Following"), savedProtecting = tag.getBoolean("Protecting");
            c.setFollowing(savedFollowing);
            if (savedProtecting) c.setProtecting(true);
            c.goals.restorePlayerBehavior();
        }
        if (!c.level().isClientSide) c.social.updateExpression();
        // Last: setFollowing above cancels the work, and a cancel lets the held blocks fall, which must wait for the first tick.
        c.work.mine.load(tag);
        c.sleep.load(tag);
    }

    /** What the companion who comes back remembers: name, settings, journal of deeds, places, the house, the pen, the foundations and the chest. */
    CompoundTag memory() {
        CompoundTag full = new CompoundTag(), memory = new CompoundTag();
        c.addAdditionalSaveData(full);
        for (String key : new String[]{"CompanionName", "SearchRadius", "ChunkLoading", "AutonomousSpeech", CompanionWorldTalk.KEY, CompanionAttention.KEY, "KnownPlaces", "HomePlace", CompanionTraders.KEY, dev.aicompanion.terrain.LandmarkMemory.KEY, "Deeds",
                "SmallHouse", CompanionHouse.TEMPLATE_KEY, CompanionBuildPlans.KEY, "Foundations", "AnimalPen", "OwnShieldOff", "StorageChest", "StorageDimension", "Autonomy", CompanionGoals.KEY, "WorkSequence", CompanionFurnaceBatchNbt.KEY, CompanionMineSite.KEY, CompanionInstantLines.KEY, CompanionFoeSight.KEY}) if (full.contains(key)) memory.put(key, full.get(key).copy());
        for (String key : new String[]{CompanionBuildingSight.KEY, CompanionBuildingSight.SETTING}) if (full.contains(key)) memory.put(key, full.get(key).copy());
        return memory;
    }

    void inheritMemory(CompoundTag memory) {
        if (memory.contains("CompanionName")) c.setCompanionName(memory.getString("CompanionName"));
        if (memory.contains("SearchRadius")) c.setSearchRadius(memory.getInt("SearchRadius"));
        c.chunkLoading = !memory.contains("ChunkLoading") || memory.getBoolean("ChunkLoading");
        c.autonomousSpeech = !memory.contains("AutonomousSpeech") || memory.getBoolean("AutonomousSpeech");
        c.ownShieldOff = memory.getBoolean("OwnShieldOff");
        c.attention.load(memory);
        c.deeds.load(memory); c.places.load(memory); c.traders().load(memory); c.refreshTraders(); c.work.load(memory); c.batches().load(memory); c.autonomy.load(memory); c.refreshPlaces();
        c.landmarks().load(memory);
        c.goals.load(memory);
        c.social.inheritLines(memory); c.social.world.load(memory);
        // Only the record: the blocks the dead body held (HELD_KEY) were dropped by it, and are not part of the memory.
        c.work.mine.load(memory);
        c.noteDeed(memory.getBoolean(CompanionLost.KEY) ? "Пропал из мира вместе с вещами и вернулся к тебе без них." : "Вернулся к тебе после гибели.", true);
    }
}
