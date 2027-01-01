package dev.aicompanion.entity;

import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import java.util.*;

/** Session leases, not permanent /forceload entries. Expiry also cleans up crashes/disconnects. */
public final class CompanionChunks {
    /** Player data key: whether «Работа вдали от игрока» is on; absent means on. */
    public static final String CHUNK_LOADING_ENABLED = "aicompanion:chunk_loading_enabled";
    private static final TicketType<UUID> TYPE = TicketType.create("aicompanion_active", Comparator.comparing(UUID::toString), 80);
    private record Lease(ServerLevel level, Set<Long> chunks) { }
    private static final Map<UUID, Lease> LEASES = new HashMap<>();
    private static final class Place {
        private final ServerLevel level; private final ChunkPos chunk;
        /** He was last seen out of it: unloaded now, it would be written without him. */
        private boolean left;
        /** Himself, once the chunk he is in has gone out of sight with him: as soon as he is removed, the disk has him there. */
        private CompanionEntity unloading;
        Place(ServerLevel level, CompanionEntity companion) { this.level = level; chunk = companion.getRootVehicle().chunkPosition(); }
        void look(ServerLevel now, CompanionEntity companion) {
            left = !companion.isAlive() || level != now || !chunk.equals(companion.getRootVehicle().chunkPosition());
            unloading = null;
        }
        void hold(UUID id) { if (left) level.getChunkSource().addRegionTicket(TYPE, chunk, 0, id); }
    }
    /**
     * Where the disk has him: the chunk he was loaded from or last saved in. The game writes a chunk anew as it unloads, and him where he
     * is now only at the next save: a crash in between left him nowhere. So a chunk he has left stays loaded (not ticking) until that save,
     * or until the chunk he is in now is unloaded and written with him: held on, it would be a second copy of him after a crash.
     */
    private static final Map<UUID, Place> SAVED = new HashMap<>();
    /** Those who were in the world since it was opened: they exist, loaded or not. The tests take one out to open it anew for him. */
    static final Set<UUID> SEEN = new HashSet<>();
    private CompanionChunks() { }
    public static void joined(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof CompanionEntity companion)) return;
        // A crash can leave an older copy of him where a player was. The game refuses a second one in the same world only, not one in another.
        if (event.loadedFromDisk()) for (ServerLevel any : level.getServer().getAllLevels())
            if (any.getEntity(companion.getUUID()) instanceof CompanionEntity one && one != companion && one.isAlive()) { event.setCanceled(true); return; }
        SEEN.add(companion.getUUID());
        if (companion.getOwnerId() == null) return;
        Place saved = event.loadedFromDisk() ? null : SAVED.get(companion.getUUID());
        if (saved == null) SAVED.put(companion.getUUID(), new Place(level, companion));
        // Through a portal, his player maybe with him: nothing else holds the chunk he has left, and the next pass may be too late.
        else { saved.look(level, companion); saved.hold(companion.getUUID()); }
        // At once, not with the next pass: left behind a portal in the last second before the world is closed, he is looked for there.
        remember(companion, level);
    }
    /** Out of sight with his chunk, he is written there in a moment. His place goes to the disk first, or a crash would leave him where nobody looks. */
    public static void left(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof CompanionEntity companion) || companion.getOwnerId() == null) return;
        var server = level.getServer();
        // None as his chunk goes out of sight, before it is unloaded: he may be back in sight without having been written.
        var reason = companion.getRemovalReason();
        if (companion.isDeadOrDying() || reason != null && reason.shouldDestroy()) CompanionLastChunks.get(server).forget(companion.getUUID());
        // The stop of the server saves everything itself.
        else if ((reason == null || reason.shouldSave()) && server.isRunning()) {
            remember(companion, level);
            CompanionLastChunks.get(server).write(server);
            Place saved = SAVED.get(companion.getUUID()); if (saved != null) saved.unloading = companion;
        }
    }
    public static void saved(LevelEvent.Save event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        SAVED.values().removeIf(place -> place.level == level);
        for (var entity : level.getAllEntities()) if (entity instanceof CompanionEntity companion && companion.getOwnerId() != null)
            SAVED.put(companion.getUUID(), new Place(level, companion));
    }
    public static void tick(ServerTickEvent.Post event) {
        var server = event.getServer();
        if (server.getTickCount() % 20 != 0) return;
        Set<UUID> live = new HashSet<>(), here = new HashSet<>();
        for (ServerLevel level : server.getAllLevels()) for (var entity : level.getAllEntities()) {
            if (!(entity instanceof CompanionEntity companion) || companion.getOwnerId() == null) continue;
            Place saved = SAVED.get(companion.getUUID()); if (saved != null) saved.look(level, companion);
            var player = server.getPlayerList().getPlayer(companion.getOwnerId());
            if (companion.isAlive()) remember(companion, level);
            if (player == null) continue;
            if (!companion.isAlive()) { player.getPersistentData().remove("aicompanion:last_chunk"); continue; }
            here.add(companion.getUUID());
            if (!companion.loadsChunks() || !enabled(player)) continue;
            live.add(companion.getUUID());
            // Close to a player, their normal simulation covers the surroundings. The central
            // lease bridges the transition as they leave. Far away, keep a 5x5 work area ticking.
            int radius = player.level() == level && companion.distanceToSqr(player) < 32 * 32 ? 0 : 2;
            Set<Long> chunks = new HashSet<>(); ChunkPos center = companion.chunkPosition();
            for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) {
                ChunkPos pos = new ChunkPos(center.x + x, center.z + z);
                if (!level.getWorldBorder().isWithinBounds(pos.getWorldPosition())) continue;
                level.getChunkSource().addRegionTicket(TYPE, pos, 2, companion.getUUID(), true); chunks.add(pos.toLong());
            }
            for (long packed : companion.batches().chunks(level)) {
                ChunkPos pos = new ChunkPos(packed);
                if (!level.getWorldBorder().isWithinBounds(pos.getWorldPosition())) continue;
                if (chunks.add(packed)) level.getChunkSource().addRegionTicket(TYPE, pos, 2, companion.getUUID(), true);
            }
            Lease previous = LEASES.put(companion.getUUID(), new Lease(level, chunks));
            if (previous != null) for (long old : previous.chunks) if (previous.level != level || !chunks.contains(old))
                previous.level.getChunkSource().removeRegionTicket(TYPE, new ChunkPos(old), 2, companion.getUUID(), true);
            // A world with no player stops ticking entities and furnaces after 300 ticks, leased chunks or not: while there is
            // something to finish in it, it is kept awake. An idle companion and a waiting long goal let it sleep.
            if (companion.busyForOrders() || companion.batches().cooking(level) || companion.firstThrough.calls() || companion.combat.post.active()) level.resetEmptyTime();
        }
        for (UUID id : Set.copyOf(LEASES.keySet())) if (!live.contains(id)) release(id);
        // On world reopen the companion may be beyond player view distance. Reacquire its last
        // chunk until its saved entity joins, without spawning a replacement or ticking offline.
        // The player's file and the world are not always of one age (a server killed at its stop, a stroll without the player): all places are looked at.
        for (var player : server.getPlayerList().getPlayers()) {
            var data = player.getPersistentData();
            if (!data.hasUUID(CompanionCanonical.CANONICAL_COMPANION)) continue;
            UUID id = data.getUUID(CompanionCanonical.CANONICAL_COMPANION);
            if (CompanionOtherAccount.settle(player, id, server.isSingleplayerOwner(player.getGameProfile())) || here.contains(id)) continue;
            Set<GlobalPos> places = new HashSet<>(CompanionLastChunks.get(server).of(id));
            ResourceLocation dimension = ResourceLocation.tryParse(data.getString("aicompanion:last_dimension"));
            if (dimension != null && data.contains("aicompanion:last_chunk"))
                places.add(GlobalPos.of(ResourceKey.create(Registries.DIMENSION, dimension), new ChunkPos(data.getLong("aicompanion:last_chunk")).getWorldPosition()));
            boolean seen = SEEN.contains(id);
            // With «Работа вдали» off too, but once: until it is known that he exists.
            if (enabled(player) || !seen) for (GlobalPos place : places) {
                ServerLevel level = server.getLevel(place.dimension());
                if (level != null) level.getChunkSource().addRegionTicket(TYPE, new ChunkPos(place.pos()), 2, id, true);
            }
            if (!seen && !places.isEmpty()) CompanionLost.check(player, id, places);
        }
        SAVED.values().removeIf(place -> place.unloading != null && place.unloading.isRemoved());
        SAVED.forEach((id, place) -> place.hold(id));
    }
    private static boolean enabled(ServerPlayer player) {
        var data = player.getPersistentData();
        return !data.contains(CHUNK_LOADING_ENABLED) || data.getBoolean(CHUNK_LOADING_ENABLED);
    }
    /**
     * Where to look for him when the world is opened again; kept with «Работа вдали» off too, though his chunk is not held then. With the
     * world: his player may be away. The chunk of the last save too: a crash in the middle of the next one leaves him there.
     */
    private static void remember(CompanionEntity companion, ServerLevel level) {
        Set<GlobalPos> places = new HashSet<>(Set.of(GlobalPos.of(level.dimension(), companion.chunkPosition().getWorldPosition())));
        Place saved = SAVED.get(companion.getUUID());
        if (saved != null) places.add(GlobalPos.of(saved.level.dimension(), saved.chunk.getWorldPosition()));
        CompanionLastChunks.get(level.getServer()).at(companion.getUUID(), places);
        // And with the player: he may be written at a later moment than the world, before the companion was ever saved in it.
        var player = level.getServer().getPlayerList().getPlayer(companion.getOwnerId());
        if (player == null) return;
        var data = player.getPersistentData();
        if (!data.hasUUID(CompanionCanonical.CANONICAL_COMPANION) || !data.getUUID(CompanionCanonical.CANONICAL_COMPANION).equals(companion.getUUID())) return;
        data.putString("aicompanion:last_dimension", level.dimension().location().toString());
        data.putLong("aicompanion:last_chunk", companion.chunkPosition().toLong());
    }
    public static int ticketCount(UUID id) { Lease lease = LEASES.get(id); return lease == null ? 0 : lease.chunks.size(); }
    /** The chunk the disk has him in, or null. */
    static ChunkPos savedIn(UUID id) { Place place = SAVED.get(id); return place == null ? null : place.chunk; }
    /** Whether the chunk (packed as ChunkPos.asLong) is in the companion's current lease. */
    public static boolean leases(UUID id, long chunk) { Lease lease = LEASES.get(id); return lease != null && lease.chunks.contains(chunk); }
    public static void release(UUID id) {
        Lease old = LEASES.remove(id);
        if (old != null) for (long pos : old.chunks) old.level.getChunkSource().removeRegionTicket(TYPE, new ChunkPos(pos), 2, id, true);
    }
    public static void stop() { for (UUID id : Set.copyOf(LEASES.keySet())) release(id); SAVED.clear(); SEEN.clear(); }
}
