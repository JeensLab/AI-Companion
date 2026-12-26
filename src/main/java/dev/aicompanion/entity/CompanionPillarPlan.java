package dev.aicompanion.entity;

import static dev.aicompanion.entity.CompanionPillar.*;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The planning of a column: the feet it may stand at, the steps it asks, the cells it must be clear through, the soil it takes.
 * Split from the climb itself so both stay within the size budget; the climb calls it and keeps the state it moves.
 */
public final class CompanionPillarPlan {
    private CompanionPillarPlan() { }

    /**
     * How far below his feet a column's foot may be planned: the way's own span, so a foot on the ground under a column he
     * already stands on is found (the owner, 27.11: an ore twenty-three across and four up was refused as «no column he can walk
     * to» because every foot searched was within two of his feet, and every ground foot was four below them).
     */
    static int feetBelow(CompanionPillar pillar) { return pillar.waySpan() + 2; }

    /**
     * The cells a short column could be built from to reach this block: ground under the crown, room over the feet for the
     * body and the supports, and at least one step up — a cell he is already within a swing from is no column's cell — no more
     * than his soil and {@link #LEAF_SUPPORTS} allow. Empty when he cannot build up to it: no soil in the bag, a ceiling over
     * the column, or a crown too high for a short column.
     */
    static Set<BlockPos> buildCells(CompanionPillar pillar, BlockPos block) { return CompanionPillarPlan.buildCells(pillar, block, CompanionPillarPlan.soilCount(pillar)); }

    /**
     * The longest column this block asks of him, in steps of soil: the most steps among the cells a column could stand at, so
     * the soil gathered for it is enough for whichever of them he raises. 0 when no column reaches it at all.
     */
    static int columnSteps(CompanionPillar pillar, BlockPos block) {
        int longest = 0;
        for (int steps : CompanionPillarPlan.columns(pillar, block, LEAF_SUPPORTS).values()) longest = Math.max(longest, steps);
        return longest;
    }

    /**
     * Whether a column can stand at this cell: its floor's top is the cell's own bottom (the ground, a stair's top, a path), so
     * the first support goes into the cell he stands in and one jump puts him on it. A bottom slab's top is half a cell up, and
     * the support would stand half a cell over his feet: a jump of one and a half blocks, which he does not make.
     */
    static boolean footForColumn(CompanionPillar pillar, BlockPos foot) {
        return CompanionMiningNavigation.standsAtCellBottom(pillar.owner, foot) || CompanionPillarPlan.ownStep(pillar, foot);
    }

    /**
     * A foot cell that holds one of his own blocks — a support of the column he stands on, a cell of his floor, a block he set down:
     * the column's first step is already there, so the cell is a foot like the ground under it is (the owner, 27.11: the feet under
     * his own column were refused, and the way gave up on the ore over them).
     */
    static boolean ownStep(CompanionPillar pillar, BlockPos foot) {
        if (!(pillar.owner.level() instanceof ServerLevel level)) return false;
        return CompanionPillarPlan.ownWork(pillar, level, foot, level.getBlockState(foot));
    }

    /**
     * The feet a column to this block could stand at, each with the steps it asks, at most {@code limit}: the same feet the climb
     * itself plans from (beside the block, within the way's own span, ground under them and the column clear through), so a caller
     * may walk to them and answer with the steps of the foot it really comes to.
     */
    static java.util.Map<BlockPos, Integer> feetFor(CompanionPillar pillar, BlockPos block, int limit) {
        java.util.Map<BlockPos, Integer> cells = new java.util.LinkedHashMap<>();
        if (!(pillar.owner.level() instanceof ServerLevel level) || !level.hasChunkAt(block)) return cells;
        BlockPos origin = pillar.owner.blockPosition();
        // The feet are searched down the whole span a column may stand below him, not only beside his own level: standing on a
        // column of four, every foot on the ground is four below his feet, and the way was refused for want of them.
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int dy = -CompanionPillarPlan.feetBelow(pillar); dy <= 2; dy++) {
            BlockPos feet = new BlockPos(block.getX() + dx, origin.getY() + dy, block.getZ() + dz);
            if (feet.distSqr(origin) > (double) pillar.waySpan() * pillar.waySpan() || !CompanionPillarPlan.footForColumn(pillar, feet)) continue;
            int steps = CompanionPillarPlan.requiredSteps(pillar, block, feet);
            boolean keepLeaves = CompanionPillarPlan.keepsLeaves(level, block);
            boolean keepVines = CompanionPillarPlan.keepsVines(level, block);
            if (steps <= 0 || steps > limit || !CompanionPillarPlan.columnClearable(pillar, level, feet, steps, keepLeaves, keepVines)) continue;
            cells.put(feet.immutable(), steps);
        }
        return cells;
    }

    /**
     * The fewest steps of a column whose foot he can walk to reaches this block, at most {@code limit}: the same feet the climb
     * itself plans from (beside the block, level with him, within the way's own span), so the answer is no promise the climb
     * cannot keep. 0 when no such column reaches it.
     */
    static int leastStepsNear(CompanionPillar pillar, BlockPos block, int limit) {
        return CompanionPillarPlan.feetFor(pillar, block, limit).values().stream().mapToInt(Integer::intValue).min().orElse(0);
    }

    /**
     * The fewest steps of a column to a drop's cell, at most {@code limit}: a drop is taken from a cell his body touches it
     * from, so the feet end level with the cell and the foot may stand anywhere under it within the way's own span. 0 when
     * no column reaches it.
     */
    static int leastStepsNearCell(CompanionPillar pillar, BlockPos cell, int limit) {
        if (!(pillar.owner.level() instanceof ServerLevel level) || !level.hasChunkAt(cell)) return 0;
        BlockPos origin = pillar.owner.blockPosition();
        int least = 0;
        for (var column : CompanionPillarPlan.columnsForCell(pillar, cell, Math.clamp(limit, 1, pillar.waySpan())).entrySet()) {
            if (column.getKey().distSqr(origin) > (double) pillar.waySpan() * pillar.waySpan()) continue;
            if (least == 0 || column.getValue() < least) least = column.getValue();
        }
        return least;
    }

    /** The steps a column from these feet asks to reach the block — or, for a drop's cell, to stand level with it and touch it. */
    static int stepsTo(CompanionPillar pillar, BlockPos targetPos, BlockPos footCell) { return pillar.cellWay ? CompanionPillarPlan.stepsToCell(pillar, targetPos, footCell) : CompanionPillarPlan.requiredSteps(pillar, targetPos, footCell); }

    /**
     * The steps of a column from these feet to a drop's cell: the feet level with the cell, at most one across from it, so the
     * body touches the drop there. -1 when the feet are too far to the side or above the cell.
     */
    static int stepsToCell(CompanionPillar pillar, BlockPos cell, BlockPos footCell) {
        if (Math.abs(cell.getX() - footCell.getX()) > 1 || Math.abs(cell.getZ() - footCell.getZ()) > 1) return -1;
        int steps = cell.getY() - footCell.getY();
        return steps < 0 ? -1 : steps;
    }

    /** Whether a swing from where he stands reaches the block — or his body the drop's cell. */
    static boolean reached(CompanionPillar pillar, BlockPos targetPos) {
        if (pillar.cellWay) return CompanionMiningNavigation.touchesCell(pillar.owner, pillar.owner.position(), targetPos);
        // A log is chopped from the eyes' reach, as a player chops it (TREE5, #384); any other block from where he stands.
        return (pillar.wood ? pillar.owner.getEyePosition() : pillar.owner.position()).distanceToSqr(targetPos.getCenter()) <= REACH_SQR;
    }

    /** The cells a column to a drop's cell could stand at, each with the steps it asks: ground below, room over it, the reach. */
    static java.util.Map<BlockPos, Integer> columnsForCell(CompanionPillar pillar, BlockPos cell, int limit) {
        java.util.Map<BlockPos, Integer> cells = new java.util.LinkedHashMap<>();
        if (!(pillar.owner.level() instanceof ServerLevel level) || !level.hasChunkAt(cell)) return cells;
        for (int down = 1; down <= limit + 2; down++) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            BlockPos feet = cell.offset(dx, -down, dz);
            if (!CompanionPillarPlan.footForColumn(pillar, feet)) continue;
            int steps = CompanionPillarPlan.stepsToCell(pillar, cell, feet);
            boolean keepLeaves = CompanionPillarPlan.keepsLeaves(level, cell);
            boolean keepVines = CompanionPillarPlan.keepsVines(level, cell);
            if (steps <= 0 || steps > limit || !CompanionPillarPlan.columnClearable(pillar, level, feet, steps, keepLeaves, keepVines)) continue;
            cells.put(feet.immutable(), steps);
        }
        return cells;
    }

    /** The cells a column could stand at to this block, with a way of up to {@code limit} steps and this much soil. */
    static Set<BlockPos> buildCells(CompanionPillar pillar, BlockPos block, int limit, int supply) {
        Set<BlockPos> cells = new HashSet<>();
        for (var column : CompanionPillarPlan.columns(pillar, block, Math.clamp(limit, 1, pillar.waySpan())).entrySet())
            if (column.getValue() > 0 && column.getValue() <= limit && column.getValue() <= supply) cells.add(column.getKey());
        return cells;
    }

    static Set<BlockPos> buildCells(CompanionPillar pillar, BlockPos block, int supply) {
        Set<BlockPos> cells = new HashSet<>();
        for (var column : CompanionPillarPlan.columns(pillar, block, LEAF_SUPPORTS).entrySet())
            if (column.getValue() > 0 && column.getValue() <= LEAF_SUPPORTS && column.getValue() <= supply) cells.add(column.getKey());
        return cells;
    }

    /** The cells a column to this block could stand at, each with the steps it asks: ground below, room over it, the reach. */
    static java.util.Map<BlockPos, Integer> columns(CompanionPillar pillar, BlockPos block, int limit) {
        java.util.Map<BlockPos, Integer> cells = new java.util.LinkedHashMap<>();
        if (!(pillar.owner.level() instanceof ServerLevel level) || !level.hasChunkAt(block)) return cells;
        // The feet may stand as far below the block as a swing from the top of the column reaches: four blocks and the block
        // itself, so a crown nine above the ground is no crown above its own six-step column. Sideways the feet stand within two
        // of the block: from there the top of the column swings to it whatever its offset up to the way's four (PATH7, #105).
        for (int down = 1; down <= limit + 5; down++) for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            BlockPos feet = block.offset(dx, -down, dz);
            if (!CompanionPillarPlan.footForColumn(pillar, feet)) continue;
            int steps = CompanionPillarPlan.requiredSteps(pillar, block, feet);
            boolean keepLeaves = CompanionPillarPlan.keepsLeaves(level, block);
            boolean keepVines = CompanionPillarPlan.keepsVines(level, block);
            if (steps < 0 || steps > limit || !CompanionPillarPlan.columnClearable(pillar, level, feet, steps, keepLeaves, keepVines)) continue;
            cells.put(feet.immutable(), steps);
        }
        return cells;
    }

    static CompanionPillar.Column planColumn(CompanionPillar pillar, ServerLevel level, BlockPos log) {
        // The way is the player's switch («Строить себе путь»): off, no way's column is planned here either, and the block is left.
        // A leaf crown keeps its own short climb: the switch is the way to a block, not the shears' way to a leaf.
        if (pillar.way && !pillar.owner.buildWay()) { pillar.failureReason = "switch off"; return null; }
        int supply = CompanionPillarPlan.soilCount(pillar);
        if (supply == 0) { pillar.failureReason = "Для подъёма не хватает земли в сумке"; return null; }
        if (pillar.cellWay) return CompanionPillarPlan.planCellColumn(pillar, level, log, supply);
        pillar.failureReason = log.getY() + 0.5D - pillar.owner.getY() > pillar.limit + 5.0D
                ? "Верхушка слишком высокая для короткой опоры" : "Не нашёл безопасного места для подъёма";
        BlockPos origin = pillar.owner.blockPosition();
        // A leaf crown's (or a log's) climb is planned as main planned it: the feet two below him and two above, on safe ground,
        // every one asked of the route in this tick, and the best score among those a walk reaches. The plate is cut from that
        // column's top and the shears keep their hand through its descent (the owner, 18.11, 19.11).
        if (!pillar.way) return CompanionPillarPlan.planNearColumn(pillar, level, log, supply);
        // The candidates of one target are kept while they are asked, a few feet a tick: a search is not free, and the feet after
        // the first six are asked at the next tick rather than dropped.
        if (!log.equals(pillar.feetTarget)) {
            List<CompanionPillar.Column> candidates = new ArrayList<>();
            // A way up (PATH7) searches the whole span and trades the feet best first: a block no walk reaches may stand far
            // over the ground under his own column.
            int below = CompanionPillarPlan.feetBelow(pillar);
            double spanSqr = (double) pillar.waySpan() * pillar.waySpan();
            // Directly under the log is allowed: with the trunk chopped away, that is where a hanging crown is reached from.
            // While the trunk still stands, columnClearable rejects that column because the trunk itself is solid.
            boolean keepLeaves = CompanionPillarPlan.keepsLeaves(level, log);
            boolean keepVines = CompanionPillarPlan.keepsVines(level, log);
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
                for (int dy = -below; dy <= 2; dy++) {
                    BlockPos foot = new BlockPos(log.getX() + dx, origin.getY() + dy, log.getZ() + dz);
                    if (foot.distSqr(origin) > spanSqr) continue;
                    // A foot a player walks on is a foot: the ground, a stair, a path (CompanionMiningNavigation.standable).
                    // A way also takes a foot that holds one of his own blocks.
                    if (!CompanionPillarPlan.footForColumn(pillar, foot)) continue;
                    int steps = CompanionPillarPlan.requiredSteps(pillar, log, foot);
                    if (steps > supply && steps <= pillar.limit) pillar.failureReason = "Для подъёма не хватает земли в сумке";
                    if (steps <= 0 || steps > pillar.limit || steps > supply || !CompanionPillarPlan.columnClearable(pillar, level, foot, steps, keepLeaves, keepVines)) continue;
                    if (!level.getEntities(pillar.owner, new AABB(foot).expandTowards(0, steps + 2, 0), CompanionPillar::blocksSupport).isEmpty()) continue;
                    candidates.add(new CompanionPillar.Column(foot.immutable(), null, steps, foot.distSqr(origin) + steps * 4.0D + dx * dx + dz * dz));
                }
            }
            candidates.sort(java.util.Comparator.comparingDouble(CompanionPillar.Column::score));
            pillar.feetTarget = log.immutable(); pillar.feet = candidates; pillar.feetAsked = 0;
        }
        return CompanionPillarPlan.nextFoot(pillar, level, log);
    }

    /**
     * The column of a crown or a log, as main's own climb planned it: every foot about the block asked of the route in one tick,
     * the best score among those a walk reaches. Kept apart from the way's own trade of the feet so a crown's choice is main's.
     */
    static CompanionPillar.Column planNearColumn(CompanionPillar pillar, ServerLevel level, BlockPos log, int supply) {
        CompanionPillar.Column best = null;
        BlockPos origin = pillar.owner.blockPosition();
        boolean keepLeaves = CompanionPillarPlan.keepsLeaves(level, log);
        boolean keepVines = CompanionPillarPlan.keepsVines(level, log);
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            for (int dy = -2; dy <= 2; dy++) {
                BlockPos foot = new BlockPos(log.getX() + dx, origin.getY() + dy, log.getZ() + dz);
                if (foot.distSqr(origin) > 100.0D || !CompanionPillarPlan.safeFoundation(level, foot.below())) continue;
                int steps = CompanionPillarPlan.requiredSteps(pillar, log, foot);
                if (steps > supply && steps <= pillar.limit) pillar.failureReason = "Для подъёма не хватает земли в сумке";
                if (steps <= 0 || steps > pillar.limit || steps > supply || !CompanionPillarPlan.columnClearable(pillar, level, foot, steps, keepLeaves, keepVines)) continue;
                if (!level.getEntities(pillar.owner, new AABB(foot).expandTowards(0, steps + 2, 0), CompanionPillar::blocksSupport).isEmpty()) continue;
                Path path = foot.equals(pillar.owner.blockPosition()) ? null : pillar.owner.work.route.toCells(Set.of(foot));
                // A foot he already stands on needs no search: he is there, and a search that cannot answer must not refuse it.
                if (path == null && !foot.equals(pillar.owner.blockPosition())) continue;
                double score = foot.distSqr(origin) + steps * 4.0D + dx * dx + dz * dz;
                if (best == null || score < best.score()) best = new CompanionPillar.Column(foot.immutable(), path, steps, score);
            }
        }
        return best;
    }

    /**
     * The next foot of this column, asked of the route: the candidates best first, and a foot no walk reaches is passed over for
     * the next one. Null when none of them is reached — or when this tick's search cells went elsewhere, which is no answer at
     * all ({@link #footUnknown}).
     */
    static CompanionPillar.Column nextFoot(CompanionPillar pillar, ServerLevel level, BlockPos targetPos) {
        pillar.footUnknown = false;
        // In the air the navigation can return no path before a search has even begun: that is not "no way to this foot".
        // Keep the candidate, say the answer is not known yet, and ask again when the navigation can search (the jump).
        if (!(pillar.owner.getNavigation() instanceof CompanionNavigation nav) || !nav.canSearch()) {
            pillar.footUnknown = true;
            return null;
        }
        for (int asked = 0; asked < FEET_TRIES && pillar.feetAsked < pillar.feet.size(); asked++) {
            CompanionPillar.Column candidate = pillar.feet.get(pillar.feetAsked);
            // A foot he already stands on is no search: he is there, and the way starts from it without a route.
            if (candidate.feet().equals(pillar.owner.blockPosition())) {
                pillar.feetAsked++;
                return new CompanionPillar.Column(candidate.feet(), null, candidate.steps(), candidate.score());
            }
            int busy = pillar.owner.work.route.busyAnswers();
            int notSearched = pillar.owner.work.route.notSearchedAnswers();
            Path path = pillar.owner.work.route.toCells(Set.of(candidate.feet()));
            if (path == null) {
                // A foot the route could not answer for this tick (the cells went elsewhere, no search came about — he is in a
                // jump, in a one-cell chimney) is no foot refused: it is asked again next tick, as the column's own planning does.
                if (pillar.owner.work.route.busyAnswers() != busy || pillar.owner.work.route.notSearchedAnswers() != notSearched) {
                    pillar.footUnknown = true; return null;
                }
                CompanionPillarPlan.sayFoot(pillar, targetPos, candidate.feet(), "к опоре не пройти");
                pillar.feetAsked++;
                continue;
            }
            pillar.feetAsked++;
            return new CompanionPillar.Column(candidate.feet(), path, candidate.steps(), candidate.score());
        }
        // This tick's share of the searches is spent: the feet after these are asked at the next tick, not dropped.
        if (pillar.feetAsked < pillar.feet.size()) pillar.footUnknown = true;
        return null;
    }

    /** One line per foot refused: which cell was tried, why it was no good, and that another is asked. */
    static void sayFoot(CompanionPillar pillar, BlockPos targetPos, BlockPos foot, String why) {
        dev.aicompanion.CompanionDiagnostics.say(pillar.owner.diagnosticTrace(), "way_foot",
                "опора " + foot.toShortString() + " к " + targetPos.toShortString() + " не годится: " + why + "; пробую следующую",
                "entity", pillar.owner.getUUID(), "targetPos", targetPos.toShortString(), "foot", foot.toShortString(), "why", why,
                "asked", pillar.feetAsked, "candidates", pillar.feet.size());
    }

    /**
     * The foot the column planned at is no good — no walk to it, no room over it, no foundation under its first support: the next
     * foot about the block is asked, and only when every one of them has failed is the column given up with the real reason.
     * While a support already stands the foot is settled, and the failure is the column's own.
     */
    static CompanionPillar.Outcome footFailed(CompanionPillar pillar, ServerLevel level, BlockPos block, String why) {
        if (!pillar.supports.isEmpty()) return pillar.fail(why);
        if (pillar.base != null) CompanionPillarPlan.sayFoot(pillar, block, pillar.base, why);
        pillar.owner.getNavigation().stop();
        pillar.approach = null; pillar.jumpCell = null; pillar.cooldown = 0;
        CompanionPillar.Column next = CompanionPillarPlan.nextFoot(pillar, level, block);
        if (next == null) return pillar.footUnknown ? CompanionPillar.Outcome.WORKING : pillar.fail(why);
        pillar.base = next.feet(); pillar.approach = next.path(); pillar.resetWatchdog(block);
        return CompanionPillar.Outcome.WORKING;
    }

    /**
     * The column a drop's cell asks of him: a foot on the ground under the cell, at most one across from it, and the steps that
     * put his feet level with it (the top support one below, or beside it where that cell's floor is the drop's own block).
     * Only the nearest few feet are asked of the route: each answer is a whole search, and fifty of them in one tick is a
     * second of a stalled server (the host was seven seconds behind on the first run of this way).
     */
    static CompanionPillar.Column planCellColumn(CompanionPillar pillar, ServerLevel level, BlockPos cell, int supply) {
        // The feet of one target are planned once: the reason found then — no soil for the steps, or no foot at all — is the
        // reason the refusal must give on every later tick too, not the blank default of a search that is not run again.
        boolean fresh = !cell.equals(pillar.feetTarget);
        if (fresh) pillar.cellWayNoSoil = false;
        pillar.failureReason = cell.getY() - pillar.owner.getY() > pillar.limit + 5 ? "Слишком высоко для короткой опоры"
                : pillar.cellWayNoSoil ? "Для подъёма не хватает земли в сумке" : "Не нашёл безопасного места для подъёма";
        BlockPos origin = pillar.owner.blockPosition();
        if (fresh) {
            List<CompanionPillar.Column> candidates = new ArrayList<>();
            for (var entry : CompanionPillarPlan.columnsForCell(pillar, cell, pillar.limit).entrySet()) {
                if (entry.getValue() > supply) {
                    if (entry.getValue() <= pillar.limit) { pillar.failureReason = "Для подъёма не хватает земли в сумке"; pillar.cellWayNoSoil = true; }
                    continue;
                }
                if (entry.getKey().distSqr(origin) > (double) pillar.waySpan() * pillar.waySpan()) continue;
                if (!level.getEntities(pillar.owner, new AABB(entry.getKey()).expandTowards(0, entry.getValue() + 2, 0), CompanionPillar::blocksSupport).isEmpty()) continue;
                candidates.add(new CompanionPillar.Column(entry.getKey(), null, entry.getValue(), entry.getValue() + entry.getKey().distSqr(origin)));
            }
            candidates.sort(java.util.Comparator.comparingDouble(CompanionPillar.Column::score));
            pillar.feetTarget = cell.immutable(); pillar.feet = candidates; pillar.feetAsked = 0;
        }
        return CompanionPillarPlan.nextFoot(pillar, level, cell);
    }

    static int requiredSteps(CompanionPillar pillar, BlockPos log, BlockPos footCell) {
        double dx = log.getX() - footCell.getX();
        double dz = log.getZ() - footCell.getZ();
        double horizontal = dx * dx + dz * dz;
        // The top of the column stands within a swing of the block: the feet are within two across of it, so the top of the
        // column reaches the block's middle, half a block over its cell.
        if (horizontal > 8.0D) return -1;
        double vertical = Math.sqrt(REACH_SQR - horizontal);
        // A log's column is sized from the eyes' reach, as the chop itself is (TREE5, #384); any other block from the feet.
        int steps = Math.max(0, (int) Math.ceil(log.getY() + 0.5D - footCell.getY() - (pillar.wood ? pillar.owner.getEyeHeight() : 0) - vertical));
        // A step rounded up may leave the top over the block: what the top (the eyes, for a log) does not reach is no column.
        double over = log.getY() + 0.5D - (footCell.getY() + steps + (pillar.wood ? pillar.owner.getEyeHeight() : 0));
        return horizontal + over * over <= REACH_SQR ? steps : -1;
    }

    /**
     * Whether a solid cell is his own work — a block he set down, a support of a column, a cell of a floor: it is no obstruction
     * for a way, it is his own soil and comes back when the column or the floor is taken down (the owner, 27.11: the feet under
     * his own column were refused as «над опорой не хватает свободного места»).
     */
    static boolean ownWork(CompanionPillar pillar, ServerLevel level, BlockPos pos, BlockState state) {
        if (state.getCollisionShape(level, pos).isEmpty()) return false;
        if (!pillar.owner.placedByMe(pos)) return false;
        return CompanionQuarry.soil(state) || state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.BASE_STONE_NETHER);
    }

    static boolean columnClearable(CompanionPillar pillar, ServerLevel level, BlockPos footCell, int steps, boolean keepPlayerLeaves, boolean keepVines) {
        for (int dy = 0; dy <= steps + 2; dy++) {
            BlockPos pos = footCell.above(dy);
            if (!level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos)
                    || !level.getFluidState(pos).isEmpty()) return false;
            BlockState state = level.getBlockState(pos);
            // A leaf the player set down is no obstacle to a way that may clear leaves — a leaf order cuts them anyway.
            // Every other path leaves it whole and looks for a free neighbouring foot (the review, 408).
            if (keepPlayerLeaves && CompanionPillarPlan.playerLeaf(state)) return false;
            // A vine is climbable and hangs from its block: no automatic column takes it, a free neighbouring foot stays free (the review, 408).
            if (keepVines && state.is(Blocks.VINE)) return false;
            // Foliage in the column's own cells is taken as it rises; his own blocks are taken back the same way. A solid block of
            // any other kind — the player's, or a natural ceiling — stands in the way for good, and the refusal says so.
            if (CompanionPillarPlan.isFoliage(state)) continue;
            if (!state.getCollisionShape(level, pos).isEmpty()) { if (!CompanionPillarPlan.ownWork(pillar, level, pos, state)) return false; }
            // A support takes the cell of what gives way (grass, a fern, thin snow: clearJumpSpace), not of a flower, a sapling or a torch.
            else if (dy < steps && !state.isAir() && !state.canBeReplaced()) return false;
        }
        return true;
    }

    static boolean safeFoundation(ServerLevel level, BlockPos pos) {
        return level.hasChunkAt(pos) && level.getWorldBorder().isWithinBounds(pos)
                && level.getFluidState(pos).isEmpty()
                && level.getBlockState(pos).isFaceSturdy(level, pos, Direction.UP);
    }

    static boolean clearJumpSpace(CompanionPillar pillar, ServerLevel level, BlockPos footCell, BlockPos target) {
        boolean protectLeaves = CompanionPillarPlan.keepsLeaves(level, target);
        boolean protectVines = CompanionPillarPlan.keepsVines(level, target);
        // The body stands in the two cells above the support; the third cell above it is no part of the jump.
        for (int dy = 0; dy <= 2; dy++) {
            BlockPos pos = footCell.above(dy);
            if (!level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos)
                    || !level.getFluidState(pos).isEmpty()) return false;
            BlockState state = level.getBlockState(pos);
            if (CompanionPillarPlan.isFoliage(state) || CompanionPillarPlan.inTheWay(pillar, level, pos, state)) {
                if (protectLeaves && CompanionPillarPlan.playerLeaf(state)) return false;
                if (protectVines && state.is(Blocks.VINE)) return false;
                if (pillar.cooldown > 0) return true;
                pillar.owner.selectToolForBlock(state);
                if (!pillar.breaking.tick(level, pos)) return true;
                if (!CompanionPillarPlan.breakAndStore(pillar, level, pos, state)) return false;
                pillar.breaking.reset();
                pillar.cooldown = 4;
                return true;
            }
            if (!state.getCollisionShape(level, pos).isEmpty()) return false;
            if (dy == 0 && !state.isAir()) {
                if (!state.canBeReplaced()) return false;
                // Grass, a fern or thin snow in the support's own cell comes out first, as for a stand (CompanionPillar.tickUp).
                pillar.owner.swing(InteractionHand.MAIN_HAND);
                level.destroyBlock(pos, true, pillar.owner);
                return true;
            }
        }
        return true;
    }

    /**
     * Whether the block in the way of the column is one he may take: soil, stone, ore or netherrack, its drop in his hand — and his
     * own blocks, set down by him and taken back (a support of a column, a cell of his floor). A wall or a floor the player built is
     * never broken — the way is walked round it (idea PATH7, #105: «убирает мешающий блок», но чужую постройку не ломает).
     */
    static boolean inTheWay(CompanionPillar pillar, ServerLevel level, BlockPos pos, BlockState state) {
        if (state.getCollisionShape(level, pos).isEmpty()) return false;
        if (CompanionPillarPlan.ownWork(pillar, level, pos, state)) return CompanionPillarPlan.toolForIt(pillar, state);
        // A natural block the player set down after the climb began is his: keep it and pick another foot or give the climb up (the review, 408).
        if (CompanionPillarPlan.playerNatural(pillar, level, pos)) return false;
        if (!(CompanionQuarry.soil(state) || state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.BASE_STONE_NETHER))) return false;
        return !CompanionPicking.kept(pillar.owner, level).test(pos) && CompanionPillarPlan.toolForIt(pillar, state);
    }

    /** Whether a tool of his (in hand or in the bag) makes this block drop: a stone cell is no way without a pickaxe. */
    static boolean toolForIt(CompanionPillar pillar, BlockState state) {
        if (!state.requiresCorrectToolForDrops()) return true;
        if (pillar.owner.getMainHandItem().isCorrectToolForDrops(state) || pillar.owner.getOffhandItem().isCorrectToolForDrops(state)) return true;
        for (int slot = 0; slot < pillar.owner.getContainerSize(); slot++) if (pillar.owner.getItem(slot).isCorrectToolForDrops(state)) return true;
        return false;
    }

    /** The overhead log that blocks the next jump, if a normal swing from where Oleg stands reaches it. */
    static BlockPos reachableLogAbove(CompanionPillar pillar, ServerLevel level, BlockPos footCell) {
        for (int dy = 1; dy <= 3; dy++) {
            BlockPos pos = footCell.above(dy);
            BlockState state = level.getBlockState(pos);
            // A branch is chopped from the eyes' reach, as the trunk is (TREE5, #384).
            if (state.is(BlockTags.LOGS)) return pillar.owner.getEyePosition().distanceToSqr(pos.getCenter()) <= REACH_SQR ? pos.immutable() : null;
            if (!state.getCollisionShape(level, pos).isEmpty() && !CompanionPillarPlan.isFoliage(state)) return null;
        }
        return null;
    }

    static boolean jumpSpaceClear(CompanionPillar pillar, ServerLevel level, BlockPos footCell) {
        for (int dy = 0; dy <= 2; dy++) {
            BlockPos pos = footCell.above(dy);
            BlockState state = level.getBlockState(pos);
            if (CompanionPillarPlan.isFoliage(state) || !state.getCollisionShape(level, pos).isEmpty() || dy == 0 && !state.isAir()) return false;
        }
        return true;
    }

    static boolean playerNatural(CompanionPillar pillar, ServerLevel level, BlockPos pos) {
        return pillar.owner.getOwnerId() != null
                && CompanionPlayerBuilds.get(level.getServer()).placedNatural(pillar.owner.getOwnerId(), level).test(pos);
    }

    /** Remember a support the companion has just placed as his own, clearing any older player block mark in that cell. */
    public static void rememberSupport(CompanionPillar pillar, ServerLevel level, BlockPos pos) {
        pillar.owner.rememberPlaced(pos);
        if (pillar.owner.getOwnerId() != null) {
            CompanionPlayerBuilds builds = CompanionPlayerBuilds.get(level.getServer());
            builds.forgetSupport(pillar.owner.getOwnerId(), level, pos);
            builds.pinSupport(pillar.owner.getOwnerId(), level, pos);
        }
    }

    /** Drop the top support now gone, releasing its pinned cell from the player's build history. */
    static void popSupport(CompanionPillar pillar) {
        if (pillar.supports.isEmpty()) return;
        BlockPos pos = pillar.supports.removeLast().pos();
        if (pillar.owner.getOwnerId() != null && pillar.owner.level() instanceof ServerLevel level)
            CompanionPlayerBuilds.get(level.getServer()).unpinSupport(pillar.owner.getOwnerId(), level, pos);
    }

    /** Drop every active support, releasing all their pinned cells. */
    static void clearSupports(CompanionPillar pillar) {
        if (pillar.owner.getOwnerId() != null && pillar.owner.level() instanceof ServerLevel level) {
            CompanionPlayerBuilds builds = CompanionPlayerBuilds.get(level.getServer());
            for (CompanionPillar.Support support : pillar.supports)
                builds.unpinSupport(pillar.owner.getOwnerId(), level, support.pos());
        }
        pillar.supports.clear();
    }

    /** Restore one saved support and pin its cell so a later player replacement cannot be evicted before cleanup. */
    static void addLoadedSupport(CompanionPillar pillar, CompanionPillar.Support support) {
        pillar.supports.add(support);
        if (pillar.owner.getOwnerId() != null && pillar.owner.level() instanceof ServerLevel level)
            CompanionPlayerBuilds.get(level.getServer()).pinSupport(pillar.owner.getOwnerId(), level, support.pos());
    }

    /** Release pins left by columns the saved pillar no longer carries. */
    static void reconcilePinned(CompanionPillar pillar) {
        if (pillar.owner.getOwnerId() == null || !(pillar.owner.level() instanceof ServerLevel level)) return;
        var active = new java.util.HashSet<Long>();
        for (CompanionPillar.Support support : pillar.supports) active.add(support.pos().asLong());
        CompanionPlayerBuilds.get(level.getServer()).reconcilePinned(pillar.owner.getOwnerId(), level, active);
    }

    /** Whatever natural block or stone the player has actually set at this cell: a support found so on load is his. */
    static boolean laidByPlayer(CompanionPillar pillar, ServerLevel level, BlockPos pos) {
        if (pillar.owner.getOwnerId() == null) return false;
        var builds = CompanionPlayerBuilds.get(level.getServer());
        return builds.placedNatural(pillar.owner.getOwnerId(), level).test(pos)
                || builds.placedStone(pillar.owner.getOwnerId(), level).test(pos);
    }

    static boolean keepsLeaves(ServerLevel level, BlockPos target) {
        return target == null || !level.getBlockState(target).is(BlockTags.LEAVES);
    }

    static boolean keepsVines(ServerLevel level, BlockPos target) {
        return target == null || !level.getBlockState(target).is(Blocks.VINE);
    }

    static boolean isFoliage(BlockState state) {
        return state.is(BlockTags.LEAVES) || state.is(Blocks.VINE);
    }

    /** A leaf that does not fade: set down by a player, his hedge or roof, and still a leaf a shears gives. */
    static boolean playerLeaf(BlockState state) {
        return state.is(BlockTags.LEAVES) && state.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.PERSISTENT)
                && state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.PERSISTENT);
    }

    static int soilCount(CompanionPillar pillar) {
        int count = CompanionPillarPlan.isSoil(pillar, pillar.owner.getMainHandItem()) ? pillar.owner.getMainHandItem().getCount() : 0;
        if (CompanionPillarPlan.isSoil(pillar, pillar.owner.getOffhandItem())) count += pillar.owner.getOffhandItem().getCount();
        for (int slot = 0; slot < pillar.owner.getContainerSize(); slot++) {
            ItemStack stack = pillar.owner.getItem(slot);
            if (CompanionPillarPlan.isSoil(pillar, stack)) count += stack.getCount();
        }
        return count;
    }

    static boolean prepareSoil(CompanionPillar pillar) {
        if (CompanionPillarPlan.isSoil(pillar, pillar.owner.getMainHandItem())) return true;
        for (int slot = 0; slot < pillar.owner.getContainerSize(); slot++) {
            ItemStack stack = pillar.owner.getItem(slot);
            if (CompanionPillarPlan.isSoil(pillar, stack)) {
                pillar.owner.equipForSupport(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
                return CompanionPillarPlan.isSoil(pillar, pillar.owner.getMainHandItem());
            }
        }
        if (CompanionPillarPlan.isSoil(pillar, pillar.owner.getOffhandItem())) {
            String item = BuiltInRegistries.ITEM.getKey(pillar.owner.getOffhandItem().getItem()).toString();
            pillar.owner.unequipForSupport("offhand");
            pillar.owner.equipForSupport(item);
        }
        return CompanionPillarPlan.isSoil(pillar, pillar.owner.getMainHandItem());
    }

    /** Stone goes under his feet only with a pickaxe at hand: broken by hand it would drop nothing, and the support would be lost. */
    static boolean isSoil(CompanionPillar pillar, ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof BlockItem item && CompanionPillarPlan.isSoilBlock(item.getBlock())
                && (item.getBlock() == Blocks.DIRT || item.getBlock() == Blocks.COARSE_DIRT || item.getBlock() == Blocks.ROOTED_DIRT || CompanionPillarPlan.hasPickaxe(pillar));
    }

    static boolean hasPickaxe(CompanionPillar pillar) {
        if (pillar.owner.getMainHandItem().is(net.minecraft.tags.ItemTags.PICKAXES)) return true;
        for (int slot = 0; slot < pillar.owner.getContainerSize(); slot++) if (pillar.owner.getItem(slot).is(net.minecraft.tags.ItemTags.PICKAXES)) return true;
        return false;
    }

    static boolean isSoilBlock(Block block) {
        // Not planks, logs, gravel or sand: those are worth more in the bag than under his feet (skyblock probe 15.11).
        return block == Blocks.DIRT || block == Blocks.COARSE_DIRT || block == Blocks.ROOTED_DIRT
                || block == Blocks.COBBLESTONE || block == Blocks.COBBLED_DEEPSLATE || block == Blocks.NETHERRACK;
    }

    /** Whether the tool in his hand makes this block drop: a stone support broken without a pickaxe would be lost. */
    static boolean canDrop(CompanionPillar pillar, BlockState state) {
        return !state.requiresCorrectToolForDrops() || pillar.owner.getMainHandItem().isCorrectToolForDrops(state);
    }

    static boolean breakAndStore(CompanionPillar pillar, ServerLevel level, BlockPos pos, BlockState state) {
        if (!level.hasChunkAt(pos) || level.getBlockState(pos) != state) return false;
        pillar.owner.takeToolForBlock(state);
        if (!CompanionPillarPlan.canDrop(pillar, state)) { pillar.owner.putToolAway(); return false; }
        ItemStack tool = pillar.owner.getMainHandItem();
        var drops = CompanionTools.drops(state, level, pos, level.getBlockEntity(pos), pillar.owner, tool);
        if (!level.destroyBlock(pos, false, pillar.owner, 512)) { pillar.owner.putToolAway(); return false; }
        CompanionTools.wearOnBreak(tool, level, state, pos, pillar.owner);
        pillar.owner.swing(InteractionHand.MAIN_HAND);
        pillar.owner.dropHarvest(pos, drops);
        // A gather whose tool is kept gets it back into his hand after the support's own tool; the hand the gather replaced
        // still waits for the end of the gather (CompanionWork.cancel).
        if (pillar.keptHand == null || pillar.keptHand.isEmpty()) pillar.owner.putToolAway();
        else pillar.owner.equipForSupport(BuiltInRegistries.ITEM.getKey(pillar.keptHand.getItem()).toString());
        return true;
    }

    static boolean anotherEntityDependsOn(CompanionPillar pillar, ServerLevel level, BlockPos pos) {
        AABB above = new AABB(pos).move(0, 1, 0).inflate(0.01D, 0.15D, 0.01D);
        for (Entity entity : level.getEntities(pillar.owner, above, CompanionPillar::blocksSupport)) {
            double feet = entity.getBoundingBox().minY;
            if (feet >= pos.getY() + 0.85D && feet <= pos.getY() + 1.3D
                    && CompanionPillarPlan.overlapsColumn(entity.getBoundingBox(), pos)) return true;
        }
        return false;
    }

    static boolean overlapsColumn(AABB box, BlockPos pos) {
        return box.maxX > pos.getX() && box.minX < pos.getX() + 1
                && box.maxZ > pos.getZ() && box.minZ < pos.getZ() + 1;
    }

    static boolean blocksSupport(Entity entity) {
        return entity.isAlive() && (entity instanceof LivingEntity || entity.canBeCollidedWith());
    }

    /**
     * Safe stands beside the column for walking down to a support that a borrowed block hides from the top of the
     * column. Visibility of that support is checked only after arriving: a straight stair still hides it from its upper
     * steps, while the lower step sees it (review, 408).
     */
    static Set<BlockPos> supportStands(CompanionPillar pillar, BlockPos support, Set<BlockPos> tried) {
        Set<BlockPos> cells = new HashSet<>();
        for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) for (int dy = -4; dy <= 1; dy++) {
            BlockPos cell = support.offset(dx, dy, dz);
            if (cell.equals(pillar.owner.blockPosition()) || tried.contains(cell)
                    || !CompanionMiningNavigation.standable(pillar.owner, cell)) continue;
            double feet = CompanionMiningNavigation.standHeight(pillar.owner, cell);
            if (feet > support.getY() + 0.1D) continue;
            Vec3 eye = new Vec3(cell.getX() + 0.5D, feet + pillar.owner.getEyeHeight(), cell.getZ() + 0.5D);
            if (eye.distanceToSqr(support.getCenter()) <= REACH_SQR) cells.add(cell.immutable());
        }
        return cells;
    }

    static int findLandingY(CompanionPillar pillar, ServerLevel level, BlockPos first) {
        for (int below = 0; below <= 2; below++) {
            BlockPos pos = first.below(below);
            if (!level.hasChunkAt(pos) || !level.getFluidState(pos).isEmpty()) return Integer.MIN_VALUE;
            if (level.getBlockState(pos).isFaceSturdy(level, pos, Direction.UP)) return pos.getY() + 1;
        }
        return Integer.MIN_VALUE;
    }

    static double horizontalDistanceSqr(CompanionPillar pillar, BlockPos pos) {
        double dx = pillar.owner.getX() - (pos.getX() + 0.5D);
        double dz = pillar.owner.getZ() - (pos.getZ() + 0.5D);
        return dx * dx + dz * dz;
    }
}
