package dev.aicompanion.client;

import dev.aicompanion.client.PreferencesSnapshot.Behavior;
import dev.aicompanion.client.PreferencesSnapshot.Build;
import dev.aicompanion.client.PreferencesSnapshot.Identity;
import dev.aicompanion.client.PreferencesSnapshot.Pets;
import dev.aicompanion.client.PreferencesSnapshot.Voice;
import dev.aicompanion.entity.CompanionBuildPlans;
import dev.aicompanion.entity.CompanionChunks;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/**
 * Applies one immutable {@link PreferencesSnapshot} to the integrated server and the owned companion. The client and
 * server are injected, and the settings are read once at the start instead of from the global config inside the task.
 */
final class PreferenceSync {
    private final Minecraft client;
    private final MinecraftServer server;
    private final PreferencesSnapshot snapshot;

    PreferenceSync(Minecraft client, MinecraftServer server, PreferencesSnapshot snapshot) {
        this.client = client;
        this.server = server;
        this.snapshot = snapshot;
    }

    void sync() {
        if (server == null || client.player == null) {
            CompanionMarkerView.clear();
            return;
        }
        var playerId = client.player.getUUID();
        var clientWorld = client.level;
        var identity = snapshot.identity();
        var voice = snapshot.voice();
        boolean longTerm = identity.longTermMemory();
        CompanionMemoryView.longTermMemory(longTerm);
        CompanionMemoryFlow.bind(server, playerId, longTerm);
        applyVoiceSettings(voice);
        long session = OpenRouterClient.generation();
        long generation = CompanionActionExecutor.currentPlanGeneration();
        long forgetEpoch = CompanionMemoryView.forgetEpoch();
        long memoryEpoch = CompanionMemoryView.memoryEpoch();
        boolean conversationAvailable = CompanionAmbientClient.availableForObservation();
        var jokeSpeaker = identity.autonomousSpeech() && conversationAvailable ? CompanionAmbientClient.approachForJoke() : null;
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(playerId);
            if (player == null) return;
            dev.aicompanion.entity.CompanionBuildPlacement.clientReady(player);
            CompanionMemoryView.pull(player, longTerm, digest -> client.execute(() -> {
                if (client.level == clientWorld)
                    CompanionMemoryView.deliver(session, forgetEpoch, memoryEpoch, digest, longTerm);
            }));
            var companion = CompanionEvents.getOwnedCompanion(player);
            applyServerSettings(player, identity, clientWorld);
            if (companion != null) {
                applyCompanion(companion, player, snapshot, conversationAvailable, jokeSpeaker, clientWorld, generation);
            }
        });
    }

    private void applyVoiceSettings(Voice voice) {
        CompanionMemoryFlow.shortMurmurs(voice.shortMurmurs());
    }

    private void applyServerSettings(ServerPlayer player, Identity identity, Object clientWorld) {
        player.getPersistentData().putBoolean(CompanionChunks.CHUNK_LOADING_ENABLED, identity.chunkLoading());
        dev.aicompanion.dream.Dreams.configure(player, identity.dreams(), identity.dreamInterval());
        dev.aicompanion.entity.CompanionActivityOffers.setEnabled(player, identity.activityOffers());
        dev.aicompanion.entity.CompanionPlayerDeaths.setEnabled(player, identity.playerDeathPlaces());
        dev.aicompanion.entity.CompanionPortalLeg.setOn(player, identity.portalRoad());
        // The names the client may recognise without a model request; the settings screen reads the list itself.
        CompanionMarkerView.pull(player, identity.markers(), (names, on) -> client.execute(() -> {
            if (client.level == clientWorld) CompanionMarkerView.deliver(names, on);
        }));
    }

    private void applyCompanion(dev.aicompanion.entity.CompanionEntity companion, ServerPlayer player, PreferencesSnapshot snapshot,
                                boolean conversationAvailable, UUID jokeSpeaker, Object clientWorld, long generation) {
        applyCoreSettings(companion, snapshot.identity(), snapshot.pets(), snapshot.behavior(), conversationAvailable, jokeSpeaker);
        applyBuildSettings(companion, player, snapshot.build(), clientWorld, generation);
        applyBehaviorSettings(companion, snapshot);
        publishRemoteState(companion, clientWorld);
    }

    private void applyCoreSettings(dev.aicompanion.entity.CompanionEntity companion, Identity identity, Pets pets, Behavior behavior,
                                   boolean conversationAvailable, UUID jokeSpeaker) {
        companion.setCompanionName(identity.companionName());
        companion.setSearchRadius(identity.searchRadius());
        companion.setLifestyle(identity.chunkLoading(), identity.autonomousSpeech());
        companion.setMurmurIntervalPercent(identity.murmurIntervalPercent());
        CompanionEvents.setCaveExit(companion, identity.caveExit());
        companion.setPetEnabled(dev.aicompanion.entity.CompanionPet.CAT, pets.cat());
        companion.setPetEnabled(dev.aicompanion.entity.CompanionPet.DOG, pets.dog());
        companion.setPetEnabled(dev.aicompanion.entity.CompanionPet.PARROT, pets.parrot());
        companion.setHorseEnabled(pets.horse());
        companion.setPetSearchRadius(pets.searchRadius());
        companion.setConversationAvailable(conversationAvailable);
        dev.aicompanion.entity.CompanionJokeContext.requestApproach(companion, jokeSpeaker);
        companion.autonomy().configureFishing(identity.fishingLeisureMinutes());
        companion.autonomy().setChopHelp(behavior.chopHelp());
        companion.setDeathRecovery(behavior.deathRecovery());
        companion.setBoatRide(behavior.boatRide());
        companion.setBoatCrossing(behavior.boatCrossing());
        companion.setGuardByPlayer(behavior.guardNearestToPlayer());
        companion.setOtherContainers(behavior.otherContainers());
        companion.autonomy().setStoresInPlayersChests(behavior.playersChests());
        dev.aicompanion.entity.CompanionFreeCell.setOn(companion, behavior.tossSpare());
        companion.setPickUpNearby(behavior.pickUpNearby(), behavior.pickUpRadius());
        companion.setMarkersEnabled(identity.markers());
    }

    private void applyBuildSettings(dev.aicompanion.entity.CompanionEntity companion, ServerPlayer player, Build build,
                                    Object clientWorld, long generation) {
        CompanionBuildPlans.acceptPlayerBlocks(companion, build.playerBlocks());
        CompanionBuildPlans.siteChests(companion, build.siteChest(), build.chestRadius());
        CompanionBuildPlans.makeGlass(companion, build.makeGlass());
        dev.aicompanion.entity.CompanionBuildPlacement.setFoundationEnabled(companion, build.foundation());
        if (companion.level() == player.level()) {
            String order = CompanionBuildPlans.takeInterrupted(companion);
            if (order != null) client.execute(() -> {
                if (client.level == clientWorld && generation == CompanionActionExecutor.currentPlanGeneration()
                        && !CompanionActionExecutor.hasPendingRequests()) CompanionChatScreen.resumeBuild(order, false);
            });
        }
    }

    private void applyBehaviorSettings(dev.aicompanion.entity.CompanionEntity companion, PreferencesSnapshot snapshot) {
        applyWorkSettings(companion, snapshot.behavior());
        applyMovementSettings(companion, snapshot.behavior(), snapshot.identity());
        applyCombatSettings(companion, snapshot.behavior());
        applyLeisureSettings(companion, snapshot.behavior());
        applyWorldSettings(companion, snapshot);
    }

    private void applyWorkSettings(dev.aicompanion.entity.CompanionEntity companion, Behavior behavior) {
        companion.setUrgentOrder(behavior.urgentOrder());
        companion.setBoatClutch(behavior.boatClutch());
        dev.aicompanion.entity.CompanionDiveDig.setEnabled(companion, behavior.diveDig());
        dev.aicompanion.entity.CompanionBrewing.setOn(companion, behavior.brewing());
        dev.aicompanion.entity.CompanionSmithing.setOn(companion, behavior.netheriteUpgrade());
        companion.setDiamondMine(behavior.diamondMine());
        dev.aicompanion.entity.CompanionFarRange.setOn(companion, behavior.huntFarther());
        dev.aicompanion.entity.CompanionLavaByEar.of(companion).setOn(behavior.lavaByEar());
        companion.setExtinguish(behavior.selfExtinguish());
        dev.aicompanion.entity.CompanionDrinking.setOn(companion, behavior.drinkPotions());
        dev.aicompanion.entity.CompanionBodyguard.setOn(companion, behavior.shieldCover());
        companion.setOwnShield(behavior.ownShield());
        dev.aicompanion.entity.CompanionToolGift.setOn(companion, behavior.returnSpareTools());
        companion.setColumnDescent(behavior.columnDescent());
    }

    private void applyMovementSettings(dev.aicompanion.entity.CompanionEntity companion, Behavior behavior, Identity identity) {
        companion.setReplantSaplings(behavior.replantSaplings());
        companion.setRightToolForBlock(behavior.rightToolForBlock());
        CompanionEvents.setLandscapeUnderstanding(companion, identity.landscapeUnderstanding());
        CompanionEvents.setSleep(companion, behavior.sleep(), behavior.sleepWithPlayer());
        companion.setFenceGates(behavior.fenceGates());
        companion.setBuildWay(behavior.buildWay());
        dev.aicompanion.entity.CompanionIronDoors.setOn(companion, behavior.ironDoors());
        CompanionEvents.setRoomEntry(companion, behavior.roomEntry());
        dev.aicompanion.entity.CompanionMakeRoom.setOn(companion, behavior.makeRoom());
        companion.setLavaBridge(behavior.lavaBridge());
        companion.setDigThrough(behavior.digThrough());
    }

    private void applyCombatSettings(dev.aicompanion.entity.CompanionEntity companion, Behavior behavior) {
        companion.setCritJump(behavior.critJump());
        companion.setSwordSweep(behavior.swordSweep());
        companion.setBowDistance(behavior.bowDistance());
        companion.setHighGround(behavior.highGround());
        companion.setCreeperWall(behavior.creeperWall());
        dev.aicompanion.entity.CompanionDragonBlade.setOn(companion, behavior.dragonBlade());
        dev.aicompanion.entity.CompanionDragonArrows.setOn(companion, behavior.dragonArrows());
        dev.aicompanion.entity.CompanionCrystalCage.setOn(companion, behavior.crystalCages());
        dev.aicompanion.entity.CompanionEndCrystals.setByHand(companion, behavior.crystalByHand());
    }

    private void applyLeisureSettings(dev.aicompanion.entity.CompanionEntity companion, Behavior behavior) {
        companion.setPlaysByTheFire(behavior.playsByTheFire());
        companion.breathBet().setEnabled(behavior.underwaterBet());
        companion.campfire().setPlaysOnInsist(behavior.guitarOnInsist());
        companion.newYear().setOn(behavior.newYear());
        companion.newYear().setToday(java.time.LocalDate::now);
        dev.aicompanion.entity.CompanionAttention.setOn(companion, behavior.livelyHabits());
    }

    private void applyWorldSettings(dev.aicompanion.entity.CompanionEntity companion, PreferencesSnapshot snapshot) {
        var behavior = snapshot.behavior();
        var identity = snapshot.identity();
        var build = snapshot.build();
        dev.aicompanion.entity.CompanionInstantLines.setWorldComments(companion, identity.worldComments());
        dev.aicompanion.entity.CompanionInstantLines.setFoeCalls(companion, identity.foeCall(), identity.foeCallSeconds());
        dev.aicompanion.entity.CompanionGrumble.configure(companion, identity.hitGrumble());
        dev.aicompanion.entity.CompanionShouts.configure(companion, identity.battleShouts());
        dev.aicompanion.entity.CompanionDanger.configure(companion, identity.dangerSense());
        dev.aicompanion.entity.CompanionBuildingSight.configure(companion, identity.buildingCall());
        dev.aicompanion.entity.CompanionSites.setOn(companion, behavior.findBuildings());
        dev.aicompanion.entity.CompanionSites.setLeads(companion, behavior.leadToBuildings());
        dev.aicompanion.entity.CompanionPenComfort.setOn(companion, build.penComfort());
        dev.aicompanion.entity.CompanionPenHerding.setOn(companion, build.penHerding());
        companion.setDeathRecoveryLimits(behavior.deathRecoveryAttempts(), behavior.deathRecoveryDeaths());
    }

    private void publishRemoteState(dev.aicompanion.entity.CompanionEntity companion, Object clientWorld) {
        String remote = companion.getName().getString() + " находится на " + companion.blockPosition().toShortString()
                + ", измерение=" + companion.level().dimension().location() + ", занят=" + companion.isGatheringTask()
                + ", охрана=" + companion.isProtecting() + ", сумка=" + companion.getStoredItemsForAi()
                + ", экипировка=" + companion.getEquipmentForAi() + ", текущая активность=" + companion.getActivityForAi()
                + ", знакомые постройки и замеченные по дороге находки=" + companion.getPlacesForAi() + ", исторический отчёт=" + companion.getLastTaskResult();
        String traders = companion.getTradersForAi();
        client.execute(() -> { if (client.level == clientWorld) GameContext.setRemoteState(clientWorld, remote, traders); });
    }
}
