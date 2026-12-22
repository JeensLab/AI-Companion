package dev.aicompanion.entity;

import dev.aicompanion.CompanionDiagnostics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.StructureTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * A building he first sees: one ready word for each kind, once for him. The game knows where its structures stand; he speaks only when
 * his own eyes reach a block the building is made of, inside one of its pieces. Only chunks already loaded are read, and the starts they
 * name only if their chunk is loaded too: nothing is loaded or generated for a look.
 */
public final class CompanionBuildingSight {
    static final String KEY = "SeenBuildings";
    private static final int SIGHT = 48;
    /** The most cells of water a sight ray may cross: a wreck under the boat is seen, one far off under the sea is not. */
    private static final int WATER = 16;
    /** So long what he saw may wait for his turn to speak: while it stays in sight the later looks find it again. */
    private static final int FRESH = 20 * 30;
    /** Chunks round him asked what stands there: a piece within sight lies in one of these. */
    private static final int CHUNKS = 4;
    /**
     * The most one look costs: block reads at random cells of the pieces in sight, and sight rays to those that hold a block of the
     * building. A start gets its share only, so one hidden under his feet does not eat the look.
     * ponytail: a big building of mostly natural blocks (a desert temple) may take a few looks; if that shows in play, sample more.
     */
    private static final int SAMPLES_PER_LOOK = 2048, SAMPLES_PER_START = 512, RAYS_PER_LOOK = 64, RAYS_PER_START = 12;

    enum Kind {
        VILLAGE("О, смотри, деревня!", StructureTags.VILLAGE),
        OUTPOST("Гляди, аванпост разбойников.", BuiltinStructures.PILLAGER_OUTPOST),
        DESERT_PYRAMID("Ничего себе, храм в пустыне!", BuiltinStructures.DESERT_PYRAMID),
        JUNGLE_PYRAMID("Смотри, старый храм в джунглях!", BuiltinStructures.JUNGLE_TEMPLE),
        SWAMP_HUT("Глянь, избушка на болоте. Ведьмина, небось.", BuiltinStructures.SWAMP_HUT),
        IGLOO("О, иглу! Кто-то тут от мороза прятался.", BuiltinStructures.IGLOO),
        SHIPWRECK("Смотри, разбитый корабль!", StructureTags.SHIPWRECK),
        MONUMENT("Вот это да, целый дворец под водой!", BuiltinStructures.OCEAN_MONUMENT),
        MANSION("Ого, вот это особняк!", BuiltinStructures.WOODLAND_MANSION),
        RUINED_PORTAL("Гляди, разрушенный портал.", StructureTags.RUINED_PORTAL),
        ANCIENT_CITY("Ого, под землёй целый древний город!", BuiltinStructures.ANCIENT_CITY),
        TRIAL_CHAMBERS("Смотри-ка, это же испытательные залы!", BuiltinStructures.TRIAL_CHAMBERS),
        MINESHAFT("О, старая шахта! Кто-то тут копал до нас.", StructureTags.MINESHAFT),
        STRONGHOLD("Это же подземная крепость! Вот она какая.", BuiltinStructures.STRONGHOLD),
        FORTRESS("Смотри, адская крепость!", BuiltinStructures.FORTRESS),
        BASTION("Гляди, бастион пиглинов.", BuiltinStructures.BASTION_REMNANT),
        END_CITY("Ого, город! Прямо тут, в Крае!", BuiltinStructures.END_CITY);

        private final String line;
        /** By the tag where the game has one (a data pack's village is a village), else by the id; the other is null. */
        private final TagKey<Structure> tag;
        private final ResourceKey<Structure> id;

        Kind(String line, TagKey<Structure> tag) { this.line = line; this.tag = tag; this.id = null; }
        Kind(String line, ResourceKey<Structure> id) { this.line = line; this.tag = null; this.id = id; }
    }

    /** Null for a structure he has no word for: buried treasure, trail and ocean ruins, fossils, another mod's own. */
    static Kind kindOf(Holder<Structure> structure) {
        for (Kind kind : Kind.values()) if (kind.tag != null ? structure.is(kind.tag) : structure.is(kind.id)) return kind;
        return null;
    }

    /** What a dimension of the game can hold; another's own dimension may hold any. */
    private static final Set<Kind> NETHER = EnumSet.of(Kind.FORTRESS, Kind.BASTION, Kind.RUINED_PORTAL), END = EnumSet.of(Kind.END_CITY),
            OVERWORLD = EnumSet.complementOf(EnumSet.of(Kind.FORTRESS, Kind.BASTION, Kind.END_CITY));

    /** Blocks the ground of a world is not made of and the known structures are built with; the rest of them go by their tags. */
    private static final Set<Block> BUILT = Set.of(Blocks.COBBLESTONE, Blocks.MOSSY_COBBLESTONE, Blocks.SMOOTH_STONE, Blocks.BRICKS,
            Blocks.CUT_SANDSTONE, Blocks.CHISELED_SANDSTONE, Blocks.SMOOTH_SANDSTONE, Blocks.HAY_BLOCK, Blocks.BELL,
            Blocks.BOOKSHELF, Blocks.LECTERN, Blocks.COMPOSTER, Blocks.CAULDRON, Blocks.COBWEB, Blocks.IRON_BARS, Blocks.CHAIN,
            Blocks.OBSIDIAN, Blocks.CRYING_OBSIDIAN, Blocks.GOLD_BLOCK, Blocks.END_PORTAL_FRAME,
            Blocks.PRISMARINE, Blocks.PRISMARINE_BRICKS, Blocks.DARK_PRISMARINE, Blocks.SEA_LANTERN,
            Blocks.DEEPSLATE_BRICKS, Blocks.CRACKED_DEEPSLATE_BRICKS, Blocks.DEEPSLATE_TILES, Blocks.CRACKED_DEEPSLATE_TILES,
            Blocks.CHISELED_DEEPSLATE, Blocks.POLISHED_DEEPSLATE, Blocks.REINFORCED_DEEPSLATE, Blocks.SOUL_LANTERN,
            Blocks.TUFF_BRICKS, Blocks.CHISELED_TUFF_BRICKS, Blocks.CHISELED_TUFF, Blocks.POLISHED_TUFF, Blocks.TRIAL_SPAWNER, Blocks.VAULT,
            Blocks.NETHER_BRICKS, Blocks.CRACKED_NETHER_BRICKS, Blocks.CHISELED_NETHER_BRICKS, Blocks.RED_NETHER_BRICKS,
            Blocks.POLISHED_BLACKSTONE, Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS,
            Blocks.CHISELED_POLISHED_BLACKSTONE, Blocks.GILDED_BLACKSTONE,
            Blocks.PURPUR_BLOCK, Blocks.PURPUR_PILLAR, Blocks.END_STONE_BRICKS, Blocks.END_ROD);

    /**
     * A block of a building, not of the land: earth, a road, stone, sand, snow, leaves and a standing log inside a piece's box are no sight of it.
     * What he or the player sets down while digging (a torch, a bench, a chest) is left out.
     */
    private static boolean built(BlockState state, Kind kind) {
        return BUILT.contains(state.getBlock()) || kind == Kind.IGLOO && state.is(Blocks.SNOW_BLOCK)
                || state.is(BlockTags.PLANKS) || state.is(BlockTags.SLABS) || state.is(BlockTags.STAIRS) || state.is(BlockTags.WALLS)
                || state.is(BlockTags.FENCES) || state.is(BlockTags.FENCE_GATES) || state.is(BlockTags.DOORS) || state.is(BlockTags.TRAPDOORS)
                || state.is(BlockTags.BEDS) || state.is(BlockTags.WOOL) || state.is(BlockTags.WOOL_CARPETS) || state.is(BlockTags.ALL_SIGNS)
                || state.is(BlockTags.BANNERS) || state.is(BlockTags.RAILS) || state.is(BlockTags.STONE_BRICKS) || state.is(Tags.Blocks.STRIPPED_LOGS)
                || state.is(Tags.Blocks.GLASS_BLOCKS) || state.is(Tags.Blocks.GLASS_PANES);
    }

    /** One start near him, its pieces within sight. */
    private record Site(Kind kind, String id, long start, List<BoundingBox> pieces) { }

    private final CompanionEntity owner;
    private final Set<Kind> seen = EnumSet.noneOf(Kind.class);
    private long nextLook;
    /** A building his eyes have found and he has not named yet: it waits for the pause to be over while he is still by it. */
    private Site spotted;
    private long spottedAt;
    /** The kind of the line now on its way to the player, and the serial that line has: seen once the client says it took it. */
    private Kind pending;
    private int pendingSerial;
    private boolean on = true;

    CompanionBuildingSight(CompanionEntity owner) { this.owner = owner; }

    /** Saved with him and kept over a death (CompanionEntityNbt), so a new body keeps to it before the client's next sync. */
    static final String SETTING = "BuildingCall";

    /** The player's setting. Switched off, what he has seen and not yet named is forgotten; a line already on its way still counts. */
    public static void configure(CompanionEntity companion, boolean on) { companion.social.buildingSight.set(on); }

    private void set(boolean on) {
        this.on = on;
        if (!on) spotted = null;
    }

    /**
     * From the social tick, ahead of the ordinary topics: at most once in five seconds, and no more once every kind of this dimension is
     * named. The look does not wait for the pause between his remarks: one look finds a village he stands in only about one time in
     * four, and at one look a pause the ordinary topics would take pause after pause. What he has seen waits half a minute at
     * most for his turn to speak, and is dropped if he has gone from that very building by then. A kind is spent only when its
     * word is said: a line the client drops comes again after the ordinary pause. True when he spoke.
     */
    boolean look(CompanionSocial social) {
        long now = owner.level().getGameTime();
        var player = owner.getOwnerPlayer();
        if (!on || !(owner.level() instanceof ServerLevel level) || player == null || player.level() != level
                || owner.hasEffect(MobEffects.BLINDNESS) || owner.hasEffect(MobEffects.DARKNESS)) return false;
        var possible = level.dimension() == Level.OVERWORLD ? OVERWORLD : level.dimension() == Level.NETHER ? NETHER
                : level.dimension() == Level.END ? END : EnumSet.allOf(Kind.class);
        if (seen.containsAll(possible)) return false;
        // Not in the tick of the look round for ore.
        if (now >= nextLook && owner.tickCount % 200 != 0) {
            nextLook = now + 100;
            Site found = inSight(level);
            if (found != null) { spotted = found; spottedAt = now; }
        }
        if (spotted == null || !social.remarkDue()) return false;
        Site site = spotted;
        spotted = null;
        if (now - spottedAt > FRESH
                || sites(level, owner.getEyePosition()).stream().noneMatch(near -> near.start == site.start && near.id.equals(site.id))
                || !social.remark("building:" + site.kind.name(), site.kind.line)) return false;
        pending = site.kind;
        pendingSerial = social.socialSequence();
        CompanionDiagnostics.event("", "instant_line", "line", "BUILDING", "building", site.id);
        return true;
    }

    /** The client said or wrote the ready line of this serial (on the server thread). */
    public static void heard(CompanionEntity companion, int serial) {
        CompanionBuildingSight sight = companion.social.buildingSight;
        if (sight.pending == null || serial != sight.pendingSerial) return;
        sight.seen.add(sight.pending);
        sight.pending = null;
    }

    /** Named by another road (the boat trip): no first sight of it any more. */
    void named(Kind kind) { seen.add(kind); }

    /** The first building of a kind not yet named that his eyes reach in this look. */
    private Site inSight(ServerLevel level) {
        Vec3 eye = owner.getEyePosition();
        List<Site> sites = sites(level, eye);
        if (sites.isEmpty()) return null;
        var random = owner.getRandom();
        Collections.shuffle(sites, new java.util.Random(random.nextLong()));
        int[] rays = new int[1];
        int samples = 0;
        for (Site site : sites) {
            int share = Math.min(rays[0] + RAYS_PER_START, RAYS_PER_LOOK);
            for (int i = 0; i < SAMPLES_PER_START && samples < SAMPLES_PER_LOOK && rays[0] < share; i++, samples++) {
                BoundingBox box = site.pieces.get(random.nextInt(site.pieces.size()));
                BlockPos pos = new BlockPos(box.minX() + random.nextInt(box.getXSpan()), box.minY() + random.nextInt(box.getYSpan()),
                        box.minZ() + random.nextInt(box.getZSpan()));
                if (eye.distanceToSqr(pos.getCenter()) > SIGHT * SIGHT) continue;
                var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
                if (chunk != null && built(chunk.getBlockState(pos), site.kind) && loaded(level, BlockPos.containing(eye), pos)
                        && CompanionOre.visible(level, eye, pos, SIGHT, WATER, open -> lit(level, eye, open), rays, share)) return site;
            }
        }
        return null;
    }

    /** The starts the loaded chunks round him name, of kinds still to be named, with their pieces within sight. */
    private List<Site> sites(ServerLevel level, Vec3 eye) {
        var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        ChunkPos here = owner.chunkPosition();
        Map<Structure, Set<Long>> starts = new LinkedHashMap<>();
        for (int x = here.x - CHUNKS; x <= here.x + CHUNKS; x++) for (int z = here.z - CHUNKS; z <= here.z + CHUNKS; z++) {
            var chunk = level.getChunkSource().getChunkNow(x, z);
            if (chunk == null) continue;
            chunk.getAllReferences().forEach((structure, references) -> {
                for (long at : references) starts.computeIfAbsent(structure, unused -> new LinkedHashSet<>()).add(at);
            });
        }
        List<Site> sites = new ArrayList<>();
        starts.forEach((structure, positions) -> {
            Kind kind = kindOf(registry.wrapAsHolder(structure));
            if (kind == null || seen.contains(kind)) return;
            for (long at : positions) {
                var chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(at), ChunkPos.getZ(at));
                var start = chunk == null ? null : chunk.getStartForStructure(structure);
                if (start == null || !start.isValid()) continue;
                var boxes = kind == Kind.IGLOO ? Stream.ofNullable(igloo(level, start.getPieces().getLast()))
                        : start.getPieces().stream().map(StructurePiece::getBoundingBox);
                List<BoundingBox> near = boxes.filter(box -> distanceSqr(box, eye) <= SIGHT * SIGHT).toList();
                if (!near.isEmpty()) sites.add(new Site(kind, String.valueOf(registry.getKey(structure)), at, near));
            }
        });
        return sites;
    }

    /**
     * A save puts an igloo's pieces back at height 90 (the game keeps the position from before it was set on the ground), wherever it
     * stands. Its top piece, the last one, gives the columns; the roof over the middle gives the height. The shaft and the cellar are left
     * out. Null while the chunk of the middle is not loaded.
     */
    private static BoundingBox igloo(ServerLevel level, StructurePiece top) {
        BoundingBox box = top.getBoundingBox();
        BlockPos middle = box.getCenter();
        var chunk = level.getChunkSource().getChunkNow(middle.getX() >> 4, middle.getZ() >> 4);
        if (chunk == null) return null;
        int roof = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, middle.getX() & 15, middle.getZ() & 15);
        return new BoundingBox(box.minX(), roof - 4, box.minZ(), box.maxX(), roof, box.maxZ());
    }

    /** Farther than a few blocks he needs light on a face, as on the boat trip; a dimension with no sky (Nether, End) glows by itself. */
    private static boolean lit(ServerLevel level, Vec3 eye, BlockPos open) {
        return !level.dimensionType().hasSkyLight() || eye.distanceToSqr(open.getCenter()) <= 9 || level.getMaxLocalRawBrightness(open) >= 4;
    }

    private static double distanceSqr(BoundingBox box, Vec3 eye) {
        double x = eye.x - Math.clamp(eye.x, box.minX(), box.maxX() + 1), y = eye.y - Math.clamp(eye.y, box.minY(), box.maxY() + 1),
                z = eye.z - Math.clamp(eye.z, box.minZ(), box.maxZ() + 1);
        return x * x + y * y + z * z;
    }

    /** Every chunk between him and the cell is loaded, so the ray to it loads none. */
    static boolean loaded(ServerLevel level, BlockPos from, BlockPos to) {
        for (int x = Math.min(from.getX(), to.getX()) - 1 >> 4; x <= Math.max(from.getX(), to.getX()) + 1 >> 4; x++)
            for (int z = Math.min(from.getZ(), to.getZ()) - 1 >> 4; z <= Math.max(from.getZ(), to.getZ()) + 1 >> 4; z++)
                if (level.getChunkSource().getChunkNow(x, z) == null) return false;
        return true;
    }

    void save(CompoundTag tag) {
        ListTag kinds = new ListTag();
        for (Kind kind : seen) kinds.add(StringTag.valueOf(kind.name()));
        tag.put(KEY, kinds);
        tag.putBoolean(SETTING, on);
    }

    /** An old save has no record: nothing seen yet, and on. A body just read looks at its first chance. */
    void load(CompoundTag tag) {
        seen.clear(); nextLook = 0; pending = null; spotted = null;
        set(!tag.contains(SETTING) || tag.getBoolean(SETTING));
        for (Tag entry : tag.getList(KEY, Tag.TAG_STRING))
            for (Kind kind : Kind.values()) if (kind.name().equals(entry.getAsString())) seen.add(kind);
    }
}
