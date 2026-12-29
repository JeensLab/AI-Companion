package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * The part of the diamond mine below the iron's level, put aside while a trip after iron alone digs its tunnels higher up (ticket 275), and put
 * back for the next trip after diamonds. Iron's level is kept here too, for GameTests: their world lies wholly below it.
 */
public final class CompanionMineDeep {
    /** Where iron is densest: vanilla's ore_iron_middle is a triangle from -24 to 56; at the diamonds' -58 only the thin small veins are left. */
    public static final int IRON_FEET = 16;
    private static final String KEY = "Deep";
    private static final int MAX = 512;

    public int ironFeet = IRON_FEET;
    private final List<BlockPos> stands = new ArrayList<>();
    private final List<CompanionMineSite.Tunnel> tunnels = new ArrayList<>();
    /** The stand the stairs were cut at, and how many stands the mine kept: put back only onto that very mine. */
    private BlockPos at;
    private int kept;

    void clear() {
        stands.clear();
        tunnels.clear();
        at = null;
    }

    /**
     * Cuts the mine's stairs after {@code count} stands and keeps the rest, with the tunnels off its foot. What is already aside and still hangs
     * on the mine stays (a second trip after iron): the new cut drops what it cuts off, and a cut higher up takes the steps down to it along.
     */
    void putAside(List<BlockPos> mine, List<CompanionMineSite.Tunnel> off, int count) {
        if (count < 1 || count >= mine.size()) return;
        List<BlockPos> below = mine.subList(count, mine.size());
        if (!putBackFits(mine)) {
            clear();
            stands.addAll(below);
            tunnels.addAll(off);
            at = mine.get(count - 1);
            kept = count;
        } else if (count < kept) {
            stands.addAll(0, mine.subList(count, kept));
            at = mine.get(count - 1);
            kept = count;
        }
        below.clear();
        off.clear();
    }

    /** The stairs and tunnels as they were, if the mine still goes through where it was cut (its base may have moved on since); either way nothing is kept after. */
    boolean putBack(List<BlockPos> mine, List<CompanionMineSite.Tunnel> off) {
        boolean fits = putBackFits(mine);
        if (fits) {
            mine.subList(kept, mine.size()).clear();
            mine.addAll(stands);
            off.clear();
            off.addAll(tunnels);
        }
        clear();
        return fits;
    }

    int kept() { return kept; }

    /** The floor under a step put aside: those stairs are still his, and the next trip after diamonds goes down them. */
    boolean carries(BlockPos floor) { return stands.contains(floor.above()); }

    void addFloors(Set<BlockPos> floors) { for (BlockPos stand : stands) floors.add(stand.below()); }

    /** The air of the stairs and tunnels put aside: dug by him, and no cave to plug from a tunnel beside them. */
    void addAir(Set<BlockPos> cells) {
        if (at == null || stands.isEmpty()) return;
        CompanionMineSite.addStands(cells, at, stands);
        for (CompanionMineSite.Tunnel tunnel : tunnels) CompanionMineSite.addTunnel(cells, stands.get(stands.size() - 1), tunnel);
    }

    /** The stairs put aside go on from {@code foot} this way: no tunnel is dug over them. */
    boolean stairsGo(BlockPos foot, Direction way) {
        return at != null && at.equals(foot) && !stands.isEmpty()
                && (stands.get(0).equals(foot.relative(way)) || stands.get(0).equals(foot.relative(way).below()));
    }

    /** For GameTests: stairs are put aside and the mine still goes through where it was cut. */
    public boolean putBackFits(List<BlockPos> mine) { return at != null && mine.size() >= kept && mine.get(kept - 1).equals(at); }

    void save(CompoundTag mine) {
        if (at == null) return;
        CompoundTag tag = new CompoundTag();
        tag.putLong("At", at.asLong());
        tag.putInt("Kept", kept);
        tag.putLongArray("Stands", stands.stream().mapToLong(BlockPos::asLong).toArray());
        ListTag list = new ListTag();
        for (CompanionMineSite.Tunnel tunnel : tunnels) {
            CompoundTag entry = new CompoundTag();
            entry.putByte("Direction", (byte) tunnel.direction().get2DDataValue());
            entry.putInt("Length", tunnel.length());
            list.add(entry);
        }
        tag.put("Tunnels", list);
        mine.put(KEY, tag);
    }

    void load(CompoundTag mine) {
        if (!mine.contains(KEY, Tag.TAG_COMPOUND)) return;
        CompoundTag tag = mine.getCompound(KEY);
        at = BlockPos.of(tag.getLong("At"));
        kept = Math.max(1, tag.getInt("Kept"));
        Arrays.stream(tag.getLongArray("Stands")).limit(MAX).forEach(packed -> stands.add(BlockPos.of(packed)));
        ListTag list = tag.getList("Tunnels", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size() && i < MAX; i++) {
            CompoundTag entry = list.getCompound(i);
            tunnels.add(new CompanionMineSite.Tunnel(Direction.from2DDataValue(entry.getByte("Direction")),
                    Math.max(0, Math.min(CompanionShaftPlan.MAX_TUNNEL_CELLS, entry.getInt("Length")))));
        }
    }
}
