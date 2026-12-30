package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** The player's stable identity keeps Oleg's horse attached to the same companion after respawn. */
final class CompanionHorseBonds extends SavedData {
    private static final String KEEPER = "aicompanion:horse_keeper";
    private static final Factory<CompanionHorseBonds> FACTORY =
            new Factory<>(CompanionHorseBonds::new, CompanionHorseBonds::load, null);

    record Bond(UUID horse, GlobalPos place, CompanionMount kind) { }

    /** Someone's Oleg keeps it. */
    static boolean kept(AbstractHorse horse) { return keeperOf(horse) != null; }
    private final Map<UUID, Bond> bonds = new HashMap<>();

    static CompanionHorseBonds get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "aicompanion_horses");
    }

    Bond horse(UUID keeper) { return bonds.get(keeper); }

    boolean claim(ServerLevel level, CompanionEntity owner, AbstractHorse horse) {
        UUID keeper = owner.getOwnerId();
        if (keeper == null || horse.isTamed() && CompanionMount.of(horse) != CompanionMount.CAMEL || horse.getOwnerUUID() != null || bonds.containsKey(keeper)) return false;
        horse.setTamed(true);
        horse.setOwnerUUID(owner.getUUID());
        horse.setPersistenceRequired();
        horse.getPersistentData().putUUID(KEEPER, keeper);
        bonds.put(keeper, snapshot(level, horse));
        setDirty();
        level.broadcastEntityEvent(horse, (byte) 7);
        return true;
    }

    AbstractHorse loaded(ServerLevel level, UUID keeper) {
        var bond = horse(keeper);
        if (bond != null && level.getEntity(bond.horse()) instanceof AbstractHorse horse && horse.isAlive()
                && horse.isTamed() && keeper.equals(keeperOf(horse))) return horse;
        return null;
    }

    String location(MinecraftServer server, UUID keeper) {
        var bond = horse(keeper);
        if (bond == null) return "";
        var level = server.getLevel(bond.place().dimension());
        var horse = level == null ? null : loaded(level, keeper);
        GlobalPos place = horse == null ? bond.place() : snapshot(level, horse).place();
        return "Последний раз я видел " + bond.kind().accusative + " у " + place.pos().toShortString()
                + ", измерение " + place.dimension().location() + ".";
    }

    /** The keeper has another account (CompanionOtherAccount): a horse that is not loaded now is told when it joins. */
    void handOver(MinecraftServer server, UUID from, UUID to) {
        CompanionOtherAccount.move(bonds, from, to);
        setDirty();
        var bond = horse(to);
        if (bond != null) for (var level : server.getAllLevels()) if (level.getEntity(bond.horse()) instanceof AbstractHorse horse) observe(level, horse);
    }

    static void observe(ServerLevel level, AbstractHorse horse) {
        if (keeperOf(horse) == null) return;
        var data = get(level.getServer());
        data.bonds.forEach((keeper, bond) -> { if (bond.horse().equals(horse.getUUID())) horse.getPersistentData().putUUID(KEEPER, keeper); });
        var keeper = keeperOf(horse);
        var old = data.horse(keeper);
        if (old == null || !old.horse().equals(horse.getUUID())) return;
        var updated = snapshot(level, horse);
        if (!updated.equals(old)) {
            data.bonds.put(keeper, updated);
            data.setDirty();
        }
    }

    static void died(ServerLevel level, AbstractHorse horse) {
        var keeper = keeperOf(horse);
        if (keeper == null) return;
        var data = get(level.getServer());
        var old = data.horse(keeper);
        if (old != null && old.horse().equals(horse.getUUID())) {
            data.bonds.remove(keeper);
            data.setDirty();
        }
    }

    private static UUID keeperOf(AbstractHorse horse) {
        var data = horse.getPersistentData();
        return data.hasUUID(KEEPER) ? data.getUUID(KEEPER) : null;
    }

    private static Bond snapshot(ServerLevel level, AbstractHorse horse) {
        return new Bond(horse.getUUID(), GlobalPos.of(level.dimension(), horse.blockPosition()), CompanionMount.of(horse));
    }

    @Override public CompoundTag save(CompoundTag root, HolderLookup.Provider registries) {
        var list = new ListTag();
        bonds.forEach((keeper, bond) -> {
            var entry = new CompoundTag();
            entry.putUUID("Keeper", keeper);
            entry.putUUID("Horse", bond.horse());
            entry.putString("Kind", bond.kind().item);
            entry.putString("Dimension", bond.place().dimension().location().toString());
            entry.putLong("Pos", bond.place().pos().asLong());
            list.add(entry);
        });
        root.put("Horses", list);
        return root;
    }

    private static CompanionHorseBonds load(CompoundTag root, HolderLookup.Provider registries) {
        var data = new CompanionHorseBonds();
        var list = root.getList("Horses", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            var tag = list.getCompound(i);
            var dimension = ResourceLocation.tryParse(tag.getString("Dimension"));
            if (dimension == null || !tag.hasUUID("Keeper") || !tag.hasUUID("Horse") || !tag.contains("Pos", Tag.TAG_LONG))
                continue;
            var place = GlobalPos.of(ResourceKey.create(Registries.DIMENSION, dimension), BlockPos.of(tag.getLong("Pos")));
            var kind = CompanionMount.byItem(tag.getString("Kind"));
            data.bonds.put(tag.getUUID("Keeper"), new Bond(tag.getUUID("Horse"), place, kind == null ? CompanionMount.HORSE : kind));
        }
        return data;
    }
}
