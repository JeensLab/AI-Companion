package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Bounded assistance for a genuinely blocked route. Supports remain as real terrain after escape. */
final class CompanionRecovery {
    private final CompanionEntity owner;
    private final CompanionBlockBreaking breaking;
    final CompanionSpan span;
    private Vec3 observed;
    private BlockPos destination;
    private BlockPos jumpCell;
    private BlockPos digTarget;
    /** The stone a pickaxe was last thought of for, and the bench set down to make it, taken again before the next stone. */
    private BlockPos pickaxeCheckedFor, bench;
    private Vec3 start;
    private int stalled;
    private int begun;
    private int elapsed;
    private int placed;
    private int dug;
    private int jumpTicks;
    private long retryAfter;
    private boolean active;
    private boolean exitingToPlayer, forPlayer;
    /** The climb to the portal he leads to (CompanionPortalClimb): up and over to it as to the player. */
    private boolean toPortal;
    private String previousHand;
    private BlockPos checkedIntent;
    private long nextRouteCheck;
    private boolean missing;
    /** The land of the player's buildings, and whether this rescue may dig in it after all: asked once, at the first cell of it. */
    private java.util.function.Predicate<BlockPos> sites = pos -> false;
    private Boolean wild;
    /** Ticks he stands before a way is looked for, and before the rescue starts. */
    private static final int ASK_AFTER = 20, DUE = 60;
    /** Cutting steps up a wall: the direction kept while it works, the step being taken, and steps that failed. */
    private boolean climbing;
    private Direction stairDirection;
    private BlockPos stepUp, stepFrom;
    private int stepTicks;
    /** The cell beside a stair of his mine where he goes down instead of through the stair, from its choice to the end of the shaft under it. */
    private BlockPos aside;
    private final java.util.Set<Long> blockedStairs = new java.util.HashSet<>();
    /** The passage to the player: the cells gone aside round what a block of it holds up, and where none was left, until when it is not tried again. */
    private int asides;
    private BlockPos shutTo;
    private long shutUntil;
    /** When he last said aloud that he digs no further; not again within five minutes. */
    private long shutSaidAt = -SHUT_SAID_AGAIN;
    private static final int SHUT_SAID_AGAIN = 6000;
    private static final String SHUT = "Дальше к тебе не копаю: впереди лава, твоя постройка или то, что держится на стене. Выйди ко мне или открой проход.";
    /**
     * The player's height over the last second (one slot a tick), and whether he fell: 8+ blocks down in that time. Free fall
     * covers that in ~16 ticks; a ladder (0.15 a tick) or digging down only ~3 blocks, so those are followed.
     */
    private final double[] playerHeights = new double[20];
    { java.util.Arrays.fill(playerHeights, Double.NaN); }
    private boolean playerFell;
    /** The cells of the columns he raised here under his own feet, the latest ones: his to come down through whatever stands beside (CompanionTreeDescent). */
    private final java.util.LinkedHashSet<Long> raised = new java.util.LinkedHashSet<>();
    private static final int RAISED = 256;
    CompanionRecovery(CompanionEntity owner) { this.owner = owner; breaking = new CompanionBlockBreaking(owner); span = new CompanionSpan(owner); }
    boolean active() { return active; }
    /** The cell he stands in: on soul sand, a path or farmland, a little lower than a block, his position is that block itself. */
    private BlockPos feet() { return BlockPos.containing(owner.getX(), owner.getY() + .13, owner.getZ()); }
    /** How many rescues have started: a work paused by one reads the change once it runs again. */
    int begun() { return begun; }

    /** Skyblock probe 15.11: a player who fell off an island is waited for, not dug to; one who dug or walked down is followed. */
    private void watchFall() {
        var player = owner.getOwnerPlayer();
        // No player yet (the world is loading): the saved flag is kept; another dimension forgets it.
        if (player == null) { java.util.Arrays.fill(playerHeights, Double.NaN); return; }
        if (player.level() != owner.level()) { playerFell = false; java.util.Arrays.fill(playerHeights, Double.NaN); return; }
        int slot = (int) (owner.level().getGameTime() % playerHeights.length);
        double top = player.getY();
        for (double height : playerHeights) if (!Double.isNaN(height)) top = Math.max(top, height);
        playerHeights[slot] = player.getY();
        if (top - player.getY() >= 8) playerFell = true;
        else if (player.getY() >= owner.getY() - 1.25) playerFell = false;
    }
    private static boolean near(java.util.Collection<BlockPos> cells, BlockPos at) { return at != null && cells.stream().anyMatch(cell -> cell.distSqr(at) <= 2); }
    /** Ends a rescue whose way led to one of these cells (give or take a drift), not one towards the player or elsewhere. */
    void cancelTowards(java.util.Collection<BlockPos> cells) {
        // Nor is such a thing still meant: the watch would start digging towards it again.
        if (near(cells, owner.movementIntent)) owner.movementIntent(null);
        if (active && !exitingToPlayer && near(cells, destination)) cancel();
    }
    /** Farther aside than this from the player no column of his ends by him (CompanionSpan bridges as far). */
    private static final int FAR = 24, LEFT = 8;
    /** Where he took his column down last: none is raised there again to a player far off, nor by a guard who came down to stay at its foot (outOfReach: where the player stood then, else null) till he has the blocks to get to him. */
    private BlockPos left, outOfReach;
    void leftColumn(BlockPos pos, BlockPos outOfReach) { left = pos.immutable(); this.outOfReach = outOfReach; }
    boolean farOff(Vec3 to) { return to.subtract(owner.position()).horizontalDistance() > FAR; }
    /** On top of his column with the player far aside, and it goes no higher: the player no higher himself, something over it, or nothing to build of, and nothing to dig on through. */
    boolean endsShortOf(net.minecraft.server.level.ServerPlayer player) {
        if (span.above() || !farOff(player.position()) || !raised(feet().below()) || !(owner.level() instanceof ServerLevel level) || player.getY() > owner.getY() + .5 && canJump(level) && blocksCarried() > 0) return false;
        if (destination == null) destination = player.blockPosition();
        return findDigTarget(level) == null;
    }
    private boolean leftHere() {
        return left != null && feet().atY(0).closerThan(left.atY(0), LEFT) && (farOff(destination.getCenter()) || guardsFoot(destination));
    }
    /** Down to guard at the foot, the player still up there: no rescue starts, neither here nor a step aside. Counted from the foot, so that a step toward the player does not make the blocks enough. */
    private boolean guardsFoot(BlockPos to) {
        return left != null && outOfReach != null && to != null && owner.protecting && owner.work.job != CompanionWork.Job.COME
                && to.getY() - left.getY() > 1 && feet().atY(0).closerThan(left.atY(0), LEFT) && to.closerThan(outOfReach, LEFT) && shortOfBlocks(left, to);
    }
    /** His blocks do not take him there: a column up to that height and a bridge across from its top. */
    boolean shortOfBlocks(BlockPos to) { return shortOfBlocks(feet(), to); }
    private boolean shortOfBlocks(BlockPos feet, BlockPos to) {
        return blocksCarried() < Math.max(0, to.getY() - feet.getY()) + Math.max(0, Math.max(Math.abs(to.getX() - feet.getX()), Math.abs(to.getZ() - feet.getZ())) - 1);
    }
    /** A block of a column he raised, still the one he set. */
    boolean raised(BlockPos pos) { return raised.contains(pos.asLong()) && owner.placedByMe(pos); }
    void save(CompoundTag tag) { tag.putBoolean("PlayerFell", playerFell); tag.putLongArray("RaisedColumn", java.util.List.copyOf(raised)); }
    void load(CompoundTag tag) { // absent in older saves: false, none
        playerFell = tag.getBoolean("PlayerFell");
        raised.clear();
        for (long cell : tag.getLongArray("RaisedColumn")) raised.add(cell);
    }
    private boolean waitsForFallenPlayer(BlockPos intent) {
        var player = owner.getOwnerPlayer();
        return playerFell && player != null && intent.distSqr(player.blockPosition()) <= 9;
    }

    void observe() {
        watchFall();
        // The player came out to him: the word that he digs no further is over.
        if (shutTo != null && owner.getOwnerPlayer() != null && owner.distanceToSqr(owner.getOwnerPlayer()) <= 16) {
            shutTo = null;
            if (owner.getLastTaskResult().equals(SHUT)) owner.workStatus("");
        }
        if (!owner.protecting) outOfReach = null;
        if (active) return;
        BlockPos intent = owner.recoveryDestination();
        if (!owner.canRecoverRoute() || intent == null || guardsFoot(intent) || owner.isMiningAnimation() || owner.actionAnimation() != 0) { stalled = 0; observed = owner.position(); return; }
        if (observed == null || owner.position().distanceToSqr(observed) > .25) { observed = owner.position(); stalled = 0; return; }
        if (waitsForFallenPlayer(intent)) { stalled = 0; return; }
        boolean trying = !owner.getNavigation().isDone();
        int walls = 0;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos side = feet().relative(direction).above();
            if (!owner.level().getBlockState(side).getCollisionShape(owner.level(), side).isEmpty()) walls++;
        }
        // Game log 22.10 (b65ec97a, efc17045): the stone a block above his feet, right in front of him, and an idle moment
        // between swings made a «trap»: he dug the soil around and stacked blocks where a player simply mines on. A block
        // within arm's reach is work, not a destination; and standing still is a failed route only if no route is found.
        boolean inHand = withinHand(intent);
        boolean trappedBelow = !inHand && walls >= 3 && intent.getY() - owner.getY() > 1.25 && intent.distSqr(owner.blockPosition()) < 32 * 32;
        // A portal's entry in the Nether is walked into from a cell before it, not stood near: a wall within four blocks of it is no «near
        // enough». Elsewhere a portal walk keeps the old rule (a fence by the player's portal is no reason to dig round it).
        boolean failedRoute = !inHand && owner.getNavigation().isDone() && (intent.getY() - owner.getY() > .75
                || intent.distSqr(owner.blockPosition()) > 16 || owner.portals.walking() && owner.level().dimension() == Level.NETHER) && routeMissing(intent);
        if (trying || trappedBelow || failedRoute) stalled++; else stalled = 0;
    }
    private boolean withinHand(BlockPos intent) {
        var level = owner.level();
        // The distance first: a goal far off lies in a chunk that may still be being generated, and reading a block of it waits for that (seconds).
        return owner.getEyePosition().distanceToSqr(intent.getCenter()) <= 4.5 * 4.5
                && level.hasChunkAt(intent) && !level.getBlockState(intent).getCollisionShape(level, intent).isEmpty()
                && CompanionMiningNavigation.visible(owner, owner.getEyePosition(), intent);
    }
    /**
     * A real route search, once a second per destination: an idle navigation alone is not a missing way. Not asked in the first
     * second he stands: the rescue needs three, and mining picks a new stone sooner than that, with no way into any of them (each
     * was a search to the end of its budget). Until answered the way counts as missing, but never up to the start of a rescue.
     * A destination within four blocks of the one asked about waits its second too: a player pacing on a roof was a whole search a step,
     * and the rescue looks for the way once more before it digs.
     */
    private boolean routeMissing(BlockPos intent) {
        if (stalled < ASK_AFTER) return true;
        long now = owner.level().getGameTime();
        boolean same = checkedIntent != null && intent.distSqr(checkedIntent) <= 16;
        if (!same || now >= nextRouteCheck) {
            int busy = owner.work.route.busyAnswers();
            boolean none = owner.work.route.toCells(java.util.Set.of(intent), 1) == null;
            // This tick's cells went elsewhere: not an answer, asked again next tick.
            if (owner.work.route.busyAnswers() != busy) return missing && same || stalled < DUE - 1;
            checkedIntent = intent.immutable(); nextRouteCheck = now + 20;
            missing = none;
        }
        return missing;
    }
    boolean canStart() {
        return !active && owner.level().getGameTime() >= retryAfter && stalled >= DUE && owner.canRecoverRoute() && owner.onGround()
                && !heldOff();
    }
    /** A ghast that keeps him from his bridge to the player ({@link CompanionSpan#keptOffBy}). */
    boolean keptOffBy(net.minecraft.world.entity.LivingEntity one) { return span.keptOffBy(one); }

    /** Waits by the start of his bridge for a ghast to go ({@link CompanionSpan#heldOff}). */
    boolean heldOff() { return owner.level() instanceof ServerLevel level && span.heldOff(level); }
    void begin() {
        previousHand = owner.getMainHandItem().isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(owner.getMainHandItem().getItem()).toString();
        active = true; begun++; elapsed = placed = dug = jumpTicks = 0; climbing = false; stairDirection = null; stepUp = aside = null; blockedStairs.clear(); asides = 0;
        destination = owner.recoveryDestination(); start = owner.position();
        span.begin(destination);
        sites = owner.level() instanceof ServerLevel level ? CompanionPicking.sites(owner, level) : pos -> false; wild = null;
        var player = owner.getOwnerPlayer();
        exitingToPlayer = player != null && destination != null && destination.equals(player.blockPosition());
        toPortal = destination != null && owner.work.course.sites.climb.leadsTo(destination);
        exitingToPlayer |= toPortal;
        // Towards him at all, by the edge of the dragon's breath too.
        forPlayer = !toPortal && (exitingToPlayer || player != null && destination != null && (owner.isFollowing() || owner.isProtecting())
                && destination.equals(owner.dragonBreath.meetingPoint(player, false)));
        jumpCell = digTarget = pickaxeCheckedFor = bench = null; breaking.reset(); owner.getNavigation().stop(); owner.syncWorkState();
    }
    /** The bridge to a bank says what is to be said of the way. */
    boolean bridgeSpeaks() { return owner.level() instanceof ServerLevel level && span.speaks(level); }
    void cancel() {
        restoreHand();
        active = false; stalled = 0; observed = owner.position(); jumpCell = digTarget = null; stepUp = aside = null;
        breaking.reset(); retryAfter = owner.level().getGameTime() + 40; leaveBench();
    }
    void tick() {
        if (!(owner.level() instanceof ServerLevel level) || !active) return;
        // The bench set down for a pickaxe is taken again first, past the limits too: left, it shuts the cells beside it to digging.
        if (bench != null && owner.onGround()) { packBench(level); return; }
        // By the portal he goes no further: a bridge walked to its end took him into it, and the player stayed.
        if (toPortal && owner.work.course.sites.climb.arrived()) { stop(true); return; }
        // Steps dug up a wall take longer and dig more than a short clearance; still bounded.
        if (++elapsed > (climbing ? 1800 : 600) || placed >= 8 && !span.above() && !span.walking() || dug >= (climbing ? 60 : 12) || destination == null) { stop(false); return; }
        if (jumpCell != null) { jump(level); return; }
        if (stepUp != null) { stepUp(); return; }
        // On his bridge to the player its own watch is the bound, not the time the climb before it took.
        if (span.walking() && span.tick(level, destination)) { elapsed = 0; return; }
        if (!owner.onGround()) return;
        int busy = owner.work.route.busyAnswers();
        Path exit = owner.work.route.toCells(java.util.Set.of(destination), 1);
        // This tick's cells went elsewhere: no way is not known yet, he does not dig or climb for it.
        if (exit == null && owner.work.route.busyAnswers() != busy) return;
        if (exit != null) {
            CompanionMiningNavigation.walk(owner, exit);
            // Finish an ascent toward the player before yielding: following may be inactive or cross its start threshold
            // between goal updates. Work destinations retain their existing movement handoff and time budget.
            if (exitingToPlayer && belowExit(exit)) return;
            double dx = owner.getX() - start.x, dz = owner.getZ() - start.z;
            // Gaining height on a pillar is not yet an exit. Walk off the column before
            // yielding movement back to the task, otherwise a short route is cancelled mid-jump.
            if (dx * dx + dz * dz > 2.25 || owner.distanceToSqr(destination.getCenter()) < 9) stop(true);
            return;
        }
        if (forPlayer && !climbing && (placed == 0 || span.above()) && span.ashore(level)) return;
        // The column a bridge is to start from: nothing else of the rescue till he is up.
        if (span.rising()) { if (!columnUp(level)) stop(false); return; }
        if (exitingToPlayer && !climbing && placed == 0 && !span.noColumn() && span.aside(level, destination)) return;
        if (digTarget != null) {
            if (!safeTarget(level, digTarget)) { digTarget = null; breaking.reset(); }
            else { dig(level); return; }
        }
        if (aside != null && goAside(level)) return;
        if (exitingToPlayer && (toPortal || !climbing) && span.tick(level, destination)) return;
        // Down like a player (a pillar, a ledge with no way off): the block under the feet is dug where ground is seen at most
        // three blocks lower — a drop that does not hurt (marathon 23.10: on a pillar of soil seven high, «иди ко мне» ended in
        // «застрял» while every block under him was soil).
        // Not for a drop lying below (he walks to it), and not back down the steps he has just cut up a wall.
        if (destination.getY() < owner.getY() - 1.5 && !climbing && !owner.hasPendingLoot() && safeBelow(level, feet().below())) {
            // On a stair of his mine the hole would cut his way up: he goes down beside it, and through it only where no side is fit.
            if (ownStairFloor(feet().below()) && stepOffStairs(level)) return;
            digTarget = feet().below().immutable(); dig(level); return;
        }
        // Up a wall like a player (game log 23.10: a ravine, nothing to build a column from): dig the cell over the head and the
        // two in front one higher, step up, again — a staircase cut into the wall, then the ordinary way once there is one.
        if (destination.getY() > owner.getY() + 1.5 && !span.outside() && stairStep(level)) return;
        // Pushed to the very edge of his column (the player stands there too), nothing is under his own cell: back to its middle first.
        if (toPortal && destination.getY() > owner.getY() + .5 && toTheMiddle(level)) return;
        // To the portal no column is begun with fewer blocks than its height takes; what a bridge from its top would take is not counted.
        if (destination.getY() > owner.getY() + .5 && !span.noColumn() && !leftHere() && !(toPortal && blocksCarried() < destination.getY() - owner.getY() - .5) && columnUp(level)) return;
        // Straight on through a wall at his own height (the Nether's rock between a pit's top and the portal): the passage is dug cell by cell
        // and stepped into; the cells round him below would be opened without ever getting him through more than one block of it.
        // Only on the climb to the portal he leads to, and in the Nether, on a walk to a portal (the errand's walk out, or the player's «зайди в
        // портал» there) or to the player with digging on the way switched on: the search that digs sees a short passage only, and he stood in the
        // rock fifty blocks from the player (game 31.12). Walking to work he never bores through the land (review 15.11).
        if (Math.abs(destination.getY() - owner.getY()) <= 1.5) {
            boolean nether = level.dimension() == Level.NETHER;
            if (toPortal || nether && owner.portals.walking() ? tunnelStep(level) : nether && exitingToPlayer && owner.digThroughOn && tunnelToPlayer(level)) return;
        }
        digTarget = findDigTarget(level);
        if (digTarget != null) { dig(level); return; }
        // Shut in right under his own stairs: their floor goes last.
        BlockPos roof = feet().above(2);
        if (destination.getY() > owner.getY() + 1.5 && ownStairFloor(roof) && diggable(level, roof)) { digTarget = roof.immutable(); dig(level); return; }
        // An item just dislodged above the mob may still be falling toward pickup range.
        if (owner.hasPendingLoot() && elapsed < 150) return;
        stop(false);
    }

    /** A block of a column under his feet: to the middle of the cell, then the jump; false when he has none to set or no room to jump. */
    private boolean columnUp(ServerLevel level) {
        if (!prepareBlock() || !canJump(level)) return false;
        BlockPos cell = feet();
        double horizontal = Math.pow(owner.getX() - cell.getX() - .5, 2) + Math.pow(owner.getZ() - cell.getZ() - .5, 2);
        if (horizontal > .0144) {
            owner.getNavigation().stop(); owner.getMoveControl().setWantedPosition(cell.getX() + .5, cell.getY(), cell.getZ() + .5, .6); return true;
        }
        if (toPortal && !level.getEntities(owner, new AABB(cell), e -> e instanceof net.minecraft.world.entity.player.Player && e.isAlive()).isEmpty()) {
            owner.getNavigation().stop(); owner.workStatus("Отойди на шаг: ты стоишь там, куда мне ставить блок."); return true;
        }
        jumpCell = cell.immutable(); jumpTicks = 0;
        owner.getNavigation().stop(); owner.getJumpControl().jump();
        owner.workStatus("Выбираюсь: подпрыгну и поставлю блок под ноги.");
        return true;
    }

    /** Over the edge of the one block that holds him: to the middle of it; false when his cell has a floor of its own. */
    private boolean toTheMiddle(ServerLevel level) {
        BlockPos under = feet().below(), held = owner.getOnPos();
        if (held.equals(under) || held.getY() != under.getY() || level.getBlockState(under).isFaceSturdy(level, under, Direction.UP)
                || !level.getBlockState(held).isFaceSturdy(level, held, Direction.UP)) return false;
        owner.getNavigation().stop(); owner.getMoveControl().setWantedPosition(held.getX() + .5, held.getY() + 1, held.getZ() + .5, .6);
        return true;
    }

    /** A block destination can end the path beside it, below its own height. */
    private boolean belowExit(Path exit) {
        var end = exit.getEndNode();
        int height = end == null ? destination.getY() : Math.min(destination.getY(), end.y);
        return owner.getY() < height - .5;
    }

    /**
     * A block to stand on: soil first, then stone the work does not need, then wood only when the work needs none
     * (review 22.10, В8). Nothing spare: digging a way out is tried instead.
     */
    private boolean prepareBlock() {
        if (spare(owner.getMainHandItem())) return true;
        ItemStack chosen = ItemStack.EMPTY;
        int best = Integer.MAX_VALUE;
        for (int slot = 0; slot < owner.getContainerSize(); slot++) {
            ItemStack candidate = owner.getItem(slot);
            if (!spare(candidate)) continue;
            int rank = CompanionTools.soilItem(candidate) ? 0 : candidate.is(ItemTags.PLANKS) ? 2 : candidate.is(Items.END_STONE) ? 3 : 1;
            if (rank < best) { best = rank; chosen = candidate; }
        }
        if (!chosen.isEmpty()) return owner.equipForSupport(BuiltInRegistries.ITEM.getKey(chosen.getItem()).toString()).success();
        if (!owner.workWoodSpare()) return false;
        for (int slot = 0; slot < owner.getContainerSize(); slot++) {
            ItemStack logs = owner.getItem(slot);
            // The player's logs of a stopped sorting are not his to make planks of (in the game 29.10 he climbed on them).
            if (!logs.is(ItemTags.LOGS) || owner.carriedForPlayer(logs) || logs.getCount() <= owner.work.handOver.reserved(logs)) continue;
            String type = BuiltInRegistries.ITEM.getKey(logs.getItem()).getPath().replaceFirst("^stripped_", "").replaceFirst("_(log|wood|stem|hyphae)$", "");
            if (owner.craftFromBag("minecraft:" + type + "_planks", 1).success()) return prepareBlock();
        }
        return false;
    }
    /** The blocks he carries that a column of his would be built of. */
    int blocksCarried() {
        int count = spare(owner.getMainHandItem()) ? owner.getMainHandItem().getCount() : 0;
        for (int slot = 0; slot < owner.getContainerSize(); slot++) if (spare(owner.getItem(slot))) count += owner.getItem(slot).getCount();
        return count;
    }
    private boolean spare(ItemStack stack) {
        if (!buildingBlock(stack) || owner.carriedForPlayer(stack) || stack.getCount() <= owner.work.handOver.reserved(stack)) return false;
        if (CompanionTools.soilItem(stack) || stack.is(Items.STONE) || stack.is(Items.NETHERRACK) || stack.is(Items.BASALT)) return true;
        if (stack.is(ItemTags.PLANKS)) return owner.workWoodSpare();
        // Comes back only to a pickaxe (issue 473: 66 of it in the End, and not one block to climb out of a hole on).
        if (stack.is(Items.END_STONE)) return CompanionPillarPlan.hasPickaxe(owner.temporaryPillar);
        long reserve = owner.workStoneReserve();
        return CompanionTools.count(owner, ItemTags.STONE_TOOL_MATERIALS) - reserve >= 1;
    }
    private boolean buildingBlock(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof BlockItem && (CompanionTools.soilItem(stack) || stack.is(ItemTags.PLANKS)
                || stack.is(Items.COBBLESTONE) || stack.is(Items.STONE) || stack.is(Items.COBBLED_DEEPSLATE)
                || stack.is(Items.NETHERRACK) || stack.is(Items.BASALT) || stack.is(Items.BLACKSTONE) || stack.is(Items.END_STONE));
    }
    /** A stair or tunnel cell of his mine, feet or head: a block set there shuts his own way, and the climb or the walk back cannot open it again. */
    private boolean ownMineCell(BlockPos cell) {
        CompanionMineSite mine = owner.work.mine;
        if (!mine.exists()) return false;
        if (mine.inTunnel(cell) || mine.above().contains(cell) || mine.above().contains(cell.below()) || cell.equals(mine.entrance()) || cell.below().equals(mine.entrance())) return true;
        return mine.stands().contains(cell) || mine.stands().contains(cell.below());
    }
    /** The floor of a stair of his mine: without it the next stair is two blocks up. The record keeps no dimension, a mine is dug in the Overworld only. */
    private boolean ownStairFloor(BlockPos pos) { return owner.level().dimension() == Level.OVERWORLD && owner.work.mine.carriesStand(pos); }
    private boolean canJump(ServerLevel level) {
        BlockPos cell = feet();
        if (ownMineCell(cell) || !level.hasChunkAt(cell) || !level.getFluidState(cell).isEmpty() || !level.getBlockState(cell).canBeReplaced()
                || !level.getBlockState(cell.below()).isFaceSturdy(level, cell.below(), Direction.UP)) return false;
        for (int y = 1; y <= 3; y++) {
            BlockPos above = cell.above(y);
            if (!level.hasChunkAt(above) || !level.getFluidState(above).isEmpty() || !level.getBlockState(above).getCollisionShape(level, above).isEmpty()) return false;
        }
        return true;
    }
    private void jump(ServerLevel level) {
        owner.getNavigation().stop(); jumpTicks++;
        owner.getMoveControl().setWantedPosition(jumpCell.getX() + .5, owner.getY(), jumpCell.getZ() + .5, .35);
        if (owner.getBoundingBox().minY > jumpCell.getY() + 1.001 && !owner.getBoundingBox().intersects(new AABB(jumpCell))) {
            if (ownMineCell(jumpCell) || !buildingBlock(owner.getMainHandItem()) || !level.getBlockState(jumpCell).canBeReplaced()
                    || !level.getFluidState(jumpCell).isEmpty() || !level.getWorldBorder().isWithinBounds(jumpCell)) { stop(false); return; }
            if (!level.getEntities(owner, new AABB(jumpCell), e -> e instanceof LivingEntity && e.isAlive()).isEmpty()) {
                // The player he leads stands by him, now and then in his very cell: he comes down and tries again, the climb is not over for that.
                if (toPortal) jumpCell = null; else stop(false);
                return;
            }
            BlockState state = ((BlockItem)owner.getMainHandItem().getItem()).getBlock().defaultBlockState();
            if (!state.canSurvive(level, jumpCell) || !level.setBlockAndUpdate(jumpCell, state)) { stop(false); return; }
            owner.rememberPlaced(jumpCell);
            raised.remove(jumpCell.asLong()); raised.add(jumpCell.asLong());
            if (raised.size() > RAISED) raised.removeFirst();
            owner.animateAction(1, jumpCell, owner.getMainHandItem());
            owner.getMainHandItem().shrink(1); owner.setChanged(); owner.swing(InteractionHand.MAIN_HAND); placed++;
            var sound = state.getSoundType(level, jumpCell, owner);
            level.playSound(null, jumpCell, sound.getPlaceSound(), net.minecraft.sounds.SoundSource.BLOCKS, .7F, 1);
            jumpCell = null; return;
        }
        if (jumpTicks > 30 && owner.onGround()) { jumpCell = null; digTarget = findDigTarget(level); }
    }
    private boolean stairStep(ServerLevel level) {
        BlockPos feet = feet();
        java.util.List<Direction> directions = new java.util.ArrayList<>(Direction.Plane.HORIZONTAL.stream().toList());
        // To the portal the steps wind up under it: thirty-five of them straight on ended twenty-four blocks aside.
        directions.sort(java.util.Comparator.comparingDouble((Direction direction) -> direction == stairDirection && !toPortal ? -1 : feet.relative(direction).distSqr(destination)));
        for (Direction direction : directions) {
            if (blockedStairs.contains(feet.asLong() * 4 + direction.get2DDataValue())) continue;
            BlockPos step = feet.relative(direction), next = step.above();
            // A wall to cut steps into: solid underfoot in front, not a drop, and no fire or magma on the step or beside it.
            if (!level.getBlockState(step).isFaceSturdy(level, step, Direction.UP) || hot(level.getBlockState(step))
                    || nearFire(level, next) || nearFire(level, next.above())) continue;
            BlockPos closed = null;
            for (BlockPos cell : new BlockPos[]{feet.above(2), next, next.above()})
                if (!level.getBlockState(cell).getCollisionShape(level, cell).isEmpty()) { closed = cell; break; }
            if (closed != null && !safeToDig(level, closed)) continue;
            stairDirection = direction; climbing = true;
            owner.workStatus("Выбираюсь: копаю ступеньки наверх.");
            if (closed != null) { digTarget = closed.immutable(); dig(level); return true; }
            stepUp = next.immutable(); stepFrom = feet; stepTicks = 0;
            owner.getNavigation().stop(); owner.getJumpControl().jump();
            return true;
        }
        // No wall beside him (the middle of a ravine floor): a step towards the goal first, to the wall the steps go into.
        for (Direction direction : directions) {
            BlockPos aside = feet.relative(direction);
            if (blockedStairs.contains(feet.asLong() * 4 + direction.get2DDataValue()) || !CompanionMiningNavigation.standable(owner, aside)) continue;
            if (aside.distSqr(destination) >= feet.distSqr(destination)) continue;
            if (exitingToPlayer && span.shuts(level, feet, aside, destination)) continue;
            stairDirection = direction; stepUp = aside.immutable(); stepFrom = feet; stepTicks = 0; climbing = true;
            owner.getNavigation().stop();
            return true;
        }
        return false;
    }
    /**
     * A passage two cells high towards the destination: the cell in front and the one over it are dug if closed, then stepped into.
     * Only a cell nearer to the destination, on a floor that holds, with no fire, fluid or portal in it (a lit portal is no way for his
     * own feet: called to the player behind a wall with a portal in it, he stays); none, and nothing is done here. Never into the player's
     * building, a pressure plate, tripwire, berry bush or powder snow, or a cell with lava beside it.
     */
    private boolean tunnelStep(ServerLevel level) {
        BlockPos feet = feet();
        java.util.function.Predicate<BlockPos> builds = CompanionPicking.sites(owner, level);
        java.util.List<Direction> directions = new java.util.ArrayList<>(Direction.Plane.HORIZONTAL.stream().toList());
        directions.sort(java.util.Comparator.comparingDouble((Direction direction) -> direction == stairDirection ? -1 : feet.relative(direction).distSqr(destination)));
        for (Direction direction : directions) {
            if (feet.relative(direction).distSqr(destination) < feet.distSqr(destination) && stepInto(level, feet, direction, builds)) return true;
        }
        return false;
    }
    /**
     * The same passage to the player, where people live: no block that holds a torch, a ladder, a sign, a frame or a painting, none by a door, a bed
     * or glass (the rules of digging on the way). Round such a block by up to three cells aside, never back; no way round, and he says so and waits.
     */
    private boolean tunnelToPlayer(ServerLevel level) {
        if (shutTo != null && shutTo.closerThan(destination, 4) && level.getGameTime() < shutUntil) { shut(); return true; }
        BlockPos feet = feet();
        var rules = new CompanionDigging(owner, level, true);
        boolean[] kept = {false};
        java.util.function.Predicate<BlockPos> builds = ((java.util.function.Predicate<BlockPos>) cell -> {
            boolean keeps = !level.getBlockState(cell).getCollisionShape(level, cell).isEmpty() && (!rules.spares(cell, level.getBlockState(cell), true) || CompanionDigging.hung(level, cell));
            kept[0] |= keeps;
            return keeps;
        }).or(CompanionPicking.sites(owner, level));
        java.util.List<Direction> directions = new java.util.ArrayList<>(Direction.Plane.HORIZONTAL.stream().toList());
        directions.sort(java.util.Comparator.comparingDouble((Direction direction) -> feet.relative(direction).distSqr(destination)));
        Direction back = directions.getLast(), before = stairDirection;
        if (before != null) { directions.remove(before); directions.addFirst(before); }
        for (Direction direction : directions)
            if (feet.relative(direction).distSqr(destination) < feet.distSqr(destination) && stepInto(level, feet, direction, builds)) return true;
        if (!kept[0]) return false;
        for (Direction direction : directions) {
            if (direction == back || asides >= 3 || !stepInto(level, feet, direction, builds)) continue;
            if (blockedStairs.add(feet.relative(direction).asLong() * 4 + direction.getOpposite().get2DDataValue())) asides++;
            return true;
        }
        shutTo = destination; shutUntil = level.getGameTime() + 1200;
        shut();
        return true;
    }
    private void shut() {
        stop(false);
        owner.workStatus(SHUT);
        long now = owner.level().getGameTime();
        if (now - shutSaidAt < SHUT_SAID_AGAIN) return;
        shutSaidAt = now;
        owner.autonomySay(SHUT, false);
    }
    /** From a stair of his mine into the rock beside it, to a cell he can dig down from as safely as from the stair; no such side, and nothing is done. */
    private boolean stepOffStairs(ServerLevel level) {
        BlockPos feet = feet();
        java.util.function.Predicate<BlockPos> builds = CompanionPicking.sites(owner, level);
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos side = feet.relative(direction);
            if (ownStairFloor(side.below()) || !safeBelow(level, side.below()) || !stepInto(level, feet, direction, builds)) continue;
            aside = side.immutable();
            return true;
        }
        return false;
    }
    /**
     * The way down beside the stair, once chosen: in, to the middle of the cell (at its edge the stair holds him over the hole) and straight down.
     * What he dug may still lie about, it is no reason to open the walls meanwhile. False when it ends: the rescue goes on as usual.
     */
    private boolean goAside(ServerLevel level) {
        BlockPos feet = feet();
        if (feet.getX() == aside.getX() && feet.getZ() == aside.getZ() && feet.getY() <= aside.getY()) {
            if (destination.getY() < owner.getY() - 1.5 && !ownStairFloor(feet.below()) && safeBelow(level, feet.below())) {
                if (Math.abs(owner.getX() - feet.getX() - .5) > .15 || Math.abs(owner.getZ() - feet.getZ() - .5) > .15) {
                    owner.getNavigation().stop(); owner.getMoveControl().setWantedPosition(feet.getX() + .5, feet.getY(), feet.getZ() + .5, .6); return true;
                }
                digTarget = feet.below().immutable(); dig(level); return true;
            }
        } else if (feet.getY() == aside.getY() && feet.distManhattan(aside) == 1
                && stepInto(level, feet, Direction.getNearest(aside.getX() - feet.getX(), 0, aside.getZ() - feet.getZ()), CompanionPicking.sites(owner, level))) return true;
        aside = null;
        return false;
    }
    /** The cell in front is dug two high if closed, then stepped into; false when it is no fit cell (see {@link #tunnelStep}). */
    private boolean stepInto(ServerLevel level, BlockPos feet, Direction direction, java.util.function.Predicate<BlockPos> builds) {
        BlockPos step = feet.relative(direction), head = step.above(), floor = step.below();
        if (blockedStairs.contains(feet.asLong() * 4 + direction.get2DDataValue())) return false;
        if (!level.hasChunkAt(step) || !level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP) || hot(level.getBlockState(floor))
                || !level.getFluidState(step).isEmpty() || !level.getFluidState(head).isEmpty() || nearFire(level, step) || nearFire(level, head)
                || gate(level.getBlockState(step)) || gate(level.getBlockState(head))
                || builds.test(step) || builds.test(head) || trap(level, step) || trap(level, head)) return false;
        BlockPos closed = null;
        for (BlockPos cell : new BlockPos[]{step, head})
            if (!level.getBlockState(cell).getCollisionShape(level, cell).isEmpty()) { closed = cell; break; }
        if (closed != null && !safeToDig(level, closed)) return false;
        stairDirection = direction;
        owner.workStatus("Выбираюсь: прокапываю проход к цели.");
        if (closed != null) { digTarget = closed.immutable(); dig(level); return true; }
        stepUp = step.immutable(); stepFrom = feet; stepTicks = 0;
        owner.getNavigation().stop();
        return true;
    }
    /** Onto the step just cut; a step that cannot be taken is not tried again from the same cell. */
    private void stepUp() {
        owner.getMoveControl().setWantedPosition(stepUp.getX() + .5, stepUp.getY(), stepUp.getZ() + .5, .6);
        if (feet().equals(stepUp)) { stepUp = null; return; }
        if (owner.onGround() && ++stepTicks % 8 == 0) owner.getJumpControl().jump();
        if (stepTicks > 48) { blockedStairs.add(stepFrom.asLong() * 4 + stairDirection.get2DDataValue()); stairDirection = null; stepUp = null; }
    }

    private BlockPos findDigTarget(ServerLevel level) {
        BlockPos feet = feet();
        for (int up : new int[]{2, 3}) if (safeToDig(level, feet.above(up))) return feet.above(up);
        ListDirection[] directions = new ListDirection[4]; int index = 0;
        for (Direction direction : Direction.Plane.HORIZONTAL) directions[index++] = new ListDirection(direction, feet.relative(direction).distSqr(destination));
        java.util.Arrays.sort(directions, java.util.Comparator.comparingDouble(ListDirection::score));
        for (ListDirection candidate : directions) for (int up : new int[]{2, 1, 0}) {
            BlockPos pos = feet.relative(candidate.direction).above(up);
            if (safeToDig(level, pos)) return pos;
        }
        return null;
    }
    private record ListDirection(Direction direction, double score) { }
    /**
     * The land of the player's buildings is no way for him: the floor, the walls and the roof of a base dug into the rock look like any other rock. Only from a
     * wild place with the goal above it the way out goes through the wall, by the home too; and his own blocks and the leaves of a tree are taken anywhere.
     */
    private boolean spared(ServerLevel level, BlockPos pos) {
        if (!sites.test(pos) || owner.placedByMe(pos) || level.getBlockState(pos).is(net.minecraft.tags.BlockTags.LEAVES)) return false;
        if (wild == null) wild = destination != null && destination.getY() - owner.getY() > 1.25 && CompanionClimbToPlayer.wild(level, owner.blockPosition(), destination);
        return !wild;
    }
    boolean safeToDig(ServerLevel level, BlockPos pos) { return !ownStairFloor(pos) && diggable(level, pos); }
    private boolean theirs(ServerLevel level, BlockPos pos) {
        if (owner.getOwnerId() == null) return false;
        if (spared(level, pos)) return true;
        var builds = CompanionPlayerBuilds.get(level.getServer());
        return builds.placedNatural(owner.getOwnerId(), level).test(pos) || builds.placedStone(owner.getOwnerId(), level).test(pos);
    }

    private boolean diggable(ServerLevel level, BlockPos pos) {
        if (theirs(level, pos) || !level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos) || owner.distanceToSqr(pos.getCenter()) > 16) return false;
        // A plug of his closes a cave: a way cut out of the rock does not go through it.
        if (owner.work.mine.seals().contains(pos) || owner.work.mine.forbidden(pos)) return false;
        BlockState state = level.getBlockState(pos);
        if (!(CompanionQuarry.soil(state) || rock(state) || state.is(net.minecraft.tags.BlockTags.LEAVES)) || CompanionPillarPlan.playerLeaf(state) || state.getDestroySpeed(level, pos) < 0) return false;
        for (Direction direction : Direction.values()) {
            BlockPos near = pos.relative(direction);
            var fluid = level.getFluidState(near);
            // Marathon 23.10: out of a flooded shaft at the bottom of a ravine every wall cell touches the water, and no step was ever
            // cut. Water only wets the new step (a player digs there); lava never. Sand or gravel falls in only from above, and so
            // does water: in an expedition's pocket a block wide it takes the air he breathes (seed 7, a pocket under an aquifer).
            if (!level.hasChunkAt(near) || fluid.is(net.minecraft.tags.FluidTags.LAVA) || direction == Direction.UP && !fluid.isEmpty() && owner.work.expedition.active() || level.getBlockEntity(near) != null
                    || level.getBlockState(near).is(Blocks.CRAFTING_TABLE)
                    || direction == Direction.UP && level.getBlockState(near).getBlock() instanceof net.minecraft.world.level.block.FallingBlock) return false;
        }
        // Himself only on top of it: pressed to a wall he is over the edge of its block, and stood there for good (review 31.12).
        AABB top = new AABB(pos.above()).inflate(.05, .1, .05);
        return level.getEntities(owner, top, entity -> entity instanceof LivingEntity && entity.isAlive()).isEmpty()
                && !(owner.getY() > pos.getY() + .5 && owner.getBoundingBox().intersects(top))
                && CompanionMiningNavigation.visible(owner, owner.getEyePosition(), pos);
    }
    /** The block under his feet may go: soil or stone, no lava round it, and below it ground within three blocks, nothing hot. */
    private boolean safeBelow(ServerLevel level, BlockPos pos) {
        if (theirs(level, pos) || !level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos)) return false;
        BlockState state = level.getBlockState(pos);
        if (!(CompanionQuarry.soil(state) || rock(state)) || state.getDestroySpeed(level, pos) < 0
                || state.getBlock() instanceof net.minecraft.world.level.block.FallingBlock) return false;
        for (Direction direction : Direction.values()) {
            BlockPos near = pos.relative(direction);
            if (!level.hasChunkAt(near) || level.getFluidState(near).is(net.minecraft.tags.FluidTags.LAVA) || level.getBlockEntity(near) != null
                    || level.getBlockState(near).is(Blocks.CRAFTING_TABLE)) return false;
        }
        for (int down = 1; down <= 3; down++) {
            BlockPos cell = pos.below(down);
            if (!level.hasChunkAt(cell) || level.getFluidState(cell).is(net.minecraft.tags.FluidTags.LAVA) || hot(level.getBlockState(cell))) return false;
            if (level.getBlockState(cell).isFaceSturdy(level, cell, Direction.UP)) return true;
            if (!level.getBlockState(cell).getCollisionShape(level, cell).isEmpty()) return false;
        }
        return false;
    }
    /**
     * Ground to dig a way out of: the natural stone, and the Nether's and the End's own (recon 04.11, E1: in a pocket of netherrack, by
     * the End's obsidian platform «Не могу к тебе пройти»), with all the surface of the Nether's five lands. Not in isStone: stone orders count by it.
     */
    static boolean rock(BlockState state) {
        return CompanionWork.isStone(state) || state.is(net.minecraft.tags.BlockTags.BASE_STONE_NETHER) || state.is(Blocks.END_STONE) || netherTop(state);
    }
    /** What covers the Nether's rock in its forests and the valley of souls. */
    static boolean netherTop(BlockState state) {
        return state.is(net.minecraft.tags.BlockTags.NYLIUM) || state.is(net.minecraft.tags.BlockTags.WART_BLOCKS) || state.is(Blocks.SOUL_SAND) || state.is(Blocks.SOUL_SOIL);
    }
    /** A cell he must not walk into: a trigger, a bush that hurts, powder snow, lava beside it. */
    private static boolean trap(ServerLevel level, BlockPos cell) {
        BlockState state = level.getBlockState(cell);
        if (state.is(net.minecraft.tags.BlockTags.PRESSURE_PLATES) || state.is(Blocks.TRIPWIRE) || state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.POWDER_SNOW)) return true;
        for (Direction direction : Direction.values())
            if (level.getFluidState(cell.relative(direction)).is(net.minecraft.tags.FluidTags.LAVA)) return true;
        return false;
    }
    private static boolean gate(BlockState state) {
        return state.is(Blocks.NETHER_PORTAL) || state.is(Blocks.END_PORTAL) || state.is(Blocks.END_GATEWAY);
    }
    /** Burns or scorches where he would stand or drop: in the Nether fire lies on netherrack and magma in it (review 05.11). */
    private static boolean hot(BlockState state) {
        return state.is(net.minecraft.tags.BlockTags.FIRE) || state.is(Blocks.MAGMA_BLOCK);
    }
    /** A cell to step into: a fire beside it burns him too, the step overshoots its middle by a few tenths (review 05.11). */
    private static boolean nearFire(ServerLevel level, BlockPos cell) {
        if (hot(level.getBlockState(cell))) return true;
        for (Direction direction : Direction.Plane.HORIZONTAL)
            if (level.getBlockState(cell.relative(direction)).is(net.minecraft.tags.BlockTags.FIRE)) return true;
        return false;
    }
    private boolean safeTarget(ServerLevel level, BlockPos pos) {
        if (pos.equals(feet().below())) return safeBelow(level, pos);
        return pos.equals(feet().above(2)) ? diggable(level, pos) : safeToDig(level, pos);
    }
    private void dig(ServerLevel level) {
        BlockState state = level.getBlockState(digTarget);
        // Stone with no pickaxe of his, or only a diamond one: one is made of what the bag has (netherrack goes in 2 s by hand, and so
        // does what covers it: no wood and bench spent on it), then the rule takes the tool for the block, the diamond one only with no other.
        if (rock(state) && (CompanionTools.count(owner, ItemTags.PICKAXES) == 0 || owner.work.items.onlyDearPickaxe())
                && state.getDestroySpeed(level, digTarget) > 1 && makePickaxe(level, state)) return;
        // One choice of the tool, not the best one and then the spared one: that was two swaps every tick of a block.
        if (!owner.work.items.holdSparePickaxe(state)) owner.takeToolForBlock(state);
        owner.getLookControl().setLookAt(digTarget.getX() + .5, digTarget.getY() + .5, digTarget.getZ() + .5);
        owner.workStatus(digTarget.equals(feet().below()) ? "Спускаюсь: раскапываю блок под ногами." : "Расчищаю небольшой проход, чтобы выбраться.");
        if (!breaking.tick(level, digTarget)) return;
        var tool = owner.getMainHandItem();
        var drops = CompanionTools.drops(state, level, digTarget, null, owner, tool);
        // A full bag is no reason to stay shut in (live run 26.12: the same block dug 51 times over): the block breaks as for a player,
        // and what has no room falls loose, not as harvest he would wait for. Only soil, rock and leaves are dug here, nothing precious.
        boolean fits = owner.canStoreDrops(drops);
        if (!theirs(level, digTarget) && safeTarget(level, digTarget) && level.destroyBlock(digTarget, false, owner, 512)) {
            CompanionTools.wearOnBreak(tool, level, state, digTarget, owner); dug++;
            // On the way to the portal the rock is no harvest: he went back down for it, thirty blocks.
            if (fits && !toPortal) owner.dropHarvest(digTarget, drops);
            else for (ItemStack stack : drops) net.minecraft.world.level.block.Block.popResource(level, digTarget, stack);
            owner.loot.broke(digTarget);
        }
        owner.putToolAway();
        breaking.reset(); digTarget = null;
    }
    /**
     * No pickaxe for the stone: one is made of the wood in the bag, even wood kept for the work — two logs' worth against some 7.5 s a
     * stone by hand. A wooden one: stone may be the work's or the player's. Beside a diamond pickaxe alone a stone one (ticket 273). Only when the craft will go through (a failed one would be a deed and a worried face each stone), not of the player's
     * things. True when a bench was set down for it: taken again first.
     */
    private boolean makePickaxe(ServerLevel level, BlockState state) {
        if (digTarget.equals(pickaxeCheckedFor)) return false;
        pickaxeCheckedFor = digTarget;
        // «Сложи в сундук», «дай мне»: the logs may be on their way to the player.
        if (owner.work.job == CompanionWork.Job.STORE || owner.work.job == CompanionWork.Job.GIVE) return false;
        for (int slot = 0; slot < owner.getContainerSize(); slot++) {
            ItemStack stack = owner.getItem(slot);
            if ((stack.is(ItemTags.LOGS) || stack.is(ItemTags.PLANKS)) && owner.carriedForPlayer(stack)) return false;
        }
        boolean stone = owner.work.items.onlyDearPickaxe();
        String item = stone ? "minecraft:stone_pickaxe" : "minecraft:wooden_pickaxe";
        boolean benchHere = owner.hasCraftingTableNearby();
        // A stone one is only a saving: not of stone a stone order or a building counts, and not for a bench a full bag would leave
        // down here (he has a pickaxe to get out with).
        if (stone && (owner.work.job == CompanionWork.Job.STONE || owner.work.job == CompanionWork.Job.HOUSE
                || owner.work.job == CompanionWork.Job.FOUNDATION || !benchHere && !owner.work.items.roomForTheBenchBack())) return false;
        if (!CompanionCrafting.plan(level, owner.companionInventory, item, 1, benchHere).success()) return false;
        if (!benchHere && owner.placement.findPlacementPosition(level, Blocks.CRAFTING_TABLE, owner.blockPosition(), pos -> true) == null) return false;
        // Stuck down here, the bench he remembers up there is no walk: a new one is set down as for a work that cannot reach it.
        boolean newBench = owner.newBenchAllowed;
        owner.allowNewBench(true); owner.placement.benchSetDown = null;
        boolean made = owner.craftFromBag(item, 1).success();
        owner.allowNewBench(newBench);
        bench = owner.placement.benchSetDown;
        if (made) CompanionTools.equip(owner, ItemTags.PICKAXES, state);
        if (bench != null) breaking.reset();
        return bench != null;
    }
    private void packBench(ServerLevel level) {
        BlockState state = level.getBlockState(bench);
        if (!state.is(Blocks.CRAFTING_TABLE) || owner.distanceToSqr(bench.getCenter()) > 16) { bench = null; return; }
        owner.selectToolForBlock(state);
        owner.getLookControl().setLookAt(bench.getX() + .5, bench.getY() + .5, bench.getZ() + .5);
        owner.workStatus("Забираю верстак, с киркой выбираюсь дальше.");
        if (!breaking.tick(level, bench)) return;
        var tool = owner.getMainHandItem();
        var drops = CompanionTools.drops(state, level, bench, level.getBlockEntity(bench), owner, tool);
        breaking.reset();
        if (!owner.canStoreDrops(drops)) { leaveBench(); return; }
        if (level.destroyBlock(bench, false, owner, 512)) { CompanionTools.wearOnBreak(tool, level, state, bench, owner); owner.dropHarvest(bench, drops); }
        bench = null;
    }
    /** Not taken now (a new order, no room in the bag): a travelling bench, which the work order picks up when it ends. */
    private void leaveBench() {
        if (bench != null && !owner.fieldBenches.contains(bench)) owner.fieldBenches.add(bench);
        bench = null;
    }
    private void stop(boolean success) {
        restoreHand();
        if (success && (placed > 0 || dug > 0)) owner.routeRecovered();
        active = false; stalled = 0; observed = owner.position(); jumpCell = digTarget = null; stepUp = aside = null; breaking.reset();
        // Not a step from where it began: a long pause, in which the work's own patience runs out and it ends with its reason.
        // Every rescue pauses the work, which starts that patience over, so the two went round for good (ticket 272).
        retryAfter = owner.level().getGameTime() + (success || start.distanceToSqr(owner.position()) > 2.25 ? 40 : 200);
        // With no work running, the status still holds the result of the finished one (game log 22.10: «Выбрался…» replaced it).
        if (owner.hasActiveWorkOrder()) owner.workStatus(success ? "Выбрался, продолжаю задачу." : "Здесь пока не получилось выбраться безопасным способом.");
    }
    private void restoreHand() {
        // The dig ends here: a hand kept for a break of the work is no longer owed, and its stale restore would fire on the next putToolAway.
        owner.forgetKeptHand();
        if (previousHand == null) return;
        if (previousHand.isEmpty()) owner.unequipForSupport("mainhand");
        else owner.equipForSupport(previousHand);
        previousHand = null;
    }
}
