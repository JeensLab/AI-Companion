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
                CompanionIdentity.cleanName(OpenRouterConfig.COMPANION_NAME.get()),
                OpenRouterConfig.SEARCH_RADIUS.get(),
                OpenRouterConfig.CHUNK_LOADING.get(),
                OpenRouterConfig.AUTONOMOUS_SPEECH.get(),
                OpenRouterConfig.MURMUR_INTERVAL_PERCENT.get(),
                OpenRouterConfig.CAVE_EXIT.get(),
                OpenRouterConfig.PLAYER_DEATH_PLACES.get(),
                OpenRouterConfig.DREAMS.get(),
                OpenRouterConfig.DREAM_INTERVAL.get(),
                CompanionActivityClient.enabled(),
                OpenRouterConfig.FISHING_LEISURE_MINUTES.get(),
                OpenRouterConfig.LONG_TERM_MEMORY.get(),
                OpenRouterConfig.PORTAL_ROAD.get(),
                OpenRouterConfig.MARKERS.get(),
                OpenRouterConfig.LANDSCAPE_UNDERSTANDING.get(),
                OpenRouterConfig.WORLD_COMMENTS.get(),
                OpenRouterConfig.FOE_CALL.get(),
                OpenRouterConfig.FOE_CALL_SECONDS.get(),
                OpenRouterConfig.HIT_GRUMBLE.get(),
                OpenRouterConfig.BATTLE_SHOUTS.get(),
                OpenRouterConfig.DANGER_SENSE.get(),
                OpenRouterConfig.BUILDING_CALL.get()
        );
    }

    private static Pets capturePets() {
        return new Pets(OpenRouterConfig.PET_CAT.get(), OpenRouterConfig.PET_DOG.get(), OpenRouterConfig.PET_PARROT.get(), OpenRouterConfig.PET_HORSE.get(), OpenRouterConfig.PET_SEARCH_RADIUS.get());
    }

    private static Build captureBuild() {
        return new Build(OpenRouterConfig.BUILD_PLAYER_BLOCKS.get(), OpenRouterConfig.BUILD_SITE_CHEST.get(), OpenRouterConfig.BUILD_FOUNDATION.get(), OpenRouterConfig.BUILD_MAKE_GLASS.get(), OpenRouterConfig.BUILD_CHEST_RADIUS.get(), OpenRouterConfig.PEN_COMFORT.get(), OpenRouterConfig.PEN_HERDING.get());
    }

    private static Voice captureVoice() {
        return new Voice(OpenRouterConfig.SHORT_MURMURS.get());
    }

    private static Behavior captureBehavior() {
        return new Behavior(
                OpenRouterConfig.CHOP_HELP.get(),
                OpenRouterConfig.DEATH_RECOVERY.get(),
                OpenRouterConfig.BOAT_RIDE.get(),
                OpenRouterConfig.BOAT_CROSSING.get(),
                OpenRouterConfig.GUARD_NEAREST_TO_PLAYER.get(),
                OpenRouterConfig.OTHER_CONTAINERS.get(),
                OpenRouterConfig.PLAYERS_CHESTS.get(),
                OpenRouterConfig.TOSS_SPARE.get(),
                OpenRouterConfig.PICK_UP_NEARBY.get(),
                OpenRouterConfig.PICK_UP_RADIUS.get(),
                OpenRouterConfig.URGENT_ORDER.get(),
                OpenRouterConfig.BOAT_CLUTCH.get(),
                OpenRouterConfig.DIVE_DIG.get(),
                OpenRouterConfig.BREWING.get(),
                OpenRouterConfig.NETHERITE_UPGRADE.get(),
                OpenRouterConfig.DIAMOND_MINE.get(),
                OpenRouterConfig.HUNT_FARTHER.get(),
                OpenRouterConfig.LAVA_BY_EAR.get(),
                OpenRouterConfig.SELF_EXTINGUISH.get(),
                OpenRouterConfig.DRINK_POTIONS.get(),
                OpenRouterConfig.SHIELD_COVER.get(),
                OpenRouterConfig.OWN_SHIELD.get(),
                OpenRouterConfig.RETURN_SPARE_TOOLS.get(),
                OpenRouterConfig.COLUMN_DESCENT.get(),
                OpenRouterConfig.CRIT_JUMP.get(),
                OpenRouterConfig.SWORD_SWEEP.get(),
                OpenRouterConfig.BOW_DISTANCE.get(),
                OpenRouterConfig.PLAYS_BY_THE_FIRE.get(),
                OpenRouterConfig.UNDERWATER_BET.get(),
                OpenRouterConfig.GUITAR_ON_INSIST.get(),
                OpenRouterConfig.NEW_YEAR.get(),
                OpenRouterConfig.LIVELY_HABITS.get(),
                OpenRouterConfig.REPLANT_SAPLINGS.get(),
                OpenRouterConfig.RIGHT_TOOL_FOR_BLOCK.get(),
                OpenRouterConfig.SLEEP.get(),
                OpenRouterConfig.SLEEP_WITH_PLAYER.get(),
                OpenRouterConfig.FENCE_GATES.get(),
                OpenRouterConfig.BUILD_WAY.get(),
                OpenRouterConfig.IRON_DOORS.get(),
                OpenRouterConfig.ROOM_ENTRY.get(),
                OpenRouterConfig.MAKE_ROOM.get(),
                OpenRouterConfig.HIGH_GROUND.get(),
                OpenRouterConfig.CREEPER_WALL.get(),
                OpenRouterConfig.DRAGON_BLADE.get(),
                OpenRouterConfig.DRAGON_ARROWS.get(),
                OpenRouterConfig.CRYSTAL_CAGES.get(),
                OpenRouterConfig.CRYSTAL_BY_HAND.get(),
                OpenRouterConfig.FIND_BUILDINGS.get(),
                OpenRouterConfig.LEAD_TO_BUILDINGS.get(),
                OpenRouterConfig.LAVA_BRIDGE.get(),
                OpenRouterConfig.DIG_THROUGH.get(),
                OpenRouterConfig.DEATH_RECOVERY_ATTEMPTS.get(),
                OpenRouterConfig.DEATH_RECOVERY_DEATHS.get()
        );
    }

    /** For tests and small overrides: unset fields stay at the neutral value until set. */
    public static Builder builder() { return new Builder(); }

    public static final class Builder {
        private String companionName = CompanionIdentity.DEFAULT_NAME;
        private int searchRadius = 0;
        private boolean chunkLoading = false;
        private boolean autonomousSpeech = false;
        private int murmurIntervalPercent = 0;
        private boolean caveExit = false;
        private boolean playerDeathPlaces = false;
        private boolean dreams = false;
        private int dreamInterval = 0;
        private boolean activityOffers = false;
        private int fishingLeisureMinutes = 0;
        private boolean longTermMemory = false;
        private boolean portalRoad = false;
        private boolean markers = false;
        private boolean landscapeUnderstanding = false;
        private boolean worldComments = false;
        private boolean foeCall = false;
        private int foeCallSeconds = 0;
        private boolean hitGrumble = false;
        private boolean battleShouts = false;
        private boolean dangerSense = false;
        private boolean buildingCall = false;
        private boolean cat = false;
        private boolean dog = false;
        private boolean parrot = false;
        private boolean horse = false;
        private int petSearchRadius = 0;
        private boolean playerBlocks = false;
        private boolean siteChest = false;
        private boolean foundation = false;
        private boolean makeGlass = false;
        private int chestRadius = 0;
        private boolean penComfort = false;
        private boolean penHerding = false;
        private boolean shortMurmurs = false;
        private boolean chopHelp = false;
        private boolean deathRecovery = false;
        private boolean boatRide = false;
        private boolean boatCrossing = false;
        private boolean guardNearestToPlayer = false;
        private boolean otherContainers = false;
        private boolean playersChests = false;
        private boolean tossSpare = false;
        private boolean pickUpNearby = false;
        private int pickUpRadius = 0;
        private boolean urgentOrder = false;
        private boolean boatClutch = false;
        private boolean diveDig = false;
        private boolean brewing = false;
        private boolean netheriteUpgrade = false;
        private boolean diamondMine = false;
        private boolean huntFarther = false;
        private boolean lavaByEar = false;
        private boolean selfExtinguish = false;
        private boolean drinkPotions = false;
        private boolean shieldCover = false;
        private boolean ownShield = false;
        private boolean returnSpareTools = false;
        private boolean columnDescent = false;
        private boolean critJump = false;
        private boolean swordSweep = false;
        private boolean bowDistance = false;
        private boolean playsByTheFire = false;
        private boolean underwaterBet = false;
        private boolean guitarOnInsist = false;
        private boolean newYear = false;
        private boolean livelyHabits = false;
        private boolean replantSaplings = false;
        private boolean rightToolForBlock = false;
        private boolean sleep = false;
        private boolean sleepWithPlayer = false;
        private boolean fenceGates = false;
        private boolean buildWay = false;
        private boolean ironDoors = false;
        private boolean roomEntry = false;
        private boolean makeRoom = false;
        private boolean highGround = false;
        private boolean creeperWall = false;
        private boolean dragonBlade = false;
        private boolean dragonArrows = false;
        private boolean crystalCages = false;
        private boolean crystalByHand = false;
        private boolean findBuildings = false;
        private boolean leadToBuildings = false;
        private boolean lavaBridge = false;
        private boolean digThrough = false;
        private int deathRecoveryAttempts = 0;
        private int deathRecoveryDeaths = 0;
        public Builder companionName(String companionName) { this.companionName = companionName; return this; }
        public Builder searchRadius(int searchRadius) { this.searchRadius = searchRadius; return this; }
        public Builder chunkLoading(boolean chunkLoading) { this.chunkLoading = chunkLoading; return this; }
        public Builder autonomousSpeech(boolean autonomousSpeech) { this.autonomousSpeech = autonomousSpeech; return this; }
        public Builder murmurIntervalPercent(int murmurIntervalPercent) { this.murmurIntervalPercent = murmurIntervalPercent; return this; }
        public Builder caveExit(boolean caveExit) { this.caveExit = caveExit; return this; }
        public Builder playerDeathPlaces(boolean playerDeathPlaces) { this.playerDeathPlaces = playerDeathPlaces; return this; }
        public Builder dreams(boolean dreams) { this.dreams = dreams; return this; }
        public Builder dreamInterval(int dreamInterval) { this.dreamInterval = dreamInterval; return this; }
        public Builder activityOffers(boolean activityOffers) { this.activityOffers = activityOffers; return this; }
        public Builder fishingLeisureMinutes(int fishingLeisureMinutes) { this.fishingLeisureMinutes = fishingLeisureMinutes; return this; }
        public Builder longTermMemory(boolean longTermMemory) { this.longTermMemory = longTermMemory; return this; }
        public Builder portalRoad(boolean portalRoad) { this.portalRoad = portalRoad; return this; }
        public Builder markers(boolean markers) { this.markers = markers; return this; }
        public Builder landscapeUnderstanding(boolean landscapeUnderstanding) { this.landscapeUnderstanding = landscapeUnderstanding; return this; }
        public Builder worldComments(boolean worldComments) { this.worldComments = worldComments; return this; }
        public Builder foeCall(boolean foeCall) { this.foeCall = foeCall; return this; }
        public Builder foeCallSeconds(int foeCallSeconds) { this.foeCallSeconds = foeCallSeconds; return this; }
        public Builder hitGrumble(boolean hitGrumble) { this.hitGrumble = hitGrumble; return this; }
        public Builder battleShouts(boolean battleShouts) { this.battleShouts = battleShouts; return this; }
        public Builder dangerSense(boolean dangerSense) { this.dangerSense = dangerSense; return this; }
        public Builder buildingCall(boolean buildingCall) { this.buildingCall = buildingCall; return this; }
        public Builder cat(boolean cat) { this.cat = cat; return this; }
        public Builder dog(boolean dog) { this.dog = dog; return this; }
        public Builder parrot(boolean parrot) { this.parrot = parrot; return this; }
        public Builder horse(boolean horse) { this.horse = horse; return this; }
        public Builder petSearchRadius(int petSearchRadius) { this.petSearchRadius = petSearchRadius; return this; }
        public Builder playerBlocks(boolean playerBlocks) { this.playerBlocks = playerBlocks; return this; }
        public Builder siteChest(boolean siteChest) { this.siteChest = siteChest; return this; }
        public Builder foundation(boolean foundation) { this.foundation = foundation; return this; }
        public Builder makeGlass(boolean makeGlass) { this.makeGlass = makeGlass; return this; }
        public Builder chestRadius(int chestRadius) { this.chestRadius = chestRadius; return this; }
        public Builder penComfort(boolean penComfort) { this.penComfort = penComfort; return this; }
        public Builder penHerding(boolean penHerding) { this.penHerding = penHerding; return this; }
        public Builder shortMurmurs(boolean shortMurmurs) { this.shortMurmurs = shortMurmurs; return this; }
        public Builder chopHelp(boolean chopHelp) { this.chopHelp = chopHelp; return this; }
        public Builder deathRecovery(boolean deathRecovery) { this.deathRecovery = deathRecovery; return this; }
        public Builder boatRide(boolean boatRide) { this.boatRide = boatRide; return this; }
        public Builder boatCrossing(boolean boatCrossing) { this.boatCrossing = boatCrossing; return this; }
        public Builder guardNearestToPlayer(boolean guardNearestToPlayer) { this.guardNearestToPlayer = guardNearestToPlayer; return this; }
        public Builder otherContainers(boolean otherContainers) { this.otherContainers = otherContainers; return this; }
        public Builder playersChests(boolean playersChests) { this.playersChests = playersChests; return this; }
        public Builder tossSpare(boolean tossSpare) { this.tossSpare = tossSpare; return this; }
        public Builder pickUpNearby(boolean pickUpNearby) { this.pickUpNearby = pickUpNearby; return this; }
        public Builder pickUpRadius(int pickUpRadius) { this.pickUpRadius = pickUpRadius; return this; }
        public Builder urgentOrder(boolean urgentOrder) { this.urgentOrder = urgentOrder; return this; }
        public Builder boatClutch(boolean boatClutch) { this.boatClutch = boatClutch; return this; }
        public Builder diveDig(boolean diveDig) { this.diveDig = diveDig; return this; }
        public Builder brewing(boolean brewing) { this.brewing = brewing; return this; }
        public Builder netheriteUpgrade(boolean netheriteUpgrade) { this.netheriteUpgrade = netheriteUpgrade; return this; }
        public Builder diamondMine(boolean diamondMine) { this.diamondMine = diamondMine; return this; }
        public Builder huntFarther(boolean huntFarther) { this.huntFarther = huntFarther; return this; }
        public Builder lavaByEar(boolean lavaByEar) { this.lavaByEar = lavaByEar; return this; }
        public Builder selfExtinguish(boolean selfExtinguish) { this.selfExtinguish = selfExtinguish; return this; }
        public Builder drinkPotions(boolean drinkPotions) { this.drinkPotions = drinkPotions; return this; }
        public Builder shieldCover(boolean shieldCover) { this.shieldCover = shieldCover; return this; }
        public Builder ownShield(boolean ownShield) { this.ownShield = ownShield; return this; }
        public Builder returnSpareTools(boolean returnSpareTools) { this.returnSpareTools = returnSpareTools; return this; }
        public Builder columnDescent(boolean columnDescent) { this.columnDescent = columnDescent; return this; }
        public Builder critJump(boolean critJump) { this.critJump = critJump; return this; }
        public Builder swordSweep(boolean swordSweep) { this.swordSweep = swordSweep; return this; }
        public Builder bowDistance(boolean bowDistance) { this.bowDistance = bowDistance; return this; }
        public Builder playsByTheFire(boolean playsByTheFire) { this.playsByTheFire = playsByTheFire; return this; }
        public Builder underwaterBet(boolean underwaterBet) { this.underwaterBet = underwaterBet; return this; }
        public Builder guitarOnInsist(boolean guitarOnInsist) { this.guitarOnInsist = guitarOnInsist; return this; }
        public Builder newYear(boolean newYear) { this.newYear = newYear; return this; }
        public Builder livelyHabits(boolean livelyHabits) { this.livelyHabits = livelyHabits; return this; }
        public Builder replantSaplings(boolean replantSaplings) { this.replantSaplings = replantSaplings; return this; }
        public Builder rightToolForBlock(boolean rightToolForBlock) { this.rightToolForBlock = rightToolForBlock; return this; }
        public Builder sleep(boolean sleep) { this.sleep = sleep; return this; }
        public Builder sleepWithPlayer(boolean sleepWithPlayer) { this.sleepWithPlayer = sleepWithPlayer; return this; }
        public Builder fenceGates(boolean fenceGates) { this.fenceGates = fenceGates; return this; }
        public Builder buildWay(boolean buildWay) { this.buildWay = buildWay; return this; }
        public Builder ironDoors(boolean ironDoors) { this.ironDoors = ironDoors; return this; }
        public Builder roomEntry(boolean roomEntry) { this.roomEntry = roomEntry; return this; }
        public Builder makeRoom(boolean makeRoom) { this.makeRoom = makeRoom; return this; }
        public Builder highGround(boolean highGround) { this.highGround = highGround; return this; }
        public Builder creeperWall(boolean creeperWall) { this.creeperWall = creeperWall; return this; }
        public Builder dragonBlade(boolean dragonBlade) { this.dragonBlade = dragonBlade; return this; }
        public Builder dragonArrows(boolean dragonArrows) { this.dragonArrows = dragonArrows; return this; }
        public Builder crystalCages(boolean crystalCages) { this.crystalCages = crystalCages; return this; }
        public Builder crystalByHand(boolean crystalByHand) { this.crystalByHand = crystalByHand; return this; }
        public Builder findBuildings(boolean findBuildings) { this.findBuildings = findBuildings; return this; }
        public Builder leadToBuildings(boolean leadToBuildings) { this.leadToBuildings = leadToBuildings; return this; }
        public Builder lavaBridge(boolean lavaBridge) { this.lavaBridge = lavaBridge; return this; }
        public Builder digThrough(boolean digThrough) { this.digThrough = digThrough; return this; }
        public Builder deathRecoveryAttempts(int deathRecoveryAttempts) { this.deathRecoveryAttempts = deathRecoveryAttempts; return this; }
        public Builder deathRecoveryDeaths(int deathRecoveryDeaths) { this.deathRecoveryDeaths = deathRecoveryDeaths; return this; }

        public PreferencesSnapshot build() {
            return new PreferencesSnapshot(buildIdentity(), buildPets(), buildBuild(), buildVoice(), buildBehavior());
        }

        private Identity buildIdentity() {
            return new Identity(
                    companionName,
                    searchRadius,
                    chunkLoading,
                    autonomousSpeech,
                    murmurIntervalPercent,
                    caveExit,
                    playerDeathPlaces,
                    dreams,
                    dreamInterval,
                    activityOffers,
                    fishingLeisureMinutes,
                    longTermMemory,
                    portalRoad,
                    markers,
                    landscapeUnderstanding,
                    worldComments,
                    foeCall,
                    foeCallSeconds,
                    hitGrumble,
                    battleShouts,
                    dangerSense,
                    buildingCall);
        }

        private Pets buildPets() {
            return new Pets(
                    cat,
                    dog,
                    parrot,
                    horse,
                    petSearchRadius);
        }

        private Build buildBuild() {
            return new Build(
                    playerBlocks,
                    siteChest,
                    foundation,
                    makeGlass,
                    chestRadius,
                    penComfort,
                    penHerding);
        }

        private Voice buildVoice() {
            return new Voice(
                    shortMurmurs);
        }

        private Behavior buildBehavior() {
            return new Behavior(
                    chopHelp,
                    deathRecovery,
                    boatRide,
                    boatCrossing,
                    guardNearestToPlayer,
                    otherContainers,
                    playersChests,
                    tossSpare,
                    pickUpNearby,
                    pickUpRadius,
                    urgentOrder,
                    boatClutch,
                    diveDig,
                    brewing,
                    netheriteUpgrade,
                    diamondMine,
                    huntFarther,
                    lavaByEar,
                    selfExtinguish,
                    drinkPotions,
                    shieldCover,
                    ownShield,
                    returnSpareTools,
                    columnDescent,
                    critJump,
                    swordSweep,
                    bowDistance,
                    playsByTheFire,
                    underwaterBet,
                    guitarOnInsist,
                    newYear,
                    livelyHabits,
                    replantSaplings,
                    rightToolForBlock,
                    sleep,
                    sleepWithPlayer,
                    fenceGates,
                    buildWay,
                    ironDoors,
                    roomEntry,
                    makeRoom,
                    highGround,
                    creeperWall,
                    dragonBlade,
                    dragonArrows,
                    crystalCages,
                    crystalByHand,
                    findBuildings,
                    leadToBuildings,
                    lavaBridge,
                    digThrough,
                    deathRecoveryAttempts,
                    deathRecoveryDeaths);
        }
    }
}
