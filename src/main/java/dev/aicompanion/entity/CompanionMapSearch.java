package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureCheckResult;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * One look on the game's own map of its structures for the nearest building of the kinds asked (CompanionSites), as /locate and the eye
 * of ender read it, spread over ticks: the places the game may have put one, the nearest first, each tick until a few milliseconds are
 * spent or one place has its building. The game's own call (findNearestMapStructure) walks the map in a single tick and names the first
 * of a ring, not the nearest. No block is read and no ground is generated for it. A building of the overworld is taken at the middle of
 * the chunk it starts in, as /locate names it: its plan is not drawn (a village's took 64–800 ms of the server's thread). The Nether's
 * fortress is walked to by its nearest piece, so its plan is drawn (some 45 ms).
 */
final class CompanionMapSearch {
    /** A tick gives up to so long to places that turn out empty; a building found ends the tick at once. */
    private static final long TICK_NANOS = 4_000_000;

    /** What was found: the chunk it starts in (to skip it next time), its kind and the boxes of its pieces. */
    record Found(long at, CompanionSites.Site site, List<BoundingBox> pieces) { }
    private record Place(ChunkPos at, StructureSet set) { }

    private final Set<CompanionSites.Site> wanted;
    private final Set<Long> skip;
    private final List<Place> left = new ArrayList<>();
    private int next;
    /** A GameTest, whose world has no buildings, puts them here: the nearest first. */
    private final List<Found> arena;

    CompanionMapSearch(Set<CompanionSites.Site> wanted, Set<Long> skip, List<Found> arena) {
        this.wanted = wanted; this.skip = Set.copyOf(skip); this.arena = arena;
    }

    /** Lays the places out round {@code from}; no chunk of the map is read yet. */
    CompanionMapSearch around(ServerLevel level, BlockPos from) {
        if (arena != null) return this;
        var map = level.getChunkSource().getGeneratorState();
        for (var holder : map.possibleStructureSets()) {
            StructureSet set = holder.value();
            int reach = set.structures().stream().mapToInt(one -> wanted.stream().filter(site -> site.match.test(one.structure()))
                    .mapToInt(site -> site.radius).max().orElse(0)).max().orElse(0);
            if (reach == 0) continue;
            if (set.placement() instanceof ConcentricRingsStructurePlacement rings) {
                // The strongholds: the game has their places ready, however far.
                var places = map.getRingPositionsFor(rings);
                if (places != null) for (ChunkPos at : places) left.add(new Place(at, set));
            } else if (set.placement() instanceof RandomSpreadStructurePlacement grid) {
                int cells = (reach / 16 + grid.spacing() - 1) / grid.spacing();
                for (int x = -cells; x <= cells; x++) for (int z = -cells; z <= cells; z++)
                    left.add(new Place(grid.getPotentialStructureChunk(map.getLevelSeed(), SectionPos.blockToSectionCoord(from.getX()) + x * grid.spacing(),
                            SectionPos.blockToSectionCoord(from.getZ()) + z * grid.spacing()), set));
            }
        }
        left.sort(Comparator.comparingDouble(place -> Math.hypot(place.at.getMiddleBlockX() - from.getX(), place.at.getMiddleBlockZ() - from.getZ())));
        return this;
    }

    /** One tick of reading: null while not done; a result with no pieces when there is none. */
    Found step(ServerLevel level) {
        if (arena != null)
            return arena.stream().filter(one -> wanted.contains(one.site) && !skip.contains(one.at)).findFirst().orElse(none());
        long until = System.nanoTime() + TICK_NANOS;
        while (next < left.size()) {
            Place place = left.get(next++);
            var map = level.getChunkSource().getGeneratorState();
            // The rarity of a set and its keeping away from another (an outpost from villages) are told here, not by the grid.
            if (!skip.contains(place.at.toLong()) && place.set.placement().isStructureChunk(map, place.at.x, place.at.z)) {
                Structure structure = chosen(level, place);
                if (structure != null) {
                    var holder = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE).wrapAsHolder(structure);
                    var site = wanted.stream().filter(one -> one.match.test(holder)).findFirst().orElseThrow();
                    if (site.building()) return new Found(place.at.toLong(), site, List.of(new BoundingBox(place.at.getMinBlockX() + 4, level.getMinBuildHeight(),
                            place.at.getMinBlockZ() + 4, place.at.getMaxBlockX() - 4, level.getMaxBuildHeight(), place.at.getMaxBlockZ() - 4)));
                    // Drawn up as ChunkGenerator.tryGenerateStructure does it, not read from its chunk: asked for a chunk while others are being
                    // generated round the player, the server stood till its turn came (ten seconds in the probe of ticket 69).
                    var chunks = level.getChunkSource();
                    var start = structure.generate(level.registryAccess(), chunks.getGenerator(), chunks.getGenerator().getBiomeSource(),
                            chunks.randomState(), level.getStructureManager(), map.getLevelSeed(), place.at, 0, level, structure.biomes()::contains);
                    if (!start.isValid()) return null;
                    return new Found(place.at.toLong(), site, start.getPieces().stream().map(StructurePiece::getBoundingBox).toList());
                }
            }
            if (System.nanoTime() > until) return null;
        }
        return none();
    }

    private static Found none() { return new Found(0, null, List.of()); }

    /**
     * The building looked for if the game puts that one in this place, else null: its lot over the buildings of the place, as
     * ChunkGenerator.createStructures draws it. Asked without it, the game draws up the whole plan of what stands there to say it is
     * another: three places of five in the Nether have a bastion, up to 45 ms of the server's thread each (a fortress about one).
     */
    private Structure chosen(ServerLevel level, Place place) {
        var lots = new ArrayList<>(place.set.structures());
        var random = new WorldgenRandom(new LegacyRandomSource(0));
        random.setLargeFeatureSeed(level.getChunkSource().getGeneratorState().getLevelSeed(), place.at.x, place.at.z);
        while (!lots.isEmpty()) {
            int lot = lots.size() == 1 ? 0 : random.nextInt(lots.stream().mapToInt(StructureSet.StructureSelectionEntry::weight).sum()), i = 0;
            while (lots.size() > 1 && (lot -= lots.get(i).weight()) >= 0) i++;
            var one = lots.remove(i).structure();
            // Not in this biome, or the chunk is generated and has none: the next lot.
            if (level.structureManager().checkStructurePresence(place.at, one.value(), place.set.placement(), false) != StructureCheckResult.START_NOT_PRESENT)
                return wanted.stream().anyMatch(site -> site.match.test(one)) ? one.value() : null;
        }
        return null;
    }
}
