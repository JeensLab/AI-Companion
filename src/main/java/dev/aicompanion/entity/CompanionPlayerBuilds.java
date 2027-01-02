package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * Where each player builds: sites of the blocks he set down himself, chests above all. Kept in the world's save and not in Oleg:
 * the base often stands before he is summoned, and he may be dead or unloaded while the player builds.
 */
public final class CompanionPlayerBuilds extends SavedData {
    private static final Factory<CompanionPlayerBuilds> FACTORY = new Factory<>(CompanionPlayerBuilds::new, CompanionPlayerBuilds::load, null);
    /** What is set down this close to the middle of a site belongs to it. */
    private static final int SITE_RADIUS = 16;
    /** One chest on the surface reaches it alone; plain blocks need a real small building, a bridge or a shaft of cobble stays below it. */
    static final int HOME_SCORE = 40;
    /** This much natural ground over a chest makes it a stash in a mine, not a home; a player's roof is not ground, and a dug-in base has its own blocks to count. */
    private static final int GROUND_COVER = 3;
    private static final int STATION_POINTS = 8;
    private static final int MAX_POINTS = 4096;
    private static final int MAX_OWNERS = 64;
    private static final int MAX_SITES = 8;
    private static final int MAX_CHESTS = 16;
    /** Raw stone set down that is remembered block by block, the newest kept: his paths and walls of granite or andesite. */
    private static final int MAX_STONES = 1024;
    /** Natural ground (dirt, stone, sand, ore) the player set down, in any dimension, block by block, the oldest forgotten: a wall of his is not dug through (CompanionDigging). */
    private static final int MAX_PLACED = 4096;
    /** Cells of prison halls' doors where players set down an iron door of their own; none is forgotten to make room, a full record refuses every door instead. */
    private static final int MAX_DOORS = 256;

    private static final class Site {
        final String dimension;
        long sumX, sumY, sumZ;
        int blocks, points;
        long lastBuilt;
        final List<BlockPos> chests = new ArrayList<>();
        final List<BlockPos> stashes = new ArrayList<>();

        Site(String dimension) { this.dimension = dimension; }

        /** Chests in a mine weigh as one station however many: a sorting room down there is still no home. */
        int score() { return points + chests.size() * HOME_SCORE + (stashes.isEmpty() ? 0 : STATION_POINTS); }
        BlockPos middle() {
            int n = Math.max(1, blocks);
            return new BlockPos((int)(sumX / n), (int)(sumY / n), (int)(sumZ / n));
        }
        boolean takesIn(BlockPos pos) {
            BlockPos middle = middle();
            return Math.abs(pos.getY() - middle.getY()) <= SITE_RADIUS
                    && Math.hypot(pos.getX() - middle.getX(), pos.getZ() - middle.getZ()) <= SITE_RADIUS;
        }
        void add(BlockPos pos, boolean chest, boolean buried, int worth, long now) {
            sumX += pos.getX(); sumY += pos.getY(); sumZ += pos.getZ(); blocks++;
            lastBuilt = now;
            List<BlockPos> kept = buried ? stashes : chests;
            if (chest) { if (kept.size() < MAX_CHESTS && !kept.contains(pos)) kept.add(pos.immutable()); }
            else points = Math.min(MAX_POINTS, points + worth);
        }
        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("Dimension", dimension);
            tag.putLong("SumX", sumX); tag.putLong("SumY", sumY); tag.putLong("SumZ", sumZ);
            tag.putInt("Blocks", blocks); tag.putInt("Points", points); tag.putLong("LastBuilt", lastBuilt);
            tag.put("Chests", new LongArrayTag(chests.stream().mapToLong(BlockPos::asLong).toArray()));
            tag.put("Stashes", new LongArrayTag(stashes.stream().mapToLong(BlockPos::asLong).toArray()));
            return tag;
        }
        static Site load(CompoundTag tag) {
            Site site = new Site(tag.getString("Dimension"));
            site.sumX = tag.getLong("SumX"); site.sumY = tag.getLong("SumY"); site.sumZ = tag.getLong("SumZ");
            site.blocks = Math.max(0, tag.getInt("Blocks"));
            site.points = Math.clamp(tag.getInt("Points"), 0, MAX_POINTS);
            site.lastBuilt = tag.getLong("LastBuilt");
            long[] chests = tag.getLongArray("Chests");
            for (int i = 0; i < Math.min(MAX_CHESTS, chests.length); i++) site.chests.add(BlockPos.of(chests[i]));
            long[] stashes = tag.getLongArray("Stashes");
            for (int i = 0; i < Math.min(MAX_CHESTS, stashes.length); i++) site.stashes.add(BlockPos.of(stashes[i]));
            return site;
        }
    }

    private final Map<UUID, List<Site>> owners = new LinkedHashMap<>();
    /** The cells of the overworld where he set down the stone Oleg digs by name (CompanionPickable.stone), as BlockPos longs. */
    private final Map<UUID, LinkedHashSet<Long>> stones = new LinkedHashMap<>();
    /** The natural blocks he set down, by player and dimension, as BlockPos longs. */
    private record Placed(UUID player, String dimension) { }
    private final Map<Placed, LinkedHashSet<Long>> placed = new LinkedHashMap<>();
    /** Cells of a standing pillar support: the player's mark there is kept until the support is cleaned up. */
    private final Map<Placed, LinkedHashSet<Long>> pinned = new LinkedHashMap<>();
    /**
     * The lower cells of the iron doors players set down in place of a prison hall's (the only doors Oleg could ever break, CompanionIronDoors),
     * as BlockPos longs. Kept after the door is gone: a stale cell only makes him refuse.
     */
    private final LinkedHashSet<Long> doors = new LinkedHashSet<>();
    /** A door did not fit the record: from then on no door can be proven the world's. Saved. */
    private boolean doorsOverflowed;

    public static CompanionPlayerBuilds get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "aicompanion_player_builds");
    }

    /** A block the player set down himself. Filling a hole, a pillar of soil and torches in a mine say nothing about a home. */
    public void record(UUID player, ServerLevel level, BlockPos pos, BlockState state) {
        // Obsidian and iron bars of a player's are told from an End tower's and its cage's only by this record (CompanionCrystalCage.theirs).
        // End stone is the rock of the End: a column of his out there is told from it only by this record (CompanionRecovery digs steps up in rock).
        // A mineshaft's own kinds of block set inside one are told from its timber only by this record (CompanionShaftPlan.nearBuilt).
        if (CompanionDigging.natural(state) || state.is(BlockTags.LOGS) || CompanionPillarPlan.isSoilBlock(state.getBlock()) || CompanionRecovery.netherTop(state) || state.is(Blocks.OBSIDIAN) || state.is(Blocks.END_STONE) || state.is(Blocks.IRON_BARS)
                || CompanionShaftPlan.mineshaftMade(state) && CompanionShaftPlan.mineshaftReaches(level, pos)) {
            Placed key = new Placed(player, level.dimension().location().toString());
            LinkedHashSet<Long> cells = placed.remove(key);
            if (cells == null) cells = new LinkedHashSet<>();
            placed.put(key, cells);
            cells.remove(pos.asLong());
            cells.add(pos.asLong());
            // ponytail: the oldest cells are forgotten past MAX_PLACED, so a wall of his older than 4096 later blocks may be dug. Upgrade: drop the cells where his block is gone first, as the stones.
            while (cells.size() > MAX_PLACED) {
                LinkedHashSet<Long> hold = pinned.get(key);
                Long victim = null;
                for (Long cell : cells) if (hold == null || !hold.contains(cell)) { victim = cell; break; }
                if (victim == null) break;
                cells.remove(victim);
            }
            while (placed.size() > MAX_OWNERS * 3) {
                Placed victim = placed.keySet().stream().filter(other -> !pinned.containsKey(other)).findFirst().orElse(null);
                if (victim == null) break;
                placed.remove(victim);
            }
            setDirty();
        }
        if (level.dimension() == Level.OVERWORLD && CompanionPickable.stone(state.getBlock())) {
            LinkedHashSet<Long> placed = stones.remove(player);
            if (placed == null) placed = new LinkedHashSet<>();
            stones.put(player, placed);
            placed.remove(pos.asLong());
            placed.add(pos.asLong());
            // Full: the cells where his stone is gone (a pillar climbed and broken again) go first, then the oldest.
            if (placed.size() > MAX_STONES) placed.removeIf(cell -> level.isLoaded(BlockPos.of(cell)) && !CompanionPickable.stone(level.getBlockState(BlockPos.of(cell)).getBlock()));
            while (placed.size() > MAX_STONES) placed.remove(placed.iterator().next());
            while (stones.size() > MAX_OWNERS) stones.remove(stones.keySet().iterator().next());
            setDirty();
        }
        if (level.dimension() == Level.OVERWORLD && state.getBlock() instanceof DoorBlock door && !door.type().canOpenByHand()) {
            BlockPos cell = CompanionIronDoors.lower(state, pos);
            if (!CompanionIronDoors.worldsDoor(level, cell).isAir()) rememberDoor(cell);
        }
        boolean chest = state.getBlock() instanceof ChestBlock;
        if (!chest && (filler(state) || state.getCollisionShape(level, pos).isEmpty())) return;
        String dimension = level.dimension().location().toString();
        List<Site> sites = owners.remove(player);
        if (sites == null) sites = new ArrayList<>();
        owners.put(player, sites); // the newest builder last: the oldest goes first below
        Site site = sites.stream().filter(known -> known.dimension.equals(dimension) && known.takesIn(pos))
                .min(Comparator.comparingDouble(known -> known.middle().distSqr(pos))).orElse(null);
        if (site == null) {
            site = new Site(dimension);
            sites.add(site);
        }
        site.add(pos, chest, chest && buried(level, pos), station(state) ? STATION_POINTS : 1, level.getGameTime());
        Site kept = site;
        while (sites.size() > MAX_SITES) sites.stream().filter(other -> other != kept).min(Comparator.comparingInt(Site::score)).ifPresent(sites::remove);
        while (owners.size() > MAX_OWNERS) owners.remove(owners.keySet().iterator().next());
        setDirty();
    }

    /** The world's new player gets what the old one has built beside his own; the old one keeps his. A place where both have built stays one. */
    void handOver(UUID from, UUID to) {
        join(stones, from, to);
        for (Placed key : List.copyOf(placed.keySet())) if (key.player().equals(from)) join(placed, key, new Placed(to, key.dimension()));
        for (Placed key : List.copyOf(pinned.keySet())) if (key.player().equals(from)) {
            join(pinned, key, new Placed(to, key.dimension()));
            pinned.remove(key); // the companion whose supports these are goes over: only he unpins them
        }
        List<Site> mine = owners.computeIfAbsent(to, key -> new ArrayList<>());
        for (Site site : owners.getOrDefault(from, List.of())) {
            Site same = mine.stream().filter(known -> known.dimension.equals(site.dimension) && known.takesIn(site.middle())).findFirst().orElse(null);
            if (same == null) { mine.add(Site.load(site.save())); continue; }
            same.points = Math.max(same.points, site.points);
            same.lastBuilt = Math.max(same.lastBuilt, site.lastBuilt);
            for (BlockPos chest : site.chests) if (same.chests.size() < MAX_CHESTS && !same.chests.contains(chest)) same.chests.add(chest);
            for (BlockPos stash : site.stashes) if (same.stashes.size() < MAX_CHESTS && !same.stashes.contains(stash)) same.stashes.add(stash);
        }
        while (mine.size() > MAX_SITES) mine.stream().min(Comparator.comparingInt(Site::score)).ifPresent(mine::remove);
        setDirty();
    }

    /** His own cells last: past the limit the oldest go first (record). */
    private static <K> void join(Map<K, LinkedHashSet<Long>> cells, K from, K to) {
        if (!cells.containsKey(from)) return;
        LinkedHashSet<Long> both = new LinkedHashSet<>(cells.get(from)), own = cells.getOrDefault(to, new LinkedHashSet<>());
        both.removeAll(own);
        both.addAll(own);
        cells.put(to, both);
    }

    void rememberDoor(BlockPos lower) {
        if (doors.contains(lower.asLong())) return;
        if (doors.size() < MAX_DOORS) doors.add(lower.asLong());
        else doorsOverflowed = true;
        setDirty();
    }

    private static boolean buried(ServerLevel level, BlockPos pos) {
        int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, pos.getX(), pos.getZ());
        int cover = 0;
        for (BlockPos.MutableBlockPos at = pos.mutable(); at.move(0, 1, 0).getY() < top && cover < GROUND_COVER; )
            if (level.getBlockState(at).is(BlockTags.OVERWORLD_CARVER_REPLACEABLES)) cover++;
        return cover >= GROUND_COVER;
    }

    private static boolean filler(BlockState state) {
        return state.is(BlockTags.DIRT) || state.is(BlockTags.SAND) || state.is(Blocks.GRAVEL) || state.is(Blocks.NETHERRACK);
    }

    private static boolean station(BlockState state) {
        Block block = state.getBlock();
        return block instanceof DoorBlock || block instanceof BedBlock || state.is(Blocks.CRAFTING_TABLE) || state.is(Blocks.FURNACE);
    }

    /** His home in this dimension: the site with the most behind it, its first chest if it has one; null while nothing reaches a home. */
    BlockPos home(UUID player, ServerLevel level) {
        Site best = here(player, level).stream().filter(site -> site.score() >= HOME_SCORE)
                .max(Comparator.comparingInt(Site::score).thenComparingLong(site -> site.lastBuilt)).orElse(null);
        if (best == null) return null;
        return !best.chests.isEmpty() ? best.chests.getFirst() : !best.stashes.isEmpty() ? best.stashes.getFirst() : best.middle();
    }

    /** The chests he set down in this dimension, as far as the loaded world still shows them. */
    List<BlockPos> chests(UUID player, ServerLevel level) {
        return here(player, level).stream().flatMap(site -> Stream.concat(site.chests.stream(), site.stashes.stream())).toList();
    }

    /** The stone he set down himself in the overworld (a path, a wall of andesite), as a test of a cell: never dug by name for him. */
    java.util.function.Predicate<BlockPos> placedStone(UUID player, ServerLevel level) {
        LinkedHashSet<Long> placed = stones.get(player);
        // Only while his stone stands there: a flower grown later where he once set a block is no stone of his.
        return placed == null || level.dimension() != Level.OVERWORLD ? pos -> false
                : pos -> placed.contains(pos.asLong()) && CompanionPickable.stone(level.getBlockState(pos).getBlock());
    }

    /**
     * Whether the iron door in this lower cell of a prison hall's, in the overworld, may be a player's: one set it down there, or the record
     * overflowed. No door of a player's is ever broken (CompanionIronDoors).
     */
    boolean placedDoor(BlockPos lower) { return doorsOverflowed || doors.contains(lower.asLong()); }

    /** Natural blocks and logs the player set down in this dimension, protected from digging and woodcutting. */
    public java.util.function.Predicate<BlockPos> placedNatural(UUID player, ServerLevel level) {
        LinkedHashSet<Long> cells = placed.get(new Placed(player, level.dimension().location().toString()));
        return cells == null ? pos -> false : pos -> cells.contains(pos.asLong());
    }

    /** As {@link #placedNatural}, of every player: on a shared world another's work is no more Oleg's to cut than his owner's. */
    Predicate<BlockPos> anyonesPlaced(ServerLevel level) {
        String dimension = level.dimension().location().toString();
        List<LinkedHashSet<Long>> cells = placed.entrySet().stream().filter(entry -> entry.getKey().dimension().equals(dimension)).map(Map.Entry::getValue).toList();
        return pos -> cells.stream().anyMatch(set -> set.contains(pos.asLong()));
    }

    /** As {@link #sites}, of every player. */
    Predicate<BlockPos> anyonesSites(ServerLevel level) {
        List<Predicate<BlockPos>> homes = List.copyOf(owners.keySet()).stream().map(player -> sites(player, level)).toList();
        return pos -> homes.stream().anyMatch(home -> home.test(pos));
    }

    /** A support the companion set here itself replaces the player's earlier block at this cell. */
    void forgetSupport(UUID player, ServerLevel level, BlockPos pos) {
        LinkedHashSet<Long> cells = placed.get(new Placed(player, level.dimension().location().toString()));
        if (cells != null && cells.remove(pos.asLong())) setDirty();
        if (level.dimension() == Level.OVERWORLD) {
            LinkedHashSet<Long> stone = stones.get(player);
            if (stone != null && stone.remove(pos.asLong())) setDirty();
        }
    }

    /** Keep the player's mark on this standing support cell from being evicted before cleanup ends. */
    public void pinSupport(UUID player, ServerLevel level, BlockPos pos) {
        pinned.computeIfAbsent(new Placed(player, level.dimension().location().toString()), key -> new LinkedHashSet<>()).add(pos.asLong());
        setDirty();
    }

    /** The support is gone: its cell is ordinary player build history again. */
    public void unpinSupport(UUID player, ServerLevel level, BlockPos pos) {
        Placed key = new Placed(player, level.dimension().location().toString());
        LinkedHashSet<Long> cells = pinned.get(key);
        if (cells != null && cells.remove(pos.asLong())) {
            if (cells.isEmpty()) pinned.remove(key);
            setDirty();
        }
    }

    /** Whether this cell of a standing support is pinned against history eviction. */
    public boolean isPinned(UUID player, ServerLevel level, BlockPos pos) {
        LinkedHashSet<Long> cells = pinned.get(new Placed(player, level.dimension().location().toString()));
        return cells != null && cells.contains(pos.asLong());
    }

    /** Keep only the really saved supports of this owner and dimension in the pin table. */
    void reconcilePinned(UUID player, ServerLevel level, java.util.Set<Long> active) {
        Placed key = new Placed(player, level.dimension().location().toString());
        LinkedHashSet<Long> cells = pinned.get(key);
        if (cells == null) return;
        if (cells.retainAll(active)) setDirty();
        if (cells.isEmpty()) pinned.remove(key);
    }

    /** His buildings in this dimension (sites that reach a home), as a test of a cell: what lies there is his (CompanionObsidian leaves it). Taken once for many cells. */
    java.util.function.Predicate<BlockPos> sites(UUID player, ServerLevel level) {
        // A few cobblestones set by a lava flow are no building: they hid the lava from him (second review 08.11).
        List<Site> here = here(player, level).stream().filter(site -> site.score() >= HOME_SCORE).toList();
        return pos -> here.stream().anyMatch(site -> site.takesIn(pos));
    }

    /**
     * Whether {@code pos} lies in a building of his or by a chest of his in this dimension: the test for an iron door (CompanionIronDoors). Under
     * rock, as in any stronghold, his chests are stashes and never make a home, so one is enough here; a few plain blocks with no chest are not.
     */
    boolean homeOrChest(UUID player, ServerLevel level, BlockPos pos) {
        return here(player, level).stream().anyMatch(site -> site.takesIn(pos) && (site.score() >= HOME_SCORE || !site.stashes.isEmpty()));
    }

    private List<Site> here(UUID player, ServerLevel level) {
        List<Site> sites = owners.get(player);
        if (sites == null) return List.of();
        String dimension = level.dimension().location().toString();
        // Not ||: both lists are pruned every time.
        for (Site site : sites) if (site.dimension.equals(dimension) && (site.chests.removeIf(pos -> gone(level, pos)) | site.stashes.removeIf(pos -> gone(level, pos)))) setDirty();
        return sites.stream().filter(site -> site.dimension.equals(dimension)).toList();
    }

    private static boolean gone(ServerLevel level, BlockPos pos) {
        return level.hasChunkAt(pos) && !(level.getBlockState(pos).getBlock() instanceof ChestBlock);
    }

    static CompanionPlayerBuilds load(CompoundTag tag, HolderLookup.Provider registries) {
        CompanionPlayerBuilds data = new CompanionPlayerBuilds();
        ListTag saved = tag.getList("Owners", Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(MAX_OWNERS, saved.size()); i++) {
            CompoundTag entry = saved.getCompound(i);
            if (!entry.hasUUID("Id")) continue;
            List<Site> sites = new ArrayList<>();
            ListTag list = entry.getList("Sites", Tag.TAG_COMPOUND);
            for (int j = 0; j < Math.min(MAX_SITES, list.size()); j++) sites.add(Site.load(list.getCompound(j)));
            data.owners.put(entry.getUUID("Id"), sites);
        }
        // Saves before 17.11 have none: the stone set down before then is known by the home sites only.
        ListTag stones = tag.getList("Stones", Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(MAX_OWNERS, stones.size()); i++) {
            CompoundTag entry = stones.getCompound(i);
            if (!entry.hasUUID("Id")) continue;
            LinkedHashSet<Long> placed = new LinkedHashSet<>();
            long[] cells = entry.getLongArray("Cells");
            for (int j = Math.max(0, cells.length - MAX_STONES); j < cells.length; j++) placed.add(cells[j]);
            data.stones.put(entry.getUUID("Id"), placed);
        }
        // Saves before the iron doors (ticket 35) have none: a door he set down then is known by the sites only.
        long[] doors = tag.getLongArray("Doors");
        for (int i = 0; i < Math.min(MAX_DOORS, doors.length); i++) data.doors.add(doors[i]);
        data.doorsOverflowed = tag.getBoolean("DoorsOverflowed") || doors.length > MAX_DOORS;
        // Saves before the digging on the way have none: the blocks he set down before then are known by the stone and the sites only.
        ListTag natural = tag.getList("Placed", Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(MAX_OWNERS * 3, natural.size()); i++) {
            CompoundTag entry = natural.getCompound(i);
            if (!entry.hasUUID("Id")) continue;
            LinkedHashSet<Long> cells = new LinkedHashSet<>();
            long[] blocks = entry.getLongArray("Cells");
            for (int j = Math.max(0, blocks.length - MAX_PLACED); j < blocks.length; j++) cells.add(blocks[j]);
            data.placed.put(new Placed(entry.getUUID("Id"), entry.getString("Dimension")), cells);
        }
        ListTag pinned = tag.getList("Pinned", Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(MAX_OWNERS * 3, pinned.size()); i++) {
            CompoundTag entry = pinned.getCompound(i);
            if (!entry.hasUUID("Id")) continue;
            LinkedHashSet<Long> cells = new LinkedHashSet<>();
            long[] blocks = entry.getLongArray("Cells");
            for (int j = Math.max(0, blocks.length - MAX_PLACED); j < blocks.length; j++) cells.add(blocks[j]);
            data.pinned.put(new Placed(entry.getUUID("Id"), entry.getString("Dimension")), cells);
        }
        return data;
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag saved = new ListTag();
        owners.forEach((id, sites) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Id", id);
            ListTag list = new ListTag();
            sites.forEach(site -> list.add(site.save()));
            entry.put("Sites", list);
            saved.add(entry);
        });
        tag.put("Owners", saved);
        ListTag placed = new ListTag();
        stones.forEach((id, cells) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Id", id);
            entry.put("Cells", new LongArrayTag(cells.stream().mapToLong(Long::longValue).toArray()));
            placed.add(entry);
        });
        tag.put("Stones", placed);
        ListTag natural = new ListTag();
        this.placed.forEach((key, cells) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Id", key.player());
            entry.putString("Dimension", key.dimension());
            entry.put("Cells", new LongArrayTag(cells.stream().mapToLong(Long::longValue).toArray()));
            natural.add(entry);
        });
        tag.put("Placed", natural);
        ListTag pinned = new ListTag();
        this.pinned.forEach((key, cells) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Id", key.player());
            entry.putString("Dimension", key.dimension());
            entry.put("Cells", new LongArrayTag(cells.stream().mapToLong(Long::longValue).toArray()));
            pinned.add(entry);
        });
        tag.put("Pinned", pinned);
        tag.put("Doors", new LongArrayTag(doors.stream().mapToLong(Long::longValue).toArray()));
        tag.putBoolean("DoorsOverflowed", doorsOverflowed);
        return tag;
    }
}
