package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.HashSet;
import java.util.Set;

/**
 * The way he leads (CompanionCourse) ends under high ground with no way round on foot (ticket 454, game 02.01: a river under a
 * forty-block wall, no walk up within a hundred and fifty blocks): up it as a player goes, by stairs cut with his own pickaxe
 * (CompanionExpeditionStairsUp). First to the foot of the wall, then up to the height of the ground ahead, and the walk goes on.
 */
final class CompanionCourseHill {
    /** Lower ground than this over his feet is no wall to cut through: the walk is closed as before. */
    private static final int HIGH = 8;
    /** The top is looked for this far on along the way, its foot this far to either side. */
    private static final int AHEAD = 48, AROUND = 8;
    /** A wall is a column this much over his feet; a climb that gained this much is no failure. */
    private static final int FACE = 3, GAINED = 4;
    private static final int LIMIT = 20 * 60 * 5;
    /** Where the next climb is tried after one that got nowhere: on the line, then to one side and the other. */
    private static final int[] SIDES = {0, 16, -16};
    private static final String STATUS = "Обхода нет, прорубаю ступени наверх.";

    private final CompanionCourse course;
    private CompanionExpeditionStairsUp stairs;
    /** The top he cuts up to; null: no climb. */
    private BlockPos top;
    /** The cells at the foot of the wall, kept while the search for the way to one goes on; null: looked for no longer. */
    private Set<BlockPos> foot;
    private long began;
    private int from;
    /** Climbs of this walk that got nowhere, and where its first one is tried: moved on after a walk given up, so the same order again goes elsewhere. */
    private int failed, first;
    private String why;
    /** The walk was begun under the open sky: a wall met later from a tunnel he has dug into it is a slope still, not a cave's. */
    private boolean open;

    CompanionCourseHill(CompanionCourse course) { this.course = course; }

    boolean on() { return top != null; }
    /** «впереди обрыв, ступени наверх не вышли: …», or null when none was tried and failed on this walk. */
    String why() { return why; }

    void reset() {
        open = course.w.owner.level() instanceof ServerLevel level && underSky(level);
        if (stairs != null) stairs.reset();
        if (why != null) first++;
        failed = 0;
        top = null; foot = null; why = null;
    }

    /** Begun over what closed the way; false where there is no high ground ahead, or it was tried from here on every side. */
    boolean over(ServerLevel level) {
        var owner = course.w.owner;
        BlockPos feet = owner.blockPosition();
        why = null;
        // Wide water or lava that closed the way keeps its own answer (swim, go round, a bridge).
        if (course.closed != null || course.sites.active() || level.dimension() != Level.OVERWORLD || failed >= SIDES.length || !open && !underSky(level)) return false;
        int side = SIDES[(first + failed) % SIDES.length];
        BlockPos high = null;
        for (int at = 1; at <= AHEAD; at++) {
            BlockPos column = course.ahead(at, side);
            if (!level.hasChunkAt(column)) break;
            BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
            if (high == null || ground.getY() > high.getY()) high = ground;
        }
        if (high == null || high.getY() < feet.getY() + HIGH) return false;
        // Stairs go a block forward for a block up: aimed far past the high ground they run on straight, not back over themselves.
        BlockPos on = course.ahead(AHEAD, side);
        high = new BlockPos(feet.getX() + (on.getX() - feet.getX()) * 3, high.getY(), feet.getZ() + (on.getZ() - feet.getZ()) * 3);
        var dig = new CompanionExpeditionDig(course.w);
        // The way on, not a mine: the iron pickaxe cuts the rock too, down to the wear kept for ore.
        dig.ironForRock = true;
        stairs = new CompanionExpeditionStairsUp(course.w, dig, false, STATUS);
        top = high; from = feet.getY(); began = level.getGameTime(); foot = foot(level, side);
        course.point = null;
        owner.getNavigation().stop();
        owner.travel().reset();
        owner.movementIntent(null);
        stairs.begin(top);
        dev.aicompanion.CompanionDiagnostics.event(owner.diagnostics.trace(), "course_climb", "entity", owner.getUUID(), "from", feet, "top", top);
        if (failed == 0) course.say("Дальше высокий склон, пешком в обход не выйти. Прорубаю в нём ступени своей киркой, пусть товарищ идёт за мной.", STATUS);
        approach(level);
        // From the water with no way to the slope on any side he is through already.
        return on();
    }

    private boolean underSky(ServerLevel level) {
        BlockPos feet = course.w.owner.blockPosition();
        return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, feet).getY() <= feet.getY() + 1;
    }

    /** The dry cells at a wall ahead: stairs begin in its face, not out in the water or on the flat before it. Looked for once. */
    private Set<BlockPos> foot(ServerLevel level, int side) {
        var owner = course.w.owner;
        int y = owner.blockPosition().getY();
        Set<BlockPos> cells = new HashSet<>();
        for (int at = 1; at <= AHEAD; at += 2 * AROUND) {
            BlockPos column = course.ahead(at, side);
            if (!level.hasChunkAt(column)) break;
            for (BlockPos cell : BlockPos.betweenClosed(column.atY(y - 2).offset(-AROUND, 0, -AROUND), column.atY(y + FACE).offset(AROUND, 0, AROUND)))
                if (level.hasChunkAt(cell) && level.getFluidState(cell).isEmpty() && CompanionMiningNavigation.standable(owner, cell) && atWall(level, cell))
                    cells.add(cell.immutable());
        }
        return cells;
    }

    /** To the nearest of them on foot; none in reach from the water, there is nothing to stand on to cut from. */
    private void approach(ServerLevel level) {
        var owner = course.w.owner;
        // In the air no way is searched: asked again once he has come down.
        if (!owner.onGround() && !owner.isInWater()) return;
        if (!foot.isEmpty()) {
            var reach = course.w.route.cells(foot, 0);
            if (reach.busy()) return;
            if (reach.found()) {
                CompanionMiningNavigation.walk(owner, reach.path());
                foot = null;
                return;
            }
        }
        foot = null;
        if (owner.isInWater()) end(level, "к склону из воды не выйти");
    }

    /** Right beside the cell, the way the stairs will go: ground rising well over it and on behind, a wall, not a bump. */
    private boolean atWall(ServerLevel level, BlockPos cell) {
        int dx = top.getX() - cell.getX(), dz = top.getZ() - cell.getZ();
        Direction d = Math.abs(dx) >= Math.abs(dz) ? dx > 0 ? Direction.EAST : Direction.WEST : dz > 0 ? Direction.SOUTH : Direction.NORTH;
        BlockPos side = cell.relative(d);
        if (!level.getBlockState(side).isFaceSturdy(level, side, Direction.UP)) return false;
        for (int on = 0; on < FACE; on++)
            if (level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, side.relative(d, on)).getY() < cell.getY() + FACE + on) return false;
        return true;
    }

    /** One tick of the climb; the walk goes on once it is off ({@link #on}), {@link #why} telling that it got nowhere. */
    void tick(ServerLevel level) {
        var owner = course.w.owner;
        course.w.orderProgressPosition = null;
        // Going for what he has dug out, his legs are the pickup's.
        if (owner.loot.chaseTarget() != null && owner.loot.chases()) return;
        if (foot != null) { approach(level); return; }
        if (!owner.getNavigation().isDone() && stairs.steps() == 0 && level.getGameTime() - began < 20 * 30) return;
        if (owner.onGround() && owner.getY() >= top.getY() - 1) { end(level, ""); return; }
        var player = owner.getOwnerPlayer();
        if (player != null && player.level() == level) stairs.keep(CompanionClimbToPlayer.support(level, player));
        var result = stairs.tick(level);
        if (result == CompanionExpeditionStairsUp.Result.ARRIVED) end(level, "");
        else if (result == CompanionExpeditionStairsUp.Result.NO_TOOL) end(level, "нечем копать, дай кирку");
        else if (result == CompanionExpeditionStairsUp.Result.STUCK) end(level, stairs.why());
        else if (level.getGameTime() - began > LIMIT) end(level, "слишком долго");
    }

    private void end(ServerLevel level, String reason) {
        var owner = course.w.owner;
        boolean gained = owner.blockPosition().getY() >= from + GAINED;
        dev.aicompanion.CompanionDiagnostics.event(owner.diagnostics.trace(), "course_climb_end", "entity", owner.getUUID(), "feet", owner.blockPosition(),
                "steps", stairs.steps(), "reason", reason);
        stairs.reset();
        top = null; foot = null;
        owner.getNavigation().stop();
        // Higher up, the walk goes on; from there another climb may be begun.
        if (reason.isEmpty() || gained) { failed = 0; return; }
        failed++;
        // Another place of the same wall, before giving up: none left, and he says so.
        if (over(level)) return;
        why = "впереди обрыв, ступени наверх не вышли: " + reason + ". Прокопай или поднимись здесь сам и позови меня наверх, или повтори — зайду с другого места.";
    }
}
