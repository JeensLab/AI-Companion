package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;

/** What fell at each of the player's death places: a list kept beside the places of CompanionPlayerDeaths, newest first. */
final class CompanionDeathLoot {
    private static final String LOOT = "aicompanion:player_death_loot";
    /** The drops of the death in progress, between LivingDropsEvent and the recording of the place. */
    private static final String FALLEN = "aicompanion:player_death_fallen";
    private static final int NAMED = 2, DESPAWN_TICKS = 6000, LIE_WITHIN = 16;

    private CompanionDeathLoot() { }

    static void dropped(ServerPlayer player, Collection<ItemEntity> drops) {
        var counts = new LinkedHashMap<String, Integer>();
        var worth = new LinkedHashMap<String, Double>();
        for (ItemEntity drop : drops) {
            ItemStack stack = drop.getItem();
            if (stack.isEmpty()) continue;
            String name = stack.getHoverName().getString();
            counts.merge(name, stack.getCount(), Integer::sum);
            worth.merge(name, CompanionBelongings.worth(stack), Double::sum);
        }
        List<String> names = new ArrayList<>(counts.keySet());
        names.sort(Comparator.comparing((String name) -> worth.get(name)).reversed());
        var text = new StringBuilder();
        for (String name : names.subList(0, Math.min(NAMED, names.size())))
            text.append(text.isEmpty() ? "" : ", ").append(name).append(" ×").append(counts.get(name));
        if (names.size() > NAMED) text.append(" и другое");
        var tag = new CompoundTag();
        tag.putString("Text", text.toString());
        tag.putDouble("Worth", worth.values().stream().mapToDouble(Double::doubleValue).sum());
        tag.putLong("At", player.getServer().overworld().getGameTime());
        player.getPersistentData().put(FALLEN, tag);
    }

    /** A new death: {@code older} places were kept before it, those without a record get an empty one. */
    static void record(ServerPlayer player, CompoundTag persisted, int older) {
        ListTag list = persisted.getList(LOOT, Tag.TAG_COMPOUND);
        while (list.size() < older) list.add(new CompoundTag());
        var data = player.getPersistentData();
        list.add(0, data.getCompound(FALLEN));
        data.remove(FALLEN);
        while (list.size() > CompanionPlayerDeaths.LIMIT) list.remove(list.size() - 1);
        persisted.put(LOOT, list);
    }

    private static CompoundTag at(ServerPlayer player, int index) {
        return player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getList(LOOT, Tag.TAG_COMPOUND).getCompound(index);
    }

    /** Certain only where the entities are loaded now: nothing the dead player dropped lies around the place. */
    private static boolean gone(ServerPlayer player, GlobalPos place) {
        ServerLevel level = player.getServer().getLevel(place.dimension());
        if (level == null) return false;
        BlockPos pos = place.pos();
        for (int x = (pos.getX() - LIE_WITHIN) >> 4; x <= (pos.getX() + LIE_WITHIN) >> 4; x++)
            for (int z = (pos.getZ() - LIE_WITHIN) >> 4; z <= (pos.getZ() + LIE_WITHIN) >> 4; z++)
                if (!level.areEntitiesLoaded(ChunkPos.asLong(x, z))) return false;
        return level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(LIE_WITHIN),
                item -> item.isAlive() && item.getPersistentData().getBoolean(CompanionPlayersThings.MARK)).isEmpty();
    }

    /** What he may honestly say of the place; empty for a death recorded before the loot was. */
    static String about(ServerPlayer player, int index, GlobalPos place) {
        CompoundTag tag = at(player, index);
        if (!tag.contains("Text")) return "";
        String text = tag.getString("Text");
        if (text.isEmpty()) return "вещей там не выпало";
        if (gone(player, place)) return "выпадало: " + text + ", но там уже ничего не лежит";
        long minutes = (player.getServer().overworld().getGameTime() - tag.getLong("At")) / 1200;
        return "выпало: " + text + (minutes * 1200 >= DESPAWN_TICKS ? " (прошло " + minutes + " мин, могло пропасть)" : "");
    }

    /** The list he reads out, a number for each place, the newest first; empty while nothing is known of any of them. */
    static String list(ServerPlayer player, List<GlobalPos> places) {
        var line = new StringBuilder();
        boolean known = false;
        for (int i = 0; i < places.size(); i++) {
            GlobalPos place = places.get(i);
            String about = about(player, i, place);
            known |= !about.isEmpty();
            line.append(" №").append(i + 1);
            if (!place.dimension().equals(player.level().dimension())) line.append(' ').append(CompanionPlayerDeaths.dimensionName(place));
            line.append(" — ").append(about.isEmpty() ? "что выпало, не записано" : about).append(i + 1 < places.size() ? ";" : ".");
        }
        return known ? line.toString() : "";
    }

    /** The index of the place with the most lying by the price of things, or -1. */
    static int dearest(ServerPlayer player, List<GlobalPos> places) {
        int best = -1;
        double most = 0;
        for (int i = 0; i < places.size(); i++) {
            double worth = at(player, i).getDouble("Worth");
            if (worth > most && !gone(player, places.get(i))) {
                best = i;
                most = worth;
            }
        }
        return best;
    }
}
