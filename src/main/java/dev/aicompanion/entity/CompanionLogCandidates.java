package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * The logs of a wood order, found a little each tick: {@link CompanionLogSearch#find} over the whole radius with its sort took up to 90 ms of one
 * tick in a wood of logs (ticket 303). The same logs in the same order: sections are read nearest first, so the nearest ones are known long before
 * the whole radius is read, and the rest is read on the ticks after. A few sections with logs are read within one tick, as before.
 */
final class CompanionLogCandidates {
    /** The work of one tick, about a millisecond: a cell read is 1, a log kept is {@link #LOG_WORK}, a log asked about {@link #TEST_WORK}. */
    static final int BUDGET = 60_000;
    private static final int LOG_WORK = 16;
    static final int TEST_WORK = 16;
    /** For this many ticks «nothing passes» is taken as still so while its reasons stay: a second. */
    private static final int NONE_HOLDS = 20;
    /** The most the «higher than the origin» part adds to a score: find reaches 48 up. */
    private static final int MOST_UPWARD = 48 * 4;
    /** Logs of one score in find's order: by chunk, then as the cells of a section are walked. */
    private static final Comparator<BlockPos> SCAN_ORDER = Comparator.<BlockPos>comparingInt(p -> p.getX() >> 4)
            .thenComparingInt(p -> p.getZ() >> 4).thenComparingInt(BlockPos::getY).thenComparingInt(BlockPos::getX).thenComparingInt(BlockPos::getZ);

    private record Section(int cx, int cz, int index, int minScore) { }
    private record Scored(double score, int order, BlockPos pos) { }

    /** A look through the known logs for the best ones, gone on with over ticks. */
    private static final class Look {
        final BlockPos from;
        final double fromY;
        final long reasons;
        final int layers;
        final PriorityQueue<Scored> best = new PriorityQueue<>(Comparator.<Scored>comparingDouble(Scored::score).thenComparingInt(Scored::order).reversed());
        int order, layer, score, index;

        Look(BlockPos from, double fromY, long reasons, int layers) { this.from = from; this.fromY = fromY; this.reasons = reasons; this.layers = layers; }
    }

    /** One look from one place, what CompanionLogSearch.find gives: its logs by their score from that place. */
    private static final class Layer {
        final ServerLevel level;
        final BlockPos origin;
        final TagKey<Block> tag;
        final int limit, minY, maxY;
        final List<Section> sections = new ArrayList<>();
        final List<BlockPos>[] byScore;
        final BitSet sorted = new BitSet();
        int next;

        @SuppressWarnings("unchecked")
        Layer(ServerLevel level, BlockPos origin, int radius, TagKey<Block> tag) {
            this.level = level; this.origin = origin; this.tag = tag;
            limit = Math.max(16, Math.min(CompanionEntity.MAX_SEARCH_RADIUS, radius));
            minY = Math.max(level.getMinBuildHeight(), origin.getY() - 16);
            maxY = Math.min(level.getMaxBuildHeight() - 1, origin.getY() + 48);
            byScore = (List<BlockPos>[]) new List<?>[limit * limit + 48 * 48 + MOST_UPWARD + 1];
            for (int cx = (origin.getX() - limit) >> 4; cx <= (origin.getX() + limit) >> 4; cx++) {
                for (int cz = (origin.getZ() - limit) >> 4; cz <= (origin.getZ() + limit) >> 4; cz++) {
                    var chunk = level.getChunkSource().getChunkNow(cx, cz);
                    if (chunk == null) continue;
                    long dx = gap(origin.getX(), cx << 4, (cx << 4) + 15), dz = gap(origin.getZ(), cz << 4, (cz << 4) + 15);
                    if (dx * dx + dz * dz > (long) limit * limit) continue;
                    for (int index = level.getSectionIndex(minY); index <= level.getSectionIndex(maxY); index++) {
                        var section = chunk.getSection(index);
                        if (section.hasOnlyAir() || !section.maybeHas(state -> state.is(tag))) continue;
                        int low = Math.max(level.getSectionYFromSectionIndex(index) << 4, minY);
                        int high = Math.min((level.getSectionYFromSectionIndex(index) << 4) + 15, maxY);
                        long dy = gap(origin.getY(), low, high);
                        sections.add(new Section(cx, cz, index, (int) (dx * dx + dy * dy + dz * dz) + Math.max(0, low - origin.getY()) * 4));
                    }
                }
            }
            sections.sort(Comparator.comparingInt(Section::minScore));
        }

        private static int gap(int from, int low, int high) { return from < low ? low - from : from > high ? from - high : 0; }

        boolean unread() { return next < sections.size(); }
        /** Whether this look already has that log. */
        boolean has(BlockPos pos) {
            long dx = pos.getX() - origin.getX(), dy = pos.getY() - origin.getY(), dz = pos.getZ() - origin.getZ();
            if (dx * dx + dz * dz > (long) limit * limit || pos.getY() < minY || pos.getY() > maxY) return false;
            List<BlockPos> logs = byScore[score(dx, dy, dz)];
            return logs != null && logs.contains(pos);
        }
        /** find's order: the nearer, and the lower of two as near. */
        static int score(long dx, long dy, long dz) { return (int) (dx * dx + dy * dy + dz * dz + Math.max(0, dy) * 4); }
        /** Every log with a lower score than this is known. */
        int frontier() { return unread() ? sections.get(next).minScore() : Integer.MAX_VALUE; }
    }

    private final List<Layer> layers = new ArrayList<>();
    private int left = BUDGET;
    /** The look not finished yet, and the last finished one that found nothing. */
    private Look look, none;
    private int ticks, noneAt;

    void newTick() { left = BUDGET; ticks++; }
    /** Other work of the same search (a tree walked log by log) comes out of the same tick. */
    void spend(int work) { left -= work; }
    boolean spent() { return left <= 0; }

    /** One more look, from here; what an earlier one found stays first. */
    void search(ServerLevel level, BlockPos origin, int radius, TagKey<Block> tag) { layers.add(new Layer(level, origin.immutable(), radius, tag)); }

    /** Reads on while the tick's work lasts; an unfinished look reads for itself, and the tick's work is left to it. */
    void advance() {
        if (look != null) return;
        for (Layer layer : layers) while (layer.unread() && left > 0) read(layer);
    }

    /** The logs known by now. */
    void forEach(Consumer<BlockPos> action) {
        for (Layer layer : layers) for (List<BlockPos> logs : layer.byScore) if (logs != null) logs.forEach(action);
    }

    private void read(Layer layer) {
        Section at = layer.sections.get(layer.next++);
        var chunk = layer.level.getChunkSource().getChunkNow(at.cx(), at.cz());
        if (chunk == null) return;
        var section = chunk.getSection(at.index());
        BlockPos origin = layer.origin;
        int bottom = layer.level.getSectionYFromSectionIndex(at.index()) << 4;
        int low = Math.max(bottom, layer.minY), high = Math.min(bottom + 15, layer.maxY);
        for (int y = low; y <= high; y++) {
            for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
                int worldX = (at.cx() << 4) + x, worldZ = (at.cz() << 4) + z;
                long dx = worldX - origin.getX(), dz = worldZ - origin.getZ();
                if (dx * dx + dz * dz > (long) layer.limit * layer.limit || !section.getBlockState(x, y & 15, z).is(layer.tag)) continue;
                BlockPos pos = new BlockPos(worldX, y, worldZ);
                left -= LOG_WORK;
                if (seen(layer, pos)) continue;
                int score = Layer.score(dx, y - origin.getY(), dz);
                if (layer.byScore[score] == null) layer.byScore[score] = new ArrayList<>(2);
                layer.byScore[score].add(pos);
            }
        }
        int cells = (high - low + 1) * 256;
        left -= cells;
        CompanionLogSearch.cellsRead += cells;
    }

    /** A later look adds only what the earlier ones, all read to the end by then, did not have. */
    private boolean seen(Layer layer, BlockPos pos) {
        for (Layer earlier : layers) {
            if (earlier == layer) return false;
            if (earlier.has(pos)) return true;
        }
        return false;
    }

    /**
     * The {@code count} best logs that are {@code ok}, scored from where he stood when the look began; equal scores keep the order they were
     * looked up in. Null: the tick's work ran out before they were known, and the next tick goes on from the same log. A change of
     * {@code reasons} (what {@code ok} answers from) or four blocks walked begin anew, and so does every call after an answer: a refused log is
     * asked about again. The logs given are {@code ok} now, not only when the look came by them.
     * Before all are known, the best one alone may be given with those surely next to it, if it is {@code atHand}. {@code gone} ones are
     * never asked about again.
     */
    List<BlockPos> nearest(BlockPos from, double fromY, long reasons, Predicate<BlockPos> gone, Predicate<BlockPos> ok, Predicate<BlockPos> atHand, int count) {
        if (none != null) {
            // Nothing passed a moment ago and nothing has changed: not gone through again on every tick of the wait for «no trees».
            if (none.reasons == reasons && none.layers == layers.size() && ticks - noneAt < NONE_HOLDS && none.from.distSqr(from) <= 4 * 4) return List.of();
            none = null;
        }
        if (look == null || look.reasons != reasons || look.layers != layers.size() || look.from.distSqr(from) > 4 * 4) look = new Look(from.immutable(), fromY, reasons, layers.size());
        Look at = look;
        for (; at.layer < layers.size(); at.layer++, at.score = 0, at.index = 0) {
            Layer layer = layers.get(at.layer);
            double moved = Math.sqrt(layer.origin.distSqr(at.from));
            for (; at.score < layer.byScore.length; at.score++, at.index = 0) {
                // No log of this score or a higher one can be nearer to him than the worst of the best.
                if (at.best.size() == count && least(at.score, moved) >= at.best.peek().score() + 1e-6) break;
                while (at.score >= layer.frontier()) {
                    if (left <= 0) return atHand(at, least(at.score, moved), ok, atHand);
                    read(layer);
                }
                List<BlockPos> logs = layer.byScore[at.score];
                if (logs == null) continue;
                if (at.index == 0) {
                    if (!layer.sorted.get(at.score)) { logs.sort(SCAN_ORDER); layer.sorted.set(at.score); }
                    logs.removeIf(gone);
                }
                for (; at.index < logs.size(); at.index++) {
                    if (left <= 0) return atHand(at, least(at.score, moved), ok, atHand);
                    left -= TEST_WORK;
                    CompanionLogSearch.logsTested++;
                    BlockPos pos = logs.get(at.index);
                    if (!ok.test(pos)) continue;
                    double now = pos.distSqr(at.from) + Math.max(0, pos.getY() - at.fromY) * 4;
                    at.order++;
                    if (at.best.size() == count && now >= at.best.peek().score()) continue;
                    at.best.add(new Scored(now, at.order, pos));
                    if (at.best.size() > count) at.best.poll();
                }
            }
        }
        look = null;
        if (at.best.isEmpty()) { none = at; noneAt = ticks; return List.of(); }
        List<BlockPos> found = ordered(at).stream().filter(ok).toList();
        // Every one of them chopped or burnt since: looked for anew on the next tick, not «there is none».
        return found.isEmpty() ? null : found;
    }

    /**
     * The least score from where he stands of a log whose score from the look's origin is this or more: of that score at most 4 × its
     * height over the origin is not distance, and that height is no more than the distance.
     */
    private static double least(int score, double moved) {
        double away = Math.max(Math.sqrt(Math.max(0, score - MOST_UPWARD)), Math.sqrt(score + 4) - 2);
        double reach = Math.max(0, away - moved);
        return reach * reach;
    }

    /** A log he can take from where he stands, and none left to ask about in this layer is better: it need not wait for the whole radius. */
    private List<BlockPos> atHand(Look at, double unasked, Predicate<BlockPos> ok, Predicate<BlockPos> atHand) {
        List<BlockPos> sure = at.best.stream().filter(scored -> scored.score() <= unasked).sorted(at.best.comparator().reversed()).map(Scored::pos).filter(ok).toList();
        if (sure.isEmpty() || !atHand.test(sure.getFirst())) return null;
        look = null;
        return sure;
    }

    private static List<BlockPos> ordered(Look at) { return at.best.stream().sorted(at.best.comparator().reversed()).map(Scored::pos).toList(); }
}
