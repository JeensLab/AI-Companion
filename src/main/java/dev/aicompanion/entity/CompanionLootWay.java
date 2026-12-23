package dev.aicompanion.entity;

import static dev.aicompanion.entity.CompanionLoot.*;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The way to a drop no walk reaches: a column, a floor across the gap, or a stair down, and the loot.leaf in the way. Split
 * from the pickup so both stay within the size budget; the pickup keeps the chase and calls this when a way is needed.
 */
final class CompanionLootWay {
    private CompanionLootWay() { }

    /**
     * A drop no walk reaches is come at by the same way a block is (PATH7, #105): a column of his own soil whose top puts his
     * body level with the drop's cell, or a floor laid across the gap to the cell he touches it from — the way's own classes
     * walk, jump and lay it, this only asks which of them is there. False when neither is, and the drop is given up as before
     * with the reason in the log: no way is no silent drop. A drop resting on a block above, or on the far bank of a gap, is
     * no exception — that is what the loot.owner's lapis on his pumpkin was.
     */
    static boolean raiseWay(CompanionLoot loot, ServerLevel level, ItemEntity item) {
        BlockPos cell = item.blockPosition();
        // The player's own switch («Строить себе путь»): off, no column and no floor is raised for a drop either, and the drop
        // is given up with that reason in the log once, not a line per tick.
        if (!loot.owner.buildWay()) {
            if (loot.wayTries++ == 0) CompanionLootWay.sayWay(loot, cell, "none", 0, 0, "switch off");
            CompanionLootWay.finishWay(loot);
            return false;
        }
        if (loot.wayFor != null) {
            if (loot.wayCell.equals(cell)) return CompanionLootWay.tickWay(loot, level, cell);
            // The drop drifted to another cell: the way it stands is no way to it any more, and is taken back.
            CompanionLootWay.finishWay(loot);
        }
        // A column of another work's stands: it is no way to this drop, and the drop is waited for, not given up — the way is
        // raised once that one is down (canChase keeps the chase off while it stands). A floor of his own is no obstacle at all:
        // it is taken as this drop's way too (CompanionBridge.tickTowardCell plans it afresh), and a floor being taken back is
        // waited for, as before.
        if (loot.owner.temporaryPillar.isActive() || loot.owner.temporaryPillar.isRecovering() || loot.owner.temporaryBridge.isRecovering()) return true;
        if (loot.wayTries >= WAY_TRIES) return false;
        int steps = loot.owner.temporaryPillar.leastStepsNearCell(cell, loot.owner.temporaryPillar.waySpan());
        boolean soil = steps > 0 && steps <= loot.owner.temporaryPillar.soilCarried();
        CompanionReach.BridgePlan bridge = soil ? null : CompanionReach.bridgeToCell(loot.owner, level, cell);
        if (bridge != null) {
            loot.wayFor = item.getUUID(); loot.wayCell = cell.immutable(); loot.wayBridge = true; loot.wayDown = false; loot.wayAt = level.getGameTime(); loot.wayTries++;
            CompanionLootWay.sayWay(loot, item, "bridge", 0, bridge.length(), "");
            return CompanionLootWay.tickWay(loot, level, cell);
        }
        // A drop below him: the third shape of a way is a stair down of his own soil, the mirror of the column (loot.owner, 3.12: a
        // harvest seventy below the island was «ни столба, ни моста»). Its own geometry says whether a stair is there and how
        // much soil it asks; the refusal names that, never «ни столба, ни моста».
        if (cell.getY() < loot.owner.blockPosition().getY()) {
            CompanionDescent.Outcome down = loot.owner.temporaryDescent.tickTowardCell(cell);
            if (down != CompanionDescent.Outcome.FAILED) {
                loot.wayFor = item.getUUID(); loot.wayCell = cell.immutable(); loot.wayBridge = false; loot.wayDown = true; loot.wayAt = level.getGameTime(); loot.wayTries++;
                CompanionLootWay.sayWay(loot, item, "down", loot.owner.temporaryDescent.plannedBlocks(), 0, "");
                return true;
            }
            CompanionLootWay.sayWay(loot, item, "none", 0, 0, loot.owner.temporaryDescent.failureReason());
            return false;
        }
        if (steps > 0) {
            // The column asks more soil than he carries: he digs it about him, as the way digs it for a block, and the column is
            // raised once the soil is in his bag — never a refusal over ground he can dig (the loot.owner, 24.11: «не хватает земли»
            // over the soil under his feet).
            if (!soil && !loot.diggingForWay) {
                int lacks = steps - loot.owner.temporaryPillar.soilCarried();
                if (CompanionLootWay.digSoilForWay(loot, level, steps, lacks, item.getUUID())) {
                    CompanionLootWay.sayWay(loot, cell, "column", steps, 0, "нет земли, копаю " + lacks);
                    return true;
                }
            }
            if (loot.diggingForWay) return true;
            loot.wayFor = item.getUUID(); loot.wayCell = cell.immutable(); loot.wayBridge = false; loot.wayDown = false; loot.wayAt = level.getGameTime(); loot.wayTries++;
            CompanionLootWay.sayWay(loot, item, "column", steps, 0, "");
            return CompanionLootWay.tickWay(loot, level, cell);
        }
        CompanionLootWay.sayWay(loot, item, "none", 0, 0, "ни столба, ни моста");
        return false;
    }

    /** One tick of the way to the drop: the column raised, the floor laid and crossed, or the stair down, until his body touches the drop. */
    static boolean tickWay(CompanionLoot loot, ServerLevel level, BlockPos cell) {
        // A stair down is a long way: one cell at a time, thirty of them to the ground. Its patience is its own steps, never the
        // column's six hundred ticks (the loot.owner, 3.12: a stair down timed out halfway and the drop was given up).
        int patience = loot.wayDown ? Math.max(WAY_PATIENCE, 40 * (loot.owner.temporaryDescent.plannedBlocks() + 4)) : WAY_PATIENCE;
        if (level.getGameTime() - loot.wayAt > patience) { CompanionLootWay.sayWay(loot, cell, "none", 0, 0, "не успел за " + patience + " тактов"); CompanionLootWay.finishWay(loot); return false; }
        if (loot.wayDown) {
            CompanionDescent.Outcome outcome = loot.owner.temporaryDescent.tickTowardCell(cell);
            if (outcome == CompanionDescent.Outcome.FAILED) {
                CompanionLootWay.sayWay(loot, cell, "none", 0, 0, loot.owner.temporaryDescent.failureReason());
                CompanionLootWay.finishWay(loot);
                return false;
            }
            loot.owner.workStatus("Спускаюсь к выпавшему.");
            return true;
        }
        if (loot.wayBridge) {
            CompanionBridge.Outcome outcome = loot.owner.temporaryBridge.tickTowardCell(cell);
            if (outcome == CompanionBridge.Outcome.FAILED) {
                CompanionLootWay.sayWay(loot, cell, "none", 0, 0, loot.owner.temporaryBridge.failureReason());
                CompanionLootWay.finishWay(loot);
                return false;
            }
            loot.owner.workStatus("Мостю провал к выпавшему.");
            return true;
        }
        CompanionPillar.Outcome outcome = loot.owner.temporaryPillar.tickTowardCell(cell, loot.owner.temporaryPillar.waySpan());
        if (outcome == CompanionPillar.Outcome.FAILED) {
            // Every foot of the column failed: a floor across the gap to the drop is the other way the same geometry gives, and
            // the drop is walked to over it (the ore of a trench's far bank, its drop beside it — the work's own rule too).
            CompanionReach.BridgePlan plan = CompanionReach.bridgeToCell(loot.owner, level, cell);
            if (plan != null) {
                loot.wayBridge = true; loot.wayAt = level.getGameTime();
                CompanionLootWay.sayWay(loot, cell, "bridge", 0, plan.length(), loot.owner.temporaryPillar.failureReason());
                return CompanionLootWay.tickWay(loot, level, cell);
            }
            CompanionLootWay.sayWay(loot, cell, "none", 0, 0, loot.owner.temporaryPillar.failureReason());
            CompanionLootWay.finishWay(loot);
            return false;
        }
        loot.owner.workStatus("Поднимаюсь к выпавшему.");
        return true;
    }

    /**
     * The soil the column lacks, dug about him as the way digs it for a block (the dig's own rule, thick ground only): the pickup
     * waits for the dig, and the column is raised with the soil in his bag. False when there is no soil to dig about him, and the
     * column is tried and fails with the soil named, as before.
     */
    static boolean digSoilForWay(CompanionLoot loot, ServerLevel level, int steps, int lacks, UUID drop) {
        if (!CompanionReach.soilAbout(loot.owner, level) || !CompanionDigGoal.thickSoilNear(loot.owner)) return false;
        loot.woodWasRunning = loot.owner.gatheringLogs; loot.woodRequested = loot.owner.requestedLogs; loot.woodRemaining = loot.owner.logsRemaining;
        loot.diggingForWay = true;
        loot.waySoilNeeded = steps;
        loot.wayDigFor = drop;
        loot.owner.startGatheringDirtForWork(Math.max(1, lacks));
        return true;
    }

    /** The way to a drop is over: the column or the floor comes back, the soil with it, as a block's way does. */
    static void finishWay(CompanionLoot loot) {
        if (loot.wayFor == null) return;
        loot.wayFor = null; loot.wayCell = null; loot.wayBridge = false; loot.wayDown = false; loot.wayAt = 0;
        if (loot.owner.temporaryPillar.isActive()) loot.owner.temporaryPillar.requestCleanup();
        if (loot.owner.temporaryBridge.isActive()) loot.owner.temporaryBridge.requestCleanup();
        if (loot.owner.temporaryDescent.isActive()) loot.owner.temporaryDescent.requestCleanup();
    }

    static void sayWay(CompanionLoot loot, ItemEntity item, String shape, int steps, int gap, String why) { CompanionLootWay.sayWay(loot, item.blockPosition(), shape, steps, gap, why); }

    /** One line per way to a drop, in the game log as well as the journal: the thing, where it lies, how far up and across, the shape of the way and what it asks. */
    static void sayWay(CompanionLoot loot, BlockPos cell, String shape, int steps, int gap, String why) {
        ItemEntity item = loot.owner.level() instanceof ServerLevel level && level.getEntity(loot.wayFor) instanceof ItemEntity found ? found : loot.target;
        String id = item == null ? "" : net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item.getItem().getItem()).toString();
        BlockPos feet = loot.owner.blockPosition();
        int rise = cell.getY() - feet.getY();
        double across = Math.hypot(cell.getX() + .5D - loot.owner.getX(), cell.getZ() + .5D - loot.owner.getZ());
        String text = "«" + id + "»: выпавшее " + cell.toShortString() + " " + (rise >= 0 ? "+" + rise : String.valueOf(rise))
                + " вверх/" + Math.round(across * 10) / 10D + " вбок → " + shape
                + (steps > 0 ? ", " + steps + " шагов земли" : gap > 0 ? ", " + gap + " клеток пола" : "")
                + (why.isEmpty() ? "" : "; почему: " + why);
        dev.aicompanion.CompanionDiagnostics.say(loot.owner.diagnosticTrace(), "pickup_way", text, "entity", loot.owner.getUUID(),
                "item", id, "drop", cell.toShortString(), "rise", rise, "across", Math.round(across * 100) / 100D,
                "shape", shape, "steps", steps, "gap", gap, "why", why);
    }

    /**
     * The leaves between him and a drop: the spot from which it would be taken (feet and head cells) and the way into it from
     * one side — the side cell at the spot's level or a step above it, with room for the head (and over it, stepping down).
     * Of all such ways whose cells are free apart from natural leaves, the one with the fewest leaves and nearest to him; of its
     * leaves the nearest within reach, or the loot.leaf that hides it from his eyes.
     */
    static BlockPos leafInTheWay(CompanionLoot loot, ServerLevel level, ItemEntity item) {
        BlockPos center = item.blockPosition();
        Vec3 eye = loot.owner.getEyePosition();
        List<BlockPos> bestWay = null;
        double bestScore = Double.MAX_VALUE;
        for (int dy = -2; dy <= 1; dy++) for (int ox = -1; ox <= 1; ox++) for (int oz = -1; oz <= 1; oz++) {
            BlockPos spot = center.offset(ox, dy, oz);
            if (!level.hasChunkAt(spot) || !loot.sturdyBelow(level, spot) || !loot.touches(Vec3.atBottomCenterOf(spot), item)) continue;
            for (var side : net.minecraft.core.Direction.Plane.HORIZONTAL) for (int step = 0; step <= 1; step++) {
                BlockPos from = spot.relative(side).above(step);
                if (!loot.sturdyBelow(level, from)) continue;
                List<BlockPos> way = new java.util.ArrayList<>(List.of(spot, spot.above(), from, from.above()));
                if (step == 1) { way.add(spot.above(2)); way.add(from.above(2)); }
                if (!way.stream().allMatch(cell -> loot.open(level, cell))) continue;
                long leaves = way.stream().filter(cell -> CompanionLoot.naturalLeaves(level.getBlockState(cell))).count();
                if (leaves == 0) continue;
                double score = leaves * 16 + eye.distanceTo(Vec3.atBottomCenterOf(from));
                if (score < bestScore) { bestScore = score; bestWay = way; }
            }
        }
        if (bestWay == null) return null;
        BlockPos best = bestWay.stream().filter(cell -> CompanionLoot.naturalLeaves(level.getBlockState(cell)))
                .min(java.util.Comparator.comparingDouble(cell -> eye.distanceToSqr(cell.getCenter()))).orElse(null);
        if (best == null) return null;
        if (CompanionMiningNavigation.visible(loot.owner, eye, best)) return best;
        // Behind other leaves: the loot.leaf that hides it comes first, as a player breaks his way into a bush.
        var hit = level.clip(new net.minecraft.world.level.ClipContext(eye, best.getCenter(), net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE, loot.owner));
        BlockPos front = hit.getBlockPos().immutable();
        return hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK && CompanionLoot.naturalLeaves(level.getBlockState(front)) ? front : null;
    }

    /** The loot.leaf is broken as any block he breaks: swings, cracks and sound; what falls from it is his harvest. */
    static void clearLeaf(CompanionLoot loot, ServerLevel level) {
        var state = level.getBlockState(loot.leaf);
        if (!CompanionLoot.naturalLeaves(state)) {
            loot.leafBreaking.reset(); loot.owner.putToolAway(); loot.leaf = null; loot.path = null; return;
        }
        if (loot.owner.getEyePosition().distanceToSqr(loot.leaf.getCenter()) > CompanionReach.WORK_REACH * CompanionReach.WORK_REACH
                || !CompanionMiningNavigation.visible(loot.owner, loot.owner.getEyePosition(), loot.leaf)) {
            loot.leafBreaking.reset();
            // The swing is let go: the hand the tool replaced comes back while he walks to it.
            loot.owner.putToolAway();
            double distance = loot.owner.distanceToSqr(loot.leaf.getCenter());
            if (distance + .05 < loot.leafBest) { loot.leafBest = distance; loot.leafProgress = level.getGameTime(); }
            if (level.getGameTime() - loot.leafProgress > 45) { loot.giveUpFromHere(level, loot.target.getUUID()); loot.leaf = null; loot.path = null; loot.owner.work.route.stop(); return; }
            if (loot.path == null || loot.owner.work.route.legOver()) {
                var reach = loot.owner.work.route.to(loot.leaf, LEAF_STAND);
                if (reach.busy()) return;
                loot.path = reach.path();
            }
            if (loot.path == null || !loot.path.canReach()) { loot.giveUpFromHere(level, loot.target.getUUID()); loot.leaf = null; loot.path = null; loot.owner.work.route.stop(); return; }
            loot.owner.workStatus("Подойду к листве, чтобы достать вещь.");
            loot.owner.work.route.walk(loot.path); return;
        }
        loot.owner.work.route.stop();
        loot.owner.getLookControl().setLookAt(loot.leaf.getX() + .5, loot.leaf.getY() + .5, loot.leaf.getZ() + .5);
        loot.owner.workStatus("Раздвигаю листву, чтобы достать вещь.");
        loot.lastProgress = level.getGameTime();
        // The loot.leaf is the shears' block: the tool goes into his hand before the first swing, so the cracks and the break's own time
        // are the tool's, and the loot.leaf comes down as itself, not to a pickaxe in his hand that gives only a sapling. What it gives is
        // weighed against the bag first: the hand item the tool replaces takes a cell of its own, and a loot.leaf with one cell free was
        // refused where it used to be broken (in game). With no room it stays, the drop under it with it, and the hand goes back.
        if (!loot.leafBreaking.swinging()) {
            ItemStack forTheLeaf = CompanionTools.bestToolForBlock(loot.owner, state);
            if (!loot.owner.canStoreDrops(CompanionTools.drops(state, level, loot.leaf, null, loot.owner, forTheLeaf.isEmpty() ? loot.owner.getMainHandItem() : forTheLeaf))) {
                loot.owner.putToolAway();
                loot.leafBreaking.reset(); loot.leaf = null; loot.path = null; loot.nextRoute = 0;
                return;
            }
            loot.owner.takeToolForBlock(state);
        }
        if (!loot.leafBreaking.tick(level, loot.leaf)) return;
        var tool = loot.owner.getMainHandItem();
        var drops = CompanionTools.drops(state, level, loot.leaf, null, loot.owner, tool);
        if (level.destroyBlock(loot.leaf, false, loot.owner, 512)) {
            broke(loot, loot.leaf);
            CompanionTools.wearOnBreak(tool, level, state, loot.leaf, loot.owner);
            loot.owner.dropHarvest(loot.leaf, drops);
        }
        loot.owner.putToolAway();
        loot.leafBreaking.reset(); loot.leaf = null; loot.path = null; loot.nextRoute = 0;
    }

    static boolean fallingNearby(CompanionLoot loot, ServerLevel level) {
        return !level.getEntitiesOfClass(FallingBlockEntity.class, loot.owner.getBoundingBox().inflate(1.5, 0, 1.5).expandTowards(0, FALL_SCAN, 0)).isEmpty();
    }

    /**
     * A block in the air over the box, or one about to drop: the first block over the cell is loose and has its fall already
     * scheduled. Sand and gravel that merely hang over the cell (worldgen overhangs, a ceiling) have no scheduled fall and are not waited for.
     */
    static boolean fallingInto(CompanionLoot loot, ServerLevel level, AABB box, BlockPos cell) {
        if (!level.getEntitiesOfClass(FallingBlockEntity.class, box.expandTowards(0, FALL_SCAN, 0)).isEmpty()) return true;
        for (BlockPos above = cell.above(); above.getY() <= cell.getY() + FALL_SCAN; above = above.above()) {
            BlockState state = level.getBlockState(above);
            if (!state.isAir()) return state.getBlock() instanceof FallingBlock && level.getBlockTicks().hasScheduledTick(above, state.getBlock());
        }
        return false;
    }

    /**
     * Whether the route is a hop over a pit: two cells wide or more at his own level, or over the corner of one — the two cells
     * beside the diagonal air, the drop beyond the corner of his own floor (CompanionMoves.jumpDiagonal).
     */
    static boolean jumped(CompanionLoot loot, ServerLevel level, Path route) {
        for (int i = 1; i < route.getNodeCount(); i++) {
            var from = route.getNode(i - 1);
            var to = route.getNode(i);
            int dx = Math.abs(to.x - from.x), dz = Math.abs(to.z - from.z);
            if (from.y == to.y && Math.max(dx, dz) >= 2) return true;
            if (dx == 1 && dz == 1 && Math.abs(to.y - from.y) <= 1) {
                BlockPos sideX = new BlockPos(from.x + Integer.signum(to.x - from.x), from.y - 1, from.z);
                BlockPos sideZ = new BlockPos(from.x, from.y - 1, from.z + Integer.signum(to.z - from.z));
                if (!level.getBlockState(sideX).isFaceSturdy(level, sideX, net.minecraft.core.Direction.UP)
                        || !level.getBlockState(sideZ).isFaceSturdy(level, sideZ, net.minecraft.core.Direction.UP)) return true;
            }
        }
        return false;
    }

    /** In the mine, a cobblestone, a lump of soil or what a zombie leaves that fell into a hole far below him is left. */
    static boolean rubbleFarBelow(CompanionLoot loot, ItemEntity item) {
        return loot.owner.work.expedition.active() && item.getY() < loot.owner.getY() - RUBBLE_DEPTH && rubble(item.getItem());
    }

    static boolean rubble(ItemStack stack) {
        return CompanionTools.soilItem(stack) || stack.is(ItemTags.STONE_TOOL_MATERIALS)
                || CompanionExpeditionDig.spare(stack) && !stack.is(net.minecraft.world.item.Items.RAW_COPPER)
                || stack.is(net.minecraft.world.item.Items.CARROT) || stack.is(net.minecraft.world.item.Items.POTATO);
    }

    /** A cell broken on a way (a self-rescue, a tunnel of the walk, a leaf). */
    static void broke(CompanionLoot loot, BlockPos cell) { if (!loot.pending.isEmpty()) loot.patience.broke(cell); }

    /**
     * Each drop has its own tries, and they start over after a few blocks' walk or a rescue: with a pile of them out of reach the work
     * stood behind the pickup for minutes or for ever. So the wait as a whole is bounded. A way being made does not count against it
     * (nearer to a drop than ever before, or another cell broken), nor does a time the pickup is forbidden. A drop whose turn has not
     * come outlasts one wait, never two.
     */
    static void giveUpIfBarren(CompanionLoot loot, ServerLevel level) {
        boolean canChase = loot.canChase();
        if (loot.pending.isEmpty()) { loot.patience.clear(); return; }
        if (!canChase) return;
        double near = Double.MAX_VALUE;
        for (UUID id : loot.pending) if (level.getEntity(id) instanceof ItemEntity item && waits(loot, level, List.of(id))) near = Math.min(near, loot.owner.distanceTo(item));
        if (!loot.patience.runsOut(near)) return;
        Set<BlockPos> given = new HashSet<>();
        for (UUID id : Set.copyOf(loot.pending)) {
            if (!(level.getEntity(id) instanceof ItemEntity item) || !loot.unreachable.contains(id) && !waits(loot, level, List.of(id))
                    || underPlug(loot, item) || !loot.patience.givesUp(id, loot.unreachable.contains(id))) continue;
            item.getPersistentData().remove(HARVESTER);
            item.getPersistentData().putBoolean(GIVEN_UP, true);
            loot.pending.remove(id); loot.unreachable.remove(id); loot.unreachableFrom.remove(id); loot.attempts.remove(id); loot.retryAt.remove(id);
            given.add(item.blockPosition());
        }
        if (given.isEmpty()) return;
        loot.pause();
        loot.owner.recovery.cancelTowards(given);
        loot.owner.autonomy().report("Не получается достать часть вещей, оставляю их лежать.");
        dev.aicompanion.CompanionDiagnostics.event(loot.owner.diagnosticTrace(), "pickup_given_up", "entity", loot.owner.getUUID());
    }

    static boolean hasPending(CompanionLoot loot) {
        if (!(loot.owner.level() instanceof ServerLevel level)) return false;
        if (loot.collecting && level.getGameTime() <= loot.rescanUntil) loot.discoverSurvivors(level);
        loot.pending.removeIf(id -> loot.gone(level, id));
        return waits(loot, level, loot.pending);
    }

    private static boolean waits(CompanionLoot loot, ServerLevel level, java.util.Collection<UUID> ids) {
        return ids.stream().anyMatch(id -> !(level.getEntity(id) instanceof ItemEntity item)
                || loot.owner.canStoreDrops(List.of(item.getItem().copyWithCount(1)))
                && (loot.chaseable(level, id) || !loot.unreachable.contains(id) && loot.shunned.getOrDefault(id, 0L) <= level.getGameTime() && loot.settling(level, id, item)));
    }

    /** Something to go for now, and nothing against it. */
    static boolean chases(CompanionLoot loot) {
        if (!loot.canChase() || !(loot.owner.level() instanceof ServerLevel level)) return false;
        for (UUID id : loot.pending) if (loot.chaseable(level, id)) return true;
        return false;
    }

    static boolean isLoose(CompanionLoot loot, ItemEntity item) {
        return item.getTarget() == null && !loot.pending.contains(item.getUUID()) && item.getOwner() != loot.owner
                && !item.getPersistentData().hasUUID(HARVESTER) && !item.getPersistentData().getBoolean(CompanionBag.JUNK)
                && !item.getPersistentData().getBoolean(CompanionPickUp.LEFT)
                && !(loot.owner.autonomy.chopHelp.helping() && item.getItem().is(ItemTags.LOGS));
    }

    /**
     * The trip ended by a retreat and the plug of it still stands over his stairs: a drop of his below the plug is left lying, whatever it is.
     */
    static boolean behindThePlug(CompanionLoot loot, ItemEntity item) {
        return !loot.owner.work.expedition.active() && underPlug(loot, item);
    }

    private static boolean underPlug(CompanionLoot loot, ItemEntity item) {
        if (!CompanionExpeditionRetreat.shutOut(loot.owner, item.blockPosition())) return false;
        CompoundTag data = item.getPersistentData();
        return !data.hasUUID(CompanionBag.BELONGINGS) && !data.hasUUID(CompanionBag.BELONGINGS_SPOT) && !data.getBoolean(CompanionPlayersThings.MARK);
    }

    static int collected(CompanionLoot loot, String action) {
        return switch (action) {
            case "gather_wood" -> loot.collectedLogs();
            case "gather_stone" -> loot.collectedStone();
            case "gather_dirt" -> loot.collectedSoil();
            case "gather_loose" -> loot.collectedLoose();
            default -> -1;
        };
    }
}
