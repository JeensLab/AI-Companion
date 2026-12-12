package dev.aicompanion.entity;

import dev.aicompanion.terrain.LandmarkMemory;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/** Bounded server-side work. Prerequisites use real recipes, tools, blocks and inventories. */
public final class CompanionWork {
    private dev.aicompanion.terrain.TerrainSurvey survey;
    private CompanionLandmarkGuide guide;
    CompanionCaveExit caveExit;
    CompanionBoatCrossing rowing;

    enum Job { GUIDE, CAVE_EXIT, ROW, SURVEY, STONE, CRAFT, STORE, TAKE, PLACE_CHEST, HOUSE, DIRT, COME, HUNT, WOOD, GIVE, SMELT, ORE, GAME, SORT, PEN, BREED, SCOUT, TRADE, FARM, EXPEDITION, COURSE, WATER, OBSIDIAN, PORTAL, COBBLE_GEN, GOLEM, PICK_UP, PLACE, GRIND, COMPOST, BLOCK, CHORE, ERRAND, PET, HORSE, BREAK, SLEEP }
    enum Phase { GUIDE, CAVE_EXIT, ROW, SURVEY, CRAFT, PICKAXE, WOOD, MINE, STORE, CLOSE, SAMPLE_SEARCH, SAMPLE_CONFIRM, SAMPLE_CRAFT, BUILD, SHOVEL, DIGGING, RETURN, FIGHT, WOOD_DONE, EXIT, PACK, HAND, FURNACE, COOK, ORE_PICK, ORE, IRON, CHASE, SORT, PEN, BREED, SCOUT, TRADE, FARM, EXPEDITION, COURSE, WATER, OBSIDIAN, PORTAL, COBBLE, GOLEM, PICKUP, PLACE, GRIND, COMPOST, BLOCK, DROPS, CHORE, ERRAND, PET, HORSE, BREAK, SLEEP }
    final CompanionEntity owner;
    final CompanionWorkItems items = new CompanionWorkItems(this);
    final CompanionHunting hunting = new CompanionHunting(this);
    final CompanionFarming farming = new CompanionFarming(this);
    final CompanionWorkCrafting crafting = new CompanionWorkCrafting(this);
    final CompanionStoneMining stoneMining = new CompanionStoneMining(this);
    final CompanionOreMining oreMining = new CompanionOreMining(this);
    final CompanionRoute route = new CompanionRoute(this);
    final CompanionComeBack comeBack = new CompanionComeBack(this);
    CompanionRoomEntry roomEntry;
    final CompanionChests chests = new CompanionChests(this);
    final CompanionSorting sorting = new CompanionSorting(this);
    final CompanionFurnaces furnaces = new CompanionFurnaces(this);
    final CompanionHandOver handOver = new CompanionHandOver(this);
    final CompanionExpedition expedition;
    final CompanionHomeTrip trip = new CompanionHomeTrip(this);
    final CompanionPen pen = new CompanionPen(this); final CompanionBreeding breeding = new CompanionBreeding(this); final CompanionScouting scouting = new CompanionScouting(this); final CompanionTrading trading = new CompanionTrading(this);
    final CompanionCourse course = new CompanionCourse(this);
    final CompanionHouse house;
    /** A building of the catalogue, kept apart from the plank house so that neither forgets the other. */
    private final CompanionHouse templateHouse;
    private boolean templateJob;
    final CompanionObsidian obsidian;
    final CompanionCobbleGen cobbleGen;
    final CompanionGolem golem;
    final CompanionPortalBuild portal;
    /** disenchant_item: the walk to a grindstone, or his own one, and the grinding. */
    final CompanionGrinding grinding = new CompanionGrinding(this);
    /** compost_items: the walk to a composter, or his own one, and the filling. */
    final CompanionComposting composting = new CompanionComposting(this);
    /**
     * open_end_portal: eyes of ender of his own into the empty frames of an End portal near him.
     * ponytail: it runs as Job.PORTAL and Phase.PORTAL, told apart by endPortal.active(): the two enums and the switches on them are
     * lines the mine's PRs (#194, #195) change. Its own constants once those are merged; till then its phase reads «строительство».
     */
    final CompanionEndPortal endPortal = new CompanionEndPortal(this);
    /** bring_sample («принеси такое же»): its search, craft question and hand-over; null for every other order. */
    CompanionSampleSearch sample;
    /** gather_block: what a block gives when broken, found, walked to and picked. */
    final CompanionPicking picking = new CompanionPicking(this);
    /** break_block: the standing block nearest to the player, broken and picked up, and with «отдай» given. */
    final CompanionBreakBlock breakBlock = new CompanionBreakBlock(this);
    /** hunt_drop: what a monster drops, fought for and picked up. */
    final CompanionMobDrops drops = new CompanionMobDrops(this);
    /** shear_sheep, milk_animal, collect_eggs, strip_log, harvest_hive, scoop_mob, scoop_block, fish: what a tool in hand gets. */
    final CompanionChores chores = new CompanionChores(this);
    private final java.util.EnumMap<CompanionPet, CompanionPetWork> petOrders = new java.util.EnumMap<>(CompanionPet.class);
    CompanionPetWork activePet;
    CompanionPetWork pet(CompanionPet kind) { return petOrders.get(kind); }
    final CompanionBlockBreaking breaking;
    final CompanionToolSense pickaxeSense, shovelSense;
    CompanionStoneSearch stoneSearch;
    final java.util.Deque<BlockPos> quarrySoil = new java.util.ArrayDeque<>();
    final Set<BlockPos> quarrySupports = new HashSet<>();
    int recoveryReplans;
    BlockPos blockedStair;
    long blockedStairSince;
    int blockedStairReplans;
    boolean quarryTried;
    /** Top of the own staircase: the way back out once the stone is collected. Null while mining on the surface. */
    BlockPos exitCell;
    int stairs;
    static final int MAX_STAIRS = 3;
    static final int MAX_MINE_DEPTH = 14;
    boolean selectingStone;
    /** Ticks in a row the stone choice has waited on its searches: past STONE_CHOICE_TICKS the own stairs are tried first. */
    int choosingTicks;
    static final int STONE_CHOICE_TICKS = 100;
    Job job;
    Phase phase;
    Phase afterWood;
    String requestedItem = "";
    /** What a digging job gathers: soil for gather_dirt, the ordered loose block for gather_loose. */
    CompanionGround ground = CompanionGround.SOIL;
    int requestedCount;
    int wantedStone;
    int gathered;
    int stoneCollectedBefore;
    BlockPos lastHarvestStand;
    int woodAttempts;
    int woodBeforeRequest;
    int craftAttempts;
    int transferred;
    int newChests;
    int cooldown;
    long deadline;
    long lastProgressTick;
    double bestDistance;
    net.minecraft.world.phys.Vec3 approachMoved;
    long approachUntil;
    BlockPos target;
    Path path;
    Set<BlockPos> standCells = Set.of();
    List<BlockPos> stoneCandidates;
    /** The last stone checked for being a step of his way back up (see mine). */
    BlockPos stepChecked;
    final Set<BlockPos> rejected = new HashSet<>();
    final Set<BlockPos> triedChests = new HashSet<>();
    BlockPos rememberedChest;
    /** His storage chest in another dimension, kept as saved until he is back there: a summon across dimensions goes through the save. */
    private CompoundTag storageElsewhere;
    BlockPos packTarget;
    CompanionActionResult packResult;
    int packedBenchBefore;
    BlockPos packedBenchFrom;
    BlockPos openedChest;
    BlockPos craftingStation;
    /** cutter_craft: the stonecutter the order counted on; null when no way leads to it. */
    BlockPos cutter;
    /** The remembered bench turned out unreachable on foot: this job sets down its own from the bag instead. */
    boolean benchHere;
    /** Afloat when a bench of his own is due: the dry cell he climbs out onto first (a bench is set down on land). */
    BlockPos shore;
    static final int NEAR_BENCH = 8;
    static final int BENCH_TRIP = 20;
    BlockPos placementAnchor;
    boolean placementMoving;
    boolean insideHouse;
    final List<BlockPos> placedChests = new ArrayList<>();
    /** The diamond mine he dug: saved with him, outlives a single work. */
    final CompanionMineSite mine = new CompanionMineSite();
    BlockPos workOrigin;
    boolean returnRouteBlocked;
    long nextReturnCheck;
    long returnBlockedSince;
    int returnMisses;
    final Set<java.util.UUID> huntTargets = new HashSet<>();
    final Set<java.util.UUID> huntDead = new HashSet<>();
    int huntKills;
    net.minecraft.world.phys.Vec3 orderProgressPosition;
    long orderProgressTime;
    /**
     * Watchdog for every work (game log 21.10: two minutes on one spot with «Проверяю подход к камню», then a faceless
     * timeout). Counted in work ticks, so paused work, wood gathering and an open bag do not age it.
     */
    public static final int STALL_TICKS = 20 * 90;
    int stallTicks;
    net.minecraft.world.phys.Vec3 stallAnchor;
    long stallSignature;
    final Set<String> stallSeen = new HashSet<>();
    /** Surface stone that is never reached: this long without stone and without walking anywhere new, then the own stairs. */
    public static final int SURFACE_STONE_TICKS = 20 * 20;
    /** Walking from face to face without a single new stone: this long, then the own stairs too. */
    public static final int SURFACE_WALK_TICKS = 20 * 60;
    int dryWalkTicks;
    /** Cells this stone order has dug: a block under one of them is never dug (no pit, no shaft). */
    final Set<BlockPos> dug = new HashSet<>();
    /** Faces whose walk failed, with where he stood then: tried again only once he has moved a few blocks. */
    final java.util.Map<BlockPos, BlockPos> offFoot = new java.util.HashMap<>();
    static final int OFF_FOOT_MOVE = 4;
    /** Choosing a face over a few ticks: the nearest on foot so far and the faces already compared. */
    CompanionRoute.Reach stoneChoice;
    final Set<BlockPos> stoneCompared = new HashSet<>();
    final List<BlockPos> stoneSingles = new ArrayList<>();
    static final int STONE_GROUP = 8;
    /** Searches that really ran (not «no stand cell») in one choice; with a face found, after this many he takes the best instead of comparing every face in reach. */
    int stoneSearches;
    static final int STONE_SEARCHES = 20;
    /** Farther than this a face with no route is walked to in legs (CompanionTravel). */
    static final int FAR_STONE = 12;
    static final int TRAVEL_SPOT = 10;
    BlockPos stoneTravel;
    int stoneTravels;
    final Set<BlockPos> travelFailed = new HashSet<>();
    int dryTicks;
    int dryGathered;
    net.minecraft.world.phys.Vec3 dryAnchor;
    /** mine_ore: one kind, counted in ore blocks broken; the drop gained is reported from the bag. */
    public static final int MAX_ORE = 16;
    CompanionOre.Kind ore;
    int oreWanted, oreMined, oreDropsBefore, oreFound, oreUnreachable, orePickaxeAttempts;
    boolean oreDone, oreChoosing, oreLootRetried, stoneLootRetried;
    /** Ticks the finished mine waited for its own drop to reach the bag: bounded, so a drop it cannot get ends the order honestly. */
    int oreLootWait;
    /** The autonomy's own ore deed: a batch to add, not the player's total — its bag is no answer and no part of the promise. */
    boolean oreBatch;
    /** The id of the item this ore order is about, as the bag names it. */
    String dropId() { return ore == null ? "" : BuiltInRegistries.ITEM.getKey(ore.drop).toString(); }
    /** How many of that drop the bag really holds: a block that makes it counts for what it gives (a redstone block is nine). */
    int oreHeld() { return ore == null ? 0 : owner.carriedOfDrop(dropId()); }
    /**
     * What an ore order really promises: what the bag holds of the drop, the drops lying about him and the ore blocks the one search
     * reaches — never past the number said. The same number is the task line, the promise and the result, so the player is told one
     * honest count and not a wish of sixteen over ten blocks (the owner, 27.11: «добыть золото (16 бл. руды)» on the task line, the
     * promise ten, and «накопал только 3 из 10»).
     */
    public int orePromise(String item, int count) {
        CompanionOre.Kind kind = CompanionOre.Kind.of(item);
        if (kind == null || !(owner.level() instanceof ServerLevel level)) return Math.max(1, count);
        boolean batch = CompanionEvents.autonomous();
        String drop = BuiltInRegistries.ITEM.getKey(kind.drop).toString();
        int held = batch ? 0 : owner.carriedOfDrop(drop);
        CompanionOre.Search search = new CompanionOre.Search(level, owner.blockPosition(), owner.getSearchRadius(), kind);
        for (int share = 0; share < 64 && !search.scan(level); share++) { }
        int found = (int) search.results(level).stream().filter(pos -> owner.errand.within(pos)).count();
        int onGround = CompanionPickUp.lying(level, owner.blockPosition(), owner.pickUpRadius(), drop, owner.getOwnerId());
        return orePromise(count, held, onGround, found);
    }
    /** The promise of an ore order from its parts: the number said, the drops he holds, those on the ground and the blocks about him. */
    public static int orePromise(int count, int held, int onGround, int available) {
        return Math.max(1, Math.min(count, held + onGround + available));
    }
    CompanionOre.Search oreSearch;
    List<BlockPos> oreCandidates;
    final Set<BlockPos> oreRejected = new HashSet<>();
    /** Shared obstructions across different veins. Keep their state so a changed block can be reconsidered. */
    final java.util.Map<BlockPos, BlockState> oreBlockedCells = new java.util.HashMap<>();
    /** hunt_animals: the kind (null — any), how many, kills by his own blows, the chase, and the bag before for the report. */
    public static final int MAX_GAME = 16;
    /** A leaf order may be a few stacks («два стака листвы», 128, «добудь 500 листвы»): the chain splits it into steps of a stack each, and the plan carries it in the same steps of 64. */
    public static final int MAX_LEAVES = 768;
    boolean gameForFood;
    /** How a hunt without a single animal begins its report; the plan then does not go on to the furnace. */
    public static final String NOTHING_HUNTED = "Никого не добыл";
    static final int CHASE_TICKS = 20 * 15;
    /** Hunting ground: his search radius, at least 32 (game log 22.10: «пускай ищет даже если еда далеко»); a chase goes 16 further. */
    int huntRadius() { return owner.autonomy().running() ? CompanionAutonomy.LEASH : Math.clamp(owner.getSearchRadius(), 32, CompanionEntity.MAX_SEARCH_RADIUS); }
    CompanionGame.Kind game, gameLastKind;
    int gameWanted, gameKills;
    java.util.UUID gameTarget;
    long gameSince;
    double gameBest;
    float gameHealth;
    BlockPos gameAnchor;
    final java.util.Map<java.util.UUID, Long> gameSkipped = new java.util.HashMap<>();
    final Set<CompanionGame.Kind> gameKinds = new HashSet<>();
    BlockPos gameTravel;
    int gameTravels;
    final java.util.Map<net.minecraft.world.item.Item, Integer> gameBagBefore = new java.util.HashMap<>();
    /** While choosing the next ore: those no walk from here reaches, and those no tunnel from here reaches. */
    final Set<BlockPos> oreOffFoot = new HashSet<>(), oreNoTunnel = new HashSet<>();
    /** Cells of the own tunnel still to dig, in order; the top of its stairs is the way back out. */
    final java.util.Deque<BlockPos> oreTunnel = new java.util.ArrayDeque<>();
    BlockPos oreExit;
    /**
     * Iron for a tool, inside one work: ingots needed, the tool, and whether the running ore or furnace stage is only
     * this preparation. The ore the order itself is about waits in the saved fields until the tool is made.
     */
    int ironNeeded, ironMines, ironSmelts;
    String ironTool = "";
    int ironToolCount;
    boolean ironPrep;
    CompanionOre.Kind goalOre;
    int goalOreWanted, goalOreMined;
    BlockPos goalOreExit;
    /** Where the work goes on after stone was mined for something else (a pickaxe, a furnace). */
    Phase afterStone;
    /** bench_craft: only walk to the bench and craft, nothing is gathered for it. */
    boolean craftOnly;
    /** smelt_items without a number: everything of the raw material carried, at most a stack (client PlannedAction.ALL_CARRIED). */
    public static final int ALL_CARRIED = 0;
    /**
     * An order for every block of a kind («все заборы», «все такие блоки»): the count is not guessed on the client — the
     * server resolves it against the search box, so it is every such block that really stands there, and none is invented.
     */
    public static final int ALL_VISIBLE = -1;
    /**
     * store_items of a deed of his own (CompanionAutonomy): like «resources» (tools, armour, food, bench and chest stay), and the
     * stock he keeps stays too — logs and stone up to his stock, soil for supports. Never sent by the model.
     */
    public static final String SURPLUS = "surplus";
    static final int MAX_FURNACES = 8;
    /** One coal smelts eight items: a player splits a big batch into furnaces of about that much. */
    static final int ITEMS_PER_FURNACE = 8;
    static final int FURNACE_GROUP = 10;
    /** Smelting: the raw material and the real furnaces in use; each lot remembers what in its furnace is ours. */
    CompanionSmelting.Recipe smelt;
    int smeltCount;
    boolean smeltAll;
    boolean mixedMeat;
    int mixedCooked, mixedKinds;
    final Set<net.minecraft.world.item.Item> mixedInputs = new HashSet<>();
    final List<Lot> lots = new ArrayList<>();
    final Set<BlockPos> triedFurnaces = new HashSet<>();
    BlockPos heading;
    boolean ownFurnaceFailed;
    /** A smoker was made or set down for this batch, or could not be: not tried again. */
    boolean smokerTried;
    /** Tries to get out of a cut below the bench before the order gives up on it; for a bench chosen with no walk to it, the self-rescues begun when it was chosen (-1: none such) and the ticks waited for the next. */
    int benchClimbs, benchCutRescues = -1, benchCutWait;
    /** Where the furnace goes when there was no room for it where he stood: the place of the order. */
    BlockPos furnaceRoom;
    boolean furnacesShort;
    int furnacesPlaced;
    static final class Lot {
        final BlockPos pos;
        final boolean placed;
        int count, outputBefore, ready, taken, rawBack, fuelOurs, fuelTheirs, misses;
        net.minecraft.world.item.Item fuelPut;
        boolean loaded, emptied, gaveUp, stuck, stalled;
        long progressTick;
        Lot(BlockPos pos, boolean placed) { this.pos = pos.immutable(); this.placed = placed; }
        boolean open() { return loaded && !emptied && !gaveUp; }
    }
    /** hunt_mobs. A hunt for a drop is no such fight: the player is still stood up for while it goes on. */
    boolean isHunting() { return job == Job.HUNT && phase != Phase.DROPS; }
    /** Either of them: the fight goes where the order's monsters are, not only by the player's side. */
    boolean fightsByOrder() { return job == Job.HUNT; }
    boolean isHuntTarget(java.util.UUID id) { return huntTargets.contains(id); }
    void hitEnemy(LivingEntity enemy) {
        if (job == Job.HUNT && huntTargets.contains(enemy.getUUID())) {
            orderProgressTime = owner.level().getGameTime();
            if (!enemy.isAlive() && huntDead.add(enemy.getUUID())) huntKills++;
        }
        if (job == Job.GAME && enemy instanceof net.minecraft.world.entity.animal.Animal animal && CompanionGame.Kind.of(animal) != null) {
            orderProgressTime = owner.level().getGameTime();
            if (!animal.isAlive() && huntDead.add(animal.getUUID())) { gameKills++; gameTravels = 0; gameLastKind = CompanionGame.Kind.of(animal); gameKinds.add(gameLastKind); }
        }
    }
    /** pick_up_nearby: what he went for, the bag count before, and when the order began. */
    CompanionPickUp.Meaning pickUp;
    int pickUpBefore;
    long pickUpSince;
    /** go_to_place: the marker's point and name he walks to; «home» when the walk is home, with no marker of that name. */
    BlockPos placeGoal;
    String placeName = "";
    boolean placeHome;
    long taskId;
    long completedId = -1;
    CompanionActionResult completedResult;

    public long activeTaskId() { return isActive() ? taskId : 0; }
    public CompanionActionResult taskResult(long id) {
        if (completedId == id) return completedResult;
        // The work that walked into a Nether portal is finished by his arrival on the other side, a tick later: not lost meanwhile.
        if (owner.errand.arriving(id)) return null;
        CompanionActionResult parked = owner.batches().parkedResult(id);
        return parked != null ? parked : isActive() && taskId == id ? null : CompanionActionResult.cancelled("Работа была прервана другой командой.");
    }

    public CompanionWork(CompanionEntity owner) {
        this.owner = owner; house = new CompanionHouse(owner); templateHouse = new CompanionHouse(owner, true); breaking = new CompanionBlockBreaking(owner); expedition = new CompanionExpedition(this); obsidian = new CompanionObsidian(this); portal = new CompanionPortalBuild(this); cobbleGen = new CompanionCobbleGen(this); golem = new CompanionGolem(this);
        for (var kind : CompanionPet.values()) petOrders.put(kind, new CompanionPetWork(this, kind));
        pickaxeSense = new CompanionToolSense(owner, "pickaxe", ItemTags.PICKAXES, Blocks.STONE.defaultBlockState());
        shovelSense = new CompanionToolSense(owner, "shovel", ItemTags.SHOVELS, Blocks.DIRT.defaultBlockState());
    }
    public boolean isActive() { return job != null; }
    /** The errand's work walks to its portal itself: the goal that leads a walk to a portal on an order stays out of it. */
    boolean leadsPortalWalk() { return job == Job.ERRAND; }
    /** Busy with a block, or on a scaffold column (climbing, standing, coming down): the pickup of drops from the ground does not start then (CompanionLoot.canChase). */
    boolean swinging() { return breaking.swinging() || job == Job.HOUSE && templateJob && templateHouse.scaffolding(); }
    boolean allowsRouteRecovery() {
        // Inside our own stair descent, walls around and the next cell above are the plan, not a trap. The generic
        // escape used to fill those stairs with soil and break their steps. It acts only once the walk back is confirmed gone.
        if (survey != null || guide != null || caveExit != null || rowing != null || roomEntry != null) return false;
        if (isActive() && phase == Phase.MINE && !quarrySupports.isEmpty() && !returnRouteBlocked) return false;
        // The own ore tunnel is the same: its walls are not a trap, and the way back is the tunnel itself.
        if (isActive() && phase == Phase.ORE && oreExit != null) return false;
        // The mine expedition walks and digs its own cells: its walls are the plan, not a trap, unless rock shuts the climb.
        if (isActive() && job == Job.EXPEDITION) return expedition.cuttingOut();
        // The stairs cut up to a player who stands higher are the plan too.
        if (isActive() && handOver.climb.running()) return false;
        // Roofs and crowns are interaction targets, not movement destinations.
        return !isActive() || job != Job.HOUSE && job != Job.PEN && phase != Phase.WOOD
                || workOrigin != null && owner.getY() < workOrigin.getY() - 1.25;
    }
    /**
     * gather_block and mine_obsidian take the drop of what they broke only after stepping down their own column, dismantling it
     * behind them (PATH7): a drop resting on the column waits while the column comes down — it falls with the soil. A column held
     * for a drop (CompanionPillar.tickHeld) stands instead, and the drop on it is taken from its top now. A drop on a block beside
     * the column is no column's — it is taken from where he stands, or it is out of reach once he is down (19.11).
     */
    boolean holdsDropsForItsColumn() {
        return job != null && (job == Job.OBSIDIAN || job == Job.BLOCK)
                && (owner.temporaryPillar.isRecovering() || owner.temporaryBridge.isRecovering());
    }

    String currentDescription() { return CompanionWorkText.currentDescription(this, guide); }
    String taskDescription() { return CompanionWorkText.taskDescription(this); }
    String jobName() { return CompanionWorkText.jobName(this); }
    /** Job and phase in short, for the GameTest observer. */
    String watchPhase() { return job == null ? "" : job + "/" + phase; }
    String diagnosticState() {
        return "taskId=" + taskId + ",completedId=" + completedId + ",job=" + job + ",phase=" + phase + ",afterWood=" + afterWood + ",item=" + requestedItem
                + ",count=" + requestedCount + ",gathered=" + gathered + ",wantedStone=" + wantedStone
                + ",transferred=" + transferred + ",target=" + target + ",craftingStation=" + craftingStation
                + ",woodAttempts=" + woodAttempts + ",craftAttempts=" + craftAttempts
                + ",origin=" + workOrigin + ",returnBlocked=" + returnRouteBlocked + ",deadline=" + deadline + ",breaking=" + breaking.diagnosticState()
                + (job == Job.SMELT && smelt != null ? ",smelt=" + BuiltInRegistries.ITEM.getKey(smelt.input()) + "x" + smeltCount + ",furnaces="
                        + lots.stream().map(lot -> lot.pos.toShortString() + ":" + lot.count + "/" + lot.ready + (lot.loaded ? "L" : "") + (lot.emptied ? "E" : "") + (lot.gaveUp ? "G" : "")).toList() : "");
    }
    public void pause() {
        breaking.reset();
        resetApproach();
        if (caveExit != null) caveExit.pause();
    }

    /** Ticks the creeper guard held the work off are not the order's: its deadline, and an expedition's step time, move by them. */
    void credit(long ticks) {
        if (job == Job.EXPEDITION) expedition.credit(ticks);
        else if (job != null) deadline += ticks;
    }

    /**
     * Stone materials this work still needs in the bag; an escape pillar must not use them (review 22.10, В8: the furnace stone
     * of the iron chain went under his feet). A stone order keeps all its stone.
     */
    int stoneReserve() {
        if (job == null) return 0;
        if (job == Job.STONE) return Integer.MAX_VALUE;
        int need = 0;
        if (job == Job.SMELT || !ironTool.isEmpty() || "minecraft:furnace".equals(requestedItem)) {
            need += CompanionCraftCosts.stoneCost("minecraft:furnace");
            if (smelt != null && new ItemStack(smelt.input()).is(ItemTags.STONE_CRAFTING_MATERIALS)) need += smeltCount;
        }
        if (job == Job.CRAFT || job == Job.ORE || job == Job.PLACE_CHEST) need += CompanionCraftCosts.stoneCost(requestedItem) * Math.max(1, requestedCount);
        return need;
    }

    /** The species of logs the work cuts: named by a wood order, chosen by a building; null for any. */
    CompanionWoodKind woodKind() { return job == Job.WOOD ? CompanionWoodKind.of(requestedItem) : job == Job.HOUSE && templateJob ? templateHouse.logKind() : null; }
    /** The building this order waits to have placed (CompanionBuildPlacement), or null. */
    CompanionHouse awaitingHouse() { return job == Job.HOUSE && templateJob && templateHouse.awaiting() ? templateHouse : null; }
    /** The template building this work builds right now (not one left unfinished, not one still waiting for its place): it alone sets things aside. */
    private CompanionHouse building() { return job == Job.HOUSE && templateJob && !templateHouse.awaiting() ? templateHouse : null; }
    /** The template building whose unbuilt cells are set aside: the one this order builds (also while it waits for its place), or one left unfinished. What they need is its material, not path lights or tools. */
    private CompanionHouse holding() { return job == Job.HOUSE && templateJob || templateHouse.unfinished() ? templateHouse : null; }
    /** Stone is held back for a building only while its own order runs or waits for its place: one left unfinished takes none from a stone order (torches are kept for it, buildingNeeds). */
    int buildingStone() { return job == Job.HOUSE && templateJob ? templateHouse.stoneReserve() : 0; }
    /** What the scaffolding left on the ground, said with the end of whatever order it is (once). */ private String houseNote() { return job == Job.HOUSE && templateJob ? templateHouse.takeLost() : ""; }
    int buildingNeeds(net.minecraft.world.item.Item item) { var now = holding(); return now == null ? 0 : now.reserved(item); }
    boolean buildingGround(BlockPos pos) { var now = building(); return now != null && now.holds(pos); }
    /** A step of a building (a block set down or cleared, a scaffold block up or down) is progress: the time of the order starts again. */
    void progressed() { deadline = Math.max(deadline, owner.level().getGameTime() + 20 * 600); }

    /** Wood in the bag is for the work (house, tools, chest, fuel) unless the work is only walking, fighting or handing over. */
    boolean woodSpareForSupports() {
        return job == null || job == Job.COME || job == Job.COURSE || job == Job.HUNT || job == Job.GIVE || job == Job.DIRT || job == Job.PLACE;
    }

    public CompanionActionResult start(String action, String item, int count) {
        return start(action, item, count, "near_player");
    }

    CompanionActionResult guideLandmark(LandmarkMemory.Entry landmark) {
        if (landmark == null || !owner.level().dimension().location().toString().equals(landmark.dimension()))
            return CompanionActionResult.blocked("Я здесь такого места не помню.");
        return beginGuide(new CompanionLandmarkGuide(this, landmark));
    }

    CompanionActionResult guideDeath(net.minecraft.core.GlobalPos death) {
        return beginGuide(new CompanionLandmarkGuide(this, death));
    }

    BlockPos guideDiveTarget() { return guide == null ? null : guide.diveTarget(); }

    /** The sight he leads the player to, in the accusative; null when no such walk. */
    String guideLabel() { return job == Job.GUIDE && guide != null ? guide.label() : null; }

    private CompanionActionResult beginGuide(CompanionLandmarkGuide destination) {
        if (CompanionEvents.guideBusy(owner))
            return CompanionActionResult.blocked("Сейчас я занят и не могу начать маршрут.");
        owner.setFollowing(false);
        owner.travel().reset();
        guide = destination;
        job = Job.GUIDE;
        phase = Phase.GUIDE;
        taskId++;
        deadline = owner.level().getGameTime() + 20L * CompanionCourse.LIMIT_SECONDS;
        String answer = "Пойдём, покажу " + guide.label() + ".";
        owner.workStatus(answer);
        return CompanionActionResult.accepted(answer);
    }

    CompanionActionResult surveyTerrain(String topic) {
        if (owner.hasActiveWorkOrder() || owner.fighting() || owner.isSelfRescuing() || owner.hasPendingLoot())
            return CompanionActionResult.ok(dev.aicompanion.terrain.TerrainSurvey.glance(owner, topic));
        survey = new dev.aicompanion.terrain.TerrainSurvey(owner, topic);
        job = Job.SURVEY;
        phase = Phase.SURVEY;
        taskId++;
        deadline = owner.level().getGameTime() + 120;
        owner.getNavigation().stop();
        owner.syncWorkState();
        return CompanionActionResult.accepted("Сейчас осмотрюсь.");
    }

    CompanionActionResult beginCourse(String item, int count) {
        var refusal = course.begin(item, count);
        if (refusal != null) return refusal;
        job = Job.COURSE;
        phase = Phase.COURSE;
        deadline = owner.level().getGameTime() + 20L * (CompanionCourse.LIMIT_SECONDS + 60);
        return null;
    }

    void beginPetSearchInHabitat(ServerLevel level) {
        course.cancel();
        route.stop();
        owner.travel().reset();
        resetTarget();
        job = Job.PET;
        phase = Phase.PET;
        deadline = level.getGameTime() + 20L * 600;
        activePet.beginHabitatSearch(level);
    }

    public CompanionActionResult start(String action, String item, int count, String location) { return start(action, item, count, location, "auto"); }

    /** {@code cell}: a container slot, the packed position of an aimed block, or «auto». */
    public CompanionActionResult start(String action, String item, int count, String location, String cell) {
        cancel();
        if (!(owner.level() instanceof ServerLevel level)) return CompanionActionResult.failed("Для работы нужен загруженный мир.");
        if ("find_cave_exit".equals(action)) return CompanionCaveExit.start(this, level, item, count, location);
        if (CompanionBoatCrossing.ACTION.equals(action)) return CompanionBoatCrossing.start(this, level, item, count, location, cell);
        CompanionActionResult switchedOff = CompanionChests.switchedOff(owner, action, location);
        if (switchedOff != null) return switchedOff;
        if (!"walk_heading".equals(action) && !dev.aicompanion.client.CompanionSampleOrder.ACTION.equals(action) && !CompanionChests.countOk(action, count, location)) return CompanionChests.COUNT_REFUSED;
        String startNote = ""; insideHouse = "inside_house".equals(location); chests.kind = CompanionChests.kindFor(action, location);
        chests.homeOnly = "store_items".equals(action) && CompanionChests.HOME.equals(location);
        if (!insideHouse && chests.kind == null && !chests.homeOnly && !"near_player".equals(location)) return CompanionActionResult.failed("Неизвестное место выполнения.");
        if (chests.homeOnly) {
            var home = owner.places.home();
            if (home == null) return CompanionActionResult.failed("Не знаю, где наш дом.");
            chests.homePos = home.pos();
        }
        boolean aimedBlock = dev.aicompanion.client.CompanionBlockOrder.ACTION.equals(action);
        String containerCell = aimedBlock ? "auto" : cell;
        if (!CompanionContainers.cellOk(chests.kind, containerCell, "take_items".equals(action))) return CompanionActionResult.failed("У этого блока нет такой ячейки.");
        chests.cell = containerCell == null ? "auto" : containerCell;
        if (insideHouse && !house.interiorAvailable(level)) return CompanionActionResult.blocked("Не могу подтвердить, где сейчас наш дом. Снаружи вместо этого ставить не буду.");
        switch (action) {
            case CompanionSleep.ACTION -> {
                var refusal = owner.sleep.begin(level);
                if (refusal != null) return refusal;
                job = Job.SLEEP; phase = Phase.SLEEP;
            }
            case CompanionHorse.TAME, CompanionHorse.RIDE -> {
                var result = owner.horse.begin(level, action, count, item);
                if (result != null) return result;
                job = Job.HORSE; phase = Phase.HORSE;
            }
            case "tame_cat", "find_cat", "sit_cat", "follow_cat", "tame_dog", "find_dog", "sit_dog", "follow_dog",
                 "tame_parrot", "find_parrot", "sit_parrot", "follow_parrot" -> {
                var pet = pet(CompanionPet.byId(action.substring(action.indexOf('_') + 1)));
                var immediate = pet.begin(level, action, item, count);
                if (immediate != null) return immediate;
                activePet = pet;
                job = Job.PET; phase = Phase.PET;
            }
            case "gather_stone" -> { job = Job.STONE; phase = Phase.PICKAXE; wantedStone = count; }
            case "gather_dirt" -> { job = Job.DIRT; phase = Phase.SHOVEL; ground = CompanionGround.SOIL; }
            case "gather_loose" -> {
                CompanionGround loose = CompanionGround.of(item);
                if (loose == null || !loose.isLoose()) return CompanionActionResult.failed("Умею копать только песок, красный песок, гравий и кремень.");
                if (loose == CompanionGround.FLINT && count > CompanionFlint.MAX_ORDER) return CompanionActionResult.failed("Кремня за раз можно добыть от 1 до " + CompanionFlint.MAX_ORDER + ".");
                job = Job.DIRT; phase = Phase.SHOVEL; ground = loose;
            }
            case "gather_wood" -> { job = Job.WOOD; phase = Phase.WOOD; }
            case "prepare_craft" -> {
                if (!CompanionCraftCosts.supportsCraft(item, count)) return CompanionActionResult.failed("Эту цепочку пока не умею подготавливать самостоятельно.");
                job = Job.CRAFT; phase = Phase.CRAFT;
            }
            // Any recipe whose bench is a few steps away: walk there and craft once; materials are not gathered.
            // The same for a stonecutter a few steps away that makes the item from less (CompanionPlacement.cutterWalk).
            case "bench_craft", "cutter_craft" -> { job = Job.CRAFT; phase = Phase.CRAFT; }
            case "store_items" -> { job = Job.STORE; phase = Phase.STORE; }
            case "take_items" -> { job = Job.TAKE; phase = Phase.STORE; }
            case dev.aicompanion.client.CompanionSampleOrder.ACTION -> {
                var key = item == null ? null : ResourceLocation.tryParse(item);
                if (key == null || !BuiltInRegistries.ITEM.containsKey(key) || BuiltInRegistries.ITEM.get(key) == Items.AIR
                        || count < 1 || count > dev.aicompanion.client.CompanionSampleOrder.MAX_COUNT)
                    return CompanionActionResult.failed("Покажи, какой предмет и сколько принести.");
                var player = owner.getOwnerPlayer();
                if (player == null) return CompanionActionResult.failed("Не вижу тебя рядом.");
                sample = new CompanionSampleSearch(this, BuiltInRegistries.ITEM.get(key), player.blockPosition());
                job = Job.TAKE; phase = Phase.STORE;
            }
            case "sort_chests" -> { job = Job.SORT; phase = Phase.SORT; }
            case "place_chest" -> { job = Job.PLACE_CHEST; phase = Phase.STORE; }
            case "place_block" -> {
                var id = ResourceLocation.tryParse(item);
                if (id == null || BuiltInRegistries.BLOCK.getOptional(id).isEmpty() || BuiltInRegistries.BLOCK.get(id) == Blocks.AIR)
                    return CompanionActionResult.failed("Неизвестный блок для установки.");
                if (!"minecraft:chest".equals(item) && count != 1) return CompanionActionResult.failed("Эти блоки пока ставлю по одному.");
                job = Job.PLACE_CHEST; phase = Phase.STORE;
            }
            case "come" -> { job = Job.COME; phase = Phase.RETURN; }
            case "enter_room" -> { var refusal = CompanionRoomEntry.begin(this, level); if (refusal != null) return refusal; }
            case "walk_heading" -> { var refusal = beginCourse(item, count); if (refusal != null) return refusal; }
            case "fill_bucket" -> { CompanionActionResult refusal = owner.waterFill.begin(count, CompanionEvents.goalDispatching()); if (refusal != null) return refusal; job = Job.WATER; phase = Phase.WATER; }
            case "gather_block" -> { CompanionActionResult refusal = picking.begin(item, count); if (refusal != null) return refusal; job = Job.BLOCK; phase = Phase.BLOCK; }
            case "break_block", "break_give", dev.aicompanion.client.CompanionBlockOrder.ACTION -> {
                CompanionActionResult refusal = aimedBlock ? breakBlock.beginTarget(level, item, cell) : breakBlock.begin(item, "break_give".equals(action));
                if (refusal != null) return refusal;
                job = Job.BREAK; phase = Phase.BREAK;
            }
            case "mine_obsidian" -> { CompanionActionResult refusal = obsidian.begin(count); if (refusal != null) return refusal; job = Job.OBSIDIAN; phase = Phase.OBSIDIAN; }
            case "build_cobble_gen" -> { CompanionActionResult refusal = cobbleGen.begin(item); if (refusal != null) return refusal; job = Job.COBBLE_GEN; phase = Phase.COBBLE; }
            case "build_golem" -> { CompanionActionResult refusal = golem.begin(item); if (refusal != null) return refusal; job = Job.GOLEM; phase = Phase.GOLEM; }
            case "build_portal" -> { CompanionActionResult answer = portal.begin(item); if (answer != null) return answer; job = Job.PORTAL; phase = Phase.PORTAL; }
            case "open_end_portal" -> { CompanionActionResult answer = endPortal.begin(); if (answer != null) return answer; job = Job.PORTAL; phase = Phase.PORTAL; }
            case "compost_items" -> { CompanionActionResult refusal = composting.begin(item, count); if (refusal != null) return refusal; job = Job.COMPOST; phase = Phase.COMPOST; }
            case "compost_meal" -> { CompanionActionResult refusal = composting.begin(item, count, true); if (refusal != null) return refusal; job = Job.COMPOST; phase = Phase.COMPOST; }
            case "disenchant_item" -> { CompanionActionResult refusal = grinding.begin(item, count); if (refusal != null) return refusal; job = Job.GRIND; phase = Phase.GRIND; }
            case "give_items" -> {
                if (!"logs".equals(item) && !"food".equals(item) && !"all".equals(item) && (ResourceLocation.tryParse(item) == null || !BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse(item))))
                    return CompanionActionResult.failed("Не понял, какой предмет отдать.");
                job = Job.GIVE; phase = Phase.HAND;
            }
            case "shear_sheep", "milk_animal", "collect_eggs", "strip_log", "harvest_hive", "scoop_mob", "scoop_block", "fish" -> { CompanionActionResult refusal = chores.begin(action, item, count); if (refusal != null) return refusal; job = Job.CHORE; phase = Phase.CHORE; }
            case "nether_go", "nether_back" -> { CompanionActionResult answer = owner.errand.begin(action, level); if (answer != null) return answer; job = Job.ERRAND; phase = Phase.ERRAND; }
            case "hunt_mobs" -> { job = Job.HUNT; phase = Phase.FIGHT; }
            case "hunt_drop" -> { CompanionActionResult refusal = drops.begin(item, count); if (refusal != null) return refusal; job = Job.HUNT; phase = Phase.DROPS; }
            case "hunt_animals" -> {
                game = CompanionGame.Kind.of(item);
                if (game == null && !CompanionGame.anyKind(item)) return CompanionActionResult.failed("Не понял, на кого охотиться: корова, свинья, овца, курица или кролик.");
                if (count > MAX_GAME) return CompanionActionResult.failed("За раз добываю до " + MAX_GAME + " животных.");
                job = Job.GAME; phase = Phase.CHASE; gameWanted = count;
                gameForFood = CompanionGame.foodRun(item);
            }
            case "smelt_items" -> {
                smelt = CompanionSmelting.resolve(level, item, items.carriedItems());
                if (smelt == null && CompanionGame.ANY_MEAT.equals(item)) return CompanionActionResult.failed("У меня нет сырого мяса, жарить нечего.");
                if (smelt == null) return CompanionActionResult.failed("Это в печи не переплавляется: в рецептах мира такой плавки нет.");
                int carried = CompanionSmelting.count(items.carriedItems(), smelt.input());
                if (carried == 0) return CompanionActionResult.failed("У меня нет «" + new ItemStack(smelt.input()).getHoverName().getString() + "» для печи.");
                // Like a player: what is in the bag goes in; a shortfall is said at the end, not hidden.
                smeltAll = count == ALL_CARRIED;
                mixedMeat = smeltAll && CompanionGame.ANY_MEAT.equals(item);
                mixedCooked = mixedKinds = 0;
                mixedInputs.clear();
                if (smeltAll) count = Math.min(64, carried);
                smeltCount = Math.min(count, carried);
                job = Job.SMELT; phase = Phase.FURNACE;
            }
            case "collect_smelt" -> {
                String refused = owner.batches().collectRefusal(item);
                if (refused != null) return CompanionActionResult.failed(refused);
                job = Job.SMELT; phase = Phase.COOK;
            }
            case "farm_crops", "harvest_crops", "use_bone_meal" -> {
                // A pumpkin or a melon hung in the air is no field: the block of the fruit lies about him, so it is taken as it
                // lies before the field's own harvest — the one search answers first, as for every obtain (a stem's fruit is a
                // block, and one the player set down himself is the order's too).
                CompanionCrops.Kind fruit = "harvest_crops".equals(action) ? CompanionCrops.Kind.of(item) : null;
                if (fruit != null && fruit.stem()) {
                    var lying = CompanionWaySearch.available(owner, level, fruit.produce, CompanionPicking.requested(owner, level, fruit.produce));
                    if (lying.some()) {
                        int wanted = count > 0 ? Math.min(count, lying.count()) : lying.count();
                        CompanionActionResult started = picking.begin(BuiltInRegistries.ITEM.getKey(fruit.produce).toString(), Math.max(1, wanted));
                        if (started == null) { job = Job.BLOCK; phase = Phase.BLOCK; break; }
                    } else CompanionWaySearch.skipped(owner.diagnosticTrace(), fruit.produce, "плода рядом нет — своё дело поля (harvest_crops)");
                }
                String problem = farming.begin(action, item, count);
                if (problem != null) return CompanionActionResult.failed(problem);
                job = Job.FARM; phase = Phase.FARM;
            }
            case "build_house" -> {
                if (count != 1) return CompanionActionResult.failed("Пока строю один небольшой дом.");
                // A name or kind builds that building, no name the plank house; «дострой» goes on with what is unfinished and begins nothing (CompanionHouseOrders).
                var order = CompanionHouseOrders.start(owner, house, templateHouse, item);
                if (order.refusal() != null) return order.refusal();
                templateJob = order.template(); startNote = order.note(); job = Job.HOUSE; phase = Phase.BUILD;
            }
            case "build_pen" -> { CompanionActionResult refusal = pen.begin(item, count); if (refusal != null) return refusal; job = Job.PEN; phase = Phase.PEN; }
            case "breed_animals" -> { CompanionActionResult refusal = breeding.begin(item, count); if (refusal != null) return refusal; job = Job.BREED; phase = Phase.BREED; }
            case "scout_traders" -> { CompanionActionResult refusal = scouting.begin(); if (refusal != null) return refusal; job = Job.SCOUT; phase = Phase.SCOUT; }
            case "trade_items" -> { CompanionActionResult refusal = trading.begin(item); if (refusal != null) return refusal; job = Job.TRADE; phase = Phase.TRADE; }
            case "mine_ore" -> {
                ore = CompanionOre.Kind.of(item);
                if (ore == null) return CompanionActionResult.failed("Не понял, какую руду добыть: уголь, железо, медь, лазурит, золото, редстоун, алмазы или изумруды.");
                if (count > MAX_ORE) return CompanionActionResult.failed("За раз добываю до " + MAX_ORE + " блоков руды.");
                // The bag answers first, as every obtain does: an order it already holds in full — a redstone block is nine
                // redstone — is done without a dig, though an ore block lies about. The autonomy's own deed is a batch (gather
                // this many more), so what he already holds is no answer for it and no part of its promise.
                boolean batch = CompanionEvents.autonomous();
                int held = batch ? 0 : oreHeld();
                // A block that gives the ore's item lies about him — a lapis block is nine lapis, a gold block nine gold, even
                // one the player set down himself: its material is taken as it lies, and the ore is dug only when no block of
                // it is here. The one search answers first, as it does for every obtain (a lapis block in the air is no ore).
                List<CompanionPickable.Source> storage = CompanionPickable.storage(level, ore.drop);
                Item lying = storage.isEmpty() ? ore.drop : storage.getFirst().block().asItem();
                CompanionReach.Available blocks = CompanionWaySearch.available(owner, level, lying, CompanionPicking.requested(owner, level, lying));
                // The bag answers where it meets the count the plan asked for: an order for one more is planned with a count
                // over what he holds, so the mine digs then (CompanionServerPlanPort), and the errand's own replan keeps its count.
                if (held >= count) { job = Job.ORE; phase = Phase.ORE_PICK; oreBatch = batch; oreWanted = count; break; }
                if (blocks.some()) {
                    // The promise is what lies there, never more than what is still missing: one redstone block over a four-redstone
                    // order with two redstone in the bag is one block of it, and the nine it gives meet the order in the bag.
                    CompanionActionResult started = picking.begin(BuiltInRegistries.ITEM.getKey(lying).toString(), Math.max(1, Math.min(count - held, blocks.count())));
                    if (started == null) { job = Job.BLOCK; phase = Phase.BLOCK; break; }
                }
                // The promise of the mine is what the world and the bag really give — what he already holds, the drops on the ground
                // and the blocks the one search reaches — never the number said when there is less (the owner, 26.11: «добудь
                // редстоуна» over one block of ore is one, and the work reports that, not four). The mine's own scan grows it to
                // what it finds, and the bag answers at the end: the promise met in it is the order done, never «не справился»
                // (CompanionOreMining.finishOre).
                job = Job.ORE; phase = Phase.ORE_PICK; oreBatch = batch;
                oreWanted = orePromise(item, count);
            }
            case "dig_for_diamonds" -> {
                if (count > 16) return CompanionActionResult.failed("За раз ищу до 16 алмазов.");
                job = Job.EXPEDITION; phase = Phase.EXPEDITION;
            }
            case "pick_up_nearby" -> {
                pickUp = CompanionPickUp.of(item);
                if (pickUp == null) return CompanionActionResult.failed("Не понял, что подобрать: «" + item + "».");
                job = Job.PICK_UP; phase = Phase.PICKUP; if (owner.level() instanceof ServerLevel here) CompanionPickUp.leave(here, owner.blockPosition(), owner.pickUpRadius(), pickUp); // «всё, кроме …»
            }
            // «Иди к колодцу»: the marker is found again here, so a stale name in a plan is answered honestly. «Дом» with
            // no marker of that name is the home he knows, as the trip of a store order walks to it.
            case "go_to_place" -> {
                CompanionEntity.PlaceTarget target = owner.placeTarget(item);
                if (!target.refusal().isEmpty()) return CompanionActionResult.failed(target.refusal());
                placeGoal = target.pos(); placeName = target.name(); placeHome = target.home();
                job = Job.PLACE; phase = Phase.PLACE;
            }
            default -> { return CompanionActionResult.failed("Неизвестная работа."); }
        }
        taskId++;
        craftOnly = "bench_craft".equals(action) || "cutter_craft".equals(action);
        workOrigin = stoneMining.miningOrigin(); returnRouteBlocked = false; nextReturnCheck = returnBlockedSince = 0; returnMisses = 0;
        quarrySupports.clear(); recoveryReplans = 0;
        stepChecked = null;
        blockedStair = null; blockedStairReplans = 0;
        placementAnchor = owner.autonomy().running() ? owner.autonomy().center()
                : owner.getOwnerPlayer() == null ? owner.blockPosition() : owner.getOwnerPlayer().blockPosition();
        if (insideHouse) placementAnchor = house.interiorAnchor();
        placementMoving = false;
        placedChests.clear();
        orderProgressPosition = owner.position(); orderProgressTime = level.getGameTime(); comeBack.forget(); huntTargets.clear(); huntDead.clear(); huntKills = 0; hunting.retreating = false;
        if (job == Job.HUNT && phase != Phase.DROPS) {
            for (var monster : level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class,
                    new AABB(placementAnchor).inflate(18), monster -> CompanionCombat.hostile(monster) && monster.isAlive() && monster.distanceToSqr(placementAnchor.getCenter()) <= 18 * 18
                            && owner.fairTarget(monster, owner.provokes(monster) || CompanionCombat.ordered(monster)))) huntTargets.add(monster.getUUID());
            owner.enableProtectionForWork();
        }
        requestedItem = action.equals("place_chest") ? "minecraft:chest" : item == null ? "" : action.equals("build_house") ? CompanionBuildPlacement.Site.nameOf(item) : item;
        requestedCount = count;
        if ((job == Job.TAKE || job == Job.GIVE) && "all".equals(item)) requestedCount = 27 * 64;
        gathered = woodAttempts = craftAttempts = transferred = newChests = 0;
        stoneCollectedBefore = owner.collectedStone(); lastHarvestStand = null;
        // Gathering wood, finishing its crown, collecting drops, returning and crafting are
        // real prerequisite stages. A single three-minute budget used to expire before mining began.
        if (job != Job.COURSE) deadline = level.getGameTime() + 20L * (job == Job.CHORE && chores.fishes() ? CompanionFishing.LIMIT_SECONDS + 60 : job == Job.SCOUT ? CompanionScouting.WORK_SECONDS : job == Job.TRADE ? CompanionTrading.WORK_SECONDS : roomEntry != null ? CompanionRoomEntry.LIMIT_SECONDS : 600);
        rejected.clear(); triedChests.clear(); chests.unreachable = chests.lidShut = null; stoneCandidates = null; stoneLootRetried = false;
        lots.clear(); triedFurnaces.clear(); heading = furnaceRoom = null; ownFurnaceFailed = furnacesShort = smokerTried = false; furnacesPlaced = 0; benchClimbs = benchCutWait = 0; benchCutRescues = -1;
        stoneSearch = null; quarrySoil.clear(); quarryTried = selectingStone = false; exitCell = null; stairs = 0;
        resetTarget();
        craftingStation = null; benchHere = false; shore = null; owner.allowNewBench(false); owner.places.lookAgainForTables(); cutter = "cutter_craft".equals(action) ? owner.cutterWalk(item, count) : null;
        stallTicks = 0; stallAnchor = owner.position(); stallSignature = progressSignature(); stallSeen.clear();
        dryTicks = dryGathered = dryWalkTicks = 0; dryAnchor = null; dug.clear(); offFoot.clear(); stoneMining.endStoneChoice(); stoneTravel = null; stoneTravels = 0; travelFailed.clear(); owner.travel().reset(); trip.reset();
        oreOffFoot.clear(); oreNoTunnel.clear(); oreBlockedCells.clear(); pickaxeSense.reset(); shovelSense.reset();
        oreMined = oreFound = oreUnreachable = orePickaxeAttempts = 0; oreDone = oreChoosing = oreLootRetried = false; oreLootWait = 0;
        oreSearch = null; oreCandidates = null; oreRejected.clear(); oreTunnel.clear(); oreExit = null;
        if (job == Job.ORE) {
            oreDropsBefore = items.countCarried(ore.drop);
            owner.beginObtain(dropId());
            // A second vein must not turn the first descent into the next job's surface.
            oreExit = owner.autonomy().running() ? owner.autonomy().center() : null;
        }
        if (job == Job.PICK_UP) { pickUpBefore = CompanionPickUp.carried(this); pickUpSince = level.getGameTime(); }
        gameKills = 0; gameTarget = null; gameLastKind = null; gameKinds.clear(); gameTravel = null; gameTravels = 0; owner.travel().reset(); gameSkipped.clear(); gameBagBefore.clear();
        gameAnchor = owner.autonomy().running() ? owner.autonomy().center() : owner.blockPosition();
        if (job == Job.GAME) for (ItemStack stack : items.carriedItems()) if (!stack.isEmpty()) gameBagBefore.merge(stack.getItem(), stack.getCount(), Integer::sum);
        ironMines = ironSmelts = 0; ironPrep = false; goalOre = null; goalOreExit = null; afterStone = null; ironTool = ""; ironNeeded = 0;
        if (job == Job.CRAFT && CompanionCraftCosts.ingotCost(requestedItem) > 0) {
            ironTool = requestedItem; ironToolCount = requestedCount; ironNeeded = CompanionCraftCosts.ingotCost(requestedItem) * requestedCount; phase = Phase.IRON;
        }
        if (job == Job.SORT) sorting.begin(level);
        if (job == Job.WOOD) {
            afterWood = Phase.WOOD_DONE; woodBeforeRequest = owner.collectedLogs(); owner.startGatheringLogsForWork(count);
        }
        if (job == Job.EXPEDITION) expedition.begin(level);
        if ("collect_smelt".equals(action)) return CompanionActionResult.accepted(owner.batches().restore(item, this, level));
        return CompanionActionResult.accepted(job == Job.ERRAND ? owner.errand.announce() : job == Job.CHORE && chores.fishes() ? "Пойду порыбачу." : job == Job.COURSE ? "Веду " + CompanionCourse.where(item) + "." : job == Job.STORE ? "Сейчас сложу вещи." : job == Job.PLACE_CHEST ? "Поставлю блок." : job == Job.BREAK ? "Сейчас сломаю." : startNote + "Сейчас подготовлюсь.");
    }

    /** Handing the smelt to a batch is no finish: nothing credited, noted, packed or journalled as a failure. */
    void park(CompanionActionResult result) {
        completedId = taskId; completedResult = result;
        cancel();
        owner.finishFollowing();
        owner.workStatus(result.message());
    }

    public void cancel() {
        owner.batches().reclaim(job != null && completedId == taskId);
        owner.allowNewBench(false); benchHere = false; packTarget = null;
        if (job != null && completedId != taskId && reportsResult()) {
            completedId = taskId;
            completedResult = CompanionActionResult.cancelled(job == Job.GUIDE ? "Остановился по дороге к знакомому месту." : job == Job.HOUSE && templateJob && templateHouse.takeReplaced() ? CompanionBuildPlacement.DROPPED : "Работа прервана. Уже полученные вещи сохранены." + sorting.stopNote(job == Job.SORT) + furnaces.furnaceNote() + houseNote());
            owner.noteDeed("Прервал: " + jobName() + " — остановили или дали другое дело." + furnaces.furnaceNote(), false);
            // What already went into the chests of the home stays there: the diamond goal reads it from the evidence, as from a finished store.
            if (chests.homeOnly && job == Job.STORE && transferred > 0) completedResult = completedResult.withEvidence(homeStoreEvidence());
        }
        if (survey != null) { owner.getNavigation().stop(); survey = null; }
        if (guide != null) { route.stop(); owner.travel().reset(); guide = null; }
        if (caveExit != null) { caveExit.pause(); caveExit = null; }
        if (roomEntry != null) { owner.getNavigation().stop(); roomEntry = null; }
        if (sample != null) { sample.releaseDrop(); owner.sampleCraftQuestion(0); sample = null; }
        if (rowing != null) { rowing.cancel(); rowing = null; }
        lots.clear(); heading = null; chests.resetTarget();
        // A tool taken for a swing is the work's too: the hand it replaced comes back before the work ends, never into the next one.
        owner.putToolAway();
        items.putHeldStackBack();
        releaseHeld();
        clearCracks();
        closeChest();
        if (job == Job.ERRAND) owner.errand.cancelled();
        if (job == Job.SLEEP) owner.sleep.cancelApproach();
        house.cancel(); templateHouse.cancel(); route.abandon(); expedition.reset(); pen.cancel(); breeding.cancel(); scouting.cancel(); trading.cancel(); course.cancel(); trip.reset(); obsidian.cancel(); portal.cancel(); cobbleGen.cancel(); golem.cancel();
        // The chest he set down served this order only: a later store order goes the old way again.
        if (job == Job.STORE) owner.lastPlacedPosition = null;
        if (job == Job.HORSE) owner.horse.cancelWork();
        if (activePet != null) activePet.cancel();
        activePet = null;
        job = null; phase = null; afterWood = null;
        target = null; path = null; stoneCandidates = null; placeGoal = null; placeName = ""; placeHome = false;
        cooldown = 0;
        chores.cancel();
        endPortal.cancel();
        stoneSearch = null; quarrySoil.clear(); quarryTried = selectingStone = false; exitCell = null; stairs = 0;
        oreTunnel.clear(); oreSearch = null; oreCandidates = null;
        // An order's game or catch is let go with the order (a fish or a squid is no Animal): the melee goal would strike on.
        if (owner.getTarget() instanceof net.minecraft.world.entity.animal.Animal || owner.getTarget() != null && huntTargets.contains(owner.getTarget().getUUID())) owner.setTarget(null);
        gameTarget = null;
    }

    CompanionHouse activeHouse() { return job != Job.HOUSE || awaitingHouse() != null ? null : templateJob ? templateHouse : house; }
    public void tick() {
        if (!(owner.level() instanceof ServerLevel level) || job == null) return;
        var activeHouse = activeHouse();
        if (activeHouse != null && activeHouse.pauseIfDismantled(level)) return;
        if (roomEntry != null) { roomEntry.tick(level); return; }
        if (job == Job.ROW && owner.isPassenger()) return;
        if (job != Job.ROW && level.getGameTime() > deadline) { finish(CompanionActionResult.timeout(job == Job.GUIDE ?
                "Не успел довести тебя до знакомого места. Остановился." : "Не успел закончить работу. Остановился, вещи у меня.")); return; }
        if (phase != Phase.SURVEY && phase != Phase.GUIDE && phase != Phase.CAVE_EXIT && phase != Phase.SAMPLE_CONFIRM && phase != Phase.ROW && stalled()) return;
        if (job != Job.HOUSE && owner.actionAnimation() != 0) return;
        // Breaking does not wait for the last drop: the next block goes while the drop is still on its way to him, and the
        // pickup settles after the breaking. Waiting per block is what made a crown one block at a time.
        // The mine's own finish is no waiting either: once its promise is met (the blocks broken or the bag holding it) the way
        // down and the drop come first, never the pending drop gating the work out of finishMine (the owner, 27.11: the ore
        // order stood on its column for five minutes because no cleanup was ever asked). The drops of the blocks still to come
        // are waited for as before: the cobblestone of the way is what plugs the spring of the next ore.
        if (sample == null && job != Job.BLOCK && job != Job.COME && job != Job.COURSE && job != Job.GUIDE && job != Job.CAVE_EXIT && job != Job.ROW && job != Job.HUNT && job != Job.PICK_UP && job != Job.PLACE
                && job != Job.OBSIDIAN && !orePromiseMet()
                && owner.hasPendingLoot() && !owner.loot.waitsBelowHisColumn() && !(job == Job.HOUSE && templateJob && templateHouse.scaffolding())) {
            // In the mine the wait for a pickup is still a fight when a foe is on him (CompanionLoot.foeOnHim holds the pickup, and nothing else would
            // turn him on it), and no wait at all once the fight has let the foe go for the climb or the climb has begun: a drop behind the mobs
            // would else leave him neither fighting nor leaving (series p 20261031 d1 descent: seven blows taken and none dealt).
            if (phase != Phase.EXPEDITION || expedition.fight.holdFight(level) || !expedition.fight.fleeable() && !expedition.retreating()) return;
        }
        if (owner.getOwnerId() == null || level.getServer().getPlayerList().getPlayer(owner.getOwnerId()) == null) {
            finish(false, "Потерял связь с игроком, остановился."); return;
        }
        if (phase != Phase.SURVEY && cooldown > 0) { cooldown--; return; }
        if (phase == Phase.WOOD) {
            // Goal selection and work run in the same server tick. Do not restart gathering before
            // the gathering goal has actually started (or while it is temporarily yielding).
            if (owner.isGatheringWoodForWork()) return;
            if (owner.collectedLogs() <= woodBeforeRequest) {
                // A full bag is said as it is, not as «no wood».
                if (CompanionEntity.FULL_BAG_FOR_LOGS.equals(owner.getLastTaskResult())) { finish(false, CompanionEntity.FULL_BAG_FOR_LOGS); return; }
                if (job == Job.DIRT) { crafting.startDigging(); return; }
                if (job == Job.WOOD && CompanionWoodKind.of(requestedItem) != null) { finish(owner.gathering.woodEnd(true, owner.getLastTaskResult())); return; }
                finish(owner.gathering.woodEnd(job == Job.WOOD, (owner.gathering.noTreeFound ? "Не нашёл доступного дерева для подготовки. Вещи сохранил." : "Не хватило доступного дерева для подготовки. Вещи сохранил.") + (job == Job.HOUSE ? " Начатый дом можно достроить позже." : ""))); return;
            }
            phase = afterWood; resetTarget();
        }
        switch (phase) {
            case CRAFT -> crafting.craftRequested();
            case PICKAXE -> crafting.preparePickaxe();
            case MINE -> stoneMining.mine(level);
            case EXIT -> stoneMining.exitMine(level);
            case PACK -> handOver.packBench(level);
            case HAND -> handOver.handOver(level);
            case STORE -> chests.store(level);
            case SAMPLE_SEARCH -> sample.search(level);
            case SAMPLE_CONFIRM -> sample.waitForCraftAnswer(level);
            case SAMPLE_CRAFT -> sample.craft(level);
            case SORT -> sorting.step(level);
            case CLOSE -> chests.afterClose();
            case BUILD -> buildHouse(level);
            case SHOVEL -> crafting.prepareShovel();
            case DIGGING -> { if (job == Job.HOUSE) { phase = Phase.BUILD; resetTarget(); } else finish(owner.didLastTaskSucceed(), owner.getLastTaskResult()); }
            case RETURN -> comeBack.tick(level);
            case FIGHT -> hunting.fightNearby(level);
            case CHASE -> hunting.hunt(level);
            case DROPS -> drops.tick(level);
            case WOOD_DONE -> finish(owner.didLastTaskSucceed(), owner.getLastTaskResult());
            case FURNACE -> furnaces.prepareFurnace(level);
            case COOK -> furnaces.cook(level);
            case ORE_PICK -> oreMining.prepareOrePickaxe();
            case ORE -> oreMining.mineOre(level);
            case IRON -> oreMining.ironStep(level);
            case EXPEDITION -> expedition.tick(level);
            case PEN -> pen.tick(level);
            case BREED -> breeding.tick(level);
            case SCOUT -> scouting.tick(level);
            case TRADE -> trading.tick(level);
            case FARM -> farming.tick(level);
            case SURVEY -> {
                String answer = survey.tick(owner);
                if (answer != null) finish(true, answer);
            }
            case COURSE -> course.tick(level);
            case GUIDE -> guide.tick(level);
            case CAVE_EXIT -> caveExit.tick(level);
            case ROW -> rowing.tick(level);
            case WATER -> owner.waterFill.orderTick(level);
            case OBSIDIAN -> obsidian.tick(level);
            case BLOCK -> picking.tick(level);
            case BREAK -> breakBlock.tick(level);
            case PORTAL -> { if (endPortal.active()) endPortal.tick(level); else portal.tick(level); }
            case COBBLE -> cobbleGen.tick(level);
            case GOLEM -> golem.tick(level);
            case PICKUP -> CompanionPickUp.tick(this, level);
            case PLACE -> walkToPlace(level);
            case GRIND -> grinding.tick(level);
            case COMPOST -> composting.tick(level);
            case CHORE -> chores.tick(level);
            case ERRAND -> owner.errand.step(level);
            case PET -> activePet.tick(level);
            case HORSE -> owner.horse.tick(level);
            case SLEEP -> owner.sleep.approach(level);
            case WOOD -> { }
        }
    }

    /**
     * True when the work was stopped: a minute and a half on the same spot (within two blocks), with the same bag and
     * counters and no new status. Waiting at a loaded furnace is checked by its product instead.
     */
    boolean stalled() {
        if (phase == Phase.COOK || phase == Phase.PET || awaitingHouse() != null || building() != null && building().waitingForRoom()) { stallTicks = 0; return false; }
        // Coming down his own column, walking to the drop of what he just broke, or holding that column standing under the drop it
        // was the way to, is not standing still (PATH7: the order stood on top of its column for ninety seconds waiting for a drop
        // that lay below).
        if (owner.temporaryPillar.isRecovering() || owner.temporaryPillar.isHeld() || owner.temporaryPillar.waitingForFight() || owner.temporaryBridge.isRecovering() || obsidian.waitingForHisDrop() || picking.waitingForHisDrop()) { stallTicks = 0; return false; }
        long signature = progressSignature();
        boolean news = stallSeen.size() < 256 && stallSeen.add(phase + "|" + owner.getLastTaskResult());
        if (news || signature != stallSignature || stallAnchor == null || owner.position().distanceToSqr(stallAnchor) >= 2 * 2) {
            stallAnchor = owner.position(); stallSignature = signature; stallTicks = 0; return false;
        }
        if (++stallTicks < STALL_TICKS) return false;
        String doing = owner.getLastTaskResult().strip();
        if (doing.endsWith(".")) doing = doing.substring(0, doing.length() - 1);
        dev.aicompanion.CompanionDiagnostics.event(owner.diagnosticTrace(), "work_stalled", "entity", owner.getUUID(), "job", job, "phase", phase,
                "status", doing, "seconds", STALL_TICKS / 20, "position", owner.blockPosition(), "state", diagnosticState());
        if (phase == Phase.PACK && packResult != null) {
            String left = packTarget == null ? "" : " Походный верстак оставил на " + packTarget.toShortString() + ".";
            packTarget = null;
            finish(new CompanionActionResult(packResult.success(), packResult.message() + left, packResult.status(), packResult.evidence())); return true;
        }
        finish(CompanionActionResult.blocked("Полторы минуты стоял без продвижения" + (doing.isEmpty() ? "" : ": «" + doing + "»")
                + ". Остановился, вещи у меня."));
        return true;
    }
    /** Whether the mine has come to its own finish: its promise is met in the blocks broken or in the bag (mineOre's own first line). */
    private boolean orePromiseMet() {
        return job == Job.ORE && (oreDone || oreMined >= oreWanted || !ironPrep && owner.obtainGathered(dropId()) >= oreWanted);
    }
    /** What the work has to show: the bag and hands item by item, and its own counters. */
    private long progressSignature() {
        long hash = 17;
        for (ItemStack stack : items.carriedItems()) hash = hash * 31 + (stack.isEmpty() ? 0 : BuiltInRegistries.ITEM.getId(stack.getItem()) * 131L + stack.getCount());
        for (int counter : new int[]{gathered, transferred, newChests, huntKills, furnacesPlaced, owner.collectedStone(), oreMined, gameKills, expedition.progress(), obsidian.mined(), picking.due()}) hash = hash * 31 + counter;
        return hash;
    }

    boolean orderHasStalled(ServerLevel level, int limit) {
        if (orderProgressPosition == null || owner.position().distanceToSqr(orderProgressPosition) > .25) {
            orderProgressPosition = owner.position(); orderProgressTime = level.getGameTime();
        }
        return level.getGameTime() - orderProgressTime > limit;
    }

    /** Also lets the stone a save held back mid-column (CompanionMineSite#hold) fall: no column is being dug after a load, and he is there to pick it up. */
    void watchChase() {
        hunting.watchChase(); drops.watch();
        if (mine.loadedHeld()) releaseHeld();
    }

    /** The stone held back mid-column falls where it was cut: the work that was cutting it is over (cancelled, his death, a hand-over done). */
    private void releaseHeld() { for (CompanionMineSite.Held drop : mine.takeHeld()) owner.dropHarvest(drop.pos(), drop.drops()); }
    static final java.util.UUID NO_ID = new java.util.UUID(0, 0);

    /**
     * go_to_place: the normal walk to the marker's point, in legs like any long way (CompanionTravel), never a teleport.
     * Arriving within a couple of blocks is the marker; no path at all is said as such.
     */
    private void walkToPlace(ServerLevel level) {
        if (placeGoal == null) { finish(false, "Не знаю, куда идти."); return; }
        String arrived = placeHome ? "Пришёл домой." : "Пришёл к метке «" + placeName + "»: " + placeGoal.toShortString() + ".";
        if (owner.blockPosition().distSqr(placeGoal) <= 4) {
            finish(true, arrived);
            return;
        }
        owner.workStatus(placeHome ? "Иду домой." : "Иду к метке «" + placeName + "» на " + placeGoal.toShortString() + ".");
        var step = owner.travel().toward(placeGoal, 2);
        if (step == CompanionTravel.Step.WALKING) return;
        owner.travel().reset();
        if (step == CompanionTravel.Step.NEAR || owner.blockPosition().distSqr(placeGoal) <= 4)
            finish(true, arrived);
        else finish(false, placeHome ? "Домой дойти не смог: нет пути." : "До метки «" + placeName + "» дойти не смог: нет пути.");
    }

    private void buildHouse(ServerLevel level) {
        CompanionHouse active = templateJob ? templateHouse : house;
        if (!owner.onGround() && !owner.isInWater() && !active.scaffolding()) return;
        var site = active.ensureSite(level);
        if (site != null) { finish(false, site.message()); return; }
        if (active.needsPreparation() && crafting.approachCraftingTable()) return;
        CompanionHouse.Result result = active.tick(level);
        switch (result.state()) {
            case NEED_WOOD -> crafting.requestWood(Phase.BUILD, result.logs());
            case DONE -> finish(true, result.message());
            case FAILED -> finish(false, result.message());
            case WORKING -> { }
        }
    }

    public static boolean isStone(BlockState state) { return CompanionStoneMining.isStone(state); }
    static int surplusCount(CompanionEntity owner) { return CompanionChests.surplusCount(owner); }

    boolean approach(ServerLevel level, BlockPos block, double reach) { return approach(level, block, reach, cell -> true); }

    boolean approachPlace(ServerLevel level, BlockPos pos, double reach) {
        return approach(level, pos, reach, cell -> true, eye -> true);
    }

    boolean approachLooseItem(ServerLevel level, ItemEntity item) {
        var center = Vec3.atBottomCenterOf(owner.blockPosition());
        if (owner.loot.touches(center, item)) {
            owner.getNavigation().stop();
            owner.getMoveControl().setWantedPosition(center.x, center.y, center.z, .5);
            return true;
        }
        return approach(level, item.blockPosition(), 2, cell -> true,
                eye -> owner.loot.touches(eye.subtract(0, owner.getEyeHeight(), 0), item));
    }

    boolean approachPet(ServerLevel level, LivingEntity pet, double reach) {
        // A wild parrot can fly down to bait. Look for a visible opening on the ground around its perch.
        boolean airborneLure = reach > 4 && pet instanceof net.minecraft.world.entity.animal.Parrot parrot && !parrot.isTame();
        return approach(level, pet.blockPosition(), reach, cell -> true, eye -> level.clip(new ClipContext(eye,
                pet.getEyePosition(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner)).getType() == HitResult.Type.MISS,
                airborneLure ? 9 : 2, airborneLure ? 3 : 1);
    }

    /** The cells he may stand on are chosen by the caller too: outside an End portal's ring, say. */
    boolean approach(ServerLevel level, BlockPos block, double reach, Predicate<BlockPos> stands) {
        return approach(level, block, reach, stands, eye -> items.visibleFrom(level, eye, block));
    }

    private boolean approach(ServerLevel level, BlockPos block, double reach, Predicate<BlockPos> stands, Predicate<Vec3> visibleFrom) {
        return approach(level, block, reach, stands, visibleFrom, 2, 1);
    }

    private boolean approach(ServerLevel level, BlockPos block, double reach, Predicate<BlockPos> stands, Predicate<Vec3> visibleFrom,
                             int radius, int horizontalStep) {
        double distance = owner.distanceToSqr(block.getCenter());
        if (distance + 0.05D < bestDistance) { bestDistance = distance; lastProgressTick = level.getGameTime(); }
        // A path up a slope or around a hill can lead away from the target for a while. Walking is progress too.
        if ((approachUntil == 0 || level.getGameTime() < approachUntil) && (approachMoved == null || owner.position().distanceToSqr(approachMoved) > .7 * .7)) { approachMoved = owner.position(); lastProgressTick = level.getGameTime(); }
        if (level.getGameTime() - lastProgressTick > 80) return false;
        if (path == null || owner.getNavigation().isDone() || owner.getNavigation().isStuck()) {
            Set<BlockPos> feet = new HashSet<>();
            for (int dy = -radius; dy <= radius; dy++) for (int dx = -radius; dx <= radius; dx += horizontalStep) for (int dz = -radius; dz <= radius; dz += horizontalStep) {
                BlockPos pos = block.offset(dx, dy, dz);
                if (!level.hasChunkAt(pos) || pos.getCenter().distanceToSqr(block.getCenter()) > reach * reach || !stands.test(pos)) continue;
                if (CompanionLava.at(level, pos) || !level.getFluidState(pos.above()).isEmpty()) continue;
                double floor = pos.below().equals(block) ? Double.NaN : floorIn(level, pos);
                if (Double.isNaN(floor) || !level.noCollision(owner, new AABB(pos.getX() + .2, pos.getY() + floor, pos.getZ() + .2,
                        pos.getX() + .8, pos.getY() + floor + owner.getBbHeight(), pos.getZ() + .8))) continue;
                if (!visibleFrom.test(Vec3.atBottomCenterOf(pos).add(0, floor + owner.getEyeHeight(), 0))) continue;
                feet.add(pos);
            }
            var found = route.cells(feet, 0);
            // This tick's cells went elsewhere: he keeps walking, the cells are asked again next tick.
            if (found.busy()) return true;
            path = found.path();
            // Walking counts as progress for as long as the first route found takes at his pace, twice over, and ten seconds more.
            if (path != null && approachUntil == 0) approachUntil = level.getGameTime() + CompanionRoute.farLimit(found.length());
            standCells = feet;
        }
        if (path != null && path.canReach()) { route.walk(path, 0.95D); return true; }
        // Arrived at a chosen cell, but its view was checked from the centre: step there instead of
        // reporting the bench or chest beside us as unreachable. The progress watchdog above still bounds this.
        BlockPos here = owner.blockPosition();
        if (!owner.onGround() || !standCells.contains(here)) return false;
        owner.getMoveControl().setWantedPosition(here.getX() + .5D, here.getY(), here.getZ() + .5D, .5D);
        return true;
    }

    /**
     * How high above the cell's bottom he stands in it: on a low block in the cell itself (a carpet, snow), else on the floor below,
     * which a dirt path, farmland, leaves or a bottom slab (he is in the cell above it then) is too, though none has a sturdy face; not
     * the lid of a chest, it does not fill the cell, nor a cauldron or a hopper, hollow under his feet, nor a bed or anything that burns.
     * NaN: nothing to stand on. Only a sturdy floor counted before, and a chest in a
     * carpeted room was «Забрал 0» unless he already stood beside it (task 06).
     */
    private static double floorIn(ServerLevel level, BlockPos pos) {
        var own = level.getBlockState(pos);
        var shape = own.getCollisionShape(level, pos);
        if (!shape.isEmpty()) return shape.max(Direction.Axis.Y) <= .5 && !net.minecraft.world.level.pathfinder.NodeEvaluator.isBurningBlock(own)
                && !own.is(Blocks.TURTLE_EGG) ? shape.max(Direction.Axis.Y) : Double.NaN;
        var below = level.getBlockState(pos.below());
        if (below.isFaceSturdy(level, pos.below(), Direction.UP)) return 0;
        if (below.is(net.minecraft.tags.BlockTags.BEDS) || net.minecraft.world.level.pathfinder.NodeEvaluator.isBurningBlock(below)) return Double.NaN;
        var under = below.getCollisionShape(level, pos.below());
        boolean fills = !under.isEmpty() && under.min(Direction.Axis.X) <= 0 && under.max(Direction.Axis.X) >= 1
                && under.min(Direction.Axis.Z) <= 0 && under.max(Direction.Axis.Z) >= 1;
        double floor = under.max(Direction.Axis.Y) - 1;
        boolean held = !level.noBlockCollision(null, new AABB(pos.getX() + .2, pos.getY() + floor - .01, pos.getZ() + .2, pos.getX() + .8, pos.getY() + floor, pos.getZ() + .8));
        return fills && held && floor >= -.5 && floor <= 0 ? floor : Double.NaN;
    }

    static String itemName(net.minecraft.world.item.Item item) { return CompanionItemLookup.GAME_NAMES.apply(item); }
    static String itemName(String id) {
        var key = ResourceLocation.tryParse(id);
        return key == null || !BuiltInRegistries.ITEM.containsKey(key) ? id : itemName(BuiltInRegistries.ITEM.get(key));
    }

    void rejectTarget() { if (target != null) rejected.add(target); clearCracks(); resetTarget(); }
    void routeRecovered() {
        if (phase != Phase.MINE || !(owner.level() instanceof ServerLevel level) || recoveryReplans++ >= 2) return;
        // A rescue can close the old one-block descent. Its previous path rejections are
        // no longer evidence about the changed terrain; try a fresh, bounded access plan.
        stoneSearch = new CompanionStoneSearch(level, owner.blockPosition(), owner.getSearchRadius());
        stoneCandidates = null; rejected.clear(); quarrySoil.clear(); quarryTried = false; dryAnchor = null; offFoot.clear(); stoneMining.endStoneChoice();
        returnRouteBlocked = false; nextReturnCheck = 0; returnMisses = 0; resetTarget();
        dev.aicompanion.CompanionDiagnostics.event(owner.diagnosticTrace(), "work_replanned", "entity", owner.getUUID(),
                "reason", "terrain_changed_after_route_recovery", "attempt", recoveryReplans, "collected", gathered, "requested", wantedStone);
    }
    void resetTarget() {
        clearCracks(); target = null; resetApproach(); route.abandon();
        // The old target is no destination any more: a self-rescue must not take it for one while he looks for the next.
        owner.movementIntent(null);
    }
    void resetApproach() { path = null; standCells = Set.of(); approachMoved = null; approachUntil = 0; bestDistance = Double.MAX_VALUE; lastProgressTick = owner.level().getGameTime(); }
    void clearCracks() { breaking.reset(); }
    void closeChest() {
        if (openedChest != null && owner.level() instanceof ServerLevel level && level.hasChunkAt(openedChest)
                && CompanionContainers.opens(level.getBlockState(openedChest))) {
            animateChest(level, openedChest, 0);
            CompanionContainers.playClose(level, openedChest);
        }
        openedChest = null;
    }
    void animateChest(ServerLevel level, BlockPos pos, int open) {
        BlockState state = level.getBlockState(pos);
        level.blockEvent(pos, state.getBlock(), 1, open); CompanionContainers.showBarrel(level, pos, state, open != 0);
        if (state.hasProperty(ChestBlock.TYPE) && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            BlockPos other = pos.relative(ChestBlock.getConnectedDirection(state));
            if (level.hasChunkAt(other) && level.getBlockState(other).getBlock() == state.getBlock()) level.blockEvent(other, state.getBlock(), 1, open);
        }
    }
    private CompanionActionResult.Evidence homeStoreEvidence() { return new CompanionActionResult.Evidence(taskId, "store_items", requestedItem, transferred, owner.getUUID(), null, null); }
    void finish(boolean success, String message) {
        finish(new CompanionActionResult(success, message));
    }
    void finish(CompanionActionResult result) {
        // A round of getting what a building lacks that came to nothing is told to the player at the end, with the rest: back to the building.
        if (job == Job.HOUSE && templateJob && templateHouse.gathering() && CompanionHouseOrders.shortRound(phase, result)) { afterStone = null; phase = Phase.BUILD; resetTarget(); return; }
        // The diamond goal reads from the evidence what went into the chests of the home (a reload mid-store loses it: the result is not saved).
        if (chests.homeOnly && job == Job.STORE && result.evidence() == null) result = result.withEvidence(homeStoreEvidence());
        owner.goals().skillCompleted(result.evidence());
        boolean terrainOrder = job == Job.SURVEY || job == Job.GUIDE || job == Job.CAVE_EXIT || job == Job.ROW;
        boolean sleeping = job == Job.SLEEP && owner.isSleeping();
        boolean waitingForHabitat = activePet != null && activePet.waitingForHabitat();
        // A travelling bench is not left behind: pick it up first, then report the original result.
        if (sample == null && !sleeping && !terrainOrder && !waitingForHabitat && phase != Phase.PACK && job != null && job != Job.COME && job != Job.COURSE && job != Job.HUNT && job != Job.PLACE && job != Job.HORSE) {
            BlockPos bench = owner.takeFieldBenchNear(16);
            if (bench != null) { packTarget = bench; packedBenchBefore = items.countCarried(Items.CRAFTING_TABLE); packedBenchFrom = null; packResult = result; phase = Phase.PACK; resetTarget(); return; }
        }
        boolean success = result.success(); String message = result.message();
        owner.allowNewBench(false);
        boolean returning = sample != null || job == Job.COME || job == Job.COURSE || job == Job.GUIDE || job == Job.CAVE_EXIT || job == Job.ROW && success;
        if (!success && job == Job.STORE && transferred > 0) message = "Сложил " + transferred + " предметов. " + message + " Остальное осталось в моей сумке.";
        if (!terrainOrder && sample == null) message += (job == Job.SORT ? sorting.endNote() : "") + furnaces.furnaceNote() + trip.note() + houseNote();
        boolean report = reportsResult();
        if (report) {
            completedId = taskId;
            completedResult = new CompanionActionResult(success, message, result.status(), result.evidence());
        }
        boolean staying = job == Job.PLACE || !success && (job == Job.ROW || roomEntry != null);
        cancel();
        // «Иди ко мне» that did not get there leaves him following, still trying, not standing where he got stuck (marathon 23.10); so does the end of a walk he led (#71).
        // A marker is a place he was sent to: he stays there until the next order, not walks back to the player at once.
        if (staying) owner.setFollowing(false);
        else if (returning) owner.setFollowing(true); else if (!sleeping && !terrainOrder && !waitingForHabitat) owner.finishFollowing();
        if (report) owner.recordActionResult(completedResult);
        owner.syncWorkState();
    }

    public String storageForAi() {
        if (rememberedChest == null) return "пока не использовал";
        return rememberedChest.toShortString();
    }

    private boolean reportsResult() { return job != Job.SLEEP || !owner.sleep.preparingAutomatically(); }
    public void save(CompoundTag tag) {
        tag.putBoolean("WorkActive", isActive());
        tag.putLong("WorkSequence", taskId);
        if (completedResult != null) { tag.putLong("CompletedWorkId", completedId); tag.put("CompletedWorkResult", completedResult.save()); }
        house.save(tag); templateHouse.save(tag); pen.save(tag);
        // A stack held in a hand is the work's, not equipment: the save carries it, so the reload can return it.
        items.save(tag);
        if (rememberedChest != null) {
            tag.putLong("StorageChest", rememberedChest.asLong());
            tag.putString("StorageDimension", owner.level().dimension().location().toString());
        } else if (storageElsewhere != null) tag.merge(storageElsewhere);
    }
    public void load(CompoundTag tag) {
        // The held hands are the work's own: restored before the cancel below returns their stacks to the bag.
        items.load(tag);
        cancel(); rememberedChest = null; storageElsewhere = null;
        taskId = Math.max(taskId, tag.getLong("WorkSequence"));
        completedId = tag.contains("CompletedWorkResult") ? tag.getLong("CompletedWorkId") : -1;
        completedResult = tag.contains("CompletedWorkResult") ? CompanionActionResult.load(tag.getCompound("CompletedWorkResult")) : null;
        house.load(tag); templateHouse.load(tag); pen.load(tag);
        if (tag.contains("StorageChest") && owner.level().dimension().location().toString().equals(tag.getString("StorageDimension"))) rememberedChest = BlockPos.of(tag.getLong("StorageChest"));
        else if (tag.contains("StorageChest")) { storageElsewhere = new CompoundTag(); storageElsewhere.putLong("StorageChest", tag.getLong("StorageChest")); storageElsewhere.putString("StorageDimension", tag.getString("StorageDimension")); }
        owner.storageStatus(storageForAi());
    }
}
