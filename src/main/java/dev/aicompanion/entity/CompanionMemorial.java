package dev.aicompanion.entity;

import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A companion that died, kept with the world (not with the player, who may be offline at that moment): its UUID is never
 * waited for again, and its memory (journal of deeds, places, house) goes to the companion who comes back.
 * Kept here for the same reason: who was given up for lost (CompanionLost).
 */
final class CompanionMemorial extends SavedData {
    private static final Factory<CompanionMemorial> FACTORY = new Factory<>(CompanionMemorial::new, CompanionMemorial::load, null);
    private final Set<UUID> dead = new HashSet<>();
    private final Map<UUID, CompoundTag> memories = new HashMap<>();
    private final Map<UUID, Long> returnAt = new HashMap<>();
    /** No chunk gave him back, but nobody saw him die: he may turn up yet. */
    private final Set<UUID> lost = new HashSet<>();

    /** His last death and what was seen since; not saved, a login brings him back anyway. */
    private static final class Fall {
        GlobalPos at;
        long time, foeAt = Long.MIN_VALUE / 2;
        int inRow;
        boolean called, said;
    }

    private final Map<UUID, Fall> falls = new HashMap<>();
    /** A death this soon after the last one and this near it is the same fight; calm is this long with no foe in a row. */
    private static final int SAME_FIGHT_TICKS = 20 * 120, SAME_PLACE = 16, DANGER = 16, CALM_TICKS = 20 * 10;

    void fell(UUID owner, GlobalPos at, long now) {
        Fall last = falls.get(owner), fall = new Fall();
        fall.inRow = last != null && now - last.time <= SAME_FIGHT_TICKS && last.at.dimension() == at.dimension()
                && last.at.pos().closerThan(at.pos(), SAME_PLACE) ? last.inRow + 1 : 1;
        fall.at = at;
        fall.time = now;
        falls.put(owner, fall);
    }

    /**
     * He died twice in a row in one fight and comes back with bare hands: while the player is still in it, he does not come by himself
     * (ticket 294: six deaths at a spawner). Asked once a second while he is away; says why the first time it keeps him.
     */
    boolean holds(ServerPlayer player) {
        Fall fall = falls.get(player.getUUID());
        if (fall == null || fall.inRow < 2 || fall.called || fall.at.dimension() != player.level().dimension()
                || !fall.at.pos().closerThan(player.blockPosition(), 2 * SAME_PLACE)) return false;
        long now = player.getServer().overworld().getGameTime();
        // What the player can see or is after him; a neutral one left alone and a monster behind rock are no danger.
        if (!player.serverLevel().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(DANGER),
                mob -> mob instanceof Enemy && mob.isAlive() && (mob.getTarget() == player || !(mob instanceof NeutralMob) && player.hasLineOfSight(mob))).isEmpty())
            fall.foeAt = now;
        if (now - fall.foeAt >= CALM_TICKS) return false;
        fall.time = now; // the next death in this fight counts from the last second he was kept away
        if (!fall.said && mayReturn(player.getUUID(), now)) {
            fall.said = true;
            String name = memories.getOrDefault(player.getUUID(), new CompoundTag()).getString("CompanionName");
            player.sendSystemMessage(Component.literal((name.isEmpty() ? "Компаньон" : name)
                    + (fall.inRow == 2 ? ": второй раз подряд" : ": опять") + " там же лёг. Подожду, пока вокруг тебя стихнет. Нужен сейчас — /companion summon."));
        }
        return true;
    }

    /**
     * Asked where he is while no companion is registered: true when there is nothing to search every world for (he is dead and awaited). A
     * call of the player's own is remembered instead, and ends the waiting out of the fight.
     */
    boolean notToBeFound(UUID owner, boolean calls) {
        Fall fall = falls.get(owner);
        if (calls && fall != null) fall.called = true;
        return !calls && awaitsReturn(owner) && !awaitsLost(owner);
    }

    /** What a summon or an order is answered while he is not in the world. */
    String whyAway(ServerPlayer player, String otherwise) {
        Long at = returnAt.get(player.getUUID());
        if (at == null) return otherwise;
        long left = at - player.getServer().overworld().getGameTime();
        return left > 0 ? "Компаньон ещё не вернулся: приду через " + (left + 19) / 20 + " сек."
                : "Компаньон вернётся, когда рядом с тобой будет где встать.";
    }

    static CompanionMemorial get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "aicompanion_memorial");
    }

    boolean isDead(UUID companion) { return dead.contains(companion); }
    boolean awaitsReturn(UUID owner) { return returnAt.containsKey(owner); }
    /** Nobody saw him die. */
    boolean awaitsLost(UUID owner) { return awaitsReturn(owner) && memories.getOrDefault(owner, new CompoundTag()).getBoolean(CompanionLost.KEY); }
    boolean mayReturn(UUID owner, long now) { return returnAt.containsKey(owner) && now >= returnAt.get(owner); }
    Set<UUID> waitingOwners() { return Set.copyOf(returnAt.keySet()); }

    void died(UUID owner, UUID companion, CompoundTag memory, long returnTick) {
        dead.add(companion); awaits(owner, memory, returnTick);
    }

    void lost(UUID owner, UUID companion, CompoundTag memory, long returnTick) {
        lost.add(companion); falls.remove(owner); awaits(owner, memory, returnTick);
    }

    private void awaits(UUID owner, CompoundTag memory, long returnTick) {
        memories.put(owner, memory.copy()); returnAt.put(owner, returnTick); setDirty();
    }

    Set<UUID> lost() { return Set.copyOf(lost); }

    /** Whether he was counted as lost; he is not any more, and nobody has to come back in his place. */
    boolean found(UUID owner, UUID companion) {
        if (!lost.remove(companion)) return false;
        returned(owner);
        return true;
    }

    /** The memory for the companion who comes back; the owner then no longer waits. */
    CompoundTag returned(UUID owner) {
        returnAt.remove(owner); setDirty();
        CompoundTag memory = memories.remove(owner);
        return memory == null ? new CompoundTag() : memory;
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag deadList = new ListTag();
        for (UUID id : dead) deadList.add(NbtUtils.createUUID(id));
        tag.put("Dead", deadList);
        ListTag lostList = new ListTag();
        for (UUID id : lost) lostList.add(NbtUtils.createUUID(id));
        tag.put("Lost", lostList);
        ListTag waiting = new ListTag();
        for (var entry : returnAt.entrySet()) {
            CompoundTag owner = new CompoundTag();
            owner.putUUID("Owner", entry.getKey()); owner.putLong("ReturnAt", entry.getValue());
            owner.put("Memory", memories.getOrDefault(entry.getKey(), new CompoundTag()));
            waiting.add(owner);
        }
        tag.put("Waiting", waiting);
        return tag;
    }

    private static CompanionMemorial load(CompoundTag tag, HolderLookup.Provider registries) {
        CompanionMemorial memorial = new CompanionMemorial();
        for (Tag id : tag.getList("Dead", Tag.TAG_INT_ARRAY)) memorial.dead.add(NbtUtils.loadUUID(id));
        for (Tag id : tag.getList("Lost", Tag.TAG_INT_ARRAY)) memorial.lost.add(NbtUtils.loadUUID(id));
        ListTag waiting = tag.getList("Waiting", Tag.TAG_COMPOUND);
        for (int i = 0; i < waiting.size(); i++) {
            CompoundTag owner = waiting.getCompound(i);
            if (!owner.hasUUID("Owner")) continue;
            memorial.returnAt.put(owner.getUUID("Owner"), owner.getLong("ReturnAt"));
            memorial.memories.put(owner.getUUID("Owner"), owner.getCompound("Memory"));
        }
        return memorial;
    }
}
