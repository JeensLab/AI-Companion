package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionIdentity;
import dev.aicompanion.inventory.CompanionMenu;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Parrot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.Level;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The player's persistent in-world companion. */
public final class CompanionEntity extends PathfinderMob implements Container {
    static final EntityDataAccessor<Optional<UUID>> DATA_OWNER = SynchedEntityData.defineId(
            CompanionEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    static final EntityDataAccessor<Boolean> DATA_FOLLOWING = SynchedEntityData.defineId(
            CompanionEntity.class, EntityDataSerializers.BOOLEAN);
    static final EntityDataAccessor<Boolean> DATA_PROTECTING = SynchedEntityData.defineId(
            CompanionEntity.class, EntityDataSerializers.BOOLEAN);
    static final EntityDataAccessor<Boolean> DATA_ROAMING = SynchedEntityData.defineId(
            CompanionEntity.class, EntityDataSerializers.BOOLEAN);
    static final EntityDataAccessor<Boolean> DATA_GATHERING_LOGS = SynchedEntityData.defineId(
            CompanionEntity.class, EntityDataSerializers.BOOLEAN);
    static final EntityDataAccessor<Integer> DATA_LOGS_REMAINING = SynchedEntityData.defineId(
            CompanionEntity.class, EntityDataSerializers.INT);
    static final EntityDataAccessor<String> DATA_LAST_TASK_RESULT = SynchedEntityData.defineId(
            CompanionEntity.class, EntityDataSerializers.STRING);
    static final EntityDataAccessor<String> DATA_INVENTORY_SUMMARY = SynchedEntityData.defineId(
            CompanionEntity.class, EntityDataSerializers.STRING);
    static final EntityDataAccessor<String> DATA_INVENTORY_AI = SynchedEntityData.defineId(
            CompanionEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> DATA_STORAGE_CHEST = SynchedEntityData.defineId(
            CompanionEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> DATA_PLACES = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> DATA_DEEDS = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> DATA_FURNACES = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> DATA_TRADERS = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> DATA_GOAL = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> DATA_ACTIVITY = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> DATA_MINING = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_ACTION = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> DATA_ACTION_UNTIL = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<ItemStack> DATA_ACTION_ITEM = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.ITEM_STACK);
    static final EntityDataAccessor<String> DATA_SOCIAL = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.STRING);
    static final EntityDataAccessor<Integer> DATA_SOCIAL_SERIAL = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.INT);
    static final EntityDataAccessor<Long> DATA_SOCIAL_TIME = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Boolean> DATA_AUTONOMY = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<String> DATA_SAY = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> DATA_SAY_SERIAL = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> DATA_SAMPLE_CRAFT_QUESTION = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Boolean> DATA_PET_LINE = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.BOOLEAN);
    static final EntityDataAccessor<Optional<BlockPos>> DATA_SHOULDER_RECORD = SynchedEntityData.defineId(
            CompanionEntity.class, EntityDataSerializers.OPTIONAL_BLOCK_POS);
    private static final EntityDataAccessor<Boolean> DATA_CAT_PRESENT = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_DOG_PRESENT = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_PARROT_PRESENT = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Long> DATA_CAT_QUESTION = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Long> DATA_DOG_QUESTION = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Long> DATA_PARROT_QUESTION = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Integer> DATA_PET_QUESTION_MODE = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> DATA_SAY_TIME = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.LONG);
    static final EntityDataAccessor<Integer> DATA_EXPRESSION = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.INT);
    static final EntityDataAccessor<Boolean> DATA_SOCIAL_SAFE = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.BOOLEAN);
    static final EntityDataAccessor<Boolean> DATA_FIGHTING = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.BOOLEAN);
    /** By the fire: standing, sitting with the guitar, or playing it (CompanionCampfire); drawn by CompanionRenderer. */
    static final EntityDataAccessor<Integer> DATA_CAMPFIRE = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.INT);
    /** The sound id of the tune he plays now, empty between tunes: the client plays it from this (client/CompanionCampfireAudio). */
    static final EntityDataAccessor<String> DATA_CAMPFIRE_TUNE = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.STRING);
    /** Counts tune starts, so the client restarts the recording even when the same one is asked for again. */
    static final EntityDataAccessor<Integer> DATA_CAMPFIRE_TUNE_START = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.INT);
    final dev.aicompanion.CompanionExpressionState expressions = new dev.aicompanion.CompanionExpressionState();
    boolean nearbySocialThreat;
    boolean nearbyExplosiveThreat;
    static final double LOG_INTERACTION_RANGE_SQR = 16.0D;
    /** How long the eyes stay on the player after he says something (CompanionGaze): three seconds. */
    static final int GAZE_TALK_TICKS = 60;
    /** How far the player's own gaze reaches him, and the cosine of the cone that counts as looking at him. */
    static final double GAZE_SEEN_COS = 0.94D;
    /** How close the player's body must be for the touch to count: the two bodies touch at about a block. */
    static final double GAZE_TOUCH_RANGE_SQR = 1.5D * 1.5D;
    /** How far away the player's own gaze still reaches him: ten blocks, no eye contact across the meadow (owner 29.10). */
    static final double GAZE_SEEN_RANGE_SQR = 10.0D * 10.0D;
    /** How fast the head turns to the player when he speaks to him. */
    static final float GAZE_TURN_YAW = 30.0F;
    static final float GAZE_TURN_PITCH = 30.0F;
    UUID ownerId;
    // Existing saves use 1 for the fish and bones kit. Version 2 also includes parrot seeds.
    boolean following = true;
    boolean protecting;
    boolean roaming;
    BlockPos roamOrigin;
    int searchRadius = 64;
    boolean gatheringLogs;
    boolean gatheringDirt;
    int logsRemaining;
    int requestedLogs;
    int woodTaskVersion;
    int dirtTaskVersion;
    boolean supportSoilTask;
    int savedWoodRequested;
    int savedWoodRemaining;
    boolean lastTaskSucceeded;
    int inventoryViewers;
    final NonNullList<ItemStack> companionInventory = NonNullList.withSize(27, ItemStack.EMPTY);
    final CompanionPillar temporaryPillar = new CompanionPillar(this);
    /** A floor across a gap (PATH7): laid of what he carries, taken back when he comes home. */
    final CompanionBridge temporaryBridge = new CompanionBridge(this);
    /** A stair down of his own soil (PATH7): for a drop below him where no walk and no column reach, taken back when he is up. */
    final CompanionDescent temporaryDescent = new CompanionDescent(this);
    final CompanionTreeDescent treeDescent = new CompanionTreeDescent(this);
    /** The dig through a wall of natural ground on the way (main's own): a setting of the player's, not saved. */
    final CompanionBlockBreaking digBreaking = new CompanionBlockBreaking(this);
    boolean digThroughOn = true;
    final CompanionWork work = new CompanionWork(this);
    final CompanionHorse horse = new CompanionHorse(work);
    private final CompanionFurnaceBatches batches = new CompanionFurnaceBatches(this);
    final CompanionGathering gathering = new CompanionGathering(this);
    final CompanionEquipment equipment = new CompanionEquipment(this);
    final CompanionPlacement placement = new CompanionPlacement(this);
    private final CompanionSwimming swimming = new CompanionSwimming(this);
    final CompanionCombat combat = new CompanionCombat(this);
    final CompanionArchery archery = new CompanionArchery(this);
    final CompanionEndCrystals endCrystals = new CompanionEndCrystals(this);
    final CompanionPortals portals = new CompanionPortals(this);
    /** The errand into the Nether: its record, and the crossing that keeps the work that walked in (CompanionErrand). */
    final CompanionErrand errand = new CompanionErrand(this);
    private final CompanionEating meals = new CompanionEating(this);
    private final CompanionBag bag = new CompanionBag(this);
    final CompanionBlockBreaking woodBreaking = new CompanionBlockBreaking(this);
    final CompanionBlockBreaking dirtBreaking = new CompanionBlockBreaking(this);
    final CompanionLoot loot = new CompanionLoot(this);
    public final CompanionDeathTrip deathTrip = new CompanionDeathTrip(this);
    private boolean deathRecovery = true;
    private boolean boatRideOn = true;
    private boolean boatCrossingOn = true;
    private boolean guardByPlayer = true;
    private boolean otherContainers = true;
    private boolean boatClutchOn = true;
    /** Whether he plays by the fire at all (the player's switch, on in old saves: CompanionEntityNbt). */
    private boolean playsByTheFire = true;
    private boolean replantOn = true;
    /** Whether he takes the tool that breaks a block best from his bag, or breaks with whatever is in his hand (issue #105). */
    private boolean rightToolOn = true;
    /** Whether a shut wooden fence gate on his route is opened, walked through and shut behind him (idea BDGLW, #105). */
    private boolean fenceGatesOn = true;
    /** Whether he builds a way up to a block no walk reaches (idea PATH7, #105): on unless the player turns it off. */
    private boolean buildWayOn = true;
    boolean highGroundOn = true; // a crowd of zombies is met from a column of his blocks (CompanionHighGround; the player's setting, not saved)
    boolean creeperWallOn = true; // a lit creeper he cannot run from under rock is walled out (CompanionCreeperWall; the player's setting, not saved)
    boolean lavaBridgeOn = true; // narrow lava on a route is bridged with his blocks (CompanionMoves.bridge; the player's setting, not saved)
    /** Whether «подбери» looks at the ground first, and how far around him (the player's setting, not saved). */
    private boolean pickUpNearby = true;
    private int pickUpRadius = 16;
    /** Whether named map markers work at all: recognition, remembering and walks (the player's setting, not saved). */
    private boolean markersEnabled = true;
    private int deathRecoveryAttempts = 5, deathRecoveryDeaths = 10;
    public final CompanionPlayersThings playersThings = new CompanionPlayersThings(this);
    final CompanionRecovery recovery = new CompanionRecovery(this);
    final CompanionCreeperGuard creeperGuard = new CompanionCreeperGuard(this);
    private final CompanionShieldDefense shieldDefense = new CompanionShieldDefense(this);
    final CompanionBreath breath = new CompanionBreath(this);
    final CompanionDragonBreath dragonBreath = new CompanionDragonBreath(this);
    final CompanionBoatRide boatRide = new CompanionBoatRide(this);
    final CompanionWaterBucket waterBucket = new CompanionWaterBucket(this);
    final CompanionBoatClutch boatClutch = new CompanionBoatClutch(this);
    /** The gate goal, so a gate he opened is shut when he leaves the world in the middle of it. */
    private final CompanionGateGoal gateGoal = new CompanionGateGoal(this);
    /** Saplings for the stumps of the trees he fells (RYVTB). */
    final CompanionReplant replant = new CompanionReplant(this);
    final CompanionWaterFill waterFill = new CompanionWaterFill(this);
    final CompanionTravel travel = new CompanionTravel(this);
    CompanionTravel travel() { return travel; }
    BlockPos movementIntent;
    boolean chunkLoading = true;
    boolean autonomousSpeech = true;
    private int murmurIntervalPercent = 100;
    String preferredWeapon = "";
    /** The player took his shield off his left hand: it stays in the bag until he is told to take it again. */
    boolean ownShieldOff;
    private net.minecraft.world.phys.Vec3 previousActivityPosition;
    private boolean activityMoved;
    BlockPos lastPlacedPosition;
    /** Game tick of that placement: the hint of «the chest I just set down» is good for a limited time only. */
    long lastPlacedTick;
    BlockPos lastPlacedPosition() { return lastPlacedPosition; }
    final CompanionSocial social = new CompanionSocial(this);
    final CompanionDiagnosticState diagnostics = new CompanionDiagnosticState(this);
    private final CompanionEntityNbt nbt = new CompanionEntityNbt(this);
    final CompanionPlaces places = new CompanionPlaces(this);
    public dev.aicompanion.terrain.LandmarkMemory landmarks() { return places.landmarks; }
    private final CompanionTraders traders = new CompanionTraders();
    public CompanionTraders traders() { return traders; }
    final CompanionDeeds deeds = new CompanionDeeds();
    final CompanionAutonomy autonomy = new CompanionAutonomy(this);
    final CompanionGoals goals = new CompanionGoals(this);
    public CompanionGoals goals() { return goals; }
    final CompanionParkedOrder parked = new CompanionParkedOrder(this);
    public boolean parkWork() { return parked.park(false); }
    /** {@code forPlan}: the dig is a step of a plan of several steps, put aside with the plan's rest for «продолжай» (CompanionParkedOrder). */
    public boolean parkWork(boolean forPlan) { return parked.park(forPlan); }
    /** Server thread: the mark a rest of a plan put aside later must still find (CompanionParkedOrder#epoch). */
    public long planDeferToken() { return parked.epoch(); }
    public void deferPlan(java.util.List<dev.aicompanion.client.PlannedAction> rest, long token) { parked.deferPlan(rest, token); }
    public java.util.List<dev.aicompanion.client.PlannedAction> takeDeferredPlan() { return parked.takePlan(); }
    /** Whether an urgent order of the player puts the dig aside (the setting); off, it stops the dig as before. */
    public boolean urgentOrder() { return parked.enabled(); }
    public void setUrgentOrder(boolean on) { parked.enable(on); }
    private final CompanionLighting lighting = new CompanionLighting(this);
    final CompanionCampfire campfire = new CompanionCampfire(this);
    final CompanionSleep sleep = new CompanionSleep(this);
    /** An evening by the fire with the guitar (CompanionCampfire). */
    public CompanionCampfire campfire() { return campfire; }
    /** Client and server: CompanionCampfire.STANDING, SITTING or PLAYING. */
    public int campfirePose() { return entityData.get(DATA_CAMPFIRE); }
    /** Client and server: the sound id of the tune playing now (aicompanion:guitar_builtin/…, aicompanion:guitar_folder/… or a vanilla minecraft:music…), or empty. */
    public String campfireTune() { return entityData.get(DATA_CAMPFIRE_TUNE); }
    /** Client and server: counts the tunes started, so a recording asked for again is started over, not left sounding. */
    public int campfireTuneStart() { return entityData.get(DATA_CAMPFIRE_TUNE_START); }
    void setCampfireTune(String soundId) {
        if (level().isClientSide) return;
        if (!soundId.isEmpty()) entityData.set(DATA_CAMPFIRE_TUNE_START, entityData.get(DATA_CAMPFIRE_TUNE_START) + 1);
        entityData.set(DATA_CAMPFIRE_TUNE, soundId);
    }
    /** Whether he plays by the fire at all — by himself or on «сыграй» (the player's switch in «Поведение», on in old saves). */
    public boolean playsByTheFire() { return playsByTheFire; }
    public void setPlaysByTheFire(boolean on) {
        playsByTheFire = on;
        // Turned off in the middle of an evening: the guitar goes away at once.
        if (!on) campfire.end("switch_off");
    }
    public CompanionLighting lighting() { return lighting; }
    /** «Порядок и запас»: deeds of his own while the player asks for nothing (CompanionAutonomy). */
    public CompanionAutonomy autonomy() { return autonomy; }
    public boolean ownShieldOff() { return ownShieldOff; }
    /** Client and server: the mode is on (for «Поведение» and the snapshot). */
    public boolean autonomyEnabled() { return level().isClientSide ? entityData.get(DATA_AUTONOMY) : autonomy.enabled(); }
    void syncAutonomy() { if (!level().isClientSide) entityData.set(DATA_AUTONOMY, autonomy.enabled()); }
    /** A rare autonomous notice, shown and voiced by the client. Routine progress stays in workStatus and the journal. */
    void autonomySay(String text) { autonomySay(text, true); }
    /** Ticks left of the eye contact he keeps while he says something (CompanionGaze). */
    private int gazeTalkTicks;

    /** He holds the player's eyes while he speaks; a bad bond gives none (the owner asked for this, 29.10). */
    public void gazeTalk() { if (!level().isClientSide) gazeTalkTicks = GAZE_TALK_TICKS; }

    /** The owner's bond score, or the base one when nobody is bound yet. */
    public int gazeBondScore() {
        ServerPlayer owner = getOwnerPlayer();
        if (owner == null || !(level() instanceof ServerLevel serverLevel)) return CompanionBond.BASE;
        CompanionBonds bonds = CompanionBonds.get(serverLevel.getServer());
        return bonds.knows(owner.getUUID()) ? bonds.bond(owner.getUUID()).score() : CompanionBond.BASE;
    }

    /** Whether his own work claims the eyes: the same busy set CompanionAutonomy.notNow uses for its deeds, plus a fight. */
    public boolean gazeBusy() {
        return getTarget() != null || hasActiveWorkOrder() || hasPendingLoot() || isSelfRescuing() || !canCollectItems();
    }

    /** Whether his idle gaze may settle on the player at all. */
    public boolean gazeLooksAtPlayer() { return CompanionGaze.looksAtPlayer(gazeBondScore()); }

    /** Whether he meets the player's eyes when spoken to or touched: an offended companion does not. */
    public boolean gazeMeetsEyes() { return CompanionGaze.meetsEyes(gazeBondScore()); }

    /** Not as the work status where it would replace the result of the last order (the status then keeps it, like CompanionRecovery). */
    void autonomySay(String text, boolean asStatus) {
        entityData.set(DATA_PET_LINE, false);
        entityData.set(DATA_SAY, text); entityData.set(DATA_SAY_SERIAL, entityData.get(DATA_SAY_SERIAL) + 1); entityData.set(DATA_SAY_TIME, level().getGameTime());
        gazeTalk();
        if (asStatus) workStatus(text);
    }
    void sampleCraftQuestion(long workId) { entityData.set(DATA_SAMPLE_CRAFT_QUESTION, workId); }
    public long sampleCraftQuestion() { return entityData.get(DATA_SAMPLE_CRAFT_QUESTION); }

    void petSay(String text) { autonomySay(text, false); entityData.set(DATA_PET_LINE, true); }
    public boolean isPetLine() { return entityData.get(DATA_PET_LINE); }
    void petQuestion(CompanionPet kind, long workId) { petQuestion(kind, workId, CompanionPet.Question.BAIT); }
    void petQuestion(CompanionPet kind, long workId, CompanionPet.Question question) {
        entityData.set(petQuestionData(kind), workId);
        entityData.set(DATA_PET_QUESTION_MODE, question.ordinal());
    }
    public long petQuestion(CompanionPet kind) { return entityData.get(petQuestionData(kind)); }
    public CompanionPet.Question petQuestionMode() { return CompanionPet.Question.values()[entityData.get(DATA_PET_QUESTION_MODE)]; }
    public boolean awaitsPetSearchPermission() { return petQuestionMode() == CompanionPet.Question.BAIT_PERMISSION; }
    private static EntityDataAccessor<Long> petQuestionData(CompanionPet kind) {
        return switch (kind) {
            case CAT -> DATA_CAT_QUESTION;
            case DOG -> DATA_DOG_QUESTION;
            case PARROT -> DATA_PARROT_QUESTION;
        };
    }
    void petPresent(CompanionPet kind, boolean present) { entityData.set(petPresentData(kind), present); }
    public boolean hasPet(CompanionPet kind) { return entityData.get(petPresentData(kind)); }
    private static EntityDataAccessor<Boolean> petPresentData(CompanionPet kind) {
        return switch (kind) {
            case CAT -> DATA_CAT_PRESENT;
            case DOG -> DATA_DOG_PRESENT;
            case PARROT -> DATA_PARROT_PRESENT;
        };
    }
    public void setPetEnabled(CompanionPet kind, boolean enabled) { work.pet(kind).setEnabled(enabled); }
    public void setHorseEnabled(boolean enabled) { horse.setEnabled(enabled); }
    public void setPetSearchRadius(int radius) {
        horse.setSearchRadius(radius);
        for (var kind : CompanionPet.values()) work.pet(kind).setSearchRadius(radius);
    }
    public String autonomyLine() { return entityData.get(DATA_SAY); }
    public int autonomyLineSerial() { return entityData.get(DATA_SAY_SERIAL); }
    public long autonomyLineTime() { return entityData.get(DATA_SAY_TIME); }
    /** Finish/cancel through the usual work path; autonomous mode suppresses following while at work. */
    void endAutonomousDeed() { finishFollowing(); }
    /** His own drops lying within this distance of a spot and not on the pickup list yet are taken up again. */
    int reclaimOwnDrops(BlockPos center, int radius) { int found = loot.reclaim(center, radius); if (found > 0) syncWorkState(); return found; }
    /** A block he set down himself (his chest, furnace, bench), as remembered. */
    boolean placedByMe(BlockPos pos) { return places.placedByCompanion(pos); }
    /** Blocks of this kind he set down himself, as remembered. */
    List<BlockPos> placedByMe(String block) { return places.placed(block); }
    /** Blocks of this kind he set down or saw, as remembered, in this dimension. */
    List<BlockPos> knownPlaces(String block) { return places.known(block); }
    /** While a deed of his own runs: only his own chests and furnaces, of the player's only an idle empty furnace. */
    boolean ownPlacesOnly() { return autonomy.running(); }
    /** Autonomous targets stay within the remembered work area. */
    boolean leashAllows(BlockPos pos) {
        if (!autonomy.running()) return true;
        var center = autonomy.center();
        double dx = pos.getX() - center.getX(), dz = pos.getZ() - center.getZ();
        return dx * dx + dz * dz <= (double) CompanionAutonomy.LEASH * CompanionAutonomy.LEASH;
    }
    /** The orders of the player wait for real work, not for a deed of his own (it ends at the order). */
    public boolean busyForOrders() { return (hasActiveWorkOrder() || isGatheringTask()) && !autonomy.running() && !sleep.preparingAutomatically(); }
    public String getPlacesForAi() { return level().isClientSide ? entityData.get(DATA_PLACES) : places.summary(); }
    public String getActivityForAi() {
        if (isSleeping()) return "спит";
        if (level().isClientSide) return entityData.get(DATA_ACTIVITY);
        return (recovery.active() ? "пытается выбраться" : temporaryPillar.isRecovering() ? "спускается с опоры" : getNavigation() instanceof CompanionNavigation nav && nav.digging() ? "пробивает проход"
                : work.isActive() ? work.currentDescription() : gatheringLogs ? "собирает дерево" : gatheringDirt ? "собирает " + gathering.ground.accusative()
                : protecting ? "режим охраны" : following ? "режим следования" : roaming ? "гуляет" : "ожидает")
                + "; позиция=" + blockPosition().toShortString() + "; за последнюю секунду=" + (activityMoved ? "перемещался" : "стоял")
                + "; маршрут=" + (getNavigation().isDone() ? "сейчас не выполняется" : "выполняется")
                + "; добыча=" + (isMiningAnimation() ? "есть анимация" : "нет анимации")
                + "; здоровье=" + Math.round(getHealth()) + "/" + Math.round(getMaxHealth())
                + (campfire.active() ? "; музыка=" + campfire.forAi() : "")
                + (inventoryViewers > 0 ? "; открыт инвентарь, действия приостановлены" : "")
                + "; самостоятельность=" + (!autonomy.enabled() ? "выкл." : autonomy.running() ? "вкл., сейчас своё дело без просьбы: " + autonomy.deedName()
                        : autonomy.held() ? "вкл., на паузе по приказу игрока" : "вкл., работает на месте")
                + (goals.state() == null ? "" : "; сохранённая цель=" + goals.status())
                + "; комментарий стадии=" + getLastTaskResult();
    }
    public String taskActivity() {
        if (getTarget() != null && getTarget().isAlive()) return "Сражается с «" + getTarget().getName().getString() + "»";
        if (recovery.active() || temporaryPillar.isRecovering()) return "Выбирается в безопасное место";
        if (work.isActive()) return work.taskDescription();
        return gatheringLogs ? "Собирает дерево · осталось " + logsRemaining
                : gatheringDirt ? "Собирает " + gathering.ground.accusative() + " · осталось " + logsRemaining
                : protecting ? "Охраняет тебя" : roaming ? "Осматривается" : following ? "Следует за тобой" : "Ожидает";
    }
    public void rememberPlaced(BlockPos pos) { places.remember(pos, true); refreshPlaces(); }
    void rememberObserved(BlockPos pos) { places.remember(pos, false); refreshPlaces(); }
    void refreshPlaces() { if (!level().isClientSide) entityData.set(DATA_PLACES, places.summary()); refreshDeeds(); }
    /** Recent finished deeds with their real outcome, oldest first («12 мин назад: не вышло — …»). */
    public String getDeedsForAi() { return level().isClientSide ? entityData.get(DATA_DEEDS) : deeds.summary(level().getGameTime()); }
    /** What his furnaces hold and how much is ready; empty when no batch is left. */
    public String getFurnacesForAi() { return level().isClientSide ? entityData.get(DATA_FURNACES) : batches.forAi(); }
    public String getTradersForAi() { return entityData.get(DATA_TRADERS); }
    /** The synced trader line, with the minutes since each sighting counted again. */
    void refreshTraders() { if (!level().isClientSide) entityData.set(DATA_TRADERS, traders.text(blockPosition(), level().dimension().location().toString(), level().getGameTime())); }
    /** The long goal as the model is told of it (set once a second on the server, so a client reads it unchanged); empty without a goal. */
    public String getGoalForAi() { return entityData.get(DATA_GOAL); }
    public int deedCount() { return deeds.size(); }
    void noteDeed(String message, boolean ok) {
        if (level().isClientSide) return;
        deeds.add(level().getGameTime(), (autonomy.running() ? "Сам, без просьбы: " : "") + message, ok); refreshDeeds();
        expressions.react(ok ? dev.aicompanion.CompanionExpression.PLEASED : dev.aicompanion.CompanionExpression.WORRIED, level().getGameTime(), 100);
        // Failure already has its short work notice. Do not generate a second, model-written apology about it.
        if (ok) social.observe("deed:success", "Настоящий итог моего дела: " + CompanionDeeds.clean(message));
        if (ok) CompanionHappeningEvents.sharedDeed(this);
    }
    private void refreshDeeds() { if (!level().isClientSide) entityData.set(DATA_DEEDS, deeds.summary(level().getGameTime())); }
    java.util.List<BlockPos> knownCraftingTables() { places.discoverTables(); refreshPlaces(); return places.tables(true); }
    boolean hasKnownCraftingTable() { return !places.tables(false).isEmpty(); }
    /** When each item was last crafted. A request repeated while the first answer was slow must not make a second tool. */
    final java.util.Map<String, Long> madeAt = new java.util.HashMap<>();
    static final long REPEAT_WINDOW = 20 * 120;
    /** A single tool or armour piece that was just made and is still carried: a repeat of the same order is not a new one. */
    public CompanionActionResult alreadyMade(String itemId) {
        var id = ResourceLocation.tryParse(itemId);
        if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) return null;
        var item = BuiltInRegistries.ITEM.get(id);
        if (new ItemStack(item).getMaxStackSize() != 1) return null;
        long at = madeAt.getOrDefault(itemId, Long.MIN_VALUE / 2);
        if (level().getGameTime() - at > REPEAT_WINDOW) return null;
        boolean carried = getMainHandItem().is(item) || getOffhandItem().is(item);
        for (ItemStack stack : companionInventory) carried |= stack.is(item);
        if (!carried) return null;
        return recordActionResult(CompanionActionResult.ok("«" + new ItemStack(item).getHoverName().getString()
                + "» я только что сделал, она у меня. Ещё одну не делаю — если нужна вторая, попроси отдельно чуть позже."));
    }
    /** Benches set down away from the base during work; the work order picks them up again. Not saved: a reload leaves them standing. */
    final java.util.List<BlockPos> fieldBenches = new java.util.ArrayList<>();
    BlockPos takeFieldBenchNear(double blocks) {
        fieldBenches.removeIf(pos -> !level().hasChunkAt(pos) || !level().getBlockState(pos).is(Blocks.CRAFTING_TABLE));
        for (BlockPos pos : fieldBenches) if (pos.distSqr(blockPosition()) <= blocks * blocks) { fieldBenches.remove(pos); return pos; }
        return null;
    }
    /** Set by a work order whose remembered bench could not be reached on foot; never saved. */
    boolean newBenchAllowed;
    void allowNewBench(boolean allowed) { newBenchAllowed = allowed; }
    boolean hasKnownCraftingTableWithin(int blocks) {
        return places.tables(false).stream().anyMatch(pos -> pos.distSqr(blockPosition()) <= (double) blocks * blocks);
    }

    public void diagnosticBind(String trace) { diagnostics.bind(trace); }
    public String diagnosticTrace() { return diagnostics.trace(); }
    public void diagnosticSnapshot(String event) { if (dev.aicompanion.CompanionDiagnostics.enabled()) diagnostics.snapshot(event); }
    String diagnosticState() { return diagnostics.diagnosticState(); }
    net.minecraft.world.entity.ai.goal.GoalSelector goalSelector() { return goalSelector; }

    /** The game's ground navigation with the companion's own route search (CompanionNavigation). */
    @Override protected net.minecraft.world.entity.ai.navigation.PathNavigation createNavigation(Level level) {
        // Every path is built by our own search (CompanionSearch.BUDGET cells), not the game's. Marathon 23.10: the coal down in the
        // cave, 45 steps by its narrow way, was «out of reach» from the meadow above — the search spent its cells on the meadow first.
        return new CompanionNavigation(this, level);
    }

    public CompanionEntity(EntityType<? extends CompanionEntity> type, Level level) {
        super(type, level);
        this.setCustomName(Component.literal(CompanionIdentity.DEFAULT_NAME));
        this.setCustomNameVisible(true);
        this.setPersistenceRequired();
        this.setCanPickUpLoot(false);
        this.moveControl = new CompanionSwimming.SwimmingMoveControl(this);
        if (getNavigation() instanceof net.minecraft.world.entity.ai.navigation.GroundPathNavigation ground) ground.setCanOpenDoors(true);
        // Water like a player: wading and swimming are slower, not something to avoid at eight times the cost, and a shore is no
        // danger (marathon 23.10, «берег»: back from the island the route over the sandbar did not fit into one search at the
        // game's price of water, and the part of it that came out led him off into the sea).
        setPathfindingMalus(net.minecraft.world.level.pathfinder.PathType.WATER, 2.0F);
        setPathfindingMalus(net.minecraft.world.level.pathfinder.PathType.WATER_BORDER, 0.0F);
        // The cell over powder snow is floor to the game (its trap for mobs): he sinks there and freezes, so it is never his way.
        setPathfindingMalus(net.minecraft.world.level.pathfinder.PathType.DANGER_POWDER_SNOW, -1.0F);
        // Ahead of the goals at 0 that hold the move flag (the creeper guard, breath, the dragon's breath): lava is the one thing none of them may keep him in.
        this.goalSelector.addGoal(-1, new CompanionLavaExit(this));
        this.goalSelector.addGoal(0, new CompanionSleep.HoldPose(this));
        this.goalSelector.addGoal(0, new CompanionSwimming.WadingFloatGoal(this));
        this.goalSelector.addGoal(0, new net.minecraft.world.entity.ai.goal.OpenDoorGoal(this, true));
        this.goalSelector.addGoal(0, this.gateGoal);
        this.goalSelector.addGoal(0, new CompanionCreeperGuard.GuardGoal(this));
        this.goalSelector.addGoal(1, new CompanionEntityGoals.RecoverSupportsGoal(this));
        this.goalSelector.addGoal(1, treeDescent);
        this.goalSelector.addGoal(1, new CompanionEntityGoals.RecoverRouteGoal(this));
        CompanionWaterBucket.addGoals(this, this.goalSelector);
        this.goalSelector.addGoal(1, new CompanionBoatClutch.BreakGoal(this));
        this.goalSelector.addGoal(1, new CompanionEntityGoals.RecoverBelongingsGoal(this));
        this.goalSelector.addGoal(1, new CompanionHighGround(this));
        this.goalSelector.addGoal(0, new CompanionEntityGoals.BreatheGoal(this));
        this.goalSelector.addGoal(0, new CompanionEntityGoals.DragonBreathGoal(this));
        this.goalSelector.addGoal(1, new CompanionWaterExit(this));
        this.goalSelector.addGoal(2, new CompanionArchery.BowAttackGoal(this));
        this.goalSelector.addGoal(2, new CompanionCombat.PlayerPaceAttackGoal(this));
        this.goalSelector.addGoal(2, new CompanionEntityGoals.PickupLootGoal(this));
        this.goalSelector.addGoal(3, new CompanionEndCrystals.CrystalGoal(this));
        this.goalSelector.addGoal(3, new CompanionPortals.FollowThroughPortalGoal(this));
        this.goalSelector.addGoal(3, new CompanionGatherGoals.GatherLogsGoal(this));
        this.goalSelector.addGoal(3, new CompanionDigGoal(this));
        this.goalSelector.addGoal(3, new CompanionEntityGoals.WorkGoal(this));
        this.goalSelector.addGoal(3, new CompanionWaterFill.RefillGoal(this));
        this.goalSelector.addGoal(3, new CompanionCampfire.SitGoal(this));
        this.goalSelector.addGoal(4, new CompanionEntityGoals.FollowPlayerGoal(this));
        this.goalSelector.addGoal(4, new CompanionEntityGoals.RoamGoal(this));
        this.goalSelector.addGoal(5, new LookAtPlayerGoal(this, ServerPlayer.class, 8.0F) {
            // The owner asked (29.10): the eyes are on him while the bond is warm, and a bad one takes the gaze away (CompanionGaze).
            @Override public boolean canUse() { return gazeLooksAtPlayer() && super.canUse(); }
            @Override public boolean canContinueToUse() { return gazeLooksAtPlayer() && super.canContinueToUse(); }
        });
        this.goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.65D) {
            @Override public boolean canUse() { return following && !protecting && !autonomy.staysAtWork() && inventoryViewers == 0 && super.canUse(); }
            @Override public boolean canContinueToUse() { return !autonomy.staysAtWork() && super.canContinueToUse(); }
            @Override protected net.minecraft.world.phys.Vec3 getPosition() {
                var position = super.getPosition();
                var owner = getOwnerPlayer();
                return position != null && owner != null && position.distanceToSqr(owner.position()) <= 64 ? position : null;
            }
        });
        this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));
        // Review 22.10, В1: vanilla «hit back whoever hurt me» also hit back the player after a stray blow.
        this.targetSelector.addGoal(1, new HurtByTargetGoal(this) {
            @Override public boolean canUse() { return super.canUse() && fairTarget(getLastHurtByMob(), true); }
        });
        this.targetSelector.addGoal(1, new CompanionCombat.OwnerDefenseGoal(this));
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, net.minecraft.world.entity.Mob.class, 10,
                true, false, target -> protecting ? (!guardByPlayer || work.isHunting()) && combat.isThreateningOwner(target) : combat.comesForOwner(target)));
        this.targetSelector.addGoal(2, combat.guardWatch);
        // Who flies is out of the blade's reach: only with a bow (ghasts, phantoms).
        this.targetSelector.addGoal(2, new CompanionArchery.FlierTargetGoal(this));
    }

    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand == InteractionHand.MAIN_HAND && player.getUUID().equals(getOwnerId())) {
            if (!level().isClientSide && player instanceof ServerPlayer serverPlayer) {
                serverPlayer.openMenu(new SimpleMenuProvider((containerId, inventory, ignored) ->
                        new CompanionMenu(containerId, inventory, this), Component.literal("Компаньон")), buffer -> buffer.writeVarInt(getId()));
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        return super.mobInteract(player, hand);
    }

    @Override public int getContainerSize() { return companionInventory.size(); }
    @Override public boolean isEmpty() { return companionInventory.stream().allMatch(ItemStack::isEmpty); }
    @Override public ItemStack getItem(int slot) { return companionInventory.get(slot); }
    @Override public ItemStack removeItem(int slot, int amount) {
        ItemStack stack = ContainerHelper.removeItem(companionInventory, slot, amount);
        if (!stack.isEmpty()) setChanged();
        return stack;
    }
    @Override public ItemStack removeItemNoUpdate(int slot) {
        ItemStack stack = ContainerHelper.takeItem(companionInventory, slot);
        if (!stack.isEmpty()) setChanged();
        return stack;
    }
    @Override public void setItem(int slot, ItemStack stack) {
        companionInventory.set(slot, stack);
        if (stack.getCount() > getMaxStackSize()) stack.setCount(getMaxStackSize());
        setChanged();
    }
    @Override public void setChanged() { refreshInventorySummary(); }
    @Override public boolean stillValid(Player player) {
        return isAlive() && player.getUUID().equals(getOwnerId()) && player.distanceToSqr(this) < 64.0D;
    }
    @Override public void clearContent() { companionInventory.clear(); setChanged(); }
    @Override public void startOpen(Player player) { if (!level().isClientSide) { inventoryViewers++; getNavigation().stop(); } }
    @Override public void stopOpen(Player player) { if (!level().isClientSide) inventoryViewers = Math.max(0, inventoryViewers - 1); }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_OWNER, Optional.empty());
        builder.define(DATA_FOLLOWING, true);
        builder.define(DATA_PROTECTING, false);
        builder.define(DATA_ROAMING, false);
        builder.define(DATA_GATHERING_LOGS, false);
        builder.define(DATA_LOGS_REMAINING, 0);
        builder.define(DATA_LAST_TASK_RESULT, "");
        builder.define(DATA_INVENTORY_SUMMARY, "пусто");
        builder.define(DATA_INVENTORY_AI, "пусто");
        builder.define(DATA_STORAGE_CHEST, "пока не использовал");
        builder.define(DATA_PLACES, "известных рабочих мест нет");
        builder.define(DATA_DEEDS, "пока нет");
        builder.define(DATA_FURNACES, "");
        builder.define(DATA_GOAL, ""); builder.define(DATA_TRADERS, "");
        builder.define(DATA_ACTIVITY, "состояние ещё не обновлено");
        builder.define(DATA_MINING, false);
        builder.define(DATA_ACTION, 0); builder.define(DATA_ACTION_UNTIL, 0L); builder.define(DATA_ACTION_ITEM, ItemStack.EMPTY);
        builder.define(DATA_SOCIAL, ""); builder.define(DATA_SOCIAL_SERIAL, 0); builder.define(DATA_SOCIAL_TIME, 0L);
        builder.define(DATA_AUTONOMY, false); builder.define(DATA_SAY, ""); builder.define(DATA_SAY_SERIAL, 0); builder.define(DATA_SAY_TIME, 0L);
        builder.define(DATA_SAMPLE_CRAFT_QUESTION, 0L);
        builder.define(DATA_PET_LINE, false);
        builder.define(DATA_SHOULDER_RECORD, Optional.empty());
        builder.define(DATA_CAT_PRESENT, false); builder.define(DATA_CAT_QUESTION, 0L);
        builder.define(DATA_DOG_PRESENT, false); builder.define(DATA_DOG_QUESTION, 0L);
        builder.define(DATA_PARROT_PRESENT, false); builder.define(DATA_PARROT_QUESTION, 0L);
        builder.define(DATA_PET_QUESTION_MODE, CompanionPet.Question.BAIT.ordinal());
        builder.define(DATA_EXPRESSION, 0); builder.define(DATA_SOCIAL_SAFE, false); builder.define(DATA_FIGHTING, false);
        builder.define(DATA_CAMPFIRE, CompanionCampfire.STANDING); builder.define(DATA_CAMPFIRE_TUNE, "");
        builder.define(DATA_CAMPFIRE_TUNE_START, 0);
    }

    @Override public LivingEntity getControllingPassenger() {
        return getFirstPassenger() instanceof Parrot ? null : super.getControllingPassenger();
    }

    @Override protected Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions dimensions, float scale) {
        return passenger instanceof Parrot ? CompanionParrotShoulder.offset(this, scale)
                : super.getPassengerAttachmentPoint(passenger, dimensions, scale);
    }

    @Override public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        Vec3 safe = passenger instanceof Parrot bird ? CompanionParrotShoulder.safeDismount(this, bird) : null;
        return safe != null ? safe : super.getDismountLocationForPassenger(passenger);
    }

    @Override protected void positionRider(Entity passenger, Entity.MoveFunction move) {
        BlockPos previous = passenger.blockPosition();
        super.positionRider(passenger, move);
        if (passenger instanceof Parrot bird) CompanionParrotShoulder.positioned(this, bird, previous);
    }

    @Override protected void removePassenger(Entity passenger) {
        super.removePassenger(passenger);
        if (passenger instanceof Parrot bird && !level().isClientSide) CompanionParrotShoulder.dismounted(this, bird);
    }

    public static void createAttributes(net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent event) {
        event.put(AICompanionMod.COMPANION.get(), createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.316D)
                .add(Attributes.FOLLOW_RANGE, 128.0D)
                .add(Attributes.ATTACK_DAMAGE, 1.0D)
                .add(Attributes.ATTACK_KNOCKBACK, 0.0D)
                .build());
    }

    /**
     * Client only: whether his owner wants him outlined through walls right now (set by the client marker, CompanionMarker).
     * The server never asks it, so nothing is synced and nobody else sees the outline.
     */
    public static java.util.function.Predicate<CompanionEntity> clientOutline = companion -> false;
    @Override public boolean isCurrentlyGlowing() { return super.isCurrentlyGlowing() || level().isClientSide && clientOutline.test(this); }
    @Override public int getTeamColor() { return level().isClientSide && getTeam() == null && clientOutline.test(this) ? 0xFFD54A : super.getTeamColor(); }

    public UUID getOwnerId() {
        return entityData.get(DATA_OWNER).orElse(ownerId);
    }

    public void setOwnerId(UUID ownerId) {
        this.ownerId = ownerId;
        entityData.set(DATA_OWNER, Optional.ofNullable(ownerId));
    }

    public void setCompanionName(String name) {
        String cleaned = CompanionIdentity.cleanName(name);
        if (getCustomName() == null || !cleaned.equals(getCustomName().getString())) setCustomName(Component.literal(cleaned));
    }

    /** Farthest search for resources (23.10: raised from 96 now that far targets are walked to in legs, CompanionTravel). */
    public static final int MAX_SEARCH_RADIUS = 128;
    public int getSearchRadius() { return searchRadius; }
    public void setSearchRadius(int radius) {
        searchRadius = Math.max(16, Math.min(MAX_SEARCH_RADIUS, radius));
        var range = getAttribute(Attributes.FOLLOW_RANGE);
        if (range != null && range.getBaseValue() != searchRadius + 16) range.setBaseValue(searchRadius + 16);
    }

    public boolean isRoaming() { return entityData.get(DATA_ROAMING); }
    public void startRoaming() {
        setFollowing(false);
        roaming = true;
        roamOrigin = blockPosition();
        entityData.set(DATA_ROAMING, true);
    }

    public boolean isFollowing() {
        return entityData.get(DATA_FOLLOWING);
    }

    public void setFollowing(boolean following) {
        // Following resumes pickup; «стой» still stops movement and pickup until the next real order.
        setFollowing(following, following);
        if (following) loot.resumeCollection();
    }
    private void setFollowing(boolean following, boolean keepHarvest) {
        sleep.wake();
        if (!following) horse.dismount();
        woodBreaking.reset(); dirtBreaking.reset();
        recovery.cancel(); movementIntent = null;
        supportSoilTask = false;
        work.cancel(); // first: its end lets the held stone fall, and the pickup stopped below must not take it up again
        if (!keepHarvest) loot.cancel();
        temporaryPillar.requestCleanup();
        temporaryBridge.requestCleanup();
        temporaryDescent.requestCleanup();
        roaming = false;
        entityData.set(DATA_ROAMING, false);
        this.following = following;
        entityData.set(DATA_FOLLOWING, following);
        gatheringLogs = false;
        gatheringDirt = false;
        logsRemaining = 0;
        entityData.set(DATA_GATHERING_LOGS, temporaryPillar.isRecovering());
        entityData.set(DATA_LOGS_REMAINING, 0);
        protecting = false;
        entityData.set(DATA_PROTECTING, false);
        setTarget(null);
        getNavigation().stop();
    }

    public boolean isProtecting() {
        return entityData.get(DATA_PROTECTING);
    }

    public void setProtecting(boolean protecting) {
        woodBreaking.reset(); dirtBreaking.reset(); loot.cancel(); recovery.cancel(); movementIntent = null;
        supportSoilTask = false;
        work.cancel();
        temporaryPillar.requestCleanup();
        temporaryBridge.requestCleanup();
        roaming = false;
        entityData.set(DATA_ROAMING, false);
        this.protecting = protecting;
        entityData.set(DATA_PROTECTING, protecting);
        if (protecting) {
            following = false;
            entityData.set(DATA_FOLLOWING, false);
            gatheringLogs = false;
            gatheringDirt = false;
            logsRemaining = 0;
            entityData.set(DATA_GATHERING_LOGS, temporaryPillar.isRecovering());
            entityData.set(DATA_LOGS_REMAINING, 0);
            getNavigation().stop();
        } else {
            setFollowing(true);
        }
        setTarget(null);
    }

    public boolean isGatheringLogs() {
        return entityData.get(DATA_GATHERING_LOGS);
    }

    public boolean isGatheringTask() { return isGatheringLogs(); }

    public int getTemporarySupportCount() { return temporaryPillar.supportCount(); }
    /** The column of his own soil, for a check that watches it climb (the GameTest of the feet under it). */
    public CompanionPillar temporaryPillar() { return temporaryPillar; }
    public boolean isRecoveringSupports() { return temporaryPillar.isRecovering(); }
    /** Read only, for the GameTest observer: the cells of his own floor across a gap, and its way back. */
    public int getTemporaryBridgeCount() { return temporaryBridge.supportCount(); }
    public boolean isRecoveringBridge() { return temporaryBridge.isRecovering(); }
    /** Read only, for the GameTest observer: the cells of his stair down, and its way back. */
    public int getTemporaryDescentCount() { return temporaryDescent.supportCount(); }
    public boolean isRecoveringDescent() { return temporaryDescent.isRecovering(); }
    public java.util.List<BlockPos> temporaryDescentCells() { return temporaryDescent.cells(); }

    public boolean isWorking() { return work.isActive(); }
    /** Read only, for the GameTest observer: a self-rescue running, the work's job/phase, and a visible action in hand. */
    public boolean isSelfRescuing() { return recovery.active(); }
    /** The damage a landing after this fall does him before his protection, by the game's own count (CompanionWaterBucket). */
    int fallDamage(float distance, float times) { return calculateFallDamage(distance, times); }
    /** Read only: his own drops still to pick up (after «стоп» too: nothing of his is left lying). */
    public boolean isCollectingDrops() { return loot.hasPending(); }
    public String workPhase() { return work.watchPhase(); }
    /** Read only, for the GameTest observer: the hands a stack is held in while the bag has no cell for a craft. */
    public java.util.List<String> heldStackHands() { return work.items.heldHands(); }
    /** Read only, for the GameTest observer: the block a grid craft left in the 3×3 grid for lack of a bag cell. */
    public ItemStack gridBlockInGrid() { return work.items.gridBlock(); }
    /** The work's own step, for the GameTest observer: one stack into a free hand while the bag has no cell for a craft. */
    public boolean holdOneStackInHand() { return work.items.holdOneStack(java.util.Set.of()); }
    /** The work's own craft step, for the GameTest observer: a stack into a hand only after the bag said it has no cell. */
    public CompanionActionResult craftHoldingIfTheBagIsFull(String itemId, int count) { return work.items.craftFromBagMakingRoom(itemId, count); }
    public String watchDetail() { return diagnosticState(); }
    public boolean isVisiblyBusy() { return isSwingingAtBlock() || digBreaking.swinging() || isMiningAnimation() || actionAnimation() != 0 || eatTicks > 0 || temporaryPillar.isActive() || temporaryPillar.isRecovering()
            || temporaryBridge.isActive() || temporaryBridge.isRecovering() || temporaryDescent.isActive() || temporaryDescent.isRecovering(); }
    public void enableProtectionForWork() { protecting = true; entityData.set(DATA_PROTECTING, true); }
    public long activeWorkId() { return work.activeTaskId(); }
    public CompanionFurnaceBatches batches() { return batches; }
    /** Lets the long smelt of this work be handed to a furnace batch instead of standing at the furnaces. */
    public void markParkable(long workId) { batches.markParkable(workId); }
    /** The same for a deed of his own: what it leaves in the furnaces is an orphan batch. */
    public void markDeedParkable(long workId) { batches.markDeedParkable(workId); }
    public CompanionFurnaceBatches.State batchState(long id) { return batches.state(id); }
    public String releaseBatch(long id) { return batches.release(id); }
    public CompanionActionResult workResult(long id) { return work.taskResult(id); }
    public boolean hasActiveWorkOrder() {
        return gatheringLogs || gatheringDirt || work.isActive() || temporaryPillar.isActive() || temporaryPillar.isRecovering()
                || temporaryBridge.isActive() || temporaryBridge.isRecovering() || temporaryDescent.isActive() || temporaryDescent.isRecovering();
    }
    boolean isGatheringWoodForWork() { return gatheringLogs || supportSoilTask || temporaryPillar.isRecovering() || temporaryBridge.isRecovering(); }
    boolean canWorkNow() { return inventoryViewers == 0 && !temporaryPillar.isRecovering() && !temporaryBridge.isRecovering() && !temporaryDescent.isRecovering(); }
    void syncWorkState() { entityData.set(DATA_GATHERING_LOGS, gatheringLogs || gatheringDirt || temporaryPillar.isRecovering() || temporaryBridge.isRecovering() || temporaryDescent.isRecovering() || work.isActive() || loot.hasPending() || recovery.active()); }
    public boolean isMiningAnimation() { return entityData.get(DATA_MINING); }
    void miningAnimation(boolean value) { entityData.set(DATA_MINING, value); }
    public int actionAnimation() { return level().getGameTime() < entityData.get(DATA_ACTION_UNTIL) ? entityData.get(DATA_ACTION) : 0; }
    public ItemStack actionItem() { return actionAnimation() == 0 ? ItemStack.EMPTY : entityData.get(DATA_ACTION_ITEM); }
    public void animateAction(int kind, BlockPos point, ItemStack item) {
        if (level().isClientSide) return;
        entityData.set(DATA_ACTION, kind); entityData.set(DATA_ACTION_UNTIL, level().getGameTime() + (kind == 2 ? 16 : 10));
        entityData.set(DATA_ACTION_ITEM, item.isEmpty() ? ItemStack.EMPTY : item.copyWithCount(1));
        getLookControl().setLookAt(point.getX() + .5, point.getY() + .5, point.getZ() + .5);
        swing(InteractionHand.MAIN_HAND);
    }
    public boolean loadsChunks() { return chunkLoading; }
    public boolean talksOnOwn() { return autonomousSpeech; }
    private boolean conversationAvailable = true;
    public void setConversationAvailable(boolean available) { conversationAvailable = available; }
    boolean conversationAvailable() { return conversationAvailable; }
    public dev.aicompanion.CompanionExpression expression() { return dev.aicompanion.CompanionExpression.fromId(entityData.get(DATA_EXPRESSION)); }
    public boolean sociallySafe() { return social.sociallySafe(); }
    /** A fight with monsters at him or at the player: no talk then («Помолчи, я тут занят мобом»). Synced to the client. */
    public boolean fighting() { return entityData.get(DATA_FIGHTING); }
    public void reactToSpeech(String text) { social.reactToSpeech(text); }
    public void setLifestyle(boolean chunks, boolean speech) { chunkLoading = chunks; autonomousSpeech = speech; }
    /** Pushed from the client settings, not saved: the next sync restores it after a load. */
    public int murmurIntervalPercent() { return murmurIntervalPercent; }
    public void setMurmurIntervalPercent(int percent) { murmurIntervalPercent = percent; }
    /** Whether he goes back for his own things after a death (the player can turn it off in the settings). */
    public boolean deathRecovery() { return deathRecovery; }
    public void setDeathRecovery(boolean on) { deathRecovery = on; }
    /** Whether the guard order picks the monster nearest to the player (the player can turn it off: then, as before, the nearest to him). */
    public boolean guardByPlayer() { return guardByPlayer; }
    public void setGuardByPlayer(boolean on) { guardByPlayer = on; }
    /** Whether he works with barrels, shulker boxes, furnaces, hoppers and dispensers, not only chests (the player can turn it off in the settings). */
    public boolean otherContainers() { return otherContainers; }
    public void setOtherContainers(boolean on) { otherContainers = on; }
    /** Whether he gets into the player's boat and out of it with the player (the player can turn it off in the settings). */
    public boolean boatRide() { return boatRideOn; }
    /** Whether a wall of natural ground on his way is dug through (main's own setting, not saved). */
    public void setDigThrough(boolean on) { digThroughOn = on; }
    public boolean digThrough() { return digThroughOn; }
    public void setBoatRide(boolean on) { boatRideOn = on; }

    public boolean boatCrossing() { return boatCrossingOn; }
    public void setBoatCrossing(boolean on) {
        boatCrossingOn = on;
        if (!on && work.rowing != null) work.finish(CompanionActionResult.cancelled("Самостоятельная переправа выключена. Остановился."));
    }
    /** Whether a hurtful fall the bucket does not catch is caught in a boat from his bag (the player can turn it off in the settings). */
    public boolean boatClutch() { return boatClutchOn; }
    public void setBoatClutch(boolean on) { boatClutchOn = on; }
    /** Whether a tree he felled gets a sapling of its wood back on the stump from his bag (the player can turn it off in the settings). */
    public boolean replantSaplings() { return replantOn; }
    public void setReplantSaplings(boolean on) { replantOn = on; }
    /** Whether he takes the right tool for a block from his bag instead of breaking it with whatever is in his hand. */
    public boolean rightToolForBlock() { return rightToolOn; }
    public void setRightToolForBlock(boolean on) { rightToolOn = on; }
    /** Whether a shut wooden fence gate on his route is opened, walked through and shut behind him (the player can turn it off in the settings). */
    public boolean fenceGates() { return fenceGatesOn; }
    public void setFenceGates(boolean on) { fenceGatesOn = on; }
    public void setHighGround(boolean on) { highGroundOn = on; }
    public void setCreeperWall(boolean on) { creeperWallOn = on; }
    public void setLavaBridge(boolean on) { lavaBridgeOn = on; }
    public void setExtinguish(boolean on) { waterBucket.extinguishOn = on; }
    public void setOwnShield(boolean on) { equipment.ownShieldOn = on; }
    public void setColumnDescent(boolean on) { treeDescent.columnOn = on; }
    /** A shut gate in the cell he stands in, opened before the game's movement control reads its 1.5-high shape as a step. */
    boolean openGateUnder() { return gateGoal.openUnder(); }
    /** Whether he builds a way up to a block no walk reaches (the player can turn it off in the settings). */
    public boolean buildWay() { return buildWayOn; }
    public void setBuildWay(boolean on) {
        // The way is on again: the drops given up for want of it are looked at once more (a bridge or a column may reach them now).
        if (on && !buildWayOn) loot.beginCollection();
        buildWayOn = on;
    }
    /** Whether «подбери» takes what lies on the ground around him, and how far the scan goes (the player's setting). */
    public boolean pickUpNearby() { return pickUpNearby; }
    public int pickUpRadius() { return pickUpRadius; }
    public void setPickUpNearby(boolean on, int radius) { pickUpNearby = on; pickUpRadius = Math.clamp(radius, CompanionPickUp.MIN_RADIUS, CompanionPickUp.MAX_RADIUS); }
    /** Whether named map markers work at all (the player's setting): recognition, remembering and walks. */
    public boolean markersEnabled() { return markersEnabled; }
    public void setMarkersEnabled(boolean on) { markersEnabled = on; }
    public int deathRecoveryAttempts() { return deathRecoveryAttempts; }
    public int deathRecoveryDeaths() { return deathRecoveryDeaths; }
    public void setDeathRecoveryLimits(int attempts, int deaths) { deathRecoveryAttempts = attempts; deathRecoveryDeaths = deaths; }
    public String socialObservation() { return social.socialObservation(); }
    public int socialSequence() { return social.socialSequence(); }
    public long socialTime() { return social.socialTime(); }
    void socialEvent(String fact) { social.socialEvent(fact); }
    public void observeEvent(String key, String fact) { social.observe(key, fact); }
    void finishFollowing() { setFollowing(true, true); loot.resumeCollection(); syncWorkState(); }
    boolean canCollectItems() { return inventoryViewers == 0; }
    /** Like a player, finish the block under the axe before walking off to a drop; walking away would reset its cracks. */
    boolean isSwingingAtBlock() { return woodBreaking.swinging() || dirtBreaking.swinging() || work.swinging(); }
    public int abandonedWoodSwings() { return woodBreaking.abandoned(); }
    public boolean hasPendingLoot() { return loot.hasPending(); }
    /** What an animal or monster he killed drops is his to pick up, like his harvest (public for the GameTests that lay a drop). */
    public void claimDrops(java.util.Collection<net.minecraft.world.entity.item.ItemEntity> drops) { loot.claim(drops); }
    void storeLoot(ItemStack offered) { storeInCompanionInventory(offered); refreshInventorySummary(); }
    void dropHarvest(BlockPos pos, List<ItemStack> drops) {
        dev.aicompanion.CompanionDiagnostics.event(diagnostics.trace(), "harvest_dropped", "entity", getUUID(), "position", pos,
                "drops", drops.stream().map(stack -> BuiltInRegistries.ITEM.getKey(stack.getItem()) + " x" + stack.getCount()).toList());
        loot.drop(pos, drops);
    }
    /** Our drops given up as out of reach get another round of pickup attempts (the terrain around them changed). */
    void retryHarvestPickup() { loot.beginCollection(); syncWorkState(); }
    int collectedLogs() { return loot.collectedLogs(); }
    int collectedStone() { return loot.collectedStone(); }
    /** Physical pickups that count toward a gather order; -1 when the order has no measurable stock. */
    public int planProgress(String action) {
        return switch (action) {
            case "gather_wood" -> loot.collectedLogs();
            case "gather_stone" -> loot.collectedStone();
            case "gather_dirt" -> loot.collectedSoil();
            case "gather_loose" -> loot.collectedLoose();
            default -> -1;
        };
    }
    void movementIntent(BlockPos pos) { movementIntent = pos == null ? null : pos.immutable(); }
    void routeRecovered() { work.routeRecovered(); }
    int workStoneReserve() { return work.stoneReserve(); }
    /** Tidies his bag: the menu button asks for this on the server thread, in the direction it shows. */
    public void sortStoredItems(boolean descending) { bag.sortStored(descending); }

    /** In the middle of «разложи» what he carries for the player is not his to eat, wield, place or burn. */
    boolean carriedForPlayer(ItemStack stack) { return work.sorting.onlyCarried(stack); }
    /** How much of an item he keeps for the player out of what fell from the dead player (CompanionPlayersThings). */
    public int keptForPlayer(net.minecraft.world.item.Item item) { return playersThings.count(item); }
    public String takeSortNote() { return work.sorting.takeLeftNote(); }
    boolean workWoodSpare() { return work.woodSpareForSupports() && !gatheringLogs; }
    BlockPos recoveryDestination() {
        // Sitting with the guitar he is where he means to be, however far the player stands (owner 09.11: he got up between tunes).
        if (campfirePose() != CompanionCampfire.STANDING) return null;
        // On a portal walk the way that may be blocked is the one to the portal (a pit his own tunnels dug), whoever he follows.
        if (portals.walking()) return portals.entryCell();
        var player = getOwnerPlayer();
        // The player in the dragon's breath: its edge, not the player, or the breath's walls would look like a trap.
        if (!autonomy.staysAtWork() && (following || protecting) && player != null && (distanceToSqr(player) > 16 || player.getY() - getY() > 1.25)) return dragonBreath.meetingPoint(player, false);
        if (movementIntent != null && (gatheringLogs || gatheringDirt || work.isActive() || loot.hasPending())) return movementIntent;
        var path = getNavigation().getPath();
        return path == null || getNavigation().isDone() ? null : path.getTarget();
    }
    boolean canRecoverRoute() { return inventoryViewers == 0 && !gatheringLogs && !supportSoilTask && work.allowsRouteRecovery()
            && !temporaryPillar.isActive() && !temporaryPillar.isRecovering() && (!isInWater() || onGround()) && !isInLava(); }
    void workStatus(String message) {
        if (!message.equals(getLastTaskResult())) dev.aicompanion.CompanionDiagnostics.event(diagnostics.trace(),
                "work_status", "entity", getUUID(), "message", message, "state", diagnosticState());
        entityData.set(DATA_LAST_TASK_RESULT, message); syncWorkState();
    }
    public String getStorageForAi() { return entityData.get(DATA_STORAGE_CHEST); }
    void storageStatus(String location) { entityData.set(DATA_STORAGE_CHEST, location); }
    public CompanionActionResult startWork(String action, String item, int count) {
        return startWork(action, item, count, "near_player");
    }

    /**
     * «Подбери <X>»: what of that meaning lies on the ground around him is walked to and taken by the game's own pickup,
     * in water and at another height too. Nothing of it near: the honest answer names what does lie around, and only
     * then does he take up the usual work (a hunt for meat, a dig for stone and the like). With the setting off he
     * skips the ground and goes straight to that work.
     */
    CompanionActionResult pickUpNearby(String item, int count) {
        CompanionPickUp.Meaning meaning = CompanionPickUp.of(item);
        if (meaning == null) return CompanionActionResult.failed("Не понял, что подобрать: «" + item + "».");
        if (count < 1 || count > 64) return CompanionActionResult.failed("За раз подбираю от 1 до 64 предметов.");
        if (!(level() instanceof ServerLevel level)) return CompanionActionResult.failed("Для подбора нужен загруженный мир.");
        boolean fallback = meaning.fallbackAction() != null;
        // The order says how much: «подбери 8 брёвен» falls back on 8, the route's 64 («no number») keeps the meaning's own amount.
        int wanted = count < CompanionPickUp.ALL_AT_ONCE ? count : meaning.fallbackCount();
        if (!pickUpNearby && fallback) return startWork(meaning.fallbackAction(), meaning.fallbackItem(), wanted);
        var found = CompanionPickUp.find(level, blockPosition(), pickUpRadius, meaning, count, getOwnerId());
        var room = new java.util.ArrayList<ItemEntity>();
        for (ItemEntity drop : found) if (canStoreDrops(java.util.List.of(drop.getItem().copyWithCount(1)))) room.add(drop);
        if (!room.isEmpty()) {
            CompanionActionResult started = startWork("pick_up_nearby", item, count);
            if (started.success()) loot.claim(room);
            return started;
        }
        if (!found.isEmpty()) {
            // Matching drops lie there, but none of them fits: the bag is full, not the ground empty.
            return CompanionActionResult.failed("Лежит рядом: " + meaning.name() + " (" + CompanionPickUp.total(found) + "), но сумка полна.");
        }
        String honest = "Рядом нет " + meaning.genitive() + ". " + CompanionPickUp.lying(level, blockPosition(), pickUpRadius, getOwnerId());
        if (!fallback) return CompanionActionResult.failed(honest);
        CompanionActionResult taken = startWork(meaning.fallbackAction(), meaning.fallbackItem(), wanted);
        if (!taken.success()) return CompanionActionResult.failed(honest);
        // The fallback is the rest of this order, not a refusal of it: the workId is kept so the plan waits for that work,
        // the honest answer stays in the report, and the following steps of the plan still run.
        long workId = activeWorkId();
        if (workId <= 0) return CompanionActionResult.failed(honest);
        return recordActionResult(CompanionActionResult.accepted(honest + " " + meaning.fallbackNote())
                .withEvidence(new CompanionActionResult.Evidence(workId, meaning.fallbackAction(), meaning.fallbackItem(),
                        wanted, null, null, null)));
    }

    /**
     * «Запомни это место, дача»: saves the point he stands on as a named marker of the player. The same name again
     * moves that marker; a full list loses its oldest one, and the answer names it. Off: the word is not taken.
     */
    public CompanionActionResult rememberPlace(String name) {
        if (!markersEnabled) return CompanionActionResult.failed("Метки на карте выключены.");
        if (!(level() instanceof ServerLevel level)) return CompanionActionResult.failed("Для метки нужен загруженный мир.");
        if (getOwnerId() == null) return CompanionActionResult.failed("У меня нет хозяина, метку запоминать не для кого.");
        String clean = CompanionMarkerNames.clean(name);
        if (clean.isEmpty()) return CompanionActionResult.failed("Как назвать это место? Скажи «запомни это место, название».");
        if (!CompanionMarkerNames.valid(clean)) {
            if (clean.length() > CompanionMarkerNames.MAX)
                return CompanionActionResult.failed("Название метки — до " + CompanionMarkerNames.MAX + " символов.");
            return CompanionActionResult.failed("«" + clean + "» — это координаты, а не название. Скажи «запомни это место, название».");
        }
        // The phrase promises the place the player stands on: his feet while he is here, mine only when he is away.
        ServerPlayer owner = getOwnerPlayer();
        BlockPos at = owner != null ? owner.blockPosition() : blockPosition();
        CompanionMarkers.Added added = CompanionMarkers.get(level.getServer())
                .add(getOwnerId(), clean, level.dimension(), at, level.getGameTime());
        if (added.refused()) return CompanionActionResult.failed(added.refusal());
        refreshPlaces();
        String where = added.marker().pos().toShortString() + " в " + CompanionMarkers.worldName(added.marker().dimension());
        String line = added.moved() ? "Метка «" + added.marker().name() + "» теперь здесь: " + where + "."
                : "Запомнил место «" + added.marker().name() + "»: " + where + ".";
        if (owner == null) line += " Тебя нет рядом, поэтому это место, где стою я.";
        if (added.evicted() != null)
            line += " Меток было " + CompanionMarkers.MOST + ", самую старую «" + added.evicted().name() + "» забыл.";
        return CompanionActionResult.ok(line);
    }

    /**
     * «Иди к колодцу»: walks to the marker the name means by the normal path. No marker or more than one is answered
     * honestly with the names he knows, without a walk; another dimension is said as it is. «Дом» with no marker of that
     * name is the home he knows — the point the player named, where the player builds, or his finished house.
     */
    public CompanionActionResult goToPlace(String name) {
        PlaceTarget target = placeTarget(name);
        if (!target.refusal().isEmpty()) return CompanionActionResult.failed(target.refusal());
        return startWork("go_to_place", target.name(), 1);
    }

    /** Where a place order walks: the marker the name means, or the home for «дом», or the honest reason there is no walk. */
    record PlaceTarget(BlockPos pos, String name, boolean home, String refusal) {
        static PlaceTarget refused(String line) { return new PlaceTarget(null, "", false, line); }
    }

    PlaceTarget placeTarget(String name) {
        if (!(level() instanceof ServerLevel level)) return PlaceTarget.refused("Для похода к метке нужен загруженный мир.");
        if (getOwnerId() == null) return PlaceTarget.refused("У меня нет хозяина, идти к метке не для кого.");
        boolean homeWord = CompanionMarkerNames.isHome(name);
        if (markersEnabled) {
            var store = CompanionMarkers.get(level.getServer());
            var found = store.matching(getOwnerId(), name);
            if (found.size() > 1) return PlaceTarget.refused(CompanionMarkers.questionFor(found));
            if (found.size() == 1) {
                CompanionMarkers.Marker marker = found.getFirst();
                if (!marker.dimension().equals(level.dimension()))
                    return PlaceTarget.refused("Метка «" + marker.name() + "» в другом измерении ("
                            + CompanionMarkers.worldName(marker.dimension()) + "), пешком отсюда туда не дойти.");
                return new PlaceTarget(marker.pos(), marker.name(), false, "");
            }
        } else if (!homeWord) return PlaceTarget.refused("Метки на карте выключены.");
        if (!homeWord) return PlaceTarget.refused(CompanionMarkers.unknown(name, CompanionMarkers.get(level.getServer()).all(getOwnerId())));
        // The player's word outranks what he worked out himself: a home named in another world is still the home, and the
        // walk home cannot cross. Said as it is, even when a build of the player's stands here (CompanionPlaces.home()).
        String elsewhere = places.homeElsewhere();
        if (!elsewhere.isEmpty())
            return PlaceTarget.refused("Дом в другом измерении (" + elsewhere + "), пешком отсюда туда не дойти.");
        CompanionPlaces.Home home = places.home();
        if (home != null) return new PlaceTarget(home.pos(), "дом", true, "");
        return PlaceTarget.refused("Я ещё не знаю, где наш дом. Скажи «это наш дом», и я запомню.");
    }

    public CompanionActionResult startWork(String action, String item, int count, String location) { return startWork(action, item, count, location, "auto"); }

    /** {@code cell}: the cell of a furnace or a brewing stand a store or take order named, «auto» for any other order. */
    public CompanionActionResult startWork(String action, String item, int count, String location, String cell) {
        boolean canWaitForDescent = (action.equals("come") || action.equals("hunt_mobs")) && !work.isActive() && !gatheringLogs && !gatheringDirt;
        if (hasActiveWorkOrder() && !canWaitForDescent) return CompanionActionResult.failed(parked.refusal());
        if (CompanionBoatCrossing.ACTION.equals(action)) {
            var refusal = CompanionBoatCrossing.refusal(this, item, count, location, cell);
            if (refusal != null) return refusal;
        }
        places.discoverTables(); refreshPlaces();
        // Drops of the last order still on the ground are picked up first, not forgotten (review 22.10, М2).
        setFollowing(false, true);
        loot.resumeCollection();
        CompanionActionResult result = work.start(action, item, count, location, cell);
        // An answer with no work begun («Рядом уже есть портал»): he follows on, and the order put aside stays.
        if (result.success() && work.isActive()) {
            if (!sleep.preparingAutomatically()) parked.replacedBy(action);
        } else finishFollowing();
        if (!sleep.preparingAutomatically()) recordActionResult(result);
        syncWorkState();
        return result;
    }

    public String getLastTaskResult() {
        return entityData.get(DATA_LAST_TASK_RESULT);
    }

    public boolean didLastTaskSucceed() { return lastTaskSucceeded; }

    public CompanionObtain.Plan obtainPlan(String item, int count) { return bag.obtainPlan(item, count); }
    /** A new obtain order begins: the bag it starts with is no part of what it brings (CompanionBag). */
    public void beginObtain(String item) { bag.beginObtain(item); }
    /** What the running obtain order itself brought, never what the bag held before it. */
    public int obtainGathered(String item) { return bag.obtainGathered(item); }
    /** What an ore order really promises, from the bag, the drops on the ground and the ore blocks about him (CompanionWork). */
    public int orePromise(String item, int count) { return work.orePromise(item, count); }
    /** What the world about him really gives of the item by the one reach answer (CompanionReach); null where it is not about blocks. */
    public CompanionReach.Available obtainAvailable(String item) {
        if (!(level() instanceof ServerLevel level)) return null;
        var id = net.minecraft.resources.ResourceLocation.tryParse(item == null ? "" : item);
        var wanted = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        return wanted == null ? null : bag.available(level, wanted);
    }
    public int carriedCount(String item) { return bag.carriedCount(item); }
    /** How many of the item the bag really holds: a block that makes it counts for what it gives (a redstone block is nine). */
    public int carriedOfDrop(String item) {
        if (!(level() instanceof ServerLevel level)) return 0;
        var id = net.minecraft.resources.ResourceLocation.tryParse(item == null ? "" : item);
        var wanted = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        return wanted == null ? 0 : bag.carriedOfDrop(level, wanted);
    }
    public CompanionActionResult carriedCheck(String item, int count) { return bag.carriedCheck(item, count); }
    public String getStoredItemsSummary() { return bag.getStoredItemsSummary(); }
    public String getStoredItemsForAi() { return bag.getStoredItemsForAi(); }
    public void mergeStoredItemsFrom(CompanionEntity other) { bag.mergeStoredItemsFrom(other); }

    public String getEquipmentForAi() { return equipment.getEquipmentForAi(); }
    public CompanionActionResult equipItem(String requested, String slotName) { return equipment.equipItem(requested, slotName); }
    CompanionActionResult equipForSupport(String itemId) { return equipment.equipForSupport(itemId); }
    CompanionActionResult equipForWork(String itemId) { return equipment.equipForWork(itemId); }
    public CompanionActionResult unequipItem(String slotName) { return equipment.unequipItem(slotName); }
    /** «Поешь» (CompanionEating.order) and how the meal it began ended (null while he is eating). */
    public CompanionActionResult eatOnOrder() { return meals.order(); }
    public CompanionActionResult mealOutcome() { return meals.mealOutcome(); }
    CompanionActionResult unequipForSupport(String slotName) { return equipment.unequipForSupport(slotName); }
    NonNullList<ItemStack> copyBag() { return equipment.copyBag(); }
    public static EquipmentSlot equipmentSlot(String name) { return CompanionEquipment.equipmentSlot(name); }
    public void selectToolForBlock(BlockState state) { equipment.selectToolForBlock(state); }
    /** The right tool for the block goes into his hand; what was there is put back by putToolAway after the break. */
    public void takeToolForBlock(BlockState state) { equipment.takeToolForBlock(state); }
    /** The Silk Touch tool for the block itself goes into his hand; false when he carries none of the kind. */
    public boolean takeSilkToolForBlock(BlockState state) { return equipment.takeSilkToolForBlock(state); }
    public void putToolAway() { equipment.putToolAway(); }
    /** A hand kept for a break that the recovery's own restore ended is no longer owed. */
    public void forgetKeptHand() { equipment.forgetKeptHand(); }
    public void selectWeaponForCombat() { equipment.selectWeaponForCombat(); }
    public void setEquipmentByPlayer(EquipmentSlot slot, ItemStack stack) { equipment.setEquipmentByPlayer(slot, stack); }

    int nextWaterJump, lastInWaterTick = -100;
    float jumpPower() { return getJumpPower(); }
    /**
     * A mob moves by the square of its speed (the move control sets it and also feeds it in as the push): 0.316 walks at a player's
     * 0.2158 blocks a tick, but the sprint's +30% would make 0.365 where a player's is 0.2806. The square root of 1.3 gives it.
     */
    @Override public void setSpeed(float speed) { super.setSpeed(isSprinting() ? speed / 1.1402F : speed); }
    /** How hard he is pushed out of blocks sideways, and how high he jumps when the only way out is up. */
    private static final double STUCK_PUSH = 0.2D;

    /** How long the push is tried before he is simply put down at the nearest free spot. */
    private static final int STUCK_PATIENCE = 20;
    /** How far that spot is looked for, nearest first. */
    private static final double[] STUCK_SEARCH = {0.5D, 1.0D, 1.5D, 2.0D, 3.0D};
    /** Ticks he has been inside blocks in a row. */
    private int stuckTicks;

    /**
     * A body inside blocks — a wall, a tree, a hole a block fell into — gets out instead of standing there and
     * suffocating (the owner asked for this, 31.10). A dropped item only gets a nudge along one axis, which leaves a
     * tall body's feet stuck, so here the way out is looked for over the whole box, and upwards he jumps.
     */
    private void pushOutOfBlocks() {
        if (isPassenger() || !stuckInBlocks()) {
            stuckTicks = 0;
            return;
        }
        // The push works for most cases; when it does not, a few seconds of suffocating is enough to put him down elsewhere.
        if (++stuckTicks > STUCK_PATIENCE) {
            placeAtFreeSpot();
            return;
        }
        var box = getBoundingBox();
        var move = getDeltaMovement();
        if (freeAt(box.move(0.0D, 1.0D, 0.0D))) {
            // One jump, not a fresh boost every tick: the upward speed is only replaced while he is not already rising.
            if (move.y <= 0.01D) setDeltaMovement(move.x * 0.75D, jumpPower(), move.z * 0.75D);
            return;
        }
        // Half his width plus half a block: a smaller step would leave the box inside the block he is in.
        double step = getBbWidth() / 2.0D + 0.5D;
        if (freeAt(box.move(step, 0.0D, 0.0D))) setDeltaMovement(STUCK_PUSH, move.y, move.z * 0.75D);
        else if (freeAt(box.move(-step, 0.0D, 0.0D))) setDeltaMovement(-STUCK_PUSH, move.y, move.z * 0.75D);
        else if (freeAt(box.move(0.0D, 0.0D, step))) setDeltaMovement(move.x * 0.75D, move.y, STUCK_PUSH);
        else if (freeAt(box.move(0.0D, 0.0D, -step))) setDeltaMovement(move.x * 0.75D, move.y, -STUCK_PUSH);
        // Nowhere free on any side: the dropped-item nudge, which still works its way out over a few ticks.
        else moveTowardsClosestSpace(getX(), (box.minY + box.maxY) / 2.0D, getZ());
    }

    /**
     * The nearest place he fits, nearest first, three blocks at most (the owner allowed this short step, 01.11; no farther: stuck
     * in a mine he does not land beside the player). A last resort for the walls a push cannot get him out of.
     */
    private void placeAtFreeSpot() {
        var box = getBoundingBox();
        for (double distance : STUCK_SEARCH) {
            for (var offset : new Vec3[]{new Vec3(distance, 0.0D, 0.0D), new Vec3(-distance, 0.0D, 0.0D),
                    new Vec3(0.0D, 0.0D, distance), new Vec3(0.0D, 0.0D, -distance)}) {
                var target = box.move(offset);
                if (!freeAt(target)) continue;
                putAt(target);
                return;
            }
        }
        // Upwards only onto something solid, or gravity drops him back into the same block.
        for (double height : new double[]{0.5D, 1.0D, 2.0D}) {
            var target = box.move(0.0D, height, 0.0D);
            if (!freeAt(target) || !supported(target)) continue;
            putAt(target);
            return;
        }
    }

    private void putAt(AABB target) {
        teleportTo(target.minX + getBbWidth() / 2.0D, target.minY, target.minZ + getBbWidth() / 2.0D);
        stuckTicks = 0;
    }

    /** Solid ground under the spot, so he stays there instead of falling back into the block. */
    private boolean supported(AABB box) {
        var below = BlockPos.containing(box.getCenter().x, box.minY - 0.1D, box.getCenter().z);
        return !level().getBlockState(below).getCollisionShape(level(), below).isEmpty();
    }

    /** Inside blocks, his own walk would fight the way out, so travel drops it until he is free. */
    private boolean stuckInBlocks() {
        return !level().noCollision(this, getBoundingBox().deflate(1.0E-7));
    }

    /** A place he can be: no block in the way, and not standing over lava. */
    private boolean freeAt(AABB box) {
        if (!level().noCollision(this, box)) return false;
        var below = BlockPos.containing(box.getCenter().x, box.minY - 0.1D, box.getCenter().z);
        return !level().getFluidState(below).is(FluidTags.LAVA);
    }

    /**
     * In the water a mob's stroke is its walking speed (0.3), a player's the whole push of the key (0.98): in water to the knee,
     * where no bobbing helps, he waded a block in two seconds and fell behind the player swimming to the island (marathon
     * 23.10, «берег»). Like a player: the push of the key, as far as he means to go at a walk.
     */
    @Override public void travel(Vec3 input) {
        if (stuckInBlocks()) input = new Vec3(0.0D, input.y, 0.0D);
        if (isInWater() && !isInLava() && (input.x != 0 || input.z != 0)) {
            double scale = .98 / getAttributeBaseValue(Attributes.MOVEMENT_SPEED), horizontal = Math.hypot(input.x, input.z) * scale;
            if (horizontal > .98) scale *= .98 / horizontal;
            input = new Vec3(input.x * scale, input.y, input.z * scale);
        }
        super.travel(input);
    }

    /**
     * Sitting by the fire he faces it: the body keeps the direction he sat down in (CompanionCampfire sets it as his yaw, which the
     * client receives too), and the head turns from it no further than a person's would, even to look at the player behind him.
     */
    @Override protected net.minecraft.world.entity.ai.control.BodyRotationControl createBodyControl() {
        return new net.minecraft.world.entity.ai.control.BodyRotationControl(this) {
            @Override public void clientTick() {
                if (campfirePose() == CompanionCampfire.STANDING) { super.clientTick(); return; }
                setYBodyRot(getYRot());
                setYHeadRot(net.minecraft.util.Mth.rotateIfNecessary(getYHeadRot(), getYRot(), 75));
            }
        };
    }

    /** The game advances the stroke the renderer draws only for players and monsters; a pathfinder mob is neither,
     * so without this his arm stayed still through every hit (Monster.aiStep does the same for the same reason). */
    @Override public void aiStep() {
        updateSwingTime();
        super.aiStep();
    }

    @Override public void stopSleeping() {
        BlockPos bed = getSleepingPos().orElse(null);
        super.stopSleeping();
        if (bed != null && level() instanceof ServerLevel level) sleep.afterWake(level, bed);
    }

    @Override public void rideTick() {
        super.rideTick();
        if (level() instanceof ServerLevel level && getVehicle() instanceof net.minecraft.world.entity.vehicle.Boat seat
                && work.rowing != null) work.rowing.rideTick(level, seat);
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        if (level() instanceof ServerLevel serverLevel && sleep.tick(serverLevel)) return;
        // Back on his feet and with nothing ordered: his own things are the first work (death recovery).
        if (!deathTrip.active() && tickCount % 20 == 0 && !work.isActive() && !gatheringLogs && !gatheringDirt
                && getTarget() == null && inventoryViewers == 0 && !isPassenger() && !hasPendingLoot()
                && !temporaryPillar.isActive() && !temporaryPillar.isRecovering()
                && !temporaryDescent.isActive() && !temporaryDescent.isRecovering()
                && !CompanionAgenda.suppressesDeeds(this)) deathTrip.begin();
        // In a boat or minecart vanilla switches off every walking goal: the order would hang without even a timeout.
        // Like a player, step out to work; just riding along stays allowed.
        if (isPassenger() && (work.isActive() || gatheringLogs || gatheringDirt) && !horse.keepsSeat()
                && !(getVehicle() instanceof net.minecraft.world.entity.vehicle.Boat seat && work.rowing != null && work.rowing.riding(seat))) {
            dev.aicompanion.CompanionDiagnostics.event(diagnostics.trace(), "left_vehicle", "entity", getUUID(), "vehicle", getVehicle().getType().toShortString());
            stopRiding();
        }
        waterBucket.tick();
        boatClutch.tick();
        boatRide.tick();
        if (level() instanceof ServerLevel mountedLevel) horse.tickRiding(mountedLevel);
        waterFill.tick();
        swimming.stroke();
        swimming.climbOutOfWater();
        pushOutOfBlocks();
        meals.tickEating();
        // His eye of ender in the air, and the one that fell: every tick, whatever has his legs (CompanionCourse.watch).
        work.course.watch();
        loot.tickNearby();
        // A floor held for the drops it was the walk to comes back once they are in his bag; a column held for the drop it was
        // the way to climbs to it and comes back once it is in his bag (CompanionPillar.tickHeld).
        temporaryBridge.tickHeld();
        temporaryPillar.tickHeld();
        if (level() instanceof ServerLevel serverLevel) playersThings.tick(serverLevel);
        recovery.observe(); gathering.watchWork();
        work.watchChase();
        social.updateExpression();
        social.tick();
        lighting.tick();
        campfire.tick();
        if (level() instanceof ServerLevel serverLevel) { portals.tick(serverLevel); errand.tick(serverLevel); }
        goals.tick();
        parked.tick();
        // He speaks: the eyes are on the player while he does, and an offended bond rests them on the ground ahead instead
        // (CompanionGaze, owner 29.10). Work and hunting keep the eyes entirely: he does not turn even to talk (owner 31.10).
        // Sitting by the fire his eyes are on the fire only, even when the player speaks to him or looks at him (owner 09.11).
        boolean seated = campfirePose() != CompanionCampfire.STANDING;
        if (seated) gazeTalkTicks = 0;
        if (gazeTalkTicks > 0) {
            gazeTalkTicks--;
            var spokenTo = getOwnerPlayer();
            // A body that touches him is answered even while he works; a fight keeps its target (owner 31.10).
            boolean touched = spokenTo != null && getTarget() == null && distanceToSqr(spokenTo) < GAZE_TOUCH_RANGE_SQR;
            if (spokenTo != null && (touched || !gazeBusy()) && distanceToSqr(spokenTo) <= GAZE_SEEN_RANGE_SQR) {
                if (gazeMeetsEyes()) getLookControl().setLookAt(spokenTo, GAZE_TURN_YAW, GAZE_TURN_PITCH);
                else {
                    var ground = CompanionGaze.groundAhead(this);
                    getLookControl().setLookAt(ground.x, ground.y, ground.z);
                }
            }
        }
        // The player looks at him or touches him: he looks back while those eyes are on him, but never while he works
        // (CompanionGaze, owner 29.10).
        var lookingAtMe = getOwnerPlayer();
        if (lookingAtMe != null && !level().isClientSide && !seated && gazeMeetsEyes()) {
            // A body that touches his own counts as being addressed even in the middle of work (the owner asked for this, 31.10).
            if (distanceToSqr(lookingAtMe) < GAZE_TOUCH_RANGE_SQR) gazeTalk();
            // The gaze of the player only counts while his own work does not hold his eyes.
            else if (!gazeBusy() && distanceToSqr(lookingAtMe) < GAZE_SEEN_RANGE_SQR && lookingAtMe.hasLineOfSight(this)) {
                var sight = lookingAtMe.getViewVector(1.0F);
                var toMe = new Vec3(getX() - lookingAtMe.getX(), getEyeY() - lookingAtMe.getEyeY(), getZ() - lookingAtMe.getZ()).normalize();
                if (sight.dot(toMe) > GAZE_SEEN_COS) gazeTalk();
            }
        }
        autonomy.tick();
        diagnostics.tick();
        places.tick();
        if (tickCount % 20 == 0) {
            if (level() instanceof ServerLevel serverLevel) { batches.tick(serverLevel); entityData.set(DATA_FURNACES, batches.forAi()); entityData.set(DATA_GOAL, CompanionAgendaView.line(this)); }
            for (var kind : CompanionPet.values()) petPresent(kind, CompanionPetBonds.get(level().getServer(), kind).pet(this) != null);
            activityMoved = previousActivityPosition != null && position().distanceToSqr(previousActivityPosition) > .01;
            previousActivityPosition = position(); entityData.set(DATA_ACTIVITY, getActivityForAi());
        }
        // A fight for the player does not lead away from him: guard order, or any monster outside a hunt.
        var guardedOwner = protecting || !work.fightsByOrder() && CompanionCombat.hostile(getTarget()) ? getOwnerPlayer() : null;
        if (guardedOwner != null && getTarget() != null && CompanionGuardWatch.strayed(this, guardedOwner, getTarget())) setTarget(null);
        if (getTarget() instanceof net.minecraft.world.entity.FlyingMob && !archery.armed()) setTarget(null);
        if (inventoryViewers == 0 && getTarget() != null && tickCount % 10 == 0) selectWeaponForCombat();
        if (inventoryViewers == 0 && tickCount % 20 == 0) equipment.wearOwnShield();
        shieldDefense.tick();
        if (inventoryViewers == 0 && !hasActiveWorkOrder() && !recovery.active() && !preferredWeapon.isEmpty() && tickCount % 20 == 0)
            selectWeaponForCombat();
    }

    /**
     * Death like a player's: everything carried falls on the spot and stays there (review 22.10: the bag vanished with him).
     * The journal keeps how it happened, and the memory goes to the companion who comes back.
     */
    @Override public void die(net.minecraft.world.damagesource.DamageSource source) {
        if (!dead && !isRemoved() && level() instanceof ServerLevel) {
            sleep.wake();
            String where = blockPosition().toShortString();
            String cause = source.getLocalizedDeathMessage(this).getString();
            work.cancel(); gatheringLogs = gatheringDirt = false; loot.cancel();
            if (deathTrip.active() && getOwnerId() != null)
                CompanionDeathSpots.get(((ServerLevel) level()).getServer()).deathOnTheWay(getOwnerId(), deathTrip.spotId());
            deathTrip.stop();
            double worth = CompanionBelongings.worth(this);
            java.util.UUID spotId = java.util.UUID.randomUUID();
            // What falls is the manifest of the place: the entity, the exact point and the count of every stack, so the walk
            // fetches exactly these and judges each of them by its own existence.
            java.util.List<ItemEntity> fallen = new java.util.ArrayList<>(bag.dropBelongings(spotId));
            fallen.addAll(playersThings.drop(spotId));
            boolean dropped = !fallen.isEmpty();
            // Every fall is remembered with its price; the walk back is decided when he is back on his feet.
            if (dropped && worth >= CompanionBelongings.WORTH_GOING && getOwnerId() != null) {
                CompanionDeathSpots.get(((ServerLevel) level()).getServer()).died(getOwnerId(), spotId,
                        level().dimension(), blockPosition(), worth, level().getGameTime(), CompanionDeathSpots.manifestOf(fallen));
                deathTrip.freshPlace(blockPosition());
            }
            // A death not worth a walk is simply not spoken of.
            dev.aicompanion.AICompanionMod.LOGGER.debug("[death] dropped={} worth={} spot={} recorded={}",
                    dropped, worth, spotId, dropped && worth >= CompanionBelongings.WORTH_GOING);
            noteDeed("Погиб на " + where + " (" + cause + ")." + (dropped ? " Все вещи выпали там." : ""), false);
            CompanionEvents.companionDied(this, nbt.memory(), where, dropped);
        }
        super.die(source);
    }

    /** A gate he opened is shut when he is taken out of the world in the middle of it: a goal is not stopped then. */
    @Override public void remove(net.minecraft.world.entity.Entity.RemovalReason reason) {
        gateGoal.shutBehind();
        super.remove(reason);
    }

    /** Food in the bag heals, like a player who eats: nothing is conjured, the food is eaten (review 22.10: he never healed). */
    int satiety;
    int eatTicks;
    ItemStack eating = ItemStack.EMPTY;
    int lastHurtTick = -1000;
    static final int EAT_TICKS = 32;

    @Override protected void hurtCurrentlyUsedShield(float damage) { equipment.wearShield(damage); }

    @Override public boolean hurt(net.minecraft.world.damagesource.DamageSource source, float amount) {
        boolean hurt = super.hurt(source, amount);
        if (hurt) {
            lastHurtTick = tickCount;
            CompanionHappeningEvents.playerHit(this, source);
            // A touch from the player turns his eyes to him (CompanionGaze, owner 29.10).
            if (!level().isClientSide && source.getEntity() instanceof ServerPlayer player && player.getUUID().equals(ownerId)) gazeTalk();
            if (!level().isClientSide && amount >= 4) expressions.react(dev.aicompanion.CompanionExpression.WORRIED, level().getGameTime(), 100);
        }
        return hurt;
    }

    /** Idea 7ES2V: what he lost or regained, counted on the client for the numbers CompanionRenderer draws above him. */
    public final dev.aicompanion.CompanionDamageNumbers damageNumbers = new dev.aicompanion.CompanionDamageNumbers();
    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        // The game sets his health in its own constructor, before this class's fields exist.
        if (damageNumbers != null && level().isClientSide) damageNumbers.health(getHealth(), getLastDamageSource(), tickCount);
    }
    @Override public void handleEntityEvent(byte id) {
        super.handleEntityEvent(id);
        if (id == net.minecraft.world.entity.EntityEvent.ATTACK_BLOCKED) damageNumbers.blocked(tickCount);
    }

    /** Not back into a vehicle right after getting out, as a player; switched on, into a boat only with the player (CompanionBoatRide). */
    @Override protected boolean canRide(Entity vehicle) {
        return super.canRide(vehicle) && (vehicle instanceof net.minecraft.world.entity.animal.horse.Horse mount
                ? horse.mounting(mount) : boatRide.mayRide(vehicle));
    }
    /** A horse uses its own routes while the companion keeps his on-foot navigation. */
    @Override public Entity getControlledVehicle() {
        return getVehicle() instanceof net.minecraft.world.entity.animal.horse.Horse ? null : super.getControlledVehicle();
    }
    boolean justGotOut() { return boardingCooldown > 0; }

    /**
     * Falling fast, his client draws him where the server has him, not eased in over three ticks: three ticks behind he was blocks
     * over the boat or water he had already landed in (08.11). Walking is eased as before.
     */
    @Override public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        super.lerpTo(x, y, z, yRot, xRot, getY() - y > .8 ? 1 : steps);
    }

    @Override public boolean doHurtTarget(Entity target) {
        boolean hit = super.doHurtTarget(target);
        // Every hit swings the arm he strikes with, whoever dealt it: the goal starts its own stroke first, and a
        // stroke already running is left alone, so one hit is one packet. Without this a hit dealt outside the goal
        // would land with him standing still.
        if (hit && !swinging) swing(InteractionHand.MAIN_HAND);
        if (hit && target instanceof LivingEntity living) work.hitEnemy(living);
        ItemStack weapon = getMainHandItem();
        if (hit && target instanceof LivingEntity living && !weapon.isEmpty() && weapon.getItem().hurtEnemy(weapon, living, this)) {
            weapon.getItem().postHurtEnemy(weapon, living, this);
        }
        return hit;
    }

    public boolean benchWalkNeeded(String requestedItemId, int requestedCount) { return placement.benchWalkNeeded(requestedItemId, requestedCount); }
    BlockPos cutterWalk(String requestedItemId, int requestedCount) { return placement.cutterWalk(requestedItemId, requestedCount); }
    public CompanionActionResult craftItemResult(String requestedItemId, int requestedCount) { return placement.craftItemResult(requestedItemId, requestedCount); }
    CompanionActionResult craftFromBag(String requestedItemId, int requestedCount) { return placement.craftFromBag(requestedItemId, requestedCount); }
    /** The same craft with the 3×3 grid as one more cell, for a bag with no free cell and no free hand. */
    CompanionActionResult craftFromBagInGrid(String requestedItemId, int requestedCount) { return placement.craftFromBag(requestedItemId, requestedCount, true); }
    public CompanionActionResult placeBlockResult(String requestedBlockId) { return placement.placeBlockResult(requestedBlockId); }
    CompanionActionResult placeBlockNearResult(String requestedBlockId, BlockPos origin) { return placement.placeBlockNearResult(requestedBlockId, origin); }
    CompanionActionResult placeBlockNearResult(String requestedBlockId, BlockPos origin, java.util.function.Predicate<BlockPos> allowed) { return placement.placeBlockNearResult(requestedBlockId, origin, allowed); }
    public CompanionActionResult recordActionResult(CompanionActionResult result) { return placement.recordActionResult(result); }
    public boolean hasCraftingTableNearby() { return placement.hasCraftingTableNearby(); }
    static boolean seesBlock(net.minecraft.world.entity.Entity viewer, Vec3 eye, BlockPos pos) { return CompanionPlacement.seesBlock(viewer, eye, pos); }

    public void startGatheringLogs(int count) { gathering.startGatheringLogs(count); }
    void startGatheringLogsForWork(int count) { gathering.startGatheringLogsForWork(count); }
    void startGatheringDirtForWork(int count) { gathering.startGatheringDirtForWork(count); }
    void startGatheringDirtForWork(int count, CompanionGround ground) { gathering.startGatheringDirtForWork(count, ground); }
    public void stopGathering() { gathering.stopGathering(); }
    public void stopGatheringForPlayer() { horse.dismount(); parked.drop(); gathering.stopGathering(); }

    /** A portal takes him: the game saves him and makes the entity of the other world, and the errand's walk goes over with it. */
    @Override public Entity changeDimension(net.minecraft.world.level.portal.DimensionTransition transition) {
        boolean marked = errand.crossing(transition.newLevel());
        try { return super.changeDimension(transition); } finally { errand.crossed(marked); }
    }

    ServerPlayer getOwnerPlayer() {
        if (!(level() instanceof ServerLevel serverLevel) || ownerId == null) return null;
        ServerPlayer owner = serverLevel.getServer().getPlayerList().getPlayer(ownerId);
        return owner != null && owner.level() == level() ? owner : null;
    }

    static final String FULL_BAG_FOR_LOGS = "В сумке нет места для брёвен: все ячейки заняты. Освободи место или попроси сложить вещи в сундук.";
    boolean hasRoomForLogs() { return gathering.hasRoomForLogs(); }
    boolean canStoreDrops(List<ItemStack> drops) { return gathering.canStoreDrops(drops); }
    /** Whether a stack lies within the pickup's own reach from where he stands (the arrival test of the death walk). */
    public boolean reachesItem(net.minecraft.world.entity.item.ItemEntity item) { return loot.touches(position(), item); }
    /** Whether this stack would fit in his bag as it is now. */
    public boolean canStore(ItemStack stack) { return canStoreDrops(List.of(stack)); }


    boolean storeInCompanionInventory(ItemStack stack) { return bag.storeInCompanionInventory(stack); }
    void refreshInventorySummary() { bag.refreshInventorySummary(); }
    boolean fairTarget(LivingEntity entity, boolean provoked) { return combat.fairTarget(entity, provoked); }
    boolean provokes(LivingEntity entity) { return combat.provokes(entity); }

    /** The game tells every mob to leave a ghast alone; who may be fought is decided in fairTarget, and a ghast is for the bow. */
    @Override public boolean canAttackType(net.minecraft.world.entity.EntityType<?> type) { return true; }

    /**
     * A silverfish come by lava is let go by every goal of the game that holds a target: they ask this every tick they keep one
     * (TargetGoal.canContinueToUse), and the hit-back goal would else hand it back each tick and keep all others off (CompanionCombat.wakesLava).
     */
    @Override public boolean canAttack(LivingEntity target) { return super.canAttack(target) && !CompanionCombat.wakesLava(target); }

    /** A last guard: whatever goal picked them, the player and his pets are never a target; none while he steps out of a hunt to eat. */
    @Override public void setTarget(LivingEntity target) {
        if (target != null && !level().isClientSide && (target instanceof Player || target instanceof CompanionEntity || work.hunting.retreats()
                || CompanionPetBonds.belongsTo(this, target)
                || ownerId != null && target instanceof net.minecraft.world.entity.OwnableEntity pet && ownerId.equals(pet.getOwnerUUID()))) target = null;
        super.setTarget(target);
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) { super.addAdditionalSaveData(tag); nbt.save(tag); }
    @Override public void readAdditionalSaveData(CompoundTag tag) { super.readAdditionalSaveData(tag); nbt.load(tag); }
    void inheritMemory(CompoundTag memory) { nbt.inheritMemory(memory); }

    /**
     * A player's reach for a blow: three blocks from the eyes to the nearest point of the body (marathon 23.10: with a zombie's
     * arm's length every hit knocked it out of reach, he had to step in again, and the zombie struck as often as he did).
     */
    @Override public boolean isWithinMeleeAttackRange(LivingEntity target) {
        var box = target.getBoundingBox();
        var eye = getEyePosition();
        return eye.distanceToSqr(Math.clamp(eye.x, box.minX, box.maxX), Math.clamp(eye.y, box.minY, box.maxY), Math.clamp(eye.z, box.minZ, box.maxZ)) <= 3.0 * 3.0;
    }
}
