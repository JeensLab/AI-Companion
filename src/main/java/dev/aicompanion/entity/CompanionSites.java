package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureCheckResult;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

/**
 * A building of the world an order names («веди к адской крепости», CompanionCourse): where the nearest one stands, by the game's own
 * map of its structures, as /locate and the eye of ender read it. One search an order, one chunk of the map a tick, the nearest first:
 * the game's own call walks the map in a single tick and names the first of a ring, not the nearest. No block is read and no ground is
 * generated for it, only the plan of the buildings of the chunks asked, as that call does.
 */
public final class CompanionSites {
    /** What he finds so: another building is one more line here. */
    enum Site {
        FORTRESS("fortress", "к адской крепости", "Крепость", "Адской крепости", Level.NETHER, BuiltinStructures.FORTRESS,
                "Адская крепость — в Незере: сначала нужен портал туда."),
        /** Not on the map: the portal he remembers, the way back he came by («веди к порталу», «домой» in the Nether). */
        PORTAL("portal", "к порталу", "Портал", null, null, null, null);

        /** The item of the order; «к …»; its name as he says it on the way; the same for «… нет»; the answer in another world. */
        final String item, to, name, none, elsewhere;
        final ResourceKey<Level> world;
        final ResourceKey<Structure> structure;

        Site(String item, String to, String name, String none, ResourceKey<Level> world, ResourceKey<Structure> structure, String elsewhere) {
            this.item = item; this.to = to; this.name = name; this.none = none; this.world = world; this.structure = structure; this.elsewhere = elsewhere;
        }

        static Site of(String item) {
            for (Site site : values()) if (site.item.equals(item)) return site;
            return null;
        }
    }

    /** Cells of the map looked through to each side of his own (a fortress's cell is 432 blocks wide, two of five have one): so far at least. */
    private static final int CELLS = 2, REACH = 800;
    /** The portal itself is walked to from this near it; short of it by so much he stops, as when he leads to one he built. */
    private static final int LAST_STEPS = 24, SHORT_OF = 3;
    /** Come to: this near a piece of it across the ground. That much above or below him is told. */
    private static final int BESIDE = 8, LEVEL = 6;
    /** The next point of the walk, {ahead, aside}: straight on, then round by the side he goes by, by the other, at last aside and back. Those of a line are asked together. */
    private static final int[][][] WAYS = {{{48, 0}, {44, 20}, {44, -20}}, {{24, 0}, {32, 40}, {20, 20}}, {{32, -40}, {20, -20}}, {{0, 48}, {-24, 40}}, {{0, -48}, {-24, -40}}};
    /** From this line of them on it is no way nearer: over what lies ahead first, if it can be (CompanionCrossing). */
    private static final int ROUND = 3;
    /** So many points without coming nearer, and no way is left. */
    private static final int TRIES = 16;
    /** A point nearer than this to one he has been to is the same; floors are looked for so far above and below him. */
    private static final int APART = 12, HILL = 32;
    /** Lava is what stopped him if it lies this near on the straight way. */
    private static final int AHEAD = 48;

    private final CompanionCourse course;
    /** The player's switch «Находит постройки», not saved. */
    private boolean on = true;
    /** The building of the walk going on, or null; the boxes of its pieces: null while the map is read, empty when there is none near. */
    Site site;
    List<BoundingBox> pieces;
    /** A GameTest, whose world has no buildings, puts the pieces of its arena here. */
    List<BoundingBox> arena;
    /** And, its arena being loaded whole, names here the columns to count as not loaded. */
    Predicate<BlockPos> unloaded = at -> false;
    /** Places of the map not asked yet: a chunk where the game may have put one, and the buildings it chooses from there. */
    private List<Place> left;
    private record Place(ChunkPos at, StructureSet set) { }
    /** The way was said. */
    private boolean said;
    /** The points of the walk since he last came nearer; the side he goes round by, 1 or -1. */
    private final List<BlockPos> been = new ArrayList<>();
    private int side = 1;
    /** The search for the next point: the line of WAYS asked now and its floors. */
    private int group;
    private Map<BlockPos, Integer> asked;
    private boolean waits;
    /** The portal he leads to; no way to it was found from where he stands: round by the points first. */
    private BlockPos portal;
    private boolean noWay;
    /** A column of this search was not loaded; he stands waiting for such ground; no new look before this time. */
    private boolean unseen, waited;
    private long again;

    CompanionSites(CompanionCourse course) { this.course = course; }

    public static void setOn(CompanionEntity companion, boolean on) { companion.work.course.sites.on = on; }

    boolean on() { return on; }

    boolean active() { return site != null; }

    /**
     * The walk to a named place. «Пошли домой», «иди к порталу» in the Nether with no mark of that name and no home there is the
     * walk to the portal they came by: the home and the player's marks lie behind it.
     */
    static CompanionActionResult goToPlace(CompanionEntity companion, String name, boolean lead) {
        CompanionActionResult result = goToPlace(companion, name);
        // The way out of the Nether is a walk_heading, which waits for the player of itself.
        if (lead && result.status() == CompanionActionResult.Status.ACCEPTED && companion.workPhase().startsWith("PLACE"))
            companion.work.escort.begin();
        return result;
    }

    static CompanionActionResult goToPlace(CompanionEntity companion, String name) {
        boolean home = name != null && CompanionMarkerNames.isHome(name);
        if (companion.level() instanceof ServerLevel level && level.dimension() == Level.NETHER
                && (home || name != null && name.toLowerCase(Locale.ROOT).contains("портал"))
                && !(home && companion.placeTarget(name).refusal().isEmpty())
                && !(companion.markersEnabled() && companion.getOwnerId() != null && CompanionMarkers.get(level.getServer())
                        .matching(companion.getOwnerId(), name).stream().anyMatch(mark -> mark.dimension().equals(level.dimension()))))
            return companion.startWork("walk_heading", Site.PORTAL.item, 0);
        if (home) companion.portals.leg.leadHome();
        return companion.goToPlace(name);
    }

    /** Begins the walk to the nearest one; null, or why not. */
    String begin(ServerLevel level, Site wanted) {
        said = false; been.clear(); side = 1; group = 0; asked = null; unseen = waited = false; again = 0; pieces = arena; left = List.of(); portal = null; noWay = false;
        if (wanted == Site.PORTAL) return beginPortal(level);
        if (arena == null) {
            if (level.dimension() != wanted.world) return wanted.elsewhere;
            if (!on) return "Постройки не ищу: «Находит постройки» выключено в настройках.";
            if (!level.getServer().getWorldData().worldGenOptions().generateStructures()) return "В этом мире построек нет: их отключили, когда его создавали.";
            left = places(level, wanted, course.w.owner.blockPosition());
        }
        site = wanted;
        return null;
    }

    void end() { site = null; pieces = null; left = null; portal = null; }

    /** The nearest to the player of the portals he has been by; however far: across the Nether it is the only way home. */
    private String beginPortal(ServerLevel level) {
        // The End has no portal of this kind, and «выйдем к нему» would promise one.
        if (level.dimension() == Level.END) return "Из Края выход — посреди острова, открывается после дракона.";
        var owner = course.w.owner;
        portal = CompanionPortalBuild.known(owner, level, CompanionPortalBuild.center(owner), Integer.MAX_VALUE);
        if (portal == null) return "Не знаю, где тут горящий портал. Выйдем к нему — запомню.";
        while (level.hasChunkAt(portal) && level.getBlockState(portal.below()).is(Blocks.NETHER_PORTAL)) portal = portal.below();
        pieces = List.of(new BoundingBox(portal));
        site = Site.PORTAL;
        return null;
    }

    /** The player knew the way and went through first: the walk after him is CompanionPortals', as when he follows. */
    boolean wentThrough() {
        BlockPos last = portal == null ? null : course.w.owner.portals.lastHere();
        if (last == null || !last.closerThan(portal, 4)) return false;
        course.w.owner.portals.playerWentThrough(portal);
        return true;
    }

    /** By the portal: to it and no further, it takes whoever steps in; true when it took the tick. */
    private boolean portalTick(ServerLevel level) {
        var owner = course.w.owner;
        if (level.hasChunkAt(portal) && !level.getBlockState(portal).is(Blocks.NETHER_PORTAL)) { course.w.finish(false, "Портала там больше нет."); return true; }
        if (!said) {
            said = true;
            int far = (int) Math.round(course.line(portal));
            owner.workStatus("Веду к порталу: " + CompanionWorkItems.blocks(far) + ", направление — " + course.side() + ".");
        }
        if (noWay || owner.fighting() || far(owner.getX(), owner.getZ()) > LAST_STEPS) return false;
        var step = course.w.route.legs(portal, SHORT_OF);
        if (step == CompanionTravel.Step.NEAR) { course.w.route.legsEnd(true); course.w.finish(true, CompanionPortalBuild.LED); }
        else if (step == CompanionTravel.Step.FAILED) { course.w.route.legsEnd(false); noWay = true; }
        return true;
    }

    /** The places round here where the game may have put one, the nearest first. */
    private static List<Place> places(ServerLevel level, Site wanted, BlockPos from) {
        var map = level.getChunkSource().getGeneratorState();
        List<Place> places = new ArrayList<>();
        // ponytail: only buildings scattered over a grid (all but the End's strongholds, which have the eye): another placement needs its own list.
        for (var set : map.possibleStructureSets())
            if (set.value().placement() instanceof RandomSpreadStructurePlacement grid && set.value().structures().stream().anyMatch(one -> one.structure().is(wanted.structure)))
                for (int x = -CELLS; x <= CELLS; x++) for (int z = -CELLS; z <= CELLS; z++)
                    places.add(new Place(grid.getPotentialStructureChunk(map.getLevelSeed(), SectionPos.blockToSectionCoord(from.getX()) + x * grid.spacing(),
                            SectionPos.blockToSectionCoord(from.getZ()) + z * grid.spacing()), set.value()));
        places.sort(Comparator.comparingDouble(place -> Math.hypot(place.at.getMiddleBlockX() - from.getX(), place.at.getMiddleBlockZ() - from.getZ())));
        return places;
    }

    /** One tick of reading the map: the next place of it, asked as ChunkGenerator.findNearestMapStructure asks one. */
    void search(ServerLevel level) {
        if (left.isEmpty()) { pieces = List.of(); return; }
        Place place = left.removeFirst();
        Structure structure = chosen(level, place);
        if (structure == null) return;
        // Drawn up as ChunkGenerator.tryGenerateStructure does it, not read from its chunk: asked for a chunk while others are being generated
        // round the player, the server stood till its turn came (ten seconds in the probe of ticket 69).
        var chunks = level.getChunkSource();
        var start = structure.generate(level.registryAccess(), chunks.getGenerator(), chunks.getGenerator().getBiomeSource(), chunks.randomState(), level.getStructureManager(),
                chunks.getGeneratorState().getLevelSeed(), place.at, 0, level, structure.biomes()::contains);
        if (start.isValid()) pieces = start.getPieces().stream().map(StructurePiece::getBoundingBox).toList();
    }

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
                return one.is(site.structure) ? one.value() : null;
        }
        return null;
    }

    /** Before the walk's own tick; true when it took the tick: the map is read, there is none, he is there. */
    boolean tick(ServerLevel level) {
        if (portal != null) return portalTick(level);
        if (pieces == null) { search(level); return true; }
        var owner = course.w.owner;
        if (pieces.isEmpty()) { course.w.finish(false, site.none + " поблизости нет: блоков на " + REACH + " вокруг ни одной."); return true; }
        if (far(owner.getX(), owner.getZ()) <= BESIDE) {
            int up = nearest().getY() - owner.blockPosition().getY();
            course.w.route.stop();
            course.w.finish(true, (said ? "Пришли: " : "Мы уже на месте: ") + site.name.toLowerCase(Locale.ROOT) + " рядом"
                    + (Math.abs(up) < LEVEL ? "." : ", только " + (up > 0 ? "выше" : "ниже") + " на " + Math.abs(up) + " " + CompanionCourse.blocksWord(Math.abs(up)) + "."));
            return true;
        }
        if (!said) {
            said = true;
            course.line(nearest());
            course.say("Понял, где " + site.name.toLowerCase(Locale.ROOT) + ": где-то на " + course.side() + "е. Веду товарища туда.",
                    "Погнали, за мной. " + site.name + " где-то на " + course.side() + "е.");
        }
        return false;
    }

    /**
     * Where to walk now: a floor on the way to the building or round what lies there, no farther than one search sees and with a whole
     * way to it; null when there is none, or not known yet ({@link #waits}). Sent to the building itself he had no way at all: it lies
     * hundreds of blocks off in ground not loaded yet, and the legs of such a walk (CompanionTravel) lead by the top of the ground,
     * in the Nether the roof over the world.
     *
     * <p>Ground still loading is no «no way»: he waits for it ({@link #waits}), and goes off to a side or back (the lines of WAYS that
     * make no step ahead) only when what lies ahead is all there. The walk's own limit of standing still ends the wait.
     */
    BlockPos way(ServerLevel level) {
        waits = level.getGameTime() < again;
        if (waits) return null;
        if (group == 0 && asked == null) unseen = false;
        for (; been.size() < TRIES && group < WAYS.length && !(unseen && WAYS[group][0][0] <= 0); group++, asked = null) {
            if (group == ROUND && asked == null && course.crossing.begin(level)) { group = 0; waits = true; return null; }
            if (asked == null) asked = floors(level, WAYS[group]);
            if (asked.isEmpty()) continue;
            var nav = (CompanionNavigation) course.w.owner.getNavigation();
            var search = nav.advance(asked.keySet(), 1, nav.followRange(1));
            if (search == null || search.state() == CompanionSearch.State.RUNNING) { waits = true; return null; }
            var path = search.from(course.w.owner.position());
            if (path == null || !path.canReach()) continue;
            BlockPos to = path.getTarget();
            int aside = asked.getOrDefault(to, 0);
            if (aside != 0) side = Integer.signum(aside);
            group = 0; asked = null; waited = false;
            return to;
        }
        group = 0; asked = null;
        waits = waited = unseen;
        if (unseen) again = level.getGameTime() + 20;
        return null;
    }

    boolean unseenAhead() { return waited; }

    /** The search for the next point is going on. */
    boolean waits() { return waits; }

    /** The floors one over another at these points, with how far aside each is; none by a place he has been to or by lava. */
    Map<BlockPos, Integer> floors(ServerLevel level, int[][] ways) {
        double left = course.line(nearest());
        Map<BlockPos, Integer> floors = new HashMap<>();
        for (int[] way : ways) {
            int aside = way[1] * side;
            // The building itself is walked to from a point right by it too.
            double apart = aside == 0 && left <= way[0] ? 1 : APART;
            BlockPos column = course.column(Math.min(way[0], left), aside);
            // Loaded as far round as lava is looked for (CompanionCourse.lavaNear): a block read in a chunk that is not there waits for it.
            if (been.stream().anyMatch(at -> Math.hypot(at.getX() - column.getX(), at.getZ() - column.getZ()) < apart)) continue;
            if (!ready(level, column.offset(-2, 0, -2)) || !ready(level, column.offset(2, 0, -2))
                    || !ready(level, column.offset(-2, 0, 2)) || !ready(level, column.offset(2, 0, 2))) { unseen = true; continue; }
            int y = course.w.owner.blockPosition().getY();
            for (int at = y - HILL; at <= y + HILL; at++) {
                BlockPos pos = column.atY(at);
                if (CompanionCourse.stands(level, pos) && !CompanionCourse.lavaNear(level, pos)) floors.put(pos, aside);
            }
        }
        return floors;
    }

    private boolean ready(ServerLevel level, BlockPos at) {
        return !unloaded.test(at) && level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(at.getX()), SectionPos.blockToSectionCoord(at.getZ())) != null;
    }

    /** He has been to this point, or there was no way to it: not again till he comes nearer to the building. */
    void done(BlockPos point) { if (active()) been.add(point); noWay = false; }
    void nearer() { been.clear(); }

    /** No way is left: what is in the way, on which side it is and how far about. Not remembered: ordered again, he looks for a way anew. */
    void closed(ServerLevel level) {
        var owner = course.w.owner;
        int left = Math.max(10, (int) Math.round(course.line(nearest()) / 10) * 10);
        boolean lava = false;
        for (int at = 1; at <= AHEAD && !lava && ready(level, course.column(at, 0)); at++) {
            BlockPos pos = course.column(at, 0).atY(owner.blockPosition().getY() + 1);
            while (pos.getY() > level.getMinBuildHeight() && level.getBlockState(pos).isAir()) pos = pos.below();
            lava = CompanionLava.at(level, pos);
        }
        course.w.route.stop();
        String rest = portal != null ? whereItIs() : " " + site.name + " ещё блоков за " + left + " на " + course.side() + ".";
        course.w.finish(false, (lava ? "Дальше лава, обхода не нашёл"
                : waited ? "Местность вокруг так и не прогрузилась, дороги не вижу" : "Дальше не пройти, обхода не нашёл")
                + (course.crossing.why() == null ? "." : ", " + course.crossing.why()) + rest
                + " Подойдём с другого места — скажи «веди " + site.to + "».");
    }

    /** The portal he leads to, for a walk that ends short of it: how far and which side, above or below, and the coordinates. Empty for another walk. */
    String whereItIs() {
        if (portal == null) return "";
        int far = (int) Math.round(course.line(portal)), up = portal.getY() - course.w.owner.blockPosition().getY();
        return " Портал: " + CompanionWorkItems.blocks(far) + " на " + course.side()
                + (Math.abs(up) < LEVEL ? "" : ", " + (up > 0 ? "выше" : "ниже") + " на " + Math.abs(up)) + " — " + portal.toShortString() + ".";
    }

    /** The place of the nearest piece nearest to him, at his level where the piece is as high. */
    BlockPos nearest() {
        BlockPos from = course.w.owner.blockPosition();
        BoundingBox box = pieces.stream().min(Comparator.comparingDouble(piece -> far(piece, from.getX(), from.getZ()))).orElseThrow();
        return new BlockPos(Mth.clamp(from.getX(), box.minX(), box.maxX()), Mth.clamp(from.getY(), box.minY(), box.maxY()), Mth.clamp(from.getZ(), box.minZ(), box.maxZ()));
    }

    /** From a place to the nearest piece of the building, across the ground. */
    double far(double x, double z) { return pieces.stream().mapToDouble(piece -> far(piece, x, z)).min().orElse(0); }

    private static double far(BoundingBox box, double x, double z) {
        return Math.hypot(x - Mth.clamp(x, box.minX(), box.maxX() + 1), z - Mth.clamp(z, box.minZ(), box.maxZ() + 1));
    }
}
