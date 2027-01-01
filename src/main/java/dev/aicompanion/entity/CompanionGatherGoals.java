package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Path;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class CompanionGatherGoals {
    private CompanionGatherGoals() {}

    static final class GatherLogsGoal extends Goal {
        final CompanionEntity c;
        private BlockPos target;
        private Path approachPath;
        private int retryDelay;
        private int noLogsTicks;
        private int elapsedTicks;
        private int gathered;
        private int inventoryTarget;
        private final CompanionToolSense axeSense;
        private int soilAttempts;
        private int pathFailTicks;
        private int lastProgressTick;
        private int targetStartedTick;
        private double bestTargetDistance;
        private int farUntil;
        /** The approach path is one longer than a search: walked in legs, its start leads away from the trunk. */
        private boolean farApproach;
        private net.minecraft.world.phys.Vec3 farMoved;
        private boolean resumeAfterCleanup;
        private int taskVersion;
        private String accessIssue = "";
        private static final int CROWN_ATTEMPTS = 2;
        /** Farther than this a tree with no route yet is walked to, nearer it is climbed or skipped as before. */
        private static final int FAR_TREE = 12;
        /** Where a trunk is chopped from: within reach, leaves cleared or in the way. */
        private static final CompanionRoute.Need TRUNK = new CompanionRoute.Need(Math.sqrt(CompanionEntity.LOG_INTERACTION_RANGE_SQR), true, false, false);
        /** Most logs a bench and an axe cost. */
        private static final int AXE_WOOD = 3;
        private int crownFailures;
        private final Set<BlockPos> unreachableLogs = new HashSet<>();
        /** Logs of a player's building (no living crown, touching planks, doors, glass…): never chopped. */
        private final Set<BlockPos> builtLogs = new HashSet<>();
        private final Set<BlockPos> currentTreeLogs = new HashSet<>();
        /**
         * The tree he had to back off from on his way to it or at it (CompanionDanger), and the trees as near to those foes: among the unreachable ones
         * for half a minute or until those foes are no match for him, then tried again. Without it he walked up to the same tree and backed off until the order's time was out.
         */
        private final Set<BlockPos> heldByFoes = new HashSet<>();
        private static final int HELD_TICKS = 20 * 30;
        private int heldUntil, lookedForBackOff, stoppedAt;
        /** No log was felled since he last had to leave a tree or a log to foes, and they were not overcome: when the time runs out, they are the reason. */
        private boolean drivenOff;
        /** A log of the current tree was refused for want of any route: the rest of the tree is asked about as a whole before it is tried log by log. */
        private boolean treeRefusedNoRoute;
        /** The whole-tree question is still being searched: not yet «no trees». */
        private boolean treeSearching;
        /** A log was passed over since the last one chosen: the bag has no room for its kind ({@link #fits}). */
        private boolean noRoom;
        /** Logs of a tree asked about at once: the trunk's foot and what rises from it, not a crown of five hundred. */
        private static final int TREE_SAMPLE = 32;
        /** What a log of a tree walked and judged costs of {@link CompanionLogCandidates#BUDGET}. */
        private static final int TREE_LOG_WORK = 120;
        /** Trunks no walk reached from where he stood: not compared on foot again during this request. */
        private final Set<BlockPos> walkTried = new HashSet<>();
        private CompanionLogCandidates searchCandidates;
        private BlockPos searchOrigin;
        /** The trees round the player were looked at too (once per request). */
        private boolean searchedByPlayer;
        /** The species the order named (the work's item), or null: any log. Read when the goal starts, so a parked order that goes on keeps it. */
        private CompanionWoodKind kind;
        private net.minecraft.tags.TagKey<net.minecraft.world.level.block.Block> logBlocks() { return kind == null ? BlockTags.LOGS : kind.blocks; }
        private net.minecraft.tags.TagKey<net.minecraft.world.item.Item> logItems() { return kind == null ? ItemTags.LOGS : kind.items; }
        private int logs() { return CompanionTools.count(c, logItems()); }

        GatherLogsGoal(CompanionEntity c) {
            this.c = c;
            axeSense = new CompanionToolSense(c, "axe", ItemTags.AXES, Blocks.OAK_LOG.defaultBlockState());
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
        }

        @Override public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public boolean canUse() {
            return c.gatheringLogs && c.inventoryViewers == 0 && !c.temporaryPillar.isRecovering();
        }

        @Override
        public boolean canContinueToUse() {
            return c.gatheringLogs && taskVersion == c.woodTaskVersion && c.inventoryViewers == 0 && !c.temporaryPillar.isRecovering();
        }

        @Override
        public void start() {
            c.woodBreaking.reset();
            target = null;
            approachPath = null;
            retryDelay = 0;
            if (resumeAfterCleanup && taskVersion == c.woodTaskVersion) {
                resumeAfterCleanup = false;
                return;
            }
            taskVersion = c.woodTaskVersion;
            resumeAfterCleanup = false;
            accessIssue = ""; noRoom = false;
            noLogsTicks = 0;
            elapsedTicks = 0;
            gathered = Math.max(0, c.requestedLogs - c.logsRemaining);
            // What is still missing: after a reload the logs already chopped are not asked for again (review 22.10, М1).
            kind = c.work.isActive() ? c.work.woodKind() : null;
            inventoryTarget = logs() + c.logsRemaining;
            axeSense.reset(); soilAttempts = 0;
            pathFailTicks = 0;
            unreachableLogs.clear(); builtLogs.clear(); walkTried.clear();
            currentTreeLogs.clear();
            treeRefusedNoRoute = treeSearching = false;
            c.gathering.noTreeFound = c.gathering.treesHeld = c.gathering.builtLeft = false;
            heldByFoes.clear(); drivenOff = false; lookedForBackOff = c.tickCount;
            c.replant.reset();
            searchOrigin = c.autonomy.supplySearchOrigin();
            searchCandidates = null; searchedByPlayer = false;
        }

        @Override
        public void tick() {
            if (!c.gatheringLogs) return;
            elapsedTicks++;
            if (searchCandidates != null) { searchCandidates.newTick(); searchCandidates.advance(); }
            if (c.actionAnimation() != 0 && !c.temporaryPillar.isActive() && !c.temporaryPillar.isRecovering()) return;
            if (handleStallAndOwner()) return;
            if (maintainLogsAndTools()) return;
            chooseTargetIfNeeded();
            if (target == null) { handleNoTarget(); return; }
            noLogsTicks = 0;
            c.getLookControl().setLookAt(target.getX() + 0.5D, target.getY() + 0.5D, target.getZ() + 0.5D);
            c.movementIntent(target);
            if (climbTarget()) return;
            var eye = c.getEyePosition();
            double distance = eye.distanceToSqr(target.getCenter());
            if (chopObstructingLeaves(eye)) return;
            if (distance <= CompanionEntity.LOG_INTERACTION_RANGE_SQR && CompanionMiningNavigation.visible(c, eye, target)) chopTarget();
            else walkApproach(distance);
        }

        /** The stall watchdog, the owner gone, a fall and a full bag: true while that takes the tick. */
        private boolean handleStallAndOwner() {
            if (elapsedTicks > 20 * 180) {
                if (!CompanionAway.ownerGone(c) && turnsBack()) return true;
                c.gathering.treesHeld = drivenOff;
                finish(c.gathering.treesHeld ? CompanionGathering.TREES_HELD : "Не успел закончить сбор древесины, попробуем позже.");
                return true;
            }
            if (c.combat.danger.backedOffAt() > lookedForBackOff) leaveToFoes();
            if (CompanionAway.ownerGone(c)) {
                finish("Я потерял связь с тобой и остановил сбор.");
                return true;
            }
            // A just-spawned or falling mob cannot build a ground path yet; this is temporary, not an unreachable tree.
            if (!c.onGround() && !c.isInWater() && !c.temporaryPillar.isActive()) return true;
            // Marathon 23.10: with the bag full to the last slot he went from log to log, «не удалось сломать, пропускаю», and never
            // said why. A player sees the full bag first: said at once, nothing thrown away.
            if (!c.hasRoomForLogs() && !c.freeCell.canFree()) { if (!turnsBack()) finish(CompanionEntity.FULL_BAG_FOR_LOGS); return true; }
            if (retryDelay > 0) { retryDelay--; return true; }
            return false;
        }

        /** The count left, the axe in hand and the walk to look farther for wood: true while that takes the tick. */
        private boolean maintainLogsAndTools() {
            c.logsRemaining = Math.max(0, inventoryTarget - logs());
            c.getEntityData().set(CompanionEntity.DATA_LOGS_REMAINING, c.logsRemaining);
            // On a pillar the hand alternates soil and axe per jump/swing by itself; forcing the axe every tick only flickered.
            // Game log 27.10: past the requested count he chopped the rest of a 32-log tree by hand. The axe for the rest
            // of the tree comes from logs beyond the request, so an unreachable crown or a lone tree never costs the order,
            // and only while the tree still holds as many logs as the axe costs. The tree repays wood, so the axe is a wooden one.
            boolean spareWood = currentTreeLogs.size() >= AXE_WOOD && logs() - inventoryTarget >= AXE_WOOD;
            if (!c.temporaryPillar.isActive() && (c.logsRemaining > 0 ? axeSense.tick() : spareWood && axeSense.tickWooden())) { c.woodBreaking.reset(); return true; }
            // The walk to look farther for wood, or back from it: not a part of the three minutes of felling.
            if (target == null && !c.temporaryPillar.isActive() && c.gathering.range().walking((ServerLevel) c.level(), this::seesLogs)) {
                elapsedTicks--; noLogsTicks = 0;
                return true;
            }
            if (c.logsRemaining > 0 && !c.temporaryPillar.isActive()) CompanionTools.equip(c, ItemTags.AXES, Blocks.OAK_LOG.defaultBlockState());
            return false;
        }

        /** A log the player took over, or none left in the tree: the next target, the climb and the walk start fresh. */
        private void chooseTargetIfNeeded() {
            // The player started on the tree he is at: it is left to him.
            if (target != null && c.level().getBlockState(target).is(logBlocks()) && !c.autonomy.chopHelp.players(target)) return;
            c.woodBreaking.reset();
            if (target != null) currentTreeLogs.remove(target);
            target = selectNextLog();
            if (target != null) noRoom = false;
            approachPath = null;
            pathFailTicks = 0;
            lastProgressTick = targetStartedTick = c.tickCount; farUntil = 0;
            bestTargetDistance = Double.MAX_VALUE;
        }

        /** No log to chop now: reports what is done, looks farther or ends the order honestly. */
        private void handleNoTarget() {
            if (c.temporaryPillar.isRecovering()) return;
            if (c.loot.hasPending()) return;
            if (treeSearching) return;
            // The tree is down and its drops are in the bag: its stumps get their saplings before the next tree or the report.
            if (c.replant.tick()) return;
            if (noRoom && c.logsRemaining > 0 && heldByFoes.isEmpty()) { if (!turnsBack()) finish(CompanionEntity.FULL_BAG_FOR_LOGS); return; }
            if (c.logsRemaining == 0 && currentTreeLogs.isEmpty()) {
                if (c.gathering.range().home()) return;
                String accessNote = unreachableLogs.isEmpty() ? "Текущее дерево закончил." : "До части брёвен не удалось добраться, поэтому оставил их.";
                finish("Закончил сбор: срубил " + gathered + " брёвен (цель была " + c.requestedLogs + "). "
                        + accessNote + " У меня в сумке: " + c.getStoredItemsSummary() + ".");
            } else if (!heldByFoes.isEmpty() || c.loot.leftToFoes(logItems())) {
                c.getEntityData().set(CompanionEntity.DATA_LAST_TASK_RESULT, heldByFoes.isEmpty() ? "Бревно лежит у врагов, пережду и подберу."
                        : "У дерева слишком много врагов, пережду и попробую снова.");
            } else if (++noLogsTicks >= 100) {
                var range = c.gathering.range();
                if (range.farther((ServerLevel) c.level())) {
                    // What was judged here and will not do ends no walk again; what the foes hold is not judged.
                    if (!range.asking()) {
                        range.dismiss(builtLogs);
                        for (BlockPos log : unreachableLogs) if (!heldByFoes.contains(log)) range.dismiss(List.of(log));
                    }
                    noLogsTicks = range.asking() ? 99 : 0;
                    return;
                }
                finishNoTree();
            }
        }

        /** No tree found within the search: the report says which species, or the radius, and why. */
        private void finishNoTree() {
            c.gathering.noTreeFound = gathered == 0;
            c.gathering.builtLeft = unreachableLogs.isEmpty() && !builtLogs.isEmpty();
            finish(finishedMessage() + c.gathering.builtNote() + c.gathering.farNote());
        }

        private String finishedMessage() {
            if (kind != null) return finishedKindMessage();
            if (gathered == 0) return c.autonomy.running()
                    ? "В " + CompanionAutonomy.LEASH + " блоках от рабочего места не нашёл доступных деревьев."
                    : "Сбор завершён: в пределах " + CompanionLogSearch.radius(c) + " блоков не нашёл доступных деревьев.";
            return "Сбор завершён раньше цели: срубил " + gathered + " из " + c.requestedLogs + " брёвен; "
                    + (unreachableLogs.isEmpty() ? "рядом больше нет доступных брёвен. " : "оставшиеся брёвна не удалось достать по пути. ")
                    + "У меня в сумке: " + c.getStoredItemsSummary() + ".";
        }

        private String finishedKindMessage() {
            if (gathered == 0) return unreachableLogs.isEmpty() ? kind.none() : kind.outOfReach();
            return "Сбор завершён раньше цели: срубил " + gathered + " из " + c.requestedLogs + " брёвен " + kind.genitive()
                    + (unreachableLogs.isEmpty() ? ", больше рядом не нашёл. " : ", до остальных не добрался. ")
                    + "У меня в сумке: " + c.getStoredItemsSummary() + ".";
        }

        /** Up a pillar toward the target: true while the climb takes the tick. */
        private boolean climbTarget() {
            if (!c.temporaryPillar.isActive()) return false;
            CompanionPillar.Outcome outcome = c.temporaryPillar.tickToward(target);
            if (switchToBranch()) return true;
            if (outcome == CompanionPillar.Outcome.FAILED) { rejectTarget(true); return true; }
            return outcome == CompanionPillar.Outcome.WORKING;
        }

        /** Leaves in the way and within the swing: cut them first; true while that takes the tick. */
        private boolean chopObstructingLeaves(net.minecraft.world.phys.Vec3 eye) {
            BlockPos leaves = CompanionMiningNavigation.obstructingLeaves(c, target);
            if (leaves == null || eye.distanceToSqr(leaves.getCenter()) > CompanionEntity.LOG_INTERACTION_RANGE_SQR) return false;
            c.work.route.stop();
            // The tool of the leaf in his hand before the first swing: the cracks and the break's own time are the shears', not the
            // axe's for the trunk (a leaf comes down in one tick with them, six with whatever he holds).
            c.takeToolForBlock(c.level().getBlockState(leaves));
            if (c.woodBreaking.tick((ServerLevel)c.level(), leaves)) {
                // It is only in the way: with no room for a leaf cut by the shears it stays on the ground.
                c.gathering.mineLog(leaves, false); c.woodBreaking.reset();
            }
            return true;
        }

        /** The log is in reach: the axe, the swing and the count. */
        private void chopTarget() {
            c.work.route.stop();
            // With no axe, put away held building supplies and use a real empty hand.
            if (c.getOffhandItem().is(ItemTags.AXES)) c.unequipForSupport("offhand");
            c.selectToolForBlock(c.level().getBlockState(target));
            if (!c.getMainHandItem().isEmpty() && !c.getMainHandItem().is(ItemTags.AXES)) {
                // A full bag: a cell for what the hand holds first.
                c.freeCell.forDrops(List.of(c.getMainHandItem()));
                CompanionActionResult emptyHand = c.unequipForSupport("mainhand");
                if (!emptyHand.success()) { finish("В сумке нет места, чтобы освободить руку для рубки."); return; }
            }
            if (!c.woodBreaking.tick((ServerLevel)c.level(), target)) return;
            if (c.gathering.mineLog(target)) {
                gathered++; drivenOff = false;
                c.logsRemaining = Math.max(0, inventoryTarget - logs());
                c.getEntityData().set(CompanionEntity.DATA_LOGS_REMAINING, c.logsRemaining);
                c.getEntityData().set(CompanionEntity.DATA_LAST_TASK_RESULT, gathered >= c.requestedLogs
                        ? "Цель по брёвнам выполнена; заканчиваю текущее дерево."
                        : "Срубил " + gathered + " из " + c.requestedLogs + " брёвен.");
            } else {
                unreachableLogs.add(target.immutable());
                currentTreeLogs.remove(target);
                c.getEntityData().set(CompanionEntity.DATA_LAST_TASK_RESULT, "Не удалось сломать это бревно, пропускаю его и ищу доступное.");
            }
            c.woodBreaking.reset();
            currentTreeLogs.remove(target);
            target = null;
            approachPath = null;
            retryDelay = 4;
            pathFailTicks = 0;
        }

        /** The target is out of reach: walking to it, far in legs, or up his own column. */
        private void walkApproach(double distance) {
            c.woodBreaking.reset();
            if (distance + 0.1D < bestTargetDistance) {
                bestTargetDistance = distance;
                lastProgressTick = c.tickCount;
            }
            // Accepting a path is not evidence that the mob is actually getting closer.
            if (c.tickCount - targetStartedTick > 20 * 30) { rejectTarget(false); return; }
            boolean noProgress = c.tickCount - lastProgressTick >= 60;
            // Navigation considers a waypoint reached before the mob is exactly centered.
            // Give the movement controller time to line up a visible face before trying a pillar.
            if (approachPath != null && (c.work.route.stuck() || noProgress)) {
                tryClimbing();
                return;
            }
            // A far route's leg is over: the next search goes on from where he is.
            if (approachPath != null && farApproach && c.work.route.done()) approachPath = null;
            if (approachPath == null) approachPath = findApproachPath(target);
            // The search goes on next tick: not yet «no route» (climbing, far legs and rejecting wait for it).
            if (approachPath == null && searching) return;
            if (approachPath != null && farApproach && c.tickCount < farUntil && (farMoved == null || c.position().distanceToSqr(farMoved) > .7 * .7)) {
                farMoved = c.position(); lastProgressTick = targetStartedTick = c.tickCount;
            }
            // A tree far off over hills: walked to in legs first, not declared out of reach (game log 23.10, aa07e605).
            if (approachPath == null && Math.hypot(target.getX() + .5 - c.getX(), target.getZ() + .5 - c.getZ()) > FAR_TREE) {
                // To the foot of the trunk, as a player walks to a tree: a route to a log up in the crown is never found, and its parts
                // led him off swimming round an island (marathon 23.10, «берег»).
                BlockPos foot = target;
                while (foot.getY() > c.level().getMinBuildHeight() && c.level().getBlockState(foot.below()).is(logBlocks())) foot = foot.below();
                var step = c.work.route.legs(foot, FAR_TREE - 4);
                if (step == CompanionTravel.Step.WALKING) {
                    targetStartedTick = lastProgressTick = c.tickCount;
                    c.getEntityData().set(CompanionEntity.DATA_LAST_TASK_RESULT, "Иду к дереву подальше.");
                    return;
                }
                c.work.route.legsEnd(step == CompanionTravel.Step.NEAR);
                if (step == CompanionTravel.Step.FAILED) { rejectTarget(false); return; }
                approachPath = findApproachPath(target);
                if (approachPath == null && searching) return;
            }
            if (approachPath == null) { tryClimbing(); return; }
            c.work.route.walk(approachPath);
        }

        /** Back to where a farther search began, off any column of his first: true while that takes the tick. */
        private boolean turnsBack() {
            var range = c.gathering.range();
            if (!range.away()) return false;
            // Its descent takes the tick from this goal; the goal goes on where it was and asks again.
            if (c.temporaryPillar.isActive()) { c.temporaryPillar.requestCleanup(); return true; }
            return range.turnBack();
        }

        private final CompanionLogSearch.Glance glance = new CompanionLogSearch.Glance();
        private int glanced;

        /** A log he would go for is in sight from where he now is: looked for a little each tick. */
        private boolean seesLogs() {
            var range = c.gathering.range();
            if (glanced != range.settingOut()) { glanced = range.settingOut(); glance.reset(); }
            BlockPos log = glance.look((ServerLevel) c.level(), c.blockPosition(), logBlocks(), pos -> !range.dismissed(pos) && !unreachableLogs.contains(pos)
                    && !builtLogs.contains(pos) && !c.autonomy.chopHelp.players(pos) && c.leashAllows(pos) && c.gathering.hasRoomFor(c.level().getBlockState(pos)));
            if (log == null) return false;
            // The one seen is among those he chooses from, though he has not come far since he last looked round.
            if (searchCandidates != null) searchCandidates.search((ServerLevel) c.level(), log, 16, logBlocks());
            return true;
        }

        private void tryClimbing() {
            CompanionPillar.Outcome outcome = c.temporaryPillar.tickToward(target);
            if (switchToBranch()) return;
            if (outcome == CompanionPillar.Outcome.FAILED && c.temporaryPillar.failureReason().contains("земли") && !CompanionDigGoal.thickSoilNear(c)) {
                // Nothing in the bag to stand on and no thick ground to dig it from (an island is never dug for it): chop what he reaches.
                rejectTarget(true, "Верхушку не достал — нечего подставить");
            }
            else if (outcome == CompanionPillar.Outcome.FAILED && c.temporaryPillar.failureReason().contains("земли") && soilAttempts++ < 2) {
                c.savedWoodRequested = c.requestedLogs; c.savedWoodRemaining = c.logsRemaining;
                c.supportSoilTask = true;
                c.startGatheringDirtForWork(Math.max(1, 6 - CompanionTools.soil(c)));
                c.workStatus("Для верхушки нужна опора. Сначала добуду немного земли.");
            }
            else if (outcome == CompanionPillar.Outcome.FAILED) rejectTarget(true);
            else if (outcome == CompanionPillar.Outcome.READY && !CompanionMiningNavigation.visible(c, c.getEyePosition(), target)) rejectTarget(false);
            else c.getEntityData().set(CompanionEntity.DATA_LAST_TASK_RESULT, "Поднимаюсь на временной опоре, чтобы достать верхние брёвна.");
        }

        /** A crown log over the pillar is chopped from where Oleg already stands, instead of abandoning the crown. */
        private boolean switchToBranch() {
            BlockPos branch = c.temporaryPillar.takeBranch();
            if (branch == null || unreachableLogs.contains(branch) || c.autonomy.chopHelp.players(branch)) return false;
            c.woodBreaking.reset();
            currentTreeLogs.add(branch);
            target = branch;
            approachPath = null;
            lastProgressTick = targetStartedTick = c.tickCount; farUntil = 0;
            bestTargetDistance = Double.MAX_VALUE;
            c.getEntityData().set(CompanionEntity.DATA_LAST_TASK_RESULT, "Над опорой ветка, срублю её отсюда.");
            return true;
        }

        private void rejectTarget(boolean skipHigherCrown) { rejectTarget(skipHigherCrown, c.temporaryPillar.failureReason()); }

        private void rejectTarget(boolean skipHigherCrown, String reason) {
            c.woodBreaking.reset();
            if (approachPath == null) treeRefusedNoRoute = true;
            // One failed climb is not proof that the whole crown is out of reach: try another log of it once more.
            // A crown that is simply too tall, or a second failure on the same tree, still ends with the honest skip.
            if (skipHigherCrown && ++crownFailures < CROWN_ATTEMPTS && !reason.contains("слишком высокая") && !reason.contains("нечего подставить")) skipHigherCrown = false;
            if (skipHigherCrown) accessIssue = reason;
            if (target != null) {
                unreachableLogs.add(target.immutable());
                if (skipHigherCrown) {
                    for (BlockPos log : currentTreeLogs) if (log.getY() >= target.getY()) unreachableLogs.add(log);
                }
                currentTreeLogs.removeIf(unreachableLogs::contains);
            }
            c.temporaryPillar.requestCleanup();
            c.getEntityData().set(CompanionEntity.DATA_GATHERING_LOGS, true);
            c.getEntityData().set(CompanionEntity.DATA_LAST_TASK_RESULT, "До этой части дерева безопасно не добраться, ищу другую.");
            target = null;
            approachPath = null;
            c.work.route.stop();
            retryDelay = 2;
        }

        @Override
        public void stop() {
            c.woodBreaking.reset();
            c.work.route.stop();
            target = null;
            stoppedAt = c.tickCount;
            c.temporaryPillar.requestCleanup();
            resumeAfterCleanup = c.gatheringLogs || c.supportSoilTask;
        }

        /**
         * He had to back off since this was last asked: what stands by those foes waits, and the tree he was at or on his way to when it was this goal that the
         * back-off took him from (on his way after a drop by the crowd, the tree he is felling elsewhere is none of its business).
         */
        private void leaveToFoes() {
            boolean fromHere = c.combat.danger.backedOffAt() == stoppedAt;
            lookedForBackOff = c.tickCount;
            boolean wasDrivenOff = drivenOff;
            c.replant.leave(stump -> fromHere || c.combat.danger.guards(stump));
            if (fromHere || currentTreeLogs.stream().anyMatch(c.combat.danger::guards)) for (BlockPos log : currentTreeLogs) if (unreachableLogs.add(log)) heldByFoes.add(log);
            if (searchCandidates != null) searchCandidates.forEach(log -> {
                if (c.combat.danger.guards(log) && c.level().getBlockState(log).is(logBlocks()) && unreachableLogs.add(log)) heldByFoes.add(log);
            });
            if (!heldByFoes.isEmpty() || c.loot.leftToFoes(logItems())) drivenOff = true;
            heldUntil = c.tickCount + HELD_TICKS;
            drivenOff &= forgetUnfellable() || wasDrivenOff || c.loot.leftToFoes(logItems());
            if (target != null && unreachableLogs.contains(target)) target = null;
        }

        /** Held by the foes is only what he would fell: not a cell with no log left, the player's building or beyond the leash (the tree he is at he fells whole). Whether anything is. */
        private boolean forgetUnfellable() {
            // A building by the foes he never walked up to is not sorted out yet: seen here, or he waits half a minute for a wall.
            Set<BlockPos> seen = new HashSet<>(currentTreeLogs);
            for (BlockPos log : heldByFoes) {
                if (builtLogs.contains(log) || !seen.add(log) || !c.level().getBlockState(log).is(logBlocks())) continue;
                var group = CompanionLogSearch.connected((ServerLevel) c.level(), log, logBlocks());
                seen.addAll(group);
                if (building(group)) builtLogs.addAll(group);
            }
            heldByFoes.removeIf(log -> (!c.level().getBlockState(log).is(logBlocks()) || builtLogs.contains(log) || !c.leashAllows(log) && !currentTreeLogs.contains(log)) && unreachableLogs.remove(log));
            return !heldByFoes.isEmpty();
        }

        /** The half minute is over, or those foes are no match for him any more: the trees and stumps he left to them are his again. */
        private void letGoOfHeld() {
            boolean overcome = c.combat.danger.overcome();
            if (overcome) drivenOff = false;
            if (!overcome && c.tickCount < heldUntil) return;
            unreachableLogs.removeAll(heldByFoes); heldByFoes.clear();
            c.replant.recall();
        }

        private BlockPos findNearestLog() {
            if (!(c.level() instanceof ServerLevel serverLevel)) return null;
            letGoOfHeld();
            if (searchCandidates == null) {
                searchCandidates = new CompanionLogCandidates();
                searchCandidates.search(serverLevel, searchOrigin, CompanionLogSearch.radius(c), logBlocks());
            }
            // The 64 nearest from where he stands; found over several ticks in a wide wood of logs.
            List<BlockPos> nearest = searchCandidates.nearest(c.blockPosition(), c.getY(), refusalReasons(), builtLogs::contains, candidate -> !unreachableLogs.contains(candidate)
                    && !c.autonomy.chopHelp.players(candidate) && c.leashAllows(candidate) && c.level().hasChunkAt(candidate) && c.level().getBlockState(candidate).is(logBlocks()) && fits(candidate),
                    log -> c.getEyePosition().distanceToSqr(log.getCenter()) <= CompanionEntity.LOG_INTERACTION_RANGE_SQR && CompanionMiningNavigation.visible(c, c.getEyePosition(), log), 64);
            if (nearest == null) { treeSearching = true; return null; }
            // Marathon 23.10, «берег»: the trees were looked for once, from the mainland; on the island the two farther ones were beyond
            // that radius and «рядом больше нет доступных брёвен» with them in sight. Walked far from where he looked: look again here.
            if (nearest.isEmpty() && searchOrigin != null && searchOrigin.distSqr(c.blockPosition()) > 4 * 4) {
                // What was seen from the first place stays on the list; what is seen from here is added.
                searchOrigin = c.blockPosition();
                searchCandidates.search(serverLevel, searchOrigin, CompanionLogSearch.radius(c), logBlocks());
                return findNearestLog();
            }
            // The order was «near the player»: the trees round him count too (marathon 23.10, night in «долина»: driving monsters off
            // he had gone twelve blocks from the player, and from there the forest by the player was two blocks beyond the radius).
            var player = c.getOwnerPlayer();
            if (nearest.isEmpty() && !searchedByPlayer && !c.autonomy.running() && player != null && player.level() == c.level() && player.blockPosition().distSqr(c.blockPosition()) > 4 * 4) {
                searchedByPlayer = true;
                searchCandidates.search(serverLevel, player.blockPosition(), CompanionLogSearch.radius(c), logBlocks());
                return findNearestLog();
            }
            if (nearest.isEmpty()) return null;
            // Like stone (game log 22.10): of the nearest trunks, the one nearest on foot, not across a ravine by the straight line.
            // None reachable on foot: the nearest, for the climbing and support logic, as before.
            Set<Long> trunks = new HashSet<>();
            List<BlockPos> group = nearest.stream().filter(candidate -> !walkTried.contains(candidate)
                    && trunks.add(BlockPos.asLong(candidate.getX(), 0, candidate.getZ()))).limit(8).toList();
            var walk = group.isEmpty() ? null : c.work.route.nearest(group, TRUNK);
            if (walk != null && walk.busy()) return nearest.get(0);
            if (walk == null || !walk.found()) { walkTried.addAll(group); return nearest.get(0); }
            return walk.block();
        }
        /** What a refusal of a log may have rested on: the room in his bag, the logs out of reach or left to foes, the player's tree. */
        private long refusalReasons() {
            long reasons = unreachableLogs.size() * 2L + (c.autonomy.chopHelp.helping() ? 1 : 0);
            for (var stack : c.companionInventory) reasons = reasons * 31 + (stack.isEmpty() ? 0 : net.minecraft.core.registries.BuiltInRegistries.ITEM.getId(stack.getItem()) * 128L + stack.getCount());
            return reasons;
        }

        /** Whether the bag has room for this log: without it the log would be chopped to the last crack and left standing. */
        private boolean fits(BlockPos log) {
            boolean fits = c.gathering.hasRoomFor(c.level().getBlockState(log)) || c.freeCell.canFree();
            noRoom |= !fits;
            return fits;
        }
        /** Keep working on the connected tree after the requested minimum is reached. */
        private BlockPos selectNextLog() {
            currentTreeLogs.removeIf(pos -> unreachableLogs.contains(pos) || c.autonomy.chopHelp.players(pos) || !c.level().hasChunkAt(pos)
                    || !c.level().getBlockState(pos).is(logBlocks()) || !fits(pos));
            treeSearching = false;
            if (treeRefusedNoRoute && !currentTreeLogs.isEmpty()) {
                // On a ledge over a cliff each log of each tree was refused one by one, ninety seconds of it.
                // One search to the stand cells of the whole tree: a way to any of them keeps the tree, none retires it at once.
                var walk = c.work.route.nearest(currentTreeLogs.stream().sorted(Comparator.comparingInt(BlockPos::getY)).limit(TREE_SAMPLE).toList(), TRUNK);
                if (walk.busy()) { treeSearching = true; return null; }
                treeRefusedNoRoute = false;
                if (walk.found()) return walk.block();
                unreachableLogs.addAll(currentTreeLogs);
                currentTreeLogs.clear();
            }
            if (currentTreeLogs.isEmpty()) {
                if (c.temporaryPillar.hasSupports()) { c.temporaryPillar.requestCleanup(); return null; }
                if (c.replant.pending()) return null;
                // Do not start another tree and its climbing prerequisites while the last
                // already harvested log is still waiting for its ground pickup delay.
                if (c.logsRemaining > 0 && c.loot.incomingLogs() >= c.logsRemaining && c.loot.hasPending()) return null;
                // The order is filled: no new tree. The stumps left to foes that are gone or no match for him still get their saplings, and a
                // tree left half felled over such a stump (a dark oak) is felled to the end first, or nothing could be planted there.
                if (logs() >= inventoryTarget) {
                    if (!c.combat.danger.overcome()) return null;
                    BlockPos rest = c.replant.halfFelled(logBlocks());
                    letGoOfHeld();
                    if (rest != null) collectConnectedLogs(rest);
                    // The player may have built on to it meanwhile.
                    if (building(currentTreeLogs)) currentTreeLogs.clear();
                    currentTreeLogs.removeIf(pos -> unreachableLogs.contains(pos) || c.autonomy.chopHelp.players(pos) || !fits(pos));
                    if (currentTreeLogs.isEmpty()) return null;
                } else {
                    // Review 22.10, К2: a log cabin is not a tree. A few groups a tick, nearest first.
                    for (int tries = 0; tries < 8 && currentTreeLogs.isEmpty(); tries++) {
                        BlockPos seed = findNearestLog();
                        if (seed == null) return null;
                        collectConnectedLogs(seed);
                        if (!building(currentTreeLogs)) break;
                        dev.aicompanion.CompanionDiagnostics.event(c.diagnostics.trace(), "building_logs_skipped", "entity", c.getUUID(), "seed", seed, "logs", currentTreeLogs.size());
                        builtLogs.addAll(currentTreeLogs);
                        // A wall of hundreds of logs takes the tick's work: the next group on the next tick.
                        searchCandidates.spend(currentTreeLogs.size() * TREE_LOG_WORK); currentTreeLogs.clear();
                        if (searchCandidates.spent()) { treeSearching = true; return null; }
                    }
                    if (currentTreeLogs.isEmpty()) return null;
                    c.replant.felling(currentTreeLogs);
                    c.autonomy.chopHelp.treeTaken();
                }
            }
            BlockPos best = null;
            double bestScore = Double.MAX_VALUE;
            BlockPos origin = c.blockPosition();
            for (BlockPos log : currentTreeLogs) {
                double score = c.distanceToSqr(log.getX() + 0.5D, log.getY() + 0.5D, log.getZ() + 0.5D)
                        + Math.max(0, log.getY() - origin.getY()) * 4.0D;
                if (score < bestScore) { bestScore = score; best = log; }
            }
            return best;
        }

        /** Logs of a player's building, or of his planting when only his own places are looked after: not a tree to fell. */
        private boolean building(Set<BlockPos> logs) {
            return CompanionBuildings.builtLogs((ServerLevel) c.level(), c, logs)
                    || c.ownPlacesOnly() && CompanionBuildings.decorated((ServerLevel) c.level(), logs);
        }

        private void collectConnectedLogs(BlockPos seed) {
            crownFailures = 0;
            treeRefusedNoRoute = false;
            currentTreeLogs.addAll(CompanionLogSearch.connected((ServerLevel) c.level(), seed, logBlocks()));
        }

        /** Find a reachable standing spot next to the log; never path into the solid log itself. */
        private boolean searching;
        private Path findApproachPath(BlockPos log) {
            var reach = c.work.route.to(log, TRUNK);
            searching = reach.busy();
            farApproach = reach.kind() == CompanionRoute.Kind.FAR;
            if (farApproach && farUntil == 0) farUntil = c.tickCount + (int)CompanionRoute.farLimit(reach.length());
            return reach.path();
        }

        private void finish(String message) {
            c.woodBreaking.reset();
            if (!accessIssue.isBlank()) message += " " + accessIssue + ".";
            message += c.replant.report();
            // The request is over, whatever ended it: no stump of it waits any more.
            c.replant.reset();
            c.lastTaskSucceeded = CompanionTools.count(c, ItemTags.LOGS) >= inventoryTarget;
            if (kind != null) c.lastTaskSucceeded = logs() >= inventoryTarget;
            c.gatheringLogs = false;
            c.logsRemaining = 0;
            c.getEntityData().set(CompanionEntity.DATA_GATHERING_LOGS, false);
            c.getEntityData().set(CompanionEntity.DATA_LOGS_REMAINING, 0);
            c.getEntityData().set(CompanionEntity.DATA_LAST_TASK_RESULT, message);
            target = null;
            // As a step of a work the work's own result is the deed.
            if (c.work.isActive()) c.syncWorkState();
            else { c.noteDeed(message, c.lastTaskSucceeded); c.finishFollowing(); }
        }
    }
}
