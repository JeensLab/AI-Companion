package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** The one canonical companion of a player: its registration, loading, return after death and duplicate merging. */
final class CompanionCanonical {
    static final String CANONICAL_COMPANION = "aicompanion:canonical_companion";
    /** The full sweep for duplicates runs at least this often per player; between sweeps he is found by UUID. */
    private static final int SWEEP_TICKS = 100;
    private record Sweep(UUID canonical, long tick) { }
    /** The last full sweep per player and the companion it confirmed as the only one. */
    private static final java.util.Map<UUID, Sweep> LAST_SWEEP = new java.util.concurrent.ConcurrentHashMap<>();

    private CompanionCanonical() { }

    static CompanionEntity loadedCompanion(ServerLevel level, UUID owner, UUID previous) {
        var player = level.getServer().getPlayerList().getPlayer(owner);
        UUID id = player != null && player.getPersistentData().hasUUID(CANONICAL_COMPANION)
                ? player.getPersistentData().getUUID(CANONICAL_COMPANION) : previous;
        return id != null && level.getEntity(id) instanceof CompanionEntity companion
                && companion.isAlive() && owner.equals(companion.getOwnerId()) ? companion : null;
    }

    /**
     * Called as the companion dies: its UUID is never waited for again (review 22.10: a dead Oleg blocked a new one forever),
     * its memory is kept for the one who comes back, and the owner hears where the belongings lie.
     */
    static void companionDied(CompanionEntity companion, CompoundTag memory, String where, boolean dropped) {
        UUID ownerId = companion.getOwnerId();
        MinecraftServer server = companion.level().getServer();
        if (ownerId == null || server == null) return;
        CompanionMemorial.get(server).died(ownerId, companion.getUUID(), memory, server.overworld().getGameTime() + CompanionEvents.RETURN_TICKS);
        CompanionMemorial.get(server).fell(ownerId, net.minecraft.core.GlobalPos.of(companion.level().dimension(), companion.blockPosition()), server.overworld().getGameTime());
        if (dropped) CompanionAgenda.died(server, ownerId, companion.level().dimension(), companion.blockPosition());
        ServerPlayer owner = server.getPlayerList().getPlayer(ownerId);
        if (owner == null) return;
        var data = owner.getPersistentData();
        if (data.hasUUID(CANONICAL_COMPANION) && data.getUUID(CANONICAL_COMPANION).equals(companion.getUUID())) data.remove(CANONICAL_COMPANION);
        owner.sendSystemMessage(Component.literal(companion.getName().getString() + " погиб на " + where
                + CompanionDeathTrip.fellNote(companion.level(), companion.blockPosition(), dropped)
                + " Через " + CompanionEvents.RETURN_TICKS / 20 + " секунд он вернётся к тебе."));
    }

    /** Brings a fallen companion back to an online owner once the wait is over. */
    static void tick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % 20 != 0) return;
        CompanionPlayerDeaths.watch(server);
        var memorial = CompanionMemorial.get(server);
        for (UUID ownerId : memorial.waitingOwners()) {
            ServerPlayer owner = server.getPlayerList().getPlayer(ownerId);
            // No safe place, no search: the sweep of all entities is not run every second while he waits.
            if (owner != null && !memorial.holds(owner) && memorial.mayReturn(ownerId, server.overworld().getGameTime()) && CompanionArrival.back(owner) != null) resolveCanonical(owner, true);
        }
    }

    /** The player's persistent UUID prevents replacements when the companion's chunk is unloaded. */
    static CompanionEntity resolveCanonical(ServerPlayer player, boolean spawnIfUnregistered) {
        var data = player.getPersistentData();
        var memorial = CompanionMemorial.get(player.getServer());
        if (data.hasUUID(CANONICAL_COMPANION) && memorial.isDead(data.getUUID(CANONICAL_COMPANION))) data.remove(CANONICAL_COMPANION);
        UUID canonicalId = data.hasUUID(CANONICAL_COMPANION) ? data.getUUID(CANONICAL_COMPANION) : null;
        // Polling (every second while a plan runs) finds him by UUID; the full sweep with duplicate merging is kept for
        // orders, commands and login (review 22.10, М7: all entities of all worlds were walked every second).
        if (canonicalId == null && memorial.notToBeFound(player.getUUID(), spawnIfUnregistered && CompanionDispatch.current().playerOrder())) return null;
        long now = player.getServer().getTickCount();
        Sweep swept = LAST_SWEEP.get(player.getUUID());
        if (canonicalId != null && !spawnIfUnregistered && swept != null && canonicalId.equals(swept.canonical()) && now - swept.tick() < SWEEP_TICKS && now >= swept.tick())
            for (ServerLevel level : player.getServer().getAllLevels())
                if (level.getEntity(canonicalId) instanceof CompanionEntity found && found.isAlive() && player.getUUID().equals(found.getOwnerId())) return found;
        List<CompanionEntity> owned = new ArrayList<>();
        for (ServerLevel level : player.getServer().getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof CompanionEntity companion && companion.isAlive() && !memorial.isDead(companion.getUUID())
                        && player.getUUID().equals(companion.getOwnerId())) owned.add(companion);
            }
        }

        UUID registeredId = canonicalId;
        CompanionEntity canonical = registeredId == null ? null : owned.stream()
                .filter(entity -> registeredId.equals(entity.getUUID())).findFirst().orElse(null);
        if (canonicalId == null && !owned.isEmpty()) {
            canonical = owned.stream().min(Comparator
                    .comparing(CompanionEntity::isGatheringLogs).reversed()
                    .thenComparing(entity -> entity.level() != player.level())
                    .thenComparingDouble(player::distanceToSqr)).orElse(owned.getFirst());
            canonicalId = canonical.getUUID();
            data.putUUID(CANONICAL_COMPANION, canonicalId);
        }
        if (canonical != null) {
            for (CompanionEntity duplicate : owned) {
                if (duplicate == canonical) continue;
                duplicate.work.cancel(); canonical.mergeStoredItemsFrom(duplicate); // what the work has out of the bag comes back first
                duplicate.discard();
            }
            LAST_SWEEP.put(player.getUUID(), new Sweep(canonical.getUUID(), now));
            return canonical;
        }
        // The registered companion may be in an unloaded chunk; never create a replacement.
        if (canonicalId != null || !spawnIfUnregistered) return null;
        // A fallen companion comes back only after the wait, with his memory.
        if (memorial.awaitsReturn(player.getUUID()) && !memorial.mayReturn(player.getUUID(), player.getServer().overworld().getGameTime())) return null;
        boolean returning = memorial.awaitsReturn(player.getUUID());
        // Asked here too, not only in tick(): an order after the wait comes to the same spawn. The first one, at login, is as it was.
        Vec3 at = returning ? CompanionArrival.back(player) : player.position().add(1.0D, 0, 1.0D);
        CompanionEntity companion = at == null ? null : spawnFor(player, player.serverLevel(), at);
        if (companion != null && returning) {
            companion.inheritMemory(memorial.returned(player.getUUID()));
            player.sendSystemMessage(Component.literal(companion.getName().getString() + " снова с тобой."));
        }
        return companion;
    }

    private static CompanionEntity spawnFor(ServerPlayer player, ServerLevel level, Vec3 at) {
        CompanionEntity companion = AICompanionMod.COMPANION.get().create(level);
        if (companion == null) return null;
        companion.setOwnerId(player.getUUID());
        companion.setPos(at);
        player.getPersistentData().putUUID(CANONICAL_COMPANION, companion.getUUID());
        if (level.addFreshEntity(companion)) return companion;
        player.getPersistentData().remove(CANONICAL_COMPANION);
        return null;
    }
}
