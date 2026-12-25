package dev.aicompanion.entity;

import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The chunks to look for a living companion in when the world is opened again (CompanionChunks). With the world, not with his player, who
 * may be away. Apart from CompanionMemorial: this one goes to the disk ahead of the world, and who is dead has to be of one age with it.
 */
final class CompanionLastChunks extends SavedData {
    private static final String NAME = "aicompanion_last_chunks";
    private static final Factory<CompanionLastChunks> FACTORY = new Factory<>(CompanionLastChunks::new, CompanionLastChunks::load, null);
    private final Map<UUID, Set<GlobalPos>> places = new HashMap<>();

    static CompanionLastChunks get(MinecraftServer server) { return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME); }

    Set<GlobalPos> of(UUID companion) { return places.getOrDefault(companion, Set.of()); }
    void at(UUID companion, Set<GlobalPos> now) { if (!now.equals(places.put(companion, now))) setDirty(); }
    void forget(UUID companion) { if (places.remove(companion) != null) setDirty(); }

    /** To the disk now, if anything has changed. The game packs and writes it off the server's thread. */
    void write(MinecraftServer server) { save(server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(NAME + ".dat").toFile(), server.registryAccess()); }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        places.forEach((id, where) -> {
            ListTag chunks = new ListTag();
            for (GlobalPos place : where) GlobalPos.CODEC.encodeStart(NbtOps.INSTANCE, place).ifSuccess(chunks::add);
            tag.put(id.toString(), chunks);
        });
        return tag;
    }

    static CompanionLastChunks load(CompoundTag tag, HolderLookup.Provider registries) {
        CompanionLastChunks kept = new CompanionLastChunks();
        for (String id : tag.getAllKeys()) {
            Set<GlobalPos> where = new HashSet<>();
            for (Tag place : tag.getList(id, Tag.TAG_COMPOUND)) GlobalPos.CODEC.parse(NbtOps.INSTANCE, place).ifSuccess(where::add);
            kept.places.put(UUID.fromString(id), where);
        }
        return kept;
    }
}
