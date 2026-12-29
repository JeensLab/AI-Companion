package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * «Пойдём в пустыню»: the nearest place of a kind of biome (CompanionSites), read from the world's biome source on a coarse grid, the
 * nearest first, a few milliseconds a tick: no chunk is read or generated. The game's own search (findClosestBiome3d) walks a big
 * radius in one tick. The biome of the surface is asked high above the ground: there no cave's biome wins over it.
 *
 * <p>A place is taken only well inside its biome. For «в другую» the patch of the place before (and the one under the player's feet) is
 * flooded over the same grid first and left out. Of the ocean the shore on the side it is come from is walked to.
 */
final class CompanionBiomeSearch implements CompanionSites.Search {
    /** The biome of the surface at a column. */
    interface At { Holder<Biome> at(int x, int z); }

    static final int RADIUS = 3200, STEP = 32;
    /** A place is inside its biome by so much to four sides; the arrival by so much (he is at its edge otherwise). */
    private static final int INSIDE = 12, DEEP = 6;
    /** The ocean is «here» and arrived at from this near. */
    private static final int SHORE = 16;
    private static final long TICK_NANOS = 4_000_000;
    private static final int HIGH = 256;

    private final CompanionSites.Site site, similar;
    private final BlockPos from;
    private final At biomes;
    private final int bottom, top;
    /** Cells of the patches left out, and those still to be flooded from. */
    private final Set<Long> left = new HashSet<>(), seen = new HashSet<>();
    private final ArrayDeque<Long> flood = new ArrayDeque<>();
    private int ring, index;
    private BlockPos best, near;
    private double bestAway = Double.MAX_VALUE, nearAway = Double.MAX_VALUE;
    private boolean here;

    /** {@code before}: places led to, whose patches are left out; {@code again}: the one underfoot is left out too («в другую»). */
    CompanionBiomeSearch(CompanionSites.Site site, CompanionSites.Site similar, BlockPos from, Collection<Long> before, boolean again,
            At biomes, int bottom, int top) {
        this.site = site; this.similar = similar; this.from = from.immutable(); this.biomes = biomes; this.bottom = bottom; this.top = top;
        for (long place : before) seed(BlockPos.of(place));
        boolean under = around(biomes, site, from.getX(), from.getZ());
        if (again && under) seed(from);
        here = under && !again && before.isEmpty();
    }

    static At surface(ServerLevel level) {
        var source = level.getChunkSource().getGenerator().getBiomeSource();
        var sampler = level.getChunkSource().randomState().sampler();
        int y = QuartPos.fromBlock(Math.min(HIGH, level.getMaxBuildHeight() - 4));
        return (x, z) -> source.getNoiseBiome(QuartPos.fromBlock(x), y, QuartPos.fromBlock(z), sampler);
    }

    private static boolean ocean(CompanionSites.Site site) { return site == CompanionSites.Site.BIOME_OCEAN; }

    /** At the column: in the biome, or for the ocean within a few blocks of it (the shore). */
    private static boolean around(At biomes, CompanionSites.Site site, int x, int z) {
        if (site.biome.test(biomes.at(x, z))) return true;
        if (ocean(site)) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
            if (site.biome.test(biomes.at(x + dx * SHORE, z + dz * SHORE))) return true;
        return false;
    }

    /** He is well inside the biome, by the world's own biomes at his feet. Never for the ocean: he is led to its shore, not into it. */
    static boolean deep(ServerLevel level, BlockPos at, CompanionSites.Site site) {
        if (ocean(site)) return false;
        for (int[] way : new int[][]{{0, 0}, {DEEP, 0}, {-DEEP, 0}, {0, DEEP}, {0, -DEEP}})
            if (!site.biome.test(level.getBiome(at.offset(way[0], 0, way[1])))) return false;
        return true;
    }

    private void seed(BlockPos place) {
        int i = Math.round((place.getX() - from.getX()) / (float) STEP), j = Math.round((place.getZ() - from.getZ()) / (float) STEP);
        // The nearest cells of the biome alone: another patch a few dozen blocks off is not this one.
        boolean hit = false;
        for (int out = 0; out <= 2 && !hit; out++) for (int x = i - out; x <= i + out; x++) for (int z = j - out; z <= j + out; z++) {
            spread(x, z);
            hit |= left.contains(ChunkPos.asLong(x, z));
        }
    }

    private void spread(int i, int j) {
        long cell = ChunkPos.asLong(i, j);
        if (Math.hypot(i, j) * STEP > RADIUS + STEP || !seen.add(cell)) return;
        if (site.biome.test(biomes.at(from.getX() + i * STEP, from.getZ() + j * STEP))) { left.add(cell); flood.add(cell); }
    }

    private boolean inside(CompanionSites.Site kind, int x, int z) {
        return kind.biome.test(biomes.at(x, z)) && kind.biome.test(biomes.at(x + INSIDE, z)) && kind.biome.test(biomes.at(x - INSIDE, z))
                && kind.biome.test(biomes.at(x, z + INSIDE)) && kind.biome.test(biomes.at(x, z - INSIDE));
    }

    private void look(int i, int j) {
        double away = Math.hypot(i, j) * STEP;
        if (away > RADIUS || left.contains(ChunkPos.asLong(i, j))) return;
        int x = from.getX() + i * STEP, z = from.getZ() + j * STEP;
        if (away < bestAway && inside(site, x, z)) { best = new BlockPos(x, 0, z); bestAway = away; }
        else if (similar != null && away < nearAway && inside(similar, x, z)) { near = new BlockPos(x, 0, z); nearAway = away; }
    }

    /** One tick of reading: null while not done; a result with no pieces when there is none within the radius. */
    @Override
    public CompanionMapSearch.Found step(ServerLevel level) {
        if (here) return found(site, from);
        long until = System.nanoTime() + TICK_NANOS;
        while (!flood.isEmpty()) {
            ChunkPos cell = new ChunkPos(flood.poll());
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) spread(cell.x + x, cell.z + z);
            if (System.nanoTime() > until) return null;
        }
        // Square rings outwards, till no cell of the next one can be nearer than the best.
        while (ring <= RADIUS / STEP && ring * STEP < bestAway) {
            while (index < Math.max(1, 8 * ring)) {
                int side = ring == 0 ? 0 : index / (2 * ring), on = ring == 0 ? 0 : index % (2 * ring);
                index++;
                look(side == 0 ? on - ring : side == 1 ? ring : side == 2 ? ring - on : -ring,
                        side == 0 ? -ring : side == 1 ? on - ring : side == 2 ? ring : ring - on);
                if (System.nanoTime() > until) return null;
            }
            ring++; index = 0;
        }
        return best == null ? new CompanionMapSearch.Found(0, null, List.of()) : found(site, shore(site, best));
    }

    /** The ocean is walked to by its shore: back towards where he comes from, the first land, a few blocks in from the water. */
    private BlockPos shore(CompanionSites.Site kind, BlockPos sea) {
        if (!ocean(kind)) return sea;
        double dx = from.getX() - sea.getX(), dz = from.getZ() - sea.getZ(), far = Math.hypot(dx, dz);
        for (int on = 8; on <= far; on += 8) {
            if (kind.biome.test(biomes.at(sea.getX() + (int) (dx / far * on), sea.getZ() + (int) (dz / far * on))))
                continue;
            return sea.offset((int) (dx / far * (on + 4)), 0, (int) (dz / far * (on + 4)));
        }
        return sea;
    }

    private CompanionMapSearch.Found found(CompanionSites.Site kind, BlockPos at) {
        return new CompanionMapSearch.Found(at.atY(0).asLong(), kind, List.of(new BoundingBox(at.getX(), bottom, at.getZ(), at.getX(), top, at.getZ())));
    }

    /** It is the player's own feet: no walk to speak of. */
    @Override public boolean here() { return here; }

    /** With none of the kind within the radius: the nearest of a like one seen on the same pass, or null. */
    @Override public CompanionMapSearch.Found similar() { return best != null || near == null ? null : found(similar, shore(similar, near)); }
}
