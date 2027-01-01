package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A short, inventory-backed dirt pillar. Movement and falling use normal entity physics.
 * The steps are a per-climb limit: a leaf crown's column keeps its six, a way up to a block he cannot walk to (PATH7, #105)
 * is as tall as the player's own search distance — he walks as close as he can, builds from there, and a block in the sky is
 * his however high it hangs (the owner, 28.11: no artificial thirty-two).
 */
public final class CompanionPillar {
    public static final String DESCENT_HELP = "Мне нужна помощь со спуском";
    /** The steps a leaf crown's column may take: a crown stands close over the trunk. */
    public static final int LEAF_SUPPORTS = 6;
    /** The same six under the name the scaffold of a construction foundation asks it by. */
    public static final int MAX_SUPPORTS = LEAF_SUPPORTS;
    public static final int MAX_FOUNDATION_SUPPORTS = 16;
    /**
     * The one hard ceiling of a way, in blocks: the largest search distance the player may set («Дальность поиска»), so the
     * way never reaches farther than the player's own world is set to.
     */
    public static final int WAY_CEILING = 128;
    static final double REACH_SQR = CompanionEntity.LOG_INTERACTION_RANGE_SQR;
    static final int MAX_ATTEMPT_TICKS = 200;
    /** The ticks of one way's climb: its own steps at this much each, so thirteen steps still have room. */
    static final int WAY_STEP_TICKS = 40;
    static final int STALLED_TICKS = 80;
    static final int STEP_INTERVAL = 10;
    /** A stand ({@link #tickUp}): how many times a mob in the cell of a support may stop its jump, and the pace of its supports. */
    static final int STAND_JUMPS = 4, STAND_INTERVAL = 2;
    static final double STAND_OFF_CENTRE_SQR = .25 * .25;
    /** How long in all the descent of a stand waits with mobs about that cannot get at him, and with one that can, before it goes on regardless; how often they are looked for. */
    static final int WAIT_ABOUT = 20 * 30, WAIT_SOUGHT = 20 * 120, WAIT_LOOK_EVERY = 20;
    public enum Outcome { WORKING, READY, FAILED }

    record Support(BlockPos pos, BlockState state, boolean borrowed) { }
    record Left(BlockPos base, List<Support> supports) { }
    record Column(BlockPos feet, Path path, int steps, double score) { }

    final CompanionEntity owner;
    final CompanionBlockBreaking breaking;
    final CompanionStandCells cells;
    final List<Support> supports = new ArrayList<>();
    /** The stands he was thrown off and let go in the middle of a fight (letGo), the last one last. */
    final List<Left> left = new ArrayList<>();
    BlockPos base;
    BlockPos target;
    BlockPos jumpCell;
    BlockPos branch;
    Path approach;
    Vec3 lastProgress;
    int attemptTicks;
    int stalledTicks;
    int jumpTicks;
    /** The highest his feet reached in the last jump: said with a failed one, so the reason is read from the world. */
    double jumpTop;
    int failedJumps;
    int cooldown;
    int cleanupTicks;
    final Set<BlockPos> triedStands = new HashSet<>();
    /** Ticks the column could not be planned for want of a search (he is in the air): waited for, bounded. */
    int unplannedTicks;
    static final int UNPLANNED_TICKS = 40;
    /** The feet a column to this target could stand at, best first: a foot that fails is traded for the next one, and only every
     *  one of them failing gives the column up (the owner, 25.11: it refused over one foot while other cells were about). */
    List<Column> feet = new ArrayList<>();
    /** How many of those feet were asked of the route: each answer is a search, and a search is not free. */
    int feetAsked;
    /** The target those feet belong to: its candidates are kept while they are asked, a few per tick. */
    BlockPos feetTarget;
    /** A foot could not be answered this tick (the cells went elsewhere, or no search came about): not a failure, ask again. */
    boolean footUnknown;
    boolean recovering;
    /**
     * A cleanup asked while the drop this column was the way to is still not in his bag: the column stands under it and climbs
     * the steps it still needs to it (tickHeld), and comes down once the drop is in the bag (the owner, 26.11: the column came
     * down before the drop was taken, the drop stayed high, and a second column had to be raised for it).
     */
    boolean held;
    int heldTicks;
    /** Ticks a climb may stand for a fight before it goes on by itself: a foe it cannot come at must not hold it for ever. */
    static final int PAUSE_TICKS = 20 * 45;
    /** The held climb could not come at the drop: the column comes down as asked, and the pickup's own way is the drop's. */
    boolean holdGivenUp;
    /** Ticks a held column may stand before the cleanup asked for goes on (another player may need the ground). */
    static final int HOLD_TICKS = 600;
    /** The steps this climb may take: a leaf crown's six, a way up's sixteen (set by tickToward). */
    int limit = LEAF_SUPPORTS;
    /** Whether this column is a way up to a block no walk reaches (PATH7), not a leaf crown's climb. */
    boolean way;
    /** Whether the climb is toward a cell a drop lies in rather than a block (PATH7: a drop is the same question). */
    boolean cellWay;
    /** This tick's climb is {@link #tickUnder}'s, or its blocks are being counted: the End's stone goes under his feet for it. */
    boolean under;
    /** He has stepped off the top of the column to a place beside it, level with it (CompanionCrystalBlow): back onto it before it comes down. */
    boolean aside;
    /** The last planning of a drop's column found no foot with soil enough for its steps: the refusal says so on later ticks too. */
    boolean cellWayNoSoil;
    /** Whether this climb is a log's: its reach is measured from the eyes, as a player chops (TREE5, #384). */
    boolean wood;

    /** The column is a stand of {@link #tickUp}, not a climb toward a block. */
    boolean stand;
    /** The stand is left standing with him off it ({@link #leaveStanding}). */
    boolean leftStanding;
    /** The descent of a stand waits for a fight ({@link #waitsForFight}): asked for by its goal, how long it has waited in all, when it last looked, and what that look said. */
    boolean heldForFight, fightNear;
    /** The ticks a climb has stood for a fight, and whether that pause is spent: the column then goes on by itself. */
    int pauseTicks;
    boolean pauseSpent, waitingForFight;
    int waited, lookedAt = -1;
    String failureReason = "";
    /** The hand a gather keeps while its column comes down: the tool for a support goes back into it after each break. */
    ItemStack keptHand;
    /** Whether the tool of the gather that asked for this descent stays in his hand: also a failed climb leaves it there. */
    boolean keepTool;
    public CompanionPillar(CompanionEntity owner) {
        this.owner = owner;
        breaking = new CompanionBlockBreaking(owner);
        cells = new CompanionStandCells(owner);
    }

    public boolean isActive() { return base != null || jumpCell != null || !supports.isEmpty(); }
    /** Whether the column standing is the way up of PATH7, not a leaf crown's climb. */
    public boolean isWayActive() { return way && isActive(); }
    /**
     * Whether this column is only a plan: a foot is chosen and no block of it is in the world, no jump on the way.
     */
    public boolean plannedOnly() { return base != null && supports.isEmpty() && jumpCell == null && !recovering && !stand; }
    /** The plan of a column is forgotten: the work found a walk to its block, so the column was not needed. */
    public void forgetPlan() { if (plannedOnly()) clearColumn(); }
    public boolean hasSupports() { return !supports.isEmpty(); }
    /** Whether a body or a drop resting on the column is on it: its box may sit on a support's corner, not only in the cell above it. */
    public boolean carries(AABB box) {
        for (Support support : supports) {
            BlockPos pos = support.pos();
            if (box.maxX > pos.getX() && box.minX < pos.getX() + 1 && box.maxZ > pos.getZ() && box.minZ < pos.getZ() + 1
                    && Math.abs(box.minY - (pos.getY() + 1)) < 0.2D) return true;
        }
        return false;
    }
    public boolean isRecovering() { return recovering; }
    /** A block of it is being broken: a weapon taken for a foe meanwhile would start it over, every half second. */
    boolean takingDown() { return recovering && breaking.busy(); }
    /**
     * How far a way reaches, in blocks: the player's own search distance («Дальность поиска»), so he walks as close as he can
     * and builds from there, and a block as far above him as he searches for is still his (the owner, 28.11: «подходит
     * максимально близко, а дальше строит; если в небо — строит в небо»). The same span is the steps a column may take, the
     * height a block may stand at, and how far the foot of a column may stand from him; {@link #WAY_CEILING} is the only cap.
     */
    public int waySpan() { return Math.clamp(owner.getSearchRadius(), 16, WAY_CEILING); }

    /** Whether the column stands held for the drop it was the way to: no descent until that drop is in his bag. */
    public boolean isHeld() { return held; }
    /** Whether the column stands waiting for a fight to be over: the work's stall watchdog is not to age meanwhile. */
    public boolean waitingForFight() { return waitingForFight; }
    public int supportCount() { return supports.size(); }
    public String failureReason() { return failureReason; }

    /** Called every server tick while harvesting. READY means that a normal log swing is in range. */
    public Outcome tickToward(BlockPos log) { return tickToward(log, true, LEAF_SUPPORTS, false, false); }
    /**
     * The same climb toward a block he breaks — a log of the trunk, or a leaf of a crown that stands above every stand cell
     * (a tree grown with bone meal, the owner 17.11: «он должен понимать что до него можно добраться если прокопать что то
     * или подстроиться»). A crown of leaves has no branch to switch to, so {@code wood} only decides what a swing over the
     * column means.
     */
    public Outcome tickToward(BlockPos block, boolean wood) { return tickToward(block, wood, LEAF_SUPPORTS, false, false); }

    /**
     * The same climb with its own limit on the steps. This entry is the foundation's scaffolding, not the new way: its
     * sixteen supports are still a short climb and the «Строить себе путь» switch does not apply to it.
     */
    public Outcome tickToward(BlockPos block, boolean wood, int maxSupports) {
        return tickToward(block, wood, maxSupports, false, false);
    }

    /**
     * The same climb toward a cell a drop lies in rather than a block (PATH7, #105: a drop and a block are one question of
     * geometry). A drop is taken from a cell his body touches it from, so the column rises until his feet are level with that
     * cell — the top support one below it, or beside it where that cell's floor is the drop's own block. The cell is air (the
     * drop lies in it), which a block's climb refuses. This is the new way, so the player's switch applies.
     */
    public Outcome tickTowardCell(BlockPos cell, int maxSupports) {
        return tickToward(cell, false, maxSupports, true, true);
    }

    /** The same, for a column standing right under the cell: READY only with his feet in that very cell (CompanionCrystalBlow). */
    Outcome tickUnder(BlockPos cell, int maxSupports) {
        under = true;
        try { return tickToward(cell, false, maxSupports, true, true); } finally { under = false; }
    }

    /** {@link #soilCarried} for that column. */
    int soilCarriedUnder() {
        under = true;
        try { return soilCarried(); } finally { under = false; }
    }

    /** The way to a block no walk reaches: the switch applies, but the block itself is not the air cell a drop lies in. */
    public Outcome tickTowardWay(BlockPos block, int maxSupports) {
        return tickToward(block, false, maxSupports, false, true);
    }
    Outcome tickToward(BlockPos block, boolean wood, int maxSupports, boolean cellWay, boolean way) {
        if (!(owner.level() instanceof ServerLevel level) || recovering) return Outcome.FAILED;
        this.cellWay = cellWay;
        this.wood = wood;
        limit = Math.clamp(maxSupports, 1, waySpan());
        this.way = way;
        // The wait is decided anew every tick: a tick that returns before the fight is looked at must not carry the last one's
        // answer (the pause read as unspent long after its bound, the judge's 30.11 bound).
        waitingForFight = false;
        // The stand of a fight is not a column for a tree or a leaf: it waits for the goal that raised it to take it down.
        if (stand) return Outcome.WORKING;
        // A fight wins over a climb: a foe he has taken as his target has his feet and his blows, and the column waits where it
        // stands — no jump into its reach, no watchdog of the climb. The same foot goes on with it once the fight is over, so the
        // climb is not cancelled and no second column is planned (the owner, 28.11: «драка важнее, потом доделает»).
        // A fight wins over a climb, but not for ever: a foe it cannot come at (behind a wall, out of the melee goal) would hold
        // the column standing with no watchdog at all, so the pause is counted and spent — after PAUSE_TICKS the same column goes
        // on. While it waits the work's own stall watchdog does not age (waitingForFight), or the order would die of «стоял без
        // продвижения» for standing exactly as the owner asked (the judge, 30.11).
        if (way && !cellWay && owner.getTarget() != null && owner.getTarget().isAlive()) {
            if (!pauseSpent) {
                waitingForFight = true;
                if (++pauseTicks <= PAUSE_TICKS) return Outcome.WORKING;
                pauseSpent = true;
            }
        } else {
            // No foe: the next one gets its own pause, and the count starts again.
            pauseTicks = 0;
            pauseSpent = false;
        }
        waitingForFight = false;
        if (!level.hasChunkAt(block) || (wood ? !level.getBlockState(block).is(BlockTags.LOGS) : !cellWay && level.getBlockState(block).isAir())) return Outcome.FAILED;
        if (CompanionPillarPlan.reached(this, block)) {
            if (jumpCell == null && owner.onGround()) return Outcome.READY;
        }
        if (base == null) {
            int busy = owner.work.route.busyAnswers();
            Column column = CompanionPillarPlan.planColumn(this, level, block);
            // A column it could not search to for want of this tick's cells is not one without a way: planned again next tick.
            // Nor is one whose search did not run at all (he is in the air, in a jump): waited for, but not for ever.
            if (column == null) {
                boolean notKnown = footUnknown || owner.work.route.busyAnswers() != busy;
                if (notKnown && ++unplannedTicks <= UNPLANNED_TICKS) return Outcome.WORKING;
                return Outcome.FAILED;
            }
            unplannedTicks = 0;
            base = column.feet();
            approach = column.path();
            holdGivenUp = false;
            resetWatchdog(block);
        } else if (!block.equals(target)) {
            resetWatchdog(block);
        }

        int needed = CompanionPillarPlan.stepsTo(this, block, base);
        if (needed < 0) return CompanionPillarPlan.footFailed(this, level, block, "с этой опоры не достану");
        if (needed > limit) return CompanionPillarPlan.footFailed(this, level, block, "верхушка слишком высокая для короткой опоры");
        if (CompanionPillarPlan.soilCount(this) < Math.max(0, needed - supports.size())) return fail("Для подъёма не хватает земли в сумке");
        if (++attemptTicks > attemptBudget() || !level.hasChunkAt(base)) return fail("Не получилось подняться, поищу дерево пониже");
        if (way && attemptTicks % 40 == 0) dev.aicompanion.CompanionDiagnostics.event(owner.diagnosticTrace(), "way_climb", "entity", owner.getUUID(),
                "base", base, "supports", supports.size(), "needed", needed, "limit", limit,
                "jump", jumpCell, "jumpTicks", jumpTicks, "ground", owner.onGround(), "feetY", Math.round(owner.getY() * 100) / 100D,
                "cooldown", cooldown, "soil", CompanionPillarPlan.soilCount(this));
        if (lastProgress == null || owner.position().distanceToSqr(lastProgress) >= 0.0025D) {
            lastProgress = owner.position();
            stalledTicks = 0;
        } else if (++stalledTicks > STALLED_TICKS) {
            return fail("У дерева не получается пройти, поищу другой подход");
        }
        if (cooldown > 0) cooldown--;

        if (jumpCell != null) return tickJump(level);

        int surfaceY = base.getY() + supports.size();
        double horizontal = CompanionPillarPlan.horizontalDistanceSqr(this, base);
        if (horizontal > 0.0144D || Math.abs(owner.getY() - surfaceY) > .2D) {
            if (!supports.isEmpty() && owner.getY() < surfaceY - 0.2D) return fail("Соскользнул с опоры, сначала уберу землю");
            // A nearby column can still be one level above/below us after digging its soil.
            // Follow the reachable route across that change instead of steering into the lip.
            if (supports.isEmpty() && (horizontal > 2.25D || Math.abs(owner.getY() - surfaceY) > .2D)) {
                if (approach == null || owner.getNavigation().isDone() && attemptTicks % 20 == 0) {
                    int busy = owner.work.route.busyAnswers();
                    approach = owner.work.route.toCells(Set.of(base));
                    if (approach == null && owner.work.route.busyAnswers() != busy) return Outcome.WORKING;
                }
                if (approach == null || !approach.canReach()) return CompanionPillarPlan.footFailed(this, level, block, "к опоре не пройти");
                CompanionMiningNavigation.walk(owner, approach);
            } else {
                owner.getNavigation().stop();
                owner.getMoveControl().setWantedPosition(base.getX() + 0.5D, surfaceY, base.getZ() + 0.5D, 0.6D);
            }
            return Outcome.WORKING;
        }
        owner.getNavigation().stop();
        if (!owner.onGround()) return Outcome.WORKING;
        if (Math.abs(owner.getY() - surfaceY) > 0.2D) return fail("Здесь неудобно подниматься, поищу другое место");
        if (owner.distanceToSqr(block.getX() + 0.5D, block.getY() + 0.5D, block.getZ() + 0.5D) <= REACH_SQR && !cellWay) return Outcome.READY;
        if (supports.size() >= needed || supports.size() >= limit || cooldown > 0) return Outcome.WORKING;
        BlockPos placement = base.above(supports.size());
        // A branch of the same crown hanging over the column is not an obstacle: it is the next log to chop from here.
        BlockPos overhead = wood ? CompanionPillarPlan.reachableLogAbove(this, level, placement) : null;
        if (overhead != null) { branch = overhead; return Outcome.WORKING; }
        if (!CompanionPillarPlan.clearJumpSpace(this, level, placement, block)) return CompanionPillarPlan.footFailed(this, level, block, "над опорой не хватает свободного места");
        // Clearing one leaf at a time is visible; wait until the next tick before jumping.
        if (!CompanionPillarPlan.jumpSpaceClear(this, level, placement)) return Outcome.WORKING;
        if (!CompanionPillarPlan.prepareSoil(this)) return fail("Не могу взять землю в руку, проверь место в моей сумке");
        if (!CompanionMiningNavigation.standable(owner, placement)) return CompanionPillarPlan.footFailed(this, level, block, "под опорой нет безопасного места");
        Vec3 motion = owner.getDeltaMovement();
        owner.setDeltaMovement(motion.x * 0.15D, motion.y, motion.z * 0.15D);
        jumpCell = placement.immutable();
        jumpTicks = 0;
        jumpTop = owner.getBoundingBox().minY;
        owner.getJumpControl().jump();
        return Outcome.WORKING;
    }

    /**
     * A column raised where he stands, this many supports high, with nothing to reach from it: a stand out of the reach of a crowd
     * ({@link CompanionHighGround}). READY once he stands on it; a failure with supports laid takes them down as any other.
     */
    public Outcome tickUp(int height) {
        if (!(owner.level() instanceof ServerLevel level) || recovering) return Outcome.FAILED;
        if (base == null) {
            BlockPos feet = owner.onGround() && CompanionPillarPlan.soilCount(this) >= height ? cells.standFor(level, height) : null;
            if (feet == null) return Outcome.FAILED;
            base = feet;
            stand = true;
            resetWatchdog(base);
        }
        if (jumpCell != null) return tickJump(level);
        if (supports.size() >= height && owner.onGround()) return Outcome.READY;
        // Also with every support laid: knocked into water or onto a ladder he is not on the ground again, and the stand is given up.
        if (++attemptTicks > MAX_ATTEMPT_TICKS + Math.max(0, height - MAX_SUPPORTS) * 20) return fail("Не получилось подняться на опору");
        if (supports.size() >= height) return Outcome.WORKING;
        if (cooldown > 0) cooldown--;
        int surfaceY = base.getY() + supports.size();
        if (!supports.isEmpty() && owner.getY() < surfaceY - 0.2D) return fail("Соскользнул с опоры, сначала уберу её");
        owner.getNavigation().stop();
        // Not the middle of the cell to a hair, as for a climb at a tree: blows move him, and the block holds him from anywhere over it.
        if (CompanionPillarPlan.horizontalDistanceSqr(this, base) > STAND_OFF_CENTRE_SQR) {
            owner.getMoveControl().setWantedPosition(base.getX() + 0.5D, surfaceY, base.getZ() + 0.5D, 0.6D);
            return Outcome.WORKING;
        }
        if (!owner.onGround() || cooldown > 0) return Outcome.WORKING;
        BlockPos placement = base.above(supports.size());
        if (!cells.roomFor(level, placement, height - supports.size())) return fail("Над опорой не хватает свободного места");
        // Grass, a fern or thin snow in the cell comes out first, as for a plug of the stairs: the support takes a cell of air.
        if (!level.getBlockState(placement).isAir()) { level.destroyBlock(placement, true, owner); return Outcome.WORKING; }
        if (!CompanionPillarPlan.prepareSoil(this)) return fail("Не могу взять блок для опоры в руку");
        Vec3 motion = owner.getDeltaMovement();
        owner.setDeltaMovement(motion.x * 0.15D, motion.y, motion.z * 0.15D);
        jumpCell = placement.immutable();
        jumpTicks = 0;
        owner.getJumpControl().jump();
        return Outcome.WORKING;
    }

    /** A column of this height can be raised now: nothing of his stands, the bag has the blocks, and there is a cell for it ({@link #tickUp}). */
    public boolean canStandUp(int height) {
        return owner.level() instanceof ServerLevel level && !isActive() && !recovering && owner.onGround() && CompanionPillarPlan.soilCount(this) >= height && cells.standFor(level, height) != null;
    }

    /** A column of this height would stand in this cell, were he in it: the bag has the blocks and the cell takes them ({@link #tickUp}). */
    public boolean standsAt(BlockPos feet, int height) { return owner.level() instanceof ServerLevel level && CompanionPillarPlan.soilCount(this) >= height && cells.stands(level, feet, height); }

    /** The cell his column stands in, or null with no column. */
    public BlockPos foot() { return base; }
    /** The fight took him off his stand: it stays in the world and in the record until he comes back for it, takes it down by an order, or gives it up. */
    public void leaveStanding() {
        if (!stand || supports.isEmpty() || recovering) return;
        leftStanding = true;
        jumpCell = null;
    }

    /** His stand is left standing and he is off it: no climb is under way, so the pickup of a drop does not wait for it. */
    public boolean leftStanding() { return leftStanding; }
    /** Whether the column stands under his feet now: he is on its top, a jump cell, or the column's own cells. */
    public boolean isUnderHim() {
        if (jumpCell != null || onTop()) return true;
        if (base == null) return false;
        BlockPos at = owner.blockPosition();
        if (at.getX() != base.getX() || at.getZ() != base.getZ()) return false;
        return at.getY() >= base.getY() && at.getY() <= base.getY() + Math.max(1, supports.size());
    }


    /** The supports stay in the world as blocks anybody may take, and the column is forgotten: he could not come back for them. Nothing is refunded. */
    public void abandon() {
        CompanionPillarPlan.clearSupports(this);
        failureReason = "Опоры оставил на месте: вернуться за ними не вышло";
        clearColumn();
    }

    /**
     * The descent of a stand that its goal asked for ({@link #requestCleanupAfterFight}) is not gone on with in the middle of a fight: the
     * supports are the way out of the crowd's reach, and the walk back to them or the blows at their foot are turns the melee goal needs.
     * Nobody about, and it goes on; mobs about that cannot get at him (a fence between) it waits out {@link #WAIT_ABOUT} in all, one that
     * can {@link #WAIT_SOUGHT}, the looks adding up over the whole stand. A block half broken is broken first. An order of the player, a
     * climb at a tree: the descent at once ({@link #requestCleanup}).
     */
    public boolean waitsForFight() {
        if (!heldForFight || breaking.swinging()) return false;
        if (lookedAt < 0 || owner.tickCount - lookedAt >= WAIT_LOOK_EVERY) {
            int near = CompanionHighGround.nearby(owner);
            if (near != 0 && lookedAt >= 0) waited += Math.min(owner.tickCount - lookedAt, 2 * WAIT_LOOK_EVERY);
            lookedAt = owner.tickCount;
            fightNear = near != 0 && waited <= (near == 2 ? WAIT_SOUGHT : WAIT_ABOUT);
        }
        return fightNear;
    }

    /** The descent of his stand, asked for by the goal that raised it: it waits for the fight ({@link #waitsForFight}). */
    public void requestCleanupAfterFight() {
        requestCleanup(false);
        heldForFight = stand && recovering;
    }

    /** A player placed a block on a support cell: even the same block is the player's now, not his to break on cleanup. */
    void playerPlaced(BlockPos pos) {
        for (int i = 0; i < supports.size(); i++) {
            Support s = supports.get(i);
            if (s.pos().equals(pos) && !s.borrowed()) supports.set(i, new Support(s.pos(), s.state(), true));
        }
        for (int i = 0; i < left.size(); i++) {
            Left l = left.get(i);
            List<Support> marked = null;
            for (int j = 0; j < l.supports().size(); j++) {
                Support s = l.supports().get(j);
                if (s.pos().equals(pos) && !s.borrowed()) {
                    if (marked == null) marked = new ArrayList<>(l.supports());
                    marked.set(j, new Support(s.pos(), s.state(), true));
                }
            }
            if (marked != null) left.set(i, new Left(l.base(), marked));
        }
    }

    /** He was thrown off his stand with the crowd still about: it is no column of his until the fight is over ({@link #takeBack}), and keeps him from no other. */
    public void letGo() {
        left.add(new Left(base, List.copyOf(supports)));
        supports.clear();
        clearColumn();
    }
    public boolean hasLetGo() { return !left.isEmpty(); }
    /** The fight is over: the last stand he let go is his again, left standing, to be taken down as any other. */
    public void takeBack() {
        if (isActive() || left.isEmpty()) return;
        Left last = left.removeLast();
        base = last.base();
        supports.addAll(last.supports());
        stand = leftStanding = true;
    }

    /** The descent asked for by {@link #requestCleanupAfterFight} is still to be made. */
    public boolean heldForFight() { return heldForFight; }

    /** He stands on the top support of his column. */
    public boolean onTop() {
        return !supports.isEmpty() && owner.onGround() && Math.abs(owner.getY() - (supports.getLast().pos().getY() + 1.0D)) < 0.2D && CompanionPillarPlan.overlapsColumn(owner.getBoundingBox(), supports.getLast().pos());
    }
    Outcome tickJump(ServerLevel level) {
        owner.getNavigation().stop();
        owner.getMoveControl().setWantedPosition(base.getX() + 0.5D, owner.getY(), base.getZ() + 0.5D, 0.35D);
        jumpTicks++;
        jumpTop = Math.max(jumpTop, owner.getBoundingBox().minY);
        // The game holds a jump back for ten ticks after any other one (a hop onto a step on the way here): asked again
        // every eighth tick, as the self-rescue asks its own step, so a held-back first ask is not a failed climb.
        if (owner.onGround() && jumpTicks % 8 == 1 && owner.getDeltaMovement().y <= 0.01D) owner.getJumpControl().jump();
        // A goal holding the jump flag can keep the ask from the game's own jump: while the feet stay down, the mob's jump is
        // made straight (the same call the game makes for it), so a step is raised even then.
        if (jumpTicks > 2 && owner.onGround() && owner.getDeltaMovement().y <= 0.01D) owner.jumpFromGround();
        AABB cell = new AABB(jumpCell);
        if (owner.getBoundingBox().minY >= jumpCell.getY() + 1.001D
                && !owner.getBoundingBox().intersects(cell)) {
            // A stand in a fight: a mob pressed against him is in the cell. Not the end of the column: his next blow throws it back, and the jump is tried again.
            if (stand && !level.getEntities(owner, cell, CompanionPillar::blocksSupport).isEmpty()) {
                jumpCell = null;
                cooldown = STEP_INTERVAL;
                return ++failedJumps >= STAND_JUMPS ? fail("Место для опоры занято") : Outcome.WORKING;
            }
            if (!CompanionPillarPlan.prepareSoil(this) || !level.getBlockState(jumpCell).isAir()
                    || !level.getFluidState(jumpCell).isEmpty() || !level.getWorldBorder().isWithinBounds(jumpCell)
                    || !level.getEntities(owner, cell, CompanionPillar::blocksSupport).isEmpty()) return fail("Место для опоры занято, попробую другое дерево");
            ItemStack hand = owner.getMainHandItem();
            BlockState state = ((BlockItem) hand.getItem()).getBlock().defaultBlockState();
            if (!state.canSurvive(level, jumpCell) || !level.setBlockAndUpdate(jumpCell, state)) return fail("Не удалось поставить опору");
            CompanionPillarPlan.rememberSupport(this, level, jumpCell);
            supports.add(new Support(jumpCell.immutable(), state, false));
            owner.animateAction(1, jumpCell, hand);
            hand.shrink(1);
            if (hand.isEmpty()) owner.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            owner.setChanged();
            owner.swing(InteractionHand.MAIN_HAND);
            var sound = state.getSoundType(level, jumpCell, owner);
            level.playSound(null, jumpCell, sound.getPlaceSound(), SoundSource.BLOCKS,
                    (sound.getVolume() + 1.0F) * 0.5F, sound.getPitch() * 0.8F);
            level.gameEvent(GameEvent.BLOCK_PLACE, jumpCell, GameEvent.Context.of(owner, state));
            jumpCell = null;
            // A stand goes up at the pace of a player with mobs on the way, and so with the dragon about; a climb at a tree is unhurried and seen.
            cooldown = stand || under ? STAND_INTERVAL : STEP_INTERVAL;
            failedJumps = 0;
            stalledTicks = 0;
            lastProgress = owner.position();
            return Outcome.WORKING;
        }
        if (jumpTicks > 28 && owner.onGround()) {
            BlockPos failedCell = jumpCell;
            jumpCell = null;
            cooldown = STEP_INTERVAL;
            if (way) dev.aicompanion.CompanionDiagnostics.event(owner.diagnosticTrace(), "way_jump_failed", "entity", owner.getUUID(),
                    "failed", failedJumps + 1, "ticks", jumpTicks, "feetY", owner.getY(), "base", base,
                    "top", Math.round(jumpTop * 100) / 100D, "cell", failedCell);
            if (++failedJumps >= 2) return fail("Здесь не получается подпрыгнуть, поищу другое место");
        }
        return Outcome.WORKING;
    }

    /** Cancel wood swings immediately; keep the pillar until normal descent has finished. */
    public void requestCleanup() { requestCleanup(false); }
    /**
     * The same, with {@code keepTool} for a gather whose own tool stays in his hand: the shears of a leaf order are not put
     * away while its column comes down — the tool for a support goes back into that hand after each break, and the hand the
     * gather replaced waits for the end of the gather (the owner, 19.11).
     */
    public void requestCleanup(boolean keepTool) {
        // The fight hold is cleared whatever asked for the descent: a stand raised for a fight comes down when its goal asks
        // (requestCleanupAfterFight sets it again, and a stale hold would keep the column standing for ever).
        heldForFight = false;
        // Asked again while the column is held for a drop: it stays, and nothing of the hand it kept is changed.
        if (held) { owner.getNavigation().stop(); return; }
        breaking.reset();
        this.keepTool = keepTool && isActive();
        if (this.keepTool) {
            keptHand = owner.getMainHandItem().copy();
        } else {
            // A tool taken for the last swing goes back with the hand it replaced: the pillar may stand for a while before it is taken down.
            keptHand = null;
            owner.putToolAway();
        }
        // A column that was the way to a drop still not in his bag stays standing under it: the pickup takes the drop from its
        // top, and the descent goes on once it is in (tickHeld). Asked again each tick by the work's own down(), so the wait is
        // bounded here, and a cleanup asked by a follow or a cancel does not wait for ever either. Not the stand of a fight: it is no way to a drop.
        if (!recovering && !supports.isEmpty() && !stand && holdForDrop()) {
            held = true; heldTicks = 0;
            jumpCell = null; approach = null;
            owner.getNavigation().stop();
            return;
        }
        if (!recovering) { cleanupTicks = 0; triedStands.clear(); }
        recovering = isActive();
        jumpCell = null;
        approach = null;
        owner.getNavigation().stop();
        if (!recovering || supports.isEmpty() && owner.onGround()) clearColumn();
    }
    /** Whether the column standing is the way to a drop of his still on or above his feet, with the way's own switch on. */
    boolean holdForDrop() {
        return !holdGivenUp && owner.buildWay() && owner.loot.dropAtOrAbove() != null;
    }
    /**
     * Called every tick: a column held for the drop it was the way to climbs the steps it still needs from the same foot and
     * comes back once the drop is in his bag. A drop it cannot come at gives the column up: the pickup's own way is the drop's,
     * as before.
     */
    public void tickHeld() {
        if (!held) return;
        net.minecraft.world.entity.item.ItemEntity drop = owner.loot.dropAtOrAbove();
        if (drop == null || ++heldTicks > HOLD_TICKS || !owner.buildWay()) { held = false; requestCleanup(keepTool); return; }
        // The drop is in touch where he stands: the pickup takes it, the column has nothing more to do.
        if (owner.loot.touches(owner.position(), drop)) return;
        if (tickTowardCell(drop.blockPosition(), waySpan()) == Outcome.FAILED) { held = false; holdGivenUp = true; requestCleanup(keepTool); }
    }
    /** Called every tick by the recovery goal, including while falling between two supports. */
    public boolean tickCleanup() {
        if (!(owner.level() instanceof ServerLevel level)) return true;
        if (!recovering && isActive()) requestCleanup();
        if (!recovering) return true;
        cleanupTicks++;
        if (cooldown > 0) cooldown--;
        // Afloat he is never on the ground: off the column into water he would wait out no budget at all (series f16b s7, 09.12).
        boolean settled = owner.onGround() || owner.isInWater();
        // The budget is per support (reset at each one taken): six stones with a wooden pickaxe take longer than one budget.
        if (cleanupTicks > MAX_ATTEMPT_TICKS && settled) {
            // Another player may now be using this soil. Leave it without issuing any refund; keep the help line for the order.
            CompanionPillarPlan.clearSupports(this);
            failureReason = DESCENT_HELP + ": не все опоры удалось убрать";
            owner.work.warnPillar(failureReason);
            owner.workStatus(failureReason);
            clearColumn();
            return true;
        }
        // A player may have broken/replaced an owned block. Never turn that into a free item.
        while (!supports.isEmpty()) {
            Support highest = supports.getLast();
            if (!level.hasChunkAt(highest.pos())) return false;
            if (highest.borrowed() || CompanionPillarPlan.laidByPlayer(this, level, highest.pos())) {
                // The player replaced this support with a block of his own (even the same block): leave it where it stands.
                CompanionPillarPlan.popSupport(this);
                triedStands.clear();
                cleanupTicks = 0;
                cooldown = 5;
                continue;
            }
            if (level.getBlockState(highest.pos()) == highest.state()) break;
            CompanionPillarPlan.popSupport(this);
            triedStands.clear();
        }
        if (supports.isEmpty()) {
            if (!settled) return false;
            clearColumn();
            return true;
        }
        Support highest = supports.getLast();
        BlockPos pos = highest.pos();
        if (!settled) return false;
        if (cooldown > 0) return false;
        boolean standingOnTop = Math.abs(owner.getBoundingBox().minY - (pos.getY() + 1.0D)) < 0.15D
                && CompanionPillarPlan.overlapsColumn(owner.getBoundingBox(), pos);
        double across = CompanionPillarPlan.horizontalDistanceSqr(this, pos);
        aside &= across > .04D && across < 9 && Math.abs(owner.getY() - (pos.getY() + 1)) < .5D;
        if (aside) {
            owner.getMoveControl().setWantedPosition(pos.getX() + 0.5D, pos.getY() + 1, pos.getZ() + 0.5D, 0.6D);
            return false;
        }
        if (standingOnTop) {
            // Do not remove the last landing if somebody has dug out the middle/foundation.
            int landing = CompanionPillarPlan.findLandingY(this, level, pos.below());
            if ((landing == Integer.MIN_VALUE || owner.getY() - landing > 2.1D) && !CompanionPillarPlan.fallIsCaught(this, level, pos)) return false;
        } else {
            var eye = owner.getEyePosition();
            boolean seen = eye.distanceToSqr(pos.getCenter()) <= REACH_SQR && CompanionMiningNavigation.visible(owner, eye, pos);
            if (!seen) {
                // A borrowed block can stand between him and the rest of the column: find a safe stand (the stairs beside it)
                // and walk down to it; with no way there leave the unreachable supports whole and ask for help (review, 408).
                if (!owner.work.route.legOver()) return false;
                triedStands.add(owner.blockPosition());
                Set<BlockPos> stands = CompanionPillarPlan.supportStands(this, pos, triedStands);
                int busy = owner.work.route.busyAnswers();
                Path back = stands.isEmpty() ? null : owner.work.route.toCells(stands);
                if (back == null) {
                    if (!stands.isEmpty() && owner.work.route.busyAnswers() != busy) return false;
                    failureReason = DESCENT_HELP + ": опоры под чужим блоком недоступны";
                    owner.work.warnPillar(failureReason);
                    owner.workStatus(failureReason);
                    CompanionPillarPlan.clearSupports(this);
                    clearColumn();
                    return true;
                }
                CompanionMiningNavigation.walk(owner, back);
                return false;
            }
        }
        owner.getNavigation().stop();
        if (CompanionPillarPlan.anotherEntityDependsOn(this, level, pos)) return false;
        owner.getLookControl().setLookAt(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D);
        owner.takeToolForBlock(highest.state());
        if (!CompanionPillarPlan.canDrop(this, highest.state())) {
            // The pickaxe is gone (broken, or taken): by hand the block would vanish without a drop. It stays where it is.
            owner.putToolAway();
            CompanionPillarPlan.clearSupports(this);
            failureReason = "Опоры оставил на месте: нечем их забрать";
            clearColumn();
            return true;
        }
        if (!breaking.tick(level, pos)) return false;
        if (!CompanionPillarPlan.breakAndStore(this, level, pos, highest.state())) return false;
        breaking.reset();
        CompanionPillarPlan.popSupport(this);
        triedStands.clear();
        cleanupTicks = 0;
        cooldown = 5;
        return false;
    }
    /**
     * The same cells as if the bag held the soil for the longest column: what the crown asks of him with the soil aside. When
     * these are there and {@link #buildCells} has none, the soil is what he lacks for it.
     */
    public Set<BlockPos> buildCellsWithAnySoil(BlockPos block) { return buildCellsWithAnySoil(block, LEAF_SUPPORTS); }
    /** The same for a way of {@code limit} steps: the cells a column could stand at whether or not its soil is in the bag yet. */
    public Set<BlockPos> buildCellsWithAnySoil(BlockPos block, int limit) {
        return CompanionPillarPlan.buildCells(this, block, limit, Math.max(limit, soilCarried()));
    }
    /** The soil he carries for a column now: what the bag and the hands hold. */
    public int soilCarried() { return CompanionPillarPlan.soilCount(this); }
    /** Whether the column is being raised toward this block: the climb for it is what stands, not soil to be taken back. */
    public boolean climbingTo(BlockPos block) { return !recovering && target != null && target.equals(block); }
    /** Whether a swing from where he stands now reaches this block: the same reach the climb works to (a log from the eyes, any other block from the feet). */
    public boolean inReach(BlockPos block) {
        return jumpCell == null && owner.onGround()
                && (wood ? owner.getEyePosition() : owner.position()).distanceToSqr(block.getCenter()) <= REACH_SQR;
    }
    /** The feet of a column asked of the route in one tick: each answer is a search, and a search is not free. */
    static final int FEET_TRIES = 6;
    /** A log found over the column during the last tick; the harvester switches to it and keeps the pillar. */
    public BlockPos takeBranch() { BlockPos found = branch; branch = null; return found; }
    void resetWatchdog(BlockPos log) {
        target = log.immutable();
        attemptTicks = stalledTicks = 0;
        lastProgress = owner.position();
        failureReason = "";
    }
    Outcome fail(String reason) {
        failureReason = reason;
        // A stand that does not go up in a fight stays as far as it went: whether to take it down is the decision of its goal, with the mobs in view.
        if (!stand || supports.isEmpty()) requestCleanup(keepTool);
        return Outcome.FAILED;
    }
    /** The ticks one climb may take: a leaf crown's six steps in 200, a way's steps at {@link #WAY_STEP_TICKS} each, and a tall foundation's sixteen supports at the old extra twenty ticks a support. */
    public int attemptBudget() {
        return way ? Math.max(MAX_ATTEMPT_TICKS, limit * WAY_STEP_TICKS)
                : MAX_ATTEMPT_TICKS + Math.max(0, limit - MAX_SUPPORTS) * 20;
    }
    void clearColumn() {
        breaking.reset();
        base = target = jumpCell = branch = null;
        approach = null;
        feetTarget = null; feet.clear(); feetAsked = 0; footUnknown = false; cellWayNoSoil = false;
        lastProgress = null;
        triedStands.clear();
        attemptTicks = stalledTicks = jumpTicks = failedJumps = cooldown = cleanupTicks = unplannedTicks = 0;
        recovering = stand = leftStanding = false;
        held = false; heldTicks = 0; holdGivenUp = false;
        limit = LEAF_SUPPORTS;
        way = false;
        cellWay = false;
        heldForFight = fightNear = false;
        pauseTicks = 0;
        pauseSpent = waitingForFight = false;
        waited = 0;
        lookedAt = -1;
        keptHand = null;
        keepTool = false;
    }
    public void save(CompoundTag tag) {
        // ponytail: one column is saved, the one he has or the last he let go; a second let go in the same fight stays in the world if the game is closed then.
        Left last = base == null && !left.isEmpty() ? left.getLast() : new Left(base, supports);
        if (last.base() != null) {
            tag.putLong("PillarBase", last.base().asLong());
            tag.putString("PillarDimension", owner.level().dimension().location().toString());
        }
        ListTag saved = new ListTag();
        for (Support support : last.supports()) {
            CompoundTag entry = new CompoundTag();
            entry.putLong("Pos", support.pos().asLong());
            entry.putString("Block", BuiltInRegistries.BLOCK.getKey(support.state().getBlock()).toString());
            if (support.borrowed()) entry.putBoolean("Borrowed", true);
            saved.add(entry);
        }
        tag.put("PillarSupports", saved);
    }
    public void load(CompoundTag tag) {
        clearColumn();
        supports.clear(); CompanionPillarPlan.reconcilePinned(this);
        left.clear();
        if (!tag.contains("PillarBase", Tag.TAG_LONG)) return;
        if (!owner.level().dimension().location().toString().equals(tag.getString("PillarDimension"))) return;
        base = BlockPos.of(tag.getLong("PillarBase"));
        ListTag saved = tag.getList("PillarSupports", Tag.TAG_COMPOUND);
        for (int index = 0; index < saved.size() && base.getY() + supports.size() < owner.level().getMaxBuildHeight(); index++) {
            CompoundTag entry = saved.getCompound(index);
            BlockPos pos = BlockPos.of(entry.getLong("Pos"));
            ResourceLocation id = ResourceLocation.tryParse(entry.getString("Block"));
            if (id == null || !BuiltInRegistries.BLOCK.containsKey(id)) continue;
            Block block = BuiltInRegistries.BLOCK.get(id);
            if (!(CompanionPillarPlan.isSoilBlock(block) || block == Blocks.END_STONE) || pos.getX() != base.getX() || pos.getZ() != base.getZ()
                    || pos.getY() != base.getY() + supports.size()) continue;
            CompanionPillarPlan.addLoadedSupport(this, new Support(pos.immutable(), block.defaultBlockState(), entry.getBoolean("Borrowed") || owner.level() instanceof ServerLevel level && CompanionPillarPlan.laidByPlayer(this, level, pos)));
        }
        requestCleanup();
    }
    // ---- the planning, asked by the callers that know the column only by its climb (CompanionPillarPlan) ----
    static boolean isSoilBlock(Block block) { return CompanionPillarPlan.isSoilBlock(block); }
    static boolean blocksSupport(Entity entity) { return CompanionPillarPlan.blocksSupport(entity); }
    static boolean safeFoundation(ServerLevel level, BlockPos pos) { return CompanionPillarPlan.safeFoundation(level, pos); }
    public Set<BlockPos> buildCells(BlockPos block, int limit, int supply) { return CompanionPillarPlan.buildCells(this, block, limit, supply); }
    public java.util.Map<BlockPos, Integer> feetFor(BlockPos block, int limit) { return CompanionPillarPlan.feetFor(this, block, limit); }
    public int columnSteps(BlockPos block) { return CompanionPillarPlan.columnSteps(this, block); }
}
