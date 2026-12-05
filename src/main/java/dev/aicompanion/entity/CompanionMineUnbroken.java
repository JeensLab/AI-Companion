package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Ore he saw in the mine and had no pickaxe for (spec 7): its place and kind, kept over the trips (saved beside the mine, not cleared with it), so the
 * next trip with a pickaxe that takes it goes to it first. Bounded; the oldest is dropped. Ore that is no longer there is forgotten when he comes for it.
 */
final class CompanionMineUnbroken {
    static final String KEY = "MineUnbroken";
    private static final int MAX = 16;

    record Ore(BlockPos pos, CompanionOre.Kind kind) { }

    private final List<Ore> ores = new ArrayList<>();

    /** True when the ore was not remembered yet. */
    boolean remember(BlockPos pos, CompanionOre.Kind kind) {
        if (ores.stream().anyMatch(ore -> ore.pos().equals(pos))) return false;
        if (ores.size() >= MAX) ores.removeFirst();
        ores.add(new Ore(pos.immutable(), kind));
        return true;
    }

    void forget(BlockPos pos) { ores.removeIf(ore -> ore.pos().equals(pos)); }

    List<Ore> ores() { return List.copyOf(ores); }

    /**
     * The nearest remembered ore that is still there and that {@code takes} says his pickaxes break now, within {@code range} of {@code from}; ore that is
     * gone from its place is forgotten here. Null when there is none.
     */
    BlockPos next(ServerLevel level, BlockPos from, int range, java.util.function.Predicate<BlockPos> takes) {
        ores.removeIf(ore -> level.hasChunkAt(ore.pos()) && !ore.kind().is(level.getBlockState(ore.pos())));
        return ores.stream().map(Ore::pos).filter(pos -> pos.distSqr(from) <= (long) range * range && level.hasChunkAt(pos) && takes.test(pos))
                .min(Comparator.comparingDouble(pos -> pos.distSqr(from))).orElse(null);
    }

    void save(CompoundTag tag) {
        tag.remove(KEY);
        if (ores.isEmpty()) return;
        CompoundTag saved = new CompoundTag();
        saved.putLongArray("Pos", ores.stream().mapToLong(ore -> ore.pos().asLong()).toArray());
        saved.putString("Kind", String.join(",", ores.stream().map(ore -> ore.kind().key()).toList()));
        tag.put(KEY, saved);
    }

    void load(CompoundTag tag) {
        ores.clear();
        if (!tag.contains(KEY, Tag.TAG_COMPOUND)) return;
        long[] pos = tag.getCompound(KEY).getLongArray("Pos");
        String[] kind = tag.getCompound(KEY).getString("Kind").split(",");
        for (int i = 0; i < Math.min(pos.length, kind.length) && ores.size() < MAX; i++) {
            CompanionOre.Kind known = CompanionOre.Kind.of(kind[i]);
            if (known != null) ores.add(new Ore(BlockPos.of(pos[i]), known));
        }
    }
}
