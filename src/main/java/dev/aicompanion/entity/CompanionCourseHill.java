package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The way he leads (CompanionCourse) ends under a wall of rock with no way round on foot (ticket 454, game 02.01: a river under a
 * forty-block cliff): up it by stairs cut with his own pickaxe (CompanionExpeditionStairsUp). Narrow on purpose: nothing is cut
 * before he stands at the foot of a real wall, the climb is over as soon as he is out on open ground, and in every other case the
 * walk ends as it did without it.
 */
final class CompanionCourseHill {
    /** Ground less than this over his feet is no wall to cut through. */
    private static final int HIGH = 8;
    /** The top is looked for this far on along the way, its foot this far to either side. */
    private static final int AHEAD = 48, AROUND = 8;
    /** A wall is ground this much over his feet; a climb that gained this much is no failure. */
    private static final int FACE = 3, GAINED = 4;
    private static final int LIMIT = 20 * 60 * 5, SEEK_LIMIT = 20 * 30;
    /** A climb broken off («стой», the player left behind, a save) is gone on with from this near, this long. */
    private static final int BACK = 24;
    private static final long KEPT = 20L * 60 * 30;
    private static final String NO_PICKAXE = "нечем копать";
    /** Where the next climb is tried after one that got nowhere: on the line, then to one side and the other. */
    private static final int[] SIDES = {0, 16, -16};
    private static final String STATUS = "Обхода нет, прорубаю ступени наверх.", KEY = "Climb";

    /** The climb under way: the order, where he stood on it last, what it is cut towards and from what height it began. */
    private record Begun(String item, String world, BlockPos stand, BlockPos top, int from, long at) { }

    private final CompanionCourse course;
    private CompanionExpeditionStairsUp stairs;
    /** The top he cuts up to; null: no climb. */
    private BlockPos top;
    /** The cells at the foot of the wall he walks to; null: he is cutting. Nothing is cut till he stands in one. */
    private Set<BlockPos> foot;
    private Begun begun;
    private BlockPos looked;
    private long began;
    private int from, sought;
    /** Climbs of this walk that got nowhere, and where its first one is tried: moved on after a walk given up, so the same order again goes elsewhere. */
    private int failed, first;
    /** What stopped the stairs he did begin; {@link #why} is said of it when no other side is left. */
    private String reason, why;
    private boolean gaveUp, resuming;
    /** This walk has climbed already: from the ledge it came out on, a lower wall is worth stairs too. */
    private boolean climbed;
    /**
     * Stairs broken off under rock (no pickaxe left, shut, too long): the same order from beside them goes on with them, and no way
     * is closed by it. Handed to {@link #resume} at an order only, or the walk under way would take them up again at once.
     */
    private Begun broken;
    /** The walk was begun under the open sky: a wall met later from a tunnel he has dug into it is a slope still, not a cave's. */
    private boolean open;

    CompanionCourseHill(CompanionCourse course) { this.course = course; }

    boolean on() { return top != null; }
    /** The climb ended with no way up: the walk is to be closed. */
    boolean gaveUp() { return gaveUp; }
    /** What the player is told about the stairs that did not come out, or null. */
    String why() { return why; }
    /** He stands by stairs of his broken off under rock: what closes the walk now is not remembered against the next order. */
    boolean brokenOff() { return broken != null && course.w.owner.blockPosition().distSqr(broken.stand) <= BACK * BACK; }
    /** Steps cut by the climb under way. */
    int steps() { return top != null && foot == null ? stairs.steps() : 0; }

    void reset() {
        // From over his head: swimming, his own cell is water, and water shuts the sky in that check.
        open = brokenOff() || course.w.owner.level() instanceof ServerLevel level && CompanionExpeditionRecord.underSky(level, course.w.owner.blockPosition().above());
        if (stairs != null) stairs.reset();
        // Another side next time, after stairs that did not come out; not after an order with no pickaxe.
        if (why != null && reason != null) first++;
        failed = 0;
        top = null; foot = null; reason = why = null; gaveUp = resuming = climbed = false;
        if (broken != null) begun = broken;
    }

    /** Begun over what closed the way; false, and the walk ends as ever, where this is not a case for it. */
    boolean over(ServerLevel level) {
        var owner = course.w.owner;
        BlockPos feet = owner.blockPosition();
        why = null;
        // Wide water or lava keeps its own answer (swim, go round, a bridge); «Пробивать проход» off, nothing is cut.
        if (course.closed != null || course.round.on || !owner.digThroughOn || level.dimension() != Level.OVERWORLD || failed >= SIDES.length
                // A walk to a building goes its own way (it tunnels and asks the map); no stairs there.
                || course.sites.active()
                || !open && !CompanionExpeditionRecord.underSky(level, feet.above())) return false;
        int side = SIDES[(first + failed) % SIDES.length];
        BlockPos high = null;
        for (int at = 1; at <= AHEAD; at++) {
            BlockPos column = course.ahead(at, side);
            if (!level.hasChunkAt(column)) break;
            BlockPos ground = column.atY(ground(level, column));
            if (high == null || ground.getY() > high.getY()) high = ground;
        }
        if (high == null || high.getY() < feet.getY() + (climbed ? FACE : HIGH)) return false;
        // Stairs go a block forward for a block up: aimed far past the high ground they run on straight, not back over themselves.
        BlockPos on = course.ahead(AHEAD, side);
        top = new BlockPos(feet.getX() + (on.getX() - feet.getX()) * 3, high.getY(), feet.getZ() + (on.getZ() - feet.getZ()) * 3);
        from = feet.getY();
        foot = foot(level, side);
        walkToFoot();
        return true;
    }

    /** «Стой» → «продолжай», a loaded save: back to where he stood on the stairs, and on with them. */
    void resume(ServerLevel level) {
        if (top != null || begun == null || !begun.item.equals(course.item)) return;
        var owner = course.w.owner;
        if (!owner.digThroughOn || !begun.world.equals(level.dimension().location().toString()) || level.getGameTime() - begun.at > KEPT
                || owner.blockPosition().distSqr(begun.stand) > BACK * BACK) { begun = null; return; }
        top = begun.top; from = begun.from; foot = Set.of(begun.stand); reason = null; resuming = true;
        walkToFoot();
    }

    private void walkToFoot() {
        var owner = course.w.owner;
        sought = 0; gaveUp = false; course.point = null;
        if (owner.isSelfRescuing()) owner.recovery.cancel();
        owner.getNavigation().stop();
        owner.travel().reset();
        owner.movementIntent(null);
    }

    /** The height the ground stands at in this column: a trunk, a roof or a wall of planks on it is no hill. */
    private static int ground(ServerLevel level, BlockPos column) {
        BlockPos.MutableBlockPos cell = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column).mutable().move(Direction.DOWN);
        while (cell.getY() > level.getMinBuildHeight() && !rock(level, cell)) cell.move(Direction.DOWN);
        return cell.getY() + 1;
    }

    private static boolean rock(ServerLevel level, BlockPos pos) {
        var state = level.getBlockState(pos);
        return CompanionDigging.natural(state) && !state.is(BlockTags.LEAVES) || state.is(BlockTags.TERRACOTTA) || state.is(net.neoforged.neoforge.common.Tags.Blocks.SANDSTONE_BLOCKS);
    }

    /** The dry cells at a wall ahead: stairs begin in its face, not out in the water or on the flat before it. Looked for once. */
    private Set<BlockPos> foot(ServerLevel level, int side) {
        var owner = course.w.owner;
        int y = owner.blockPosition().getY();
        Set<BlockPos> cells = new HashSet<>();
        Predicate<BlockPos> theirs = theirs(level);
        for (int at = 1; at <= AHEAD; at += 2 * AROUND) {
            BlockPos column = course.ahead(at, side);
            if (!level.hasChunkAt(column)) break;
            for (BlockPos cell : BlockPos.betweenClosed(column.atY(y - 2).offset(-AROUND, 0, -AROUND), column.atY(y + FACE).offset(AROUND, 0, AROUND)))
                if (level.hasChunkAt(cell) && level.getFluidState(cell).isEmpty() && CompanionMiningNavigation.standable(owner, cell) && atWall(level, cell, theirs))
                    cells.add(cell.immutable());
        }
        return cells;
    }

    /** Blocks a player set, and homes: never cut. */
    private static Predicate<BlockPos> theirs(ServerLevel level) {
        var builds = CompanionPlayerBuilds.get(level.getServer());
        return builds.anyonesPlaced(level).or(builds.anyonesSites(level));
    }

    /**
     * Right beside the cell, the way the stairs will go: a wall, not a bump, with ground rising well over it and on behind, and a
     * first step he can cut (not sandstone, terracotta, sand, a player's block, nor with water or lava behind it).
     */
    private boolean atWall(ServerLevel level, BlockPos cell, Predicate<BlockPos> theirs) {
        Direction d = onward(cell);
        BlockPos side = cell.relative(d);
        if (!rock(level, side) || theirs.test(side)) return false;
        for (BlockPos cut : new BlockPos[] {cell.above(2), side.above(), side.above(2)})
            if (!cuttable(level, cut, theirs)) return false;
        if (level.getBlockState(side.above(3)).getBlock() instanceof FallingBlock) return false;
        for (int on = 0; on < FACE; on++)
            if (ground(level, side.relative(d, on)) < cell.getY() + FACE + (climbed ? 0 : on)) return false;
        return true;
    }

    private static boolean cuttable(ServerLevel level, BlockPos pos, Predicate<BlockPos> theirs) {
        var state = level.getBlockState(pos);
        if (CompanionOre.liquidNear(level, pos)) return false;
        return state.getCollisionShape(level, pos).isEmpty()
                || CompanionOre.tunnelable(state) && !(state.getBlock() instanceof FallingBlock) && !theirs.test(pos);
    }

    private Direction onward(BlockPos cell) {
        int dx = top.getX() - cell.getX(), dz = top.getZ() - cell.getZ();
        return Math.abs(dx) >= Math.abs(dz) ? dx > 0 ? Direction.EAST : Direction.WEST : dz > 0 ? Direction.SOUTH : Direction.NORTH;
    }

    /** The ground on ahead rises a step at a time at most: not the end of a slot a block or two under the turf. */
    private boolean walkOn(ServerLevel level, BlockPos feet) {
        Direction d = onward(feet);
        for (int at = 1, y = feet.getY(); at <= AROUND / 2; at++) {
            int next = ground(level, feet.relative(d, at));
            if (next > y + 1) return false;
            y = next;
        }
        return true;
    }

    /** One tick of the climb; the walk goes on once it is off ({@link #on}). */
    void tick(ServerLevel level) {
        var owner = course.w.owner;
        course.w.orderProgressPosition = null;
        if (foot != null) { seek(level); return; }
        // Going for what he has dug out, his legs are the pickup's.
        if (owner.loot.chaseTarget() != null && owner.loot.chases()) return;
        BlockPos feet = owner.blockPosition();
        if (owner.onGround() && !feet.equals(looked)) {
            looked = feet;
            begun = new Begun(begun.item, begun.world, feet, top, from, level.getGameTime());
            // Out on open ground: no step more, or he piles up stairs of his own blocks over the top.
            if (feet.getY() >= from + Math.min(GAINED, top.getY() - from) && CompanionExpeditionRecord.underSky(level, feet)
                    && !CompanionClimbToPlayer.walledIn(level, feet, feet.getY() - 3) && walkOn(level, feet)) { end(level, ""); return; }
        }
        var player = owner.getOwnerPlayer();
        if (player != null && player.level() == level) stairs.keep(CompanionClimbToPlayer.support(level, player));
        var result = stairs.tick(level);
        if (result == CompanionExpeditionStairsUp.Result.ARRIVED) end(level, "");
        else if (result == CompanionExpeditionStairsUp.Result.NO_TOOL) end(level, NO_PICKAXE);
        else if (result == CompanionExpeditionStairsUp.Result.STUCK) end(level, stairs.why());
        else if (level.getGameTime() - began > LIMIT) end(level, "слишком долго");
    }

    /** To the nearest foot cell on foot; a fight or a wait on the way, and the way there is looked for again. */
    private void seek(ServerLevel level) {
        var owner = course.w.owner;
        // In the air no way is searched: asked again once he has come down.
        if (!owner.onGround() && !owner.isInWater()) return;
        if (owner.onGround() && foot.contains(owner.blockPosition())) { cut(level); return; }
        if (foot.isEmpty() || ++sought > SEEK_LIMIT) { noFoot(level); return; }
        if (!owner.getNavigation().isDone()) return;
        var reach = course.w.route.cells(foot, 0);
        if (reach.busy()) return;
        if (reach.found()) CompanionMiningNavigation.walk(owner, reach.path());
        else noFoot(level);
    }

    /** No way to the foot: back to a climb broken off, the walk goes on as it was; else the next side. */
    private void noFoot(ServerLevel level) {
        if (resuming) { resuming = false; begun = null; top = null; foot = null; return; }
        next(level);
    }

    /** At the foot of the wall: the stairs begin, if he has something to cut rock with. */
    private void cut(ServerLevel level) {
        var owner = course.w.owner;
        var dig = new CompanionExpeditionDig(course.w);
        // The way on, not a mine: the iron pickaxe cuts the rock too, down to the wear kept for ore.
        dig.ironForRock = true;
        owner.getNavigation().stop();
        if (!dig.hasTool(Blocks.STONE.defaultBlockState())) {
            noPickaxe();
            return;
        }
        broken = null;
        stairs = new CompanionExpeditionStairsUp(course.w, dig, false, STATUS);
        stairs.spare(theirs(level));
        stairs.begin(top);
        foot = null; looked = null; began = level.getGameTime();
        BlockPos feet = owner.blockPosition();
        dev.aicompanion.CompanionDiagnostics.event(owner.diagnostics.trace(), "course_climb", "entity", owner.getUUID(), "from", feet, "top", top, "resumed", resuming);
        if (failed == 0 && !resuming) course.say("Дальше высокий склон, пешком в обход не выйти. Прорубаю в нём ступени своей киркой, пусть товарищ идёт за мной.", STATUS);
        resuming = false;
        begun = new Begun(course.item, level.dimension().location().toString(), feet, top, from, level.getGameTime());
    }

    /** One answer, no round of the other sides: there is nothing to cut any of them with. */
    private void noPickaxe() {
        why = "впереди обрыв, а прорубить ступени нечем: дай кирку и повтори.";
        begun = null; top = null; foot = null; gaveUp = true;
    }

    private void end(ServerLevel level, String stopped) {
        var owner = course.w.owner;
        boolean gained = owner.blockPosition().getY() >= from + GAINED;
        dev.aicompanion.CompanionDiagnostics.event(owner.diagnostics.trace(), "course_climb_end", "entity", owner.getUUID(), "feet", owner.blockPosition(),
                "steps", stairs.steps(), "reason", stopped);
        stairs.reset();
        broken = !stopped.isEmpty() && !CompanionExpeditionRecord.underSky(level, owner.blockPosition().above())
                ? new Begun(begun.item, begun.world, owner.blockPosition(), top, from, level.getGameTime()) : null;
        begun = null;
        owner.getNavigation().stop();
        if (NO_PICKAXE.equals(stopped)) { noPickaxe(); return; }
        // Higher up, the walk goes on; from there another climb may be begun.
        if (stopped.isEmpty() || gained) { top = null; failed = 0; climbed = true; return; }
        reason = stopped;
        next(level);
    }

    /** Another place of the same wall, before giving up. With no stairs begun anywhere the walk is closed in its usual words. */
    private void next(ServerLevel level) {
        failed++;
        top = null; foot = null;
        if (over(level)) return;
        gaveUp = true;
        if (reason != null) why = "впереди обрыв, ступени наверх не вышли: " + reason + ". Прокопай или поднимись здесь сам и позови меня наверх, или повтори — зайду с другого места.";
    }

    void save(CompoundTag kept) {
        if (begun == null) return;
        CompoundTag tag = new CompoundTag();
        tag.putString("Item", begun.item); tag.putString("World", begun.world); tag.putLong("Stand", begun.stand.asLong());
        tag.putLong("Top", begun.top.asLong()); tag.putInt("From", begun.from); tag.putLong("At", begun.at);
        kept.put(KEY, tag);
    }

    void load(CompoundTag kept) {
        CompoundTag tag = kept.getCompound(KEY);
        begun = kept.contains(KEY) ? new Begun(tag.getString("Item"), tag.getString("World"), BlockPos.of(tag.getLong("Stand")),
                BlockPos.of(tag.getLong("Top")), tag.getInt("From"), tag.getLong("At")) : null;
    }
}
