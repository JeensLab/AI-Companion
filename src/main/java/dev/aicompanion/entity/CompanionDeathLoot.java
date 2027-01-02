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
import net.minecraft.world.level.block.Blocks;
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
    /** The death a drop fell from, on the drop and on the record: things of another death say nothing of this one. */
    private static final String DEATH = "aicompanion:death";
    private static final int NAMED = 2, DESPAWN_TICKS = 6000, LIE_WITHIN = 32;

    private CompanionDeathLoot() { }

    static void dropped(ServerPlayer player, Collection<ItemEntity> drops) {
        var counts = new LinkedHashMap<String, Integer>();
        var worth = new LinkedHashMap<String, Double>();
        var id = java.util.UUID.randomUUID();
        for (ItemEntity drop : drops) {
            ItemStack stack = drop.getItem();
            if (stack.isEmpty()) continue;
            drop.getPersistentData().putUUID(DEATH, id);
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
        tag.putUUID("Id", id);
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

    /**
     * Whether the things of this death were once seen to be away from the place: looked for where the entities around it
     * are loaded and ticking, in the whole column (drops float up in water and fall off ledges), and written down, so
     * that the answer stays after the chunks are left.
     */
    private static boolean gone(ServerPlayer player, CompoundTag tag, GlobalPos place) {
        if (tag.getBoolean("Gone")) return true;
        ServerLevel level = player.getServer().getLevel(place.dimension());
        if (level == null || !tag.hasUUID("Id")) return false;
        BlockPos pos = place.pos();
        for (int x = (pos.getX() - LIE_WITHIN) >> 4; x <= (pos.getX() + LIE_WITHIN) >> 4; x++)
            for (int z = (pos.getZ() - LIE_WITHIN) >> 4; z <= (pos.getZ() + LIE_WITHIN) >> 4; z++) {
                // «Loaded» alone stays true for a chunk just left, whose entities can no longer be found.
                if (!level.areEntitiesLoaded(ChunkPos.asLong(x, z))
                        || !level.isPositionEntityTicking(new ChunkPos(x, z).getWorldPosition())) return false;
            }
        var id = tag.getUUID("Id");
        var column = new AABB(pos.getX() - LIE_WITHIN, level.getMinBuildHeight() - LIE_WITHIN, pos.getZ() - LIE_WITHIN,
                pos.getX() + LIE_WITHIN, level.getMaxBuildHeight() + LIE_WITHIN, pos.getZ() + LIE_WITHIN);
        boolean away = level.getEntitiesOfClass(ItemEntity.class, column, item -> item.isAlive()
                && item.getPersistentData().hasUUID(DEATH) && item.getPersistentData().getUUID(DEATH).equals(id)).isEmpty();
        if (away) tag.putBoolean("Gone", true);
        return away;
    }

    /** Once a second (CompanionPlayerDeaths.watch): the player takes his things and leaves without asking anything. */
    static void watch(ServerPlayer player, List<GlobalPos> places) {
        for (int i = 0; i < places.size(); i++) {
            CompoundTag tag = at(player, i);
            if (!tag.getString("Text").isEmpty()) gone(player, tag, places.get(i));
        }
    }

    /** Why a stack that is no longer there is gone, in the game's own terms. */
    static String goneReason(ServerLevel level, CompanionDeathSpots.Entry entry) {
        if (CompanionLava.at(level, entry.blockPos())) return "сгорело в лаве";
        var state = level.getBlockState(entry.blockPos());
        if (state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE)) return "сгорело";
        // Vanilla merges a stack into a neighbour of the same item within half a block; the survivor is not this entity.
        for (ItemEntity other : level.getEntitiesOfClass(ItemEntity.class, new AABB(entry.pos().add(-.5, -.5, -.5), entry.pos().add(.5, .5, .5)),
                found -> found.isAlive() && !found.getItem().isEmpty() && found.getItem().getItem() == CompanionDeathTrip.itemOf(entry)))
            return "слилось с соседней стопкой";
        return "пропало";
    }

    /** What he may honestly say of the place; empty for a death recorded before the loot was. */
    static String about(ServerPlayer player, int index, GlobalPos place) {
        CompoundTag tag = at(player, index);
        if (!tag.contains("Text")) return "";
        String text = tag.getString("Text");
        if (text.isEmpty()) return "вещей там не выпало";
        if (gone(player, tag, place)) return "выпадало: " + text + ", но вещей там уже не видно";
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
            CompoundTag tag = at(player, i);
            double worth = tag.getDouble("Worth");
            if (worth > most && !gone(player, tag, places.get(i))) {
                best = i;
                most = worth;
            }
        }
        return best;
    }
}
