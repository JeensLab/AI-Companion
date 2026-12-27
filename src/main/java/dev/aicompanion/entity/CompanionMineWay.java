package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;

/**
 * The way up from whichever tunnel of his mine he is in. {@link CompanionMineSite#wayUp} knows the last tunnel only; he is in an earlier one
 * when the climb, a fight or a restart finds him walking back from it, and in one left at an older base once the tunnels have moved on.
 */
final class CompanionMineWay {
    /** A tunnel off a stand that was the stairs' foot before the base of the tunnels moved on. */
    record Left(BlockPos base, CompanionMineSite.Tunnel tunnel) { }

    private static final int MAX_LEFT = 16;
    private static final String KEY = "Left";

    private CompanionMineWay() { }

    /**
     * {@link CompanionMineSite#wayUp}, unless a cell of another tunnel is nearer to him than every cell of that way: then from that cell back to
     * the tunnel's base and up the stairs from there. With a {@code level} such a tunnel is taken only while the whole walk back along it is
     * still sound ({@code null}: the record as it is, for what a restart keeps).
     */
    static List<BlockPos> up(CompanionMineSite mine, ServerLevel level, BlockPos here) {
        List<BlockPos> usual = CompanionMineSite.wayUp(mine);
        double best = CompanionMineSite.NEAR_STAND + 1;
        for (BlockPos cell : usual) best = Math.min(best, cell.distSqr(here));
        Left in = null;
        int at = 0;
        List<CompanionMineSite.Tunnel> tunnels = mine.tunnels();
        for (int i = 0; i < tunnels.size() + mine.left.size(); i++) {
            Left one = i < tunnels.size() ? new Left(mine.foot(), tunnels.get(i)) : mine.left.get(i - tunnels.size());
            Direction d = one.tunnel().direction();
            int along = (here.getX() - one.base().getX()) * d.getStepX() + (here.getZ() - one.base().getZ()) * d.getStepZ();
            int k = Math.min(Math.max(along, 1), one.tunnel().length());
            if (k == 0) continue;
            double distance = one.base().relative(d, k).distSqr(here);
            if (distance < best) { best = distance; in = one; at = k; }
        }
        if (in == null) return usual;
        List<BlockPos> cells = new ArrayList<>();
        for (int k = at; k >= 1; k--) {
            BlockPos cell = in.base().relative(in.tunnel().direction(), k);
            if (level != null && !sound(level, mine, cell)) return usual;
            cells.add(cell);
        }
        List<BlockPos> stands = mine.stands();
        for (int i = stands.indexOf(in.base()); i >= 0; i--) cells.add(stands.get(i));
        cells.add(mine.entrance());
        return cells;
    }

    /** {@link CompanionMineSite#wayToSurface} from where he is. */
    static List<BlockPos> toSurface(CompanionMineSite mine, ServerLevel level, BlockPos here) {
        List<BlockPos> cells = up(mine, level, here);
        if (mine.buried()) cells.addAll(mine.above());
        return cells;
    }

    /**
     * The way to leave by from a danger: {@link #toSurface}, unless the part of it past the entrance of a mine started again under the ground has a gap, or a step of more than a block up or down
     * (a fall, a pit under the old stairs). The retreat walks cell by cell and crosses no such gap (the climb cuts its way through them,
     * {@link CompanionExpeditionClimb}); with one he leaves by {@link #up} as in a mine started on the ground.
     */
    static List<BlockPos> out(CompanionMineSite mine, ServerLevel level, BlockPos here) { return out(mine, up(mine, level, here)); }

    /** As above, on from {@code cells}: a way up to the entrance. */
    static List<BlockPos> out(CompanionMineSite mine, List<BlockPos> cells) {
        if (!mine.buried()) return cells;
        BlockPos last = mine.entrance();
        for (BlockPos cell : mine.above()) {
            if (cell.distSqr(last) > CompanionExpeditionClimb.GAP || Math.abs(cell.getY() - last.getY()) > 1) return cells;
            last = cell;
        }
        cells.addAll(mine.above());
        return cells;
    }

    /** A floor to step on, and room for his body or a block he can take out: no water or lava in the cell, no plug of his that holds it back. */
    private static boolean sound(ServerLevel level, CompanionMineSite mine, BlockPos cell) {
        BlockPos floor = cell.below();
        if (!level.hasChunkAt(cell) || !level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)) return false;
        for (BlockPos body : new BlockPos[] {cell, cell.above()}) {
            if (!CompanionShaftPlan.open(level, body) && (!CompanionExpeditionPlugs.plugged(level, mine, body) || CompanionExpeditionDig.holdsLiquid(level, body))) return false;
        }
        return true;
    }

    /** The base is moving {@code along} the longest tunnel: the others stay where they were dug. The oldest are dropped first. */
    static void leave(CompanionMineSite mine, Direction along) {
        for (CompanionMineSite.Tunnel tunnel : mine.tunnels()) if (tunnel.direction() != along && tunnel.length() > 0) mine.left.add(new Left(mine.foot(), tunnel));
        while (mine.left.size() > MAX_LEFT) mine.left.remove(0);
    }

    static void save(CompanionMineSite mine, CompoundTag tag) {
        ListTag list = new ListTag();
        for (Left one : mine.left) {
            CompoundTag entry = new CompoundTag();
            entry.putLong("Base", one.base().asLong());
            entry.putByte("Direction", (byte) one.tunnel().direction().get2DDataValue());
            entry.putInt("Length", one.tunnel().length());
            list.add(entry);
        }
        if (!list.isEmpty()) tag.put(KEY, list);
    }

    /** A save from before the list has none. */
    static void load(CompanionMineSite mine, CompoundTag tag) {
        ListTag list = tag.getList(KEY, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size() && mine.left.size() < MAX_LEFT; i++) {
            CompoundTag entry = list.getCompound(i);
            if (!entry.contains("Base", Tag.TAG_LONG)) continue;
            int length = Math.max(0, Math.min(CompanionShaftPlan.MAX_TUNNEL_CELLS, entry.getInt("Length")));
            mine.left.add(new Left(BlockPos.of(entry.getLong("Base")), new CompanionMineSite.Tunnel(Direction.from2DDataValue(entry.getByte("Direction")), length)));
        }
    }
}
