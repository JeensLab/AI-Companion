package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;

/** Bounded persistent facts about observed/placed blocks; unloaded terrain remains unknown. */
final class CompanionPlaces {
    private record Place(String dimension, BlockPos pos, String block, boolean placed) { }
    private record HomePlace(String dimension, BlockPos pos) { }
    /** Where home is, and what makes it home. */
    record Home(BlockPos pos, String source) {
        /** Worked out by him (a build of the player's, his own hut), not said by the player. */
        boolean guessed() { return source.equals(PLAYER_BUILDS) || source.equals(OWN_HOUSE); }
    }
    private static final String PLAYER_BUILDS = "здесь строит игрок", OWN_HOUSE = "мой достроенный дом";
    private static final int HOME_FINDS = 16;
    private static final int HOME_FINDS_FROM = 24;
    private static final int HOME_FINDS_MAX = 24;
    static final String LANDSCAPE_DISABLED = "Понимание ландшафта выключено в настройках поведения.";
    private final CompanionEntity owner;
    final CompanionCaveTrail caveTrail = new CompanionCaveTrail();
    final dev.aicompanion.terrain.LandmarkMemory landmarks = new dev.aicompanion.terrain.LandmarkMemory();
    private final dev.aicompanion.terrain.LandmarkObserver observer = new dev.aicompanion.terrain.LandmarkObserver();
    private boolean landscapeUnderstanding = true;
    private String sharedKinds = "";
    private final LinkedHashMap<String, Place> places = new LinkedHashMap<>();
    private long nextDiscovery;
    private HomePlace namedHome;

    CompanionPlaces(CompanionEntity owner) { this.owner = owner; }
    boolean landscapeUnderstanding() { return landscapeUnderstanding; }

    void setLandscapeUnderstanding(boolean enabled) {
        if (landscapeUnderstanding == enabled) return;
        landscapeUnderstanding = enabled;
        observer.reset();
        if (!enabled && (owner.work.job == CompanionWork.Job.SURVEY || owner.work.job == CompanionWork.Job.GUIDE))
            owner.work.finish(CompanionActionResult.cancelled(LANDSCAPE_DISABLED));
        sharedKinds = landscapeKinds();
        owner.refreshPlaces();
    }

    void tick() {
        if (owner.level() instanceof ServerLevel level) caveTrail.sample(owner, level);
        if (landscapeUnderstanding && owner.getOwnerId() != null && owner.canCollectItems() && owner.getTarget() == null && !owner.isSelfRescuing())
            observer.tick(owner, this::observeLandmark);
        String kinds = landscapeKinds();
        boolean periodic = owner.tickCount % 100 == 0;
        if (periodic) {
            discoverHome();
            owner.refreshTraders();
        }
        if (periodic || !kinds.equals(sharedKinds)) {
            sharedKinds = kinds;
            owner.refreshPlaces();
        }
    }

    private String landscapeKinds() {
        return landscapeUnderstanding ? landmarks.witnessedKinds(owner.level().dimension().location()) : "";
    }

    private void observeLandmark(String kind, BlockPos pos) {
        landmarks.observe(dimension(), kind, pos, owner.blockPosition(), owner.level().getGameTime());
    }

    /** The refusal to make obsidian with the lava he saw himself named in it; «веди туда» goes there then. A pool gone cold since is forgotten. */
    CompanionObtain.Plan withLava(CompanionObtain.Plan plan) {
        if (!landscapeUnderstanding || !CompanionObtain.NO_LAVA.equals(plan.refusal())) return plan;
        for (dev.aicompanion.terrain.LandmarkMemory.Entry seen; (seen = landmarks.recall(dimension(), "lava")) != null; landmarks.forget(seen)) {
            if (!owner.level().hasChunkAt(seen.pos()) || owner.level().getBlockState(seen.pos()).is(net.minecraft.world.level.block.Blocks.LAVA) && owner.level().getFluidState(seen.pos()).isSource())
                return new CompanionObtain.Plan(plan.steps(), "Рядом нет ни обсидиана, ни лавы. " + seen.descriptionFrom(owner.blockPosition()) + " Скажи «веди туда» — отведу.");
        }
        return plan;
    }

    private String dimension() { return owner.level().dimension().location().toString(); }
    private String key(String dimension, BlockPos pos) { return dimension + ":" + pos.asLong(); }
    void remember(BlockPos pos, boolean placed) {
        if (owner.level().isClientSide || !owner.level().hasChunkAt(pos)) return;
        String block = BuiltInRegistries.BLOCK.getKey(owner.level().getBlockState(pos).getBlock()).toString();
        if (block.equals("minecraft:air")) return;
        String key = key(dimension(), pos);
        Place previous = places.get(key);
        places.put(key, new Place(dimension(), pos.immutable(), block, placed || previous != null && previous.block.equals(block) && previous.placed));
        if (previous == null || !previous.block.equals(block) || placed && !previous.placed)
            dev.aicompanion.CompanionDiagnostics.event(owner.diagnosticTrace(), "place_remembered", "entity", owner.getUUID(),
                    "dimension", dimension(), "position", pos, "block", block, "placedByCompanion", placed);
        while (places.size() > 256) {
            String oldest = places.entrySet().stream().filter(entry -> !workplace(entry.getValue().block)).map(java.util.Map.Entry::getKey).findFirst()
                    .or(() -> places.entrySet().stream().filter(entry -> !entry.getValue().placed).map(java.util.Map.Entry::getKey).findFirst())
                    .orElse(places.keySet().iterator().next());
            places.remove(oldest);
        }
    }
    private static boolean workplace(String id) { return id.equals("minecraft:crafting_table") || id.equals("minecraft:chest") || id.equals("minecraft:furnace") || id.equals(CompanionPortalBuild.PORTAL); }
    private void validateLoaded() {
        places.values().removeIf(place -> place.dimension.equals(dimension()) && owner.level().hasChunkAt(place.pos)
                && !BuiltInRegistries.BLOCK.getKey(owner.level().getBlockState(place.pos).getBlock()).toString().equals(place.block));
    }
    void discoverTables() {
        if (owner.level().isClientSide || owner.level().getGameTime() < nextDiscovery) return;
        nextDiscovery = owner.level().getGameTime() + 100;
        BlockPos center = owner.blockPosition();
        // As far as a bench is walked to: one inside the trip but outside the look was never known, and he set down his own (#268).
        int r = CompanionWork.BENCH_TRIP;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-r, -6, -r), center.offset(r, 6, r)))
            if (owner.level().hasChunkAt(pos) && owner.level().getBlockState(pos).is(Blocks.CRAFTING_TABLE)) remember(pos, false);
    }
    /** A new order looks round at once: a bench the player set down a moment ago is not left for the look five seconds on. */
    void lookAgainForTables() { nextDiscovery = 0; }
    /** Chests and furnaces of the home as seen from there: seen, never «set down by him», so the player's stay the player's. */
    void discoverHome() {
        Home home = home();
        if (home == null || !(owner.level() instanceof ServerLevel level) || home.pos.distSqr(owner.blockPosition()) > HOME_FINDS_FROM * HOME_FINDS_FROM) return;
        int chests = 0, furnaces = 0;
        for (BlockPos pos : owner.work.chests.blockEntitiesNear(level, home.pos, HOME_FINDS)) {
            var state = level.getBlockState(pos);
            if (state.is(Blocks.CHEST) && chests < HOME_FINDS_MAX) { chests++; remember(pos, false); }
            else if (state.is(Blocks.FURNACE) && furnaces < HOME_FINDS_MAX) { furnaces++; remember(pos, false); }
        }
    }
    /** The player's word: «это наш дом». Stands above anything he worked out himself. */
    void nameHome(BlockPos pos) { nameHome(net.minecraft.core.GlobalPos.of(owner.level().dimension(), pos)); }
    void nameHome(net.minecraft.core.GlobalPos at) {
        String dimension = at.dimension().location().toString();
        BlockPos pos = at.pos();
        namedHome = new HomePlace(dimension, pos.immutable());
        // His marker «дом» is asked before the named home, so it comes along, from another dimension or switched off too:
        // else «домой» would still lead to where he lived before.
        if (owner.getOwnerId() != null && owner.level() instanceof ServerLevel level) {
            var markers = CompanionMarkers.get(level.getServer());
            var marked = markers.matching(owner.getOwnerId(), "дом");
            var marker = marked.size() == 1 ? marked.getFirst() : markers.stored(owner.getOwnerId(), "дом");
            if (marker != null) markers.addSaid(owner.getOwnerId(), marker.name(), at.dimension(), pos, level.getGameTime());
        }
        dev.aicompanion.CompanionDiagnostics.event(owner.diagnosticTrace(), "home_named", "entity", owner.getUUID(), "dimension", dimension, "position", pos);
    }
    /** Home in this dimension: the player's marker «дом», else the home named by «это наш дом», else where the player builds, else the house he finished himself. Null when there is none. */
    Home home() {
        if (!(owner.level() instanceof ServerLevel level)) return null;
        // «Запомни это место, это дом» is the player's word about the home: the store order «сложи домой» and the walk home
        // must go to one place, the marker, not to an older named home or build (HMK72).
        if (owner.markersEnabled() && owner.getOwnerId() != null && level.getServer().isSameThread()) {
            var marked = CompanionMarkers.get(level.getServer()).matching(owner.getOwnerId(), "дом");
            if (marked.size() == 1 && marked.getFirst().dimension().equals(level.dimension()))
                return new Home(marked.getFirst().pos(), "метка «дом»");
        }
        if (namedHome != null && namedHome.dimension.equals(dimension())) return new Home(namedHome.pos, "назвал игрок");
        // An entity is read on a worker thread while its chunk loads: the world's save is left to the next refresh on the tick.
        if (!level.getServer().isSameThread()) return null;
        BlockPos built = owner.getOwnerId() == null ? null : CompanionPlayerBuilds.get(level.getServer()).home(owner.getOwnerId(), level);
        if (built != null) return new Home(built, PLAYER_BUILDS);
        BlockPos house = owner.work.house.finishedAnchor(level);
        return house == null ? null : new Home(house, OWN_HOUSE);
    }
    /** The home the player named, when it is in another dimension than he is; else null. */
    net.minecraft.core.GlobalPos homeAway() {
        ResourceLocation id = namedHome == null || namedHome.dimension.equals(dimension()) ? null : ResourceLocation.tryParse(namedHome.dimension);
        return id == null ? null : net.minecraft.core.GlobalPos.of(ResourceKey.create(Registries.DIMENSION, id), namedHome.pos);
    }
    /**
     * The home the player named when it stands in another dimension, as he reads it («nether»), or "" when the home is
     * here or none was named: the walk home cannot cross, and the answer says where it is instead of staying silent.
     */
    String homeElsewhere() {
        if (namedHome == null || namedHome.dimension.equals(dimension())) return "";
        ResourceLocation id = ResourceLocation.tryParse(namedHome.dimension);
        return id == null ? namedHome.dimension : CompanionMarkers.worldName(ResourceKey.create(Registries.DIMENSION, id));
    }
    /** Remembered blocks of this kind in this dimension, nearest first; the player's own chests count without a visit. */
    List<BlockPos> stations(String block) {
        validateLoaded();
        var found = new java.util.LinkedHashSet<>(places.values().stream().filter(place -> place.dimension.equals(dimension()) && place.block.equals(block)).map(Place::pos).toList());
        if (block.equals("minecraft:chest") && owner.level() instanceof ServerLevel level && owner.getOwnerId() != null)
            found.addAll(CompanionPlayerBuilds.get(level.getServer()).chests(owner.getOwnerId(), level));
        return found.stream().sorted(Comparator.comparingDouble(pos -> pos.distSqr(owner.blockPosition()))).toList();
    }
    List<BlockPos> tables(boolean loadedOnly) {
        validateLoaded();
        double radius = Math.max(32, owner.getSearchRadius());
        return places.values().stream().filter(place -> place.dimension.equals(dimension()) && place.block.equals("minecraft:crafting_table")
                        && place.pos.distSqr(owner.blockPosition()) <= radius * radius && (!loadedOnly || owner.level().hasChunkAt(place.pos)))
                .sorted(Comparator.comparingDouble(place -> place.pos.distSqr(owner.blockPosition()))).map(Place::pos).toList();
    }
    /** He set this block down himself and it is still the block he set (a chest, furnace or bench of his, not the player's). */
    boolean placedByCompanion(BlockPos pos) {
        Place place = places.get(key(dimension(), pos));
        return place != null && place.placed && (!owner.level().hasChunkAt(pos)
                || BuiltInRegistries.BLOCK.getKey(owner.level().getBlockState(pos).getBlock()).toString().equals(place.block));
    }
    /** Where he set down blocks of this kind himself, in this dimension. */
    List<BlockPos> placed(String block) {
        validateLoaded();
        return places.values().stream().filter(place -> place.placed && place.dimension.equals(dimension()) && place.block.equals(block)).map(Place::pos).toList();
    }
    /** Where blocks of this kind are, set down by him or seen, in this dimension. */
    List<BlockPos> known(String block) {
        validateLoaded();
        return places.values().stream().filter(place -> place.dimension.equals(dimension()) && place.block.equals(block)).map(Place::pos).toList();
    }
    String summary() {
        validateLoaded();
        var entries = new ArrayList<String>();
        Home home = home();
        if (home != null) entries.add("дом на " + home.pos.toShortString() + " (" + home.source + ")");
        places.values().stream().filter(place -> workplace(place.block)).sorted(Comparator
                .comparing((Place place) -> !place.dimension.equals(dimension()))
                .thenComparingDouble(place -> place.pos.distSqr(owner.blockPosition()))).limit(12).forEach(place ->
                entries.add(place.block + " на " + place.pos.toShortString() + " в " + place.dimension + (place.placed ? " (поставил)" : " (видел)")
                        + (place.dimension.equals(dimension()) && owner.level().hasChunkAt(place.pos) ? " (проверено)" : " (сейчас не проверено)")));
        var other = places.values().stream().filter(place -> place.placed && !workplace(place.block)).toList();
        for (int i = other.size() - 1, count = 0; i >= 0 && count < 6; i--, count++) {
            Place place = other.get(i);
            entries.add(place.block + " на " + place.pos.toShortString() + " в " + place.dimension + " (поставил)"
                    + (place.dimension.equals(dimension()) && owner.level().hasChunkAt(place.pos) ? " (проверено)" : " (сейчас не проверено)"));
        }
        // The player's own named markers: the names the model may say and walk to (CompanionMarkers). Read on the server
        // thread only, like the home: an entity is also read while its chunk loads.
        if (owner.markersEnabled() && owner.getOwnerId() != null && owner.level() instanceof ServerLevel level && level.getServer().isSameThread()) {
            var marks = CompanionMarkers.get(level.getServer()).all(owner.getOwnerId());
            if (!marks.isEmpty()) entries.add("метки: " + String.join("; ", marks.stream()
                    .map(mark -> "«" + mark.name() + "» на " + mark.pos().toShortString() + " в " + CompanionMarkers.worldName(mark.dimension())).toList()));
        }
        String structures = entries.isEmpty() ? "известных рабочих мест нет" : "Известные места: " + String.join("; ", entries);
        if (!landscapeUnderstanding) return structures + ", понимание ландшафта выключено";
        String kinds = landscapeKinds();
        return structures + (kinds.isEmpty() ? ", дорожных находок в этом измерении пока не записано" : ", по пути в этом измерении видел " + kinds);
    }
    void save(CompoundTag tag) {
        tag.putBoolean("LandscapeUnderstanding", landscapeUnderstanding);
        ListTag list = new ListTag();
        for (Place place : places.values()) {
            CompoundTag entry = new CompoundTag(); entry.putString("Dimension", place.dimension); entry.putLong("Pos", place.pos.asLong());
            entry.putString("Block", place.block); entry.putBoolean("Placed", place.placed); list.add(entry);
        }
        tag.put("KnownPlaces", list);
        if (namedHome != null) {
            CompoundTag home = new CompoundTag(); home.putString("Dimension", namedHome.dimension); home.putLong("Pos", namedHome.pos.asLong());
            tag.put("HomePlace", home);
        }
    }
    void load(CompoundTag tag) {
        landscapeUnderstanding = !tag.contains("LandscapeUnderstanding") || tag.getBoolean("LandscapeUnderstanding");
        observer.reset();
        places.clear(); nextDiscovery = 0;
        namedHome = null;
        if (tag.contains("HomePlace", 10)) {
            CompoundTag home = tag.getCompound("HomePlace");
            namedHome = new HomePlace(home.getString("Dimension"), BlockPos.of(home.getLong("Pos")));
        }
        ListTag list = tag.getList("KnownPlaces", 10);
        for (int i = 0; i < Math.min(256, list.size()); i++) {
            CompoundTag entry = list.getCompound(i); BlockPos pos = BlockPos.of(entry.getLong("Pos"));
            Place place = new Place(entry.getString("Dimension"), pos, entry.getString("Block"), entry.getBoolean("Placed"));
            places.put(key(place.dimension, pos), place);
        }
    }
}
