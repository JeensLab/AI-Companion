package dev.aicompanion.client;

import dev.aicompanion.CompanionIdentity;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.entity.CompanionBuildPlans;
import dev.aicompanion.entity.CompanionChunks;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.client.Minecraft;

public final class CompanionPreferences {
    private CompanionPreferences() { }
    /** Same integrated-server bridge as preferences/actions, no extra network/model request. */
    static void speechExpression(String text) {
        var client = Minecraft.getInstance(); var server = client.getSingleplayerServer();
        var speaker = CompanionVoiceAudio.speaker();
        if (server == null || client.player == null || speaker == null) return;
        var playerId = client.player.getUUID(); var speakerId = speaker.getUUID();
        var dimension = speaker.level().dimension();
        server.execute(() -> {
            var level = server.getLevel(dimension);
            if (level != null && level.getEntity(speakerId) instanceof dev.aicompanion.entity.CompanionEntity companion
                    && playerId.equals(companion.getOwnerId())) companion.reactToSpeech(text);
        });
    }
    public static void sync() {
        Minecraft client = Minecraft.getInstance();
        var server = client.getSingleplayerServer();
        if (server == null || client.player == null) { CompanionMarkerView.clear(); return; }
        var playerId = client.player.getUUID();
        var clientWorld = client.level;
        String name = CompanionIdentity.cleanName(OpenRouterConfig.COMPANION_NAME.get());
        int radius = OpenRouterConfig.SEARCH_RADIUS.get();
        boolean chunks = OpenRouterConfig.CHUNK_LOADING.get(), speech = OpenRouterConfig.AUTONOMOUS_SPEECH.get();
        int murmurInterval = OpenRouterConfig.MURMUR_INTERVAL_PERCENT.get();
        boolean caveExit = OpenRouterConfig.CAVE_EXIT.get(), deathPlaces = OpenRouterConfig.PLAYER_DEATH_PLACES.get();
        boolean dreams = OpenRouterConfig.DREAMS.get();
        int dreamInterval = OpenRouterConfig.DREAM_INTERVAL.get();
        boolean activityOffers = CompanionActivityClient.enabled();
        boolean playerBlocks = OpenRouterConfig.BUILD_PLAYER_BLOCKS.get();
        boolean siteChest = OpenRouterConfig.BUILD_SITE_CHEST.get();
        boolean foundation = OpenRouterConfig.BUILD_FOUNDATION.get();
        boolean makeGlass = OpenRouterConfig.BUILD_MAKE_GLASS.get();
        int chestRadius = OpenRouterConfig.BUILD_CHEST_RADIUS.get();
        int leisureFishing = OpenRouterConfig.FISHING_LEISURE_MINUTES.get();
        boolean conversationAvailable = CompanionAmbientClient.availableForObservation();
        var jokeSpeaker = speech && conversationAvailable ? CompanionAmbientClient.approachForJoke() : null;
        boolean longTerm = OpenRouterConfig.LONG_TERM_MEMORY.get();
        CompanionMemoryFlow.bind(server, playerId, longTerm);
        CompanionMemoryFlow.shortMurmurs(OpenRouterConfig.SHORT_MURMURS.get());
        long session = OpenRouterClient.generation();
        long generation = CompanionActionExecutor.currentPlanGeneration();
        long forgetEpoch = CompanionMemoryView.forgetEpoch();
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(playerId);
            if (player == null) return;
            dev.aicompanion.entity.CompanionBuildPlacement.clientReady(player);
            CompanionMemoryView.pull(player, longTerm, digest -> client.execute(() -> {
                if (client.level == clientWorld) CompanionMemoryView.deliver(session, forgetEpoch, digest, longTerm);
            }));
            var companion = CompanionEvents.getOwnedCompanion(player);
            player.getPersistentData().putBoolean(CompanionChunks.CHUNK_LOADING_ENABLED, chunks);
            dev.aicompanion.dream.Dreams.configure(player, dreams, dreamInterval);
            dev.aicompanion.entity.CompanionActivityOffers.setEnabled(player, activityOffers);
            dev.aicompanion.entity.CompanionPlayerDeaths.setEnabled(player, deathPlaces);
            dev.aicompanion.entity.CompanionPortalLeg.setOn(player, OpenRouterConfig.PORTAL_ROAD.get());
            boolean markers = OpenRouterConfig.MARKERS.get();
            // The names the client may recognise without a model request; the settings screen reads the list itself.
            CompanionMarkerView.pull(player, markers, (names, on) -> client.execute(() -> {
                if (client.level == clientWorld) CompanionMarkerView.deliver(names, on);
            }));
            if (companion != null) {
                companion.setCompanionName(name); companion.setSearchRadius(radius); companion.setLifestyle(chunks, speech);
                companion.setMurmurIntervalPercent(murmurInterval);
                CompanionEvents.setCaveExit(companion, caveExit);
                companion.setPetEnabled(dev.aicompanion.entity.CompanionPet.CAT, OpenRouterConfig.PET_CAT.get());
                companion.setPetEnabled(dev.aicompanion.entity.CompanionPet.DOG, OpenRouterConfig.PET_DOG.get());
                companion.setPetEnabled(dev.aicompanion.entity.CompanionPet.PARROT, OpenRouterConfig.PET_PARROT.get());
                companion.setHorseEnabled(OpenRouterConfig.PET_HORSE.get());
                companion.setPetSearchRadius(OpenRouterConfig.PET_SEARCH_RADIUS.get());
                companion.setConversationAvailable(conversationAvailable);
                dev.aicompanion.entity.CompanionJokeContext.requestApproach(companion, jokeSpeaker);
                companion.autonomy().configureFishing(leisureFishing);
                companion.autonomy().setChopHelp(OpenRouterConfig.CHOP_HELP.get());
                companion.setDeathRecovery(OpenRouterConfig.DEATH_RECOVERY.get());
                companion.setBoatRide(OpenRouterConfig.BOAT_RIDE.get());
                companion.setBoatCrossing(OpenRouterConfig.BOAT_CROSSING.get());
                companion.setGuardByPlayer(OpenRouterConfig.GUARD_NEAREST_TO_PLAYER.get());
                companion.setOtherContainers(OpenRouterConfig.OTHER_CONTAINERS.get());
                companion.autonomy().setStoresInPlayersChests(OpenRouterConfig.PLAYERS_CHESTS.get());
                dev.aicompanion.entity.CompanionFreeCell.setOn(companion, OpenRouterConfig.TOSS_SPARE.get());
                companion.setPickUpNearby(OpenRouterConfig.PICK_UP_NEARBY.get(), OpenRouterConfig.PICK_UP_RADIUS.get());
                companion.setMarkersEnabled(OpenRouterConfig.MARKERS.get());
                CompanionBuildPlans.acceptPlayerBlocks(companion, playerBlocks);
                CompanionBuildPlans.siteChests(companion, siteChest, chestRadius);
                CompanionBuildPlans.makeGlass(companion, makeGlass);
                dev.aicompanion.entity.CompanionBuildPlacement.setFoundationEnabled(companion, foundation);
                if (companion.level() == player.level()) {
                    String order = CompanionBuildPlans.takeInterrupted(companion);
                    if (order != null) client.execute(() -> {
                        if (client.level == clientWorld && generation == CompanionActionExecutor.currentPlanGeneration()
                                && !CompanionActionExecutor.hasPendingRequests()) CompanionChatScreen.resumeBuild(order, false);
                    });
                }
                companion.setUrgentOrder(OpenRouterConfig.URGENT_ORDER.get());
                companion.setBoatClutch(OpenRouterConfig.BOAT_CLUTCH.get());
                dev.aicompanion.entity.CompanionDiveDig.setEnabled(companion, OpenRouterConfig.DIVE_DIG.get());
                dev.aicompanion.entity.CompanionBrewing.setOn(companion, OpenRouterConfig.BREWING.get());
                dev.aicompanion.entity.CompanionSmithing.setOn(companion, OpenRouterConfig.NETHERITE_UPGRADE.get());
                companion.setDiamondMine(OpenRouterConfig.DIAMOND_MINE.get());
                dev.aicompanion.entity.CompanionFarRange.setOn(companion, OpenRouterConfig.HUNT_FARTHER.get());
                dev.aicompanion.entity.CompanionLavaByEar.of(companion).setOn(OpenRouterConfig.LAVA_BY_EAR.get());
                companion.setExtinguish(OpenRouterConfig.SELF_EXTINGUISH.get());
                dev.aicompanion.entity.CompanionDrinking.setOn(companion, OpenRouterConfig.DRINK_POTIONS.get());
                dev.aicompanion.entity.CompanionBodyguard.setOn(companion, OpenRouterConfig.SHIELD_COVER.get());
                companion.setOwnShield(OpenRouterConfig.OWN_SHIELD.get());
                dev.aicompanion.entity.CompanionToolGift.setOn(companion, OpenRouterConfig.RETURN_SPARE_TOOLS.get());
                companion.setColumnDescent(OpenRouterConfig.COLUMN_DESCENT.get());
                companion.setCritJump(OpenRouterConfig.CRIT_JUMP.get());
                companion.setSwordSweep(OpenRouterConfig.SWORD_SWEEP.get());
                companion.setBowDistance(OpenRouterConfig.BOW_DISTANCE.get());
                companion.setPlaysByTheFire(OpenRouterConfig.PLAYS_BY_THE_FIRE.get());
                companion.breathBet().setEnabled(OpenRouterConfig.UNDERWATER_BET.get());
                companion.campfire().setPlaysOnInsist(OpenRouterConfig.GUITAR_ON_INSIST.get());
                companion.newYear().setOn(OpenRouterConfig.NEW_YEAR.get());
                companion.newYear().setToday(java.time.LocalDate::now);
                dev.aicompanion.entity.CompanionAttention.setOn(companion, OpenRouterConfig.LIVELY_HABITS.get());
                companion.setReplantSaplings(OpenRouterConfig.REPLANT_SAPLINGS.get());
                companion.setRightToolForBlock(OpenRouterConfig.RIGHT_TOOL_FOR_BLOCK.get());
                CompanionEvents.setLandscapeUnderstanding(companion, OpenRouterConfig.LANDSCAPE_UNDERSTANDING.get());
                CompanionEvents.setSleep(companion, OpenRouterConfig.SLEEP.get(), OpenRouterConfig.SLEEP_WITH_PLAYER.get());
                companion.setFenceGates(OpenRouterConfig.FENCE_GATES.get());
                companion.setBuildWay(OpenRouterConfig.BUILD_WAY.get());
                dev.aicompanion.entity.CompanionIronDoors.setOn(companion, OpenRouterConfig.IRON_DOORS.get());
                CompanionEvents.setRoomEntry(companion, OpenRouterConfig.ROOM_ENTRY.get());
                dev.aicompanion.entity.CompanionMakeRoom.setOn(companion, OpenRouterConfig.MAKE_ROOM.get());
                companion.setHighGround(OpenRouterConfig.HIGH_GROUND.get());
                companion.setCreeperWall(OpenRouterConfig.CREEPER_WALL.get());
                dev.aicompanion.entity.CompanionDragonBlade.setOn(companion, OpenRouterConfig.DRAGON_BLADE.get());
                dev.aicompanion.entity.CompanionDragonArrows.setOn(companion, OpenRouterConfig.DRAGON_ARROWS.get());
                dev.aicompanion.entity.CompanionCrystalCage.setOn(companion, OpenRouterConfig.CRYSTAL_CAGES.get());
                dev.aicompanion.entity.CompanionEndCrystals.setByHand(companion, OpenRouterConfig.CRYSTAL_BY_HAND.get());
                dev.aicompanion.entity.CompanionInstantLines.setWorldComments(companion, OpenRouterConfig.WORLD_COMMENTS.get());
                dev.aicompanion.entity.CompanionInstantLines.setFoeCalls(companion, OpenRouterConfig.FOE_CALL.get(), OpenRouterConfig.FOE_CALL_SECONDS.get());
                dev.aicompanion.entity.CompanionGrumble.configure(companion, OpenRouterConfig.HIT_GRUMBLE.get());
                dev.aicompanion.entity.CompanionShouts.configure(companion, OpenRouterConfig.BATTLE_SHOUTS.get());
                dev.aicompanion.entity.CompanionDanger.configure(companion, OpenRouterConfig.DANGER_SENSE.get());
                dev.aicompanion.entity.CompanionBuildingSight.configure(companion, OpenRouterConfig.BUILDING_CALL.get());
                dev.aicompanion.entity.CompanionSites.setOn(companion, OpenRouterConfig.FIND_BUILDINGS.get());
                dev.aicompanion.entity.CompanionSites.setLeads(companion, OpenRouterConfig.LEAD_TO_BUILDINGS.get());
                dev.aicompanion.entity.CompanionPenComfort.setOn(companion, OpenRouterConfig.PEN_COMFORT.get());
                dev.aicompanion.entity.CompanionPenHerding.setOn(companion, OpenRouterConfig.PEN_HERDING.get());
                companion.setLavaBridge(OpenRouterConfig.LAVA_BRIDGE.get());
                companion.setDigThrough(OpenRouterConfig.DIG_THROUGH.get());
                companion.setDeathRecoveryLimits(OpenRouterConfig.DEATH_RECOVERY_ATTEMPTS.get(), OpenRouterConfig.DEATH_RECOVERY_DEATHS.get());
                dev.aicompanion.entity.CompanionWaterBucket.setCover(companion, OpenRouterConfig.COVER.get());
                dev.aicompanion.entity.CompanionWaterBucket.setClutch(companion, OpenRouterConfig.WATER_BUCKET_CLUTCH.get());
                dev.aicompanion.entity.CompanionEndCrystals.setOn(companion, OpenRouterConfig.DRAGON_CRYSTALS.get());
                dev.aicompanion.entity.CompanionTrading.setOn(companion, OpenRouterConfig.TRADING.get());
                dev.aicompanion.entity.CompanionScouting.setOn(companion, OpenRouterConfig.TRADING.get());
                dev.aicompanion.entity.CompanionPen.setOn(companion, OpenRouterConfig.PEN_AND_BREEDING.get());
                dev.aicompanion.entity.CompanionBreeding.setOn(companion, OpenRouterConfig.PEN_AND_BREEDING.get());
                dev.aicompanion.entity.CompanionFurnaceBatches.setOn(companion, OpenRouterConfig.SMELTING.get());
                dev.aicompanion.entity.CompanionSorting.setOn(companion, OpenRouterConfig.SORTING.get());
                dev.aicompanion.entity.CompanionEndPortal.setOn(companion, OpenRouterConfig.END_PORTAL.get());
                dev.aicompanion.entity.CompanionGolem.setOn(companion, OpenRouterConfig.GOLEM_BUILD.get());
                dev.aicompanion.entity.CompanionGrinding.setOn(companion, OpenRouterConfig.GRINDING.get());
                dev.aicompanion.entity.CompanionComposting.setOn(companion, OpenRouterConfig.COMPOSTING.get());
                dev.aicompanion.entity.CompanionFishing.setOn(companion, OpenRouterConfig.FISHING.get());
                dev.aicompanion.entity.CompanionEating.setOn(companion, OpenRouterConfig.EATING.get());
                String remote = companion.getName().getString() + " находится на " + companion.blockPosition().toShortString()
                        + ", измерение=" + companion.level().dimension().location() + ", занят=" + companion.isGatheringTask()
                        + ", охрана=" + companion.isProtecting() + ", сумка=" + companion.getStoredItemsForAi()
                        + ", экипировка=" + companion.getEquipmentForAi() + ", текущая активность=" + companion.getActivityForAi()
                        + ", знакомые постройки и замеченные по дороге находки=" + companion.getPlacesForAi() + GameContext.switchedOffForAi() + ", исторический отчёт=" + companion.getLastTaskResult();
                String traders = companion.getTradersForAi();
                client.execute(() -> { if (client.level == clientWorld) GameContext.setRemoteState(clientWorld, remote, traders); });
            }
        });
    }
}
