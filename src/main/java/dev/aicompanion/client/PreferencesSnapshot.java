package dev.aicompanion.client;

import dev.aicompanion.CompanionIdentity;
import dev.aicompanion.OpenRouterConfig;

/** One immutable copy of every setting the client sync sends to the server and the companion. */
public record PreferencesSnapshot(Identity identity, Pets pets, Build build, Voice voice, Behavior behavior) {
    public record Identity(
            String companionName,
            int searchRadius,
            boolean chunkLoading,
            boolean autonomousSpeech,
            int murmurIntervalPercent,
            boolean caveExit,
            boolean playerDeathPlaces,
            boolean dreams,
            int dreamInterval,
            boolean activityOffers,
            int fishingLeisureMinutes,
            boolean longTermMemory,
            boolean portalRoad,
            boolean markers,
            boolean landscapeUnderstanding,
            boolean worldComments,
            boolean foeCall,
            int foeCallSeconds,
            boolean hitGrumble,
            boolean battleShouts,
            boolean dangerSense,
            boolean buildingCall
    ) { }
    public record Pets(
            boolean cat,
            boolean dog,
            boolean parrot,
            boolean horse,
            int searchRadius
    ) { }
    public record Build(
            boolean playerBlocks,
            boolean siteChest,
            boolean foundation,
            boolean makeGlass,
            int chestRadius,
            boolean penComfort,
            boolean penHerding
    ) { }
    public record Voice(
            boolean shortMurmurs
    ) { }
    public record Behavior(
            boolean chopHelp,
            boolean deathRecovery,
            boolean boatRide,
            boolean boatCrossing,
            boolean guardNearestToPlayer,
            boolean otherContainers,
            boolean playersChests,
            boolean tossSpare,
            boolean pickUpNearby,
            int pickUpRadius,
            boolean urgentOrder,
            boolean boatClutch,
            boolean diveDig,
            boolean brewing,
            boolean netheriteUpgrade,
            boolean diamondMine,
            boolean huntFarther,
            boolean lavaByEar,
            boolean selfExtinguish,
            boolean drinkPotions,
            boolean shieldCover,
            boolean ownShield,
            boolean returnSpareTools,
            boolean columnDescent,
            boolean critJump,
            boolean swordSweep,
            boolean bowDistance,
            boolean playsByTheFire,
            boolean underwaterBet,
            boolean guitarOnInsist,
            boolean newYear,
            boolean livelyHabits,
            boolean replantSaplings,
            boolean rightToolForBlock,
            boolean sleep,
            boolean sleepWithPlayer,
            boolean fenceGates,
            boolean buildWay,
            boolean ironDoors,
            boolean roomEntry,
            boolean makeRoom,
            boolean highGround,
            boolean creeperWall,
            boolean dragonBlade,
            boolean dragonArrows,
            boolean crystalCages,
            boolean crystalByHand,
            boolean findBuildings,
            boolean leadToBuildings,
            boolean lavaBridge,
            boolean digThrough,
            int deathRecoveryAttempts,
            int deathRecoveryDeaths
    ) { }

    /** Read once on the client thread; the returned snapshot does not change when the config does. */
    public static PreferencesSnapshot capture() {
        return new PreferencesSnapshot(captureIdentity(), capturePets(), captureBuild(), captureVoice(), captureBehavior());
    }

    private static Identity captureIdentity() {
        return new Identity(
                CompanionIdentity.cleanName(OpenRouterConfig.COMPANION_NAME.get()), OpenRouterConfig.SEARCH_RADIUS.get(), OpenRouterConfig.CHUNK_LOADING.get(),
                OpenRouterConfig.AUTONOMOUS_SPEECH.get(), OpenRouterConfig.MURMUR_INTERVAL_PERCENT.get(), OpenRouterConfig.CAVE_EXIT.get(),
                OpenRouterConfig.PLAYER_DEATH_PLACES.get(), OpenRouterConfig.DREAMS.get(), OpenRouterConfig.DREAM_INTERVAL.get(),
                CompanionActivityClient.enabled(), OpenRouterConfig.FISHING_LEISURE_MINUTES.get(), OpenRouterConfig.LONG_TERM_MEMORY.get(),
                OpenRouterConfig.PORTAL_ROAD.get(), OpenRouterConfig.MARKERS.get(), OpenRouterConfig.LANDSCAPE_UNDERSTANDING.get(),
                OpenRouterConfig.WORLD_COMMENTS.get(), OpenRouterConfig.FOE_CALL.get(), OpenRouterConfig.FOE_CALL_SECONDS.get(),
                OpenRouterConfig.HIT_GRUMBLE.get(), OpenRouterConfig.BATTLE_SHOUTS.get(), OpenRouterConfig.DANGER_SENSE.get(),
                OpenRouterConfig.BUILDING_CALL.get()
        );
    }

    private static Pets capturePets() {
        return new Pets(
                OpenRouterConfig.PET_CAT.get(), OpenRouterConfig.PET_DOG.get(), OpenRouterConfig.PET_PARROT.get(),
                OpenRouterConfig.PET_HORSE.get(), OpenRouterConfig.PET_SEARCH_RADIUS.get()
        );
    }

    private static Build captureBuild() {
        return new Build(
                OpenRouterConfig.BUILD_PLAYER_BLOCKS.get(), OpenRouterConfig.BUILD_SITE_CHEST.get(), OpenRouterConfig.BUILD_FOUNDATION.get(),
                OpenRouterConfig.BUILD_MAKE_GLASS.get(), OpenRouterConfig.BUILD_CHEST_RADIUS.get(), OpenRouterConfig.PEN_COMFORT.get(),
                OpenRouterConfig.PEN_HERDING.get()
        );
    }

    private static Voice captureVoice() {
        return new Voice(
                OpenRouterConfig.SHORT_MURMURS.get()
        );
    }

    private static Behavior captureBehavior() {
        return new Behavior(
                OpenRouterConfig.CHOP_HELP.get(), OpenRouterConfig.DEATH_RECOVERY.get(), OpenRouterConfig.BOAT_RIDE.get(),
                OpenRouterConfig.BOAT_CROSSING.get(), OpenRouterConfig.GUARD_NEAREST_TO_PLAYER.get(), OpenRouterConfig.OTHER_CONTAINERS.get(),
                OpenRouterConfig.PLAYERS_CHESTS.get(), OpenRouterConfig.TOSS_SPARE.get(), OpenRouterConfig.PICK_UP_NEARBY.get(),
                OpenRouterConfig.PICK_UP_RADIUS.get(), OpenRouterConfig.URGENT_ORDER.get(), OpenRouterConfig.BOAT_CLUTCH.get(),
                OpenRouterConfig.DIVE_DIG.get(), OpenRouterConfig.BREWING.get(), OpenRouterConfig.NETHERITE_UPGRADE.get(),
                OpenRouterConfig.DIAMOND_MINE.get(), OpenRouterConfig.HUNT_FARTHER.get(), OpenRouterConfig.LAVA_BY_EAR.get(),
                OpenRouterConfig.SELF_EXTINGUISH.get(), OpenRouterConfig.DRINK_POTIONS.get(), OpenRouterConfig.SHIELD_COVER.get(),
                OpenRouterConfig.OWN_SHIELD.get(), OpenRouterConfig.RETURN_SPARE_TOOLS.get(), OpenRouterConfig.COLUMN_DESCENT.get(),
                OpenRouterConfig.CRIT_JUMP.get(), OpenRouterConfig.SWORD_SWEEP.get(), OpenRouterConfig.BOW_DISTANCE.get(),
                OpenRouterConfig.PLAYS_BY_THE_FIRE.get(), OpenRouterConfig.UNDERWATER_BET.get(), OpenRouterConfig.GUITAR_ON_INSIST.get(),
                OpenRouterConfig.NEW_YEAR.get(), OpenRouterConfig.LIVELY_HABITS.get(), OpenRouterConfig.REPLANT_SAPLINGS.get(),
                OpenRouterConfig.RIGHT_TOOL_FOR_BLOCK.get(), OpenRouterConfig.SLEEP.get(), OpenRouterConfig.SLEEP_WITH_PLAYER.get(),
                OpenRouterConfig.FENCE_GATES.get(), OpenRouterConfig.BUILD_WAY.get(), OpenRouterConfig.IRON_DOORS.get(),
                OpenRouterConfig.ROOM_ENTRY.get(), OpenRouterConfig.MAKE_ROOM.get(), OpenRouterConfig.HIGH_GROUND.get(),
                OpenRouterConfig.CREEPER_WALL.get(), OpenRouterConfig.DRAGON_BLADE.get(), OpenRouterConfig.DRAGON_ARROWS.get(),
                OpenRouterConfig.CRYSTAL_CAGES.get(), OpenRouterConfig.CRYSTAL_BY_HAND.get(), OpenRouterConfig.FIND_BUILDINGS.get(),
                OpenRouterConfig.LEAD_TO_BUILDINGS.get(), OpenRouterConfig.LAVA_BRIDGE.get(), OpenRouterConfig.DIG_THROUGH.get(),
                OpenRouterConfig.DEATH_RECOVERY_ATTEMPTS.get(), OpenRouterConfig.DEATH_RECOVERY_DEATHS.get()
        );
    }

}
