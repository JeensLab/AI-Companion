package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.FallingBlock;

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
     * still sound ({@code null}: the record as it is), and listed as far beyond him as it stays so: the creeper wall stands deeper than he is too.
     * A fall of gravel is not sound here: the walk of a retreat cannot take it out ({@link #toSurface}: the climb can).
     */
    static List<BlockPos> up(CompanionMineSite mine, ServerLevel level, BlockPos here) { return up(mine, level, here, false); }

    private static List<BlockPos> up(CompanionMineSite mine, ServerLevel level, BlockPos here, boolean unplugs) {
        List<BlockPos> usual = CompanionMineSite.wayUp(mine);
        double best = CompanionMineSite.NEAR_STAND + 1;
        for (BlockPos cell : usual) best = Math.min(best, cell.distSqr(here));
        Left in = null;
        int at = 0;
        for (Left one : all(mine)) {
            if (!one.base().equals(mine.entrance()) && !mine.stands().contains(one.base())) continue;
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
            if (level != null && !sound(level, mine, cell, unplugs)) return usual;
            cells.add(cell);
        }
        for (int k = at + 1; k <= in.tunnel().length(); k++) {
            BlockPos cell = in.base().relative(in.tunnel().direction(), k);
            if (level != null && !sound(level, mine, cell, unplugs)) break;
            cells.add(0, cell);
        }
        List<BlockPos> stands = mine.stands();
        for (int i = stands.indexOf(in.base()); i >= 0; i--) cells.add(stands.get(i));
        cells.add(mine.entrance());
        return cells;
    }

    /** Every tunnel of his with the stand it goes off: those of the foot, then those left at older bases. All of them are his own air. */
    static List<Left> all(CompanionMineSite mine) {
        List<Left> all = new ArrayList<>();
        for (CompanionMineSite.Tunnel tunnel : mine.tunnels()) all.add(new Left(mine.foot(), tunnel));
        all.addAll(mine.left);
        return all;
    }

    /** The climb's way to the surface: {@link #up}, gravel let through, and for a mine started again under the ground the ways above its pit. */
    static List<BlockPos> toSurface(CompanionMineSite mine, ServerLevel level, BlockPos here) {
        List<BlockPos> cells = up(mine, level, here, true);
        if (mine.buried()) cells.addAll(mine.above());
        return cells;
    }

    /**
     * The way to leave by from a danger: {@link #up} and, for a mine started again under the ground, the ways above its pit as far as they can be walked now.
     * A gap, a step of more than a block up or down (a fall, a pit under the old stairs) or a level step that is not {@link #sound} (the tunnel he began
     * the mine again from) leaves {@link #up} alone, as in a mine started on the ground: the retreat walks cell by cell and crosses none of these (the
     * climb cuts its way through, {@link CompanionExpeditionClimb}). Asked anew each time: the record keeps the cells whatever they look like now.
     */
    static List<BlockPos> out(CompanionMineSite mine, ServerLevel level, BlockPos here) { return out(mine, level, up(mine, level, here)); }

    /** As above, on from {@code cells}: a way up to the entrance. */
    static List<BlockPos> out(CompanionMineSite mine, ServerLevel level, List<BlockPos> cells) {
        if (!mine.buried()) return cells;
        BlockPos last = mine.entrance();
        for (BlockPos cell : mine.above()) {
            if (cell.distSqr(last) > CompanionExpeditionClimb.GAP || Math.abs(cell.getY() - last.getY()) > 1) return cells;
            // A level step is a tunnel (or a rebased stretch of one), a step up or down is his stairs, taken as they are.
            if (cell.getY() == last.getY() && !cell.equals(last) && !sound(level, mine, cell, false)) return cells;
            last = cell;
        }
        cells.addAll(mine.above());
        return cells;
    }

    /** A floor to step on, and room for his body or a block he can take out: no water or lava in the cell, no plug of his that holds it back. */
    static boolean sound(ServerLevel level, CompanionMineSite mine, BlockPos cell, boolean unplugs) {
        BlockPos floor = cell.below();
        if (!level.hasChunkAt(cell) || !level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)) return false;
        for (BlockPos body : new BlockPos[] {cell, cell.above()}) {
            if (!CompanionShaftPlan.open(level, body) && (!CompanionExpeditionPlugs.plugged(level, mine, body) || CompanionExpeditionDig.holdsLiquid(level, body)
                    || !unplugs && level.getBlockState(body).getBlock() instanceof FallingBlock)) return false;
        }
        return true;
    }

    /** The base is moving {@code along} the longest tunnel: the others stay where they were dug. {@link #forget} is to follow. */
    static void leave(CompanionMineSite mine, Direction along) {
        for (CompanionMineSite.Tunnel tunnel : mine.tunnels()) {
            if (tunnel.direction() == along || tunnel.length() == 0) continue;
            // Dug along again on another trip after iron: one record of it.
            mine.left.removeIf(one -> one.base().equals(mine.foot()) && one.tunnel().direction() == tunnel.direction() && one.tunnel().length() <= tunnel.length());
            mine.left.add(new Left(mine.foot(), tunnel));
        }
    }

    /** The flat run a moved base made of the tunnel off the stand before {@code count}: a tunnel off that stand again, the stairs below are coming back. */
    static void leaveFlat(CompanionMineSite mine, int count) {
        List<BlockPos> stands = mine.stands();
        if (count >= stands.size()) return;
        BlockPos at = stands.get(count - 1), first = stands.get(count);
        Direction along = Direction.getNearest(first.getX() - at.getX(), 0, first.getZ() - at.getZ());
        int length = 0;
        while (count + length < stands.size() && stands.get(count + length).equals(at.relative(along, length + 1))) length++;
        if (length > 0) mine.left.add(new Left(at, new CompanionMineSite.Tunnel(along, length)));
    }

    /** Those whose base is no stand of his any more go, then the oldest past the cap; a stand put aside for a trip after iron still is one. */
    static void forget(CompanionMineSite mine) {
        mine.left.removeIf(one -> !one.base().equals(mine.entrance()) && !mine.stands().contains(one.base()) && !mine.deep().carries(one.base().below()));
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
