package dev.aicompanion.entity;

import dev.aicompanion.CompanionDiagnostics;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;

import java.util.Set;
import java.util.UUID;

/**
 * The registered companion the world does not give back to his player. He is never replaced while he may stand in a chunk that is not
 * loaded (CompanionEvents.resolveCanonical), so what cannot be waited for is told apart here, once a second (CompanionChunks).
 */
final class CompanionLost {
    /** In the memory of the one who comes back: he was not killed. */
    static final String KEY = "LostWithTheSave";

    /** Ticks after the player has come in. What he sees is loaded by then: one who stands a little off the places kept turns up by himself. */
    private static final int PATIENCE = 200;

    private CompanionLost() { }

    /**
     * No chunk holds him: the game died after he had left the chunk of the last save, or the world was opened once without the mod. Told
     * by all the places he was kept at, loaded with all their entities. The player's surroundings too: a summon or a ride of the last
     * second is in none of them.
     */
    static void check(ServerPlayer player, UUID id, Set<GlobalPos> places) {
        if (player.tickCount < PATIENCE || !entitiesLoaded(player.serverLevel(), player.chunkPosition())) return;
        for (GlobalPos place : places) if (!entitiesLoaded(player.server.getLevel(place.dimension()), new ChunkPos(place.pos()))) return;
        CompoundTag memory = new CompoundTag();
        memory.putBoolean(KEY, true);
        CompanionMemorial.get(player.server).lost(player.getUUID(), id, memory, player.server.overworld().getGameTime());
        player.getPersistentData().remove(CompanionData.CANONICAL_COMPANION);
        CompanionDiagnostics.event("", "companion_lost", "companion", id.toString(), "places", places.toString());
        player.sendSystemMessage(Component.literal("Компаньон пропал из мира: игра оборвалась до сохранения или мир открывали без мода."
                + " Он вернётся к тебе, но без своих вещей и без памяти о доме и сундуках."));
    }

    private static boolean entitiesLoaded(ServerLevel level, ChunkPos middle) {
        return level != null && ChunkPos.rangeClosed(middle, 2).allMatch(chunk -> level.areEntitiesLoaded(chunk.toLong()));
    }

    /**
     * Counted as lost, he stands in the world after all: a place nobody kept, an older copy of the world put back. He is his player's
     * again, for only he remembers the house, the chests and the mine; the one who stood in for him gives him his things and is gone.
     * One that is not loaded gives them when he is (CompanionEvents.onEntityJoin).
     */
    static boolean found(ServerPlayer player, CompanionEntity companion) {
        if (!CompanionMemorial.get(player.server).found(player.getUUID(), companion.getUUID())) return false;
        var data = player.getPersistentData();
        boolean replaced = data.hasUUID(CompanionData.CANONICAL_COMPANION) && !data.getUUID(CompanionData.CANONICAL_COMPANION).equals(companion.getUUID());
        if (replaced) for (ServerLevel level : player.server.getAllLevels())
            if (level.getEntity(data.getUUID(CompanionData.CANONICAL_COMPANION)) instanceof CompanionEntity other && other.isAlive()) {
                other.work.cancel(); // what the work has out of the bag or holds back in a mine comes back first
                companion.mergeStoredItemsFrom(other);
                other.discard();
            }
        data.putUUID(CompanionData.CANONICAL_COMPANION, companion.getUUID());
        CompanionDiagnostics.event("", "companion_found", "companion", companion.getUUID().toString());
        player.sendSystemMessage(Component.literal("Пропавший компаньон нашёлся на " + companion.blockPosition().toShortString() + ", вещи и память о доме и сундуках при нём."
                + (replaced ? " Тот, кто был вместо него, отдаёт ему всё, что нёс, и уходит." : "")));
        return true;
    }

    /** At the player's login: he may have come back with his chunk while the player was away. */
    static void find(ServerPlayer player) {
        for (UUID id : CompanionMemorial.get(player.server).lost()) for (ServerLevel level : player.server.getAllLevels())
            if (level.getEntity(id) instanceof CompanionEntity companion && companion.isAlive() && player.getUUID().equals(companion.getOwnerId())) found(player, companion);
    }
}
