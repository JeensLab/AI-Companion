package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Telling a player's building from nature (review 22.10, К2: a log cabin was «trees», a cobblestone wall was «stone»).
 * A living crown can reach a wall. Wall blocks or recorded placement protect that timber even when leaves touch it.
 */
final class CompanionBuildings {
    private CompanionBuildings() { }

    /** What a search or a felling order adds when it passed over logs of buildings. Said to the player and the model. */
    static final String BUILT_LEFT = "брёвна построек не разбираю";

    /** How long a verdict of {@link #timber} stands: a search is asked again every tick, a village's houses are not read each time. */
    private static final int VERDICT_TICKS = 100;

    /** The verdicts of one companion, cell by cell, and when and where they were started. */
    private static final class Verdicts {
        final Map<BlockPos, Boolean> built = new HashMap<>();
        ResourceKey<Level> dimension;
        long since, refusedAt = -1;
    }

    private static final Map<UUID, Verdicts> VERDICTS = new LinkedHashMap<>(16, .75F, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<UUID, Verdicts> eldest) { return size() > 64; }
    };

    /**
     * Whether a cell is a log of a building, for the searches for blocks (gather_block: game log 01.01, a village house taken apart
     * for its posts): woodcutting's verdict, but a log set down is no evidence by itself, since an order for a block by name takes
     * what the player put down ({@link CompanionPickingSearch#keptUnlessOwn}). Reached once for each connected group, only for the
     * cells asked about, and kept for a few seconds. Server thread only.
     */
    static Predicate<BlockPos> timber(ServerLevel level, CompanionEntity owner) { return timber(level, owner, Integer.MAX_VALUE); }

    /** The same, reading no more than {@code groups} groups anew: past that a log not yet judged passes for no building. */
    static Predicate<BlockPos> timber(ServerLevel level, CompanionEntity owner, int groups) {
        int[] left = {groups};
        return pos -> {
            if (!level.getBlockState(pos).is(BlockTags.LOGS)) return false;
            Verdicts verdicts = VERDICTS.computeIfAbsent(owner.getUUID(), id -> new Verdicts());
            long now = level.getGameTime();
            if (verdicts.dimension != level.dimension() || now < verdicts.since || now - verdicts.since > VERDICT_TICKS) {
                verdicts.built.clear(); verdicts.dimension = level.dimension(); verdicts.since = now;
            }
            Boolean known = verdicts.built.get(pos);
            if (known == null) {
                if (left[0]-- <= 0) return false;
                var group = CompanionLogSearch.connected(level, pos, BlockTags.LOGS);
                known = builtLogs(level, owner, group, false) || owner.ownPlacesOnly() && decorated(level, group);
                for (BlockPos log : group) verdicts.built.put(log, known);
                verdicts.built.put(pos.immutable(), known);
            }
            if (known) verdicts.refusedAt = now;
            return known;
        };
    }

    /** Whether a search of this tick passed over a log of a building: what its refusal then says. */
    static boolean refusedTimber(ServerLevel level, CompanionEntity owner) {
        Verdicts verdicts = VERDICTS.get(owner.getUUID());
        return verdicts != null && verdicts.dimension == level.dimension() && verdicts.refusedAt == level.getGameTime();
    }

    /** Blocks nobody finds in the wild next to logs or stone: made at a bench or placed by hand. */
    static boolean crafted(BlockState state) {
        return state.is(BlockTags.PLANKS) || state.is(BlockTags.SLABS) || state.is(BlockTags.STAIRS) || state.is(BlockTags.DOORS)
                || state.is(BlockTags.TRAPDOORS) || state.is(BlockTags.FENCES) || state.is(BlockTags.FENCE_GATES) || state.is(BlockTags.WALLS)
                || state.is(BlockTags.BEDS) || state.is(BlockTags.WOOL) || state.is(BlockTags.WOOL_CARPETS) || state.is(BlockTags.ALL_SIGNS)
                || state.is(BlockTags.STONE_BRICKS) || state.is(net.neoforged.neoforge.common.Tags.Blocks.GLASS_BLOCKS)
                || state.is(net.neoforged.neoforge.common.Tags.Blocks.GLASS_PANES) || state.is(Blocks.BRICKS) || state.is(Blocks.LADDER)
                || state.is(Blocks.TORCH) || state.is(Blocks.WALL_TORCH) || state.is(Blocks.LANTERN) || state.is(Blocks.CRAFTING_TABLE)
                || state.is(Blocks.CHEST) || state.is(Blocks.BARREL) || state.is(Blocks.FURNACE) || state.is(Blocks.SMOOTH_STONE);
    }

    static boolean nearCrafted(ServerLevel level, BlockPos pos) {
        for (Direction side : Direction.values()) {
            BlockPos near = pos.relative(side);
            if (level.hasChunkAt(near) && (crafted(level.getBlockState(near)) || level.getBlockEntity(near) != null)) return true;
        }
        return false;
    }

    /** Natural leaves (not placed by a player) or a nether crown right by this log. */
    static boolean crownBeside(ServerLevel level, BlockPos log) {
        for (BlockPos pos : BlockPos.betweenClosed(log.offset(-1, -1, -1), log.offset(1, 1, 1))) {
            if (!level.hasChunkAt(pos)) continue;
            BlockState state = level.getBlockState(pos);
            if (state.getBlock() instanceof LeavesBlock && !state.getValue(LeavesBlock.PERSISTENT)) return true;
            if (state.is(Blocks.NETHER_WART_BLOCK) || state.is(Blocks.WARPED_WART_BLOCK) || state.is(Blocks.SHROOMLIGHT)) return true;
        }
        return false;
    }

    /**
     * Logs set among leaves a player placed (persistent), with no living crown anywhere: a player's planting or decoration, not a
     * tree of the wild. Only a deed of his own leaves them alone (the player 23.10: «не трогает … посаженное мной»).
     */
    static boolean decorated(ServerLevel level, Collection<BlockPos> logs) {
        boolean placedLeaves = false;
        for (BlockPos log : logs) {
            if (crownBeside(level, log)) return false;
            for (BlockPos pos : BlockPos.betweenClosed(log.offset(-1, -1, -1), log.offset(1, 1, 1))) {
                if (!level.hasChunkAt(pos)) continue;
                BlockState state = level.getBlockState(pos);
                placedLeaves |= state.getBlock() instanceof LeavesBlock && state.getValue(LeavesBlock.PERSISTENT);
            }
        }
        return placedLeaves;
    }

    /**
     * The logs of these that frame a garden bed (game log 01.01: the village gardens were felled and their water ran out): logs one
     * block high, no log over or under them, joined at one level to one that touches farmland. A trunk against the frame or on the bed
     * has a log over its foot and is no part of it; a lone stump beside farmland is, and stays.
     */
    static Set<BlockPos> gardenFrame(ServerLevel level, Set<BlockPos> logs) {
        Set<BlockPos> frame = new HashSet<>();
        var queue = new ArrayDeque<BlockPos>();
        for (BlockPos log : logs) if (flat(level, log) && byFarmland(level, log) && frame.add(log)) queue.add(log);
        while (!queue.isEmpty()) {
            BlockPos log = queue.removeFirst();
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
                BlockPos next = log.offset(x, 0, z);
                if (logs.contains(next) && !frame.contains(next) && flat(level, next)) { frame.add(next); queue.add(next); }
            }
        }
        return frame;
    }

    private static boolean flat(ServerLevel level, BlockPos log) {
        return level.hasChunkAt(log) && !level.getBlockState(log.above()).is(BlockTags.LOGS) && !level.getBlockState(log.below()).is(BlockTags.LOGS);
    }

    private static boolean byFarmland(ServerLevel level, BlockPos log) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos near = log.relative(side);
            if (level.hasChunkAt(near) && level.getBlockState(near).getBlock() instanceof FarmBlock) return true;
        }
        return false;
    }

    /**
     * Protect the connected beam or wall, even if the evidence is only at one end of it. Beside a living crown only a recorded
     * placement or a wall block (planks, stairs, a door…) is evidence: a bee nest, a torch on the trunk or a bench at its foot
     * leave a tree of the wild a tree. Inside a piece of a village only a tree keeps that name ({@link #crownOnTop}).
     */
    static boolean builtLogs(ServerLevel level, CompanionEntity owner, Set<BlockPos> logs) {
        return builtLogs(level, owner, logs, true);
    }

    /** {@code placed} false: a log somebody set down is not taken for a building on that fact alone. */
    private static boolean builtLogs(ServerLevel level, CompanionEntity owner, Set<BlockPos> logs, boolean placed) {
        if (!gardenFrame(level, logs).isEmpty()) return true;
        var playerPlaced = CompanionPlayerBuilds.get(level.getServer()).placedNatural(owner.getOwnerId(), level);
        boolean crown = false, crafted = false;
        for (BlockPos log : logs) {
            if (placed && (playerPlaced.test(log) || owner.placedByMe(log))) return true;
            crown |= crownBeside(level, log);
            crafted |= nearCrafted(level, log);
            if (nearWall(level, log)) return true; // a house is told by its first logs
        }
        return !crown && crafted || !(crown && crownOnTop(level, logs)) && inVillage(level, logs);
    }

    /**
     * Logs of one level, no wider than a 2x2 trunk, with a living crown and nothing under any of them are the last of a tree
     * being felled. Else only logs more than one block high with a living crown at their top are a tree. A leaf fallen against
     * a meeting point's ring or a bench does not make one of it; a natural log lying in a village is left too, no loss.
     */
    private static boolean crownOnTop(ServerLevel level, Set<BlockPos> logs) {
        var box = BoundingBox.encapsulatingPositions(logs).orElse(null);
        if (box == null) return false;
        boolean flat = box.getYSpan() == 1;
        boolean hanging = flat && box.getXSpan() <= 2 && box.getZSpan() <= 2 && logs.stream().allMatch(log -> unsupported(level, log.below()));
        for (BlockPos log : logs) if ((hanging || !flat && log.getY() == box.maxY()) && crownBeside(level, log)) return true;
        return false;
    }

    private static boolean unsupported(ServerLevel level, BlockPos below) {
        BlockState state = level.getBlockState(below);
        return state.isAir() || state.getBlock() instanceof LeavesBlock;
    }

    /**
     * Whether a village built these: its meeting point's ring, its benches, a temple's roof carry no planks and touch nothing made at
     * a bench. Asked of the first and the last log of the group, and only of chunks that are complete now: none is loaded or
     * waited for; a village whose start chunk is not is no village here.
     */
    private static boolean inVillage(ServerLevel level, Set<BlockPos> logs) {
        BlockPos first = null, last = null;
        for (BlockPos log : logs) { if (first == null) first = log; last = log; }
        return first != null && (villagePiece(level, first) || !last.equals(first) && villagePiece(level, last));
    }

    private static boolean villagePiece(ServerLevel level, BlockPos pos) {
        var here = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (here == null) return false;
        var structures = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        for (var entry : here.getAllReferences().entrySet()) {
            if (!structures.wrapAsHolder(entry.getKey()).is(StructureTags.VILLAGE)) continue;
            for (long at : entry.getValue()) {
                var home = level.getChunkSource().getChunkNow(ChunkPos.getX(at), ChunkPos.getZ(at));
                var start = home == null ? null : home.getStartForStructure(entry.getKey());
                if (start != null && start.isValid() && level.structureManager().structureHasPieceAt(pos, start)) return true;
            }
        }
        return false;
    }

    /** Blocks a wall or a roof is made of: never found against a living tree in the wild. */
    private static boolean wallBlock(BlockState state) {
        return state.is(BlockTags.PLANKS) || state.is(BlockTags.SLABS) || state.is(BlockTags.STAIRS) || state.is(BlockTags.DOORS)
                || state.is(BlockTags.TRAPDOORS) || state.is(BlockTags.WALLS) || state.is(BlockTags.STONE_BRICKS) || state.is(Blocks.BRICKS)
                || state.is(net.neoforged.neoforge.common.Tags.Blocks.GLASS_BLOCKS) || state.is(net.neoforged.neoforge.common.Tags.Blocks.GLASS_PANES)
                || state.is(BlockTags.WOOL) || state.is(Blocks.SMOOTH_STONE);
    }

    private static boolean nearWall(ServerLevel level, BlockPos pos) {
        for (Direction side : Direction.values()) {
            BlockPos near = pos.relative(side);
            if (level.hasChunkAt(near) && wallBlock(level.getBlockState(near))) return true;
        }
        return false;
    }
}
