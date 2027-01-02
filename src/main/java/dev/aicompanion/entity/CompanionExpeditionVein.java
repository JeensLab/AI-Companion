package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The rest of a diamond vein, worked out as a player does: the rock on the faces of a diamond he has mined is opened, the diamonds that shows
 * are taken, and their faces after them. A face is chosen by what he mined and what he sees alone: rock is opened the same way whether
 * anything lies behind it or not.
 */
final class CompanionExpeditionVein {
    /** Rock opened for one vein at the most. */
    private static final int MAX_ROCK = 24;
    /** Two mined diamonds this far apart along every axis are of one vein. */
    private static final int SAME_VEIN = 2;
    /** How far off, by blocks, a cell to work the vein from is looked for. */
    private static final int SPOT_RANGE = 5;
    /** A face farther than this from his eyes is forgotten: he has gone on, or the world under his feet is another one. */
    private static final double NEAR = CompanionSeal.REACH + 2;

    private final CompanionWork w;
    private final CompanionEntity owner;
    private final CompanionExpeditionDig dig;
    // ponytail: kept in memory only, so «стоп» and «продолжай» go on with the vein and a reload of the world leaves its rest in the rock.
    private final Set<BlockPos> faces = new LinkedHashSet<>();
    private final Set<BlockPos> opened = new LinkedHashSet<>();
    private final List<BlockPos> mined = new ArrayList<>();
    /** The rock over a hole made a face for a diamond seen there, once each. */
    private final Set<BlockPos> over = new LinkedHashSet<>();
    private int rock;
    /** Where he stood, and how many blocks were broken, when no face left could be worked: it is not asked again every tick. */
    private BlockPos waitedAt;
    private int waitedBroken;

    CompanionExpeditionVein(CompanionWork w, CompanionExpeditionDig dig) {
        this.w = w;
        this.owner = w.owner;
        this.dig = dig;
    }

    boolean pending() { return !faces.isEmpty() && !waiting(); }

    private boolean waiting() { return owner.blockPosition().equals(waitedAt) && dig.broken == waitedBroken; }

    /** A diamond was taken out of {@code pos}. */
    void mined(BlockPos pos) {
        // «Шахта за алмазами» is off: no rock is opened for a vein.
        if (!owner.diamondMine()) return;
        if (mined.stream().noneMatch(other -> Math.abs(other.getX() - pos.getX()) <= SAME_VEIN && Math.abs(other.getY() - pos.getY()) <= SAME_VEIN
                && Math.abs(other.getZ() - pos.getZ()) <= SAME_VEIN)) {
            mined.clear();
            opened.clear();
            over.clear();
            rock = 0;
        }
        waitedAt = null;
        mined.add(pos.immutable());
        w.mine.ownAir(pos);
        for (Direction side : Direction.values()) faces.add(pos.relative(side));
    }

    /** A diamond in the wall of a hole of the vein, of the rock opened or of the ore taken, nearest first: the hands' look from where he stands does not reach them all. */
    List<BlockPos> shown(ServerLevel level) {
        Vec3 eye = owner.getEyePosition();
        List<BlockPos> found = new ArrayList<>();
        List<BlockPos> holes = new ArrayList<>(opened);
        holes.addAll(mined);
        for (BlockPos hole : holes) for (Direction side : Direction.values()) {
            BlockPos next = hole.relative(side);
            if (level.hasChunkAt(next) && level.getBlockState(next).is(BlockTags.DIAMOND_ORES) && eye.distanceTo(next.getCenter()) <= NEAR && !found.contains(next)) found.add(next);
        }
        found.sort(Comparator.comparingDouble(pos -> eye.distanceToSqr(pos.getCenter())));
        return found;
    }

    /**
     * Whether there is a cell to take the diamond {@code pos} from. With none, though it shows in a hole of the vein, the rock over that hole
     * becomes a face: a hole one block high shows little of what is at its back.
     */
    boolean reachable(ServerLevel level, BlockPos pos) {
        if (spot(level, pos, true, null) != null) return true;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos hole = pos.relative(side);
            if ((opened.contains(hole) || mined.contains(hole)) && over.add(hole.above())) {
                faces.add(hole.above());
                waitedAt = null;
            }
        }
        return false;
    }

    /** In his reach and sight from where he stands, and for ore ({@code forDrop}) its drop to be picked up from here. */
    boolean inSight(ServerLevel level, BlockPos pos, boolean forDrop) {
        return seenFrom(level, owner.getEyePosition(), owner.blockPosition(), pos, forDrop);
    }

    private boolean seenFrom(ServerLevel level, Vec3 eye, BlockPos feet, BlockPos pos, boolean forDrop) {
        return eye.distanceToSqr(pos.getCenter()) <= CompanionSeal.REACH * CompanionSeal.REACH && CompanionMiningNavigation.visible(owner, eye, pos)
                && (!forDrop || CompanionMiningNavigation.dropCollectable(level, pos, feet));
    }

    /**
     * Where to take {@code pos} from: where he stands, or the nearest cell of his own mine to stand in with it in sight; null when there is none.
     * The walk of the work gives such a cell up as no stand for a block seen through a hole one cell wide, so it is looked for here.
     * {@code air} is the air of his mine, or null to have it worked out here.
     */
    BlockPos spot(ServerLevel level, BlockPos pos, boolean forDrop, Set<BlockPos> air) {
        BlockPos feet = owner.blockPosition();
        if (inSight(level, pos, forDrop)) return feet;
        Vec3 up = owner.getEyePosition().subtract(owner.position());
        BlockPos best = null;
        for (BlockPos cell : air != null ? air : dig.mineAir(List.of())) {
            // More than a block down is a pit he may not jump out of.
            if (cell.getY() < feet.getY() - 1 || cell.distManhattan(pos) > SPOT_RANGE || best != null && cell.distSqr(feet) >= best.distSqr(feet)) continue;
            if (!CompanionShaftPlan.open(level, cell) || !CompanionShaftPlan.open(level, cell.above()) || !dig.floored(cell)) continue;
            if (seenFrom(level, Vec3.atBottomCenterOf(cell).add(0, up.y, 0), cell, pos, forDrop)) best = cell;
        }
        return best;
    }

    /** The next rock to open, or null; it stays a face until it is open or given up. What may never be opened is dropped, what is out of sight now waits. The last pickaxe is not worn by it. */
    BlockPos face(ServerLevel level) {
        if (!faces.isEmpty() && waiting()) return null;
        if (rock >= MAX_ROCK || dig.pickaxesLeft() <= 1) faces.clear();
        if (faces.isEmpty()) return null;
        // A new order forgets the holes of the step before: they are no cave to shut.
        dig.minedOre.addAll(mined);
        dig.ownAir.addAll(opened);
        BlockPos feet = owner.blockPosition();
        Set<BlockPos> ways = CompanionMineSite.mineCells(w.mine), air = dig.mineAir(List.of());
        CompanionShaftPlan.Avoid avoid = w.mine.avoid();
        BlockPos bottom = null;
        for (var each = faces.iterator(); each.hasNext(); ) {
            BlockPos pos = each.next();
            if (!level.hasChunkAt(pos) || owner.getEyePosition().distanceTo(pos.getCenter()) > NEAR || CompanionShaftPlan.open(level, pos)) { each.remove(); continue; }
            BlockState state = level.getBlockState(pos);
            // Ore in a face is in plain sight and the search for ore's to take. The floor of his stairs or a tunnel, dug or to come, and his plugs, stay.
            if (state.is(Tags.Blocks.ORES) || ways.contains(pos.above()) || floorAhead(pos) || w.mine.carriesStand(pos) || underFeet(feet, pos)
                    || w.mine.seals().contains(pos) || w.mine.temporary().contains(pos)
                    || CompanionShaftPlan.classify(level, feet, pos, air, avoid, null).kind() != CompanionShaftPlan.Kind.OK) { each.remove(); continue; }
            if (spot(level, pos, false, air) == null) continue;
            if (!under(pos)) return pos;
            bottom = pos;
        }
        if (bottom != null) return bottom;
        waitedAt = feet.immutable();
        waitedBroken = dig.broken;
        return null;
    }

    /** The floor of the next steps of the stairs or of a tunnel, as the record has them: with it opened that way would be given up. */
    private boolean floorAhead(BlockPos pos) {
        if (!w.mine.exists()) return false;
        BlockPos foot = w.mine.foot();
        for (int k = 1; k <= NEAR; k++) {
            if (pos.equals(foot.relative(w.mine.stairDirection(), k).below(k + 1))) return true;
            for (CompanionMineSite.Tunnel t : w.mine.tunnels()) {
                if (CompanionShaftPlan.tunnelFloor(foot.relative(t.direction(), t.length() + k - 1), t.direction()).contains(pos)) return true;
            }
        }
        // At the foot of the stairs no tunnel is on the record yet, and the search for ore goes before the first: it may start to any side.
        if (w.mine.tunnels().isEmpty()) {
            for (Direction side : Direction.Plane.HORIZONTAL) if (CompanionShaftPlan.tunnelFloor(foot, side).contains(pos)) return true;
        }
        return false;
    }

    /** The face under a mined diamond: opened after all else of the vein, as the hole above has no floor once it is. */
    boolean under(BlockPos pos) { return mined.contains(pos.above()); }

    static boolean underFeet(BlockPos feet, BlockPos pos) {
        return pos.getX() == feet.getX() && pos.getZ() == feet.getZ() && pos.getY() < feet.getY();
    }

    /** The rock is out: its cell is his own air, no cave. */
    void opened(BlockPos pos) {
        faces.remove(pos);
        rock++;
        opened.add(pos.immutable());
        dig.ownAir.add(pos.immutable());
        w.mine.ownAir(pos);
        dig.flush();
    }

    /** The rock of a face is given up. */
    void drop(BlockPos pos) { faces.remove(pos); }

    void clear() { faces.clear(); }
}
