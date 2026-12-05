package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

/**
 * The floors of the mine he has left behind: the corridors and branches of a base that moved on ({@link CompanionMineSite#rebase}), of stairs
 * that went on deeper, or of a foot he backed away from. Kept as records, not cells: their air is his own and never a cave, at no cost per cell
 * ({@link #holds} works from the record). The oldest floor goes first past {@link #MAX_FLOORS}.
 */
final class CompanionMineFloors {
    static final int MAX_FLOORS = 8;

    record Floor(BlockPos foot, List<CompanionMineSite.Tunnel> tunnels) {
        Floor { foot = foot.immutable(); tunnels = List.copyOf(tunnels); }
    }

    private final List<Floor> floors = new ArrayList<>();

    /** The tunnels off {@code foot} are left: their air stays his own. */
    void keep(BlockPos foot, List<CompanionMineSite.Tunnel> tunnels) {
        if (tunnels.isEmpty()) return;
        floors.add(new Floor(foot, tunnels));
        while (floors.size() > MAX_FLOORS) floors.remove(0);
    }

    List<Floor> floors() { return List.copyOf(floors); }

    void addAll(List<Floor> kept) { for (Floor floor : kept) keep(floor.foot(), floor.tunnels()); }

    void clear() { floors.clear(); }

    /** A cell of a corridor or branch on a floor he left. */
    boolean holds(BlockPos pos) {
        for (Floor floor : floors) for (CompanionMineSite.Tunnel tunnel : floor.tunnels()) if (CompanionMineBranches.holds(floor.foot(), tunnel, pos)) return true;
        return false;
    }

    void save(CompoundTag mine) {
        if (floors.isEmpty()) return;
        ListTag list = new ListTag();
        for (Floor floor : floors) {
            CompoundTag entry = new CompoundTag();
            entry.putLong("Foot", floor.foot().asLong());
            entry.put("Tunnels", saveTunnels(floor.tunnels()));
            list.add(entry);
        }
        mine.put("Worked", list);
    }

    /** A save from before the left floors has none. */
    void load(CompoundTag mine) {
        floors.clear();
        ListTag list = mine.getList("Worked", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size() && floors.size() < MAX_FLOORS; i++) {
            CompoundTag entry = list.getCompound(i);
            keep(BlockPos.of(entry.getLong("Foot")), loadTunnels(entry));
        }
    }

    static ListTag saveTunnels(List<CompanionMineSite.Tunnel> tunnels) {
        ListTag list = new ListTag();
        for (CompanionMineSite.Tunnel tunnel : tunnels) {
            CompoundTag entry = new CompoundTag();
            entry.putByte("Direction", (byte) tunnel.direction().get2DDataValue());
            entry.putInt("Length", tunnel.length());
            if (!tunnel.branches().isEmpty()) entry.putIntArray("Branches", tunnel.branches().stream().mapToInt(Integer::intValue).toArray());
            list.add(entry);
        }
        return list;
    }

    /** The "Tunnels" of {@code tag}, capped; a tunnel saved before the branches has none (an old record is one floor at its foot). */
    static List<CompanionMineSite.Tunnel> loadTunnels(CompoundTag tag) {
        List<CompanionMineSite.Tunnel> tunnels = new ArrayList<>();
        ListTag list = tag.getList("Tunnels", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size() && tunnels.size() < CompanionMineSite.MAX_TUNNELS; i++) {
            CompoundTag entry = list.getCompound(i);
            List<Integer> branches = new ArrayList<>();
            for (int branch : entry.getIntArray("Branches")) if (branches.size() < CompanionMineSite.MAX_BRANCHES) branches.add(CompanionMineBranches.sane(branch));
            int length = Math.max(0, Math.min(CompanionShaftPlan.MAX_TUNNEL_CELLS, entry.getInt("Length")));
            tunnels.add(new CompanionMineSite.Tunnel(Direction.from2DDataValue(entry.getByte("Direction")), length, branches));
        }
        return tunnels;
    }
}
