package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Path;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/** Digs soil or a loose block (sand, gravel) for the ordered amount; the ground comes from the gathering state. */
final class CompanionDigGoal extends Goal {
    final CompanionEntity c;
    private BlockPos dirtOrigin;
    private BlockPos target;
    private Path approachPath;
    private final Set<BlockPos> unreachable = new HashSet<>();
    private int retryDelay;
    private int noDirtTicks;
    private int elapsedTicks;
    private int gathered;
    private int pathFailTicks;
    private int inventoryTarget;
    private int taskVersion;
    private boolean resume;
    private final CompanionToolSense shovelSense;
    private final CompanionFlint flint;
    private int targetSince, targetProgress;
    private int farUntil;
    private boolean farApproach;
    private net.minecraft.world.phys.Vec3 farMoved;
    /** Dirt is dug from within reach and sight, off its own cell, where its drop can be picked up. */
    private static final CompanionRoute.Need DIRT = new CompanionRoute.Need(3.5, false, true, true);
    private double targetBest;

    CompanionDigGoal(CompanionEntity c) {
        this.c = c;
        shovelSense = new CompanionToolSense(c, "shovel", ItemTags.SHOVELS, Blocks.DIRT.defaultBlockState());
        flint = new CompanionFlint(c);
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }
    /** Loose blocks above a cell fall into it once it is dug: the top block of a column is the easier to take. */
    private static final double BURIED_PENALTY = 2.0;

    private CompanionGround ground() { return c.gathering.ground; }
    private boolean flintMode() { return ground() == CompanionGround.FLINT; }

    @Override public boolean requiresUpdateEveryTick() { return true; }
    @Override public boolean canUse() { return c.gatheringDirt && c.inventoryViewers == 0; }
    @Override public boolean canContinueToUse() { return c.gatheringDirt && c.inventoryViewers == 0; }

    @Override public void start() {
        c.dirtBreaking.reset();
        target = null;
        approachPath = null;
        if (resume && taskVersion == c.dirtTaskVersion) { resume = false; return; }
        resume = false; taskVersion = c.dirtTaskVersion;
        dirtOrigin = c.autonomy().supplySearchOrigin();
        retryDelay = noDirtTicks = elapsedTicks = pathFailTicks = 0;
        gathered = Math.max(0, c.requestedLogs - c.logsRemaining);
        inventoryTarget = ground().count(c) + c.logsRemaining;
        shovelSense.reset();
        unreachable.clear();
        flint.begin();
    }

    @Override public void tick() {
        if (!c.gatheringDirt) return;
        if (c.actionAnimation() != 0) return;
        if (++elapsedTicks > (flintMode() ? CompanionFlint.timeoutTicks(c.requestedLogs) : 20 * 180)) {
            finish(flintMode() ? flint.report(c.requestedLogs, "время вышло. Попроси ещё раз.") : "Остановил добычу " + ground().genitive() + " по тайм-ауту."); return;
        }
        if (CompanionAway.ownerGone(c)) { finish("Я потерял связь с тобой и остановил добычу " + ground().genitive() + "."); return; }
        c.logsRemaining = Math.max(0, inventoryTarget - ground().count(c));
        c.getEntityData().set(CompanionEntity.DATA_LOGS_REMAINING, c.logsRemaining);
        if (c.logsRemaining <= 0 && !c.loot.hasPending()) {
            if (flintMode() && c.gathering.gravel().home()) { elapsedTicks--; return; }
            finish("Добыча " + ground().genitive() + " завершена: " + (flintMode() ? "выпало " + flint.found() + " кремня" : "добыл " + gathered + " блоков") + ". В сумке: " + c.getStoredItemsSummary() + "."); return;
        }
        if (c.logsRemaining > 0 && c.loot.incoming(ground()) >= c.logsRemaining) { c.dirtBreaking.reset(); c.work.route.stop(); return; }
        // Checked before a strike: a drop with no room would be thrown away, and a block left undug is one more wasted walk.
        if (c.gathering.bagFull(ground())) {
            c.dirtBreaking.reset(); c.work.route.stop();
            if (!c.loot.hasPending()) finish(ground().bagFullReport(flintMode() ? flint.found() : gathered, c.requestedLogs));
            return;
        }
        // Soil for a support under a crown: by hand, a shovel would eat the wood just cut (marathon 23.10: «добудь дерева» ended
        // with fewer logs than asked, one gone into a shovel for six blocks of dirt).
        if (!c.supportSoilTask && shovelSense.tick()) { c.dirtBreaking.reset(); approachPath = null; return; }
        if (flintMode()) {
            if (!flint.arm()) { finish(flint.report(c.requestedLogs, "в сумке нет места убрать лопату с «Шёлковым касанием», она не даёт кремня. Освободи ячейку.")); return; }
        } else CompanionTools.equip(c, ItemTags.SHOVELS, Blocks.DIRT.defaultBlockState());
        if (retryDelay > 0) { retryDelay--; return; }

        if (target != null && !ground().safeCell((ServerLevel)c.level(), target, c)) {
            // Unsafe right now (water beside it, a body on it) is no verdict for the rest of the order: the scan checks every
            // cell again, and the world changes under it as the blocks around go.
            c.dirtBreaking.reset(); target = null;
        }
        // The walk to look farther for gravel, or back from it: no part of the time for the flint.
        if (flintMode() && target == null && (c.gathering.gravel().asking() ? c.gathering.gravel().farther((ServerLevel)c.level()) : c.gathering.gravel().walking((ServerLevel)c.level(), this::gravelNear))) {
            elapsedTicks--; noDirtTicks = 0; dirtOrigin = c.blockPosition();
            return;
        }
        if (target == null || !c.level().hasChunkAt(target) || !ground().matches(c.level().getBlockState(target))) {
            c.dirtBreaking.reset();
            target = flintMode() ? flintTarget() : findNearestDirt();
            approachPath = null;
            pathFailTicks = 0;
            targetSince = targetProgress = c.tickCount; targetBest = Double.MAX_VALUE; farUntil = 0;
        }
        if (target == null) {
            if (flintMode() && flintHolds()) return;
            if (ground().isLoose()) stepOffLoose();
            if (++noDirtTicks >= 80 && flintMode() && c.gathering.gravel().farther((ServerLevel)c.level())) return;
            if (noDirtTicks >= 80) finish(flintMode() ? flint.report(c.requestedLogs, "гравия или места для него поблизости больше нет." + c.gathering.gravel().farNote((ServerLevel)c.level()) + " Отведи меня к открытому участку гравия и попроси снова.")
                    : ground().isLoose()
                    ? "Нашёл только " + gathered + " из " + c.requestedLogs + " блоков " + ground().genitive()
                            + " поблизости." + (c.work.dive.refusal().isEmpty() ? " Отведи меня от воды к открытому участку " + ground().genitive() + " и попроси снова." : c.work.dive.refusal())
                    : "Нашёл только " + gathered + " из " + c.requestedLogs
                            + " блоков земли поблизости. Поставь меня у открытого участка земли и попроси снова.");
            return;
        }
        noDirtTicks = 0;
        c.movementIntent(target);
        c.getLookControl().setLookAt(target.getX() + 0.5D, target.getY() + 0.5D, target.getZ() + 0.5D);
        double distance = c.distanceToSqr(target.getX() + 0.5D, target.getY() + 0.5D, target.getZ() + 0.5D);
        if (!CompanionMiningNavigation.keepsReturnWhileSwinging(c, target)) {
            unreachable.add(target.immutable()); c.dirtBreaking.reset(); target = null; approachPath = null; c.work.route.stop(); return;
        }
        if (distance + .05 < targetBest) { targetBest = distance; targetProgress = c.tickCount; }
        // A block on the bed: the way down and the breaths have their own patience (CompanionDiveDig).
        boolean dive = c.work.dive.under((ServerLevel)c.level(), target);
        if (!dive && (c.tickCount - targetSince > 20 * 30 || c.tickCount - targetProgress > 160)) {
            unreachable.add(target.immutable()); c.dirtBreaking.reset(); target = null; approachPath = null; c.work.route.stop(); return;
        }
        int wet = dive ? c.work.dive.reach((ServerLevel)c.level(), target) : 0;
        if (wet < 0) { unreachable.add(target.immutable()); c.dirtBreaking.reset(); target = null; approachPath = null; return; }
        if (wet > 0 || !dive && distance <= CompanionEntity.LOG_INTERACTION_RANGE_SQR && CompanionMiningNavigation.visible(c, c.getEyePosition(), target)
                && CompanionMiningNavigation.dropCollectable((ServerLevel)c.level(), target, c.blockPosition())) {
            c.work.route.stop();
            if (flintMode()) flint.arm(); else c.selectToolForBlock(c.level().getBlockState(target));
            if (!c.dirtBreaking.tick((ServerLevel)c.level(), target)) return;
            if (c.gathering.mineDirt(target)) {
                gathered++;
                if (flintMode()) flint.countBreak();
                c.logsRemaining = Math.max(0, inventoryTarget - ground().count(c));
                c.getEntityData().set(CompanionEntity.DATA_LOGS_REMAINING, c.logsRemaining);
                c.getEntityData().set(CompanionEntity.DATA_LAST_TASK_RESULT, flintMode() ? "Выпало " + flint.found() + " из " + c.requestedLogs + " кремня, разбито блоков гравия: " + gathered + "."
                        : "Добыл " + gathered + " из " + c.requestedLogs + " блоков " + ground().genitive() + ".");
            } else {
                unreachable.add(target.immutable());
                c.getEntityData().set(CompanionEntity.DATA_LAST_TASK_RESULT, "Не удалось сломать этот блок " + ground().genitive() + ", ищу другой.");
            }
            c.dirtBreaking.reset();
            target = null;
            approachPath = null;
            retryDelay = 8;
            pathFailTicks = 0;
            return;
        }

        c.dirtBreaking.reset();
        if (dive) return;

        // Stuck on his own way to this block, not on a walk before it (following, a hand-over).
        if (approachPath != null && c.work.route.stuck()) {
            unreachable.add(target.immutable());
            target = null;
            approachPath = null;
            c.work.route.stop();
            retryDelay = 10;
            pathFailTicks = 0;
            return;
        }
        if (approachPath == null || c.work.route.done()) approachPath = findDirtApproachPath(target);
        // The search goes on at the next tick: not a failed try.
        if (approachPath == null && searching) return;
        // A far route first leads away from the block: walking on is progress.
        if (approachPath != null && farApproach && c.tickCount < farUntil && (farMoved == null || c.position().distanceToSqr(farMoved) > .7 * .7)) {
            farMoved = c.position(); targetProgress = c.tickCount;
        }
        if (approachPath == null) {
            if (++pathFailTicks >= 20) {
                unreachable.add(target.immutable());
                target = null;
                approachPath = null;
                c.work.route.stop();
                retryDelay = 10;
                pathFailTicks = 0;
            } else approachPath = null;
        } else { c.work.route.walk(approachPath); pathFailTicks = 0; }
    }

    /**
     * The last block of a column can be the one under his feet: he stepped up onto it for a drop. The search skips the block he
     * stands on, so he steps off it to the side, as a player would, and digs it from there.
     */
    private void stepOffLoose() {
        BlockPos under = c.blockPosition().below();
        if (!ground().matches(c.level().getBlockState(under)) || !c.getNavigation().isDone()) return;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos spot = under.relative(side);
            if (CompanionMiningNavigation.standable(c, spot)) { c.getNavigation().moveTo(spot.getX() + .5D, spot.getY(), spot.getZ() + .5D, 1.0D); return; }
        }
    }

    /** Soil for a support is dug only from thick ground: a solid column of this many blocks under the block (not an island). */
    static final int THICK_GROUND = 8;

    static boolean thickBelow(net.minecraft.world.level.Level level, BlockPos pos) {
        for (int i = 1; i <= THICK_GROUND; i++) {
            BlockPos below = pos.below(i);
            // Solid down to the bottom of the world is ground, however thin (a superflat world: grass, two dirt, bedrock).
            if (level.isOutsideBuildHeight(below)) return true;
            if (!level.hasChunkAt(below)) return false;
            var state = level.getBlockState(below);
            if (state.getCollisionShape(level, below).isEmpty() || !state.getFluidState().isEmpty()) return false;
        }
        return true;
    }

    /** Whether any soil block within his dig range has thick ground under it, i.e. whether gathering soil for a support can work. */
    static boolean thickSoilNear(CompanionEntity c) {
        BlockPos origin = c.blockPosition();
        MutableBlockPos cursor = new MutableBlockPos();
        Predicate<BlockPos> his = playersOwn(c);
        for (int x = origin.getX() - 12; x <= origin.getX() + 12; x++) for (int z = origin.getZ() - 12; z <= origin.getZ() + 12; z++)
            for (int y = origin.getY() - 1; y <= origin.getY() + 5; y++) {
                cursor.set(x, y, z);
                if (c.level().hasChunkAt(cursor) && CompanionGround.SOIL.matches(c.level().getBlockState(cursor)) && thickBelow(c.level(), cursor) && !his.test(cursor)) return true;
            }
        return false;
    }

    /** What the player set down himself: a dirt hut, a bridge, a wall of sand. */
    private static Predicate<BlockPos> playersOwn(CompanionEntity c) {
        return CompanionPlayerBuilds.get(c.getServer()).placedNatural(c.getOwnerId(), (ServerLevel)c.level());
    }

    /**
     * Natural ground first, however near a block the player laid is. His own go only when no other is left and the digging itself is the
     * order (he puts sand down and asks for sand): never for a support under a crown, nor for a building.
     */
    private BlockPos findNearestDirt() {
        BlockPos origin = c.blockPosition();
        BlockPos best = null, bestOfHis = null;
        double bestScore = Double.MAX_VALUE, bestScoreOfHis = Double.MAX_VALUE;
        Predicate<BlockPos> playersOwn = playersOwn(c);
        boolean ordered = !c.supportSoilTask && c.work.job == CompanionWork.Job.DIRT;
        MutableBlockPos cursor = new MutableBlockPos();
        for (int x = origin.getX() - 12; x <= origin.getX() + 12; x++) {
            for (int z = origin.getZ() - 12; z <= origin.getZ() + 12; z++) {
                for (int y = Math.max(origin.getY() - 1, dirtOrigin.getY() - 1); y <= origin.getY() + 5; y++) {
                    cursor.set(x, y, z);
                    if (!c.level().hasChunkAt(cursor) || !ground().matches(c.level().getBlockState(cursor)) || !c.leashAllows(cursor)
                            || unreachable.contains(cursor) || (x == origin.getX() && z == origin.getZ() && y <= origin.getY())) continue;
                    if (c.supportSoilTask && !thickBelow(c.level(), cursor)) continue;
                    double score = c.distanceToSqr(x + 0.5D, y + 0.5D, z + 0.5D)
                            + (ground().isLoose() && CompanionGround.isLooseBlock(c.level().getBlockState(cursor.above())) ? BURIED_PENALTY : 0);
                    boolean his = playersOwn.test(cursor);
                    if (his ? !ordered || best != null || score >= bestScoreOfHis : score >= bestScore) continue;
                    boolean exposed = false;
                    for (Direction direction : Direction.values()) {
                        BlockPos adjacent = cursor.relative(direction);
                        if (c.level().hasChunkAt(adjacent)
                                && c.level().getBlockState(adjacent).getCollisionShape(c.level(), adjacent).isEmpty()) {
                            exposed = true;
                            break;
                        }
                    }
                    if (!exposed) continue;
                    if (!ground().safeCell((ServerLevel)c.level(), cursor, c)) continue;
                    if (his) { bestScoreOfHis = score; bestOfHis = cursor.immutable(); }
                    else { bestScore = score; best = cursor.immutable(); }
                }
            }
        }
        if (best == null && bestOfHis == null && ground().isLoose()) return underWater(playersOwn);
        return best != null ? best : bestOfHis;
    }

    /** How far off gravel is made out on the walk, and how many of the nearest blocks of it are looked at for a clear line. */
    private static final int GRAVEL_SIGHT = 36, GRAVEL_LOOKS = 8;

    /**
     * On the walk for gravel, once a second: true with some near enough to dig. What he sees farther off (the top of the ground or the bed of
     * shallow water, with a clear line to it) the walk turns to. Every second column: a patch is wider than that.
     */
    private boolean gravelNear() {
        if (c.level().getGameTime() % 20 != 0) return false;
        ServerLevel level = (ServerLevel)c.level();
        dirtOrigin = c.blockPosition();
        if (findNearestDirt() != null) return true;
        BlockPos origin = c.blockPosition();
        List<BlockPos> found = new ArrayList<>();
        for (int x = -GRAVEL_SIGHT; x <= GRAVEL_SIGHT; x += 2) for (int z = -GRAVEL_SIGHT; z <= GRAVEL_SIGHT; z += 2) {
            if (!level.hasChunk(origin.getX() + x >> 4, origin.getZ() + z >> 4)) continue;
            BlockPos top = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR, origin.offset(x, 0, z)).below();
            if (ground().matches(level.getBlockState(top)) && !unreachable.contains(top) && !c.gathering.gravel().dismissed(top)
                    && (level.getFluidState(top.above()).isEmpty() || c.work.dive.under(level, top)) && ground().safeCell(level, top, c)) found.add(top);
        }
        found.sort(Comparator.comparingDouble(pos -> pos.distSqr(origin)));
        Predicate<BlockPos> his = playersOwn(c);
        for (BlockPos pos : found.subList(0, Math.min(GRAVEL_LOOKS, found.size()))) {
            var hit = level.clip(new net.minecraft.world.level.ClipContext(c.getEyePosition(), pos.getCenter().add(0, .45, 0),
                    net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, c));
            if (hit.getBlockPos().distSqr(pos) > 4 || his.test(pos)) continue;
            c.gathering.gravel().turn(pos);
            // Come to and of no use after all, the patch turns no walk again.
            c.gathering.gravel().dismiss(found.stream().filter(near -> near.distSqr(pos) < 12 * 12).toList());
            break;
        }
        return false;
    }

    /** Whether a dig for a building would find a block of this ground from where he stands: asked before a shovel is made for it. */
    static boolean anyNear(CompanionEntity c, CompanionGround ground) {
        BlockPos origin = c.blockPosition();
        Predicate<BlockPos> his = playersOwn(c);
        MutableBlockPos cursor = new MutableBlockPos();
        for (int x = origin.getX() - 12; x <= origin.getX() + 12; x++) for (int z = origin.getZ() - 12; z <= origin.getZ() + 12; z++)
            for (int y = origin.getY() - CompanionPicking.DEEP - 2; y <= origin.getY() + 5; y++) {
                cursor.set(x, y, z);
                if (!c.level().hasChunkAt(cursor) || !ground.matches(c.level().getBlockState(cursor)) || !c.leashAllows(cursor)
                        || x == origin.getX() && z == origin.getZ() && y <= origin.getY() || !ground.safeCell((ServerLevel)c.level(), cursor, c) || his.test(cursor)) continue;
                // Deeper than the dry look goes: only what he would dive for.
                if (y < origin.getY() - 1 && (Math.abs(x - origin.getX()) > CompanionDiveDig.NEAR || Math.abs(z - origin.getZ()) > CompanionDiveDig.NEAR || !c.work.dive.under((ServerLevel)c.level(), cursor))) continue;
                for (Direction direction : Direction.values()) {
                    BlockPos adjacent = cursor.relative(direction);
                    if (c.level().hasChunkAt(adjacent) && c.level().getBlockState(adjacent).getCollisionShape(c.level(), adjacent).isEmpty()) return true;
                }
            }
        return false;
    }

    /** Where the last look under water found nothing to dive for, and until when it is not made again from there. */
    private BlockPos barrenAt;
    private int barrenUntil;

    /** No dry one about: a loose block on the bed of the water, dived for (CompanionDiveDig), deeper than the dry look goes. */
    private BlockPos underWater(Predicate<BlockPos> playersOwn) {
        ServerLevel level = (ServerLevel)c.level();
        BlockPos origin = c.blockPosition();
        // Thousands of cells and a try at the nearest of them: not every tick of the wait for a dry one.
        if (origin.equals(barrenAt) && c.tickCount < barrenUntil) return null;
        List<BlockPos> found = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-CompanionDiveDig.NEAR, -CompanionPicking.DEEP - 2, -CompanionDiveDig.NEAR), origin.offset(CompanionDiveDig.NEAR, 1, CompanionDiveDig.NEAR)))
            if (level.hasChunkAt(pos) && ground().matches(level.getBlockState(pos)) && c.leashAllows(pos) && !unreachable.contains(pos)
                    && c.work.dive.under(level, pos) && ground().safeCell(level, pos, c) && !playersOwn.test(pos)) found.add(pos.immutable());
        found.sort(Comparator.comparingDouble(pos -> pos.distSqr(origin)));
        BlockPos chosen = c.work.dive.choose(level, found);
        if (chosen == null) { barrenAt = origin; barrenUntil = c.tickCount + 30; }
        return chosen;
    }

    /** Flint mode: gravel he put down comes first, then one from the bag goes down; natural gravel is dug only while he carries none. */
    private BlockPos flintTarget() {
        ServerLevel level = (ServerLevel)c.level();
        BlockPos placed = flint.placedTarget(level, unreachable);
        if (placed != null) return placed;
        if (flint.exhausted(c.requestedLogs) || c.loot.incoming(CompanionGround.GRAVEL) > 0) return null;
        BlockPos spot = flint.carriesGravel() ? flint.place(level) : null;
        if (spot == null) return findNearestDirt();
        unreachable.remove(spot);
        return spot;
    }

    /** Between two cells of the flint loop: the budget is spent, or the last gravel is still on its way to the bag. */
    private boolean flintHolds() {
        if (flint.exhausted(c.requestedLogs)) {
            if (!c.loot.hasPending()) finish(flint.exhaustedReport(c.requestedLogs));
            return true;
        }
        return c.loot.incoming(CompanionGround.GRAVEL) > 0;
    }

    private boolean searching;
    private Path findDirtApproachPath(BlockPos block) {
        // The previous adjacent-cell search could end behind a ledge with no view of the block, endlessly alternating
        // a single swing and the same walk. Use the common visible approach with a collectable physical drop.
        var reach = c.work.route.to(block, DIRT);
        searching = reach.busy();
        farApproach = reach.kind() == CompanionRoute.Kind.FAR;
        if (farApproach && farUntil == 0) farUntil = c.tickCount + (int)CompanionRoute.farLimit(reach.length());
        return reach.path();
    }

    private void finish(String message) {
        c.lastTaskSucceeded = ground().count(c) >= inventoryTarget;
        if (c.supportSoilTask) {
            c.supportSoilTask = false; c.gatheringDirt = false; c.gatheringLogs = true;
            c.requestedLogs = c.savedWoodRequested; c.logsRemaining = c.savedWoodRemaining;
            c.workStatus(c.lastTaskSucceeded ? "Земля для опоры есть, возвращаюсь к дереву." : "Доступной земли не нашёл, попробую другое дерево.");
            c.work.route.stop(); return;
        }
        c.gatheringDirt = false;
        c.gatheringLogs = false;
        c.logsRemaining = 0;
        c.getEntityData().set(CompanionEntity.DATA_GATHERING_LOGS, false);
        c.getEntityData().set(CompanionEntity.DATA_LOGS_REMAINING, 0);
        c.getEntityData().set(CompanionEntity.DATA_LAST_TASK_RESULT, message);
        target = null;
        if (c.work.isActive()) c.syncWorkState(); else { c.noteDeed(message, c.lastTaskSucceeded); c.finishFollowing(); }
    }

    @Override public void stop() { resume = c.gatheringDirt; c.dirtBreaking.reset(); c.work.route.stop(); target = null; }
}
