package dev.aicompanion.entity;

import dev.aicompanion.CompanionDiagnostics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;

import java.util.Map;
import java.util.UUID;

/**
 * A single-player world opened under another account: a new nickname in an offline launcher, a world folder given to a friend. The game
 * gives its player the old character with the registration, while the companion still answers to the old account and obeys nobody.
 */
final class CompanionOtherAccount {
    private static final String CHUNK = "aicompanion:last_chunk", DIMENSION = "aicompanion:last_dimension";

    private CompanionOtherAccount() { }

    /**
     * Once a second for everyone in the game (CompanionChunks); true when his registration has changed. Only the world's own player takes
     * over a companion of another account, never a guest of a world open to LAN: a guest registered to one is his former player, who gets a
     * new one here.
     */
    static boolean settle(ServerPlayer player, UUID registered, boolean worldsOwner) {
        CompanionEntity companion = null;
        for (ServerLevel level : player.server.getAllLevels())
            if (level.getEntity(registered) instanceof CompanionEntity one && one.isAlive()) companion = one;
        if (companion == null || companion.getOwnerId() == null || companion.getOwnerId().equals(player.getUUID())) return false;
        String name = companion.getName().getString();
        if (!worldsOwner) {
            player.getPersistentData().remove(CompanionData.CANONICAL_COMPANION);
            player.sendSystemMessage(Component.literal(name + ", который был с тобой, теперь слушается хозяина этого мира. С тобой будет новый."));
        } else if (hasOwn(player, registered)) {
            player.sendSystemMessage(Component.literal(name + ", который был с прежним хозяином мира, остаётся за ним: у тебя здесь есть свой."));
        } else {
            takeOver(player, companion);
            player.sendSystemMessage(Component.literal("Мир открыт под другим аккаунтом: " + name + " теперь слушается тебя. Вещи, дом, постройки и метки при нём."));
        }
        CompanionDiagnostics.event("", "companion_other_account", "companion", registered.toString(), "worlds_owner", worldsOwner,
                "taken_over", player.getUUID().equals(companion.getOwnerId()));
        CompanionEvents.resolveCanonical(player, true);
        return true;
    }

    /**
     * The world's new player was a guest here and has a companion of his own: in his own file, which the game has not read, or waiting to
     * come back after a death. That one is registered to him again, and nothing of either player's goes over.
     */
    private static boolean hasOwn(ServerPlayer player, UUID registered) {
        var memorial = CompanionMemorial.get(player.server);
        CompoundTag data = player.getPersistentData();
        if (memorial.awaitsReturn(player.getUUID())) { data.remove(CompanionData.CANONICAL_COMPANION); return true; }
        CompoundTag file;
        try {
            file = NbtIo.readCompressed(player.server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(player.getStringUUID() + ".dat"), NbtAccounter.unlimitedHeap())
                    .getCompound("NeoForgeData");
        } catch (Exception noneOrDamaged) { return false; }
        // Without a place to look for him he could be waited for for ever (CompanionLost.check).
        if (!file.hasUUID(CompanionData.CANONICAL_COMPANION) || !file.contains(CHUNK) || !file.contains(DIMENSION)) return false;
        UUID own = file.getUUID(CompanionData.CANONICAL_COMPANION);
        if (own.equals(registered) || memorial.isDead(own) || memorial.lost().contains(own)) return false;
        for (String key : new String[]{CompanionData.CANONICAL_COMPANION, CHUNK, DIMENSION}) data.put(key, file.get(key).copy());
        return true;
    }

    /** With all that is kept for his player. The house, the chests and the mine he remembers himself. */
    private static void takeOver(ServerPlayer player, CompanionEntity companion) {
        UUID from = companion.getOwnerId(), to = player.getUUID();
        var server = player.server;
        companion.setOwnerId(to);
        companion.goals().handOver(to);
        CompanionBonds.get(server).handOver(from, to);
        CompanionMarkers.get(server).handOver(from, to);
        CompanionAgendaData.get(server).handOver(from, to);
        CompanionPlayerBuilds.get(server).handOver(from, to);
        CompanionDeathSpots.get(server).handOver(from, to);
        for (var kind : CompanionPet.values()) CompanionPetBonds.get(server, kind).handOver(server, from, to);
        CompanionHorseBonds.get(server).handOver(server, from, to);
    }

    /** For what a player has one of: his own stays his, and the other's then stays with the other. */
    static <V> void move(Map<UUID, V> kept, UUID from, UUID to) {
        if (kept.containsKey(from) && !kept.containsKey(to)) kept.put(to, kept.remove(from));
    }
}
